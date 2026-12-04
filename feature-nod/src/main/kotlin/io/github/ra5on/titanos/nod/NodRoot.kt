package io.github.ra5on.titanos.nod

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import io.github.ra5on.titanos.net.*
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.ra5on.titanos.compute.ComputeAccess
import io.github.ra5on.titanos.net.ApiException
import io.github.ra5on.titanos.ui.components.ButtonKind
import io.github.ra5on.titanos.ui.components.TitanButton
import io.github.ra5on.titanos.ui.components.TopBar
import io.github.ra5on.titanos.ui.theme.Titan
import io.github.ra5on.titanos.ui.theme.TitanType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Opens only the Nod assigned to the currently paired TitanOS account. */
@Composable
fun NodRoot(access: ComputeAccess, onClose: () -> Unit, addresses: List<PinnedAddress> = emptyList()) {
    // Switching the connection removes the old view, cancels requests and creates clean status.
    key(access) { NodProgram(remember(access) { NodApi(access, addresses) }, onClose) }
}

@Composable
private fun NodProgram(api: NodApi, onClose: () -> Unit) {
    var iteration by remember { mutableStateOf(0) }
    var status by remember { mutableStateOf<NodStatus?>(null) }
    var loading by remember { mutableStateOf(true) }
    var opening by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<Int?>(null) }
    var entry by remember { mutableStateOf<HttpUrl?>(null) }
    var verified by remember { mutableStateOf<PinnedOrigin?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    fun closePage() {
        entry = null
        problem = null
    }
    BackHandler(enabled = entry != null, onBack = ::closePage)

    LaunchedEffect(api, iteration) {
        loading = true
        status = null
        problem = null
        try {
            status = api.mine()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            problem = nodProblem(e)
        } finally {
            loading = false
        }
    }
    Column(Modifier.fillMaxSize().background(Titan.colors.bg)) {
        TopBar(
            title = stringResource(R.string.nod_title),
            onBack = if (entry == null) onClose else ::closePage,
            backLabel = stringResource(R.string.nod_back),
        )
        val target = entry
        if (target != null) {
            NodPage(target, requireNotNull(verified), Modifier.weight(1f)) { error ->
                entry = null
                problem = error
            }
        } else {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(stringResource(R.string.nod_name), style = TitanType.big, color = Titan.colors.text)
                val displayed = problem ?: statusText(status, loading)
                Text(
                    stringResource(displayed),
                    style = TitanType.body,
                    color = Titan.colors.text,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                if (loading || opening) CircularProgressIndicator(color = Titan.colors.accent)
                val current = status
                val origin = current?.origin()
                if (origin != null && !loading) {
                    TitanButton(
                        stringResource(R.string.nod_open),
                        onClick = {
                            if (!opening) {
                                opening = true
                                problem = null
                                scope.launch {
                                    try {
                                        verified = api.verify(origin)
                                        entry = api.open(current)
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        problem = nodProblem(e)
                                    } finally {
                                        opening = false
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        kind = ButtonKind.Primary,
                        enabled = !opening,
                    )
                    TitanButton(
                        stringResource(R.string.nod_browser),
                        onClick = {
                            // No TitanOS session cookie or entry pass is given to another app.
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(origin.toString())).addCategory(Intent.CATEGORY_BROWSABLE)
                            try {
                                context.startActivity(intent)
                            } catch (_: android.content.ActivityNotFoundException) {
                                problem = R.string.nod_no_browser
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !opening,
                    )
                }
                if (!loading) {
                    TitanButton(
                        stringResource(R.string.nod_refresh),
                        { iteration++ },
                        Modifier.fillMaxWidth(),
                        enabled = !opening,
                    )
                }
            }
        }
    }
}

private fun nodProblem(e: Exception): Int = when ((e as? ApiException)?.status) {
    401, 403, 423 -> R.string.nod_forbidden
    404 -> R.string.nod_unsupported
    409 -> R.string.nod_address
    else -> R.string.nod_load_error
}

private fun statusText(status: NodStatus?, loading: Boolean): Int = when {
    loading -> R.string.nod_checking
    status == null -> R.string.nod_unassigned
    status.state == "running" && status.origin() != null -> R.string.nod_ready
    status.state == "running" -> R.string.nod_address
    status.state in setOf("starting", "installing", "updating", "removing") -> R.string.nod_starting
    else -> R.string.nod_stopped
}

internal fun sameNodOrigin(entry: HttpUrl, url: String): Boolean =
    url.toHttpUrlOrNull()?.let { it.isHttps && it.host == entry.host && it.port == entry.port && it.username.isEmpty() && it.password.isEmpty() } == true

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun NodPage(entry: HttpUrl, pinned: PinnedOrigin, modifier: Modifier, onProblem: (Int) -> Unit) {
    AndroidView(
        modifier = modifier.fillMaxWidth(),
        factory = { context ->
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.setSupportMultipleWindows(false)
                settings.javaScriptCanOpenWindowsAutomatically = false
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
                val proxy = PinnedWebProxy(pinned, cookies = WebViewCookies::read, cookieSink = WebViewCookies::write)
                webViewClient = object : PinnedWebViewClient(context, pinned, proxy, { onProblem(R.string.nod_tls) }) {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                        !sameNodOrigin(entry, request.url.toString())

                    override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                        // Some WebView navigations (for example form POSTs) skip shouldOverrideUrlLoading.
                        if (!sameNodOrigin(entry, url)) {
                            view.stopLoading()
                            onProblem(R.string.nod_unreachable)
                        }
                    }

                    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                        if (request.isForMainFrame) onProblem(R.string.nod_unreachable)
                    }

                    override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, error: WebResourceResponse) {
                        if (request.isForMainFrame) onProblem(
                            if (error.statusCode == 401 || error.statusCode == 403) R.string.nod_pass_denied else R.string.nod_unreachable,
                        )
                    }
                }
                loadUrl(entry.toString())
            }
        },
        onRelease = { view ->
            view.stopLoading()
            view.webViewClient = WebViewClient()
            view.destroy()
            WebViewCookies.write(pinned.origin, "__Host-titanos_app=; Path=/; Secure; HttpOnly; Max-Age=0")
        },
    )
}
