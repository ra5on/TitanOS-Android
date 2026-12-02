package io.github.ra5on.titanos.home

import org.junit.Assert.*
import org.junit.Test

class OwnedDockTest {
    @Test fun onlyAvailableDesktopAppsFromPairedAccountAreEligible() {
        val docker = OwnDockerApps(listOf(
            OwnDockerApp("jellyfin", "Jellyfin", "/icons/jellyfin.svg", webui = "http://nas:8096"),
            OwnDockerApp("nod-abc", stream = "nod", url = "https://nod.example"),
            OwnDockerApp("../bad", webui = "http://nas:8096"),
            OwnDockerApp("build-job"),
        ))
        val web = OwnWebApps(listOf(
            OwnWebApp("t-word", "T-Word", "/webapps/t-word/1.0/icon.png", "/webapps/t-word/1.0/", "1.0", true, "ready"),
            OwnWebApp("not-installed", url = "/webapps/not-installed/1.0/", version = "1.0", installed = false, state = "ready"),
            OwnWebApp("external", url = "https://example.org", version = "1.0", installed = true, state = "ready"),
        ))
        assertEquals(listOf("docker:jellyfin", "webapp:t-word"), ownedApps(docker, web).map { it.key })
        assertEquals("/icons/jellyfin.svg", ownedApps(docker, web).first().icon)
    }

    @Test fun addReorderRemoveAndPersistCustomAppsAndOpacityWithoutRevealingDenied() {
        val a = "docker:jellyfin"
        val b = "webapp:t-word"
        val hidden = "docker:no-right"
        val allowed = listOf(a, b)
        val start = PhonePrefs(dock = PhoneDock(apps = listOf(DOCK_HOME, hidden), custom = true, opacity = 55))
        val added = dockAdd(dockAdd(start, dockEntries(start.dock, allowed), a), listOf(DOCK_HOME, a), b)
        val moved = dockMove(added, dockEntries(added.dock, allowed), b, -1)
        val stored = sanitizePhone(moved.toJson())
        assertEquals(listOf(DOCK_HOME, b, a), dockEntries(stored.dock, allowed))
        assertEquals(55, stored.dock.opacity)
        assertTrue(hidden in stored.dock.apps)
        val removed = dockRemove(stored, dockEntries(stored.dock, allowed), b)
        assertEquals(listOf(DOCK_HOME, a), dockEntries(removed.dock, allowed))
        assertFalse(b in removed.dock.apps)
        assertEquals(a, programKey(a))
    }
}
