package app.pane.agenda.remind

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import app.pane.agenda.data.Agenda
import app.pane.agenda.data.DayStatus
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
                    // For routines the task id is the routine, and "minutes" carries the step (or the snooze).
                    ROUTINE_STEP -> {
                        agenda.routines.tick(id, minutes)
                        val r = agenda.routines.get(id)
                        if (r != null && agenda.routines.day(r).status == DayStatus.DONE) {
                            Notifier.cancelRoutine(app, id)
                            toast = "${r.title} done"
                        }
                    }
                    ROUTINE_SKIP -> {
                        agenda.routines.skip(id, java.time.LocalDate.now())
                        Notifier.cancelRoutine(app, id)
                        toast = "Skipped for today. Your streak is safe."
                    }
                    ROUTINE_SNOOZE -> {
                        val key = "$id/${java.time.LocalDate.now().toEpochDay()}"
                        agenda.prefs.routineSnoozes = agenda.prefs.routineSnoozes + (key to System.currentTimeMillis() + minutes * 60_000L)
                        Notifier.cancelRoutine(app, id)
                        agenda.changed()
                    }
                    TOMORROW -> agenda.moveToTomorrow(id)
                    SOMEDAY -> agenda.someday(id)
                    RECEIVED -> agenda.complete(id)
                    REOPEN -> agenda.reopen(id)
                    CALL_NO -> Unit
                    CALL_ALWAYS -> {
                        agenda.prefs.autoCloseOnCall = true
                        agenda.complete(id)
                        toast = "Done. Calls will close expectations from now on (change in Settings)"
                    }
                    NOT_YET -> {
                        val e = agenda.db.task(id)
                        if (e != null) {
                            if (agenda.prefs.autoFollowUp) {
                                agenda.createFollowUp(id)?.let { f -> Notifier.followUpAdded(app, e, f) }
                            } else {
                                Notifier.followUpOffer(app, e, agenda.followUpTitle(e))
                            }
                        }
                    }
                    FOLLOWUP_ADD -> agenda.createFollowUp(id)?.let { toast = "Added: ${it.title}" }
                    FOLLOWUP_ALWAYS -> {
                        agenda.prefs.autoFollowUp = true
                        agenda.createFollowUp(id)?.let { toast = "Added: ${it.title}. Follow-ups will be added from now on (change in Settings)" }
                    }
                    // Not following up: stop asking for a day.
                    FOLLOWUP_NO -> agenda.snooze(id, 24 * 60)
                    FOLLOWUP_UNDO -> agenda.db.task(id)?.followupId?.let { fid ->
                        agenda.db.deleteTask(fid)
                        agenda.db.task(id)?.let { e -> agenda.db.save(e.copy(followupId = null)) }
                        agenda.changed()
                    }
                    MOVE_ALL -> {
                        val n = agenda.moveAllToTomorrow()
                        toast = if (n == 1) "Moved 1 task to tomorrow" else "Moved $n tasks to tomorrow"
                    }
                }
                if (id != 0L) {
                    Notifier.cancel(app, Notifier.taskNotificationId(id))
                    // NOT_YET replaces its notification with the follow-up offer; the rest clear it.
                    if (act != NOT_YET) Notifier.cancelExpect(app, id)
                }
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
        const val ROUTINE_STEP = "routine_step"
        const val ROUTINE_SKIP = "routine_skip"
        const val ROUTINE_SNOOZE = "routine_snooze"
        const val SNOOZE = "snooze"
        const val TOMORROW = "tomorrow"
        const val SOMEDAY = "someday"
        const val MOVE_ALL = "move_all"
        const val RECEIVED = "received"
        const val REOPEN = "reopen"
        const val NOT_YET = "not_yet"
        const val FOLLOWUP_ADD = "followup_add"
        const val FOLLOWUP_NO = "followup_no"
        const val FOLLOWUP_ALWAYS = "followup_always"
        const val FOLLOWUP_UNDO = "followup_undo"
        const val CALL_NO = "call_no"
        const val CALL_ALWAYS = "call_always"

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
