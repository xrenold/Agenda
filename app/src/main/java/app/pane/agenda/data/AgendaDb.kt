package app.pane.agenda.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Tasks and Agenda's own events, in one small SQLite file. */
class AgendaDb(context: Context) : SQLiteOpenHelper(context, "agenda.db", null, 1) {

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
                snoozed_until INTEGER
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
                remind_minutes INTEGER NOT NULL DEFAULT 10
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    // ---- Tasks ----

    fun tasks(where: String? = null, args: Array<String>? = null): List<Task> =
        readableDatabase.query("tasks", null, where, args, null, null, "id").use { c ->
            buildList { while (c.moveToNext()) add(c.toTask()) }
        }

    fun task(id: Long): Task? = tasks("id = ?", arrayOf(id.toString())).firstOrNull()

    fun openTasks(): List<Task> = tasks("done = 0")

    /** Done tasks, newest first. */
    fun doneTasks(limit: Int = 50): List<Task> =
        readableDatabase.query("tasks", null, "done = 1", null, null, null, "done_at DESC", limit.toString()).use { c ->
            buildList { while (c.moveToNext()) add(c.toTask()) }
        }

    fun save(task: Task): Long {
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
