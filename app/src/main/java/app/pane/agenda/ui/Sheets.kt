@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.pane.agenda.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.pane.agenda.data.Agenda
import app.pane.agenda.data.OwnEvent
import app.pane.agenda.data.QuickParse
import app.pane.agenda.data.Repeat
import app.pane.agenda.data.Task
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val TIME = DateTimeFormatter.ofPattern("HH:mm")
private val NUM_DATE = DateTimeFormatter.ofPattern("dd/MM")

private fun dayLabel(d: LocalDate, today: LocalDate = LocalDate.now()): String {
    val rest = d.format(DateTimeFormatter.ofPattern("EEE dd/MM", Locale.getDefault()))
    return when (d) {
        today -> "Today, $rest"
        today.plusDays(1) -> "Tomorrow, $rest"
        else -> d.format(DateTimeFormatter.ofPattern("EEEE, dd/MM/yyyy", Locale.getDefault()))
    }
}

private fun ordinal(n: Int) = n.toString() + when {
    n % 100 in 11..13 -> "th"
    n % 10 == 1 -> "st"
    n % 10 == 2 -> "nd"
    n % 10 == 3 -> "rd"
    else -> "th"
}

/** "On the 6th of every month. Next: 06/01". */
private fun repeatExplain(r: Repeat, d: LocalDate): String {
    val next = r.next(d).format(NUM_DATE)
    val day = d.format(DateTimeFormatter.ofPattern("EEEE", Locale.getDefault()))
    return when (r) {
        Repeat.NONE -> ""
        Repeat.DAILY -> "Every day. Next: $next"
        Repeat.WEEKDAYS -> "Monday to Friday. Next: $next"
        Repeat.WEEKLY -> "Every $day. Next: $next"
        Repeat.MONTHLY -> "On the ${ordinal(d.dayOfMonth)} of every month. Next: $next"
        Repeat.YEARLY -> "Every year on ${d.format(DateTimeFormatter.ofPattern("d MMMM", Locale.getDefault()))}. Next: $next"
    }
}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    val lead: (@Composable () -> Unit)? = if (selected) {
        { Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)) }
    } else {
        null
    }
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, style = Type.label) },
        shape = CircleShape,
        leadingIcon = lead,
    )
}

/** A filled tonal pill showing what quick add understood: "📅 Tomorrow". */
@Composable
private fun ParsedChip(icon: ImageVector, text: String) {
    Row(
        Modifier.height(32.dp).background(colors.primaryContainer, CircleShape).padding(start = 8.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = colors.onPrimaryContainer, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, style = Type.label, color = colors.onPrimaryContainer)
    }
}

@Composable
private fun SheetBadge(icon: ImageVector?, text: String) {
    Row(
        Modifier.background(colors.surfaceContainerHighest, CircleShape).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, style = Type.small, color = colors.onSurfaceVariant)
    }
}

@Composable
private fun SheetFrame(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = colors.surfaceContainerLow) {
        content()
    }
}

/** Save and delete along the bottom of a sheet. */
@Composable
private fun SheetActions(canDelete: Boolean, canSave: Boolean, onDelete: () -> Unit, onSave: () -> Unit) {
    HorizontalDivider(color = colors.outlineVariant)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp).navigationBarsPadding(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (canDelete) {
            TextButton(onClick = onDelete) {
                Icon(Icons.Rounded.Delete, null, tint = colors.error, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Delete", style = Type.label, color = colors.error)
            }
        }
        Spacer(Modifier.weight(1f))
        Button(onClick = onSave, enabled = canSave, modifier = Modifier.height(48.dp)) { Text("Save", style = Type.label) }
    }
}

// ---- Quick add ----

@Composable
fun QuickAddSheet(agenda: Agenda, startAsEvent: Boolean, onDone: () -> Unit) {
    var text by remember { mutableStateOf("") }
    var chosen by remember { mutableStateOf(if (startAsEvent) true else null) }
    val parsed = remember(text) { QuickParse.parse(text) }
    val asEvent = chosen ?: parsed.looksLikeEvent
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val today = LocalDate.now()

    fun add() {
        if (parsed.title.isBlank()) return
        agenda.quickAdd(parsed, asEvent)
        onDone()
    }

    SheetFrame(onDone) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp).imePadding()) {
            Text(if (asEvent) "New event" else "New task", style = Type.title, color = colors.onSurface)
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text("call bank tomorrow 5pm", style = Type.body) },
                textStyle = Type.body,
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                trailingIcon = {
                    if (text.isNotEmpty()) IconButton(onClick = { text = "" }) { Icon(Icons.Rounded.Cancel, "Clear") }
                },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp).focusRequester(focus),
            )
            FlowRow(
                Modifier.padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                parsed.date?.let { d ->
                    val label = when (d) {
                        today -> "Today"
                        today.plusDays(1) -> "Tomorrow"
                        else -> d.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()))
                    }
                    ParsedChip(Icons.Rounded.CalendarToday, label)
                }
                parsed.time?.let { ParsedChip(Icons.Rounded.Schedule, it.format(TIME)) }
                parsed.durationMinutes?.let { ParsedChip(Icons.Rounded.History, if (it % 60 == 0) "${it / 60} h" else "$it min") }
                if (parsed.repeat != Repeat.NONE) ParsedChip(Icons.Rounded.Repeat, parsed.repeat.label.replaceFirstChar { it.uppercase() })
                if (parsed.important) ParsedChip(Icons.Rounded.PriorityHigh, "Important")
                if (text.isNotBlank() && parsed.title.isNotBlank()) {
                    Row(Modifier.height(32.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Title ", style = Type.small, color = colors.onSurfaceVariant)
                        Text("“${parsed.title}”", style = Type.smallBold, color = colors.onSurface)
                    }
                }
            }
            Text(
                if (text.isNotBlank() && parsed.date == null) "No date: it goes to Someday."
                else "Say when in plain words: tomorrow 5pm, fri, 12 dec, in 2 hours, every monday, ! for important",
                style = Type.small, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp),
            )
            Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Chip("Task", !asEvent) { chosen = false }
                Spacer(Modifier.width(8.dp))
                Chip("Event", asEvent) { chosen = true }
                Spacer(Modifier.weight(1f))
                Button(onClick = { add() }, enabled = parsed.title.isNotBlank(), modifier = Modifier.height(48.dp)) {
                    Text("Add", style = Type.label)
                }
            }
        }
    }
}

// ---- Pickers ----

@Composable
fun PickDate(initial: LocalDate, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                onDismiss()
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    ) { DatePicker(state = state) }
}

@Composable
fun PickTime(initial: LocalTime, onPick: (LocalTime) -> Unit, onDismiss: () -> Unit) {
    val state = rememberTimePickerState(initialHour = initial.hour, initialMinute = initial.minute, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onPick(LocalTime.of(state.hour, state.minute)); onDismiss() }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        text = { TimePicker(state = state) },
    )
}

@Composable
private fun Chevron() = Icon(Icons.Rounded.ChevronRight, null, tint = colors.onSurfaceVariant)

// ---- Task ----

@Composable
fun TaskSheet(agenda: Agenda, task: Task, onDone: () -> Unit) {
    var title by remember { mutableStateOf(task.title) }
    var notes by remember { mutableStateOf(task.notes) }
    var date by remember { mutableStateOf(task.dueDate) }
    var time by remember { mutableStateOf(task.dueTime) }
    var repeat by remember { mutableStateOf(task.repeat) }
    var important by remember { mutableStateOf(task.important) }
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }
    val today = LocalDate.now()
    val isNew = task.id == 0L

    fun save() {
        if (title.isBlank()) return
        val d = date
        val t = task.copy(
            title = title.trim(), notes = notes.trim(),
            dueDay = d?.toEpochDay(), dueMinute = if (d == null) null else time?.let { it.hour * 60 + it.minute },
            repeat = if (d == null) Repeat.NONE else repeat, important = important,
        )
        if (isNew) agenda.addTask(t) else agenda.updateTask(t)
        onDone()
    }

    SheetFrame(onDone) {
        Column(Modifier.imePadding()) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (isNew) "New task" else "Task", style = Type.title, color = colors.onSurface, modifier = Modifier.weight(1f))
                    if (!isNew && task.nudges > 0) {
                        SheetBadge(Icons.Rounded.History, if (task.nudges == 1) "Checked in once" else "Checked in ${task.nudges} times")
                    }
                }
                OutlinedTextField(
                    value = title, onValueChange = { title = it }, label = { Text("Title") }, textStyle = Type.body,
                    shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                OutlinedTextField(
                    value = notes, onValueChange = { notes = it }, label = { Text("Notes") },
                    placeholder = { Text("Notes, or the first small step") }, textStyle = Type.body, minLines = 2,
                    shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                Spacer(Modifier.height(8.dp))
                ListRow("Due date", date?.let { dayLabel(it, today) } ?: "Someday", Icons.Rounded.CalendarToday, { pickDate = true }) { Chevron() }
                if (date != null) {
                    ListRow("Time", time?.format(TIME) ?: "Any time", Icons.Rounded.Schedule, { pickTime = true }) { Chevron() }
                }
                FlowRow(
                    Modifier.padding(start = 40.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Chip("Today", date == today) { date = today }
                    Chip("Tomorrow", date == today.plusDays(1)) { date = today.plusDays(1) }
                    Chip("Next week", date == today.plusWeeks(1)) { date = today.plusWeeks(1) }
                    Chip("Someday", date == null) { date = null; time = null }
                    if (time != null) Chip("Any time", false) { time = null }
                }
                if (date != null) {
                    Text("Repeat", style = Type.label, color = colors.onSurface, modifier = Modifier.padding(top = 20.dp, bottom = 4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            Repeat.NONE to "None", Repeat.DAILY to "Daily", Repeat.WEEKDAYS to "Weekdays",
                            Repeat.WEEKLY to "Weekly", Repeat.MONTHLY to "Monthly", Repeat.YEARLY to "Yearly",
                        ).forEach { (r, l) -> Chip(l, repeat == r) { repeat = r } }
                    }
                    if (repeat != Repeat.NONE) {
                        Text(repeatExplain(repeat, date!!), style = Type.small, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                    }
                }
                HorizontalDivider(color = colors.outlineVariant, modifier = Modifier.padding(vertical = 12.dp))
                ListRow("Important", "Shows first and check-ins are firmer", Icons.Rounded.PriorityHigh, { important = !important }) {
                    Switch(checked = important, onCheckedChange = { important = it })
                }
                Spacer(Modifier.height(8.dp))
            }
            SheetActions(!isNew, title.isNotBlank(), { agenda.deleteTask(task.id); onDone() }, { save() })
        }
    }
    if (pickDate) PickDate(date ?: today, { date = it }, { pickDate = false })
    if (pickTime) PickTime(time ?: LocalTime.of(9, 0), { time = it }, { pickTime = false })
}

// ---- Event ----

@Composable
private fun TimeBox(label: String, time: LocalTime, onClick: () -> Unit, modifier: Modifier) {
    Column(
        modifier
            .background(colors.surfaceContainerHigh, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Text(label, style = Type.small, color = colors.onSurfaceVariant)
        Text(time.format(TIME), style = Type.title, color = colors.onSurface)
    }
}

@Composable
fun EventSheet(agenda: Agenda, event: OwnEvent, onDone: () -> Unit) {
    val zone = ZoneId.systemDefault()
    val startDt = Instant.ofEpochMilli(event.start).atZone(zone).toLocalDateTime()
    val endDt = Instant.ofEpochMilli(event.end).atZone(zone).toLocalDateTime()
    var title by remember { mutableStateOf(event.title) }
    var location by remember { mutableStateOf(event.location) }
    var notes by remember { mutableStateOf(event.notes) }
    var date by remember { mutableStateOf(startDt.toLocalDate()) }
    var start by remember { mutableStateOf(startDt.toLocalTime()) }
    var lengthMin by remember { mutableStateOf(Duration.between(startDt, endDt).toMinutes().coerceAtLeast(15)) }
    var allDay by remember { mutableStateOf(event.allDay) }
    var remind by remember { mutableStateOf(event.remindMinutes) }
    var pickDate by remember { mutableStateOf(false) }
    var pickStart by remember { mutableStateOf(false) }
    var pickEnd by remember { mutableStateOf(false) }
    val end = start.plusMinutes(lengthMin)
    val isNew = event.id == 0L

    fun save() {
        if (title.isBlank()) return
        val s = if (allDay) date.atStartOfDay(zone) else LocalDateTime.of(date, start).atZone(zone)
        val e = if (allDay) date.plusDays(1).atStartOfDay(zone) else s.plusMinutes(lengthMin)
        agenda.saveEvent(
            event.copy(
                title = title.trim(), location = location.trim(), notes = notes.trim(),
                start = s.toInstant().toEpochMilli(), end = e.toInstant().toEpochMilli(),
                allDay = allDay, remindMinutes = remind,
            )
        )
        onDone()
    }

    SheetFrame(onDone) {
        Column(Modifier.imePadding()) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (isNew) "New event" else "Event", style = Type.title, color = colors.onSurface, modifier = Modifier.weight(1f))
                    Row(
                        Modifier.background(colors.surfaceContainerHighest, CircleShape).padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Dot(colors.primary)
                        Spacer(Modifier.width(6.dp))
                        Text("Agenda", style = Type.small, color = colors.onSurfaceVariant)
                    }
                }
                OutlinedTextField(
                    value = title, onValueChange = { title = it }, label = { Text("Title") }, textStyle = Type.body,
                    shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                OutlinedTextField(
                    value = location, onValueChange = { location = it }, label = { Text("Where") }, textStyle = Type.body,
                    leadingIcon = { Icon(Icons.Rounded.LocationOn, null) },
                    shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                )
                Spacer(Modifier.height(8.dp))
                ListRow("Day", date.format(DateTimeFormatter.ofPattern("EEEE, dd/MM/yyyy", Locale.getDefault())), Icons.Rounded.CalendarToday, { pickDate = true }) { Chevron() }
                if (!allDay) {
                    Row(Modifier.padding(start = 40.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TimeBox("From", start, { pickStart = true }, Modifier.weight(1f))
                        TimeBox("To", end, { pickEnd = true }, Modifier.weight(1f))
                    }
                }
                ListRow("All day", null, Icons.Rounded.LightMode, { allDay = !allDay }) {
                    Switch(checked = allDay, onCheckedChange = { allDay = it })
                }
                if (!allDay) {
                    Text("Remind me", style = Type.label, color = colors.onSurface, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(-1 to "None", 0 to "At start", 10 to "10 min", 30 to "30 min", 60 to "1 h", 1440 to "1 day")
                            .forEach { (m, l) -> Chip(l, remind == m) { remind = m } }
                    }
                }
                OutlinedTextField(
                    value = notes, onValueChange = { notes = it }, label = { Text("Notes") }, textStyle = Type.body, minLines = 2,
                    shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 12.dp),
                )
            }
            SheetActions(!isNew, title.isNotBlank(), { agenda.deleteEvent(event.id); onDone() }, { save() })
        }
    }
    if (pickDate) PickDate(date, { date = it }, { pickDate = false })
    if (pickStart) PickTime(start, { start = it }, { pickStart = false })
    if (pickEnd) PickTime(end, { t ->
        val m = Duration.between(start, t).toMinutes()
        lengthMin = if (m > 0) m else m + 24 * 60
    }, { pickEnd = false })
}
