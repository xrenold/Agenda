package app.pane.agenda.remind

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import app.pane.agenda.data.Agenda
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.Executors

/**
 * Plans the exact alarms for the next two days: task due times, event reminders, the morning
 * brief, the evening review, the next check-in and a midnight tick (widgets roll over to the
 * new day). Re-run after every change, at boot and from each alarm.
 */
object Scheduler {

    private val worker = Executors.newSingleThreadExecutor()
    private const val WINDOW = 48 * 3_600_000L

    /** Plans in the background. */
    fun plan(context: Context) {
        val app = context.applicationContext
        worker.execute { runCatching { planNow(app) } }
    }

    data class Alarm(val key: String, val at: Long)

    fun planNow(context: Context) {
        val agenda = Agenda.get(context)
        val prefs = agenda.prefs
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val alarms = ArrayList<Alarm>()

        val open = agenda.db.openTasks()
        // Tasks due at a time.
        open.forEach { t ->
            if (t.dueMinute == null || t.isExpect) return@forEach
            val at = t.dueAt(zone) ?: return@forEach
            if (at > now && at < now + WINDOW) alarms += Alarm("task/${t.id}/$at", at)
        }

        // Event reminders.
        val today = LocalDate.now()
        val from = today.atStartOfDay(zone).toInstant().toEpochMilli()
        agenda.db.events(now, now + WINDOW).forEach { e ->
            if (e.remindMinutes < 0 || e.allDay) return@forEach
            val at = e.start - e.remindMinutes * 60_000L
            if (at > now) alarms += Alarm("own/${e.id}/${e.start}", at)
        }
        if (prefs.calendarReminders) {
            val shown = prefs.shownEventReminders
            agenda.calendars.events(from, now + WINDOW).forEach { e ->
                if (e.allDay || e.calendarEventId == null) return@forEach
                val key = "${e.calendarEventId}@${e.start}"
                val at = e.start - prefs.calendarLeadMinutes * 60_000L
                if (at > now && key !in shown) alarms += Alarm("cal/${e.calendarEventId}/${e.start}", at)
            }
        }

        // Briefs and the midnight tick.
        if (prefs.morningBrief) alarms += Alarm("brief/morning", nextAt(prefs.morningMinute, now, zone))
        if (prefs.eveningReview) alarms += Alarm("brief/evening", nextAt(prefs.eveningMinute, now, zone))
        alarms += Alarm("tick/midnight", nextAt(1, now, zone))
        // Widgets with times on them (next up, the day timeline) redraw every half hour.
        alarms += Alarm("tick/half", (now / 1_800_000L + 1) * 1_800_000L + 15_000L)

        // Routines: the window opening, a nudge halfway, a last call, and steps with their own time.
        runCatching {
            val nowT = LocalTime.now(zone)
            agenda.routines.all().filter { it.remind }.forEach { r ->
                listOf(today, today.plusDays(1)).forEach { day ->
                    if (!r.runsOn(day) || r.pausedOn(day)) return@forEach
                    fun at(min: Int) = LocalDateTime.of(day, LocalTime.of((min / 60).coerceAtMost(23), min % 60)).atZone(zone).toInstant().toEpochMilli()
                    val d = day.toEpochDay()
                    val s = r.startMin
                    val e = r.endMin
                    if (s != null) {
                        alarms += Alarm("routine/start/${r.id}/$d", at(s))
                        if (e != null && e - s >= 30) alarms += Alarm("routine/nudge/${r.id}/$d", at(s + (e - s) / 2))
                        if (e != null && e - s >= 60) alarms += Alarm("routine/last/${r.id}/$d", at(e - 30))
                    } else {
                        // Any time: one reminder in the evening if it's not done.
                        alarms += Alarm("routine/last/${r.id}/$d", at(18 * 60))
                    }
                    agenda.routines.steps(r.id).filter { it.atMin != null }.forEach { st ->
                        alarms += Alarm("routine/step/${r.id}/$d/${st.id}", at(st.atMin!!))
                    }
                }
            }
            prefs.routineSnoozes.forEach { (k, at) -> if (at > now) alarms += Alarm("routine/snooze/$k", at) }
        }
        alarms.removeAll { it.key.startsWith("routine/") && it.at <= now }

        // The next check-in, whichever task it's for.
        open.mapNotNull { CheckIns.nextAt(it, prefs, zone) }.minOrNull()?.let { at ->
            alarms += Alarm("checkin", maxOf(at, now + 30_000L))
        }

        val am = context.getSystemService(AlarmManager::class.java)
        val exact = am.canScheduleExactAlarms()
        val keys = alarms.map { it.key }.toSet()
        // Drop alarms that are no longer wanted.
        (prefs.alarmKeys - keys).forEach { key ->
            pendingFor(context, key, PendingIntent.FLAG_NO_CREATE)?.let { am.cancel(it); it.cancel() }
        }
        alarms.forEach { a ->
            val pi = pendingFor(context, a.key, PendingIntent.FLAG_UPDATE_CURRENT) ?: return@forEach
            if (exact) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, a.at, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, a.at, pi)
            }
        }
        prefs.alarmKeys = keys
    }

    private fun pendingFor(context: Context, key: String, flag: Int): PendingIntent? {
        val i = Intent(context, AlarmReceiver::class.java).setData(Uri.parse("agenda://alarm/$key"))
        return PendingIntent.getBroadcast(context, 0, i, PendingIntent.FLAG_IMMUTABLE or flag)
    }

    /** The next moment it's [minuteOfDay] o'clock. */
    private fun nextAt(minuteOfDay: Int, now: Long, zone: ZoneId): Long {
        val time = LocalTime.of(minuteOfDay / 60, minuteOfDay % 60)
        var at = LocalDateTime.of(LocalDate.now(zone), time).atZone(zone).toInstant().toEpochMilli()
        if (at <= now) at = LocalDateTime.of(LocalDate.now(zone).plusDays(1), time).atZone(zone).toInstant().toEpochMilli()
        return at
    }
}
