package app.pane.agenda.remind

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.pane.agenda.data.Agenda
import app.pane.agenda.data.AgendaItem
import app.pane.agenda.widget.Widgets
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Fires the alarms [Scheduler] planned, then plans the next ones. */
class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val key = intent.data?.path?.removePrefix("/") ?: return
        val pending = goAsync()
        Thread {
            try {
                runCatching { handle(context.applicationContext, key) }
                runCatching { Scheduler.planNow(context.applicationContext) }
            } finally {
                pending.finish()
            }
        }.start()
    }

    private fun handle(context: Context, key: String) {
        val agenda = Agenda.get(context)
        val parts = key.split('/')
        when (parts[0]) {
            "task" -> {
                val t = agenda.db.task(parts[1].toLong()) ?: return
                // Only if it's still open and still due then.
                if (!t.done && t.dueAt()?.toString() == parts.getOrNull(2)) Notifier.taskDue(context, t)
            }
            "own" -> {
                val e = agenda.db.event(parts[1].toLong()) ?: return
                if (e.start.toString() != parts.getOrNull(2)) return
                val item = AgendaItem.EventItem(
                    key = "own:${e.id}@${e.start}", title = e.title, start = e.start, end = e.end, allDay = e.allDay,
                    location = e.location, color = 0, calendarName = "Agenda", ownId = e.id, calendarEventId = null,
                    day = LocalDate.now(),
                )
                Notifier.eventSoon(context, item, e.remindMinutes)
            }
            "cal" -> {
                val eventId = parts[1].toLong()
                val start = parts[2].toLong()
                val e = agenda.calendars.events(start - 60_000L, start + 60_000L)
                    .firstOrNull { it.calendarEventId == eventId && it.start == start } ?: return
                val mark = "$eventId@$start"
                // Remember it was shown; keep only the last couple of days' worth.
                agenda.prefs.shownEventReminders = (agenda.prefs.shownEventReminders + mark)
                    .filter { it.substringAfter('@').toLongOrNull()?.let { s -> s > System.currentTimeMillis() - 2 * 86_400_000L } ?: false }
                    .toSet()
                Notifier.eventSoon(context, e, ((start - System.currentTimeMillis() + 30_000L) / 60_000L).toInt())
            }
            "brief" -> if (parts.getOrNull(1) == "morning") Briefs.morning(context) else Briefs.evening(context)
            "checkin" -> Briefs.checkIns(context)
            "tick" -> Widgets.refreshNow(context)
        }
    }
}

/** The morning brief, the evening review and check-ins. */
object Briefs {
    private val TIME = DateTimeFormatter.ofPattern("HH:mm")

    private fun line(i: AgendaItem, zone: ZoneId): String = when (i) {
        is AgendaItem.EventItem ->
            if (i.allDay) "All day  ${i.title}" else "${Instant.ofEpochMilli(i.start).atZone(zone).format(TIME)}  ${i.title}"
        is AgendaItem.TaskItem ->
            "☐ " + i.task.title + (i.task.dueTime?.let { "  · ${it.format(TIME)}" } ?: "")
    }

    fun morning(context: Context) {
        val agenda = Agenda.get(context)
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now()
        val items = agenda.agenda(today, today)
        val events = items.filterIsInstance<AgendaItem.EventItem>()
        val tasks = items.filterIsInstance<AgendaItem.TaskItem>()
        val overdue = tasks.count { it.task.dueDate?.isBefore(today) == true }
        if (items.isEmpty()) return
        val title = buildList {
            if (events.isNotEmpty()) add(if (events.size == 1) "1 event" else "${events.size} events")
            val dueToday = tasks.size - overdue
            if (dueToday > 0) add(if (dueToday == 1) "1 task" else "$dueToday tasks")
            if (overdue > 0) add("$overdue overdue")
        }.joinToString(", ").let { "Today: $it" }
        // Overdue first, so they're seen.
        val lines = tasks.filter { it.task.dueDate?.isBefore(today) == true }.map { "⚠ " + it.task.title + " (overdue)" } +
            items.filterNot { it is AgendaItem.TaskItem && it.task.dueDate?.isBefore(today) == true }.map { line(it, zone) }
        Notifier.morning(context, title, lines)
    }

    fun evening(context: Context) {
        val agenda = Agenda.get(context)
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now()
        val left = agenda.db.openTasks().filter { (it.dueDay ?: Long.MAX_VALUE) <= today.toEpochDay() }
        val tomorrow = agenda.agenda(today.plusDays(1), today.plusDays(1), includeOverdue = false)
        val firstEvent = tomorrow.filterIsInstance<AgendaItem.EventItem>().firstOrNull { !it.allDay }

        if (left.isNotEmpty()) {
            val lines = left.map { "☐ " + it.title } +
                listOfNotNull(firstEvent?.let { "Tomorrow starts with ${line(it, zone)}" })
            val title = if (left.size == 1) "1 thing left for today" else "${left.size} things left for today"
            Notifier.evening(context, title, lines, canMove = true)
        } else if (tomorrow.isNotEmpty()) {
            val lines = tomorrow.map { line(it, zone) }
            Notifier.evening(context, "All done today. Tomorrow: ${tomorrow.size} on the list", lines, canMove = false)
        }

        // One forgotten task a day, at most.
        if (agenda.prefs.nudges && agenda.prefs.lastStaleNudgeDay != today.toEpochDay()) {
            val now = System.currentTimeMillis()
            agenda.db.openTasks().filter { it.parentId == null && CheckIns.isStale(it, now) }.minByOrNull { it.updatedAt }?.let { t ->
                Notifier.forgotten(context, t, (now - t.createdAt) / 86_400_000L)
                agenda.db.save(t.copy(lastNudgeAt = now))
                agenda.prefs.lastStaleNudgeDay = today.toEpochDay()
            }
        }
    }

    /** Sends the check-ins that are due now. */
    fun checkIns(context: Context) {
        val agenda = Agenda.get(context)
        val prefs = agenda.prefs
        val now = System.currentTimeMillis()
        val dueAll = agenda.db.openTasks().filter { t -> CheckIns.nextAt(t, prefs)?.let { it <= now + 60_000L } ?: false }
        dueAll.filter { it.isExpect }.forEach { t ->
            Notifier.expectCheck(context, t)
            agenda.db.save(t.copy(nudges = t.nudges + 1, lastNudgeAt = now))
        }
        val due = dueAll.filter { !it.isExpect }
        if (due.isEmpty()) return
        if (due.size <= 3) {
            due.forEach { t -> Notifier.checkIn(context, t, CheckIns.message(t, now)) }
        } else {
            Notifier.checkInSummary(context, due)
        }
        due.forEach { t -> agenda.db.save(t.copy(nudges = t.nudges + 1, lastNudgeAt = now)) }
        Widgets.refreshNow(context)
    }
}
