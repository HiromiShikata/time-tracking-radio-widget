package com.hiromishikata.timetrackingradio.usecase

import com.hiromishikata.timetrackingradio.domain.DiagnosticEventType
import com.hiromishikata.timetrackingradio.domain.DiagnosticSink
import com.hiromishikata.timetrackingradio.domain.EndpointProjects
import org.junit.Assert.assertEquals
import org.junit.Test

class ApplyEndpointProjectsUseCaseTest {
    private class RecordingDiagnostics : DiagnosticSink {
        val records = mutableListOf<Pair<DiagnosticEventType, String>>()

        override fun record(type: DiagnosticEventType, detail: String) {
            records += type to detail
        }
    }

    @Test
    fun appliesEndpointProjectsOnlyWhenTheStoredValueChanges() {
        data class Case(
            val name: String,
            val initial: List<String>?,
            val input: EndpointProjects,
            val expectedWrites: List<List<String>>,
            val expectedRecords: List<Pair<DiagnosticEventType, String>>,
            val expectedStored: List<String>?,
        )
        val cases = listOf(
            Case("not provided", listOf("local"), EndpointProjects.NotProvided, emptyList(), emptyList(), listOf("local")),
            Case("invalid", listOf("old"), EndpointProjects.Invalid("empty"), emptyList(), listOf(DiagnosticEventType.ENDPOINT_PROJECTS_INVALID to "reason=empty"), listOf("old")),
            Case("changed", listOf("old"), EndpointProjects.Provided(listOf("a", "b")), listOf(listOf("a", "b")), listOf(DiagnosticEventType.ENDPOINT_PROJECTS_CHANGED to "projects=[a, b]"), listOf("a", "b")),
            Case("equal", listOf("a", "b"), EndpointProjects.Provided(listOf("a", "b")), emptyList(), emptyList(), listOf("a", "b")),
            Case("first provided", null, EndpointProjects.Provided(listOf("a")), listOf(listOf("a")), listOf(DiagnosticEventType.ENDPOINT_PROJECTS_CHANGED to "projects=[a]"), listOf("a")),
        )
        cases.forEach { case ->
            val repository = FakeEndpointProjectsRepository(case.initial)
            val diagnostics = RecordingDiagnostics()
            ApplyEndpointProjectsUseCase(repository, diagnostics).execute(case.input)
            assertEquals(case.name, case.expectedWrites, repository.writes)
            assertEquals(case.name, case.expectedRecords, diagnostics.records)
            assertEquals(case.name, case.expectedStored, repository.read())
        }
    }
}
