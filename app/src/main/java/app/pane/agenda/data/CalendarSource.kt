package app.pane.agenda.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** Reads events from the calendars on the phone (Google, Samsung, Outlook…). Read-only. */
class CalendarSource(private val context: Context, private val prefs: Prefs) {

    data class PhoneCalendar(
        val id: Long,
        val name: String,
        val account: String,
        val color: Int,
        val holidays: Boolean,
    )

    fun hasPermission(): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun calendars(): List<PhoneCalendar> {
        if (!hasPermission()) return emptyList()
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.OWNER_ACCOUNT,
            CalendarContract.Calendars.CALENDAR_COLOR,
        )
        return runCatching {
            context.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, projection, null, null, null)?.use { c ->
                buildList {
                    while (c.moveToNext()) {
                        val name = c.getString(1) ?: "Calendar"
                        val account = c.getString(2) ?: ""
                        val owner = c.getString(3) ?: ""
                        add(PhoneCalendar(c.getLong(0), name, account, c.getInt(4), looksLikeHolidays(name, owner)))
                    }
                }
            } ?: emptyList()
        }.getOrDefault(emptyList())
    }

    /** Whether events from calendar [cal] are shown. */
    fun isOn(cal: PhoneCalendar): Boolean = prefs.calendarChoice(cal.id) ?: !cal.holidays

    /** Phone calendar events overlapping [from, to), minus switched-off calendars and muted words. */
    fun events(from: Long, to: Long): List<AgendaItem.EventItem> {
        if (!hasPermission()) return emptyList()
        val on = calendars().filter { isOn(it) }.associateBy { it.id }
        if (on.isEmpty()) return emptyList()
        val muted = prefs.mutedWords.map { it.lowercase() }
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, from)
            ContentUris.appendId(it, to)
        }.build()
        val projection = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.CALENDAR_ID,
            CalendarContract.Instances.DISPLAY_COLOR,
            CalendarContract.Instances.SELF_ATTENDEE_STATUS,
            CalendarContract.Instances.STATUS,
        )
        val zone = ZoneId.systemDefault()
        return runCatching {
            context.contentResolver.query(uri, projection, null, null, CalendarContract.Instances.BEGIN)?.use { c ->
                buildList {
                    while (c.moveToNext()) {
                        val calId = c.getLong(6)
                        val cal = on[calId] ?: continue
                        if (c.getInt(8) == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED) continue
                        if (c.getInt(9) == CalendarContract.Events.STATUS_CANCELED) continue
                        val title = c.getString(1)?.takeIf { it.isNotBlank() } ?: "(no title)"
                        if (muted.any { title.lowercase().contains(it) }) continue
                        val allDay = c.getInt(4) == 1
                        var begin = c.getLong(2)
                        var end = c.getLong(3)
                        if (allDay) {
                            // All-day events are stored at UTC midnight: move them to local midnight.
                            begin = utcDayToLocal(begin, zone)
                            end = utcDayToLocal(end, zone)
                        }
                        val eventId = c.getLong(0)
                        add(
                            AgendaItem.EventItem(
                                key = "cal:$eventId@$begin",
                                title = title,
                                start = begin,
                                end = end,
                                allDay = allDay,
                                location = c.getString(5) ?: "",
                                color = c.getInt(7),
                                calendarName = cal.name,
                                ownId = null,
                                calendarEventId = eventId,
                                day = Instant.ofEpochMilli(begin).atZone(zone).toLocalDate(),
                            )
                        )
                    }
                }
            } ?: emptyList()
        }.getOrDefault(emptyList())
    }

    private fun utcDayToLocal(utcMillis: Long, zone: ZoneId): Long {
        val day: LocalDate = Instant.ofEpochMilli(utcMillis).atOffset(ZoneOffset.UTC).toLocalDate()
        return day.atStartOfDay(zone).toInstant().toEpochMilli()
    }

    companion object {
        private val HOLIDAY_WORDS = listOf("holiday", "festival", "observance", "feiertag", "festivo", "vacances", "अवकाश")

        /** Google's "Holidays in India" and friends, Samsung's holiday calendars, etc. */
        fun looksLikeHolidays(name: String, owner: String): Boolean {
            if (owner.contains("#holiday@group.v.calendar.google.com")) return true
            val n = name.lowercase()
            return HOLIDAY_WORDS.any { n.contains(it) }
        }
    }
}
