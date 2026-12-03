package com.hiromishikata.timetrackingradio.adapter.store

import com.hiromishikata.timetrackingradio.domain.StoredEndpointProjects
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KeyValueEndpointProjectsRepositoryTest {
    @Test
    fun readsNullWhenNothingOrOnlyOneEndpointProjectsKeyIsWritten() {
        val store = InMemoryKeyValueStore()
        val repository = KeyValueEndpointProjectsRepository(store)
        assertNull(repository.read())

        store.write("endpoint_projects", "project-a")
        assertNull(repository.read())
        store.write("endpoint_projects", null)
        store.write("endpoint_projects_url", "https://example.com")
        assertNull(repository.read())
    }

    @Test
    fun writesAndReadsTheEndpointUrlAndOrderedNames() {
        val store = InMemoryKeyValueStore()
        val repository = KeyValueEndpointProjectsRepository(store)
        val stored = StoredEndpointProjects("https://example.com", listOf("project-b", "project-a"))

        repository.write(stored)

        assertEquals("project-b\nproject-a", store.read("endpoint_projects"))
        assertEquals("https://example.com", store.read("endpoint_projects_url"))
        assertEquals(stored, repository.read())
    }
}
