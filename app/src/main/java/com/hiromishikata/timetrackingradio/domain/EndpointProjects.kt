package com.hiromishikata.timetrackingradio.domain

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

sealed interface EndpointProjects {
    data object NotProvided : EndpointProjects

    data class Provided(val names: List<String>) : EndpointProjects

    data class Invalid(val reason: String) : EndpointProjects
}

fun parseEndpointProjects(root: JsonObject): EndpointProjects {
    val element = root["projects"] ?: return EndpointProjects.NotProvided
    val array = element as? JsonArray ?: return EndpointProjects.Invalid("not an array")
    if (array.isEmpty()) return EndpointProjects.Invalid("empty")
    val names = mutableListOf<String>()
    for (element in array) {
        val primitive = element as? JsonPrimitive
            ?: return EndpointProjects.Invalid("contains a non-string")
        if (!primitive.isString) return EndpointProjects.Invalid("contains a non-string")
        val name = primitive.content
        if (name.isEmpty()) return EndpointProjects.Invalid("contains an empty name")
        if ('\n' in name || '\r' in name) return EndpointProjects.Invalid("contains a name with a line break")
        names += name
    }
    if (names.size != names.distinct().size) return EndpointProjects.Invalid("contains a duplicated name")
    return EndpointProjects.Provided(names)
}

fun effectiveProjectNames(endpointProjects: List<String>?, localProjects: List<String>): List<String> =
    endpointProjects ?: localProjects

fun WidgetSettings.withEndpointProjects(endpointProjects: List<String>?): WidgetSettings =
    copy(projects = effectiveProjectNames(endpointProjects, projects))
