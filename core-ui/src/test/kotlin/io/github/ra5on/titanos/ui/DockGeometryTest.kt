package io.github.ra5on.titanos.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import io.github.ra5on.titanos.ui.components.DockGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Ablegen im Dock: Platz unter dem Finger bei Seiten und beim fließenden Dock (1.08). */
class DockGeometryTest {
    private fun geo(count: Int) = DockGeometry().apply { rect = Rect(0f, 1000f, 540f, 1080f); this.count = count }

    @Test
    fun pagesCountWholeSlots() {
        val g = geo(12).apply { perView = 6; page = 1 }
        assertEquals(6, g.slotAt(Offset(10f, 1040f), 0f))
        assertEquals(11, g.slotAt(Offset(530f, 1040f), 0f))
        assertNull(g.slotAt(Offset(10f, 900f), 20f))
    }

    @Test
    fun scrollingFollowsTheOffset() {
        val g = geo(20).apply { scrolling = true; itemWidth = 100f; scrolled = 250f }
        // 250 px gescrollt: am linken Rand steht Platz 2 (halb), bei x = 60 schon Platz 3.
        assertEquals(2, g.slotAt(Offset(40f, 1040f), 0f))
        assertEquals(3, g.slotAt(Offset(60f, 1040f), 0f))
        assertEquals(20, geo(20).apply { scrolling = true; itemWidth = 100f; scrolled = 5000f }.slotAt(Offset(530f, 1040f), 0f))
    }

    @Test
    fun pinnedStartStaysFirst() {
        val g = geo(20).apply { scrolling = true; pinned = true; itemWidth = 100f; scrolled = 300f }
        // Auf Start abgelegt: gleich dahinter.
        assertEquals(1, g.slotAt(Offset(50f, 1040f), 0f))
        // Rechts davon zählt der Scrollstand der übrigen Plätze.
        assertEquals(4, g.slotAt(Offset(110f, 1040f), 0f))
    }
}
