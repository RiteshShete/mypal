package com.example.myapplication.profile

import android.content.Context
import com.example.myapplication.recommendations.MAX_TODAY
import com.example.myapplication.reminders.Quiet

/** User preferences, in the same "settings" SharedPreferences file as the theme. Small and synchronous, so no DataStore. */
object Prefs {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun name(ctx: Context) = sp(ctx).getString("profile_name", "") ?: ""
    fun setName(ctx: Context, v: String) = sp(ctx).edit().putString("profile_name", v.take(60)).apply()
    fun goal(ctx: Context) = sp(ctx).getString("profile_goal", "") ?: ""
    fun setGoal(ctx: Context, v: String) = sp(ctx).edit().putString("profile_goal", v.take(160)).apply()

    /** How many suggestions Today shows. */
    fun pickLimit(ctx: Context) = sp(ctx).getInt("pick_limit", MAX_TODAY).coerceIn(1, 5)

    /** The tasks chosen as today's three, as "date|id,id,id": a new day starts empty, so yesterday's choice never lingers. */
    fun priorities(ctx: Context, date: String): List<String> =
        (sp(ctx).getString("priorities", "") ?: "").split('|').takeIf { it.size == 2 && it[0] == date }?.get(1)?.split(',')?.filter { it.isNotEmpty() } ?: emptyList()
    fun setPriorities(ctx: Context, date: String, ids: List<String>) = sp(ctx).edit().putString("priorities", "$date|${ids.take(3).joinToString(",")}").apply()
    fun setPickLimit(ctx: Context, n: Int) = sp(ctx).edit().putInt("pick_limit", n.coerceIn(1, 5)).apply()

    /** Per notification channel ("events", "learning"); off means the reminder is consumed silently. */
    fun channelOn(ctx: Context, channel: String) = sp(ctx).getBoolean("notify_$channel", true)
    fun setChannelOn(ctx: Context, channel: String, on: Boolean) = sp(ctx).edit().putBoolean("notify_$channel", on).apply()

    // Workout reminder preferences: stored now, used when workouts exist. Days are a bitmask, Monday = bit 0.
    fun workoutOn(ctx: Context) = sp(ctx).getBoolean("workout_on", false)
    fun setWorkoutOn(ctx: Context, on: Boolean) = sp(ctx).edit().putBoolean("workout_on", on).apply()
    fun workoutDays(ctx: Context) = sp(ctx).getInt("workout_days", 0b0010101) // Mon, Wed, Fri
    fun setWorkoutDays(ctx: Context, mask: Int) = sp(ctx).edit().putInt("workout_days", mask and 0x7F).apply()
    fun workoutMinutes(ctx: Context) = sp(ctx).getInt("workout_minutes", 7 * 60) // minutes after midnight
    fun setWorkoutMinutes(ctx: Context, m: Int) = sp(ctx).edit().putInt("workout_minutes", m.coerceIn(0, 24 * 60 - 1)).apply()

    /** Workout reminders the user ignored before this moment are forgotten (set by "Resume"). */
    fun workoutIgnoreBefore(ctx: Context) = sp(ctx).getLong("workout_ignore_before", 0L)
    fun setWorkoutIgnoreBefore(ctx: Context, t: Long) = sp(ctx).edit().putLong("workout_ignore_before", t).apply()
    fun slotsSeeded(ctx: Context) = sp(ctx).getBoolean("workout_slots_seeded", false)
    fun setSlotsSeeded(ctx: Context) = sp(ctx).edit().putBoolean("workout_slots_seeded", true).apply()

    // Check-ins, per slot ("morning", "evening"). Off until the user turns them on.
    fun checkInOn(ctx: Context, slot: String) = sp(ctx).getBoolean("checkin_on_$slot", false)
    /** Turning a slot on (or resuming it) also forgets the check-ins ignored so far. */
    fun setCheckInOn(ctx: Context, slot: String, on: Boolean) = sp(ctx).edit().putBoolean("checkin_on_$slot", on).putLong("checkin_ignore_before_$slot", System.currentTimeMillis()).apply()
    fun checkInIgnoreBefore(ctx: Context, slot: String) = sp(ctx).getLong("checkin_ignore_before_$slot", 0L)
    fun checkInMinutes(ctx: Context, slot: String) = sp(ctx).getInt("checkin_minutes_$slot", if (slot == "morning") 8 * 60 else 20 * 60 + 30)
    fun setCheckInMinutes(ctx: Context, slot: String, m: Int) = sp(ctx).edit().putInt("checkin_minutes_$slot", m.coerceIn(0, 24 * 60 - 1)).apply()
    fun checkInCard(ctx: Context) = sp(ctx).getBoolean("checkin_card", true)
    fun setCheckInCard(ctx: Context, on: Boolean) = sp(ctx).edit().putBoolean("checkin_card", on).apply()

    // Home-screen widgets. A half-finished check-in belongs to one slot of one day and is ignored afterwards.
    fun pendingMood(ctx: Context, slot: String, date: String): Pair<Int, Int> {
        val p = (sp(ctx).getString("widget_mood", null) ?: "").split(':')
        return if (p.size == 4 && p[0] == slot && p[1] == date) (p[2].toIntOrNull() ?: 0) to (p[3].toIntOrNull() ?: 0) else 0 to 0
    }
    fun setPendingMood(ctx: Context, slot: String, date: String, mood: Int, energy: Int) = sp(ctx).edit().putString("widget_mood", "$slot:$date:$mood:$energy").apply()
    fun clearPendingMood(ctx: Context) = sp(ctx).edit().remove("widget_mood").apply()
    /** When the workout being timed began, 0 = none. */
    fun workoutStartedAt(ctx: Context) = sp(ctx).getLong("workout_started_at", 0L)
    fun setWorkoutStartedAt(ctx: Context, t: Long) = sp(ctx).edit().putLong("workout_started_at", t).remove("workout_paused_at").apply()
    /** When the timed workout was paused (a paused Life Rhythm activity), 0 = not paused. Its clock stands still from then. */
    fun workoutPausedAt(ctx: Context) = sp(ctx).getLong("workout_paused_at", 0L)
    fun setWorkoutPausedAt(ctx: Context, t: Long) = sp(ctx).edit().putLong("workout_paused_at", t).apply()
    /** The moment the workout timer reads: now, or when it was paused. */
    fun workoutClock(ctx: Context, now: Long) = workoutPausedAt(ctx).takeIf { it > 0 } ?: now
    /** The last day routines were put on the timeline: past days after it still need theirs. */
    fun routinesFilled(ctx: Context) = sp(ctx).getString("routines_filled", null)
    fun setRoutinesFilled(ctx: Context, d: String) = sp(ctx).edit().putString("routines_filled", d).apply()
    /** The last session a widget logged, the only one its Undo may delete. */
    fun widgetSession(ctx: Context) = sp(ctx).getString("widget_session", "") ?: ""
    fun setWidgetSession(ctx: Context, id: String) = sp(ctx).edit().putString("widget_session", id).apply()

    /** The time zone the stored task and reminder times were made for; a different one now means the phone moved. */
    fun lastZone(ctx: Context): String? = sp(ctx).getString("last_zone", null)
    @android.annotation.SuppressLint("ApplySharedPref") // must be on disk before anything else runs, or a restart would move the times twice
    fun setLastZone(ctx: Context, id: String) { sp(ctx).edit().putString("last_zone", id).commit() }

    fun quietOn(ctx: Context) = sp(ctx).getBoolean("quiet_on", true)
    fun setQuietOn(ctx: Context, on: Boolean) = sp(ctx).edit().putBoolean("quiet_on", on).apply()
    /** The chosen hours, whether or not they are switched on. */
    fun quietHours(ctx: Context) = Quiet(sp(ctx).getInt("quiet_start", 22 * 60), sp(ctx).getInt("quiet_end", 7 * 60))
    fun setQuietHours(ctx: Context, q: Quiet) = sp(ctx).edit().putInt("quiet_start", q.start).putInt("quiet_end", q.end).apply()
    fun quiet(ctx: Context): Quiet? = if (quietOn(ctx)) quietHours(ctx) else null

    /** How long "Snooze" and "Remind later" wait. */
    fun snoozeMinutes(ctx: Context) = sp(ctx).getInt("snooze_minutes", 60)
    fun setSnoozeMinutes(ctx: Context, m: Int) = sp(ctx).edit().putInt("snooze_minutes", m.coerceIn(5, 24 * 60)).apply()
    /** LEVEL_ALL, LEVEL_FEWER or LEVEL_ESSENTIAL (reminders/Reminders.kt). */
    fun level(ctx: Context) = sp(ctx).getString("notify_level", "all") ?: "all"
    fun setLevel(ctx: Context, level: String) = sp(ctx).edit().putString("notify_level", level).apply()
    /** When "Fewer" gathers the day's learning reminders into one notification, in minutes after midnight. */
    fun summaryMinutes(ctx: Context) = sp(ctx).getInt("summary_minutes", 18 * 60)
    fun setSummaryMinutes(ctx: Context, m: Int) = sp(ctx).edit().putInt("summary_minutes", m.coerceIn(0, 24 * 60 - 1)).apply()
    /** Off: a locked phone shows "myPal · Task reminder" only. The phone's own lock-screen setting can still hide more. */
    fun lockDetails(ctx: Context) = sp(ctx).getBoolean("lock_details", false)
    fun setLockDetails(ctx: Context, on: Boolean) = sp(ctx).edit().putBoolean("lock_details", on).apply()

    /** Minutes to get to an appointment, as last chosen in a plan. */
    fun travelMin(ctx: Context) = sp(ctx).getInt("travel_min", 30)
    fun setTravelMin(ctx: Context, m: Int) = sp(ctx).edit().putInt("travel_min", m).apply()

    fun suggestionHidden(ctx: Context, key: String, now: Long) = sp(ctx).getLong("suggest_hide_$key", 0L) > now
    fun hideSuggestion(ctx: Context, key: String, until: Long) = sp(ctx).edit().putLong("suggest_hide_$key", until).apply()

    /** A finding marked "Not true": not shown, not suggested from, not told to the model. */
    fun patternHidden(ctx: Context, key: String) = sp(ctx).getBoolean("pattern_hidden_$key", false)
    fun setPatternHidden(ctx: Context, key: String, hidden: Boolean) = sp(ctx).edit().putBoolean("pattern_hidden_$key", hidden).apply()
    /** The answer to a suggestion: accepted, rejected, or "later:<date>" for Not now; null if unanswered. */
    fun adviceState(ctx: Context, key: String): String? = sp(ctx).getString("advice_$key", null)
    fun setAdviceState(ctx: Context, key: String, state: String) = sp(ctx).edit().putString("advice_$key", state).apply()
    /** The day the user last asked for more rest (ISO). */
    fun restAsked(ctx: Context): String? = sp(ctx).getString("rest_asked", null)
    fun setRestAsked(ctx: Context, day: String) = sp(ctx).edit().putString("rest_asked", day).apply()
    /** Insight keys the user hid in the weekly review, per week (ISO Monday). */
    fun reviewHidden(ctx: Context, week: String): Set<String> = sp(ctx).getStringSet("review_hidden_$week", null).orEmpty()
    fun setReviewHidden(ctx: Context, week: String, keys: Set<String>) = sp(ctx).edit().putStringSet("review_hidden_$week", keys).apply()
    /** Drops dated answers (keys holding a day before [adviceBefore]) and hidden insights of weeks before [reviewBefore], so they don't pile up forever. */
    fun pruneOld(ctx: Context, adviceBefore: String, reviewBefore: String) {
        val stale = staleKeys(sp(ctx).all.keys, adviceBefore, reviewBefore); if (stale.isEmpty()) return
        sp(ctx).edit().apply { stale.forEach { remove(it) } }.apply()
    }
    private val DAY = Regex("""\d{4}-\d{2}-\d{2}""")
    /** Answers without a date ("Not for me" on a pattern, a routine or a plan name) are kept: they hold for good. */
    internal fun staleKeys(keys: Set<String>, adviceBefore: String, reviewBefore: String) = keys.filter { k ->
        when {
            k.startsWith("advice_") -> DAY.find(k)?.value?.let { it < adviceBefore } == true
            k.startsWith("review_hidden_") -> k.removePrefix("review_hidden_") < reviewBefore
            else -> false
        }
    }
    fun patternWeight(ctx: Context, key: String) = sp(ctx).getFloat("pattern_w_$key", 0.5f)
    fun nudgePattern(ctx: Context, key: String, helpful: Boolean) =
        sp(ctx).edit().putFloat("pattern_w_$key", com.example.myapplication.rhythm.nudged(patternWeight(ctx, key), helpful)).apply()
    fun resetPatternWeight(ctx: Context, key: String) = sp(ctx).edit().remove("pattern_w_$key").apply()

    fun devTools(ctx: Context) = sp(ctx).getBoolean("dev_tools", false)
    fun setDevTools(ctx: Context, on: Boolean) = sp(ctx).edit().putBoolean("dev_tools", on).apply()
}
