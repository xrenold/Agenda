@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package app.pane.agenda.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pane.agenda.data.AgendaItem
import app.pane.agenda.data.Repeat
import app.pane.agenda.data.Task
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val TIME = DateTimeFormatter.ofPattern("HH:mm")

/** "17:00", "Today", "Tomorrow 10:30", "Wed", "12 Dec". */
fun dueText(t: Task, today: LocalDate = LocalDate.now()): String {
    val d = t.dueDate ?: return ""
    val time = t.dueTime?.format(TIME)
    fun with(day: String) = if (time != null) "$day $time" else day
    return when {
        d == today -> time ?: "Today"
        d == today.plusDays(1) -> with("Tomorrow")
        d.isAfter(today) && d.isBefore(today.plusDays(7)) -> with(d.format(DateTimeFormatter.ofPattern("EEE", Locale.getDefault())))
        else -> d.format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()))
    }
}

/** "Yesterday", "3 days late", "2 h late". */
fun lateText(t: Task, today: LocalDate = LocalDate.now(), now: Long = System.currentTimeMillis()): String {
    val d = t.dueDate ?: return ""
    val days = today.toEpochDay() - d.toEpochDay()
    return when {
        days >= 2 -> "$days days late"
        days == 1L -> "Yesterday"
        else -> {
            val hours = t.dueAt()?.let { (now - it) / 3_600_000L } ?: 0
            if (hours >= 1) "$hours h late" else "Just now"
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun TaskRow(
    task: Task,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    onPrimary: Boolean = false,
    path: String? = null,
    progress: Pair<Int, Int>? = null,
    rel: String? = null,
    money: String? = null,
    moneyOver: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    pathColor: Int? = null,
    onLongPress: (() -> Unit)? = null,
) {
    val late = task.isOverdue()
    val done = task.done
    Row(
        Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .combinedClickable(onClick = onOpen, onLongClick = onLongPress, onLongClickLabel = "More actions"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.padding(end = 4.dp)) {
            if (task.isExpect && !done) {
                // Waiting on someone: an hourglass instead of a tick box (tap when it happens).
                Box(
                    Modifier.size(48.dp).clickable(onClick = onToggle),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.HourglassTop, "Mark ${task.title} as happened",
                        tint = if (late) colors.error else colors.tertiary, modifier = Modifier.size(22.dp),
                    )
                }
            } else {
                RoundCheck(done, "Mark ${task.title} done", error = late, onPrimary = onPrimary, onToggle = onToggle)
            }
        }
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            val dim = if (onPrimary) colors.onPrimaryContainer else colors.onSurfaceVariant
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    task.title,
                    style = Type.body,
                    color = if (done) colors.onSurfaceVariant else if (onPrimary) colors.onPrimaryContainer else colors.onSurface,
                    textDecoration = if (done) TextDecoration.LineThrough else null,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (task.important && !done) {
                    Spacer(Modifier.width(8.dp))
                    Dot(colors.tertiary)
                }
            }
            val due = when {
                task.isExpect && late -> "Expected " + lateText(task).replaceFirstChar { it.lowercase() }.replace(" late", " ago")
                task.isExpect && dueText(task).isNotEmpty() -> "By " + dueText(task)
                late -> lateText(task)
                else -> dueText(task)
            }
            val any = done || due.isNotEmpty() || task.repeat != Repeat.NONE || rel != null || money != null || progress != null || !path.isNullOrEmpty()
            if (any) {
                androidx.compose.foundation.layout.FlowRow(
                    Modifier.padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    // Where it lives: a small tag in its epic's colour.
                    if (!path.isNullOrEmpty()) {
                        val c = pathColor?.let { Color(it) } ?: colors.outline
                        Row(
                            Modifier
                                .align(Alignment.CenterVertically)
                                .background(c.copy(alpha = 0.18f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(6.dp).background(c, androidx.compose.foundation.shape.CircleShape))
                            Spacer(Modifier.width(6.dp))
                            Text(path, style = Type.small, color = if (onPrimary) colors.onPrimaryContainer else colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    when {
                        done -> Text("Done", style = Type.small, color = dim, modifier = Modifier.align(Alignment.CenterVertically))
                        late -> LatePill(due, Icons.Rounded.History)
                        due.isNotEmpty() -> Row(Modifier.align(Alignment.CenterVertically), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Schedule, null, tint = dim, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(due, style = Type.small, color = dim)
                        }
                    }
                    if (task.repeat != Repeat.NONE && !done) {
                        Icon(Icons.Rounded.Repeat, "Repeats", tint = dim, modifier = Modifier.size(16.dp).align(Alignment.CenterVertically))
                    }
                    if (rel != null && !done) Row(Modifier.align(Alignment.CenterVertically), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Link, null, tint = colors.primary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(rel, style = Type.small, color = colors.primary)
                    }
                    if (money != null) Row(Modifier.align(Alignment.CenterVertically), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Payments, null, tint = if (moneyOver) colors.error else dim, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(money, style = Type.small, color = if (moneyOver) colors.error else dim)
                    }
                    if (progress != null && progress.second > 0) Row(Modifier.align(Alignment.CenterVertically), verticalAlignment = Alignment.CenterVertically) {
                        Text("${progress.first}/${progress.second}", style = Type.smallBold, color = dim)
                        Spacer(Modifier.width(6.dp))
                        ProgressBar(progress.first.toFloat() / progress.second, Modifier.width(48.dp))
                    }
                }
            }
        }
        trailing?.invoke()
    }
}

/** A thin rounded progress bar. */
@Composable
fun ProgressBar(fraction: Float, modifier: Modifier = Modifier, over: Boolean = false) {
    Box(modifier.height(4.dp).background(colors.surfaceContainerHighest, RoundedCornerShape(2.dp))) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .height(4.dp)
                .background(if (over) colors.error else colors.primary, RoundedCornerShape(2.dp))
        )
    }
}

/** An event: time column, calendar colour bar, title, place and calendar. */
@Composable
fun EventRow(e: AgendaItem.EventItem, onOpen: () -> Unit, onPrimary: Boolean = false) {
    val zone = ZoneId.systemDefault()
    val bar = if (e.color != 0) Color(e.color) else colors.primary
    val text = if (onPrimary) colors.onPrimaryContainer else colors.onSurface
    val dim = if (onPrimary) colors.onPrimaryContainer.copy(alpha = 0.8f) else colors.onSurfaceVariant
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onOpen)
            .padding(vertical = 8.dp)
            .height(androidx.compose.foundation.layout.IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.width(46.dp).padding(top = 2.dp), horizontalAlignment = Alignment.End) {
            if (e.allDay) {
                Text("All day", style = Type.smallBold, color = text, textAlign = TextAlign.End)
            } else {
                Text(Instant.ofEpochMilli(e.start).atZone(zone).format(TIME), style = Type.bodyMedium, color = text)
                Text(Instant.ofEpochMilli(e.end).atZone(zone).format(TIME), style = Type.small, color = dim)
            }
        }
        Box(Modifier.width(4.dp).fillMaxHeight().background(bar, RoundedCornerShape(2.dp)))
        Column(Modifier.weight(1f)) {
            Text(e.title, style = Type.body, color = text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val meta = listOf(e.location, calendarLabel(e)).filter { it.isNotBlank() }.joinToString(" · ")
            Text(meta, style = Type.small, color = dim, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

fun calendarLabel(e: AgendaItem.EventItem): String =
    if (e.ownId != null) "Agenda" else if (e.calendarName.contains("calendar", ignoreCase = true)) e.calendarName else "${e.calendarName} calendar"
