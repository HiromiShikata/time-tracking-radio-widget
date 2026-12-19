package com.hiromishikata.timetrackingradio.adapter.store

import com.hiromishikata.timetrackingradio.domain.EndpointProjectsRepository
import com.hiromishikata.timetrackingradio.domain.StoredEndpointProjects

class KeyValueEndpointProjectsRepository(private val store: KeyValueStore) : EndpointProjectsRepository {
    override fun read(): StoredEndpointProjects? {
        val currentValue = store.read(ENDPOINT_PROJECTS_KEY)
        if (currentValue != null) {
            val endpointUrl = currentValue.substringBefore(LINE_SEPARATOR)
            val names = currentValue.substringAfter(LINE_SEPARATOR, "")
            return StoredEndpointProjects(endpointUrl, names.split(LINE_SEPARATOR))
        }

        val names = store.read(LEGACY_ENDPOINT_PROJECTS_KEY) ?: return null
        val endpointUrl = store.read(LEGACY_ENDPOINT_PROJECTS_URL_KEY) ?: return null
        return StoredEndpointProjects(endpointUrl, names.split(LINE_SEPARATOR))
    }

    override fun write(stored: StoredEndpointProjects) {
        val names = stored.names.joinToString(LINE_SEPARATOR)
        store.write(ENDPOINT_PROJECTS_KEY, "${stored.endpointUrl}$LINE_SEPARATOR$names")
    }

    private companion object {
        const val ENDPOINT_PROJECTS_KEY = "endpoint_projects_with_url"
        const val LEGACY_ENDPOINT_PROJECTS_KEY = "endpoint_projects"
        const val LEGACY_ENDPOINT_PROJECTS_URL_KEY = "endpoint_projects_url"
        const val LINE_SEPARATOR = "\n"
    }
}
