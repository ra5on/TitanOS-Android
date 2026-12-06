package io.github.ra5on.titanos.photos

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.09: Ziel mit Ordnerbrowser, direkt in einen Ordner oder neuer Ordner darin. */
class TargetPickTest {
    @Test fun dirForBothModes() {
        assertEquals("Fotos", TargetPick("Fotos", PlaceMode.Here, "Pixel").dir)
        assertEquals("", TargetPick("", PlaceMode.Here, "Pixel").dir)
        assertEquals("Fotos/Pixel", TargetPick("Fotos", PlaceMode.New, " Pixel ").dir)
        assertEquals("Pixel", TargetPick("", PlaceMode.New, "Pixel").dir)
        assertTrue(TargetPick("", PlaceMode.Here).valid)
        assertFalse(TargetPick("Fotos", PlaceMode.New, "  ").valid)
        assertFalse(TargetPick("Fotos", PlaceMode.New, "../x").valid)
        assertTrue(TargetPick("Fotos", PlaceMode.New, "Handy/Pixel").valid)
    }

    @Test fun crumbsAndParent() {
        assertEquals(listOf("", "Fotos", "Fotos/2024"), crumbs("Fotos/2024"))
        assertEquals(listOf(""), crumbs(""))
        assertEquals("Fotos", parentOf("Fotos/2024"))
        assertEquals("", parentOf("Fotos"))
    }

    @Test fun initialFindsExistingOrNearestParent() = runBlocking {
        val nas = setOf("Fotos", "Fotos/Alt")
        val exists: suspend (String) -> Boolean? = { it in nas }
        // Nichts gewählt: oben in der Freigabe, neuer Ordner mit Gerätenamen.
        assertEquals(TargetPick("", PlaceMode.New, "Pixel"), initialPick(null, "Pixel", exists))
        // Vorhandener Ordner: direkt hinein.
        assertEquals(TargetPick("Fotos/Alt", PlaceMode.Here, "Pixel"), initialPick("Fotos/Alt", "Pixel", exists))
        // Noch nicht angelegt: nächster vorhandener Ordner, der Rest wird neu.
        assertEquals(TargetPick("Fotos", PlaceMode.New, "Pixel 10/Neu"), initialPick("Fotos/Pixel 10/Neu", "Pixel", exists))
        assertEquals(TargetPick("", PlaceMode.New, "Handy Zeus"), initialPick("Handy Zeus", "Pixel", exists))
        // Direkt in die Freigabe.
        assertEquals(TargetPick("", PlaceMode.Here, "Pixel"), initialPick("", "Pixel", exists))
        // Kein Netz: wie gespeichert.
        assertEquals(TargetPick("Fotos/X", PlaceMode.Here, "Pixel"), initialPick("Fotos/X", "Pixel") { null })
    }

    @Test fun emptyDirMeansShareItself() {
        val s = PhotoSettings(root = "share/Patrick", rootName = "Patrick", dir = "")
        assertTrue(s.hasTarget)
        assertEquals("Patrick", s.placeOf(Kind.Photo))
        assertEquals("Patrick › Fotos › Pixel", s.copy(dir = "Fotos/Pixel").placeOf(Kind.Photo))
        val v = s.copy(videoOwnTarget = true, videoRoot = "share/Media", videoRootName = "Media", videoDir = "")
        assertEquals("share/Media", v.rootOf(Kind.Video))
        assertEquals("", v.dirOf(Kind.Video))
    }
}
