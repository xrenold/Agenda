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
 * Draws the widgets.
 *
 * Built to sit on Pane as tiles: the card is `@android:id/background` (Pane drops it and draws the
 * tile), every colour is a Material You system colour (Pane recolours those from the tile's own
 * colour), text is Selawik, and the layout follows the tile: a live-tile face on medium tiles,
 * a list on wide and large ones. On other launchers they're ordinary Monet cards.
 */
object Widgets {
    private val worker = Executors.newSingleThreadExecutor()
    internal val TIME = DateTimeFormatter.ofPattern("HH:mm")
    internal val DAY = DateTimeFormatter.ofPattern("EEE d", Locale.getDefault())

    private const val HEADER_DP = 44f
    private const val ROW_DP = 30f
    private const val LABEL_DP = 22f

    fun refresh(context: Context) {
        val app = context.applicationContext
        worker.execute { runCatching { refreshNow(app) } }
    }

    fun refreshNow(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val agendaIds = manager.getAppWidgetIds(ComponentName(context, AgendaWidget::class.java))
        val taskIds = manager.getAppWidgetIds(ComponentName(context, TasksWidget::class.java))
        runCatching { MoreWidgets.refreshAll(context, manager) }
        if (agendaIds.isEmpty() && taskIds.isEmpty()) return
        val agenda = Agenda.get(context)
        val today = LocalDate.now()
        val now = System.currentTimeMillis()

        if (agendaIds.isNotEmpty()) {
            // Today's, minus events that are over; then tomorrow's.
            val todays = agenda.agenda(today, today).filterNot { it is AgendaItem.EventItem && !it.allDay && it.end <= now }
            val tomorrows = agenda.agenda(today.plusDays(1), today.plusDays(1), includeOverdue = false)
            agendaIds.forEach { id ->
                val views = responsive(manager, id) { w, h -> agendaViews(context, w, h, todays, tomorrows) }
                manager.updateAppWidget(id, views)
            }
        }
        if (taskIds.isNotEmpty()) {
            val tasks = agenda.openTasksSorted()
            taskIds.forEach { id ->
                val views = responsive(manager, id) { w, h -> taskViews(context, w, h, tasks) }
                manager.updateAppWidget(id, views)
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

    internal fun isFace(w: Float) = w < 240f

    internal fun rowsThatFit(h: Float): Int = ((h - HEADER_DP - 16f) / ROW_DP).toInt().coerceAtLeast(1)

    // ---- Intents ----

    internal fun openApp(context: Context, page: Int, taskId: Long? = null, epicId: Long? = null): PendingIntent {
        val i = Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_PAGE, page)
            .setData(Uri.parse("agenda://open/$page/${taskId ?: 0}/${epicId ?: 0}"))
        if (epicId != null) i.putExtra(MainActivity.EXTRA_EPIC, epicId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (taskId != null) i.putExtra(MainActivity.EXTRA_TASK, taskId)
        return PendingIntent.getActivity(context, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    internal fun quickAdd(context: Context, asEvent: Boolean): PendingIntent {
        val i = Intent(context, QuickAddActivity::class.java)
            .putExtra(QuickAddActivity.EXTRA_EVENT, asEvent)
            .setData(Uri.parse("agenda://add/$asEvent"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(context, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    // ---- Agenda widget ----

    private fun agendaViews(
        context: Context, w: Float, h: Float,
        todays: List<AgendaItem>, tomorrows: List<AgendaItem>,
    ): RemoteViews {
        val zone = ZoneId.systemDefault()
        if (isFace(w)) {
            val v = RemoteViews(context.packageName, R.layout.widget_face)
            v.setOnClickPendingIntent(R.id.root, openApp(context, 0))
            // Next up: the next timed event, else the first task, else tomorrow's first thing.
            val next = todays.firstOrNull { it is AgendaItem.EventItem && !it.allDay }
                ?: todays.firstOrNull()
                ?: tomorrows.firstOrNull()
            if (next == null) {
                v.setTextViewText(R.id.face_text, "Nothing planned")
                v.setTextViewText(R.id.face_meta, "")
            } else {
                v.setTextViewText(R.id.face_text, titleOf(next))
                v.setTextViewText(R.id.face_meta, metaOf(next, zone, LocalDate.now()))
            }
            v.setViewVisibility(R.id.face_text, if (h < 100f) View.GONE else View.VISIBLE)
            v.setViewVisibility(R.id.face_meta, if (h < 130f) View.GONE else View.VISIBLE)
            v.setTextViewText(R.id.face_label, LocalDate.now().format(DAY).lowercase())
            v.setTextViewText(R.id.face_count, if (todays.isEmpty()) "" else todays.size.toString())
            return v
        }

        val v = RemoteViews(context.packageName, R.layout.widget_list)
        v.setOnClickPendingIntent(R.id.root, openApp(context, 0))
        v.setOnClickPendingIntent(R.id.add, quickAdd(context, false))
        v.setTextViewText(R.id.title, "today")
        v.setTextViewText(R.id.subtitle, LocalDate.now().format(DAY).lowercase())
        v.removeAllViews(R.id.rows)

        var room = rowsThatFit(h)
        val shown = todays.take(if (todays.size > room) room - 1 else room)
        shown.forEach { v.addView(R.id.rows, rowFor(context, it, zone)) }
        room -= shown.size
        val hidden = todays.size - shown.size
        if (hidden > 0) {
            v.addView(R.id.rows, label(context, "+$hidden more today"))
            room = 0
        }
        // Room left: a peek at tomorrow.
        if (room >= 2 && tomorrows.isNotEmpty()) {
            v.addView(R.id.rows, label(context, "tomorrow"))
            tomorrows.take(room - 1).forEach { v.addView(R.id.rows, rowFor(context, it, zone)) }
        }
        val empty = todays.isEmpty()
        v.setViewVisibility(R.id.empty, if (empty && tomorrows.isEmpty()) View.VISIBLE else View.GONE)
        v.setTextViewText(R.id.empty, "Nothing left for today. Tap + to add something.")
        return v
    }

    // ---- Tasks widget ----

    private fun taskViews(context: Context, w: Float, h: Float, tasks: List<Task>): RemoteViews {
        val today = LocalDate.now()
        if (isFace(w)) {
            val v = RemoteViews(context.packageName, R.layout.widget_face)
            v.setOnClickPendingIntent(R.id.root, openApp(context, 1))
            val first = tasks.firstOrNull()
            v.setTextViewText(R.id.face_text, first?.title ?: "All clear")
            v.setTextViewText(R.id.face_meta, first?.let { dueLabel(it, today) } ?: "")
            v.setViewVisibility(R.id.face_text, if (h < 100f) View.GONE else View.VISIBLE)
            v.setViewVisibility(R.id.face_meta, if (h < 130f) View.GONE else View.VISIBLE)
            v.setTextViewText(R.id.face_label, "tasks")
            // The count that matters: what's due by today.
            val urgent = tasks.count { (it.dueDay ?: Long.MAX_VALUE) <= today.toEpochDay() }
            v.setTextViewText(R.id.face_count, if (urgent > 0) urgent.toString() else "")
            return v
        }

        val v = RemoteViews(context.packageName, R.layout.widget_list)
        v.setOnClickPendingIntent(R.id.root, openApp(context, 1))
        v.setOnClickPendingIntent(R.id.add, quickAdd(context, false))
        v.setTextViewText(R.id.title, "tasks")
        v.setTextViewText(R.id.subtitle, if (tasks.isEmpty()) "" else tasks.size.toString())
        v.removeAllViews(R.id.rows)
        val room = rowsThatFit(h)
        val shown = tasks.take(if (tasks.size > room) room - 1 else room)
        shown.forEach { v.addView(R.id.rows, taskRow(context, it, today)) }
        if (tasks.size > shown.size) v.addView(R.id.rows, label(context, "+${tasks.size - shown.size} more"))
        v.setViewVisibility(R.id.empty, if (tasks.isEmpty()) View.VISIBLE else View.GONE)
        v.setTextViewText(R.id.empty, "All clear. Tap + to add a task.")
        return v
    }

    // ---- Rows ----

    internal fun label(context: Context, text: String) =
        RemoteViews(context.packageName, R.layout.widget_row_label).apply { setTextViewText(R.id.label, text) }

    internal fun rowFor(context: Context, item: AgendaItem, zone: ZoneId): RemoteViews = when (item) {
        is AgendaItem.TaskItem -> taskRow(context, item.task, LocalDate.now())
        is AgendaItem.EventItem -> RemoteViews(context.packageName, R.layout.widget_row_event).apply {
            setTextViewText(R.id.row_time, if (item.allDay) "all day" else Instant.ofEpochMilli(item.start).atZone(zone).format(TIME))
            setTextViewText(R.id.row_title, item.title)
            setTextViewText(R.id.row_meta, item.location)
            setViewVisibility(R.id.row_meta, if (item.location.isBlank()) View.GONE else View.VISIBLE)
            val tap = if (item.calendarEventId != null) {
                Notifier.openCalendarEvent(context, item.calendarEventId, item.start, item.end)
            } else {
                openApp(context, 0)
            }
            setOnClickPendingIntent(R.id.row_title, tap)
        }
    }

    internal fun taskRow(context: Context, t: Task, today: LocalDate): RemoteViews =
        RemoteViews(context.packageName, R.layout.widget_row_task).apply {
            setTextViewText(R.id.row_title, if (t.important) "${t.title} !" else t.title)
            val late = t.isOverdue()
            setViewVisibility(R.id.row_late, if (late) View.VISIBLE else View.GONE)
            if (late) setTextViewText(R.id.row_late, lateLabel(t, today))
            setTextViewText(R.id.row_meta, if (late) "" else dueLabel(t, today))
            setOnClickPendingIntent(R.id.check, ActionReceiver.pending(context, ActionReceiver.TOGGLE, t.id))
            setOnClickPendingIntent(R.id.row_title, openApp(context, 1, t.id))
        }

    internal fun titleOf(i: AgendaItem) = when (i) {
        is AgendaItem.TaskItem -> i.task.title
        is AgendaItem.EventItem -> i.title
    }

    internal fun metaOf(i: AgendaItem, zone: ZoneId, today: LocalDate): String = when (i) {
        is AgendaItem.TaskItem -> if (i.task.isOverdue()) lateLabel(i.task, today) else dueLabel(i.task, today)
        is AgendaItem.EventItem -> {
            val dayPart = if (i.day == today) "" else "tomorrow "
            if (i.allDay) "${dayPart}all day" else dayPart + Instant.ofEpochMilli(i.start).atZone(zone).format(TIME) +
                (if (i.location.isNotBlank()) " · ${i.location}" else "")
        }
    }

    /** "17:30", "tomorrow", "fri", "12 dec", with a ↻ for repeating tasks. */
    fun dueLabel(t: Task, today: LocalDate): String {
        val d = t.dueDate ?: return ""
        val time = t.dueTime?.format(TIME)
        val day = when {
            d == today -> time ?: "today"
            d == today.plusDays(1) -> "tomorrow" + (time?.let { " $it" } ?: "")
            d.isBefore(today.plusDays(7)) -> d.format(DateTimeFormatter.ofPattern("EEE", Locale.getDefault())).lowercase() + (time?.let { " $it" } ?: "")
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
