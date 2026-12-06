@file:OptIn(ExperimentalLayoutApi::class)

package app.pane.agenda.ui

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.pane.agenda.data.Agenda
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val TIME = DateTimeFormatter.ofPattern("HH:mm")

private fun minuteText(m: Int) = LocalTime.of(m / 60, m % 60).format(TIME)

fun hasPermission(context: Context, p: String) = context.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

@Composable
private fun Toggle(title: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = Metro.body, color = Metro.Text)
            if (sub != null) Text(sub, style = Metro.small, color = Metro.Dim)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun TimeRow(title: String, minute: Int, enabled: Boolean = true, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled) { open = true }.padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        Text(title, style = Metro.body, color = if (enabled) Metro.Text else Metro.Dim, modifier = Modifier.weight(1f))
        Text(minuteText(minute), style = Metro.body, color = if (enabled) Metro.accentLight() else Metro.Dim)
    }
    if (open) PickTime(LocalTime.of(minute / 60, minute % 60), { onPick(it.hour * 60 + it.minute) }, { open = false })
}

@Composable
fun SettingsPage(agenda: Agenda, version: Int, onChanged: () -> Unit) {
    val context = LocalContext.current
    val prefs = agenda.prefs
    // Re-read settings whenever something changes.
    var tick by remember { mutableIntStateOf(0) }
    fun bump() { tick++; onChanged() }
    val key = version + tick

    val askPermissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { bump() }
    val calendarOk = remember(key) { hasPermission(context, Manifest.permission.READ_CALENDAR) }
    val notifyOk = remember(key) { hasPermission(context, Manifest.permission.POST_NOTIFICATIONS) }
    val exactOk = remember(key) { context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms() }
    val calendars = remember(key) { agenda.calendars.calendars() }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        if (!calendarOk || !notifyOk || !exactOk) {
            SectionHeader("permissions")
            if (!calendarOk || !notifyOk) {
                Text(
                    buildList {
                        if (!calendarOk) add("Calendar: to show your phone calendar events")
                        if (!notifyOk) add("Notifications: for reminders and check-ins")
                    }.joinToString("\n"),
                    style = Metro.small, color = Metro.Dim, modifier = Modifier.padding(horizontal = 20.dp),
                )
                TextButton(
                    onClick = {
                        askPermissions.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.POST_NOTIFICATIONS))
                    },
                    modifier = Modifier.padding(start = 8.dp),
                ) { Text("allow") }
            }
            if (!exactOk) {
                TextButton(
                    onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
                        )
                    },
                    modifier = Modifier.padding(start = 8.dp),
                ) { Text("allow reminders on time") }
            }
        }

        SectionHeader("check-ins")
        Toggle("Morning brief", "Your day at a glance", prefs.morningBrief) { prefs.morningBrief = it; bump() }
        TimeRow("at", prefs.morningMinute, prefs.morningBrief) { prefs.morningMinute = it; bump() }
        Toggle("Evening review", "What's left, with one tap to move it to tomorrow", prefs.eveningReview) { prefs.eveningReview = it; bump() }
        TimeRow("at", prefs.eveningMinute, prefs.eveningReview) { prefs.eveningMinute = it; bump() }
        Toggle(
            "Nudge me about unfinished tasks",
            "An hour after a task is due, again later, then daily, each time more direct. Plus the odd forgotten task with no date.",
            prefs.nudges,
        ) { prefs.nudges = it; bump() }
        TimeRow("quiet from", prefs.quietStart) { prefs.quietStart = it; bump() }
        TimeRow("quiet until", prefs.quietEnd) { prefs.quietEnd = it; bump() }

        SectionHeader("event reminders")
        Toggle(
            "Remind me of phone calendar events",
            "Turn off if your calendar app already reminds you",
            prefs.calendarReminders,
        ) { prefs.calendarReminders = it; bump() }
        if (prefs.calendarReminders) {
            FlowRow(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(5, 10, 15, 30, 60).forEach { m ->
                    FilterChip(
                        selected = prefs.calendarLeadMinutes == m,
                        onClick = { prefs.calendarLeadMinutes = m; bump() },
                        label = { Text(if (m < 60) "$m min before" else "1 h before") },
                    )
                }
            }
        }

        SectionHeader("calendars")
        if (!calendarOk) {
            Text("Allow calendar access to choose calendars.", style = Metro.small, color = Metro.Dim, modifier = Modifier.padding(horizontal = 20.dp))
        } else {
            Text(
                "Holiday calendars start switched off.",
                style = Metro.small, color = Metro.Dim, modifier = Modifier.padding(horizontal = 20.dp),
            )
            calendars.forEach { cal ->
                val on = agenda.calendars.isOn(cal)
                Row(
                    Modifier.fillMaxWidth().clickable { prefs.setCalendarChoice(cal.id, !on); bump() }.padding(start = 8.dp, end = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = on, onCheckedChange = { prefs.setCalendarChoice(cal.id, it); bump() })
                    Box(Modifier.size(12.dp).background(Color(cal.color)))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(cal.name, style = Metro.body, color = Metro.Text)
                        Text(cal.account, style = Metro.small, color = Metro.Dim)
                    }
                }
            }
        }

        SectionHeader("muted words")
        var words by remember { mutableStateOf(prefs.mutedWords.joinToString(", ")) }
        Text(
            "Calendar events with any of these words in the title are hidden. Separate with commas.",
            style = Metro.small, color = Metro.Dim, modifier = Modifier.padding(horizontal = 20.dp),
        )
        OutlinedTextField(
            value = words,
            onValueChange = { words = it },
            placeholder = { Text("chathurthi, ekadashi") },
            textStyle = Metro.body,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
        )
        TextButton(
            onClick = { prefs.mutedWords = words.split(',').map { it.trim() }.filter { it.isNotEmpty() }; bump() },
            modifier = Modifier.padding(start = 8.dp),
        ) { Text("save words") }

        SectionHeader("widgets")
        Text(
            "On Pane: add Agenda's widgets from a tile's menu. They take the tile's colour and size. " +
                "Medium tiles show what's next; wide and large tiles show the list, with tick boxes.",
            style = Metro.small, color = Metro.Dim, modifier = Modifier.padding(horizontal = 20.dp),
        )
        Spacer(Modifier.height(96.dp))
    }
}
