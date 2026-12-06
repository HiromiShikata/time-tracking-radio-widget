package com.hiromishikata.timetrackingradio.usecase

import com.hiromishikata.timetrackingradio.domain.ApkDownloadException
import com.hiromishikata.timetrackingradio.domain.AnnounceOutcome
import com.hiromishikata.timetrackingradio.domain.ApkDownloadRepository
import com.hiromishikata.timetrackingradio.domain.ChannelImportance
import com.hiromishikata.timetrackingradio.domain.InterruptionFilter
import com.hiromishikata.timetrackingradio.domain.NotificationConditions
import com.hiromishikata.timetrackingradio.domain.CommunicationFailedException
import com.hiromishikata.timetrackingradio.domain.DiagnosticEventType
import com.hiromishikata.timetrackingradio.domain.DiagnosticSink
import com.hiromishikata.timetrackingradio.domain.LastUpdateCheckRepository
import com.hiromishikata.timetrackingradio.domain.LastUpdateNotificationRepository
import com.hiromishikata.timetrackingradio.domain.LatestRelease
import com.hiromishikata.timetrackingradio.domain.ReleaseChanges
import com.hiromishikata.timetrackingradio.domain.ReleaseRepository
import com.hiromishikata.timetrackingradio.domain.SemanticVersion
import com.hiromishikata.timetrackingradio.domain.UpdateAnnouncer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.Instant
import java.time.LocalDate

private val downloadedApk = File("updates/app-update.apk")
private val visibleConditions = NotificationConditions(
    appNotificationsEnabled = true,
    updateChannelImportance = ChannelImportance.HIGH,
    interruptionFilter = InterruptionFilter.ALL,
)
private const val VISIBLE_DETAIL = "notifications_enabled=true, channel_importance=high, interruption_filter=all"

class UpdateCheckUseCaseTest {
    private class CallOrder {
        val events = mutableListOf<String>()
    }

    private class FakeApkDownloads(
        private val order: CallOrder = CallOrder(),
        private val onDownload: (String, Long) -> File = { _, _ -> downloadedApk },
    ) : ApkDownloadRepository {
        val calls = mutableListOf<Pair<String, Long>>()
        val versions = mutableListOf<SemanticVersion>()

        override fun download(url: String, expectedSizeBytes: Long, version: SemanticVersion): File {
            order.events += "download"
            calls += url to expectedSizeBytes
            versions += version
            return onDownload(url, expectedSizeBytes)
        }
    }

    private class RecordingAnnouncer(
        private val order: CallOrder = CallOrder(),
        private val permitted: Boolean = true,
        private val conditions: NotificationConditions = visibleConditions,
        private val active: Boolean? = true,
        private val outcome: AnnounceOutcome = AnnounceOutcome.ALERTED,
    ) : UpdateAnnouncer {
        val announced = mutableListOf<Pair<SemanticVersion, File>>()
        val announcedChanges = mutableListOf<List<ReleaseChanges>>()

        override fun notificationsPermitted(): Boolean = permitted

        override fun announce(version: SemanticVersion, apk: File, changes: List<ReleaseChanges>): AnnounceOutcome {
            order.events += "announce"
            announced += version to apk
            announcedChanges += changes
            return outcome
        }

        override fun notificationConditions(): NotificationConditions = conditions

        override fun isUpdateNotificationActive(): Boolean? = active
    }

    private class ThrowingAnnouncer(private val failure: RuntimeException) : UpdateAnnouncer {
        override fun notificationsPermitted(): Boolean = true

        override fun announce(version: SemanticVersion, apk: File, changes: List<ReleaseChanges>): AnnounceOutcome = throw failure

        override fun notificationConditions(): NotificationConditions = visibleConditions

        override fun isUpdateNotificationActive(): Boolean? = null
    }

    private class RecordingDiagnostics : DiagnosticSink {
        val recorded = mutableListOf<Pair<DiagnosticEventType, String>>()

        override fun record(type: DiagnosticEventType, detail: String) {
            recorded += type to detail
        }
    }

    private class InMemoryLastUpdateCheckRepository : LastUpdateCheckRepository {
        var stored: Instant? = null
            private set

        override fun read(): Instant? = stored

        override fun write(at: Instant) {
            stored = at
        }
    }

    private class InMemoryLastUpdateNotificationRepository(initial: LocalDate? = null) : LastUpdateNotificationRepository {
        var stored: LocalDate? = initial
            private set

        override fun read(): LocalDate? = stored

        override fun write(day: LocalDate) {
            stored = day
        }
    }

    private val apkUrl = "https://example.com/app.apk"
    private val apkSize = 4096L
    private val checkedAt = Instant.parse("2026-11-09T02:19:03Z")

    private fun useCase(
        releases: ReleaseRepository,
        downloads: ApkDownloadRepository = FakeApkDownloads(),
        announcer: UpdateAnnouncer = RecordingAnnouncer(),
        diagnostics: DiagnosticSink = RecordingDiagnostics(),
        lastChecked: LastUpdateCheckRepository = InMemoryLastUpdateCheckRepository(),
        lastNotified: LastUpdateNotificationRepository = InMemoryLastUpdateNotificationRepository(),
        clock: () -> Instant = { checkedAt },
    ) = UpdateCheckUseCase(releases, downloads, announcer, diagnostics, lastChecked, lastNotified, clock)

    @Test
    fun mapsEveryOutcomeToAStatusAndAnnouncesOnlyNewerPackages() {
        data class Case(
            val name: String,
            val installed: String,
            val release: () -> LatestRelease,
            val expectedStatus: UpdateCheckStatus,
            val expectedAnnounced: List<Pair<SemanticVersion, File>>,
            val expectedReads: Int,
        )
        val cases = listOf(
            Case(
                "newer package is announced",
                "1.0.1",
                { LatestRelease(SemanticVersion(1, 0, 2), apkUrl, apkSize) },
                UpdateCheckStatus.COMPLETED,
                listOf(SemanticVersion(1, 0, 2) to downloadedApk),
                1,
            ),
            Case(
                "same version is not announced",
                "1.0.2",
                { LatestRelease(SemanticVersion(1, 0, 2), apkUrl, apkSize) },
                UpdateCheckStatus.COMPLETED,
                emptyList(),
                1,
            ),
            Case(
                "newer release without an APK is not announced",
                "1.0.1",
                { LatestRelease(SemanticVersion(1, 0, 2), null, null) },
                UpdateCheckStatus.COMPLETED,
                emptyList(),
                1,
            ),
            Case(
                "failed release check is retried",
                "1.0.1",
                { throw CommunicationFailedException("down") },
                UpdateCheckStatus.RETRY,
                emptyList(),
                1,
            ),
        )
        cases.forEach { case ->
            val releases = FakeReleaseRepository(case.release)
            val announcer = RecordingAnnouncer()
            val status = useCase(releases, announcer = announcer).execute(case.installed)
            assertEquals(case.name, case.expectedStatus, status)
            assertEquals(case.name, case.expectedAnnounced, announcer.announced)
            assertEquals(case.name, case.expectedReads, releases.readCount)
        }
    }

    @Test
    fun anUnreadableInstalledVersionFailsBeforeAnyReleaseIsRead() {
        val releases = FakeReleaseRepository()
        val downloads = FakeApkDownloads()
        val announcer = RecordingAnnouncer()
        val status = useCase(releases, downloads, announcer).execute("0.0.0-dev")
        assertEquals(UpdateCheckStatus.FAILED, status)
        assertEquals(0, releases.readCount)
        assertEquals(emptyList<Pair<String, Long>>(), downloads.calls)
        assertEquals(emptyList<Pair<SemanticVersion, File>>(), announcer.announced)
    }

    @Test
    fun aCheckRecordsOneUpdateCheckEntryForEachOutcome() {
        data class Case(
            val name: String,
            val installed: String,
            val release: () -> LatestRelease,
            val notificationsPermitted: Boolean,
            val expectedDetail: Regex,
        )
        fun exact(text: String) = Regex(Regex.escape(text))
        val cases = listOf(
            Case(
                "up to date",
                "1.0.2",
                { LatestRelease(SemanticVersion(1, 0, 2), apkUrl, apkSize) },
                true,
                exact("installed=1.0.2, latest=v1.0.2, decision=up_to_date, download=none, notifications_permitted=true, notified=false, $VISIBLE_DETAIL"),
            ),
            Case(
                "newer and notified",
                "1.0.1",
                { LatestRelease(SemanticVersion(1, 0, 2), apkUrl, apkSize) },
                true,
                exact("installed=1.0.1, latest=v1.0.2, decision=newer_available, download=ok, notifications_permitted=true, notified=true, announce=alerted, $VISIBLE_DETAIL, notification_active=true"),
            ),
            Case(
                "newer and notifications not permitted",
                "1.0.1",
                { LatestRelease(SemanticVersion(1, 0, 2), apkUrl, apkSize) },
                false,
                exact("installed=1.0.1, latest=v1.0.2, decision=newer_available, download=skipped, notifications_permitted=false, notified=false, announce=not_permitted, $VISIBLE_DETAIL"),
            ),
            Case(
                "release check failed",
                "1.0.1",
                { throw CommunicationFailedException("down") },
                true,
                Regex("^installed=1\\.0\\.1, latest=none, decision=check_failed, download=none, reason=.*down, notifications_permitted=true, notified=false, " + Regex.escape(VISIBLE_DETAIL) + "$"),
            ),
        )
        cases.forEach { case ->
            val diagnostics = RecordingDiagnostics()
            useCase(
                FakeReleaseRepository(case.release),
                announcer = RecordingAnnouncer(permitted = case.notificationsPermitted),
                diagnostics = diagnostics,
            ).execute(case.installed)
            assertEquals(case.name, 1, diagnostics.recorded.size)
            val (type, detail) = diagnostics.recorded.single()
            assertEquals(case.name, DiagnosticEventType.UPDATE_CHECK, type)
            assertTrue("${case.name}: $detail", case.expectedDetail.matches(detail))
        }
    }

    @Test
    fun aCompletedCheckWritesTheTimestampAndAFailedCheckDoesNot() {
        data class Case(
            val name: String,
            val release: () -> LatestRelease,
            val expectedStatus: UpdateCheckStatus,
            val expectedStored: Instant?,
        )
        val cases = listOf(
            Case(
                "completed check",
                { LatestRelease(SemanticVersion(1, 0, 1), null, null) },
                UpdateCheckStatus.COMPLETED,
                checkedAt,
            ),
            Case(
                "retried check",
                { throw CommunicationFailedException("down") },
                UpdateCheckStatus.RETRY,
                null,
            ),
        )
        cases.forEach { case ->
            val lastChecked = InMemoryLastUpdateCheckRepository()
            val status = useCase(FakeReleaseRepository(case.release), lastChecked = lastChecked).execute("1.0.1")
            assertEquals(case.name, case.expectedStatus, status)
            assertEquals(case.name, case.expectedStored, lastChecked.read())
        }
    }

    @Test
    fun aNonCommunicationFailureIsRecordedAndNotRethrown() {
        data class Case(
            val name: String,
            val release: () -> LatestRelease,
            val announcer: UpdateAnnouncer,
            val expectedDetailParts: List<String>,
        )
        val cases = listOf(
            Case(
                "release read throws",
                { throw IllegalStateException("bad json") },
                RecordingAnnouncer(),
                listOf("decision=check_failed", "bad json"),
            ),
            Case(
                "announce throws",
                { LatestRelease(SemanticVersion(1, 0, 2), apkUrl, apkSize) },
                ThrowingAnnouncer(RuntimeException("notification failed")),
                listOf("notified=false", "notification failed"),
            ),
        )
        cases.forEach { case ->
            val diagnostics = RecordingDiagnostics()
            val lastChecked = InMemoryLastUpdateCheckRepository()
            val status = useCase(
                FakeReleaseRepository(case.release),
                announcer = case.announcer,
                diagnostics = diagnostics,
                lastChecked = lastChecked,
            ).execute("1.0.1")
            assertEquals(case.name, UpdateCheckStatus.FAILED, status)
            assertEquals(case.name, 1, diagnostics.recorded.size)
            val (type, detail) = diagnostics.recorded.single()
            assertEquals(case.name, DiagnosticEventType.UPDATE_CHECK, type)
            case.expectedDetailParts.forEach { part ->
                assertTrue("${case.name}: $detail", detail.contains(part))
            }
            assertNull(case.name, lastChecked.read())
        }
    }

    @Test
    fun theApkIsDownloadedBeforeTheNotificationIsPosted() {
        val order = CallOrder()
        val downloads = FakeApkDownloads(order)
        val announcer = RecordingAnnouncer(order)
        val diagnostics = RecordingDiagnostics()
        val lastChecked = InMemoryLastUpdateCheckRepository()
        val status = useCase(
            FakeReleaseRepository { LatestRelease(SemanticVersion(1, 0, 2), apkUrl, apkSize) },
            downloads,
            announcer,
            diagnostics,
            lastChecked,
        ).execute("1.0.1")
        assertEquals(UpdateCheckStatus.COMPLETED, status)
        assertEquals(listOf("download", "announce"), order.events)
        assertEquals(listOf(apkUrl to apkSize), downloads.calls)
        assertEquals(listOf(SemanticVersion(1, 0, 2) to downloadedApk), announcer.announced)
        assertTrue(diagnostics.recorded.single().second.contains("download=ok"))
        assertEquals(checkedAt, lastChecked.read())
    }

    @Test
    fun theAnnouncedVersionIsPassedToTheDownload() {
        val downloads = FakeApkDownloads()
        val status = useCase(
            FakeReleaseRepository { LatestRelease(SemanticVersion(1, 0, 2), apkUrl, apkSize) },
            downloads,
        ).execute("1.0.1")
        assertEquals(UpdateCheckStatus.COMPLETED, status)
        assertEquals(listOf(SemanticVersion(1, 0, 2)), downloads.versions)
    }

    @Test
    fun aDownloadFailedForANetworkReasonReturnsTheBoundedDownloadRetryStatus() {
        val downloads = FakeApkDownloads { _, _ -> throw ApkDownloadException("download failed: UnknownHostException", networkReason = true) }
        val announcer = RecordingAnnouncer()
        val status = useCase(
            FakeReleaseRepository { LatestRelease(SemanticVersion(1, 0, 2), apkUrl, apkSize) },
            downloads,
            announcer,
            RecordingDiagnostics(),
            InMemoryLastUpdateCheckRepository(),
        ).execute("1.0.1")
        assertEquals(UpdateCheckStatus.RETRY_DOWNLOAD, status)
        assertEquals(emptyList<Pair<SemanticVersion, File>>(), announcer.announced)
    }

    @Test
    fun aFailedDownloadIsRetriedWithoutANotification() {
        val downloads = FakeApkDownloads { _, _ -> throw ApkDownloadException("HTTP 503") }
        val announcer = RecordingAnnouncer()
        val diagnostics = RecordingDiagnostics()
        val lastChecked = InMemoryLastUpdateCheckRepository()
        val status = useCase(
            FakeReleaseRepository { LatestRelease(SemanticVersion(1, 0, 2), apkUrl, apkSize) },
            downloads,
            announcer,
            diagnostics,
            lastChecked,
        ).execute("1.0.1")
        assertEquals(UpdateCheckStatus.RETRY, status)
        assertEquals(emptyList<Pair<SemanticVersion, File>>(), announcer.announced)
        val detail = diagnostics.recorded.single().second
        assertTrue(detail, detail.contains("download=failed"))
        assertTrue(detail, detail.contains("reason=HTTP 503"))
        assertNull(lastChecked.read())
    }

    @Test
    fun aPermissionMissingCheckSkipsTheDownload() {
        val downloads = FakeApkDownloads()
        val announcer = RecordingAnnouncer(permitted = false)
        val diagnostics = RecordingDiagnostics()
        val lastChecked = InMemoryLastUpdateCheckRepository()
        val status = useCase(
            FakeReleaseRepository { LatestRelease(SemanticVersion(1, 0, 2), apkUrl, apkSize) },
            downloads,
            announcer,
            diagnostics,
            lastChecked,
        ).execute("1.0.1")
        assertEquals(UpdateCheckStatus.COMPLETED, status)
        assertEquals(emptyList<Pair<String, Long>>(), downloads.calls)
        assertEquals(emptyList<Pair<SemanticVersion, File>>(), announcer.announced)
        val detail = diagnostics.recorded.single().second
        assertTrue(detail, detail.contains("download=skipped"))
        assertTrue(detail, detail.contains("notified=false"))
        assertEquals(checkedAt, lastChecked.read())
    }

    @Test
    fun aCheckRecordsTheNotificationStateAndWhetherTheUpdateNotificationIsActiveAfterPosting() {
        data class Case(
            val name: String,
            val notified: Boolean,
            val conditions: NotificationConditions,
            val active: Boolean?,
            val expectedSuffix: String,
        )
        val unknownConditions = NotificationConditions(null, ChannelImportance.UNKNOWN, InterruptionFilter.UNKNOWN)
        val silencedConditions = NotificationConditions(true, ChannelImportance.LOW, InterruptionFilter.PRIORITY)
        val cases = listOf(
            Case(
                "posted and visible",
                true,
                visibleConditions,
                true,
                ", notification_active=true",
            ),
            Case(
                "posted but no longer active",
                true,
                silencedConditions,
                false,
                ", notification_active=false",
            ),
            Case(
                "posted and the active state cannot be read",
                true,
                unknownConditions,
                null,
                ", notification_active=unknown",
            ),
            Case(
                "not posted, so no active state is recorded",
                false,
                silencedConditions,
                null,
                "",
            ),
        )
        cases.forEach { case ->
            val diagnostics = RecordingDiagnostics()
            val announcer = RecordingAnnouncer(conditions = case.conditions, active = case.active, permitted = case.notified)
            useCase(
                FakeReleaseRepository { LatestRelease(SemanticVersion(1, 0, 2), apkUrl, apkSize) },
                announcer = announcer,
                diagnostics = diagnostics,
            ).execute("1.0.1")
            val (_, detail) = diagnostics.recorded.single()
            val conditionsPart = "notifications_enabled=${case.conditions.appNotificationsEnabled?.toString() ?: "unknown"}, " +
                "channel_importance=${case.conditions.updateChannelImportance.label}, " +
                "interruption_filter=${case.conditions.interruptionFilter.label}"
            assertTrue("${case.name}: $detail", detail.contains(conditionsPart))
            assertTrue("${case.name}: $detail", detail.endsWith(case.expectedSuffix))
        }
    }

    @Test
    fun theAnnounceBranchIsRecordedInTheCheckDetail() {
        data class Case(val outcome: AnnounceOutcome, val expectedNotified: Boolean)
        val cases = listOf(
            Case(AnnounceOutcome.ALERTED, true),
            Case(AnnounceOutcome.SILENT_UPDATE, true),
            Case(AnnounceOutcome.SKIPPED_RECENTLY_DISMISSED, false),
        )
        cases.forEach { case ->
            val diagnostics = RecordingDiagnostics()
            useCase(
                FakeReleaseRepository { LatestRelease(SemanticVersion(1, 0, 2), apkUrl, apkSize) },
                announcer = RecordingAnnouncer(outcome = case.outcome),
                diagnostics = diagnostics,
            ).execute("1.0.1")
            val (_, detail) = diagnostics.recorded.single()
            assertTrue(
                "${case.outcome}: $detail",
                detail.contains("notified=${case.expectedNotified}, announce=${case.outcome.label}, "),
            )
        }
    }

    @Test
    fun announcesTheChangesOfEveryReleaseNewerThanTheInstalledVersionNewestFirst() {
        data class Case(
            val name: String,
            val installed: String,
            val releases: List<LatestRelease>,
            val expectedAnnouncedChanges: List<List<ReleaseChanges>>,
        )
        val release103 = LatestRelease(SemanticVersion(1, 0, 3), apkUrl, apkSize, listOf("Fix A", "Fix B"))
        val release102 = LatestRelease(SemanticVersion(1, 0, 2), apkUrl, apkSize, listOf("Add C"))
        val release101 = LatestRelease(SemanticVersion(1, 0, 1), apkUrl, apkSize, listOf("Old D"))
        val newestWithoutApk = LatestRelease(SemanticVersion(1, 0, 3), null, null, listOf("Fix A", "Fix B"))
        val changes103 = ReleaseChanges(SemanticVersion(1, 0, 3), listOf("Fix A", "Fix B"))
        val changes102 = ReleaseChanges(SemanticVersion(1, 0, 2), listOf("Add C"))
        val cases = listOf(
            Case(
                "installed 1.0.1 gets 1.0.3 and 1.0.2 but not 1.0.1",
                "1.0.1",
                listOf(release103, release102, release101),
                listOf(listOf(changes103, changes102)),
            ),
            Case(
                "installed 1.0.2 gets only 1.0.3",
                "1.0.2",
                listOf(release103, release102, release101),
                listOf(listOf(changes103)),
            ),
            Case(
                "installed 1.0.3 is up to date and nothing is announced",
                "1.0.3",
                listOf(release103, release102, release101),
                emptyList(),
            ),
            Case(
                "newest release without an APK is not announced",
                "1.0.1",
                listOf(newestWithoutApk, release102, release101),
                emptyList(),
            ),
        )
        cases.forEach { case ->
            val announcer = RecordingAnnouncer()
            val status = useCase(FakeRecentReleasesRepository { case.releases }, announcer = announcer).execute(case.installed)
            assertEquals(case.name, UpdateCheckStatus.COMPLETED, status)
            assertEquals(case.name, case.expectedAnnouncedChanges, announcer.announcedChanges)
        }
    }

    private fun newerRelease(version: SemanticVersion = SemanticVersion(1, 0, 2)) = FakeReleaseRepository { LatestRelease(version, apkUrl, apkSize) }

    @Test
    fun aPostedNotificationWritesTheUtcDateOfTheClock() {
        data class Case(val name: String, val outcome: AnnounceOutcome, val now: Instant, val expectedStored: LocalDate?)
        val cases = listOf(
            Case("alerted", AnnounceOutcome.ALERTED, Instant.parse("2026-11-09T11:00:00Z"), LocalDate.of(2026, 11, 9)),
            Case("silent update", AnnounceOutcome.SILENT_UPDATE, Instant.parse("2026-11-09T11:00:00Z"), LocalDate.of(2026, 11, 9)),
            Case("last second of the UTC day", AnnounceOutcome.ALERTED, Instant.parse("2026-11-09T23:59:59Z"), LocalDate.of(2026, 11, 9)),
            Case("first second of the UTC day", AnnounceOutcome.ALERTED, Instant.parse("2026-11-10T00:00:00Z"), LocalDate.of(2026, 11, 10)),
            Case("year end", AnnounceOutcome.ALERTED, Instant.parse("2026-12-31T23:59:59Z"), LocalDate.of(2026, 12, 31)),
            Case("skipped because recently dismissed", AnnounceOutcome.SKIPPED_RECENTLY_DISMISSED, Instant.parse("2026-11-09T11:00:00Z"), null),
            Case("not permitted outcome", AnnounceOutcome.NOT_PERMITTED, Instant.parse("2026-11-09T11:00:00Z"), null),
        )
        cases.forEach { case ->
            val lastNotified = InMemoryLastUpdateNotificationRepository()
            val status = useCase(
                newerRelease(),
                announcer = RecordingAnnouncer(outcome = case.outcome),
                lastNotified = lastNotified,
                clock = { case.now },
            ).execute("1.0.1")
            assertEquals(case.name, UpdateCheckStatus.COMPLETED, status)
            assertEquals(case.name, case.expectedStored, lastNotified.read())
        }
    }

    @Test
    fun aSecondCheckOnTheSameUtcDayNeitherDownloadsNorAnnounces() {
        data class Case(val name: String, val firstAt: Instant, val secondAt: Instant, val secondVersion: SemanticVersion)
        val cases = listOf(
            Case("same release a minute later", Instant.parse("2026-11-09T11:00:00Z"), Instant.parse("2026-11-09T11:01:00Z"), SemanticVersion(1, 0, 2)),
            Case("same release at the end of the day", Instant.parse("2026-11-09T00:00:00Z"), Instant.parse("2026-11-09T23:59:59Z"), SemanticVersion(1, 0, 2)),
            Case("a newer release published the same day", Instant.parse("2026-11-09T11:00:00Z"), Instant.parse("2026-11-09T15:00:00Z"), SemanticVersion(1, 0, 3)),
        )
        cases.forEach { case ->
            val downloads = FakeApkDownloads()
            val announcer = RecordingAnnouncer()
            val lastNotified = InMemoryLastUpdateNotificationRepository()
            val first = useCase(newerRelease(), downloads, announcer, lastNotified = lastNotified, clock = { case.firstAt }).execute("1.0.1")
            val diagnostics = RecordingDiagnostics()
            val second = useCase(
                newerRelease(case.secondVersion),
                downloads,
                announcer,
                diagnostics,
                lastNotified = lastNotified,
                clock = { case.secondAt },
            ).execute("1.0.1")
            assertEquals(case.name, UpdateCheckStatus.COMPLETED, first)
            assertEquals(case.name, UpdateCheckStatus.COMPLETED, second)
            assertEquals(case.name, 1, downloads.calls.size)
            assertEquals(case.name, listOf(SemanticVersion(1, 0, 2) to downloadedApk), announcer.announced)
            assertEquals(case.name, 1, diagnostics.recorded.size)
            val (type, detail) = diagnostics.recorded.single()
            assertEquals(case.name, DiagnosticEventType.UPDATE_CHECK, type)
            assertTrue("${case.name}: $detail", detail.contains("notified=false"))
            assertTrue("${case.name}: $detail", Regex("reason=[^,]*already posted today").containsMatchIn(detail))
            assertEquals(case.name, case.firstAt.atZone(java.time.ZoneOffset.UTC).toLocalDate(), lastNotified.read())
        }
    }

    @Test
    fun aCheckOnTheNextUtcDayAnnouncesAgain() {
        val downloads = FakeApkDownloads()
        val announcer = RecordingAnnouncer()
        val lastNotified = InMemoryLastUpdateNotificationRepository()
        val checkTimes = listOf(
            Instant.parse("2026-11-09T23:59:59Z"),
            Instant.parse("2026-11-10T00:00:00Z"),
            Instant.parse("2026-11-10T11:00:00Z"),
            Instant.parse("2026-11-11T11:00:00Z"),
        )
        val expectedAnnouncements = listOf(1, 2, 2, 3)
        val expectedStoredDays = listOf(LocalDate.of(2026, 11, 9), LocalDate.of(2026, 11, 10), LocalDate.of(2026, 11, 10), LocalDate.of(2026, 11, 11))
        checkTimes.forEachIndexed { index, now ->
            val status = useCase(newerRelease(), downloads, announcer, lastNotified = lastNotified, clock = { now }).execute("1.0.1")
            assertEquals("check at $now", UpdateCheckStatus.COMPLETED, status)
            assertEquals("announcements after $now", expectedAnnouncements[index], announcer.announced.size)
            assertEquals("downloads after $now", expectedAnnouncements[index], downloads.calls.size)
            assertEquals("stored day after $now", expectedStoredDays[index], lastNotified.read())
        }
    }

    @Test
    fun aFailedDownloadThenASuccessfulRetryOnTheSameDayAnnouncesExactlyOnce() {
        data class Case(val name: String, val failure: ApkDownloadException, val expectedFirstStatus: UpdateCheckStatus)
        val cases = listOf(
            Case("network failure", ApkDownloadException("download failed: UnknownHostException", networkReason = true), UpdateCheckStatus.RETRY_DOWNLOAD),
            Case("server failure", ApkDownloadException("HTTP 503"), UpdateCheckStatus.RETRY),
        )
        cases.forEach { case ->
            var attempts = 0
            val downloads = FakeApkDownloads { _, _ ->
                attempts += 1
                if (attempts == 1) throw case.failure else downloadedApk
            }
            val announcer = RecordingAnnouncer()
            val lastNotified = InMemoryLastUpdateNotificationRepository()
            val firstAt = Instant.parse("2026-11-09T11:00:00Z")
            val first = useCase(newerRelease(), downloads, announcer, lastNotified = lastNotified, clock = { firstAt }).execute("1.0.1")
            assertEquals(case.name, case.expectedFirstStatus, first)
            assertEquals(case.name, emptyList<Pair<SemanticVersion, File>>(), announcer.announced)
            assertNull(case.name, lastNotified.read())
            val retryAt = firstAt.plusSeconds(300)
            val retry = useCase(newerRelease(), downloads, announcer, lastNotified = lastNotified, clock = { retryAt }).execute("1.0.1")
            assertEquals(case.name, UpdateCheckStatus.COMPLETED, retry)
            assertEquals(case.name, listOf(SemanticVersion(1, 0, 2) to downloadedApk), announcer.announced)
            assertEquals(case.name, LocalDate.of(2026, 11, 9), lastNotified.read())
            val later = useCase(newerRelease(), downloads, announcer, lastNotified = lastNotified, clock = { retryAt.plusSeconds(3600) }).execute("1.0.1")
            assertEquals(case.name, UpdateCheckStatus.COMPLETED, later)
            assertEquals(case.name, 1, announcer.announced.size)
            assertEquals(case.name, 2, downloads.calls.size)
        }
    }

    @Test
    fun aNotificationThatWasNotPostedLeavesTheDayOpenForTheNextCheck() {
        val downloads = FakeApkDownloads()
        val dismissed = RecordingAnnouncer(outcome = AnnounceOutcome.SKIPPED_RECENTLY_DISMISSED)
        val lastNotified = InMemoryLastUpdateNotificationRepository()
        val firstAt = Instant.parse("2026-11-09T11:00:00Z")
        useCase(newerRelease(), downloads, dismissed, lastNotified = lastNotified, clock = { firstAt }).execute("1.0.1")
        assertNull(lastNotified.read())
        val posting = RecordingAnnouncer()
        val status = useCase(
            newerRelease(),
            downloads,
            posting,
            lastNotified = lastNotified,
            clock = { firstAt.plusSeconds(300) },
        ).execute("1.0.1")
        assertEquals(UpdateCheckStatus.COMPLETED, status)
        assertEquals(1, dismissed.announced.size)
        assertEquals(1, posting.announced.size)
        assertEquals(LocalDate.of(2026, 11, 9), lastNotified.read())
    }

    @Test
    fun aFailedAnnounceDoesNotConsumeTheDay() {
        val downloads = FakeApkDownloads()
        val lastNotified = InMemoryLastUpdateNotificationRepository()
        val firstAt = Instant.parse("2026-11-09T11:00:00Z")
        val failed = useCase(
            newerRelease(),
            downloads,
            ThrowingAnnouncer(RuntimeException("notification failed")),
            lastNotified = lastNotified,
            clock = { firstAt },
        ).execute("1.0.1")
        assertEquals(UpdateCheckStatus.FAILED, failed)
        assertNull(lastNotified.read())
        val announcer = RecordingAnnouncer()
        val retried = useCase(newerRelease(), downloads, announcer, lastNotified = lastNotified, clock = { firstAt.plusSeconds(60) }).execute("1.0.1")
        assertEquals(UpdateCheckStatus.COMPLETED, retried)
        assertEquals(1, announcer.announced.size)
    }

    @Test
    fun aDayAlreadyConsumedStillLetsTheOtherOutcomesThrough() {
        data class Case(
            val name: String,
            val installed: String,
            val release: () -> LatestRelease,
            val permitted: Boolean,
            val expectedStatus: UpdateCheckStatus,
            val expectedDetailParts: List<String>,
        )
        val cases = listOf(
            Case(
                "up to date",
                "1.0.2",
                { LatestRelease(SemanticVersion(1, 0, 2), apkUrl, apkSize) },
                true,
                UpdateCheckStatus.COMPLETED,
                listOf("decision=up_to_date", "download=none", "notified=false"),
            ),
            Case(
                "newer without an apk",
                "1.0.1",
                { LatestRelease(SemanticVersion(1, 0, 2), null, null) },
                true,
                UpdateCheckStatus.COMPLETED,
                listOf("decision=newer_without_apk", "download=none", "notified=false"),
            ),
            Case(
                "notifications not permitted",
                "1.0.1",
                { LatestRelease(SemanticVersion(1, 0, 2), apkUrl, apkSize) },
                false,
                UpdateCheckStatus.COMPLETED,
                listOf("download=skipped", "notifications_permitted=false", "announce=not_permitted"),
            ),
            Case(
                "release check failed",
                "1.0.1",
                { throw CommunicationFailedException("down") },
                true,
                UpdateCheckStatus.RETRY,
                listOf("decision=check_failed", "down"),
            ),
            Case(
                "unreadable installed version",
                "0.0.0-dev",
                { LatestRelease(SemanticVersion(1, 0, 2), apkUrl, apkSize) },
                true,
                UpdateCheckStatus.FAILED,
                listOf("decision=check_failed", "installed version is not x.y.z"),
            ),
        )
        cases.forEach { case ->
            val now = Instant.parse("2026-11-09T11:00:00Z")
            val downloads = FakeApkDownloads()
            val announcer = RecordingAnnouncer(permitted = case.permitted)
            val diagnostics = RecordingDiagnostics()
            val lastNotified = InMemoryLastUpdateNotificationRepository(LocalDate.of(2026, 11, 9))
            val status = useCase(
                FakeReleaseRepository(case.release),
                downloads,
                announcer,
                diagnostics,
                lastNotified = lastNotified,
                clock = { now },
            ).execute(case.installed)
            assertEquals(case.name, case.expectedStatus, status)
            assertEquals(case.name, emptyList<Pair<String, Long>>(), downloads.calls)
            assertEquals(case.name, emptyList<Pair<SemanticVersion, File>>(), announcer.announced)
            val detail = diagnostics.recorded.single().second
            case.expectedDetailParts.forEach { part -> assertTrue("${case.name}: $detail", detail.contains(part)) }
            assertEquals(case.name, LocalDate.of(2026, 11, 9), lastNotified.read())
        }
    }

    @Test
    fun theNotificationOfAnEarlierDayDoesNotBlockTheCheck() {
        val earlierDays = listOf(LocalDate.of(2026, 11, 8), LocalDate.of(2026, 10, 9), LocalDate.of(2025, 11, 9))
        earlierDays.forEach { earlier ->
            val announcer = RecordingAnnouncer()
            val lastNotified = InMemoryLastUpdateNotificationRepository(earlier)
            val status = useCase(
                newerRelease(),
                announcer = announcer,
                lastNotified = lastNotified,
                clock = { Instant.parse("2026-11-09T11:00:00Z") },
            ).execute("1.0.1")
            assertEquals("$earlier", UpdateCheckStatus.COMPLETED, status)
            assertEquals("$earlier", 1, announcer.announced.size)
            assertEquals("$earlier", LocalDate.of(2026, 11, 9), lastNotified.read())
        }
    }
}
