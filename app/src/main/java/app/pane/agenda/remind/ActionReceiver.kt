package app.pane.agenda.remind

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import app.pane.agenda.data.Agenda
import java.time.format.DateTimeFormatter

/** Buttons on notifications and tick boxes on widgets. */
class ActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val act = intent.getStringExtra(EXTRA_ACTION) ?: return
        val id = intent.getLongExtra(EXTRA_TASK, 0L)
        val minutes = intent.getLongExtra(EXTRA_MINUTES, 0L)
        val agenda = Agenda.get(app)
        val pending = goAsync()
        Thread {
            try {
                var toast: String? = null
                when (act) {
                    DONE -> agenda.complete(id)?.let { toast = "Done. Next: " + it.format(DateTimeFormatter.ofPattern("EEE d MMM")) }
                    TOGGLE -> {
                        val wasDone = agenda.db.task(id)?.done ?: false
                        if (wasDone) agenda.reopen(id) else agenda.complete(id)?.let {
                            toast = "Next: " + it.format(DateTimeFormatter.ofPattern("EEE d MMM"))
                        }
                    }
                    SNOOZE -> agenda.snooze(id, minutes)
                    TOMORROW -> agenda.moveToTomorrow(id)
                    SOMEDAY -> agenda.someday(id)
                    MOVE_ALL -> {
                        val n = agenda.moveAllToTomorrow()
                        toast = if (n == 1) "Moved 1 task to tomorrow" else "Moved $n tasks to tomorrow"
                    }
                }
                if (id != 0L) Notifier.cancel(app, Notifier.taskNotificationId(id))
                if (act == MOVE_ALL) {
                    Notifier.cancel(app, 2)
                    Notifier.cancel(app, 3)
                }
                toast?.let { msg ->
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        Toast.makeText(app, msg, Toast.LENGTH_SHORT).show()
                    }
                }
            } finally {
                pending.finish()
            }
        }.start()
    }

    companion object {
        const val EXTRA_ACTION = "action"
        const val EXTRA_TASK = "task"
        const val EXTRA_MINUTES = "minutes"

        const val DONE = "done"
        const val TOGGLE = "toggle"
        const val SNOOZE = "snooze"
        const val TOMORROW = "tomorrow"
        const val SOMEDAY = "someday"
        const val MOVE_ALL = "move_all"

        fun intent(context: Context, act: String, taskId: Long = 0, minutes: Long = 0): Intent =
            Intent(context, ActionReceiver::class.java)
                // A distinct address per action and task, so each button keeps its own extras.
                .setData(Uri.parse("agenda://action/$act/$taskId/$minutes"))
                .putExtra(EXTRA_ACTION, act)
                .putExtra(EXTRA_TASK, taskId)
                .putExtra(EXTRA_MINUTES, minutes)

        fun pending(context: Context, act: String, taskId: Long = 0, minutes: Long = 0): PendingIntent =
            PendingIntent.getBroadcast(
                context, 0, intent(context, act, taskId, minutes),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
    }
}
