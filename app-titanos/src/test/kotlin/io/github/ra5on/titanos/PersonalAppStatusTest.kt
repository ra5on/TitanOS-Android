package io.github.ra5on.titanos

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.ra5on.titanos.home.Program
import io.github.ra5on.titanos.model.OwnDockerApp
import io.github.ra5on.titanos.model.OwnDockerApps
import io.github.ra5on.titanos.model.OwnWebApps
import io.github.ra5on.titanos.model.PersonalCatalog
import io.github.ra5on.titanos.model.personalPrograms
import io.github.ra5on.titanos.ui.theme.TitanTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "de-w390dp-h844dp-xhdpi")
class PersonalAppStatusTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    @Test fun ownNodKeepsItsStatusInDockerFilterAndOpensOnlyWhenReady() {
        val admin = mutableStateOf(false)
        val nod = mutableStateOf(OwnDockerApp("nod-0123456789", title = "Nod", stream = "nod", running = false, state = "locked"))
        var opened = ""
        ui.setContent {
            val catalog = PersonalCatalog(personalPrograms(OwnDockerApps(listOf(nod.value)), OwnWebApps()))
            val programs = catalog.available.map { Program(it.key, "docker", "blue", it) }
            TitanTheme(dark = false) {
                AppsTab(
                    programs = programs, docker = listOf(AppsEntry("docker:${nod.value.app}", "Nod", nod.value.running == true)),
                    vms = emptyList(), canDocker = admin.value, canVms = false, onProgram = { opened = it },
                    onDocker = { error("Opened management for a personal program") }, onVm = {},
                    load = { true to true }, catalog = catalog,
                )
            }
        }
        ui.onNodeWithText("Docker-Apps").performClick()
        ui.onNodeWithText("Gesperrt").assertExists()
        ui.onAllNodes(hasText("Nod") and hasClickAction()).assertCountEquals(0)
        ui.runOnIdle {
            admin.value = true
            nod.value = nod.value.copy(state = "failed")
        }
        ui.onNodeWithText("Start fehlgeschlagen").assertExists()
        ui.onAllNodesWithText("Nod").assertCountEquals(1)
        ui.onAllNodes(hasText("Nod") and hasClickAction()).assertCountEquals(0)
        ui.runOnIdle { nod.value = nod.value.copy(running = true, state = "") }
        ui.onNodeWithText("Nod").performClick()
        ui.runOnIdle { assertEquals("docker:nod-0123456789", opened) }
    }
}
