package io.github.ra5on.titanos.settings

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.github.ra5on.titanos.settings.SmartHomeFixtures.de
import io.github.ra5on.titanos.settings.common.o
import io.github.ra5on.titanos.settings.common.str
import io.github.ra5on.titanos.settings.shell.SettingsApp
import io.github.ra5on.titanos.settings.shell.SettingsNav
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

/** Was die Seiten Home Assistant und Sprachdienste ans NAS schicken. */
@RunWith(RobolectricTestRunner::class)
// Wie die Bildtests: alle Klassen im selben Robolectric-Sandkasten (gemischt hingen sie im vollen Lauf).
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w390dp-h844dp-xxhdpi", sdk = [36])
class SmartHomeApiTest {
    @get:Rule
    val compose = createComposeRule()
    private val nas = FakeNas()
    private val shots = Shots(compose)

    @Before
    fun start() {
        Locale.setDefault(Locale.GERMANY)
        SmartHomeFixtures.install(nas)
        nas.start()
    }

    @After fun stop() = nas.stop()

    private fun open(path: String, wait: String): SettingsNav {
        val nav = SettingsNav()
        shots.show(false) { SettingsApp(nas.env(), onClose = {}, nav = nav) }
        compose.waitForIdle()
        nav.openPath(path)
        compose.waitForIdle()
        shots.until { nas.requests.any { it.second.startsWith(wait) } }
        shots.settle(1200)
        return nav
    }

    private fun click(text: String) {
        compose.onAllNodes(hasText(text)).onFirst().performScrollTo().performClick()
        shots.settle(600)
    }

    private fun switch(label: String) {
        compose.onAllNodes(hasContentDescription(label)).onFirst().performScrollTo().performClick()
        shots.settle(600)
    }

    private fun sent(method: String, path: String): JsonObject {
        shots.until { nas.requests.any { it.first == method && it.second == path } }
        return Json.parseToJsonElement(nas.requests.last { it.first == method && it.second == path }.third) as JsonObject
    }

    @Test
    fun haSaveKeepsFieldsAndLeavesSecretsEmpty() {
        open("/settings/homeassistant", "homeassistant/storage")
        click(de("notify.save"))
        val body = sent("PUT", "homeassistant/settings")
        assertEquals("bleibt", body.str("future"))
        assertEquals("", body.str("token"))
        assertEquals("", body.o("mqtt").str("password"))
        assertEquals("1883", body.o("mqtt")["port"].toString())
        assertEquals("a6e9925c2915", body.o("mqtt").str("id"))
        assertEquals("""{"volumes":["daten"]}""", body.o("mqtt")["devices"].toString())
        assertEquals("[]", body["clearSecrets"].toString())
        assertEquals("Die Tür vorne", body.o("policies").o("lock.haustuer").str("description"))
    }

    @Test
    fun haRemovesStoredPassword() {
        open("/settings/homeassistant", "homeassistant/storage")
        click(de("ha.mqtt"))
        click(de("notify.secretRemove"))
        click(de("notify.save"))
        val body = sent("PUT", "homeassistant/settings")
        assertEquals("""["mqtt"]""", body["clearSecrets"].toString())
    }

    @Test
    fun haAddsConnection() {
        open("/settings/homeassistant", "homeassistant/storage")
        nas.on("POST homeassistant/connections", """{"id":"c3","connections":[]}""")
        click(de("ha.conn.add"))
        click(de("ha.conn.addButton"))
        val body = sent("POST", "homeassistant/connections")
        assertEquals("", body.str("name"))
        shots.until { nas.requests.any { it.first == "GET" && it.second == "homeassistant/settings?connection=c3" } }
    }

    @Test
    fun haStorageCheck() {
        open("/settings/homeassistant", "homeassistant/storage")
        click(de("hastore.title"))
        click(de("hastore.check"))
        shots.until { nas.requests.any { it.first == "POST" && it.second == "homeassistant/storage/check" } }
    }

    @Test
    fun speechSwitchKeepsSettings() {
        open("/settings/speech", "speech")
        switch(de("speech.agent"))
        val body = sent("PUT", "speech/settings")
        assertEquals("false", body["agent"].toString())
        assertEquals("1", body["later"].toString())
        assertEquals("daten", body.str("volume"))
        assertEquals("1.2", body["speed"].toString())
    }

    @Test
    fun speechCancelsDownload() {
        open("/settings/speech", "speech")
        click(de("common.cancel"))
        val req = nas.requests.last { it.first == "DELETE" }
        assertEquals("speech/download", req.second)
        assertEquals("""{"kind":"model","id":"small"}""", req.third)
    }
}
