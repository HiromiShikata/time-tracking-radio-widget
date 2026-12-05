package com.hiromishikata.timetrackingradio.adapter.store

import com.hiromishikata.timetrackingradio.domain.StoredEndpointProjects
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyValueEndpointProjectsRepositoryTest {
    private class RecordingKeyValueStore(private val inner: InMemoryKeyValueStore = InMemoryKeyValueStore()) : KeyValueStore {
        var writeCount = 0
        var afterEachWrite: () -> Unit = {}

        override fun read(key: String): String? = inner.read(key)

        override fun write(key: String, value: String?) {
            writeCount += 1
            inner.write(key, value)
            afterEachWrite()
        }
    }

    @Test
    fun readsNullWhenNothingIsWritten() {
        assertNull(KeyValueEndpointProjectsRepository(InMemoryKeyValueStore()).read())
    }

    @Test
    fun writesAndReadsTheEndpointUrlAndOrderedNames() {
        val repository = KeyValueEndpointProjectsRepository(InMemoryKeyValueStore())
        val stored = StoredEndpointProjects("https://example.com", listOf("project-b", "project-a"))

        repository.write(stored)

        assertEquals(stored, repository.read())
    }

    @Test
    fun persistsTheEndpointUrlAndTheNamesInOneStoreWrite() {
        val store = RecordingKeyValueStore()
        KeyValueEndpointProjectsRepository(store).write(
            StoredEndpointProjects("https://example.com", listOf("project-a")),
        )

        assertEquals(1, store.writeCount)
    }

    @Test
    fun neverReadsTheNamesOfOneEndpointWithTheUrlOfAnother() {
        val store = RecordingKeyValueStore()
        val repository = KeyValueEndpointProjectsRepository(store)
        val endpointA = StoredEndpointProjects("https://a.example.com", listOf("project-a1", "project-a2"))
        val endpointB = StoredEndpointProjects("https://b.example.com", listOf("project-b1"))
        val observed = mutableListOf<StoredEndpointProjects?>()
        store.afterEachWrite = { observed.add(repository.read()) }

        repository.write(endpointA)
        repository.write(endpointB)

        assertTrue(observed.isNotEmpty())
        observed.forEach { assertTrue("mixed read: $it", it == null || it == endpointA || it == endpointB) }
    }
}
