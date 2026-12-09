package app.pane.agenda.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import app.pane.agenda.data.Agenda
import app.pane.agenda.data.Task
import app.pane.agenda.data.Tree

private enum class Show(val label: String) { OPEN("Open"), DONE("Done"), ALL("All") }

/**
 * Every task in one place: your own, waiting-ons, and each epic's, as trees.
 * Filter by open, done or all, or search across titles and notes.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AllTasksScreen(agenda: Agenda, version: Int, a: Actions, onBack: () -> Unit) {
    val tree = load(version, Tree(emptyList())) { agenda.tree() }
    var show by rememberSaveable { mutableStateOf(Show.OPEN) }
    var query by rememberSaveable { mutableStateOf("") }
    val open = remember { mutableStateMapOf<Long, Boolean>() }

    val tasks = tree.all.filter { !it.isEpic && !it.isSection }
    fun keep(t: Task) = when (show) {
        Show.OPEN -> !t.done
        Show.DONE -> t.done
        Show.ALL -> true
    }
    // A tree is shown if it, or anything under it, passes the filter.
    fun keepTree(t: Task) = keep(t) || tree.descendants(t.id).any { keep(it) }
    val openCount = tasks.count { !it.done }
    val doneCount = tasks.count { it.done }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 40.dp)) {
        item {
            IconButton(onClick = onBack, modifier = Modifier.padding(top = 8.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = colors.onSurface)
            }
            Text("All tasks", style = Type.display, color = colors.onSurface, modifier = Modifier.padding(start = 8.dp, top = 16.dp))
            Text(
                "$openCount open · $doneCount done",
                style = Type.small, color = colors.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp, top = 2.dp, bottom = 12.dp),
            )
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                placeholder = { Text("Search tasks") }, textStyle = Type.body, singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = if (query.isNotEmpty()) {
                    { IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, "Clear") } }
                } else null,
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)) {
                Show.entries.forEach { s -> Chip(s.label, show == s) { show = s } }
            }
        }

        val q = query.trim()
        if (q.isNotEmpty()) {
            // Searching: a flat list, each with its path so you know where it lives.
            val hits = tasks.filter { keep(it) && (it.title.contains(q, true) || it.notes.contains(q, true)) }
                .sortedWith(compareBy({ it.done }, { it.dueDay ?: Long.MAX_VALUE }))
            item {
                SectionCard("${hits.size} found", Icons.Rounded.Search, modifier = Modifier.padding(top = 8.dp)) {
                    if (hits.isEmpty()) Text("Nothing matches.", style = Type.small, color = colors.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp))
                    hits.forEach { t -> androidx.compose.runtime.key(t.id) { RowFor(t, tree, a) } }
                }
            }
            return@LazyColumn
        }

        if (show == Show.DONE) {
            // Done: most recently finished first.
            val done = tasks.filter { it.done }.sortedByDescending { it.doneAt ?: 0L }
            item {
                SectionCard("Done", count = done.size, modifier = Modifier.padding(top = 8.dp)) {
                    if (done.isEmpty()) Text("Nothing done yet.", style = Type.small, color = colors.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp))
                    done.forEach { t -> androidx.compose.runtime.key(t.id) { RowFor(t, tree, a) } }
                }
            }
            return@LazyColumn
        }

        // Your own tasks, as trees.
        val mine = tasks.filter { it.parentId == null && !it.isExpect && keepTree(it) }
            .sortedWith(compareBy({ it.done }, { it.dueDay ?: Long.MAX_VALUE }, { !it.important }))
        if (mine.isNotEmpty()) item(key = "mine") {
            SectionCard("Your tasks", Icons.Rounded.Person, mine.size, modifier = Modifier.padding(top = 8.dp)) {
                mine.forEach { t -> androidx.compose.runtime.key(t.id) { TaskTree(t, tree, a, open) } }
            }
        }
        val waits = tasks.filter { it.isExpect && it.parentId == null && keep(it) }.sortedBy { it.dueDay ?: Long.MAX_VALUE }
        if (waits.isNotEmpty()) item(key = "waits") {
            SectionCard("Waiting on", Icons.Rounded.HourglassTop, waits.size, modifier = Modifier.padding(top = 12.dp)) {
                waits.forEach { t -> androidx.compose.runtime.key(t.id) { RowFor(t, tree, a) } }
            }
        }
        // Your own sections.
        val ownSecs = tree.ownSections().filter { s -> tree.children(s.id).any { keepTree(it) } }
        items(ownSecs, key = { "s${it.id}" }) { s ->
            val roots = tree.children(s.id).filter { keepTree(it) }
            SectionCard(
                s.title, Icons.Rounded.Folder, tree.descendants(s.id).count { !it.isSection && keep(it) },
                modifier = Modifier.padding(top = 12.dp),
                action = { TextButton(onClick = { a.openTask(s) }) { Text("Edit", style = Type.label) } },
            ) {
                roots.forEach { t -> androidx.compose.runtime.key(t.id) { TaskTree(t, tree, a, open) } }
            }
        }
        // Each epic, with its sections and tasks.
        val epics = tree.all.filter { it.isEpic }.sortedWith(compareBy({ it.done }, { it.dueDay ?: Long.MAX_VALUE }))
        items(epics, key = { "e${it.id}" }) { e ->
            val roots = tree.children(e.id).filter { keepTree(it) }
            if (roots.isNotEmpty()) {
                SectionCard(
                    e.title, Icons.Rounded.Flag, tree.descendants(e.id).count { !it.isSection && keep(it) },
                    modifier = Modifier.padding(top = 12.dp),
                    action = { TextButton(onClick = { a.openEpic(e) }) { Text("Open", style = Type.label) } },
                ) {
                    roots.forEach { t -> androidx.compose.runtime.key(t.id) { TaskTree(t, tree, a, open) } }
                }
            }
        }
        if (mine.isEmpty() && waits.isEmpty() && ownSecs.isEmpty() && epics.none { e -> tree.children(e.id).any { keepTree(it) } }) item {
            Text("No tasks here.", style = Type.body, color = colors.onSurfaceVariant, modifier = Modifier.padding(start = 12.dp, top = 24.dp))
        }
    }
}
