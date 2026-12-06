package com.hiromishikata.timetrackingradio.adapter.update

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.hiromishikata.timetrackingradio.TestApplication
import com.hiromishikata.timetrackingradio.adapter.store.SETTINGS_PREFERENCES_NAME
import com.hiromishikata.timetrackingradio.domain.UpdateCheckTimeUtc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = TestApplication::class)
class UpdateCheckSchedulerTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val midnight = Instant.parse("2026-11-10T00:00:00Z")
    private val dailyMillis = TimeUnit.HOURS.toMillis(24)
    private val preferences get() = context.getSharedPreferences(SETTINGS_PREFERENCES_NAME, Context.MODE_PRIVATE)

    @Before
    fun setUp() {
        freshWorkAndStoredState()
    }

    private fun freshWorkAndStoredState() {
        preferences.edit().clear().commit()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
    }

    private fun activeChecks(uniqueWorkName: String = PERIODIC_WORK_NAME): List<WorkInfo> =
        WorkManager.getInstance(context).getWorkInfosForUniqueWork(uniqueWorkName).get().filter { !it.state.isFinished }

    private fun activeCheck(): WorkInfo = activeChecks().single()

    private fun storeTime(hour: Int, minute: Int) {
        UpdateCheckScheduler.updateCheckTimeRepository(context).write(UpdateCheckTimeUtc(hour, minute))
    }

    private fun enqueueExistingPeriodic(hours: Long) {
        val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(hours, TimeUnit.HOURS).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC_WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    private data class DelayCase(val name: String, val storedTime: String?, val now: String, val expectedDelayMillis: Long)

    private val delayCases = listOf(
        DelayCase("default, shortly after midnight", null, "2026-11-10T00:00:00Z", Duration.ofHours(11).toMillis()),
        DelayCase("default, thirty seconds before the time", null, "2026-11-10T10:59:30Z", Duration.ofSeconds(30).toMillis()),
        DelayCase("default, exactly at the time", null, "2026-11-10T11:00:00Z", Duration.ofHours(24).toMillis()),
        DelayCase("default, one second after the time", null, "2026-11-10T11:00:01Z", Duration.ofHours(24).minusSeconds(1).toMillis()),
        DelayCase("default, late in the evening", null, "2026-11-10T23:59:00Z", Duration.ofHours(11).plusMinutes(1).toMillis()),
        DelayCase("default, across a month end", null, "2026-11-30T12:00:00Z", Duration.ofHours(23).toMillis()),
        DelayCase("default, across a year end", null, "2026-12-31T12:00:00Z", Duration.ofHours(23).toMillis()),
        DelayCase("configured 03:30, from midnight", "03:30", "2026-11-10T00:00:00Z", Duration.ofMinutes(3 * 60 + 30).toMillis()),
        DelayCase("configured 03:30, after the time", "03:30", "2026-11-10T12:00:00Z", Duration.ofMinutes(15 * 60 + 30).toMillis()),
        DelayCase("configured 00:00, one hour before", "00:00", "2026-11-10T23:00:00Z", Duration.ofHours(1).toMillis()),
        DelayCase("configured 00:00, exactly at the time", "00:00", "2026-11-10T00:00:00Z", Duration.ofHours(24).toMillis()),
        DelayCase("configured 23:59, from midnight", "23:59", "2026-11-10T00:00:00Z", Duration.ofMinutes(23 * 60 + 59).toMillis()),
        DelayCase("configured 23:59, exactly at the time", "23:59", "2026-11-10T23:59:00Z", Duration.ofHours(24).toMillis()),
        DelayCase("a malformed stored time falls back to the default", "garbage", "2026-11-10T00:00:00Z", Duration.ofHours(11).toMillis()),
        DelayCase("an out-of-range stored time falls back to the default", "25:00", "2026-11-10T00:00:00Z", Duration.ofHours(11).toMillis()),
    )

    private fun applyStoredTime(case: DelayCase) {
        case.storedTime?.let { preferences.edit().putString(STORED_TIME_KEY, it).commit() }
    }

    @Test
    fun scheduleEnqueuesOneDailyNetworkConstrainedCheckWhoseFirstRunIsTheNextConfiguredUtcTime() {
        delayCases.forEach { case ->
            freshWorkAndStoredState()
            applyStoredTime(case)
            UpdateCheckScheduler.schedule(context, Instant.parse(case.now))
            val info = activeCheck()
            assertEquals(case.name, WorkInfo.State.ENQUEUED, info.state)
            assertEquals(case.name, dailyMillis, info.periodicityInfo!!.repeatIntervalMillis)
            assertEquals(case.name, case.expectedDelayMillis, info.initialDelayMillis)
            assertEquals(case.name, NetworkType.CONNECTED, info.constraints.requiredNetworkType)
            assertTrue(case.name, info.tags.contains(UpdateCheckWorker::class.java.name))
        }
    }

    @Test
    fun scheduleWithoutAnInstantStartsWithinTheNextTwentyFourHours() {
        UpdateCheckScheduler.schedule(context)
        val info = activeCheck()
        assertEquals(dailyMillis, info.periodicityInfo!!.repeatIntervalMillis)
        assertTrue("initial delay ${info.initialDelayMillis}", info.initialDelayMillis in 1..dailyMillis)
    }

    @Test
    fun theDailyCheckKeepsTheDocumentedWorkNameAndIsTheOnlyUpdateCheckWork() {
        UpdateCheckScheduler.schedule(context, midnight)
        storeTime(3, 30)
        UpdateCheckScheduler.reschedule(context, midnight)
        assertEquals(1, activeChecks("app-update-check").size)
        assertEquals(0, WorkManager.getInstance(context).getWorkInfosForUniqueWork("app-update-check-once").get().size)
        assertEquals(0, WorkManager.getInstance(context).getWorkInfosForUniqueWork("app-update-check-foreground").get().size)
        val allUpdateCheckWork = WorkManager.getInstance(context).getWorkInfosByTag(UpdateCheckWorker::class.java.name).get()
        assertEquals(1, allUpdateCheckWork.count { !it.state.isFinished })
    }

    @Test
    fun aSecondScheduleCallKeepsTheExistingDailyCheckUnchanged() {
        data class Case(val name: String, val secondNow: Instant, val timeChangedBetween: UpdateCheckTimeUtc?)
        val cases = listOf(
            Case("a minute later", midnight.plusSeconds(60), null),
            Case("after the first run time", midnight.plus(Duration.ofHours(12)), null),
            Case("the next day", midnight.plus(Duration.ofHours(30)), null),
            Case("after the stored time changed", midnight.plusSeconds(60), UpdateCheckTimeUtc(3, 30)),
        )
        cases.forEach { case ->
            freshWorkAndStoredState()
            UpdateCheckScheduler.schedule(context, midnight)
            val first = activeCheck()
            case.timeChangedBetween?.let { UpdateCheckScheduler.updateCheckTimeRepository(context).write(it) }
            UpdateCheckScheduler.schedule(context, case.secondNow)
            val second = activeCheck()
            assertEquals(case.name, first.id, second.id)
            assertEquals(case.name, first.initialDelayMillis, second.initialDelayMillis)
            assertEquals(case.name, dailyMillis, second.periodicityInfo!!.repeatIntervalMillis)
        }
    }

    @Test
    fun aDailyCheckThatAlreadyExistsIsNotReplacedBySchedule() {
        enqueueExistingPeriodic(24)
        val existing = activeCheck()
        UpdateCheckScheduler.schedule(context, midnight)
        val after = activeCheck()
        assertEquals(existing.id, after.id)
        assertEquals(existing.initialDelayMillis, after.initialDelayMillis)
    }

    @Test
    fun anExistingCheckWithAnyOtherIntervalIsReplacedByTheDailyCheckOnNextStart() {
        listOf(1L, 6L, 12L, 23L, 25L, 48L).forEach { hours ->
            freshWorkAndStoredState()
            enqueueExistingPeriodic(hours)
            val old = activeCheck()
            assertEquals("$hours h", TimeUnit.HOURS.toMillis(hours), old.periodicityInfo!!.repeatIntervalMillis)
            UpdateCheckScheduler.schedule(context, midnight)
            val replaced = activeCheck()
            assertNotEquals("$hours h", old.id, replaced.id)
            assertEquals("$hours h", dailyMillis, replaced.periodicityInfo!!.repeatIntervalMillis)
            assertEquals("$hours h", Duration.ofHours(11).toMillis(), replaced.initialDelayMillis)
            assertEquals("$hours h", 1, activeChecks().size)
            val oldNow = WorkManager.getInstance(context).getWorkInfoById(old.id).get()
            assertTrue("$hours h: the old job is still alive: ${oldNow?.state}", oldNow == null || oldNow.state.isFinished)
        }
    }

    @Test
    fun aMigratedCheckUsesTheStoredTimeAndAMigratedDeviceKeepsOneJob() {
        enqueueExistingPeriodic(1)
        storeTime(6, 15)
        UpdateCheckScheduler.schedule(context, midnight)
        UpdateCheckScheduler.schedule(context, midnight.plusSeconds(10))
        val info = activeCheck()
        assertEquals(dailyMillis, info.periodicityInfo!!.repeatIntervalMillis)
        assertEquals(Duration.ofMinutes(6 * 60 + 15).toMillis(), info.initialDelayMillis)
    }

    @Test
    fun aFinishedDailyCheckIsNotMistakenForAnActiveOne() {
        enqueueExistingPeriodic(24)
        val cancelled = activeCheck()
        WorkManager.getInstance(context).cancelUniqueWork(PERIODIC_WORK_NAME).result.get()
        assertTrue(activeChecks().isEmpty())
        UpdateCheckScheduler.schedule(context, midnight)
        val replacement = activeCheck()
        assertNotEquals(cancelled.id, replacement.id)
        assertEquals(dailyMillis, replacement.periodicityInfo!!.repeatIntervalMillis)
    }

    @Test
    fun rescheduleEnqueuesTheDailyCheckWhenNoneExists() {
        delayCases.forEach { case ->
            freshWorkAndStoredState()
            applyStoredTime(case)
            UpdateCheckScheduler.reschedule(context, Instant.parse(case.now))
            val info = activeCheck()
            assertEquals(case.name, case.expectedDelayMillis, info.initialDelayMillis)
            assertEquals(case.name, dailyMillis, info.periodicityInfo!!.repeatIntervalMillis)
            assertEquals(case.name, NetworkType.CONNECTED, info.constraints.requiredNetworkType)
        }
    }

    @Test
    fun rescheduleAfterChangingTheStoredTimeReplacesTheJobWithTheNewTime() {
        data class Step(val hour: Int, val minute: Int, val now: String, val expectedDelayMillis: Long)
        UpdateCheckScheduler.schedule(context, midnight)
        var previous = activeCheck()
        assertEquals(Duration.ofHours(11).toMillis(), previous.initialDelayMillis)
        val steps = listOf(
            Step(3, 30, "2026-11-10T00:00:00Z", Duration.ofMinutes(3 * 60 + 30).toMillis()),
            Step(23, 59, "2026-11-10T00:00:00Z", Duration.ofMinutes(23 * 60 + 59).toMillis()),
            Step(0, 0, "2026-11-10T00:00:00Z", Duration.ofHours(24).toMillis()),
            Step(11, 0, "2026-11-10T13:00:00Z", Duration.ofHours(22).toMillis()),
            Step(11, 0, "2026-11-10T09:00:00Z", Duration.ofHours(2).toMillis()),
        )
        steps.forEach { step ->
            storeTime(step.hour, step.minute)
            UpdateCheckScheduler.reschedule(context, Instant.parse(step.now))
            val current = activeCheck()
            val label = "${step.hour}:${step.minute} at ${step.now}"
            assertNotEquals(label, previous.id, current.id)
            assertEquals(label, step.expectedDelayMillis, current.initialDelayMillis)
            assertEquals(label, dailyMillis, current.periodicityInfo!!.repeatIntervalMillis)
            assertEquals(label, 1, activeChecks().size)
            previous = current
        }
    }

    @Test
    fun rescheduleReplacesAnOldHourlyJobWithTheDailyOne() {
        enqueueExistingPeriodic(1)
        storeTime(8, 0)
        UpdateCheckScheduler.reschedule(context, midnight)
        val info = activeCheck()
        assertEquals(dailyMillis, info.periodicityInfo!!.repeatIntervalMillis)
        assertEquals(Duration.ofHours(8).toMillis(), info.initialDelayMillis)
        assertEquals(1, activeChecks().size)
    }

    @Test
    fun rescheduleAlwaysReplacesEvenWhenNothingChanged() {
        UpdateCheckScheduler.schedule(context, midnight)
        val first = activeCheck()
        UpdateCheckScheduler.reschedule(context, midnight)
        val second = activeCheck()
        assertNotEquals(first.id, second.id)
        assertEquals(first.initialDelayMillis, second.initialDelayMillis)
        assertEquals(1, activeChecks().size)
    }

    @Test
    fun theUpdateCheckTimeRepositoryDefaultsToElevenUtcAndPersistsTheStoredText() {
        assertEquals(UpdateCheckTimeUtc(11, 0), UpdateCheckScheduler.updateCheckTimeRepository(context).read())
        UpdateCheckScheduler.updateCheckTimeRepository(context).write(UpdateCheckTimeUtc(3, 5))
        assertEquals(UpdateCheckTimeUtc(3, 5), UpdateCheckScheduler.updateCheckTimeRepository(context).read())
        assertEquals("03:05", preferences.getString(STORED_TIME_KEY, null))
    }

    @Test
    fun theLastNotificationRepositoryStartsEmptyAndPersistsTheStoredDay() {
        assertNull(UpdateCheckScheduler.lastNotificationRepository(context).read())
        UpdateCheckScheduler.lastNotificationRepository(context).write(LocalDate.of(2026, 11, 10))
        assertEquals(LocalDate.of(2026, 11, 10), UpdateCheckScheduler.lastNotificationRepository(context).read())
        assertEquals("2026-11-10", preferences.getString(STORED_NOTIFICATION_DAY_KEY, null))
    }

    private companion object {
        const val PERIODIC_WORK_NAME = "app-update-check"
        const val STORED_TIME_KEY = "update_check_time_utc"
        const val STORED_NOTIFICATION_DAY_KEY = "last_update_notification_on"
    }
}
