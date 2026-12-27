package com.example.myapplication.widgets

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import androidx.glance.GlanceId
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.updateAll
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.data.MoodEntryEntity
import com.example.myapplication.data.WorkoutSessionEntity
import com.example.myapplication.events.isoDay
import com.example.myapplication.mood.minuteOfDay
import com.example.myapplication.mood.saveMood
import com.example.myapplication.mood.slotNow
import com.example.myapplication.profile.Prefs
import com.example.myapplication.todo.setTodoDone
import com.example.myapplication.workout.STATUS_DONE
import com.example.myapplication.workout.STATUS_SKIPPED
import com.example.myapplication.workout.deleteSession
import com.example.myapplication.workout.saveSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import java.util.concurrent.TimeUnit

// ---------------------------------------------------------------- keeping widgets current

internal val widgetChanges = MutableStateFlow(0)
private const val CLOCK = "widget-clock"
private val LIVE = listOf(TodayWidgetReceiver::class.java, MoodWidgetReceiver::class.java, WorkoutWidgetReceiver::class.java, CaptureWidgetReceiver::class.java)

private fun anyPlaced(ctx: Context): Boolean {
    val m: AppWidgetManager? = AppWidgetManager.getInstance(ctx) // null on devices without widgets
    return m != null && LIVE.any { m.getAppWidgetIds(ComponentName(ctx, it)).isNotEmpty() }
}

/** Redraws the widgets. Called after every change to what they show; does nothing when none is on the home screen. */
suspend fun refreshWidgets(ctx: Context, fromClock: Boolean = false) {
    if (!anyPlaced(ctx)) return
    widgetChanges.update { it + 1 }
    TodayWidget().updateAll(ctx); MoodWidget().updateAll(ctx); WorkoutWidget().updateAll(ctx); CaptureWidget().updateAll(ctx)
    val now = System.currentTimeMillis()
    scheduleWidgetClock(ctx, AppDatabase.get(ctx).todos().all().any { justTicked(it, now) }, fromClock, nextRhythmChange(ctx, now))
}

/** One queued job for the next moment the widgets change by themselves (a new day, greeting or check-in), instead of polling. */
fun scheduleWidgetClock(ctx: Context, ticked: Boolean, fromClock: Boolean = false, rhythmAt: Long? = null) {
    val now = System.currentTimeMillis()
    val at = nextWidgetChange(now, ticked).let { if (rhythmAt != null && rhythmAt > now) minOf(it, rhythmAt) else it }
    val req = OneTimeWorkRequestBuilder<WidgetClockWorker>().setInitialDelay(at - now, TimeUnit.MILLISECONDS).build()
    // from inside the job itself, REPLACE would cancel the job that is running
    WorkManager.getInstance(ctx).enqueueUniqueWork(CLOCK, if (fromClock) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.REPLACE, req)
}

class WidgetClockWorker(private val ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result { refreshWidgets(ctx, fromClock = true); return Result.success() }
}

/** Android 15+ draws the picker previews from the widgets themselves. Once per install or update: the system limits how often this may run. */
suspend fun publishWidgetPreviews(ctx: Context) {
    if (Build.VERSION.SDK_INT < 35) return
    val prefs = ctx.getSharedPreferences("app", Context.MODE_PRIVATE); val version = ctx.packageManager.getPackageInfo(ctx.packageName, 0).lastUpdateTime
    if (prefs.getLong("widget_previews", 0) == version) return
    val m = GlanceAppWidgetManager(ctx)
    val results = listOf(TodayWidgetReceiver::class, CaptureWidgetReceiver::class, MoodWidgetReceiver::class, WorkoutWidgetReceiver::class).map { m.setWidgetPreviews(it) }
    if (results.all { it == GlanceAppWidgetManager.SET_WIDGET_PREVIEWS_RESULT_SUCCESS }) prefs.edit().putLong("widget_previews", version).apply()
}

// ---------------------------------------------------------------- taps

private val ID = ActionParameters.Key<String>("id")
private val ON = ActionParameters.Key<Boolean>("on")
private val LEVEL = ActionParameters.Key<Int>("level")
internal val taps = Mutex() // a double tap must not log twice, here or on a notification

internal fun tick(id: String, done: Boolean): Action = actionRunCallback<TickTask>(actionParametersOf(ID to id, ON to done))
internal fun pick(what: String, level: Int): Action = actionRunCallback<PickMood>(actionParametersOf(ID to what, LEVEL to level))
internal fun workout(what: String): Action = actionRunCallback<WorkoutTap>(actionParametersOf(ID to what))

// setTodoDone, saveMood, saveSession and deleteSession refresh the widgets themselves, whoever calls them.

class TickTask : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) = setTodoDone(context, parameters[ID]!!, parameters[ON]!!)
}

/** Remembers the first of the two answers; saves once both are there. */
class PickMood : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) = taps.withLock {
        val now = System.currentTimeMillis(); val date = isoDay(now); val slot = slotNow(now)
        if (AppDatabase.get(context).moods().get(date, slot) != null) { refreshWidgets(context); return@withLock } // checked in meanwhile: never overwrite it
        var (mood, energy) = Prefs.pendingMood(context, slot, date)
        if (parameters[ID] == "Mood") mood = parameters[LEVEL]!! else energy = parameters[LEVEL]!!
        if (mood > 0 && energy > 0) { Prefs.clearPendingMood(context); saveMood(context, MoodEntryEntity(date, slot, mood, energy, null, now, now)) }
        else { Prefs.setPendingMood(context, slot, date, mood, energy); refreshWidgets(context) }
    }
}

class WorkoutTap : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) = taps.withLock {
        val now = System.currentTimeMillis(); val today = isoDay(now); val dao = AppDatabase.get(context).workouts()
        val running = runningSince(Prefs.workoutStartedAt(context), dao.sessions(), now)
        suspend fun log(s: WorkoutSessionEntity) { Prefs.setWidgetSession(context, s.id); saveSession(context, s) }
        when (parameters[ID]) {
            "start" -> { if (running == null) Prefs.setWorkoutStartedAt(context, now); refreshWidgets(context) }
            "cancel" -> { Prefs.setWorkoutStartedAt(context, 0); refreshWidgets(context) }
            "complete" -> if (running == null) refreshWidgets(context) else {
                log(WorkoutSessionEntity(UUID.randomUUID().toString(), isoDay(running), STATUS_DONE, null, workoutMinutes(running, Prefs.workoutClock(context, now)), minuteOfDay(running), null, now))
                Prefs.setWorkoutStartedAt(context, 0)
            }
            "skip" -> if (dao.statusesOn(today).isNotEmpty()) refreshWidgets(context) else log(WorkoutSessionEntity(UUID.randomUUID().toString(), today, STATUS_SKIPPED, null, null, null, null, now))
            "undo" -> deleteSession(context, Prefs.widgetSession(context))
        }
    }
}
