package io.github.ra5on.titanos.files

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** F1 (App 1.04): scheitert das Speichern aus der Dateiauswahl, sagt eine Mitteilung, dass die Änderung wartet. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "de")
class SavePendingNoticeTest {
    private val app: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun savePendingIsPostedUnderTheTagOfTheJob() {
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val t = Transfer(7, "Brief.docx", Direction.Upload, "Docs", "share/Docs", "", state = TransferState.Waiting, ownCopy = true)
        TransferNotices.postSavePending(app, t)
        val nm = app.getSystemService(NotificationManager::class.java)
        val posted = shadowOf(nm).activeNotifications.single()
        assertEquals(TransferNotices.tagOf(t), posted.tag)
        val n = posted.notification
        assertEquals("Brief.docx noch nicht auf dem NAS", n.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertTrue(n.extras.getCharSequence(Notification.EXTRA_TEXT).toString().contains("Übertragungen"))
        assertEquals(TransferNotices.CHANNEL, n.channelId)
    }
}
