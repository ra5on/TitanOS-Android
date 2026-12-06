package io.github.ra5on.titanos.mail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** 1.09: Mail zeigt beim Öffnen den letzten Stand vom Handy. */
class MailCacheTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun keepsAccountsFoldersListsAndMessages() {
        val c = MailCache(tmp.newFolder("c"))
        assertNull(c.accounts())
        val acc = listOf(MailAccount(id = "a1", name = "Privat"))
        c.saveAccounts(acc)
        assertEquals(acc, c.accounts())
        val folders = listOf(MailFolder(path = "INBOX", role = "inbox", unread = 3))
        c.saveFolders("a1", folders)
        assertEquals(folders, c.folders("a1"))
        assertNull(c.folders("a2"))
        val snap = ListSnap(listOf(MessageRow(uid = 7, subject = "Hallo"), MessageRow(uid = 5)), total = 40, next = 4)
        c.saveList("a1", "INBOX", snap)
        assertEquals(snap, c.list("a1", "INBOX"))
        assertNull(c.list("a1", "Sent"))
        val m = Message(uid = 7, subject = "Hallo", text = "Text")
        c.saveMessage("a1", "INBOX", m)
        assertEquals(m, c.message("a1", "INBOX", 7))
        c.forgetMessages("a1", "INBOX", listOf(7L))
        assertNull(c.message("a1", "INBOX", 7))
    }

    @Test fun keepsOnlyTheNewestMessages() {
        val dir = tmp.newFolder("c")
        val c = MailCache(dir)
        for (i in 1..(MailCache.MAX_MESSAGES + 5)) {
            c.saveMessage("a", "INBOX", Message(uid = i.toLong()))
            java.io.File(dir, "msg").listFiles()!!.forEach { f -> if (!f.name.endsWith("${MailCache.hash("a\u0000INBOX\u0000$i")}.json")) f.setLastModified(f.lastModified() - 1000) }
        }
        assertEquals(MailCache.MAX_MESSAGES, java.io.File(dir, "msg").listFiles()!!.size)
        assertEquals(Message(uid = (MailCache.MAX_MESSAGES + 5).toLong()), c.message("a", "INBOX", (MailCache.MAX_MESSAGES + 5).toLong()))
    }
}

/** Ohne NAS (kein Netz): Postfächer und Liste kommen aus dem Zwischenspeicher, ohne Fehlerseite. */
class MailCacheModelTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun listShowsCachedRowsWhenTheNasIsAway() = kotlinx.coroutines.runBlocking {
        val c = MailCache(tmp.newFolder("c"))
        c.saveAccounts(listOf(MailAccount(id = "a1", name = "Privat")))
        c.saveFolders("a1", listOf(MailFolder(path = "INBOX", role = "inbox")))
        c.saveList("a1", "INBOX", ListSnap(listOf(MessageRow(uid = 9, subject = "Gespeichert", account = "a1", folder = "INBOX")), total = 1))
        val model = MailModel(MailApi(io.github.ra5on.titanos.net.NasConnection(emptyList(), null)), null, this, autoload = false, cache = c)
        assertEquals(listOf("a1"), model.accounts!!.map { it.id })
        assertEquals("INBOX", model.inboxOf("a1"))
        val list = model.list("a1", "INBOX")
        list.load()
        assertEquals(listOf("Gespeichert"), list.rows.map { it.subject })
        assertEquals(true, list.loaded)
        assertEquals(false, list.loading)
    }
}
