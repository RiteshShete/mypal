package com.example.myapplication.ui.theme

import android.content.Context

/** User's light/dark choice. Colours come from the fixed palette in Tokens.kt; System follows the phone. */
enum class ThemeMode {
    System, Light, Dark;

    fun isDark(systemDark: Boolean) = when (this) { System -> systemDark; Light -> false; Dark -> true }
    fun next() = entries[(ordinal + 1) % entries.size]

    fun save(ctx: Context) { ctx.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putString("theme", name).apply() }

    companion object {
        fun load(ctx: Context) = runCatching {
            valueOf(ctx.getSharedPreferences("settings", Context.MODE_PRIVATE).getString("theme", null) ?: "System")
        }.getOrDefault(System)
    }
}
