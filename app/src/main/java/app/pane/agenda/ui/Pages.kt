@file:OptIn(ExperimentalMaterial3Api::class)

package app.pane.agenda.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pane.agenda.data.Agenda
import app.pane.agenda.data.AgendaItem
import app.pane.agenda.data.Repeat
import app.pane.agenda.data.Task
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** What the pages do when something is tapped. */
class Actions(
    val toggle: (Task) -> Unit,
    val openTask: (Task) -> Unit,
    val openEvent: (AgendaItem.EventItem) -> Unit,
    val moveToToday: (Task) -> Unit,
    val moveToTomorrow: (Task) -> Unit,
    val page: (Int) -> Unit,
    val notifications: () -> Unit,
    val settings: () -> Unit,
)

@Composable
private fun <T> load(version: Int, initial: T, block: () -> T): T {
    val state by produceState(initial, version) { value = withContext(Dispatchers.IO) { block() } }
    return state
}

private val TIME = DateTimeFormatter.ofPattern("HH:mm")
private val bottomRoom = PaddingValues(bottom = 128.dp)

private fun greeting(): String = when (LocalTime.now().hour) {
    in 4..11 -> "Good morning"
    in 12..16 -> "Good afternoon"
    else -> "Good evening"
}

private fun itemKey(i: AgendaItem) = when (i) {
    is AgendaItem.TaskItem -> "task${i.task.id}"
    is AgendaItem.EventItem -> i.key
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
        min < 24 * 60 -> "Next, in ${min / 60} h ${if (min % 60 > 0) "${min % 60} min" else ""}".trim()
        else -> "Next"
    }
}

// ---- Today ----

@Composable
fun TodayPage(agenda: Agenda, version: Int, a: Actions) {
    val today = LocalDate.now()
    val now = System.currentTimeMillis()
    val all = load(version, emptyList()) { agenda.agenda(today, today.plusDays(1)) }
    val doneToday = load(version, 0) {
        val start = today.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        agenda.db.doneTasks(100).count { (it.doneAt ?: 0) >= start }
    }
    val overdue = all.filterIsInstance<AgendaItem.TaskItem>().filter { it.task.dueDate?.isBefore(today) == true }
    val todays = all.filter { it.day == today && it !in overdue }
    val tomorrows = all.filter { it.day == today.plusDays(1) }
    // The next thing coming up: the first open item with a time still ahead.
    val next = todays.filter { isOpen(it, now) }.firstOrNull { (startsAt(it) ?: 0L) > now }
    val openToday = todays.count { isOpen(it, now) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = bottomRoom) {
        item {
            MainHeader(
                today.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault())),
                greeting(), 0, a.page, a.notifications, a.settings,
            )
        }
        val allClear = overdue.isEmpty() && openToday == 0
        if (allClear) {
            item {
                Column(
                    Modifier
                        .padding(start = 12.dp, end = 12.dp, top = 20.dp)
                        .fillMaxWidth()
                        .background(colors.primaryContainer, RoundedCornerShape(24.dp))
                        .padding(horizontal = 20.dp, vertical = 24.dp)
                ) {
                    Box(
                        Modifier.size(48.dp).background(colors.onPrimaryContainer.copy(alpha = 0.12f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Rounded.CheckCircle, null, tint = colors.onPrimaryContainer, modifier = Modifier.size(28.dp)) }
                    Text("All clear for today", style = Type.headline, color = colors.onPrimaryContainer, modifier = Modifier.padding(top = 16.dp))
                    val doneLine = when (doneToday) {
                        0 -> "Nothing due and nothing overdue."
                        1 -> "1 thing done, nothing overdue."
                        else -> "$doneToday things done, nothing overdue."
                    }
                    Text(
                        "$doneLine The ${if (LocalTime.now().hour >= 17) "evening" else "rest of the day"} is yours.",
                        style = Type.body, color = colors.onPrimaryContainer.copy(alpha = 0.85f), modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        } else {
            if (overdue.isNotEmpty()) item {
                SectionCard("Overdue", Icons.Rounded.Error, overdue.size, error = true, modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 20.dp)) {
                    overdue.forEach { o ->
                        TaskRow(o.task, { a.toggle(o.task) }, { a.openTask(o.task) }, trailing = {
                            IconButton(onClick = { a.moveToToday(o.task) }) {
                                Icon(Icons.Rounded.Today, "Move to today", tint = colors.onErrorContainer)
                            }
                        })
                    }
                }
            }
            item {
                SectionCard(
                    "Today", Icons.Rounded.Today, openToday,
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = if (overdue.isEmpty()) 20.dp else 12.dp),
                ) {
                    if (todays.isEmpty()) {
                        Text("Nothing planned. Tap + to add something.", style = Type.small, color = colors.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp))
                    }
                    todays.forEach { item ->
                        val isNext = item == next
                        Column(
                            if (isNext) Modifier
                                .padding(bottom = 4.dp)
                                .fillMaxWidth()
                                .background(colors.primaryContainer, RoundedCornerShape(20.dp))
                                .padding(start = 8.dp, end = 8.dp, top = 8.dp)
                            else Modifier
                        ) {
                            if (isNext) {
                                Row(Modifier.padding(start = 58.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.ArrowForward, null, tint = colors.onPrimaryContainer, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(inText(startsAt(item) ?: now, now), style = Type.smallBold, color = colors.onPrimaryContainer)
                                }
                            }
                            when (item) {
                                is AgendaItem.EventItem -> EventRow(item, { a.openEvent(item) }, onPrimary = isNext)
                                is AgendaItem.TaskItem -> Box(Modifier.padding(start = 58.dp)) {
                                    TaskRow(item.task, { a.toggle(item.task) }, { a.openTask(item.task) }, onPrimary = isNext)
                                }
                            }
                        }
                    }
                }
            }
        }
        item {
            val title = if (allClear) "Tomorrow, " + today.plusDays(1).format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())) else "Tomorrow"
            SectionCard(title, Icons.Rounded.Event, if (allClear) tomorrows.size else null, modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp)) {
                if (tomorrows.isEmpty()) {
                    Text("Nothing yet.", style = Type.small, color = colors.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp))
                }
                tomorrows.forEach { item ->
                    when (item) {
                        is AgendaItem.EventItem -> EventRow(item, { a.openEvent(item) })
                        is AgendaItem.TaskItem -> Box(Modifier.padding(start = 58.dp)) {
                            TaskRow(item.task, { a.toggle(item.task) }, { a.openTask(item.task) })
                        }
                    }
                }
            }
        }
    }
}

// ---- Tasks ----

@Composable
private fun SwipeTask(task: Task, a: Actions) {
    val state = rememberSwipeToDismissBoxState(confirmValueChange = { v ->
        when (v) {
            SwipeToDismissBoxValue.StartToEnd -> a.toggle(task)
            SwipeToDismissBoxValue.EndToStart -> a.moveToTomorrow(task)
            else -> Unit
        }
        false // The list redraws from the data; the row snaps back.
    })
    SwipeToDismissBox(
        state = state,
        backgroundContent = {
            val toStart = state.dismissDirection == SwipeToDismissBoxValue.EndToStart
            Row(
                Modifier
                    .fillMaxSize()
                    .background(if (toStart) colors.secondaryContainer else colors.primaryContainer, RoundedCornerShape(16.dp))
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (toStart) Arrangement.End else Arrangement.Start,
            ) {
                Text(
                    if (toStart) "Tomorrow" else "Done",
                    style = Type.label,
                    color = if (toStart) colors.onSecondaryContainer else colors.onPrimaryContainer,
                )
            }
        },
    ) {
        Box(Modifier.background(colors.surfaceContainer)) {
            TaskRow(task, { a.toggle(task) }, { a.openTask(task) })
        }
    }
}

@Composable
fun TasksPage(agenda: Agenda, version: Int, a: Actions) {
    val today = LocalDate.now()
    val open = load(version, emptyList()) { agenda.openTasksSorted() }
    val done = load(version, emptyList()) { agenda.db.doneTasks(50) }
    var showDone by rememberSaveable { mutableStateOf(false) }
    var hint by remember { mutableStateOf(!agenda.prefs.sp.getBoolean("swipe_hint_seen", false)) }
    val t = today.toEpochDay()
    val overdue = open.filter { it.isOverdue() }
    val todays = open.filter { it.dueDay == t && !it.isOverdue() }
    val upcoming = open.filter { (it.dueDay ?: 0L) > t }
    val someday = open.filter { it.dueDay == null }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = bottomRoom) {
        item {
            val over = if (overdue.isNotEmpty()) " · ${overdue.size} overdue" else ""
            MainHeader("${open.size} open$over", "Tasks", 1, a.page, a.notifications, a.settings)
        }
        if (hint && open.isNotEmpty()) item {
            Row(
                Modifier
                    .padding(start = 12.dp, end = 12.dp, top = 20.dp)
                    .fillMaxWidth()
                    .background(colors.secondaryContainer, RoundedCornerShape(20.dp))
                    .padding(start = 16.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Swipe right for Done, left for Tomorrow",
                    style = Type.small, color = colors.onSecondaryContainer, modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { hint = false; agenda.prefs.sp.edit().putBoolean("swipe_hint_seen", true).apply() }) {
                    Icon(Icons.Rounded.Close, "Dismiss", tint = colors.onSecondaryContainer)
                }
            }
        }
        if (open.isEmpty()) item {
            Text(
                "All clear. Tap + to add a task.", style = Type.body, color = colors.onSurfaceVariant,
                modifier = Modifier.padding(start = 24.dp, top = 24.dp),
            )
        }
        val groups = listOf(
            Triple("Overdue", Icons.Rounded.Error, overdue),
            Triple("Today", Icons.Rounded.Today, todays),
            Triple("Upcoming", Icons.Rounded.Event, upcoming),
            Triple("Someday", Icons.Rounded.NightsStay, someday),
        ).filter { it.third.isNotEmpty() }
        groups.forEachIndexed { i, (name, icon, list) ->
            item(key = "g$name") {
                SectionCard(
                    name, icon, list.size, error = name == "Overdue",
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = if (i == 0) 16.dp else 12.dp),
                ) {
                    list.forEach { task -> androidx.compose.runtime.key(task.id) { SwipeTask(task, a) } }
                }
            }
        }
        if (done.isNotEmpty()) item(key = "done") {
            SectionCard(
                null, modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().clickable { showDone = !showDone }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.CheckCircle, null, tint = colors.primary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Completed (${done.size})", style = Type.section, color = colors.onSurface, modifier = Modifier.weight(1f))
                    Icon(if (showDone) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = colors.onSurfaceVariant)
                }
                AnimatedVisibility(showDone) {
                    Column { done.forEach { task -> TaskRow(task, { a.toggle(task) }, { a.openTask(task) }) } }
                }
            }
        }
    }
}

// ---- Calendar ----

@Composable
fun CalendarPage(agenda: Agenda, version: Int, a: Actions) {
    val today = LocalDate.now()
    val zone = ZoneId.systemDefault()
    val items = load(version, emptyList()) { agenda.agenda(today, today.plusDays(27), includeOverdue = false) }
    val byDay = items.groupBy { it.day }
    val weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))

    LazyColumn(Modifier.fillMaxSize(), contentPadding = bottomRoom) {
        item {
            MainHeader(
                "Next four weeks",
                today.format(DateTimeFormatter.ofPattern("MMMM", Locale.getDefault())),
                2, a.page, a.notifications, a.settings,
            )
        }
        // The week at a glance.
        item {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 8.dp)) {
                (0 until 7).forEach { i ->
                    val d = weekStart.plusDays(i.toLong())
                    val isToday = d == today
                    val dots = byDay[d].orEmpty().take(3).map { dotColor(it) }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            d.format(DateTimeFormatter.ofPattern("EEEEE", Locale.getDefault())),
                            style = Type.tiny, color = colors.onSurfaceVariant,
                        )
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
        if (byDay.isEmpty()) item {
            Text("Nothing in the next four weeks.", style = Type.body, color = colors.onSurfaceVariant, modifier = Modifier.padding(24.dp))
        }
        var lastWeek = -1L
        byDay.forEach { (day, list) ->
            val week = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY)).toEpochDay()
            if (week != lastWeek) {
                lastWeek = week
                val ws = LocalDate.ofEpochDay(week)
                val label = if (ws == weekStart) "This week" else {
                    val we = ws.plusDays(6)
                    "${ws.dayOfMonth} – ${we.dayOfMonth} ${we.format(DateTimeFormatter.ofPattern("MMM", Locale.getDefault()))}"
                }
                item(key = "w$week") {
                    Text(label, style = Type.smallBold, color = colors.onSurface, modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp))
                }
            }
            item(key = "d$day") { DayBlock(day, today, list, zone, a) }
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
    Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 12.dp, bottom = 8.dp)) {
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
