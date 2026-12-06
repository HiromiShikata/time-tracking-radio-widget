package com.hiromishikata.timetrackingradio.adapter.store

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import com.hiromishikata.timetrackingradio.TestApplication
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = TestApplication::class)
class KeyValueLastUpdateNotificationRepositoryTest {
    private val lastUpdateNotificationKey = "last_update_notification_on"

    @Test
    fun aDayThatWasNeverWrittenReadsAsNull() {
        assertNull(KeyValueLastUpdateNotificationRepository(InMemoryKeyValueStore()).read())
    }

    @Test
    fun aWrittenDayIsReadBack() {
        val cases = listOf(
            LocalDate.of(1970, 1, 1),
            LocalDate.of(2026, 11, 10),
            LocalDate.of(2026, 12, 31),
            LocalDate.of(2028, 2, 29),
        )
        cases.forEach { day ->
            val repository = KeyValueLastUpdateNotificationRepository(InMemoryKeyValueStore())
            repository.write(day)
            assertEquals(day.toString(), day, repository.read())
        }
    }

    @Test
    fun theLatestWriteWins() {
        val repository = KeyValueLastUpdateNotificationRepository(InMemoryKeyValueStore())
        repository.write(LocalDate.of(2026, 11, 10))
        repository.write(LocalDate.of(2026, 11, 11))
        assertEquals(LocalDate.of(2026, 11, 11), repository.read())
    }

    @Test
    fun theDayIsStoredAsAnIsoDateUnderItsKey() {
        val store = InMemoryKeyValueStore()
        KeyValueLastUpdateNotificationRepository(store).write(LocalDate.of(2026, 1, 9))
        assertEquals("2026-01-09", store.read(lastUpdateNotificationKey))
    }

    @Test
    fun aStoredIsoDateIsReadAsThatDay() {
        val store = InMemoryKeyValueStore()
        store.write(lastUpdateNotificationKey, "2026-11-10")
        assertEquals(LocalDate.of(2026, 11, 10), KeyValueLastUpdateNotificationRepository(store).read())
    }

    @Test
    fun aMalformedStoredValueReadsAsNull() {
        val malformedValues = listOf("", "not-a-date", "2026-13-01", "2026-11-31", "20261110", "2026-11-10T00:00:00Z", "11/10/2026")
        malformedValues.forEach { stored ->
            val store = InMemoryKeyValueStore()
            store.write(lastUpdateNotificationKey, stored)
            assertNull("[$stored]", KeyValueLastUpdateNotificationRepository(store).read())
        }
    }
}
