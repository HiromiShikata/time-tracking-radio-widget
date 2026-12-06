package com.hiromishikata.timetrackingradio.adapter.store

import com.hiromishikata.timetrackingradio.domain.LastUpdateNotificationRepository
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.util.logging.Logger

class KeyValueLastUpdateNotificationRepository(private val store: KeyValueStore) : LastUpdateNotificationRepository {
    override fun read(): LocalDate? {
        val text = store.read(LAST_NOTIFICATION_KEY) ?: return null
        return try {
            LocalDate.parse(text)
        } catch (unparseable: DateTimeParseException) {
            logger.warning("stored value for $LAST_NOTIFICATION_KEY is malformed; no notification is assumed")
            null
        }
    }

    override fun write(day: LocalDate) {
        store.write(LAST_NOTIFICATION_KEY, day.toString())
    }

    private companion object {
        val logger: Logger = Logger.getLogger("LastNotificationRepo")
        const val LAST_NOTIFICATION_KEY = "last_update_notification_on"
    }
}
