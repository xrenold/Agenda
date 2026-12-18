@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.pane.agenda.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Person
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
import app.pane.agenda.data.Contacts
import app.pane.agenda.data.OwnEvent
import app.pane.agenda.data.QuickParse
import app.pane.agenda.data.Repeat
import app.pane.agenda.data.Task
import app.pane.agenda.data.Tree
import app.pane.agenda.data.relLabel
import app.pane.agenda.data.rupees
import app.pane.agenda.data.rupeesShort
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

/** "Every other month on the 6th. Next: 06/02". */
private fun repeatExplain(r: Repeat, d: LocalDate, every: Int = 1, days: Int = 0): String {
    if (r == Repeat.NONE) return ""
    val next = r.next(d, every, days).format(NUM_DATE)
    val what = Repeat.describe(r, every, days, d).replaceFirstChar { it.uppercase() }
    val on = when (r) {
        Repeat.MONTHLY -> " on the ${ordinal(d.dayOfMonth)}"
        Repeat.YEARLY -> " on ${d.format(DateTimeFormatter.ofPattern("d MMMM", Locale.getDefault()))}"
        else -> ""
    }
    return "$what$on. Next: $next"
}

@Composable
internal fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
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
internal fun SheetBadge(icon: ImageVector?, text: String) {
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
internal fun SheetFrame(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = colors.surfaceContainerLow) {
        content()
    }
}

/** Save and delete along the bottom of a sheet. */
@Composable
internal fun SheetActions(canDelete: Boolean, canSave: Boolean, onDelete: () -> Unit, onSave: () -> Unit) {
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

enum class AddKind { TASK, EVENT, EXPECT }

/** Picks a person with a phone number; the picker lets us read just that one entry. */
@Composable
fun rememberPersonPicker(onPicked: (Contacts.Person) -> Unit): () -> Unit {
    val context = androidx.compose.ui.platform.LocalContext.current
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { res ->
        res.data?.data?.let { uri -> Contacts.fromPicked(context, uri)?.let(onPicked) }
    }
    return {
        runCatching {
            launcher.launch(
                android.content.Intent(android.content.Intent.ACTION_PICK, android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI)
            )
        }
    }
}

@Composable
fun QuickAddSheet(agenda: Agenda, startAsEvent: Boolean, onDone: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var text by remember { mutableStateOf("") }
    var chosen by remember { mutableStateOf(if (startAsEvent) AddKind.EVENT else null) }
    var picked by remember { mutableStateOf<Contacts.Person?>(null) }
    var repeatPick by remember { mutableStateOf<Repeat?>(null) }
    // Taps on the chips: they win over what the line says. A null date pick means "as typed".
    var datePick by remember { mutableStateOf<LocalDate?>(null) }
    var noDate by remember { mutableStateOf(false) }
    var importantPick by remember { mutableStateOf<Boolean?>(null) }
    var parentPick by remember { mutableStateOf<Long?>(null) }
    var pickingDate by remember { mutableStateOf(false) }
    var placeMenu by remember { mutableStateOf(false) }
    val homes = load(0, emptyList<Pair<Long, String>>()) {
        // Where a task can go: your sections, each open epic, and its sections.
        val tr = agenda.tree()
        tr.ownSections().filter { !it.done }.map { it.id to it.title } +
            tr.all.filter { it.isEpic && !it.done }.flatMap { e -> listOf(e.id to e.title) + tr.sectionsOf(e.id).map { it.id to "${e.title} · ${it.title}" } }
    }
    val parsed = remember(text, repeatPick, datePick, noDate, importantPick) {
        QuickParse.parse(text).let { r0 ->
            val r = r0.copy(
                date = when { noDate -> null; datePick != null -> datePick; else -> r0.date },
                important = importantPick ?: r0.important,
            )
            val rep = repeatPick ?: r.repeat
            // Picking a different repeat than the line said drops the line's interval and days.
            val keep = rep == r.repeat
            // A repeat needs a first date: today if the line gives none.
            r.copy(
                repeat = rep, every = if (keep) r.every else 1, days = if (keep) r.days else 0,
                date = r.date ?: if (rep != Repeat.NONE) LocalDate.now() else null,
            )
        }
    }
    val kind = chosen ?: when {
        parsed.isExpect -> AddKind.EXPECT
        parsed.looksLikeEvent -> AddKind.EVENT
        else -> AddKind.TASK
    }
    // The person named in the line, found in contacts (if allowed), unless one was picked.
    val matched = remember(parsed.who) { parsed.who?.let { Contacts.find(context, it) } }
    val person = picked ?: matched
    val pick = rememberPersonPicker { picked = it }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val today = LocalDate.now()

    fun add() {
        if (parsed.title.isBlank()) return
        when (kind) {
            AddKind.EXPECT -> agenda.addExpectation(parsed, person?.name ?: parsed.who ?: "", person?.phones ?: "")
            else -> agenda.quickAdd(parsed, kind == AddKind.EVENT, parentId = if (kind == AddKind.TASK) parentPick else null)
        }
        onDone()
    }

    SheetFrame(onDone) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp).imePadding()) {
            Text(
                when (kind) { AddKind.TASK -> "New task"; AddKind.EVENT -> "New event"; AddKind.EXPECT -> "Expecting" },
                style = Type.title, color = colors.onSurface,
            )
            Tip(agenda.prefs, "quickadd", "Type it the way you'd say it, like \"gym every mon and thu 7am\", or tap the chips below.", Modifier.padding(top = 12.dp))
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text(if (kind == AddKind.EXPECT) "expect ravi to call tomorrow" else "call bank tomorrow 5pm", style = Type.body) },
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
                val date = parsed.date ?: if (kind == AddKind.EXPECT && text.isNotBlank()) today else null
                date?.let { d ->
                    val label = when (d) {
                        today -> if (kind == AddKind.EXPECT) "By today" else "Today"
                        today.plusDays(1) -> if (kind == AddKind.EXPECT) "By tomorrow" else "Tomorrow"
                        else -> d.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()))
                    }
                    ParsedChip(Icons.Rounded.CalendarToday, label)
                }
                parsed.time?.let { ParsedChip(Icons.Rounded.Schedule, it.format(TIME)) }
                parsed.durationMinutes?.let { ParsedChip(Icons.Rounded.History, if (it % 60 == 0) "${it / 60} h" else "$it min") }
                if (parsed.repeat != Repeat.NONE) ParsedChip(Icons.Rounded.Repeat, Repeat.describe(parsed.repeat, parsed.every, parsed.days, parsed.date).replaceFirstChar { it.uppercase() })
                if (parsed.important) ParsedChip(Icons.Rounded.PriorityHigh, "Important")
                if (text.isNotBlank() && parsed.title.isNotBlank()) {
                    Row(Modifier.height(32.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Title ", style = Type.small, color = colors.onSurfaceVariant)
                        Text("“${parsed.title}”", style = Type.smallBold, color = colors.onSurface)
                    }
                }
            }
            if (kind != AddKind.EXPECT) {
                // When: one tap instead of typing it.
                Row(Modifier.padding(top = 12.dp).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.CalendarToday, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    val sat = today.with(java.time.temporal.TemporalAdjusters.nextOrSame(java.time.DayOfWeek.SATURDAY))
                    listOf("Today" to today, "Tomorrow" to today.plusDays(1), "Weekend" to sat).forEach { (l, d) ->
                        Chip(l, parsed.date == d) { noDate = false; datePick = if (datePick == d) null else d }
                        Spacer(Modifier.width(8.dp))
                    }
                    val custom = parsed.date?.takeIf { it != today && it != today.plusDays(1) && it != sat }
                    Chip(custom?.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())) ?: "Pick date…", custom != null) { pickingDate = true }
                    Spacer(Modifier.width(8.dp))
                    if (kind == AddKind.TASK) Chip("No date", parsed.date == null && text.isNotBlank()) { noDate = true; datePick = null }
                }
            }
            if (kind == AddKind.TASK) {
                Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    Chip(if (parsed.important) "★ Important" else "Important", parsed.important) { importantPick = !parsed.important }
                    Spacer(Modifier.width(8.dp))
                    Box {
                        Chip(homes.firstOrNull { it.first == parentPick }?.second?.let { "In $it" } ?: "Section / epic…", parentPick != null) { placeMenu = true }
                        androidx.compose.material3.DropdownMenu(expanded = placeMenu, onDismissRequest = { placeMenu = false }) {
                            androidx.compose.material3.DropdownMenuItem(text = { Text("Nowhere (your tasks)") }, onClick = { parentPick = null; placeMenu = false })
                            if (homes.isEmpty()) androidx.compose.material3.DropdownMenuItem(text = { Text("No sections or epics yet") }, onClick = { placeMenu = false }, enabled = false)
                            homes.forEach { (id, label) ->
                                androidx.compose.material3.DropdownMenuItem(text = { Text(label) }, onClick = { parentPick = id; placeMenu = false })
                            }
                        }
                    }
                }
            }
            if (kind == AddKind.TASK) {
                Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Repeat, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    listOf(
                        Repeat.NONE to "Once", Repeat.DAILY to "Daily", Repeat.WEEKDAYS to "Weekdays",
                        Repeat.WEEKLY to "Weekly", Repeat.MONTHLY to "Monthly", Repeat.YEARLY to "Yearly",
                    ).forEach { (r, l) ->
                        Chip(l, parsed.repeat == r) { repeatPick = r }
                        Spacer(Modifier.width(8.dp))
                    }
                }
            }
            if (kind == AddKind.EXPECT) {
                // Who: from contacts, so a call from them can be noticed.
                Row(
                    Modifier
                        .padding(top = 12.dp)
                        .fillMaxWidth()
                        .background(colors.surfaceContainerHigh, RoundedCornerShape(16.dp))
                        .clickable { pick() }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Person, null, tint = colors.onSurfaceVariant)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(person?.name ?: parsed.who ?: "Who? (optional)", style = Type.body, color = colors.onSurface)
                        Text(
                            when {
                                person != null -> person.phones.split(',').first() + " · a call from them will be noticed"
                                parsed.who != null -> "Not matched to a contact. Tap to pick"
                                else -> "Pick a contact so their call can be noticed"
                            },
                            style = Type.small, color = colors.onSurfaceVariant,
                        )
                    }
                    Text("Pick", style = Type.label, color = colors.primary)
                }
            }
            Text(
                when {
                    kind == AddKind.EXPECT -> "If it hasn't happened by then, Agenda asks, and offers a follow-up."
                    text.isNotBlank() && parsed.date == null -> "No date: it goes to Any day."
                    else -> "Say when in plain words: tomorrow 5pm, fri, 12 dec, in 2 hours, every mon and thu, every 2 weeks, ! for important. Start with \"expect\" to wait on someone."
                },
                style = Type.small, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp),
            )
            Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Chip("Task", kind == AddKind.TASK) { chosen = AddKind.TASK }
                Spacer(Modifier.width(8.dp))
                Chip("Event", kind == AddKind.EVENT) { chosen = AddKind.EVENT }
                Spacer(Modifier.width(8.dp))
                Chip("Expect", kind == AddKind.EXPECT) { chosen = AddKind.EXPECT }
                Spacer(Modifier.weight(1f))
                Button(onClick = { add() }, enabled = parsed.title.isNotBlank(), modifier = Modifier.height(48.dp)) {
                    Text("Add", style = Type.label)
                }
            }
        }
    }
    if (pickingDate) PickDate(parsed.date ?: today, { noDate = false; datePick = it }, { pickingDate = false })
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
internal fun Chevron() = Icon(Icons.Rounded.ChevronRight, null, tint = colors.onSurfaceVariant)

// ---- Task ----

/** A subtask with its own subtasks below it, indented; deeper levels fold to a "+N". */
@Composable
private fun SubtaskTree(
    c: Task, tree: Tree, depth: Int, open: androidx.compose.runtime.snapshots.SnapshotStateMap<Long, Boolean>,
    onToggle: (Task) -> Unit, onOpen: (Task) -> Unit,
) {
    val kids = tree.children(c.id)
    val expanded = open[c.id] ?: (depth < 1)
    Row(
        Modifier.fillMaxWidth().clickable { onOpen(c) }.padding(start = (20 * depth).dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundCheck(c.done, "Mark ${c.title} done", error = c.isOverdue()) { onToggle(c) }
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(
                c.title, style = Type.body,
                color = if (c.done) colors.onSurfaceVariant else colors.onSurface,
                textDecoration = if (c.done) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
            )
            val bits = buildList {
                if (c.done) add("Done") else dueText(c).takeIf { it.isNotEmpty() }?.let { add(it) }
                if (kids.isNotEmpty()) tree.progress(c.id).let { (d, n) -> add("$d/$n done") }
            }
            if (bits.isNotEmpty()) Text(bits.joinToString("  ·  "), style = Type.small, color = colors.onSurfaceVariant)
        }
        if (kids.isNotEmpty()) {
            if (!expanded) HiddenBadge(tree.descendants(c.id).size)
            IconButton(onClick = { open[c.id] = !expanded }) {
                Icon(
                    if (expanded) androidx.compose.material.icons.Icons.Rounded.ExpandLess else androidx.compose.material.icons.Icons.Rounded.ExpandMore,
                    if (expanded) "Fold" else "Unfold", tint = colors.onSurfaceVariant,
                )
            }
        } else {
            Chevron()
        }
    }
    if (expanded) kids.forEach { k -> androidx.compose.runtime.key(k.id) { SubtaskTree(k, tree, depth + 1, open, onToggle, onOpen) } }
}

/** Digits only, for rupee fields. */
internal fun digits(s: String) = s.filter { it.isDigit() }.take(12)

@Composable
internal fun MoneyField(label: String, value: String, onChange: ((String) -> Unit)?, help: String, modifier: Modifier) {
    Column(modifier) {
        OutlinedTextField(
            value = value,
            onValueChange = { onChange?.invoke(digits(it)) },
            readOnly = onChange == null,
            enabled = true,
            label = { Text(label) },
            prefix = { Text("₹ ") },
            textStyle = Type.body,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        Text(help, style = Type.small, color = colors.onSurfaceVariant, modifier = Modifier.padding(start = 16.dp, top = 4.dp))
    }
}

@Composable
fun TaskSheet(
    agenda: Agenda,
    task: Task,
    onDone: () -> Unit,
    onOpenTask: (Task) -> Unit,
    onOpenEpic: (Task) -> Unit,
    onToggle: (Task) -> Unit,
    version: Int,
    onNotYet: (Task) -> Unit = {},
) {
    val tree = remember(version) { agenda.tree() }
    val live = tree.byId[task.id] ?: task
    var title by remember(task.id) { mutableStateOf(task.title) }
    var notes by remember(task.id) { mutableStateOf(task.notes) }
    var date by remember(task.id) { mutableStateOf(task.dueDate) }
    var time by remember(task.id) { mutableStateOf(task.dueTime) }
    var repeat by remember(task.id) { mutableStateOf(task.repeat) }
    var parentId by remember(task.id) { mutableStateOf(task.parentId) }
    var every by remember(task.id) { mutableStateOf(task.repeatEvery) }
    var repDays by remember(task.id) { mutableStateOf(task.repeatDays) }
    var important by remember(task.id) { mutableStateOf(task.important) }
    var budgetOn by remember(task.id) { mutableStateOf(task.budgetOn) }
    var planned by remember(task.id) { mutableStateOf(task.planned?.toString() ?: "") }
    var spent by remember(task.id) { mutableStateOf(task.spent?.toString() ?: "") }
    var paid by remember(task.id) { mutableStateOf(task.paid) }
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }
    var newSub by remember(task.id) { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    // Existing tasks open to read; Edit switches to the form.
    var editing by remember(task.id) { mutableStateOf(task.id == 0L) }
    var who by remember(task.id) { mutableStateOf(Contacts.Person(task.contactName, task.contactPhones)) }
    val pickWho = rememberPersonPicker { who = it }
    val today = LocalDate.now()
    val isNew = task.id == 0L
    val ancestors = tree.ancestors(live)
    val kids = if (isNew) emptyList() else tree.children(task.id)
    val budgetKids = kids.filter { tree.budgetOn(it) }

    /** The edited task, as it would be saved. */
    fun edited(): Task {
        // Weekly on chosen days: start on the first of them.
        val weekly = date != null && repeat == Repeat.WEEKLY && repDays != 0
        val d = if (weekly) Repeat.firstOn(date!!, repDays) else date
        return live.copy(
            repeatEvery = if (repeat == Repeat.NONE || repeat == Repeat.WEEKDAYS) 1 else every,
            repeatDays = if (repeat == Repeat.WEEKLY) repDays else 0,
            title = title.trim(), notes = notes.trim(),
            dueDay = d?.toEpochDay(), dueMinute = if (d == null) null else time?.let { it.hour * 60 + it.minute },
            repeat = if (d == null) Repeat.NONE else repeat, important = important, parentId = parentId,
            budgetOn = budgetOn, planned = planned.toLongOrNull(), spent = spent.toLongOrNull(), paid = paid,
            contactName = who.name, contactPhones = who.phones,
        )
    }

    fun save(): Long {
        if (title.isBlank()) return task.id
        val t = edited()
        return if (isNew) agenda.addTask(t) else { agenda.updateTask(t); t.id }
    }

    SheetFrame({ if (editing && !isNew && title.isNotBlank()) save(); onDone() }) {
        if (!editing) {
            TaskView(
                agenda, live, tree, ancestors,
                onOpenTask = onOpenTask, onOpenEpic = onOpenEpic, onToggle = onToggle, onNotYet = onNotYet,
                onEdit = { editing = true }, onDelete = { if (kids.isNotEmpty()) confirmDelete = true else { agenda.deleteTask(task.id); onDone() } },
                onDone = onDone,
            )
        } else {
        Column(Modifier.imePadding()) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
                // Where it sits: Wedding › Food › …
                if (ancestors.isNotEmpty()) {
                    FlowRow(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.Center) {
                        ancestors.forEachIndexed { i, p ->
                            Row(
                                Modifier
                                    .clickable {
                                        if (title.isNotBlank()) save()
                                        if (p.isEpic) onOpenEpic(p) else onOpenTask(p)
                                    }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (i == 0 && p.isEpic) {
                                    Icon(Icons.Rounded.Favorite, null, tint = colors.primary, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                }
                                Text(p.title, style = Type.label, color = colors.primary)
                            }
                            Icon(Icons.Rounded.ChevronRight, null, tint = colors.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp).size(18.dp).align(Alignment.CenterVertically))
                        }
                        Text(
                            title.ifBlank { "New task" }, style = Type.label, color = colors.onSurface,
                            modifier = Modifier.padding(vertical = 6.dp).align(Alignment.CenterVertically),
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (live.isExpect) "Expecting" else if (isNew) "New task" else "Task",
                        style = Type.title, color = colors.onSurface, modifier = Modifier.weight(1f),
                    )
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
                if (live.isExpect) {
                    ListRow(
                        who.name.ifBlank { "Who?" },
                        if (who.phones.isNotBlank()) who.phones.split(',').first() + " · their call will be noticed" else "Pick a contact so their call can be noticed",
                        Icons.Rounded.Person, { pickWho() },
                    ) { Text("Pick", style = Type.label, color = colors.primary) }
                    if (!live.done) Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { save(); onToggle(live); onDone() }) { Text("It happened", style = Type.label) }
                        if (live.followupId == null) {
                            androidx.compose.material3.OutlinedButton(onClick = { save(); onNotYet(live); onDone() }) { Text("Not yet, follow up", style = Type.label) }
                        }
                    }
                    live.followupId?.let { fid -> tree.byId[fid] }?.let { f ->
                        ListRow("Follow-up: ${f.title}", if (f.done) "Done" else dueText(f).ifEmpty { "Open" }, Icons.Rounded.ChevronRight, { save(); onOpenTask(f) })
                    }
                }
                Spacer(Modifier.height(8.dp))
                val dueSub = when {
                    date != null -> dayLabel(date!!, today) + (live.relDays?.takeIf { live.dueDay == date?.toEpochDay() }?.let {
                        " · ${relLabel(it)} ${tree.epicOf(live)?.title ?: ""}".trimEnd()
                    } ?: "")
                    kids.isNotEmpty() -> "No date. It follows its subtasks."
                    else -> "Someday"
                }
                ListRow("Due date", dueSub, Icons.Rounded.CalendarToday, { pickDate = true }) { Chevron() }
                if (date != null) {
                    ListRow("Time", time?.format(TIME) ?: "Any time", Icons.Rounded.Schedule, { pickTime = true }) { Chevron() }
                }
                FlowRow(Modifier.padding(start = 40.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("Today", date == today) { date = today }
                    Chip("Tomorrow", date == today.plusDays(1)) { date = today.plusDays(1) }
                    Chip("Next week", date == today.plusWeeks(1)) { date = today.plusWeeks(1) }
                    Chip("Someday", date == null) { date = null; time = null }
                    if (time != null) Chip("Any time", false) { time = null }
                }
                if (!live.isSection && kids.isEmpty()) {
                    Text("Repeat", style = Type.label, color = colors.onSurface, modifier = Modifier.padding(top = 20.dp, bottom = 4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            Repeat.NONE to "None", Repeat.DAILY to "Daily", Repeat.WEEKDAYS to "Weekdays",
                            Repeat.WEEKLY to "Weekly", Repeat.MONTHLY to "Monthly", Repeat.YEARLY to "Yearly",
                        ).forEach { (r, l) ->
                            // A repeat needs a first date: today if none is set.
                            Chip(l, repeat == r && (date != null || r == Repeat.NONE)) {
                                if (r != repeat) { every = 1; repDays = 0 }
                                repeat = r
                                if (r != Repeat.NONE && date == null) date = today
                            }
                        }
                    }
                    if (repeat != Repeat.NONE && repeat != Repeat.WEEKDAYS && date != null) {
                        // Every N days / weeks / months / years.
                        val unit = when (repeat) { Repeat.DAILY -> "day"; Repeat.WEEKLY -> "week"; Repeat.MONTHLY -> "month"; else -> "year" }
                        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Every", style = Type.body, color = colors.onSurface)
                            IconButton(onClick = { if (every > 1) every-- }, enabled = every > 1) { Icon(Icons.Rounded.Remove, "Less") }
                            Text("$every", style = Type.bodyMedium, color = colors.onSurface)
                            IconButton(onClick = { if (every < 99) every++ }) { Icon(Icons.Rounded.Add, "More") }
                            Text(if (every == 1) unit else unit + "s", style = Type.body, color = colors.onSurface)
                        }
                        if (repeat == Repeat.WEEKLY) {
                            // On which days; none picked means the due date's own day.
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                java.time.DayOfWeek.entries.forEach { dw ->
                                    val on = if (repDays == 0) dw == date!!.dayOfWeek else Repeat.hasDay(repDays, dw)
                                    Chip(dw.getDisplayName(java.time.format.TextStyle.SHORT, Locale.getDefault()), on) {
                                        val base = if (repDays == 0) Repeat.bit(date!!.dayOfWeek) else repDays
                                        val nextDays = base xor Repeat.bit(dw)
                                        if (nextDays != 0) repDays = nextDays
                                    }
                                }
                            }
                        }
                    }
                    if (repeat != Repeat.NONE && date != null) {
                        val start = if (repeat == Repeat.WEEKLY && repDays != 0) Repeat.firstOn(date!!, repDays) else date!!
                        Text(repeatExplain(repeat, start, every, repDays) + ". Ticking it off moves it to the next date.", style = Type.small, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                    }
                }
                HorizontalDivider(color = colors.outlineVariant, modifier = Modifier.padding(vertical = 12.dp))
                ListRow("Important", "Shows first and check-ins are firmer", Icons.Rounded.PriorityHigh, { important = !important }) {
                    Switch(checked = important, onCheckedChange = { important = it })
                }
                // Section: move a top-level task in or out of a section (within its epic, or your own).
                val parentNow = task.parentId?.let { tree.byId[it] }
                if (!live.isEpic && !live.isSection && !live.isExpect && (parentNow == null || parentNow.isEpic || parentNow.isSection)) {
                    val epic = tree.epicOf(live) ?: parentNow?.takeIf { it.isEpic }
                    val choices = if (epic != null) tree.sectionsOf(epic.id) else tree.ownSections().filter { !it.done }
                    if (choices.isNotEmpty()) {
                        Text("Section", style = Type.label, color = colors.onSurface, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val none = epic?.id
                            Chip("None", parentId == none) { parentId = none }
                            choices.forEach { sec -> Chip(sec.title, parentId == sec.id) { parentId = sec.id } }
                        }
                    }
                }

                // ---- Budget ----
                val probe = edited()
                val parent = live.parentId?.let { tree.byId[it] }
                val inherited = parent?.let { tree.budgetOn(it) } ?: false
                val effectiveOn = budgetOn ?: inherited
                val source = parent?.let { p -> if (p.budgetOn != null) p else tree.budgetSource(p) ?: p }
                val budgetSub = when {
                    budgetOn == null && source != null -> (if (inherited) "On, from " else "Off, like ") + source.title
                    budgetOn == true -> "On"
                    else -> "Off"
                }
                if (!live.isExpect) ListRow("Budget", budgetSub, Icons.Rounded.Payments, { budgetOn = !effectiveOn }) {
                    Switch(checked = effectiveOn, onCheckedChange = { budgetOn = it })
                }
                if (effectiveOn && !live.isExpect) {
                    val m = Tree(tree.all.filter { it.id != probe.id } + probe, tree.expenses).money(probe)
                    val sumMode = budgetKids.isNotEmpty()
                    Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        MoneyField(
                            "Planned",
                            if (sumMode && planned.isEmpty()) m.planned.toString() else planned,
                            { planned = it },
                            if (sumMode && planned.isEmpty()) "Sum of subtasks" else "Set by hand",
                            Modifier.weight(1f),
                        )
                        MoneyField(
                            "Spent",
                            if (sumMode) m.spent.toString() else spent,
                            if (sumMode) null else { v -> spent = v },
                            if (sumMode) "Sum of subtasks" else if (paid) "Paid" else "Not paid yet",
                            Modifier.weight(1f),
                        )
                    }
                    if (sumMode && planned.isNotEmpty()) {
                        TextButton(onClick = { planned = "" }) {
                            Text("Σ  Use the sum of subtasks", style = Type.label)
                        }
                        val un = m.unallocated
                        if (un > 0) Text("Unallocated ${rupees(un)}", style = Type.small, color = colors.onSurfaceVariant, modifier = Modifier.padding(start = 16.dp))
                        if (un < 0) Text("Subtasks plan ${rupees(-un)} more than this", style = Type.smallBold, color = colors.error, modifier = Modifier.padding(start = 16.dp))
                    }
                    if (!sumMode) {
                        ListRow("Paid", null, null, { paid = !paid }) { Switch(checked = paid, onCheckedChange = { paid = it }) }
                    }
                    if (parent != null && tree.budgetOn(parent)) {
                        val pm = tree.money(parent)
                        if (pm.planned > 0) {
                            Text(
                                "Uses ${(m.planned * 100 / pm.planned)}% of ${parent.title}'s ${rupeesShort(pm.planned)}",
                                style = Type.small, color = colors.onSurfaceVariant, modifier = Modifier.padding(start = 16.dp, top = 4.dp),
                            )
                        }
                    }
                }

                // ---- Subtasks ----
                if (!isNew && !live.isExpect) {
                    HorizontalDivider(color = colors.outlineVariant, modifier = Modifier.padding(vertical = 12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Subtasks", style = Type.section, color = colors.onSurface)
                        if (kids.isNotEmpty()) {
                            val done = kids.count { it.done }
                            Spacer(Modifier.width(8.dp))
                            Text("$done/${kids.size}", style = Type.smallBold, color = colors.onSurfaceVariant)
                            Spacer(Modifier.width(8.dp))
                            ProgressBar(done.toFloat() / kids.size, Modifier.width(64.dp))
                        }
                    }
                    val openMap = remember(task.id) { androidx.compose.runtime.mutableStateMapOf<Long, Boolean>() }
                    kids.forEach { c ->
                        androidx.compose.runtime.key(c.id) {
                            SubtaskTree(c, tree, 0, openMap, onToggle) { if (title.isNotBlank()) save(); onOpenTask(it) }
                        }
                    }
                    OutlinedTextField(
                        value = newSub,
                        onValueChange = { newSub = it },
                        placeholder = { Text("Add subtask, e.g. \"tasting session 20 dec\"") },
                        leadingIcon = { Icon(Icons.Rounded.Add, null) },
                        textStyle = Type.body,
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            if (newSub.isNotBlank()) { agenda.addSubtask(task.id, newSub); newSub = "" }
                        }),
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp),
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
            SheetActions(
                !isNew, title.isNotBlank(),
                { if (kids.isNotEmpty()) confirmDelete = true else { agenda.deleteTask(task.id); onDone() } },
                { save(); onDone() },
            )
        }
        }
    }
    if (pickDate) PickDate(date ?: today, { date = it }, { pickDate = false })
    if (pickTime) PickTime(time ?: LocalTime.of(9, 0), { time = it }, { pickTime = false })
    if (confirmDelete) {
        val n = tree.descendants(task.id).size
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${task.title}?") },
            text = { Text("Its $n subtask${if (n == 1) "" else "s"} will be deleted too.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; agenda.deleteTask(task.id); onDone() }) { Text("Delete", color = colors.error) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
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

// ---- Task view ----

/** A task to read: what, when, where it sits, its subtasks; with quick actions and Edit. */
@Composable
private fun TaskView(
    agenda: Agenda,
    t: Task,
    tree: Tree,
    ancestors: List<Task>,
    onOpenTask: (Task) -> Unit,
    onOpenEpic: (Task) -> Unit,
    onToggle: (Task) -> Unit,
    onNotYet: (Task) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDone: () -> Unit,
) {
    val today = LocalDate.now()
    val kids = tree.children(t.id)
    var newSub by remember(t.id) { mutableStateOf("") }
    val openMap = remember(t.id) { androidx.compose.runtime.mutableStateMapOf<Long, Boolean>() }
    var viewPickDate by remember(t.id) { mutableStateOf(false) }
    if (viewPickDate) PickDate(t.dueDate ?: today, { agenda.updateTask(t.copy(dueDay = it.toEpochDay())) }, { viewPickDate = false })
    Column(Modifier.imePadding()) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            if (ancestors.isNotEmpty()) {
                FlowRow(Modifier.padding(bottom = 4.dp)) {
                    ancestors.forEach { p ->
                        Text(
                            p.title, style = Type.label, color = colors.primary,
                            modifier = Modifier
                                .clickable { if (p.isEpic) onOpenEpic(p) else onOpenTask(p) }
                                .padding(vertical = 6.dp)
                                .align(Alignment.CenterVertically),
                        )
                        Icon(Icons.Rounded.ChevronRight, null, tint = colors.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp).size(18.dp).align(Alignment.CenterVertically))
                    }
                }
            }
            // Title with its tick box (or hourglass for an expectation).
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (t.isExpect && !t.done) {
                    Icon(Icons.Rounded.HourglassTop, null, tint = colors.tertiary, modifier = Modifier.padding(end = 12.dp).size(26.dp))
                } else {
                    RoundCheck(t.done, "Mark ${t.title} done", error = t.isOverdue()) { onToggle(t) }
                }
                Text(
                    t.title, style = Type.headline,
                    color = if (t.done) colors.onSurfaceVariant else colors.onSurface,
                    textDecoration = if (t.done) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
                    modifier = Modifier.weight(1f),
                )
                if (t.important && !t.done) Dot(colors.tertiary, 10)
            }
            // Actions first: the things you open a task to do.
            if (!t.done) {
                FlowRow(Modifier.padding(top = 8.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onToggle(t); onDone() }) { Text(if (t.isExpect) "It happened" else "Done", style = Type.label) }
                    if (t.isExpect && t.followupId == null) {
                        androidx.compose.material3.OutlinedButton(onClick = { onNotYet(t); onDone() }) { Text("Not yet, follow up", style = Type.label) }
                    }
                    if (!t.isExpect && t.dueDay != today.plusDays(1).toEpochDay()) {
                        androidx.compose.material3.OutlinedButton(onClick = { agenda.moveToTomorrow(t.id); onDone() }) { Text("Tomorrow", style = Type.label) }
                    }
                    if (t.dueDay != null) {
                        androidx.compose.material3.OutlinedButton(onClick = { agenda.snooze(t.id, 60); onDone() }) { Text("Snooze 1h", style = Type.label) }
                    }
                }
            } else {
                androidx.compose.material3.OutlinedButton(onClick = { onToggle(t) }, modifier = Modifier.padding(vertical = 8.dp)) { Text("Not done yet", style = Type.label) }
            }
            // When.
            val dateLine = when {
                t.dueDate != null -> dayLabel(t.dueDate!!, today) + (t.dueTime?.let { " · ${it.format(TIME)}" } ?: "")
                kids.isNotEmpty() -> "No date. It follows its subtasks."
                else -> "Someday"
            }
            val dateSub = buildList {
                if (t.isOverdue()) add(if (t.isExpect) "Expected " + lateText(t).lowercase().replace(" late", " ago") else "Overdue: " + lateText(t).lowercase())
                t.relDays?.let { r -> add(relLabel(r) + (tree.epicOf(t)?.let { " ${it.title}" } ?: "")) }
                if (t.repeat != Repeat.NONE && t.dueDate != null) add(repeatExplain(t.repeat, t.dueDate!!, t.repeatEvery, t.repeatDays))
            }.joinToString("\n").ifEmpty { null }
            // Tap the date to change it right here.
            ListRow(if (t.isExpect) "By $dateLine" else dateLine, dateSub ?: "Tap to change", Icons.Rounded.CalendarToday, { if (kids.isEmpty() || t.dueDate != null) viewPickDate = true }) { Chevron() }
            ListRow(
                if (t.important) "Important" else "Not marked important", "Tap to switch", Icons.Rounded.PriorityHigh,
                { agenda.updateTask(t.copy(important = !t.important)) },
            ) { Switch(checked = t.important, onCheckedChange = { agenda.updateTask(t.copy(important = it)) }) }
            if (t.isExpect) {
                ListRow(
                    t.contactName.ifBlank { "No one picked" },
                    if (t.contactPhones.isNotBlank()) t.contactPhones.split(',').first() else null,
                    Icons.Rounded.Person,
                )
                t.followupId?.let { tree.byId[it] }?.let { f ->
                    ListRow("Follow-up: ${f.title}", if (f.done) "Done" else dueText(f).ifEmpty { "Open" }, Icons.Rounded.ChevronRight, { onOpenTask(f) })
                }
            }
            if (tree.budgetOn(t)) {
                val m = tree.money(t)
                ListRow(
                    "${rupees(m.spent)} of ${rupees(m.planned)}",
                    buildList {
                        if (m.over) add("Over by ${rupees(m.spent - m.planned)}")
                        else if (m.planned > 0) add("${rupees(m.planned - m.spent)} left")
                        if (!tree.children(t.id).any { tree.budgetOn(it) }) add(if (t.paid) "Paid" else "Not paid")
                    }.joinToString(" · ").ifEmpty { null },
                    Icons.Rounded.Payments,
                )
            }
            if (t.notes.isNotBlank()) {
                Text(t.notes, style = Type.body, color = colors.onSurfaceVariant, modifier = Modifier.clickable(onClick = onEdit).padding(vertical = 8.dp))
            } else {
                Text("Add notes", style = Type.label, color = colors.primary, modifier = Modifier.clickable(onClick = onEdit).padding(vertical = 10.dp))
            }
            // Subtasks.
            if (!t.isExpect) {
                HorizontalDivider(color = colors.outlineVariant, modifier = Modifier.padding(vertical = 8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Subtasks", style = Type.section, color = colors.onSurface)
                    if (kids.isNotEmpty()) {
                        val (d, n) = tree.progress(t.id)
                        Spacer(Modifier.width(8.dp))
                        Text("$d/$n", style = Type.smallBold, color = colors.onSurfaceVariant)
                        Spacer(Modifier.width(8.dp))
                        ProgressBar(d.toFloat() / n, Modifier.width(64.dp))
                    }
                }
                kids.forEach { c -> androidx.compose.runtime.key(c.id) { SubtaskTree(c, tree, 0, openMap, onToggle, onOpenTask) } }
                OutlinedTextField(
                    value = newSub,
                    onValueChange = { newSub = it },
                    placeholder = { Text("Add subtask, e.g. \"tasting session 20 dec\"") },
                    leadingIcon = { Icon(Icons.Rounded.Add, null) },
                    textStyle = Type.body, singleLine = true, shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (newSub.isNotBlank()) { agenda.addSubtask(t.id, newSub); newSub = "" } }),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp),
                )
            }
        }
        HorizontalDivider(color = colors.outlineVariant)
        Row(Modifier.fillMaxWidth().padding(12.dp).navigationBarsPadding(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onDelete) {
                Icon(Icons.Rounded.Delete, null, tint = colors.error, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Delete", style = Type.label, color = colors.error)
            }
            Spacer(Modifier.weight(1f))
            Button(onClick = onEdit, modifier = Modifier.height(48.dp)) {
                Icon(Icons.Rounded.Edit, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Edit", style = Type.label)
            }
        }
    }
}

// ---- Event view ----

/** An event as Agenda shows it: read first, with Edit (Agenda's own) or Open in Calendar (phone calendars). */
@Composable
fun EventViewSheet(
    agenda: Agenda,
    e: app.pane.agenda.data.AgendaItem.EventItem,
    onDone: () -> Unit,
    onEdit: (OwnEvent) -> Unit,
    onOpenEpic: (Task) -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val zone = ZoneId.systemDefault()
    val own = remember(e.ownId) { e.ownId?.let { agenda.db.event(it) } }
    val epic = remember(own?.epicId) { own?.epicId?.let { agenda.db.task(it) } }
    var confirmDelete by remember { mutableStateOf(false) }
    val start = Instant.ofEpochMilli(e.start).atZone(zone)
    val end = Instant.ofEpochMilli(e.end).atZone(zone)
    val bar = if (e.color != 0) androidx.compose.ui.graphics.Color(e.color) else colors.primary

    SheetFrame(onDone) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.Top) {
                androidx.compose.foundation.layout.Box(
                    Modifier.padding(top = 8.dp).size(14.dp).background(bar, RoundedCornerShape(4.dp))
                )
                Spacer(Modifier.width(14.dp))
                Text(e.title, style = Type.headline, color = colors.onSurface)
            }
            Spacer(Modifier.height(12.dp))
            val dayText = start.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.getDefault()))
            val timeText = if (e.allDay) "All day" else {
                val mins = java.time.Duration.between(start, end).toMinutes()
                val len = if (mins % 60 == 0L) "${mins / 60} h" else if (mins > 60) "${mins / 60} h ${mins % 60} min" else "$mins min"
                "${start.format(TIME)} – ${end.format(TIME)}  ($len)"
            }
            ListRow(dayText, timeText, Icons.Rounded.CalendarToday)
            if (e.location.isNotBlank()) {
                ListRow(e.location, "Open in Maps", Icons.Rounded.LocationOn, {
                    runCatching {
                        context.startActivity(
                            android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("geo:0,0?q=" + android.net.Uri.encode(e.location)))
                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                })
            }
            ListRow(if (own != null) "Agenda" else e.calendarName, if (own != null) "Made in Agenda" else "Phone calendar", Icons.Rounded.Event)
            if (own != null && !own.allDay) {
                val r = own.remindMinutes
                ListRow(
                    when {
                        r < 0 -> "No reminder"
                        r == 0 -> "Reminder at the start"
                        r % 1440 == 0 -> "Reminder ${r / 1440} day before"
                        r % 60 == 0 -> "Reminder ${r / 60} h before"
                        else -> "Reminder $r min before"
                    },
                    null, Icons.Rounded.Notifications,
                )
            }
            if (epic != null) {
                ListRow("Part of ${epic.title}", "Open the epic", Icons.Rounded.Favorite, { onDone(); onOpenEpic(epic) }) { Chevron() }
            }
            if (own != null && own.notes.isNotBlank()) {
                Text("Notes", style = Type.label, color = colors.onSurface, modifier = Modifier.padding(top = 8.dp))
                Text(own.notes, style = Type.body, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
            }
            HorizontalDivider(color = colors.outlineVariant, modifier = Modifier.padding(top = 8.dp))
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (own != null) {
                    TextButton(onClick = { confirmDelete = true }) {
                        Icon(Icons.Rounded.Delete, null, tint = colors.error, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Delete", style = Type.label, color = colors.error)
                    }
                    Spacer(Modifier.weight(1f))
                    Button(onClick = { onDone(); onEdit(own) }, modifier = Modifier.height(48.dp)) {
                        Icon(Icons.Rounded.Edit, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Edit", style = Type.label)
                    }
                } else {
                    Spacer(Modifier.weight(1f))
                    Button(onClick = {
                        e.calendarEventId?.let { id ->
                            runCatching {
                                context.startActivity(
                                    android.content.Intent(
                                        android.content.Intent.ACTION_VIEW,
                                        android.content.ContentUris.withAppendedId(android.provider.CalendarContract.Events.CONTENT_URI, id),
                                    )
                                        .putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.start)
                                        .putExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, e.end)
                                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        }
                        onDone()
                    }, modifier = Modifier.height(48.dp)) { Text("Open in Calendar", style = Type.label) }
                }
            }
        }
    }
    if (confirmDelete && own != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${own.title}?") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; agenda.deleteEvent(own.id); onDone() }) { Text("Delete", color = colors.error) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}
