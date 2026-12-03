package com.hiromishikata.timetrackingradio.adapter.store

import com.hiromishikata.timetrackingradio.domain.EndpointProjectsRepository

class KeyValueEndpointProjectsRepository(private val store: KeyValueStore) : EndpointProjectsRepository {
    override fun read(): List<String>? = store.read(KEY)?.split(LINE_SEPARATOR)

    override fun write(names: List<String>) {
        store.write(KEY, names.joinToString(LINE_SEPARATOR))
    }

    private companion object {
        const val KEY = "endpoint_projects"
        const val LINE_SEPARATOR = "\n"
    }
}
