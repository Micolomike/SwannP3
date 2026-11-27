package fr.swann.swannp3.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.runtime.LongState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import fr.swann.swannp3.audio.AudioFx
import fr.swann.swannp3.audio.VisualEngine
import fr.swann.swannp3.external.ExternalHub
import fr.swann.swannp3.external.OutputCapture
import fr.swann.swannp3.data.formatTime
import fr.swann.swannp3.playback.SleepTimer
import android.os.SystemClock

@Composable
fun MainWindow(
    hub: PlayerHub,
    settings: UiSettings,
    tick: LongState,
    onMenu: () -> Unit,
    onEject: () -> Unit,
) {
    val ext = settings.extMode
    val internal = remember(hub) { InternalSource(hub) }
    val src: Source = if (ext) ExternalSource else internal
    val extInfo by ExternalHub.info.collectAsState()
    val items by hub.items.collectAsState()
    val idx by hub.currentIndex.collectAsState()
    val shuffle by hub.shuffle.collectAsState()
    val repeat by hub.repeat.collectAsState()
    val balance by AudioFx.balanceFlow.collectAsState()
    val track = items.getOrNull(idx)

    val marquee = if (ext) {
        val i = extInfo
        if (i == null) "Mode Deezer  ***  Lance un morceau dans Deezer"
        else (if (i.artist.isNotBlank()) "${i.artist} - " else "") + i.title +
            (if (i.durationMs > 0) " (${formatTime(i.durationMs)})" else "") + "  ***"
    } else if (track == null) "SwannP3  ***  Appuie sur ⏏ pour ajouter de la musique"
    else "${idx + 1}. ${track.displayName} (${formatTime(track.durationMs)})  ***"

    RetroWindow("SWANNP3", onMenu = onMenu) {
        Row(Modifier.fillMaxWidth().height(100.dp)) {
            Column(Modifier.weight(0.47f).fillMaxHeight().lcd().padding(4.dp)) {
                TimeDisplay(src, settings, tick, Modifier.fillMaxWidth().weight(1f))
                Spacer(Modifier.height(2.dp))
                AnalyzerView(src, settings, tick, Modifier.fillMaxWidth().weight(1.15f))
            }
            Spacer(Modifier.width(5.dp))
            Column(
                Modifier.weight(0.53f).fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Marquee(marquee, tick, Modifier.fillMaxWidth().height(22.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val has = if (ext) extInfo != null else track != null
                    InfoBox(if (!ext && track != null && track.bitrateKbps > 0) "${track.bitrateKbps}" else "---")
                    Label("kbps")
                    InfoBox(if (!has) "--" else if (ext) "${OutputCapture.rateHz() / 1000}" else "${AudioFx.sampleRate / 1000}")
                    Label("kHz")
                    Spacer(Modifier.weight(1f))
                    val stereo = ext || AudioFx.channels >= 2
                    RetroText("mono", color = if (has && !stereo) RC.LcdText else RC.LcdGhost, size = 9.sp, bold = true)
                    Spacer(Modifier.width(3.dp))
                    RetroText("stéréo", color = if (has && stereo) RC.LcdText else RC.LcdGhost, size = 9.sp, bold = true)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RetroHSlider(
                        value = { src.volume() },
                        onChange = { src.setVolume(it) },
                        modifier = Modifier.weight(0.62f).height(14.dp),
                        fill = RC.volumeBrush,
                        tick = tick,
                        thumbWidth = 14.dp,
                    )
                    Spacer(Modifier.width(5.dp))
                    RetroHSlider(
                        value = { (balance + 1f) / 2f },
                        onChange = { v ->
                            val b = v * 2f - 1f
                            AudioFx.setBalance(if (kotlin.math.abs(b) < 0.08f) 0f else b)
                        },
                        modifier = Modifier.weight(0.38f).height(14.dp),
                        thumbWidth = 12.dp,
                        centerMark = true,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SleepIndicator(tick, Modifier.weight(1f).height(14.dp))
                    LedToggle("DZ", ext, { settings.extMode = !ext })
                    Spacer(Modifier.width(3.dp))
                    LedToggle("EQ", settings.showEq && !ext, { if (!ext) settings.showEq = !settings.showEq })
                    Spacer(Modifier.width(3.dp))
                    LedToggle("PL", settings.showPl && !ext, { if (!ext) settings.showPl = !settings.showPl })
                }
            }
        }
        Spacer(Modifier.height(5.dp))
        RetroHSlider(
            value = {
                val d = src.durationMs()
                if (d > 0 && !src.stopped()) src.positionMs().toFloat() / d else 0f
            },
            onChange = {},
            onRelease = { v -> val d = src.durationMs(); if (d > 0) src.seekTo((v * d).toLong()) },
            modifier = Modifier.fillMaxWidth().height(16.dp),
            tick = tick,
            thumbWidth = 26.dp,
        )
        Spacer(Modifier.height(5.dp))
        Row(Modifier.fillMaxWidth().height(34.dp), verticalAlignment = Alignment.CenterVertically) {
            val bw = Modifier.width(40.dp).fillMaxHeight()
            GlyphButton(Glyph.PREV, { src.previous() }, bw)
            GlyphButton(Glyph.PLAY, { src.play() }, bw)
            GlyphButton(Glyph.PAUSE, { src.pause() }, bw)
            GlyphButton(Glyph.STOP, { src.stop() }, bw)
            GlyphButton(Glyph.NEXT, { src.next() }, bw)
            Spacer(Modifier.width(6.dp))
            GlyphButton(Glyph.EJECT, onEject, Modifier.width(34.dp).fillMaxHeight())
            Spacer(Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.End) {
                LedToggle("ALÉA", shuffle, { hub.toggleShuffle() })
                Spacer(Modifier.height(2.dp))
                LedToggle(
                    when (repeat) { Player.REPEAT_MODE_ONE -> "RÉP 1"; else -> "RÉP" },
                    repeat != Player.REPEAT_MODE_OFF,
                    { hub.cycleRepeat() },
                )
            }
        }
    }
}

@Composable
private fun TimeDisplay(src: Source, settings: UiSettings, tick: LongState, modifier: Modifier) {
    val click = remember { MutableInteractionSource() }
    Canvas(modifier.clickable(interactionSource = click, indication = null) { settings.timeRemaining = !settings.timeRemaining }) {
        val now = tick.longValue
        val playing = src.playing()
        val stopped = src.stopped()
        val hasTrack = src.hasTrack()
        val h = size.height
        // Icône d'état
        val gs = h * 0.36f
        val glyph = when {
            playing -> Glyph.PLAY
            stopped || !hasTrack -> Glyph.STOP
            else -> Glyph.PAUSE
        }
        drawGlyph(glyph, RC.LcdGreen, Rect(Offset(2f, (h - gs) / 2f), Size(gs, gs)))
        // Temps
        val pos = if (stopped) 0L else src.positionMs()
        val dur = src.durationMs()
        val remaining = settings.timeRemaining && dur > 0 && hasTrack
        val ms = if (remaining) (dur - pos).coerceAtLeast(0L) else pos
        val totalSec = ms / 1000
        val m = (totalSec / 60).coerceAtMost(99)
        val s = totalSec % 60
        val text = (if (remaining) "-" else " ") + "%02d:%02d".format(m, s)
        val blinkOff = !playing && !stopped && hasTrack && (now / 500_000_000L) % 2L == 0L
        val dh = h * 0.78f
        val avail = (size.width - gs - 12f).coerceAtLeast(1f)
        val dwClamped = minOf(avail / 7f, dh * 0.55f)
        val on = if (blinkOff || !hasTrack) RC.LcdGhost else RC.LcdGreen
        drawSevenSeg(text, gs + 10f, (h - dh) / 2f, dwClamped, dh, on, RC.LcdGhost)
    }
}

@Composable
private fun AnalyzerView(src: Source, settings: UiSettings, tick: LongState, modifier: Modifier) {
    val ext = settings.extMode
    val engine = remember { VisualEngine(20, 2048) }
    val extEngine = remember { VisualEngine(20, 1024) }
    val bt by ExternalHub.bluetooth.collectAsState()
    val click = remember { MutableInteractionSource() }
    Canvas(modifier.clickable(interactionSource = click, indication = null) { settings.analyzerMode = (settings.analyzerMode + 1) % 3 }) {
        val now = tick.longValue
        val mode = settings.analyzerMode
        val w = size.width
        val h = size.height
        // Grille de points façon LCD
        val step = 3.dp.toPx()
        var gy = step
        while (gy < h) {
            drawRect(Color(0xFF101810), Offset(0f, gy), Size(w, 1f))
            gy += step
        }
        if (mode == 2) return@Canvas
        val engine = if (ext) extEngine else engine
        if (ext) {
            val delay = if (bt) settings.extDelayBtMs else settings.extDelaySpeakerMs
            val ok = src.playing() && OutputCapture.read(extEngine.input, delay)
            extEngine.update(now, ok, OutputCapture.rateHz())
        } else {
            val rate = AudioFx.sampleRate
            val ok = src.playing() && (
                if (settings.syncAuto) AudioFx.analyzer.readSynced(engine.input, rate, settings.syncFineMs) ||
                    AudioFx.analyzer.read(engine.input, 300, rate)
                else AudioFx.analyzer.read(engine.input, settings.syncMs, rate)
                )
            engine.update(now, ok, rate)
        }
        if (mode == 0) {
            val n = engine.bars
            val gap = 1.5.dp.toPx()
            val bw = (w - gap * (n - 1)) / n
            val brush = Brush.verticalGradient(RC.analyzerBrush, startY = 0f, endY = h)
            for (i in 0 until n) {
                val x = i * (bw + gap)
                val lh = engine.levels[i] * h
                if (lh > 0.5f) drawRect(brush, Offset(x, h - lh), Size(bw, lh))
                if (settings.peaks) {
                    val py = h - engine.peaks[i] * h
                    val ph = 1.5.dp.toPx()
                    if (engine.peaks[i] > 0.01f) drawRect(Color(0xFFDADADA), Offset(x, (py - ph).coerceAtLeast(0f)), Size(bw, ph))
                }
            }
        } else {
            val sc = engine.scope
            val path = Path()
            val mid = h / 2f
            for (i in sc.indices) {
                val x = i * w / (sc.size - 1)
                val y = (mid - sc[i].coerceIn(-1f, 1f) * mid * 1.6f).coerceIn(0f, h)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, Brush.verticalGradient(RC.analyzerBrush.reversed() + RC.analyzerBrush, 0f, h), style = Stroke(1.5.dp.toPx()))
        }
    }
}

/** Compte à rebours du minuteur de sommeil (rafraîchi à chaque image). */
@Composable
private fun SleepIndicator(tick: LongState, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val sleep by SleepTimer.state.collectAsState()
    val style = TextStyle(color = RC.Gold, fontSize = 9.sp, fontFamily = RC.Mono, fontWeight = FontWeight.Bold)
    Canvas(modifier) {
        tick.longValue
        val text = when (val s = sleep) {
            is SleepTimer.State.At -> "zZ " + formatTime(s.endElapsed - SystemClock.elapsedRealtime() + 999)
            SleepTimer.State.EndOfTrack -> "zZ fin"
            SleepTimer.State.Off -> return@Canvas
        }
        val l = measurer.measure(text, style)
        drawText(l, topLeft = Offset(0f, (size.height - l.size.height) / 2f))
    }
}
