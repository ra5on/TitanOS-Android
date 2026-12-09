package io.github.ra5on.titanos.files

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import io.github.ra5on.titanos.model.FileRoot
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TextDraftsTest {
    @Test fun twoWindowsAndAnAccountSwitchKeepIndependentDrafts() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val first = TextDrafts(app, "one")
        val second = TextDrafts(app, "one")
        val root = FileRoot("share/test", "Test", writable = true)
        val seed = first.put(TextDraft(root, "lab.txt", "a", "ab", "one"), null)
        val fromOtherWindow = requireNotNull(second.get(root.id, "lab.txt"))
        val edit = first.put(seed.copy(text = "abc"), seed)
        val fork = second.put(fromOtherWindow.copy(text = "abd"), fromOtherWindow)
        assertNotEquals(edit.copyId, fork.copyId)
        assertEquals(edit, first.get(root.id, "lab.txt", edit.copyId))
        assertEquals(fork, second.get(root.id, "lab.txt", fork.copyId))
        assertTrue(TextDrafts(app, "two").list().isEmpty())
        first.remove(seed)
        assertEquals(2, second.list().size)
        first.remove(edit)
        assertEquals(listOf(fork), second.list())
    }
}
