package com.hiromishikata.timetrackingradio.usecase

import com.hiromishikata.timetrackingradio.domain.DiagnosticEventType
import com.hiromishikata.timetrackingradio.domain.DiagnosticSink
import com.hiromishikata.timetrackingradio.domain.EndpointProjects
import com.hiromishikata.timetrackingradio.domain.StoredEndpointProjects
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
    fun appliesEndpointProjectsOnlyWhenTheStoredValueAndUrlChange() {
        val endpointUrl = "https://example.com/endpoint-a"
        data class Case(
            val name: String,
            val initial: StoredEndpointProjects?,
            val input: EndpointProjects,
            val inputUrl: String,
            val expectedWrites: List<StoredEndpointProjects>,
            val expectedRecords: List<Pair<DiagnosticEventType, String>>,
            val expectedStored: StoredEndpointProjects?,
        )
        val cases = listOf(
            Case("not provided", StoredEndpointProjects(endpointUrl, listOf("local")), EndpointProjects.NotProvided, endpointUrl, emptyList(), emptyList(), StoredEndpointProjects(endpointUrl, listOf("local"))),
            Case("invalid", StoredEndpointProjects(endpointUrl, listOf("old")), EndpointProjects.Invalid("empty"), endpointUrl, emptyList(), listOf(DiagnosticEventType.ENDPOINT_PROJECTS_INVALID to "reason=empty"), StoredEndpointProjects(endpointUrl, listOf("old"))),
            Case("changed", StoredEndpointProjects(endpointUrl, listOf("old")), EndpointProjects.Provided(listOf("a", "b")), endpointUrl, listOf(StoredEndpointProjects(endpointUrl, listOf("a", "b"))), listOf(DiagnosticEventType.ENDPOINT_PROJECTS_CHANGED to "projects=[a, b]"), StoredEndpointProjects(endpointUrl, listOf("a", "b"))),
            Case("different URL", StoredEndpointProjects(endpointUrl, listOf("a", "b")), EndpointProjects.Provided(listOf("a", "b")), "https://example.com/endpoint-b", listOf(StoredEndpointProjects("https://example.com/endpoint-b", listOf("a", "b"))), listOf(DiagnosticEventType.ENDPOINT_PROJECTS_CHANGED to "projects=[a, b]"), StoredEndpointProjects("https://example.com/endpoint-b", listOf("a", "b"))),
            Case("equal", StoredEndpointProjects(endpointUrl, listOf("a", "b")), EndpointProjects.Provided(listOf("a", "b")), endpointUrl, emptyList(), emptyList(), StoredEndpointProjects(endpointUrl, listOf("a", "b"))),
            Case("first provided", null, EndpointProjects.Provided(listOf("a")), endpointUrl, listOf(StoredEndpointProjects(endpointUrl, listOf("a"))), listOf(DiagnosticEventType.ENDPOINT_PROJECTS_CHANGED to "projects=[a]"), StoredEndpointProjects(endpointUrl, listOf("a"))),
        )
        cases.forEach { case ->
            val repository = FakeEndpointProjectsRepository(case.initial)
            val diagnostics = RecordingDiagnostics()
            ApplyEndpointProjectsUseCase(repository, diagnostics).execute(case.input, case.inputUrl)
            assertEquals(case.name, case.expectedWrites, repository.writes)
            assertEquals(case.name, case.expectedRecords, diagnostics.records)
            assertEquals(case.name, case.expectedStored, repository.read())
        }
    }
}
