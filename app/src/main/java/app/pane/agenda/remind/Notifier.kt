package app.pane.agenda.remind

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CalendarContract
import app.pane.agenda.MainActivity
import app.pane.agenda.R
import app.pane.agenda.data.AgendaItem
import app.pane.agenda.data.Task
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Builds and posts Agenda's notifications. */
object Notifier {
    const val CH_REMINDERS = "reminders"
    const val CH_CHECKINS = "checkins"
    const val CH_BRIEF = "brief"
    const val CH_ROUTINES = "routines"

    private const val ID_MORNING = 1
    private const val ID_EVENING = 2
    private const val ID_SUMMARY = 3

    fun taskNotificationId(taskId: Long) = 100_000 + taskId.toInt()
    private fun eventNotificationId(key: String) = 200_000 + (key.hashCode() and 0xFFFFF)

    private val TIME = DateTimeFormatter.ofPattern("HH:mm")

    /** A notification as the in-app list shows it. */
    data class Logged(
        val at: Long,
        val kind: String,
        val title: String,
        val text: String,
        val taskId: Long = 0,
        val firm: Boolean = false,
        val canMoveAll: Boolean = false,
    )

    private const val LOG_KEY = "notification_log"

    /** Keeps the last 40 notifications for the in-app list. */
    fun record(context: Context, entry: Logged) {
        val sp = context.getSharedPreferences("agenda", Context.MODE_PRIVATE)
        val arr = runCatching { org.json.JSONArray(sp.getString(LOG_KEY, "[]")) }.getOrDefault(org.json.JSONArray())
        val out = org.json.JSONArray()
        out.put(
            org.json.JSONObject()
                .put("at", entry.at).put("kind", entry.kind).put("title", entry.title).put("text", entry.text)
                .put("task", entry.taskId).put("firm", entry.firm).put("moveAll", entry.canMoveAll)
        )
        for (i in 0 until minOf(arr.length(), 39)) out.put(arr.get(i))
        sp.edit().putString(LOG_KEY, out.toString()).apply()
    }

    /** Newest first. */
    fun history(context: Context): List<Logged> {
        val sp = context.getSharedPreferences("agenda", Context.MODE_PRIVATE)
        val arr = runCatching { org.json.JSONArray(sp.getString(LOG_KEY, "[]")) }.getOrDefault(org.json.JSONArray())
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Logged(
                o.optLong("at"), o.optString("kind"), o.optString("title"), o.optString("text"),
                o.optLong("task"), o.optBoolean("firm"), o.optBoolean("moveAll"),
            )
        }
    }

    fun clearHistory(context: Context) {
        context.getSharedPreferences("agenda", Context.MODE_PRIVATE).edit().remove(LOG_KEY).apply()
        context.getSystemService(NotificationManager::class.java).cancelAll()
    }

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_REMINDERS, "Reminders", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "When a task is due and before events"
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_CHECKINS, "Check-ins", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Nudges about tasks that are overdue or forgotten"
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_ROUTINES, "Routines", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "When a routine's time comes, a nudge, and a last call"
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_BRIEF, "Morning brief and evening review", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Your day at a glance, and what's left at night"
            }
        )
    }

    private fun canPost(context: Context) =
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun post(context: Context, id: Int, n: Notification) {
        if (!canPost(context)) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.notify(id, n)
        // Two or more of a kind fold under one summary: Reminders, Check-ins, Waiting on, Routines.
        val group = n.group ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val count = nm.activeNotifications.count { it.notification.group == group && it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }
        if (count < 2) return
        val label = GROUP_NAMES[group] ?: "Agenda"
        val summary = Notification.Builder(context, n.channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(accent(context))
            .setContentTitle(label)
            .setContentText("$count waiting")
            .setGroup(group)
            .setGroupSummary(true)
            .setAutoCancel(true)
            .setContentIntent(openApp(context))
            .build()
        nm.notify(900_000 + (group.hashCode() and 0xFFFF), summary)
    }

    private val GROUP_NAMES = mapOf(
        "reminders" to "Reminders", "checkins" to "Check-ins", "expect" to "Waiting on",
        "routines" to "Routines", "brief" to "Agenda",
    )

    fun cancel(context: Context, id: Int) {
        context.getSystemService(NotificationManager::class.java).cancel(id)
    }

    private fun accent(context: Context) = context.getColor(android.R.color.system_accent1_600)

    private fun builder(context: Context, channel: String, group: String = channel) =
        Notification.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(accent(context))
            .setAutoCancel(true)
            .setGroup(group)

    // ---- Intents ----

    fun openApp(context: Context, taskId: Long? = null): PendingIntent {
        val i = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (taskId != null) {
            i.putExtra(MainActivity.EXTRA_TASK, taskId)
            i.data = Uri.parse("agenda://task/$taskId")
        }
        return PendingIntent.getActivity(context, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    fun openCalendarEvent(context: Context, eventId: Long, begin: Long, end: Long): PendingIntent {
        val i = Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId))
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(context, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun action(context: Context, label: String, act: String, taskId: Long = 0, minutes: Long = 0): Notification.Action {
        val pi = ActionReceiver.pending(context, act, taskId, minutes)
        return Notification.Action.Builder(null, label, pi).build()
    }

    // ---- Reminders ----

    fun taskDue(context: Context, t: Task) {
        val text = buildString {
            append("Due now")
            if (t.notes.isNotBlank()) append(" · ").append(t.notes.lineSequence().first())
        }
        val n = builder(context, CH_REMINDERS)
            .setContentTitle(t.title)
            .setContentText(text)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setContentIntent(openApp(context, t.id))
            .addAction(action(context, "Done", ActionReceiver.DONE, t.id))
            .addAction(action(context, "In 1 hour", ActionReceiver.SNOOZE, t.id, 60))
            .addAction(action(context, "Tomorrow", ActionReceiver.TOMORROW, t.id))
            .build()
        post(context, taskNotificationId(t.id), n)
        record(context, Logged(System.currentTimeMillis(), "Reminder", t.title, text, t.id))
    }

    fun eventSoon(context: Context, e: AgendaItem.EventItem, minutesBefore: Int) {
        val zone = ZoneId.systemDefault()
        val start = Instant.ofEpochMilli(e.start).atZone(zone).format(TIME)
        val end = Instant.ofEpochMilli(e.end).atZone(zone).format(TIME)
        val lead = when {
            minutesBefore <= 0 -> "Now"
            minutesBefore < 60 -> "In $minutesBefore min"
            minutesBefore % 60 == 0 -> "In ${minutesBefore / 60} h"
            else -> "In ${minutesBefore / 60} h ${minutesBefore % 60} min"
        }
        val text = buildString {
            append(lead).append(" · ").append(start).append("–").append(end)
            if (e.location.isNotBlank()) append(" · ").append(e.location)
        }
        val tap = if (e.calendarEventId != null) openCalendarEvent(context, e.calendarEventId, e.start, e.end) else openApp(context)
        val n = builder(context, CH_REMINDERS)
            .setContentTitle(e.title)
            .setContentText(text)
            .setCategory(Notification.CATEGORY_EVENT)
            .setContentIntent(tap)
            .setWhen(e.start)
            .setShowWhen(true)
            .build()
        post(context, eventNotificationId(e.key), n)
        record(context, Logged(System.currentTimeMillis(), "Event", e.title, text))
    }

    // ---- Check-ins ----

    fun checkIn(context: Context, t: Task, m: CheckIns.Message) {
        val b = builder(context, CH_CHECKINS)
            .setContentTitle(m.title)
            .setContentText(m.text)
            .setStyle(Notification.BigTextStyle().bigText(m.text))
            .setCategory(Notification.CATEGORY_REMINDER)
            .setContentIntent(openApp(context, t.id))
            .setGroup("checkins")
            .addAction(action(context, "Done", ActionReceiver.DONE, t.id))
        if (m.firm) {
            b.addAction(action(context, "Tomorrow", ActionReceiver.TOMORROW, t.id))
            if (m.suggestBreakDown) {
                b.addAction(Notification.Action.Builder(null, "Break it down", openApp(context, t.id)).build())
            } else {
                b.addAction(action(context, "Someday", ActionReceiver.SOMEDAY, t.id))
            }
        } else {
            b.addAction(action(context, "In 1 hour", ActionReceiver.SNOOZE, t.id, 60))
            b.addAction(action(context, "Tomorrow", ActionReceiver.TOMORROW, t.id))
        }
        post(context, taskNotificationId(t.id), b.build())
        record(context, Logged(System.currentTimeMillis(), "Check-in", m.title, m.text, t.id, firm = m.firm))
    }

    /** Several check-ins at once: one summary rather than a pile of notifications. */
    fun checkInSummary(context: Context, tasks: List<Task>) {
        val style = Notification.InboxStyle()
        tasks.take(7).forEach { style.addLine(it.title) }
        if (tasks.size > 7) style.setSummaryText("+${tasks.size - 7} more")
        val n = builder(context, CH_CHECKINS)
            .setContentTitle("${tasks.size} things are overdue")
            .setContentText(tasks.joinToString(", ") { it.title })
            .setStyle(style)
            .setContentIntent(openApp(context))
            .addAction(action(context, "Move all to tomorrow", ActionReceiver.MOVE_ALL))
            .build()
        post(context, ID_SUMMARY, n)
        record(context, Logged(System.currentTimeMillis(), "Check-in", "${tasks.size} things are overdue", tasks.joinToString(", ") { it.title }, canMoveAll = true))
    }

    fun forgotten(context: Context, t: Task, days: Long) {
        val text = "It's been on your list for $days days with no date. Plan it for tomorrow, or is it done?"
        val n = builder(context, CH_CHECKINS)
            .setContentTitle("Forgotten? ${t.title}")
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(openApp(context, t.id))
            .addAction(action(context, "Tomorrow", ActionReceiver.TOMORROW, t.id))
            .addAction(action(context, "Done", ActionReceiver.DONE, t.id))
            .addAction(action(context, "Not now", ActionReceiver.SNOOZE, t.id, 7 * 24 * 60))
            .build()
        post(context, taskNotificationId(t.id), n)
        record(context, Logged(System.currentTimeMillis(), "Check-in", "Forgotten? ${t.title}", text, t.id))
    }

    // ---- Expectations ----

    private fun expectId(taskId: Long) = 300_000 + taskId.toInt()

    private fun expectedWhen(t: Task): String {
        val d = t.dueDate ?: return ""
        val today = java.time.LocalDate.now()
        val day = when (d) {
            today -> "today"
            today.minusDays(1) -> "yesterday"
            else -> d.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM"))
        }
        return "Expected $day" + (t.dueTime?.let { " by ${it.format(TIME)}" } ?: "")
    }

    /** "Did it happen?" when an expectation's time comes. */
    fun expectCheck(context: Context, t: Task) {
        val title = if (t.nudges >= 1) "Still waiting: ${t.title}" else "Did it happen? ${t.title}"
        val text = expectedWhen(t) + ". If not, follow up."
        val n = builder(context, CH_CHECKINS, "expect")
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openApp(context, t.id))
            .addAction(action(context, "Yes", ActionReceiver.RECEIVED, t.id))
            .addAction(action(context, "Not yet", ActionReceiver.NOT_YET, t.id))
            .addAction(action(context, "Later", ActionReceiver.SNOOZE, t.id, 120))
            .build()
        post(context, expectId(t.id), n)
        record(context, Logged(System.currentTimeMillis(), "Expecting", title, text, t.id))
    }

    /** Asks before adding a follow-up task. */
    fun followUpOffer(context: Context, e: Task, followUp: String) {
        val text = "Add \"$followUp\" for today?"
        val n = builder(context, CH_CHECKINS, "expect")
            .setContentTitle("Follow up on: ${e.title}")
            .setContentText(text)
            .setContentIntent(openApp(context, e.id))
            .addAction(action(context, "Add", ActionReceiver.FOLLOWUP_ADD, e.id))
            .addAction(action(context, "No", ActionReceiver.FOLLOWUP_NO, e.id))
            .addAction(action(context, "Always add", ActionReceiver.FOLLOWUP_ALWAYS, e.id))
            .build()
        post(context, expectId(e.id), n)
    }

    /** Tells you a follow-up was added (when you chose not to be asked). */
    fun followUpAdded(context: Context, e: Task, followUp: Task) {
        val n = builder(context, CH_CHECKINS, "expect")
            .setContentTitle("Added: ${followUp.title}")
            .setContentText("For today, because \"${e.title}\" didn't happen yet")
            .setContentIntent(openApp(context, followUp.id))
            .addAction(action(context, "Undo", ActionReceiver.FOLLOWUP_UNDO, e.id))
            .build()
        post(context, expectId(e.id), n)
    }

    private fun callLine(e: Task, call: CallWatch.Call): String {
        val at = java.time.Instant.ofEpochMilli(call.at).atZone(java.time.ZoneId.systemDefault()).format(TIME)
        val who = e.contactName.ifBlank { "They" }
        return when {
            call.missed -> "$who called at $at (missed)"
            call.incoming -> "$who called at $at"
            else -> "You spoke to $who at $at"
        }
    }

    /** Someone you're expecting called: ask whether that settles it. */
    fun callAsk(context: Context, e: Task, call: CallWatch.Call) {
        val text = "Mark \"${e.title}\" as done?"
        val n = builder(context, CH_REMINDERS, "expect")
            .setContentTitle(callLine(e, call))
            .setContentText(text)
            .setContentIntent(openApp(context, e.id))
            .addAction(action(context, "Yes", ActionReceiver.RECEIVED, e.id))
            .addAction(action(context, "No", ActionReceiver.CALL_NO, e.id))
            .addAction(action(context, "Always yes", ActionReceiver.CALL_ALWAYS, e.id))
            .build()
        post(context, expectId(e.id), n)
        record(context, Logged(System.currentTimeMillis(), "Expecting", callLine(e, call), text, e.id))
    }

    /** Closed by itself because you chose that: say so, with Undo. */
    fun callClosed(context: Context, e: Task, call: CallWatch.Call) {
        val text = "Marked \"${e.title}\" done"
        val n = builder(context, CH_CHECKINS, "expect")
            .setContentTitle(callLine(e, call))
            .setContentText(text)
            .setContentIntent(openApp(context, e.id))
            .addAction(action(context, "Undo", ActionReceiver.REOPEN, e.id))
            .build()
        post(context, expectId(e.id), n)
        record(context, Logged(System.currentTimeMillis(), "Expecting", callLine(e, call), text))
    }

    fun cancelExpect(context: Context, taskId: Long) = cancel(context, expectId(taskId))

    // ---- Briefs ----

    fun morning(context: Context, title: String, lines: List<String>) {
        val style = Notification.InboxStyle()
        lines.take(8).forEach { style.addLine(it) }
        if (lines.size > 8) style.setSummaryText("+${lines.size - 8} more")
        val n = builder(context, CH_BRIEF)
            .setContentTitle(title)
            .setContentText(lines.firstOrNull() ?: "")
            .setStyle(style)
            .setContentIntent(openApp(context))
            .build()
        post(context, ID_MORNING, n)
        record(context, Logged(System.currentTimeMillis(), "Morning brief", title, lines.joinToString("\n")))
    }

    fun evening(context: Context, title: String, lines: List<String>, canMove: Boolean) {
        val style = Notification.InboxStyle()
        lines.take(8).forEach { style.addLine(it) }
        val b = builder(context, CH_BRIEF)
            .setContentTitle(title)
            .setContentText(lines.firstOrNull() ?: "")
            .setStyle(style)
            .setContentIntent(openApp(context))
        if (canMove) b.addAction(action(context, "Move all to tomorrow", ActionReceiver.MOVE_ALL))
        post(context, ID_EVENING, b.build())
        record(context, Logged(System.currentTimeMillis(), "Evening review", title, lines.joinToString("\n"), canMoveAll = canMove))
    }

    // ---- Routines ----

    private fun routineId(id: Long) = 400_000 + id.toInt()

    fun openRoutine(context: Context, routineId: Long, run: Boolean): PendingIntent {
        val i = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(if (run) MainActivity.EXTRA_RUN_ROUTINE else MainActivity.EXTRA_ROUTINE, routineId)
            .setData(android.net.Uri.parse("agenda://routine/$routineId/$run"))
        return PendingIntent.getActivity(context, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    /** A routine reminder: Start, Snooze 15 min, Skip today (or Done, for a step with its own time). */
    fun routine(context: Context, d: app.pane.agenda.data.RoutineDay, title: String, text: String, stepId: Long? = null) {
        val r = d.routine
        val b = builder(context, CH_ROUTINES, "routines")
            .setContentTitle(title)
            .setContentText(text)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setContentIntent(openRoutine(context, r.id, run = false))
        if (stepId != null) {
            b.addAction(action(context, "Done", ActionReceiver.ROUTINE_STEP, r.id, stepId))
        } else {
            b.addAction(Notification.Action.Builder(null, if (d.doneSteps == 0) "Start" else "Continue", openRoutine(context, r.id, run = true)).build())
        }
        b.addAction(action(context, "Snooze 15m", ActionReceiver.ROUTINE_SNOOZE, r.id, 15))
        b.addAction(action(context, "Skip today", ActionReceiver.ROUTINE_SKIP, r.id))
        post(context, routineId(r.id), b.build())
        record(context, Logged(System.currentTimeMillis(), "Routine", title, text, 0))
    }

    fun cancelRoutine(context: Context, id: Long) = cancel(context, routineId(id))

    fun routineReview(context: Context, lines: List<String>) {
        val n = builder(context, CH_ROUTINES, "routines")
            .setContentTitle(if (lines.size == 1) lines.first() else "${lines.size} routines not finished today")
            .setContentText(lines.joinToString(" · "))
            .setStyle(Notification.InboxStyle().also { st -> lines.forEach { st.addLine(it) } })
            .setContentIntent(openApp(context))
            .build()
        post(context, 400_999, n)
    }
}
