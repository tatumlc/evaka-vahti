package fi.evakavahti

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class BookingTextTest {
    private val child = Child("a", "Eemil Toivo Kristian")
    private val day = LocalDate.parse("2026-12-07")

    private fun calendar(start: String, end: String) = CalendarResponse(listOf(child), listOf(
        Day(day.toString(), listOf(ChildDay(child.id, listOf(Reservation("TIMES", Times(start, end))), emptyList())))
    ))

    @Test fun selectedChildAndHoursAreVisibleWithDetailsOffAndSameDataIsSilent() {
        assertEquals("Eemil", child.label)
        for (watch in listOf(Watch.NIGHT, Watch.CARE)) {
            val end = if (watch == Watch.NIGHT) "08:00" else "20:00"
            val response = calendar("18:00", end)
            val state = State(selected = setOf(child.id)).toggle(watch, true)
            val baseline = calendarObservation(watch, state, response.copy(days = emptyList()), day).sample
            fun after(sample: Sample) = state.copy(watches = mapOf(watch to Monitor(sample = sample)))
            val first = calendarObservation(watch, after(baseline), response, day)
            val date = if (watch == Watch.NIGHT) "7.12.2026 – 8.12.2026" else "7.12.2026"
            val subject = if (watch == Watch.NIGHT) "Yöhoitovaraus" else "Hoitoaikavaraus"
            val notice = first.notices.single()
            val display = notice.notificationText(false)
            assertEquals("$subject lisätty", display.title)
            assertEquals("Eemil · $date\nNyt: 18:00–$end", display.expanded)
            assertEquals("Nyt: 18:00–$end · Eemil · $date", display.collapsed)
            assertEquals(display.expanded, Entry(1,notice).historyNotice().detail)
            if (watch == Watch.NIGHT) {
                assertEquals("7.12.2026 klo 18:00 – 8.12.2026 klo 08:00", first.sample.values.values.single())
                assertTrue(calendarObservation(watch, after(first.sample), response, day.plusDays(1)).notices.isEmpty())
            }
            val removed = calendarObservation(watch, after(first.sample), response.copy(days = emptyList()), day).notices.single()
            assertEquals("$subject poistettu", removed.title)
            assertEquals("Eemil · $date\nPoistettu: 18:00–$end", removed.notificationText(false).expanded)
            assertEquals(removed.detail, Entry(1, removed).historyNotice().detail)
            val changed = calendarObservation(watch, after(first.sample), calendar("19:00", end), day)
            assertEquals("Eemil · $date\nEnnen: 18:00–$end\nNyt: 19:00–$end", changed.notices.single().notificationText(false).expanded)
            assertTrue(calendarObservation(watch, after(changed.sample), calendar("19:00", end), day).notices.isEmpty())
        }
    }

    @Test fun monthAndYearBoundariesAndOldHistory() {
        for ((a,b) in listOf("30.11.2026" to "1.12.2026", "31.12.2026" to "1.1.2027")) {
            val detail = "Eemil Toivo Kristian · $a\nNyt: $a klo 18:00 – $b klo 08:00"
            val entry = Entry(1, Notice(Watch.CARE,"Yöhoitovaraus lisätty",detail))
            assertEquals("Eemil · $a – $b\nNyt: 18:00–08:00", entry.historyNotice().detail)
            assertEquals(detail, entry.notice.detail)
        }
        val extended = bookingDetail("Eemil", "7.12.2026", "7.12.2026 klo 18:00 – 8.12.2026 klo 08:00",
            "7.12.2026 klo 18:00 – 9.12.2026 klo 08:00")
        assertEquals("Eemil · 7.12.2026 – 8.12.2026\nEnnen: 18:00–08:00\nEemil · 7.12.2026 – 9.12.2026\nNyt: 18:00–08:00", extended)
    }
}
