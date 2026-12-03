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
    fun endpointProjectsTakePrecedenceWithoutChangingOtherWidgetSettings() {
        val local = listOf("project-a", "project-b")
        val endpoint = listOf("project-b")
        val settings = WidgetSettings("https://example.com", local)
        assertEquals(endpoint, effectiveProjectNames(endpoint, local))
        assertEquals(local, effectiveProjectNames(null, local))
        assertEquals(settings.copy(projects = endpoint), settings.withEndpointProjects(endpoint))
        assertEquals(settings, settings.withEndpointProjects(null))
    }
}
