package app.pane.agenda.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Tasks and Agenda's own events, in one small SQLite file. */
class AgendaDb(context: Context) : SQLiteOpenHelper(context, "agenda.db", null, 6) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE tasks (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                notes TEXT NOT NULL DEFAULT '',
                due_day INTEGER,
                due_minute INTEGER,
                repeat TEXT NOT NULL DEFAULT 'NONE',
                important INTEGER NOT NULL DEFAULT 0,
                done INTEGER NOT NULL DEFAULT 0,
                done_at INTEGER,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL,
                nudges INTEGER NOT NULL DEFAULT 0,
                last_nudge_at INTEGER,
                snoozed_until INTEGER,
                parent_id INTEGER,
                is_epic INTEGER NOT NULL DEFAULT 0,
                place TEXT NOT NULL DEFAULT '',
                budget_on INTEGER,
                planned INTEGER,
                spent INTEGER,
                paid INTEGER NOT NULL DEFAULT 0,
                rel_days INTEGER,
                is_expect INTEGER NOT NULL DEFAULT 0,
                contact_name TEXT NOT NULL DEFAULT '',
                contact_phones TEXT NOT NULL DEFAULT '',
                followup_id INTEGER,
                is_section INTEGER NOT NULL DEFAULT 0,
                repeat_every INTEGER NOT NULL DEFAULT 1,
                repeat_days INTEGER NOT NULL DEFAULT 0,
                color INTEGER
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE events (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                location TEXT NOT NULL DEFAULT '',
                notes TEXT NOT NULL DEFAULT '',
                start INTEGER NOT NULL,
                "end" INTEGER NOT NULL,
                all_day INTEGER NOT NULL DEFAULT 0,
                remind_minutes INTEGER NOT NULL DEFAULT 10,
                epic_id INTEGER
            )
            """.trimIndent()
        )
        createExpenses(db)
        createRoutines(db)
    }

    private fun createExpenses(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS expenses (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                epic_id INTEGER NOT NULL,
                parent_id INTEGER,
                title TEXT NOT NULL,
                amount INTEGER NOT NULL,
                day INTEGER NOT NULL,
                paid INTEGER NOT NULL DEFAULT 1,
                notes TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 4) createExpenses(db)
        if (oldVersion < 2) {
            listOf(
                "parent_id INTEGER", "is_epic INTEGER NOT NULL DEFAULT 0", "place TEXT NOT NULL DEFAULT ''",
                "budget_on INTEGER", "planned INTEGER", "spent INTEGER", "paid INTEGER NOT NULL DEFAULT 0", "rel_days INTEGER",
            ).forEach { db.execSQL("ALTER TABLE tasks ADD COLUMN $it") }
            db.execSQL("ALTER TABLE events ADD COLUMN epic_id INTEGER")
        }
        if (oldVersion < 3) {
            listOf(
                "is_expect INTEGER NOT NULL DEFAULT 0", "contact_name TEXT NOT NULL DEFAULT ''",
                "contact_phones TEXT NOT NULL DEFAULT ''", "followup_id INTEGER",
            ).forEach { db.execSQL("ALTER TABLE tasks ADD COLUMN $it") }
        }
        if (oldVersion < 5) {
            db.execSQL("ALTER TABLE tasks ADD COLUMN is_section INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE tasks ADD COLUMN repeat_every INTEGER NOT NULL DEFAULT 1")
            db.execSQL("ALTER TABLE tasks ADD COLUMN repeat_days INTEGER NOT NULL DEFAULT 0")
            // Until now everything straight under an epic was a section.
            db.execSQL("UPDATE tasks SET is_section = 1 WHERE parent_id IN (SELECT id FROM tasks WHERE is_epic = 1)")
        }
        if (oldVersion < 6) {
            db.execSQL("ALTER TABLE tasks ADD COLUMN color INTEGER")
            createRoutines(db)
        }
    }

    // ---- Tasks ----

    fun tasks(where: String? = null, args: Array<String>? = null): List<Task> =
        readableDatabase.query("tasks", null, where, args, null, null, "id").use { c ->
            buildList { while (c.moveToNext()) add(c.toTask()) }
        }

    fun task(id: Long): Task? = tasks("id = ?", arrayOf(id.toString())).firstOrNull()

    /** Open tasks, not counting epics themselves. */
    fun openTasks(): List<Task> = tasks("done = 0 AND is_epic = 0 AND is_section = 0")

    /** Every task and epic, done or not. */
    fun allTasks(): List<Task> = tasks()

    fun epics(): List<Task> = tasks("is_epic = 1")

    fun epicEvents(epicId: Long): List<OwnEvent> =
        readableDatabase.query("events", null, "epic_id = ?", arrayOf(epicId.toString()), null, null, "start").use { c ->
            buildList { while (c.moveToNext()) add(c.toEvent()) }
        }

    /** Done tasks, newest first. */
    fun doneTasks(limit: Int = 50): List<Task> =
        readableDatabase.query("tasks", null, "done = 1 AND is_epic = 0", null, null, null, "done_at DESC", limit.toString()).use { c ->
            buildList { while (c.moveToNext()) add(c.toTask()) }
        }

    /** Saves [task]; with [reinsert], puts a deleted task back under its old id (for Undo). */
    fun save(task: Task, reinsert: Boolean = false): Long {
        val v = ContentValues().apply {
            put("title", task.title)
            put("notes", task.notes)
            put("due_day", task.dueDay)
            put("due_minute", task.dueMinute)
            put("repeat", task.repeat.name)
            put("important", if (task.important) 1 else 0)
            put("done", if (task.done) 1 else 0)
            put("done_at", task.doneAt)
            put("created_at", task.createdAt)
            put("updated_at", task.updatedAt)
            put("nudges", task.nudges)
            put("last_nudge_at", task.lastNudgeAt)
            put("snoozed_until", task.snoozedUntil)
            put("parent_id", task.parentId)
            put("is_epic", if (task.isEpic) 1 else 0)
            put("place", task.place)
            put("budget_on", task.budgetOn?.let { if (it) 1 else 0 })
            put("planned", task.planned)
            put("spent", task.spent)
            put("paid", if (task.paid) 1 else 0)
            put("rel_days", task.relDays)
            put("is_expect", if (task.isExpect) 1 else 0)
            put("contact_name", task.contactName)
            put("contact_phones", task.contactPhones)
            put("followup_id", task.followupId)
            put("is_section", if (task.isSection) 1 else 0)
            put("repeat_every", task.repeatEvery)
            put("repeat_days", task.repeatDays)
            put("color", task.color)
        }
        if (reinsert) {
            v.put("id", task.id)
            return writableDatabase.insertWithOnConflict("tasks", null, v, SQLiteDatabase.CONFLICT_REPLACE)
        }
        return if (task.id == 0L) {
            writableDatabase.insert("tasks", null, v)
        } else {
            writableDatabase.update("tasks", v, "id = ?", arrayOf(task.id.toString()))
            task.id
        }
    }

    fun deleteTask(id: Long) {
        writableDatabase.delete("tasks", "id = ?", arrayOf(id.toString()))
    }

    // ---- Expenses ----

    fun expenses(epicId: Long? = null): List<Expense> =
        readableDatabase.query(
            "expenses", null, if (epicId != null) "epic_id = ?" else null, epicId?.let { arrayOf(it.toString()) },
            null, null, "day DESC, id DESC",
        ).use { c -> buildList { while (c.moveToNext()) add(c.toExpense()) } }

    fun save(e: Expense): Long {
        val v = ContentValues().apply {
            put("epic_id", e.epicId)
            put("parent_id", e.parentId)
            put("title", e.title)
            put("amount", e.amount)
            put("day", e.day)
            put("paid", if (e.paid) 1 else 0)
            put("notes", e.notes)
            put("created_at", e.createdAt)
        }
        return if (e.id == 0L) writableDatabase.insert("expenses", null, v) else {
            writableDatabase.update("expenses", v, "id = ?", arrayOf(e.id.toString()))
            e.id
        }
    }

    fun deleteExpense(id: Long) {
        writableDatabase.delete("expenses", "id = ?", arrayOf(id.toString()))
    }

    /** When a section or task goes, its expenses stay with the epic, unfiled. */
    fun unfileExpenses(parentId: Long) {
        writableDatabase.update("expenses", ContentValues().apply { putNull("parent_id") }, "parent_id = ?", arrayOf(parentId.toString()))
    }

    fun deleteEpicExpenses(epicId: Long) {
        writableDatabase.delete("expenses", "epic_id = ?", arrayOf(epicId.toString()))
    }

    private fun Cursor.toExpense() = Expense(
        id = long("id")!!,
        epicId = long("epic_id") ?: 0L,
        parentId = long("parent_id"),
        title = str("title"),
        amount = long("amount") ?: 0L,
        day = long("day") ?: 0L,
        paid = long("paid") == 1L,
        notes = str("notes"),
        createdAt = long("created_at") ?: 0L,
    )

    /** Runs [block] in one transaction. */
    fun <T> tx(block: () -> T): T {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val r = block()
            db.setTransactionSuccessful()
            return r
        } finally {
            db.endTransaction()
        }
    }

    private fun Cursor.toTask() = Task(
        id = long("id")!!,
        title = str("title"),
        notes = str("notes"),
        dueDay = long("due_day"),
        dueMinute = long("due_minute")?.toInt(),
        repeat = runCatching { Repeat.valueOf(str("repeat")) }.getOrDefault(Repeat.NONE),
        important = long("important") == 1L,
        done = long("done") == 1L,
        doneAt = long("done_at"),
        createdAt = long("created_at") ?: 0L,
        updatedAt = long("updated_at") ?: 0L,
        nudges = long("nudges")?.toInt() ?: 0,
        lastNudgeAt = long("last_nudge_at"),
        snoozedUntil = long("snoozed_until"),
        parentId = long("parent_id"),
        isEpic = long("is_epic") == 1L,
        place = str("place"),
        budgetOn = long("budget_on")?.let { it == 1L },
        planned = long("planned"),
        spent = long("spent"),
        paid = long("paid") == 1L,
        relDays = long("rel_days")?.toInt(),
        isExpect = long("is_expect") == 1L,
        contactName = str("contact_name"),
        contactPhones = str("contact_phones"),
        followupId = long("followup_id"),
        isSection = long("is_section") == 1L,
        repeatEvery = (long("repeat_every") ?: 1L).toInt().coerceAtLeast(1),
        repeatDays = (long("repeat_days") ?: 0L).toInt(),
        color = long("color")?.toInt(),
    )

    // ---- Events ----

    /** Events that overlap [from, to). */
    fun events(from: Long, to: Long): List<OwnEvent> =
        readableDatabase.query(
            "events", null, "start < ? AND \"end\" > ?", arrayOf(to.toString(), from.toString()),
            null, null, "start",
        ).use { c -> buildList { while (c.moveToNext()) add(c.toEvent()) } }

    fun event(id: Long): OwnEvent? =
        readableDatabase.query("events", null, "id = ?", arrayOf(id.toString()), null, null, null).use { c ->
            if (c.moveToFirst()) c.toEvent() else null
        }

    fun save(event: OwnEvent): Long {
        val v = ContentValues().apply {
            put("title", event.title)
            put("location", event.location)
            put("notes", event.notes)
            put("start", event.start)
            put("\"end\"", event.end)
            put("all_day", if (event.allDay) 1 else 0)
            put("remind_minutes", event.remindMinutes)
            put("epic_id", event.epicId)
        }
        return if (event.id == 0L) {
            writableDatabase.insert("events", null, v)
        } else {
            writableDatabase.update("events", v, "id = ?", arrayOf(event.id.toString()))
            event.id
        }
    }

    fun deleteEvent(id: Long) {
        writableDatabase.delete("events", "id = ?", arrayOf(id.toString()))
    }

    private fun Cursor.toEvent() = OwnEvent(
        id = long("id")!!,
        title = str("title"),
        location = str("location"),
        notes = str("notes"),
        start = long("start") ?: 0L,
        end = long("end") ?: 0L,
        allDay = long("all_day") == 1L,
        remindMinutes = long("remind_minutes")?.toInt() ?: -1,
        epicId = long("epic_id"),
    )

    private fun Cursor.long(col: String): Long? {
        val i = getColumnIndexOrThrow(col)
        return if (isNull(i)) null else getLong(i)
    }

    private fun Cursor.str(col: String): String {
        val i = getColumnIndexOrThrow(col)
        return if (isNull(i)) "" else getString(i)
    }
}
