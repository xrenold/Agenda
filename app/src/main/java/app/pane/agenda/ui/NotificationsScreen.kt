package app.pane.agenda.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.pane.agenda.data.Agenda
import app.pane.agenda.remind.Notifier
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What Agenda has told you lately, newest first, with the same buttons. */
@Composable
fun NotificationsScreen(agenda: Agenda, version: Int, onBack: () -> Unit) {
    val context = LocalContext.current
    var cleared by remember { mutableStateOf(0) }
    val list = remember(version, cleared) { Notifier.history(context) }
    val zone = ZoneId.systemDefault()
    val open = remember(version) { agenda.db.openTasks().map { it.id }.toSet() }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 40.dp)) {
        item {
            IconButton(onClick = onBack, modifier = Modifier.padding(top = 8.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = colors.onSurface)
            }
            Text(
                LocalDate.now().format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault())),
                style = Type.display, color = colors.onSurface, modifier = Modifier.padding(start = 8.dp, top = 16.dp),
            )
            Text(
                "Agenda notifications, newest first",
                style = Type.small, color = colors.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp, top = 4.dp, bottom = 16.dp),
            )
        }
        if (list.isEmpty()) item {
            Text("Nothing yet. Reminders and check-ins will show here.", style = Type.body, color = colors.onSurfaceVariant, modifier = Modifier.padding(8.dp))
        }
        items(list, key = { "${it.at}${it.title}" }) { n ->
            val stillOpen = n.taskId != 0L && n.taskId in open
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp)
                    .background(colors.surfaceContainerHigh, RoundedCornerShape(if (list.size == 1) 24.dp else 16.dp))
                    .padding(14.dp),
            ) {
                Box(
                    Modifier.size(36.dp).background(if (n.firm) colors.errorContainer else colors.primaryContainer, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (n.firm) Icons.Rounded.PriorityHigh else Icons.Rounded.EventAvailable, null,
                        tint = if (n.firm) colors.onErrorContainer else colors.onPrimaryContainer, modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "Agenda · ${n.kind} · ${Instant.ofEpochMilli(n.at).atZone(zone).format(DateTimeFormatter.ofPattern("HH:mm"))}",
                        style = Type.small, color = colors.onSurfaceVariant,
                    )
                    Text(n.title, style = Type.bodyMedium, color = if (n.firm) colors.error else colors.onSurface, modifier = Modifier.padding(top = 2.dp))
                    if (n.text.isNotBlank()) Text(n.text, style = Type.small, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
                    if (stillOpen || n.canMoveAll) {
                        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (stillOpen) {
                                Button(
                                    onClick = { agenda.complete(n.taskId) },
                                    colors = if (n.firm) ButtonDefaults.buttonColors(containerColor = colors.errorContainer, contentColor = colors.onErrorContainer)
                                    else ButtonDefaults.buttonColors(containerColor = colors.primaryContainer, contentColor = colors.onPrimaryContainer),
                                ) { Text("Done", style = Type.label) }
                                FilledTonalButton(onClick = { agenda.moveToTomorrow(n.taskId) }) { Text("Tomorrow", style = Type.label) }
                            }
                            if (n.canMoveAll) {
                                Button(
                                    onClick = { agenda.moveAllToTomorrow() },
                                    colors = ButtonDefaults.buttonColors(containerColor = colors.primaryContainer, contentColor = colors.onPrimaryContainer),
                                ) { Text("Move all to tomorrow", style = Type.label) }
                            }
                        }
                    }
                }
            }
        }
        if (list.isNotEmpty()) item {
            Box(Modifier.fillMaxWidth().padding(top = 12.dp), contentAlignment = Alignment.CenterEnd) {
                FilledTonalButton(onClick = { Notifier.clearHistory(context); cleared++ }) { Text("Clear all", style = Type.label) }
            }
        }
    }
}
