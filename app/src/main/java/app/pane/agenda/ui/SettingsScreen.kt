@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.pane.agenda.ui

import android.Manifest
import android.app.AlarmManager
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.pane.agenda.data.Agenda
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val TIME = DateTimeFormatter.ofPattern("HH:mm")
private fun hm(m: Int) = LocalTime.of(m / 60, m % 60).format(TIME)

@Composable
private fun ToggleRow(title: String, subtitle: String?, checked: Boolean, onSubtitle: (() -> Unit)? = null, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier
                .weight(1f)
                .then(if (onSubtitle != null) Modifier.clickable(onClick = onSubtitle) else Modifier.clickable { onChange(!checked) })
        ) {
            Text(title, style = Type.body, color = colors.onSurface)
            if (subtitle != null) Text(subtitle, style = Type.small, color = colors.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun TimePill(minute: Int, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(
        Modifier
            .background(colors.surfaceContainerHighest, CircleShape)
            .clickable { open = true }
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) { Text(hm(minute), style = Type.title, color = colors.onSurface) }
    if (open) PickTime(LocalTime.of(minute / 60, minute % 60), { onPick(it.hour * 60 + it.minute) }, { open = false })
}

@Composable
private fun SettingChip(label: String, on: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = on, onClick = onClick, label = { Text(label, style = Type.label) }, shape = CircleShape,
        leadingIcon = if (on) {
            { Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)) }
        } else {
            null
        },
    )
}

@Composable
private fun StepChip(text: String, strong: Boolean = false) {
    Box(
        Modifier
            .background(if (strong) colors.errorContainer else colors.surfaceContainerHighest, CircleShape)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) { Text(text, style = Type.smallBold, color = if (strong) colors.onErrorContainer else colors.onSurfaceVariant) }
}

@Composable
private fun Card(title: String, icon: ImageVector, content: @Composable () -> Unit) {
    SectionCard(title, icon, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
        Spacer(Modifier.height(4.dp))
        content()
    }
}

@Composable
fun SettingsScreen(agenda: Agenda, onRoutines: () -> Unit = {}, onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = agenda.prefs
    var tick by remember { mutableIntStateOf(0) }
    fun bump() { tick++; agenda.changed() }

    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { bump() }
    val askCalls = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        app.pane.agenda.remind.CalendarWatch.watchCalls(context)
        bump()
    }
    val calendarOk = remember(tick) { hasPermission(context, Manifest.permission.READ_CALENDAR) }
    val notifyOk = remember(tick) { hasPermission(context, Manifest.permission.POST_NOTIFICATIONS) }
    val exactOk = remember(tick) { context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms() }
    val calendars = remember(tick) { agenda.calendars.calendars() }
    var pickMorning by remember { mutableStateOf(false) }
    var pickEvening by remember { mutableStateOf(false) }
    var words by remember { mutableStateOf(prefs.mutedWords.joinToString(", ")) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 40.dp)) {
        IconButton(onClick = onBack, modifier = Modifier.padding(start = 8.dp, top = 8.dp)) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = colors.onSurface)
        }
        Text("Settings", style = Type.display, color = colors.onSurface, modifier = Modifier.padding(start = 20.dp, top = 24.dp, bottom = 16.dp))

        if (!calendarOk || !notifyOk || !exactOk) {
            SectionCard("Needs your OK", Icons.Rounded.Warning, error = true, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                if (!calendarOk) Text("Calendar access, to show your phone's events.", style = Type.small, color = colors.onErrorContainer)
                if (!notifyOk) Text("Notifications, for reminders and check-ins.", style = Type.small, color = colors.onErrorContainer)
                if (!exactOk) Text("Alarms, so reminders arrive on time.", style = Type.small, color = colors.onErrorContainer)
                Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!calendarOk || !notifyOk) FilledTonalButton(onClick = {
                        ask.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.POST_NOTIFICATIONS))
                    }) { Text("Allow", style = Type.label) }
                    if (!exactOk) FilledTonalButton(onClick = {
                        context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")))
                    }) { Text("Allow alarms", style = Type.label) }
                }
            }
        }

        Card("Check-ins", Icons.Rounded.NotificationsActive) {
            ToggleRow("Morning brief", "Every day at ${hm(prefs.morningMinute)}", prefs.morningBrief, { pickMorning = true }) {
                prefs.morningBrief = it; bump()
            }
            ToggleRow("Evening review", "Every day at ${hm(prefs.eveningMinute)}", prefs.eveningReview, { pickEvening = true }) {
                prefs.eveningReview = it; bump()
            }
            ToggleRow(
                "Nudge me about unfinished tasks",
                "After it's due, again later, then on a schedule set by the reminder style below",
                prefs.nudges,
            ) { prefs.nudges = it; bump() }
            // How firm: one choice instead of tuning each step.
            Text("Reminder style", style = Type.label, color = colors.onSurface, modifier = Modifier.padding(top = 4.dp, bottom = 4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Gentle", "Normal", "Firm").forEachIndexed { i, l ->
                    SettingChip(l, prefs.reminderStyle == i) { prefs.reminderStyle = i; bump() }
                }
            }
            val steps = when (prefs.reminderStyle) { 0 -> listOf("+3h", "Next day", "Stop"); 2 -> listOf("+30m", "+2h", "Twice a day"); else -> listOf("+1h", "+3h", "Daily") }
            Row(Modifier.padding(top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StepChip(steps[0])
                Icon(Icons.Rounded.ArrowForward, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(16.dp))
                StepChip(steps[1])
                Icon(Icons.Rounded.ArrowForward, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(16.dp))
                StepChip(steps[2], strong = true)
            }
            HorizontalDivider(color = colors.outlineVariant)
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Quiet hours", style = Type.body, color = colors.onSurface)
                    Text("No check-ins while you sleep", style = Type.small, color = colors.onSurfaceVariant)
                }
                TimePill(prefs.quietStart) { prefs.quietStart = it; bump() }
                Text("–", style = Type.body, color = colors.onSurfaceVariant, modifier = Modifier.padding(horizontal = 8.dp))
                TimePill(prefs.quietEnd) { prefs.quietEnd = it; bump() }
            }
        }

        Card("Event reminders", Icons.Rounded.Event) {
            ToggleRow(
                "Remind me of phone calendar events",
                "Google and Samsung events, before they start. Turn off if your calendar app already reminds you.",
                prefs.calendarReminders,
            ) { prefs.calendarReminders = it; bump() }
            if (prefs.calendarReminders) {
                FlowRow(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(5, 10, 15, 30, 60).forEach { m ->
                        val on = prefs.calendarLeadMinutes == m
                        FilterChip(
                            selected = on,
                            onClick = { prefs.calendarLeadMinutes = m; bump() },
                            label = { Text("$m min", style = Type.label) },
                            shape = CircleShape,
                            leadingIcon = if (on) {
                                { Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)) }
                            } else {
                                null
                            },
                        )
                    }
                }
            }
        }

        Card("Routines", Icons.Rounded.Repeat) {
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onRoutines).padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Manage routines", style = Type.body, color = colors.onSurface)
                    Text("Create, edit, pause or delete them", style = Type.small, color = colors.onSurfaceVariant)
                }
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = colors.onSurfaceVariant)
            }
        }

        Card("Money", Icons.Rounded.Payments) {
            Text("After you tick a task off, ask what you spent on it", style = Type.body, color = colors.onSurface)
            Row(Modifier.padding(top = 8.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Every task", "Budgeted only", "Never").forEachIndexed { i, l ->
                    val v = 2 - i
                    SettingChip(l, prefs.askSpend == v) { prefs.askSpend = v; bump() }
                }
            }
        }

        Card("Expectations", Icons.Rounded.HourglassTop) {
            val callsOk = remember(tick) {
                hasPermission(context, Manifest.permission.READ_CALL_LOG) && hasPermission(context, Manifest.permission.READ_CONTACTS)
            }
            ToggleRow(
                "Notice calls from people you're expecting",
                if (callsOk) "Agenda checks your call log for them, and asks before marking anything done"
                else "Needs access to your call log and contacts",
                prefs.watchCalls && callsOk,
            ) { on ->
                prefs.watchCalls = on
                if (on && !callsOk) askCalls.launch(arrayOf(Manifest.permission.READ_CALL_LOG, Manifest.permission.READ_CONTACTS))
                bump()
            }
            Text("When they call", style = Type.small, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            FlowRow(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingChip("Ask me", !prefs.autoCloseOnCall) { prefs.autoCloseOnCall = false; bump() }
                SettingChip("Mark it done (with Undo)", prefs.autoCloseOnCall) { prefs.autoCloseOnCall = true; bump() }
            }
            Text("When it didn't happen", style = Type.small, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
            FlowRow(Modifier.padding(top = 4.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingChip("Ask before adding a follow-up", !prefs.autoFollowUp) { prefs.autoFollowUp = false; bump() }
                SettingChip("Add the follow-up (with Undo)", prefs.autoFollowUp) { prefs.autoFollowUp = true; bump() }
            }
        }

        Card("Calendars", Icons.Rounded.CalendarMonth) {
            if (!calendarOk) {
                Text("Allow calendar access to choose calendars.", style = Type.small, color = colors.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp))
            }
            calendars.forEach { cal ->
                val on = agenda.calendars.isOn(cal)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { prefs.setCalendarChoice(cal.id, !on); bump() }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Dot(Color(cal.color), 10)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(cal.name, style = Type.body, color = colors.onSurface)
                        Text(
                            if (cal.holidays && !on) "Holiday calendars start switched off" else cal.account,
                            style = Type.small, color = colors.onSurfaceVariant,
                        )
                    }
                    Icon(
                        if (on) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                        if (on) "Shown" else "Hidden",
                        tint = if (on) colors.primary else colors.onSurfaceVariant,
                    )
                }
            }
        }

        Card("Muted words", Icons.Rounded.VisibilityOff) {
            OutlinedTextField(
                value = words,
                onValueChange = {
                    words = it
                    prefs.mutedWords = it.split(',').map { w -> w.trim() }.filter { w -> w.isNotEmpty() }
                },
                label = { Text("Hide events containing") },
                placeholder = { Text("chathurthi, ekadashi") },
                supportingText = { Text("Calendar events with these words are hidden. Separate with commas.") },
                textStyle = Type.body,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            )
        }

        Text(
            "Agenda · Colours follow your wallpaper",
            style = Type.small, color = colors.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
    if (pickMorning) PickTime(LocalTime.of(prefs.morningMinute / 60, prefs.morningMinute % 60), { prefs.morningMinute = it.hour * 60 + it.minute; bump() }, { pickMorning = false })
    if (pickEvening) PickTime(LocalTime.of(prefs.eveningMinute / 60, prefs.eveningMinute % 60), { prefs.eveningMinute = it.hour * 60 + it.minute; bump() }, { pickEvening = false })
}

fun hasPermission(context: android.content.Context, p: String) =
    context.checkSelfPermission(p) == android.content.pm.PackageManager.PERMISSION_GRANTED
