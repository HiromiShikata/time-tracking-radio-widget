package com.hiromishikata.timetrackingradio.adapter.store

import com.hiromishikata.timetrackingradio.domain.UpdateCheckTimeUtc
import org.junit.Assert.assertEquals
import org.junit.Test

class KeyValueUpdateCheckTimeRepositoryTest {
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
}
