package io.github.ra5on.titanos.agent.app

import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource as s
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.ra5on.titanos.agent.chat.AskRequest
import io.github.ra5on.titanos.agent.chat.MarkdownView
import io.github.ra5on.titanos.agent.chat.R
import io.github.ra5on.titanos.agent.core.*
import io.github.ra5on.titanos.net.*
import io.github.ra5on.titanos.ui.components.*
import io.github.ra5on.titanos.ui.theme.Titan
import io.github.ra5on.titanos.ui.theme.TitanType
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import java.util.UUID

private enum class Page(val label: Int, val route: PersonalRoute? = null) {
    Chats(R.string.personal_chat), Jobs(R.string.personal_jobs),
    Tasks(R.string.personal_tasks, PersonalRoute.Tasks), Memory(R.string.personal_memory, PersonalRoute.Memory),
    Skills(R.string.personal_skills, PersonalRoute.Skills), Model(R.string.personal_model, PersonalRoute.Model),
    Settings(R.string.personal_settings),
}

private fun failure(e: Exception): Int = when (e) {
    is CancellationException -> throw e
    is ApiException -> when (e.status) {
        404, 405 -> R.string.personal_missing
        503 -> R.string.personal_no_volume
        403 -> R.string.personal_denied
        else -> R.string.personal_failed
    }
    is java.io.IOException -> R.string.personal_offline
    else -> R.string.personal_failed
}

/** Select before mounting the legacy UI so its initial requests never run on a new NAS. */
@Composable
fun AgentEntry(
    api: PersonalAgent, modifier: Modifier = Modifier, ask: AskRequest? = null, taken: () -> Unit = {},
    open: String? = null, opened: () -> Unit = {}, settings: Boolean = false, jobId: String? = null, close: (() -> Unit)? = null,
    legacy: @Composable () -> Unit,
) {
    var current by remember(api) { mutableStateOf<Boolean?>(null) }
    var problem by remember(api) { mutableIntStateOf(0) }
    LaunchedEffect(api, problem) {
        if (problem == 0) try { current = api.supported() } catch (e: Exception) { problem = failure(e) }
    }
    when (current) {
        true -> key(api) { PersonalScreen(api, modifier, ask, taken, open, opened, settings, jobId, close) }
        false -> legacy()
        null -> Column(modifier.statusBarsPadding().padding(16.dp)) {
            if (problem != 0) {
                Label(s(problem))
                TitanButton(s(R.string.personal_retry), { problem = 0 })
            } else androidx.compose.material3.CircularProgressIndicator(color = Titan.colors.accent)
        }
    }
}

@Composable
private fun Label(text: String, title: Boolean = false) {
    if (text.isNotBlank()) Text(text, color = Titan.colors.text, style = if (title) TitanType.rowTitle else TitanType.body)
}

@Composable
private fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Card {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
private fun Actions(content: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)

private typealias Command = (suspend () -> Unit) -> Unit

@Composable
private fun PersonalScreen(api: PersonalAgent, modifier: Modifier, ask: AskRequest?, taken: () -> Unit,
    open: String?, opened: () -> Unit, settings: Boolean, jobId: String?, close: (() -> Unit)?) {
    val scope = rememberCoroutineScope()
    var page by rememberSaveable { mutableStateOf(if (settings) Page.Settings else Page.Chats) }
    var chat by rememberSaveable { mutableStateOf("") }
    var draft by rememberSaveable { mutableStateOf("") }
    var state by remember { mutableStateOf<PersonalState?>(null) }
    var extra by remember(page) { mutableStateOf<JsonElement?>(null) }
    var error by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    var pdfName by rememberSaveable { mutableStateOf("") }
    var pdfPath by rememberSaveable { mutableStateOf("") }
    val context = androidx.compose.ui.platform.LocalContext.current
    fun attach(pdf: io.github.ra5on.titanos.agent.chat.Attachment?) {
        val file = pdf?.file
        if (pdf != null && file != null && pdf.name.endsWith(".pdf", true) && file.length() in 1L..10L * 1024 * 1024) {
            pdfName = pdf.name
            pdfPath = file.absolutePath
        } else error = R.string.personal_attachment
    }
    val choosePdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            attach(withContext(Dispatchers.IO) { io.github.ra5on.titanos.agent.chat.copyToCache(context, uri, "application/pdf") })
        }
    }
    val requestId = rememberSaveable(draft, chat, pdfPath) { UUID.randomUUID().toString() }
    val command: Command = { action ->
        if (!busy) {
            busy = true
            error = 0
            scope.launch {
                try { action() } catch (e: Exception) { error = failure(e) }
                finally { busy = false; revision++ }
            }
        }
    }

    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val words = it.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!words.isNullOrBlank()) draft = (draft + " " + words).trim()
    }
    fun dictate() {
        try {
            voice.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM))
        } catch (_: android.content.ActivityNotFoundException) { error = R.string.personal_voice_error }
    }
    LaunchedEffect(ask, open) {
        if (open != null) { page = Page.Chats; chat = open; opened() }
        if (ask != null) {
            page = Page.Chats
            chat = ""
            draft = ask.text
            pdfPath = ""
            if (ask.failed) error = R.string.personal_attachment
            ask.attachments.firstOrNull()?.let(::attach)
            taken()
            if (ask.voice) dictate()
        }
    }
    LaunchedEffect(jobId) {
        if (!jobId.isNullOrBlank()) {
            try {
                chat = api.job(jobId).request.chatId
                page = if (chat.isNotBlank()) Page.Chats else Page.Jobs
            } catch (e: Exception) { error = failure(e) }
        }
    }
    LifecycleResumeEffect(api, page, chat) {
        val visible = chat.takeIf { page == Page.Chats && it.isNotEmpty() }
        visible?.let(AgentVisible::show)
        onPauseOrDispose { visible?.let(AgentVisible::hide) }
    }
    LifecycleResumeEffect(api, page, revision, chat) {
        val load = scope.launch {
            try {
                page.route?.let { extra = api.call(it) }
                do {
                    val fresh = api.state()
                    state = fresh
                    if (page == Page.Chats && chat.isNotEmpty()) {
                        fresh.jobs.filter { it.request.chatId == chat && it.status == "done" && !it.seen }
                            .forEach { api.act(it, "seen") }
                    }
                    if (page != Page.Chats && page != Page.Jobs) break
                    delay(if (fresh.jobs.any { it.active }) 2000L else 30000L)
                } while (isActive)
            } catch (e: Exception) { error = failure(e) }
        }
        onPauseOrDispose { load.cancel() }
    }
    BackHandler(page == Page.Chats && chat.isNotEmpty()) { chat = "" }
    Column(modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        var menu by remember { mutableStateOf(false) }
        TopBar(s(R.string.personal_title), onBack = close, backLabel = s(R.string.personal_close), flat = true) {
            Box {
                IconButton(io.github.ra5on.titanos.ui.theme.TitanIcons.more, s(R.string.personal_sections), { menu = true })
                androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    for (p in Page.entries) androidx.compose.material3.DropdownMenuItem(
                        text = { Text(s(p.label)) }, enabled = !busy,
                        onClick = { page = p; error = 0; menu = false },
                    )
                    androidx.compose.material3.DropdownMenuItem(text = { Text(s(R.string.personal_refresh)) },
                        onClick = { error = 0; revision++; menu = false })
                }
            }
        }
        Actions {
            val tabs = listOf(Page.Chats, Page.Jobs, if (page in listOf(Page.Chats, Page.Jobs)) Page.Tasks else page)
            for (p in tabs) TitanButton(s(p.label), { if (p == Page.Chats) chat = ""; page = p; error = 0 }, enabled = !busy,
                kind = if (p == page) ButtonKind.Primary else ButtonKind.Normal)
        }
        if (error != 0) Panel {
            Label(s(error))
            TitanButton(s(R.string.personal_retry), { error = 0; revision++ })
        }
        val data = state
        val scroll = key(page, chat) { rememberScrollState() }
        val jobs = data?.jobs.orEmpty().filter { page == Page.Jobs || it.request.chatId == chat }.sortedBy { it.created }
        LaunchedEffect(chat, jobs.lastOrNull()?.updated) {
            if (page == Page.Chats && chat.isNotEmpty()) {
                withFrameNanos { }
                scroll.scrollTo(scroll.maxValue)
            }
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (data != null) when (page) {
                Page.Chats, Page.Jobs -> {
                    if (page == Page.Chats && chat.isEmpty()) {
                        if (data.chats.isEmpty()) Panel {
                            Label(s(R.string.personal_new), true)
                            Label(s(R.string.personal_start))
                        }
                        data.chats.sortedByDescending { it.created }.forEach {
                            Card { ListRow(it.title.ifBlank { s(R.string.personal_chat) }, chevron = true,
                                onClick = { if (!busy) chat = it.id }) }
                        }
                    } else {
                        if (page == Page.Chats) TitanButton(s(R.string.personal_new), { chat = ""; draft = "" }, enabled = !busy)
                        if (jobs.isEmpty()) Label(s(R.string.personal_empty))
                        for (job in if (page == Page.Jobs) jobs.asReversed() else jobs) key(job.id) {
                            JobCard(job, !busy) { command { api.act(job, it) } }
                        }
                    }
                }
                else -> if (extra != null || page.route == null) {
                    PersonalTools(page, api, data, extra, command) { page = Page.Jobs }
                }
            }
            if ((data == null || (page.route != null && extra == null)) && error == 0)
                androidx.compose.material3.CircularProgressIndicator(color = Titan.colors.accent)
        }
        if (page == Page.Chats && data != null) {
            if (pdfPath.isNotEmpty()) Actions {
                Label(pdfName)
                TitanButton(s(R.string.personal_remove), { pdfPath = "" }, enabled = !busy)
            }
            Field(draft, { draft = it }, s(R.string.personal_ask), Modifier.fillMaxWidth().heightIn(max = 112.dp), placeholder = s(R.string.personal_ask), enabled = !busy)
            Actions {
                TitanButton(s(R.string.personal_send), {
                    command {
                        val sources = if (pdfPath.isEmpty()) emptyList() else listOf(api.uploadPdf(pdfName, java.io.File(pdfPath)))
                        val result = api.ask(chat, draft.trim(), requestId, sources)
                        pdfPath = ""
                        chat = result.request.chatId
                        draft = ""
                        if (chat.isBlank()) page = Page.Jobs
                    }
                }, kind = ButtonKind.Primary, enabled = !busy && draft.isNotBlank())
                TitanButton(s(R.string.personal_voice), ::dictate, enabled = !busy)
                TitanButton(s(R.string.personal_pdf), { choosePdf.launch(arrayOf("application/pdf")) }, enabled = !busy)
            }
        }
    }
}

@Composable
internal fun JobCard(job: AgentJob, enabled: Boolean, action: (String) -> Unit) {
    Panel {
        Label(job.request.prompt.ifBlank { job.request.tool }, true)
        Label(s(when (job.status) {
            "planned" -> R.string.personal_planned
            "running" -> R.string.personal_running
            "waiting" -> R.string.personal_waiting
            "paused" -> R.string.personal_paused
            "done" -> R.string.personal_done
            "canceled" -> R.string.personal_canceled
            else -> R.string.personal_failed
        }))
        job.preview?.takeIf { job.status == "waiting" }?.let { Label(it.details()) }
        job.result?.let { MarkdownView(it.text.ifBlank { it.title }) }
        if (job.error.isNotBlank()) {
            Label(job.error)
            if ("model" in job.error) Label(s(R.string.personal_configure))
        }
        if (job.active || job.status in setOf("paused", "waiting")) Actions {
            if (job.approvable) TitanButton(s(R.string.personal_approve), { action("approve") }, enabled = enabled)
            if (job.active) TitanButton(s(R.string.personal_pause), { action("pause") }, enabled = enabled)
            if (job.status == "paused") TitanButton(s(R.string.personal_resume), { action("resume") }, enabled = enabled)
            TitanButton(s(R.string.personal_cancel), { action("cancel") }, enabled = enabled)
        }
    }
}

@Composable
private fun PersonalTools(page: Page, api: PersonalAgent, state: PersonalState, extra: JsonElement?, run: Command, jobs: () -> Unit) {
    var text by rememberSaveable(page) { mutableStateOf("") }
    var confirmation by remember(page) { mutableStateOf<Pair<String, suspend () -> Unit>?>(null) }
    confirmation?.let { (label, action) ->
        AlertDialog(onDismissRequest = { confirmation = null }, title = { Label(s(R.string.personal_check)) },
            text = { Label(label) }, confirmButton = {
                TitanButton(s(R.string.personal_check), { confirmation = null; run(action) })
            }, dismissButton = { TitanButton(s(R.string.personal_cancel), { confirmation = null }) })
    }
    when (page) {
        Page.Model -> {
            val model = extra.obj()
            var ready by remember(model) { mutableStateOf<JsonObject?>(null) }
            LaunchedEffect(model) {
                ready = try { api.call(PersonalRoute.Readiness).obj() }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { null }
            }
            ready?.let {
                if (it.str("state") == "ready") Label(it.str("model"), true) else Label(s(R.string.personal_configure))
            }
            var local by remember(model) { mutableStateOf(model.str("local")) }
            Field(local, { local = it }, s(R.string.personal_local))
            Label(model.str("cloud"))
            TitanButton(s(R.string.personal_save), { run {
                api.call(PersonalRoute.SelectModel, buildJsonObject {
                    put("local", local.trim())
                    put("cloud", model.str("cloud"))
                })
            } }, enabled = local != model.str("local"))
        }
        Page.Settings -> {
            val paused = state.settings.bool("paused")
            TitanButton(s(if (paused) R.string.personal_resume else R.string.personal_pause), { run {
                api.call(PersonalRoute.Settings, buildJsonObject { put("paused", !paused) })
            } })
            Label(s(R.string.personal_rights), true)
            val levels = listOf("never", "ask", "auto")
            for (cap in state.capabilities) Panel {
                Label(cap.str("title").ifBlank { cap.str("id") })
                Actions {
                    for (level in levels.take(levels.indexOf(cap.str("ceiling")) + 1)) {
                        val label = s(when (level) { "auto" -> R.string.personal_auto; "ask" -> R.string.personal_prompt; else -> R.string.personal_never })
                        TitanButton(label, {
                            confirmation = Pair(cap.str("id") + " · " + label, suspend {
                                api.call(PersonalRoute.Settings, buildJsonObject {
                                    put("rights", JsonObject(state.settings.o("rights") + (cap.str("id") to JsonPrimitive(level))))
                                })
                                Unit
                            })
                        }, enabled = level != cap.str("effective"))
                    }
                }
            }
        }
        Page.Memory -> {
            Field(text, { text = it }, s(page.label))
            TitanButton(s(R.string.personal_add), { run {
                api.call(PersonalRoute.Remember, buildJsonObject { put("text", text.trim()) })
                text = ""
            } }, enabled = text.isNotBlank())
            for (item in extra.obj().os("entries")) Panel {
                Label(item.str("text"))
                TitanButton(s(R.string.personal_forget), {
                    confirmation = Pair(item.str("text"), suspend { api.call(PersonalRoute.Forget, id = item.str("id")); Unit })
                })
            }
            if (extra.obj().os("entries").isEmpty()) extra.obj().strs("items").forEach { Label(it) }
        }
        Page.Tasks, Page.Skills -> {
            val tasks = page == Page.Tasks
            val items = if (tasks) extra.objs() else extra.obj().os("skills")
            if (tasks) {
                var time by rememberSaveable { mutableStateOf("09:00") }
                Field(text, { text = it }, s(R.string.personal_ask))
                Field(time, { time = it }, s(R.string.personal_daily))
                TitanButton(s(R.string.personal_add), { run {
                    api.call(PersonalRoute.AddTask, buildJsonObject {
                        put("title", text.take(60)); put("prompt", text)
                        putJsonObject("repeat") {
                            put("kind", "days"); put("every", 1); put("start", java.time.LocalDate.now().toString())
                            putJsonArray("times") { add(time) }
                        }
                    })
                    text = ""
                } }, enabled = text.isNotBlank() && time.matches(Regex("([01][0-9]|2[0-3]):[0-5][0-9]")))
            }
            if (items.isEmpty()) Label(s(R.string.personal_empty))
            for (item in items) Panel {
                Label(item.str("title"), true)
                Label(if (tasks) item.str("prompt") else item.strs("steps").joinToString(" · "))
                Actions {
                    val id = item.str("id")
                    TitanButton(s(R.string.personal_run), { run {
                        if (tasks) api.call(PersonalRoute.RunTask, id = id)
                        else api.call(PersonalRoute.RunSkill, buildJsonObject { put("requestId", UUID.randomUUID().toString()) }, id)
                        jobs()
                    } })
                    if (tasks) {
                        val paused = item.bool("paused")
                        TitanButton(s(if (paused) R.string.personal_resume else R.string.personal_pause), { run {
                            api.call(PersonalRoute.UpdateTask, buildJsonObject { put("paused", !paused) }, id)
                        } })
                    }
                }
            }
        }
        else -> Unit
    }
}
