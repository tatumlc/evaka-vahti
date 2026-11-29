package fi.evakavahti

/** The heading supplies the dates for the actual visit and any matching booking. */
internal data class VisitDates(val first: String, val last: String) {
    fun heading(child: String = ""): String {
        val dates = if (first == last) first else "$first – $last"
        return if (child.isBlank()) dates else "$child · $dates"
    }

    private fun dayLabel(day: String): String = when {
        first == last && day == first -> ""
        day == first -> "Alkupäivänä "
        day == last -> "Loppupäivänä "
        else -> "$day "
    }

    fun onDay(day: String, text: String) = dayLabel(day) + text

    fun booking(startDay: String, start: String, endDay: String, end: String): String = when {
        startDay == endDay -> onDay(startDay, "$start–$end")
        first == startDay && last == endDay -> "$start–$end"
        else -> "${onDay(startDay, start)} – ${onDay(endDay, end)}"
    }
}

private const val DATE = """\d{1,2}\.\d{1,2}\.\d{4}"""
private const val CLOCK = """\d{2}:\d{2}"""
private val datedTimes = Regex("""($DATE) klo ($CLOCK) – ($DATE) klo ($CLOCK)""")
private val datedBooking = Regex("""($DATE) (.+)""")
private val oldHeading = Regex("""(?:(.+) · )?($DATE)""")

private data class BookingLine(val prefix: String, val dates: String, val hours: String)

private fun bookingLine(prefix: String, day: String, value: String): BookingLine {
    val interval = datedTimes.matchEntire(value)
    if (interval == null) {
        val hours = if (value == "Ilman kellonaikaa") "Varaus ilman kellonaikoja" else value
        return BookingLine(prefix, day, hours)
    }
    val (startDay, start, endDay, end) = interval.destructured
    return BookingLine(prefix, "$startDay – $endDay", "$start–$end")
}

// Only format comparison values at delivery. Samples keep their original strings.
internal fun bookingDetail(name: String, day: String, before: String?, after: String?): String {
    val lines = listOfNotNull(
        before?.let { bookingLine(if (after == null) "Poistettu" else "Ennen", day, it) },
        after?.let { bookingLine("Nyt", day, it) }
    )
    val child = name.firstGivenName()
    return lines.groupBy { it.dates }.entries.joinToString("\n") { (dates, changes) ->
        val times = changes.joinToString("\n") { "${it.prefix}: ${it.hours}" }
        "$child · $dates\n$times"
    }
}

internal fun Entry.historyNotice(): Notice {
    if (notice.watch == Watch.CARE || notice.watch == Watch.NIGHT) {
        val lines = notice.detail.lines()
        val (name, day) = oldHeading.matchEntire(lines.first())?.destructured ?: return notice
        val values = lines.drop(1)
        if (values.isEmpty() || values.any { !it.startsWith("Ennen: ") && !it.startsWith("Nyt: ") }) return notice
        val prior = values.singleOrNull { it.startsWith("Ennen: ") }
        val next = values.singleOrNull { it.startsWith("Nyt: ") }
        if (listOfNotNull(prior, next).size != values.size) return notice
        return notice.copy(detail = bookingDetail(name, day, prior?.removePrefix("Ennen: "), next?.removePrefix("Nyt: ")))
    }
    if (notice.watch != Watch.ATTEND) return notice
    val shown = legacyAttendance()
    val heading = shown.detail.substringBefore('\n')
    if (" · " !in heading) return shown
    val name = heading.substringBefore(" · ").firstGivenName()
    val title = when (shown.title) {
        "Saapuminen kirjattu" -> "$name saapunut hoitoon"
        "Lähtö kirjattu" -> "$name lähtenyt hoidosta"
        else -> return shown
    }
    return shown.copy(title = title, detail = shown.detail.substringAfter(" · "))
}

// Version 0.1.2 stored the Finnish display text. Adapt its known format only
// when reading history, keeping the original encrypted entry and sample intact.
private fun Entry.legacyAttendance(): Notice {
    val title = when (notice.title) {
        "saapuminen kirjattu" -> "Saapuminen kirjattu"
        "lähtö kirjattu" -> "Lähtö kirjattu"
        else -> return notice
    }
    val old = notice.copy(title = title)
    val lines = old.detail.lines()
    if (lines.size != 3 || !lines[2].startsWith("Varattu: ")) return old
    val (name, day) = oldHeading.matchEntire(lines[0])?.destructured ?: return old
    val actual = lines[1]
    val interval = if (actual.startsWith("Toteutunut ")) datedTimes.matchEntire(actual.removePrefix("Toteutunut ")) else null
    if (interval != null && interval.groupValues[3] != day) return old
    val dates = VisitDates(interval?.groupValues?.get(1) ?: day, day)
    val recorded = interval?.destructured?.let { (_, start, _, end) -> "Toteutunut $start–$end" } ?: actual
    val planned = lines[2].removePrefix("Varattu: ").split(", ").joinToString(", ") { text ->
        datedTimes.matchEntire(text)?.destructured?.let { (a, start, b, end) -> dates.booking(a, start, b, end) }
            ?: datedBooking.matchEntire(text)?.destructured?.let { (d, value) -> dates.onDay(d, value) }
            ?: text
    }
    return old.copy(detail = "${dates.heading(name)}\n$recorded\nVarattu: $planned")
}
