package app.pane.agenda.data

import android.content.Context
import android.content.SharedPreferences

/** Settings. Times are minutes of the day. */
class Prefs(context: Context) {
    val sp: SharedPreferences = context.getSharedPreferences("agenda", Context.MODE_PRIVATE)

    var morningBrief: Boolean
        get() = sp.getBoolean("morning_brief", true)
        set(v) = sp.edit().putBoolean("morning_brief", v).apply()

    var morningMinute: Int
        get() = sp.getInt("morning_minute", 8 * 60)
        set(v) = sp.edit().putInt("morning_minute", v).apply()

    var eveningReview: Boolean
        get() = sp.getBoolean("evening_review", true)
        set(v) = sp.edit().putBoolean("evening_review", v).apply()

    var eveningMinute: Int
        get() = sp.getInt("evening_minute", 21 * 60)
        set(v) = sp.edit().putInt("evening_minute", v).apply()

    /** Check-ins on overdue and forgotten tasks. */
    var nudges: Boolean
        get() = sp.getBoolean("nudges", true)
        set(v) = sp.edit().putBoolean("nudges", v).apply()

    var quietStart: Int
        get() = sp.getInt("quiet_start", 22 * 60 + 30)
        set(v) = sp.edit().putInt("quiet_start", v).apply()

    var quietEnd: Int
        get() = sp.getInt("quiet_end", 7 * 60 + 30)
        set(v) = sp.edit().putInt("quiet_end", v).apply()

    /** Remind before phone calendar events too (Agenda's own events always can). */
    var calendarReminders: Boolean
        get() = sp.getBoolean("calendar_reminders", true)
        set(v) = sp.edit().putBoolean("calendar_reminders", v).apply()

    var calendarLeadMinutes: Int
        get() = sp.getInt("calendar_lead", 10)
        set(v) = sp.edit().putInt("calendar_lead", v).apply()

    /** Words that hide a calendar event when its title contains them, e.g. "chathurthi". */
    var mutedWords: List<String>
        get() = sp.getString("muted_words", "")!!.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        set(v) = sp.edit().putString("muted_words", v.joinToString(",")).apply()

    /**
     * Calendars switched on or off by hand, by id. A calendar nobody chose for is on unless it
     * looks like a holiday calendar (see [CalendarSource.looksLikeHolidays]).
     */
    fun calendarChoice(id: Long): Boolean? =
        if (sp.contains("cal_$id")) sp.getBoolean("cal_$id", true) else null

    fun setCalendarChoice(id: Long, on: Boolean) = sp.edit().putBoolean("cal_$id", on).apply()

    /** Scheduled alarm keys, so they can be cancelled when plans change. */
    var alarmKeys: Set<String>
        get() = sp.getStringSet("alarm_keys", emptySet())!!.toSet()
        set(v) = sp.edit().putStringSet("alarm_keys", v).apply()

    /** Calendar event reminders already shown ("eventId@begin"), so each shows once. */
    var shownEventReminders: Set<String>
        get() = sp.getStringSet("shown_event_reminders", emptySet())!!.toSet()
        set(v) = sp.edit().putStringSet("shown_event_reminders", v).apply()

    /** The day (epoch day) the last "forgotten task" check-in went out. */
    var lastStaleNudgeDay: Long
        get() = sp.getLong("last_stale_day", 0L)
        set(v) = sp.edit().putLong("last_stale_day", v).apply()

    /** Close an expectation by itself when the person calls (otherwise ask). */
    var autoCloseOnCall: Boolean
        get() = sp.getBoolean("auto_close_on_call", false)
        set(v) = sp.edit().putBoolean("auto_close_on_call", v).apply()

    /** Make the follow-up task by itself when an expectation didn't happen (otherwise ask). */
    /** After ticking a task off, ask what was spent: 0 never, 1 only budgeted tasks, 2 every task. */
    var askSpend: Int
        get() = sp.getInt("ask_spend", 2)
        set(v) = sp.edit().putInt("ask_spend", v).apply()

    var autoFollowUp: Boolean
        get() = sp.getBoolean("auto_follow_up", false)
        set(v) = sp.edit().putBoolean("auto_follow_up", v).apply()

    /** Look at calls to notice when someone you're expecting calls. */
    var watchCalls: Boolean
        get() = sp.getBoolean("watch_calls", true)
        set(v) = sp.edit().putBoolean("watch_calls", v).apply()

    /** Calls up to this time have been looked at. */
    var lastCallScan: Long
        get() = sp.getLong("last_call_scan", 0L)
        set(v) = sp.edit().putLong("last_call_scan", v).apply()

    var onboarded: Boolean
        get() = sp.getBoolean("onboarded", false)
        set(v) = sp.edit().putBoolean("onboarded", v).apply()

    /** Snoozed routine reminders: "routineId/day" to when. */
    var routineSnoozes: Map<String, Long>
        get() = sp.getStringSet("routine_snoozes", emptySet())!!.mapNotNull { e ->
            val (k, v) = e.split('=').takeIf { it.size == 2 } ?: return@mapNotNull null
            v.toLongOrNull()?.let { k to it }
        }.toMap()
        set(v) = sp.edit().putStringSet("routine_snoozes", v.map { "${it.key}=${it.value}" }.toSet()).apply()

    /** One-time tips: shown until dismissed. */
    fun tipSeen(key: String): Boolean = sp.getBoolean("tip_$key", false)
    fun markTip(key: String) = sp.edit().putBoolean("tip_$key", true).apply()

    /** How firm reminders are: 0 gentle, 1 normal, 2 firm. */
    var reminderStyle: Int
        get() = sp.getInt("reminder_style", 1)
        set(v) = sp.edit().putInt("reminder_style", v).apply()

    fun inQuietHours(minuteOfDay: Int): Boolean {
        val s = quietStart
        val e = quietEnd
        if (s == e) return false
        return if (s < e) minuteOfDay in s until e else minuteOfDay >= s || minuteOfDay < e
    }
}
