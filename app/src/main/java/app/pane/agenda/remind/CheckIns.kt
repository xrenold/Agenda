package app.pane.agenda.remind

import app.pane.agenda.data.Prefs
import app.pane.agenda.data.Task
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * When to check in on an unfinished task, and what to say.
 *
 * A timed task gets its reminder when it's due. If it's still open an hour later, Agenda checks
 * in; then again three hours after that; then once a day, each time a little more direct, until
 * it's done, moved or sent to someday. A task with only a date is listed in the morning brief and
 * first checked in on the day after. Nothing is sent during quiet hours or while snoozed.
 */
object CheckIns {

    private const val HOUR = 3_600_000L

    /** When the next check-in on [t] is due, or null for none. */
    fun nextAt(t: Task, prefs: Prefs, zone: ZoneId = ZoneId.systemDefault()): Long? {
        if (t.done) return null
        val dueDate = t.dueDate ?: return null
        if (t.isExpect) {
            // Asked once its time comes (or at the evening review for a whole day), then daily, until
            // it happens or a follow-up takes over.
            if (t.followupId != null) return null
            val first = if (t.dueMinute != null) t.dueAt(zone)!! else
                LocalDateTime.of(dueDate, LocalTime.of(prefs.eveningMinute / 60, prefs.eveningMinute % 60)).atZone(zone).toInstant().toEpochMilli()
            var at = t.lastNudgeAt?.let { it + 24 * HOUR } ?: first
            t.snoozedUntil?.let { at = maxOf(at, it) }
            return outOfQuietHours(at, prefs, zone)
        }
        if (!prefs.nudges) return null
        // Gentle: two nudges at most, a little later. Firm: sooner and more often.
        val style = prefs.reminderStyle
        if (style == 0 && t.nudges >= 2) return null
        val firstDelay = when (style) { 0 -> 3 * HOUR; 2 -> HOUR / 2; else -> HOUR }
        val first = if (t.dueMinute != null) {
            t.dueAt(zone)!! + firstDelay
        } else {
            // Date only: the day after, two hours after the morning brief.
            LocalDateTime.of(dueDate.plusDays(1), LocalTime.MIN)
                .plusMinutes((prefs.morningMinute + 120).toLong().coerceAtMost(23 * 60L))
                .atZone(zone).toInstant().toEpochMilli()
        }
        val last = t.lastNudgeAt
        var at = when {
            t.nudges == 0 || last == null -> first
            t.nudges == 1 -> last + when (style) { 0 -> 24 * HOUR; 2 -> 2 * HOUR; else -> 3 * HOUR }
            else -> last + if (style == 2) 12 * HOUR else 24 * HOUR
        }
        t.snoozedUntil?.let { at = maxOf(at, it) }
        return outOfQuietHours(at, prefs, zone)
    }

    /** Moves [at] to the end of quiet hours if it falls inside them. */
    fun outOfQuietHours(at: Long, prefs: Prefs, zone: ZoneId = ZoneId.systemDefault()): Long {
        val dt = Instant.ofEpochMilli(at).atZone(zone)
        val minute = dt.hour * 60 + dt.minute
        if (!prefs.inQuietHours(minute)) return at
        val endDay = if (minute >= prefs.quietEnd) dt.toLocalDate().plusDays(1) else dt.toLocalDate()
        return LocalDateTime.of(endDay, LocalTime.of(prefs.quietEnd / 60, prefs.quietEnd % 60))
            .atZone(zone).toInstant().toEpochMilli()
    }

    /** What a check-in says. */
    data class Message(val title: String, val text: String, val firm: Boolean, val suggestBreakDown: Boolean)

    fun message(t: Task, now: Long = System.currentTimeMillis(), today: LocalDate = LocalDate.now()): Message {
        val daysLate = t.dueDate?.let { today.toEpochDay() - it.toEpochDay() } ?: 0L
        val hoursLate = t.dueAt()?.let { ((now - it) / HOUR).coerceAtLeast(0) } ?: 0L
        return when {
            t.nudges >= 4 -> Message(
                "${t.title} keeps slipping",
                "It's been put off ${plural(daysLate, "day")}. Maybe it's too big: what's the first small step? Or let it go to someday.",
                firm = true, suggestBreakDown = true,
            )
            t.nudges >= 2 || daysLate >= 2 -> Message(
                "${t.title}: ${plural(daysLate.coerceAtLeast(1), "day")} late",
                "Do it now, move it to tomorrow, or let it go to someday?",
                firm = true, suggestBreakDown = false,
            )
            t.nudges == 1 -> Message(
                "Still waiting: ${t.title}",
                if (daysLate >= 1) "Due ${if (daysLate == 1L) "yesterday" else "$daysLate days ago"}. Got five minutes for it now?"
                else "Overdue by ${plural(hoursLate.coerceAtLeast(1), "hour")}. Got five minutes for it now?",
                firm = false, suggestBreakDown = false,
            )
            else -> Message(
                "Did you get to it? ${t.title}",
                if (daysLate >= 1) "It was due ${if (daysLate == 1L) "yesterday" else "$daysLate days ago"}." else "It was due ${plural(hoursLate.coerceAtLeast(1), "hour")} ago.",
                firm = false, suggestBreakDown = false,
            )
        }
    }

    /** A task with no date that's been sitting untouched: worth asking about once in a while. */
    fun isStale(t: Task, now: Long = System.currentTimeMillis()): Boolean {
        if (t.done || t.dueDay != null) return false
        if (now - t.updatedAt < 3 * 24 * HOUR) return false
        val last = t.lastNudgeAt ?: return true
        return now - last > 5 * 24 * HOUR && (t.snoozedUntil ?: 0L) < now
    }

    private fun plural(n: Long, word: String) = if (n == 1L) "1 $word" else "$n ${word}s"
}
