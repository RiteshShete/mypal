package com.example.myapplication.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.myapplication.ui.theme.AppTheme
import com.example.myapplication.ui.theme.Radius
import com.example.myapplication.ui.theme.Spacing

/** A soft glow with a one-line face, 1 (very low) to 5 (great). Decorative: the label beside it says what it means. */
@Composable
fun MoodFace(level: Int, modifier: Modifier = Modifier, size: Dp = 44.dp, selected: Boolean = false) {
    val c = AppTheme.colors; val glow = c.moods[level - 1]
    Canvas(modifier.size(size)) {
        val r = this.size.minDimension / 2; val u = this.size.minDimension / 30
        drawCircle(Brush.radialGradient(0f to glow, 0.55f to glow.copy(alpha = 0.85f), 1f to glow.copy(alpha = 0f)), r)
        if (selected) drawCircle(glow, r - 1.dp.toPx(), style = Stroke(1.5.dp.toPx()))
        val bend = (level - 3) * 2.4f * u // corners up for a smile, down for a frown
        val mouth = Path().apply { moveTo(r - 4.5f * u, r + 2 * u - bend / 2); quadraticTo(r, r + 2 * u + bend, r + 4.5f * u, r + 2 * u - bend / 2) }
        drawPath(mouth, c.onMood, style = Stroke(1.8f * u, cap = StrokeCap.Round))
    }
}

/** A progress ring, with whatever goes in its middle. */
@Composable
fun LevelRing(fraction: Float, modifier: Modifier = Modifier, size: Dp = 36.dp, stroke: Dp = 5.dp, content: @Composable () -> Unit = {}) {
    val c = AppTheme.colors
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val w = stroke.toPx(); val at = Offset(w / 2, w / 2); val box = Size(this.size.width - w, this.size.height - w)
            drawArc(c.track, 0f, 360f, false, at, box, style = Stroke(w))
            if (fraction > 0f) drawArc(c.ring, -90f, 360f * fraction.coerceAtMost(1f), false, at, box, style = Stroke(w, cap = StrokeCap.Round))
        }
        content()
    }
}

/** Five equal choices in a row, each a picture over its label. `value` is 1..5, or 0 when nothing is chosen yet. */
@Composable
fun LevelRow(labels: List<String>, value: Int, onPick: (Int) -> Unit, picture: @Composable (level: Int, selected: Boolean) -> Unit) {
    val c = AppTheme.colors
    Row(Modifier.fillMaxWidth().selectableGroup()) {
        labels.forEachIndexed { i, l ->
            val on = value == i + 1
            Column(Modifier.weight(1f).clip(Radius.medium).selectable(on, role = Role.RadioButton, onClick = { onPick(i + 1) }).padding(vertical = Spacing.xs),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { picture(i + 1, on) }
                Text(l, style = MaterialTheme.typography.bodySmall, fontWeight = if (on) FontWeight.SemiBold else null,
                    color = if (on) c.textPrimary else c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
