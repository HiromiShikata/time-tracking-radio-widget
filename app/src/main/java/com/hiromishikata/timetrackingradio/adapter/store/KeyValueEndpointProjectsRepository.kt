package com.hiromishikata.timetrackingradio.adapter.store

import com.hiromishikata.timetrackingradio.domain.EndpointProjectsRepository
import com.hiromishikata.timetrackingradio.domain.StoredEndpointProjects

class KeyValueEndpointProjectsRepository(private val store: KeyValueStore) : EndpointProjectsRepository {
    override fun read(): StoredEndpointProjects? {
        val names = store.read(NAMES_KEY) ?: return null
        val endpointUrl = store.read(URL_KEY) ?: return null
        return StoredEndpointProjects(endpointUrl, names.split(LINE_SEPARATOR))
    }

    override fun write(stored: StoredEndpointProjects) {
        store.write(NAMES_KEY, stored.names.joinToString(LINE_SEPARATOR))
        store.write(URL_KEY, stored.endpointUrl)
    }

    private companion object {
        const val NAMES_KEY = "endpoint_projects"
        const val URL_KEY = "endpoint_projects_url"
        const val LINE_SEPARATOR = "\n"
    }
}
