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

    private const val ID_MORNING = 1
    private const val ID_EVENING = 2
    private const val ID_SUMMARY = 3

    fun taskNotificationId(taskId: Long) = 100_000 + taskId.toInt()
    private fun eventNotificationId(key: String) = 200_000 + (key.hashCode() and 0xFFFFF)

    private val TIME = DateTimeFormatter.ofPattern("HH:mm")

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
            NotificationChannel(CH_BRIEF, "Morning brief and evening review", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Your day at a glance, and what's left at night"
            }
        )
    }

    private fun canPost(context: Context) =
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun post(context: Context, id: Int, n: Notification) {
        if (!canPost(context)) return
        context.getSystemService(NotificationManager::class.java).notify(id, n)
    }

    fun cancel(context: Context, id: Int) {
        context.getSystemService(NotificationManager::class.java).cancel(id)
    }

    private fun accent(context: Context) = context.getColor(android.R.color.system_accent1_600)

    private fun builder(context: Context, channel: String) =
        Notification.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(accent(context))
            .setAutoCancel(true)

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
    }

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
    }
}
