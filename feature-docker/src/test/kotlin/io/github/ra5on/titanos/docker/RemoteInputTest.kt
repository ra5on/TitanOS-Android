package io.github.ra5on.titanos.docker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteInputTest {
    private fun mouse(out: List<TouchOut>) = out.filterIsInstance<TouchOut.Mouse>().map { Triple(it.x, it.y, it.buttons) }

    @Test fun tapClicksWhereTheFingerWas() {
        val g = TouchGesture(slop = 8f)
        g.down(100f, 50f, 1)
        g.move(102f, 51f, 1) // unter der Schwelle: bleibt Tippen
        assertEquals(listOf(Triple(100, 50, 0), Triple(100, 50, 1), Triple(100, 50, 0)), mouse(g.up()))
    }

    @Test fun swipeScrollsAgainstTheFingerAndNeverClicks() {
        val g = TouchGesture(slop = 8f)
        g.down(100f, 200f, 1)
        val first = g.move(100f, 170f, 1)
        assertEquals(listOf(Triple(100, 200, 0)), mouse(first)) // Zeiger an den Startpunkt, damit das Richtige rollt
        assertEquals(TouchOut.Wheel(0, 30), first.filterIsInstance<TouchOut.Wheel>().single())
        assertEquals(listOf(TouchOut.Wheel(0, 10)), g.move(100f, 160f, 1))
        assertTrue(g.up().isEmpty())
    }

    @Test fun holdAndReleaseIsARightClick() {
        val g = TouchGesture(slop = 8f)
        g.down(40f, 40f, 1)
        assertEquals(listOf(TouchOut.Hold), g.holdTimeout())
        assertEquals(listOf(Triple(40, 40, 0), Triple(40, 40, 2), Triple(40, 40, 0)), mouse(g.up()))
    }

    @Test fun holdAndDragDragsWithTheLeftButton() {
        val g = TouchGesture(slop = 8f)
        g.down(10f, 10f, 1)
        g.holdTimeout()
        assertEquals(listOf(Triple(10, 10, 0), Triple(10, 10, 1), Triple(60, 10, 1)), mouse(g.move(60f, 10f, 1)))
        assertEquals(listOf(Triple(90, 20, 1)), mouse(g.move(90f, 20f, 1)))
        assertEquals(listOf(Triple(90, 20, 0)), mouse(g.up()))
    }

    @Test fun twoFingersScrollWithoutJumpAndWithoutClick() {
        val g = TouchGesture(slop = 8f)
        g.down(100f, 100f, 1)
        g.down(150f, 100f, 2) // zweiter Finger: Mitte springt, darf kein Rad auslösen
        assertTrue(g.move(150f, 100f, 2).isEmpty())
        assertEquals(listOf(TouchOut.Wheel(0, 20)), g.move(150f, 80f, 2))
        assertTrue(g.up().isEmpty())
    }

    @Test fun mouseButtonsMatchTheWeb() {
        assertEquals(0, mouseBits(false, false, false))
        assertEquals(1, mouseBits(true, false, false))
        assertEquals(2, mouseBits(false, true, false))
        assertEquals(5, mouseBits(true, false, true))
    }

    @Test fun fitLetterboxesAndMapsBack() {
        val f = fit(1000, 1000, 500, 250)!!
        assertEquals(2f, f.scale)
        assertEquals(250f, f.oy)
        val p = f.toRemote(500f, 500f)
        assertEquals(250f, p.x)
        assertEquals(125f, p.y)
        assertNull(fit(0, 100, 10, 10))
    }

    @Test fun phoneKeyboardInputBecomesTextBackspaceAndEnter() {
        assertTrue(imeInput(IME_GUARD).isEmpty())
        assertEquals(listOf(ImeOut.Text("Hallo")), imeInput(IME_GUARD + "Hallo"))
        assertEquals(listOf(ImeOut.Backspace), imeInput(""))
        assertEquals(listOf(ImeOut.Text("ä"), ImeOut.Enter), imeInput(IME_GUARD + "ä\n"))
        assertEquals(listOf(ImeOut.Backspace, ImeOut.Text("x")), imeInput("x"))
    }

    @Test fun externalKeyboardAltGrCharactersGoAsTextNotAsAltShortcuts() {
        // Deutsche Tastatur: AltGr+Q = @ (Android meldet AltGr als rechte Alt-Taste).
        assertEquals(HardKey.Text("@"), hardKey("KeyQ", "@", down = true, altGr = true, ctrl = false, meta = false))
        assertEquals(HardKey.Swallow, hardKey("KeyQ", "@", down = false, altGr = true, ctrl = false, meta = false))
        // Normale Taste: Code und Zeichen wie im Web.
        assertEquals(HardKey.Key("KeyA", "a"), hardKey("KeyA", "a", down = true, altGr = false, ctrl = false, meta = false))
        // Strg+C ohne Zeichen: nur der Code.
        assertEquals(HardKey.Key("KeyC", "KeyC"), hardKey("KeyC", null, down = true, altGr = false, ctrl = true, meta = false))
        // Umlaut auf einer Taste ohne US-Code: als Text.
        assertEquals(HardKey.Text("ü"), hardKey(null, "ü", down = true, altGr = false, ctrl = false, meta = false))
        // Unbekannte Taste ohne Zeichen: an Android zurück.
        assertEquals(HardKey.Pass, hardKey(null, null, down = true, altGr = false, ctrl = false, meta = false))
    }

    @Test fun numpadAndLockKeysHaveTheirDomCodes() {
        assertEquals("Numpad7", domCode(android.view.KeyEvent.KEYCODE_NUMPAD_7))
        assertEquals("NumpadAdd", domCode(android.view.KeyEvent.KEYCODE_NUMPAD_ADD))
        assertEquals("CapsLock", domCode(android.view.KeyEvent.KEYCODE_CAPS_LOCK))
        assertEquals("ContextMenu", domCode(android.view.KeyEvent.KEYCODE_MENU))
    }
}
