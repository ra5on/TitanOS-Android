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

    @Test fun svgWithoutViewBoxFillsTheTileAndDarkIconsGetAPlate() {
        // Wie das Ollama-Logo: feste Größe, keine viewBox, schwarz auf durchsichtig.
        val svg = """<svg xmlns="http://www.w3.org/2000/svg" width="20" height="20"><rect x="6" y="2" width="8" height="16" fill="#000"/></svg>"""
        val bmp = checkNotNull(rasterIcon(svg.encodeToByteArray()))
        assertEquals(160, bmp.width)
        // Ecke: helle Fläche statt durchsichtig; Mitte: das Symbol, groß gezeichnet.
        val corner = bmp.getPixel(40, 20)
        assertEquals(255, Color.alpha(corner))
        assertTrue(Color.red(corner) > 200)
        assertEquals(Color.BLACK, bmp.getPixel(80, 80))
        assertEquals(Color.BLACK, bmp.getPixel(80, 60))
    }

    @Test fun colorfulIconsStayWithoutPlate() {
        val svg = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20"><circle cx="10" cy="10" r="6" fill="#ff3355"/></svg>"""
        val bmp = checkNotNull(rasterIcon(svg.encodeToByteArray()))
        assertEquals(0, Color.alpha(bmp.getPixel(2, 2)))
    }

    @Test fun svgWithViewBoxAndFixedSizeFillsTheTile() {
        // Wie das echte Ollama-Logo: viewBox und feste width/height (17 × 25), sonst winzig oben links.
        val svg = """<svg width="17" height="25" viewBox="0 0 17 25" xmlns="http://www.w3.org/2000/svg"><rect x="2" y="2" width="13" height="21" fill="#000"/></svg>"""
        val bmp = checkNotNull(rasterIcon(svg.encodeToByteArray()))
        assertEquals(Color.BLACK, bmp.getPixel(80, 80))
        assertEquals(Color.BLACK, bmp.getPixel(80, 120))
    }
}
