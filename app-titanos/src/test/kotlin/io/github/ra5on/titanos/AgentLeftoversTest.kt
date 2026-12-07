package io.github.ra5on.titanos

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 1.09: Was der eingebaute KI-Agent bis 1.08 abgelegt hat, geht beim Start; Fremdes bleibt. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AgentLeftoversTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun theOldAgentsFilesPrefsAndChannelGo() {
        val chats = context.filesDir.resolve("agent-titanos-n1.json").apply { writeText("{}") }
        val other = context.filesDir.resolve("photos-n1.json").apply { writeText("{}") }
        context.getSharedPreferences("agent-device", Context.MODE_PRIVATE).edit().putBoolean("x", true).commit()
        context.getSharedPreferences("agent-talk", Context.MODE_PRIVATE).edit().putBoolean("x", true).commit()
        val shared = context.cacheDir.resolve("agent-share").apply { mkdirs(); resolve("bild.jpg").writeText("x") }
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("agent-answers", "Agent", NotificationManager.IMPORTANCE_DEFAULT))

        forgetAgentLeftovers(context)

        assertFalse(chats.exists())
        assertTrue(other.exists())
        assertFalse(context.getSharedPreferences("agent-device", Context.MODE_PRIVATE).contains("x"))
        assertFalse(context.getSharedPreferences("agent-talk", Context.MODE_PRIVATE).contains("x"))
        assertFalse(shared.exists())
        assertNull(nm.getNotificationChannel("agent-answers"))
    }
}
