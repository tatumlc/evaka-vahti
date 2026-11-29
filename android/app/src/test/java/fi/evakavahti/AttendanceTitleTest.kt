package fi.evakavahti

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AttendanceTitleTest {
    private val date = LocalDate.parse("2026-11-28")

    @Test fun namesFollowChildIdsEvenWhenApiListsHaveDifferentOrders() {
        val calendar = wire.decodeFromString<CalendarResponse>(
            """
            {"children":[
              {"id":"a","firstName":"  Ääni-Maria Helena ","preferredName":"Lempinimi","lastName":"Esimerkki"},
              {"id":"b","firstName":"Otso","preferredName":"Toinen nimi"}
            ],"days":[{"date":"2026-11-28","children":[
              {"childId":"b","reservations":[],"attendances":[{"start":"08:30","end":"15:45"}]},
              {"childId":"a","reservations":[],"attendances":[{"start":"08:30","end":null}]}
            ]}]}
            """.trimIndent()
        )
        val result = observe(calendar)
        assertEquals(
            mapOf("Ääni-Maria saapunut hoitoon" to "Saapunut 08:30",
                "Otso lähtenyt hoidosta" to "Toteutunut 08:30–15:45"),
            result.notices.associate { it.title to it.detail.lines()[1] }
        )
        val state = state(calendar).copy(watches = mapOf(Watch.ATTEND to Monitor(sample = result.sample)))
        assertTrue(calendarObservation(Watch.ATTEND, state, calendar, date).notices.isEmpty())
    }

    @Test fun missingNullAndBlankGivenNamesUsePreferredName() {
        for (field in listOf("", ""","firstName":null""", ""","firstName":"  """")) {
            val child = wire.decodeFromString<Child>(
                """{"id":"a","preferredName":"Lempinimi","lastName":"Esimerkki"$field}"""
            )
            val visits = listOf(Attendance("08:30", "10:00"), Attendance("12:30", null))
            val calendar = CalendarResponse(listOf(child), listOf(
                Day(date.toString(), listOf(ChildDay(child.id, emptyList(), visits)))
            ))
            assertEquals(
                setOf("Lempinimi saapunut hoitoon", "Lempinimi lähtenyt hoidosta"),
                observe(calendar).notices.map { it.title }.toSet()
            )
        }
    }

    private fun state(calendar: CalendarResponse) =
        State(selected = calendar.children.map { it.id }.toSet()).toggle(Watch.ATTEND, true)

    private fun observe(calendar: CalendarResponse): Observation {
        val state = state(calendar)
        val baseline = calendarObservation(Watch.ATTEND, state, calendar.copy(days = emptyList()), date).sample
        val watching = state.copy(watches = mapOf(Watch.ATTEND to Monitor(sample = baseline)))
        return calendarObservation(Watch.ATTEND, watching, calendar, date)
    }
}
