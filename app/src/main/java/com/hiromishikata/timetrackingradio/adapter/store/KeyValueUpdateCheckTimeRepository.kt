package com.hiromishikata.timetrackingradio.adapter.store

import android.util.Log
import com.hiromishikata.timetrackingradio.domain.UpdateCheckTimeRepository
import com.hiromishikata.timetrackingradio.domain.UpdateCheckTimeUtc
import com.hiromishikata.timetrackingradio.domain.parseUpdateCheckTime

class KeyValueUpdateCheckTimeRepository(private val store: KeyValueStore) : UpdateCheckTimeRepository {
    override fun read(): UpdateCheckTimeUtc {
        val text = store.read(TIME_KEY) ?: return UpdateCheckTimeUtc.DEFAULT
        return parseUpdateCheckTime(text) ?: run {
            Log.w(TAG, "stored value for $TIME_KEY is malformed; the default time is used")
            UpdateCheckTimeUtc.DEFAULT
        }
    }

    override fun write(time: UpdateCheckTimeUtc) {
        store.write(TIME_KEY, time.displayText())
    }

    private companion object {
        const val TAG = "UpdateCheckTimeRepo"
        const val TIME_KEY = "update_check_time_utc"
    }
}
