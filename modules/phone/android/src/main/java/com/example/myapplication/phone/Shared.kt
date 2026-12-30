package com.example.myapplication.phone

import android.content.Context
import com.example.myapplication.reminders.Planned
import com.example.myapplication.widgets.Moment
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID

/**
 * What notifications and widgets pass to the app. They work while React Native isn't running, and only TypeScript opens the
 * database, so a tap waits here as one small file until myPal runs. Same files as in Swift (Shared.swift).
 */
internal object Shared {
    /** Set while React Native runs. */
    var onTap: (() -> Unit)? = null

    fun folder(ctx: Context) = File(ctx.filesDir, "pal")

    /** Empty if myPal hasn't run yet. */
    fun read(ctx: Context, name: String): List<JSONObject> =
        try { objects(File(folder(ctx), name).readText()) } catch (_: IOException) { emptyList() } catch (_: JSONException) { emptyList() }

    fun objects(json: String): List<JSONObject> = JSONArray(json).let { list -> List(list.length()) { list.getJSONObject(it) } }

    /** Renamed only once it is complete, so nobody ever reads half a file. */
    fun write(ctx: Context, name: String, text: String) {
        val file = File(folder(ctx), name); val part = File(file.path + ".part")
        file.parentFile!!.mkdirs()
        FileOutputStream(part).use { it.write(text.toByteArray()); it.fd.sync() }
        if (!part.renameTo(file)) throw IOException("Could not save $name")
    }

    /** One file per tap. Names sort by time. */
    fun leave(ctx: Context, tap: JSONObject) {
        val now = System.currentTimeMillis()
        write(ctx, "taps/$now-${UUID.randomUUID()}.json", tap.put("at", now).toString())
    }

    /** Ticks a task or takes the tick back, from a notification or a widget. Shown at once; the database follows when myPal runs. */
    @Synchronized
    fun setDone(ctx: Context, task: String, done: Boolean) {
        leave(ctx, JSONObject().put("type", "done").put("id", task).put("done", done))
        Planned.setDone(ctx, task, done)
        Moment.tick(ctx, task, done)
        onTap?.invoke()
    }
}
