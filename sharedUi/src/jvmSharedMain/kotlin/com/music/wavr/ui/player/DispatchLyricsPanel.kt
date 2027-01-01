package com.music.wavr.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.music.wavr.data.lyrics.LyricLine
import kotlin.math.abs
import kotlin.math.sin

private enum class DispatchKind {
    ROUTE,
    RECORD,
    MESSAGE,
    VOICE,
    TICKET,
    TYPE,
}

private val ROUTE_REGEX = Regex(
    "\\b(road|drive|way|home|city|street|mile|car|fly|lost|back|night|map|town|where|run|away|gali|raat|ghar|safar|rasta|shehar|gaadi|chalo|door)\\b",
    RegexOption.IGNORE_CASE,
)
private val MUSIC_REGEX = Regex(
    "\\b(song|music|radio|beat|tune|sing|dj|play|bass|sound|voice|hear|stereo|vinyl|record|gaana|awaaz|sun|dil|dhun|geet|sangeet|baja)\\b",
    RegexOption.IGNORE_CASE,
)
private val EVENT_REGEX = Regex(
    "\\b(tonight|ticket|show|vip|party|club|date|pass|time|crowd|stage|lights|dance|dream|baje|aaj|kal|mil|scene|mehfil|jashn)\\b",
    RegexOption.IGNORE_CASE,
)
private val CHAT_REGEX = Regex(
    "\\b(you|your|u|me|we|tell|say|said|talk|call|text|phone|reply|miss|love|need|want|why|what|when|how|baby|babe|yaar|sun|bata|bol|tu|tum|main|mera|tera|kya|kyun|kab)\\b|[?]",
    RegexOption.IGNORE_CASE,
)

private fun hashSeed(input: String): UInt {
    var h = 2166136261u
    for (ch in input) {
        h = h xor ch.code.toUInt()
        h *= 16777619u
    }
    return h
}

private fun nextRand(state: UIntArray): Float {
    var a = state[0] + 0x6d2b79f5u
    state[0] = a
    var t = (a xor (a shr 15)) * (1u or a)
    t = t xor (t + ((t xor (t shr 7)) * (61u or t)))
    return ((t xor (t shr 14)).toFloat() / 4294967296f)
}

/** Deterministic per-song Dispatch card director (ported from wavr-desktop). */
private fun buildDispatchPlan(lines: List<LyricLine>, artist: String): List<DispatchKind> {
    if (lines.isEmpty()) return emptyList()
    val first = lines.firstOrNull { it.text.isNotBlank() }?.text.orEmpty()
    val totalMs = lines.lastOrNull()?.timeMs ?: 0L
    val rng = uintArrayOf(hashSeed("$artist|$first|${lines.size}|${totalMs / 1000L}"))
    val all = DispatchKind.entries
    var last = DispatchKind.TYPE
    return lines.mapIndexed { idx, line ->
        val text = line.text
        val pick = when {
            text.isBlank() -> DispatchKind.TYPE
            ROUTE_REGEX.containsMatchIn(text) -> DispatchKind.ROUTE
            MUSIC_REGEX.containsMatchIn(text) -> if (nextRand(rng) < 0.65f) DispatchKind.RECORD else DispatchKind.VOICE
            EVENT_REGEX.containsMatchIn(text) -> DispatchKind.TICKET
            CHAT_REGEX.containsMatchIn(text) && nextRand(rng) < 0.72f -> DispatchKind.MESSAGE
            else -> {
                val roll = (nextRand(rng) * all.size).toInt().coerceIn(0, all.lastIndex)
                all[roll]
            }
        }
        val finalKind = if (idx > 0 && pick == last && pick != DispatchKind.MESSAGE && pick != DispatchKind.TYPE) {
            all[(pick.ordinal + 1) % all.size]
        } else {
            pick
        }
        last = finalKind
        finalKind
    }
}

private fun formatStamp(ms: Long): String {
    val sec = (ms / 1000L).coerceAtLeast(0L)
    return "${sec / 60L}:${(sec % 60L).toString().padStart(2, '0')}"
}

/**
 * Mobile-optimized Dispatch lyrics theme ported from wavr-desktop.
 * Renders synced lyrics as sleek, song-seeded interactive story cards
 * (route map, spinning vinyl record, chat bubble, voice wave, ticket pass, editorial type).
 */
@Composable
fun DispatchLyricsPanel(
    lines: List<LyricLine>,
    trackKey: String,
    artist: String,
    artworkUrl: String?,
    accent: Color,
    positionMs: Long,
    isPlaying: Boolean,
    looking: Boolean,
    onSeekToLine: (LyricLine) -> Unit,
    onCycleTheme: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spokenLines = remember(lines) { lines.filter { it.text.isNotBlank() } }
    val plan = remember(trackKey, artist, spokenLines) { buildDispatchPlan(spokenLines, artist) }
    val idx = activeLyricIndex(spokenLines, positionMs)
    val current = spokenLines.getOrNull(idx)
    val prev = spokenLines.getOrNull(idx - 1)
    val next = spokenLines.getOrNull(idx + 1)
    val kind = plan.getOrElse(idx) { DispatchKind.TYPE }

    val nextStartMs = next?.timeMs ?: ((current?.timeMs ?: positionMs) + 3_500L)
    val spanMs = (nextStartMs - (current?.timeMs ?: positionMs)).coerceIn(900L, 9_000L)
    val lineProgress = if (current != null) {
        ((positionMs - current.timeMs).toFloat() / spanMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Box(modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            if (spokenLines.isEmpty()) {
                Text(
                    text = if (looking) "Loading lyrics…" else "No synced lyrics",
                    color = Color.White.copy(alpha = 0.70f),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                )
            } else {
                // Previous lyric whisper
                if (prev != null) {
                    Text(
                        text = prev.text,
                        color = Color.White.copy(alpha = 0.42f),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth(0.9f)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) { onSeekToLine(prev) }
                            .padding(vertical = 10.dp),
                    )
                } else {
                    Spacer(Modifier.height(28.dp))
                }

                Spacer(Modifier.height(8.dp))

                // Active animated Dispatch story card
                AnimatedContent(
                    targetState = idx to kind,
                    transitionSpec = {
                        (slideInVertically(
                            animationSpec = spring(dampingRatio = 0.84f, stiffness = 280f),
                        ) { it / 4 } + fadeIn(tween(240)) + scaleIn(tween(260), initialScale = 0.94f))
                            .togetherWith(
                                slideOutVertically(tween(180)) { -it / 5 } + fadeOut(tween(160)),
                            )
                    },
                    label = "dispatchCard",
                    modifier = Modifier.fillMaxWidth(),
                ) { (targetIdx, targetKind) ->
                    val targetLine = spokenLines.getOrNull(targetIdx) ?: return@AnimatedContent
                    val lineNextMs = spokenLines.getOrNull(targetIdx + 1)?.timeMs
                        ?: (targetLine.timeMs + 3_500L)
                    val targetSpan = (lineNextMs - targetLine.timeMs).coerceIn(900L, 9_000L)
                    val highlighted = remember(targetLine, positionMs, targetSpan) {
                        buildWordHighlight(targetLine, positionMs, targetSpan, accent)
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) { onSeekToLine(targetLine) },
                        contentAlignment = Alignment.Center,
                    ) {
                        when (targetKind) {
                            DispatchKind.ROUTE -> DispatchRouteCard(
                                text = highlighted,
                                progress = if (targetIdx == idx) lineProgress else 0f,
                                timeMs = targetLine.timeMs,
                                accent = accent,
                            )
                            DispatchKind.RECORD -> DispatchRecordCard(
                                text = highlighted,
                                artist = artist,
                                artworkUrl = artworkUrl,
                                isPlaying = isPlaying && targetIdx == idx,
                                accent = accent,
                            )
                            DispatchKind.MESSAGE -> DispatchMessageCard(
                                text = highlighted,
                                artist = artist,
                                artworkUrl = artworkUrl,
                                timeMs = targetLine.timeMs,
                                accent = accent,
                            )
                            DispatchKind.VOICE -> DispatchVoiceCard(
                                text = highlighted,
                                progress = if (targetIdx == idx) lineProgress else 0f,
                                isPlaying = isPlaying && targetIdx == idx,
                                accent = accent,
                            )
                            DispatchKind.TICKET -> DispatchTicketCard(
                                text = highlighted,
                                artist = artist,
                                timeMs = targetLine.timeMs,
                                accent = accent,
                            )
                            DispatchKind.TYPE -> DispatchTypeCard(
                                text = highlighted,
                                accent = accent,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                // Upcoming lyric preview
                if (next != null) {
                    Text(
                        text = next.text,
                        color = Color.White.copy(alpha = 0.50f),
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth(0.9f)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) { onSeekToLine(next) }
                            .padding(vertical = 10.dp),
                    )
                } else {
                    Spacer(Modifier.height(28.dp))
                }
            }
        }

        LyricsThemeChip(
            current = LyricsTheme.DISPATCH,
            onCycle = onCycleTheme,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 6.dp, end = 6.dp),
        )
    }
}

private fun buildWordHighlight(
    line: LyricLine,
    positionMs: Long,
    spanMs: Long,
    accent: Color,
) = buildAnnotatedString {
    val activeColor = Color.White
    val dimColor = Color.White.copy(alpha = 0.42f)
    if (line.words.isNotEmpty()) {
        line.words.forEachIndexed { i, w ->
            if (i > 0) append(' ')
            val lit = positionMs >= w.startMs
            withStyle(
                SpanStyle(
                    color = if (lit) activeColor else dimColor,
                    fontWeight = if (lit) FontWeight.Bold else FontWeight.SemiBold,
                ),
            ) { append(w.text) }
        }
    } else {
        val tokens = line.text.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val starts = weightedWordStarts(tokens, line.timeMs, spanMs)
        tokens.forEachIndexed { i, tok ->
            if (i > 0) append(' ')
            val lit = positionMs >= starts[i]
            withStyle(
                SpanStyle(
                    color = if (lit) activeColor else dimColor,
                    fontWeight = if (lit) FontWeight.Bold else FontWeight.SemiBold,
                ),
            ) { append(tok) }
        }
    }
}

@Composable
private fun DispatchRouteCard(
    text: androidx.compose.ui.text.AnnotatedString,
    progress: Float,
    timeMs: Long,
    accent: Color,
) {
    val shape = RoundedCornerShape(26.dp)
    val routeColor = lerp(Color(0xFF7B8BFF), accent, 0.55f)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xE6181A28), Color(0xF20C0D16))))
            .border(1.dp, Color.White.copy(alpha = 0.18f), shape),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(86.dp)
                .background(Color(0xFF1D2132)),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val gridColor = Color.White.copy(alpha = 0.06f)
                val cols = 8
                val rows = 4
                for (i in 1 until cols) {
                    val x = size.width * i / cols
                    drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.dp.toPx())
                }
                for (j in 1 until rows) {
                    val y = size.height * j / rows
                    drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                }
                val start = Offset(size.width * 0.12f, size.height * 0.72f)
                val c1 = Offset(size.width * 0.36f, size.height * 0.20f)
                val c2 = Offset(size.width * 0.62f, size.height * 0.80f)
                val end = Offset(size.width * 0.88f, size.height * 0.30f)
                val fullPath = Path().apply {
                    moveTo(start.x, start.y)
                    cubicTo(c1.x, c1.y, c2.x, c2.y, end.x, end.y)
                }
                drawPath(
                    fullPath,
                    Color.White.copy(alpha = 0.20f),
                    style = Stroke(width = 3.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f)), cap = StrokeCap.Round),
                )
                val t = progress.coerceIn(0f, 1f)
                val inv = 1f - t
                val px = inv * inv * inv * start.x + 3 * inv * inv * t * c1.x + 3 * inv * t * t * c2.x + t * t * t * end.x
                val py = inv * inv * inv * start.y + 3 * inv * inv * t * c1.y + 3 * inv * t * t * c2.y + t * t * t * end.y
                drawCircle(routeColor.copy(alpha = 0.28f), radius = 14.dp.toPx(), center = Offset(px, py))
                drawCircle(routeColor, radius = 6.5.dp.toPx(), center = Offset(px, py))
                drawCircle(Color.White, radius = 3.dp.toPx(), center = Offset(px, py))
            }
            Row(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.52f))
                    .padding(horizontal = 9.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(Icons.Rounded.Place, null, tint = routeColor, modifier = Modifier.size(12.dp))
                Text(
                    if (progress >= 0.92f) "Arrived" else "${((1f - progress) * 4 + 1).toInt()} min",
                    color = Color.White,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
            Text(
                "DISPATCH · ${formatStamp(timeMs)}",
                color = routeColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp,
            )
            Spacer(Modifier.height(6.dp))
            Text(text, fontSize = 21.sp, lineHeight = 27.sp)
        }
    }
}

@Composable
private fun DispatchRecordCard(
    text: androidx.compose.ui.text.AnnotatedString,
    artist: String,
    artworkUrl: String?,
    isPlaying: Boolean,
    accent: Color,
) {
    val infinite = rememberInfiniteTransition(label = "vinyl")
    val spin by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(7500, easing = LinearEasing), RepeatMode.Restart),
        label = "vinylSpin",
    )
    val shape = RoundedCornerShape(26.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.linearGradient(listOf(lerp(Color(0xFF2D223A), accent, 0.25f), Color(0xF012131A))))
            .border(1.dp, Color.White.copy(alpha = 0.20f), shape)
            .padding(horizontal = 16.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(68.dp)
                .graphicsLayer { if (isPlaying) rotationZ = spin }
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(Color(0xFF0A0A0F), Color(0xFF282834), Color(0xFF0D0D14), Color(0xFF333344)),
                    ),
                )
                .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (!artworkUrl.isNullOrBlank()) {
                AsyncImage(
                    model = artworkUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(30.dp).clip(CircleShape),
                )
            }
            Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFF0C0C12)).border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                artist.uppercase(),
                color = lerp(Color(0xFFF3B2D4), accent, 0.4f),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(5.dp))
            Text(text, fontSize = 19.sp, lineHeight = 25.sp)
        }
    }
}

@Composable
private fun DispatchMessageCard(
    text: androidx.compose.ui.text.AnnotatedString,
    artist: String,
    artworkUrl: String?,
    timeMs: Long,
    accent: Color,
) {
    val bubbleShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomEnd = 24.dp, bottomStart = 6.dp)
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(accent.copy(alpha = 0.35f)),
            contentAlignment = Alignment.Center,
        ) {
            if (!artworkUrl.isNullOrBlank()) {
                AsyncImage(artworkUrl, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Text(artist.firstOrNull()?.uppercase() ?: "W", color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
        Column(
            Modifier
                .weight(1f)
                .clip(bubbleShape)
                .background(Brush.linearGradient(listOf(lerp(Color(0xFF284D8E), accent, 0.35f), Color(0xEB1A2640))))
                .border(1.dp, Color.White.copy(alpha = 0.22f), bubbleShape)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    artist,
                    color = Color(0xFFCAE1FF),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(formatStamp(timeMs), color = Color.White.copy(alpha = 0.6f), fontSize = 10.5.sp)
            }
            Spacer(Modifier.height(6.dp))
            Text(text, fontSize = 20.sp, lineHeight = 26.sp)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                Text("Read", color = Color(0xFFCDE9FF).copy(alpha = 0.78f), fontSize = 10.5.sp)
                Spacer(Modifier.width(3.dp))
                Icon(Icons.Rounded.DoneAll, null, tint = Color(0xFFB3E6FF), modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
private fun DispatchVoiceCard(
    text: androidx.compose.ui.text.AnnotatedString,
    progress: Float,
    isPlaying: Boolean,
    accent: Color,
) {
    val infinite = rememberInfiniteTransition(label = "voice")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 6.2831855f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart),
        label = "voicePhase",
    )
    val shape = RoundedCornerShape(26.dp)
    val waveTint = lerp(Color(0xFF7FD1FF), accent, 0.4f)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xEA122A3A), Color(0xF00B131C))))
            .border(1.dp, waveTint.copy(alpha = 0.34f), shape)
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Text(text, fontSize = 20.sp, lineHeight = 26.sp)
        Spacer(Modifier.height(14.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .height(32.dp)
                .clip(CircleShape)
                .background(Color(0xFF15374B))
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Rounded.GraphicEq, null, tint = waveTint, modifier = Modifier.size(16.dp))
            Canvas(Modifier.weight(1f).height(18.dp)) {
                val bars = 26
                val gap = size.width / bars
                for (i in 0 until bars) {
                    val frac = i.toFloat() / bars
                    val amp = if (isPlaying) 0.35f + 0.65f * abs(sin(phase + i * 0.55f)) else 0.45f
                    val h = size.height * amp
                    val col = if (frac <= progress) waveTint else Color.White.copy(alpha = 0.25f)
                    drawLine(
                        col,
                        Offset(i * gap + gap / 2f, (size.height - h) / 2f),
                        Offset(i * gap + gap / 2f, (size.height + h) / 2f),
                        strokeWidth = 2.4.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
    }
}

@Composable
private fun DispatchTicketCard(
    text: androidx.compose.ui.text.AnnotatedString,
    artist: String,
    timeMs: Long,
    accent: Color,
) {
    val shape = RoundedCornerShape(24.dp)
    val c1 = lerp(Color(0xFF3E63F5), accent, 0.5f)
    val c2 = lerp(Color(0xFFE066A4), accent, 0.3f)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.linearGradient(listOf(c1.copy(alpha = 0.88f), c2.copy(alpha = 0.80f))))
            .border(1.dp, Color.White.copy(alpha = 0.40f), shape)
            .padding(horizontal = 18.dp, vertical = 18.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("ADMIT ONE · LIVE", color = Color.White.copy(alpha = 0.85f), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp)
            Text(formatStamp(timeMs), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(10.dp))
        Canvas(Modifier.fillMaxWidth().height(1.dp)) {
            drawLine(
                Color.White.copy(alpha = 0.45f),
                Offset(0f, 0f),
                Offset(size.width, 0f),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(text, fontSize = 21.sp, lineHeight = 27.sp)
        Spacer(Modifier.height(8.dp))
        Text(artist, color = Color.White.copy(alpha = 0.80f), fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun DispatchTypeCard(
    text: androidx.compose.ui.text.AnnotatedString,
    accent: Color,
) {
    val shape = RoundedCornerShape(26.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xEB1B1C27), Color(0xF50B0C12))))
            .border(1.dp, lerp(Color.White.copy(alpha = 0.22f), accent.copy(alpha = 0.45f), 0.35f), shape)
            .padding(horizontal = 24.dp, vertical = 28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = 23.sp, lineHeight = 30.sp, textAlign = TextAlign.Center)
    }
}
