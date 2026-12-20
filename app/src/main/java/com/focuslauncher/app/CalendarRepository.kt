package com.focuslauncher.app

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Reads the next few upcoming events straight from the device's calendar provider — this already
 * holds whatever's synced from a Google account added on-device, so no separate Google
 * sign-in/OAuth flow is needed here, just the standard runtime calendar permission.
 */
object CalendarRepository {

    data class UpcomingEvent(val title: String, val startMillis: Long, val endMillis: Long, val allDay: Boolean)

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED

    /** The next [limit] upcoming event instances (within 30 days), soonest first. */
    fun getUpcomingEvents(context: Context, limit: Int = 3): List<UpcomingEvent> {
        if (!hasPermission(context)) return emptyList()

        val now = System.currentTimeMillis()
        val windowEnd = now + TimeUnit.DAYS.toMillis(30)
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().apply {
            ContentUris.appendId(this, now)
            ContentUris.appendId(this, windowEnd)
        }.build()

        val projection = arrayOf(
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
        )

        return try {
            context.contentResolver.query(uri, projection, null, null, "${CalendarContract.Instances.BEGIN} ASC")
                ?.use { cursor ->
                    val events = mutableListOf<UpcomingEvent>()
                    while (events.size < limit && cursor.moveToNext()) {
                        val title = cursor.getString(0)?.takeIf { it.isNotBlank() } ?: continue
                        events += UpcomingEvent(
                            title = title,
                            startMillis = cursor.getLong(1),
                            endMillis = cursor.getLong(2),
                            allDay = cursor.getInt(3) != 0,
                        )
                    }
                    events
                } ?: emptyList()
        } catch (e: SecurityException) {
            emptyList()
        }
    }

    /** "3:00 PM – 4:00 PM", or "All day" for an all-day event. */
    fun formatTimeRange(event: UpcomingEvent): String {
        if (event.allDay) return "All day"
        val timeFormat = SimpleDateFormat("h:mm a", Locale.getDefault())
        return "${timeFormat.format(event.startMillis)} – ${timeFormat.format(event.endMillis)}"
    }

    /**
     * Time range prefixed with the day when the event isn't today:
     * "3:00 PM – 4:00 PM", "Tomorrow · 9:00 AM – 10:00 AM", "Tue 22 · All day".
     */
    fun formatEventWhen(event: UpcomingEvent): String {
        val range = formatTimeRange(event)
        // All-day instances are stored at UTC midnight, so read their day in UTC.
        val zone = if (event.allDay) ZoneOffset.UTC else ZoneId.systemDefault()
        val eventDate = Instant.ofEpochMilli(event.startMillis).atZone(zone).toLocalDate()
        val dayDiff = ChronoUnit.DAYS.between(LocalDate.now(), eventDate)
        val tz = TimeZone.getTimeZone(zone)
        return when {
            dayDiff <= 0 -> range
            dayDiff == 1L -> "Tomorrow · $range"
            else -> {
                val fmt = SimpleDateFormat("EEE d", Locale.getDefault()).apply { timeZone = tz }
                "${fmt.format(event.startMillis)} · $range"
            }
        }
    }

}
