package io.github.ra5on.titanos.files

import io.github.ra5on.titanos.model.FileRoot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** F3 (App 1.04): ein gescheiterter Abruf der Ablagen führt nie zum endgültigen Löschen. */
class RootsCacheTest {
    private val docs = FileRoot("share/Docs", "Docs", kind = "share", writable = true, recycle = true)
    private val media = FileRoot("share/Media", "Media", kind = "share", writable = true)

    @Test
    fun failedFetchIsNeverCachedAsEmpty() {
        var now = 0L
        var down = true
        var calls = 0
        val cache = RootsCache({ calls++; if (down) throw IOException("offline") else listOf(docs) }, clock = { now })
        assertNull(cache.get("a"))
        // Kurz danach wird nicht erneut gefragt (viele Zeilen, ein Abruf).
        now = 1_000
        assertNull(cache.get("a"))
        assertEquals(1, calls)
        // Das NAS ist zurück: der nächste Abruf nach der Pause zählt sofort, nicht erst nach 30 s.
        down = false
        now = 6_000
        assertEquals(listOf(docs), cache.get("a"))
        // Scheitert ein späterer Abruf, gilt der letzte gelungene Stand.
        down = true
        now = 60_000
        assertEquals(listOf(docs), cache.get("a"))
    }

    @Test
    fun cacheIsPerNas() {
        val cache = RootsCache({ nas -> if (nas == "a") listOf(docs) else listOf(media) }, clock = { 0L })
        assertEquals(listOf(docs), cache.get("a"))
        assertEquals(listOf(media), cache.get("b"))
        assertEquals(listOf(docs), cache.get("a"))
    }

    @Test
    fun deleteIsPermanentOnlyWithKnownRootWithoutTrash() {
        // Ablagen unbekannt (Abruf gescheitert): nicht löschen.
        assertNull(RootsCache.permanentDelete(null, "share/Docs", "a.txt"))
        assertNull(RootsCache.permanentDelete(emptyList(), "share/Docs", "a.txt"))
        // Ablage fehlt in der Liste: nicht löschen.
        assertNull(RootsCache.permanentDelete(listOf(media), "share/Docs", "a.txt"))
        assertFalse(RootsCache.permanentDelete(listOf(docs), "share/Docs", "a.txt")!!)
        assertTrue(RootsCache.permanentDelete(listOf(media), "share/Media", "a.txt")!!)
        val bins = media.copy(bins = listOf("Fotos"))
        assertFalse(RootsCache.permanentDelete(listOf(bins), "share/Media", "Fotos/x.jpg")!!)
        assertTrue(RootsCache.permanentDelete(listOf(bins), "share/Media", "Andere/x.jpg")!!)
    }

    @Test
    fun onlySharesVolumesAndUsb() {
        val all = listOf(docs, FileRoot("home", "Home", kind = "home"), FileRoot("usb1", "Stick", kind = "usb"))
        assertEquals(listOf("share/Docs", "usb1"), RootsCache.visible(all).map { it.id })
    }
}
