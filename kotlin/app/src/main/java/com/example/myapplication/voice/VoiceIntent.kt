package com.example.myapplication.voice

import com.example.myapplication.events.isoDay
import com.example.myapplication.todo.PRIORITY_HIGH
import com.example.myapplication.todo.PRIORITY_LOW
import com.example.myapplication.todo.PRIORITY_MEDIUM
import com.example.myapplication.todo.PRIORITY_NONE
import com.example.myapplication.workout.STATUS_DONE
import com.example.myapplication.workout.STATUS_SKIPPED
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone

/** A due moment. For a date with no time, [at] is local midnight and [hasTime] is false (the same convention as TodoEntity.dueAt). */
class Due(val at: Long, val hasTime: Boolean)

/** What the user asked for, read from the words alone. Nothing here touches the database. */
sealed interface Command {
    class AddTask(val title: String, val due: Due?, val priority: Int, val remind: Boolean) : Command
    class Complete(val target: String) : Command
    class Reschedule(val target: String, val due: Due?) : Command
    class LogWorkout(val status: String, val date: String) : Command
    data object Focus : Command
    /** [what]: tasks, workout, learning, events, morning, evening or checkins (both). */
    class SetReminders(val what: String, val on: Boolean) : Command
    /** Times in minutes after midnight; null keeps the ones set. */
    class SetQuiet(val on: Boolean, val start: Int? = null, val end: Int? = null) : Command
    class SetSnooze(val minutes: Int) : Command
    class SetLevel(val level: String) : Command
    data object Upcoming : Command
    class Unknown(val text: String) : Command
}

private val IC = RegexOption.IGNORE_CASE
private const val MORNING = 9 * 60
private const val AFTERNOON = 14 * 60
private const val EVENING = 18 * 60
private const val TONIGHT = 20 * 60
private const val NIGHT = 21 * 60

private val NUMBER_WORDS = mapOf("a" to 1, "an" to 1, "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10)
private val WEEKDAYS = mapOf("monday" to 1, "tuesday" to 2, "tues" to 2, "wednesday" to 3, "thursday" to 4, "thurs" to 4, "friday" to 5, "saturday" to 6, "sunday" to 7)
private val MONTHS = listOf("january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december")

private val PRIORITY_HIGH_RE = Regex("""\b(?:urgent(?:ly)?|asap|top priority|high[- ]priority|very important|important)\b""", IC)
private val PRIORITY_MED_RE = Regex("""\b(?:medium|normal)[- ]priority\b""", IC)
private val PRIORITY_LOW_RE = Regex("""\b(?:low[- ]priority|not urgent|no rush|whenever)\b""", IC)
private val RELATIVE_RE = Regex("""\bin (\d+|an?|one|two|three|four|five|six|seven|eight|nine|ten) (minute|min|hour|hr|day|week)s?\b""", IC)
private val MONTH_DAY_RE = Regex("""\b(?:on |by |before )?(${MONTHS.joinToString("|") { it.take(3) + "[a-z]*" }})\.? (\d{1,2})(?:st|nd|rd|th)?\b""", IC)
private val DAY_MONTH_RE = Regex("""\b(?:on |by |before )?(\d{1,2})(?:st|nd|rd|th)?(?: of)? (${MONTHS.joinToString("|") { it.take(3) + "[a-z]*" }})\b""", IC)
private val WEEKDAY_RE = Regex("""\b(?:(next|this|on|by|before|until) )?(${WEEKDAYS.keys.joinToString("|")})\b""", IC)
private val DAYWORD_RE = Regex("""\b(?:(?:by|on|for|before) )?(day after tomorrow|tomorrow|today|this weekend|the weekend|next week)\b""", IC)
private val PART_RE = Regex("""\b(?:this |in the |on the |at )?(morning|afternoon|evening|tonight|night|noon|midday|midnight)\b""", IC)
private val CLOCK_AMPM_RE = Regex("""\b(?:at |by |around )?(\d{1,2})(?::(\d{2}))?\s?([ap])\.?m\.?\b""", IC)
private val CLOCK_24_RE = Regex("""\b(?:at |by |around )?([01]?\d|2[0-3]):([0-5]\d)\b""", IC)
private val CLOCK_AT_RE = Regex("""\bat (\d{1,2})(?::(\d{2}))?\b(?!\s?(?:st|nd|rd|th))""", IC)
private val TRAILING_FILLER = Regex("""(?:\s+(?:by|on|at|for|before|until|due|this|next|in|around|to))+\s*$""", IC)

/** Words and numbers read out of a sentence once its date, time and priority phrases are taken away. */
class Extracted(val text: String, val due: Due?, val priority: Int)

private fun cal(zone: TimeZone, ms: Long) = GregorianCalendar(zone).apply { timeInMillis = ms }
private fun midnight(zone: TimeZone, ms: Long, plusDays: Int = 0) = cal(zone, ms).apply { set(11, 0); set(12, 0); set(13, 0); set(14, 0); add(5, plusDays) }.timeInMillis
private fun dow(zone: TimeZone, ms: Long) = (cal(zone, ms).get(7) + 5) % 7 + 1

/**
 * Pulls priority, date and time out of [input] and returns what is left. Dates: today, tomorrow, weekdays ("next friday" is Friday of next
 * week), "in 3 days", "next week", "this weekend", month and day. Times: "5pm", "17:30", "at 5" (1-6 read as pm, 7-11 as am), and parts of
 * the day (morning 9:00, afternoon 14:00, evening 18:00, tonight 20:00). A time with no date means today, or tomorrow if it has passed.
 */
fun extractWhen(input: String, now: Long, zone: TimeZone = TimeZone.getDefault()): Extracted {
    var s = input
    fun take(re: Regex): MatchResult? = re.find(s)?.also { s = s.removeRange(it.range) }

    var priority = PRIORITY_NONE
    take(PRIORITY_LOW_RE)?.let { priority = PRIORITY_LOW }
    take(PRIORITY_MED_RE)?.let { priority = PRIORITY_MEDIUM }
    take(PRIORITY_HIGH_RE)?.let { priority = PRIORITY_HIGH }

    var dayMs: Long? = null; var minutes: Int? = null; var exact: Long? = null
    val today = midnight(zone, now)
    take(RELATIVE_RE)?.let { m ->
        val n = m.groupValues[1].toIntOrNull() ?: NUMBER_WORDS[m.groupValues[1].lowercase()] ?: 1
        when (m.groupValues[2].lowercase()) {
            "minute", "min" -> exact = now + n * 60_000L
            "hour", "hr" -> exact = now + n * 3_600_000L
            "day" -> dayMs = midnight(zone, now, n)
            else -> dayMs = midnight(zone, now, 7 * n)
        }
    }
    if (exact == null) {
        take(MONTH_DAY_RE)?.let { m -> dayMs = monthDay(m.groupValues[1], m.groupValues[2].toInt(), now, zone) }
        if (dayMs == null) take(DAY_MONTH_RE)?.let { m -> dayMs = monthDay(m.groupValues[2], m.groupValues[1].toInt(), now, zone) }
        if (dayMs == null) take(WEEKDAY_RE)?.let { m ->
            val target = WEEKDAYS.getValue(m.groupValues[2].lowercase()); val here = dow(zone, now)
            val delta = if (m.groupValues[1].equals("next", true)) 7 - here + target else (target - here + 7) % 7
            dayMs = midnight(zone, now, delta)
        }
        if (dayMs == null) take(DAYWORD_RE)?.let { m ->
            val here = dow(zone, now)
            dayMs = when (m.groupValues[1].lowercase()) {
                "tomorrow" -> midnight(zone, now, 1); "day after tomorrow" -> midnight(zone, now, 2); "today" -> today
                "next week" -> midnight(zone, now, 8 - here); else -> midnight(zone, now, (6 - here + 7) % 7)
            }
        }
        take(PART_RE)?.let { m ->
            when (m.groupValues[1].lowercase()) {
                "morning" -> minutes = MORNING; "afternoon" -> minutes = AFTERNOON; "evening" -> minutes = EVENING
                "noon", "midday" -> minutes = 12 * 60; "midnight" -> minutes = 0
                "tonight" -> { minutes = TONIGHT; if (dayMs == null) dayMs = today }
                else -> minutes = NIGHT
            }
        }
        val clock = take(CLOCK_AMPM_RE)?.let { m ->
            val h = m.groupValues[1].toInt(); val pm = m.groupValues[3].equals("p", true)
            if (h in 1..12) (h % 12 + if (pm) 12 else 0) * 60 + (m.groupValues[2].toIntOrNull() ?: 0) else null
        } ?: take(CLOCK_24_RE)?.let { m -> m.groupValues[1].toInt() * 60 + m.groupValues[2].toInt()
        } ?: take(CLOCK_AT_RE)?.let { m ->
            val h = m.groupValues[1].toInt(); val min = m.groupValues[2].toIntOrNull() ?: 0
            when { h in 13..23 -> h * 60 + min; h == 12 -> 12 * 60 + min; h in 1..6 -> (h + 12) * 60 + min; h in 7..11 -> h * 60 + min; else -> null }
        }
        if (clock != null && clock < 24 * 60) minutes = clock
    }

    val due: Due? = when {
        exact != null -> Due(exact!!, true)
        dayMs == null && minutes == null -> null
        dayMs == null -> { val t = today + minutes!! * 60_000L; Due(if (t > now) t else midnight(zone, now, 1) + minutes!! * 60_000L, true) }
        minutes == null -> Due(dayMs!!, false)
        else -> Due(cal(zone, dayMs!!).apply { set(11, minutes!! / 60); set(12, minutes!! % 60) }.timeInMillis, true)
    }
    return Extracted(s.replace(Regex("\\s+"), " ").trim().replace(TRAILING_FILLER, "").trim(' ', ',', '.'), due, priority)
}

private fun monthDay(monthWord: String, day: Int, now: Long, zone: TimeZone): Long? {
    val m = MONTHS.indexOfFirst { it.startsWith(monthWord.take(3).lowercase()) }.takeIf { it >= 0 } ?: return null
    if (day !in 1..31) return null
    val year = cal(zone, now).get(1)
    val this1 = GregorianCalendar(zone).apply { clear(); set(year, m, day) }.timeInMillis
    return if (this1 >= midnight(zone, now)) this1 else GregorianCalendar(zone).apply { clear(); set(year + 1, m, day) }.timeInMillis
}

private fun cleanTitle(raw: String): String? {
    // "add an urgent task to X": once "urgent" is taken out, "task to" is left in front of the real title
    var t = raw.trim().replace(Regex("^(?:(?:a|an|the)\\s+)?(?:new\\s+)?(?:task|to-?do|todo|reminder)\\s*(?:to|for|that|called|named|:)\\s+", IC), "").trim()
    t = t.replace(Regex("^(?:to|that|about|for me to|me to)\\s+", IC), "").trim()
    t = t.replace(Regex("\\s+(?:to|on|in|onto) (?:my |the )?(?:to-?do|task|tasks|todo)s?(?: list)?$", IC), "").trim(' ', ',', '.', '!', '?', ':')
    if (t.isBlank()) return null
    return t.replaceFirstChar { it.titlecase(Locale.getDefault()) }.take(200)
}

private val WORKOUT = """(?:work ?out|exercise|training|gym|yoga|run)"""
private val FOCUS_RES = listOf(
    Regex("""\bwhat (?:should|do|can|shall) i (?:focus|work|do|prioriti[sz]e)\b""", IC),
    Regex("""\bwhat(?:'s| is) (?:due|on my|next|my (?:plan|agenda|priorit\w*|day))\b""", IC),
    Regex("""\bwhat do i have (?:to do |due )?(?:today|now|next)?\b""", IC),
    Regex("""\b(?:show|tell|give) me (?:my )?(?:tasks|plan|agenda|priorities|day)\b""", IC),
)
private val SKIP_WORKOUT = Regex("""\b(?:skipped|missed|didn't (?:do|get to)|did not (?:do|get to)|couldn't (?:do|make it to)|won't do)\b.*\b$WORKOUT\b""", IC)
private val DONE_WORKOUT = Regex("""\b(?:completed|finished|did|done|had|logged|log)\b\s+(?:my |the |a |an |today's |our )?(?:\w+\s+){0,2}?$WORKOUT\b""", IC)
private val RESCHEDULE = Regex("""^(?:please )?(?:move|reschedule|push|postpone|delay|shift|change)\s+(.+?)\s+(?:to|until|till|for|by|back to)\s+(.+)$""", IC)
private val COMPLETE_MARK = Regex("""^(?:please )?mark\s+(.+?)\s+(?:as\s+)?(?:done|complete|completed|finished)$""", IC)
private val COMPLETE = Regex("""^(?:please )?(?:i(?:'m| am| have|'ve)? )?(?:just )?(?:completed|complete|finished|finish|done with|tick off|check off|cross off)\s+(.+)$""", IC)
private val REMIND = Regex("""^(?:please )?(?:remind me|set (?:a )?reminder|reminder)\s*(?:to|about|that|for)?\s*(.+)$""", IC)
private val ADD = Regex("""^(?:please )?(?:(?:can|could) you )?(?:add|create|make|new|put|note|write down)\s+(?:a |an |the )?(?:new )?(?:task|to-?do|todo|reminder)?\s*(?:to|for|that|called|named|:)?\s*(.+)$""", IC)
private val NEED_TO = Regex("""^(?:i (?:need|have|got) to|don't forget to|do not forget to|i should|i must)\s+(.+)$""", IC)

private const val NOUN = """(?:reminders?|notifications?|alerts?|check-?ins?)"""
private val TURN_FIRST = Regex("""^(?:please )?(?:turn|switch) (on|off) (?:my |the |all )?(.*?)\s*($NOUN)$""", IC)
private val TURN_LAST = Regex("""^(?:please )?(?:turn|switch) (?:my |the )?(.*?)\s*($NOUN) (on|off)$""", IC)
private val STOP = Regex("""^(?:please )?(stop|pause|mute|disable|no more|resume|enable|unmute|restart|start) (?:my |the |all |sending )?(.*?)\s*($NOUN)$""", IC)
private val QUIET_SET = Regex("""^(?:please )?(?:set |change |make )?(?:my |the )?quiet hours? (?:to |from |between )?(.+?) (?:to|until|till|and|-) (.+)$""", IC)
private val QUIET_ONOFF = Regex("""^(?:please )?(?:(?:turn|switch) (on|off) (?:my |the )?quiet hours?|(?:my |the )?quiet hours? (on|off)|(start|stop|end|cancel|disable|enable) (?:my |the )?quiet hours?)$""", IC)
private val SNOOZE_SET = Regex("""^(?:please )?(?:set |change |make )?(?:the |my )?snooze(?: time| length| duration)? (?:to |for |at )?(\d+|an?|one|two|three|ten|fifteen|thirty) ?(minutes?|mins?|hours?|hrs?)$""", IC)
private val LEVEL_A = Regex("""^(?:please )?(?:set |change |switch )?(?:my |the )?(?:notifications?|reminders?) (?:to |level to )?(all|everything|fewer|less|balanced|essential|important)(?: only| ones)?$""", IC)
private val LEVEL_B = Regex("""^(?:please )?(?:only )?(?:show |send |give )?(?:me )?(?:only )?(all|fewer|less|essential|important(?: only)?) ($NOUN)(?: only)?$""", IC)
private val UPCOMING_RES = listOf(
    Regex("""\b(?:what|which) (?:are )?(?:my )?(?:upcoming |next )?reminders\b""", IC),
    Regex("""\bwhat reminders\b""", IC),
    Regex("""\b(?:show|list|tell|read)(?: me)? (?:my |the )?(?:upcoming |next )?(?:reminders|notifications)\b""", IC),
    Regex("""\bwhat(?:'s| is) (?:my )?next reminder\b""", IC),
    Regex("""\b(?:open )?(?:the )?notification cent(?:re|er)\b""", IC),
)
private val SMALL_NUMBERS = NUMBER_WORDS + mapOf("fifteen" to 15, "thirty" to 30)

/** "tasks", "morning check-in", "mood" ... to a key for SetReminders, or null. */
private fun reminderKind(words: String, noun: String): String? {
    val w = (words + " " + noun).lowercase()
    return when {
        Regex("""\bmorning\b""").containsMatchIn(w) -> "morning"
        Regex("""\b(?:evening|night)\b""").containsMatchIn(w) -> "evening"
        Regex("""\b(?:task|to-?do)""").containsMatchIn(w) -> "tasks"
        Regex("""\b(?:workout|exercise|gym|training)""").containsMatchIn(w) -> "workout"
        Regex("""\b(?:learning|study|reading)""").containsMatchIn(w) -> "learning"
        Regex("""\bevents?\b""").containsMatchIn(w) -> "events"
        Regex("""\b(?:mood|check-?in)""").containsMatchIn(w) -> "checkins"
        else -> null
    }
}

/** "10pm", "10:30 pm", "22:00", "7", "noon" to minutes after midnight. A bare hour is read as given (7 = 7:00). */
fun clockMinutes(s: String): Int? {
    val t = s.trim().lowercase().removePrefix("at ").trim()
    if (t == "noon" || t == "midday") return 12 * 60
    if (t == "midnight") return 0
    val m = Regex("""^(\d{1,2})(?::(\d{2}))?\s*([ap])?\.?\s*m?\.?$""").find(t) ?: return null
    var h = m.groupValues[1].toInt(); val min = m.groupValues[2].ifEmpty { "0" }.toInt()
    if (min > 59 || h > 23) return null
    when (m.groupValues[3]) { "p" -> { if (h > 12) return null; if (h < 12) h += 12 }; "a" -> { if (h > 12) return null; if (h == 12) h = 0 } }
    return h * 60 + min
}

/** Notification settings said in words. Anchored at the start, so "remind me to turn off the oven" stays a task. */
private fun settingCommand(s: String): Command? {
    TURN_FIRST.find(s)?.let { m -> return reminderKind(m.groupValues[2], m.groupValues[3])?.let { Command.SetReminders(it, m.groupValues[1].lowercase() == "on") } }
    TURN_LAST.find(s)?.let { m -> return reminderKind(m.groupValues[1], m.groupValues[2])?.let { Command.SetReminders(it, m.groupValues[3].lowercase() == "on") } }
    QUIET_ONOFF.find(s)?.let { m ->
        val word = (m.groupValues[1] + m.groupValues[2] + m.groupValues[3]).lowercase()
        return Command.SetQuiet(word == "on" || word == "start" || word == "enable")
    }
    QUIET_SET.find(s)?.let { m -> val a = clockMinutes(m.groupValues[1]); val b = clockMinutes(m.groupValues[2]); return if (a != null && b != null) Command.SetQuiet(true, a, b) else null }
    STOP.find(s)?.let { m -> return reminderKind(m.groupValues[2], m.groupValues[3])?.let { Command.SetReminders(it, m.groupValues[1].lowercase() in setOf("resume", "enable", "unmute", "restart", "start")) } }
    SNOOZE_SET.find(s)?.let { m ->
        val n = m.groupValues[1].toIntOrNull() ?: SMALL_NUMBERS[m.groupValues[1].lowercase()] ?: return null
        return Command.SetSnooze(if (m.groupValues[2].lowercase().startsWith("h")) n * 60 else n)
    }
    (LEVEL_A.find(s) ?: LEVEL_B.find(s))?.let { m ->
        return Command.SetLevel(when (m.groupValues[1].lowercase().removeSuffix(" only")) { "all", "everything" -> "all"; "fewer", "less", "balanced" -> "fewer"; else -> "essential" })
    }
    return null
}

/** Reads one spoken or typed sentence (English). Unknown means "I did not understand", never a guess. */
fun parseCommand(text: String, now: Long, zone: TimeZone = TimeZone.getDefault()): Command {
    val s = text.trim().trimEnd('.', '!', '?', ' ').replace(Regex("\\s+"), " ")
    if (s.isEmpty()) return Command.Unknown(text)
    if (UPCOMING_RES.any { it.containsMatchIn(s) }) return Command.Upcoming
    settingCommand(s)?.let { return it }
    if (FOCUS_RES.any { it.containsMatchIn(s) }) return Command.Focus
    val dateWord = if (Regex("""\byesterday\b""", IC).containsMatchIn(s)) isoDay(midnight(zone, now, -1), zone) else isoDay(now, zone)
    if (SKIP_WORKOUT.containsMatchIn(s)) return Command.LogWorkout(STATUS_SKIPPED, dateWord)
    if (DONE_WORKOUT.containsMatchIn(s) && !REMIND.containsMatchIn(s)) return Command.LogWorkout(STATUS_DONE, dateWord)
    RESCHEDULE.find(s)?.let { m -> return Command.Reschedule(m.groupValues[1], extractWhen(m.groupValues[2], now, zone).due) }
    (COMPLETE_MARK.find(s) ?: COMPLETE.find(s))?.let { m -> return Command.Complete(m.groupValues[1]) }
    REMIND.find(s)?.let { m -> return task(m.groupValues[1], now, zone, remind = true) ?: Command.Unknown(text) }
    ADD.find(s)?.let { m -> return task(m.groupValues[1], now, zone, remind = false) ?: Command.Unknown(text) }
    NEED_TO.find(s)?.let { m -> return task(m.groupValues[1], now, zone, remind = false) ?: Command.Unknown(text) }
    return Command.Unknown(text)
}

private fun task(rest: String, now: Long, zone: TimeZone, remind: Boolean): Command.AddTask? {
    val x = extractWhen(rest, now, zone)
    return cleanTitle(x.text)?.let { Command.AddTask(it, x.due, x.priority, remind) }
}
