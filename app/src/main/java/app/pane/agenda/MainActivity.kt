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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.pane.agenda.data.Agenda
import app.pane.agenda.data.AgendaItem
import app.pane.agenda.data.OwnEvent
import app.pane.agenda.data.Task
import app.pane.agenda.remind.CalendarWatch
import app.pane.agenda.remind.CallWatch
import app.pane.agenda.remind.Notifier
import app.pane.agenda.ui.Actions
import app.pane.agenda.ui.AgendaTheme
import app.pane.agenda.ui.CalendarPage
import app.pane.agenda.ui.EpicScreen
import app.pane.agenda.ui.EpicSheet
import app.pane.agenda.ui.EpicsScreen
import app.pane.agenda.ui.EventSheet
import app.pane.agenda.ui.FixedHeader
import app.pane.agenda.ui.greeting
import app.pane.agenda.ui.load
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
    private val openEpicId = mutableStateOf<Long?>(null)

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
        val ctx = applicationContext
        Thread { runCatching { CallWatch.scan(ctx) } }.start()
    }

    private fun readIntent(i: Intent?) {
        i ?: return
        if (i.hasExtra(EXTRA_EPIC)) {
            openEpicId.value = i.getLongExtra(EXTRA_EPIC, 0L).takeIf { it != 0L }
            return
        }
        if (i.hasExtra(EXTRA_PAGE)) openPage.value = i.getIntExtra(EXTRA_PAGE, 0)
        if (i.hasExtra(EXTRA_TASK)) {
            openTask.value = i.getLongExtra(EXTRA_TASK, 0L).takeIf { it != 0L }
            if (!i.hasExtra(EXTRA_PAGE)) openPage.value = 1
        }
    }

    private enum class Screen { MAIN, SETTINGS, NOTIFICATIONS, EPICS, EPIC, ALL_TASKS }

    @Composable
    private fun Main(agenda: Agenda) {
        val version by agenda.version.collectAsState()
        val pager = rememberPagerState { 3 }
        val scope = rememberCoroutineScope()
        val snackbar = remember { SnackbarHostState() }
        var screen by rememberSaveable { mutableStateOf(Screen.MAIN) }
        var epicFrom by rememberSaveable { mutableStateOf(Screen.MAIN) }
        var editingTask by remember { mutableStateOf<Task?>(null) }
        var editingEvent by remember { mutableStateOf<OwnEvent?>(null) }
        var adding by remember { mutableStateOf(false) }
        var epicId by rememberSaveable { mutableLongStateOf(0L) }
        var epicSheet by remember { mutableStateOf(false) }
        var editingEpic by remember { mutableStateOf<Task?>(null) }
        var followUpFor by remember { mutableStateOf<Task?>(null) }
        // The week the Calendar page shows (its Sunday).
        var calWeek by remember { mutableStateOf(app.pane.agenda.ui.weekStartOf(java.time.LocalDate.now())) }
        var viewingEvent by remember { mutableStateOf<AgendaItem.EventItem?>(null) }

        // The header's title shrinks as the content scrolls up.
        val maxPx = with(LocalDensity.current) { 56.dp.toPx() }
        var offset by remember { mutableFloatStateOf(0f) }
        val collapse = remember(maxPx) {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (available.y >= 0) return Offset.Zero
                    val new = (offset + available.y).coerceIn(-maxPx, 0f)
                    val used = new - offset
                    offset = new
                    return Offset(0f, used)
                }

                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                    if (available.y <= 0) return Offset.Zero
                    val new = (offset + available.y).coerceIn(-maxPx, 0f)
                    val used = new - offset
                    offset = new
                    return Offset(0f, used)
                }
            }
        }
        val counts = load(version, 0 to 0) {
            val open = agenda.openTasksSorted()
            open.size to open.count { it.isOverdue() }
        }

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

        BackHandler(enabled = screen != Screen.MAIN) {
            screen = if (screen == Screen.EPIC) epicFrom else Screen.MAIN
        }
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
                val parent = withContext(Dispatchers.IO) { agenda.parentReadyToClose(t.id) }
                if (parent != null) {
                    if (snackbar.showSnackbar("All done. Close ${parent.title}?", actionLabel = "Close", withDismissAction = true) == SnackbarResult.ActionPerformed) {
                        withContext(Dispatchers.IO) { agenda.complete(parent.id) }
                    }
                    return@launch
                }
                if (snackbar.showSnackbar(msg, actionLabel = "Undo", withDismissAction = false) == SnackbarResult.ActionPerformed) {
                    withContext(Dispatchers.IO) { agenda.restore(before) }
                }
            }
        }

        /** Adds the follow-up for an expectation, with Undo. */
        fun addFollowUp(e: Task) {
            scope.launch {
                val f = withContext(Dispatchers.IO) { agenda.createFollowUp(e.id) } ?: return@launch
                snackbar.currentSnackbarData?.dismiss()
                if (snackbar.showSnackbar("Added: ${f.title}, for today", actionLabel = "Undo") == SnackbarResult.ActionPerformed) {
                    withContext(Dispatchers.IO) {
                        agenda.db.deleteTask(f.id)
                        agenda.db.task(e.id)?.let { agenda.db.save(it.copy(followupId = null)) }
                        agenda.changed()
                    }
                }
            }
        }

        fun openEpic(e: Task) {
            epicFrom = if (screen == Screen.EPICS || screen == Screen.ALL_TASKS) screen else Screen.MAIN
            epicId = e.id
            editingTask = null
            screen = Screen.EPIC
        }

        val epicToOpen by openEpicId
        LaunchedEffect(epicToOpen) {
            epicToOpen?.let { id ->
                withContext(Dispatchers.IO) { agenda.db.task(id) }?.let { openEpic(it) }
                openEpicId.value = null
            }
        }


        val actions = Actions(
            toggle = { toggle(it) },
            openTask = { editingTask = it },
            openEvent = { e: AgendaItem.EventItem -> viewingEvent = e },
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
            openEpic = { openEpic(it) },
            allEpics = { screen = Screen.EPICS },
            allTasks = { screen = Screen.ALL_TASKS },
            newEpic = { editingEpic = null; epicSheet = true },
            notYet = { e -> if (agenda.prefs.autoFollowUp) addFollowUp(e) else followUpFor = e },
        )

        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
            AnimatedContent(targetState = screen, label = "screen") { s ->
                Box(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
                    when (s) {
                        Screen.MAIN -> Column(Modifier.fillMaxSize()) {
                            val today = java.time.LocalDate.now()
                            val (overline, title) = when (pager.currentPage) {
                                0 -> today.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault())) to greeting()
                                1 -> (if (counts.second > 0) "${counts.first} open · ${counts.second} overdue" else "${counts.first} open") to "Tasks"
                                else -> {
                                    val thisWeek = app.pane.agenda.ui.weekStartOf(today)
                                    val mid = calWeek.plusDays(3)
                                    when (calWeek) {
                                        thisWeek -> "This week"
                                        thisWeek.plusWeeks(1) -> "Next week"
                                        thisWeek.minusWeeks(1) -> "Last week"
                                        else -> calWeek.format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())) + " – " +
                                            calWeek.plusDays(6).format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()))
                                    } to mid.format(DateTimeFormatter.ofPattern(if (mid.year == today.year) "MMMM" else "MMMM yyyy", Locale.getDefault()))
                                }
                            }
                            FixedHeader(
                                overline, title, pager.currentPage, -offset / maxPx,
                                { i -> scope.launch { pager.animateScrollToPage(i) } },
                                { screen = Screen.NOTIFICATIONS },
                                { screen = Screen.SETTINGS },
                            )
                            HorizontalPager(state = pager, modifier = Modifier.fillMaxSize(), beyondViewportPageCount = 1) { p ->
                                when (p) {
                                    0 -> TodayPage(agenda, version, actions, collapse)
                                    1 -> TasksPage(agenda, version, actions, collapse)
                                    else -> CalendarPage(agenda, version, actions, collapse, calWeek) { calWeek = it }
                                }
                            }
                        }
                        Screen.SETTINGS -> SettingsScreen(agenda) { screen = Screen.MAIN }
                        Screen.NOTIFICATIONS -> NotificationsScreen(agenda, version) { screen = Screen.MAIN }
                        Screen.EPICS -> EpicsScreen(agenda, version, actions) { screen = Screen.MAIN }
                        Screen.ALL_TASKS -> app.pane.agenda.ui.AllTasksScreen(agenda, version, actions) { screen = Screen.MAIN }
                        Screen.EPIC -> EpicScreen(
                            agenda, version, epicId, actions,
                            onBack = { screen = epicFrom },
                            onEdit = { editingEpic = it; epicSheet = true },
                            onNewTask = { editingTask = it },
                            onNewEvent = { editingEvent = it },
                            onOpenEvent = { ev ->
                                viewingEvent = AgendaItem.EventItem(
                                    key = "own:${ev.id}", title = ev.title, start = ev.start, end = ev.end, allDay = ev.allDay,
                                    location = ev.location, color = 0, calendarName = "Agenda", ownId = ev.id, calendarEventId = null,
                                    day = java.time.Instant.ofEpochMilli(ev.start).atZone(java.time.ZoneId.systemDefault()).toLocalDate(),
                                )
                            },
                        )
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
        editingTask?.let { t ->
            androidx.compose.runtime.key(t.id) {
                TaskSheet(
                    agenda, t,
                    onDone = { editingTask = null },
                    onOpenTask = { next -> scope.launch { editingTask = withContext(Dispatchers.IO) { agenda.db.task(next.id) } ?: next } },
                    onOpenEpic = { e -> openEpic(e) },
                    onToggle = { toggle(it) },
                    version = version,
                    onNotYet = { e -> actions.notYet(e) },
                )
            }
        }
        followUpFor?.let { e ->
            var dontAsk by remember { mutableStateOf(false) }
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { followUpFor = null },
                title = { Text("Follow up?") },
                text = {
                    androidx.compose.foundation.layout.Column {
                        Text("Add \"${agenda.followUpTitle(e)}\" for today?")
                        androidx.compose.foundation.layout.Row(
                            Modifier.padding(top = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            androidx.compose.material3.Checkbox(checked = dontAsk, onCheckedChange = { dontAsk = it })
                            Text("Don't ask again, always add it")
                        }
                    }
                },
                confirmButton = {
                    androidx.compose.material3.TextButton(onClick = {
                        if (dontAsk) agenda.prefs.autoFollowUp = true
                        followUpFor = null
                        addFollowUp(e)
                    }) { Text("Add") }
                },
                dismissButton = {
                    androidx.compose.material3.TextButton(onClick = {
                        followUpFor = null
                        scope.launch(Dispatchers.IO) { agenda.snooze(e.id, 24 * 60) }
                    }) { Text("No") }
                },
            )
        }
        if (epicSheet) EpicSheet(agenda, editingEpic) { id ->
            epicSheet = false
            if (id != null && editingEpic == null) {
                epicFrom = if (screen == Screen.EPICS || screen == Screen.ALL_TASKS) screen else Screen.MAIN
                epicId = id
                screen = Screen.EPIC
            }
            editingEpic = null
        }
        editingEvent?.let { e -> EventSheet(agenda, e) { editingEvent = null } }
        viewingEvent?.let { e ->
            androidx.compose.runtime.key(e.key) {
                app.pane.agenda.ui.EventViewSheet(
                    agenda, e,
                    onDone = { viewingEvent = null },
                    onEdit = { editingEvent = it },
                    onOpenEpic = { openEpic(it) },
                )
            }
        }
    }

    companion object {
        const val EXTRA_PAGE = "page"
        const val EXTRA_TASK = "task_id"
        const val EXTRA_EPIC = "epic_id"
    }
}
