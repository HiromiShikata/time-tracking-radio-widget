package com.hiromishikata.timetrackingradio.adapter.store

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KeyValueEndpointProjectsRepositoryTest {
    @Test
    fun readsNullUntilWrittenAndStoresOrderedNamesUnderEndpointProjectsKey() {
        val store = InMemoryKeyValueStore()
        val repository = KeyValueEndpointProjectsRepository(store)
        assertNull(repository.read())
        repository.write(listOf("project-b", "project-a"))
        assertEquals("project-b\nproject-a", store.read("endpoint_projects"))
        assertEquals(listOf("project-b", "project-a"), repository.read())
    }
}
