package io.github.ra5on.titanos.agent.app

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.Dialog
import io.github.ra5on.titanos.agent.chat.R
import io.github.ra5on.titanos.ui.components.TitanButton
import kotlinx.coroutines.*
import java.io.File

// WebView cannot display a PDF. Keep the preview private and never load documents as HTML.
@Composable
internal fun AgentPdf(data: ByteArray, initial: Int, close: () -> Unit) {
    val cache = LocalContext.current.cacheDir
    var page by remember(data) { mutableIntStateOf(initial.coerceAtLeast(1)) }
    var count by remember(data) { mutableIntStateOf(0) }
    var bitmap by remember(data) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(data) {
        try {
            withContext(Dispatchers.IO) {
                val tmp = File.createTempFile("agent", ".pdf", cache)
                val fd = try {
                    tmp.writeBytes(data)
                    ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY)
                } finally { tmp.delete() }
                fd.use {
                    PdfRenderer(fd).use { pdf ->
                        count = pdf.pageCount
                        page = page.coerceIn(1, count)
                        snapshotFlow { page }.collect { n ->
                            pdf.openPage(n - 1).use { p ->
                                val factor = 2048f / maxOf(p.width, p.height)
                                val b = Bitmap.createBitmap((factor * p.width).toInt().coerceAtLeast(1),
                                    (factor * p.height).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                                b.eraseColor(android.graphics.Color.WHITE)
                                p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                bitmap = b
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) { ensureActive(); count = -1 }
    }
    Dialog(onDismissRequest = close) {
        Column {
            if (count < 0) Text(stringResource(R.string.workspace_error))
            bitmap?.let {
                var zoom by remember(page) { mutableFloatStateOf(1f) }
                var offset by remember(page) { mutableStateOf(Offset.Zero) }
                val state = rememberTransformableState { z, pan, _ ->
                    zoom = (zoom * z).coerceIn(1f, 5f)
                    offset = if (zoom == 1f) Offset.Zero else offset + pan
                }
                Image(it.asImageBitmap(), null, Modifier.fillMaxWidth().weight(1f).clipToBounds()
                    .transformable(state).graphicsLayer {
                        scaleX = zoom
                        scaleY = zoom
                        translationX = offset.x
                        translationY = offset.y
                    })
                Row {
                    if (page > 1) TitanButton(stringResource(R.string.workspace_previous), { page-- })
                    if (page < count) TitanButton(stringResource(R.string.workspace_next), { page++ })
                }
            }
            TitanButton(stringResource(android.R.string.ok), close)
        }
    }
}
