package io.github.ra5on.titanos.workspace

import org.junit.Assert.assertEquals
import org.junit.Test

class DockGestureTest {
    @Test fun reordersAndUnpinsWithoutRemovingTheProgram() {
        val pinned = listOf("app:files", "docker:immich", "webapp:tword")
        val coords = pinned.withIndex().associate { it.value to (30f + 50f * it.index) }
        assertEquals(listOf("docker:immich", "app:files", "webapp:tword"), dockDragResult(pinned, pinned[1], coords, -52f, 0f, 40f))
        assertEquals(listOf("app:files", "webapp:tword", "docker:immich"), dockDragResult(pinned, pinned[1], coords, 53f, 0f, 40f))
        assertEquals(listOf("app:files", "webapp:tword"), dockDragResult(pinned, pinned[1], coords, 0f, -60f, 40f))
        assertEquals(pinned, dockDragResult(pinned, "docker:other", coords, 0f, -60f, 40f))
    }
}
