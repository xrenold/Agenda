package app.pane.agenda.remind

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CallLog
import app.pane.agenda.data.Agenda

/**
 * Notices when someone you're expecting calls (or you reach them), and asks whether that settles
 * the expectation. Closes it without asking only if you chose that in Settings, and even then
 * says so with an Undo.
 */
object CallWatch {

    data class Call(val at: Long, val incoming: Boolean, val missed: Boolean)

    fun canRead(context: Context) =
        context.checkSelfPermission(Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED

    fun scan(context: Context) {
        val agenda = Agenda.get(context)
        val prefs = agenda.prefs
        if (!prefs.watchCalls || !canRead(context)) return
        val now = System.currentTimeMillis()
        val expecting = agenda.db.openTasks().filter { it.isExpect && it.phoneKeys.isNotEmpty() }
        val since = maxOf(prefs.lastCallScan, now - 2 * 86_400_000L)
        if (expecting.isEmpty()) {
            prefs.lastCallScan = now
            return
        }
        var latest = since
        val matched = LinkedHashMap<Long, Call>()
        runCatching {
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.DATE, CallLog.Calls.TYPE, CallLog.Calls.DURATION),
                "${CallLog.Calls.DATE} > ?", arrayOf(since.toString()),
                "${CallLog.Calls.DATE} ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val number = (c.getString(0) ?: "").filter { it.isDigit() }.takeLast(10)
                    val at = c.getLong(1)
                    val type = c.getInt(2)
                    val duration = c.getLong(3)
                    latest = maxOf(latest, at)
                    if (number.length < 6) continue
                    val incoming = type == CallLog.Calls.INCOMING_TYPE || type == CallLog.Calls.MISSED_TYPE || type == CallLog.Calls.REJECTED_TYPE
                    // Your own call counts only if it got through.
                    if (!incoming && duration <= 0) continue
                    expecting.filter { it.createdAt < at && number in it.phoneKeys }.forEach { e ->
                        matched[e.id] = Call(at, incoming, type == CallLog.Calls.MISSED_TYPE || type == CallLog.Calls.REJECTED_TYPE)
                    }
                }
            }
        }
        prefs.lastCallScan = maxOf(latest, now - 60_000L)
        matched.forEach { (id, call) ->
            val e = expecting.first { it.id == id }
            if (prefs.autoCloseOnCall) {
                agenda.complete(id)
                Notifier.callClosed(context, e, call)
            } else {
                Notifier.callAsk(context, e, call)
            }
        }
    }
}
