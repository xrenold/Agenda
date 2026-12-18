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
    val routines: Routines by lazy { Routines(this) }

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
        val tr = tree()
        // An epic's undated tasks and sections live on the epic's page, not in the general lists.
        val all = db.openTasks().filter { it.dueDay != null || tr.epicOf(it) == null }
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
                relDays = if (old != null && old.dueDay != task.dueDay) null else task.relDays,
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
    fun complete(id: Long): LocalDate? = completeTask(id).next

    /** What ticking a task did: for a repeating one, its next date and the done record left behind. */
    data class Completion(val next: LocalDate? = null, val doneCopyId: Long? = null)

    /**
     * Marks a task done. A repeating task is ticked off for this time too: a done record of this
     * occurrence stays where it was (so it shows as done today), and the task moves to its next date.
     */
    fun completeTask(id: Long): Completion {
        val t = db.task(id) ?: return Completion()
        if (t.done) return Completion()
        val now = System.currentTimeMillis()
        if (t.repeat != Repeat.NONE && t.dueDate != null) {
            val today = LocalDate.now()
            var next = t.nextDue(t.dueDate!!)
            while (!next.isAfter(today)) next = t.nextDue(next)
            val copyId = db.tx {
                val c = db.save(
                    t.copy(
                        id = 0, repeat = Repeat.NONE, repeatEvery = 1, repeatDays = 0, done = true, doneAt = now,
                        // Shown on the day it was done, or on its own day if that's earlier.
                        dueDay = minOf(t.dueDay!!, today.toEpochDay()), updatedAt = now, followupId = null,
                    )
                )
                db.save(t.copy(dueDay = next.toEpochDay(), updatedAt = now, nudges = 0, lastNudgeAt = null, snoozedUntil = null))
                c
            }
            changed()
            return Completion(next, copyId)
        }
        db.tx {
            db.save(t.copy(done = true, doneAt = now, updatedAt = now))
            // Ticking off a parent ticks off whatever was still open below it.
            tree().descendants(t.id).filter { !it.done }.forEach { db.save(it.copy(done = true, doneAt = now, updatedAt = now)) }
        }
        changed()
        return Completion()
    }

    /** The parent of [id] if every one of its subtasks is now done, so it can be offered for closing. */
    fun parentReadyToClose(id: Long): Task? {
        val tr = tree()
        val t = tr.byId[id] ?: return null
        val parent = t.parentId?.let { tr.byId[it] } ?: return null
        if (parent.done || parent.isEpic) return null
        return parent.takeIf { tr.children(it.id).all { c -> c.done } }
    }

    // ---- Expectations ----

    /** Adds an expectation: [r] from quick add, from [who] (name and phone numbers, if known). */
    fun addExpectation(r: QuickParse.Result, whoName: String, phones: String, parentId: Long? = null): Long {
        if (r.title.isBlank()) return 0
        val id = db.save(
            Task(
                title = r.title, isExpect = true, parentId = parentId,
                // No date said: expected today.
                dueDay = (r.date ?: LocalDate.now()).toEpochDay(),
                dueMinute = r.time?.let { it.hour * 60 + it.minute },
                important = r.important,
                contactName = whoName, contactPhones = phones,
            )
        )
        changed()
        return id
    }

    /** The follow-up for an expectation: "Call Ravi" if we know their number, else "Follow up: …". */
    fun followUpTitle(e: Task): String =
        if (e.contactName.isNotBlank() && e.phoneKeys.isNotEmpty()) "Call ${e.contactName}"
        else "Follow up: ${e.title}"

    /** Makes the follow-up task (due today) for an expectation that didn't happen. */
    fun createFollowUp(expectId: Long): Task? {
        val e = db.task(expectId) ?: return null
        e.followupId?.let { fid -> db.task(fid)?.takeIf { !it.done }?.let { return it } }
        val t = Task(
            title = followUpTitle(e), parentId = e.parentId, dueDay = LocalDate.now().toEpochDay(),
            notes = "Expected: ${e.title}", important = e.important,
        )
        val id = db.tx {
            val tid = db.save(t)
            db.save(e.copy(followupId = tid))
            tid
        }
        changed()
        return t.copy(id = id)
    }

    // ---- Trees and epics ----

    fun tree(): Tree = Tree(db.allTasks(), db.expenses())

    fun saveExpense(e: Expense): Long = db.save(e).also { changed() }

    fun deleteExpense(id: Long) {
        db.deleteExpense(id)
        changed()
    }

    /** Adds a subtask under [parentId]; the title can carry a date ("tasting session 20 dec"). */
    fun addSubtask(parentId: Long, line: String): Long {
        val r = QuickParse.parse(line)
        if (r.title.isBlank()) return 0
        val id = db.save(
            Task(
                title = r.title, parentId = parentId,
                dueDay = r.date?.toEpochDay(), dueMinute = r.time?.let { it.hour * 60 + it.minute },
                repeat = r.repeat, important = r.important,
            )
        )
        changed()
        return id
    }

    /** Makes an epic, with its template's sections and tasks dated back from [date]. */
    fun createEpic(
        name: String, date: LocalDate?, place: String,
        budget: Boolean, total: Long?, template: Templates.Template,
    ): Long {
        val id = db.tx {
            val epicId = db.save(
                Task(title = name, isEpic = true, dueDay = date?.toEpochDay(), place = place, budgetOn = budget, planned = total)
            )
            fun addItem(parent: Long, item: Templates.Item) {
                // With no epic date yet, they keep their offset and get dated when it's set.
                val due = item.daysBefore?.let { date?.minusDays(it.toLong()) }
                val tid = db.save(Task(title = item.title, parentId = parent, dueDay = due?.toEpochDay(), relDays = item.daysBefore))
                item.children.forEach { addItem(tid, it) }
            }
            template.sections.forEach { sec ->
                val sid = db.save(Task(title = sec.title, parentId = epicId, isSection = true))
                sec.items.forEach { addItem(sid, it) }
            }
            epicId
        }
        changed()
        return id
    }

    /** Saves an epic; when its date moves, every task dated relative to it moves too. */
    fun updateEpic(epic: Task) {
        val old = db.task(epic.id)
        db.tx {
            db.save(epic.copy(updatedAt = System.currentTimeMillis()))
            val newDay = epic.dueDate
            if (old != null && newDay != null && old.dueDay != epic.dueDay) {
                tree().descendants(epic.id).filter { it.relDays != null && !it.done }.forEach { t ->
                    db.save(
                        t.copy(
                            dueDay = newDay.minusDays(t.relDays!!.toLong()).toEpochDay(),
                            nudges = 0, lastNudgeAt = null, snoozedUntil = null,
                        )
                    )
                }
            }
        }
        changed()
    }

    /** Deletes a task or epic with everything below it, and the epic's events. */
    /** Everything [deleteTree] would remove, so Undo can put it back. */
    data class Deleted(val tasks: List<Task>, val events: List<OwnEvent>, val expenses: List<Expense>)

    fun deleteWithUndo(id: Long): Deleted {
        val tr = tree()
        val t = tr.byId[id] ?: return Deleted(emptyList(), emptyList(), emptyList())
        val tasks = listOf(t) + tr.descendants(id)
        val events = if (t.isEpic) db.epicEvents(id) else emptyList()
        val ids = tasks.map { it.id }.toSet()
        val exps = tr.expenses.filter { it.parentId in ids || (t.isEpic && it.epicId == id) }
        deleteTree(id)
        return Deleted(tasks, events, exps)
    }

    fun undelete(d: Deleted) {
        db.tx {
            d.tasks.forEach { db.save(it, reinsert = true) }
            d.events.forEach { db.save(it.copy(id = 0)) }
            d.expenses.forEach { db.deleteExpense(it.id); db.save(it.copy(id = 0)) }
        }
        changed()
    }

    fun deleteTree(id: Long) {
        db.tx {
            val tr = tree()
            tr.descendants(id).forEach { db.deleteTask(it.id); db.unfileExpenses(it.id) }
            if (tr.byId[id]?.isEpic == true) {
                db.epicEvents(id).forEach { db.deleteEvent(it.id) }
                db.deleteEpicExpenses(id)
            } else {
                db.unfileExpenses(id)
            }
            db.deleteTask(id)
        }
        changed()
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

    fun deleteTask(id: Long) = deleteTree(id)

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
    fun quickAdd(r: QuickParse.Result, asEvent: Boolean, notes: String = "", parentId: Long? = null) {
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
                    repeatEvery = r.every,
                    repeatDays = r.days,
                    important = r.important,
                    parentId = parentId,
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
