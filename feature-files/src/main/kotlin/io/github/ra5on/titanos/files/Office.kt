package io.github.ra5on.titanos.files

import io.github.ra5on.titanos.ui.components.ProtectWindow
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.ra5on.titanos.net.PinnedOrigin
import io.github.ra5on.titanos.net.PinnedWebProxy
import io.github.ra5on.titanos.net.PinnedWebViewClient
import io.github.ra5on.titanos.net.SessionInterceptor
import io.github.ra5on.titanos.net.intercept
import io.github.ra5on.titanos.ui.R as UiR
import io.github.ra5on.titanos.ui.components.ButtonKind
import io.github.ra5on.titanos.ui.components.ConfirmDialog
import io.github.ra5on.titanos.ui.components.DialogAction
import io.github.ra5on.titanos.ui.components.IconButton
import io.github.ra5on.titanos.ui.components.Problem
import io.github.ra5on.titanos.ui.components.TextInput
import io.github.ra5on.titanos.ui.components.TitanButton
import io.github.ra5on.titanos.ui.components.TopBar
import io.github.ra5on.titanos.ui.theme.Titan
import io.github.ra5on.titanos.ui.theme.TitanIcons
import io.github.ra5on.titanos.ui.theme.TitanType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayInputStream

/** Welches Office-Programm eine Datei öffnet (wie chosenApp in protocol.ts). */
object OfficeChoice {
    /** Unknown file kinds may still have a trusted handler in the current NAS catalog. */
    fun useCatalog(name: String, settings: FilesSettings): Boolean = when (Kinds.of(name)) {
        FileKind.Office, FileKind.Other -> settings.officeDefault
        FileKind.Pdf -> settings.pdfInOffice
        else -> false
    }

    fun appsFor(ext: String, apps: List<WebApp>): List<WebApp> = apps.filter { it.ready && it.trusted == true && ext in it.types }

    /** Die Wahl des Kontos, sonst die Vorgabe des Katalogs, sonst das erste passende Programm; null: TitanOS selbst. */
    fun chosen(name: String, apps: List<WebApp>, prefs: Map<String, String>, titanosShows: Boolean): WebApp? {
        val ext = Kinds.ext(name)
        if (ext.isEmpty()) return null
        val fit = appsFor(ext, apps)
        val own = prefs[ext]
        if (own == "editor") return null
        fit.firstOrNull { "webapp:${it.id}" == own }?.let { return it }
        return fit.firstOrNull { it.isDefault } ?: if (titanosShows) null else fit.firstOrNull()
    }

    /** Für „In … öffnen“: auch wenn die App die Datei selbst zeigt (PDF, Text). */
    fun any(name: String, apps: List<WebApp>, prefs: Map<String, String>): WebApp? =
        chosen(name, apps, prefs, titanosShows = false)
}

/** External browsers receive only the program URL. Files and the NAS session stay in this app. */
internal fun browserProgram(origin: PinnedOrigin, app: WebApp): okhttp3.HttpUrl? {
    if (!app.ready || app.trusted != true || origin.base.scheme != "https") return null
    return app.url?.let(origin.base::resolve)?.takeIf(origin::owns)
}

/**
 * Wo die WebView das NAS erreicht: der über die gepinnte Verbindung gewählte
 * Ursprung und ein Client mit Pin und Sitzung der App. Alles, was die WebView
 * vom NAS braucht, holt die App über diesen Client (GET über den Proxy, das
 * Speichern über die Brücke); die WebView selbst verbindet sich nicht mit dem
 * NAS und bekommt keinen Sitzungs-Cookie.
 */
class OfficeHost(val pinned: PinnedOrigin, val client: OkHttpClient) {
    val origin: String get() = pinned.origin

    companion object {
        /** Die erste Adresse, die über die gepinnte Verbindung antwortet; Tunnel, dann Heimnetz zuerst (wie NasConnection). */
        suspend fun resolve(access: FilesAccess): OfficeHost? = withContext(Dispatchers.IO) {
            val pinned = PinnedOrigin.resolve(access.shared, access.pairing) ?: return@withContext null
            OfficeHost(pinned, pinned.client.newBuilder().addInterceptor(SessionInterceptor(access.sessions, pinned.client, pinned.base)).build())
        }
    }
}

/** Eine Datei aus einer anderen App („Öffnen mit“), nicht vom NAS. */
data class LocalDoc(val uri: Uri, val name: String, val writable: Boolean)

/** Eine offene Frage der Seite an die App. */
data class OfficeAsk(val kind: String, val name: String, val id: Int)

private const val HOST_PATH = "/__titanos_app/office.html"
private val ALLOWED_API = listOf("/api/v1/files/", "/api/v1/webapps", "/api/v1/preferences", "/api/v1/session")

/**
 * Ein Office-Programm von TitanOS (T-Word, T-Exel, T-PDF, T-Deck …) in einer
 * WebView mit der Sitzung der App. Nur die Seiten des NAS unter /webapps/ und
 * die Dateirouten; das Zertifikat wird wie in core-net am SPKI-Pin geprüft.
 * Die Rahmenseite (assets/titanos-office.html) liegt unter dem Ursprung des
 * NAS, damit das Programm wie im Web eingebettet läuft.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun OfficeScreen(model: FilesModel, app: WebApp, location: Location, name: String?, onClose: () -> Unit, local: LocalDoc? = null) {
    val access = model.access ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var host by remember { mutableStateOf<OfficeHost?>(null) }
    var failed by remember { mutableStateOf<String?>(null) }
    var dirty by remember { mutableStateOf(false) }
    var graphicsFailed by remember(app, access) { mutableStateOf(false) }
    var askClose by remember { mutableStateOf(false) }
    var ask by remember { mutableStateOf<OfficeAsk?>(null) }
    var askName by remember { mutableStateOf("") }
    var current by remember { mutableStateOf(name) }
    var notice by remember { mutableStateOf<String?>(null) }
    var web by remember { mutableStateOf<WebView?>(null) }
    val accessRule = remember(location, local, name) { OfficeRule(location.root.id, if (local == null) name?.let(location::full) else null, location.root.writable && local == null) }
    val main = remember { Handler(Looper.getMainLooper()) }
    val texts = OfficeTexts(
        certificate = stringResource(R.string.office_certificate),
        unreachable = stringResource(R.string.office_unreachable),
        saved = stringResource(R.string.office_saved),
        keptOnPhone = stringResource(R.string.office_kept_phone),
        copyWord = stringResource(R.string.office_copy_word),
    )
    val errorText = stringResource(R.string.office_error)
    val graphicsText = stringResource(R.string.office_graphics_unavailable, app.name)
    val readOnlyText = stringResource(R.string.office_readonly_error)
    fun answer(id: Int, value: String?) {
        val js = "window.titanAnswer($id, ${if (value == null) "null" else JsonPrimitive(value)})"
        web?.evaluateJavascript(js, null)
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        scope.launch {
            val files = withContext(Dispatchers.IO) { uris.mapNotNull { readPicked(context, it) } }
            val json = buildJsonArray { files.forEach { (n, b) -> add(buildJsonObject { put("name", n); put("data", Base64.encodeToString(b, Base64.NO_WRAP)) }) } }
            web?.evaluateJavascript("window.titanPicked($json)", null)
        }
    }
    LaunchedEffect(Unit) {
        try {
            model.files?.webapps() // sorgt für eine frische Sitzung
            host = OfficeHost.resolve(access) ?: run { failed = texts.unreachable; null }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = texts.unreachable
        }
    }
    ProtectWindow(dirty)
    val close = { if (dirty) askClose = true else onClose() }
    BackHandler(onBack = close)
    val c = Titan.colors
    Box(Modifier.fillMaxSize().background(c.bg)) {
        Column(Modifier.fillMaxSize().imePadding()) {
            Box(Modifier.statusBarsPadding()) {
                TopBar(
                    current ?: app.name,
                    onBack = close,
                    backLabel = stringResource(UiR.string.ui_back),
                    actions = {
                        Text(app.name, style = TitanType.small, color = c.muted)
                        if (app.types.isNotEmpty()) IconButton(TitanIcons.check, stringResource(R.string.edit_save), { web?.evaluateJavascript("window.titanCommand('save')", null) })
                        if (app.types.isNotEmpty()) IconButton(TitanIcons.download, stringResource(R.string.office_save_as), { web?.evaluateJavascript("window.titanCommand('save-as')", null) })
                    },
                )
            }
            failed?.let { Problem(it, Modifier.padding(16.dp)) }
            notice?.let { Text(it, style = TitanType.small, color = c.muted, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) }
            val h = host
            if (h != null && failed == null) {
                if (graphicsFailed) {
                    browserProgram(h.pinned, app)?.let { url ->
                        TitanButton(stringResource(R.string.office_home_browser), {
                            if (model.resumeAccess?.api?.mediaScope != access.api.mediaScope) {
                                notice = texts.unreachable
                            } else try {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url.toString())).addCategory(Intent.CATEGORY_BROWSABLE))
                            } catch (_: ActivityNotFoundException) {
                                notice = texts.unreachable
                            }
                        }, Modifier.padding(horizontal = 16.dp))
                    }
                }
                val bridge = remember(h) {
                    OfficeBridge(
                        config = officeConfig(app, location, name, model.userName.orEmpty(), texts.copyWord, local,
                            blankWorkbook = if (local == null && name == null && app.opensBlankWorkbook) {
                                context.resources.openRawResource(R.raw.blank_workbook).use { Base64.encodeToString(it.readBytes(), Base64.NO_WRAP) }
                            } else null),
                        readLocal = { local?.let { l -> Base64.encodeToString(context.contentResolver.openInputStream(l.uri)!!.let { FilesApi.readLimited(it, LOCAL_LIMIT) }, Base64.NO_WRAP) }.orEmpty() },
                        writeLocal = { b64 ->
                            val l = local
                            if (l == null || !l.writable) "readonly"
                            else writeLocalFile(context.contentResolver, l.uri, b64)
                        },
                        // Die Sitzung setzt der Client der App selbst (und erneuert sie bei 401); hier nur auffrischen.
                        renew = { runBlocking { runCatching { model.files?.webapps() } } },
                        put = { target, b64 -> officePut(h, target, b64, accessRule) },
                        onAsk = { a -> main.post { askName = a.name; ask = a } },
                        onDirty = { d -> main.post { dirty = d } },
                        onError = { kind, code -> main.post {
                            graphicsFailed = kind == "graphics"
                            notice = when {
                                kind == "graphics" -> graphicsText
                                code == "read_only_share" -> readOnlyText
                                else -> String.format(errorText, kind, code)
                            }
                        } },
                        onOpened = { main.post {
                            graphicsFailed = false
                            if (local == null && name != null && model.resumeAccess?.api?.mediaScope == access.api.mediaScope) {
                                Recents.add(context, access.api.mediaScope, location.root.id, location.full(name))
                            }
                        } },
                        onSaved = { path -> main.post {
                            notice = texts.saved
                            current = path.substringAfterLast('/')
                            dirty = false
                            if (local == null && model.resumeAccess?.api?.mediaScope == access.api.mediaScope) {
                                Recents.add(context, access.api.mediaScope, location.root.id, path)
                            }
                            scope.launch { model.reload() }
                        } },
                        onPick = { accept, _ -> main.post { pick.launch(acceptTypes(accept)) } },
                        onKeep = { n, b64 ->
                            val ok = accessRule.consumeExport(n) && runCatching { keepOnPhone(context, n, Base64.decode(b64, Base64.DEFAULT)) }.isSuccess
                            main.post { notice = if (ok) texts.keptOnPhone else String.format(errorText, "phone", "") }
                        },
                    )
                }
                val swClient = remember(h) { arrayOfNulls<OfficeClient>(1) }
                AndroidView(
                    factory = { ctx ->
                        if ((ctx.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) WebView.setWebContentsDebuggingEnabled(true)
                        WebView(ctx).apply {
                            // Ohne volle Höhe misst die WebView den Inhalt (wrap_content): die Seite wäre 0 px hoch.
                            layoutParams = android.view.ViewGroup.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.mediaPlaybackRequiresUserGesture = true
                            settings.setSupportMultipleWindows(false)
                            settings.javaScriptCanOpenWindowsAutomatically = false
                            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
                                failed = ctx.getString(R.string.office_update_webview)
                                return@apply
                            }
                            WebViewCompat.addWebMessageListener(this, "TitanOffice", setOf(h.origin)) { view, message, source, top, reply ->
                                if (top && h.pinned.owns(source.toString()) && view.url == h.origin + HOST_PATH &&
                                    message.type == androidx.webkit.WebMessageCompat.TYPE_STRING) {
                                    val raw = message.data.orEmpty()
                                    if (raw.length <= MAX_MESSAGE) scope.launch {
                                        val response = withContext(Dispatchers.IO) { bridge.dispatch(raw) }
                                        if (web === view && view.url == h.origin + HOST_PATH) reply.postMessage(response)
                                    }
                                }
                            }
                            // Der Client des Service Workers gilt prozessweit: nur der Application-Kontext, keine Activity festhalten.
                            val client = OfficeClient(ctx.applicationContext, h, accessRule) { failed = texts.certificate; stopLoading() }
                            // Ein Service Worker käme sonst am WebViewClient vorbei; /sw.js ist ohnehin gesperrt.
                            swClient[0] = client
                            OfficeServiceWorkers.attach(client)
                            webViewClient = client
                            webChromeClient = object : android.webkit.WebChromeClient() {
                                override fun onConsoleMessage(m: android.webkit.ConsoleMessage): Boolean {
                                    // Nur in Testfassungen: Meldungen der Programme können Inhalte nennen.
                                    if ((ctx.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
                                        android.util.Log.i("TitanOS", "Office: ${m.message()} (${m.sourceId()}:${m.lineNumber()})")
                                    }
                                    return true
                                }
                            }
                            loadUrl(h.origin + HOST_PATH)
                            web = this
                        }
                    },
                    modifier = Modifier.fillMaxWidth().weight(1f).navigationBarsPadding(),
                )
                DisposableEffect(h) { onDispose {
                    accessRule.close()
                    swClient[0]?.let { OfficeServiceWorkers.detach(it) }
                    swClient[0] = null
                    web?.stopLoading()
                    web?.destroy()
                    web = null
                } }
            } else if (failed == null) {
                Text(stringResource(UiR.string.ui_loading), style = TitanType.body, color = c.muted, modifier = Modifier.padding(16.dp))
            } else {
                TitanButton(stringResource(UiR.string.ui_close), onClose, Modifier.padding(16.dp), kind = ButtonKind.Normal)
            }
        }
        if (askClose) {
            ConfirmDialog(
                title = stringResource(R.string.edit_discard_title),
                text = stringResource(R.string.office_discard_text),
                actions = listOf(
                    DialogAction(stringResource(R.string.edit_discard), danger = true) { askClose = false; onClose() },
                    DialogAction(stringResource(R.string.edit_continue)) { askClose = false },
                ),
                onDismiss = { askClose = false },
            )
        }
        ask?.let { a ->
            val done = { v: String? ->
                ask = null
                val selected = when (a.kind) {
                    "created" -> if (v == "nas") a.name else null
                    "exists" -> if (v == "replace") a.name else v?.removePrefix("name:")
                    "saveas" -> v
                    else -> null
                }
                if (selected != null && validOfficeName(selected) && local == null) {
                    accessRule.confirm(location.full(selected), a.kind == "exists" && v == "replace")
                }
                if (v == "phone" && a.kind == "created" && validOfficeName(a.name)) accessRule.export(a.name)
                answer(a.id, v)
            }
            when (a.kind) {
                "conflict" -> ConfirmDialog(
                    title = stringResource(R.string.office_conflict_title),
                    text = stringResource(R.string.office_conflict_text, a.name),
                    actions = listOf(
                        DialogAction(stringResource(R.string.edit_overwrite), danger = true) { done("overwrite") },
                        DialogAction(stringResource(R.string.office_save_copy)) { done("copy") },
                        DialogAction(stringResource(UiR.string.ui_cancel)) { done(null) },
                    ),
                    onDismiss = { done(null) },
                )
                "created" -> ConfirmDialog(
                    title = stringResource(R.string.office_created_title, a.name),
                    text = stringResource(R.string.office_created_text),
                    actions = listOf(
                        DialogAction(stringResource(R.string.office_keep_nas)) { done("nas") },
                        DialogAction(stringResource(R.string.office_keep_phone)) { done("phone") },
                        DialogAction(stringResource(UiR.string.ui_cancel)) { done(null) },
                    ),
                    onDismiss = { done(null) },
                )
                "exists" -> ConfirmDialog(
                    title = stringResource(R.string.office_exists_title, a.name),
                    text = stringResource(R.string.office_exists_text),
                    actions = listOf(
                        DialogAction(stringResource(R.string.paste_replace), danger = true) { done("replace") },
                        DialogAction(stringResource(R.string.office_other_name)) { done("name:" + otherName(askName)) },
                        DialogAction(stringResource(UiR.string.ui_cancel)) { done(null) },
                    ),
                    onDismiss = { done(null) },
                )
                else -> ConfirmDialog(
                    title = stringResource(R.string.office_save_as),
                    text = stringResource(R.string.office_save_as_text, location.place),
                    actions = listOf(
                        DialogAction(stringResource(UiR.string.ui_cancel)) { done(null) },
                        DialogAction(stringResource(R.string.edit_save)) { if (askName.isNotBlank() && '/' !in askName) done(askName.trim()) },
                    ),
                    onDismiss = { done(null) },
                ) {
                    TextInput(askName, { askName = it }, stringResource(R.string.url_name), placeholder = a.name)
                    Box(Modifier.padding(bottom = 12.dp))
                }
            }
        }
    }
}

/** „Angebot.docx“ → „Angebot (2).docx“ für „Anderer Name“. */
/**
 * Schreibt den Stand des Editors in die Datei am Handy: erst dekodieren, dann
 * öffnen. „wt“ leert die Datei beim Öffnen; scheiterte das Dekodieren erst
 * danach, war sie leer.
 */
internal fun writeLocalFile(resolver: android.content.ContentResolver, uri: android.net.Uri, b64: String): String = runCatching {
    val bytes = Base64.decode(b64, Base64.DEFAULT)
    resolver.openOutputStream(uri, "wt")!!.use { it.write(bytes) }
}.fold({ "ok" }, { "error" })

internal fun otherName(name: String): String {
    val dot = name.lastIndexOf('.')
    val stem = if (dot > 0) name.substring(0, dot) else name
    val ext = if (dot > 0) name.substring(dot) else ""
    val m = Regex("^(.*) \\((\\d+)\\)$").find(stem)
    return if (m != null) "${m.groupValues[1]} (${m.groupValues[2].toInt() + 1})$ext" else "$stem (2)$ext"
}

private data class OfficeTexts(val certificate: String, val unreachable: String, val saved: String, val keptOnPhone: String, val copyWord: String)

/** Was die Rahmenseite beim Start bekommt (wie appSrc in protocol.ts). */
internal fun officeConfig(app: WebApp, location: Location, name: String?, author: String, copyWord: String, local: LocalDoc? = null, blankWorkbook: String? = null): String {
    val src = app.url!!.trimEnd('/') + "/?" + listOf("author" to author, "bridge" to app.bridge, "app" to app.id)
        .joinToString("&") { (k, v) -> k + "=" + java.net.URLEncoder.encode(v, "UTF-8").replace("+", "%20") }
    return buildJsonObject {
        put("src", src)
        put("wordRendererFallback", app.id == "t-word" && app.trusted == true)
        put("root", location.root.id)
        put("dir", location.path)
        put("path", name?.let { location.full(it) })
        put("bridge", app.bridge)
        put("startNew", app.startNew == true)
        put("copyWord", copyWord)
        put("local", local != null)
        put("name", local?.name ?: name)
        put("writable", local?.writable ?: location.root.writable)
        blankWorkbook?.let { put("blankWorkbook", it) }
        put("types", buildJsonArray { app.types.forEach { add(JsonPrimitive(it)) } })
    }.toString()
}

/**
 * Speichern aus der Rahmenseite (`PUT /api/v1/files/content?…`) über den
 * gepinnten Client der App: `WebResourceRequest` gibt den Inhalt einer
 * Anfrage nicht heraus, über die WebView ginge das Dokument samt Sitzung an
 * jedes Gerät mit einem öffentlich gültigen Zertifikat für den Namen.
 * Liefert `{"status":…,"body":"…"}` für die Rahmenseite.
 */
internal fun officePut(host: OfficeHost, target: String, b64: String, rule: OfficeRule): String {
    val url = host.pinned.base.resolve(target)
    if (url == null || !host.pinned.owns(url) || url.encodedPath != PUT_PATH || !rule.allows(url, true)) return putResult(403, "")
    if (b64.length > MAX_MESSAGE) return putResult(413, "")
    return try {
        val bytes = Base64.decode(b64, Base64.DEFAULT)
        val request = Request.Builder().url(url).put(bytes.toRequestBody("application/octet-stream".toMediaType())).build()
        host.client.newCall(request).execute().use { r ->
            if (r.isSuccessful) rule.written(url.queryParameter("path").orEmpty())
            putResult(r.code, r.body.string())
        }
    } catch (e: java.io.IOException) {
        putResult(503, "{\"error\":{\"code\":\"unreachable\"}}")
    } catch (e: IllegalArgumentException) {
        putResult(400, "")
    }
}

internal fun putResult(status: Int, body: String): String = buildJsonObject { put("status", status); put("body", body) }.toString()

internal fun validOfficeName(name: String): Boolean =
    name.isNotBlank() && name.length <= 255 && name != "." && name != ".." &&
        name.none { it == '/' || it == '\\' || it.isISOControl() }

/** A message cannot grant access. Only the native save dialog can confirm a second name. */
internal class OfficeRule(private val root: String, private val original: String?, private val writable: Boolean = true) {
    private var selected: String? = null
    private var overwrite = false
    private var exported: String? = null
    private var closed = false

    @Synchronized fun close() { closed = true }
    @Synchronized fun confirm(path: String, replace: Boolean) { selected = path; overwrite = replace }
    @Synchronized fun written(path: String) { if (path == selected) overwrite = true }
    @Synchronized fun export(name: String) { exported = name }
    @Synchronized fun consumeExport(name: String): Boolean {
        if (closed || !validOfficeName(name) || name != exported) return false
        exported = null
        return true
    }
    @Synchronized fun allows(url: okhttp3.HttpUrl, write: Boolean): Boolean {
        if ((write && !writable) || closed || url.username.isNotEmpty() || url.password.isNotEmpty() || url.fragment != null) return false
        if (url.queryParameterNames.any { it !in setOf("root", "path", "expect") } ||
            url.queryParameterNames.size != url.querySize || url.queryParameter("root") != root) return false
        val path = url.queryParameter("path") ?: return false
        if (!path.split('/').all(::validOfficeName)) return false
        return path == original || (path == selected && (!write || overwrite || url.queryParameter("expect") == "none"))
    }
}

private object OfficeServiceWorkers {
    private val active = ArrayList<OfficeClient>()

    @Synchronized
    fun attach(client: OfficeClient) {
        active.add(client)
        client.routeServiceWorkers()
    }

    @Synchronized
    fun detach(client: OfficeClient) {
        active.remove(client)
        val remaining = active.lastOrNull()
        if (remaining != null) {
            remaining.routeServiceWorkers()
        } else {
            runCatching { android.webkit.ServiceWorkerController.getInstance().setServiceWorkerClient(null) }
        }
    }
}

private const val PUT_PATH = "/api/v1/files/content"

/** Die Schnittstelle der Rahmenseite; nichts davon gibt die Sitzung heraus. */
private class OfficeBridge(
    private val config: String,
    private val readLocal: () -> String,
    private val writeLocal: (String) -> String,
    private val renew: () -> Unit,
    private val put: (String, String) -> String,
    private val onAsk: (OfficeAsk) -> Unit,
    private val onDirty: (Boolean) -> Unit,
    private val onError: (String, String) -> Unit,
    private val onOpened: () -> Unit,
    private val onSaved: (String) -> Unit,
    private val onPick: (String, Boolean) -> Unit,
    private val onKeep: (String, String) -> Unit,
) {
    fun dispatch(raw: String): String {
        val input = runCatching { org.json.JSONObject(raw) }.getOrNull() ?: return "{}"
        val args = input.optJSONArray("args") ?: return "{}"
        val response = org.json.JSONObject().put("id", input.optLong("id"))
        try {
            val value: Any = when (input.getString("method")) {
                "config" -> config
                "readLocal" -> readLocal()
                "writeLocal" -> writeLocal(args.getString(0))
                "renew" -> runCatching(renew).isSuccess
                "put" -> put(args.getString(0), args.getString(1))
                "ask" -> {
                    val kind = args.getString(0)
                    val name = org.json.JSONObject(args.getString(1)).optString("name")
                    require(kind in setOf("created", "saveas", "conflict", "exists") && validOfficeName(name))
                    onAsk(OfficeAsk(kind, name, args.getInt(2)))
                }
                "dirty" -> onDirty(args.getBoolean(0))
                "error" -> onError(args.getString(0).take(80), args.getString(1).take(256))
                "opened" -> onOpened()
                "saved" -> onSaved(args.getString(0).take(4096))
                "pick" -> onPick(args.getString(0).take(512), args.getBoolean(1))
                "keepOnPhone" -> onKeep(args.getString(0), args.getString(1))
                else -> Unit
            }
            if (value != Unit) response.put("value", value)
        } catch (_: Exception) { response.put("error", true) }
        return response.toString()
    }
}

/**
 * Nur das NAS: Rahmenseite aus der App, /webapps/ und die nötigen Routen, alle
 * über den gepinnten Client (GET); Anfragen mit Inhalt sperrt die WebView, das
 * Speichern geht über die Brücke ([officePut]). Fremde Seiten öffnet sie nicht.
 */
private class OfficeClient(context: Context, private val host: OfficeHost, private val rule: OfficeRule, onBadCert: () -> Unit) :
    PinnedWebViewClient(context, host.pinned, PinnedWebProxy(host.pinned, host.client), onBadCert) {

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = !origin.owns(request.url.toString()) || (request.isForMainFrame && request.url.path != HOST_PATH)

    override fun route(request: WebResourceRequest): WebResourceResponse? {
        val uri = request.url
        if (!origin.owns(uri.toString())) return blocked()
        val path = uri.path.orEmpty()
        if (request.isForMainFrame && path != HOST_PATH) return blocked()
        if (path.startsWith("/api/v1/files/")) {
            val url = origin.base.resolve(uri.toString()) ?: return blocked()
            if (url.encodedPath !in setOf("/api/v1/files/download", "/api/v1/files/properties") || !rule.allows(url, false)) return blocked()
        }
        if (path == HOST_PATH) {
            return WebResourceResponse("text/html", "utf-8", context.assets.open("titanos-office.html")).apply {
                responseHeaders = mapOf("Cache-Control" to "no-store", "Content-Security-Policy" to "frame-ancestors 'none'; object-src 'none'")
            }
        }
        val allowed = path.startsWith("/webapps/") || ALLOWED_API.any { path.startsWith(it) } || path == "/favicon.ico"
        if (!allowed) return blocked()
        return proxy.intercept(request) ?: blocked()
    }

    private fun blocked() = WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", emptyMap(), ByteArrayInputStream(ByteArray(0)))
}

private fun acceptTypes(accept: String): Array<String> {
    val mimes = accept.split(',').map { it.trim() }.filter { it.contains('/') }
    return if (mimes.isEmpty()) arrayOf("*/*") else mimes.toTypedArray()
}

private const val PICK_LIMIT = 50L * 1024 * 1024
private const val LOCAL_LIMIT = 16L * 1024 * 1024
private const val MAX_MESSAGE = 24 * 1024 * 1024

private fun readPicked(context: Context, uri: Uri): Pair<String, ByteArray>? {
    var name = "datei"
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) name = c.getString(0) ?: name }
    val bytes = context.contentResolver.openInputStream(uri)?.let { FilesApi.readLimited(it, PICK_LIMIT) } ?: return null
    return name to bytes
}

/** Eine Ausgabe (etwa ein PDF-Export) in Downloads auf dem Handy. */
private fun keepOnPhone(context: Context, name: String, bytes: ByteArray) {
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.Downloads.DISPLAY_NAME, name)
        put(MediaStore.Downloads.MIME_TYPE, TransferWorker.mimeOf(name))
        put(MediaStore.MediaColumns.IS_PENDING, 1)
    }
    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: error("no Downloads")
    try {
        resolver.openOutputStream(uri)!!.use { it.write(bytes) }
        resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
    } catch (e: Throwable) {
        runCatching { resolver.delete(uri, null, null) }
        throw e
    }
}
