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
    fun readsEndpointProjectsFromLegacyKeysWhenCurrentKeyIsAbsent() {
        val store = InMemoryKeyValueStore()
        store.write("endpoint_projects", "project-b\nproject-a")
        store.write("endpoint_projects_url", "https://legacy.example.com")

        assertEquals(
            StoredEndpointProjects("https://legacy.example.com", listOf("project-b", "project-a")),
            KeyValueEndpointProjectsRepository(store).read(),
        )
    }

    @Test
    fun currentKeyWinsOverLegacyKeys() {
        val store = InMemoryKeyValueStore()
        val current = StoredEndpointProjects("https://current.example.com", listOf("current-a", "current-b"))
        store.write("endpoint_projects", "legacy-a\nlegacy-b")
        store.write("endpoint_projects_url", "https://legacy.example.com")
        val repository = KeyValueEndpointProjectsRepository(store)

        repository.write(current)

        assertEquals(current, repository.read())
    }

    @Test
    fun readsNullWhenOnlyOneLegacyKeyIsPresent() {
        listOf(
            "endpoint_projects" to "project-a\nproject-b",
            "endpoint_projects_url" to "https://legacy.example.com",
        ).forEach { (key, value) ->
            val store = InMemoryKeyValueStore()
            store.write(key, value)

            assertNull(KeyValueEndpointProjectsRepository(store).read())
        }
    }

    @Test
    fun writesNewDataToCurrentKeyAfterReadingLegacyData() {
        val store = InMemoryKeyValueStore()
        store.write("endpoint_projects", "legacy-a\nlegacy-b")
        store.write("endpoint_projects_url", "https://legacy.example.com")
        val repository = KeyValueEndpointProjectsRepository(store)
        val current = StoredEndpointProjects("https://current.example.com", listOf("current-a", "current-b"))

        repository.read()
        repository.write(current)

        assertEquals(current, repository.read())
        assertEquals(
            "https://current.example.com\ncurrent-a\ncurrent-b",
            store.read("endpoint_projects_with_url"),
        )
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
