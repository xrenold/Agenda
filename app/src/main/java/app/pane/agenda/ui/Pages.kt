@file:OptIn(ExperimentalMaterial3Api::class)

package app.pane.agenda.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.draganddrop.dragAndDropSource
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pane.agenda.data.Agenda
import app.pane.agenda.data.AgendaItem
import app.pane.agenda.data.Repeat
import app.pane.agenda.data.Task
import app.pane.agenda.data.Tree
import app.pane.agenda.data.relLabel
import app.pane.agenda.data.rupeesShort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** What the pages do when something is tapped. */
class Actions(
    val toggle: (Task) -> Unit,
    val openTask: (Task) -> Unit,
    val openEvent: (AgendaItem.EventItem) -> Unit,
    val moveToToday: (Task) -> Unit,
    val moveToTomorrow: (Task) -> Unit,
    val openEpic: (Task) -> Unit,
    val allEpics: () -> Unit,
    val newEpic: () -> Unit,
    /** An expectation didn't happen: offer (or make) the follow-up. */
    val notYet: (Task) -> Unit,
    val allTasks: () -> Unit = {},
    /** Long-press menu on a task row. */
    val pickDate: (Task) -> Unit = {},
    val setImportant: (Task, Boolean) -> Unit = { _, _ -> },
    val moveToSection: (Task) -> Unit = {},
    val delete: (Task) -> Unit = {},
    val someday: (Task) -> Unit = {},
    /** Overdue: open the catch-up sheet. */
    val catchUp: () -> Unit = {},
    /** Routines. */
    val openRoutines: () -> Unit = {},
    val openRoutine: (Long) -> Unit = {},
    val runRoutine: (Long) -> Unit = {},
    /** A task dragged onto a day in the calendar. */
    val moveToDay: (Long, LocalDate) -> Unit = { _, _ -> },
)

@Composable
fun <T> load(version: Int, initial: T, block: () -> T): T {
    val state by produceState(initial, version) { value = withContext(Dispatchers.IO) { block() } }
    return state
}

private val TIME = DateTimeFormatter.ofPattern("HH:mm")
private val bottomRoom = PaddingValues(top = 4.dp, bottom = 128.dp)
private val DMY = DateTimeFormatter.ofPattern("dd/MM/yyyy")

fun greeting(): String = when (LocalTime.now().hour) {
    in 4..11 -> "Good morning"
    in 12..16 -> "Good afternoon"
    else -> "Good evening"
}

private fun isOpen(i: AgendaItem, now: Long) = when (i) {
    is AgendaItem.TaskItem -> !i.task.done
    is AgendaItem.EventItem -> i.allDay || i.end > now
}

private fun startsAt(i: AgendaItem): Long? = when (i) {
    is AgendaItem.TaskItem -> if (i.task.dueMinute != null) i.task.dueAt() else null
    is AgendaItem.EventItem -> if (i.allDay) null else i.start
}

private fun inText(at: Long, now: Long): String {
    val min = (at - now) / 60_000L
    return when {
        min <= 0 -> "Now"
        min < 60 -> "Next, in $min min"
        min < 24 * 60 -> ("Next, in ${min / 60} h " + if (min % 60 > 0) "${min % 60} min" else "").trim()
        else -> "Next"
    }
}

/** Extras shown on a task row: where it sits, how far along, its budget. */
@Composable
fun RowFor(
    t: Task, tree: Tree, a: Actions,
    showPath: Boolean = true,
    onPrimary: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    val hasKids = tree.hasChildren(t.id)
    val money = if (tree.budgetOn(t)) tree.money(t) else null
    var menu by remember { mutableStateOf(false) }
    Box {
    TaskRow(
        t, { a.toggle(t) }, { a.openTask(t) },
        onPrimary = onPrimary,
        path = if (showPath) tree.pathTag(t).ifEmpty { null } else null,
        pathColor = tree.colorOf(t),
        onLongPress = if (t.isSection) null else ({ menu = true }),
        progress = if (hasKids) tree.progress(t.id) else null,
        rel = t.relDays?.let { relLabel(it) },
        money = money?.takeIf { it.planned > 0 || it.spent > 0 }?.let {
            if (it.planned > 0) "${rupeesShort(it.spent)} / ${rupeesShort(it.planned)}" else "${rupeesShort(it.spent)} spent"
        },
        moneyOver = money?.over == true,
        trailing = trailing,
    )
    TaskMenu(t, tree, a, menu) { menu = false }
    }
}

/** The long-press menu on a task: quick changes without opening it. */
@Composable
fun TaskMenu(t: Task, tree: Tree, a: Actions, expanded: Boolean, onDismiss: () -> Unit) {
    androidx.compose.material3.DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        fun item(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, act: () -> Unit) =
            @Composable {
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(label) }, leadingIcon = { Icon(icon, null) },
                    onClick = { onDismiss(); act() },
                )
            }
        if (!t.done) {
            item(if (t.isExpect) "Happened" else "Done", Icons.Rounded.Check) { a.toggle(t) }()
            if (t.dueDay != LocalDate.now().toEpochDay()) item("Today", Icons.Rounded.Today) { a.moveToToday(t) }()
            item("Tomorrow", Icons.Rounded.Event) { a.moveToTomorrow(t) }()
            item("Pick date…", Icons.Rounded.CalendarMonth) { a.pickDate(t) }()
            if (t.dueDay != null && tree.children(t.id).isEmpty()) item("No date (any day)", Icons.Rounded.NightsStay) { a.someday(t) }()
            item(if (t.important) "Not important" else "Important", Icons.Rounded.Star) { a.setImportant(t, !t.important) }()
            if (!t.isExpect) item("Move to section…", Icons.Rounded.Folder) { a.moveToSection(t) }()
        } else {
            item("Not done", Icons.Rounded.Undo) { a.toggle(t) }()
        }
        item("Delete", Icons.Rounded.Delete) { a.delete(t) }()
    }
}

/** A task with its subtasks indented below it, folding open and shut. */
@Composable
fun TaskTree(
    t: Task, tree: Tree, a: Actions, open: SnapshotStateMap<Long, Boolean>,
    depth: Int = 0, showPath: Boolean = false,
) {
    val kids = tree.children(t.id)
    // Two levels open by default; deeper ones fold, showing how many are tucked away.
    val expanded = open[t.id] ?: (depth < 2)
    Box(Modifier.padding(start = (20 * depth).dp)) {
        RowFor(t, tree, a, showPath = showPath && depth == 0, trailing = if (kids.isNotEmpty()) {
            {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!expanded) HiddenBadge(tree.descendants(t.id).size)
                    IconButton(onClick = { open[t.id] = !expanded }) {
                        Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, if (expanded) "Fold" else "Unfold", tint = colors.onSurfaceVariant)
                    }
                }
            }
        } else null)
    }
    if (expanded) kids.forEach { c -> androidx.compose.runtime.key(c.id) { TaskTree(c, tree, a, open, depth + 1) } }
}

/** "+5": how many subtasks are folded away under a task. */
@Composable
fun HiddenBadge(n: Int) {
    Box(
        Modifier.background(colors.secondaryContainer, CircleShape).padding(horizontal = 8.dp, vertical = 2.dp),
    ) { Text("+$n", style = Type.tiny, color = colors.onSecondaryContainer) }
}

/** A ring with the percentage in the middle. */
@Composable
fun ProgressRing(fraction: Float, size: Int = 44, stroke: Int = 4, textSize: Int = 12) {
    Box(Modifier.size(size.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
            progress = { fraction.coerceIn(0f, 1f) },
            modifier = Modifier.size(size.dp),
            strokeWidth = stroke.dp,
            trackColor = colors.surfaceContainerHighest,
            color = colors.primary,
        )
        if (textSize > 0) Text("${(fraction * 100).toInt()}%", style = Type.tiny.copy(fontSize = textSize.sp), color = colors.onSurface)
    }
}

fun daysTo(d: LocalDate?): Long = d?.let { ChronoUnit.DAYS.between(LocalDate.now(), it) } ?: 0

/** An epic at a glance: name, date, countdown, progress and what's slipping. */
@Composable
fun EpicCard(e: Task, tree: Tree, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val (done, total) = tree.progress(e.id)
    val slipping = tree.slipping(e.id).size
    val week = tree.dueThisWeek(e.id).size
    val days = daysTo(e.dueDate)
    val tint = androidx.compose.ui.graphics.Color(app.pane.agenda.data.Palette.of(e))
    Column(
        modifier
            .background(colors.surfaceContainer, RoundedCornerShape(24.dp))
            .background(tint.copy(alpha = 0.16f), RoundedCornerShape(24.dp))
            .clickable(onClick = onOpen)
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(e.title, style = Type.section.copy(fontSize = 17.sp), color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(e.dueDate?.format(DMY), e.place.ifBlank { null }).joinToString(" · "),
                    style = Type.small, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            ProgressRing(if (total == 0) 0f else done.toFloat() / total)
        }
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.Bottom) {
            Text(
                when {
                    e.dueDate == null -> if (total == 0) "—" else "${done * 100 / total}%"
                    days > 0 -> days.toString()
                    days == 0L -> "Today"
                    else -> "Done"
                },
                style = Type.display.copy(fontSize = 30.sp, lineHeight = 32.sp), color = colors.onSurface,
            )
            if (e.dueDate == null) Text(if (total == 0) " no tasks yet" else " done", style = Type.small, color = colors.onSurfaceVariant, modifier = Modifier.padding(bottom = 4.dp))
            if (e.dueDate != null && days > 0) Text(if (days == 1L) " day to go" else " days to go", style = Type.small, color = colors.onSurfaceVariant, modifier = Modifier.padding(bottom = 4.dp))
        }
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (slipping > 0) {
                Row(
                    Modifier.background(colors.errorContainer, CircleShape).padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.History, null, tint = colors.onErrorContainer, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("$slipping slipping", style = Type.smallBold, color = colors.onErrorContainer)
                }
                Text("  · $week this week", style = Type.small, color = colors.onSurfaceVariant)
            } else {
                Text(if (week > 0) "On track · $week this week" else "On track", style = Type.small, color = colors.onSurfaceVariant)
            }
        }
    }
}

// ---- Today ----

@Composable
fun TodayPage(agenda: Agenda, version: Int, a: Actions, scroll: NestedScrollConnection) {
    val today = LocalDate.now()
    val now = System.currentTimeMillis()
    data class Data(val items: List<AgendaItem>, val tree: Tree, val doneToday: List<Task>)
    val data = load(version, Data(emptyList(), Tree(emptyList()), emptyList())) {
        val start = today.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        Data(agenda.agenda(today, today.plusDays(1)), agenda.tree(), agenda.db.doneTasks(100).filter { (it.doneAt ?: 0) >= start && !it.isSection })
    }
    val tree = data.tree
    val all = data.items
    val epics = tree.all.filter { it.isEpic && !it.done }.sortedBy { it.dueDay ?: Long.MAX_VALUE }
    val waiting = tree.all.filter { it.isExpect && !it.done }.sortedWith(compareBy({ it.dueDay ?: Long.MAX_VALUE }, { it.dueMinute ?: 1440 }))
    val waitingNow = waiting.count { (it.dueDay ?: Long.MAX_VALUE) <= today.toEpochDay() }
    fun notExpect(i: AgendaItem) = !(i is AgendaItem.TaskItem && i.task.isExpect)
    val overdue = all.filterIsInstance<AgendaItem.TaskItem>().filter { !it.task.isExpect && it.task.dueDate?.isBefore(today) == true }
    val todays = all.filter { it.day == today && it !in overdue && notExpect(it) && isOpen(it, now) }
    // Now: anything untimed, all-day, or starting within two hours. Later: the rest of today.
    val soon = now + 2 * 60 * 60_000L
    val nowItems = todays.filter { (startsAt(it) ?: 0L) <= soon }
    val laterItems = todays.filter { (startsAt(it) ?: 0L) > soon }
    val tomorrows = all.filter { it.day == today.plusDays(1) && notExpect(it) }
    val next = todays.firstOrNull { (startsAt(it) ?: 0L) > now }
    val someday = tree.someday()
    val anyDayTop = someday.filter { it.important }
    val anyDay = someday.filter { !it.important }
    val doneCount = data.doneToday.size
    val openCount = todays.count { it is AgendaItem.TaskItem } + overdue.size
    val allClear = overdue.isEmpty() && todays.isEmpty() && anyDayTop.isEmpty()
    // Which folded parts are open.
    var openParts by rememberSaveable { mutableStateOf(setOf<String>()) }
    fun isOpenPart(k: String) = k in openParts || (k == "waiting" && waitingNow > 0 && "waiting-closed" !in openParts)
    fun flip(k: String) {
        openParts = if (k == "waiting" && waitingNow > 0) {
            if (isOpenPart(k)) openParts + "waiting-closed" else openParts - "waiting-closed"
        } else if (k in openParts) openParts - k else openParts + k
    }
    val pad = Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp)

    LazyColumn(Modifier.fillMaxSize().nestedScroll(scroll), contentPadding = bottomRoom) {
        // Routines for today, then epics.
        item(key = "routines") { RoutinesStrip(agenda, version, a) }
        if (epics.isNotEmpty()) item(key = "epics") {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Epics", style = Type.section, color = colors.onSurface, modifier = Modifier.weight(1f))
                TextButton(onClick = a.allEpics) { Text("See all", style = Type.label) }
            }
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(epics, key = { it.id }) { e -> EpicCard(e, tree, { a.openEpic(e) }, Modifier.width(240.dp)) }
            }
        }
        // Overdue: one bar, sorted in one go.
        if (overdue.isNotEmpty()) item(key = "catchup") {
            Row(
                pad
                    .fillMaxWidth()
                    .background(colors.errorContainer, RoundedCornerShape(20.dp))
                    .clickable(onClick = a.catchUp)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.History, null, tint = colors.onErrorContainer)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("${overdue.size} overdue", style = Type.bodyMedium, color = colors.onErrorContainer)
                    Text(overdue.take(2).joinToString(", ") { it.task.title } + if (overdue.size > 2) "…" else "", style = Type.small, color = colors.onErrorContainer.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text("Catch up", style = Type.label, color = colors.onErrorContainer)
            }
        }
        if (allClear) {
            item(key = "clear") {
                Row(
                    pad
                        .fillMaxWidth()
                        .background(colors.primaryContainer, RoundedCornerShape(24.dp))
                        .padding(horizontal = 20.dp, vertical = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("All clear for today", style = Type.headline, color = colors.onPrimaryContainer)
                        val doneLine = when (doneCount) {
                            0 -> "Nothing due and nothing overdue."
                            1 -> "1 thing done, nothing overdue."
                            else -> "$doneCount things done, nothing overdue."
                        }
                        Text(
                            "$doneLine The ${if (LocalTime.now().hour >= 17) "evening" else "rest of the day"} is yours.",
                            style = Type.body, color = colors.onPrimaryContainer.copy(alpha = 0.85f), modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                    ProgressRing(1f, size = 56, stroke = 6, textSize = 14)
                }
            }
        } else {
            item(key = "now") {
                SectionCard(
                    "Now", Icons.Rounded.Today, null, modifier = pad,
                    action = {
                        // Today's progress: done out of done + still open.
                        val total = doneCount + openCount
                        if (total > 0) Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("$doneCount of $total", style = Type.small, color = colors.onSurfaceVariant)
                            Spacer(Modifier.width(8.dp))
                            ProgressRing(doneCount.toFloat() / total, size = 28, stroke = 3, textSize = 0)
                        }
                    },
                ) {
                    if (nowItems.isEmpty() && anyDayTop.isEmpty()) {
                        Text(
                            if (laterItems.isNotEmpty()) "Nothing right now. Next: ${laterItems.first().let { inText(startsAt(it) ?: now, now).removePrefix("Next, ") }}."
                            else "Nothing planned. Tap + and type something like \"call mom 6pm\".",
                            style = Type.small, color = colors.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp),
                        )
                    }
                    anyDayTop.forEach { t -> androidx.compose.runtime.key("i${t.id}") { RowFor(t, tree, a) } }
                    nowItems.forEach { item -> TodayItem(item, item == next, now, tree, a) }
                }
            }
            item(key = "tip-longpress") {
                Tip(agenda.prefs, "longpress", "Long-press any task to move it to tomorrow, pick a date, file it in a section or delete it.", Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp))
            }
            if (laterItems.isNotEmpty()) item(key = "later") {
                SectionCard("Later today", Icons.Rounded.Schedule, laterItems.size, modifier = pad) {
                    laterItems.forEach { item -> TodayItem(item, item == next, now, tree, a) }
                }
            }
        }
        // Done today, folded.
        if (doneCount > 0) item(key = "done") {
            Column(pad.fillMaxWidth().background(colors.surfaceContainerLow, RoundedCornerShape(20.dp))) {
                Row(
                    Modifier.fillMaxWidth().clickable { flip("done") }.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.CheckCircle, null, tint = colors.primary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("$doneCount done today", style = Type.bodyMedium, color = colors.onSurface, modifier = Modifier.weight(1f))
                    Icon(if (isOpenPart("done")) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = colors.onSurfaceVariant)
                }
                if (isOpenPart("done")) Column(Modifier.padding(horizontal = 12.dp)) {
                    data.doneToday.forEach { t -> androidx.compose.runtime.key("d${t.id}") { RowFor(t, tree, a) } }
                }
            }
        }
        // Tomorrow, Any day and Waiting: folded until you want them.
        item(key = "more") {
            Row(pad.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FoldChip("Tomorrow", tomorrows.size, isOpenPart("tomorrow"), Modifier.weight(1f)) { flip("tomorrow") }
                FoldChip("Any day", anyDay.size, isOpenPart("anyday"), Modifier.weight(1f)) { flip("anyday") }
                FoldChip("Waiting", waiting.size, isOpenPart("waiting"), Modifier.weight(1f), alert = waitingNow > 0) { flip("waiting") }
            }
        }
        if (isOpenPart("tomorrow")) item(key = "tomorrow") {
            SectionCard("Tomorrow, " + today.plusDays(1).format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())), Icons.Rounded.Event, tomorrows.size, modifier = pad) {
                if (tomorrows.isEmpty()) Text("Nothing yet. Long-press a task and pick Tomorrow to move it here.", style = Type.small, color = colors.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp))
                tomorrows.forEach { item ->
                    when (item) {
                        is AgendaItem.EventItem -> EventRow(item, { a.openEvent(item) })
                        is AgendaItem.TaskItem -> RowFor(item.task, tree, a)
                    }
                }
            }
        }
        if (isOpenPart("anyday")) item(key = "anyday") {
            SectionCard("Any day", Icons.Rounded.NightsStay, anyDay.size, modifier = pad) {
                if (anyDay.isEmpty()) Text("Tasks with no date land here. Add one without a day, like \"read that book\".", style = Type.small, color = colors.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp))
                anyDay.take(8).forEach { t -> androidx.compose.runtime.key("a${t.id}") { RowFor(t, tree, a) } }
                if (anyDay.size > 8) {
                    TextButton(onClick = a.allTasks, modifier = Modifier.padding(start = 40.dp)) {
                        Text("+${anyDay.size - 8} more · see all tasks", style = Type.label)
                    }
                }
            }
        }
        if (isOpenPart("waiting")) item(key = "waiting") {
            SectionCard("Waiting on", Icons.Rounded.HourglassTop, waiting.size, modifier = pad) {
                if (waiting.isEmpty()) Text("Nothing you're waiting on. Try \"expect Ravi to call tomorrow\" in quick add.", style = Type.small, color = colors.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp))
                waiting.forEach { e ->
                    RowFor(e, tree, a)
                    if ((e.dueDay ?: Long.MAX_VALUE) <= today.toEpochDay()) Row(Modifier.padding(start = 52.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (e.followupId != null) {
                            val f = e.followupId?.let { tree.byId[it] }
                            Text(
                                if (f != null && !f.done) "Follow-up: ${f.title}" else "Followed up",
                                style = Type.small, color = colors.primary,
                                modifier = Modifier.clickable { f?.let { a.openTask(it) } },
                            )
                        } else {
                            androidx.compose.material3.FilledTonalButton(onClick = { a.toggle(e) }, modifier = Modifier.height(36.dp)) {
                                Text("It happened", style = Type.label)
                            }
                            androidx.compose.material3.OutlinedButton(onClick = { a.notYet(e) }, modifier = Modifier.height(36.dp)) {
                                Text("Not yet", style = Type.label)
                            }
                        }
                    }
                }
            }
        }
        if (epics.isEmpty()) item(key = "newepic") {
            Row(
                pad
                    .fillMaxWidth()
                    .border(1.dp, colors.outlineVariant, RoundedCornerShape(24.dp))
                    .clickable(onClick = a.newEpic)
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Add, null, tint = colors.primary)
                Spacer(Modifier.width(12.dp))
                Text("Planning something big? A wedding, a move, a trip. Make it an epic.", style = Type.small, color = colors.onSurfaceVariant)
            }
        }
    }
}

/** One of today's items, highlighted when it's the next thing coming up. */
@Composable
private fun TodayItem(item: AgendaItem, isNext: Boolean, now: Long, tree: Tree, a: Actions) {
    Column(
        if (isNext) Modifier
            .padding(bottom = 4.dp)
            .fillMaxWidth()
            .background(colors.primaryContainer, RoundedCornerShape(20.dp))
            .padding(start = 8.dp, end = 8.dp, top = 8.dp)
        else Modifier
    ) {
        if (isNext) {
            Row(Modifier.padding(start = if (item is AgendaItem.TaskItem) 8.dp else 58.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.ArrowForward, null, tint = colors.onPrimaryContainer, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(inText(startsAt(item) ?: now, now), style = Type.smallBold, color = colors.onPrimaryContainer)
            }
        }
        when (item) {
            is AgendaItem.EventItem -> EventRow(item, { a.openEvent(item) }, onPrimary = isNext)
            is AgendaItem.TaskItem -> RowFor(item.task, tree, a, onPrimary = isNext)
        }
    }
}

/** A folded part of Today: tap to open or close it. */
@Composable
private fun FoldChip(label: String, count: Int, open: Boolean, modifier: Modifier = Modifier, alert: Boolean = false, onClick: () -> Unit) {
    Row(
        modifier
            .heightIn(min = 48.dp)
            .background(
                when { open -> colors.secondaryContainer; alert -> colors.tertiaryContainer; else -> colors.surfaceContainer },
                RoundedCornerShape(16.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(label, style = Type.label, color = colors.onSurface, maxLines = 1)
        Spacer(Modifier.width(6.dp))
        Text("$count", style = Type.smallBold, color = if (alert) colors.tertiary else colors.onSurfaceVariant)
    }
}

// ---- Tasks ----

/** The day a task counts as due: its own, or for a parent with none, its earliest open subtask's. */
private fun effectiveDue(t: Task, tree: Tree): Long? =
    t.dueDay ?: tree.descendants(t.id).filter { !it.done }.mapNotNull { it.dueDay }.minOrNull()

@Composable
fun TasksPage(agenda: Agenda, version: Int, a: Actions, scroll: NestedScrollConnection) {
    val today = LocalDate.now().toEpochDay()
    data class Data(val tree: Tree, val done: List<Task>)
    val data = load(version, Data(Tree(emptyList()), emptyList())) { Data(agenda.tree(), agenda.db.doneTasks(50)) }
    val tree = data.tree
    var showDone by rememberSaveable { mutableStateOf(false) }
    val open = remember { mutableStateMapOf<Long, Boolean>() }

    // Your own tasks as trees (top level), plus epic tasks that have a date, shown with their path.
    val roots = tree.all.filter { it.parentId == null && !it.isEpic && !it.isSection && !it.done && !it.isExpect }
    val sections = tree.ownSections().filter { !it.done }
    var addingTo by remember { mutableStateOf<Long?>(null) }
    var line by remember { mutableStateOf("") }
    var newSection by remember { mutableStateOf(false) }
    val waits = tree.all.filter { it.isExpect && !it.done }.sortedWith(compareBy({ it.dueDay ?: Long.MAX_VALUE }, { it.dueMinute ?: 1440 }))
    val epicDated = tree.all.filter { t ->
        !t.done && !t.isEpic && !t.isSection && !t.isExpect && t.dueDay != null && tree.groupOf(t) != null && tree.children(t.id).none { !it.done }
    }
    data class Entry(val task: Task, val due: Long?, val isRoot: Boolean)
    // Undated to-dos inside epics can be done any day too. (Your own sections show theirs below.)
    val epicSomeday = tree.someday().filter { tree.epicOf(it) != null }
    val entries = roots.map { Entry(it, effectiveDue(it, tree), true) } + epicDated.map { Entry(it, it.dueDay, false) } +
        epicSomeday.map { Entry(it, null, false) }
    fun overdue(e: Entry) = (e.due != null && e.due < today) || (e.due == today && e.task.isOverdue())
    val groups = listOf(
        Triple("Overdue", Icons.Rounded.Error, entries.filter { overdue(it) }),
        Triple("Today", Icons.Rounded.Today, entries.filter { it.due == today && !overdue(it) }),
        Triple("Waiting on", Icons.Rounded.HourglassTop, waits.map { Entry(it, it.dueDay, false) }),
        Triple("Upcoming", Icons.Rounded.Event, entries.filter { (it.due ?: 0) > today }),
        Triple("Someday", Icons.Rounded.NightsStay, entries.filter { it.due == null }),
    ).map { (n, i, l) -> Triple(n, i, l.sortedWith(compareBy<Entry>({ it.due ?: Long.MAX_VALUE }, { it.task.dueMinute ?: 1440 }, { !it.task.important }))) }
        .filter { it.third.isNotEmpty() }

    LazyColumn(Modifier.fillMaxSize().nestedScroll(scroll), contentPadding = bottomRoom) {
        item(key = "tip-sections") {
            Tip(agenda.prefs, "sections", "Group your tasks with + Section, like Home or Office. All tasks shows everything, epics and done ones included.", Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp))
        }
        item(key = "all") {
            // Scrolls sideways if the screen is too narrow for all of them.
            Row(
                Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                androidx.compose.material3.OutlinedButton(onClick = a.openRoutines, modifier = Modifier.height(36.dp)) {
                    Icon(Icons.Rounded.Repeat, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Routines", style = Type.label)
                }
                androidx.compose.material3.OutlinedButton(onClick = { newSection = true; addingTo = null; line = "" }, modifier = Modifier.height(36.dp)) {
                    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Section", style = Type.label)
                }
                androidx.compose.material3.FilledTonalButton(onClick = a.allTasks, modifier = Modifier.height(36.dp)) {
                    Icon(Icons.Rounded.ViewList, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("All tasks", style = Type.label)
                }
            }
        }
        if (entries.isEmpty() && waits.isEmpty()) item {
            Text("All clear. Tap + to add a task.", style = Type.body, color = colors.onSurfaceVariant, modifier = Modifier.padding(start = 24.dp, top = 24.dp))
        }
        groups.forEachIndexed { i, (name, icon, list) ->
            item(key = "g$name") {
                SectionCard(name, icon, list.size, error = name == "Overdue", modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = if (i == 0) 8.dp else 12.dp)) {
                    list.forEach { e ->
                        androidx.compose.runtime.key(e.task.id) {
                            if (e.isRoot && tree.hasChildren(e.task.id)) {
                                TaskTree(e.task, tree, a, open)
                            } else {
                                RowFor(e.task, tree, a)
                            }
                        }
                    }
                }
            }
        }
        // Your own sections: groups of tasks, each with a line to add to it.
        if (newSection) item(key = "newsec") {
            androidx.compose.material3.OutlinedTextField(
                value = line, onValueChange = { line = it }, placeholder = { Text("Section name, e.g. Home, Office") },
                singleLine = true, shape = RoundedCornerShape(16.dp), textStyle = Type.body,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Words,
                    imeAction = androidx.compose.ui.text.input.ImeAction.Done,
                ),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = {
                    if (line.isNotBlank()) agenda.addTask(Task(title = line.trim(), isSection = true))
                    line = ""; newSection = false
                }),
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp),
            )
        }
        items(sections, key = { "sec${it.id}" }) { s ->
            Box(Modifier.padding(top = 6.dp)) {
                SectionBlock(s, tree, a, open, addingTo == s.id, line, { line = it }, {
                    addingTo = if (addingTo == s.id) null else s.id; line = ""
                }, {
                    if (line.isNotBlank()) { agenda.addSubtask(s.id, line); line = "" }
                })
            }
        }
        if (data.done.isNotEmpty()) item(key = "done") {
            SectionCard(null, modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp)) {
                Row(
                    Modifier.fillMaxWidth().clickable { showDone = !showDone }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.CheckCircle, null, tint = colors.primary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Completed (${data.done.size})", style = Type.section, color = colors.onSurface, modifier = Modifier.weight(1f))
                    Icon(if (showDone) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = colors.onSurfaceVariant)
                }
                AnimatedVisibility(showDone) {
                    Column { data.done.forEach { t -> RowFor(t, tree, a) } }
                }
            }
        }
    }
}

// ---- Calendar ----

/** The Sunday a week starts on. */
fun weekStartOf(d: LocalDate): LocalDate = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))

private const val WEEK_PAGES = 1040
private const val WEEK_HOME = 520

/**
 * One week at a time. Swipe the week strip (only the strip) to move between weeks; the list below
 * follows. Tap a day to jump to it in the list.
 */
@Composable
fun CalendarPage(
    agenda: Agenda, version: Int, a: Actions, scroll: NestedScrollConnection,
    week: LocalDate, onWeek: (LocalDate) -> Unit,
) {
    val today = LocalDate.now()
    val zone = ZoneId.systemDefault()
    val home = weekStartOf(today)
    val weekPager = androidx.compose.foundation.pager.rememberPagerState(
        initialPage = WEEK_HOME + ChronoUnit.WEEKS.between(home, week).toInt()
    ) { WEEK_PAGES }
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // The strip drives the week; a week set from outside (the Today button) moves the strip.
    androidx.compose.runtime.LaunchedEffect(weekPager.currentPage) {
        onWeek(home.plusWeeks((weekPager.currentPage - WEEK_HOME).toLong()))
    }
    androidx.compose.runtime.LaunchedEffect(week) {
        val target = WEEK_HOME + ChronoUnit.WEEKS.between(home, week).toInt()
        if (weekPager.currentPage != target) weekPager.animateScrollToPage(target)
    }
    val items by produceState(emptyList<AgendaItem>(), version, week) {
        value = withContext(Dispatchers.IO) { agenda.agenda(week, week.plusDays(6), includeOverdue = false) }
    }
    val byDay = items.groupBy { it.day }
    val days = (0 until 7).map { week.plusDays(it.toLong()) }

    LazyColumn(Modifier.fillMaxSize().nestedScroll(scroll), state = list, contentPadding = bottomRoom) {
        item(key = "strip") {
            Column {
                androidx.compose.foundation.pager.HorizontalPager(
                    state = weekPager,
                    modifier = Modifier.fillMaxWidth(),
                    beyondViewportPageCount = 1,
                ) { p ->
                    val ws = home.plusWeeks((p - WEEK_HOME).toLong())
                    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 4.dp)) {
                        (0 until 7).forEach { i ->
                            val d = ws.plusDays(i.toLong())
                            val isToday = d == today
                            val dots = if (ws == week) byDay[d].orEmpty().take(3).map { dotColor(it) } else emptyList()
                            Column(
                                Modifier
                                    .weight(1f)
                                    .dayDrop(d, a)
                                    .clickable(enabled = ws == week) {
                                        val idx = days.indexOf(d)
                                        if (idx >= 0) scope.launch { list.animateScrollToItem(1 + idx) }
                                    },
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(d.format(DateTimeFormatter.ofPattern("EEEEE", Locale.getDefault())), style = Type.tiny, color = colors.onSurfaceVariant)
                                Box(
                                    Modifier
                                        .padding(top = 6.dp)
                                        .size(40.dp)
                                        .background(if (isToday) colors.primaryContainer else Color.Transparent, CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        d.dayOfMonth.toString(), style = Type.bodyMedium,
                                        color = when {
                                            isToday -> colors.onPrimaryContainer
                                            d.isBefore(today) -> colors.onSurfaceVariant.copy(alpha = 0.5f)
                                            else -> colors.onSurface
                                        },
                                    )
                                }
                                Row(Modifier.height(10.dp).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                    dots.forEach { c -> Dot(c, 5) }
                                }
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${week.format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()))} – " +
                            week.plusDays(6).format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())) +
                            "  ·  ${items.size} planned",
                        style = Type.small, color = colors.onSurfaceVariant, modifier = Modifier.weight(1f),
                    )
                    if (week != home) {
                        TextButton(onClick = { onWeek(home) }) { Text("This week", style = Type.label) }
                    }
                }
            }
        }
        item(key = "tip-drag") {
            Tip(agenda.prefs, "drag", "Long-press a task and drag it onto another day, here or on the week strip, to move it.", Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp))
        }
        days.forEach { day ->
            item(key = "d$day") {
                val list2 = byDay[day].orEmpty()
                if (list2.isEmpty()) {
                    Row(Modifier.fillMaxWidth().dayDrop(day, a).padding(start = 8.dp, end = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.width(52.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(day.format(DateTimeFormatter.ofPattern("EEE", Locale.getDefault())), style = Type.small, color = colors.onSurfaceVariant)
                            Text(day.dayOfMonth.toString(), style = Type.title, color = if (day == today) colors.primary else colors.onSurfaceVariant)
                        }
                        Text("Nothing planned", style = Type.small, color = colors.onSurfaceVariant.copy(alpha = 0.7f))
                    }
                } else {
                    DayBlock(day, today, list2, zone, a)
                }
            }
        }
    }
}

@Composable
private fun dotColor(i: AgendaItem): Color = when (i) {
    is AgendaItem.EventItem -> if (i.color != 0) Color(i.color) else colors.primary
    is AgendaItem.TaskItem -> colors.onSurfaceVariant
}

@Composable
private fun DayBlock(day: LocalDate, today: LocalDate, list: List<AgendaItem>, zone: ZoneId, a: Actions) {
    Row(Modifier.fillMaxWidth().dayDrop(day, a).padding(start = 8.dp, end = 12.dp, bottom = 8.dp)) {
        Column(Modifier.width(52.dp).padding(top = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(day.format(DateTimeFormatter.ofPattern("EEE", Locale.getDefault())), style = Type.small, color = colors.onSurfaceVariant)
            val isToday = day == today
            Box(
                Modifier
                    .padding(top = 2.dp)
                    .size(36.dp)
                    .background(if (isToday) colors.primaryContainer else Color.Transparent, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(day.dayOfMonth.toString(), style = Type.title, color = if (isToday) colors.onPrimaryContainer else colors.onSurface)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            list.forEach { item ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .background(colors.surfaceContainer, RoundedCornerShape(16.dp))
                        .then(if (item is AgendaItem.TaskItem) Modifier.taskDrag(item.task.id) else Modifier)
                        .clickable {
                            when (item) {
                                is AgendaItem.EventItem -> a.openEvent(item)
                                is AgendaItem.TaskItem -> a.openTask(item.task)
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    when (item) {
                        is AgendaItem.EventItem -> CalendarEvent(item, zone)
                        is AgendaItem.TaskItem -> CalendarTask(item.task, a)
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarEvent(e: AgendaItem.EventItem, zone: ZoneId) {
    val bar = if (e.color != 0) Color(e.color) else colors.primary
    Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(4.dp).height(38.dp).background(bar, RoundedCornerShape(2.dp)))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(e.title, style = Type.body, color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val time = if (e.allDay) "All day" else
                Instant.ofEpochMilli(e.start).atZone(zone).format(TIME) + "–" + Instant.ofEpochMilli(e.end).atZone(zone).format(TIME)
            val meta = listOf(time, e.location, calendarLabel(e).removeSuffix(" calendar")).filter { it.isNotBlank() }.joinToString(" · ")
            Text(meta, style = Type.small, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun CalendarTask(t: Task, a: Actions) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        RoundCheck(t.done, "Mark ${t.title} done") { a.toggle(t) }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    t.title, style = Type.body, color = if (t.done) colors.onSurfaceVariant else colors.onSurface,
                    textDecoration = if (t.done) TextDecoration.LineThrough else null,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                )
                if (t.important) { Spacer(Modifier.width(8.dp)); Dot(colors.tertiary) }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                t.dueTime?.let {
                    Icon(Icons.Rounded.Schedule, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(14.dp))
                    Text(it.format(TIME), style = Type.small, color = colors.onSurfaceVariant)
                }
                if (t.repeat != Repeat.NONE) Icon(Icons.Rounded.Repeat, "Repeats", tint = colors.onSurfaceVariant, modifier = Modifier.size(14.dp))
            }
        }
    }
}


// ---- Drag a task onto a day ----

private const val DRAG_LABEL = "agenda-task"

/** Long-press and drag a task to pick it up. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun Modifier.taskDrag(taskId: Long): Modifier = dragAndDropSource {
    detectDragGesturesAfterLongPress(
        onDragStart = {
            startTransfer(
                androidx.compose.ui.draganddrop.DragAndDropTransferData(
                    android.content.ClipData.newPlainText(DRAG_LABEL, taskId.toString())
                )
            )
        },
        onDrag = { _, _ -> },
    )
}

/** A day a dragged task can be dropped on: it moves there, with Undo. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun Modifier.dayDrop(day: LocalDate, a: Actions): Modifier {
    var over by remember { mutableStateOf(false) }
    val target = remember(day) {
        object : androidx.compose.ui.draganddrop.DragAndDropTarget {
            override fun onEntered(event: androidx.compose.ui.draganddrop.DragAndDropEvent) { over = true }
            override fun onExited(event: androidx.compose.ui.draganddrop.DragAndDropEvent) { over = false }
            override fun onEnded(event: androidx.compose.ui.draganddrop.DragAndDropEvent) { over = false }
            override fun onDrop(event: androidx.compose.ui.draganddrop.DragAndDropEvent): Boolean {
                over = false
                val clip = event.toAndroidDragEvent().clipData ?: return false
                val id = clip.getItemAt(0)?.text?.toString()?.toLongOrNull() ?: return false
                a.moveToDay(id, day)
                return true
            }
        }
    }
    return this
        .dragAndDropTarget(
            shouldStartDragAndDrop = { e -> e.toAndroidDragEvent().clipDescription?.label == DRAG_LABEL },
            target = target,
        )
        .then(if (over) Modifier.background(colors.primary.copy(alpha = 0.14f), RoundedCornerShape(16.dp)) else Modifier)
}
