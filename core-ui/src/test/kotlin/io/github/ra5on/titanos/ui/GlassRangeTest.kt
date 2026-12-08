package io.github.ra5on.titanos.ui

import io.github.ra5on.titanos.ui.theme.TitanGlass
import org.junit.Assert.*
import org.junit.Test

class GlassRangeTest {
    @Test fun lightOpacityAndExplicitZero() {
        TitanGlass.clear()
        try {
            for (style in TitanGlass.STYLES) {
                TitanGlass.style = style
                TitanGlass.level = 100
                for (dark in listOf(true, false)) assertEquals(1f, TitanGlass.alpha(dark), 0f)
                TitanGlass.level = -1
                TitanGlass.accountGlass = 0f
                assertEquals(1f, TitanGlass.alpha(false), 0f)
                TitanGlass.accountGlass = 5f
                val high = TitanGlass.alpha(false)
                TitanGlass.accountGlass = 80f
                assertTrue(TitanGlass.alpha(false) < high)
            }
        } finally { TitanGlass.clear() }
    }
}
