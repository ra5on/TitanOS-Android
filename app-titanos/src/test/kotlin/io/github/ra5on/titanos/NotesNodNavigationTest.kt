package io.github.ra5on.titanos

import io.github.ra5on.titanos.home.visiblePrograms
import io.github.ra5on.titanos.workspace.allowedApps
import org.junit.Assert.*
import org.junit.Test

class NotesNodNavigationTest {
    @Test fun onlyShowsEnabledProgramsOnPhoneAndWorkspace() {
        for (role in listOf("user", "admin", "owner")) {
            val names = setOf("notes", "nod")
            assertFalse(visiblePrograms(role, emptyMap()).any { it.id in names })
            assertFalse(allowedApps(role, emptyMap()).any { it.id in names })
            val access = mapOf("notes" to true, "nod" to false)
            assertEquals(listOf("notes"), visiblePrograms(role, access).filter { it.id in names }.map { it.id })
            assertEquals(listOf("notes"), allowedApps(role, access).filter { it.id in names }.map { it.id })
            val both = names.associateWith { true }
            assertEquals(names, visiblePrograms(role, both).filter { it.id in names }.map { it.id }.toSet())
            assertEquals(names, allowedApps(role, both).filter { it.id in names }.map { it.id }.toSet())
        }
    }

    @Test fun webNotesLinkAndNodOpenNativeProgram() {
        assertEquals(LinkTarget.Program("notes", "/notes?app=1"), linkTarget("/notizen?app=1"))
        assertEquals(LinkTarget.Program("nod", "/nod"), linkTarget("/nod"))
        assertEquals(LinkTarget.WebOnly, linkTarget("/notizen-andere-seite"))
    }
}
