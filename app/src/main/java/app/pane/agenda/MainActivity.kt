package app.pane.agenda

import android.Manifest
import android.content.ContentUris
import android.content.Intent
import android.os.Bundle
import android.provider.CalendarContract
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.pane.agenda.data.Agenda
import app.pane.agenda.data.AgendaItem
import app.pane.agenda.data.OwnEvent
import app.pane.agenda.data.Task
import app.pane.agenda.remind.CalendarWatch
import app.pane.agenda.remind.Notifier
import app.pane.agenda.ui.Actions
import app.pane.agenda.ui.AgendaTheme
import app.pane.agenda.ui.CalendarPage
import app.pane.agenda.ui.EventSheet
import app.pane.agenda.ui.NotificationsScreen
import app.pane.agenda.ui.QuickAddSheet
import app.pane.agenda.ui.SettingsScreen
import app.pane.agenda.ui.TaskSheet
import app.pane.agenda.ui.TasksPage
import app.pane.agenda.ui.TodayPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.format.DateTimeFormatter
import java.util.Locale

class MainActivity : ComponentActivity() {

    /** Set from a notification or widget: open this page / task. */
    private val openPage = mutableStateOf<Int?>(null)
    private val openTask = mutableStateOf<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Notifier.createChannels(this)
        CalendarWatch.start(this)
        readIntent(intent)
        val agenda = Agenda.get(this)
        setContent { AgendaTheme { Main(agenda) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readIntent(intent)
    }

    override fun onResume() {
        super.onResume()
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

    private enum class Screen { MAIN, SETTINGS, NOTIFICATIONS }

    @Composable
    private fun Main(agenda: Agenda) {
        val version by agenda.version.collectAsState()
        val pager = rememberPagerState { 3 }
        val scope = rememberCoroutineScope()
        val snackbar = remember { SnackbarHostState() }
        var screen by rememberSaveable { mutableStateOf(Screen.MAIN) }
        var editingTask by remember { mutableStateOf<Task?>(null) }
        var editingEvent by remember { mutableStateOf<OwnEvent?>(null) }
        var adding by remember { mutableStateOf(false) }

        // First run: ask for calendar and notifications.
        val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            agenda.prefs.onboarded = true
            agenda.changed()
        }
        LaunchedEffect(Unit) {
            if (!agenda.prefs.onboarded) ask.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.POST_NOTIFICATIONS))
        }

        // Opened from a widget or a notification.
        val page by openPage
        val taskId by openTask
        LaunchedEffect(page) {
            page?.let {
                screen = Screen.MAIN
                pager.scrollToPage(it.coerceIn(0, 2))
                openPage.value = null
            }
        }
        LaunchedEffect(taskId) {
            taskId?.let { id ->
                editingTask = withContext(Dispatchers.IO) { agenda.db.task(id) }
                openTask.value = null
            }
        }

        BackHandler(enabled = screen != Screen.MAIN) { screen = Screen.MAIN }
        BackHandler(enabled = screen == Screen.MAIN && pager.currentPage != 0) {
            scope.launch { pager.animateScrollToPage(0) }
        }

        /** Ticks a task off (or back on), with Undo. */
        fun toggle(t: Task) {
            scope.launch {
                val before = withContext(Dispatchers.IO) { agenda.db.task(t.id) } ?: return@launch
                if (before.done) {
                    withContext(Dispatchers.IO) { agenda.reopen(t.id) }
                    return@launch
                }
                val next = withContext(Dispatchers.IO) { agenda.complete(t.id) }
                val msg = if (next != null) {
                    "Done. Next: " + next.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()))
                } else {
                    "Done: ${t.title}"
                }
                snackbar.currentSnackbarData?.dismiss()
                if (snackbar.showSnackbar(msg, actionLabel = "Undo", withDismissAction = false) == SnackbarResult.ActionPerformed) {
                    withContext(Dispatchers.IO) { agenda.restore(before) }
                }
            }
        }

        val actions = Actions(
            toggle = { toggle(it) },
            openTask = { editingTask = it },
            openEvent = { e: AgendaItem.EventItem ->
                val ownId = e.ownId
                val calId = e.calendarEventId
                if (ownId != null) {
                    scope.launch { editingEvent = withContext(Dispatchers.IO) { agenda.db.event(ownId) } }
                } else if (calId != null) {
                    runCatching {
                        startActivity(
                            Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, calId))
                                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.start)
                                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, e.end)
                        )
                    }
                }
            },
            moveToToday = { t -> scope.launch(Dispatchers.IO) { agenda.moveToToday(t.id) } },
            moveToTomorrow = { t ->
                scope.launch {
                    val before = withContext(Dispatchers.IO) { agenda.db.task(t.id) } ?: return@launch
                    withContext(Dispatchers.IO) { agenda.moveToTomorrow(t.id) }
                    snackbar.currentSnackbarData?.dismiss()
                    if (snackbar.showSnackbar("Moved to tomorrow", actionLabel = "Undo") == SnackbarResult.ActionPerformed) {
                        withContext(Dispatchers.IO) { agenda.restore(before) }
                    }
                }
            },
            page = { i -> scope.launch { pager.animateScrollToPage(i) } },
            notifications = { screen = Screen.NOTIFICATIONS },
            settings = { screen = Screen.SETTINGS },
        )

        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
            AnimatedContent(targetState = screen, label = "screen") { s ->
                Box(Modifier.fillMaxSize().systemBarsPadding()) {
                    when (s) {
                        Screen.MAIN -> HorizontalPager(state = pager, modifier = Modifier.fillMaxSize(), beyondViewportPageCount = 1) { p ->
                            when (p) {
                                0 -> TodayPage(agenda, version, actions)
                                1 -> TasksPage(agenda, version, actions)
                                else -> CalendarPage(agenda, version, actions)
                            }
                        }
                        Screen.SETTINGS -> SettingsScreen(agenda) { screen = Screen.MAIN }
                        Screen.NOTIFICATIONS -> NotificationsScreen(agenda, version) { screen = Screen.MAIN }
                    }
                }
            }

            if (screen == Screen.MAIN) {
                FloatingActionButton(
                    onClick = { adding = true },
                    shape = RoundedCornerShape(20.dp),
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .systemBarsPadding()
                        .padding(end = 16.dp, bottom = if (snackbar.currentSnackbarData != null) 88.dp else 24.dp)
                        .size(64.dp),
                ) { Icon(Icons.Rounded.Add, "Add task or event", modifier = Modifier.size(32.dp)) }
            }
            SnackbarHost(
                snackbar,
                Modifier.align(Alignment.BottomCenter).systemBarsPadding().padding(start = 12.dp, end = 12.dp, bottom = 16.dp),
            )
        }

        if (adding) QuickAddSheet(agenda, startAsEvent = pager.currentPage == 2) { adding = false }
        editingTask?.let { t -> TaskSheet(agenda, t) { editingTask = null } }
        editingEvent?.let { e -> EventSheet(agenda, e) { editingEvent = null } }
    }

    companion object {
        const val EXTRA_PAGE = "page"
        const val EXTRA_TASK = "task_id"
    }
}
