package dev.veil.launcher

import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class UniTvProgramme(val title: String, val startsAt: Long, val endsAt: Long)
internal data class UniTvGuideEntry(val current: UniTvProgramme, val next: UniTvProgramme?)
internal data class UniTvNow(val title: String, val endsAt: Long? = null, val next: String? = null)

private val guideHours = Regex("""^(\d{1,2}):(\d{2})\s*[-–]\s*(\d{1,2}):(\d{2})$""")

internal fun parseUniTvProgramme(title: String, hours: String, now: ZonedDateTime): UniTvProgramme? {
    val clock = guideHours.matchEntire(hours.trim())?.groupValues ?: return null
    val start = guideTime(clock[1], clock[2]) ?: return null
    val end = guideTime(clock[3], clock[4]) ?: return null
    if (start == end || title.isBlank()) return null
    val day = now.toLocalDate()
    val overnight = end < start
    val startsToday = !overnight || now.toLocalTime() >= end
    val starts = (if (startsToday) day else day.minusDays(1)).atTime(start).atZone(now.zone)
    val ends = (if (overnight) starts.toLocalDate().plusDays(1) else starts.toLocalDate()).atTime(end).atZone(now.zone)
    return UniTvProgramme(title, starts.toInstant().toEpochMilli(), ends.toInstant().toEpochMilli())
}

private fun guideTime(hour: String, minute: String): LocalTime? =
    runCatching { LocalTime.of(hour.toInt(), minute.toInt()) }.getOrNull()

internal fun uniTvGuideEntry(programmes: List<UniTvProgramme>, now: Long): UniTvGuideEntry? {
    val current = programmes.filter { now >= it.startsAt && now < it.endsAt }.distinct().singleOrNull() ?: return null
    val next = programmes.filter { it.startsAt == current.endsAt }.distinct().singleOrNull()
    return UniTvGuideEntry(current, next)
}

internal fun guideCurrentLine(programme: UniTvNow, zone: java.time.ZoneId): String {
    val end = programme.endsAt ?: return programme.title
    val time = java.time.Instant.ofEpochMilli(end).atZone(zone)
    val clock = time.format(DateTimeFormatter.ofPattern("H'h'mm", Locale.forLanguageTag("pt-BR")))
    return "${programme.title} · até $clock"
}
