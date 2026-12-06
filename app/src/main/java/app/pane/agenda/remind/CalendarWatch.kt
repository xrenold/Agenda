package app.pane.agenda.remind

import android.content.Context
import android.provider.CalendarContract
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.pane.agenda.widget.Widgets
import java.util.concurrent.TimeUnit

/**
 * Keeps widgets and reminders in step with the phone's calendars: runs whenever a calendar
 * changes (an event added in Google Calendar shows on the widget), plus a slow safety net.
 */
object CalendarWatch {
    private const val WATCH = "calendar-watch"
    private const val HOURLY = "hourly-refresh"
    private const val CALLS = "call-watch"

    fun start(context: Context) {
        val wm = WorkManager.getInstance(context)
        watch(context)
        watchCalls(context)
        wm.enqueueUniquePeriodicWork(
            HOURLY, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<RefreshWorker>(1, TimeUnit.HOURS).build(),
        )
    }

    /** Waits for the next calendar change. */
    fun watch(context: Context) {
        val constraints = Constraints.Builder()
            .addContentUriTrigger(CalendarContract.Events.CONTENT_URI, true)
            .addContentUriTrigger(CalendarContract.Calendars.CONTENT_URI, true)
            .setTriggerContentUpdateDelay(5, TimeUnit.SECONDS)
            .setTriggerContentMaxDelay(60, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            WATCH, ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<CalendarChangedWorker>().setConstraints(constraints).build(),
        )
    }

    /** Waits for the next call, when calls may be read. */
    fun watchCalls(context: Context) {
        if (!CallWatch.canRead(context)) return
        val constraints = Constraints.Builder()
            .addContentUriTrigger(android.provider.CallLog.Calls.CONTENT_URI, true)
            .setTriggerContentUpdateDelay(5, TimeUnit.SECONDS)
            .setTriggerContentMaxDelay(60, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            CALLS, ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<CallsChangedWorker>().setConstraints(constraints).build(),
        )
    }

    class CallsChangedWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            runCatching { CallWatch.scan(applicationContext) }
            watchCalls(applicationContext)
            return Result.success()
        }
    }

    class CalendarChangedWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            runCatching { Widgets.refreshNow(applicationContext) }
            runCatching { Scheduler.planNow(applicationContext) }
            watch(applicationContext)
            return Result.success()
        }
    }

    class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            runCatching { CallWatch.scan(applicationContext) }
            runCatching { Widgets.refreshNow(applicationContext) }
            runCatching { Scheduler.planNow(applicationContext) }
            return Result.success()
        }
    }
}
