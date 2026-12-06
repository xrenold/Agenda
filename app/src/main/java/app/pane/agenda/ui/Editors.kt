@file:OptIn(ExperimentalMaterial3Api::class)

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.pane.agenda.data.Agenda
import app.pane.agenda.data.OwnEvent
import app.pane.agenda.data.QuickParse
import app.pane.agenda.data.Repeat
import app.pane.agenda.data.Task
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private val TIME = DateTimeFormatter.ofPattern("HH:mm")
private val DATE = DateTimeFormatter.ofPattern("EEE d MMM yyyy")

/** What quick add understood, in words: "tomorrow · 17:00 · every week · important". */
fun describe(r: QuickParse.Result, today: LocalDate = LocalDate.now()): String = buildList {
    r.date?.let { add(dayTitle(it, today)) }
    r.time?.let { add(it.format(TIME)) }
    r.durationMinutes?.let { add(if (it % 60 == 0) "${it / 60} h" else "$it min") }
    if (r.repeat != Repeat.NONE) add(r.repeat.label)
    if (r.important) add("important")
}.joinToString("  ·  ")

/**
 * One line to add anything: "call bank tomorrow 5pm", "dentist fri 10:30 for 1h",
 * "pay rent every month on 5th".
 */
@Composable
fun QuickAddSheet(agenda: Agenda, startAsEvent: Boolean, onDone: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var text by remember { mutableStateOf("") }
    // The kind the user picked; until then, follow the guess (appointment or to-do).
    var chosen by remember { mutableStateOf(if (startAsEvent) true else null) }
    val parsed = remember(text) { QuickParse.parse(text) }
    val asEvent = chosen ?: parsed.looksLikeEvent
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    fun add() {
        if (parsed.title.isBlank()) return
        agenda.quickAdd(parsed, asEvent)
        onDone()
    }

    ModalBottomSheet(onDismissRequest = onDone, sheetState = sheet, containerColor = Metro.Black) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp).imePadding()) {
            Text(if (asEvent) "new event" else "new task", style = Metro.section, color = Metro.Text)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text("call bank tomorrow 5pm", style = Metro.body) },
                textStyle = Metro.body,
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            val desc = describe(parsed)
            Text(
                if (text.isBlank()) "Say when in plain words: tomorrow 5pm, fri, 12 dec, in 2 hours, every monday, ! for important"
                else if (desc.isEmpty()) "No date. It goes to someday." else desc,
                style = Metro.small,
                color = if (desc.isEmpty()) Metro.Dim else Metro.accentLight(),
                modifier = Modifier.padding(top = 8.dp),
            )
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilterChip(selected = !asEvent, onClick = { chosen = false }, label = { Text("Task") })
                Spacer(Modifier.width(8.dp))
                FilterChip(selected = asEvent, onClick = { chosen = true }, label = { Text("Event") })
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { add() }, enabled = parsed.title.isNotBlank()) { Text("add", style = Metro.section) }
            }
        }
    }
}

// ---- Date and time pickers ----

@Composable
fun PickDate(initial: LocalDate, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    )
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
        confirmButton = {
            TextButton(onClick = { onPick(LocalTime.of(state.hour, state.minute)); onDismiss() }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        text = { TimePicker(state = state) },
    )
}

@Composable
private fun Field(label: String, value: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.clickable(onClick = onClick).padding(vertical = 8.dp)) {
        Text(label, style = Metro.small, color = Metro.Dim)
        Text(value, style = Metro.body, color = Metro.Text)
    }
}

// ---- Task editor ----

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaskEditor(agenda: Agenda, task: Task, onDone: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var title by remember { mutableStateOf(task.title) }
    var notes by remember { mutableStateOf(task.notes) }
    var date by remember { mutableStateOf(task.dueDate) }
    var time by remember { mutableStateOf(task.dueTime) }
    var repeat by remember { mutableStateOf(task.repeat) }
    var important by remember { mutableStateOf(task.important) }
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }
    val today = LocalDate.now()

    fun save() {
        if (title.isBlank()) return
        val t = task.copy(
            title = title.trim(), notes = notes.trim(),
            dueDay = date?.toEpochDay(), dueMinute = if (date == null) null else time?.let { it.hour * 60 + it.minute },
            repeat = if (date == null) Repeat.NONE else repeat, important = important,
        )
        if (task.id == 0L) agenda.addTask(t) else agenda.updateTask(t)
        onDone()
    }

    ModalBottomSheet(onDismissRequest = onDone, sheetState = sheet, containerColor = Metro.Black) {
        Column(
            Modifier
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp)
                .verticalScroll(rememberScrollState())
                .imePadding()
        ) {
            Text(if (task.id == 0L) "new task" else "task", style = Metro.section, color = Metro.Text)
            OutlinedTextField(
                value = title, onValueChange = { title = it }, textStyle = Metro.body, label = { Text("Title") },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            OutlinedTextField(
                value = notes, onValueChange = { notes = it }, textStyle = Metro.body, label = { Text("Notes, or the first small step") },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp), minLines = 2,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Field("due", date?.let { dayTitle(it, today) } ?: "someday", { pickDate = true })
                if (date != null) Field("time", time?.format(TIME) ?: "any time", { pickTime = true })
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = date == today, onClick = { date = today }, label = { Text("Today") })
                FilterChip(selected = date == today.plusDays(1), onClick = { date = today.plusDays(1) }, label = { Text("Tomorrow") })
                FilterChip(selected = false, onClick = { date = today.plusWeeks(1) }, label = { Text("Next week") })
                if (time != null) FilterChip(selected = false, onClick = { time = null }, label = { Text("No time") })
                if (date != null) FilterChip(selected = false, onClick = { date = null; time = null }, label = { Text("Someday") })
            }
            if (date != null) {
                Text("repeat", style = Metro.small, color = Metro.Dim, modifier = Modifier.padding(top = 12.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Repeat.entries.forEach { r ->
                        FilterChip(selected = repeat == r, onClick = { repeat = r }, label = { Text(r.label) })
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("important", style = Metro.body, color = Metro.Text, modifier = Modifier.weight(1f))
                Switch(checked = important, onCheckedChange = { important = it })
            }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                if (task.id != 0L) {
                    TextButton(onClick = { agenda.deleteTask(task.id); onDone() }) { Text("delete", color = Metro.late()) }
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDone) { Text("cancel") }
                TextButton(onClick = { save() }, enabled = title.isNotBlank()) { Text("save") }
            }
        }
    }
    if (pickDate) PickDate(date ?: today, { date = it }, { pickDate = false })
    if (pickTime) PickTime(time ?: LocalTime.of(9, 0), { time = it }, { pickTime = false })
}

// ---- Event editor ----

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EventEditor(agenda: Agenda, event: OwnEvent, onDone: () -> Unit) {
    val zone = ZoneId.systemDefault()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val startDt = Instant.ofEpochMilli(event.start).atZone(zone).toLocalDateTime()
    val endDt = Instant.ofEpochMilli(event.end).atZone(zone).toLocalDateTime()
    var title by remember { mutableStateOf(event.title) }
    var location by remember { mutableStateOf(event.location) }
    var notes by remember { mutableStateOf(event.notes) }
    var date by remember { mutableStateOf(startDt.toLocalDate()) }
    var start by remember { mutableStateOf(startDt.toLocalTime()) }
    var lengthMin by remember { mutableStateOf(java.time.Duration.between(startDt, endDt).toMinutes().coerceAtLeast(15)) }
    var allDay by remember { mutableStateOf(event.allDay) }
    var remind by remember { mutableStateOf(event.remindMinutes) }
    var pickDate by remember { mutableStateOf(false) }
    var pickStart by remember { mutableStateOf(false) }
    var pickEnd by remember { mutableStateOf(false) }
    val today = LocalDate.now()
    val end = start.plusMinutes(lengthMin)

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

    ModalBottomSheet(onDismissRequest = onDone, sheetState = sheet, containerColor = Metro.Black) {
        Column(
            Modifier
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp)
                .verticalScroll(rememberScrollState())
                .imePadding()
        ) {
            Text(if (event.id == 0L) "new event" else "event", style = Metro.section, color = Metro.Text)
            OutlinedTextField(
                value = title, onValueChange = { title = it }, textStyle = Metro.body, label = { Text("Title") },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            OutlinedTextField(
                value = location, onValueChange = { location = it }, textStyle = Metro.body, label = { Text("Where") },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Field("day", date.format(DATE).lowercase(), { pickDate = true })
                if (!allDay) {
                    Field("from", start.format(TIME), { pickStart = true })
                    Field("to", end.format(TIME), { pickEnd = true })
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("all day", style = Metro.body, color = Metro.Text, modifier = Modifier.weight(1f))
                Switch(checked = allDay, onCheckedChange = { allDay = it })
            }
            if (!allDay) {
                Text("remind me", style = Metro.small, color = Metro.Dim, modifier = Modifier.padding(top = 8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(-1 to "No", 0 to "At start", 10 to "10 min", 30 to "30 min", 60 to "1 h", 1440 to "1 day").forEach { (m, l) ->
                        FilterChip(selected = remind == m, onClick = { remind = m }, label = { Text(l) })
                    }
                }
            }
            OutlinedTextField(
                value = notes, onValueChange = { notes = it }, textStyle = Metro.body, label = { Text("Notes") },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp), minLines = 2,
            )
            Row(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                if (event.id != 0L) {
                    TextButton(onClick = { agenda.deleteEvent(event.id); onDone() }) { Text("delete", color = Metro.late()) }
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDone) { Text("cancel") }
                TextButton(onClick = { save() }, enabled = title.isNotBlank()) { Text("save") }
            }
        }
    }
    if (pickDate) PickDate(date, { date = it }, { pickDate = false })
    if (pickStart) PickTime(start, { start = it }, { pickStart = false })
    if (pickEnd) PickTime(end, { t ->
        val m = java.time.Duration.between(start, t).toMinutes()
        lengthMin = if (m > 0) m else m + 24 * 60
    }, { pickEnd = false })
}

/** A full-width accent strip, Metro style, used as a divider. */
@Composable
fun AccentStrip() {
    Spacer(Modifier.fillMaxWidth().height(2.dp).background(Metro.accent()))
}
