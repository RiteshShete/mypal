package com.example.myapplication.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

// The names are the Kotlin app's, so a reminder planned here replaces the alarm that app set for it.

/** A reminder is due. */
class ReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) { Planned.from(intent)?.show(context) }
}

/** One of its buttons was pressed. */
class ReminderActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) { Planned.from(intent)?.press(context, intent.action) }
}

/** The phone or myPal has just started again, or exact alarms were switched on or off. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) { Planned.armAll(context) }
}
