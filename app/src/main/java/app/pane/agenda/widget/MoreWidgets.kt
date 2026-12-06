package app.pane.agenda.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import app.pane.agenda.R
import app.pane.agenda.data.Agenda
import app.pane.agenda.data.AgendaItem
import app.pane.agenda.data.Task
import app.pane.agenda.data.Tree
import app.pane.agenda.data.rupeesShort
import app.pane.agenda.remind.ActionReceiver
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Common to all the extra widgets: redraw on update and on resize. */
abstract class AgendaWidgetBase : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = Widgets.refresh(context)
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        Widgets.refresh(context)
}

class CountdownWidget : AgendaWidgetBase()
class BudgetWidget : AgendaWidgetBase()
class NextUpWidget : AgendaWidgetBase()
class DayWidget : AgendaWidgetBase()
class WaitingWidget : AgendaWidgetBase()
class OneThingWidget : AgendaWidgetBase()
class OverdueWidget : AgendaWidgetBase()
class WeekWidget : AgendaWidgetBase()
class TomorrowWidget : AgendaWidgetBase()

/**
 * The tile widgets beyond the agenda and task lists. Same rules as [Widgets]: the card is
 * `@android:id/background`, colours are Material You system colours (Pane repaints them to the
 * tile), type is Selawik, and the layout follows the tile's size.
 */
object MoreWidgets {

    /** What the widgets show, read once per refresh. */
    private class Snap(val context: Context) {
        val agenda = Agenda.get(context)
        val zone: ZoneId = ZoneId.systemDefault()
        val today: LocalDate = LocalDate.now()
        val now = System.currentTimeMillis()
        val tree: Tree by lazy { agenda.tree() }
        val todays: List<AgendaItem> by lazy {
            agenda.agenda(today, today).filterNot { it is AgendaItem.EventItem && !it.allDay && it.end <= now }
        }
        val tomorrows: List<AgendaItem> by lazy { agenda.agenda(today.plusDays(1), today.plusDays(1), includeOverdue = false) }
        val week: List<AgendaItem> by lazy { agenda.agenda(today, today.plusDays(6), includeOverdue = false) }
        val open: List<Task> by lazy { agenda.openTasksSorted().filter { !it.isExpect } }
        val overdue: List<Task> by lazy { open.filter { it.isOverdue() } }
        val waits: List<Task> by lazy {
            tree.all.filter { it.isExpect && !it.done }.sortedWith(compareBy({ it.dueDay ?: Long.MAX_VALUE }, { it.dueMinute ?: 1440 }))
        }
        val epics: List<Task> by lazy {
            tree.all.filter { it.isEpic && !it.done && (it.dueDay ?: Long.MAX_VALUE) >= today.toEpochDay() }.sortedBy { it.dueDay }
        }
        val eveningMode: Boolean get() = LocalTime.now().let { it.hour * 60 + it.minute } >= agenda.prefs.eveningMinute
    }

    private val builders: List<Pair<Class<*>, (Snap, Float, Float) -> RemoteViews>> = listOf(
        CountdownWidget::class.java to { s, w, h -> countdown(s, w, h) },
        BudgetWidget::class.java to { s, w, h -> budget(s, w, h) },
        NextUpWidget::class.java to { s, w, h -> nextUp(s, w, h) },
        WaitingWidget::class.java to { s, w, h -> waiting(s, w, h) },
        OneThingWidget::class.java to { s, w, h -> oneThing(s, w, h) },
        OverdueWidget::class.java to { s, w, h -> overdue(s, w, h) },
        WeekWidget::class.java to { s, w, h -> week(s, w, h) },
        TomorrowWidget::class.java to { s, w, h -> tomorrow(s, w, h) },
    )

    fun refreshAll(context: Context, manager: AppWidgetManager) {
        val snap = Snap(context)
        builders.forEach { (cls, build) ->
            manager.getAppWidgetIds(ComponentName(context, cls)).forEach { id ->
                runCatching { manager.updateAppWidget(id, Widgets.responsive(manager, id) { w, h -> build(snap, w, h) }) }
            }
        }
        // The timeline is a picture: draw it once, at the biggest size the tile is shown at.
        manager.getAppWidgetIds(ComponentName(context, DayWidget::class.java)).forEach { id ->
            runCatching {
                val (w, h) = largestSize(manager, id)
                manager.updateAppWidget(id, day(snap, w, h))
            }
        }
    }

    private fun largestSize(manager: AppWidgetManager, id: Int): Pair<Float, Float> {
        val o = manager.getAppWidgetOptions(id)
        @Suppress("DEPRECATION")
        val sizes = o.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES).orEmpty()
        val big = sizes.maxByOrNull { it.width * it.height }
        return if (big != null) big.width to big.height else
            o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 360).toFloat() to o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 180).toFloat()
    }

    private fun pkg(s: Snap) = s.context.packageName
    private fun dateShort(d: LocalDate) = d.format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())).lowercase()

    // ---- Epic countdown ----

    private fun countdown(s: Snap, w: Float, h: Float): RemoteViews {
        val v = RemoteViews(pkg(s), R.layout.widget_countdown)
        val epic = s.epics.firstOrNull()
        if (epic == null) {
            v.setTextViewText(R.id.big, "")
            v.setTextViewText(R.id.big_unit, "No epic yet")
            v.setTextViewText(R.id.line1, "Plan something big: a wedding, a move, a trip")
            v.setViewVisibility(R.id.line2, View.GONE)
            v.setViewVisibility(R.id.ring_box, View.GONE)
            v.setTextViewText(R.id.label, "epics")
            v.setOnClickPendingIntent(R.id.root, Widgets.openApp(s.context, 0))
            return v
        }
        val days = ChronoUnit.DAYS.between(s.today, epic.dueDate)
        v.setTextViewText(R.id.big, if (days == 0L) "today" else days.toString())
        v.setTextViewText(R.id.big_unit, if (days == 0L) "" else if (days == 1L) "day to go" else "days to go")
        val (done, total) = s.tree.progress(epic.id)
        val pct = if (total == 0) 0 else done * 100 / total
        v.setProgressBar(R.id.ring, 100, pct, false)
        v.setTextViewText(R.id.ring_text, "$pct%")
        v.setViewVisibility(R.id.ring_box, if (w < 120f) View.GONE else View.VISIBLE)
        val slipping = s.tree.slipping(epic.id).size
        val week = s.tree.dueThisWeek(epic.id).size
        v.setTextViewText(
            R.id.line1,
            listOfNotNull(if (slipping > 0) "$slipping slipping" else "on track", if (week > 0) "$week this week" else null).joinToString(" · "),
        )
        val nextTask = s.tree.descendants(epic.id).filter { !it.done && it.dueDay != null && !s.tree.hasChildren(it.id) }
            .minWithOrNull(compareBy({ it.dueDay }, { it.dueMinute ?: 1440 }))
        v.setTextViewText(R.id.line2, nextTask?.let { "next: ${it.title} · ${dateShort(it.dueDate!!)}" } ?: "")
        v.setViewVisibility(R.id.line1, if (h < 150f) View.GONE else View.VISIBLE)
        v.setViewVisibility(R.id.line2, if (h < 150f || w < 240f || nextTask == null) View.GONE else View.VISIBLE)
        v.setTextViewText(R.id.label, epic.title.lowercase())
        v.setOnClickPendingIntent(R.id.root, Widgets.openApp(s.context, 0, epicId = epic.id))
        return v
    }

    // ---- Budget ----

    private fun budget(s: Snap, w: Float, h: Float): RemoteViews {
        val v = RemoteViews(pkg(s), R.layout.widget_budget)
        val epic = s.epics.firstOrNull { s.tree.budgetOn(it) }
        if (epic == null) {
            v.setTextViewText(R.id.big, "₹")
            v.setTextViewText(R.id.big_unit, "No epic is tracking a budget")
            v.setViewVisibility(R.id.bar, View.GONE)
            v.setTextViewText(R.id.line1, "Turn on Track budget for an epic")
            v.setTextViewText(R.id.label, "budget")
            v.setOnClickPendingIntent(R.id.root, Widgets.openApp(s.context, 0))
            return v
        }
        val m = s.tree.money(epic)
        v.setTextViewText(R.id.big, rupeesShort(m.spent))
        v.setTextViewText(R.id.big_unit, "of ${rupeesShort(m.planned)} spent")
        val prog = if (m.planned <= 0) 0 else (m.spent * 1000 / m.planned).toInt().coerceIn(0, 1000)
        v.setProgressBar(R.id.bar, 1000, prog, false)
        v.setProgressBar(R.id.bar_over, 1000, prog, false)
        v.setViewVisibility(R.id.bar, if (m.over) View.GONE else View.VISIBLE)
        v.setViewVisibility(R.id.bar_over, if (m.over) View.VISIBLE else View.GONE)
        v.setTextViewText(R.id.line1, if (m.over) "${rupeesShort(m.spent - m.planned)} over" else "${rupeesShort(m.planned - m.spent)} left")
        // The section most over budget, if any.
        val worst = s.tree.children(epic.id).filter { s.tree.budgetOn(it) }.map { it to s.tree.money(it) }
            .filter { it.second.over }.maxByOrNull { it.second.spent - it.second.planned }
        v.setViewVisibility(R.id.late, if (worst != null && h >= 150f) View.VISIBLE else View.GONE)
        worst?.let { (t, wm) -> v.setTextViewText(R.id.late, "${t.title} over by ${rupeesShort(wm.spent - wm.planned)}") }
        v.setTextViewText(R.id.label, "${epic.title.lowercase()} budget")
        v.setOnClickPendingIntent(R.id.root, Widgets.openApp(s.context, 0, epicId = epic.id))
        return v
    }

    // ---- Next up (flips between faces) ----

    private fun face(s: Snap, kicker: String, text: String, meta: String, label: String, count: String, page: Int, taskId: Long? = null): RemoteViews =
        RemoteViews(pkg(s), R.layout.widget_face_inner).apply {
            setTextViewText(R.id.face_kicker, kicker)
            setTextViewText(R.id.face_text, text)
            setTextViewText(R.id.face_meta, meta)
            setViewVisibility(R.id.face_meta, if (meta.isEmpty()) View.GONE else View.VISIBLE)
            setTextViewText(R.id.face_label, label)
            setTextViewText(R.id.face_count, count)
            setOnClickPendingIntent(R.id.root, Widgets.openApp(s.context, page, taskId))
        }

    private fun startsAt(i: AgendaItem): Long? = when (i) {
        is AgendaItem.TaskItem -> if (i.task.dueMinute != null) i.task.dueAt() else null
        is AgendaItem.EventItem -> if (i.allDay) null else i.start
    }

    private fun inWords(at: Long, now: Long, zone: ZoneId): String {
        val min = (at - now) / 60_000L
        return when {
            min <= 0 -> "now"
            min < 60 -> "in $min min"
            min < 180 -> "in ${min / 60} h ${min % 60} min"
            else -> Instant.ofEpochMilli(at).atZone(zone).format(Widgets.TIME)
        }
    }

    private fun nextUp(s: Snap, w: Float, h: Float): RemoteViews {
        val v = RemoteViews(pkg(s), R.layout.widget_flipper)
        v.removeAllViews(R.id.flipper)
        val remaining = s.todays.filter { it !is AgendaItem.TaskItem || (!it.task.done && !it.task.isExpect) }
        val next = remaining.firstOrNull { (startsAt(it) ?: 0L) > s.now } ?: remaining.firstOrNull()
        var faces = 0
        if (next != null) {
            val at = startsAt(next)
            val title = Widgets.titleOf(next)
            val meta = when (next) {
                is AgendaItem.EventItem -> next.location
                is AgendaItem.TaskItem -> s.tree.pathLabel(next.task)
            }
            v.addView(R.id.flipper, face(s, if (at != null) "NEXT · ${inWords(at, s.now, s.zone).uppercase()}" else "TODAY", title, meta, "next up", remaining.size.toString(), 0, (next as? AgendaItem.TaskItem)?.task?.id))
            faces++
        }
        if (s.overdue.isNotEmpty()) {
            val o = s.overdue.first()
            val more = s.overdue.size - 1
            v.addView(R.id.flipper, face(s, "OVERDUE · ${Widgets.lateLabel(o, s.today).uppercase()}", o.title, if (more > 0) "+$more more" else "", "overdue", s.overdue.size.toString(), 1, o.id))
            faces++
        }
        if (s.waits.isNotEmpty()) {
            val e = s.waits.first()
            v.addView(R.id.flipper, face(s, "WAITING ON", e.title, waitMeta(e, s), "waiting", s.waits.size.toString(), 1, e.id))
            faces++
        }
        if (faces == 0) {
            val t = s.tomorrows.firstOrNull()
            v.addView(R.id.flipper, face(s, "ALL CLEAR", "Nothing left today", t?.let { "tomorrow: " + Widgets.titleOf(it) } ?: "", "next up", "", 0))
        }
        return v
    }

    private fun waitMeta(e: Task, s: Snap): String {
        val d = e.dueDate ?: return ""
        val late = e.isOverdue()
        val time = e.dueTime?.format(Widgets.TIME)
        return when {
            late && d.isBefore(s.today) -> "expected " + Widgets.lateLabel(e, s.today).replace(" late", " ago")
            late -> "expected by $time"
            d == s.today -> if (time != null) "by $time" else "by today"
            d == s.today.plusDays(1) -> "by tomorrow"
            else -> "by " + dateShort(d)
        }
    }

    // ---- Waiting on ----

    private fun waiting(s: Snap, w: Float, h: Float): RemoteViews {
        if (Widgets.isFace(w)) {
            val v = RemoteViews(pkg(s), R.layout.widget_face)
            v.setOnClickPendingIntent(R.id.root, Widgets.openApp(s.context, 1))
            val e = s.waits.firstOrNull()
            v.setTextViewText(R.id.face_text, e?.title ?: "Nobody to wait on")
            v.setTextViewText(R.id.face_meta, e?.let { waitMeta(it, s) } ?: "")
            v.setViewVisibility(R.id.face_meta, if (h < 130f || e == null) View.GONE else View.VISIBLE)
            v.setTextViewText(R.id.face_label, "waiting on")
            v.setTextViewText(R.id.face_count, if (s.waits.isEmpty()) "" else s.waits.size.toString())
            return v
        }
        val v = RemoteViews(pkg(s), R.layout.widget_list)
        v.setOnClickPendingIntent(R.id.root, Widgets.openApp(s.context, 1))
        v.setTextViewText(R.id.title, "waiting on")
        v.setTextViewText(R.id.subtitle, if (s.waits.isEmpty()) "" else s.waits.size.toString())
        v.setOnClickPendingIntent(R.id.add, Widgets.quickAdd(s.context, false))
        v.removeAllViews(R.id.rows)
        val room = Widgets.rowsThatFit(h)
        val shown = s.waits.take(if (s.waits.size > room) room - 1 else room)
        shown.forEach { e ->
            val r = RemoteViews(pkg(s), R.layout.widget_row_wait)
            r.setTextViewText(R.id.row_title, e.title)
            val late = e.isOverdue()
            r.setViewVisibility(R.id.row_late, if (late) View.VISIBLE else View.GONE)
            r.setTextViewText(R.id.row_late, if (late) waitMeta(e, s).removePrefix("expected ") else "")
            r.setTextViewText(R.id.row_meta, if (late) "" else waitMeta(e, s))
            r.setOnClickPendingIntent(R.id.check, ActionReceiver.pending(s.context, ActionReceiver.RECEIVED, e.id))
            r.setOnClickPendingIntent(R.id.row_title, Widgets.openApp(s.context, 1, e.id))
            if (e.followupId != null) {
                r.setTextViewText(R.id.row_action, "followed up")
            } else {
                // Asks first: "Not yet" offers the follow-up in a notification.
                r.setOnClickPendingIntent(R.id.row_action, ActionReceiver.pending(s.context, ActionReceiver.NOT_YET, e.id))
            }
            v.addView(R.id.rows, r)
        }
        if (s.waits.size > shown.size) v.addView(R.id.rows, Widgets.label(s.context, "+${s.waits.size - shown.size} more"))
        v.setViewVisibility(R.id.empty, if (s.waits.isEmpty()) View.VISIBLE else View.GONE)
        v.setTextViewText(R.id.empty, "Nobody to wait on. Start a quick add with \"expect\".")
        return v
    }

    // ---- One thing ----

    /** The single most urgent task: overdue, then today's (important first), then the nearest, then important someday. */
    private fun pickOne(s: Snap): Task? {
        val todayDay = s.today.toEpochDay()
        val candidates = s.open
        return candidates.filter { it.isOverdue() }.minByOrNull { it.dueAt() ?: Long.MAX_VALUE }
            ?: candidates.filter { it.dueDay == todayDay }.sortedWith(compareBy({ !it.important }, { it.dueMinute ?: 1440 })).firstOrNull()
            ?: candidates.filter { (it.dueDay ?: Long.MAX_VALUE) > todayDay }.minWithOrNull(compareBy({ it.dueDay }, { it.dueMinute ?: 1440 }))
            ?: candidates.firstOrNull { it.important }
            ?: candidates.firstOrNull()
    }

    private fun oneThing(s: Snap, w: Float, h: Float): RemoteViews {
        val v = RemoteViews(pkg(s), R.layout.widget_one)
        val t = pickOne(s)
        v.setTextViewText(R.id.label, "one thing")
        if (t == null) {
            v.setTextViewText(R.id.kicker, "ALL CLEAR")
            v.setTextViewText(R.id.title, "Nothing to do. Enjoy it.")
            v.setTextViewText(R.id.meta, "")
            v.setViewVisibility(R.id.check, View.GONE)
            v.setViewVisibility(R.id.late, View.GONE)
            v.setOnClickPendingIntent(R.id.root, Widgets.openApp(s.context, 1))
            return v
        }
        val late = t.isOverdue()
        v.setTextViewText(R.id.kicker, when {
            late -> "OVERDUE"
            t.dueDay == s.today.toEpochDay() -> "TODAY"
            t.dueDay != null -> "NEXT UP"
            else -> "SOMEDAY"
        } + if (t.important) " · IMPORTANT" else "")
        v.setTextViewText(R.id.title, t.title)
        v.setTextViewText(R.id.meta, if (late) s.tree.pathLabel(t) else listOf(Widgets.dueLabel(t, s.today), s.tree.pathLabel(t)).filter { it.isNotEmpty() }.joinToString(" · "))
        v.setViewVisibility(R.id.late, if (late) View.VISIBLE else View.GONE)
        if (late) v.setTextViewText(R.id.late, Widgets.lateLabel(t, s.today))
        v.setViewVisibility(R.id.check, View.VISIBLE)
        v.setOnClickPendingIntent(R.id.check, ActionReceiver.pending(s.context, ActionReceiver.TOGGLE, t.id))
        v.setOnClickPendingIntent(R.id.root, Widgets.openApp(s.context, 1, t.id))
        return v
    }

    // ---- Overdue ----

    private fun overdue(s: Snap, w: Float, h: Float): RemoteViews {
        val v = RemoteViews(pkg(s), R.layout.widget_face)
        val n = s.overdue.size
        v.setOnClickPendingIntent(R.id.root, Widgets.openApp(s.context, 1))
        if (n == 0) {
            // Quiet when nothing's slipping.
            v.setTextViewText(R.id.face_text, "")
            v.setTextViewText(R.id.face_meta, "")
            v.setViewVisibility(R.id.face_text, View.GONE)
            v.setViewVisibility(R.id.face_meta, View.GONE)
            v.setTextViewText(R.id.face_label, "nothing overdue")
            v.setTextViewText(R.id.face_count, "")
            return v
        }
        val first = s.overdue.first()
        v.setViewVisibility(R.id.face_text, if (h < 100f) View.GONE else View.VISIBLE)
        v.setTextViewText(R.id.face_text, first.title)
        v.setTextViewText(R.id.face_meta, Widgets.lateLabel(first, s.today) + if (n > 1) " · +${n - 1} more" else "")
        v.setViewVisibility(R.id.face_meta, if (h < 130f) View.GONE else View.VISIBLE)
        v.setTextViewText(R.id.face_label, "overdue")
        v.setTextViewText(R.id.face_count, n.toString())
        return v
    }

    // ---- Week ----

    private val COLS = listOf(
        listOf(R.id.d0, R.id.d0_wd, R.id.d0_num, R.id.d0_count, R.id.d0_late),
        listOf(R.id.d1, R.id.d1_wd, R.id.d1_num, R.id.d1_count, R.id.d1_late),
        listOf(R.id.d2, R.id.d2_wd, R.id.d2_num, R.id.d2_count, R.id.d2_late),
        listOf(R.id.d3, R.id.d3_wd, R.id.d3_num, R.id.d3_count, R.id.d3_late),
        listOf(R.id.d4, R.id.d4_wd, R.id.d4_num, R.id.d4_count, R.id.d4_late),
        listOf(R.id.d5, R.id.d5_wd, R.id.d5_num, R.id.d5_count, R.id.d5_late),
        listOf(R.id.d6, R.id.d6_wd, R.id.d6_num, R.id.d6_count, R.id.d6_late),
    )

    private fun week(s: Snap, w: Float, h: Float): RemoteViews {
        val v = RemoteViews(pkg(s), R.layout.widget_week)
        val days = if (w < 240f) 4 else 7
        val byDay = s.week.groupBy { it.day }
        v.setTextViewText(R.id.title, "week")
        v.setTextViewText(R.id.subtitle, "${s.today.dayOfMonth}–${dateShort(s.today.plusDays((days - 1).toLong()))}")
        v.setOnClickPendingIntent(R.id.root, Widgets.openApp(s.context, 2))
        COLS.forEachIndexed { i, ids ->
            val (col, wd, num, count, late) = ids
            if (i >= days) {
                v.setViewVisibility(col, View.GONE)
                return@forEachIndexed
            }
            v.setViewVisibility(col, View.VISIBLE)
            val d = s.today.plusDays(i.toLong())
            val items = byDay[d].orEmpty()
            v.setTextViewText(wd, if (i == 0) "today" else d.format(DateTimeFormatter.ofPattern("EEE", Locale.getDefault())).lowercase())
            v.setTextViewText(num, d.dayOfMonth.toString())
            v.setTextViewText(count, if (items.isEmpty()) "·" else items.size.toString())
            val overdueToday = if (i == 0) s.overdue.size else 0
            v.setViewVisibility(late, if (overdueToday > 0) View.VISIBLE else View.GONE)
            if (overdueToday > 0) v.setTextViewText(late, "$overdueToday late")
            v.setInt(col, "setBackgroundResource", if (i == 0) R.drawable.day_today else 0)
            v.setOnClickPendingIntent(col, Widgets.openApp(s.context, 2))
        }
        return v
    }

    // ---- Today, then tomorrow ----

    private fun tomorrow(s: Snap, w: Float, h: Float): RemoteViews {
        val evening = s.eveningMode
        val day = if (evening) s.today.plusDays(1) else s.today
        val items = if (evening) s.tomorrows else s.todays.filter { it !is AgendaItem.TaskItem || !it.task.done }
        val title = if (evening) "tomorrow" else "today"
        if (Widgets.isFace(w)) {
            val v = RemoteViews(pkg(s), R.layout.widget_face)
            v.setOnClickPendingIntent(R.id.root, Widgets.openApp(s.context, if (evening) 2 else 0))
            val first = items.firstOrNull()
            v.setTextViewText(R.id.face_text, first?.let { Widgets.titleOf(it) } ?: if (evening) "Nothing planned yet" else "Nothing left today")
            v.setTextViewText(R.id.face_meta, first?.let { Widgets.metaOf(it, s.zone, s.today) } ?: "")
            v.setViewVisibility(R.id.face_meta, if (h < 130f || first == null) View.GONE else View.VISIBLE)
            v.setTextViewText(R.id.face_label, "$title · ${day.format(Widgets.DAY).lowercase()}")
            v.setTextViewText(R.id.face_count, if (items.isEmpty()) "" else items.size.toString())
            return v
        }
        val v = RemoteViews(pkg(s), R.layout.widget_list)
        v.setOnClickPendingIntent(R.id.root, Widgets.openApp(s.context, if (evening) 2 else 0))
        v.setOnClickPendingIntent(R.id.add, Widgets.quickAdd(s.context, false))
        v.setTextViewText(R.id.title, title)
        v.setTextViewText(R.id.subtitle, day.format(Widgets.DAY).lowercase())
        v.removeAllViews(R.id.rows)
        val room = Widgets.rowsThatFit(h)
        val shown = items.take(if (items.size > room) room - 1 else room)
        shown.forEach { v.addView(R.id.rows, Widgets.rowFor(s.context, it, s.zone)) }
        if (items.size > shown.size) v.addView(R.id.rows, Widgets.label(s.context, "+${items.size - shown.size} more"))
        v.setViewVisibility(R.id.empty, if (items.isEmpty()) View.VISIBLE else View.GONE)
        v.setTextViewText(R.id.empty, if (evening) "Nothing planned for tomorrow yet." else "Nothing left for today.")
        return v
    }

    // ---- Day at a glance ----

    private fun day(s: Snap, w: Float, h: Float): RemoteViews {
        val v = RemoteViews(pkg(s), R.layout.widget_image)
        v.setOnClickPendingIntent(R.id.root, Widgets.openApp(s.context, 0))
        v.setTextViewText(R.id.title, "today")
        v.setTextViewText(R.id.subtitle, s.today.format(Widgets.DAY).lowercase() + " · " + LocalTime.now().format(Widgets.TIME))
        val all = s.agenda.agenda(s.today, s.today, includeOverdue = false)
        val events = all.filterIsInstance<AgendaItem.EventItem>().filter { !it.allDay }
        val tasks = all.filterIsInstance<AgendaItem.TaskItem>().map { it.task }.filter { it.dueMinute != null }
        val next = (events.map { Widgets.titleOf(it) to it.start } + tasks.filter { !it.done }.map { it.title to (it.dueAt() ?: 0L) })
            .filter { it.second > s.now }.minByOrNull { it.second }
        v.setTextViewText(
            R.id.line1,
            next?.let { "next: " + Instant.ofEpochMilli(it.second).atZone(s.zone).format(Widgets.TIME) + "  " + it.first } ?: "nothing more today",
        )
        val density = s.context.resources.displayMetrics.density
        val pxW = ((w - 20f) * density).toInt().coerceIn(120, 1400)
        val pxH = ((h - 80f) * density).toInt().coerceIn((28 * density).toInt(), (220 * density).toInt())
        v.setImageViewBitmap(R.id.image, drawDay(s, events, tasks, pxW, pxH, density))
        return v
    }

    /** Today as a strip: hours along the bottom, events as blocks, timed tasks as dots, now as a line. */
    private fun drawDay(s: Snap, events: List<AgendaItem.EventItem>, tasks: List<Task>, pxW: Int, pxH: Int, d: Float): Bitmap {
        val bmp = Bitmap.createBitmap(pxW, pxH, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val ink = s.context.getColor(android.R.color.system_accent1_10)
        fun withAlpha(a: Int) = Color.argb(a, Color.red(ink), Color.green(ink), Color.blue(ink))
        val dayStart = s.today.atStartOfDay(s.zone).toInstant().toEpochMilli()
        fun minuteOf(ms: Long) = ((ms - dayStart) / 60_000L).toFloat()
        // Show 8:00 to 22:00, stretched to fit anything earlier or later.
        var from = 8 * 60f
        var to = 22 * 60f
        events.forEach { from = minOf(from, minuteOf(it.start)); to = maxOf(to, minuteOf(it.end)) }
        tasks.forEach { t -> t.dueMinute?.let { from = minOf(from, it.toFloat()); to = maxOf(to, it.toFloat() + 30) } }
        from = (from / 60f).toInt() * 60f
        to = kotlin.math.ceil(to / 60f) * 60f
        to = minOf(to, 24 * 60f)
        from = maxOf(from, 0f)
        val labelH = 12 * d
        val trackTop = 2 * d
        val trackBottom = pxH - labelH - 4 * d
        fun x(min: Float) = ((min - from) / (to - from)).coerceIn(0f, 1f) * pxW

        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        // Track.
        p.color = withAlpha(40)
        c.drawRoundRect(RectF(0f, trackTop, pxW.toFloat(), trackBottom), 6 * d, 6 * d, p)
        // The part of the day already gone.
        val nowMin = minuteOf(s.now)
        if (nowMin > from) {
            p.color = withAlpha(28)
            c.drawRoundRect(RectF(0f, trackTop, x(nowMin), trackBottom), 6 * d, 6 * d, p)
        }
        // Hour marks and labels.
        p.textSize = 10 * d
        p.textAlign = Paint.Align.CENTER
        val step = if (to - from > 12 * 60) 180 else 120
        var m = (kotlin.math.ceil(from / step) * step)
        while (m <= to) {
            val xx = x(m)
            p.color = withAlpha(60)
            c.drawRect(xx - 0.5f * d, trackBottom - 4 * d, xx + 0.5f * d, trackBottom, p)
            p.color = withAlpha(170)
            val label = LocalTime.of((m / 60).toInt().coerceAtMost(23), 0).format(DateTimeFormatter.ofPattern("H"))
            c.drawText(label, xx.coerceIn(6 * d, pxW - 6 * d), pxH - 2 * d, p)
            m += step
        }
        // Events: two lanes so overlaps stay readable.
        val laneH = (trackBottom - trackTop - 8 * d) / 2f
        val laneEnds = floatArrayOf(-1f, -1f)
        events.sortedBy { it.start }.forEach { e ->
            val x0 = x(minuteOf(e.start))
            val x1 = maxOf(x(minuteOf(e.end)), x0 + 4 * d)
            val lane = if (x0 >= laneEnds[0]) 0 else 1
            laneEnds[lane] = x1
            val top = trackTop + 4 * d + lane * laneH
            p.color = if (e.end <= s.now) withAlpha(110) else withAlpha(230)
            c.drawRoundRect(RectF(x0 + d, top, x1 - d, top + laneH - 2 * d), 4 * d, 4 * d, p)
        }
        // Timed tasks: dots along the bottom of the track.
        tasks.forEach { t ->
            val xx = x(t.dueMinute!!.toFloat())
            p.color = if (t.done) withAlpha(110) else withAlpha(255)
            p.style = if (t.done) Paint.Style.STROKE else Paint.Style.FILL
            p.strokeWidth = 1.5f * d
            c.drawCircle(xx, trackBottom - 6 * d, 3 * d, p)
            p.style = Paint.Style.FILL
        }
        // Now.
        if (nowMin in from..to) {
            val xx = x(nowMin)
            p.color = withAlpha(255)
            c.drawRect(xx - d, 0f, xx + d, trackBottom + 2 * d, p)
            c.drawCircle(xx, 3 * d, 3 * d, p)
        }
        return bmp
    }
}
