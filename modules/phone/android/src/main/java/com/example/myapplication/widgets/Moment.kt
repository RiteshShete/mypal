package com.example.myapplication.widgets

import android.content.Context
import com.example.myapplication.phone.Shared
import org.json.JSONArray
import org.json.JSONObject

private const val FILE = "today.json"
private const val TICK_STAYS = 2 * 60_000L // a ticked task stays in place this long, so a wrong tap can be undone

/**
 * What the Today widget shows from one moment (at) to the next (until). TypeScript works them out for the coming days, so the widget
 * is right at midnight without React Native running, and holds no rules of its own. Same fields in Swift (Moment.swift).
 */
internal class Moment(private val json: JSONObject) {
    class Row(private val json: JSONObject) {
        val id: String = json.getString("id")
        val title: String = json.getString("title")
        val meta: String = json.getString("meta")
        val late = json.getBoolean("late")
        val tickedAt = json.optLong("tickedAt") // 0: open
        val tickedOn: String = json.optString("tickedOn")

        fun tick(at: Long?, day: String?) { json.put("tickedAt", at).put("tickedOn", day) } // null takes it out again
    }

    val at = json.getLong("at")
    val until = json.getLong("until")
    val day: String = json.getString("day")
    val hello: String = json.getString("hello")
    val date: String = json.getString("date")
    private val rows = json.getJSONArray("tasks").let { list -> List(list.length()) { Row(list.getJSONObject(it)) } }

    val done = json.getInt("done") + rows.count { it.tickedOn == day }
    val total = json.getInt("total") - rows.count { it.tickedAt > 0 && it.tickedOn != day } // ticked on an earlier day: gone by now
    fun rows(now: Long) = rows.filter { it.tickedAt == 0L || now - it.tickedAt < TICK_STAYS }

    companion object {
        fun parse(json: String) = Shared.objects(json).map(::Moment)
        fun all(ctx: Context) = Shared.read(ctx, FILE).map(::Moment)
        /** null after the last planned day. */
        fun current(all: List<Moment>, now: Long) = all.firstOrNull { it.at <= now && now < it.until }

        /** When the widget next changes by itself. */
        fun next(all: List<Moment>, now: Long) = (all.flatMap { listOf(it.at, it.until) } + all.flatMap { it.rows }.filter { it.tickedAt > 0 }.map { it.tickedAt + TICK_STAYS }).filter { it > now }.minOrNull()

        fun ticked(all: List<Moment>, task: String, done: Boolean, now: Long): String {
            val today = current(all, now)?.day
            all.flatMap { it.rows }.filter { it.id == task }.forEach { it.tick(now.takeIf { done }, today.takeIf { done }) }
            return JSONArray(all.map { it.json }).toString()
        }

        fun tick(ctx: Context, task: String, done: Boolean) = show(ctx, ticked(all(ctx), task, done, System.currentTimeMillis()))

        fun show(ctx: Context, json: String) {
            synchronized(Shared) { Shared.write(ctx, FILE, json) }
            redraw(ctx)
        }
    }
}
