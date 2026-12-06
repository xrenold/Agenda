package app.pane.agenda.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pane.agenda.data.AgendaItem
import app.pane.agenda.data.Task
import app.pane.agenda.widget.Widgets
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val TIME = DateTimeFormatter.ofPattern("HH:mm")

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text.lowercase(),
        style = Metro.section,
        color = Metro.Text,
        modifier = modifier.padding(start = 20.dp, top = 18.dp, bottom = 6.dp),
    )
}

/** Metro's square tick box. */
@Composable
fun TickBox(checked: Boolean, onToggle: () -> Unit) {
    val accent = Metro.accent()
    Box(
        Modifier
            .size(44.dp)
            .clickable(onClick = onToggle),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(22.dp)
                .then(if (checked) Modifier.background(accent) else Modifier.border(2.dp, Metro.Text)),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) Text("✓", color = Color.White, style = Metro.small)
        }
    }
}

@Composable
fun TaskRow(task: Task, today: LocalDate, onToggle: () -> Unit, onOpen: () -> Unit) {
    val late = task.isOverdue()
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(start = 8.dp, end = 20.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TickBox(task.done, onToggle)
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f)) {
            Text(
                task.title,
                style = Metro.body,
                color = if (task.done) Metro.Dim else Metro.Text,
                textDecoration = if (task.done) TextDecoration.LineThrough else null,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = buildList {
                if (!task.done) {
                    if (late) add(Widgets.lateLabel(task, today)) else Widgets.dueLabel(task, today).takeIf { it.isNotEmpty() }?.let { add(it) }
                }
                if (task.notes.isNotBlank()) add(task.notes.lineSequence().first())
            }.joinToString("  ·  ")
            if (meta.isNotEmpty()) {
                Text(
                    meta,
                    style = Metro.small,
                    color = if (late && !task.done) Metro.late() else Metro.Dim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (task.important && !task.done) Text("!", style = Metro.section, color = Metro.accentLight())
    }
}

@Composable
fun EventRow(e: AgendaItem.EventItem, onOpen: () -> Unit) {
    val zone = ZoneId.systemDefault()
    val accent = Metro.accent()
    val bar = if (e.color != 0) Color(e.color) else accent
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        Box(Modifier.width(4.dp).height(38.dp).background(bar))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.width(58.dp)) {
            if (e.allDay) {
                Text("all day", style = Metro.small, color = Metro.Dim)
            } else {
                Text(Instant.ofEpochMilli(e.start).atZone(zone).format(TIME), style = Metro.body, color = Metro.Text)
                Text(Instant.ofEpochMilli(e.end).atZone(zone).format(TIME), style = Metro.small, color = Metro.Dim)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(e.title, style = Metro.body, color = Metro.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val meta = listOf(e.location, e.calendarName).filter { it.isNotBlank() }.joinToString("  ·  ")
            Text(meta, style = Metro.small, color = Metro.Dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** "today", "tomorrow", "tuesday 8 december". */
fun dayTitle(d: LocalDate, today: LocalDate): String = when (d) {
    today -> "today"
    today.plusDays(1) -> "tomorrow"
    else -> d.format(DateTimeFormatter.ofPattern("EEEE d MMMM")).lowercase()
}
