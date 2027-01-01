package com.music.wavr.ui.player

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.wavr.data.lyrics.LyricLine
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

private class StarNode(
    val id: String,
    val x: Float,
    val y: Float,
    val above: Boolean,
    val text: String,
    val bornMs: Long,
    val durationMs: Long,
    val links: List<Int>,
)

private class DustStar(
    var x: Float,
    var y: Float,
    val vy: Float,
    val r: Float,
    val o: Float,
    val phase: Float,
)

// Ordered constellation outlines ported from wavr-desktop celestialPatterns.ts
private val CONSTELLATIONS: List<List<Pair<Float, Float>>> = listOf(
    listOf(0f to -0.74f, 0.59f to -0.74f, 1f to -0.18f, 0.5f to 0.38f, 0f to 0.94f, -0.5f to 0.38f, -1f to -0.18f, -0.59f to -0.74f), // diamond
    listOf(0f to -0.45f, 0.23f to -0.72f, 0.53f to -0.81f, 0.83f to -0.69f, 1f to -0.39f, 0.95f to -0.05f, 0.7f to 0.29f, 0f to 0.94f, -0.7f to 0.29f, -0.95f to -0.05f, -1f to -0.39f, -0.83f to -0.69f, -0.53f to -0.81f, -0.23f to -0.72f), // heart
    listOf(0f to -1f, 0.25f to -0.34f, 0.96f to -0.3f, 0.4f to 0.13f, 0.59f to 0.82f, 0f to 0.44f, -0.59f to 0.82f, -0.4f to 0.13f, -0.96f to -0.3f, -0.25f to -0.34f), // star
    listOf(-0.76f to 0.68f, -1f to -0.58f, -0.47f to -0.03f, 0f to -0.9f, 0.47f to -0.03f, 1f to -0.58f, 0.76f to 0.68f, 0f to 0.68f), // crown
    listOf(0f to -1f, 0.19f to -0.27f, 0.85f to 0f, 0.19f to 0.27f, 0f to 1f, -0.19f to 0.27f, -0.85f to 0f, -0.19f to -0.27f), // sparkle
    listOf(-0.98f to -0.12f, 0.98f to -0.84f, 0.42f to 0.84f, -0.01f to 0.44f, -0.39f to 0.8f, -0.37f to 0.15f, 0.57f to -0.55f, -0.53f to 0.07f), // paperPlane
    listOf(0f to 0.77f, -0.59f to 0.64f, -1f to 0.18f, -0.6f to 0.18f, -0.76f to -0.5f, -0.29f to -0.24f, 0f to -0.95f, 0.29f to -0.24f, 0.76f to -0.5f, 0.6f to 0.18f, 1f to 0.18f, 0.59f to 0.64f), // lotus
)

private class WordHit(val lineIndex: Int, val wordIndex: Int, val text: String, val startMs: Long, val endMs: Long)

private fun resolveWordAt(lines: List<LyricLine>, lineIdx: Int, positionMs: Long): WordHit? {
    val line = lines.getOrNull(lineIdx) ?: return null
    if (line.text.isBlank()) return null
    val nextStart = lines.getOrNull(lineIdx + 1)?.timeMs ?: (line.timeMs + 3_500L)
    val spanMs = (nextStart - line.timeMs).coerceIn(800L, 9_000L)
    if (line.words.isNotEmpty()) {
        var chosen = 0
        for (i in line.words.indices) {
            if (line.words[i].startMs <= positionMs) chosen = i
        }
        val w = line.words[chosen]
        val end = line.words.getOrNull(chosen + 1)?.startMs ?: w.endMs.coerceAtLeast(w.startMs + 280L)
        return WordHit(lineIdx, chosen, w.text, w.startMs, end)
    }
    val tokens = line.text.split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return null
    val starts = weightedWordStarts(tokens, line.timeMs, spanMs)
    var chosen = 0
    for (i in starts.indices) {
        if (starts[i] <= positionMs) chosen = i
    }
    val end = starts.getOrNull(chosen + 1) ?: (starts[chosen] + 380L)
    return WordHit(lineIdx, chosen, tokens[chosen], starts[chosen], end)
}

/**
 * Mobile-optimized Celestial lyrics theme ported from wavr-desktop.
 * Renders synced words as glowing stars forming drifting constellations
 * with diagonal trail links, shockwave pulses, and twinkling stardust.
 */
@Composable
fun CelestialLyricsPanel(
    lines: List<LyricLine>,
    trackKey: String,
    accent: Color,
    positionMs: Long,
    isPlaying: Boolean,
    looking: Boolean,
    onSeekToLine: (LyricLine) -> Unit,
    onCycleTheme: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spokenLines = remember(lines) { lines.filter { it.text.isNotBlank() } }
    val lineIdx = activeLyricIndex(spokenLines, positionMs)
    val currentLine = spokenLines.getOrNull(lineIdx)
    val nextLine = spokenLines.getOrNull(lineIdx + 1)
    val wordHit = remember(spokenLines, lineIdx, positionMs / 60L) {
        resolveWordAt(spokenLines, lineIdx, positionMs)
    }

    val dust = remember(trackKey) {
        val rng = Random(trackKey.hashCode())
        List(38) {
            DustStar(
                x = rng.nextFloat(),
                y = rng.nextFloat(),
                vy = 0.008f + rng.nextFloat() * 0.018f,
                r = 0.9f + rng.nextFloat() * 1.9f,
                o = 0.16f + rng.nextFloat() * 0.44f,
                phase = rng.nextFloat() * 6.283f,
            )
        }
    }

    val nodes = remember(trackKey) { mutableListOf<StarNode>() }
    val nowMs = remember { mutableLongStateOf(0L) }
    val wordId = wordHit?.let { "${it.lineIndex}:${it.wordIndex}" }

    // Append a new star node each time a new word begins.
    LaunchedEffect(trackKey, wordId) {
        val hit = wordHit ?: return@LaunchedEffect
        val id = "${hit.lineIndex}:${hit.wordIndex}"
        if (nodes.lastOrNull()?.id == id) return@LaunchedEffect
        val shapeIdx = abs((trackKey.hashCode() + hit.lineIndex / 2)) % CONSTELLATIONS.size
        val pattern = CONSTELLATIONS[shapeIdx]
        val pt = pattern[nodes.size % pattern.size]
        val nx = (0.5f + pt.first * 0.34f).coerceIn(0.14f, 0.86f)
        val ny = (0.43f + pt.second * 0.25f).coerceIn(0.18f, 0.68f)
        val links = mutableListOf<Int>()
        for (i in (nodes.size - 2) downTo maxOf(0, nodes.size - 6)) {
            val other = nodes[i]
            if (hypot(other.x - nx, other.y - ny) < 0.42f) {
                links.add(nodes.size - i)
                if (links.size >= 2) break
            }
        }
        val ts = if (nowMs.longValue > 0L) nowMs.longValue else System.currentTimeMillis()
        val dur = ((hit.endMs - hit.startMs) * 0.46f).toLong().coerceIn(80L, 260L)
        nodes.add(
            StarNode(
                id = id,
                x = nx,
                y = ny,
                above = ny < 0.46f,
                text = hit.text,
                bornMs = ts,
                durationMs = dur,
                links = links,
            ),
        )
        if (nodes.size > 10) nodes.removeAt(0)
    }

    // Zero-allocation frame clock while playing / animating.
    LaunchedEffect(trackKey, isPlaying) {
        var lastNs = 0L
        while (true) {
            withFrameNanos { ns ->
                val ms = ns / 1_000_000L
                val dtSec = if (lastNs == 0L) 0.016f else ((ns - lastNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                lastNs = ns
                nowMs.longValue = ms
                if (isPlaying) {
                    for (i in dust.indices) {
                        val s = dust[i]
                        s.y -= s.vy * dtSec
                        if (s.y < -0.02f) s.y = 1.02f
                    }
                }
            }
        }
    }

    val starColor = Color(0xFFF3F8FF)
    val glowColor = accent

    Box(
        modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                nextLine?.let(onSeekToLine)
            },
    ) {
        // Subtle night-sky nebula canvas with starfield, constellation lines & pulses.
        Canvas(Modifier.fillMaxSize()) {
            val t = nowMs.longValue
            // Soft radial nebula behind constellation center
            drawRect(
                Brush.radialGradient(
                    colors = listOf(
                        glowColor.copy(alpha = 0.24f),
                        Color(0xFF0A1020).copy(alpha = 0.28f),
                        Color.Transparent,
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.43f),
                    radius = size.maxDimension * 0.55f,
                ),
            )
            // Drifting stardust
            for (i in dust.indices) {
                val s = dust[i]
                val twinkle = 0.72f + 0.28f * sin(t * 0.0018f + s.phase)
                drawCircle(
                    color = Color.White.copy(alpha = (s.o * twinkle).coerceIn(0f, 1f)),
                    radius = s.r * density * 0.55f,
                    center = Offset(s.x * size.width, s.y * size.height),
                )
            }
            if (nodes.isNotEmpty()) {
                val headIdx = nodes.lastIndex
                val head = nodes[headIdx]
                val drawT = FastOutSlowInEasing.transform(
                    ((t - head.bornMs).toFloat() / head.durationMs.coerceAtLeast(1L)).coerceIn(0f, 1f),
                )
                // Draw historical constellation links
                for (i in 1 until nodes.size) {
                    val a = nodes[i - 1]
                    val b = nodes[i]
                    val fade = (i.toFloat() / nodes.size).coerceIn(0.18f, 1f)
                    val endX = if (i == headIdx) a.x + (b.x - a.x) * drawT else b.x
                    val endY = if (i == headIdx) a.y + (b.y - a.y) * drawT else b.y
                    drawLine(
                        color = starColor.copy(alpha = 0.34f * fade),
                        start = Offset(a.x * size.width, a.y * size.height),
                        end = Offset(endX * size.width, endY * size.height),
                        strokeWidth = 1.2.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    for (back in b.links) {
                        val other = nodes.getOrNull(i - back) ?: continue
                        drawLine(
                            color = glowColor.copy(alpha = 0.20f * fade),
                            start = Offset(other.x * size.width, other.y * size.height),
                            end = Offset(endX * size.width, endY * size.height),
                            strokeWidth = 0.9.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }
                // Draw stars
                for (i in nodes.indices) {
                    val n = nodes[i]
                    val cx = n.x * size.width
                    val cy = n.y * size.height
                    val isHead = i == headIdx
                    val age = (nodes.lastIndex - i).toFloat()
                    val alpha = (1f - age * 0.10f).coerceIn(0.24f, 1f)
                    if (isHead) {
                        val pulseFrac = ((t - n.bornMs) / 620f).coerceIn(0f, 1f)
                        val pulseR = (8f + pulseFrac * 30f) * density
                        drawCircle(
                            color = glowColor.copy(alpha = (1f - pulseFrac) * 0.55f),
                            radius = pulseR,
                            center = Offset(cx, cy),
                        )
                        drawCircle(
                            color = starColor.copy(alpha = 0.32f),
                            radius = 12.dp.toPx(),
                            center = Offset(cx, cy),
                        )
                    }
                    drawCircle(
                        color = starColor.copy(alpha = alpha),
                        radius = (if (isHead) 4.2f else 2.6f).dp.toPx(),
                        center = Offset(cx, cy),
                    )
                }
            }
        }

        // Active word floating crisply center-stage above/below starfield
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (spokenLines.isEmpty()) {
                Text(
                    text = if (looking) "Charting the sky…" else "No synced lyrics",
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                )
            } else {
                Text(
                    text = wordHit?.text ?: currentLine?.text.orEmpty(),
                    color = Color.White,
                    fontSize = if ((wordHit?.text?.length ?: 0) <= 10) 40.sp else 30.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.8).sp,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Bottom anchored full lyric line context
        if (currentLine != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = currentLine.text,
                    color = Color.White.copy(alpha = 0.88f),
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (nextLine != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = nextLine.text,
                        color = Color.White.copy(alpha = 0.42f),
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        LyricsThemeChip(
            current = LyricsTheme.CELESTIAL,
            onCycle = onCycleTheme,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 6.dp, end = 6.dp),
        )
    }
}
