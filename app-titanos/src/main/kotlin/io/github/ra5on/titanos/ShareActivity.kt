package io.github.ra5on.titanos

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.ra5on.titanos.files.R as FilesR
import io.github.ra5on.titanos.files.ShareModel
import io.github.ra5on.titanos.files.ShareTargetScreen
import io.github.ra5on.titanos.files.Target
import io.github.ra5on.titanos.net.IncomingUri
import io.github.ra5on.titanos.ui.theme.TitanTheme
import kotlinx.coroutines.launch

/**
 * Hält Auswahl und Kopieren über eine Drehung hinweg (F5, App 1.04): das
 * Kopieren läuft im viewModelScope weiter, die neue Activity zeigt danach
 * die Meldung und schließt, statt ein zweites Tippen zuzulassen.
 */
class ShareViewModel : ViewModel() {
    var model: ShareModel? = null
    /** Zahl der eingereihten Dateien, sobald alles eingereiht ist. */
    var started by mutableStateOf<Int?>(null)
        private set
    private var rootsLoaded = false

    fun loadRoots() {
        val m = model ?: return
        if (rootsLoaded) return
        rootsLoaded = true
        viewModelScope.launch { m.loadRoots() }
    }

    fun open(t: Target?) {
        val m = model ?: return
        viewModelScope.launch { m.open(t) }
    }

    fun upload() {
        val m = model ?: return
        viewModelScope.launch {
            val n = m.upload()
            if (n > 0) started = n
        }
    }
}

/**
 * „Teilen → Auf TitanOS speichern“ (Entwurf 80/81): nimmt eine oder mehrere
 * Dateien aus einer anderen App an, kopiert sie in den eigenen Speicher und
 * lädt sie im Hintergrund hoch. Ohne Kopplung sagt sie das und schließt.
 */
class ShareActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val graph = (application as TitanApp).graph
        val api = graph.api
        val uris = incoming(intent)
        if (api == null || uris.isEmpty()) {
            if (api == null) Toast.makeText(this, getString(FilesR.string.share_not_paired), Toast.LENGTH_LONG).show()
            finish()
            return
        }
        val vm: ShareViewModel by viewModels()
        val model = vm.model ?: ShareModel(applicationContext, api, ShareModel.describe(this, uris)).also { vm.model = it }
        vm.loadRoots()
        setContent {
            TitanTheme {
                AppLock {
                    val started = vm.started
                    LaunchedEffect(started) {
                        if (started != null) {
                            Toast.makeText(this@ShareActivity, resources.getQuantityString(FilesR.plurals.share_started, started, started), Toast.LENGTH_SHORT).show()
                            finish()
                        }
                    }
                    ShareTargetScreen(
                        model,
                        onCancel = { finish() },
                        onUpload = { vm.upload() },
                        onOpen = { t -> vm.open(t) },
                    )
                }
            }
        }
    }

    /** Nur content:// fremder Apps: file:// und die eigenen Anbieter läse die App mit ihren eigenen Rechten. */
    private fun incoming(intent: Intent?): List<Uri> = when (intent?.action) {
        Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
        Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        else -> emptyList()
    }.filter { IncomingUri.accepts(this, it) }
}
