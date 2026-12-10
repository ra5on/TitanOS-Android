package io.github.ra5on.titanos.model

import org.junit.Assert.*
import org.junit.Test

class SystemCatalogTest {
    @Test fun kyceAvailabilityCanDifferFromTheLivePanels() {
        fun shown(vararg values: Pair<String, Boolean>) = allowedSystemApps("user", mapOf(*values)).any { it.id == "agent" }
        assertTrue(shown("kyceApp" to true, "kyce" to false))
        assertFalse(shown("kyceApp" to false, "kyce" to true))
        assertTrue(shown("kyce" to true))
        assertFalse(shown())
        assertFalse(allowedSystemApps("user", emptyMap()).any { it.admin })
    }

    @Test fun personalStreamFollowsTheServerCatalogThroughAccountAndStatusChanges() {
        val nod = OwnDockerApp("nod-lab", title = "Nod", stream = "nod", url = "https://nod.example.invalid", running = true)
        val listed = personalPrograms(OwnDockerApps(listOf(nod)), OwnWebApps()).single()
        assertTrue(listed.docker)
        assertEquals("nod-lab", listed.name)
        assertNull(listed.path)
        assertNull(listed.unavailable)
        val starting = nod.copy(running = false, state = "updating")
        assertEquals(AppAvailability.Preparing,
            personalPrograms(OwnDockerApps(listOf(starting)), OwnWebApps()).single().unavailable)
        assertTrue(personalPrograms(OwnDockerApps(), OwnWebApps()).isEmpty())
    }

    @Test fun realCatalogStatesSeparateInstalledProgramsAndExplainTheRest() {
        val web = OwnWebApps(listOf(
            OwnWebApp("sheet", url = "/webapps/sheet/2/", version = "2", installed = true, state = "ready"),
            OwnWebApp("drawing", installed = false, state = "missing"),
            OwnWebApp("old", installed = true, state = "ready", successor = "sheet"),
        ))
        val docker = OwnDockerApps(listOf(OwnDockerApp("editor", stream = "novnc")))
        val catalog = PersonalCatalog(personalPrograms(docker, web))
        assertEquals(listOf("docker:editor", "webapp:sheet"), catalog.available.map { it.key })
        assertEquals(AppAvailability.NotInstalled, catalog.entries.last().unavailable)
        val stopped = personalPrograms(OwnDockerApps(listOf(OwnDockerApp("editor", webui = "present", running = false))), OwnWebApps())
        assertEquals(AppAvailability.Stopped, stopped.single().unavailable)
    }
}
