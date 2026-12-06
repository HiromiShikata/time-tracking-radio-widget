package com.hiromishikata.timetrackingradio.domain

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class UpdateCheckTimeUtcLocaleTest {
    private val originalLocale: Locale = Locale.getDefault()

    @After
    fun restoreLocale() {
        Locale.setDefault(originalLocale)
    }

    private val localeTags = listOf("ar-EG", "ar-SA", "fa-IR", "hi-IN-u-nu-deva", "bn-BD", "en-US")

    @Test
    fun theDisplayTextUsesAsciiDigitsWhateverTheDefaultLocale() {
        data class Case(val time: UpdateCheckTimeUtc, val expected: String)
        val cases = listOf(
            Case(UpdateCheckTimeUtc(0, 0), "00:00"),
            Case(UpdateCheckTimeUtc(3, 0), "03:00"),
            Case(UpdateCheckTimeUtc(9, 5), "09:05"),
            Case(UpdateCheckTimeUtc(11, 0), "11:00"),
            Case(UpdateCheckTimeUtc(12, 30), "12:30"),
            Case(UpdateCheckTimeUtc(23, 59), "23:59"),
        )
        localeTags.forEach { tag ->
            Locale.setDefault(Locale.forLanguageTag(tag))
            cases.forEach { case -> assertEquals("$tag ${case.expected}", case.expected, case.time.displayText()) }
        }
    }

    @Test
    fun everyTimeOfDayRoundTripsThroughItsDisplayTextWhateverTheDefaultLocale() {
        localeTags.forEach { tag ->
            Locale.setDefault(Locale.forLanguageTag(tag))
            (0 until 24).forEach { hour ->
                (0 until 60).forEach { minute ->
                    val time = UpdateCheckTimeUtc(hour, minute)
                    assertEquals("$tag ${time.displayText()}", time, parseUpdateCheckTime(time.displayText()))
                }
            }
        }
    }
}
