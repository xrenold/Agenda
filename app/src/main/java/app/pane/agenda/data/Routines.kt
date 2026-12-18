package app.pane.agenda.data

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * A routine: steps you do at a time of day, on some days, tracked like a habit.
 * A routine with one step is a habit ("Read 20 min").
 */
data class Routine(
    val id: Long = 0,
    val title: String,
    /** One of [Routine.ICONS]. */
    val icon: String = "sun",
    /** Weekdays it runs on, as [Repeat.bit]s; 127 is every day. */
    val days: Int = ALL_DAYS,
    /** Every N days from [anchorDay] instead of weekdays, when above 1. */
    val every: Int = 1,
    val anchorDay: Long = LocalDate.now().toEpochDay(),
    /** The window, in minutes of the day; null start means any time today. */
    val startMin: Int? = null,
    val endMin: Int? = null,
    val pausedFrom: Long? = null,
    val pausedTo: Long? = null,
    val remind: Boolean = true,
    val sort: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    /** "Don't ask again" for the move-the-window suggestion. */
    val noSuggest: Boolean = false,
) {
    fun runsOn(day: LocalDate): Boolean =
        if (every > 1) Math.floorMod(day.toEpochDay() - anchorDay, every.toLong()) == 0L
        else Repeat.hasDay(days, day.dayOfWeek)

    fun pausedOn(day: LocalDate): Boolean {
        val d = day.toEpochDay()
        return pausedFrom != null && d >= pausedFrom && (pausedTo == null || d <= pausedTo)
    }

    val start: LocalTime? get() = startMin?.let { LocalTime.of(it / 60, it % 60) }
    val end: LocalTime? get() = endMin?.let { LocalTime.of((it / 60).coerceAtMost(23), it % 60) }

    /** "Every day · 6:30–8:00", "Mon, Wed, Fri · any time". */
    fun scheduleText(): String {
        val d = when {
            every > 1 -> if (every == 2) "Every other day" else "Every $every days"
            days == ALL_DAYS -> "Every day"
            days == WEEKDAYS -> "Weekdays"
            days == WEEKENDS -> "Weekends"
            else -> Repeat.dayList(days).joinToString(", ") { it.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()) }
        }
        val w = if (startMin == null) "any time" else "${hm(startMin)}–${endMin?.let { hm(it) } ?: "…"}"
        return "$d · $w"
    }

    companion object {
        const val ALL_DAYS = 127
        val WEEKDAYS = DayOfWeek.entries.take(5).fold(0) { a, d -> a or Repeat.bit(d) }
        val WEEKENDS = Repeat.bit(DayOfWeek.SATURDAY) or Repeat.bit(DayOfWeek.SUNDAY)
        val ICONS = listOf("sun", "moon", "fitness", "book", "spa", "water", "work", "check")
        fun hm(min: Int) = "%d:%02d".format(min / 60, min % 60)
    }
}

/** A step of a routine: with a timer ([minutes]), its own time ([atMin]) or a count ([target]). */
data class RoutineStep(
    val id: Long = 0,
    val routineId: Long = 0,
    val title: String,
    val minutes: Int? = null,
    val atMin: Int? = null,
    val target: Int = 1,
    val sort: Int = 0,
)

enum class DayStatus { OFF, PAUSED, SKIPPED, NOT_STARTED, PARTIAL, DONE, MISSED }

/** A routine as it stands on a day. */
data class RoutineDay(
    val routine: Routine,
    val steps: List<RoutineStep>,
    /** Step id to how many times it's been done that day. */
    val counts: Map<Long, Int>,
    val status: DayStatus,
    val streak: Int,
    /** Last 7 days, oldest first. */
    val week: List<DayStatus>,
) {
    fun done(s: RoutineStep) = (counts[s.id] ?: 0) >= s.target
    val doneSteps: Int get() = steps.count { done(it) }
    val nextStep: RoutineStep? get() = steps.firstOrNull { !done(it) }
    val fraction: Float get() = if (steps.isEmpty()) 0f else doneSteps.toFloat() / steps.size
}

internal fun createRoutines(db: SQLiteDatabase) {
    db.execSQL(
        """
        CREATE TABLE IF NOT EXISTS routines (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            title TEXT NOT NULL,
            icon TEXT NOT NULL DEFAULT 'sun',
            days INTEGER NOT NULL DEFAULT 127,
            every INTEGER NOT NULL DEFAULT 1,
            anchor_day INTEGER NOT NULL,
            start_min INTEGER,
            end_min INTEGER,
            paused_from INTEGER,
            paused_to INTEGER,
            remind INTEGER NOT NULL DEFAULT 1,
            sort INTEGER NOT NULL DEFAULT 0,
            created_at INTEGER NOT NULL,
            no_suggest INTEGER NOT NULL DEFAULT 0
        )
        """.trimIndent()
    )
    db.execSQL(
        """
        CREATE TABLE IF NOT EXISTS routine_steps (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            routine_id INTEGER NOT NULL,
            title TEXT NOT NULL,
            minutes INTEGER,
            at_min INTEGER,
            target INTEGER NOT NULL DEFAULT 1,
            sort INTEGER NOT NULL DEFAULT 0
        )
        """.trimIndent()
    )
    db.execSQL(
        """
        CREATE TABLE IF NOT EXISTS routine_logs (
            routine_id INTEGER NOT NULL,
            step_id INTEGER NOT NULL,
            day INTEGER NOT NULL,
            count INTEGER NOT NULL,
            at INTEGER NOT NULL,
            PRIMARY KEY (step_id, day)
        )
        """.trimIndent()
    )
    db.execSQL("CREATE TABLE IF NOT EXISTS routine_skips (routine_id INTEGER NOT NULL, day INTEGER NOT NULL, PRIMARY KEY (routine_id, day))")
}

/** Routines: reading, saving, ticking steps, streaks. */
class Routines(private val agenda: Agenda) {
    private val db get() = agenda.db
    private val zone: ZoneId get() = ZoneId.systemDefault()

    fun all(): List<Routine> = db.readableDatabase.query("routines", null, null, null, null, null, "sort, id").use { c ->
        buildList { while (c.moveToNext()) add(c.toRoutine()) }
    }

    fun get(id: Long): Routine? = db.readableDatabase.query("routines", null, "id = ?", arrayOf(id.toString()), null, null, null).use { c ->
        if (c.moveToFirst()) c.toRoutine() else null
    }

    fun steps(routineId: Long): List<RoutineStep> =
        db.readableDatabase.query("routine_steps", null, "routine_id = ?", arrayOf(routineId.toString()), null, null, "sort, id").use { c ->
            buildList { while (c.moveToNext()) add(c.toStep()) }
        }

    /** Saves a routine and its steps (in order); steps not in [steps] are removed. */
    fun save(r: Routine, steps: List<RoutineStep>): Long {
        val w = db.writableDatabase
        val id = db.tx {
            val v = ContentValues().apply {
                put("title", r.title); put("icon", r.icon); put("days", r.days); put("every", r.every)
                put("anchor_day", r.anchorDay); put("start_min", r.startMin); put("end_min", r.endMin)
                put("paused_from", r.pausedFrom); put("paused_to", r.pausedTo); put("remind", if (r.remind) 1 else 0)
                put("sort", r.sort); put("created_at", r.createdAt); put("no_suggest", if (r.noSuggest) 1 else 0)
            }
            val rid = if (r.id == 0L) w.insert("routines", null, v) else { w.update("routines", v, "id = ?", arrayOf(r.id.toString())); r.id }
            val keep = ArrayList<Long>()
            steps.forEachIndexed { i, s ->
                val sv = ContentValues().apply {
                    put("routine_id", rid); put("title", s.title); put("minutes", s.minutes); put("at_min", s.atMin)
                    put("target", s.target.coerceAtLeast(1)); put("sort", i)
                }
                keep += if (s.id == 0L) w.insert("routine_steps", null, sv) else { w.update("routine_steps", sv, "id = ?", arrayOf(s.id.toString())); s.id }
            }
            val old = steps(rid).map { it.id }.filter { it !in keep }
            old.forEach { sid ->
                w.delete("routine_steps", "id = ?", arrayOf(sid.toString()))
                w.delete("routine_logs", "step_id = ?", arrayOf(sid.toString()))
            }
            rid
        }
        agenda.changed()
        return id
    }

    /** Changes just the routine's own fields (pause, don't-ask), keeping its steps. */
    fun update(r: Routine) { save(r, steps(r.id)) }

    fun delete(id: Long) {
        val w = db.writableDatabase
        db.tx {
            listOf("routine_steps", "routine_logs", "routine_skips").forEach { w.delete(it, "routine_id = ?", arrayOf(id.toString())) }
            w.delete("routines", "id = ?", arrayOf(id.toString()))
        }
        agenda.changed()
    }

    // ---- Ticking steps ----

    fun counts(routineId: Long, day: LocalDate): Map<Long, Int> =
        db.readableDatabase.query("routine_logs", arrayOf("step_id", "count"), "routine_id = ? AND day = ?", arrayOf(routineId.toString(), day.toEpochDay().toString()), null, null, null).use { c ->
            buildMap { while (c.moveToNext()) put(c.getLong(0), c.getInt(1)) }
        }

    fun setCount(routineId: Long, stepId: Long, day: LocalDate, count: Int) {
        val w = db.writableDatabase
        if (count <= 0) {
            w.delete("routine_logs", "step_id = ? AND day = ?", arrayOf(stepId.toString(), day.toEpochDay().toString()))
        } else {
            w.insertWithOnConflict("routine_logs", null, ContentValues().apply {
                put("routine_id", routineId); put("step_id", stepId); put("day", day.toEpochDay()); put("count", count); put("at", System.currentTimeMillis())
            }, SQLiteDatabase.CONFLICT_REPLACE)
        }
        agenda.changed()
    }

    /** Ticks a step (or adds one to its count); ticking a finished step clears it. */
    fun tick(routineId: Long, stepId: Long, day: LocalDate = LocalDate.now()) {
        val s = steps(routineId).firstOrNull { it.id == stepId } ?: return
        val n = counts(routineId, day)[stepId] ?: 0
        setCount(routineId, stepId, day, if (n >= s.target) 0 else n + 1)
    }

    fun skips(routineId: Long): Set<Long> =
        db.readableDatabase.query("routine_skips", arrayOf("day"), "routine_id = ?", arrayOf(routineId.toString()), null, null, null).use { c ->
            buildSet { while (c.moveToNext()) add(c.getLong(0)) }
        }

    /** Skips a day on purpose: it doesn't break the streak. */
    fun skip(routineId: Long, day: LocalDate, on: Boolean = true) {
        val w = db.writableDatabase
        if (on) w.insertWithOnConflict("routine_skips", null, ContentValues().apply { put("routine_id", routineId); put("day", day.toEpochDay()) }, SQLiteDatabase.CONFLICT_IGNORE)
        else w.delete("routine_skips", "routine_id = ? AND day = ?", arrayOf(routineId.toString(), day.toEpochDay().toString()))
        agenda.changed()
    }

    // ---- How it's going ----

    /** Every logged count, by day then step. */
    private fun allCounts(routineId: Long): Map<Long, Map<Long, Int>> =
        db.readableDatabase.query("routine_logs", arrayOf("day", "step_id", "count"), "routine_id = ?", arrayOf(routineId.toString()), null, null, null).use { c ->
            val m = HashMap<Long, HashMap<Long, Int>>()
            while (c.moveToNext()) m.getOrPut(c.getLong(0)) { HashMap() }[c.getLong(1)] = c.getInt(2)
            m
        }

    /** When each fully done day was finished (last tick), for the window suggestion. */
    fun finishTimes(routineId: Long, steps: List<RoutineStep>): List<LocalTime> {
        val byDay = db.readableDatabase.query("routine_logs", arrayOf("day", "step_id", "count", "at"), "routine_id = ?", arrayOf(routineId.toString()), null, null, "day DESC").use { c ->
            val m = LinkedHashMap<Long, MutableList<Triple<Long, Int, Long>>>()
            while (c.moveToNext()) m.getOrPut(c.getLong(0)) { mutableListOf() } += Triple(c.getLong(1), c.getInt(2), c.getLong(3))
            m
        }
        return byDay.values.filter { logs -> steps.all { s -> logs.any { it.first == s.id && it.second >= s.target } } }
            .take(10).map { logs -> Instant.ofEpochMilli(logs.maxOf { it.third }).atZone(zone).toLocalTime() }
    }

    fun status(r: Routine, steps: List<RoutineStep>, counts: Map<Long, Int>, skipped: Boolean, day: LocalDate, now: LocalTime = LocalTime.now()): DayStatus {
        val today = LocalDate.now()
        if (!r.runsOn(day) || day.toEpochDay() < LocalDate.ofEpochDay(r.createdAt / 86_400_000L).toEpochDay()) return DayStatus.OFF
        if (r.pausedOn(day)) return DayStatus.PAUSED
        if (skipped) return DayStatus.SKIPPED
        val done = steps.count { (counts[it.id] ?: 0) >= it.target }
        return when {
            steps.isNotEmpty() && done == steps.size -> DayStatus.DONE
            day.isBefore(today) -> if (counts.values.any { it > 0 }) DayStatus.PARTIAL else DayStatus.MISSED
            // Today: missed once the window has closed.
            r.endMin != null && now.isAfter(r.end) -> if (counts.values.any { it > 0 }) DayStatus.PARTIAL else DayStatus.MISSED
            counts.values.any { it > 0 } -> DayStatus.PARTIAL
            else -> DayStatus.NOT_STARTED
        }
    }

    /** Where [r] stands on [day], with its streak and last 7 days. */
    fun day(r: Routine, day: LocalDate = LocalDate.now()): RoutineDay {
        val steps = steps(r.id)
        val all = allCounts(r.id)
        val skips = skips(r.id)
        fun st(d: LocalDate) = status(r, steps, all[d.toEpochDay()].orEmpty(), d.toEpochDay() in skips, d)
        val todaySt = st(day)
        // Streak: full days in a row. Skips, pauses and days off don't break it; today counts once done.
        var streak = 0
        var d = if (todaySt == DayStatus.DONE) day else day.minusDays(1)
        val stop = LocalDate.ofEpochDay(r.createdAt / 86_400_000L).minusDays(1)
        var guard = 0
        while (d.isAfter(stop) && guard++ < 800) {
            when (st(d)) {
                DayStatus.DONE -> streak++
                DayStatus.OFF, DayStatus.PAUSED, DayStatus.SKIPPED -> Unit
                else -> break
            }
            d = d.minusDays(1)
        }
        val week = (6 downTo 0).map { st(day.minusDays(it.toLong())) }
        return RoutineDay(r, steps, all[day.toEpochDay()].orEmpty(), todaySt, streak, week)
    }

    /** Statuses for the last [n] days, oldest first (for the heatmap). */
    fun history(r: Routine, n: Int = 84): List<Pair<LocalDate, DayStatus>> {
        val steps = steps(r.id)
        val all = allCounts(r.id)
        val skips = skips(r.id)
        val today = LocalDate.now()
        return (n - 1 downTo 0).map { i ->
            val d = today.minusDays(i.toLong())
            d to status(r, steps, all[d.toEpochDay()].orEmpty(), d.toEpochDay() in skips, d)
        }
    }

    /** The step skipped most in the last 30 scheduled days, and how often. */
    fun mostSkipped(r: Routine): Pair<RoutineStep, Int>? {
        val steps = steps(r.id)
        val all = allCounts(r.id)
        val today = LocalDate.now()
        val days = (1..30).map { today.minusDays(it.toLong()) }.filter { r.runsOn(it) && !r.pausedOn(it) }
        return steps.map { s -> s to days.count { d -> (all[d.toEpochDay()]?.get(s.id) ?: 0) < s.target } }
            .filter { it.second > 0 }.maxByOrNull { it.second }
    }

    /** Today's routines, the one whose window is open now first. */
    fun today(): List<RoutineDay> {
        val today = LocalDate.now()
        val now = LocalTime.now()
        return all().filter { it.runsOn(today) }.map { day(it, today) }
            .sortedWith(compareBy({ !inWindow(it.routine, now) }, { it.status == DayStatus.DONE }, { it.routine.startMin ?: 24 * 60 }))
    }

    fun inWindow(r: Routine, now: LocalTime = LocalTime.now()): Boolean {
        val s = r.start ?: return true
        val e = r.end ?: LocalTime.MAX
        return !now.isBefore(s) && !now.isAfter(e)
    }

    private fun Cursor.str(col: String) = getString(getColumnIndexOrThrow(col)) ?: ""
    private fun Cursor.lng(col: String): Long? = getColumnIndexOrThrow(col).let { if (isNull(it)) null else getLong(it) }

    private fun Cursor.toRoutine() = Routine(
        id = lng("id")!!, title = str("title"), icon = str("icon").ifBlank { "sun" },
        days = lng("days")?.toInt() ?: Routine.ALL_DAYS, every = lng("every")?.toInt() ?: 1,
        anchorDay = lng("anchor_day") ?: 0, startMin = lng("start_min")?.toInt(), endMin = lng("end_min")?.toInt(),
        pausedFrom = lng("paused_from"), pausedTo = lng("paused_to"), remind = lng("remind") == 1L,
        sort = lng("sort")?.toInt() ?: 0, createdAt = lng("created_at") ?: 0, noSuggest = lng("no_suggest") == 1L,
    )

    private fun Cursor.toStep() = RoutineStep(
        id = lng("id")!!, routineId = lng("routine_id") ?: 0, title = str("title"),
        minutes = lng("minutes")?.toInt(), atMin = lng("at_min")?.toInt(), target = lng("target")?.toInt() ?: 1, sort = lng("sort")?.toInt() ?: 0,
    )

    /** Starter routines. */
    object Templates {
        data class T(val title: String, val icon: String, val start: Int?, val end: Int?, val days: Int, val steps: List<RoutineStep>)

        val all = listOf(
            T("Morning", "sun", 6 * 60 + 30, 8 * 60, Routine.ALL_DAYS, listOf(
                RoutineStep(title = "Glass of water"), RoutineStep(title = "Stretch", minutes = 10),
                RoutineStep(title = "Plan the day", minutes = 5), RoutineStep(title = "Journal", minutes = 5),
            )),
            T("Night", "moon", 22 * 60, 23 * 60, Routine.ALL_DAYS, listOf(
                RoutineStep(title = "Tidy up", minutes = 10), RoutineStep(title = "Set out tomorrow's things"),
                RoutineStep(title = "Read", minutes = 20), RoutineStep(title = "Phone away"),
            )),
            T("Workout", "fitness", 18 * 60, 20 * 60, Routine.WEEKDAYS, listOf(
                RoutineStep(title = "Warm up", minutes = 5), RoutineStep(title = "Main set", minutes = 30),
                RoutineStep(title = "Cool down", minutes = 5),
            )),
            T("Weekly review", "check", 18 * 60, 20 * 60, Repeat.bit(DayOfWeek.SUNDAY), listOf(
                RoutineStep(title = "Clear inbox"), RoutineStep(title = "Look over next week"),
                RoutineStep(title = "Pick 3 things that matter"),
            )),
            T("Water", "water", null, null, Routine.ALL_DAYS, listOf(RoutineStep(title = "Glass of water", target = 8))),
        )
    }
}
