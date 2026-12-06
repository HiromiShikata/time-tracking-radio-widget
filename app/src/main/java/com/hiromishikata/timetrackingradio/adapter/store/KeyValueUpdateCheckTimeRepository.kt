package com.hiromishikata.timetrackingradio.adapter.store

import com.hiromishikata.timetrackingradio.domain.UpdateCheckTimeRepository
import com.hiromishikata.timetrackingradio.domain.UpdateCheckTimeUtc
import com.hiromishikata.timetrackingradio.domain.parseUpdateCheckTime
import java.util.logging.Logger

class KeyValueUpdateCheckTimeRepository(private val store: KeyValueStore) : UpdateCheckTimeRepository {
    override fun read(): UpdateCheckTimeUtc {
        val text = store.read(TIME_KEY) ?: return UpdateCheckTimeUtc.DEFAULT
        return parseUpdateCheckTime(text) ?: run {
            logger.warning("stored value for $TIME_KEY is malformed; the default time is used")
            UpdateCheckTimeUtc.DEFAULT
        }
    }

    override fun write(time: UpdateCheckTimeUtc) {
        store.write(TIME_KEY, time.displayText())
    }

    private companion object {
        val logger: Logger = Logger.getLogger("UpdateCheckTimeRepo")
        const val TIME_KEY = "update_check_time_utc"
    }
}
