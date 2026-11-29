// Copyright (c) 2026 Tatu Satoniitty. SPDX-License-Identifier: MIT
package fi.evakavahti

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.io.File

class AttendanceDetailsTest {
    private val today = LocalDate.parse("2026-11-24")
    private val child = Child("a", "Testilapsi")
    private val initial = State(selected=setOf("a")).toggle(Watch.ATTEND,true)
    private fun timed(start: String,end: String) = Reservation("TIMES",Times(start,end))
    private fun row(bookings: List<Reservation>, visit: Attendance? = null) =
        ChildDay("a",bookings,listOfNotNull(visit))
    private fun calendar(vararg days: Day) = CalendarResponse(listOf(child),days.toList())
    private val empty = calendar(Day(today.toString(),listOf(row(emptyList()))))
    private fun check(c: CalendarResponse,s: State=initial) = calendarObservation(Watch.ATTEND,s,c,today)
    private fun saved(c: CalendarResponse) = initial.copy(watches=mapOf(Watch.ATTEND to Monitor(sample=check(c).sample)))
    private val baseline = saved(empty)
    private fun visits(r: ChildDay) = calendar(Day(today.toString(),listOf(r)))
    @Test fun arrivalAndDepartureUseBookedAndRecordedTimes() {
        val r=row(listOf(timed("08:00","16:00")),Attendance("08:30","15:45"))
        val open=visits(r.copy(attendances=listOf(Attendance("08:30",null))))
        assertEquals("24.11.2026\nSaapunut 08:30\nVarattu: 08:00–16:00",check(open,baseline).notices.single().detail)
        val expected="24.11.2026\nToteutunut 08:30–15:45\nVarattu: 08:00–16:00"
        assertEquals(expected,check(visits(r),saved(open)).notices.single().detail)
        assertEquals(expected,check(visits(r),baseline).notices.single().detail)
    }
    @Test fun emptyUntimedAndMultipleBookingsStayDistinct() {
        val visit=Attendance("09:30",null)
        assertTrue(check(visits(row(emptyList(),visit)),baseline).notices.single().detail.endsWith("Varattu: Ei varausta"))
        val mixed=row(listOf(timed("07:00","09:00"),Reservation("NO_TIMES"),timed("13:00","18:00")),visit)
        assertTrue(check(visits(mixed),baseline).notices.single().detail.endsWith("Varaus ilman kellonaikoja, 07:00–09:00, 13:00–18:00"))
    }
    @Test fun lateNightDepartureUsesJoinedReservationAndCorrectChild() {
        val first=Day("2026-11-22", listOf(row(listOf(timed("21:00","23:59")),Attendance("21:12",null))))
        val next=Day("2026-11-23", listOf(row(listOf(timed("00:00","07:00"))),
            ChildDay("other",listOf(timed("10:00","15:00")),emptyList())))
        val closed=first.copy(children=listOf(first.children.single().copy(attendances=listOf(Attendance("21:12","06:50")))))
        val n=check(calendar(closed,next),saved(calendar(first,next))).notices.single()
        assertEquals("22.11.2026 – 23.11.2026\nToteutunut 21:12–06:50\nVarattu: 21:00–07:00",n.detail)
    }
    @Test fun splitOvernightStayProducesOnlyTheRealDepartureOnTheNewDay() {
        val start = Day(today.toString(),listOf(row(listOf(timed("20:00","23:59")),Attendance("20:15",null))))
        val old = saved(calendar(start))
        val next = today.plusDays(1)
        val first = start.copy(children=listOf(start.children.single().copy(attendances=listOf(Attendance("20:15","23:59")))))
        val second = Day(next.toString(),listOf(row(listOf(timed("00:00","08:00")),Attendance("00:00","07:45"))))
        val update = calendarObservation(Watch.ATTEND,old,calendar(first,second),next)
        val notice = update.notices.single()
        assertEquals("Testilapsi lähtenyt hoidosta",notice.title)
        assertTrue(notice.detail.contains("24.11.2026 – 25.11.2026\nToteutunut 20:15–07:45"))
        assertTrue(notice.detail.endsWith("Varattu: 20:00–08:00"))
        assertTrue(calendarObservation(Watch.ATTEND,old.copy(watches=mapOf(Watch.ATTEND to Monitor(sample=update.sample))),calendar(first,second),next).notices.isEmpty())
    }
    @Test fun midnightBoundaryWaitsForActualDeparture() {
        val evening=Day("2026-11-23",listOf(row(emptyList(),Attendance("18:45","23:59"))))
        val pending=calendar(evening)
        val seen=check(pending,baseline).notices.single()
        assertEquals("Testilapsi saapunut hoitoon",seen.title)
        assertTrue(check(pending,saved(pending)).notices.isEmpty())
        val morning=Day(today.toString(),listOf(row(emptyList(),Attendance("00:00",null))))
        val continued=calendar(evening,morning)
        assertTrue(check(continued,saved(pending)).notices.isEmpty())
        val done=calendar(evening,Day(today.toString(),listOf(row(emptyList(),Attendance("00:00","06:10")))))
        val departure=check(done,saved(continued)).notices.single()
        val incompleteResponse = calendar(done.days.last())
        assertEquals(departure,check(incompleteResponse,saved(continued)).notices.single())
        assertTrue(departure.detail.contains("23.11.2026 – 24.11.2026\nToteutunut 18:45–06:10"))
    }
    @Test fun nearMidnightGapAndDifferentChildrenRemainSeparate() {
        val eve=Day("2026-11-23",listOf(row(emptyList(),Attendance("20:30","23:58"))))
        val morning=Day(today.toString(),listOf(row(emptyList(),Attendance("00:00","07:30")),
            ChildDay("b",listOf(timed("12:00","17:00")),listOf(Attendance("13:00",null)))))
        val c=CalendarResponse(listOf(child,Child("b","Toinen")),listOf(eve,morning))
        val result=check(c,baseline.copy(selected=setOf("a","b"))).notices
        assertEquals(3,result.size)
        assertTrue(result.any { it.title == "Toinen saapunut hoitoon" && it.detail.endsWith("Varattu: 12:00–17:00") })
        assertTrue(result.any { it.detail.contains("Toteutunut 00:00–07:30") && it.detail.endsWith("Ei varausta") })
        assertTrue(result.any { it.detail.contains("Toteutunut 20:30–23:58") })
    }
    @Test fun oldSnapshotAndBookingOnlyEditStaySilent() {
        val legacy=wire.decodeFromString<State>("""{"selected":["a"],"watches":{"ATTEND":{"generation":"old","sample":{"values":{"a|2026-11-24|in|08:30":"08:30"},"from":"2026-11-17","to":"2026-11-24"}}}}""")
        val c=visits(row(listOf(timed("08:00","17:45")),Attendance("08:30",null)))
        assertTrue(check(c,legacy).notices.isEmpty())
        assertEquals(legacy.watches.getValue(Watch.ATTEND).sample,check(c,legacy).sample)
        val closed=visits(row(emptyList(),Attendance("08:30","16:05")))
        assertEquals("Testilapsi lähtenyt hoidosta",check(closed,legacy).notices.single().title)
        assertTrue(check(closed,saved(closed)).notices.isEmpty())
        assertTrue(check(closed,initial).notices.isEmpty())
        assertTrue(State().watches.isEmpty())
    }
    @Test fun newsShowsBundledVersionsAndChanges() {
        val entries = releaseNotes(File("../../CHANGELOG.md").readText())
        assertEquals("0.1.6-test", entries.first().first)
        val notes = entries.toMap()
        assertTrue(notes.getValue("0.1.3").contains("kuvakaappausten"))
        assertTrue(notes.getValue("0.1.2-test").contains("varatut hoitoajat"))
        assertTrue(notes.getValue("0.1.1-test").contains("viestivahdit"))
    }
}
