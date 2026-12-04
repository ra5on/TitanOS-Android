package io.github.ra5on.titanos.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import okhttp3.Request
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.asRequestBody
import java.util.UUID

/** The public OpenAPI catalog omits browser/session-only routes. Absence there
 * is not a denial. Use the release boundary and verify the actual state route. */
fun usesPersonalAgent(version: String): Boolean? {
    val parts = version.removePrefix("v").split('.', '-', '+')
    val major = parts.firstOrNull()?.toIntOrNull() ?: return null
    val minor = parts.getOrNull(1)?.toIntOrNull() ?: return null
    return major > 1 || (major == 1 && minor >= 68)
}

enum class PersonalRoute(val method: String, val path: String) {
    Attachment("POST", "attachments"),
    State("GET", "state"),
    Ask("POST", "jobs"),
    Job("GET", "jobs/{id}"),
    Act("POST", "jobs/{id}/{action}"),
    Tasks("GET", "tasks"),
    AddTask("POST", "tasks"),
    UpdateTask("PUT", "tasks/{id}"),
    RunTask("POST", "tasks/{id}/run"),
    Memory("GET", "memory"),
    Remember("POST", "memory/entries"),
    Forget("DELETE", "memory/entries/{id}"),
    Skills("GET", "skills"),
    RunSkill("POST", "skills/{id}/run"),
    Model("GET", "model"),
    Readiness("GET", "model/readiness"),
    SelectModel("PUT", "model"),
    Settings("PUT", "settings"),
}

@Serializable
data class AgentConversation(val id: String, val title: String = "", val created: String = "")

@Serializable
data class JobInput(val tool: String = "", val chatId: String = "", val prompt: String = "")

@Serializable
data class JobContent(
    val title: String = "", val text: String = "", val sources: JsonArray? = null, val data: JsonElement? = null,
) {
    fun details(): String = listOfNotNull(title, text, sources?.toString(), data?.toString())
        .filter { it.isNotBlank() }.joinToString("\n")
}

@Serializable
data class AgentJob(
    val id: String, val request: JobInput, val status: String, val phase: String = "",
    val preview: JobContent? = null, val result: JobContent? = null, val token: String = "",
    val error: String = "", val created: String = "", val updated: String = "", val seen: Boolean = false,
) {
    val active get() = status in setOf("running", "planned")
    val approvable get() = status == "waiting" && token.isNotBlank() && !preview?.details().isNullOrBlank()
    override fun toString() = "AgentJob($id, $status)"
}

@Serializable
data class PersonalState(
    val chats: List<AgentConversation> = emptyList(),
    val jobs: List<AgentJob> = emptyList(),
    val settings: JsonObject = JsonObject(emptyMap()),
    val capabilities: List<JsonObject> = emptyList(),
)

class PersonalAgent(private val nas: NasConnection) {
    private val json = Json(TitanJson) { coerceInputValues = true }
    // Bound discovery caching so a NAS upgrade cannot strand a long-lived client on old routes.
    @Volatile private var personal: Pair<Long, Boolean>? = null
    var onSubmitted: (AgentJob) -> Unit = {}

    suspend fun supported(): Boolean {
        personal?.let { if (System.nanoTime() - it.first < 60_000_000_000L) return it.second }
        val version = try { TitanApi(nas).system().version } catch (e: ApiException) {
            if (e.status !in setOf(403, 404)) throw e
            ""
        }
        val current = usesPersonalAgent(version) ?: discover()
        personal = System.nanoTime() to current
        return current
    }

    private suspend fun discover(): Boolean {
        val spec = try {
            withContext(Dispatchers.IO) {
                nas.execute { Request.Builder().url(it.resolve("/api/v1/openapi.json")!!).build() }.decode<JsonObject>()
            }
        } catch (e: ApiException) {
            if (e.status !in setOf(403, 404)) throw e
            null
        }
        if (spec?.get("paths")?.jsonObject?.containsKey("/personal-agent/state") == true) return true
        usesPersonalAgent(spec?.get("info")?.jsonObject?.get("version")?.jsonPrimitive?.content.orEmpty())?.let { return it }
        return try { state(); true } catch (e: ApiException) {
            if (e.status != 404) throw e
            false
        }
    }

    suspend fun call(route: PersonalRoute, body: JsonObject = JsonObject(emptyMap()), id: String = "", action: String = ""): JsonElement =
        withContext(Dispatchers.IO) {
            nas.execute { base ->
                val url = base.newBuilder().encodedPath("/api/v1/personal-agent/").apply {
                    for (part in route.path.split('/')) {
                        val segment = when (part) { "{id}" -> id; "{action}" -> action; else -> part }
                        require(segment.isNotBlank() && segment != "." && segment != ".." && '/' !in segment && '\\' !in segment)
                        addPathSegment(segment)
                    }
                }.build()
                Request.Builder().url(url).method(route.method, if (route.method in setOf("GET", "DELETE")) null else jsonBody(body)).build()
            }.use { response ->
                response.throwIfError()
                val text = response.body.string()
                if (text.isBlank()) JsonNull else json.parseToJsonElement(text)
            }
        }

    suspend fun state(): PersonalState = json.decodeFromJsonElement(call(PersonalRoute.State))
    suspend fun job(id: String): AgentJob = json.decodeFromJsonElement(call(PersonalRoute.Job, id = id))

    suspend fun uploadPdf(name: String, file: java.io.File): JsonObject = withContext(Dispatchers.IO) {
        require(name.endsWith(".pdf", ignoreCase = true) && file.length() in 1L..10L * 1024 * 1024)
        nas.execute { base ->
            val url = base.newBuilder().encodedPath("/api/v1/personal-agent/" + PersonalRoute.Attachment.path)
                .addQueryParameter("name", name).build()
            Request.Builder().url(url).post(file.asRequestBody("application/pdf".toMediaType())).build()
        }.decode<JsonObject>()
    }

    suspend fun ask(chat: String?, prompt: String, requestId: String = UUID.randomUUID().toString(),
        sources: List<JsonObject> = emptyList()): AgentJob {
        require(prompt.isNotBlank())
        return json.decodeFromJsonElement<AgentJob>(call(PersonalRoute.Ask, buildJsonObject {
            put("requestId", requestId)
            put("tool", "chat.ask")
            put("prompt", prompt)
            if (sources.isNotEmpty()) put("sources", JsonArray(sources))
            if (!chat.isNullOrEmpty()) put("chatId", chat)
        })).also(onSubmitted)
    }

    suspend fun act(job: AgentJob, action: String): AgentJob {
        require(action in setOf("approve", "pause", "resume", "cancel", "seen"))
        require(action != "approve" || job.approvable)
        return json.decodeFromJsonElement(call(PersonalRoute.Act, buildJsonObject {
            if (action == "approve") put("token", job.token)
        }, job.id, action))
    }
}
