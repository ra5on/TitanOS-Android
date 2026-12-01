package io.github.ra5on.titanos.docker

import org.junit.Assert.assertEquals
import org.junit.Test

class DockerVolumeNamesTest {
    /** F11 (App 1.04): im Löschdialog stehen die Volumes mit ganzem Namen, umbrechbar an Trennzeichen. */
    @Test
    fun volumeNamesAreWholeAndBreakAtSeparators() {
        val anon = "3f1c9a7be0d24c55a8e1f0b6d7c2e9a41b8d6f3c0e5a7b9d2c4e6f8a0b1c3d5e"
        assertEquals(anon, breakableName(anon))
        val named = "nextcloud_db-data.v2"
        val shown = breakableName(named)
        assertEquals(named, shown.replace("​", ""))
        assertEquals("nextcloud_​db-​data.​v2", shown)
    }
}
