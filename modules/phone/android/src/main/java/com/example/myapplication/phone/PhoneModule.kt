package com.example.myapplication.phone

import android.content.Context
import android.net.Uri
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
        Constant("sharedFolder") { Uri.fromFile(ctx.filesDir).toString() }
        AsyncFunction("plan") { _: String -> }
        AsyncFunction("showToday") { _: String -> }
    }
}
