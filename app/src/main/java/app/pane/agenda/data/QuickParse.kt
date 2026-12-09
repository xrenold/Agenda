package app.pane.agenda.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.Month
import java.time.temporal.TemporalAdjusters

/**
 * Reads dates, times and repeats out of a quick-add line:
 * "pay rent every month on 5th", "call bank tomorrow 5pm", "dentist fri at 10:30 for 1h",
 * "gym every mon wed", "submit report in 3 days !".
 * What it understood is taken out of the title.
 */
object QuickParse {

    data class Result(
        val title: String,
        val date: LocalDate? = null,
        val time: LocalTime? = null,
        val repeat: Repeat = Repeat.NONE,
        val important: Boolean = false,
        /** Length, when the line said "for 1h" and the like. */
        val durationMinutes: Int? = null,
        /** True when it reads like an appointment rather than a to-do. */
        val looksLikeEvent: Boolean = false,
        /** "expect Ravi to call", "waiting on the refund": something someone else should do. */
        val isExpect: Boolean = false,
        /** Who it's expected from, when the line says ("Ravi"). */
        val who: String? = null,
        /** Repeat every this many days/weeks/…: "every 2 weeks", "every other day". */
        val every: Int = 1,
        /** Weekly on these days ([Repeat.bit]s): "every mon and thu". */
        val days: Int = 0,
    )

    private val EXPECT = Regex("^\\s*(?:i\\s+)?(?:expect(?:ing)?|waiting\\s+(?:on|for)|wait\\s+for)\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val WHO_TO = Regex("^(.{1,30}?)\\s+to\\s+\\S", RegexOption.IGNORE_CASE)
    private val WHO_FROM = Regex("\\bfrom\\s+(.{1,30})$", RegexOption.IGNORE_CASE)

    private fun words(s: String) = s.trim().split(Regex("\\s+")).joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }

    private val WEEKDAYS = mapOf(
        "monday" to DayOfWeek.MONDAY, "mon" to DayOfWeek.MONDAY,
        "tuesday" to DayOfWeek.TUESDAY, "tue" to DayOfWeek.TUESDAY, "tues" to DayOfWeek.TUESDAY,
        "wednesday" to DayOfWeek.WEDNESDAY, "wed" to DayOfWeek.WEDNESDAY,
        "thursday" to DayOfWeek.THURSDAY, "thu" to DayOfWeek.THURSDAY, "thur" to DayOfWeek.THURSDAY, "thurs" to DayOfWeek.THURSDAY,
        "friday" to DayOfWeek.FRIDAY, "fri" to DayOfWeek.FRIDAY,
        "saturday" to DayOfWeek.SATURDAY, "sat" to DayOfWeek.SATURDAY,
        "sunday" to DayOfWeek.SUNDAY, "sun" to DayOfWeek.SUNDAY,
    )
    private const val WD = "monday|mon|tuesday|tues|tue|wednesday|wed|thursday|thurs|thur|thu|friday|fri|saturday|sat|sunday|sun"

    private val MONTHS = mapOf(
        "jan" to Month.JANUARY, "feb" to Month.FEBRUARY, "mar" to Month.MARCH, "apr" to Month.APRIL,
        "may" to Month.MAY, "jun" to Month.JUNE, "jul" to Month.JULY, "aug" to Month.AUGUST,
        "sep" to Month.SEPTEMBER, "oct" to Month.OCTOBER, "nov" to Month.NOVEMBER, "dec" to Month.DECEMBER,
    )
    private const val MON =
        "january|february|march|april|may|june|july|august|september|october|november|december|jan|feb|mar|apr|jun|jul|aug|sept|sep|oct|nov|dec"

    private val EVENT_WORDS = Regex(
        "\\b(meeting|meet|appointment|appt|dentist|doctor|interview|call with|lunch with|dinner with|party|wedding|flight|class|session|match|movie)\\b",
        RegexOption.IGNORE_CASE,
    )

    private fun month(s: String): Month = MONTHS.getValue(s.lowercase().take(3))

    fun parse(input: String, now: LocalDateTime = LocalDateTime.now()): Result {
        val today = now.toLocalDate()
        val expectMatch = EXPECT.find(input)
        val isExpect = expectMatch != null
        var text = " ${(expectMatch?.groupValues?.get(1) ?: input).trim()} "
        var date: LocalDate? = null
        var time: LocalTime? = null
        var repeat = Repeat.NONE
        var every = 1
        var days = 0
        var important = false
        var duration: Int? = null

        /** Finds [pattern]; if found, runs [use] with it and removes it from the text. */
        fun take(pattern: String, use: (MatchResult) -> Boolean) {
            val m = Regex(pattern, RegexOption.IGNORE_CASE).find(text) ?: return
            if (use(m)) text = text.removeRange(m.range).let { it.substring(0, m.range.first) + " " + it.substring(m.range.first) }
        }

        // Importance: "!" or "!!" as a word.
        take("(?<=\\s)!{1,3}(?=\\s)") { important = true; true }

        // Length: "for 1h", "for 30 min", "for 2 hours", "for 1.5h".
        take("\\sfor\\s+(\\d+(?:\\.\\d+)?)\\s*(h|hr|hrs|hour|hours|m|min|mins|minute|minutes)\\b") { m ->
            val n = m.groupValues[1].toDouble()
            duration = if (m.groupValues[2].startsWith("h")) (n * 60).toInt() else n.toInt()
            true
        }

        // Repeats.
        // "every mon and thu", "every other friday", "every mon, wed, fri".
        take("\\bevery\\s+(other\\s+|alternate\\s+|(\\d+)\\s*(?:st|nd|rd|th)?\\s+)?((?:$WD)(?:\\s*(?:,|and|&)?\\s*(?:$WD))*)\\b") { m ->
            val picked = Regex("[a-z]+").findAll(m.groupValues[3].lowercase()).mapNotNull { WEEKDAYS[it.value] }.toList()
            if (picked.isEmpty()) return@take false
            repeat = Repeat.WEEKLY
            every = when {
                m.groupValues[2].isNotEmpty() -> m.groupValues[2].toInt().coerceIn(1, 52)
                m.groupValues[1].isNotBlank() -> 2
                else -> 1
            }
            if (picked.size > 1) days = picked.fold(0) { acc, d -> acc or Repeat.bit(d) }
            date = picked.map { nextOrSame(today, it) }.min()
            true
        }
        // "every 3 days", "every other week", "every 2 months".
        take("\\bevery\\s+(other|alternate|\\d+)\\s+(day|week|month|year)s?\\b") { m ->
            every = m.groupValues[1].toIntOrNull()?.coerceIn(1, 365) ?: 2
            repeat = when (m.groupValues[2].lowercase()) {
                "day" -> Repeat.DAILY; "week" -> Repeat.WEEKLY; "month" -> Repeat.MONTHLY; else -> Repeat.YEARLY
            }
            true
        }
        take("\\b(every\\s*day|daily)\\b") { repeat = Repeat.DAILY; true }
        take("\\b(every\\s*weekday|weekdays)\\b") { repeat = Repeat.WEEKDAYS; true }
        take("\\b(every\\s*week|weekly)\\b") { repeat = Repeat.WEEKLY; true }
        take("\\b(every\\s*month|monthly)\\b") { repeat = Repeat.MONTHLY; true }
        take("\\b(every\\s*year|yearly|annually)\\b") { repeat = Repeat.YEARLY; true }

        // Times of day with a word for them: "tomorrow morning", "this evening", "tonight".
        take("\\btonight\\b") { date = date ?: today; time = LocalTime.of(20, 0); true }
        take("\\b(?:this|in the)\\s+(morning|afternoon|evening|night)\\b") { m ->
            time = partOfDay(m.groupValues[1]); true
        }

        // Relative days.
        take("\\b(?:the\\s+)?day\\s+after\\s+(?:tomorrow|tmrw|tmr)\\b") { date = today.plusDays(2); true }
        take("\\b(tomorrow|tmrw|tmr|tmw)(?:\\s+(morning|afternoon|evening|night))?\\b") { m ->
            date = today.plusDays(1)
            if (m.groupValues[2].isNotEmpty()) time = partOfDay(m.groupValues[2])
            true
        }
        take("\\btoday\\b") { date = today; true }
        take("\\bin\\s+(a|an|\\d+)\\s*(min|mins|minute|minutes|h|hr|hrs|hour|hours|day|days|week|weeks|month|months)\\b") { m ->
            val n = m.groupValues[1].let { if (it == "a" || it == "an") 1L else it.toLong() }
            val unit = m.groupValues[2].lowercase()
            when {
                unit.startsWith("min") -> now.plusMinutes(n).let { date = it.toLocalDate(); time = it.toLocalTime().withSecond(0).withNano(0) }
                unit.startsWith("h") -> now.plusHours(n).let { date = it.toLocalDate(); time = it.toLocalTime().withSecond(0).withNano(0) }
                unit.startsWith("d") -> date = today.plusDays(n)
                unit.startsWith("w") -> date = today.plusWeeks(n)
                else -> date = today.plusMonths(n)
            }
            true
        }
        take("\\bnext\\s+week\\b") { date = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)); true }
        take("\\bnext\\s+month\\b") { date = today.plusMonths(1).withDayOfMonth(1); true }
        take("\\b(?:this\\s+)?weekend\\b") { date = nextOrSame(today, DayOfWeek.SATURDAY); true }
        take("\\b(?:(next|this|on)\\s+)?($WD)\\b") { m ->
            val wd = WEEKDAYS.getValue(m.groupValues[2].lowercase())
            date = if (m.groupValues[1].equals("next", true)) today.with(TemporalAdjusters.next(wd)) else nextOrSame(today, wd)
            true
        }

        // Calendar dates: "12 dec", "12th december", "dec 12", "december 12th", "12/12", "12-12-2026".
        take("\\b(?:on\\s+)?(\\d{1,2})(?:st|nd|rd|th)?\\s+(?:of\\s+)?($MON)\\b(?:\\s+(\\d{4}))?") { m ->
            dateOf(m.groupValues[1].toInt(), month(m.groupValues[2]), m.groupValues[3], today)?.let { date = it; true } ?: false
        }
        take("\\b(?:on\\s+)?($MON)\\s+(\\d{1,2})(?:st|nd|rd|th)?\\b(?:,?\\s+(\\d{4}))?") { m ->
            dateOf(m.groupValues[2].toInt(), month(m.groupValues[1]), m.groupValues[3], today)?.let { date = it; true } ?: false
        }
        take("\\b(?:on\\s+)?(\\d{1,2})[/-](\\d{1,2})(?:[/-](\\d{2,4}))?\\b") { m ->
            // Day first, as written in India.
            val mo = m.groupValues[2].toInt()
            if (mo !in 1..12) return@take false
            val y = m.groupValues[3].let { if (it.length == 2) "20$it" else it }
            dateOf(m.groupValues[1].toInt(), Month.of(mo), y, today)?.let { date = it; true } ?: false
        }
        // "on the 5th" / "on 5th": that day this month, or next month if it's gone.
        take("\\b(?:on|by)\\s+(?:the\\s+)?(\\d{1,2})(?:st|nd|rd|th)\\b") { m ->
            val d = m.groupValues[1].toInt()
            if (d !in 1..31) return@take false
            var candidate = runCatching { today.withDayOfMonth(d) }.getOrNull()
            if (candidate == null || candidate.isBefore(today)) {
                candidate = runCatching { today.plusMonths(1).withDayOfMonth(d) }.getOrNull()
            }
            candidate?.let { date = it; true } ?: false
        }

        // Clock times: "at 5", "5pm", "5:30 pm", "17:30", "at 9.15", "noon", "midnight".
        take("\\b(?:at\\s+)?(noon|midday)\\b") { time = LocalTime.NOON; true }
        take("\\b(?:at\\s+)?midnight\\b") { time = LocalTime.of(23, 59); true }
        take("\\b(?:at\\s+|@\\s*)?(\\d{1,2})(?:[:.](\\d{2}))?\\s*(am|pm|a\\.m\\.|p\\.m\\.)") { m ->
            clock(m.groupValues[1].toInt(), m.groupValues[2], m.groupValues[3])?.let { time = it; true } ?: false
        }
        take("\\b(?:at\\s+|@\\s*)?(\\d{1,2})[:.](\\d{2})\\b") { m ->
            clock(m.groupValues[1].toInt(), m.groupValues[2], "")?.let { time = it; true } ?: false
        }
        take("(?:\\bat\\s+|@\\s*)(\\d{1,2})\\b") { m ->
            clock(m.groupValues[1].toInt(), "", "")?.let { time = it; true } ?: false
        }

        // A time with no day: today if it's still ahead, else tomorrow.
        if (time != null && date == null) {
            date = if (time!!.isAfter(now.toLocalTime())) today else today.plusDays(1)
        }
        // A repeat with no day starts today.
        if (repeat != Repeat.NONE && date == null) date = today

        val title = tidy(text)
        if (isExpect) {
            val who = WHO_TO.find(title)?.groupValues?.get(1)?.takeIf { it.split(' ').size <= 3 }
                ?: WHO_FROM.find(title)?.groupValues?.get(1)?.takeIf { it.split(' ').size <= 3 }
            return Result(title, date, time, repeat, important, null, false, true, who?.let { words(it) }, every, days)
        }
        val looksLikeEvent = time != null && (duration != null || EVENT_WORDS.containsMatchIn(input))
        return Result(title, date, time, repeat, important, duration, looksLikeEvent, every = every, days = days)
    }

    private fun partOfDay(word: String): LocalTime = when (word.lowercase()) {
        "morning" -> LocalTime.of(9, 0)
        "afternoon" -> LocalTime.of(14, 0)
        "evening" -> LocalTime.of(18, 0)
        else -> LocalTime.of(21, 0)
    }

    private fun nextOrSame(from: LocalDate, wd: DayOfWeek): LocalDate = from.with(TemporalAdjusters.nextOrSame(wd))

    /** A day of a month; with no year, the next time that date comes round. */
    private fun dateOf(day: Int, month: Month, year: String, today: LocalDate): LocalDate? {
        if (year.isNotEmpty()) return runCatching { LocalDate.of(year.toInt(), month, day) }.getOrNull()
        val d = runCatching { LocalDate.of(today.year, month, day) }.getOrNull() ?: return null
        return if (d.isBefore(today)) runCatching { LocalDate.of(today.year + 1, month, day) }.getOrNull() else d
    }

    /** A clock time. With no am/pm, 1–7 is taken as afternoon ("at 5" means 5 pm). */
    private fun clock(h: Int, min: String, ampm: String): LocalTime? {
        val m = if (min.isEmpty()) 0 else min.toInt()
        if (m !in 0..59) return null
        val suffix = ampm.lowercase().replace(".", "")
        val hour = when (suffix) {
            "am" -> if (h == 12) 0 else h
            "pm" -> if (h == 12) 12 else h + 12
            else -> if (min.isEmpty() && h in 1..7) h + 12 else h
        }
        if (hour !in 0..23) return null
        if (suffix.isNotEmpty() && h !in 1..12) return null
        return LocalTime.of(hour, m)
    }

    private val TRAILING = Regex("(?:\\s+(?:on|at|by|due|for|from|in|the|every|this|next))+$", RegexOption.IGNORE_CASE)
    private val LEADING = Regex("^(?:(?:on|at|by|due)\\s+)+", RegexOption.IGNORE_CASE)

    private fun tidy(s: String): String {
        var t = s.replace(Regex("\\s+"), " ").trim()
        t = t.replace(TRAILING, "").replace(LEADING, "").trim().trimEnd(',', '-', ':').trim()
        return t.replaceFirstChar { it.uppercase() }
    }
}
