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
import app.pane.agenda.data.DayStatus
import app.pane.agenda.data.Routine
import app.pane.agenda.remind.Notifier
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
class RoutineWidget : AgendaWidgetBase()
class StreaksWidget : AgendaWidgetBase()

/** The cards beyond the agenda and task lists, in the same compact style as [Widgets]. */
object MoreWidgets {

    /** What the widgets show, read once per refresh. */
    private class Snap(val context: Context) {
        val agenda = Agenda.get(context)
        val zone: ZoneId = ZoneId.systemDefault()
        val today: LocalDate = LocalDate.now()
        val now = System.currentTimeMillis()
        val tree: Tree by lazy { agenda.tree() }
        val todays: List<AgendaItem> by lazy {
            agenda.agenda(today, today)
                .filterNot { it is AgendaItem.EventItem && !it.allDay && it.end <= now }
                .filterNot { it is AgendaItem.TaskItem && (it.task.done || it.task.isExpect) }
        }
        val tomorrows: List<AgendaItem> by lazy {
            agenda.agenda(today.plusDays(1), today.plusDays(1), includeOverdue = false).filterNot { it is AgendaItem.TaskItem && it.task.isExpect }
        }
        val week: List<AgendaItem> by lazy { agenda.agenda(today, today.plusDays(6), includeOverdue = false) }
        val open: List<Task> by lazy { agenda.openTasksSorted().filter { !it.isExpect } }
        val overdue: List<Task> by lazy { open.filter { it.isOverdue() } }
        val waits: List<Task> by lazy {
            tree.all.filter { it.isExpect && !it.done }.sortedWith(compareBy({ it.dueDay ?: Long.MAX_VALUE }, { it.dueMinute ?: 1440 }))
        }
        val epics: List<Task> by lazy {
            // Dated ones soonest first, then ones with no date.
            tree.all.filter { it.isEpic && !it.done && (it.dueDay ?: Long.MAX_VALUE) >= today.toEpochDay() }.sortedBy { it.dueDay ?: Long.MAX_VALUE }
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
        RoutineWidget::class.java to { s, w, h -> routine(s, w, h) },
        StreaksWidget::class.java to { s, w, h -> streaks(s, w, h) },
    )

    fun refreshAll(context: Context, manager: AppWidgetManager) {
        val snap = Snap(context)
        builders.forEach { (cls, build) ->
            manager.getAppWidgetIds(ComponentName(context, cls)).forEach { id ->
                runCatching { manager.updateAppWidget(id, Widgets.responsive(manager, id) { w, h -> build(snap, w, h) }) }
            }
        }
        // The timeline is a picture: draw it once, at the biggest size the card is shown at.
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
    private fun dShort(d: LocalDate) = d.format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()))

    // ---- Epic countdown ----

    private fun countdown(s: Snap, w: Float, h: Float): RemoteViews {
        val v = RemoteViews(pkg(s), R.layout.w_countdown)
        val epic = s.epics.firstOrNull()
        if (epic == null) {
            Widgets.header(v, R.drawable.ic_w_flag, "Countdown", "")
            v.setTextViewText(R.id.big, "—")
            v.setTextViewText(R.id.big_unit, "no epic yet")
            v.setViewVisibility(R.id.bar, View.GONE)
            v.setTextViewText(R.id.line1, "Plan something big in Agenda")
            v.setViewVisibility(R.id.line2, View.GONE)
            v.setOnClickPendingIntent(R.id.root, Widgets.openApp(s.context, 0))
            return v
        }
        val (done, total) = s.tree.progress(epic.id)
        Widgets.header(v, R.drawable.ic_w_flag, epic.title, epic.dueDate?.let { dShort(it) } ?: "")
        if (epic.dueDate == null) {
            // No date: show how far along instead of a countdown.
            v.setTextViewText(R.id.big, if (total == 0) "—" else "${done * 100 / total}%")
            v.setTextViewText(R.id.big_unit, "no date")
        } else {
            val days = ChronoUnit.DAYS.between(s.today, epic.dueDate)
            v.setTextViewText(R.id.big, if (days == 0L) "Today" else days.toString())
            v.setTextViewText(R.id.big_unit, if (days == 0L) "" else if (days == 1L) "day to go" else "days to go")
        }
        v.setProgressBar(R.id.bar, 1000, if (total == 0) 0 else done * 1000 / total, false)
        v.setTextViewText(R.id.line1, if (total == 0) "No tasks yet" else "${done * 100 / total}% done · $done of $total")
        val slipping = s.tree.slipping(epic.id).size
        val week = s.tree.dueThisWeek(epic.id).size
        v.setViewVisibility(R.id.late, if (slipping > 0 && h >= 150f) View.VISIBLE else View.GONE)
        v.setTextViewText(R.id.late, "$slipping slipping" + if (week > 0) " · $week this week" else "")
        val nextTask = s.tree.descendants(epic.id).filter { !it.done && it.dueDay != null && !s.tree.hasChildren(it.id) }
            .minWithOrNull(compareBy({ it.dueDay }, { it.dueMinute ?: 1440 }))
        v.setTextViewText(R.id.line2, nextTask?.let { "Next: ${it.title} · ${Widgets.dueLabel(it, s.today)}" } ?: "")
        v.setViewVisibility(R.id.line2, if (nextTask != null && h >= 150f && (slipping == 0 || h >= 175f)) View.VISIBLE else View.GONE)
        v.setOnClickPendingIntent(R.id.root, Widgets.openApp(s.context, 0, epicId = epic.id))
        return v
    }

    // ---- Budget ----

    private fun budget(s: Snap, w: Float, h: Float): RemoteViews {
        val v = RemoteViews(pkg(s), R.layout.w_budget)
        val epic = s.epics.firstOrNull { s.tree.budgetOn(it) }
        v.removeAllViews(R.id.rows)
        if (epic == null) {
            Widgets.header(v, R.drawable.ic_w_wallet, "Budget", "")
            v.setTextViewText(R.id.big, "—")
            v.setTextViewText(R.id.big_unit, "")
            v.setViewVisibility(R.id.bar, View.GONE)
            v.setTextViewText(R.id.line1, "Turn on Track budget for an epic")
            v.setOnClickPendingIntent(R.id.root, Widgets.openApp(s.context, 0))
            return v
        }
        val m = s.tree.money(epic)
        Widgets.header(v, R.drawable.ic_w_wallet, "Budget", epic.title)
        v.setTextViewText(R.id.big, rupeesShort(m.spent))
        v.setTextViewText(R.id.big_unit, "of ${rupeesShort(m.planned)}")
        val prog = if (m.planned <= 0) 0 else (m.spent * 1000 / m.planned).toInt().coerceIn(0, 1000)
        v.setProgressBar(R.id.bar, 1000, prog, false)
        v.setProgressBar(R.id.bar_over, 1000, prog, false)
        v.setViewVisibility(R.id.bar, if (m.over) View.GONE else View.VISIBLE)
        v.setViewVisibility(R.id.bar_over, if (m.over) View.VISIBLE else View.GONE)
        v.setTextViewText(
            R.id.line1,
            if (m.over) "${rupeesShort(m.spent - m.planned)} over budget"
            else "${rupeesShort(m.planned - m.spent)} left" + if (m.planned > 0) " · ${m.spent * 100 / m.planned}% used" else "",
        )
        // Sections, most over (or most spent) first, as many as fit.
        val room = ((h - 20f - 30f - 40f - 16f - 22f) / 22f).toInt()
        s.tree.children(epic.id).filter { s.tree.budgetOn(it) }.map { it to s.tree.money(it) }
            .filter { it.second.planned > 0 || it.second.spent > 0 }
            .sortedWith(compareByDescending<Pair<Task, Tree.Money>> { it.second.over }.thenByDescending { it.second.spent })
            .take(room.coerceAtLeast(0))
            .forEach { (t, sm) ->
                val r = RemoteViews(pkg(s), R.layout.w_row_money)
                r.setTextViewText(R.id.title, t.title)
                val text = "${rupeesShort(sm.spent)} / ${rupeesShort(sm.planned)}"
                r.setViewVisibility(R.id.meta, if (sm.over) View.GONE else View.VISIBLE)
                r.setViewVisibility(R.id.late, if (sm.over) View.VISIBLE else View.GONE)
                r.setTextViewText(R.id.meta, text)
                r.setTextViewText(R.id.late, text)
                v.addView(R.id.rows, r)
            }
        v.setOnClickPendingIntent(R.id.root, Widgets.openApp(s.context, 0, epicId = epic.id))
        return v
    }

    // ---- Next up (flips between faces) ----

    private fun face(s: Snap, icon: Int, title: String, meta: String, body: String, sub: String, foot: String, page: Int, taskId: Long? = null): RemoteViews =
        RemoteViews(pkg(s), R.layout.w_face).apply {
            setImageViewResource(R.id.h_icon, icon)
            setTextViewText(R.id.h_title, title)
            setTextViewText(R.id.h_meta, meta)
            setViewVisibility(R.id.h_add, View.GONE)
            setTextViewText(R.id.title, body)
            setTextViewText(R.id.meta, sub)
            setViewVisibility(R.id.meta, if (sub.isEmpty()) View.GONE else View.VISIBLE)
            setTextViewText(R.id.foot, foot)
            setOnClickPendingIntent(R.id.face, Widgets.openApp(s.context, page, taskId))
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
            else -> "at " + Instant.ofEpochMilli(at).atZone(zone).format(Widgets.TIME)
        }
    }

    private fun nextUp(s: Snap, w: Float, h: Float): RemoteViews {
        val v = RemoteViews(pkg(s), R.layout.w_flip)
        v.removeAllViews(R.id.flipper)
        var faces = 0
        // Everything left today, in order: the next one first, then the rest, each on its own face.
        val upcoming = s.todays.filter { (startsAt(it) ?: Long.MAX_VALUE) > s.now || startsAt(it) == null }
        val ordered = upcoming.sortedBy { startsAt(it) ?: Long.MAX_VALUE }.take(8)
        ordered.forEachIndexed { i, item ->
            val at = startsAt(item)
            val sub = when (item) {
                is AgendaItem.EventItem -> listOf(
                    if (item.allDay) "all day" else Instant.ofEpochMilli(item.start).atZone(s.zone).format(Widgets.TIME) + "–" +
                        Instant.ofEpochMilli(item.end).atZone(s.zone).format(Widgets.TIME),
                    item.location,
                ).filter { it.isNotBlank() }.joinToString(" · ")
                is AgendaItem.TaskItem -> listOf(Widgets.dueLabel(item.task, s.today), s.tree.pathLabel(item.task)).filter { it.isNotBlank() }.joinToString(" · ")
            }
            v.addView(
                R.id.flipper,
                face(
                    s, R.drawable.ic_w_bolt, if (i == 0) "Next" else "Then",
                    if (at != null) inWords(at, s.now, s.zone) else "today",
                    Widgets.titleOf(item), sub, "${i + 1} of ${upcoming.size} today", 0,
                    (item as? AgendaItem.TaskItem)?.task?.id,
                ),
            )
            faces++
        }
        s.overdue.take(5).forEachIndexed { i, o ->
            v.addView(
                R.id.flipper,
                face(s, R.drawable.ic_w_alert, "Overdue", Widgets.lateLabel(o, s.today), o.title, s.tree.pathLabel(o), "${i + 1} of ${s.overdue.size} overdue", 1, o.id),
            )
            faces++
        }
        val anyDay = s.tree.someday()
        anyDay.take(4).forEachIndexed { i, t ->
            v.addView(
                R.id.flipper,
                face(
                    s, if (t.important) R.drawable.ic_w_star else R.drawable.ic_w_moon, "Any day",
                    if (t.important) "important" else "no date", t.title, "", "${i + 1} of ${anyDay.size} any day", 1, t.id,
                ),
            )
            faces++
        }
        s.waits.take(4).forEachIndexed { i, e ->
            v.addView(
                R.id.flipper,
                face(s, R.drawable.ic_w_hourglass, "Waiting on", waitMeta(e, s), e.title, e.contactName, "${i + 1} of ${s.waits.size} waiting", 1, e.id),
            )
            faces++
        }
        if (faces == 0) {
            val t = s.tomorrows.firstOrNull()
            v.addView(
                R.id.flipper,
                face(s, R.drawable.ic_w_check_big, "All clear", "", "Nothing left today", t?.let { "Tomorrow: " + Widgets.titleOf(it) } ?: "", "", 0),
            )
        }
        return v
    }

    private fun waitMeta(e: Task, s: Snap): String {
        val d = e.dueDate ?: return ""
        val late = e.isOverdue()
        val time = e.dueTime?.format(Widgets.TIME)
        return when {
            late && d.isBefore(s.today) -> Widgets.lateLabel(e, s.today).replace(" late", " ago")
            late -> "was due $time"
            d == s.today -> if (time != null) "by $time" else "by today"
            d == s.today.plusDays(1) -> "by tomorrow"
            else -> "by " + dShort(d)
        }
    }

    // ---- Waiting on ----

    private fun waiting(s: Snap, w: Float, h: Float): RemoteViews {
        val v = RemoteViews(pkg(s), R.layout.w_list)
        v.setOnClickPendingIntent(R.id.root, Widgets.openApp(s.context, 1))
        Widgets.header(v, R.drawable.ic_w_hourglass, "Waiting on", if (s.waits.isEmpty()) "" else s.waits.size.toString())
        val narrow = Widgets.isNarrow(w)
        Widgets.fill(v, s.context, Widgets.rowsThatFit(h), s.waits.map { e ->
            {
                RemoteViews(pkg(s), R.layout.w_row_task).apply {
                    setImageViewResource(R.id.check, R.drawable.ic_w_hourglass_row)
                    setTextViewText(R.id.title, e.title)
                    val late = e.isOverdue()
                    setViewVisibility(R.id.late, if (late) View.VISIBLE else View.GONE)
                    setTextViewText(R.id.late, waitMeta(e, s))
                    setTextViewText(R.id.meta, if (late) "" else waitMeta(e, s))
                    setViewVisibility(R.id.meta, if (late || narrow) View.GONE else View.VISIBLE)
                    // The hourglass says it happened; "not yet" offers a follow-up (asked in a notification).
                    setOnClickPendingIntent(R.id.check, ActionReceiver.pending(s.context, ActionReceiver.RECEIVED, e.id))
                    setOnClickPendingIntent(R.id.title, Widgets.openApp(s.context, 1, e.id))
                    if (!narrow) {
                        setViewVisibility(R.id.action, View.VISIBLE)
                        if (e.followupId != null) {
                            setTextViewText(R.id.action, "followed up")
                        } else {
                            setTextViewText(R.id.action, "not yet")
                            setOnClickPendingIntent(R.id.action, ActionReceiver.pending(s.context, ActionReceiver.NOT_YET, e.id))
                        }
                    }
                }
            }
        })
        v.setViewVisibility(R.id.empty, if (s.waits.isEmpty()) View.VISIBLE else View.GONE)
        v.setTextViewText(R.id.empty, "Nobody to wait on. Start a quick add with \"expect\".")
        return v
    }

    // ---- Routines ----

    /** The routine that's on now (or next today), as a checklist you can tick from the home screen. */
    private fun routine(s: Snap, w: Float, h: Float): RemoteViews {
        val v = RemoteViews(pkg(s), R.layout.w_list)
        val today = s.agenda.routines.today()
        val d = today.firstOrNull { it.status == DayStatus.NOT_STARTED || it.status == DayStatus.PARTIAL } ?: today.firstOrNull()
        if (d == null) {
            Widgets.header(v, R.drawable.ic_w_check_big, "Routine", "")
            v.removeAllViews(R.id.rows)
            v.setViewVisibility(R.id.empty, View.VISIBLE)
            v.setTextViewText(R.id.empty, "No routine today. Set one up in Agenda.")
            v.setOnClickPendingIntent(R.id.root, Widgets.openApp(s.context, 0))
            return v
        }
        val r = d.routine
        v.setOnClickPendingIntent(R.id.root, Notifier.openRoutine(s.context, r.id, run = false))
        Widgets.header(v, R.drawable.ic_w_check_big, r.title, if (d.status == DayStatus.DONE) "done" else "${d.doneSteps}/${d.steps.size}")
        val narrow = Widgets.isNarrow(w)
        Widgets.fill(v, s.context, Widgets.rowsThatFit(h), d.steps.map { st ->
            {
                RemoteViews(pkg(s), R.layout.w_row_task).apply {
                    val done = d.done(st)
                    setImageViewResource(R.id.check, if (done) R.drawable.ic_w_check_on else R.drawable.ic_w_circle)
                    setTextViewText(R.id.title, st.title)
                    setViewVisibility(R.id.late, View.GONE)
                    val n = d.counts[st.id] ?: 0
                    val meta = listOfNotNull(if (st.target > 1) "$n/${st.target}" else null, st.minutes?.let { "$it min" }, st.atMin?.let { Routine.hm(it) }).joinToString(" · ")
                    setTextViewText(R.id.meta, meta)
                    setViewVisibility(R.id.meta, if (meta.isEmpty() || narrow) View.GONE else View.VISIBLE)
                    setOnClickPendingIntent(R.id.check, ActionReceiver.pending(s.context, ActionReceiver.ROUTINE_STEP, r.id, st.id))
                    setOnClickPendingIntent(R.id.title, Notifier.openRoutine(s.context, r.id, run = true))
                }
            }
        })
        v.setViewVisibility(R.id.empty, if (d.steps.isEmpty()) View.VISIBLE else View.GONE)
        v.setTextViewText(R.id.empty, "No steps yet")
        return v
    }

    /** Every routine with its streak and whether today's done. */
    private fun streaks(s: Snap, w: Float, h: Float): RemoteViews {
        val v = RemoteViews(pkg(s), R.layout.w_list)
        v.setOnClickPendingIntent(R.id.root, Widgets.openApp(s.context, 0))
        val all = s.agenda.routines.all().map { s.agenda.routines.day(it) }
        val due = all.filter { it.status != DayStatus.OFF && it.status != DayStatus.PAUSED }
        Widgets.header(v, R.drawable.ic_w_bolt, "Streaks", if (due.isEmpty()) "" else "${due.count { it.status == DayStatus.DONE }}/${due.size} today")
        Widgets.fill(v, s.context, Widgets.rowsThatFit(h), all.map { d ->
            {
                RemoteViews(pkg(s), R.layout.w_row_task).apply {
                    setImageViewResource(R.id.check, if (d.status == DayStatus.DONE) R.drawable.ic_w_check_on else R.drawable.ic_w_circle)
                    setTextViewText(R.id.title, d.routine.title)
                    setViewVisibility(R.id.late, View.GONE)
                    val today = when (d.status) {
                        DayStatus.DONE -> "done"
                        DayStatus.PARTIAL -> "${d.doneSteps}/${d.steps.size}"
                        DayStatus.SKIPPED -> "skipped"
                        DayStatus.PAUSED -> "paused"
                        DayStatus.OFF -> "off today"
                        DayStatus.MISSED -> "missed"
                        DayStatus.NOT_STARTED -> "to do"
                    }
                    setTextViewText(R.id.meta, (if (d.streak > 0) "🔥${d.streak} · " else "") + today)
                    setViewVisibility(R.id.meta, View.VISIBLE)
                    setOnClickPendingIntent(R.id.check, Notifier.openRoutine(s.context, d.routine.id, run = true))
                    setOnClickPendingIntent(R.id.title, Notifier.openRoutine(s.context, d.routine.id, run = false))
                }
            }
        })
        v.setViewVisibility(R.id.empty, if (all.isEmpty()) View.VISIBLE else View.GONE)
        v.setTextViewText(R.id.empty, "No routines yet. Set one up in Agenda.")
        return v
    }

    // ---- One thing ----

    /** The single most urgent task: overdue, then today's (important first), then the nearest, then important someday. */
    private fun pickOne(s: Snap): Task? {
        val day = s.today.toEpochDay()
        val c = s.open
        return c.filter { it.isOverdue() }.sortedWith(compareBy({ !it.important }, { it.dueAt() ?: Long.MAX_VALUE })).firstOrNull()
            ?: c.filter { it.dueDay == day }.sortedWith(compareBy({ !it.important }, { it.dueMinute ?: 1440 })).firstOrNull()
            ?: c.filter { (it.dueDay ?: Long.MAX_VALUE) > day }.minWithOrNull(compareBy({ it.dueDay }, { it.dueMinute ?: 1440 }))
            ?: c.firstOrNull { it.important }
            ?: c.firstOrNull()
    }

    private fun oneThing(s: Snap, w: Float, h: Float): RemoteViews {
        val v = RemoteViews(pkg(s), R.layout.w_one)
        val t = pickOne(s)
        if (t == null) {
            Widgets.header(v, R.drawable.ic_w_star, "One thing", "")
            v.setTextViewText(R.id.title, "Nothing to do. Enjoy it.")
            v.setTextViewText(R.id.meta, "")
            v.setViewVisibility(R.id.check, View.GONE)
            v.setViewVisibility(R.id.late, View.GONE)
            v.setViewVisibility(R.id.due, View.GONE)
            v.setOnClickPendingIntent(R.id.root, Widgets.openApp(s.context, 1))
            return v
        }
        val left = s.open.size - 1
        Widgets.header(v, R.drawable.ic_w_star, "One thing", if (left > 0) "then $left more" else "")
        v.setTextViewText(R.id.title, if (t.important) "${t.title} !" else t.title)
        v.setTextViewText(R.id.meta, s.tree.pathLabel(t))
        v.setViewVisibility(R.id.meta, if (s.tree.pathLabel(t).isEmpty()) View.GONE else View.VISIBLE)
        val late = t.isOverdue()
        v.setViewVisibility(R.id.late, if (late) View.VISIBLE else View.GONE)
        v.setTextViewText(R.id.late, "Overdue · " + Widgets.lateLabel(t, s.today))
        val due = Widgets.dueLabel(t, s.today)
        v.setViewVisibility(R.id.due, if (!late && due.isNotEmpty()) View.VISIBLE else View.GONE)
        v.setTextViewText(R.id.due, due)
        v.setViewVisibility(R.id.check, View.VISIBLE)
        v.setOnClickPendingIntent(R.id.check, ActionReceiver.pending(s.context, ActionReceiver.TOGGLE, t.id))
        v.setOnClickPendingIntent(R.id.root, Widgets.openApp(s.context, 1, t.id))
        return v
    }

    // ---- Overdue ----

    private fun overdue(s: Snap, w: Float, h: Float): RemoteViews {
        val v = RemoteViews(pkg(s), R.layout.w_list)
        v.setOnClickPendingIntent(R.id.root, Widgets.openApp(s.context, 1))
        Widgets.header(v, R.drawable.ic_w_alert, "Overdue", if (s.overdue.isEmpty()) "" else s.overdue.size.toString())
        Widgets.fill(v, s.context, Widgets.rowsThatFit(h), s.overdue.map { t -> { Widgets.taskRow(s.context, t, s.today, s.tree) } })
        v.setViewVisibility(R.id.empty, if (s.overdue.isEmpty()) View.VISIBLE else View.GONE)
        v.setTextViewText(R.id.empty, "Nothing overdue. Nice.")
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
        val v = RemoteViews(pkg(s), R.layout.w_week)
        val days = if (w < 240f) 4 else 7
        val byDay = s.week.groupBy { it.day }
        val total = (0 until days).sumOf { byDay[s.today.plusDays(it.toLong())].orEmpty().size }
        Widgets.header(v, R.drawable.ic_w_week, "Week", "$total planned")
        v.setOnClickPendingIntent(R.id.root, Widgets.openApp(s.context, 2))
        COLS.forEachIndexed { i, ids ->
            val (col, wd, num, count, late) = ids
            if (i >= days) {
                v.setViewVisibility(col, View.GONE)
                return@forEachIndexed
            }
            v.setViewVisibility(col, View.VISIBLE)
            val d = s.today.plusDays(i.toLong())
            val n = byDay[d].orEmpty().size
            v.setTextViewText(wd, d.format(DateTimeFormatter.ofPattern("EEE", Locale.getDefault())))
            v.setTextViewText(num, d.dayOfMonth.toString())
            v.setTextViewText(count, if (n == 0) "–" else n.toString())
            val lateN = if (i == 0) s.overdue.size else 0
            v.setViewVisibility(late, if (lateN > 0) View.VISIBLE else View.GONE)
            if (lateN > 0) v.setTextViewText(late, "$lateN late")
            v.setInt(col, "setBackgroundResource", if (i == 0) R.drawable.w_today_col else 0)
            v.setOnClickPendingIntent(col, Widgets.openApp(s.context, 2))
        }
        return v
    }

    // ---- Today, then tomorrow ----

    private fun tomorrow(s: Snap, w: Float, h: Float): RemoteViews {
        val evening = s.eveningMode
        val day = if (evening) s.today.plusDays(1) else s.today
        val items = if (evening) s.tomorrows else s.todays
        val v = RemoteViews(pkg(s), R.layout.w_list)
        v.setOnClickPendingIntent(R.id.root, Widgets.openApp(s.context, if (evening) 2 else 0))
        Widgets.header(
            v, if (evening) R.drawable.ic_w_moon else R.drawable.ic_w_calendar,
            if (evening) "Tomorrow" else "Today", day.format(Widgets.DAY), Widgets.quickAdd(s.context, false),
        )
        Widgets.fill(v, s.context, Widgets.rowsThatFit(h), items.map { item -> { Widgets.rowFor(s.context, item, s.zone, s.tree) } })
        v.setViewVisibility(R.id.empty, if (items.isEmpty()) View.VISIBLE else View.GONE)
        v.setTextViewText(R.id.empty, if (evening) "Nothing planned for tomorrow yet." else "Nothing left for today.")
        return v
    }

    // ---- Day at a glance ----

    private fun day(s: Snap, w: Float, h: Float): RemoteViews {
        val v = RemoteViews(pkg(s), R.layout.w_day)
        v.setOnClickPendingIntent(R.id.root, Widgets.openApp(s.context, 0))
        Widgets.header(v, R.drawable.ic_w_clock, "Today", s.today.format(Widgets.DAY) + " · now " + LocalTime.now().format(Widgets.TIME))
        val all = s.agenda.agenda(s.today, s.today, includeOverdue = false)
        val events = all.filterIsInstance<AgendaItem.EventItem>().filter { !it.allDay }
        val tasks = all.filterIsInstance<AgendaItem.TaskItem>().map { it.task }.filter { it.dueMinute != null }
        // Under the strip, cycle through what's left: timed things in order, then to-dos with no time.
        val lines = ArrayList<String>()
        (events.filter { it.end > s.now }.map { it.start to it.title } + tasks.filter { !it.done && !it.isOverdue() }.map { (it.dueAt() ?: 0L) to it.title })
            .sortedBy { it.first }
            .forEach { (at, title) ->
                lines += (if (at <= s.now) "Now" else Instant.ofEpochMilli(at).atZone(s.zone).format(Widgets.TIME)) + "  " + title
            }
        s.todays.filterIsInstance<AgendaItem.TaskItem>().map { it.task }.filter { it.dueMinute == null || it.isOverdue() }
            .forEach { t -> lines += (if (t.isOverdue()) "Late  " else "To do  ") + t.title }
        // Then things with no date, which can be done any day: important ones first.
        val anyDay = s.tree.someday()
        if (lines.isEmpty() && anyDay.isEmpty()) lines += "Nothing more today"
        lines += anyDay.take(5).map { (if (it.important) "★ Any day  " else "Any day  ") + it.title }
        v.removeAllViews(R.id.lines)
        lines.take(14).forEach { text ->
            v.addView(R.id.lines, RemoteViews(pkg(s), R.layout.w_line).apply { setTextViewText(R.id.text, text) })
        }
        val density = s.context.resources.displayMetrics.density
        val pxW = ((w - 24f) * density).toInt().coerceIn(120, 1400)
        val pxH = ((h - 20f - 30f - 26f) * density).toInt().coerceIn((24 * density).toInt(), (200 * density).toInt())
        v.setImageViewBitmap(R.id.image, drawDay(s, events, tasks, pxW, pxH, density))
        return v
    }

    /** Today as a strip: hours along the bottom, events as blocks, timed tasks as dots, now as a line. */
    private fun drawDay(s: Snap, events: List<AgendaItem.EventItem>, tasks: List<Task>, pxW: Int, pxH: Int, d: Float): Bitmap {
        val bmp = Bitmap.createBitmap(pxW, pxH, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        // Fixed colours, so the strip reads on any tile or wallpaper.
        val ink = Color.WHITE
        val accent = 0xFFFFB4AB.toInt()
        fun a(color: Int, alpha: Int) = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
        val dayStart = s.today.atStartOfDay(s.zone).toInstant().toEpochMilli()
        fun minuteOf(ms: Long) = ((ms - dayStart) / 60_000L).toFloat()
        var from = 8 * 60f
        var to = 22 * 60f
        events.forEach { from = minOf(from, minuteOf(it.start)); to = maxOf(to, minuteOf(it.end)) }
        tasks.forEach { t -> t.dueMinute?.let { from = minOf(from, it.toFloat()); to = maxOf(to, it.toFloat() + 30) } }
        from = maxOf(0f, (from / 60f).toInt() * 60f)
        to = minOf(24 * 60f, kotlin.math.ceil(to / 60f) * 60f)
        val labelH = 13 * d
        val top = 2 * d
        val bottom = pxH - labelH - 3 * d
        fun x(min: Float) = ((min - from) / (to - from)).coerceIn(0f, 1f) * pxW
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        // A dark scrim under the strip keeps white blocks visible on light wallpapers.
        p.color = a(Color.BLACK, 90)
        c.drawRoundRect(RectF(0f, top, pxW.toFloat(), bottom), 8 * d, 8 * d, p)
        val nowMin = minuteOf(s.now)
        // Hour lines and labels.
        p.textSize = 10 * d
        p.textAlign = Paint.Align.CENTER
        val step = if (to - from > 12 * 60) 180 else 120
        var m = kotlin.math.ceil(from / step) * step
        while (m <= to) {
            val xx = x(m)
            p.color = a(ink, 30)
            c.drawRect(xx - 0.5f * d, top, xx + 0.5f * d, bottom, p)
            p.color = a(ink, 230)
            p.setShadowLayer(4 * d, 0f, d, a(Color.BLACK, 180))
            c.drawText((m / 60).toInt().coerceAtMost(23).toString(), xx.coerceIn(6 * d, pxW - 6 * d), pxH - 2 * d, p)
            p.clearShadowLayer()
            m += step
        }
        // Events in two lanes.
        val laneH = (bottom - top - 6 * d) / 2f
        val laneEnds = floatArrayOf(-1f, -1f)
        events.sortedBy { it.start }.forEach { e ->
            val x0 = x(minuteOf(e.start))
            val x1 = maxOf(x(minuteOf(e.end)), x0 + 5 * d)
            val lane = if (x0 >= laneEnds[0]) 0 else 1
            laneEnds[lane] = x1
            val y = top + 3 * d + lane * laneH
            val past = e.end <= s.now
            p.color = a(ink, if (past) 110 else 235)
            c.drawRoundRect(RectF(x0 + d, y, x1 - d, y + laneH - 2 * d), 4 * d, 4 * d, p)
        }
        // Timed tasks: dots.
        tasks.forEach { t ->
            val xx = x(t.dueMinute!!.toFloat())
            p.color = if (t.done) a(ink, 90) else a(ink, 240)
            p.style = if (t.done) Paint.Style.STROKE else Paint.Style.FILL
            p.strokeWidth = 1.5f * d
            c.drawCircle(xx, bottom - 6 * d, 3 * d, p)
            p.style = Paint.Style.FILL
        }
        // The part of the day already gone, then now.
        if (nowMin > from) {
            p.color = a(Color.BLACK, 60)
            c.drawRoundRect(RectF(0f, top, x(nowMin), bottom), 8 * d, 8 * d, p)
        }
        if (nowMin in from..to) {
            val xx = x(nowMin)
            p.color = accent
            c.drawRect(xx - d, 0f, xx + d, bottom + 2 * d, p)
            c.drawCircle(xx, 3 * d, 3 * d, p)
        }
        return bmp
    }
}
