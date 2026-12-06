package com.hiromishikata.timetrackingradio.adapter.store

import android.util.Log
import com.hiromishikata.timetrackingradio.domain.LastUpdateNotificationRepository
import java.time.LocalDate
import java.time.format.DateTimeParseException

class KeyValueLastUpdateNotificationRepository(private val store: KeyValueStore) : LastUpdateNotificationRepository {
    override fun read(): LocalDate? {
        val text = store.read(LAST_NOTIFICATION_KEY) ?: return null
        return try {
            LocalDate.parse(text)
        } catch (unparseable: DateTimeParseException) {
            Log.w(TAG, "stored value for $LAST_NOTIFICATION_KEY is malformed; no notification is assumed")
            null
        }
    }

    override fun write(day: LocalDate) {
        store.write(LAST_NOTIFICATION_KEY, day.toString())
    }

    private companion object {
        const val TAG = "LastNotificationRepo"
        const val LAST_NOTIFICATION_KEY = "last_update_notification_on"
    }
}
