package com.hiromishikata.timetrackingradio.adapter.update

import android.content.Context
import androidx.work.Data
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import com.hiromishikata.timetrackingradio.TestApplication
import com.hiromishikata.timetrackingradio.adapter.store.SETTINGS_PREFERENCES_NAME
import com.hiromishikata.timetrackingradio.domain.CommunicationFailedException
import com.hiromishikata.timetrackingradio.domain.LatestRelease
import com.hiromishikata.timetrackingradio.domain.ReleaseRepository
import com.hiromishikata.timetrackingradio.domain.UpdateCheckTimeUtc
import org.junit.After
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = TestApplication::class)
class UpdateCheckDailyChainTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        context.getSharedPreferences(SETTINGS_PREFERENCES_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
    }

    @After
    fun tearDown() {
        UpdateCheckWorker.nowProvider = { Instant.now() }
        UpdateCheckWorker.releaseRepositoryFactory = { _, _ ->
            com.hiromishikata.timetrackingradio.adapter.http.HttpReleaseRepository(
                UpdateCheckWorker.RELEASES_URL,
                com.hiromishikata.timetrackingradio.adapter.http.HttpUrlConnectionTransport(),
            )
        }
    }

    private fun activeDailyRuns(): List<WorkInfo> =
        WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(UpdateCheckScheduler.DAILY_UNIQUE_WORK_NAME).get().filter { !it.state.isFinished }

    private fun storeTime(hour: Int, minute: Int) {
        UpdateCheckScheduler.updateCheckTimeRepository(context).write(UpdateCheckTimeUtc(hour, minute))
    }

    private fun dailyRunInput(): Data = Data.Builder().putBoolean(UpdateCheckWorker.KEY_DAILY_RUN, true).build()

    private fun repositoryReturning(releases: List<LatestRelease>) = object : ReleaseRepository {
        override fun readRecent(): List<LatestRelease> = releases
    }

    private fun runDailyWorker(): ListenableWorker.Result =
        TestListenableWorkerBuilder<UpdateCheckWorker>(context).setInputData(dailyRunInput()).build().startWork().get()

    private data class DriftCase(
        val name: String,
        val storedTime: UpdateCheckTimeUtc?,
        val lateRunAt: String,
        val expectedDelay: Duration,
    )

    private val driftCases = listOf(
        DriftCase("a run six hours late at 17:00", null, "2026-11-11T17:00:00Z", Duration.ofHours(18)),
        DriftCase("a run on time at 11:00", null, "2026-11-10T11:00:00Z", Duration.ofHours(24)),
        DriftCase("a run twenty minutes late", null, "2026-11-10T11:20:00Z", Duration.ofHours(23).plusMinutes(40)),
        DriftCase("a run a day late still lands at the configured time", null, "2026-11-11T11:05:00Z", Duration.ofHours(23).plusMinutes(55)),
        DriftCase("configured 03:30, run at 15:20", UpdateCheckTimeUtc(3, 30), "2026-11-10T15:20:00Z", Duration.ofHours(12).plusMinutes(10)),
        DriftCase("configured 23:59, run just after midnight", UpdateCheckTimeUtc(23, 59), "2026-12-31T00:00:30Z", Duration.ofHours(23).plusMinutes(58).plusSeconds(30)),
    )

    @Test
    fun aDailyRunSchedulesTheNextRunAtTheNextConfiguredUtcTimeWhateverItsLateness() {
        driftCases.forEach { case ->
            setUp()
            case.storedTime?.let { storeTime(it.hour, it.minute) }
            UpdateCheckWorker.nowProvider = { Instant.parse(case.lateRunAt) }
            UpdateCheckWorker.releaseRepositoryFactory = { _, _ -> repositoryReturning(listOf(LatestRelease(com.hiromishikata.timetrackingradio.domain.SemanticVersion(0, 0, 0), null, null))) }
            val result = runDailyWorker()
            assertTrue("${case.name}: result=$result", result is ListenableWorker.Result.Success)
            val next = activeDailyRuns().single()
            assertNull(case.name, next.periodicityInfo)
            assertEquals(case.name, WorkInfo.State.ENQUEUED, next.state)
            assertEquals(case.name, case.expectedDelay.toMillis(), next.initialDelayMillis)
            assertEquals(case.name, NetworkType.CONNECTED, next.constraints.requiredNetworkType)
            assertTrue(case.name, next.tags.contains(UpdateCheckWorker::class.java.name))
        }
    }

    @Test
    fun aDailyRunWhoseCheckAsksForARetryStillSchedulesTheNextDailyRun() {
        UpdateCheckWorker.nowProvider = { Instant.parse("2026-11-10T12:00:00Z") }
        UpdateCheckWorker.releaseRepositoryFactory = { _, _ ->
            object : ReleaseRepository {
                override fun readRecent(): List<LatestRelease> = throw CommunicationFailedException("down")
            }
        }
        runDailyWorker()
        assertEquals(Duration.ofHours(23).toMillis(), activeDailyRuns().single().initialDelayMillis)
        val retry = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(UpdateCheckScheduler.CHECK_RETRY_UNIQUE_WORK_NAME).get().single()
        assertEquals(WorkInfo.State.ENQUEUED, retry.state)
    }

    @Test
    fun aDailyRunThatThrowsAnUnexpectedExceptionStillSchedulesTheNextDailyRunAndDoesNotSwallowTheException() {
        UpdateCheckWorker.nowProvider = { Instant.parse("2026-11-10T12:00:00Z") }
        UpdateCheckWorker.releaseRepositoryFactory = { _, _ ->
            object : ReleaseRepository {
                override fun readRecent(): List<LatestRelease> = throw IllegalStateException("unexpected boom")
            }
        }
        val outcome = runCatching { runDailyWorker() }
        val surfaced = outcome.exceptionOrNull()?.let { generateSequence(it) { e -> e.cause }.any { e -> e.message == "unexpected boom" } }
            ?: (outcome.getOrNull() is ListenableWorker.Result.Failure)
        assertTrue("the failure was swallowed: $outcome", surfaced)
        assertEquals(Duration.ofHours(23).toMillis(), activeDailyRuns().single().initialDelayMillis)
    }

    @Test
    fun aRetryRunThatIsNotADailyRunNeverEnqueuesADailyRun() {
        UpdateCheckWorker.nowProvider = { Instant.parse("2026-11-10T12:00:00Z") }
        UpdateCheckWorker.releaseRepositoryFactory = { _, _ ->
            repositoryReturning(listOf(LatestRelease(com.hiromishikata.timetrackingradio.domain.SemanticVersion(0, 0, 0), null, null)))
        }
        val result = TestListenableWorkerBuilder<UpdateCheckWorker>(context).build().startWork().get()
        assertTrue(result is ListenableWorker.Result.Success)
        assertTrue(activeDailyRuns().isEmpty())
    }

    @Test
    fun everyDailyRunSchedulesExactlyOneNextRun() {
        UpdateCheckWorker.releaseRepositoryFactory = { _, _ ->
            repositoryReturning(listOf(LatestRelease(com.hiromishikata.timetrackingradio.domain.SemanticVersion(0, 0, 0), null, null)))
        }
        listOf("2026-11-10T11:00:00Z", "2026-11-11T16:45:00Z", "2026-11-12T11:00:01Z").forEach { at ->
            setUp()
            UpdateCheckWorker.nowProvider = { Instant.parse(at) }
            runDailyWorker()
            val next = activeDailyRuns().single()
            val expected = UpdateCheckTimeUtc(11, 0).nextOccurrenceAfter(Instant.parse(at))
            assertEquals(at, Duration.between(Instant.parse(at), expected).toMillis(), next.initialDelayMillis)
        }
    }

    private fun isFinishedOrReplaced(info: WorkInfo?): Boolean = info == null || info.state.isFinished

    private fun runScheduledDailyRunThroughWorkManager(): WorkInfo? {
        val first = activeDailyRuns().single()
        val driver = WorkManagerTestInitHelper.getTestDriver(context)!!
        driver.setInitialDelayMet(first.id)
        driver.setAllConstraintsMet(first.id)
        val deadline = System.currentTimeMillis() + 10_000L
        while (!isFinishedOrReplaced(WorkManager.getInstance(context).getWorkInfoById(first.id).get()) &&
            System.currentTimeMillis() < deadline
        ) {
            Thread.sleep(20L)
        }
        return WorkManager.getInstance(context).getWorkInfoById(first.id).get()
    }

    private data class ChainOutcomeCase(val name: String, val repository: ReleaseRepository)

    @Test
    fun theNextDailyRunStaysEnqueuedWhenTheRunThatScheduledItFailsOrThrows() {
        val upToDate = repositoryReturning(
            listOf(LatestRelease(com.hiromishikata.timetrackingradio.domain.SemanticVersion(0, 0, 0), null, null)),
        )
        val cases = listOf(
            ChainOutcomeCase("the check completes", upToDate),
            ChainOutcomeCase(
                "the check throws an unexpected exception",
                object : ReleaseRepository {
                    override fun readRecent(): List<LatestRelease> = throw IllegalStateException("unexpected boom")
                },
            ),
            ChainOutcomeCase(
                "the check asks for a retry",
                object : ReleaseRepository {
                    override fun readRecent(): List<LatestRelease> = throw CommunicationFailedException("down")
                },
            ),
        )
        cases.forEach { case ->
            setUp()
            UpdateCheckWorker.nowProvider = { Instant.parse("2026-11-10T12:00:00Z") }
            UpdateCheckWorker.releaseRepositoryFactory = { _, _ -> case.repository }
            UpdateCheckScheduler.schedule(context, Instant.parse("2026-11-10T00:00:00Z"))
            val first = activeDailyRuns().single()
            val finished = runScheduledDailyRunThroughWorkManager()
            assertTrue("${case.name}: the first run is $finished", isFinishedOrReplaced(finished))
            val next = WorkManager.getInstance(context).getWorkInfosForUniqueWork(UpdateCheckScheduler.DAILY_UNIQUE_WORK_NAME).get()
                .single { it.id != first.id && it.state != WorkInfo.State.CANCELLED }
            assertEquals("${case.name}: the next daily run is ${next.state}", WorkInfo.State.ENQUEUED, next.state)
            assertEquals(case.name, Duration.ofHours(23).toMillis(), next.initialDelayMillis)
        }
    }

    @Test
    fun theStartupScheduleKeepsAnExistingRunAndASettingsChangeReplacesIt() {
        val now = Instant.parse("2026-11-10T00:00:00Z")
        UpdateCheckScheduler.schedule(context, now)
        val first = activeDailyRuns().single()
        assertEquals(Duration.ofHours(11).toMillis(), first.initialDelayMillis)
        UpdateCheckScheduler.schedule(context, now.plusSeconds(30))
        assertEquals(first.id, activeDailyRuns().single().id)
        storeTime(3, 30)
        UpdateCheckScheduler.reschedule(context, now)
        val replaced = activeDailyRuns().single()
        assertNotEquals(first.id, replaced.id)
        assertEquals(Duration.ofMinutes(3 * 60 + 30).toMillis(), replaced.initialDelayMillis)
    }

    @Test
    fun theWorkScheduledAtStartupIsTaggedWithTheWorkerClass() {
        UpdateCheckScheduler.schedule(context, Instant.parse("2026-11-10T00:00:00Z"))
        val info = WorkManager.getInstance(context).getWorkInfosForUniqueWork(UpdateCheckScheduler.DAILY_UNIQUE_WORK_NAME).get().single()
        assertEquals(WorkInfo.State.ENQUEUED, info.state)
        assertTrue(info.tags.contains(UpdateCheckWorker::class.java.name))
    }
}
