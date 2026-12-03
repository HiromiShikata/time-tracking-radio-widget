package com.hiromishikata.timetrackingradio.usecase

import com.hiromishikata.timetrackingradio.domain.DiagnosticEventType
import com.hiromishikata.timetrackingradio.domain.DiagnosticSink
import com.hiromishikata.timetrackingradio.domain.EndpointProjects
import com.hiromishikata.timetrackingradio.domain.EndpointProjectsRepository

class ApplyEndpointProjectsUseCase(
    private val repository: EndpointProjectsRepository,
    private val diagnostics: DiagnosticSink,
) {
    fun execute(projects: EndpointProjects) {
        when (projects) {
            EndpointProjects.NotProvided -> Unit
            is EndpointProjects.Invalid -> diagnostics.record(
                DiagnosticEventType.ENDPOINT_PROJECTS_INVALID,
                "reason=${projects.reason}",
            )
            is EndpointProjects.Provided -> if (repository.read() != projects.names) {
                repository.write(projects.names)
                diagnostics.record(
                    DiagnosticEventType.ENDPOINT_PROJECTS_CHANGED,
                    projects.names.joinToString(", ", "projects=[", "]"),
                )
            }
        }
    }
}
