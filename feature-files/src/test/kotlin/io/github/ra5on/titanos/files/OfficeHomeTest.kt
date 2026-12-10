package io.github.ra5on.titanos.files

import io.github.ra5on.titanos.model.FileEntry
import org.junit.Assert.assertEquals
import org.junit.Test
import io.github.ra5on.titanos.net.PinnedOrigin
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient

/** 1.09: T-Exel vom Startbildschirm zeigt Ordner und nur passende Dokumente. */
class OfficeHomeTest {
    @Test fun onlyConfirmedOfficePackagesCanHandleDocuments() {
        val word = WebApp("t-word", version = "1.8.0", installed = true, state = "ready", trusted = true,
            url = "/webapps/t-word/1.8.0/", types = listOf("docx"))
        assertEquals(listOf(word), OfficeChoice.appsFor("docx", listOf(word, word.copy(trusted = false),
            word.copy(trusted = null), word.copy(url = "/webapps/t-pdf/1.8.0/"))))
    }

    @Test fun newFileTypesUseTheTrustedCatalogAndRespectViewerPreferences() {
        val settings = FilesSettings()
        val editor = WebApp("lab-design", version = "1.0", installed = true, state = "ready", trusted = true,
            url = "/webapps/lab-design/1.0/", types = listOf("labproject"))
        assertEquals(true, OfficeChoice.useCatalog("x.labproject", settings))
        assertEquals(editor, OfficeChoice.any("x.labproject", listOf(editor), emptyMap()))
        assertEquals(null, OfficeChoice.any("x.labproject", listOf(editor.copy(installed = false)), emptyMap()))
        assertEquals(false, OfficeChoice.useCatalog("x.labproject", settings.copy(officeDefault = false)))
        assertEquals(false, OfficeChoice.useCatalog("x.pdf", settings))
        assertEquals(true, OfficeChoice.useCatalog("x.pdf", settings.copy(pdfInOffice = true)))
        assertEquals(false, OfficeChoice.useCatalog("x.wav", settings))
    }

    @Test fun browserFallbackUsesOnlyTheInstalledProgramAtThePairedOrigin() {
        val origin = PinnedOrigin("https://nas.example.invalid:8443/".toHttpUrl(), OkHttpClient(), "fixture", false)
        val pdf = WebApp("t-pdf", installed = true, state = "ready", trusted = true, url = "/webapps/t-pdf/1.8.0/")
        assertEquals("https://nas.example.invalid:8443/webapps/t-pdf/1.8.0/", browserProgram(origin, pdf).toString())
        assertEquals(null, browserProgram(origin, pdf.copy(trusted = false)))
        assertEquals(null, browserProgram(origin, pdf.copy(installed = false)))
    }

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
