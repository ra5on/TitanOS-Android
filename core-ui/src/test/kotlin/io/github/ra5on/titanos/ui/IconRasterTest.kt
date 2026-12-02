package io.github.ra5on.titanos.ui

import android.graphics.Color
import io.github.ra5on.titanos.ui.components.rasterIcon
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class IconRasterTest {
    @Test fun drawsRealSvgColorsAndMakesInvalidSourcesUseFallback() {
        val svg = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 16 16"><rect width="16" height="16" fill="#227733"/></svg>"""
        val bmp = checkNotNull(rasterIcon(svg.encodeToByteArray()))
        assertEquals(160, bmp.width)
        assertEquals(Color.rgb(0x22, 0x77, 0x33), bmp.getPixel(80, 80))
        assertNull(rasterIcon("<!DOCTYPE svg []>$svg".encodeToByteArray()))
        assertNull(rasterIcon("<html/>".encodeToByteArray()))
    }
}
