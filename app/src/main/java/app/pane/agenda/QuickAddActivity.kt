package app.pane.agenda

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.pane.agenda.data.Agenda
import app.pane.agenda.ui.AgendaTheme
import app.pane.agenda.ui.QuickAddSheet

/** Quick add straight from a widget's "+": just the sheet, over whatever was on screen. */
class QuickAddActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val agenda = Agenda.get(this)
        val asEvent = intent.getBooleanExtra(EXTRA_EVENT, false)
        setContent {
            AgendaTheme { QuickAddSheet(agenda, asEvent) { finish() } }
        }
    }

    companion object {
        const val EXTRA_EVENT = "event"
    }
}
