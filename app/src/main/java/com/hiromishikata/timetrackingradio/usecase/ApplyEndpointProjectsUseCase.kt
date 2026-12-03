package com.hiromishikata.timetrackingradio.usecase

import com.hiromishikata.timetrackingradio.domain.DiagnosticEventType
import com.hiromishikata.timetrackingradio.domain.DiagnosticSink
import com.hiromishikata.timetrackingradio.domain.EndpointProjects
import com.hiromishikata.timetrackingradio.domain.EndpointProjectsRepository
import com.hiromishikata.timetrackingradio.domain.StoredEndpointProjects

class ApplyEndpointProjectsUseCase(
    private val repository: EndpointProjectsRepository,
    private val diagnostics: DiagnosticSink,
) {
    fun execute(projects: EndpointProjects, endpointUrl: String) {
        when (projects) {
            EndpointProjects.NotProvided -> Unit
            is EndpointProjects.Invalid -> diagnostics.record(
                DiagnosticEventType.ENDPOINT_PROJECTS_INVALID,
                "reason=${projects.reason}",
            )
            is EndpointProjects.Provided -> {
                val stored = StoredEndpointProjects(endpointUrl, projects.names)
                if (repository.read() != stored) {
                    repository.write(stored)
                    diagnostics.record(
                        DiagnosticEventType.ENDPOINT_PROJECTS_CHANGED,
                        projects.names.joinToString(", ", "projects=[", "]"),
                    )
                }
            }
        }
    }
}
