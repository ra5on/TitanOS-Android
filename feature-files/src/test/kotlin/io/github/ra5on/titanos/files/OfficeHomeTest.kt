package io.github.ra5on.titanos.files

import io.github.ra5on.titanos.model.FileEntry
import org.junit.Assert.assertEquals
import org.junit.Test

/** 1.09: T-Exel vom Startbildschirm zeigt Ordner und nur passende Dokumente. */
class OfficeHomeTest {
    @Test fun foldersFirstThenMatchingDocuments() {
        val got = officeEntries(
            listOf(
                FileEntry("zahlen.XLSX"), FileEntry("brief.docx"), FileEntry("Archiv", dir = true),
                FileEntry(".versteckt", dir = true), FileEntry("alt.ods"), FileEntry("2024", dir = true), FileEntry("bild.jpg"),
            ),
            listOf("xlsx", "ods", "csv"),
        )
        assertEquals(listOf("2024", "Archiv", "alt.ods", "zahlen.XLSX"), got.map { it.name })
    }
}
