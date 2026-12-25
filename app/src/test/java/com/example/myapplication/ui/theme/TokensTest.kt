package com.example.myapplication.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class TokensTest {
    private fun lin(c: Float) = if (c <= 0.03928f) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    private fun lum(c: Color) = 0.2126 * lin(c.red) + 0.7152 * lin(c.green) + 0.0722 * lin(c.blue)
    private fun ratio(a: Color, b: Color) = (maxOf(lum(a), lum(b)) + 0.05) / (minOf(lum(a), lum(b)) + 0.05)

    @Test fun textMeetsAaInBothThemes() {
        for ((name, c) in listOf("light" to LightAppColors, "dark" to DarkAppColors)) {
            val pairs = buildList {
                for (bg in listOf(c.background, c.surface)) for (fg in listOf(c.textPrimary, c.textSecondary, c.textTertiary, c.primary, c.success, c.warning, c.error)) add("text/$fg on $bg" to ratio(fg, bg))
                add("onPrimary on primary" to ratio(c.onPrimary, c.primary)); add("onInk on ink" to ratio(c.onInk, c.ink))
                for (bg in listOf(c.background, c.surface)) { add("ink text on $bg" to ratio(c.ink, bg)); add("text button on $bg" to ratio(c.primaryTint.fg, bg)) }
                for ((t, n) in listOf(c.primaryTint to "primary", c.tertiaryTint to "tertiary", c.successTint to "success", c.warningTint to "warning", c.errorTint to "error")) add("$n tint" to ratio(t.fg, t.bg))
                add("streak" to ratio(c.streak.fg, c.streak.bg)); c.moods.forEachIndexed { i, m -> add("face on mood ${i + 1}" to ratio(c.onMood, m)) }
                for (cat in Category.entries) add("category $cat" to ratio(c.category(cat).fg, c.category(cat).bg))
            }
            for ((what, r) in pairs) assertTrue("$name $what contrast ${"%.2f".format(r)} < 4.5", r >= 4.5)
        }
    }

    /** WCAG 1.4.11: the edge that shows where an outlined button, chip or checkbox is. */
    @Test fun controlEdgesAreVisible() {
        for (c in listOf(LightAppColors, DarkAppColors)) for (bg in listOf(c.background, c.surface)) assertTrue("${c.control} on $bg", ratio(c.control, bg) >= 3.0)
    }
}
