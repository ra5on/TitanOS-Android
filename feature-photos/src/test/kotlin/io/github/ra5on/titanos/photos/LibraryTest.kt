package io.github.ra5on.titanos.photos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

/** Regeln der Foto-App (1.08) ohne Android. */
class LibraryTest {
    private val utc = ZoneOffset.UTC

    private fun li(id: Long, date: String, folder: String = "DCIM/Camera/", bucket: String = "Camera", kind: Kind = Kind.Photo, fav: Boolean = false, name: String = "IMG_$id.jpg") =
        LibItem(
            MediaItem(Media(id, kind, name, folder, 10, LocalDate.parse(date).atStartOfDay(utc).toInstant().plusSeconds(id), 1, bucket), "external_primary", bucket),
            favorite = fav,
        )

    private val all = listOf(
        li(1, "2026-12-06"),
        li(2, "2025-12-06", fav = true),
        li(3, "2023-12-06", folder = "Pictures/WhatsApp/", bucket = "WhatsApp Images"),
        li(4, "2024-03-14", kind = Kind.Video, name = "VID_4.mp4"),
        li(5, "2023-12-06", folder = "Pictures/WhatsApp/", bucket = "WhatsApp Images"),
    )

    @Test
    fun shelvesFilterAndSortNewestFirst() {
        assertEquals(listOf(1L, 2L, 4L, 5L, 3L), shelfItems(all, emptyList(), Shelf.All).map { it.id })
        assertEquals(listOf(2L), shelfItems(all, emptyList(), Shelf.Favorites).map { it.id })
        assertEquals(listOf(4L), shelfItems(all, emptyList(), Shelf.Videos).map { it.id })
        assertEquals(listOf(5L, 3L), shelfItems(all, emptyList(), Shelf.Folder("Pictures/WhatsApp/", "WhatsApp")).map { it.id })
        assertEquals(listOf(9L), shelfItems(all, listOf(li(9, "2020-01-01")), Shelf.Trash).map { it.id })
    }

    @Test
    fun shelfKeysSurviveRotation() {
        for (s in listOf(Shelf.All, Shelf.Favorites, Shelf.Videos, Shelf.Trash, Shelf.Folder("Pictures/My Album/", "My Album"))) {
            assertEquals(s, Shelf.of(s.key()))
        }
    }

    @Test
    fun albumsCameraFirstThenBySize() {
        val albums = albumsOf(all)
        assertEquals(listOf("DCIM/Camera/", "Pictures/WhatsApp/"), albums.map { it.path })
        assertEquals(3, albums[0].count)
        // Titelbild ist die neueste Aufnahme.
        assertEquals(1L, albums[0].cover)
        assertEquals("WhatsApp Images", albums[1].name)
    }

    @Test
    fun memoriesSameDayEarlierYears() {
        val m = memories(all, LocalDate.of(2026, 12, 6), utc)
        assertEquals(listOf(1, 3), m.map { it.first })
        assertEquals(listOf(2L), m[0].second.map { it.id })
        assertEquals(listOf(5L, 3L), m[1].second.map { it.id })
        assertTrue(memories(all, LocalDate.of(2026, 7, 1), utc).isEmpty())
    }

    @Test
    fun searchByNameAlbumYearAndMonth() {
        val months = listOf("Januar", "Februar", "März", "April", "Mai", "Juni", "Juli", "August", "September", "Oktober", "November", "Dezember")
        assertEquals(listOf(4L), searchLibrary(all, "märz", months, utc).map { it.id })
        assertEquals(listOf(3L, 5L), searchLibrary(all, "whatsapp 2023", months, utc).map { it.id })
        assertEquals(listOf(4L), searchLibrary(all, "VID", months, utc).map { it.id })
        assertEquals(all, searchLibrary(all, "  ", months, utc))
        assertTrue(searchLibrary(all, "urlaub", months, utc).isEmpty())
    }

    @Test
    fun pinchChangesColumnsOneStep() {
        assertEquals(3, columnsAfterZoom(4, 1.4f))
        assertEquals(5, columnsAfterZoom(4, 0.7f))
        assertEquals(4, columnsAfterZoom(4, 1.1f))
        assertEquals(2, columnsAfterZoom(2, 2f))
        assertEquals(7, columnsAfterZoom(7, 0.3f))
    }

    @Test
    fun dragSelectsRangeBothWays() {
        val ids = listOf(10L, 11L, 12L, 13L, 14L)
        assertEquals(setOf(11L, 12L, 13L), rangeIds(ids, 1, 3))
        assertEquals(setOf(11L, 12L, 13L), rangeIds(ids, 3, 1))
        assertEquals(setOf(14L), rangeIds(ids, 9, 9))
        assertTrue(rangeIds(emptyList(), 0, 3).isEmpty())
    }

    @Test
    fun motionPhotoOffsetFromXmp() {
        assertEquals(123456L, MotionPhoto.videoLengthFromXmp("""<x GCamera:MicroVideo="1" GCamera:MicroVideoOffset="123456"/>"""))
        val container = """
            <Container:Directory><rdf:Seq>
            <rdf:li><Container:Item Item:Mime="image/jpeg" Item:Semantic="Primary" Item:Length="0" Item:Padding="0"/></rdf:li>
            <rdf:li><Container:Item Item:Length="2048000" Item:Mime="video/mp4" Item:Semantic="MotionPhoto"/></rdf:li>
            </rdf:Seq></Container:Directory>"""
        assertEquals(2048000L, MotionPhoto.videoLengthFromXmp(container))
        assertNull(MotionPhoto.videoLengthFromXmp("""<Container:Item Item:Semantic="Primary" Item:Length="0"/>"""))
        assertNull(MotionPhoto.videoLengthFromXmp("no xmp"))
        assertTrue(MotionPhoto.looksLikeMp4(byteArrayOf(0, 0, 0, 0x18, 'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte())))
        assertFalse(MotionPhoto.looksLikeMp4(ByteArray(8)))
        assertTrue(MotionPhoto.candidate("PXL_20261206.MP.jpg"))
        assertFalse(MotionPhoto.candidate("VID_1.mp4"))
    }

    @Test
    fun exposureAndMegapixels() {
        assertEquals("1/120 s", exposureText(1 / 120.0))
        assertEquals("2 s", exposureText(2.0))
        assertNull(exposureText(0.0))
        assertNull(megapixels(0, 100))
    }
}
