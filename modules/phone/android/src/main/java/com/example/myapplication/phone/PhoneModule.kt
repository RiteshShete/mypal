package com.example.myapplication.phone

import android.content.Context
import android.net.Uri
import com.example.myapplication.reminders.Planned
import com.example.myapplication.widgets.Moment
import expo.modules.kotlin.exception.Exceptions
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition

/** What TypeScript can ask of the phone. The Swift module has the same functions. */
class PhoneModule : Module() {
    private val ctx: Context get() = appContext.reactContext ?: throw Exceptions.ReactContextLost()

    override fun definition() = ModuleDefinition {
        Name("PalPhone")
        Events("tap")

        Constant("databaseFolder") { ctx.getDatabasePath("app.db").parent }
        Constant("sharedFolder") { Uri.fromFile(Shared.folder(ctx)).toString() }

        OnCreate { Shared.onTap = { sendEvent("tap") } }
        OnDestroy { Shared.onTap = null }

        AsyncFunction("plan") { json: String -> Planned.plan(ctx, json) }
        AsyncFunction("showToday") { json: String -> Moment.show(ctx, json) }
    }
}
