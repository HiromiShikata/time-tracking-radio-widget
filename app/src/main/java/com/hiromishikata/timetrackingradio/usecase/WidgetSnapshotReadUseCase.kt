package com.hiromishikata.timetrackingradio.usecase

import com.hiromishikata.timetrackingradio.domain.CommunicationFailedException
import com.hiromishikata.timetrackingradio.domain.EndpointProjects
import com.hiromishikata.timetrackingradio.domain.SelectionRepository
import com.hiromishikata.timetrackingradio.domain.WidgetSnapshot
import com.hiromishikata.timetrackingradio.domain.WidgetSnapshotRepository
import com.hiromishikata.timetrackingradio.domain.applySelectionResponse
import com.hiromishikata.timetrackingradio.domain.markUnreachable
import java.time.Instant

class WidgetSnapshotReadUseCase(
    private val selections: SelectionRepository,
    private val snapshots: WidgetSnapshotRepository,
    private val applyEndpointProjects: (EndpointProjects) -> Unit = {},
    private val clock: () -> Instant,
) {
    fun execute(): WidgetSnapshot {
        val previous = snapshots.read()
        val next = try {
            val response = selections.read()
            if (response is com.hiromishikata.timetrackingradio.domain.SelectionResponse.Accepted) {
                applyEndpointProjects(response.projects)
            }
            applySelectionResponse(response, previous, clock())
        } catch (failure: CommunicationFailedException) {
            markUnreachable(previous)
        } catch (failure: Throwable) {
            snapshots.write(previous.copy(sending = null))
            throw failure
        }
        snapshots.write(next)
        return next
    }
}
