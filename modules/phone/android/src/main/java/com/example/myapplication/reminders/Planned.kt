package com.example.myapplication.reminders

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.myapplication.phone.Shared
import org.json.JSONArray
import org.json.JSONObject

private const val FILE = "reminders.json"
private const val CHANNEL = "task_alerts" // the Kotlin app's, so what the user changed about it stays
private const val ICON = android.R.drawable.ic_popup_reminder
private const val PI = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

private fun alarms(ctx: Context) = ctx.getSystemService(AlarmManager::class.java)

/** A reminder as TypeScript planned it, with its final words, so it needs no React Native when it is due. Same fields in Swift (Planned.swift). */
internal class Planned(private val json: JSONObject) {
    private val id: String get() = json.getString("id")
    private val task: String? get() = if (json.isNull("task")) null else json.getString("task")
    private val at: Long get() = json.getLong("at")

    /** The id is in the intent's data, so every reminder has its own alarm and buttons, and setting one again replaces it. */
    private fun send(ctx: Context, receiver: Class<*>, action: String? = null): PendingIntent = PendingIntent.getBroadcast(ctx, 0,
        Intent(ctx, receiver).setAction(action).setData(Uri.parse("mypal:" + Uri.encode(id))).putExtra("reminder", json.toString()), PI)

    /** On the minute if the user allows that (from Android 14 it is off at first), otherwise within an hour at most. Also while the phone is idle. */
    private fun arm(ctx: Context) {
        val alarm = send(ctx, ReminderAlarmReceiver::class.java)
        try {
            if (Build.VERSION.SDK_INT < 31 || alarms(ctx).canScheduleExactAlarms())
                try { return alarms(ctx).setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm) } catch (_: SecurityException) {} // switched off just now
            alarms(ctx).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm)
        } catch (e: IllegalStateException) { Log.w("myPal", "Too many alarms", e) }
    }

    private fun disarm(ctx: Context) = alarms(ctx).cancel(send(ctx, ReminderAlarmReceiver::class.java))
    private fun hide(ctx: Context) = NotificationManagerCompat.from(ctx).cancel(id.hashCode())

    @SuppressLint("MissingPermission") // Android drops it if reminders aren't allowed
    fun show(ctx: Context) {
        val screen = NotificationManagerCompat.from(ctx)
        screen.createNotificationChannel(NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_HIGH).setName("Task reminders").setDescription("To-dos that are due").build())
        val open = Intent(Intent.ACTION_VIEW, Uri.parse(json.getString("link"))).setPackage(ctx.packageName)
        val card = NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(ICON).setContentTitle(json.getString("title")).setContentText(json.getString("body"))
            .setContentIntent(PendingIntent.getActivity(ctx, 0, open, PI)).setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER).setPriority(NotificationCompat.PRIORITY_HIGH) // Android 7; newer ones use the channel
            // a locked phone set to hide sensitive content shows only the public version, unless the user switched on "Details on the lock screen" in 1.0.0
            .setVisibility(if (ctx.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("lock_details", false)) NotificationCompat.VISIBILITY_PUBLIC else NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(ICON).setContentTitle("myPal").setContentText("Task reminder").build())
        Shared.objects(json.getJSONArray("buttons").toString()).forEach { card.addAction(0, it.getString("title"), send(ctx, ReminderActionReceiver::class.java, it.getString("id"))) }
        screen.notify(id.hashCode(), card.build())
        synchronized(Shared) { save(ctx, all(ctx).filter { it.id != id }) } // so a restart doesn't show it again
    }

    fun press(ctx: Context, button: String?) {
        if (button == "done") task?.let { Shared.setDone(ctx, it, true) }
        if (button == "snooze") snooze(ctx)
    }

    private fun snooze(ctx: Context) = synchronized(Shared) {
        val until = System.currentTimeMillis() + json.getLong("snoozeMinutes") * 60_000
        Shared.leave(ctx, JSONObject().put("type", "snooze").put("id", id).put("until", until))
        json.put("at", until)
        save(ctx, all(ctx).filter { it.id != id } + this)
        arm(ctx)
        hide(ctx)
        Shared.onTap?.invoke()
    }

    companion object {
        fun from(intent: Intent) = intent.getStringExtra("reminder")?.let { Planned(JSONObject(it)) } // null: an alarm the Kotlin app left behind

        private fun all(ctx: Context) = Shared.read(ctx, FILE).map(::Planned)
        private fun save(ctx: Context, list: List<Planned>) = Shared.write(ctx, FILE, JSONArray(list.map { it.json }).toString())

        /** Replaces everything planned before. Runs after every change, so a finished or moved task doesn't ring. */
        fun plan(ctx: Context, json: String) = synchronized(Shared) {
            val list = Shared.objects(json).map(::Planned); val ids = list.map { it.id }.toSet()
            all(ctx).filter { it.id !in ids }.forEach { it.disarm(ctx) }
            save(ctx, list)
            list.forEach { it.arm(ctx) }
        }

        /** The reminder of a finished task stays in the file, switched off, because the tick can be taken back. */
        fun setDone(ctx: Context, task: String, done: Boolean) {
            val list = all(ctx); val now = System.currentTimeMillis()
            list.filter { it.task == task }.forEach {
                it.json.put("off", done)
                if (done) it.disarm(ctx) else if (it.at > now) it.arm(ctx)
            }
            save(ctx, list)
            if (done) NotificationManagerCompat.from(ctx).cancel("todo:$task".hashCode())
        }

        /** Android forgets alarms when the phone restarts. One that is overdue by now rings at once. */
        fun armAll(ctx: Context) = synchronized(Shared) { all(ctx).filterNot { it.json.optBoolean("off") }.forEach { it.arm(ctx) } }
    }
}
