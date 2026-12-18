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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.pane.agenda.data.Agenda
import app.pane.agenda.data.DayStatus
import app.pane.agenda.data.Repeat
import app.pane.agenda.data.Routine
import app.pane.agenda.data.RoutineDay
import app.pane.agenda.data.RoutineStep
import app.pane.agenda.data.Routines
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

fun routineIcon(name: String): ImageVector = when (name) {
    "moon" -> Icons.Rounded.Bedtime
    "fitness" -> Icons.Rounded.FitnessCenter
    "book" -> Icons.AutoMirrored.Rounded.MenuBook
    "spa" -> Icons.Rounded.Spa
    "water" -> Icons.Rounded.WaterDrop
    "work" -> Icons.Rounded.Work
    "check" -> Icons.Rounded.TaskAlt
    else -> Icons.Rounded.WbSunny
}

@Composable
private fun statusColor(s: DayStatus): Color = when (s) {
    DayStatus.DONE -> colors.primary
    DayStatus.PARTIAL -> colors.primary.copy(alpha = 0.45f)
    DayStatus.MISSED -> colors.error.copy(alpha = 0.55f)
    DayStatus.SKIPPED, DayStatus.PAUSED -> colors.outline.copy(alpha = 0.5f)
    DayStatus.NOT_STARTED -> colors.surfaceContainerHighest
    DayStatus.OFF -> Color.Transparent
}

private fun statusText(d: RoutineDay): String = when (d.status) {
    DayStatus.DONE -> "Done"
    DayStatus.SKIPPED -> "Skipped today"
    DayStatus.PAUSED -> "Paused"
    DayStatus.MISSED -> "Missed"
    DayStatus.PARTIAL -> "${d.doneSteps} of ${d.steps.size}"
    DayStatus.OFF -> "Not today"
    DayStatus.NOT_STARTED -> d.routine.startMin?.let { "${Routine.hm(it)}–${d.routine.endMin?.let { e -> Routine.hm(e) } ?: ""}" } ?: "Any time"
}

/** Seven small squares: the last week, oldest first. */
@Composable
private fun WeekDots(week: List<DayStatus>) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        week.forEach { s ->
            Box(
                Modifier.size(10.dp)
                    .background(statusColor(s), RoundedCornerShape(3.dp))
                    .then(if (s == DayStatus.OFF) Modifier.border(1.dp, colors.outlineVariant, RoundedCornerShape(3.dp)) else Modifier)
            )
        }
    }
}

// ---- Today strip ----

/** Today's routines at the top of Today: the one that's on now, big; the rest as rings. */
@Composable
fun RoutinesStrip(agenda: Agenda, version: Int, a: Actions) {
    data class Data(val today: List<RoutineDay>, val any: Boolean)
    val data = load(version, Data(emptyList(), true)) {
        val all = agenda.routines.all()
        Data(agenda.routines.today(), all.isNotEmpty())
    }
    if (!data.any) {
        // None yet: a quiet invitation, dismissible.
        Tip(agenda.prefs, "routines-empty", "New: routines. Morning, night, workout: steps with reminders and streaks.", Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 4.dp))
        if (!agenda.prefs.tipSeen("routines-empty")) {
            TextButton(onClick = a.openRoutines, modifier = Modifier.padding(start = 12.dp)) { Text("Set up a routine", style = Type.label) }
        }
        return
    }
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Routines", style = Type.section, color = colors.onSurface)
        if (data.today.isEmpty()) Text("  ·  none today", style = Type.small, color = colors.onSurfaceVariant)
        Spacer(Modifier.weight(1f))
        TextButton(onClick = a.openRoutines) { Text("All", style = Type.label) }
    }
    if (data.today.isEmpty()) return
    val now = LocalTime.now()
    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(data.today, key = { it.routine.id }) { d ->
            val live = agenda.routines.inWindow(d.routine, now) && d.status in setOf(DayStatus.NOT_STARTED, DayStatus.PARTIAL)
            if (live) RoutineNowCard(d, a) else RoutineRingCard(d, a)
        }
    }
}

@Composable
private fun RoutineNowCard(d: RoutineDay, a: Actions) {
    val r = d.routine
    Column(
        Modifier.width(260.dp)
            .background(colors.primaryContainer, RoundedCornerShape(24.dp))
            .clickable { a.openRoutine(r.id) }
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(routineIcon(r.icon), null, tint = colors.onPrimaryContainer)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(r.title, style = Type.bodyMedium, color = colors.onPrimaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(statusText(d).let { if (d.status == DayStatus.PARTIAL) "$it steps" else it }, style = Type.small, color = colors.onPrimaryContainer.copy(alpha = 0.8f))
            }
            if (d.streak > 0) Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.LocalFireDepartment, null, tint = colors.onPrimaryContainer, modifier = Modifier.size(16.dp))
                Text("${d.streak}", style = Type.smallBold, color = colors.onPrimaryContainer)
            }
        }
        ProgressBar(d.fraction, Modifier.fillMaxWidth().padding(top = 12.dp))
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(d.nextStep?.let { "Next: ${it.title}" } ?: "", style = Type.small, color = colors.onPrimaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Button(onClick = { a.runRoutine(r.id) }, modifier = Modifier.height(40.dp)) {
                Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (d.doneSteps == 0) "Start" else "Continue", style = Type.label)
            }
        }
    }
}

@Composable
private fun RoutineRingCard(d: RoutineDay, a: Actions) {
    val r = d.routine
    Column(
        Modifier.width(150.dp)
            .background(colors.surfaceContainer, RoundedCornerShape(24.dp))
            .clickable { a.openRoutine(r.id) }
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(contentAlignment = Alignment.Center) {
                ProgressRing(d.fraction, size = 40, stroke = 4, textSize = 0)
                if (d.status == DayStatus.DONE) Icon(Icons.Rounded.Check, "Done", tint = colors.primary, modifier = Modifier.size(20.dp))
                else Icon(routineIcon(r.icon), null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(8.dp))
            if (d.streak > 0) Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.LocalFireDepartment, null, tint = colors.tertiary, modifier = Modifier.size(14.dp))
                Text("${d.streak}", style = Type.smallBold, color = colors.onSurfaceVariant)
            }
        }
        Text(r.title, style = Type.bodyMedium, color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
        Text(statusText(d), style = Type.small, color = colors.onSurfaceVariant, maxLines = 1)
    }
}

// ---- All routines ----

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RoutinesScreen(agenda: Agenda, version: Int, a: Actions, onBack: () -> Unit) {
    val list = load(version, emptyList<RoutineDay>()) { agenda.routines.all().map { agenda.routines.day(it) } }
    var editing by remember { mutableStateOf<Pair<Routine, List<RoutineStep>>?>(null) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 48.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = colors.onSurface) }
                Spacer(Modifier.weight(1f))
                FilledTonalButton(onClick = { editing = Routine(title = "") to emptyList() }) {
                    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("New routine", style = Type.label)
                }
            }
            Text("Routines", style = Type.display, color = colors.onSurface, modifier = Modifier.padding(start = 8.dp, top = 12.dp))
            Text("Steps you do at a time of day, with reminders and streaks.", style = Type.small, color = colors.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp, top = 2.dp, bottom = 12.dp))
        }
        items(list, key = { it.routine.id }) { d ->
            val r = d.routine
            Row(
                Modifier.padding(vertical = 4.dp).fillMaxWidth()
                    .background(colors.surfaceContainer, RoundedCornerShape(24.dp))
                    .clickable { a.openRoutine(r.id) }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(44.dp).background(colors.secondaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(routineIcon(r.icon), null, tint = colors.onSecondaryContainer)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(r.title, style = Type.bodyMedium, color = colors.onSurface)
                    Text(
                        if (r.pausedOn(LocalDate.now())) "Paused" + (r.pausedTo?.let { " until " + LocalDate.ofEpochDay(it).format(java.time.format.DateTimeFormatter.ofPattern("d MMM")) } ?: "")
                        else r.scheduleText() + " · ${d.steps.size} steps",
                        style = Type.small, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        WeekDots(d.week)
                        Spacer(Modifier.width(10.dp))
                        if (d.streak > 0) {
                            Icon(Icons.Rounded.LocalFireDepartment, null, tint = colors.tertiary, modifier = Modifier.size(16.dp))
                            Text("${d.streak} day${if (d.streak == 1) "" else "s"}", style = Type.smallBold, color = colors.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        item {
            Text(if (list.isEmpty()) "Start from one of these" else "More ideas", style = Type.section, color = colors.onSurface, modifier = Modifier.padding(start = 8.dp, top = 20.dp, bottom = 8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Routines.Templates.all.forEach { t ->
                    Row(
                        Modifier.background(colors.surfaceContainer, RoundedCornerShape(16.dp))
                            .clickable { editing = Routine(title = t.title, icon = t.icon, startMin = t.start, endMin = t.end, days = t.days) to t.steps }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(routineIcon(t.icon), null, tint = colors.primary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(t.title, style = Type.label, color = colors.onSurface)
                    }
                }
            }
        }
    }
    editing?.let { (r, s) -> RoutineSheet(agenda, r, s) { editing = null } }
}

// ---- One routine ----

@Composable
fun RoutineScreen(agenda: Agenda, version: Int, id: Long, a: Actions, onBack: () -> Unit) {
    data class Data(
        val day: RoutineDay?, val history: List<Pair<LocalDate, DayStatus>>, val skipped: Pair<RoutineStep, Int>?,
        val finishes: List<LocalTime>,
    )
    val data = load(version, Data(null, emptyList(), null, emptyList())) {
        val r = agenda.routines.get(id)
        if (r == null) Data(null, emptyList(), null, emptyList()) else {
            val d = agenda.routines.day(r)
            Data(d, agenda.routines.history(r), agenda.routines.mostSkipped(r), agenda.routines.finishTimes(r.id, d.steps))
        }
    }
    val d = data.day ?: return
    val r = d.routine
    var menu by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf(false) }
    var pause by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val today = LocalDate.now()

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = colors.onSurface) }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { edit = true }) { Icon(Icons.Rounded.Edit, "Edit routine", tint = colors.onSurfaceVariant) }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "More", tint = colors.onSurfaceVariant) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (d.status == DayStatus.SKIPPED) DropdownMenuItem(text = { Text("Don't skip today") }, onClick = { menu = false; agenda.routines.skip(r.id, today, false) })
                        else if (r.runsOn(today)) DropdownMenuItem(text = { Text("Skip today") }, onClick = { menu = false; agenda.routines.skip(r.id, today) })
                        if (r.pausedOn(today) || (r.pausedFrom ?: Long.MAX_VALUE) > today.toEpochDay() && r.pausedFrom != null) {
                            DropdownMenuItem(text = { Text("Resume") }, onClick = { menu = false; agenda.routines.update(r.copy(pausedFrom = null, pausedTo = null)) })
                        } else {
                            DropdownMenuItem(text = { Text("Pause…") }, onClick = { menu = false; pause = true })
                        }
                        DropdownMenuItem(text = { Text("Delete", color = colors.error) }, onClick = { menu = false; confirmDelete = true })
                    }
                }
            }
        }
        // Header.
        item {
            Column(Modifier.padding(horizontal = 20.dp)) {
                Box(Modifier.size(56.dp).background(colors.secondaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(routineIcon(r.icon), null, tint = colors.onSecondaryContainer, modifier = Modifier.size(28.dp))
                }
                Text(r.title, style = Type.display, color = colors.onSurface, modifier = Modifier.padding(top = 12.dp))
                Text(r.scheduleText(), style = Type.small, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
                Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.LocalFireDepartment, null, tint = if (d.streak > 0) colors.tertiary else colors.outline, modifier = Modifier.size(28.dp))
                    Text("${d.streak}", style = Type.headline, color = colors.onSurface, modifier = Modifier.padding(start = 4.dp))
                    Text(" day streak", style = Type.body, color = colors.onSurfaceVariant)
                    Spacer(Modifier.weight(1f))
                    when (d.status) {
                        DayStatus.DONE -> Text("Done today ✓", style = Type.label, color = colors.primary)
                        DayStatus.SKIPPED, DayStatus.PAUSED, DayStatus.OFF -> Text(statusText(d), style = Type.label, color = colors.onSurfaceVariant)
                        else -> Button(onClick = { a.runRoutine(r.id) }, modifier = Modifier.height(48.dp)) {
                            Icon(Icons.Rounded.PlayArrow, null); Spacer(Modifier.width(6.dp))
                            Text(if (d.doneSteps == 0) "Start" else "Continue", style = Type.label)
                        }
                    }
                }
            }
        }
        // Suggestion: it keeps finishing after the window closes.
        val late = r.endMin?.let { end -> data.finishes.take(5).filter { it.hour * 60 + it.minute > end } } ?: emptyList()
        if (!r.noSuggest && r.endMin != null && late.size >= 3) item {
            val avg = late.map { it.hour * 60 + it.minute }.average().toInt()
            val newEnd = ((avg + 14) / 15 * 15 + 15).coerceAtMost(23 * 60 + 45)
            Column(
                Modifier.padding(horizontal = 12.dp, vertical = 12.dp).fillMaxWidth()
                    .background(colors.tertiaryContainer, RoundedCornerShape(20.dp)).padding(16.dp)
            ) {
                Text(
                    "You usually finish around ${Routine.hm(avg)}, after the window closes at ${Routine.hm(r.endMin)}. Move the end to ${Routine.hm(newEnd)}?",
                    style = Type.body, color = colors.onTertiaryContainer,
                )
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { agenda.routines.update(r.copy(endMin = newEnd)) }) { Text("Move it", style = Type.label) }
                    TextButton(onClick = { agenda.routines.update(r.copy(noSuggest = true)) }) { Text("Don't ask again", style = Type.label, color = colors.onTertiaryContainer) }
                }
            }
        }
        // Today's steps.
        item {
            SectionCard("Today", Icons.Rounded.TaskAlt, null, modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp),
                action = { Text("${d.doneSteps} of ${d.steps.size}", style = Type.small, color = colors.onSurfaceVariant) }) {
                if (d.steps.isEmpty()) Text("No steps yet. Tap edit to add some.", style = Type.small, color = colors.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp))
                d.steps.forEach { s -> key(s.id) { StepRow(agenda, r, s, d.counts[s.id] ?: 0) } }
            }
        }
        // History.
        item {
            SectionCard("Last 12 weeks", Icons.Rounded.Schedule, null, modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp)) {
                Heatmap(data.history)
                val sched = data.history.takeLast(30).filter { it.second != DayStatus.OFF && it.second != DayStatus.PAUSED && it.first.isBefore(today) }
                val done = sched.count { it.second == DayStatus.DONE }
                Text(
                    if (sched.isEmpty()) "Your history fills in as the days go by."
                    else "Done on $done of ${sched.size} days in the last 30 (${done * 100 / sched.size}%).",
                    style = Type.small, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp),
                )
                data.skipped?.let { (s, n) ->
                    Text("Most skipped: ${s.title} ($n time${if (n == 1) "" else "s"})", style = Type.small, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp))
                }
            }
        }
    }
    if (edit) RoutineSheet(agenda, r, d.steps) { edit = false }
    if (pause) AlertDialog(
        onDismissRequest = { pause = false },
        title = { Text("Pause ${r.title}") },
        text = {
            Column {
                Text("Paused days don't count against your streak.", style = Type.small, color = colors.onSurfaceVariant)
                listOf("3 days" to 3L, "1 week" to 7L, "2 weeks" to 14L, "Until I resume" to null).forEach { (l, n) ->
                    Text(l, style = Type.body, color = colors.onSurface, modifier = Modifier.fillMaxWidth().clickable {
                        pause = false
                        agenda.routines.update(r.copy(pausedFrom = today.toEpochDay(), pausedTo = n?.let { today.plusDays(it - 1).toEpochDay() }))
                    }.padding(vertical = 14.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = { pause = false }) { Text("Cancel") } },
    )
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Delete ${r.title}?") },
        text = { Text("Its steps and history go too.") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; agenda.routines.delete(r.id); onBack() }) { Text("Delete", color = colors.error) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
    )
}

/** A step today: tick it, or count it up. */
@Composable
private fun StepRow(agenda: Agenda, r: Routine, s: RoutineStep, count: Int) {
    val done = count >= s.target
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundCheck(done, "Mark ${s.title} done") { agenda.routines.setCount(r.id, s.id, LocalDate.now(), if (done) 0 else s.target) }
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(
                s.title, style = Type.body, color = if (done) colors.onSurfaceVariant else colors.onSurface,
                textDecoration = if (done) TextDecoration.LineThrough else null,
            )
            val meta = listOfNotNull(
                s.minutes?.let { "$it min" }, s.atMin?.let { "at ${Routine.hm(it)}" },
                if (s.target > 1) "$count of ${s.target}" else null,
            )
            if (meta.isNotEmpty()) Text(meta.joinToString(" · "), style = Type.small, color = colors.onSurfaceVariant)
        }
        if (s.target > 1 && !done) {
            FilledTonalButton(onClick = { agenda.routines.setCount(r.id, s.id, LocalDate.now(), count + 1) }, modifier = Modifier.height(36.dp)) {
                Text("+1", style = Type.label)
            }
        }
    }
}

/** Twelve weeks of squares, a column per week, Monday on top. */
@Composable
private fun Heatmap(history: List<Pair<LocalDate, DayStatus>>) {
    if (history.isEmpty()) return
    val first = history.first().first
    val pad = first.dayOfWeek.value - 1
    val cells: List<Pair<LocalDate, DayStatus>?> = List(pad) { null } + history
    val weeks = cells.chunked(7)
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            DayOfWeek.entries.forEach { d ->
                Box(Modifier.height(14.dp), contentAlignment = Alignment.Center) {
                    Text(if (d.value % 2 == 1) d.getDisplayName(TextStyle.NARROW, Locale.getDefault()) else "", style = Type.tiny.copy(fontSize = 9.sp), color = colors.onSurfaceVariant)
                }
            }
        }
        weeks.forEach { w ->
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                w.forEach { c ->
                    Box(
                        Modifier.fillMaxWidth().height(14.dp)
                            .background(c?.let { statusColor(it.second) } ?: Color.Transparent, RoundedCornerShape(3.dp))
                            .then(if (c != null && c.second == DayStatus.OFF) Modifier.border(1.dp, colors.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(3.dp)) else Modifier)
                    )
                }
            }
        }
    }
    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        listOf(DayStatus.DONE to "Done", DayStatus.PARTIAL to "Partly", DayStatus.MISSED to "Missed", DayStatus.SKIPPED to "Skipped").forEach { (s, l) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).background(statusColor(s), RoundedCornerShape(3.dp)))
                Text(" $l", style = Type.tiny, color = colors.onSurfaceVariant)
            }
        }
    }
}

// ---- Editor ----

private data class StepDraft(val id: Long, val title: String, val minutes: String, val atMin: Int?, val target: String)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RoutineSheet(agenda: Agenda, r: Routine, steps: List<RoutineStep>, onDone: () -> Unit) {
    val isNew = r.id == 0L
    var title by remember { mutableStateOf(r.title) }
    var icon by remember { mutableStateOf(r.icon) }
    var days by remember { mutableIntStateOf(r.days) }
    var every by remember { mutableIntStateOf(r.every) }
    var anytime by remember { mutableStateOf(r.startMin == null) }
    var start by remember { mutableIntStateOf(r.startMin ?: (7 * 60)) }
    var end by remember { mutableIntStateOf(r.endMin ?: (8 * 60)) }
    var remind by remember { mutableStateOf(r.remind) }
    val drafts = remember {
        mutableStateListOf<StepDraft>().apply {
            addAll(steps.map { StepDraft(it.id, it.title, it.minutes?.toString() ?: "", it.atMin, if (it.target > 1) it.target.toString() else "") })
            if (isEmpty()) add(StepDraft(0, "", "", null, ""))
        }
    }
    var pickFor by remember { mutableStateOf<String?>(null) }
    val ok = title.isNotBlank() && drafts.any { it.title.isNotBlank() } && (every > 1 || days != 0)

    fun save() {
        if (!ok) return
        agenda.routines.save(
            r.copy(
                title = title.trim(), icon = icon, days = days, every = every,
                anchorDay = if (every > 1 && r.every <= 1) LocalDate.now().toEpochDay() else r.anchorDay,
                startMin = if (anytime) null else start, endMin = if (anytime) null else maxOf(end, start + 5), remind = remind,
            ),
            drafts.filter { it.title.isNotBlank() }.map {
                RoutineStep(id = it.id, title = it.title.trim(), minutes = it.minutes.toIntOrNull()?.takeIf { m -> m > 0 }, atMin = it.atMin, target = it.target.toIntOrNull()?.coerceIn(1, 99) ?: 1)
            },
        )
        onDone()
    }

    SheetFrame(onDone) {
        Column(Modifier.imePadding()) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
                Text(if (isNew) "New routine" else "Edit routine", style = Type.title, color = colors.onSurface)
                OutlinedTextField(
                    value = title, onValueChange = { title = it }, label = { Text("Name") }, placeholder = { Text("Morning") },
                    textStyle = Type.body, singleLine = true, shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                )
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Routine.ICONS.forEach { n ->
                        val on = n == icon
                        Box(
                            Modifier.size(38.dp).background(if (on) colors.primaryContainer else colors.surfaceContainer, CircleShape).clickable { icon = n },
                            contentAlignment = Alignment.Center,
                        ) { Icon(routineIcon(n), n, tint = if (on) colors.onPrimaryContainer else colors.onSurfaceVariant, modifier = Modifier.size(20.dp)) }
                    }
                }
                // Days.
                Text("Days", style = Type.label, color = colors.onSurface, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("Every day", every == 1 && days == Routine.ALL_DAYS) { every = 1; days = Routine.ALL_DAYS }
                    Chip("Weekdays", every == 1 && days == Routine.WEEKDAYS) { every = 1; days = Routine.WEEKDAYS }
                    Chip("Weekends", every == 1 && days == Routine.WEEKENDS) { every = 1; days = Routine.WEEKENDS }
                    Chip(if (every > 1) "Every $every days" else "Every N days", every > 1) { every = if (every > 1) 1 else 2 }
                }
                if (every > 1) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Every", style = Type.body, color = colors.onSurface)
                        IconButton(onClick = { if (every > 2) every-- }) { Text("−", style = Type.title) }
                        Text("$every", style = Type.bodyMedium, color = colors.onSurface)
                        IconButton(onClick = { if (every < 30) every++ }) { Icon(Icons.Rounded.Add, "More") }
                        Text("days, starting today", style = Type.body, color = colors.onSurface)
                    }
                } else {
                    FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DayOfWeek.entries.forEach { dw ->
                            Chip(dw.getDisplayName(TextStyle.SHORT, Locale.getDefault()), Repeat.hasDay(days, dw)) { days = days xor Repeat.bit(dw) }
                        }
                    }
                }
                // Window.
                Text("When", style = Type.label, color = colors.onSurface, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("Any time", anytime) { anytime = true }
                    Chip("Between…", !anytime) { anytime = false }
                }
                if (!anytime) Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { pickFor = "start" }) { Text(Routine.hm(start), style = Type.label) }
                    Text("to", style = Type.body, color = colors.onSurfaceVariant)
                    OutlinedButton(onClick = { pickFor = "end" }) { Text(Routine.hm(end), style = Type.label) }
                }
                ListRow(
                    "Reminders", if (anytime) "An evening reminder if it's not done" else "When it starts, a nudge halfway, and a last call",
                    Icons.Rounded.Notifications, { remind = !remind },
                ) { Switch(checked = remind, onCheckedChange = { remind = it }) }
                // Steps.
                Text("Steps", style = Type.label, color = colors.onSurface, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                drafts.forEachIndexed { i, s ->
                    key(i, s.id) {
                        Column(Modifier.padding(vertical = 4.dp).fillMaxWidth().background(colors.surfaceContainer, RoundedCornerShape(16.dp)).padding(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = s.title, onValueChange = { drafts[i] = s.copy(title = it) },
                                    placeholder = { Text("Step ${i + 1}") }, textStyle = Type.body, singleLine = true,
                                    shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f),
                                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                                )
                                IconButton(onClick = { if (i > 0) { val t = drafts[i - 1]; drafts[i - 1] = s; drafts[i] = t } }, enabled = i > 0) { Icon(Icons.Rounded.KeyboardArrowUp, "Move up") }
                                IconButton(onClick = { if (i < drafts.size - 1) { val t = drafts[i + 1]; drafts[i + 1] = s; drafts[i] = t } }, enabled = i < drafts.size - 1) { Icon(Icons.Rounded.KeyboardArrowDown, "Move down") }
                                IconButton(onClick = { drafts.removeAt(i) }) { Icon(Icons.Rounded.Delete, "Remove step", tint = colors.onSurfaceVariant) }
                            }
                            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = s.minutes, onValueChange = { v -> drafts[i] = s.copy(minutes = v.filter { it.isDigit() }.take(3)) },
                                    label = { Text("Timer min") }, textStyle = Type.body, singleLine = true, shape = RoundedCornerShape(12.dp),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.width(110.dp),
                                )
                                OutlinedTextField(
                                    value = s.target, onValueChange = { v -> drafts[i] = s.copy(target = v.filter { it.isDigit() }.take(2)) },
                                    label = { Text("Times") }, textStyle = Type.body, singleLine = true, shape = RoundedCornerShape(12.dp),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.width(90.dp),
                                )
                                TextButton(onClick = { if (s.atMin != null) drafts[i] = s.copy(atMin = null) else pickFor = "step$i" }) {
                                    Text(s.atMin?.let { "At ${Routine.hm(it)} ✕" } ?: "At a time…", style = Type.label)
                                }
                            }
                        }
                    }
                }
                TextButton(onClick = { drafts.add(StepDraft(0, "", "", null, "")) }) {
                    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Add step", style = Type.label)
                }
                Spacer(Modifier.height(12.dp))
            }
            SheetActions(!isNew, ok, { agenda.routines.delete(r.id); onDone() }, { save() })
        }
    }
    pickFor?.let { which ->
        val init = when {
            which == "start" -> start
            which == "end" -> end
            else -> drafts.getOrNull(which.removePrefix("step").toInt())?.atMin ?: start
        }
        PickTime(LocalTime.of(init / 60, init % 60), { t ->
            val m = t.hour * 60 + t.minute
            when {
                which == "start" -> { start = m; if (end <= m) end = (m + 60).coerceAtMost(23 * 60 + 59) }
                which == "end" -> end = m
                else -> which.removePrefix("step").toInt().let { i -> drafts.getOrNull(i)?.let { drafts[i] = it.copy(atMin = m) } }
            }
        }, { pickFor = null })
    }
}

// ---- Run mode ----

/** Full screen, one step at a time: a timer for timed steps, +1 for counted ones, Done or Skip. */
@Composable
fun RunRoutine(agenda: Agenda, version: Int, id: Long, onClose: () -> Unit) {
    val day = load(version, null as RoutineDay?) { agenda.routines.get(id)?.let { agenda.routines.day(it) } }
    val skipped = remember { mutableStateListOf<Long>() }
    var list by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(colors.surface).systemBarsPadding()) {
            val d = day ?: return@Box
            val r = d.routine
            val step = d.steps.firstOrNull { !d.done(it) && it.id !in skipped }
            Column(Modifier.fillMaxSize().padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(routineIcon(r.icon), null, tint = colors.primary)
                    Spacer(Modifier.width(10.dp))
                    Text(r.title, style = Type.title, color = colors.onSurface, modifier = Modifier.weight(1f))
                    TextButton(onClick = { list = !list }) { Text(if (list) "One at a time" else "Checklist", style = Type.label) }
                    IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Close", tint = colors.onSurface) }
                }
                // Progress: a segment per step.
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    d.steps.forEach { s ->
                        Box(
                            Modifier.weight(1f).height(6.dp).background(
                                when { d.done(s) -> colors.primary; s.id in skipped -> colors.outline; s == step -> colors.primary.copy(alpha = 0.4f); else -> colors.surfaceContainerHighest },
                                RoundedCornerShape(3.dp),
                            )
                        )
                    }
                }
                if (list) {
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 16.dp)) {
                        d.steps.forEach { s -> key(s.id) { StepRow(agenda, r, s, d.counts[s.id] ?: 0) } }
                    }
                } else if (step == null) {
                    // Finished (or only skipped ones left).
                    Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        val all = d.doneSteps == d.steps.size
                        LaunchedEffect(all) { if (all) haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
                        Box(Modifier.size(120.dp).background(colors.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                            Icon(if (all) Icons.Rounded.Check else Icons.Rounded.SkipNext, null, tint = colors.onPrimaryContainer, modifier = Modifier.size(64.dp))
                        }
                        Text(if (all) "${r.title} done" else "${d.doneSteps} of ${d.steps.size} done", style = Type.headline, color = colors.onSurface, modifier = Modifier.padding(top = 24.dp))
                        if (all && d.streak > 0) Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.LocalFireDepartment, null, tint = colors.tertiary)
                            Text(" ${d.streak} day streak", style = Type.body, color = colors.onSurfaceVariant)
                        }
                        if (!all) Text("You skipped ${skipped.size}. Go back to them, or finish later.", style = Type.body, color = colors.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
                        Row(Modifier.padding(top = 32.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (!all) OutlinedButton(onClick = { skipped.clear() }) { Text("Back to skipped", style = Type.label) }
                            Button(onClick = onClose, modifier = Modifier.height(48.dp)) { Text("Close", style = Type.label) }
                        }
                    }
                } else {
                    key(step.id) { RunStep(agenda, r, d, step, { skipped.add(step.id) }) }
                }
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.RunStep(agenda: Agenda, r: Routine, d: RoutineDay, step: RoutineStep, onSkip: () -> Unit) {
    val count = d.counts[step.id] ?: 0
    val haptics = LocalHapticFeedback.current
    var left by remember { mutableIntStateOf((step.minutes ?: 0) * 60) }
    var running by remember { mutableStateOf(false) }
    LaunchedEffect(running) {
        while (running && left > 0) { delay(1000); left-- }
        if (running && left == 0) { running = false; haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
    }
    Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Step ${d.steps.indexOf(step) + 1} of ${d.steps.size}", style = Type.label, color = colors.onSurfaceVariant)
        Text(step.title, style = Type.display.copy(fontSize = 40.sp, lineHeight = 46.sp), color = colors.onSurface, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 12.dp))
        if (step.minutes != null) {
            val total = step.minutes * 60
            Box(Modifier.padding(top = 32.dp).size(200.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    progress = { if (total == 0) 0f else 1f - left.toFloat() / total }, modifier = Modifier.size(200.dp),
                    strokeWidth = 10.dp, trackColor = colors.surfaceContainerHighest,
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("%d:%02d".format(left / 60, left % 60), style = Type.display, color = colors.onSurface)
                    IconButton(onClick = { if (left == 0) left = total; running = !running }) {
                        Icon(if (running) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (running) "Pause" else "Start timer", tint = colors.primary, modifier = Modifier.size(36.dp))
                    }
                }
            }
        }
        if (step.target > 1) {
            Text("$count of ${step.target}", style = Type.headline, color = colors.onSurface, modifier = Modifier.padding(top = 32.dp))
            FilledTonalButton(onClick = { agenda.routines.setCount(r.id, step.id, LocalDate.now(), count + 1) }, modifier = Modifier.padding(top = 12.dp).height(56.dp)) {
                Text("+1", style = Type.title)
            }
        }
        val next = d.steps.dropWhile { it != step }.drop(1).firstOrNull { !d.done(it) }
        if (next != null) Text("Next: ${next.title}", style = Type.body, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 32.dp))
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(onClick = onSkip, modifier = Modifier.weight(1f).height(56.dp)) {
            Icon(Icons.Rounded.SkipNext, null); Spacer(Modifier.width(6.dp)); Text("Skip", style = Type.label)
        }
        Button(onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            agenda.routines.setCount(r.id, step.id, LocalDate.now(), step.target)
        }, modifier = Modifier.weight(2f).height(56.dp)) {
            Icon(Icons.Rounded.Check, null); Spacer(Modifier.width(6.dp)); Text("Done", style = Type.label)
        }
    }
}
