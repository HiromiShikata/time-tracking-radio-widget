package com.hiromishikata.timetrackingradio.adapter.update

import android.content.Context
import androidx.work.Constraints
import androidx.work.workDataOf
import com.hiromishikata.timetrackingradio.domain.DiagnosticEventType
import com.hiromishikata.timetrackingradio.domain.RetryKind
import com.hiromishikata.timetrackingradio.domain.retryScheduledDetail
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.hiromishikata.timetrackingradio.adapter.store.KeyValueLastUpdateCheckRepository
import com.hiromishikata.timetrackingradio.adapter.store.SETTINGS_PREFERENCES_NAME
import com.hiromishikata.timetrackingradio.adapter.store.SharedPreferencesKeyValueStore
import com.hiromishikata.timetrackingradio.adapter.store.KeyValueLastUpdateNotificationRepository
import com.hiromishikata.timetrackingradio.adapter.store.KeyValueUpdateCheckTimeRepository
import com.hiromishikata.timetrackingradio.domain.LastUpdateCheckRepository
import com.hiromishikata.timetrackingradio.domain.LastUpdateNotificationRepository
import com.hiromishikata.timetrackingradio.domain.UpdateCheckTimeRepository
import java.time.Duration
import java.time.Instant
import java.util.concurrent.TimeUnit

object UpdateCheckScheduler {
    const val DAILY_UNIQUE_WORK_NAME = "app-update-check-daily"
    private const val LEGACY_PERIODIC_UNIQUE_WORK_NAME = "app-update-check"
    const val DOWNLOAD_RETRY_UNIQUE_WORK_NAME = "app-update-download-retry"
    const val CHECK_RETRY_UNIQUE_WORK_NAME = "app-update-check-retry"
    private const val RETRY_DELAY_MINUTES = 5L

    fun schedule(context: Context, now: Instant = Instant.now()) {
        cancelLegacyPeriodicCheck(context)
        enqueueNextDaily(context, now, ExistingWorkPolicy.KEEP)
    }

    fun reschedule(context: Context, now: Instant = Instant.now()) {
        cancelLegacyPeriodicCheck(context)
        enqueueNextDaily(context, now, ExistingWorkPolicy.REPLACE)
    }

    fun scheduleNextDaily(context: Context, now: Instant) {
        enqueueNextDaily(context, now, ExistingWorkPolicy.APPEND_OR_REPLACE)
    }

    private fun enqueueNextDaily(context: Context, now: Instant, policy: ExistingWorkPolicy) {
        val nextRun = updateCheckTimeRepository(context).read().nextOccurrenceAfter(now)
        val request = OneTimeWorkRequestBuilder<UpdateCheckWorker>()
            .setInputData(workDataOf(UpdateCheckWorker.KEY_DAILY_RUN to true))
            .setConstraints(connectedConstraints())
            .setInitialDelay(Duration.between(now, nextRun))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(DAILY_UNIQUE_WORK_NAME, policy, request)
    }

    private fun cancelLegacyPeriodicCheck(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(LEGACY_PERIODIC_UNIQUE_WORK_NAME)
    }

    fun lastCheckRepository(context: Context): LastUpdateCheckRepository = KeyValueLastUpdateCheckRepository(settingsStore(context))

    fun updateCheckTimeRepository(context: Context): UpdateCheckTimeRepository = KeyValueUpdateCheckTimeRepository(settingsStore(context))

    fun lastNotificationRepository(context: Context): LastUpdateNotificationRepository =
        KeyValueLastUpdateNotificationRepository(settingsStore(context))

    private fun settingsStore(context: Context) =
        SharedPreferencesKeyValueStore(context.getSharedPreferences(SETTINGS_PREFERENCES_NAME, Context.MODE_PRIVATE))

    fun enqueueDownloadRetry(context: Context, attempt: Int) =
        enqueueRetry(context, DOWNLOAD_RETRY_UNIQUE_WORK_NAME, RetryKind.UPDATE_DOWNLOAD, attempt)

    fun enqueueCheckRetry(context: Context, attempt: Int) =
        enqueueRetry(context, CHECK_RETRY_UNIQUE_WORK_NAME, RetryKind.UPDATE_CHECK, attempt)

    private fun enqueueRetry(context: Context, uniqueWorkName: String, kind: RetryKind, attempt: Int) {
        updateDiagnosticRecorder(context).record(
            DiagnosticEventType.RETRY_SCHEDULED,
            retryScheduledDetail(kind, attempt, RETRY_DELAY_MINUTES * 60),
        )
        val request = OneTimeWorkRequestBuilder<UpdateCheckWorker>()
            .setInputData(workDataOf(UpdateCheckWorker.KEY_RETRY_ATTEMPT to attempt))
            .setInitialDelay(RETRY_DELAY_MINUTES, TimeUnit.MINUTES)
            .setConstraints(connectedConstraints())
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(uniqueWorkName, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    private fun connectedConstraints(): Constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
}
