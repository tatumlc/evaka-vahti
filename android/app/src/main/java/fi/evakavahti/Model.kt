// Copyright (c) 2026 Tatu Satoniitty. SPDX-License-Identifier: MIT
package fi.evakavahti

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

val wire = Json { ignoreUnknownKeys = true }
val helsinki: ZoneId = ZoneId.of("Europe/Helsinki")
val fiDate: DateTimeFormatter = DateTimeFormatter.ofPattern("d.M.yyyy")

@Serializable enum class Watch(val label: String, val hint: String) {
    CARE("Hoitoaikavahti", "Uudet, muuttuneet ja poistetut varaukset."),
    NIGHT("Yöhoitovahti", "Yön yli jatkuvat varaukset ja niiden muutokset."),
    ATTEND("Läsnäolovahti", "eVakaan kirjatut saapumiset ja lähdöt."),
    MAIL("Viestivahti", "Saapuneet viestit ja vastaukset omiin viesteihin.")
}
internal fun String.firstGivenName() = trim().takeWhile { !it.isWhitespace() }.ifBlank { "Lapsi" }

@Serializable data class Child(val id: String, val firstName: String? = null, val preferredName: String = "") {
    val label get() = firstName.orEmpty().ifBlank { preferredName }.firstGivenName()
}
@Serializable data class Login(val username: String, val password: String)
@Serializable data class Notice(val watch: Watch, val title: String, val detail: String, val reply: Boolean = false)
@Serializable data class Entry(val at: Long, val notice: Notice)
@Serializable data class Sample(val values: Map<String,String> = emptyMap(), val from: String = "", val to: String = "", val cursor: Long = 0, val accountId: String? = null)
@Serializable data class Monitor(val generation: String = java.util.UUID.randomUUID().toString(), val sample: Sample? = null, val checked: Long = 0, val error: String = "")
@Serializable data class State(
    val demoStep: Int = 0, val done: Boolean = false, val owner: String = "", val cookies: List<String> = emptyList(),
    val login: Login? = null, val needsLogin: Boolean = false,
    val children: List<Child> = emptyList(), val childrenError: String = "", val selected: Set<String> = emptySet(),
    val watches: Map<Watch,Monitor> = emptyMap(), val lastSuccessful: Map<Watch,Long> = emptyMap(), val history: List<Entry> = emptyList(),
    val detailed: Boolean = false, val minutes: Long = 30
) {
    fun toggle(w: Watch, on: Boolean): State {
        if (on == (w in watches)) return this
        val last = watches[w]?.checked?.takeIf { it > 0 }
        return copy(watches = if (on) watches + (w to Monitor()) else watches - w,
            lastSuccessful = if (last != null) lastSuccessful + (w to last) else lastSuccessful)
    }
    fun select(ids: Set<String>) = if (selected == ids) this else copy(selected = ids,
        watches = watches.mapValues { Monitor() }, lastSuccessful = emptyMap(), history = emptyList())
}
@Serializable data class CalendarResponse(val children: List<Child>, val days: List<Day>)
@Serializable data class Day(val date: String, val children: List<ChildDay>)
@Serializable data class ChildDay(val childId: String, val reservations: List<Reservation>, val attendances: List<Attendance>)
@Serializable data class Reservation(val type: String, val range: Times? = null)
@Serializable data class Times(val start: String, val end: String)
@Serializable data class Attendance(val start: String, val end: String?)
@Serializable data class Sender(val id: String, val name: String? = null)
@Serializable data class Message(val id: String, val sender: Sender, val sentAt: String)
@Serializable data class MessageChild(val childId: String)
@Serializable data class ThreadItem(val id: String, val type: String, val title: String? = null,
    val children: List<MessageChild> = emptyList(), val messages: List<Message>? = null,
    val sender: Sender? = null, val lastMessageSentAt: String? = null, val hasUnreadMessages: Boolean = false)
@Serializable data class Page(val pages: Int, val data: List<ThreadItem>)
data class Observation(val sample: Sample, val notices: List<Notice>)

private fun clock(s: String) = LocalTime.parse(s).format(DateTimeFormatter.ofPattern("HH:mm"))
private data class Span(val day: LocalDate, val start: String, val until: LocalDate, val end: String) {
    val night get() = until > day
    fun display() = when {
        start.isEmpty() -> "Ilman kellonaikaa"
        night -> "${day.format(fiDate)} klo $start – ${until.format(fiDate)} klo $end"
        else -> "$start–$end"
    }
}

private fun reservations(days: List<Pair<LocalDate,ChildDay>>): List<Span> {
    val spans = days.flatMap { (day, child) -> child.reservations.map {
        when (it.type) {
            "NO_TIMES" -> Span(day, "", day, "")
            "TIMES" -> {
                val r = requireNotNull(it.range)
                val a = clock(r.start)
                val b = clock(r.end)
                Span(day, a, if (b == "00:00" || b < a) day.plusDays(1) else day, b)
            }
            else -> error("Varaustyyppi")
        }
    } }.distinct().sortedWith(compareBy({ it.day }, { it.start }))
    val result = mutableListOf<Span>()
    for (span in spans) {
        val last = result.lastOrNull()
        val joinsAtMidnight = last != null && span.start == "00:00" && (
            (last.end == "23:59" && last.until.plusDays(1) == span.day) ||
            (last.end == "00:00" && last.until == span.day))
        if (last != null && joinsAtMidnight) {
            result[result.lastIndex] = last.copy(until = span.until, end = span.end)
        } else result += span
    }
    return result
}

// Keep the original per-day event keys in the saved sample. The calendar may
// split a single overnight stay at 23:59/00:00 when staff record its end.
private data class VisitPart(val day: LocalDate, val start: String, val end: String?) {
    fun key(child: String, kind: String) = "$child|$day|$kind|$start"
    val endDay get() = if (end != null && (end < start || end == "00:00")) day.plusDays(1) else day
}

private fun attendanceNotices(
    child: Child, days: List<Pair<LocalDate, ChildDay>>, previous: Sample?
): Map<String, Notice> {
    val bookings = reservations(days)
    val visibleParts = days.flatMap { (day, row) ->
        row.attendances.map { VisitPart(day, clock(it.start), it.end?.let(::clock)) }
    }
    // A temporarily omitted preceding row may already be in the legacy
    // sample. Recover only its observed boundary, never an inferred end.
    val knownStarts = visibleParts.mapTo(mutableSetOf()) { it.day to it.start }
    val remembered = previous?.values.orEmpty().mapNotNull { (key, value) ->
        if (value != "23:59") return@mapNotNull null
        val fields = key.split('|')
        if (fields.size != 4 || fields[0] != child.id || fields[2] != "out") return@mapNotNull null
        val day = LocalDate.parse(fields[1])
        if ((day to fields[3]) in knownStarts) null else VisitPart(day, fields[3], value)
    }
    val parts = (visibleParts + remembered).distinct().sortedWith(compareBy({ it.day }, { it.start }))

    val givenName = child.label
    fun notice(first: VisitPart, lastDay: LocalDate, title: String, actual: String): Notice {
        val dates = VisitDates(first.day.format(fiDate), lastDay.format(fiDate))
        val planned = bookings.filter { span ->
            span.day <= lastDay && span.until >= first.day &&
                !(span.until == first.day && span.day < first.day && span.end == "00:00")
        }.joinToString(", ") { span ->
            val startDay = span.day.format(fiDate)
            if (span.start.isEmpty()) dates.onDay(startDay, "Varaus ilman kellonaikoja")
            else dates.booking(startDay, span.start, span.until.format(fiDate), span.end)
        }.ifEmpty { "Ei varausta" }
        val heading = dates.heading()
        return Notice(Watch.ATTEND, title, "$heading\n$actual\nVarattu: $planned")
    }

    val notices = mutableMapOf<String, Notice>()
    var i = 0
    while (i < parts.size) {
        val first = parts[i++]
        var last = first
        // This is the exact boundary used by eVaka's mergeOverNightRanges.
        // A near miss or an explicit 00:00 departure is a separate visit.
        while (i < parts.size && last.end == "23:59" &&
            last.day.plusDays(1) == parts[i].day && parts[i].start == "00:00") {
            last = parts[i++]
        }
        val end = last.end
        if (end == null || end == "23:59") {
            // An isolated 23:59 may be an artificial boundary. Wait for a
            // definitive end. Even a genuine 23:59 is ambiguous in this API.
            notices[first.key(child.id, "in")] =
                notice(first, first.day, "$givenName saapunut hoitoon", "Saapunut ${first.start}")
        } else {
            notices[last.key(child.id, "out")] =
                notice(first, last.endDay, "$givenName lähtenyt hoidosta", "Toteutunut ${first.start}–$end")
        }
    }
    return notices
}

fun calendarObservation(w: Watch, state: State, response: CalendarResponse, today: LocalDate): Observation {
    val rows = mutableMapOf<String,String>()
    val attendance = mutableMapOf<String, Notice>()
    val from = if (w == Watch.ATTEND) today.minusDays(7) else today.minusDays(1)
    val to = if (w == Watch.ATTEND) today else today.plusDays(30)
    val authorized = response.children.map { it.id }.toSet()
    val allowed = state.selected.intersect(authorized)
    for (child in allowed) {
        val days = response.days.flatMap { day -> day.children.filter { it.childId == child }.map { LocalDate.parse(day.date) to it } }
        if (w == Watch.ATTEND) {
            attendance += attendanceNotices(response.children.first { it.id == child }, days, state.watches[w]?.sample)
            for ((d, c) in days.filter { it.first in from..to }) for (a in c.attendances) {
                val arrival = clock(a.start)
                rows["$child|$d|in|$arrival"] = arrival
                if (a.end != null) rows["$child|$d|out|$arrival"] = clock(a.end)
            }
        } else {
            reservations(days).filter { it.day in from..to && (w != Watch.NIGHT || it.night) }
                .groupBy { "$child|${it.day}|${if (it.night) "night" else "day"}" }
                .forEach { (k, v) -> rows[k] = v.joinToString(", ") { it.display() } }
        }
    }
    val previous = state.watches[w]?.sample
    // A recorded visit can disappear temporarily during corrections. Remember seen
    // arrivals and departures only inside the authorized, bounded attendance window.
    if (w == Watch.ATTEND && previous != null) {
        for ((key, value) in previous.values) {
            val (child, date) = key.split('|')
            if (child in allowed && date >= from.toString() && date <= to.toString()) rows.putIfAbsent(key, value)
        }
    }
    val sample = Sample(rows, from.toString(), to.toString())
    val old = previous ?: return Observation(sample, emptyList())
    val notices = mutableListOf<Notice>()
    for (key in (rows.keys + old.values.keys).sorted()) {
        val (id, date, kind) = key.split('|')
        if (id !in allowed || date < sample.from || date > sample.to || date < old.from || (w != Watch.ATTEND && date > old.to)) continue
        if (w == Watch.CARE && kind == "night" && Watch.NIGHT in state.watches) continue
        val before = old.values[key]
        val after = rows[key]
        if (before == after) continue
        val recordDay = LocalDate.parse(date)
        val dateText = recordDay.format(fiDate)
        val label = response.children.first { it.id == id }.label
        if (w == Watch.ATTEND) {
            if (after != null) attendance[key]?.let(notices::add)
        } else {
            val subject = if (kind == "night") "Yöhoitovaraus" else "Hoitoaikavaraus"
            // No stable booking IDs in the citizen calendar. Remove unchanged slots
            // first, then pair remaining slots in calendar order within this day.
            val oldSlots = before?.split(", ").orEmpty()
            val newSlots = after?.split(", ").orEmpty()
            val removed = oldSlots.filterNot { it in newSlots }
            val added = newSlots.filterNot { it in oldSlots }
            for (i in 0 until maxOf(removed.size, added.size)) {
                val prior = removed.getOrNull(i)
                val next = added.getOrNull(i)
                val change = when { prior == null -> "lisätty"; next == null -> "poistettu"; else -> "muuttunut" }
                val detail = bookingDetail(label, dateText, prior, next)
                notices += Notice(w, "$subject $change", detail)
            }
        }
    }
    return Observation(sample, notices)
}
