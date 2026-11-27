package fr.swann.swannp3.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.swann.swannp3.audio.AudioFx
import fr.swann.swannp3.audio.EqState
import kotlin.math.abs
import kotlin.math.roundToInt

private fun toDb(v: Float): Float {
    val db = v * 2 * AudioFx.MAX_DB - AudioFx.MAX_DB
    val snapped = (db * 2).roundToInt() / 2f
    return if (abs(snapped) < 0.75f) 0f else snapped
}

private fun toPos(db: Float) = (db + AudioFx.MAX_DB) / (2 * AudioFx.MAX_DB)

@Composable
fun EqWindow(onPresets: () -> Unit) {
    val eq by AudioFx.eq.collectAsState()
    RetroWindow("ÉGALISEUR") {
        Row(Modifier.fillMaxWidth().height(24.dp), verticalAlignment = Alignment.CenterVertically) {
            LedToggle("ON", eq.enabled, { AudioFx.setEnabled(!eq.enabled) })
            Spacer(Modifier.width(6.dp))
            EqCurve(eq, Modifier.weight(1f).fillMaxHeight())
            Spacer(Modifier.width(6.dp))
            TextButton("PRÉRÉGLAGES", onPresets)
        }
        Spacer(Modifier.height(5.dp))
        Row(Modifier.fillMaxWidth().height(128.dp)) {
            Column(
                Modifier.width(22.dp).fillMaxHeight().padding(bottom = 14.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End,
            ) {
                RetroText("+12", color = RC.Gold, size = 8.sp, bold = true)
                RetroText("0", color = RC.Gold, size = 8.sp, bold = true)
                RetroText("-12", color = RC.Gold, size = 8.sp, bold = true)
            }
            Spacer(Modifier.width(3.dp))
            EqSlider("PRÉ", eq.preampDb, Modifier.width(26.dp)) { AudioFx.setPreamp(it) }
            Spacer(Modifier.width(8.dp))
            for (i in 0 until AudioFx.BANDS) {
                EqSlider(AudioFx.LABELS[i], eq.gains[i], Modifier.weight(1f)) { AudioFx.setBand(i, it) }
            }
        }
    }
}

@Composable
private fun EqSlider(label: String, db: Float, modifier: Modifier, onChange: (Float) -> Unit) {
    Column(modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
        RetroVSlider(
            value = toPos(db),
            onChange = { v -> val d = toDb(v); if (d != db) onChange(d) },
            modifier = Modifier.weight(1f).width(16.dp),
        )
        Spacer(Modifier.height(2.dp))
        RetroText(label, color = RC.Gold, size = 8.sp, bold = true)
    }
}

@Composable
private fun EqCurve(eq: EqState, modifier: Modifier) {
    Canvas(modifier.lcd()) {
        val w = size.width
        val h = size.height
        val pad = 3.dp.toPx()
        drawRect(RC.LcdGhost, Offset(pad, h / 2), Size(w - 2 * pad, 1f))
        val n = eq.gains.size
        val pts = eq.gains.mapIndexed { i, g ->
            Offset(pad + i * (w - 2 * pad) / (n - 1), h / 2 - g / AudioFx.MAX_DB * (h / 2 - pad))
        }
        val path = Path()
        path.moveTo(pts[0].x, pts[0].y)
        for (i in 1 until n) {
            val p0 = pts[i - 1]
            val p1 = pts[i]
            val mx = (p0.x + p1.x) / 2
            path.cubicTo(mx, p0.y, mx, p1.y, p1.x, p1.y)
        }
        drawPath(
            path,
            Brush.verticalGradient(RC.analyzerBrush, 0f, h),
            alpha = if (eq.enabled) 1f else 0.35f,
            style = Stroke(1.5.dp.toPx()),
        )
    }
}
