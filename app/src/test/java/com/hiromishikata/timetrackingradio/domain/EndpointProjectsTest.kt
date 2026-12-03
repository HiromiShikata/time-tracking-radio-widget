package com.hiromishikata.timetrackingradio.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

class EndpointProjectsTest {
    @Test
    fun parsesEveryEndpointProjectsShapeInContractOrder() {
        val cases = listOf(
            "absent" to ("{}" to EndpointProjects.NotProvided),
            "not an array" to ("{\"projects\":null}" to EndpointProjects.Invalid("not an array")),
            "empty" to ("{\"projects\":[]}" to EndpointProjects.Invalid("empty")),
            "non-string" to ("{\"projects\":[\"project-a\",1]}" to EndpointProjects.Invalid("contains a non-string")),
            "empty name" to ("{\"projects\":[\"\"]}" to EndpointProjects.Invalid("contains an empty name")),
            "line break" to ("{\"projects\":[\"project-a\\nproject-b\"]}" to EndpointProjects.Invalid("contains a name with a line break")),
            "duplicate" to ("{\"projects\":[\"project-a\",\"project-a\"]}" to EndpointProjects.Invalid("contains a duplicated name")),
            "valid" to ("{\"projects\":[\"project-b\",\"project-a\"]}" to EndpointProjects.Provided(listOf("project-b", "project-a"))),
            "first failing rule wins" to ("{\"projects\":[\"\",\"\"]}" to EndpointProjects.Invalid("contains an empty name")),
        )
        cases.forEach { (name, input) ->
            val result = runCatching { parseEndpointProjects(Json.parseToJsonElement(input.first).jsonObject) }
            assertEquals(name, input.second, result.getOrNull())
        }
    }

    @Test
    fun endpointProjectsAreUsedOnlyForTheMatchingEndpointUrl() {
        data class Case(
            val name: String,
            val stored: StoredEndpointProjects?,
            val endpointUrl: String,
            val localProjects: List<String>,
            val expected: List<String>,
        )
        val cases = listOf(
            Case("same URL", StoredEndpointProjects("https://example.com/a", listOf("project-b")), "https://example.com/a", listOf("project-a"), listOf("project-b")),
            Case("different URL", StoredEndpointProjects("https://example.com/a", listOf("project-b")), "https://example.com/b", listOf("project-a"), listOf("project-a")),
            Case("no stored list", null, "https://example.com/a", listOf("project-a"), listOf("project-a")),
        )
        cases.forEach { case ->
            assertEquals("case=${case.name}", case.expected, effectiveProjectNames(case.stored, case.endpointUrl, case.localProjects))
        }

        val settings = WidgetSettings("https://example.com/a", listOf("project-a"))
        assertEquals(settings.copy(projects = listOf("project-b")), settings.withEndpointProjects(StoredEndpointProjects(settings.endpointUrl, listOf("project-b"))))
        assertEquals(settings, settings.withEndpointProjects(StoredEndpointProjects("https://example.com/b", listOf("project-b"))))
        assertEquals(settings, settings.withEndpointProjects(null))
    }
}
