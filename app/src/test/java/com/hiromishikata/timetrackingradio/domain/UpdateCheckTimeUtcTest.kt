package com.hiromishikata.timetrackingradio.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class UpdateCheckTimeUtcTest {
    @Test
    fun theDefaultIsElevenOClockUtc() {
        assertEquals(UpdateCheckTimeUtc(11, 0), UpdateCheckTimeUtc.DEFAULT)
        assertEquals(11, UpdateCheckTimeUtc.DEFAULT.hour)
        assertEquals(0, UpdateCheckTimeUtc.DEFAULT.minute)
    }

    @Test
    fun onlyAValidTimeOfDayCanBeConstructed() {
        data class Case(val hour: Int, val minute: Int, val valid: Boolean)
        val cases = listOf(
            Case(0, 0, true),
            Case(11, 0, true),
            Case(23, 59, true),
            Case(0, 59, true),
            Case(23, 0, true),
            Case(24, 0, false),
            Case(-1, 0, false),
            Case(0, 60, false),
            Case(0, -1, false),
            Case(24, 60, false),
            Case(99, 99, false),
            Case(Int.MIN_VALUE, 0, false),
            Case(0, Int.MAX_VALUE, false),
        )
        cases.forEach { case ->
            val label = "${case.hour}:${case.minute}"
            if (case.valid) {
                val time = UpdateCheckTimeUtc(case.hour, case.minute)
                assertEquals(label, case.hour, time.hour)
                assertEquals(label, case.minute, time.minute)
            } else {
                assertThrows(label, IllegalArgumentException::class.java) { UpdateCheckTimeUtc(case.hour, case.minute) }
            }
        }
    }

    @Test
    fun theDisplayTextIsAZeroPaddedHourAndMinute() {
        data class Case(val time: UpdateCheckTimeUtc, val expected: String)
        val cases = listOf(
            Case(UpdateCheckTimeUtc(0, 0), "00:00"),
            Case(UpdateCheckTimeUtc(9, 5), "09:05"),
            Case(UpdateCheckTimeUtc(11, 0), "11:00"),
            Case(UpdateCheckTimeUtc(12, 30), "12:30"),
            Case(UpdateCheckTimeUtc(23, 59), "23:59"),
            Case(UpdateCheckTimeUtc(1, 10), "01:10"),
        )
        cases.forEach { case -> assertEquals(case.expected, case.expected, case.time.displayText()) }
    }

    @Test
    fun theNextOccurrenceIsTheFirstInstantStrictlyAfterNowWithThatUtcTimeOfDay() {
        data class Case(val name: String, val time: UpdateCheckTimeUtc, val now: String, val expected: String)
        val cases = listOf(
            Case("before the time on the same day", UpdateCheckTimeUtc(11, 0), "2026-11-10T00:00:00Z", "2026-11-10T11:00:00Z"),
            Case("one millisecond before the time", UpdateCheckTimeUtc(11, 0), "2026-11-10T10:59:59.999Z", "2026-11-10T11:00:00Z"),
            Case("exactly at the time moves to the next day", UpdateCheckTimeUtc(11, 0), "2026-11-10T11:00:00Z", "2026-11-11T11:00:00Z"),
            Case("one millisecond after the time", UpdateCheckTimeUtc(11, 0), "2026-11-10T11:00:00.001Z", "2026-11-11T11:00:00Z"),
            Case("after the time", UpdateCheckTimeUtc(11, 0), "2026-11-10T12:00:00Z", "2026-11-11T11:00:00Z"),
            Case("one second before the end of the day", UpdateCheckTimeUtc(11, 0), "2026-11-10T23:59:59Z", "2026-11-11T11:00:00Z"),
            Case("the minute matters", UpdateCheckTimeUtc(11, 30), "2026-11-10T11:29:59Z", "2026-11-10T11:30:00Z"),
            Case("the seconds of now are past the minute", UpdateCheckTimeUtc(11, 30), "2026-11-10T11:30:30Z", "2026-11-11T11:30:00Z"),
            Case("the last minute of the day, before it", UpdateCheckTimeUtc(23, 59), "2026-11-10T23:58:59Z", "2026-11-10T23:59:00Z"),
            Case("the last minute of the day, exactly at it", UpdateCheckTimeUtc(23, 59), "2026-11-10T23:59:00Z", "2026-11-11T23:59:00Z"),
            Case("the last minute of the day, just after it", UpdateCheckTimeUtc(23, 59), "2026-11-10T23:59:30Z", "2026-11-11T23:59:00Z"),
            Case("midnight, one second before it", UpdateCheckTimeUtc(0, 0), "2026-11-09T23:59:59Z", "2026-11-10T00:00:00Z"),
            Case("midnight, exactly at it", UpdateCheckTimeUtc(0, 0), "2026-11-10T00:00:00Z", "2026-11-11T00:00:00Z"),
            Case("midnight, just after it", UpdateCheckTimeUtc(0, 0), "2026-11-10T00:00:01Z", "2026-11-11T00:00:00Z"),
            Case("across the end of a 30-day month", UpdateCheckTimeUtc(11, 0), "2026-11-30T12:00:00Z", "2026-12-01T11:00:00Z"),
            Case("across the end of a 31-day month", UpdateCheckTimeUtc(11, 0), "2026-10-31T11:00:00Z", "2026-11-01T11:00:00Z"),
            Case("across the end of the year", UpdateCheckTimeUtc(11, 0), "2026-12-31T12:00:00Z", "2027-01-01T11:00:00Z"),
            Case("across the end of the year at 23:59", UpdateCheckTimeUtc(23, 59), "2026-12-31T23:59:00Z", "2027-01-01T23:59:00Z"),
            Case("across the end of the year at midnight", UpdateCheckTimeUtc(0, 0), "2026-12-31T23:59:59Z", "2027-01-01T00:00:00Z"),
            Case("across the end of February in a common year", UpdateCheckTimeUtc(11, 0), "2027-02-28T12:00:00Z", "2027-03-01T11:00:00Z"),
            Case("into a leap day", UpdateCheckTimeUtc(11, 0), "2028-02-28T12:00:00Z", "2028-02-29T11:00:00Z"),
            Case("out of a leap day", UpdateCheckTimeUtc(11, 0), "2028-02-29T12:00:00Z", "2028-03-01T11:00:00Z"),
            Case("the first day of the epoch", UpdateCheckTimeUtc(5, 7), "1970-01-01T05:07:00Z", "1970-01-02T05:07:00Z"),
        )
        cases.forEach { case ->
            val next = case.time.nextOccurrenceAfter(Instant.parse(case.now))
            assertEquals(case.name, Instant.parse(case.expected), next)
        }
    }

    @Test
    fun theNextOccurrenceIsAlwaysWithinTheNextTwentyFourHours() {
        val times = listOf(UpdateCheckTimeUtc(0, 0), UpdateCheckTimeUtc(11, 0), UpdateCheckTimeUtc(23, 59), UpdateCheckTimeUtc(6, 17))
        val start = Instant.parse("2026-11-10T00:00:00Z")
        times.forEach { time ->
            (0 until 24 * 60 * 2).forEach { step ->
                val now = start.plusSeconds(step * 30L)
                val next = time.nextOccurrenceAfter(now)
                val gapSeconds = next.epochSecond - now.epochSecond
                assertTrue("$time at $now", gapSeconds in 1..86_400)
                assertEquals("$time at $now", time.displayText(), next.toString().substring(11, 16))
            }
        }
    }

    @Test
    fun aValidTextParsesToItsTime() {
        data class Case(val text: String, val expected: UpdateCheckTimeUtc)
        val cases = listOf(
            Case("00:00", UpdateCheckTimeUtc(0, 0)),
            Case("09:05", UpdateCheckTimeUtc(9, 5)),
            Case("11:00", UpdateCheckTimeUtc(11, 0)),
            Case("12:30", UpdateCheckTimeUtc(12, 30)),
            Case("23:59", UpdateCheckTimeUtc(23, 59)),
        )
        cases.forEach { case -> assertEquals(case.text, case.expected, parseUpdateCheckTime(case.text)) }
    }

    @Test
    fun anythingButAValidHourAndMinuteTextParsesToNothing() {
        val invalidTexts = listOf(
            "",
            " ",
            "24:00",
            "11:60",
            "99:99",
            "9:05",
            "09:5",
            "9:5",
            "11:00:00",
            " 11:00",
            "11:00 ",
            "11:00\n",
            "11-00",
            "11.00",
            "1100",
            "11:",
            ":00",
            "ab:cd",
            "-1:00",
            "+1:00",
            "11:-1",
            "011:00",
            "11:000",
            "11:00Z",
            "11:00 UTC",
            "１１:００",
        )
        invalidTexts.forEach { text -> assertNull("[$text]", parseUpdateCheckTime(text)) }
    }

    @Test
    fun everyTimeOfDayRoundTripsThroughItsDisplayText() {
        (0 until 24).forEach { hour ->
            (0 until 60).forEach { minute ->
                val time = UpdateCheckTimeUtc(hour, minute)
                assertEquals(time.displayText(), time, parseUpdateCheckTime(time.displayText()))
            }
        }
    }
}
