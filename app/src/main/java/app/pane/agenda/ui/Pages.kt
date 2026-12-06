package app.pane.agenda.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.pane.agenda.data.Agenda
import app.pane.agenda.data.AgendaItem
import app.pane.agenda.data.Task
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** What a page does when a row is tapped. */
class RowActions(
    val toggle: (Task) -> Unit,
    val openTask: (Task) -> Unit,
    val openEvent: (AgendaItem.EventItem) -> Unit,
)

@Composable
private fun <T> load(version: Int, initial: T, block: () -> T): T {
    val state by produceState(initial, version) { value = withContext(Dispatchers.IO) { block() } }
    return state
}

@Composable
private fun Empty(text: String) {
    Text(text, style = Metro.body, color = Metro.Dim, modifier = Modifier.padding(20.dp))
}

@Composable
private fun ItemRow(item: AgendaItem, today: LocalDate, actions: RowActions) {
    when (item) {
        is AgendaItem.TaskItem -> TaskRow(item.task, today, { actions.toggle(item.task) }, { actions.openTask(item.task) })
        is AgendaItem.EventItem -> EventRow(item) { actions.openEvent(item) }
    }
}

/** Overdue, today and tomorrow. */
@Composable
fun TodayPage(agenda: Agenda, version: Int, actions: RowActions) {
    val today = LocalDate.now()
    val items = load(version, emptyList()) { agenda.agenda(today, today.plusDays(1)) }
    val overdue = items.filter { it is AgendaItem.TaskItem && it.task.dueDate?.isBefore(today) == true }
    val todays = items.filter { it.day == today && it !in overdue }
    val tomorrows = items.filter { it.day == today.plusDays(1) }
    LazyColumn(Modifier.fillMaxSize()) {
        if (overdue.isNotEmpty()) {
            item { SectionHeader("overdue") }
            items(overdue, key = { "o" + key(it) }) { ItemRow(it, today, actions) }
        }
        item { SectionHeader("today") }
        if (todays.isEmpty()) item { Empty("Nothing else today.") }
        items(todays, key = { "t" + key(it) }) { ItemRow(it, today, actions) }
        item { SectionHeader("tomorrow") }
        if (tomorrows.isEmpty()) item { Empty("Nothing yet.") }
        items(tomorrows, key = { "m" + key(it) }) { ItemRow(it, today, actions) }
        item { Spacer(Modifier.height(96.dp)) }
    }
}

/** Every open task, by when it's due; recently done at the bottom. */
@Composable
fun TasksPage(agenda: Agenda, version: Int, actions: RowActions) {
    val today = LocalDate.now()
    val open = load(version, emptyList()) { agenda.openTasksSorted() }
    var showDone by rememberSaveable { mutableStateOf(false) }
    val done = load(version, emptyList()) { agenda.db.doneTasks(30) }
    val groups = remember(open) {
        val t = today.toEpochDay()
        listOf(
            "overdue" to open.filter { it.isOverdue() },
            "today" to open.filter { it.dueDay == t && !it.isOverdue() },
            "upcoming" to open.filter { (it.dueDay ?: 0L) > t },
            "someday" to open.filter { it.dueDay == null },
        ).filter { it.second.isNotEmpty() }
    }
    LazyColumn(Modifier.fillMaxSize()) {
        if (groups.isEmpty()) item { Empty("All clear. Tap + to add a task.") }
        groups.forEach { (name, list) ->
            item(key = "h$name") { SectionHeader(name) }
            items(list, key = { "$name${it.id}" }) { t ->
                TaskRow(t, today, { actions.toggle(t) }, { actions.openTask(t) })
            }
        }
        if (done.isNotEmpty()) {
            item(key = "done") {
                Text(
                    if (showDone) "hide done (${done.size})" else "show done (${done.size})",
                    style = Metro.caps,
                    color = Metro.accentLight(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showDone = !showDone }
                        .padding(20.dp),
                )
            }
            if (showDone) items(done, key = { "d${it.id}" }) { t ->
                TaskRow(t, today, { actions.toggle(t) }, { actions.openTask(t) })
            }
        }
        item { Spacer(Modifier.height(96.dp)) }
    }
}

/** The next four weeks, day by day. */
@Composable
fun CalendarPage(agenda: Agenda, version: Int, actions: RowActions) {
    val today = LocalDate.now()
    val items = load(version, emptyList()) { agenda.agenda(today, today.plusDays(27), includeOverdue = false) }
    val byDay = items.groupBy { it.day }
    LazyColumn(Modifier.fillMaxSize()) {
        if (byDay.isEmpty()) item { Empty("Nothing in the next four weeks.") }
        byDay.forEach { (day, list) ->
            item(key = "h$day") { SectionHeader(dayTitle(day, today)) }
            items(list, key = { "$day" + key(it) }) { ItemRow(it, today, actions) }
        }
        item { Spacer(Modifier.height(96.dp)) }
    }
}

private fun key(i: AgendaItem) = when (i) {
    is AgendaItem.TaskItem -> "task${i.task.id}"
    is AgendaItem.EventItem -> i.key
}

@Composable
fun PageBox(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize()) { content() }
}
