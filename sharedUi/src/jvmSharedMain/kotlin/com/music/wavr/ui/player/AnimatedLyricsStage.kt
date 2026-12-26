package com.music.wavr.ui.player

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.wavr.data.lyrics.LyricLine
import com.music.wavr.data.lyrics.LyricWord
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

private fun resolveWords(line: LyricLine, nextMs: Long?): List<LyricWord> {
    if (line.words.isNotEmpty()) return line.words
    val parts = line.text.split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (parts.isEmpty()) return emptyList()
    val end = line.sungUntilMs ?: nextMs ?: (line.timeMs + 3600L)
    val span = (end - line.timeMs).coerceAtLeast(parts.size * 180L)
    val step = span / parts.size
    return parts.mapIndexed { i, word ->
        LyricWord(
            startMs = line.timeMs + i * step,
            endMs = line.timeMs + (i + 1) * step,
            text = word,
        )
    }
}

private fun wordHue(
    wordIdx: Int,
    lineIdx: Int,
    palette: LyricGlowPalette,
    config: LyricsVisualConfig,
): Color = when {
    config.multiColorLyrics && config.matchAlbumColor -> palette.stops[(wordIdx + lineIdx) % palette.stops.size]
    config.matchAlbumColor -> palette.primary
    else -> config.highlightColor
}

private fun pseudo01(seed: Int): Float {
    val x = sin(seed * 127.1 + 311.7) * 43758.5453123
    return (x - kotlin.math.floor(x)).toFloat()
}

@Composable
fun AnimatedLyricsStage(
    lines: List<LyricLine>,
    positionMs: () -> Long,
    isPlaying: Boolean,
    palette: LyricGlowPalette,
    config: LyricsVisualConfig,
    title: String,
    artist: String,
    onSeekToLine: (LyricLine) -> Unit,
    onBeatSeed: (Int) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var posMs by remember { mutableLongStateOf(positionMs()) }
    LaunchedEffect(isPlaying, config.style) {
        while (true) {
            withFrameMillis {
                posMs = positionMs()
            }
        }
    }

    val activeIdx = remember(lines, posMs) {
        var idx = -1
        for (i in lines.indices) {
            if (lines[i].timeMs <= posMs) idx = i else break
        }
        idx
    }
    val currentLine = lines.getOrNull(activeIdx)
    val currentWords = remember(activeIdx, lines) {
        if (currentLine == null || currentLine.isGap) emptyList()
        else resolveWords(currentLine, lines.getOrNull(activeIdx + 1)?.timeMs)
    }
    val activeWordIdx = remember(currentWords, posMs) {
        var idx = -1
        for (i in currentWords.indices) {
            if (currentWords[i].startMs <= posMs) idx = i else break
        }
        idx
    }

    LaunchedEffect(activeIdx, activeWordIdx) {
        if (activeIdx >= 0) onBeatSeed(activeIdx * 100 + activeWordIdx.coerceAtLeast(0))
    }

    val scale = config.textSizePercent / 100f
    val defaultFont = MaterialTheme.typography.headlineLarge.fontFamily ?: FontFamily.SansSerif
    val fontFamily = config.font.resolveFamily(defaultFont)

    val driftTransition = rememberInfiniteTransition(label = "camera3d")
    val drift by driftTransition.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Reverse),
        label = "camDrift",
    )

    val cameraMod = if (config.camera3d && isPlaying) {
        Modifier.graphicsLayer {
            rotationX = drift * 2.4f
            rotationY = -drift * 3.0f
            cameraDistance = 12f * density
        }
    } else Modifier

    Box(modifier = modifier.fillMaxSize().then(cameraMod)) {
        if (lines.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "No lyrics available",
                        color = Color.White.copy(alpha = 0.9f),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Tap the provider chip to try another source.",
                        color = Color.White.copy(alpha = 0.58f),
                        fontSize = 13.sp,
                    )
                }
            }
            return@Box
        }

        when (config.style) {
            LyricVisualStyle.CLASSIC -> ClassicFlowStage(
                lines, activeIdx, activeWordIdx, posMs, palette, config, fontFamily, scale, onSeekToLine,
            )
            LyricVisualStyle.BROADCAST -> BroadcastStage(
                lines, activeIdx, activeWordIdx, title, palette, config, fontFamily, scale, onSeekToLine,
            )
            LyricVisualStyle.KINETIC_GLOW -> KineticGlowStage(
                lines, activeIdx, activeWordIdx, palette, config, fontFamily, scale, onSeekToLine,
            )
            LyricVisualStyle.SHIP -> ShipStage(
                lines, activeIdx, activeWordIdx, palette, config, fontFamily, scale, onSeekToLine,
            )
            LyricVisualStyle.FISHEYE -> FisheyeStage(
                currentLine, currentWords, activeIdx, activeWordIdx, false, palette, config, fontFamily, scale,
            )
            LyricVisualStyle.FISHEYE_VISUAL -> FisheyeStage(
                currentLine, currentWords, activeIdx, activeWordIdx, true, palette, config, fontFamily, scale,
            )
            LyricVisualStyle.VISUAL -> VisualStackStage(
                lines, activeIdx, activeWordIdx, palette, config, fontFamily, scale, onSeekToLine,
            )
            LyricVisualStyle.WALL -> WallStage(
                lines, activeIdx, activeWordIdx, palette, config, fontFamily, scale, onSeekToLine,
            )
            LyricVisualStyle.CODESTYLE -> CodestyleStage(
                lines, activeIdx, activeWordIdx, false, title, palette, config, scale, onSeekToLine,
            )
            LyricVisualStyle.CODESTYLE_VISUAL -> CodestyleStage(
                lines, activeIdx, activeWordIdx, true, title, palette, config, scale, onSeekToLine,
            )
            LyricVisualStyle.BRANCHES -> BranchesStage(
                currentLine, currentWords, activeWordIdx, palette, config, fontFamily, scale,
            )
            LyricVisualStyle.WEB -> WebStage(
                currentLine, currentWords, activeWordIdx, palette, config, fontFamily, scale,
            )
            LyricVisualStyle.CONSTELLATION -> ConstellationStage(
                currentLine, currentWords, activeIdx, activeWordIdx, palette, config, fontFamily, scale,
            )
            LyricVisualStyle.MAGNETIC_RECORD -> MagneticStage(
                false, currentLine, currentWords, activeIdx, activeWordIdx, isPlaying, palette, config, fontFamily, scale,
            )
            LyricVisualStyle.MAGNETIC_ROSE -> MagneticStage(
                true, currentLine, currentWords, activeIdx, activeWordIdx, isPlaying, palette, config, fontFamily, scale,
            )
            LyricVisualStyle.MESSAGES -> MessagesStage(
                lines, activeIdx, activeWordIdx, artist, palette, config, fontFamily, scale, onSeekToLine,
            )
            LyricVisualStyle.MONEY -> MoneyStage(
                lines, activeIdx, activeWordIdx, artist, palette, config, fontFamily, scale, onSeekToLine,
            )
            LyricVisualStyle.MAP -> MapStage(
                lines, activeIdx, activeWordIdx, palette, config, fontFamily, scale, onSeekToLine,
            )
            LyricVisualStyle.NOTIFICATIONS -> NotificationsStage(
                lines, activeIdx, activeWordIdx, title, palette, config, fontFamily, scale, onSeekToLine,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MultiColorWordsRow(
    words: List<LyricWord>,
    activeWord: Int,
    lineIdx: Int,
    isCurrent: Boolean,
    isPast: Boolean,
    palette: LyricGlowPalette,
    config: LyricsVisualConfig,
    fontFamily: FontFamily,
    fontSizeSp: Float,
    withIcons: Boolean = false,
    pillActive: Boolean = false,
    center: Boolean = false,
    uppercase: Boolean = false,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(
            space = 6.dp,
            alignment = if (center) Alignment.CenterHorizontally else Alignment.Start,
        ),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        words.forEachIndexed { j, w ->
            val isNow = isCurrent && j == activeWord
            val isSung = isPast || (isCurrent && j < activeWord)
            val hue = wordHue(j, lineIdx, palette, config)
            val activeHue = if (config.multiColorLyrics && config.matchAlbumColor) hue else if (config.matchAlbumColor) palette.primary else config.highlightColor
            val icon = if (withIcons) iconForLyricWord(w.text) else null
            val display = if (uppercase) w.text.uppercase() else w.text
            val textColor = when {
                isNow && pillActive -> Color(0xFF0C0D12)
                isNow -> Color.White
                isSung -> if (config.multiColorLyrics && config.matchAlbumColor) hue else config.lyricTextColor
                else -> config.secondaryColor.copy(alpha = if (isCurrent) 0.44f else 0.34f)
            }
            val shadow = when {
                isNow && !pillActive -> Shadow(color = activeHue.copy(alpha = 0.95f), blurRadius = 26f)
                isSung && isCurrent -> Shadow(color = hue.copy(alpha = 0.45f), blurRadius = 10f)
                else -> null
            }

            Box(
                modifier = Modifier
                    .graphicsLayer {
                        if (isNow) {
                            scaleX = 1.08f
                            scaleY = 1.08f
                            translationY = -2f
                        }
                    }
                    .then(
                        if (isNow && pillActive) {
                            Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(Brush.horizontalGradient(listOf(activeHue, palette.spark)))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        } else Modifier,
                    ),
            ) {
                Text(
                    text = if (icon != null) "$icon $display" else display,
                    style = TextStyle(
                        fontFamily = fontFamily,
                        fontWeight = if (isNow) FontWeight.ExtraBold else config.font.weight,
                        fontSize = fontSizeSp.sp,
                        letterSpacing = config.font.letterSpacing,
                        lineHeight = (fontSizeSp * 1.24f).sp,
                        color = textColor,
                        shadow = shadow,
                    ),
                )
            }
        }
    }
}

@Composable
private fun ClassicFlowStage(
    lines: List<LyricLine>,
    activeIdx: Int,
    activeWord: Int,
    posMs: Long,
    palette: LyricGlowPalette,
    config: LyricsVisualConfig,
    fontFamily: FontFamily,
    scale: Float,
    onSeek: (LyricLine) -> Unit,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(activeIdx, config.autoSync) {
        if (config.autoSync && activeIdx >= 0) {
            listState.animateScrollToItem((activeIdx - 1).coerceAtLeast(0))
        }
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 140.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        itemsIndexed(lines) { i, line ->
            val isCurrent = i == activeIdx
            val dist = abs(i - activeIdx)
            val words = remember(line, i) { resolveWords(line, lines.getOrNull(i + 1)?.timeMs) }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(if (activeIdx < 0) 0.72f else if (isCurrent) 1f else (0.76f - dist * 0.14f).coerceAtLeast(0.24f))
                    .clickable { onSeek(line) },
            ) {
                if (line.isGap) {
                    GapDots(palette, isCurrent)
                } else {
                    MultiColorWordsRow(
                        words = words,
                        activeWord = if (isCurrent) activeWord else -1,
                        lineIdx = i,
                        isCurrent = isCurrent,
                        isPast = i < activeIdx,
                        palette = palette,
                        config = config,
                        fontFamily = fontFamily,
                        fontSizeSp = (if (isCurrent) 31f else 26f) * scale,
                    )
                }
            }
        }
    }
}

@Composable
private fun BroadcastStage(
    lines: List<LyricLine>,
    activeIdx: Int,
    activeWord: Int,
    title: String,
    palette: LyricGlowPalette,
    config: LyricsVisualConfig,
    fontFamily: FontFamily,
    scale: Float,
    onSeek: (LyricLine) -> Unit,
) {
    val showIdx = activeIdx.coerceAtLeast(0)
    val line = lines.getOrNull(showIdx) ?: return
    val next = lines.getOrNull(showIdx + 1)
    val words = remember(line, showIdx) { resolveWords(line, next?.timeMs) }
    Column(
        Modifier.fillMaxSize().padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            Modifier
                .clip(CircleShape)
                .background(Color(0x8814161D))
                .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(palette.primary))
            Text(
                "BROADCAST · ${title.uppercase()}",
                color = Color.White.copy(alpha = 0.9f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp,
                maxLines = 1,
            )
        }
        Spacer(Modifier.height(26.dp))
        Box(Modifier.clickable { onSeek(line) }) {
            MultiColorWordsRow(
                words, activeWord, showIdx, true, false, palette, config, fontFamily, 36f * scale,
                pillActive = true, center = true,
            )
        }
        if (next != null && !next.isGap) {
            Spacer(Modifier.height(20.dp))
            Text(
                next.text,
                color = config.secondaryColor.copy(alpha = 0.5f),
                fontFamily = fontFamily,
                fontSize = (20f * scale).sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.clickable { onSeek(next) },
            )
        }
    }
}

@Composable
private fun KineticGlowStage(
    lines: List<LyricLine>,
    activeIdx: Int,
    activeWord: Int,
    palette: LyricGlowPalette,
    config: LyricsVisualConfig,
    fontFamily: FontFamily,
    scale: Float,
    onSeek: (LyricLine) -> Unit,
) {
    val showIdx = activeIdx.coerceAtLeast(0)
    val line = lines.getOrNull(showIdx) ?: return
    val prev = lines.getOrNull(showIdx - 1)
    val next = lines.getOrNull(showIdx + 1)
    val words = remember(line, showIdx) { resolveWords(line, next?.timeMs) }
    val glowColor = palette.stops[activeWord.coerceAtLeast(0) % palette.stops.size]
    Box(Modifier.fillMaxSize().padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(280.dp)
                .blur(76.dp)
                .background(Brush.radialGradient(listOf(glowColor.copy(alpha = 0.48f), Color.Transparent))),
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
            if (prev != null && !prev.isGap) {
                Text(prev.text, color = config.secondaryColor.copy(alpha = 0.34f), fontFamily = fontFamily, fontSize = (18f * scale).sp, textAlign = TextAlign.Center)
            }
            Box(Modifier.clickable { onSeek(line) }) {
                MultiColorWordsRow(words, activeWord, showIdx, true, false, palette, config, fontFamily, 38f * scale, center = true)
            }
            if (next != null && !next.isGap) {
                Text(next.text, color = config.secondaryColor.copy(alpha = 0.40f), fontFamily = fontFamily, fontSize = (18f * scale).sp, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun ShipStage(
    lines: List<LyricLine>,
    activeIdx: Int,
    activeWord: Int,
    palette: LyricGlowPalette,
    config: LyricsVisualConfig,
    fontFamily: FontFamily,
    scale: Float,
    onSeek: (LyricLine) -> Unit,
) {
    val start = (activeIdx - 2).coerceAtLeast(0)
    val slice = lines.subList(start, (start + 5).coerceAtMost(lines.size))
    val inf = rememberInfiniteTransition(label = "ship")
    val sway by inf.animateFloat(-1f, 1f, infiniteRepeatable(tween(8000, easing = LinearEasing), RepeatMode.Reverse), label = "sway")
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp)
            .graphicsLayer {
                rotationY = sway * 11f
                rotationX = 6f
                cameraDistance = 12f * density
            },
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        slice.forEachIndexed { offset, line ->
            val idx = start + offset
            val isCurrent = idx == activeIdx
            val words = remember(line, idx) { resolveWords(line, lines.getOrNull(idx + 1)?.timeMs) }
            Box(Modifier.alpha(if (isCurrent) 1f else 0.36f).clickable { onSeek(line) }) {
                MultiColorWordsRow(
                    words, if (isCurrent) activeWord else -1, idx, isCurrent, idx < activeIdx,
                    palette, config, fontFamily, (if (isCurrent) 34f else 22f) * scale, center = true,
                )
            }
        }
    }
}

@Composable
private fun FisheyeStage(
    line: LyricLine?,
    words: List<LyricWord>,
    activeIdx: Int,
    activeWord: Int,
    withIcons: Boolean,
    palette: LyricGlowPalette,
    config: LyricsVisualConfig,
    fontFamily: FontFamily,
    scale: Float,
) {
    if (line == null || words.isEmpty()) return
    val center = activeWord.coerceIn(0, words.lastIndex)
    val slots = listOf(center - 1, center, center + 1)
    Column(
        Modifier.fillMaxSize().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        slots.forEachIndexed { pos, idx ->
            val w = words.getOrNull(idx)
            if (w == null) {
                Spacer(Modifier.height(32.dp))
                return@forEachIndexed
            }
            val isCenter = pos == 1
            val c = wordHue(idx, activeIdx, palette, config)
            val icon = if (withIcons) iconForLyricWord(w.text) else null
            val txt = if (icon != null) "$icon ${w.text}" else w.text
            Box(
                modifier = Modifier
                    .graphicsLayer {
                        if (isCenter && withIcons) rotationZ = -2f
                        scaleX = if (isCenter) 1.06f else 0.84f
                        scaleY = if (isCenter) 1.06f else 0.84f
                    }
                    .then(
                        if (isCenter && withIcons) {
                            Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(Brush.horizontalGradient(listOf(Color.White, c)))
                                .padding(horizontal = 18.dp, vertical = 6.dp)
                        } else Modifier,
                    ),
            ) {
                Text(
                    txt,
                    textAlign = TextAlign.Center,
                    style = TextStyle(
                        fontFamily = fontFamily,
                        fontWeight = if (isCenter) FontWeight.Black else FontWeight.SemiBold,
                        fontSize = ((if (isCenter) 52f else 26f) * scale).sp,
                        color = if (isCenter) (if (withIcons) Color(0xFF0B0C10) else Color.White) else config.secondaryColor.copy(alpha = 0.4f),
                        shadow = if (isCenter && !withIcons) Shadow(c.copy(alpha = 0.92f), blurRadius = 32f) else null,
                    ),
                )
            }
        }
    }
}

@Composable
private fun VisualStackStage(
    lines: List<LyricLine>,
    activeIdx: Int,
    activeWord: Int,
    palette: LyricGlowPalette,
    config: LyricsVisualConfig,
    fontFamily: FontFamily,
    scale: Float,
    onSeek: (LyricLine) -> Unit,
) {
    val start = (activeIdx - 1).coerceAtLeast(0)
    val slice = lines.subList(start, (start + 4).coerceAtMost(lines.size))
    Column(
        Modifier.fillMaxSize().padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        slice.forEachIndexed { offset, line ->
            val idx = start + offset
            val isCurrent = idx == activeIdx
            val words = remember(line, idx) { resolveWords(line, lines.getOrNull(idx + 1)?.timeMs) }
            Box(Modifier.alpha(if (isCurrent) 1f else 0.36f).clickable { onSeek(line) }) {
                MultiColorWordsRow(
                    words, if (isCurrent) activeWord else -1, idx, isCurrent, idx < activeIdx,
                    palette, config, fontFamily, (if (isCurrent) 34f else 22f) * scale,
                    withIcons = true, pillActive = isCurrent, center = true,
                )
            }
        }
    }
}

@Composable
private fun WallStage(
    lines: List<LyricLine>,
    activeIdx: Int,
    activeWord: Int,
    palette: LyricGlowPalette,
    config: LyricsVisualConfig,
    fontFamily: FontFamily,
    scale: Float,
    onSeek: (LyricLine) -> Unit,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(activeIdx, config.autoSync) {
        if (config.autoSync && activeIdx >= 0) listState.animateScrollToItem((activeIdx - 2).coerceAtLeast(0))
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 28.dp, bottom = 140.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        itemsIndexed(lines) { i, line ->
            val isCurrent = i == activeIdx
            val words = remember(line, i) { resolveWords(line, lines.getOrNull(i + 1)?.timeMs) }
            Box(Modifier.alpha(if (isCurrent) 1f else 0.30f).clickable { onSeek(line) }) {
                MultiColorWordsRow(
                    words, if (isCurrent) activeWord else -1, i, isCurrent, i < activeIdx,
                    palette, config, fontFamily, (if (isCurrent) 30f else 22f) * scale,
                    center = true, uppercase = true,
                )
            }
        }
    }
}

@Composable
private fun CodestyleStage(
    lines: List<LyricLine>,
    activeIdx: Int,
    activeWord: Int,
    withIcons: Boolean,
    title: String,
    palette: LyricGlowPalette,
    config: LyricsVisualConfig,
    scale: Float,
    onSeek: (LyricLine) -> Unit,
) {
    val start = (activeIdx - 3).coerceAtLeast(0)
    val slice = lines.subList(start, (start + 7).coerceAtMost(lines.size))
    Column(
        Modifier.fillMaxSize().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFFFF5F56)))
            Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFFFFBD2E)))
            Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFF27C93F)))
            Spacer(Modifier.width(6.dp))
            Text("${title.lowercase().replace(' ', '_')}.lyrics", color = Color.White.copy(alpha = 0.5f), fontFamily = FontFamily.Monospace, fontSize = 11.sp)
        }
        slice.forEachIndexed { offset, line ->
            val idx = start + offset
            val isCurrent = idx == activeIdx
            val words = remember(line, idx) { resolveWords(line, lines.getOrNull(idx + 1)?.timeMs) }
            Row(
                Modifier.fillMaxWidth().alpha(if (isCurrent) 1f else 0.44f).clickable { onSeek(line) },
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    (idx + 1).toString().padStart(2, '0'),
                    color = Color.White.copy(alpha = 0.35f),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                )
                MultiColorWordsRow(
                    words, if (isCurrent) activeWord else -1, idx, isCurrent, idx < activeIdx,
                    palette, config, FontFamily.Monospace, 19f * scale, withIcons = withIcons,
                )
            }
        }
    }
}

@Composable
private fun BranchesStage(
    line: LyricLine?,
    words: List<LyricWord>,
    activeWord: Int,
    palette: LyricGlowPalette,
    config: LyricsVisualConfig,
    fontFamily: FontFamily,
    scale: Float,
) {
    if (line == null || words.isEmpty()) return
    Box(Modifier.fillMaxSize().padding(horizontal = 28.dp), contentAlignment = Alignment.CenterStart) {
        Canvas(Modifier.fillMaxSize()) {
            val x = 18.dp.toPx()
            drawLine(
                brush = Brush.verticalGradient(listOf(Color.Transparent, palette.primary, palette.secondary, Color.Transparent)),
                start = Offset(x, size.height * 0.14f),
                end = Offset(x, size.height * 0.86f),
                strokeWidth = 2.5.dp.toPx(),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            words.forEachIndexed { i, w ->
                val lit = i <= activeWord
                val now = i == activeWord
                val c = palette.stops[i % palette.stops.size]
                Row(
                    Modifier.padding(start = (14 + (i % 2) * 18).dp).alpha(if (lit) 1f else 0.36f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(Modifier.width(20.dp).height(2.dp).background(if (lit) c else Color.White.copy(alpha = 0.25f)))
                    Box(Modifier.size(if (now) 12.dp else 8.dp).clip(CircleShape).background(if (lit) c else Color.White.copy(alpha = 0.35f)))
                    Text(
                        w.text,
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontWeight = if (now) FontWeight.ExtraBold else FontWeight.Bold,
                            fontSize = ((if (now) 32f else 24f) * scale).sp,
                            color = if (now) Color.White else if (lit) c else config.secondaryColor,
                            shadow = if (now) Shadow(c.copy(alpha = 0.9f), blurRadius = 22f) else null,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun WebStage(
    line: LyricLine?,
    words: List<LyricWord>,
    activeWord: Int,
    palette: LyricGlowPalette,
    config: LyricsVisualConfig,
    fontFamily: FontFamily,
    scale: Float,
) {
    if (line == null || words.isEmpty()) return
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wPx = constraints.maxWidth.toFloat()
        val hPx = constraints.maxHeight.toFloat()
        val cx = wPx / 2f
        val cy = hPx / 2f
        val pts = words.indices.map { i ->
            val angle = (i.toFloat() / words.size.coerceAtLeast(1)) * (2f * PI.toFloat()) - (PI.toFloat() / 2f)
            val r = minOf(wPx, hPx) * (0.28f + (i % 2) * 0.08f)
            Offset(cx + cos(angle) * r, cy + sin(angle) * r)
        }
        Canvas(Modifier.fillMaxSize()) {
            pts.forEachIndexed { i, p ->
                val next = pts[(i + 1) % pts.size]
                val lit = i <= activeWord
                val c = palette.stops[i % palette.stops.size]
                drawLine(if (lit) c else Color.White.copy(alpha = 0.18f), Offset(cx, cy), p, strokeWidth = if (i == activeWord) 3f else 1.5f)
                drawLine(Color.White.copy(alpha = 0.16f), p, next, strokeWidth = 1.2f)
            }
            drawCircle(palette.spark, radius = 6f, center = Offset(cx, cy))
        }
        words.forEachIndexed { i, w ->
            val p = pts[i]
            val now = i == activeWord
            val c = palette.stops[i % palette.stops.size]
            Text(
                w.text,
                modifier = Modifier.offset { IntOffset((p.x - 40f).roundToInt(), (p.y - 18f).roundToInt()) },
                style = TextStyle(
                    fontFamily = fontFamily,
                    fontWeight = if (now) FontWeight.ExtraBold else FontWeight.SemiBold,
                    fontSize = ((if (now) 24f else 16f) * scale).sp,
                    color = if (now) Color.White else if (i < activeWord) c else config.secondaryColor.copy(alpha = 0.4f),
                    shadow = if (now) Shadow(c, blurRadius = 22f) else null,
                ),
            )
        }
    }
}

@Composable
private fun ConstellationStage(
    line: LyricLine?,
    words: List<LyricWord>,
    activeIdx: Int,
    activeWord: Int,
    palette: LyricGlowPalette,
    config: LyricsVisualConfig,
    fontFamily: FontFamily,
    scale: Float,
) {
    if (line == null || words.isEmpty()) return
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wPx = constraints.maxWidth.toFloat()
        val hPx = constraints.maxHeight.toFloat()
        val pts = words.indices.map { i ->
            val x = wPx * (0.14f + (i.toFloat() / (words.size - 1).coerceAtLeast(1)) * 0.72f)
            val y = hPx * (0.24f + pseudo01(activeIdx * 31 + i * 7) * 0.50f)
            Offset(x, y)
        }
        Canvas(Modifier.fillMaxSize()) {
            for (i in 1 until pts.size) {
                val lit = i <= activeWord
                val c = palette.stops[i % palette.stops.size]
                drawLine(
                    if (lit) c.copy(alpha = 0.9f) else Color.White.copy(alpha = 0.22f),
                    pts[i - 1],
                    pts[i],
                    strokeWidth = if (lit) 2.5f else 1.2f,
                )
            }
        }
        words.forEachIndexed { i, w ->
            val p = pts[i]
            val now = i == activeWord
            val lit = i <= activeWord
            val c = palette.stops[i % palette.stops.size]
            Column(
                modifier = Modifier.offset { IntOffset((p.x - 36f).roundToInt(), (p.y - 28f).roundToInt()) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("✦", color = if (lit) c else Color.White.copy(alpha = 0.45f), fontSize = if (now) 18.sp else 11.sp)
                Text(
                    w.text,
                    style = TextStyle(
                        fontFamily = fontFamily,
                        fontWeight = if (now) FontWeight.ExtraBold else FontWeight.SemiBold,
                        fontSize = ((if (now) 26f else 16f) * scale).sp,
                        color = if (now) Color.White else if (lit) c else config.secondaryColor.copy(alpha = 0.42f),
                        shadow = if (now) Shadow(c, blurRadius = 24f) else null,
                    ),
                )
            }
        }
    }
}

@Composable
private fun MagneticStage(
    isRose: Boolean,
    line: LyricLine?,
    words: List<LyricWord>,
    activeIdx: Int,
    activeWord: Int,
    isPlaying: Boolean,
    palette: LyricGlowPalette,
    config: LyricsVisualConfig,
    fontFamily: FontFamily,
    scale: Float,
) {
    var touch by remember { mutableStateOf<Offset?>(null) }
    val inf = rememberInfiniteTransition(label = "magnetic")
    val spin by inf.animateFloat(
        0f, (2f * PI).toFloat(),
        infiniteRepeatable(tween(if (isRose) 22000 else 14000, easing = LinearEasing), RepeatMode.Restart),
        label = "magSpin",
    )
    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { touch = it },
                    onDrag = { change, _ -> touch = change.position },
                    onDragEnd = { touch = null },
                    onDragCancel = { touch = null },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val span = minOf(size.width, size.height) * 0.44f
            val count = 260
            val rot = if (isPlaying) spin else spin * 0.1f
            for (i in 0 until count) {
                val t = i.toFloat() / count
                val theta = i * 2.39996f + rot
                val r = if (isRose) {
                    val petal = abs(cos(2.5f * theta))
                    span * (0.14f + 0.86f * petal * sqrt(t))
                } else {
                    val ring = (t * 10).toInt() + 1
                    span * (0.18f + ring * 0.08f)
                }
                var bx = cx + cos(theta) * r
                var by = cy + sin(theta) * r
                val pt = touch
                if (pt != null) {
                    val dx = bx - pt.x
                    val dy = by - pt.y
                    val d = hypot(dx, dy)
                    if (d < 160f && d > 1f) {
                        val push = (1f - d / 160f) * 48f
                        bx += (dx / d) * push
                        by += (dy / d) * push
                    }
                }
                drawCircle(
                    color = palette.stops[i % palette.stops.size],
                    radius = if (isRose) 3.4f else 2.8f,
                    center = Offset(bx, by),
                    alpha = 0.56f,
                )
            }
        }
        if (line != null && words.isNotEmpty()) {
            Box(Modifier.padding(horizontal = 24.dp)) {
                MultiColorWordsRow(
                    words, activeWord, activeIdx, true, false, palette, config, fontFamily, 34f * scale, center = true,
                )
            }
        }
    }
}

@Composable
private fun MessagesStage(
    lines: List<LyricLine>,
    activeIdx: Int,
    activeWord: Int,
    artist: String,
    palette: LyricGlowPalette,
    config: LyricsVisualConfig,
    fontFamily: FontFamily,
    scale: Float,
    onSeek: (LyricLine) -> Unit,
) {
    val start = (activeIdx - 3).coerceAtLeast(0)
    val end = (activeIdx + 1).coerceIn(start + 1, lines.size)
    val slice = lines.subList(start, end)
    Column(
        Modifier.fillMaxSize().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        Text(
            artist,
            color = Color.White.copy(alpha = 0.6f),
            fontSize = 12.sp,
            modifier = Modifier.align(Alignment.CenterHorizontally).clip(CircleShape).background(Color.White.copy(alpha = 0.1f)).padding(horizontal = 12.dp, vertical = 4.dp),
        )
        slice.forEachIndexed { offset, line ->
            val idx = start + offset
            val outgoing = idx % 2 == 1
            val isCurrent = idx == activeIdx
            val c = palette.stops[idx % palette.stops.size]
            val words = remember(line, idx) { resolveWords(line, lines.getOrNull(idx + 1)?.timeMs) }
            Box(
                Modifier
                    .align(if (outgoing) Alignment.End else Alignment.Start)
                    .alpha(if (isCurrent) 1f else 0.68f)
                    .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = if (outgoing) 20.dp else 6.dp, bottomEnd = if (outgoing) 6.dp else 20.dp))
                    .background(if (outgoing) c.copy(alpha = 0.72f) else Color(0xAA191B23))
                    .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(20.dp))
                    .clickable { onSeek(line) }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                MultiColorWordsRow(
                    words, if (isCurrent) activeWord else -1, idx, isCurrent, idx < activeIdx,
                    palette, config, fontFamily, 20f * scale,
                )
            }
        }
    }
}

@Composable
private fun MoneyStage(
    lines: List<LyricLine>,
    activeIdx: Int,
    activeWord: Int,
    artist: String,
    palette: LyricGlowPalette,
    config: LyricsVisualConfig,
    fontFamily: FontFamily,
    scale: Float,
    onSeek: (LyricLine) -> Unit,
) {
    val start = (activeIdx - 2).coerceAtLeast(0)
    val end = (activeIdx + 1).coerceIn(start + 1, lines.size)
    val slice = lines.subList(start, end)
    Column(
        Modifier.fillMaxSize().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        slice.forEachIndexed { offset, line ->
            val idx = start + offset
            val isCurrent = idx == activeIdx
            val c = palette.stops[idx % palette.stops.size]
            val words = remember(line, idx) { resolveWords(line, lines.getOrNull(idx + 1)?.timeMs) }
            Column(
                Modifier
                    .fillMaxWidth()
                    .alpha(if (isCurrent) 1f else 0.56f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xAA12141C))
                    .border(1.dp, if (isCurrent) c.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.16f), RoundedCornerShape(18.dp))
                    .clickable { onSeek(line) }
                    .padding(14.dp),
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(artist.uppercase(), color = c, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text("${'$'}${(idx + 1) * 1.25 + 4.99}", color = Color.White.copy(alpha = 0.8f), fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                }
                Spacer(Modifier.height(6.dp))
                MultiColorWordsRow(words, if (isCurrent) activeWord else -1, idx, isCurrent, idx < activeIdx, palette, config, fontFamily, 20f * scale)
            }
        }
    }
}

@Composable
private fun MapStage(
    lines: List<LyricLine>,
    activeIdx: Int,
    activeWord: Int,
    palette: LyricGlowPalette,
    config: LyricsVisualConfig,
    fontFamily: FontFamily,
    scale: Float,
    onSeek: (LyricLine) -> Unit,
) {
    val start = (activeIdx - 2).coerceAtLeast(0)
    val end = (activeIdx + 1).coerceIn(start + 1, lines.size)
    val slice = lines.subList(start, end)
    val anchors = listOf(Pair(0.24f, 0.70f), Pair(0.50f, 0.48f), Pair(0.74f, 0.28f))
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wPx = constraints.maxWidth.toFloat()
        val hPx = constraints.maxHeight.toFloat()
        Canvas(Modifier.fillMaxSize()) {
            val step = 42.dp.toPx()
            var x = 0f
            while (x < size.width) {
                drawLine(Color.White.copy(alpha = 0.06f), Offset(x, 0f), Offset(x, size.height), 1f)
                x += step
            }
            var y = 0f
            while (y < size.height) {
                drawLine(Color.White.copy(alpha = 0.06f), Offset(0f, y), Offset(size.width, y), 1f)
                y += step
            }
            val path = Path().apply {
                moveTo(size.width * 0.12f, size.height * 0.82f)
                quadraticBezierTo(size.width * 0.35f, size.height * 0.60f, size.width * 0.50f, size.height * 0.48f)
                quadraticBezierTo(size.width * 0.68f, size.height * 0.34f, size.width * 0.88f, size.height * 0.20f)
            }
            drawPath(path, palette.primary.copy(alpha = 0.75f), style = Stroke(4f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 12f))))
        }
        slice.forEachIndexed { slot, line ->
            val idx = start + slot
            val isCurrent = idx == activeIdx
            val c = palette.stops[idx % palette.stops.size]
            val (fx, fy) = anchors[slot % anchors.size]
            val words = remember(line, idx) { resolveWords(line, lines.getOrNull(idx + 1)?.timeMs) }
            Column(
                modifier = Modifier
                    .offset { IntOffset((wPx * fx - 120f).roundToInt().coerceAtLeast(8), (hPx * fy - 56f).roundToInt()) }
                    .alpha(if (isCurrent) 1f else 0.58f)
                    .clickable { onSeek(line) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xBB0D1018))
                        .border(1.dp, c.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    MultiColorWordsRow(words, if (isCurrent) activeWord else -1, idx, isCurrent, idx < activeIdx, palette, config, fontFamily, 16f * scale)
                }
                Spacer(Modifier.height(4.dp))
                Box(Modifier.size(12.dp).clip(CircleShape).background(c).border(2.dp, Color.White, CircleShape))
            }
        }
    }
}

@Composable
private fun NotificationsStage(
    lines: List<LyricLine>,
    activeIdx: Int,
    activeWord: Int,
    title: String,
    palette: LyricGlowPalette,
    config: LyricsVisualConfig,
    fontFamily: FontFamily,
    scale: Float,
    onSeek: (LyricLine) -> Unit,
) {
    val start = (activeIdx - 2).coerceAtLeast(0)
    val end = (activeIdx + 1).coerceIn(start + 1, lines.size)
    val slice = lines.subList(start, end).reversed()
    Column(
        Modifier.fillMaxSize().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        slice.forEachIndexed { depth, line ->
            val idx = end - 1 - depth
            val isCurrent = idx == activeIdx
            val c = palette.stops[idx % palette.stops.size]
            val words = remember(line, idx) { resolveWords(line, lines.getOrNull(idx + 1)?.timeMs) }
            Column(
                Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val s = 1f - depth * 0.04f
                        scaleX = s
                        scaleY = s
                    }
                    .alpha(if (isCurrent) 1f else (0.8f - depth * 0.18f).coerceAtLeast(0.45f))
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0xAA171A24))
                    .border(1.dp, if (isCurrent) c.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.18f), RoundedCornerShape(22.dp))
                    .clickable { onSeek(line) }
                    .padding(14.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(16.dp).clip(RoundedCornerShape(5.dp)).background(c))
                        Text(title, color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Text(if (isCurrent) "now" else "${depth}s ago", color = Color.White.copy(alpha = 0.5f), fontSize = 11.sp)
                }
                Spacer(Modifier.height(6.dp))
                MultiColorWordsRow(words, if (isCurrent) activeWord else -1, idx, isCurrent, idx < activeIdx, palette, config, fontFamily, 20f * scale)
            }
        }
    }
}

@Composable
private fun GapDots(palette: LyricGlowPalette, active: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        for (i in 0..2) {
            Box(
                Modifier
                    .size(9.dp)
                    .alpha(if (active) 0.95f else 0.35f)
                    .clip(CircleShape)
                    .background(palette.stops[i]),
            )
        }
    }
}
