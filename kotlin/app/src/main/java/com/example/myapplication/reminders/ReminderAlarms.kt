package com.example.myapplication.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log

internal fun reminderUri(id: String): Uri = Uri.parse("mypal:" + Uri.encode(id))

private fun alarms(ctx: Context) = ctx.getSystemService(AlarmManager::class.java)

/** The id is in the intent's data, so every reminder has its own alarm and setting it again replaces it. */
private fun alarmIntent(ctx: Context, id: String, flag: Int): PendingIntent? =
    PendingIntent.getBroadcast(ctx, 0, Intent(ctx, ReminderAlarmReceiver::class.java).setData(reminderUri(id)).putExtra("id", id), flag or PendingIntent.FLAG_IMMUTABLE)

/** Android 12+ lets the user decide ("Alarms & reminders"); from Android 14 it is off until they allow it. */
fun exactAlarmsAllowed(ctx: Context) = Build.VERSION.SDK_INT < 31 || alarms(ctx).canScheduleExactAlarms()

/**
 * Wakes the phone at [at] (wall clock), also when it is idle. True if exact; otherwise Android chooses the moment, normally within minutes but up to an hour late.
 */
internal fun armAlarm(ctx: Context, id: String, at: Long, precise: Boolean): Boolean {
    val pi = alarmIntent(ctx, id, PendingIntent.FLAG_UPDATE_CURRENT)!!
    try {
        if (precise && exactAlarmsAllowed(ctx)) try { alarms(ctx).setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi); return true } catch (_: SecurityException) {} // switched off just now
        alarms(ctx).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    } catch (e: IllegalStateException) { Log.w("Reminders", "Too many alarms; the queued job delivers this one", e) }
    return false
}

internal fun disarmAlarm(ctx: Context, id: String) { alarmIntent(ctx, id, PendingIntent.FLAG_NO_CREATE)?.let { alarms(ctx).cancel(it); it.cancel() } }

/** Whether this reminder has an alarm waiting. Android forgets it when the app is force-stopped. */
fun alarmArmed(ctx: Context, id: String) = alarmIntent(ctx, id, PendingIntent.FLAG_NO_CREATE) != null

class ReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra("id") ?: return; val app = context.applicationContext
        async { deliverReminder(app, id) }
    }
}
