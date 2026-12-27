package com.example.myapplication

import com.example.myapplication.ui.components.TextButton
import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.app.NotificationManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.example.myapplication.ui.components.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.profile.Prefs
import com.example.myapplication.reminders.*
import com.example.myapplication.ui.components.SettingsDivider
import com.example.myapplication.ui.components.SettingsGroup
import com.example.myapplication.ui.theme.AppIcons
import com.example.myapplication.ui.theme.AppTheme
import com.example.myapplication.ui.theme.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.TimeZone

private enum class Health { Good, Note, Bad }
private class Check(val title: String, val text: String, val health: Health, val fixLabel: String = "Fix", val fix: (() -> Unit)? = null)

private fun Context.open(i: Intent) = runCatching { startActivity(i) }.isSuccess
private fun Context.openAppInfo() = open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
private fun Context.openNotificationSettings() { if (Build.VERSION.SDK_INT < 26 || !open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))) openAppInfo() }

/** Samsung's "Never auto sleeping apps" list, by the link Samsung documents for it (developer.samsung.com/mobile/app-management.html). */
private fun Context.openSamsungNeverSleeping() {
    if (!open(Intent("com.samsung.android.sm.ACTION_OPEN_CHECKABLE_LISTACTIVITY").setPackage("com.samsung.android.lool").putExtra("activity_type", 2))) openAppInfo()
}

/** Everything the phone will tell about itself that decides whether a reminder can arrive. Reads only. */
private fun checks(ctx: Context): List<Check> = buildList {
    val allowed = notificationsAllowed(ctx)
    add(Check("Notifications", if (allowed) "Allowed" else "Off, so no reminder can be shown", if (allowed) Health.Good else Health.Bad) { ctx.openNotificationSettings() })
    if (allowed) listOf("Tasks" to KIND_TODO, "Events" to KIND_EVENT_START, "Workouts" to KIND_WORKOUT, "Learning" to KIND_LEARNING, "Check-ins" to KIND_CHECKIN).forEach { (name, kind) ->
        val blocked = blockedBecause(ctx, kind)
        val importance = if (Build.VERSION.SDK_INT >= 26) ctx.getSystemService(NotificationManager::class.java).getNotificationChannel(channelId(kind))?.importance else null
        val quietly = importance != null && importance < NotificationManager.IMPORTANCE_DEFAULT
        if (blocked == SWITCHED_OFF) add(Check(name, "Switched off by you, above in Notifications", Health.Note)) // a choice, not a fault
        else if (blocked != null) add(Check(name, blocked, Health.Bad) { ctx.openNotificationSettings() })
        else if (quietly) add(Check(name, "Set to silent, so they are easy to miss", Health.Note, "Change") { ctx.openNotificationSettings() })
    }
    if (exactAlarmsAllowed(ctx)) add(Check("Exact times", "Allowed: timed tasks and events come on the minute", Health.Good))
    else add(Check("Exact times", "Not allowed. Reminders still come, but can be late by up to an hour while the phone lies idle", Health.Note, "Allow") { openExactSettings(ctx) })

    val unrestricted = ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)
    val restricted = Build.VERSION.SDK_INT >= 28 && ctx.getSystemService(ActivityManager::class.java).isBackgroundRestricted
    add(when {
        restricted -> Check("Battery", "Restricted: Android may stop reminders. Open Battery and choose Unrestricted or Optimised", Health.Bad) { ctx.openAppInfo() }
        unrestricted -> Check("Battery", "Unrestricted", Health.Good)
        else -> Check("Battery", "Optimised, the normal setting. If reminders are still late, choose Unrestricted", Health.Good, "Change") { ctx.openAppInfo() }
    })
    if (Build.VERSION.SDK_INT >= 28) {
        val bucket = ctx.getSystemService(UsageStatsManager::class.java).appStandbyBucket
        if (bucket >= UsageStatsManager.STANDBY_BUCKET_RARE) add(Check("App use", "Android sees myPal as rarely used and limits its alarms. Opening it now and then fixes this", Health.Note))
    }
    if (Build.MANUFACTURER.equals("samsung", true)) add(Check("Samsung sleeping apps", "Samsung puts unused apps to sleep, which stops their reminders. The app cannot see this setting: add myPal to “Never auto sleeping apps”", Health.Note, "Open") { ctx.openSamsungNeverSleeping() })
    if (Build.VERSION.SDK_INT >= 30) ctx.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(ctx.packageName, 0, 1).firstOrNull()?.takeIf { it.reason == ApplicationExitInfo.REASON_USER_REQUESTED && it.description?.contains("stop") == true }?.let {
        add(Check("Stopped", "myPal was stopped on ${whenText(it.timestamp)}. After “Force stop” Android blocks every reminder until you open the app; opening it set them up again", Health.Note))
    }
    when (Prefs.level(ctx)) {
        LEVEL_FEWER -> add(Check("How often", "Balanced: learning reminders come together at ${timeLabel(Prefs.summaryMinutes(ctx))}", Health.Note))
        LEVEL_ESSENTIAL -> add(Check("How often", "Essential only: learning reminders and tasks without a time are left out", Health.Note))
    }
    Prefs.quiet(ctx)?.let { add(Check("Quiet hours", "${timeLabel(it.start)} to ${timeLabel(it.end)}. Task and learning reminders wait until they end", Health.Note)) }
    val zone = TimeZone.getDefault()
    add(Check("Phone clock", "${whenText(System.currentTimeMillis())} · ${zone.getDisplayName(zone.inDaylightTime(java.util.Date()), TimeZone.SHORT)} (${zone.id})", Health.Good))
}

/** One upcoming reminder as the centre shows it. [bad] = it will not reach the user as things stand. */
private class Waiting(val title: String, val text: String, val bad: Boolean)

/** When and how an upcoming reminder will arrive, after quiet hours, the frequency setting and any block are applied. */
private suspend fun waitingText(ctx: Context, r: com.example.myapplication.data.ReminderEntity, now: Long, quiet: Quiet?): Waiting {
    val at = deliverAt(r.kind, r.fireAt, now, quiet)
    val whenTxt = if (at <= now) "Due now" else whenText(at)
    blockedBecause(ctx, r.kind)?.let { return Waiting(r.title, "$whenTxt · won't show: $it", it != SWITCHED_OFF) }
    if (!alarmArmed(ctx, r.id) && at > now) return Waiting(r.title, "$whenTxt · paused: its item is in Trash or no longer needs it", false)
    return when (levelEffect(ctx, r)) {
        LOG_SKIPPED -> Waiting(r.title, "$whenTxt · left out: notifications are set to essential only", false)
        LOG_HELD -> Waiting(r.title, "$whenTxt · goes into the daily summary at ${timeLabel(Prefs.summaryMinutes(ctx))}", false)
        else -> {
            val exact = at == r.fireAt && exactAlarmsAllowed(ctx) && isPrecise(ctx, r, r.resourceId?.let { AppDatabase.get(ctx).events().get(it) })
            Waiting(r.title, whenTxt + (if (at != r.fireAt) ", when quiet hours end" else "") + if (exact) " · exact" else " · around this time", false)
        }
    }
}

private fun stateName(s: String) = when (s) {
    LOG_SCHEDULED -> "Scheduled"; LOG_DELIVERED -> "Delivered"; LOG_DISMISSED -> "Dismissed"; LOG_ACTED -> "Answered"; LOG_MISSED -> "Missed"
    LOG_BLOCKED -> "Blocked"; LOG_HELD -> "Kept for the summary"; LOG_SKIPPED -> "Left out"; else -> s
}

/** Settings > Notifications > Notification centre: what is coming, what happened, and what could get in the way. The caller provides the scrolling column. */
@Composable
fun ReminderDiagnostics() {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope(); val c = AppTheme.colors; val gate = rememberNotifGate()
    val dao = AppDatabase.get(ctx).reminders()
    val log by dao.observeLog().collectAsState(initial = emptyList())
    val rows by dao.observeAll().collectAsState(initial = emptyList())
    val found = onResumeValue { checks(ctx) }
    val waiting by produceState(emptyList<Waiting>(), rows, log.size, found) {
        value = kotlinx.coroutines.withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis(); val quiet = Prefs.quiet(ctx)
            rows.filter { it.firedAt == null && it.enabled }.sortedBy { it.fireAt }.take(30).map { waitingText(ctx, it, now, quiet) }
        }
    }
    val recent = log.filter { it.state != LOG_SCHEDULED }
    fun test(delay: Long) { if (!gate.allowed) gate.request(); scope.launch(Dispatchers.IO) { testReminder(ctx, delay) } }
    @Composable fun Heading(text: String) = Text(text, style = MaterialTheme.typography.titleMedium, color = c.textPrimary)

    Heading("Upcoming (${waiting.size})")
    if (waiting.isEmpty()) Text("No reminders are waiting.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
    else SettingsGroup { waiting.forEachIndexed { i, w -> if (i > 0) SettingsDivider(); Line(w.title, w.text, if (w.bad) AppIcons.Error else AppIcons.Schedule, if (w.bad) "Problem" else null, if (w.bad) c.error else c.textSecondary) } }

    Heading("Recent")
    if (recent.isNotEmpty()) {
        val week = recent.filter { it.at > System.currentTimeMillis() - 7 * 86_400_000L }.groupingBy { it.state }.eachCount()
        Text("Last 7 days: " + listOf(LOG_DELIVERED, LOG_ACTED, LOG_DISMISSED, LOG_MISSED, LOG_BLOCKED).filter { (week[it] ?: 0) > 0 }.joinToString(" · ") { "${week[it]} ${stateName(it).lowercase()}" }.ifEmpty { "nothing yet" },
            style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
    }
    if (recent.isEmpty()) Text("Nothing yet.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
    else SettingsGroup {
        recent.take(30).forEachIndexed { i, l ->
            if (i > 0) SettingsDivider()
            val bad = l.state == LOG_MISSED || l.state == LOG_BLOCKED
            Line(l.title, "${stateName(l.state)} · ${whenText(l.at)}" + (l.detail?.let { "\n$it" } ?: ""),
                if (bad) AppIcons.Error else AppIcons.CheckCircle, if (bad) "Problem" else null, if (bad) c.error else c.textSecondary)
        }
    }

    Heading("Diagnostics")
    SettingsGroup {
        Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text("Test reminder", style = MaterialTheme.typography.bodyLarge, color = c.textPrimary)
            Text("It takes the same path as a real one. For the best test, choose 1 minute and lock the phone.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Button(onClick = { test(60_000) }) { Text("In 1 minute") }
                OutlinedButton(onClick = { test(0) }) { Text("Now") }
            }
            log.firstOrNull { it.reminderId == TEST_ID }?.let {
                Text("Last test: ${stateName(it.state).lowercase()}, ${whenText(if (it.state == LOG_SCHEDULED) it.dueAt else it.at)}" + (it.detail?.let { d -> ". $d" } ?: ""), style = MaterialTheme.typography.bodySmall, color = c.textPrimary)
            }
        }
    }
    SettingsGroup {
        found.forEachIndexed { i, k ->
            if (i > 0) SettingsDivider()
            Line(k.title, k.text, when (k.health) { Health.Good -> AppIcons.CheckCircle; Health.Note -> AppIcons.Info; Health.Bad -> AppIcons.Error },
                when (k.health) { Health.Good -> "OK"; Health.Note -> "Note"; Health.Bad -> "Problem" }, when (k.health) { Health.Good -> c.success; Health.Note -> c.textSecondary; Health.Bad -> c.error }) {
                k.fix?.takeIf { k.health != Health.Good || k.fixLabel != "Fix" }?.let { TextButton(onClick = it) { Text(k.fixLabel) } }
            }
        }
    }
}

@Composable
private fun Line(title: String, text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, iconLabel: String?, tint: androidx.compose.ui.graphics.Color, action: @Composable () -> Unit = {}) =
    Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.md), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
        Icon(icon, iconLabel, Modifier.size(20.dp), tint = tint)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = AppTheme.colors.textPrimary)
            Text(text, style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.textSecondary)
        }
        action()
    }
