package com.hiromishikata.timetrackingradio.adapter.store

import com.hiromishikata.timetrackingradio.domain.UpdateCheckTimeUtc
import org.junit.Assert.assertEquals
import org.junit.After
import org.junit.Test
import java.util.Locale
import com.hiromishikata.timetrackingradio.TestApplication
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = TestApplication::class)
class KeyValueUpdateCheckTimeRepositoryTest {
    private val originalLocale: Locale = Locale.getDefault()

    @After
    fun restoreLocale() {
        Locale.setDefault(originalLocale)
    }

    private val updateCheckTimeKey = "update_check_time_utc"

    @Test
    fun aTimeThatWasNeverSetReadsAsTheDefaultElevenOClockUtc() {
        assertEquals(UpdateCheckTimeUtc(11, 0), KeyValueUpdateCheckTimeRepository(InMemoryKeyValueStore()).read())
    }

    @Test
    fun aWrittenTimeIsReadBack() {
        val cases = listOf(
            UpdateCheckTimeUtc(0, 0),
            UpdateCheckTimeUtc(9, 5),
            UpdateCheckTimeUtc(11, 0),
            UpdateCheckTimeUtc(23, 59),
        )
        cases.forEach { time ->
            val repository = KeyValueUpdateCheckTimeRepository(InMemoryKeyValueStore())
            repository.write(time)
            assertEquals(time.displayText(), time, repository.read())
        }
    }

    @Test
    fun aWrittenTimeSurvivesANewRepositoryOverTheSameStore() {
        val store = InMemoryKeyValueStore()
        KeyValueUpdateCheckTimeRepository(store).write(UpdateCheckTimeUtc(3, 45))
        assertEquals(UpdateCheckTimeUtc(3, 45), KeyValueUpdateCheckTimeRepository(store).read())
    }

    @Test
    fun theLatestWriteWins() {
        val repository = KeyValueUpdateCheckTimeRepository(InMemoryKeyValueStore())
        repository.write(UpdateCheckTimeUtc(3, 45))
        repository.write(UpdateCheckTimeUtc(20, 15))
        assertEquals(UpdateCheckTimeUtc(20, 15), repository.read())
    }

    @Test
    fun theTimeIsStoredAsAZeroPaddedHourAndMinuteUnderItsKey() {
        data class Case(val time: UpdateCheckTimeUtc, val expectedStored: String)
        val cases = listOf(
            Case(UpdateCheckTimeUtc(0, 0), "00:00"),
            Case(UpdateCheckTimeUtc(9, 5), "09:05"),
            Case(UpdateCheckTimeUtc(23, 59), "23:59"),
        )
        cases.forEach { case ->
            val store = InMemoryKeyValueStore()
            KeyValueUpdateCheckTimeRepository(store).write(case.time)
            assertEquals(case.expectedStored, case.expectedStored, store.read(updateCheckTimeKey))
        }
    }

    @Test
    fun aMalformedStoredValueReadsAsTheDefault() {
        val malformedValues = listOf("", "not-a-time", "24:00", "11:60", "9:05", "11:00:00", "11", "1100", "11:00 UTC")
        malformedValues.forEach { stored ->
            val store = InMemoryKeyValueStore()
            store.write(updateCheckTimeKey, stored)
            assertEquals("[$stored]", UpdateCheckTimeUtc(11, 0), KeyValueUpdateCheckTimeRepository(store).read())
        }
    }

    @Test
    fun aValidStoredValueIsReadAsItsTime() {
        val store = InMemoryKeyValueStore()
        store.write(updateCheckTimeKey, "06:30")
        assertEquals(UpdateCheckTimeUtc(6, 30), KeyValueUpdateCheckTimeRepository(store).read())
    }

    @Test
    fun aWrittenTimeIsStoredWithAsciiDigitsAndReadBackWhateverTheDefaultLocale() {
        val times = listOf(UpdateCheckTimeUtc(3, 0), UpdateCheckTimeUtc(0, 0), UpdateCheckTimeUtc(9, 5), UpdateCheckTimeUtc(23, 59))
        listOf("ar-EG", "ar-SA", "fa-IR", "hi-IN-u-nu-deva").forEach { tag ->
            Locale.setDefault(Locale.forLanguageTag(tag))
            times.forEach { time ->
                val store = InMemoryKeyValueStore()
                val repository = KeyValueUpdateCheckTimeRepository(store)
                repository.write(time)
                val expectedText = "%02d:%02d".format(java.util.Locale.ROOT, time.hour, time.minute)
                assertEquals("$tag stored text", expectedText, store.read(updateCheckTimeKey))
                assertEquals("$tag round trip", time, repository.read())
            }
        }
    }
}
