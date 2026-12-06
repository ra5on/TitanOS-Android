package io.github.ra5on.titanos

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import io.github.ra5on.titanos.photos.PhotoLibrary
import io.github.ra5on.titanos.photos.PhotosApp
import io.github.ra5on.titanos.ui.theme.TitanTheme

/**
 * „TitanOS Fotos“ (1.08): die Foto-App mit eigenem Symbol und eigener Aufgabe
 * (eigene Karte unter „Zuletzt verwendet“). Sie teilt Kopplung, Einstellungen
 * und Sicherung mit der TitanOS-App; ohne Kopplung ist sie eine Galerie der
 * Aufnahmen am Handy, und der Reiter „Sicherung“ führt zum Koppeln.
 */
class PhotosActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val graph = (application as TitanApp).graph
        setContent {
            TitanTheme {
                // Ohne Kopplung ist die Foto-App eine Galerie der Aufnahmen am Handy; die Sicherung führt zum Koppeln.
                val paired = graph.pairing != null
                val content = @Composable {
                    if (paired) AppearanceSync(graph)
                    // Je NAS eine eigene Bibliothek (der Stand „auf dem NAS“ gehört zum NAS).
                    val library = remember(graph.activeId) { PhotoLibrary(application, graph.activeId, graph.scope) }
                    androidx.compose.runtime.key(graph.nasEpoch) {
                        PhotosApp(if (paired) graph.photos else null, library, graph.files, onPair = ::openTitan)
                    }
                }
                if (paired) AppLock { content() } else content()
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
