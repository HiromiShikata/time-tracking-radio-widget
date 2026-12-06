package com.hiromishikata.timetrackingradio.adapter.store

import com.hiromishikata.timetrackingradio.domain.LastUpdateNotificationRepository
import java.time.LocalDate
import java.time.format.DateTimeParseException

class KeyValueLastUpdateNotificationRepository(private val store: KeyValueStore) : LastUpdateNotificationRepository {
    override fun read(): LocalDate? {
        val text = store.read(LAST_NOTIFICATION_KEY) ?: return null
        return try {
            LocalDate.parse(text)
        } catch (unparseable: DateTimeParseException) {
            null
        }
    }

    override fun write(day: LocalDate) {
        store.write(LAST_NOTIFICATION_KEY, day.toString())
    }

    private companion object {
        const val LAST_NOTIFICATION_KEY = "last_update_notification_on"
    }
}
