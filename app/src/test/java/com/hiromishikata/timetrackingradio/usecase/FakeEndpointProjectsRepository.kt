package com.hiromishikata.timetrackingradio.usecase

import com.hiromishikata.timetrackingradio.domain.EndpointProjectsRepository

class FakeEndpointProjectsRepository(initial: List<String>? = null) : EndpointProjectsRepository {
    var stored: List<String>? = initial
    val writes = mutableListOf<List<String>>()

    override fun read(): List<String>? = stored

    override fun write(names: List<String>) {
        writes += names
        stored = names
    }
}
