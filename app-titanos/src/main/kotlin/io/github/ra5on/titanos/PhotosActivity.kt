package io.github.ra5on.titanos

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.ra5on.titanos.photos.PhotoLibrary
import io.github.ra5on.titanos.photos.PhotosApp
import io.github.ra5on.titanos.ui.components.ButtonKind
import io.github.ra5on.titanos.ui.components.TitanButton
import io.github.ra5on.titanos.ui.theme.Titan
import io.github.ra5on.titanos.ui.theme.TitanTheme
import io.github.ra5on.titanos.ui.theme.TitanType

/**
 * „TitanOS Fotos“ (1.08): die Foto-App mit eigenem Symbol und eigener Aufgabe
 * (eigene Karte unter „Zuletzt verwendet“). Sie teilt Kopplung, Einstellungen
 * und Sicherung mit der TitanOS-App; ohne Kopplung führt sie dorthin.
 */
class PhotosActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val graph = (application as TitanApp).graph
        setContent {
            TitanTheme {
                val photos = graph.photos
                if (graph.pairing == null || photos == null) {
                    NotPaired { openTitan() }
                } else {
                    AppLock {
                        AppearanceSync(graph)
                        // Je NAS eine eigene Bibliothek (der Stand „auf dem NAS“ gehört zum NAS).
                        val library = remember(graph.activeId) { PhotoLibrary(application, graph.activeId, graph.scope) }
                        androidx.compose.runtime.key(graph.nasEpoch) { PhotosApp(photos, library, graph.files) }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        io.github.ra5on.titanos.update.UpdateHint.onForeground(this, (application as TitanApp).graph.scope)
    }

    private fun openTitan() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        finish()
    }
}

/** Noch nicht gekoppelt: kurz erklären und zur TitanOS-App. */
@Composable
private fun NotPaired(onOpen: () -> Unit) {
    val c = Titan.colors
    Column(Modifier.fillMaxSize().background(c.bg).statusBarsPadding().padding(24.dp)) {
        Text(stringResource(R.string.photos_app_title), style = TitanType.title, color = c.text)
        Text(stringResource(R.string.photos_app_not_paired), style = TitanType.body, color = c.muted, modifier = Modifier.padding(top = 8.dp))
        TitanButton(stringResource(R.string.photos_app_open_titan), onOpen, Modifier.fillMaxWidth().padding(top = 20.dp), ButtonKind.Primary)
    }
}
