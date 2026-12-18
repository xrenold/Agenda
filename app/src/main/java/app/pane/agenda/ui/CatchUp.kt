package app.pane.agenda.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pane.agenda.data.Agenda
import app.pane.agenda.data.Task
import java.time.LocalDate

/**
 * Overdue, sorted in one go: move everything to today, spread it over the week,
 * or decide task by task. Every choice can be undone from the snackbar.
 */
@Composable
fun CatchUpSheet(
    agenda: Agenda, version: Int, a: Actions,
    bulk: (List<Task>, String, (List<Task>) -> Unit) -> Unit,
    onDismiss: () -> Unit,
) {
    val today = LocalDate.now()
    val overdue = load(version, emptyList<Task>()) {
        agenda.db.openTasks().filter { !it.isExpect && it.dueDate?.isBefore(today) == true }.sortedBy { it.dueDay }
    }
    SheetFrame(onDismiss) {
        Column(Modifier.heightIn(max = 640.dp)) {
            Column(Modifier.padding(horizontal = 20.dp)) {
                Text("Catch up", style = Type.title, color = colors.onSurface)
                Text(
                    if (overdue.isEmpty()) "Nothing overdue. Nicely done." else "${overdue.size} overdue. Sort them all at once, or one by one.",
                    style = Type.small, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp),
                )
                if (overdue.isNotEmpty()) Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        bulk(overdue, "Moved ${overdue.size} to today") { list ->
                            list.forEach { agenda.updateTask(it.copy(dueDay = today.toEpochDay())) }
                        }
                        onDismiss()
                    }, modifier = Modifier.height(44.dp)) { Text("Move all to today", style = Type.label) }
                    FilledTonalButton(onClick = {
                        // One a day over the next week, oldest first, important ones soonest.
                        bulk(overdue, "Spread ${overdue.size} over the week") { list ->
                            list.sortedWith(compareBy({ !it.important }, { it.dueDay })).forEachIndexed { i, t ->
                                agenda.updateTask(t.copy(dueDay = today.plusDays((i % 7).toLong()).toEpochDay()))
                            }
                        }
                        onDismiss()
                    }, modifier = Modifier.height(44.dp)) { Text("Spread over the week", style = Type.label) }
                }
            }
            HorizontalDivider(color = colors.outlineVariant, modifier = Modifier.padding(top = 16.dp))
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp).navigationBarsPadding()) {
                overdue.forEach { t ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 8.dp)) {
                        Text(t.title, style = Type.bodyMedium, color = colors.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(lateText(t), style = Type.small, color = colors.error)
                        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                            TextButton(onClick = { a.toggle(t) }) { Text("Done", style = Type.label) }
                            TextButton(onClick = { a.moveToToday(t) }) { Text("Today", style = Type.label) }
                            TextButton(onClick = { a.moveToTomorrow(t) }) { Text("Tomorrow", style = Type.label) }
                            TextButton(onClick = { a.someday(t) }) { Text("Any day", style = Type.label) }
                        }
                    }
                    HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
                }
            }
        }
    }
}
