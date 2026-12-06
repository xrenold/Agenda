package app.pane.agenda.data

import android.content.Context
import app.pane.agenda.remind.Scheduler
import app.pane.agenda.widget.Widgets
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** Everything Agenda knows: tasks, its own events and the phone's calendars. */
class Agenda private constructor(context: Context) {
    private val app = context.applicationContext
    val db = AgendaDb(app)
    val prefs = Prefs(app)
    val calendars = CalendarSource(app, prefs)

    private val _version = MutableStateFlow(0)

    /** Bumps whenever anything changes, so screens can reload. */
    val version: StateFlow<Int> = _version

    /** Call after any change: screens reload, widgets redraw, reminders are re-planned. */
    fun changed() {
        _version.value = _version.value + 1
        Widgets.refresh(app)
        Scheduler.plan(app)
    }

    // ---- Reading ----

    private val zone: ZoneId get() = ZoneId.systemDefault()

    private fun startOf(day: LocalDate) = day.atStartOfDay(zone).toInstant().toEpochMilli()

    /**
     * Agenda for days [from]..[to] (inclusive), sorted by day then time. Overdue tasks are shown
     * on [from] when it's today.
     */
    fun agenda(from: LocalDate, to: LocalDate, includeOverdue: Boolean = true): List<AgendaItem> {
        val today = LocalDate.now()
        val out = ArrayList<AgendaItem>()
        val fromMs = startOf(from)
        val toMs = startOf(to.plusDays(1))

        db.openTasks().forEach { t ->
            val d = t.dueDate ?: return@forEach
            val showOn = when {
                d.isBefore(from) && includeOverdue && !from.isAfter(today) -> today
                d.isBefore(from) || d.isAfter(to) -> null
                else -> d
            } ?: return@forEach
            val minute = if (d.isBefore(showOn)) -1 else (t.dueMinute ?: (24 * 60 - 1))
            val sort = if (minute < 0) startOf(showOn) - 1 else startOf(showOn) + minute * 60_000L
            out += AgendaItem.TaskItem(t, showOn, sort)
        }

        db.events(fromMs, toMs).forEach { e ->
            // An event spanning several days shows on each.
            var day = Instant.ofEpochMilli(maxOf(e.start, fromMs)).atZone(zone).toLocalDate()
            val last = Instant.ofEpochMilli(minOf(e.end - 1, toMs - 1)).atZone(zone).toLocalDate()
            while (!day.isAfter(last)) {
                out += AgendaItem.EventItem(
                    key = "own:${e.id}@$day", title = e.title, start = e.start, end = e.end, allDay = e.allDay,
                    location = e.location, color = 0, calendarName = "Agenda", ownId = e.id, calendarEventId = null,
                    day = day,
                )
                day = day.plusDays(1)
            }
        }

        calendars.events(fromMs, toMs).forEach { e ->
            var day = if (e.start < fromMs) from else e.day
            val last = Instant.ofEpochMilli(minOf(e.end - 1, toMs - 1)).atZone(zone).toLocalDate()
            do {
                out += e.copy(day = day)
                day = day.plusDays(1)
            } while (!day.isAfter(last))
        }

        return out.sortedWith(compareBy<AgendaItem>({ it.day }, { it.sortTime }, { title(it) }))
    }

    private fun title(i: AgendaItem) = when (i) {
        is AgendaItem.TaskItem -> i.task.title
        is AgendaItem.EventItem -> i.title
    }

    /** Open tasks in the order to work on them: overdue, today, upcoming, then someday. */
    fun openTasksSorted(): List<Task> {
        val all = db.openTasks()
        val dated = all.filter { it.dueDay != null }.sortedWith(
            compareBy<Task>({ it.dueDay }, { it.dueMinute ?: (24 * 60) }, { !it.important }, { it.createdAt })
        )
        // Someday: important ones first, newest first.
        val someday = all.filter { it.dueDay == null }.sortedWith(compareBy<Task>({ !it.important }, { -it.createdAt }))
        return dated + someday
    }

    // ---- Changing tasks ----

    fun addTask(task: Task): Long = db.save(task).also { changed() }

    fun updateTask(task: Task) {
        val old = db.task(task.id)
        // A new due date or time starts check-ins afresh.
        val rescheduled = old != null && (old.dueDay != task.dueDay || old.dueMinute != task.dueMinute)
        db.save(
            task.copy(
                updatedAt = System.currentTimeMillis(),
                nudges = if (rescheduled) 0 else task.nudges,
                lastNudgeAt = if (rescheduled) null else task.lastNudgeAt,
                snoozedUntil = if (rescheduled) null else task.snoozedUntil,
            )
        )
        changed()
    }

    /**
     * Ticks a task off. A repeating task moves on to its next date instead.
     * Returns the next date for repeating tasks.
     */
    fun complete(id: Long): LocalDate? {
        val t = db.task(id) ?: return null
        if (t.done) return null
        val now = System.currentTimeMillis()
        if (t.repeat != Repeat.NONE && t.dueDate != null) {
            val today = LocalDate.now()
            var next = t.repeat.next(t.dueDate!!)
            while (!next.isAfter(today)) next = t.repeat.next(next)
            db.save(t.copy(dueDay = next.toEpochDay(), updatedAt = now, nudges = 0, lastNudgeAt = null, snoozedUntil = null))
            changed()
            return next
        }
        db.save(t.copy(done = true, doneAt = now, updatedAt = now))
        changed()
        return null
    }

    fun reopen(id: Long) {
        val t = db.task(id) ?: return
        db.save(t.copy(done = false, doneAt = null, updatedAt = System.currentTimeMillis(), nudges = 0, lastNudgeAt = null))
        changed()
    }

    fun toggle(id: Long) {
        val t = db.task(id) ?: return
        if (t.done) reopen(id) else complete(id)
    }

    fun deleteTask(id: Long) {
        db.deleteTask(id)
        changed()
    }

    /** Moves a task to tomorrow, keeping its time. */
    fun moveToTomorrow(id: Long) {
        val t = db.task(id) ?: return
        updateTask(t.copy(dueDay = LocalDate.now().plusDays(1).toEpochDay()))
    }

    /** Moves a task to today, keeping its time. */
    fun moveToToday(id: Long) {
        val t = db.task(id) ?: return
        updateTask(t.copy(dueDay = LocalDate.now().toEpochDay()))
    }

    /** Puts a task back exactly as it was (for Undo). */
    fun restore(task: Task) {
        db.save(task)
        changed()
    }

    /** Moves every unfinished task due today or earlier to tomorrow. */
    fun moveAllToTomorrow(): Int {
        val today = LocalDate.now().toEpochDay()
        val due = db.openTasks().filter { (it.dueDay ?: Long.MAX_VALUE) <= today }
        val tomorrow = today + 1
        due.forEach { t ->
            db.save(t.copy(dueDay = tomorrow, updatedAt = System.currentTimeMillis(), nudges = 0, lastNudgeAt = null, snoozedUntil = null))
        }
        if (due.isNotEmpty()) changed()
        return due.size
    }

    /** No check-ins on this task for [minutes]. */
    fun snooze(id: Long, minutes: Long) {
        val t = db.task(id) ?: return
        db.save(t.copy(snoozedUntil = System.currentTimeMillis() + minutes * 60_000L))
        changed()
    }

    /** Takes the date off a task: it goes to "someday" and stops nagging. */
    fun someday(id: Long) {
        val t = db.task(id) ?: return
        updateTask(t.copy(dueDay = null, dueMinute = null, repeat = Repeat.NONE))
    }

    // ---- Changing events ----

    fun saveEvent(event: OwnEvent): Long = db.save(event).also { changed() }

    fun deleteEvent(id: Long) {
        db.deleteEvent(id)
        changed()
    }

    // ---- Quick add ----

    /** Adds a line from quick add as a task, or an event when [asEvent]. */
    fun quickAdd(r: QuickParse.Result, asEvent: Boolean, notes: String = "") {
        if (r.title.isBlank()) return
        if (asEvent) {
            val date = r.date ?: LocalDate.now()
            val time = r.time
            val allDay = time == null
            val start = if (time == null) {
                startOf(date)
            } else {
                LocalDateTime.of(date, time).atZone(zone).toInstant().toEpochMilli()
            }
            val end = if (allDay) startOf(date.plusDays(1)) else start + (r.durationMinutes ?: 60) * 60_000L
            saveEvent(OwnEvent(title = r.title, notes = notes, start = start, end = end, allDay = allDay, remindMinutes = if (allDay) -1 else 10))
        } else {
            addTask(
                Task(
                    title = r.title,
                    notes = notes,
                    dueDay = r.date?.toEpochDay(),
                    dueMinute = r.time?.let { it.hour * 60 + it.minute },
                    repeat = r.repeat,
                    important = r.important,
                )
            )
        }
    }

    companion object {
        @Volatile private var instance: Agenda? = null

        fun get(context: Context): Agenda =
            instance ?: synchronized(this) { instance ?: Agenda(context).also { instance = it } }

        fun minuteOf(t: LocalTime) = t.hour * 60 + t.minute
    }
}
