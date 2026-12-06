package com.hiromishikata.timetrackingradio.domain

import java.time.Instant
import java.time.LocalDate

interface SelectionRepository {
    fun read(): SelectionResponse

    fun update(request: SelectionRequest, tappedAt: Instant): SelectionResponse
}

interface UnstampedSelectionRepository {
    fun updateUnstamped(request: SelectionRequest): SelectionResponse
}

interface WidgetSnapshotRepository {
    fun read(): WidgetSnapshot

    fun write(snapshot: WidgetSnapshot)
}

interface WidgetSettingsRepository {
    fun read(): WidgetSettings?

    fun write(settings: WidgetSettings)
}

interface EndpointProjectsRepository {
    fun read(): StoredEndpointProjects?

    fun write(stored: StoredEndpointProjects)
}

interface ReleaseRepository {
    fun readRecent(): List<LatestRelease>
}

interface LastUpdateCheckRepository {
    fun read(): Instant?

    fun write(at: Instant)
}

interface UpdateCheckTimeRepository {
    fun read(): UpdateCheckTimeUtc

    fun write(time: UpdateCheckTimeUtc)
}

interface LastUpdateNotificationRepository {
    fun read(): LocalDate?

    fun write(day: LocalDate)
}
