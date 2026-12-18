@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.pane.agenda.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EventRepeat
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pane.agenda.data.Agenda
import app.pane.agenda.data.AgendaItem
import app.pane.agenda.data.OwnEvent
import app.pane.agenda.data.Task
import app.pane.agenda.data.Templates
import app.pane.agenda.data.Tree
import app.pane.agenda.data.relLabel
import app.pane.agenda.data.rupees
import app.pane.agenda.data.rupeesShort
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val DMY = DateTimeFormatter.ofPattern("dd/MM/yyyy")

// ---- Epics list ----

@Composable
fun EpicsScreen(agenda: Agenda, version: Int, a: Actions, onBack: () -> Unit) {
    val tree = load(version, Tree(emptyList())) { agenda.tree() }
    val epics = tree.all.filter { it.isEpic }.sortedWith(compareBy({ it.done }, { it.dueDay ?: Long.MAX_VALUE }))
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 40.dp)) {
        item {
            IconButton(onClick = onBack, modifier = Modifier.padding(top = 8.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = colors.onSurface)
            }
            Row(Modifier.padding(start = 8.dp, top = 16.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Epics", style = Type.display, color = colors.onSurface, modifier = Modifier.weight(1f))
                FilledTonalButton(onClick = a.newEpic) {
                    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("New epic", style = Type.label)
                }
            }
        }
        if (epics.isEmpty()) item {
            Text(
                "An epic is something big you plan ahead for: a wedding, a move, a trip. It gets its own page, a countdown, sections of tasks and an optional budget.",
                style = Type.body, color = colors.onSurfaceVariant, modifier = Modifier.padding(8.dp),
            )
        }
        items(epics, key = { it.id }) { e ->
            EpicCard(e, tree, { a.openEpic(e) }, Modifier.fillMaxWidth().padding(bottom = 8.dp))
        }
    }
}

// ---- Epic page ----

private enum class EpicTab(val label: String) { PLAN("Plan"), TIMELINE("Timeline"), BUDGET("Budget"), EVENTS("Events"), NOTES("Notes") }

@Composable
fun EpicScreen(
    agenda: Agenda,
    version: Int,
    epicId: Long,
    a: Actions,
    onBack: () -> Unit,
    onEdit: (Task) -> Unit,
    onNewTask: (Task) -> Unit,
    onNewEvent: (OwnEvent) -> Unit,
    onOpenEvent: (OwnEvent) -> Unit,
) {
    val tree = load(version, Tree(emptyList())) { agenda.tree() }
    val events = load(version, emptyList<OwnEvent>()) { agenda.db.epicEvents(epicId) }
    val epic = tree.byId[epicId]
    var tab by rememberSaveable { mutableStateOf(EpicTab.PLAN) }
    val open = remember { mutableStateMapOf<Long, Boolean>() }
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var addingTo by remember { mutableStateOf<Long?>(null) }
    var line by remember { mutableStateOf("") }
    var newSection by remember { mutableStateOf(false) }
    var editingExpense by remember { mutableStateOf<app.pane.agenda.data.Expense?>(null) }

    if (epic == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Loading…", color = colors.onSurfaceVariant) }
        return
    }
    val (done, total) = tree.progress(epic.id)
    val slipping = tree.slipping(epic.id)
    val week = tree.dueThisWeek(epic.id)
    val budgeted = tree.budgetOn(epic)
    val money = tree.money(epic)
    val days = daysTo(epic.dueDate)
    val sections = tree.sectionsOf(epic.id)
    val loose = tree.looseTasksOf(epic.id)
    val tabs = if (budgeted) EpicTab.entries else EpicTab.entries.filter { it != EpicTab.BUDGET }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
        // Top bar.
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = colors.onSurface) }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { onEdit(epic) }) { Icon(Icons.Rounded.Edit, "Edit epic", tint = colors.onSurfaceVariant) }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "More", tint = colors.onSurfaceVariant) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Add task") }, onClick = { menu = false; tab = EpicTab.PLAN; newSection = false; addingTo = epic.id; line = "" })
                        DropdownMenuItem(text = { Text("Add section") }, onClick = { menu = false; tab = EpicTab.PLAN; newSection = true })
                        DropdownMenuItem(text = { Text(if (epic.done) "Reopen epic" else "Mark epic done") }, onClick = {
                            menu = false
                            agenda.db.save(epic.copy(done = !epic.done, doneAt = if (epic.done) null else System.currentTimeMillis()))
                            agenda.changed()
                        })
                        DropdownMenuItem(text = { Text("Delete epic", color = colors.error) }, onClick = { menu = false; confirmDelete = true })
                    }
                }
            }
        }
        // Header.
        item {
            Column(Modifier.padding(horizontal = 20.dp)) {
                Text(epic.title, style = Type.display.copy(fontSize = 40.sp, lineHeight = 44.sp), color = colors.onSurface)
                FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    epic.dueDate?.let { d ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.CalendarToday, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(d.format(DateTimeFormatter.ofPattern("EEE dd/MM/yyyy", Locale.getDefault())), style = Type.small, color = colors.onSurfaceVariant)
                        }
                    }
                    if (epic.place.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.LocationOn, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(epic.place, style = Type.small, color = colors.onSurfaceVariant)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.Bottom) {
                        if (epic.dueDate == null) {
                            // No date: no countdown, just how far along it is.
                            Text(
                                if (total == 0) "—" else "${done * 100 / total}%",
                                style = Type.display.copy(fontSize = 64.sp, lineHeight = 64.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Normal),
                                color = colors.onSurface,
                            )
                            Text(if (total == 0) " no tasks yet" else " done · no date", style = Type.body, color = colors.onSurfaceVariant, modifier = Modifier.padding(bottom = 10.dp))
                        } else {
                        Text(
                            if (days > 0) days.toString() else if (days == 0L) "Today" else "Done",
                            style = Type.display.copy(fontSize = 64.sp, lineHeight = 64.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Normal),
                            color = colors.onSurface,
                        )
                        if (days > 0) Text(if (days == 1L) " day to go" else " days to go", style = Type.body, color = colors.onSurfaceVariant, modifier = Modifier.padding(bottom = 10.dp))
                        }
                    }
                    ProgressRing(if (total == 0) 0f else done.toFloat() / total, size = 88, stroke = 8, textSize = 18)
                }
                HorizontalDivider(color = colors.outlineVariant, modifier = Modifier.padding(vertical = 14.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("$done of $total done", style = Type.smallBold, color = colors.onSurface)
                    Text("${slipping.size} slipping", style = Type.smallBold, color = if (slipping.isNotEmpty()) colors.error else colors.onSurfaceVariant)
                    Text("${week.size} due this week", style = Type.smallBold, color = colors.onSurface)
                    if (budgeted) Text("${rupeesShort(money.spent)} of ${rupeesShort(money.planned)} spent", style = Type.smallBold, color = if (money.over) colors.error else colors.onSurface)
                }
            }
        }
        // This week's check-in.
        if (week.isNotEmpty() || slipping.isNotEmpty()) item {
            Row(
                Modifier
                    .padding(start = 12.dp, end = 12.dp, top = 16.dp)
                    .fillMaxWidth()
                    .background(colors.tertiaryContainer, RoundedCornerShape(24.dp))
                    .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.EventRepeat, null, tint = colors.onTertiaryContainer)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Weekly check-in", style = Type.small, color = colors.onTertiaryContainer)
                    Text("This week: ${week.size} due, ${slipping.size} slipping", style = Type.bodyMedium, color = colors.onTertiaryContainer)
                }
                Button(onClick = { tab = EpicTab.TIMELINE }) { Text("Review now", style = Type.label) }
            }
        }
        // Tabs.
        item {
            ScrollableTabRow(
                selectedTabIndex = tabs.indexOf(tab).coerceAtLeast(0),
                edgePadding = 8.dp,
                containerColor = colors.surface,
                modifier = Modifier.padding(top = 12.dp),
            ) {
                tabs.forEach { t ->
                    Tab(selected = tab == t, onClick = { tab = t }, text = { Text(t.label, style = Type.label) })
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        when (tab) {
            EpicTab.PLAN -> {
                // Tasks that sit straight under the epic, in no section.
                if (loose.isNotEmpty() || addingTo == epic.id) item(key = "loose") {
                    LooseBlock(
                        "Tasks", loose, tree, a, open, addingTo == epic.id, line, { line = it },
                        { addingTo = if (addingTo == epic.id) null else epic.id; line = "" },
                        { if (line.isNotBlank()) { agenda.addSubtask(epic.id, line); line = "" } },
                    )
                }
                items(sections, key = { "s${it.id}" }) { s ->
                    SectionBlock(s, tree, a, open, addingTo == s.id, line, { line = it }, {
                        addingTo = if (addingTo == s.id) null else s.id; line = ""
                    }, {
                        if (line.isNotBlank()) { agenda.addSubtask(s.id, line); line = "" }
                    })
                }
                item {
                    if (newSection) {
                        OutlinedTextField(
                            value = line, onValueChange = { line = it }, placeholder = { Text("Section name, e.g. Photography") },
                            singleLine = true, shape = RoundedCornerShape(16.dp), textStyle = Type.body,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = {
                                if (line.isNotBlank()) agenda.addTask(Task(title = line.trim(), parentId = epic.id, isSection = true))
                                line = ""; newSection = false
                            }),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        )
                    } else {
                        Row(Modifier.padding(start = 12.dp)) {
                            if (loose.isEmpty() && addingTo != epic.id) {
                                TextButton(onClick = { addingTo = epic.id; newSection = false; line = "" }) {
                                    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Add task", style = Type.label)
                                }
                            }
                            TextButton(onClick = { newSection = true; addingTo = null; line = "" }) {
                                Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Add section", style = Type.label)
                            }
                        }
                    }
                }
            }
            EpicTab.TIMELINE -> {
                val dated = tree.descendants(epic.id).filter { it.dueDay != null }.sortedWith(compareBy({ it.dueDay }, { it.dueMinute ?: 1440 }))
                val undated = tree.descendants(epic.id).count { it.dueDay == null && !it.done && !tree.hasChildren(it.id) }
                val thisMonth = LocalDate.now().withDayOfMonth(1)
                val byMonth = dated.groupBy { it.dueDate!!.withDayOfMonth(1) }
                if (dated.isEmpty()) item {
                    Text("No dated tasks yet. Give tasks a date, or set them relative to the epic.", style = Type.body, color = colors.onSurfaceVariant, modifier = Modifier.padding(20.dp))
                }
                byMonth.forEach { (month, list) ->
                    item(key = "m$month") {
                        val isNow = month == thisMonth
                        val before = epic.dueDate?.let { ChronoUnit.MONTHS.between(month, it.withDayOfMonth(1)) }
                        val label = when {
                            before == null -> ""
                            before > 1 -> "$before months before"
                            before == 1L -> "1 month before"
                            before == 0L -> "The month of"
                            else -> "After"
                        }
                        SectionCard(
                            month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())) + if (isNow) " · This month" else "",
                            if (isNow) Icons.Rounded.CheckCircle else Icons.Rounded.CalendarToday,
                            list.count { !it.done },
                            modifier = Modifier
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                .then(if (isNow) Modifier.border(2.dp, colors.primary, RoundedCornerShape(24.dp)) else Modifier),
                            action = { Text(label, style = Type.small, color = colors.onSurfaceVariant) },
                        ) {
                            list.forEach { t ->
                                // Inside the epic: just the section it's in.
                                val path = tree.ancestors(t).drop(1).lastOrNull()?.title
                                var menu by remember { mutableStateOf(false) }
                                Box {
                                    TaskRow(
                                        t, { a.toggle(t) }, { a.openTask(t) },
                                        path = path, pathColor = tree.colorOf(t),
                                        rel = t.relDays?.let { relLabel(it) },
                                        onLongPress = { menu = true },
                                    )
                                    TaskMenu(t, tree, a, menu) { menu = false }
                                }
                            }
                        }
                    }
                }
                if (undated > 0) item {
                    Text(
                        "$undated task${if (undated == 1) " has" else "s have"} no date yet. Find them under Plan.",
                        style = Type.small, color = colors.onSurfaceVariant, modifier = Modifier.padding(20.dp),
                    )
                }
            }
            EpicTab.BUDGET -> {
                item { Tip(agenda.prefs, "expenses", "Spent money that isn't a task, like an advance? Add it under Expenses: it counts in every total.", Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) }
                item { BudgetSummary(epic, tree) }
                // Expenses: money spent that isn't tied to a task.
                val exps = tree.expenses.filter { it.epicId == epic.id }
                item {
                    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Expenses" + if (exps.isNotEmpty()) "  ·  ${rupeesShort(exps.sumOf { it.amount })}" else "",
                            style = Type.smallBold, color = colors.onSurface, modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { editingExpense = app.pane.agenda.data.Expense(epicId = epic.id, title = "", amount = 0) }) {
                            Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Add expense", style = Type.label)
                        }
                    }
                    if (exps.isEmpty()) {
                        Text(
                            "Advances, deposits, purchases: anything spent that isn't a task.",
                            style = Type.small, color = colors.onSurfaceVariant, modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 4.dp),
                        )
                    }
                }
                items(exps, key = { "x${it.id}" }) { x ->
                    val under = x.parentId?.let { tree.byId[it] }?.title ?: "General"
                    Row(
                        Modifier
                            .padding(horizontal = 12.dp, vertical = 3.dp)
                            .fillMaxWidth()
                            .background(colors.surfaceContainer, RoundedCornerShape(16.dp))
                            .clickable { editingExpense = x }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(x.title, style = Type.body, color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "$under · ${x.date.format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()))}" + if (!x.paid) " · not paid yet" else "",
                                style = Type.small, color = colors.onSurfaceVariant, maxLines = 1,
                            )
                        }
                        Text(rupees(x.amount), style = Type.bodyMedium, color = colors.onSurface)
                    }
                }
                item {
                    Text("Budgeted tasks, most over budget first", style = Type.smallBold, color = colors.onSurface, modifier = Modifier.padding(start = 20.dp, top = 20.dp, bottom = 8.dp))
                }
                val lines = tree.budgetLines(epic.id).map { it to tree.money(it) }
                    .sortedByDescending { (_, m) -> m.spent - m.planned }
                items(lines, key = { "b${it.first.id}" }) { (t, m) ->
                    Row(
                        Modifier
                            .padding(horizontal = 12.dp, vertical = 3.dp)
                            .fillMaxWidth()
                            .background(colors.surfaceContainer, RoundedCornerShape(16.dp))
                            .clickable { a.openTask(t) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(t.title, style = Type.body, color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(tree.ancestors(t).drop(1).joinToString(" › ") { it.title }, style = Type.small, color = colors.onSurfaceVariant, maxLines = 1)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("${rupeesShort(m.spent)} / ${rupeesShort(m.planned)}", style = Type.bodyMedium, color = if (m.over) colors.error else colors.onSurface)
                            Text(
                                if (m.over) "Over by ${rupeesShort(m.spent - m.planned)}" else if (t.paid) "Paid" else "Not paid",
                                style = Type.small, color = if (m.over) colors.error else colors.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            EpicTab.EVENTS -> {
                items(events, key = { "e${it.id}" }) { e ->
                    val item = AgendaItem.EventItem(
                        key = "own:${e.id}", title = e.title, start = e.start, end = e.end, allDay = e.allDay,
                        location = e.location, color = 0, calendarName = "Agenda", ownId = e.id, calendarEventId = null,
                        day = java.time.Instant.ofEpochMilli(e.start).atZone(ZoneId.systemDefault()).toLocalDate(),
                    )
                    Column(
                        Modifier
                            .padding(horizontal = 12.dp, vertical = 3.dp)
                            .fillMaxWidth()
                            .background(colors.surfaceContainer, RoundedCornerShape(16.dp))
                            .padding(horizontal = 12.dp)
                    ) {
                        Text(item.day.format(DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.getDefault())), style = Type.smallBold, color = colors.primary, modifier = Modifier.padding(top = 10.dp))
                        EventRow(item, { onOpenEvent(e) })
                    }
                }
                item {
                    if (events.isEmpty()) Text("No events yet: engagement, fittings, rehearsal…", style = Type.body, color = colors.onSurfaceVariant, modifier = Modifier.padding(20.dp))
                    TextButton(onClick = {
                        val zone = ZoneId.systemDefault()
                        val day = (epic.dueDate ?: LocalDate.now()).let { if (it.isAfter(LocalDate.now())) LocalDate.now().plusDays(7) else it }
                        val start = day.atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
                        onNewEvent(OwnEvent(title = "", start = start, end = start + 3_600_000L, epicId = epic.id))
                    }, modifier = Modifier.padding(start = 12.dp)) {
                        Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Add event", style = Type.label)
                    }
                }
            }
            EpicTab.NOTES -> item {
                var notes by remember(epic.id) { mutableStateOf(epic.notes) }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it; agenda.db.save(epic.copy(notes = it)) },
                    placeholder = { Text("Ideas, contacts, quotes, anything") },
                    textStyle = Type.body, minLines = 8, shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).imePadding(),
                )
            }
        }
    }

    editingExpense?.let { x ->
        androidx.compose.runtime.key(x.id) {
            ExpenseSheet(agenda, x, tree.sectionsOf(epic.id)) { editingExpense = null }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${epic.title}?") },
            text = { Text("All $total of its tasks and its events will be deleted too.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; agenda.deleteTree(epic.id); onBack() }) { Text("Delete", color = colors.error) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

/** One section of an epic's plan: its tasks as a tree, its count and budget, and a line to add a task. */
@Composable
internal fun SectionBlock(
    s: Task, tree: Tree, a: Actions, open: androidx.compose.runtime.snapshots.SnapshotStateMap<Long, Boolean>,
    adding: Boolean, line: String, onLine: (String) -> Unit, onToggleAdd: () -> Unit, onAdd: () -> Unit,
) {
    val (done, total) = tree.progress(s.id)
    val expanded = open[s.id] ?: true
    val money = if (tree.budgetOn(s)) tree.money(s) else null
    Column(
        Modifier
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .fillMaxWidth()
            .background(colors.surfaceContainer, RoundedCornerShape(24.dp))
            .padding(start = 12.dp, end = 4.dp, top = 12.dp, bottom = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).background(colors.surfaceContainerHighest, CircleShape).clickable { a.openTask(s) },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Folder, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp)) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f).clickable { a.openTask(s) }) {
                Text(s.title, style = Type.title.copy(fontSize = 19.sp), color = if (s.done) colors.onSurfaceVariant else colors.onSurface)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("$done/$total", style = Type.smallBold, color = colors.onSurfaceVariant)
                    Spacer(Modifier.width(8.dp))
                    ProgressBar(if (total == 0) 0f else done.toFloat() / total, Modifier.width(120.dp))
                }
            }
            if (money != null && (money.planned > 0 || money.spent > 0)) {
                Text(
                    "${rupeesShort(money.spent)} / ${rupeesShort(money.planned)}",
                    style = Type.small, color = if (money.over) colors.error else colors.onSurfaceVariant,
                )
            }
            IconButton(onClick = { open[s.id] = !expanded }) {
                Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, if (expanded) "Fold" else "Unfold", tint = colors.onSurfaceVariant)
            }
        }
        if (expanded) {
            Column(Modifier.padding(end = 8.dp, top = 4.dp)) {
                tree.children(s.id).forEach { t -> androidx.compose.runtime.key(t.id) { TaskTree(t, tree, a, open) } }
                if (adding) {
                    OutlinedTextField(
                        value = line, onValueChange = onLine,
                        placeholder = { Text("Task, e.g. \"book photographer 10 jan\"") },
                        singleLine = true, shape = RoundedCornerShape(12.dp), textStyle = Type.body,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { onAdd() }),
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    )
                }
                TextButton(onClick = onToggleAdd) {
                    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (adding) "Done adding" else "Add task to ${s.title}", style = Type.label)
                }
            }
        }
    }
}

/** Planned against spent for the whole epic, with a bar per section. */
@Composable
private fun BudgetSummary(epic: Task, tree: Tree) {
    val m = tree.money(epic)
    SectionCard("Budget", Icons.Rounded.Payments, modifier = Modifier.padding(horizontal = 12.dp)) {
        Row(Modifier.padding(vertical = 8.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Spent", style = Type.small, color = colors.onSurfaceVariant)
                Text(rupees(m.spent), style = Type.title, color = if (m.over) colors.error else colors.onSurface)
            }
            Column(Modifier.weight(1f)) {
                Text("Planned", style = Type.small, color = colors.onSurfaceVariant)
                Text(rupees(m.planned), style = Type.title, color = colors.onSurface)
            }
            Column(Modifier.weight(1f)) {
                Text(if (m.planned - m.spent >= 0) "Left" else "Over", style = Type.small, color = colors.onSurfaceVariant)
                Text(rupees(kotlin.math.abs(m.planned - m.spent)), style = Type.title, color = if (m.over) colors.error else colors.primary)
            }
        }
        ProgressBar(if (m.planned == 0L) 0f else m.spent.toFloat() / m.planned, Modifier.fillMaxWidth(), over = m.over)
        if (m.unallocated > 0) {
            Text("Unallocated ${rupees(m.unallocated)}", style = Type.small, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        } else if (m.unallocated < 0) {
            Text("Sections plan ${rupees(-m.unallocated)} more than the total", style = Type.smallBold, color = colors.error, modifier = Modifier.padding(top = 6.dp))
        }
        Spacer(Modifier.height(8.dp))
        tree.children(epic.id).filter { tree.budgetOn(it) }.forEach { s ->
            val sm = tree.money(s)
            Column(Modifier.padding(vertical = 6.dp)) {
                Row {
                    Text(s.title, style = Type.body, color = colors.onSurface, modifier = Modifier.weight(1f))
                    Text("${rupeesShort(sm.spent)} / ${rupeesShort(sm.planned)}", style = Type.small, color = if (sm.over) colors.error else colors.onSurfaceVariant)
                }
                ProgressBar(if (sm.planned == 0L) 0f else sm.spent.toFloat() / sm.planned, Modifier.fillMaxWidth().padding(top = 4.dp), over = sm.over)
            }
        }
    }
}

// ---- New / edit epic ----

@Composable
fun EpicSheet(agenda: Agenda, epic: Task?, onDone: (Long?) -> Unit) {
    val isNew = epic == null
    var name by remember { mutableStateOf(epic?.title ?: "") }
    var date by remember { mutableStateOf<LocalDate?>(if (epic == null) null else epic.dueDate) }
    var place by remember { mutableStateOf(epic?.place ?: "") }
    var budget by remember { mutableStateOf(epic?.budgetOn ?: false) }
    var total by remember { mutableStateOf(epic?.planned?.toString() ?: "") }
    var template by remember { mutableStateOf(Templates.blank) }
    var pickDate by remember { mutableStateOf(false) }
    var color by remember { mutableStateOf(epic?.let { app.pane.agenda.data.Palette.of(it) }) }

    fun save() {
        if (name.isBlank()) return
        if (epic == null) {
            val id = agenda.createEpic(name.trim(), date, place.trim(), budget, total.toLongOrNull(), template)
            color?.let { c -> agenda.db.task(id)?.let { agenda.updateEpic(it.copy(color = c)) } }
            onDone(id)
        } else {
            agenda.updateEpic(epic.copy(title = name.trim(), dueDay = date?.toEpochDay(), place = place.trim(), budgetOn = budget, planned = total.toLongOrNull(), color = color))
            onDone(epic.id)
        }
    }

    SheetFrame({ onDone(null) }) {
        Column(Modifier.imePadding()) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
                Text(if (isNew) "New epic" else "Edit epic", style = Type.title, color = colors.onSurface)
                OutlinedTextField(
                    value = name, onValueChange = { name = it }, label = { Text("Name") }, placeholder = { Text("Wedding") },
                    textStyle = Type.body, singleLine = true, shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                )
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    // A read-only field, so it lines up with Place; tapping anywhere on it opens the picker.
                    Box(Modifier.weight(1f)) {
                        OutlinedTextField(
                            value = date?.format(DateTimeFormatter.ofPattern("EEE dd/MM/yy", Locale.getDefault())) ?: "No date",
                            onValueChange = {}, readOnly = true, label = { Text("Date") },
                            leadingIcon = { Icon(Icons.Rounded.CalendarToday, null) },
                            textStyle = Type.body, singleLine = true, shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Box(Modifier.matchParentSize().padding(top = 8.dp).clickable { pickDate = true })
                    }
                    OutlinedTextField(
                        value = place, onValueChange = { place = it }, label = { Text("Place") },
                        leadingIcon = { Icon(Icons.Rounded.LocationOn, null) },
                        textStyle = Type.body, singleLine = true, shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f),
                    )
                }
                if (date != null) {
                    TextButton(onClick = { date = null }, modifier = Modifier.padding(top = 2.dp)) { Text("Clear date", style = Type.label) }
                }
                if (!isNew && date != null && epic?.dueDay != date?.toEpochDay()) {
                    Text(
                        "Tasks dated relative to the epic move with it.",
                        style = Type.small, color = colors.primary, modifier = Modifier.padding(top = 6.dp),
                    )
                }
                // Colour: shows on its tasks' tags, its card and widgets.
                Text("Colour", style = Type.label, color = colors.onSurface, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    app.pane.agenda.data.Palette.all.forEach { c ->
                        val on = color == c
                        Box(
                            Modifier
                                .size(32.dp)
                                .background(androidx.compose.ui.graphics.Color(c), androidx.compose.foundation.shape.CircleShape)
                                .border(if (on) 3.dp else 0.dp, if (on) colors.onSurface else androidx.compose.ui.graphics.Color.Transparent, androidx.compose.foundation.shape.CircleShape)
                                .clickable { color = c },
                            contentAlignment = Alignment.Center,
                        ) { if (on) Icon(Icons.Rounded.Check, "Picked", tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(18.dp)) }
                    }
                }
                ListRow("Track budget", "Sections and their tasks start budgeted. Any task can opt out.", Icons.Rounded.Payments, { budget = !budget }) {
                    Switch(checked = budget, onCheckedChange = { budget = it })
                }
                if (budget) {
                    MoneyField("Total budget", total, { total = it }, "Split it across sections as you plan.", Modifier.fillMaxWidth())
                }
                if (isNew) {
                    Text("Start from a template", style = Type.label, color = colors.onSurface, modifier = Modifier.padding(top = 20.dp, bottom = 8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = 2) {
                        Templates.all.forEach { tp ->
                            val on = tp == template
                            Column(
                                Modifier
                                    .weight(1f)
                                    .background(if (on) colors.secondaryContainer else colors.surfaceContainer, RoundedCornerShape(16.dp))
                                    .border(if (on) 2.dp else 1.dp, if (on) colors.primary else colors.outlineVariant, RoundedCornerShape(16.dp))
                                    .clickable { template = tp; if (name.isBlank() && tp != Templates.blank) name = tp.name }
                                    .padding(12.dp)
                            ) {
                                Text(tp.name, style = Type.bodyMedium, color = colors.onSurface)
                                Text(
                                    if (tp.sections.isEmpty()) "Start empty" else "${tp.sections.size} sections · ${tp.taskCount} tasks",
                                    style = Type.small, color = colors.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    if (template.sections.isNotEmpty()) {
                        Column(
                            Modifier
                                .padding(top = 12.dp)
                                .fillMaxWidth()
                                .background(colors.surfaceContainer, RoundedCornerShape(16.dp))
                                .padding(16.dp)
                        ) {
                            Row(verticalAlignment = Alignment.Top) {
                                Icon(Icons.Rounded.Link, null, tint = colors.primary, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    date?.let { "${template.taskCount} tasks dated relative to ${it.format(DMY)}. Move the date and they all move with it." }
                                        ?: "No date yet: tasks get their dates when you set one.",
                                    style = Type.small, color = colors.onSurface,
                                )
                            }
                            val today = LocalDate.now()
                            template.sections.forEach { sec ->
                                Text(sec.title, style = Type.bodyMedium, color = colors.onSurface, modifier = Modifier.padding(top = 12.dp, bottom = 2.dp))
                                sec.items.forEach { it ->
                                    val d = it.daysBefore?.let { n -> date?.minusDays(n.toLong()) }
                                    Row(Modifier.padding(vertical = 3.dp)) {
                                        Text(it.title, style = Type.small, color = colors.onSurface, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        it.daysBefore?.let { n -> Text(relLabel(n), style = Type.small, color = colors.onSurfaceVariant) }
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            d?.format(DateTimeFormatter.ofPattern("dd/MM/yy")) ?: "",
                                            style = Type.smallBold,
                                            color = if (d != null && d.isBefore(today)) colors.error else colors.onSurface,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            HorizontalDivider(color = colors.outlineVariant)
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { onDone(null) }) { Text("Cancel", style = Type.label) }
                Spacer(Modifier.weight(1f))
                Button(onClick = { save() }, enabled = name.isNotBlank(), modifier = Modifier.height(48.dp)) {
                    Text(if (isNew) "Create epic" else "Save", style = Type.label)
                }
            }
        }
    }
    if (pickDate) PickDate(date ?: LocalDate.now().plusMonths(3), { date = it }, { pickDate = false })
}


// ---- Expense ----

/** An expense on an epic: what, how much, under which section, when, and whether it's paid. */
@Composable
fun ExpenseSheet(agenda: Agenda, x: app.pane.agenda.data.Expense, sections: List<Task>, onDone: () -> Unit) {
    val isNew = x.id == 0L
    var title by remember { mutableStateOf(x.title) }
    var amount by remember { mutableStateOf(if (x.amount > 0) x.amount.toString() else "") }
    var under by remember { mutableStateOf(x.parentId) }
    var date by remember { mutableStateOf(x.date) }
    var paid by remember { mutableStateOf(x.paid) }
    var notes by remember { mutableStateOf(x.notes) }
    var pickDate by remember { mutableStateOf(false) }
    val ok = title.isNotBlank() && (amount.toLongOrNull() ?: 0L) > 0

    fun save() {
        if (!ok) return
        agenda.saveExpense(
            x.copy(title = title.trim(), amount = amount.toLong(), parentId = under, day = date.toEpochDay(), paid = paid, notes = notes.trim())
        )
        onDone()
    }

    SheetFrame(onDone) {
        Column(Modifier.imePadding()) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
                Text(if (isNew) "New expense" else "Expense", style = Type.title, color = colors.onSurface)
                OutlinedTextField(
                    value = title, onValueChange = { title = it }, label = { Text("What for") },
                    placeholder = { Text("Florist advance") }, textStyle = Type.body, singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                )
                MoneyField("Amount", amount, { amount = it }, "", Modifier.fillMaxWidth().padding(top = 12.dp))
                Text("Filed under", style = Type.label, color = colors.onSurface, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("General", under == null) { under = null }
                    sections.forEach { sec -> Chip(sec.title, under == sec.id) { under = sec.id } }
                }
                ListRow(
                    "Date", date.format(DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.getDefault())),
                    Icons.Rounded.CalendarToday, { pickDate = true },
                ) { Chevron() }
                ListRow("Paid", if (paid) "Money has gone out" else "Committed, not paid yet", Icons.Rounded.Payments, { paid = !paid }) {
                    Switch(checked = paid, onCheckedChange = { paid = it })
                }
                OutlinedTextField(
                    value = notes, onValueChange = { notes = it }, label = { Text("Notes") }, textStyle = Type.body, minLines = 2,
                    shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp),
                )
            }
            SheetActions(!isNew, ok, { agenda.deleteExpense(x.id); onDone() }, { save() })
        }
    }
    if (pickDate) PickDate(date, { date = it }, { pickDate = false })
}


/** Tasks that belong to no section: a card with their trees and a line to add more. */
@Composable
internal fun LooseBlock(
    title: String, tasks: List<Task>, tree: Tree, a: Actions, open: androidx.compose.runtime.snapshots.SnapshotStateMap<Long, Boolean>,
    adding: Boolean, line: String, onLine: (String) -> Unit, onToggleAdd: () -> Unit, onAdd: () -> Unit,
    modifier: Modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
) {
    Column(
        modifier
            .fillMaxWidth()
            .background(colors.surfaceContainer, RoundedCornerShape(24.dp))
            .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 8.dp)
    ) {
        Text(title, style = Type.title.copy(fontSize = 19.sp), color = colors.onSurface, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
        tasks.forEach { t -> androidx.compose.runtime.key(t.id) { TaskTree(t, tree, a, open) } }
        if (adding) {
            OutlinedTextField(
                value = line, onValueChange = onLine,
                placeholder = { Text("Task, e.g. \"buy rings sat\"") },
                singleLine = true, shape = RoundedCornerShape(12.dp), textStyle = Type.body,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onAdd() }),
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
        }
        TextButton(onClick = onToggleAdd) {
            Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (adding) "Done adding" else "Add task", style = Type.label)
        }
    }
}
