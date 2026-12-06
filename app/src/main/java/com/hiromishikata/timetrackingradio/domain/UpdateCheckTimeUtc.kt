package com.hiromishikata.timetrackingradio.domain

import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneOffset
import java.util.Locale

data class UpdateCheckTimeUtc(val hour: Int, val minute: Int) {
    init {
        require(hour in 0..23) { "hour must be 0..23 but was $hour" }
        require(minute in 0..59) { "minute must be 0..59 but was $minute" }
    }

    fun nextOccurrenceAfter(now: Instant): Instant {
        val today = now.atZone(ZoneOffset.UTC).toLocalDate().atTime(LocalTime.of(hour, minute)).toInstant(ZoneOffset.UTC)
        return if (today.isAfter(now)) today else today.plus(Duration.ofDays(1))
    }

    fun displayText(): String = String.format(Locale.ROOT, "%02d:%02d", hour, minute)

    companion object {
        val DEFAULT = UpdateCheckTimeUtc(11, 0)
    }
}

private val TIME_TEXT = Regex("^([0-9]{2}):([0-9]{2})$")

fun parseUpdateCheckTime(text: String): UpdateCheckTimeUtc? {
    val match = TIME_TEXT.matchEntire(text) ?: return null
    val hour = match.groupValues[1].toInt()
    val minute = match.groupValues[2].toInt()
    if (hour !in 0..23 || minute !in 0..59) return null
    return UpdateCheckTimeUtc(hour, minute)
}
