package io.github.ra5on.titanos

// 1.04 (PLAN §148 A1, Inhaber: „Seiten behalten, nie scrollen“): Die Startseite
// scrollt nie senkrecht und schneidet nichts ab – hoch und quer, mit Hinweis,
// Meldung, eigener Einrichtung und großer Schrift, mit nachgestellter
// Status- und Navigationsleiste wie am Handy. In 1.03 scrollte sie mit Hinweis
// 70 dp, mit 200 % Schrift 273 dp und quer 43–65 dp.

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import io.github.ra5on.titanos.home.DOCK_FILES
import io.github.ra5on.titanos.home.DOCK_HOME
import io.github.ra5on.titanos.home.DOCK_NOTIFICATIONS
import io.github.ra5on.titanos.home.DOCK_PHOTOS
import io.github.ra5on.titanos.home.HomeProblem
import io.github.ra5on.titanos.home.HomeScreen
import io.github.ra5on.titanos.home.HomeState
import io.github.ra5on.titanos.home.PhoneFolder
import io.github.ra5on.titanos.home.PhonePrefs
import io.github.ra5on.titanos.home.PhoneWidget
import io.github.ra5on.titanos.home.visiblePrograms
import io.github.ra5on.titanos.model.Volume
import io.github.ra5on.titanos.ui.R as UiR
import io.github.ra5on.titanos.ui.components.DockBar
import io.github.ra5on.titanos.ui.components.DockItem
import io.github.ra5on.titanos.ui.theme.TitanIcons
import io.github.ra5on.titanos.ui.theme.TitanTheme
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w412dp-h915dp-xhdpi")
class HomeNoScrollTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun german() {
        Locale.setDefault(Locale.GERMANY)
    }

    private val state = HomeState(
        hostname = "nas",
        loading = false,
        volumes = listOf(Volume("Data", "raid1", "btrfs", "ok", true, 8_000_000_000_000, 4_100_000_000_000)),
        uptimeSeconds = 3 * 86_400 + 5_000,
        programs = visiblePrograms("owner", mapOf("mail" to true, "calendar" to true, "contacts" to true)),
    )

    private val arranged = PhonePrefs(
        custom = true,
        pages = listOf(
            listOf("widget:p-status", "app:shares", "app:storage", "app:docker", "app:vms", "folder:f1", "app:backup", "app:nvr", "app:terminal", "app:users", "app:settings"),
            listOf("widget:w1", "widget:w2", "app:monitor", "app:logs"),
        ),
        folders = listOf(PhoneFolder("f1", "Büro", listOf("app:mail", "app:calendar", "app:contacts"))),
        widgets = listOf(PhoneWidget("p-status", "status", "l"), PhoneWidget("w1", "photos", "s"), PhoneWidget("w2", "docker", "s")),
        hidden = listOf("app:files", "app:photos", "app:lxc", "app:appcenter", "app:planner", "app:security", "app:account", "app:agent"),
    )

    @Composable
    private fun Dock() {
        DockBar(
            listOf(
                DockItem(DOCK_HOME, stringResource(UiR.string.ui_nav_home), TitanIcons.home),
                DockItem(DOCK_FILES, stringResource(UiR.string.ui_nav_files), TitanIcons.folder),
                DockItem(DOCK_PHOTOS, stringResource(UiR.string.ui_nav_photos), TitanIcons.photo),
                DockItem(DOCK_NOTIFICATIONS, stringResource(UiR.string.ui_nav_notifications), TitanIcons.bell, badge = 3),
                DockItem("app:docker", "Docker", TitanIcons.docker),
            ),
            DOCK_HOME,
            labels = true,
            onSelect = {},
        )
    }

    private fun measure(name: String, prefs: PhonePrefs, s: HomeState = state, banner: Boolean = false, font: Float = 1f, top: Int = 0, bottom: Int = 0) {
        RuntimeEnvironment.setFontScale(font)
        val activity = compose.activity
        compose.runOnUiThread { WindowCompat.setDecorFitsSystemWindows(activity.window, false) }
        compose.setContent {
            TitanTheme(dark = true) {
                Box(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize()) {
                        HomeScreen(
                            s, prefs, null, {}, {}, {}, {}, {}, {}, Modifier.weight(1f), title = "nas", photos = "12 418 gesichert", wiggle = false,
                            banner = if (banner) ({ UpdateBanner("1.04", {}, {}) }) else null,
                        )
                        Box(Modifier.navigationBarsPadding()) { Dock() }
                    }
                }
            }
        }
        if (top > 0 || bottom > 0) {
            compose.runOnUiThread {
                val px = activity.resources.displayMetrics.density
                val insets = WindowInsetsCompat.Builder()
                    .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, (top * px).toInt(), 0, 0))
                    .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, (bottom * px).toInt()))
                    .build()
                ViewCompat.dispatchApplyWindowInsets(activity.window.decorView, insets)
            }
        }
        compose.waitForIdle()
        val px = activity.resources.displayMetrics.density
        val problems = mutableListOf<String>()
        fun walk(n: androidx.compose.ui.semantics.SemanticsNode) {
            n.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.let { r ->
                if (r.maxValue() > 0f) problems += "scrollt %.0f dp".format(r.maxValue() / px)
            }
            val text = n.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }
            // Abgeschnitten: sichtbar kleiner als gemessen (die Seite zum Blättern schneidet ab).
            if (text != null && n.size.height > 0 && n.boundsInRoot.height < n.size.height - 1f) {
                problems += "abgeschnitten: $text"
            }
            n.children.forEach(::walk)
        }
        walk(compose.onRoot(useUnmergedTree = true).fetchSemanticsNode())
        assertTrue("$name: " + problems.joinToString("; "), problems.isEmpty())
        RuntimeEnvironment.setFontScale(1f)
    }

    @Test fun hoch_werk() = measure("hoch-werk", PhonePrefs())
    @Test fun hoch_werk_leisten() = measure("hoch-werk-leisten", PhonePrefs(), top = 48, bottom = 24)
    @Test fun hoch_eigen_leisten() = measure("hoch-eigen-leisten", arranged, top = 48, bottom = 24)
    @Test fun hoch_hinweis_leisten() = measure("hoch-hinweis-leisten", PhonePrefs(), banner = true, top = 48, bottom = 24)
    @Test fun hoch_offline_leisten() = measure("hoch-offline-leisten", PhonePrefs(), s = state.copy(problem = HomeProblem.Offline), top = 48, bottom = 24)
    @Test fun hoch_schrift130_leisten() = measure("hoch-schrift130-leisten", PhonePrefs(), font = 1.3f, top = 48, bottom = 24)
    @Test fun hoch_schrift200_leisten() = measure("hoch-schrift200-leisten", PhonePrefs(), font = 2f, top = 48, bottom = 24)

    @Test @Config(qualifiers = "de-w915dp-h412dp-land-xhdpi")
    fun quer_werk_leisten() = measure("quer-werk-leisten", PhonePrefs(), top = 24, bottom = 0)

    @Test @Config(qualifiers = "de-w915dp-h412dp-land-xhdpi")
    fun quer_eigen_leisten() = measure("quer-eigen-leisten", arranged, top = 24, bottom = 0)

    @Test @Config(qualifiers = "de-w844dp-h390dp-land-xhdpi")
    fun quer_klein_werk_leisten() = measure("quer-klein-werk-leisten", PhonePrefs(), top = 24, bottom = 0)
}
