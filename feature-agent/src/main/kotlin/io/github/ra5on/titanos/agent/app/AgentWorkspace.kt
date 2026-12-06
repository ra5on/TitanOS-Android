package io.github.ra5on.titanos.agent.app

import android.Manifest
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import android.webkit.*
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import io.github.ra5on.titanos.agent.chat.AskRequest
import io.github.ra5on.titanos.agent.chat.R
import io.github.ra5on.titanos.agent.ui.openInTitanOS
import io.github.ra5on.titanos.net.PersonalAgent
import io.github.ra5on.titanos.ui.components.TitanButton
import io.github.ra5on.titanos.ui.theme.Titan
import kotlinx.coroutines.*
import org.json.JSONObject

private const val ORIGIN = "https://agent.invalid"

internal fun workspaceAvailable() =
    WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) &&
        (WebView.getCurrentWebViewPackage()?.versionName?.substringBefore('.')?.toIntOrNull() ?: 0) >= 120

private class LocalAgent(private val context: Context) : WebViewClient() {
    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        if (request.isForMainFrame && request.hasGesture() && request.url.scheme == "https" &&
            request.url.host != "agent.invalid") {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, request.url)) }
        }
        return request.isForMainFrame || request.url.toString().substringBefore('#') != "$ORIGIN/kyce/index.html"
    }

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
        val asset = when (request.url.toString()) {
            "$ORIGIN/agent" -> "index.html" to "text/html"
            "$ORIGIN/agent.css" -> "agent.css" to "text/css"
            "$ORIGIN/agent.js" -> "agent.js" to "application/javascript"
            else -> {
                val item = request.url.toString().substringBefore('#').removePrefix("$ORIGIN/kyce/")
                if (!item.matches(Regex("[a-z-]+[.](js|css|html)"))) null
                else "kyce/$item" to when (item.substringAfterLast('.')) {
                    "js" -> "application/javascript"
                    "css" -> "text/css"
                    else -> "text/html"
                }
            }
        }
        if (asset == null || request.method != "GET")
            return WebResourceResponse("text/plain", "UTF-8", 403, "Forbidden", emptyMap(), null)
        return WebResourceResponse(asset.second, "UTF-8", context.assets.open("agent183/${asset.first}"))
    }
}

private fun JSONObject.bytes(): ByteArray = Base64.decode(getString("body"), Base64.DEFAULT)

private suspend fun PersonalAgent.exchange(m: JSONObject): JSONObject = withContext(Dispatchers.IO) {
    val reply = workspaceRequest(m.getString("method"), m.getString("path"), m.getString("mime"),
        m.bytes(), m.optBoolean("record"), m.optBoolean("play"))
    JSONObject().put("status", reply.status).put("headers", JSONObject(reply.headers))
        .put("body", Base64.encodeToString(reply.bytes, Base64.NO_WRAP))
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun AgentWorkspace(
    api: PersonalAgent, modifier: Modifier, ask: AskRequest?, taken: () -> Unit,
    open: String?, opened: () -> Unit, settings: Boolean, jobId: String?, close: (() -> Unit)?,
    href: String, navigate: ((String) -> Unit)?,
) {
    var retry by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    if (failed) {
        Column(modifier.safeDrawingPadding()) {
            Text(stringResource(R.string.workspace_failure), color = Titan.colors.text)
            TitanButton(stringResource(R.string.personal_retry), { retry++; failed = false })
        }
        return
    }
    val context = LocalContext.current
    val dark = Titan.colors.dark
    val locale = if (androidx.compose.ui.platform.LocalConfiguration.current.locales[0].language == "de") "de" else "en"
    key(api, retry, locale) {
        val scope = rememberCoroutineScope()
        val web = remember { WebView(context).apply {
            layoutParams = android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
        } }
        var ready by remember { mutableStateOf(false) }
        var active by remember { mutableStateOf(false) }
        var leaving by remember { mutableStateOf(false) }
        val dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
        val exit by rememberUpdatedState({ if (close != null) close() else leaving = true })
        val navigateTo by rememberUpdatedState(navigate)
        val calls = remember { mutableMapOf<Int, Job>() }
        var mic by remember { mutableStateOf<PermissionRequest?>(null) }
        var picker by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
        var export by remember { mutableStateOf<ByteArray?>(null) }
        var document by remember { mutableStateOf<Pair<ByteArray, Int>?>(null) }
        fun error() = Toast.makeText(context, R.string.workspace_error, Toast.LENGTH_SHORT).show()
        val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            if (it && active) mic?.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE)) else mic?.deny()
            mic = null
        }
        val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            picker?.onReceiveValue(uri?.takeIf { it.scheme == "content" }?.let { arrayOf(it) })
            picker = null
        }
        val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            val bytes = export
            export = null
            if (uri != null && bytes != null) scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
                    }
                } catch (e: Exception) { ensureActive(); error() }
            }
        }
        document?.let { AgentPdf(it.first, it.second) { document = null } }
        DisposableEffect(web) {
            web.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                allowFileAccess = false
                allowContentAccess = false
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                blockNetworkLoads = true
                mediaPlaybackRequiresUserGesture = false
            }
            web.webViewClient = LocalAgent(context)
            web.webChromeClient = object : WebChromeClient() {
                override fun onPermissionRequest(request: PermissionRequest) {
                    if (!active || mic != null || request.origin.toString().trimEnd('/') != ORIGIN ||
                        request.resources.toList() != listOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE)) {
                        request.deny()
                        return
                    }
                    mic = request
                    permission.launch(Manifest.permission.RECORD_AUDIO)
                }
                override fun onPermissionRequestCanceled(request: PermissionRequest) {
                    if (mic === request) mic = null
                }
                override fun onShowFileChooser(w: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                    if (!active || picker != null) return false
                    picker = callback
                    pick.launch(if (params.acceptTypes.any { "pdf" in it }) arrayOf("application/pdf")
                        else arrayOf("application/json", "text/plain", "application/octet-stream"))
                    return true
                }
            }
            WebViewCompat.addWebMessageListener(web, "AgentHost", setOf(ORIGIN)) { _, message, origin, main, reply ->
                if (!main || origin.toString().trimEnd('/') != ORIGIN) return@addWebMessageListener
                val data = message.data ?: return@addWebMessageListener
                if (data.length > 29_000_000) return@addWebMessageListener
                val m = runCatching { JSONObject(data) }.getOrNull() ?: return@addWebMessageListener
                val id = m.optInt("id")
                if (m.optString("op") == "cancel") {
                    calls[id]?.cancel()
                    return@addWebMessageListener
                }
                if (calls.size >= 32 || calls.containsKey(id)) {
                    reply.postMessage(JSONObject().put("id", id).put("error", true).toString())
                    return@addWebMessageListener
                }
                val job = scope.launch(start = CoroutineStart.LAZY) {
                    val answer = JSONObject().put("id", id)
                    try {
                        when (m.getString("op")) {
                            "boot" -> {
                                val user = api.workspaceUser()
                                answer.put("result", JSONObject().put("dark", dark).put("locale", locale)
                                    .put("account", api.workspaceKey(user.name))
                                    .put("user", JSONObject().put("name", user.name).put("role", user.role)))
                            }
                            "ready" -> ready = true
                            "failed" -> failed = true
                            "error" -> error()
                            "api" -> answer.put("result", api.exchange(m))
                            "pdf" -> document = withContext(Dispatchers.Default) { m.bytes() to m.optInt("page", 1) }
                            "export" -> {
                                check(active && export == null)
                                val name = m.getString("name").substringAfterLast('/').take(120)
                                require(name.endsWith(".json"))
                                export = withContext(Dispatchers.Default) { m.bytes() }
                                save.launch(name)
                            }
                            "navigate" -> {
                                val path = m.getString("path")
                                require(active && path.startsWith("/") && !path.startsWith("//") && '\\' !in path)
                                if (path == "/") exit()
                                else navigateTo?.invoke(path) ?: openInTitanOS(context, href = path)
                            }
                            else -> throw IllegalArgumentException()
                        }
                    } catch (e: Exception) { ensureActive(); answer.put("error", true) }
                    finally { calls.remove(id) }
                    reply.postMessage(withContext(Dispatchers.Default) { answer.toString() })
                }
                calls[id] = job
                job.start()
            }
            web.loadUrl("$ORIGIN/agent")
            onDispose {
                mic?.deny()
                picker?.onReceiveValue(null)
                web.stopLoading()
                WebViewCompat.removeWebMessageListener(web, "AgentHost")
                web.destroy()
            }
        }
        LifecycleStartEffect(web) {
            active = true
            web.onResume()
            onStopOrDispose {
                active = false
                web.evaluateJavascript("window.androidState?.(true,true)", null)
                web.onPause()
            }
        }
        LaunchedEffect(ready, active, dark) {
            if (ready) web.evaluateJavascript(
                "document.documentElement.classList.toggle('light',${!dark});window.androidState(${!active},${!ValueAnimator.areAnimatorsEnabled()})", null)
            else if (active) { delay(35000); failed = true }
        }
        var lastLink by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(ready, href, jobId, open, ask, settings) {
            if (!ready || lastLink == href && ask == null && open == null) return@LaunchedEffect
            val query = when {
                ask != null -> ""
                '?' in href -> "?" + href.substringAfter('?').substringBefore('#')
                open != null -> "?chat=" + Uri.encode(open)
                jobId != null -> "?job=" + Uri.encode(jobId)
                else -> ""
            }
            val input = JSONObject().put("settings", settings).put("link", query)
            if (ask != null) input.put("ask", JSONObject().put("text", ask.text).put("voice", ask.voice))
            web.evaluateJavascript("window.androidInput($input)", null)
            lastLink = href
            if (open != null) opened()
            if (ask != null) taken()
        }
        BackHandler(enabled = !leaving) {
            web.evaluateJavascript("window.androidBack?.()") { if (it != "true") exit() }
        }
        LaunchedEffect(leaving) {
            if (leaving) { dispatcher?.onBackPressed(); leaving = false }
        }
        AndroidView(factory = { web }, modifier = modifier.fillMaxSize().safeDrawingPadding().imePadding())
    }
}
