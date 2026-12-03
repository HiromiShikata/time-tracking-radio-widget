package com.hiromishikata.timetrackingradio.usecase

import com.hiromishikata.timetrackingradio.domain.EndpointProjectsRepository
import com.hiromishikata.timetrackingradio.domain.StoredEndpointProjects

class FakeEndpointProjectsRepository(initial: StoredEndpointProjects? = null) : EndpointProjectsRepository {
    var stored: StoredEndpointProjects? = initial
    val writes = mutableListOf<StoredEndpointProjects>()

    override fun read(): StoredEndpointProjects? = stored

    override fun write(stored: StoredEndpointProjects) {
        writes += stored
        this.stored = stored
    }
}
