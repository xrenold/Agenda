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

    /** The next date after [from], every [every] days/weeks/months/years, on [days] for weekly. */
    fun next(from: LocalDate, every: Int = 1, days: Int = 0): LocalDate {
        val n = every.coerceAtLeast(1).toLong()
        return when (this) {
            NONE -> from
            DAILY -> from.plusDays(n)
            WEEKDAYS -> {
                var d = from.plusDays(1)
                while (d.dayOfWeek == DayOfWeek.SATURDAY || d.dayOfWeek == DayOfWeek.SUNDAY) d = d.plusDays(1)
                d
            }
            WEEKLY -> if (days == 0) from.plusWeeks(n) else {
                // The next chosen weekday, in a week that's a multiple of [every] from this one.
                val week0 = from.with(java.time.temporal.TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                var d = from.plusDays(1)
                var found: LocalDate? = null
                for (k in 0 until (7 * n + 7).toInt()) {
                    val wk = java.time.temporal.ChronoUnit.WEEKS.between(week0, d.with(java.time.temporal.TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)))
                    if (hasDay(days, d.dayOfWeek) && wk % n == 0L) { found = d; break }
                    d = d.plusDays(1)
                }
                found ?: from.plusWeeks(n)
            }
            MONTHLY -> from.plusMonths(n)
            YEARLY -> from.plusYears(n)
        }
    }

    companion object {
        /** Weekdays as bits: Monday is 1, Tuesday 2, … Sunday 64. */
        fun bit(d: DayOfWeek): Int = 1 shl (d.value - 1)
        fun hasDay(days: Int, d: DayOfWeek): Boolean = days and bit(d) != 0
        fun dayList(days: Int): List<DayOfWeek> = DayOfWeek.entries.filter { hasDay(days, it) }

        /** The first date on or after [from] that falls on one of [days]. */
        fun firstOn(from: LocalDate, days: Int): LocalDate {
            if (days == 0) return from
            var d = from
            while (!hasDay(days, d.dayOfWeek)) d = d.plusDays(1)
            return d
        }

        /** "every 2 weeks on Mon, Thu", "every other day", "every month". */
        fun describe(r: Repeat, every: Int, days: Int, start: LocalDate?): String {
            val n = every.coerceAtLeast(1)
            fun unit(one: String) = when (n) { 1 -> "every $one"; 2 -> "every other $one"; else -> "every $n ${one}s" }
            val short = java.time.format.TextStyle.SHORT
            val loc = java.util.Locale.getDefault()
            return when (r) {
                NONE -> "no repeat"
                DAILY -> unit("day")
                WEEKDAYS -> "every weekday"
                WEEKLY -> {
                    val on = if (days != 0) dayList(days).joinToString(", ") { it.getDisplayName(short, loc) }
                        else start?.dayOfWeek?.getDisplayName(java.time.format.TextStyle.FULL, loc)
                    if (n == 1 && on != null) "every $on" else unit("week") + (on?.let { " on $it" } ?: "")
                }
                MONTHLY -> unit("month")
                YEARLY -> unit("year")
            }
        }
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
    /** Repeat every this many days/weeks/months/years. */
    val repeatEvery: Int = 1,
    /** For a weekly repeat: which weekdays, as [Repeat.bit]s; 0 means the due date's own day. */
    val repeatDays: Int = 0,
    /** An epic's or section's colour (ARGB); null picks one from its id. */
    val color: Int? = null,
) {
    /** The date it moves to when done, after [from]. */
    fun nextDue(from: LocalDate): LocalDate = repeat.next(from, repeatEvery, repeatDays)
    val repeatText: String get() = Repeat.describe(repeat, repeatEvery, repeatDays, dueDate)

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

/** Colours for epics and sections: picked by hand or from the id. */
object Palette {
    val all = listOf(
        0xFF7C9CF5.toInt(), 0xFFE58FB0.toInt(), 0xFF5DBB9A.toInt(), 0xFFE5A65D.toInt(),
        0xFFB08FE5.toInt(), 0xFF5DB4D9.toInt(), 0xFFD9775D.toInt(), 0xFF9CBF5D.toInt(),
    )
    fun of(t: Task): Int = t.color ?: all[(t.id % all.size).toInt().let { if (it < 0) -it else it }]
}
