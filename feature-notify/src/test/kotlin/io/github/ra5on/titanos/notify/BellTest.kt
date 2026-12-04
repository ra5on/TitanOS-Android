package io.github.ra5on.titanos.notify

import org.junit.Assert.*
import org.junit.Test

class BellTest {
    @Test fun serverReadAndDismissUseTimeNotPushSequence() {
        val t = "2026-11-01T01:02:03.123Z"
        val note = Note("epoch-99", time = t, title = "Test")
        val bell = Bell(listOf(BellMessage(7, t, "Test")), listOf(t))
        val current = bell.reconcile(InboxState(items = listOf(note)), note.millis)
        assertEquals(setOf(note.id), current.read)
        assertEquals(t, current.items.single().bellTime)
        val deleted = Inbox.delete(current, listOf(note.id), note.millis)
        assertTrue(bell.dismissed(deleted, note.millis).isEmpty())
        assertEquals(listOf(7), bell.dismissed(deleted, note.millis + 11000))
        val rebooted = Bell(listOf(BellMessage(3, t, "Test")))
        assertEquals(listOf(3), rebooted.dismissed(deleted, note.millis + 11000))
        val restored = Inbox.restore(deleted, current.items, current.read)
        assertTrue(rebooted.dismissed(restored, note.millis + 11000).isEmpty())
    }
}
