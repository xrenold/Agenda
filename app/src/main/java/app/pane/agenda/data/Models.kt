package app.pane.agenda.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** How a task comes back after it's done. */
enum class Repeat(val label: String) {
    NONE("no repeat"),
    DAILY("every day"),
    WEEKDAYS("every weekday"),
    WEEKLY("every week"),
    MONTHLY("every month"),
    YEARLY("every year");

    /** The next date after [from]. */
    fun next(from: LocalDate): LocalDate = when (this) {
        NONE -> from
        DAILY -> from.plusDays(1)
        WEEKDAYS -> {
            var d = from.plusDays(1)
            while (d.dayOfWeek == DayOfWeek.SATURDAY || d.dayOfWeek == DayOfWeek.SUNDAY) d = d.plusDays(1)
            d
        }
        WEEKLY -> from.plusWeeks(1)
        MONTHLY -> from.plusMonths(1)
        YEARLY -> from.plusYears(1)
    }
}

/**
 * A to-do. [dueDay] is a local date (epoch day), [dueMinute] the minute of that day it's due at,
 * or null for "any time that day". No [dueDay] means "someday".
 */
data class Task(
    val id: Long = 0,
    val title: String,
    val notes: String = "",
    val dueDay: Long? = null,
    val dueMinute: Int? = null,
    val repeat: Repeat = Repeat.NONE,
    val important: Boolean = false,
    val done: Boolean = false,
    val doneAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    /** Check-ins sent since it became overdue (or went stale); reset when it's rescheduled. */
    val nudges: Int = 0,
    val lastNudgeAt: Long? = null,
    /** No check-ins before this time. */
    val snoozedUntil: Long? = null,
    /** The task this is a subtask of (or the epic it belongs to directly). */
    val parentId: Long? = null,
    /** An epic: a big planned event (a wedding) whose date is [dueDay] and whose tasks hang under it. */
    val isEpic: Boolean = false,
    /** Where an epic happens. */
    val place: String = "",
    /** Budget tracking: true / false set here, or null to follow the parent. */
    val budgetOn: Boolean? = null,
    /** Planned amount in rupees; null on a parent means "the sum of its subtasks". */
    val planned: Long? = null,
    /** Spent in rupees (for a task with no subtasks). */
    val spent: Long? = null,
    val paid: Boolean = false,
    /** Due this many days before its epic's date; moves when the epic's date moves. */
    val relDays: Int? = null,
    /** An expectation: something someone else should do ("Ravi to call"), due by [dueDay]. */
    val isExpect: Boolean = false,
    /** Who it's expected from, and their phone numbers (comma separated, digits only). */
    val contactName: String = "",
    val contactPhones: String = "",
    /** The follow-up task made when it didn't happen. */
    val followupId: Long? = null,
    /** A section: a named group of tasks, in an epic or on its own. Not a to-do itself. */
    val isSection: Boolean = false,
) {
    /** Phone numbers as their last 10 digits, for matching calls. */
    val phoneKeys: List<String> get() = contactPhones.split(',').map { it.filter(Char::isDigit).takeLast(10) }.filter { it.length >= 6 }

    val dueDate: LocalDate? get() = dueDay?.let { LocalDate.ofEpochDay(it) }
    val dueTime: LocalTime? get() = dueMinute?.let { LocalTime.of(it / 60, it % 60) }

    /** The moment it's due: its time, or the end of its day when it has none. */
    fun dueAt(zone: ZoneId = ZoneId.systemDefault()): Long? {
        val d = dueDate ?: return null
        val t = dueTime ?: LocalTime.of(23, 59)
        return LocalDateTime.of(d, t).atZone(zone).toInstant().toEpochMilli()
    }

    fun isOverdue(now: Long = System.currentTimeMillis(), today: LocalDate = LocalDate.now()): Boolean {
        if (done) return false
        val d = dueDate ?: return false
        if (d.isBefore(today)) return true
        if (d.isAfter(today)) return false
        val at = dueAt() ?: return false
        return dueMinute != null && at < now
    }
}

/** An event made in Agenda (not from a phone calendar). */
data class OwnEvent(
    val id: Long = 0,
    /** The epic this event belongs to, if any. */
    val epicId: Long? = null,
    val title: String,
    val location: String = "",
    val notes: String = "",
    val start: Long,
    val end: Long,
    val allDay: Boolean = false,
    /** Minutes before the start to remind, or -1 for no reminder. */
    val remindMinutes: Int = 10,
)

/** One line on the agenda: a task, or an event from Agenda or a phone calendar. */
sealed class AgendaItem {
    /** Sort key within a day: the time, with all-day things first. */
    abstract val sortTime: Long
    abstract val day: LocalDate

    data class TaskItem(val task: Task, override val day: LocalDate, override val sortTime: Long) : AgendaItem()

    data class EventItem(
        val key: String,
        val title: String,
        val start: Long,
        val end: Long,
        val allDay: Boolean,
        val location: String,
        val color: Int,
        val calendarName: String,
        /** Set for events made in Agenda. */
        val ownId: Long?,
        /** Set for phone calendar events. */
        val calendarEventId: Long?,
        override val day: LocalDate,
    ) : AgendaItem() {
        override val sortTime: Long get() = if (allDay) Long.MIN_VALUE / 2 else start
    }
}

/** Money spent on an epic that isn't tied to a task: an advance, a deposit, a purchase. */
data class Expense(
    val id: Long = 0,
    val epicId: Long,
    /** The section or task it's filed under; null for the epic's general spending. */
    val parentId: Long? = null,
    val title: String,
    /** In rupees. */
    val amount: Long,
    val day: Long = java.time.LocalDate.now().toEpochDay(),
    val paid: Boolean = true,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
) {
    val date: LocalDate get() = LocalDate.ofEpochDay(day)
}
