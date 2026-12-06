package com.hiromishikata.timetrackingradio.adapter.store

import android.util.Log
import com.hiromishikata.timetrackingradio.TestApplication
import com.hiromishikata.timetrackingradio.domain.UpdateCheckTimeUtc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = TestApplication::class)
class KeyValueMalformedValueLoggingTest {
    private val updateCheckTimeKey = "update_check_time_utc"
    private val lastNotificationKey = "last_update_notification_on"

    @Before
    fun clearLog() {
        ShadowLog.clear()
    }

    private fun warnings(): List<ShadowLog.LogItem> = ShadowLog.getLogs().filter { it.type == Log.WARN }

    @Test
    fun aMalformedStoredUpdateCheckTimeReadsAsTheDefaultAndLogsAWarningNamingTheKey() {
        listOf("", "not-a-time", "24:00", "11:60", "9:05", "11:00:00").forEach { stored ->
            ShadowLog.clear()
            val store = InMemoryKeyValueStore()
            store.write(updateCheckTimeKey, stored)
            assertEquals("[$stored]", UpdateCheckTimeUtc.DEFAULT, KeyValueUpdateCheckTimeRepository(store).read())
            val logged = warnings()
            assertTrue("[$stored] warnings=$logged", logged.any { it.msg.contains(updateCheckTimeKey) })
        }
    }

    @Test
    fun aMalformedStoredNotificationDayReadsAsNullAndLogsAWarningNamingTheKey() {
        listOf("", "not-a-date", "2026-13-01", "2026-11-31", "20261110").forEach { stored ->
            ShadowLog.clear()
            val store = InMemoryKeyValueStore()
            store.write(lastNotificationKey, stored)
            assertNull("[$stored]", KeyValueLastUpdateNotificationRepository(store).read())
            val logged = warnings()
            assertTrue("[$stored] warnings=$logged", logged.any { it.msg.contains(lastNotificationKey) })
        }
    }

    @Test
    fun anAbsentOrValidStoredValueLogsNoWarning() {
        val emptyStore = InMemoryKeyValueStore()
        KeyValueUpdateCheckTimeRepository(emptyStore).read()
        KeyValueLastUpdateNotificationRepository(emptyStore).read()
        val validStore = InMemoryKeyValueStore()
        KeyValueUpdateCheckTimeRepository(validStore).write(UpdateCheckTimeUtc(3, 5))
        KeyValueLastUpdateNotificationRepository(validStore).write(LocalDate.of(2026, 11, 10))
        assertEquals(UpdateCheckTimeUtc(3, 5), KeyValueUpdateCheckTimeRepository(validStore).read())
        assertEquals(LocalDate.of(2026, 11, 10), KeyValueLastUpdateNotificationRepository(validStore).read())
        assertEquals(emptyList<ShadowLog.LogItem>(), warnings())
    }
}
