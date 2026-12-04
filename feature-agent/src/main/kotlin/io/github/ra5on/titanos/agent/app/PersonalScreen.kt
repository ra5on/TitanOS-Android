package io.github.ra5on.titanos.agent.app

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.ui.unit.sp
import io.github.ra5on.titanos.ui.theme.TitanIcons as Icons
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
    Approvals(R.string.pa_approvals), Chats(R.string.personal_chat), Jobs(R.string.personal_jobs),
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
    href: String = "", navigate: ((String) -> Unit)? = null,
    legacy: @Composable () -> Unit,
) {
    var current by remember(api) { mutableStateOf<Boolean?>(null) }
    var problem by remember(api) { mutableIntStateOf(0) }
    LaunchedEffect(api, problem) {
        if (problem == 0) try { current = api.supported() } catch (e: Exception) { problem = failure(e) }
    }
    when (current) {
        true -> key(api) {
            // The native sharing flow asks before uploading a file from another app.
            var nativeShare by remember { mutableStateOf(false) }
            if (ask?.failed == true || !ask?.attachments.isNullOrEmpty()) nativeShare = true
            if (api.supportsAutonomy && !nativeShare && workspaceAvailable()) {
                AgentWorkspace(api, modifier, ask, taken, open, opened, settings, jobId, close, href, navigate)
            } else PersonalScreen(api, modifier, ask, taken, open, opened, settings, jobId, close)
        }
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
    var chooseLatest by rememberSaveable { mutableStateOf(ask == null && open == null && jobId == null) }
    var approvals by remember { mutableStateOf(emptyList<AgentApproval>()) }
    var queueLoaded by remember { mutableStateOf(false) }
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
        if (open != null) { chooseLatest = false; page = Page.Chats; chat = open; opened() }
        if (ask != null) {
            chooseLatest = false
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
            chooseLatest = false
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
                    queueLoaded = false
                    state = fresh
                    if (chooseLatest) {
                        chooseLatest = false
                        chat = fresh.history().firstOrNull()?.first?.id.orEmpty()
                    }
                    if (api.supportsAutonomy) {
                        approvals = api.approvals()
                        queueLoaded = true
                    }
                    if (page == Page.Chats && chat.isNotEmpty()) {
                        fresh.jobs.filter { it.request.chatId == chat && it.status == "done" && !it.seen }
                            .forEach { api.act(it, "seen") }
                    }
                    if (page != Page.Chats && page != Page.Jobs && page != Page.Approvals) break
                    delay(if (fresh.jobs.any { it.active }) 2000L else 30000L)
                } while (isActive)
            } catch (e: Exception) { error = failure(e) }
        }
        onPauseOrDispose { load.cancel() }
    }
    val c = Titan.colors
    val base = if (c.dark) Color(0xFF101621) else Color(0xFFF9FAFD)
    val surface = if (c.dark) Color(0xFF1C2635) else Color(0xFFEAF0F8)
    val data = state
    var drawer by rememberSaveable { mutableStateOf(false) }
    var stopDialog by remember { mutableStateOf<Boolean?>(null) }
    var model by remember { mutableStateOf<JsonObject?>(null) }
    LaunchedEffect(api, page) {
        if (api.supportsAutonomy) try { model = api.call(PersonalRoute.Readiness).obj() }
        catch (e: Exception) { if (e is CancellationException) throw e; model = null }
    }
    val ready = model?.str("state") == "ready"
    val halted = data?.settings?.get("kill") is JsonObject
    fun select(id: String) {
        if (!busy) {
            if (chat != id) { draft = ""; pdfPath = "" }
            chat = id; chooseLatest = false; drawer = false; page = Page.Chats; error = 0
        }
    }
    BackHandler(drawer || (page != Page.Chats && !settings)) {
        if (drawer) drawer = false else page = Page.Chats
    }
    Box(modifier.fillMaxSize().background(base).safeDrawingPadding().imePadding()) {
    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box {
                Round(Icons.menu, s(R.string.pa_history), surface) { drawer = true }
                if (approvals.isNotEmpty()) Box(Modifier.align(Alignment.TopEnd).size(18.dp).background(Color(0xFFFFBF61), CircleShape), contentAlignment = Alignment.Center) {
                    Text(approvals.size.toString(), color = Color.Black, fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                val title = if (page == Page.Chats) data?.chats?.find { it.id == chat }?.title ?: s(R.string.pa_agent) else s(page.label)
                Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.text)
                if (api.supportsAutonomy) Row(Modifier.clickable { page = Page.Model }, verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(6.dp).background(if (ready) Color(0xFF49DBA4) else c.muted, CircleShape))
                    Spacer(Modifier.width(5.dp))
                    Text(if (ready) model?.str("model").orEmpty().ifBlank { s(R.string.pa_ready) } else s(R.string.pa_no_model),
                        fontSize = 12.sp, lineHeight = 16.sp, color = c.muted)
                }
            }
            if (api.supportsAutonomy && data != null) Round(if (halted) Icons.play else Icons.stop, s(if (halted) R.string.pa_lift else R.string.pa_kill), surface, c.warnText) { stopDialog = halted }
            Round(Icons.edit, s(R.string.personal_new), surface) { select("") }
        }
        if (error != 0) Panel {
            Label(s(error))
            TitanButton(s(R.string.personal_retry), { error = 0; revision++ })
        }
        val scroll = key(page, chat) { rememberScrollState() }
        val jobs = data?.jobs.orEmpty().filter { page == Page.Jobs || it.request.chatId == chat }.sortedBy { instant(it.created) }
        LaunchedEffect(page, chat, jobs.lastOrNull()?.updated) {
            if (page == Page.Chats && chat.isNotEmpty()) {
                withFrameNanos { }
                scroll.scrollTo(scroll.maxValue)
            }
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (data != null) when (page) {
                Page.Approvals -> {
                    if (approvals.isEmpty() && error == 0) Label(s(R.string.pa_noapprovals))
                    approvals.forEach { item -> ApprovalPanel(item, api, surface, command) }
                }
                Page.Chats, Page.Jobs -> {
                    if (page == Page.Chats && chat.isEmpty()) {
                        Column(Modifier.fillMaxWidth().padding(top = 64.dp, bottom = 36.dp), horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(24.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                for (a in listOf(.55f, 1f, .75f)) Box(Modifier.size(17.dp).background(c.accent.copy(alpha = a), CircleShape))
                            }
                            Text(s(R.string.pa_hello), style = TitanType.big, color = c.text, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                        for ((icon, id) in listOf(Icons.mail to R.string.pa_suggestion1, Icons.shield to R.string.pa_suggestion2)) {
                            val text = s(id)
                            MenuLine(icon, text, surface) { draft = text }
                        }
                        if (approvals.isNotEmpty()) MenuLine(Icons.lock, s(R.string.pa_approvals) + "  ·  " + approvals.size, surface) { page = Page.Approvals }
                    } else {
                        if (jobs.isEmpty()) Label(s(R.string.personal_empty))
                        var previousDay = ""
                        for (job in if (page == Page.Jobs) jobs.asReversed() else jobs) key(job.id) {
                            val day = prettyDate(job.created)
                            if (day != previousDay) {
                                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Small(day) }
                                previousDay = day
                            }
                            val approval = approvals.find { it.jobId == job.id }
                            when {
                                approval != null -> ApprovalPanel(approval, api, surface, command)
                                page == Page.Chats && job.status == "done" && job.request.prompt.isNotBlank() -> {
                                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                                        Text(job.request.prompt, modifier = Modifier.widthIn(max = 330.dp)
                                            .background(c.accent, RoundedCornerShape(20.dp, 20.dp, 5.dp, 20.dp))
                                            .padding(horizontal = 16.dp, vertical = 11.dp), fontSize = 16.sp, lineHeight = 22.sp, color = c.onAccent)
                                    }
                                    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                            Box(Modifier.size(29.dp).background(surface, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                                                Icon(Icons.sparkle, null, Modifier.size(19.dp), tint = c.accent)
                                            }
                                            Text(s(R.string.pa_agent), color = c.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                            Small(timeOf(job.updated))
                                        }
                                        job.result?.let { MarkdownView(it.text.ifBlank { it.title }) }
                                    }
                                }
                                else -> JobCard(job, !busy && (!api.supportsAutonomy || queueLoaded)) { command { api.act(job, it) } }
                            }
                        }
                    }
                }
                else -> if (extra != null || page.route == null) {
                    PersonalTools(page, api, data, extra, command) { page = Page.Jobs }
                }
            }
            if ((data == null || (page.route != null && extra == null)) && error == 0)
                androidx.compose.material3.CircularProgressIndicator(color = c.accent)
        }
        if (page == Page.Chats && data != null) {
            if (pdfPath.isNotEmpty()) Actions {
                Label(pdfName)
                TitanButton(s(R.string.personal_remove), { pdfPath = "" }, enabled = !busy)
            }
            Row(Modifier.fillMaxWidth().background(surface, RoundedCornerShape(28.dp)).padding(6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                IconButton(Icons.plus, s(R.string.personal_pdf), { if (!busy) choosePdf.launch(arrayOf("application/pdf")) })
                Entry(draft, { draft = it }, s(R.string.pa_message), Modifier.weight(1f), !busy)
                IconButton(Icons.mic, s(R.string.personal_voice), { if (!busy) dictate() })
                val canSend = !busy && draft.isNotBlank()
                Round(Icons.up, s(R.string.personal_send), if (canSend) c.accent else c.muted.copy(alpha = .16f), if (canSend) c.onAccent else c.muted) {
                    if (canSend) command {
                        val sources = if (pdfPath.isEmpty()) emptyList() else listOf(api.uploadPdf(pdfName, java.io.File(pdfPath)))
                        val result = api.ask(chat, draft.trim(), requestId, sources)
                        pdfPath = ""; chat = result.request.chatId; draft = ""
                        if (chat.isBlank()) page = Page.Jobs
                    }
                }
            }
        }
    }
    if (drawer) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .65f)).clickable { drawer = false })
        Column(Modifier.fillMaxHeight().fillMaxWidth(.90f).background(base, RoundedCornerShape(topEnd = 22.dp, bottomEnd = 22.dp))
            .padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.sparkle, null, Modifier.size(23.dp), tint = c.accent)
                Text(s(R.string.pa_agent), Modifier.weight(1f).padding(start = 10.dp), fontSize = 21.sp, fontWeight = FontWeight.Bold, color = c.text)
                IconButton(Icons.edit, s(R.string.personal_new), { select("") })
                IconButton(Icons.x, s(R.string.personal_close), { drawer = false })
            }
            var tools by remember { mutableStateOf(false) }
            Column(Modifier.background(surface, RoundedCornerShape(18.dp))) {
                val pages = listOf(Page.Jobs to Icons.archive, Page.Tasks to Icons.cal, Page.Approvals to Icons.lock, Page.Settings to Icons.gear)
                for ((p, icon) in pages) if (p != Page.Approvals || api.supportsAutonomy) {
                    MenuLine(icon, s(p.label), Color.Transparent, if (p == Page.Approvals) approvals.size else 0) { page = p; drawer = false }
                }
                MenuLine(Icons.more, s(R.string.pa_more), Color.Transparent) { tools = !tools }
                if (tools) {
                    for (p in listOf(Page.Memory, Page.Skills, Page.Model)) MenuLine(Icons.chev, s(p.label), Color.Transparent) { page = p; drawer = false }
                    if (close != null) MenuLine(Icons.back, s(R.string.personal_close), Color.Transparent, click = close)
                }
            }
            Text(s(R.string.personal_chat), Modifier.padding(top = 12.dp), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = c.text)
            var query by remember { mutableStateOf("") }
            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).background(surface, RoundedCornerShape(18.dp)).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.search, null, Modifier.size(18.dp), tint = c.muted)
                Entry(query, { query = it }, s(R.string.pa_search), Modifier.weight(1f))
            }
            if (data != null) for ((thread, latest) in data.history()) {
                val text = latest?.result?.text.orEmpty().replace("**","").replace('\n',' ')
                if (query.isBlank() || thread.title.contains(query, true) || text.contains(query, true)) {
                    val whenAt = latest?.created ?: thread.created
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .background(if (thread.id == chat) c.accent.copy(alpha = .14f) else Color.Transparent)
                        .clickable { select(thread.id) }.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(thread.title, Modifier.weight(1f), color = c.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Small(if (prettyDate(whenAt) == s(R.string.pa_today)) timeOf(whenAt) else prettyDate(whenAt))
                        }
                        Small(text)
                    }
                }
            }
        }
    }
    }
    stopDialog?.let { lift ->
        val title = s(if (lift) R.string.pa_lift else R.string.pa_kill)
        AlertDialog(onDismissRequest = { stopDialog = null }, title = { Label(title) },
            text = { Label(s(if (lift) R.string.pa_lift_hint else R.string.pa_kill_hint)) },
            confirmButton = { TitanButton(title, { stopDialog = null; command {
                if (lift) api.call(PersonalRoute.Resume, buildJsonObject { put("all", false) }) else api.call(PersonalRoute.Halt)
            } }) }, dismissButton = { TitanButton(s(R.string.personal_cancel), { stopDialog = null }) })
    }
}

private fun instant(at: String) = runCatching { java.time.Instant.parse(at) }.getOrNull()
private fun local(at: String) = instant(at)?.atZone(java.time.ZoneId.systemDefault())
private fun timeOf(at: String) = local(at)?.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")).orEmpty()
@Composable private fun prettyDate(at: String): String = when (val day = local(at)?.toLocalDate()) {
    null -> ""
    java.time.LocalDate.now() -> s(R.string.pa_today)
    java.time.LocalDate.now().minusDays(1) -> s(R.string.pa_yesterday)
    else -> day.format(java.time.format.DateTimeFormatter.ofPattern("d. MMM"))
}
private fun PersonalState.history(): List<Pair<AgentConversation, AgentJob?>> {
    val byChat = jobs.groupBy { it.request.chatId }
    return chats.map { it to byChat[it.id]?.maxByOrNull { j -> instant(j.created) ?: java.time.Instant.MIN } }
        .sortedByDescending { (chat, last) -> instant(last?.created ?: chat.created) }
}

@Composable private fun Small(text: String) {
    Text(text, fontSize = 13.sp, color = Titan.colors.muted, lineHeight = 18.sp)
}

@Composable private fun Round(icon: ImageVector, label: String, bg: Color, tint: Color = Titan.colors.text, click: () -> Unit) {
    Box(Modifier.background(bg, CircleShape)) { IconButton(icon, label, click, 21.dp, tint) }
}

@Composable private fun Entry(text: String, onEdit: (String) -> Unit, hint: String, modifier: Modifier, enabled: Boolean = true) {
    BasicTextField(text, onEdit, modifier.heightIn(max = 128.dp), enabled = enabled,
        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 16.sp, color = Titan.colors.text),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(Titan.colors.accent),
        decorationBox = { input -> Box { if (text.isEmpty()) Small(hint); input() } })
}

@Composable private fun MenuLine(icon: ImageVector, label: String, surface: Color, count: Int = 0, click: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(16.dp)).background(surface)
        .clickable(onClick = click).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, null, Modifier.size(20.dp), tint = Titan.colors.accent)
        Text(label, Modifier.weight(1f), color = Titan.colors.text, fontSize = 15.sp)
        if (count > 0) Text(count.toString(), color = Titan.colors.warnText)
        Icon(Icons.chev, null, Modifier.size(15.dp), tint = Titan.colors.muted)
    }
}

@Composable private fun ApprovalDetails(preview: JobContent, title: String) {
    val data = preview.data as? JsonObject
    val args = data?.get("args") as? JsonObject
    if (data == null || data.str("tool") != "mail_send" || args == null) {
        Label(if (preview.title == title) preview.copy(title = "").details() else preview.details())
        return
    }
    fun display(value: JsonElement): String = when (value) {
        is JsonPrimitive -> value.content
        is JsonArray -> value.joinToString(", ") { (it as? JsonPrimitive)?.content ?: it.toString() }
        else -> value.toString()
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Some responses carry the sender only in the server summary.
        val sender = preview.text.substringAfter("Mail senden von ", "").substringBefore(";")
        if (sender.isEmpty()) Label(preview.text)
        val fields = listOf("from" to s(R.string.pa_sender), "to" to s(R.string.pa_to), "cc" to "Cc",
            "bcc" to "Bcc", "subject" to s(R.string.pa_subject))
        for ((key, label) in fields) {
            val value = args[key]?.let(::display) ?: if (key == "from") sender else ""
            if (value.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(label, Modifier.widthIn(min = 58.dp), fontSize = 14.sp, color = Titan.colors.muted)
                Text(value, fontSize = 15.sp, color = Titan.colors.text)
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Titan.colors.border))
        Label(args.str("text"))
        for ((key, value) in args) if (key != "text" && fields.none { it.first == key }) Label(key + " · " + display(value))
        for ((key, value) in data) if (key !in setOf("tool", "args", "warn")) Label(key + " · " + display(value))
        preview.sources?.takeIf { it.isNotEmpty() }?.let { Label(display(it)) }
        val warn = data["warn"]?.let(::display)
        if (!warn.isNullOrBlank()) Row(Modifier.fillMaxWidth().background(Titan.colors.warnBg, RoundedCornerShape(12.dp)).padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.warn, null, Modifier.size(18.dp), tint = Titan.colors.warnText)
            Text(s(R.string.pa_check_recipient) + "\n" + warn, fontSize = 14.sp, lineHeight = 20.sp, color = Titan.colors.warnText)
        }
    }
}

@Composable private fun ApprovalPanel(item: AgentApproval, api: PersonalAgent, surface: Color, run: Command) {
    var decision by remember(item) { mutableStateOf<Boolean?>(null) }
    val preview = item.job?.preview
    Column(Modifier.fillMaxWidth().background(surface, RoundedCornerShape(20.dp)).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.lock, null, Modifier.size(17.dp), tint = Titan.colors.warnText)
            Text(s(if (item.sensitive) R.string.pa_sensitive else R.string.personal_waiting), color = Titan.colors.warnText, fontSize = 14.sp)
        }
        Label(item.title, true)
        if (item.taskTitle.isNotBlank()) Small(item.taskTitle)
        if (preview != null) ApprovalDetails(preview, item.title) else Label(s(R.string.pa_hidden))
        Small(s(R.string.pa_expiry, prettyDate(item.expires) + " · " + timeOf(item.expires)))
        Actions {
            TitanButton(s(R.string.pa_decline), { decision = false })
            TitanButton(s(R.string.personal_approve), { decision = true }, enabled = item.canApprove(), kind = ButtonKind.Primary)
        }
    }
    decision?.let { approve ->
        var reason by remember { mutableStateOf("") }
        val label = s(if (approve) R.string.personal_approve else R.string.pa_decline)
        AlertDialog(onDismissRequest = { decision = null }, title = { Label(item.title) },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                if (preview != null) ApprovalDetails(preview, item.title)
                if (!approve) Field(reason, { reason = it }, s(R.string.pa_reason))
            } }, confirmButton = { TitanButton(label, { decision = null; run { api.decide(item, approve, reason) } }) },
            dismissButton = { TitanButton(s(R.string.personal_cancel), { decision = null }) })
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
