package io.github.ra5on.titanos.pim.sync

import android.accounts.Account
import android.app.Application
import android.content.ContentProviderClient
import android.content.ContentValues
import android.net.Uri
import android.provider.CalendarContract
import android.provider.ContactsContract
import androidx.test.core.app.ApplicationProvider
import io.github.ra5on.titanos.net.ApiException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import java.time.ZoneId

/**
 * F8 und F10 (App 1.04), mit nachgebauten Kontakten/Kalendern des Handys und
 * einem NAS mit Speicher. Nur Beispieldaten.
 */
@RunWith(RobolectricTestRunner::class)
class PimNoDuplicatesTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val account = Account("test@titan", PimAccount.TYPE)
    private val closers = mutableListOf<AutoCloseable>()

    @After
    fun tearDown() = closers.forEach { it.close() }

    private fun world(authority: String): Pair<FakeSyncProvider, ContentProviderClient> {
        val p = Robolectric.setupContentProvider(FakeSyncProvider::class.java, authority)
        return p to app.contentResolver.acquireContentProviderClient(authority)!!
    }

    private fun nas(kind: String, col: String, readOnly: Boolean = false) = FakePimNas(kind, col, readOnly).also { closers += it }

    private fun Uri.table() = Uri.parse("content://${authority}/${pathSegments[0]}")

    private fun newPhoneContact(p: FakeSyncProvider, name: String): Long {
        val raw = p.insert(ContactsContract.RawContacts.CONTENT_URI.table(), ContentValues().apply {
            put(ContactsContract.RawContacts.ACCOUNT_NAME, account.name); put(ContactsContract.RawContacts.ACCOUNT_TYPE, account.type)
            put(ContactsContract.RawContacts.DIRTY, 1)
        })
        val id = raw.lastPathSegment!!.toLong()
        p.insert(ContactsContract.Data.CONTENT_URI.table(), ContentValues().apply {
            put(ContactsContract.Data.RAW_CONTACT_ID, id)
            put(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
            put(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, name)
            put(ContactsContract.CommonDataKinds.StructuredName.GIVEN_NAME, name.substringBefore(' '))
            put(ContactsContract.CommonDataKinds.StructuredName.FAMILY_NAME, name.substringAfter(' '))
        })
        return id
    }

    private fun liveRaws(p: FakeSyncProvider) = p.rows("raw_contacts", "deleted=0")

    @Test
    fun lostAnswerForANewContactDoesNotCreateASecondOne() {
        val (p, client) = world(ContactsContract.AUTHORITY)
        val nas = nas("contacts", "kontakte")
        newPhoneContact(p, "Erika Muster")
        val sync = ContactsSync(account, PimSyncApi(nas.connection), client, SyncPrefs())

        nas.loseNextPutAnswer = true
        val first = runCatching { sync.run(SyncCounts()) }
        assertTrue(first.exceptionOrNull() is ApiException)
        assertEquals(1, nas.objects.size)

        sync.run(SyncCounts())

        assertEquals("am NAS genau ein Eintrag", 1, nas.objects.size)
        assertEquals("beide Versuche unter demselben Namen", 1, nas.puts.distinct().size)
        val rows = liveRaws(p)
        assertEquals("am Handy genau ein Kontakt", 1, rows.size)
        assertEquals(nas.objects.keys.single(), rows.single()["sourceid"])
        assertEquals(nas.objects.values.single().first, rows.single()["sync1"])
        // Ein weiterer Abgleich ändert nichts mehr.
        sync.run(SyncCounts())
        assertEquals(1, nas.objects.size)
        assertEquals(1, liveRaws(p).size)
    }

    @Test
    fun phoneOnlyContactsStayWhenTheyCannotBeUploaded() {
        // Abgleich der Kontakte aus, und das NAS hat kein beschreibbares Adressbuch: nichts lässt sich hochladen.
        val (p, client) = world(ContactsContract.AUTHORITY)
        val nas = nas("contacts", "geteilt", readOnly = true)
        newPhoneContact(p, "Max Beispiel")
        val sync = ContactsSync(account, PimSyncApi(nas.connection), client, SyncPrefs(contacts = false))
        sync.run(SyncCounts())
        assertEquals("nie hochgeladener Kontakt bleibt am Handy", 1, liveRaws(p).size)
        assertTrue(nas.puts.isEmpty())
        // Kontakte aus dem NAS gehen dagegen wie bisher, wenn ihr Adressbuch aus ist.
        p.insert(ContactsContract.RawContacts.CONTENT_URI.table(), ContentValues().apply {
            put(ContactsContract.RawContacts.ACCOUNT_NAME, account.name); put(ContactsContract.RawContacts.ACCOUNT_TYPE, account.type)
            put(ContactsContract.RawContacts.SOURCE_ID, "alt.vcf"); put(ContactsContract.RawContacts.SYNC4, "geteilt")
        })
        sync.run(SyncCounts())
        assertEquals(listOf<String?>(null), liveRaws(p).map { it["sourceid"] })
    }

    // ---- Kalender ----

    private fun calendarWorld(): Triple<FakeSyncProvider, ContentProviderClient, Long> {
        val (p, client) = world(CalendarContract.AUTHORITY)
        val cal = p.insert(CalendarContract.Calendars.CONTENT_URI.table(), ContentValues().apply {
            put(CalendarContract.Calendars.ACCOUNT_NAME, account.name); put(CalendarContract.Calendars.ACCOUNT_TYPE, account.type)
            put(CalendarContract.Calendars._SYNC_ID, "privat"); put(CalendarContract.Calendars.CAL_SYNC1, "")
        }).lastPathSegment!!.toLong()
        return Triple(p, client, cal)
    }

    private fun newPhoneEvent(p: FakeSyncProvider, cal: Long, title: String) {
        p.insert(CalendarContract.Events.CONTENT_URI.table(), ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, cal); put(CalendarContract.Events.TITLE, title)
            put(CalendarContract.Events.DTSTART, 1_796_000_000_000L); put(CalendarContract.Events.DTEND, 1_796_003_600_000L)
            put(CalendarContract.Events.EVENT_TIMEZONE, "Europe/Berlin"); put(CalendarContract.Events.ALL_DAY, 0)
            put(CalendarContract.Events.DIRTY, 1)
        })
    }

    private fun liveEvents(p: FakeSyncProvider) = p.rows("events", "deleted=0")

    @Test
    fun lostAnswerForANewEventDoesNotCreateASecondOne() {
        val (p, client, cal) = calendarWorld()
        val nas = nas("calendar", "privat")
        newPhoneEvent(p, cal, "Zahnarzt")
        val sync = CalendarSync(account, PimSyncApi(nas.connection), client, SyncPrefs(), ZoneId.of("Europe/Berlin"))

        nas.loseNextPutAnswer = true
        assertTrue(runCatching { sync.run(SyncCounts()) }.exceptionOrNull() is ApiException)
        assertEquals(1, nas.objects.size)

        sync.run(SyncCounts())

        assertEquals("am NAS genau ein Termin", 1, nas.objects.size)
        assertEquals(1, nas.puts.distinct().size)
        val rows = liveEvents(p)
        assertEquals("am Handy genau ein Termin", 1, rows.size)
        assertEquals(nas.objects.keys.single(), rows.single()["_sync_id"])
    }

    @Test
    fun unreadableNasVersionKeepsTheLocalEvent() {
        val (p, client, cal) = calendarWorld()
        val nas = nas("calendar", "privat")
        newPhoneEvent(p, cal, "Elternabend")
        val sync = CalendarSync(account, PimSyncApi(nas.connection), client, SyncPrefs(), ZoneId.of("Europe/Berlin"))
        sync.run(SyncCounts())
        val name = nas.objects.keys.single()
        assertEquals(1, liveEvents(p).size)

        // Am NAS geändert, aber nicht lesbar: der Termin bleibt am Handy (F10).
        nas.objects[name] = "e-kaputt" to "kein iCalendar"
        sync.run(SyncCounts())
        val rows = liveEvents(p)
        assertEquals(1, rows.size)
        assertEquals("Elternabend", rows.single()["title"])
    }
}
