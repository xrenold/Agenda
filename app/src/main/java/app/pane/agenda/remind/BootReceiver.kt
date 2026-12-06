package app.pane.agenda.remind

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.pane.agenda.widget.Widgets

/** Alarms don't survive a restart, a clock change or an update: plan them again. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val pending = goAsync()
        Thread {
            try {
                runCatching { Scheduler.planNow(app) }
                runCatching { Widgets.refreshNow(app) }
                CalendarWatch.start(app)
            } finally {
                pending.finish()
            }
        }.start()
    }
}
