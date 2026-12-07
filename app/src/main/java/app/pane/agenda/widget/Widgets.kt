package app.pane.agenda.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import app.pane.agenda.MainActivity
import app.pane.agenda.QuickAddActivity
import app.pane.agenda.R
import app.pane.agenda.data.Agenda
import app.pane.agenda.data.AgendaItem
import app.pane.agenda.data.Repeat
import app.pane.agenda.data.Task
import app.pane.agenda.data.Tree
import app.pane.agenda.remind.ActionReceiver
import app.pane.agenda.remind.CalendarWatch
import app.pane.agenda.remind.Notifier
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.Executors

/** Today's agenda: events and tasks, with tick boxes. */
class AgendaWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = Widgets.refresh(context)
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        Widgets.refresh(context)
    override fun onEnabled(context: Context) = CalendarWatch.start(context)
}

/** Open tasks, most urgent first. */
class TasksWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = Widgets.refresh(context)
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        Widgets.refresh(context)
    override fun onEnabled(context: Context) = CalendarWatch.start(context)
}

/**
 * Draws Agenda's widgets: compact dark Material You cards with a small header (icon, title, a
 * detail), then rows sized to fit the space, so even a 2×2 tile shows a real list.
 */
object Widgets {
    private val worker = Executors.newSingleThreadExecutor()
    val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    val DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d", Locale.getDefault())

    // Sizes in dp, matching the layouts.
    private const val PAD_V = 20f
    private const val HEADER = 30f
    private const val ROW = 28f

    fun refresh(context: Context) {
        val app = context.applicationContext
        worker.execute { runCatching { refreshNow(app) } }
    }

    fun refreshNow(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        runCatching { MoreWidgets.refreshAll(context, manager) }
        val agendaIds = manager.getAppWidgetIds(ComponentName(context, AgendaWidget::class.java))
        val taskIds = manager.getAppWidgetIds(ComponentName(context, TasksWidget::class.java))
        if (agendaIds.isEmpty() && taskIds.isEmpty()) return
        val agenda = Agenda.get(context)
        val today = LocalDate.now()
        val now = System.currentTimeMillis()
        val tree = agenda.tree()

        if (agendaIds.isNotEmpty()) {
            val todays = agenda.agenda(today, today)
                .filterNot { it is AgendaItem.EventItem && !it.allDay && it.end <= now }
                .filterNot { it is AgendaItem.TaskItem && (it.task.done || it.task.isExpect) }
            val tomorrows = agenda.agenda(today.plusDays(1), today.plusDays(1), includeOverdue = false)
                .filterNot { it is AgendaItem.TaskItem && it.task.isExpect }
            agendaIds.forEach { id ->
                manager.updateAppWidget(id, responsive(manager, id) { w, h -> agendaCard(context, w, h, todays, tomorrows, tree) })
            }
        }
        if (taskIds.isNotEmpty()) {
            val tasks = agenda.openTasksSorted().filter { !it.isExpect }
            taskIds.forEach { id ->
                manager.updateAppWidget(id, responsive(manager, id) { w, h -> tasksCard(context, w, h, tasks, tree) })
            }
        }
    }

    /** One layout per size the launcher may show the widget at. */
    internal fun responsive(manager: AppWidgetManager, id: Int, build: (Float, Float) -> RemoteViews): RemoteViews {
        val options = manager.getAppWidgetOptions(id)
        @Suppress("DEPRECATION")
        val sizes: List<SizeF> = options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
            ?.filter { it.width > 0 && it.height > 0 }
            ?.distinct()
            .orEmpty()
        if (sizes.isEmpty()) {
            val w = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 250).toFloat().coerceAtLeast(80f)
            val h = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 110).toFloat().coerceAtLeast(80f)
            return build(w, h)
        }
        if (sizes.size == 1) return build(sizes[0].width, sizes[0].height)
        return RemoteViews(sizes.associateWith { build(it.width, it.height) })
    }

    /** How many 28dp rows fit under the header (and [extra] dp of other content). */
    internal fun rowsThatFit(h: Float, extra: Float = 0f): Int = ((h - PAD_V - HEADER - extra) / ROW).toInt().coerceAtLeast(1)

    internal fun isNarrow(w: Float) = w < 200f

    // ---- Intents ----

    internal fun openApp(context: Context, page: Int, taskId: Long? = null, epicId: Long? = null): PendingIntent {
        val i = Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_PAGE, page)
            .setData(Uri.parse("agenda://open/$page/${taskId ?: 0}/${epicId ?: 0}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (taskId != null) i.putExtra(MainActivity.EXTRA_TASK, taskId)
        if (epicId != null) i.putExtra(MainActivity.EXTRA_EPIC, epicId)
        return PendingIntent.getActivity(context, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    internal fun quickAdd(context: Context, asEvent: Boolean): PendingIntent {
        val i = Intent(context, QuickAddActivity::class.java)
            .putExtra(QuickAddActivity.EXTRA_EVENT, asEvent)
            .setData(Uri.parse("agenda://add/$asEvent"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(context, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    // ---- Building blocks ----

    /** The card's header: icon, title, a detail, and an optional "+". */
    internal fun header(v: RemoteViews, icon: Int, title: String, meta: String, add: PendingIntent? = null) {
        v.setImageViewResource(R.id.h_icon, icon)
        v.setTextViewText(R.id.h_title, title)
        v.setTextViewText(R.id.h_meta, meta)
        v.setViewVisibility(R.id.h_add, if (add != null) View.VISIBLE else View.GONE)
        if (add != null) v.setOnClickPendingIntent(R.id.h_add, add)
    }

    internal fun label(context: Context, text: String) =
        RemoteViews(context.packageName, R.layout.w_row_label).apply { setTextViewText(R.id.label, text) }

    /** A task row: circle (or hourglass), title, a late pill or its due label. */
    internal fun taskRow(context: Context, t: Task, today: LocalDate, tree: Tree?, showPath: Boolean = false): RemoteViews =
        RemoteViews(context.packageName, R.layout.w_row_task).apply {
            val late = t.isOverdue()
            setImageViewResource(
                R.id.check,
                when {
                    t.isExpect -> R.drawable.ic_w_hourglass_row
                    late -> R.drawable.ic_w_circle_late
                    else -> R.drawable.ic_w_circle
                },
            )
            val path = if (showPath && tree != null) tree.pathLabel(t) else ""
            setTextViewText(R.id.title, if (t.important) "${t.title} !" else t.title)
            setViewVisibility(R.id.late, if (late) View.VISIBLE else View.GONE)
            if (late) setTextViewText(R.id.late, lateLabel(t, today))
            setTextViewText(R.id.meta, if (late) "" else listOf(dueLabel(t, today), path).filter { it.isNotEmpty() }.joinToString(" · "))
            setViewVisibility(R.id.meta, if (late) View.GONE else View.VISIBLE)
            setOnClickPendingIntent(
                R.id.check,
                ActionReceiver.pending(context, if (t.isExpect) ActionReceiver.RECEIVED else ActionReceiver.TOGGLE, t.id),
            )
            setOnClickPendingIntent(R.id.title, openApp(context, 1, t.id))
        }

    internal fun eventRow(context: Context, e: AgendaItem.EventItem, zone: ZoneId): RemoteViews =
        RemoteViews(context.packageName, R.layout.w_row_event).apply {
            setTextViewText(R.id.time, if (e.allDay) "all day" else Instant.ofEpochMilli(e.start).atZone(zone).format(TIME))
            setTextViewText(R.id.title, e.title)
            setTextViewText(R.id.meta, e.location)
            setViewVisibility(R.id.meta, if (e.location.isBlank()) View.GONE else View.VISIBLE)
            val tap = if (e.calendarEventId != null) {
                Notifier.openCalendarEvent(context, e.calendarEventId, e.start, e.end)
            } else {
                openApp(context, 0)
            }
            setOnClickPendingIntent(R.id.title, tap)
        }

    internal fun rowFor(context: Context, item: AgendaItem, zone: ZoneId, tree: Tree?): RemoteViews = when (item) {
        is AgendaItem.TaskItem -> taskRow(context, item.task, LocalDate.now(), tree)
        is AgendaItem.EventItem -> eventRow(context, item, zone)
    }

    /** Fills the rows container: as many as fit, then "+N more". Returns how many rows it used. */
    internal fun fill(v: RemoteViews, context: Context, room: Int, rows: List<() -> RemoteViews>, more: (Int) -> String = { "+$it more" }): Int {
        v.removeAllViews(R.id.rows)
        val shown = if (rows.size > room) (room - 1).coerceAtLeast(0) else rows.size
        rows.take(shown).forEach { v.addView(R.id.rows, it()) }
        if (rows.size > shown) v.addView(R.id.rows, label(context, more(rows.size - shown)))
        return shown + if (rows.size > shown) 1 else 0
    }

    internal fun titleOf(i: AgendaItem) = when (i) {
        is AgendaItem.TaskItem -> i.task.title
        is AgendaItem.EventItem -> i.title
    }

    internal fun metaOf(i: AgendaItem, zone: ZoneId, today: LocalDate): String = when (i) {
        is AgendaItem.TaskItem -> if (i.task.isOverdue()) lateLabel(i.task, today) else dueLabel(i.task, today)
        is AgendaItem.EventItem -> (if (i.allDay) "all day" else Instant.ofEpochMilli(i.start).atZone(zone).format(TIME)) +
            (if (i.location.isNotBlank()) " · ${i.location}" else "")
    }

    // ---- Agenda card ----

    private fun agendaCard(
        context: Context, w: Float, h: Float,
        todays: List<AgendaItem>, tomorrows: List<AgendaItem>, tree: Tree,
    ): RemoteViews {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now()
        val v = RemoteViews(context.packageName, R.layout.w_list)
        v.setOnClickPendingIntent(R.id.root, openApp(context, 0))
        header(v, R.drawable.ic_w_calendar, "Today", today.format(DAY), quickAdd(context, false))
        val room = rowsThatFit(h)
        val used = fill(v, context, room, todays.map { item -> { rowFor(context, item, zone, tree) } }, { "+$it more today" })
        // Room left: a look at tomorrow, then things that can be done any day.
        var left = room - used
        if (left >= 2 && tomorrows.isNotEmpty()) {
            v.addView(R.id.rows, label(context, "TOMORROW"))
            val n = tomorrows.take(left - 1)
            n.forEach { v.addView(R.id.rows, rowFor(context, it, zone, tree)) }
            left -= n.size + 1
        }
        val anyDay = tree.someday()
        if (left >= 2 && anyDay.isNotEmpty()) {
            v.addView(R.id.rows, label(context, "ANY DAY"))
            anyDay.take(left - 1).forEach { v.addView(R.id.rows, taskRow(context, it, today, tree)) }
        }
        v.setViewVisibility(R.id.empty, if (todays.isEmpty() && tomorrows.isEmpty() && anyDay.isEmpty()) View.VISIBLE else View.GONE)
        v.setTextViewText(R.id.empty, "Nothing planned. Tap + to add.")
        return v
    }

    // ---- Tasks card ----

    private fun tasksCard(context: Context, w: Float, h: Float, tasks: List<Task>, tree: Tree): RemoteViews {
        val today = LocalDate.now()
        val v = RemoteViews(context.packageName, R.layout.w_list)
        v.setOnClickPendingIntent(R.id.root, openApp(context, 1))
        val overdue = tasks.count { it.isOverdue() }
        header(
            v, R.drawable.ic_w_tasks, "Tasks",
            if (tasks.isEmpty()) "" else if (overdue > 0) "${tasks.size} · $overdue late" else "${tasks.size} open",
            quickAdd(context, false),
        )
        fill(v, context, rowsThatFit(h), tasks.map { t -> { taskRow(context, t, today, tree, showPath = !isNarrow(w)) } })
        v.setViewVisibility(R.id.empty, if (tasks.isEmpty()) View.VISIBLE else View.GONE)
        v.setTextViewText(R.id.empty, "All clear. Tap + to add a task.")
        return v
    }

    // ---- Labels ----

    /** "17:30", "tmrw", "fri", "12 dec", with a ↻ for repeating tasks. */
    fun dueLabel(t: Task, today: LocalDate): String {
        val d = t.dueDate ?: return ""
        val time = t.dueTime?.format(TIME)
        val day = when {
            d == today -> time ?: "today"
            d == today.plusDays(1) -> "tmrw" + (time?.let { " $it" } ?: "")
            d.isAfter(today) && d.isBefore(today.plusDays(7)) -> d.format(DateTimeFormatter.ofPattern("EEE", Locale.getDefault())).lowercase() + (time?.let { " $it" } ?: "")
            else -> d.format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())).lowercase()
        }
        return if (t.repeat != Repeat.NONE) "↻ $day" else day
    }

    fun lateLabel(t: Task, today: LocalDate): String {
        val d = t.dueDate ?: return ""
        val days = today.toEpochDay() - d.toEpochDay()
        return when {
            days <= 0 -> "late"
            days == 1L -> "yesterday"
            else -> "${days}d late"
        }
    }
}
