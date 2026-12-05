package com.hiromishikata.timetrackingradio.adapter.store

import com.hiromishikata.timetrackingradio.domain.EndpointProjectsRepository
import com.hiromishikata.timetrackingradio.domain.StoredEndpointProjects

class KeyValueEndpointProjectsRepository(private val store: KeyValueStore) : EndpointProjectsRepository {
    override fun read(): StoredEndpointProjects? {
        val value = store.read(ENDPOINT_PROJECTS_KEY) ?: return null
        val endpointUrl = value.substringBefore(LINE_SEPARATOR)
        val names = value.substringAfter(LINE_SEPARATOR, "")
        return StoredEndpointProjects(endpointUrl, names.split(LINE_SEPARATOR))
    }

    override fun write(stored: StoredEndpointProjects) {
        val names = stored.names.joinToString(LINE_SEPARATOR)
        store.write(ENDPOINT_PROJECTS_KEY, "${stored.endpointUrl}$LINE_SEPARATOR$names")
    }

    private companion object {
        const val ENDPOINT_PROJECTS_KEY = "endpoint_projects_with_url"
        const val LINE_SEPARATOR = "\n"
    }
}
