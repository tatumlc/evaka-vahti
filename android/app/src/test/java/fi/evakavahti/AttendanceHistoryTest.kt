package fi.evakavahti

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class AttendanceHistoryTest {
    private val day = LocalDate.parse("2026-11-27")
    private val displayDay = "27.11.2026"
    private val child = Child("demo", "Testilapsi")
    private val booking = Reservation("TIMES", Times("08:00", "16:00"))
    private fun calendar(vararg visits: Attendance) = CalendarResponse(listOf(child), listOf(
        Day(day.toString(), listOf(ChildDay(child.id, listOf(booking), visits.toList())))
    ))
    private fun observe(state: State, vararg visits: Attendance) =
        calendarObservation(Watch.ATTEND, state, calendar(*visits), day)
    private fun legacy(title: String, text: String) = Entry(1000L, Notice(Watch.ATTEND, title, text))

    @Test fun arrivalAndDepartureUseOneDateAndRecordedTimesInHistoryAndNotification() {
        val initial = State(selected = setOf(child.id)).toggle(Watch.ATTEND, true)
        fun after(sample: Sample) = initial.copy(watches = mapOf(Watch.ATTEND to Monitor(sample = sample)))
        val open = observe(after(observe(initial).sample), Attendance("08:30", null))
        val closed = observe(after(open.sample), Attendance("08:30", "15:45"))
        val arrival = open.notices.single()
        val departure = closed.notices.single()
        assertEquals("Testilapsi saapunut hoitoon", arrival.title)
        assertEquals("Testilapsi lähtenyt hoidosta", departure.title)
        assertEquals("$displayDay\nSaapunut 08:30\nVarattu: 08:00–16:00", arrival.detail)
        assertEquals("$displayDay\nToteutunut 08:30–15:45\nVarattu: 08:00–16:00", departure.detail)
        for ((notice, preview) in listOf(
            arrival to "Saapunut 08:30 · Varattu: 08:00–16:00",
            departure to "Toteutunut 08:30–15:45 · Varattu: 08:00–16:00"
        )) {
            for (detailed in listOf(false, true)) {
                val text = notice.notificationText(detailed)
                assertEquals(notice.title, text.title)
                assertEquals(preview, text.collapsed)
                assertEquals(notice.detail.substringAfter('\n'), text.expanded)
            }
            assertEquals(notice, Entry(1, notice).historyNotice())
            assertEquals(notice, Entry(9876543210L, notice).historyNotice())
        }
        assertTrue(observe(after(closed.sample), Attendance("08:30", "15:45")).notices.isEmpty())
    }

    @Test fun otherWatchesStillRespectDetailPreferenceAndAllNotificationsAreSecret() {
        for (watch in listOf(Watch.MAIL)) {
            val notice = Notice(watch, "Muutos", "Tapahtuman tiedot")
            val hidden = notice.notificationText(false)
            assertEquals("eVaka-vahti: Muutos", hidden.title)
            assertEquals("Tarkemmat tiedot sovelluksen tapahtumahistoriassa.", hidden.collapsed)
            assertEquals(hidden.collapsed, hidden.expanded)
            assertEquals(notice.detail, notice.notificationText(true).expanded)
        }
        assertEquals(android.app.Notification.VISIBILITY_SECRET, lockscreenVisibilityForNotices)
    }

    @Test fun oldOvernightRecordUsesBothDatesOnceWithoutChangingTheSavedEntry() {
        val text = "Testilapsi · 27.11.2026\nToteutunut 26.11.2026 klo 20:30 – 27.11.2026 klo 06:45\n" +
            "Varattu: 26.11.2026 klo 20:00 – 27.11.2026 klo 07:00"
        val entry = legacy("lähtö kirjattu", text)
        val shown = entry.historyNotice()
        assertEquals("Testilapsi lähtenyt hoidosta", shown.title)
        assertEquals("26.11.2026 – 27.11.2026\nToteutunut 20:30–06:45\nVarattu: 20:00–07:00", shown.detail)
        assertEquals(text, entry.notice.detail)
        assertEquals("lähtö kirjattu", entry.notice.title)
    }

    @Test fun reservationsCoveringOtherDatesKeepTheirDayInformation() {
        val dates = VisitDates("27.11.2026", "28.11.2026")
        assertEquals("Alkupäivänä 20:00–23:00", dates.booking(dates.first, "20:00", dates.first, "23:00"))
        assertEquals("Loppupäivänä Varaus ilman kellonaikoja", dates.onDay(dates.last, "Varaus ilman kellonaikoja"))
        val arrival = legacy("saapuminen kirjattu", "27.11.2026\nSaapunut 20:30\n" +
            "Varattu: 27.11.2026 klo 20:00 – 28.11.2026 klo 07:00")
        assertEquals("27.11.2026\nSaapunut 20:30\nVarattu: 20:00 – 28.11.2026 07:00", arrival.historyNotice().detail)
    }

    @Test fun unfamiliarLegacyTextAndOtherWatchesArePreserved() {
        val unknown = legacy("lähtö kirjattu", "Aiemman version tietoa\n08:45")
        assertEquals(unknown.notice.detail, unknown.historyNotice().detail)
        val message = Entry(123, Notice(Watch.MAIL, "UUSI VIESTI", "Avaa viesti eVakassa."))
        assertEquals(message.notice, message.historyNotice())
    }

    @Test fun version012StateRetainsSessionSelectionsHistoryAndDeduplicationSample() {
        val state = wire.decodeFromString<State>("""{
          "owner":"demo","done":true,"login":{"username":"test","password":"fixture"},
          "cookies":["fixture"],"children":[{"id":"demo","firstName":"Testilapsi"}],"selected":["demo"],
          "watches":{"ATTEND":{"generation":"old","checked":1000,"sample":{"from":"2026-11-20","to":"2026-11-27",
            "values":{"demo|2026-11-27|in|08:30":"08:30","demo|2026-11-27|out|08:30":"15:45"}}}},
          "history":[{"at":1000,"notice":{"watch":"ATTEND","title":"lähtö kirjattu",
            "detail":"27.11.2026\nToteutunut 08:30–15:45\nVarattu: 08:00–16:00"}}],
          "lastSuccessful":{"ATTEND":1000},"minutes":15,"detailed":true
        }""")
        val before = wire.encodeToString(state)
        assertEquals("Lähtö kirjattu", state.history.single().historyNotice().title)
        val read = observe(state, Attendance("08:30", "15:45"))
        assertTrue(read.notices.isEmpty())
        assertEquals(state.watches.getValue(Watch.ATTEND).sample, read.sample)
        assertEquals(before, wire.encodeToString(state))
        assertEquals(state, wire.decodeFromString<State>(before))
        assertEquals(setOf(child.id), state.selected)
        assertEquals(Login("test","fixture"), state.login)
        assertEquals(listOf("fixture"), state.cookies)
        assertEquals(1000L, state.history.single().at)
    }
}
