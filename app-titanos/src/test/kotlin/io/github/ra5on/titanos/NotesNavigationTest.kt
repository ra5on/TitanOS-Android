package io.github.ra5on.titanos

import io.github.ra5on.titanos.home.visiblePrograms
import io.github.ra5on.titanos.workspace.allowedApps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test

class NotesNavigationTest {
    @Test fun onlyShowsEnabledNotesOnPhoneAndWorkspace() {
        for (role in listOf("user", "admin", "owner")) {
            assertFalse(visiblePrograms(role, emptyMap()).any { it.id == "notes" })
            assertFalse(allowedApps(role, emptyMap()).any { it.id == "notes" })
            assertEquals(listOf("notes"), visiblePrograms(role, mapOf("notes" to true)).filter { it.id == "notes" }.map { it.id })
            assertEquals(listOf("notes"), allowedApps(role, mapOf("notes" to true)).filter { it.id == "notes" }.map { it.id })
            // Ein persönlicher Nod kommt aus /apps/mine. Ein Dienstschalter allein erteilt keine Freigabe.
            assertFalse(visiblePrograms(role, mapOf("nod" to true)).any { it.id == "nod" })
            assertFalse(allowedApps(role, mapOf("nod" to true)).any { it.id == "nod" })
        }
    }

    @Test fun webNotesLinkOpensNativeProgram() {
        assertEquals(LinkTarget.Program("notes", "/notes?app=1"), linkTarget("/notizen?app=1"))
        assertNotEquals(LinkTarget.Program("nod", "/nod"), linkTarget("/nod"))
        assertEquals(LinkTarget.WebOnly, linkTarget("/notizen-andere-seite"))
    }
}
