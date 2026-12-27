package com.music.wavr.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.wavr.data.lyrics.LyricLine
import com.music.wavr.data.lyrics.LyricWord
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

private fun safeLineHeightStyle() = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.None,
)

/** Codestyle & Codestyle Visual: typed monospace lyrics with blinking red cursor. */
@Composable
internal fun CodestyleSceneView(
    lines: List<LyricLine>,
    activeIndex: Int,
    positionMs: Long,
    highlightColor: Color,
    scale: Float,
    showIcons: Boolean,
    onSeekToLine: (Long) -> Unit,
    wordsFor: (LyricLine) -> List<LyricWord>,
) {
    val start = (activeIndex - 2).coerceAtLeast(0)
    val end = (activeIndex + 2).coerceAtMost(lines.lastIndex)
    val blink = ((positionMs / 450L) % 2L) == 0L

    Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Color.Black.copy(alpha = 0.62f))
                .border(0.75.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(20.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(9.dp).clip(CircleShape).background(Color(0xFFFF5F57)))
                Box(Modifier.size(9.dp).clip(CircleShape).background(Color(0xFFFEBC2E)))
                Box(Modifier.size(9.dp).clip(CircleShape).background(Color(0xFF28C840)))
                Spacer(Modifier.width(6.dp))
                Text(
                    "lyrics.kt — live",
                    color = Color.White.copy(alpha = 0.45f),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
            Box(Modifier.fillMaxWidth().height(0.5.dp).background(Color.White.copy(alpha = 0.1f)))
            for (idx in start..end) {
                val line = lines[idx]
                val isCurrent = idx == activeIndex
                val isPast = idx < activeIndex
                val words = remember(line) { wordsFor(line) }
                val typed = if (isCurrent) words.filter { positionMs >= it.startMs } else words
                val rendered = buildString {
                    append("sing(\"")
                    typed.forEachIndexed { wi, w ->
                        if (wi > 0) append(' ')
                        append(w.text)
                        if (showIcons) {
                            WordIcons.forWord(w.text)?.let { append(' ').append(it) }
                        }
                    }
                    append("\")")
                    if (isCurrent && blink) append(" ▌")
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(if (isCurrent) 1f else if (isPast) 0.42f else 0.28f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { onSeekToLine(line.timeMs) },
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = (idx + 1).toString().padStart(2, '0'),
                        color = Color.White.copy(alpha = 0.30f),
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                    Text(
                        text = rendered,
                        color = if (isCurrent) highlightColor else Color.White.copy(alpha = 0.85f),
                        fontSize = (18f * scale).coerceAtLeast(13f).sp,
                        lineHeight = (27f * scale).coerceAtLeast(20f).sp,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            lineHeightStyle = safeLineHeightStyle(),
                            shadow = if (isCurrent) Shadow(Color(0xFFFA2D48).copy(alpha = 0.38f), Offset.Zero, 14f) else null,
                        ),
                    )
                }
            }
        }
    }
}

/** Branches: a glowing vertical tree draws nodes word by word. */
@Composable
internal fun BranchesSceneView(
    line: LyricLine,
    words: List<LyricWord>,
    currentWordIdx: Int,
    highlightColor: Color,
    scale: Float,
    onSeekToLine: (Long) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp, vertical = 32.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onSeekToLine(line.timeMs) },
        verticalArrangement = Arrangement.Center,
    ) {
        words.forEachIndexed { idx, w ->
            val isCurrent = idx == currentWordIdx
            val isSung = idx < currentWordIdx
            val indent = if (idx % 2 == 0) 0.dp else 22.dp
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = indent, top = 5.dp, bottom = 5.dp)
                    .alpha(if (isCurrent) 1f else if (isSung) 0.78f else 0.32f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier
                        .size(if (isCurrent) 12.dp else 8.dp)
                        .clip(CircleShape)
                        .background(if (isCurrent || isSung) highlightColor else Color.White.copy(alpha = 0.25f)),
                )
                Text(
                    text = w.text,
                    color = if (isCurrent) highlightColor else Color.White,
                    fontSize = (24f * scale).sp,
                    lineHeight = (34f * scale).sp,
                    fontWeight = if (isCurrent) FontWeight.Black else FontWeight.Bold,
                    style = MaterialTheme.typography.titleLarge.copy(
                        lineHeightStyle = safeLineHeightStyle(),
                        shadow = if (isCurrent) Shadow(highlightColor.copy(alpha = 0.65f), Offset.Zero, 22f) else null,
                    ),
                )
            }
        }
    }
}

/** Web: radial spider web connecting each word around a glowing core. */
@Composable
internal fun WebSceneView(
    line: LyricLine,
    words: List<LyricWord>,
    currentWordIdx: Int,
    highlightColor: Color,
    scale: Float,
    onSeekToLine: (Long) -> Unit,
) {
    val shown = remember(words) { words.take(10) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onSeekToLine(line.timeMs) },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(300.dp)) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxR = size.minDimension * 0.44f
            listOf(0.32f, 0.64f, 0.96f).forEach { factor ->
                drawCircle(Color.White.copy(alpha = 0.14f), radius = maxR * factor, center = center, style = androidx.compose.ui.graphics.drawscope.Stroke(1.5f))
            }
            shown.indices.forEach { i ->
                val angle = (i.toDouble() / maxOf(1, shown.size)) * 2.0 * PI - PI / 2.0
                val end = Offset(
                    (center.x + cos(angle) * maxR).toFloat(),
                    (center.y + sin(angle) * maxR).toFloat(),
                )
                val lit = i <= currentWordIdx
                drawLine(
                    color = if (lit) highlightColor else Color.White.copy(alpha = 0.16f),
                    start = center,
                    end = end,
                    strokeWidth = if (i == currentWordIdx) 4f else 1.8f,
                )
            }
        }
        shown.forEachIndexed { i, w ->
            val angle = (i.toDouble() / maxOf(1, shown.size)) * 2.0 * PI - PI / 2.0
            val distDp = 112f
            val ox = (cos(angle) * distDp).roundToInt()
            val oy = (sin(angle) * distDp).roundToInt()
            val isCurrent = i == currentWordIdx
            Text(
                text = w.text,
                color = if (isCurrent) highlightColor else if (i < currentWordIdx) Color.White else Color.White.copy(alpha = 0.36f),
                fontSize = (if (isCurrent) 20f else 14f).times(scale).sp,
                lineHeight = (28f * scale).sp,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium.copy(
                    lineHeightStyle = safeLineHeightStyle(),
                    shadow = if (isCurrent) Shadow(highlightColor.copy(alpha = 0.7f), Offset.Zero, 18f) else null,
                ),
                modifier = Modifier.offset { IntOffset(ox.dp.roundToPx(), oy.dp.roundToPx()) },
            )
        }
    }
}

/** Constellation (Video 2 exact look): 4-point sparkle stars, thin straight connecting vectors, glowing halo ring around active star, big bold active word vs tiny dim surrounding words. */
@Composable
internal fun ConstellationSceneView(
    line: LyricLine,
    activeIndex: Int,
    words: List<LyricWord>,
    currentWordIdx: Int,
    highlightColor: Color,
    scale: Float,
    onSeekToLine: (Long) -> Unit,
) {
    val shown = remember(words) { words.take(9) }
    val positions = remember(activeIndex, shown.size) {
        shown.indices.map { i ->
            val xFrac = if (shown.size <= 1) 0.5f else 0.12f + (i.toFloat() / (shown.size - 1)) * 0.76f
            val yFrac = 0.24f + ((sin((activeIndex + 1) * 37.0 + i * 23.0) * 0.5 + 0.5).toFloat() * 0.50f)
            xFrac to yFrac
        }
    }
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.56f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onSeekToLine(line.timeMs) },
    ) {
        val wPx = constraints.maxWidth.toFloat()
        val hPx = constraints.maxHeight.toFloat()
        Canvas(Modifier.fillMaxSize()) {
            for (i in 1 until positions.size) {
                val (ax, ay) = positions[i - 1]
                val (bx, by) = positions[i]
                val lit = i <= currentWordIdx
                drawLine(
                    color = highlightColor.copy(alpha = if (lit) 0.62f else 0.22f),
                    start = Offset(ax * size.width, ay * size.height),
                    end = Offset(bx * size.width, by * size.height),
                    strokeWidth = if (lit) 2.2f else 1.2f,
                )
            }
            positions.forEachIndexed { i, (px, py) ->
                val isCurrent = i == currentWordIdx
                val c = Offset(px * size.width, py * size.height)
                if (isCurrent) {
                    drawCircle(
                        color = highlightColor.copy(alpha = 0.72f),
                        radius = 22f,
                        center = c,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(2.2f),
                    )
                }
                val rOuter = if (isCurrent) 14f else 8f
                val rInner = rOuter * 0.28f
                val starPath = androidx.compose.ui.graphics.Path().apply {
                    moveTo(c.x, c.y - rOuter)
                    lineTo(c.x + rInner, c.y - rInner)
                    lineTo(c.x + rOuter, c.y)
                    lineTo(c.x + rInner, c.y + rInner)
                    lineTo(c.x, c.y + rOuter)
                    lineTo(c.x - rInner, c.y + rInner)
                    lineTo(c.x - rOuter, c.y)
                    lineTo(c.x - rInner, c.y - rInner)
                    close()
                }
                drawPath(
                    path = starPath,
                    color = highlightColor.copy(alpha = if (isCurrent) 1f else if (i < currentWordIdx) 0.78f else 0.42f),
                )
            }
        }
        shown.forEachIndexed { i, w ->
            val (px, py) = positions[i]
            val isCurrent = i == currentWordIdx
            val isSung = i < currentWordIdx
            Text(
                text = w.text,
                color = highlightColor.copy(alpha = if (isCurrent) 1f else if (isSung) 0.72f else 0.46f),
                fontSize = (if (isCurrent) 24f else 11.5f).times(scale).sp,
                lineHeight = (if (isCurrent) 34f else 18f).times(scale).sp,
                fontWeight = if (isCurrent) FontWeight.ExtraBold else FontWeight.Normal,
                style = MaterialTheme.typography.titleMedium.copy(
                    lineHeightStyle = safeLineHeightStyle(),
                    shadow = if (isCurrent) Shadow(highlightColor.copy(alpha = 0.68f), Offset.Zero, 22f) else null,
                ),
                modifier = Modifier.offset {
                    IntOffset(
                        ((px * wPx) - (if (isCurrent) 42f else 22f)).roundToInt().coerceAtLeast(8),
                        ((py * hPx) + (if (isCurrent) 26f else 14f)).roundToInt(),
                    )
                },
            )
        }
    }
}

/** Broadcast (Video 1 exact look): centered bold album-colored text, active word inside a solid highlight rectangle with dark knocked-out text, and monochrome inline vector icons. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BroadcastSceneView(
    line: LyricLine,
    words: List<LyricWord>,
    currentWordIdx: Int,
    positionMs: Long,
    highlightColor: Color,
    scale: Float,
    onSeekToLine: (Long) -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.56f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onSeekToLine(line.timeMs) }
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        ) {
            words.forEachIndexed { idx, w ->
                val isCurrent = idx == currentWordIdx
                val entered = positionMs >= w.startMs - 80L
                val iconKind = remember(w.text) { broadcastGlyphKind(w.text) }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.alpha(if (entered) 1f else 0.52f),
                ) {
                    if (iconKind != null) {
                        BroadcastVectorGlyph(
                            kind = iconKind,
                            color = highlightColor,
                            modifier = Modifier.size((24f * scale).dp),
                        )
                    }
                    Box(
                        modifier = if (isCurrent) {
                            Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(highlightColor)
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        } else {
                            Modifier
                        },
                    ) {
                        Text(
                            text = w.text,
                            color = if (isCurrent) Color(0xFF0A0A0C) else highlightColor,
                            fontSize = (32f * scale).sp,
                            lineHeight = (42f * scale).sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = (-0.6).sp,
                            style = MaterialTheme.typography.headlineMedium.copy(
                                lineHeightStyle = safeLineHeightStyle(),
                                shadow = if (!isCurrent) Shadow(highlightColor.copy(alpha = 0.35f), Offset.Zero, 16f) else null,
                            ),
                        )
                    }
                }
            }
        }
    }
}

private fun broadcastGlyphKind(raw: String): String? {
    val clean = raw.trim().trim { !it.isLetter() && Character.getType(it) != Character.NON_SPACING_MARK.toInt() }.lowercase()
    return when (clean) {
        "love", "heart", "hearts", "pyaar", "pyar", "ishq", "dil", "jaan", "प्यार", "दिल" -> "heart"
        "you", "your", "yours", "she", "her", "he", "him", "me", "my", "tu", "tera", "teri", "tum", "main" -> "person"
        "earrings", "earring", "diamond", "gold", "ring" -> "diamond"
        "bed", "sleep", "sleeping", "neend", "dream", "dreams" -> "bed"
        "night", "moon", "raat", "chaand", "chand", "रात", "चाँद" -> "moon"
        "star", "stars", "sky", "taara", "sitare", "तारे", "सितारे" -> "star"
        "fire", "burn", "aag", "आग" -> "fire"
        else -> null
    }
}

@Composable
private fun BroadcastVectorGlyph(kind: String, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        when (kind) {
            "heart" -> {
                val p = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * 0.5f, h * 0.88f)
                    cubicTo(w * 0.1f, h * 0.62f, w * 0.05f, h * 0.24f, w * 0.30f, h * 0.22f)
                    cubicTo(w * 0.42f, h * 0.21f, w * 0.48f, h * 0.31f, w * 0.5f, h * 0.38f)
                    cubicTo(w * 0.52f, h * 0.31f, w * 0.58f, h * 0.21f, w * 0.70f, h * 0.22f)
                    cubicTo(w * 0.95f, h * 0.24f, w * 0.9f, h * 0.62f, w * 0.5f, h * 0.88f)
                    close()
                }
                drawPath(p, color)
            }
            "person" -> {
                drawCircle(color, radius = w * 0.20f, center = Offset(w * 0.5f, h * 0.30f))
                val body = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * 0.16f, h * 0.88f)
                    cubicTo(w * 0.16f, h * 0.58f, w * 0.84f, h * 0.58f, w * 0.84f, h * 0.88f)
                    close()
                }
                drawPath(body, color)
            }
            "diamond" -> {
                val p = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * 0.5f, h * 0.08f)
                    lineTo(w * 0.92f, h * 0.5f)
                    lineTo(w * 0.5f, h * 0.92f)
                    lineTo(w * 0.08f, h * 0.5f)
                    close()
                }
                drawPath(p, color)
            }
            "bed" -> {
                drawRect(color, topLeft = Offset(w * 0.08f, h * 0.50f), size = androidx.compose.ui.geometry.Size(w * 0.84f, h * 0.24f))
                drawRect(color, topLeft = Offset(w * 0.08f, h * 0.34f), size = androidx.compose.ui.geometry.Size(w * 0.10f, h * 0.50f))
                drawRect(color, topLeft = Offset(w * 0.82f, h * 0.44f), size = androidx.compose.ui.geometry.Size(w * 0.10f, h * 0.40f))
                drawCircle(color, radius = w * 0.11f, center = Offset(w * 0.31f, h * 0.41f))
            }
            "star" -> {
                val p = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * 0.5f, h * 0.06f)
                    lineTo(w * 0.62f, h * 0.38f)
                    lineTo(w * 0.94f, h * 0.5f)
                    lineTo(w * 0.62f, h * 0.62f)
                    lineTo(w * 0.5f, h * 0.94f)
                    lineTo(w * 0.38f, h * 0.62f)
                    lineTo(w * 0.06f, h * 0.5f)
                    lineTo(w * 0.38f, h * 0.38f)
                    close()
                }
                drawPath(p, color)
            }
            else -> {
                drawCircle(color, radius = w * 0.32f, center = Offset(w * 0.5f, h * 0.5f))
            }
        }
    }
}

/** Magnetic dot canvas: spinning vinyl Record or swaying Rose whose dots part around your finger. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MagneticDotSceneView(
    line: LyricLine,
    words: List<LyricWord>,
    currentWordIdx: Int,
    highlightColor: Color,
    scale: Float,
    isRose: Boolean,
    reduceMotion: Boolean,
    onSeekToLine: (Long) -> Unit,
) {
    var touchOffset by remember { mutableStateOf<Offset?>(null) }
    var elapsedSec by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(reduceMotion) {
        if (reduceMotion) return@LaunchedEffect
        val start = System.nanoTime()
        while (true) {
            val now = withFrameNanos { it }
            elapsedSec = (now - start) / 1_000_000_000f
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { touchOffset = it },
                    onDragEnd = { touchOffset = null },
                    onDragCancel = { touchOffset = null },
                    onDrag = { change, _ -> touchOffset = change.position },
                )
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onSeekToLine(line.timeMs) },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val maxR = size.minDimension * 0.39f
            val touch = touchOffset

            if (!isRose) {
                val rings = 9
                for (r in 1..rings) {
                    val radius = (r.toFloat() / rings) * maxR
                    val count = (r * 10).coerceAtLeast(10)
                    val speed = 0.24f + (rings - r) * 0.015f
                    for (i in 0 until count) {
                        val angle = (i.toDouble() / count) * 2.0 * PI + elapsedSec * speed
                        var px = (cx + cos(angle) * radius).toFloat()
                        var py = (cy + sin(angle) * radius).toFloat()
                        if (touch != null) {
                            val dx = px - touch.x
                            val dy = py - touch.y
                            val dist = hypot(dx, dy)
                            if (dist < 140f && dist > 1f) {
                                val push = ((140f - dist) / 140f) * 48f
                                px += (dx / dist) * push
                                py += (dy / dist) * push
                            }
                        }
                        val isLabel = r <= 2
                        drawCircle(
                            color = if (isLabel) highlightColor else Color(0xFFC9D6E2).copy(alpha = if (r % 2 == 0) 0.45f else 0.22f),
                            radius = if (isLabel) 4.2f else 3.0f,
                            center = Offset(px, py),
                        )
                    }
                }
            } else {
                val sway = sin(elapsedSec * 0.7f) * 0.09f
                val points = 220
                for (i in 0 until points) {
                    val theta = (i.toDouble() / points) * 2.0 * PI
                    val petal = abs(cos(5.0 * theta)).toFloat()
                    val rad = maxR * (0.36f + 0.64f * petal)
                    var px = (cx + cos(theta + sway) * rad).toFloat()
                    var py = (cy + sin(theta + sway) * rad * 0.92f).toFloat()
                    if (touch != null) {
                        val dx = px - touch.x
                        val dy = py - touch.y
                        val dist = hypot(dx, dy)
                        if (dist < 150f && dist > 1f) {
                            val push = ((150f - dist) / 150f) * 52f
                            px += (dx / dist) * push
                            py += (dy / dist) * push
                        }
                    }
                    drawCircle(
                        color = if (i % 7 == 0) highlightColor else Color(0xFFF472B6).copy(alpha = 0.48f),
                        radius = if (i % 7 == 0) 4.8f else 3.1f,
                        center = Offset(px, py),
                    )
                }
            }
        }

        FlowRow(
            modifier = Modifier.padding(horizontal = 24.dp),
            horizontalArrangement = Arrangement.Center,
            verticalArrangement = Arrangement.Center,
        ) {
            words.forEachIndexed { i, w ->
                val isCurrent = i == currentWordIdx
                Text(
                    text = w.text,
                    color = if (isCurrent) highlightColor else if (i < currentWordIdx) Color.White else Color.White.copy(alpha = 0.48f),
                    fontSize = (if (isCurrent) 34f else 26f).times(scale).sp,
                    lineHeight = (44f * scale).sp,
                    fontWeight = FontWeight.Black,
                    style = MaterialTheme.typography.headlineMedium.copy(
                        lineHeightStyle = safeLineHeightStyle(),
                        shadow = if (isCurrent) Shadow(highlightColor.copy(alpha = 0.72f), Offset.Zero, 26f) else Shadow(Color.Black.copy(alpha = 0.8f), Offset.Zero, 10f),
                    ),
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                )
            }
        }
    }
}

/** Native Design — Money: lyrics formatted as sleek payment cards. */
@Composable
internal fun MoneySceneView(
    lines: List<LyricLine>,
    activeIndex: Int,
    highlightColor: Color,
    onSeekToLine: (Long) -> Unit,
) {
    val start = (activeIndex - 2).coerceAtLeast(0)
    val end = (activeIndex + 1).coerceAtMost(lines.lastIndex)
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
    ) {
        for (idx in start..end) {
            val line = lines[idx]
            val isCurrent = idx == activeIndex
            val amt = "%.2f".format(((line.timeMs % 900) / 100.0 + 1.25))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(if (isCurrent) 1f else 0.44f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.White.copy(alpha = if (isCurrent) 0.14f else 0.06f))
                    .border(0.75.dp, if (isCurrent) highlightColor.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.12f), RoundedCornerShape(20.dp))
                    .clickable { onSeekToLine(line.timeMs) }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.10f)),
                    contentAlignment = Alignment.Center,
                ) { Text(WordIcons.forLine(line.text), fontSize = 18.sp) }
                Column(Modifier.weight(1f)) {
                    Text(
                        line.text,
                        color = Color.White,
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.bodyLarge.copy(lineHeightStyle = safeLineHeightStyle()),
                    )
                    Text("Wavr Pay · Note #${idx + 1}", color = Color.White.copy(alpha = 0.48f), fontSize = 11.sp)
                }
                Text(
                    "+$$amt",
                    color = if (isCurrent) highlightColor else Color.White.copy(alpha = 0.65f),
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                )
            }
        }
    }
}

/** Native Design — Map: stylized dark route grid with glowing pin cards. */
@Composable
internal fun MapSceneView(
    lines: List<LyricLine>,
    activeIndex: Int,
    highlightColor: Color,
    scale: Float,
    onSeekToLine: (Long) -> Unit,
) {
    val start = (activeIndex - 1).coerceAtLeast(0)
    val end = (activeIndex + 2).coerceAtMost(lines.lastIndex)
    Box(Modifier.fillMaxSize().padding(18.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().alpha(0.35f)) {
            val step = 42.dp.toPx()
            var x = 0f
            while (x < size.width) {
                drawLine(Color(0xFF8FA5B8).copy(alpha = 0.25f), Offset(x, 0f), Offset(x, size.height), 1f)
                x += step
            }
            var y = 0f
            while (y < size.height) {
                drawLine(Color(0xFF8FA5B8).copy(alpha = 0.25f), Offset(0f, y), Offset(size.width, y), 1f)
                y += step
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            for (idx in start..end) {
                val line = lines[idx]
                val isCurrent = idx == activeIndex
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = if ((idx - start) % 2 == 0) 0.dp else 18.dp)
                        .alpha(if (isCurrent) 1f else 0.45f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFF0C1018).copy(alpha = if (isCurrent) 0.85f else 0.56f))
                        .border(1.dp, if (isCurrent) highlightColor else Color.White.copy(alpha = 0.14f), RoundedCornerShape(18.dp))
                        .clickable { onSeekToLine(line.timeMs) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("📍", fontSize = 18.sp)
                    Text(
                        line.text,
                        color = if (isCurrent) highlightColor else Color.White.copy(alpha = 0.82f),
                        fontSize = (18f * scale).sp,
                        lineHeight = (26f * scale).sp,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.bodyLarge.copy(lineHeightStyle = safeLineHeightStyle()),
                    )
                }
            }
        }
    }
}

/** Native Design — Notifications: frosted lock-screen notification cards stacked with a clock. */
@Composable
internal fun NotificationsSceneView(
    lines: List<LyricLine>,
    activeIndex: Int,
    highlightColor: Color,
    onSeekToLine: (Long) -> Unit,
) {
    val clockText = remember { LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")) }
    val indices = remember(activeIndex, lines.size) {
        ((activeIndex downTo (activeIndex - 2).coerceAtLeast(0))).toList()
    }
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            clockText,
            color = Color.White.copy(alpha = 0.92f),
            fontSize = 42.sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(6.dp))
        indices.forEachIndexed { pos, idx ->
            val line = lines[idx]
            val isCurrent = pos == 0
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(if (isCurrent) 1f else (0.72f - pos * 0.2f).coerceAtLeast(0.32f))
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color.White.copy(alpha = if (isCurrent) 0.16f else 0.08f))
                    .border(0.75.dp, if (isCurrent) highlightColor.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.14f), RoundedCornerShape(22.dp))
                    .clickable { onSeekToLine(line.timeMs) }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("wavr · now playing", color = Color.White.copy(alpha = 0.55f), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    Text(if (isCurrent) "now" else "${pos * 4}s ago", color = Color.White.copy(alpha = 0.45f), fontSize = 11.sp)
                }
                Text(
                    line.text,
                    color = if (isCurrent) highlightColor else Color.White,
                    fontSize = 16.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodyLarge.copy(lineHeightStyle = safeLineHeightStyle()),
                )
            }
        }
    }
}
