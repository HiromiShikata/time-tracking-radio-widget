package com.hiromishikata.timetrackingradio.adapter.store

import com.hiromishikata.timetrackingradio.domain.UpdateCheckTimeRepository
import com.hiromishikata.timetrackingradio.domain.UpdateCheckTimeUtc
import com.hiromishikata.timetrackingradio.domain.parseUpdateCheckTime

class KeyValueUpdateCheckTimeRepository(private val store: KeyValueStore) : UpdateCheckTimeRepository {
    override fun read(): UpdateCheckTimeUtc =
        store.read(TIME_KEY)?.let(::parseUpdateCheckTime) ?: UpdateCheckTimeUtc.DEFAULT

    override fun write(time: UpdateCheckTimeUtc) {
        store.write(TIME_KEY, time.displayText())
    }

    private companion object {
        const val TIME_KEY = "update_check_time_utc"
    }
}
