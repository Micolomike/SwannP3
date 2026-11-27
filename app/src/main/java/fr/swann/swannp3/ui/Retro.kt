@file:OptIn(ExperimentalFoundationApi::class)

package fr.swann.swannp3.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LongState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.min

/** Palette « lecteur MP3 Windows fin des années 90 ». */
object RC {
    val Screen = Color(0xFF0E0E14)
    val Body = Color(0xFF2F2F42)
    val BodyHi = Color(0xFF5A5A78)
    val BodyLo = Color(0xFF12121A)
    val Gold = Color(0xFFD9B54A)
    val GoldHi = Color(0xFFF7E09A)
    val GoldLo = Color(0xFF7A5C14)
    val LcdGreen = Color(0xFF00E000)
    val LcdText = Color(0xFF00FF00)
    val LcdGhost = Color(0xFF0D2A0D)
    val LcdDim = Color(0xFF2E7D2E)
    val Btn = Color(0xFFC3C3CF)
    val BtnPressed = Color(0xFFA0A0AE)
    val BtnHi = Color(0xFFF4F4FA)
    val BtnLo = Color(0xFF55556A)
    val BtnIcon = Color(0xFF1A1A22)
    val LedOn = Color(0xFF39FF14)
    val LedOff = Color(0xFF1E3A1E)
    val PlSel = Color(0xFF0000C6)
    val PlCur = Color.White
    val Mono = FontFamily.Monospace

    val volumeBrush = Brush.horizontalGradient(listOf(Color(0xFF00B000), Color(0xFFD8D800), Color(0xFFE02000)))
    val analyzerBrush = listOf(Color(0xFFFF2A00), Color(0xFFFF9A00), Color(0xFFE8E800), Color(0xFF30D800), Color(0xFF00A800))
}

fun Modifier.bevel(
    fill: Color,
    raised: Boolean = true,
    hi: Color = RC.BodyHi,
    lo: Color = RC.BodyLo,
    width: Dp = 1.5.dp,
): Modifier = this.drawBehind {
    drawRect(fill)
    val w = width.toPx()
    val a = if (raised) hi else lo
    val b = if (raised) lo else hi
    drawRect(a, Offset.Zero, Size(size.width, w))
    drawRect(a, Offset.Zero, Size(w, size.height))
    drawRect(b, Offset(0f, size.height - w), Size(size.width, w))
    drawRect(b, Offset(size.width - w, 0f), Size(w, size.height))
}

fun Modifier.lcd(): Modifier = this.bevel(Color.Black, raised = false)

@Composable
fun RetroText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = RC.LcdText,
    size: TextUnit = 11.sp,
    bold: Boolean = false,
    maxLines: Int = 1,
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = TextStyle(
            color = color,
            fontSize = size,
            fontFamily = RC.Mono,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        ),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun RetroWindow(
    title: String,
    modifier: Modifier = Modifier,
    onMenu: (() -> Unit)? = null,
    onClose: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .bevel(RC.Body, raised = true)
            .padding(horizontal = 5.dp, vertical = 4.dp)
    ) {
        TitleBar(title, onMenu, onClose)
        Spacer(Modifier.height(4.dp))
        content()
    }
}

@Composable
private fun TitleBar(title: String, onMenu: (() -> Unit)?, onClose: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().height(18.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onMenu != null) {
            RetroButton(onClick = onMenu, modifier = Modifier.size(18.dp)) {
                Canvas(Modifier.fillMaxSize().padding(4.dp)) {
                    val h = size.height / 5f
                    for (i in 0 until 3) drawRect(RC.BtnIcon, Offset(0f, i * 2 * h), Size(size.width, h))
                }
            }
            Spacer(Modifier.width(4.dp))
        }
        Box(Modifier.weight(1f).height(18.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val lh = 1.5.dp.toPx()
                val gap = 3.dp.toPx()
                val y0 = (size.height - (3 * lh + 2 * gap)) / 2f
                for (i in 0 until 3) {
                    val y = y0 + i * (lh + gap)
                    drawRect(RC.GoldHi, Offset(0f, y), Size(size.width, lh / 2))
                    drawRect(RC.Gold, Offset(0f, y + lh / 2), Size(size.width, lh / 2))
                    drawRect(RC.GoldLo, Offset(0f, y + lh), Size(size.width, lh / 3))
                }
            }
            RetroText(
                title,
                Modifier.background(RC.Body).padding(horizontal = 6.dp),
                color = RC.Gold, size = 10.sp, bold = true,
            )
        }
        if (onClose != null) {
            Spacer(Modifier.width(4.dp))
            RetroButton(onClick = onClose, modifier = Modifier.size(18.dp)) {
                Canvas(Modifier.fillMaxSize().padding(5.dp)) {
                    val s = 2.dp.toPx()
                    drawLine(RC.BtnIcon, Offset.Zero, Offset(size.width, size.height), s)
                    drawLine(RC.BtnIcon, Offset(size.width, 0f), Offset(0f, size.height), s)
                }
            }
        }
    }
}

@Composable
fun RetroButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    Box(
        modifier
            .bevel(
                if (pressed) RC.BtnPressed else RC.Btn,
                raised = !pressed, hi = RC.BtnHi, lo = RC.BtnLo,
            )
            .combinedClickable(
                interactionSource = src,
                indication = null,
                onLongClick = onLongClick,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

@Composable
fun TextButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, size: TextUnit = 9.sp) {
    RetroButton(onClick, modifier.height(20.dp)) {
        RetroText(label, Modifier.padding(horizontal = 5.dp), color = RC.BtnIcon, size = size, bold = true)
    }
}

@Composable
fun LedToggle(label: String, on: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    RetroButton(onClick, modifier.height(20.dp)) {
        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(width = 6.dp, height = 8.dp)
                    .bevel(if (on) RC.LedOn else RC.LedOff, raised = false, hi = RC.BtnHi, lo = RC.BtnLo, width = 1.dp)
            )
            Spacer(Modifier.width(3.dp))
            RetroText(label, color = RC.BtnIcon, size = 9.sp, bold = true)
        }
    }
}

enum class Glyph { PREV, PLAY, PAUSE, STOP, NEXT, EJECT }

fun DrawScope.drawGlyph(g: Glyph, color: Color, area: Rect) {
    val s = min(area.width, area.height)
    val l = area.center.x - s / 2
    val t = area.center.y - s / 2
    fun tri(x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float) {
        drawPath(Path().apply { moveTo(x0, y0); lineTo(x1, y1); lineTo(x2, y2); close() }, color)
    }
    when (g) {
        Glyph.PLAY -> tri(l + s * 0.2f, t, l + s * 0.95f, t + s / 2, l + s * 0.2f, t + s)
        Glyph.PAUSE -> {
            drawRect(color, Offset(l + s * 0.15f, t), Size(s * 0.25f, s))
            drawRect(color, Offset(l + s * 0.6f, t), Size(s * 0.25f, s))
        }
        Glyph.STOP -> drawRect(color, Offset(l + s * 0.1f, t + s * 0.1f), Size(s * 0.8f, s * 0.8f))
        Glyph.PREV -> {
            drawRect(color, Offset(l, t), Size(s * 0.16f, s))
            tri(l + s * 0.16f, t + s / 2, l + s * 0.58f, t, l + s * 0.58f, t + s)
            tri(l + s * 0.58f, t + s / 2, l + s, t, l + s, t + s)
        }
        Glyph.NEXT -> {
            tri(l, t, l + s * 0.42f, t + s / 2, l, t + s)
            tri(l + s * 0.42f, t, l + s * 0.84f, t + s / 2, l + s * 0.42f, t + s)
            drawRect(color, Offset(l + s * 0.84f, t), Size(s * 0.16f, s))
        }
        Glyph.EJECT -> {
            tri(l + s * 0.05f, t + s * 0.6f, l + s / 2, t + s * 0.05f, l + s * 0.95f, t + s * 0.6f)
            drawRect(color, Offset(l + s * 0.05f, t + s * 0.75f), Size(s * 0.9f, s * 0.2f))
        }
    }
}

@Composable
fun GlyphButton(glyph: Glyph, onClick: () -> Unit, modifier: Modifier = Modifier, onLongClick: (() -> Unit)? = null) {
    RetroButton(onClick, modifier, onLongClick) {
        Canvas(Modifier.fillMaxSize()) {
            val s = min(size.width, size.height) * 0.42f
            drawGlyph(glyph, RC.BtnIcon, Rect(center = center, radius = s / 2))
        }
    }
}

// ---------- Afficheur 7 segments ----------
private val SEGMENTS: Map<Char, String> = mapOf(
    '0' to "abcdef", '1' to "bc", '2' to "abged", '3' to "abgcd", '4' to "fgbc",
    '5' to "afgcd", '6' to "afgedc", '7' to "abc", '8' to "abcdefg", '9' to "abcdfg",
    '-' to "g", ' ' to "",
)

/** Dessine du texte « LCD » (chiffres, ':' et '-'). Renvoie la largeur occupée. */
fun DrawScope.drawSevenSeg(text: String, x0: Float, y: Float, w: Float, h: Float, on: Color, off: Color): Float {
    var x = x0
    val t = w * 0.2f
    val gap = t * 0.18f
    val half = h / 2f
    for (ch in text) {
        if (ch == ':') {
            val d = t
            drawRect(on, Offset(x + w * 0.15f, y + h * 0.28f), Size(d, d))
            drawRect(on, Offset(x + w * 0.15f, y + h * 0.66f), Size(d, d))
            x += w * 0.5f
            continue
        }
        val lit = SEGMENTS[ch] ?: ""
        val seg = mapOf(
            'a' to Rect(x + t + gap, y, x + w - t - gap, y + t),
            'g' to Rect(x + t + gap, y + half - t / 2, x + w - t - gap, y + half + t / 2),
            'd' to Rect(x + t + gap, y + h - t, x + w - t - gap, y + h),
            'f' to Rect(x, y + t + gap, x + t, y + half - t / 2 - gap),
            'b' to Rect(x + w - t, y + t + gap, x + w, y + half - t / 2 - gap),
            'e' to Rect(x, y + half + t / 2 + gap, x + t, y + h - t - gap),
            'c' to Rect(x + w - t, y + half + t / 2 + gap, x + w, y + h - t - gap),
        )
        for ((k, r) in seg) {
            drawRect(if (k in lit) on else off, r.topLeft, r.size)
        }
        x += w * 1.3f
    }
    return x - x0
}

// ---------- Titre défilant ----------
@Composable
fun Marquee(text: String, tick: LongState, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val style = TextStyle(color = RC.LcdText, fontSize = 12.sp, fontFamily = RC.Mono, fontWeight = FontWeight.Bold)
    val layout = remember(text) { measurer.measure(text, style, maxLines = 1, softWrap = false) }
    Canvas(modifier.lcd().clipToBounds()) {
        val now = tick.longValue
        val y = (size.height - layout.size.height) / 2f
        val pad = 4.dp.toPx()
        if (layout.size.width <= size.width - 2 * pad) {
            drawText(layout, topLeft = Offset(pad, y))
        } else {
            val gap = 40.dp.toPx()
            val period = layout.size.width + gap
            val speed = 28.dp.toPx()
            val shift = ((now / 1e9) * speed % period).toFloat()
            drawText(layout, topLeft = Offset(pad - shift, y))
            drawText(layout, topLeft = Offset(pad - shift + period, y))
        }
    }
}

// ---------- Curseurs ----------
@Composable
fun RetroHSlider(
    value: () -> Float,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    onRelease: ((Float) -> Unit)? = null,
    fill: Brush? = null,
    tick: LongState? = null,
    thumbWidth: Dp = 16.dp,
    centerMark: Boolean = false,
) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val change by rememberUpdatedState(onChange)
    val release by rememberUpdatedState(onRelease)
    Canvas(
        modifier.pointerInput(Unit) {
            val tw = thumbWidth.toPx()
            fun calc(x: Float) = ((x - tw / 2) / (size.width - tw).coerceAtLeast(1f)).coerceIn(0f, 1f)
            awaitEachGesture {
                val down = awaitFirstDown()
                var v = calc(down.position.x)
                dragging = v
                change(v)
                drag(down.id) { c ->
                    v = calc(c.position.x)
                    dragging = v
                    change(v)
                    c.consume()
                }
                dragging = null
                release?.invoke(v)
            }
        }
    ) {
        tick?.longValue
        val v = (dragging ?: value()).coerceIn(0f, 1f)
        val tw = thumbWidth.toPx()
        val gh = (size.height * 0.4f).coerceAtLeast(4.dp.toPx())
        val gy = (size.height - gh) / 2f
        drawRect(Color.Black, Offset(0f, gy), Size(size.width, gh))
        drawRect(RC.BodyLo, Offset(0f, gy), Size(size.width, 1.dp.toPx()))
        drawRect(RC.BodyHi, Offset(0f, gy + gh - 1.dp.toPx()), Size(size.width, 1.dp.toPx()))
        val tx = v * (size.width - tw)
        if (fill != null) drawRect(fill, Offset(1.dp.toPx(), gy + 1.dp.toPx()), Size(tx + tw / 2, gh - 2.dp.toPx()))
        if (centerMark) drawRect(RC.LcdDim, Offset(size.width / 2 - 0.5.dp.toPx(), gy), Size(1.dp.toPx(), gh))
        // Curseur
        val th = size.height
        drawRect(RC.Btn, Offset(tx, 0f), Size(tw, th))
        val b = 1.5.dp.toPx()
        drawRect(RC.BtnHi, Offset(tx, 0f), Size(tw, b))
        drawRect(RC.BtnHi, Offset(tx, 0f), Size(b, th))
        drawRect(RC.BtnLo, Offset(tx, th - b), Size(tw, b))
        drawRect(RC.BtnLo, Offset(tx + tw - b, 0f), Size(b, th))
        drawRect(RC.BtnLo, Offset(tx + tw / 2 - 0.5.dp.toPx(), th * 0.25f), Size(1.dp.toPx(), th * 0.5f))
    }
}

/** Curseur vertical de l'égaliseur. value: 0 (bas) .. 1 (haut). */
@Composable
fun RetroVSlider(value: Float, onChange: (Float) -> Unit, modifier: Modifier = Modifier) {
    val change by rememberUpdatedState(onChange)
    Canvas(
        modifier.pointerInput(Unit) {
            val th = 10.dp.toPx()
            fun calc(y: Float) = 1f - ((y - th / 2) / (size.height - th).coerceAtLeast(1f)).coerceIn(0f, 1f)
            awaitEachGesture {
                val down = awaitFirstDown()
                change(calc(down.position.y))
                drag(down.id) { c ->
                    change(calc(c.position.y))
                    c.consume()
                }
            }
        }
    ) {
        val th = 10.dp.toPx()
        val gw = 5.dp.toPx()
        val gx = (size.width - gw) / 2f
        drawRect(Color.Black, Offset(gx, 0f), Size(gw, size.height))
        // Remplissage coloré depuis le centre
        val ty = (1f - value.coerceIn(0f, 1f)) * (size.height - th)
        val mid = (size.height - th) / 2f + th / 2
        val cy = ty + th / 2
        val top = min(mid, cy)
        val hgt = kotlin.math.abs(mid - cy)
        val col = if (cy < mid) Color(0xFF30D800) else Color(0xFFE08000)
        drawRect(col, Offset(gx + 1.dp.toPx(), top), Size(gw - 2.dp.toPx(), hgt))
        drawRect(RC.LcdDim, Offset(gx - 2.dp.toPx(), mid - 0.5.dp.toPx()), Size(gw + 4.dp.toPx(), 1.dp.toPx()))
        // Curseur
        val tw = size.width
        drawRect(RC.Btn, Offset(0f, ty), Size(tw, th))
        val b = 1.5.dp.toPx()
        drawRect(RC.BtnHi, Offset(0f, ty), Size(tw, b))
        drawRect(RC.BtnHi, Offset(0f, ty), Size(b, th))
        drawRect(RC.BtnLo, Offset(0f, ty + th - b), Size(tw, b))
        drawRect(RC.BtnLo, Offset(tw - b, ty), Size(b, th))
        drawRect(RC.BtnLo, Offset(tw * 0.2f, ty + th / 2 - 0.5.dp.toPx()), Size(tw * 0.6f, 1.dp.toPx()))
    }
}

@Composable
fun InfoBox(text: String, modifier: Modifier = Modifier) {
    Box(modifier.lcd().padding(horizontal = 3.dp, vertical = 1.dp), contentAlignment = Alignment.Center) {
        RetroText(text, color = RC.LcdText, size = 10.sp, bold = true)
    }
}

@Composable
fun RowScope.Label(text: String) {
    RetroText(text, Modifier.padding(horizontal = 3.dp), color = RC.Gold, size = 9.sp, bold = true)
}
