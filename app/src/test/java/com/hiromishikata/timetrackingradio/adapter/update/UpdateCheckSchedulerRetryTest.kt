package com.hiromishikata.timetrackingradio.adapter.update

import android.content.Context
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.hiromishikata.timetrackingradio.TestApplication
import com.hiromishikata.timetrackingradio.adapter.store.SETTINGS_PREFERENCES_NAME
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = TestApplication::class)
class UpdateCheckSchedulerRetryTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
    }

    private fun infos(uniqueWorkName: String): List<WorkInfo> =
        WorkManager.getInstance(context).getWorkInfosForUniqueWork(uniqueWorkName).get()

    @Test
    fun theRetryWorkNamesAreTheDocumentedOnes() {
        assertEquals("app-update-check-retry", UpdateCheckScheduler.CHECK_RETRY_UNIQUE_WORK_NAME)
        assertEquals("app-update-download-retry", UpdateCheckScheduler.DOWNLOAD_RETRY_UNIQUE_WORK_NAME)
    }

    @Test
    fun eachRetryIsOneNetworkConstrainedWorkFiveMinutesAway() {
        data class Case(val name: String, val uniqueWorkName: String, val enqueue: (Context, Int) -> Unit)
        val cases = listOf(
            Case("check retry", "app-update-check-retry", UpdateCheckScheduler::enqueueCheckRetry),
            Case("download retry", "app-update-download-retry", UpdateCheckScheduler::enqueueDownloadRetry),
        )
        cases.forEach { case ->
            WorkManagerTestInitHelper.initializeTestWorkManager(context)
            val before = System.currentTimeMillis()
            case.enqueue(context, 2)
            val after = System.currentTimeMillis()
            val info = infos(case.uniqueWorkName).single()
            assertEquals(case.name, WorkInfo.State.ENQUEUED, info.state)
            assertEquals(case.name, NetworkType.CONNECTED, info.constraints.requiredNetworkType)
            assertEquals(case.name, 300_000L, info.initialDelayMillis)
            assertTrue(
                "${case.name}: next run at ${info.nextScheduleTimeMillis}",
                info.nextScheduleTimeMillis in (before + 300_000L)..(after + 300_000L),
            )
            assertTrue(case.name, info.periodicityInfo == null)
        }
    }

    @Test
    fun theRetryOfOneKindNeverUsesTheNameOfTheOther() {
        UpdateCheckScheduler.enqueueCheckRetry(context, 1)
        assertEquals(1, infos("app-update-check-retry").size)
        assertEquals(0, infos("app-update-download-retry").size)
        UpdateCheckScheduler.enqueueDownloadRetry(context, 1)
        assertEquals(1, infos("app-update-check-retry").size)
        assertEquals(1, infos("app-update-download-retry").size)
    }

    @Test
    fun theLastCheckRepositoryReadsAndWritesTheStoredCheckInstant() {
        val repository = UpdateCheckScheduler.lastCheckRepository(context)
        assertEquals(null, repository.read())
        val at = Instant.parse("2026-11-10T03:04:05Z")
        repository.write(at)
        assertEquals(at, UpdateCheckScheduler.lastCheckRepository(context).read())
        val stored = context.getSharedPreferences(SETTINGS_PREFERENCES_NAME, Context.MODE_PRIVATE)
            .getString("last_update_check_at", null)
        assertEquals(at.toString(), stored)
    }
}
