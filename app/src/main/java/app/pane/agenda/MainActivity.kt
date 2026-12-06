package app.pane.agenda

import android.Manifest
import android.content.ContentUris
import android.content.Intent
import android.os.Bundle
import android.provider.CalendarContract
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pane.agenda.data.Agenda
import app.pane.agenda.data.AgendaItem
import app.pane.agenda.data.OwnEvent
import app.pane.agenda.data.Task
import app.pane.agenda.remind.CalendarWatch
import app.pane.agenda.remind.Notifier
import app.pane.agenda.ui.CalendarPage
import app.pane.agenda.ui.EventEditor
import app.pane.agenda.ui.Metro
import app.pane.agenda.ui.MetroTheme
import app.pane.agenda.ui.QuickAddSheet
import app.pane.agenda.ui.RowActions
import app.pane.agenda.ui.SettingsPage
import app.pane.agenda.ui.TaskEditor
import app.pane.agenda.ui.TasksPage
import app.pane.agenda.ui.TodayPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    /** Set from a notification or widget: open this page / task. */
    private var openPage = mutableStateOf<Int?>(null)
    private var openTask = mutableStateOf<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Notifier.createChannels(this)
        CalendarWatch.start(this)
        readIntent(intent)
        val agenda = Agenda.get(this)
        setContent { MetroTheme { Main(agenda) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        // Calendars may have changed while away.
        Agenda.get(this).changed()
    }

    private fun readIntent(i: Intent?) {
        i ?: return
        if (i.hasExtra(EXTRA_PAGE)) openPage.value = i.getIntExtra(EXTRA_PAGE, 0)
        if (i.hasExtra(EXTRA_TASK)) {
            openTask.value = i.getLongExtra(EXTRA_TASK, 0L).takeIf { it != 0L }
            if (!i.hasExtra(EXTRA_PAGE)) openPage.value = 1
        }
    }

    @Composable
    private fun Main(agenda: Agenda) {
        val version by agenda.version.collectAsState()
        val pages = listOf("today", "tasks", "calendar", "settings")
        val pager = rememberPagerState { pages.size }
        val scope = rememberCoroutineScope()
        var editingTask by remember { mutableStateOf<Task?>(null) }
        var editingEvent by remember { mutableStateOf<OwnEvent?>(null) }
        var adding by remember { mutableStateOf(false) }

        // First run: ask for calendar and notifications.
        val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            agenda.prefs.onboarded = true
            agenda.changed()
        }
        LaunchedEffect(Unit) {
            if (!agenda.prefs.onboarded) {
                ask.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.POST_NOTIFICATIONS))
            }
        }

        // Opened from a widget or notification.
        val page by openPage
        val taskId by openTask
        LaunchedEffect(page) { page?.let { pager.scrollToPage(it.coerceIn(0, pages.size - 1)); openPage.value = null } }
        LaunchedEffect(taskId) {
            taskId?.let { id ->
                editingTask = withContext(Dispatchers.IO) { agenda.db.task(id) }
                openTask.value = null
            }
        }

        val actions = RowActions(
            toggle = { t -> scope.launch(Dispatchers.IO) { agenda.toggle(t.id) } },
            openTask = { t -> editingTask = t },
            openEvent = { e: AgendaItem.EventItem ->
                if (e.ownId != null) {
                    scope.launch { editingEvent = withContext(Dispatchers.IO) { agenda.db.event(e.ownId) } }
                } else if (e.calendarEventId != null) {
                    runCatching {
                        startActivity(
                            Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, e.calendarEventId))
                                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.start)
                                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, e.end)
                        )
                    }
                }
            },
        )

        Box(Modifier.fillMaxSize().background(Metro.Black)) {
            Column(Modifier.fillMaxSize().systemBarsPadding()) {
                Text(
                    "AGENDA",
                    style = Metro.caps,
                    color = Metro.Text,
                    modifier = Modifier.padding(start = 20.dp, top = 14.dp),
                )
                // Pivot headers: the current one bright, the rest dim, Windows Phone style.
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    pages.forEachIndexed { i, name ->
                        Text(
                            name,
                            style = Metro.pivot,
                            color = if (pager.currentPage == i) Metro.Text else Metro.Faint,
                            modifier = Modifier
                                .clickable { scope.launch { pager.animateScrollToPage(i) } }
                                .padding(horizontal = 8.dp),
                        )
                    }
                }
                HorizontalPager(state = pager, modifier = Modifier.fillMaxSize(), beyondViewportPageCount = 1) { p ->
                    when (p) {
                        0 -> TodayPage(agenda, version, actions)
                        1 -> TasksPage(agenda, version, actions)
                        2 -> CalendarPage(agenda, version, actions)
                        else -> SettingsPage(agenda, version) { agenda.changed() }
                    }
                }
            }

            // Metro app bar: a round "+" at the bottom.
            if (pager.currentPage != 3) {
                Row(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Metro.Black.copy(alpha = 0.85f))
                        .systemBarsPadding().padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    RoundButton("+") { adding = true }
                }
            }
        }

        if (adding) QuickAddSheet(agenda, startAsEvent = pager.currentPage == 2) { adding = false }
        editingTask?.let { t -> TaskEditor(agenda, t) { editingTask = null } }
        editingEvent?.let { e -> EditEventSheet(agenda, e) { editingEvent = null } }
    }

    @Composable
    private fun EditEventSheet(agenda: Agenda, e: OwnEvent, onDone: () -> Unit) = EventEditor(agenda, e, onDone)

    @Composable
    private fun RoundButton(label: String, onClick: () -> Unit) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.size(48.dp).border(2.dp, Metro.Text, CircleShape).clickable(onClick = onClick),
                contentAlignment = Alignment.Center,
            ) { Text(label, color = Metro.Text, fontSize = 26.sp) }
            Spacer(Modifier.height(2.dp))
            Text("add", style = Metro.small, color = Metro.Text)
        }
    }

    companion object {
        const val EXTRA_PAGE = "page"
        const val EXTRA_TASK = "task_id"
    }
}
