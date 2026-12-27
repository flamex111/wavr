package com.music.wavr.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.wavr.data.lyrics.LyricLine
import com.music.wavr.data.lyrics.LyricWord
import com.music.wavr.data.settings.LyricColorMode
import com.music.wavr.data.settings.LyricPosition
import com.music.wavr.data.settings.LyricStyle
import kotlin.math.abs

/**
 * Original Verci-inspired kinetic lyrics renderer for wavr.
 *
 * Keeps full Devanagari / Indic script safety (generous lineHeight, Trim.None,
 * and whole-word spans so matras and conjuncts never split or clip), runs on
 * the existing 60fps [rememberLyricClock], and supports 7 selectable styles:
 * Kinetic Glow, Fisheye, Wall, Butter, Silk, Slot, and Bubble.
 */
@Composable
internal fun KineticLyricsView(
    lines: List<LyricLine>,
    subLines: List<LyricLine>?,
    trackKey: String,
    playhead: LyricPlayhead?,
    looking: Boolean,
    isPlaying: Boolean,
    active: Boolean,
    style: LyricStyle,
    scale: Float,
    colorMode: LyricColorMode,
    customColor: Int,
    position: LyricPosition,
    blurEnabled: Boolean,
    reduceMotion: Boolean,
    onSeekToLine: (Long) -> Unit,
    albumAccent: Color? = null,
    demoTimeMs: Long? = null,
    modifier: Modifier = Modifier,
) {
    val clock = if (playhead != null && demoTimeMs == null) {
        rememberLyricClock(trackKey, playhead, isPlaying, active)
    } else {
        null
    }
    val nowMs = { demoTimeMs ?: clock?.longValue ?: 0L }
    val fallbackAccent = MaterialTheme.colorScheme.primary
    val highlightColor = remember(colorMode, customColor, albumAccent, fallbackAccent) {
        when (colorMode) {
            LyricColorMode.SILVER -> Color(0xFFF2F6FA)
            LyricColorMode.ALBUM -> ensureBrightLyricColor(albumAccent ?: fallbackAccent)
            LyricColorMode.CUSTOM -> Color(customColor)
        }
    }
    val clampedScale = scale.coerceIn(0.75f, 1.5f)
    val isSynced = remember(lines) { lines.any { it.timeMs > 0L } }
    val activeIndex by remember(lines, isSynced, clock, demoTimeMs) {
        derivedStateOf {
            val t = demoTimeMs ?: clock?.longValue ?: 0L
            if (!isSynced || lines.isEmpty()) 0
            else activeLyricRows(lines, t).firstOrNull()
                ?: lines.indexOfLast { it.timeMs <= t }.coerceAtLeast(0)
        }
    }

    val alignment = when (position) {
        LyricPosition.TOP -> Alignment.TopCenter
        LyricPosition.CENTER -> Alignment.Center
        LyricPosition.BOTTOM -> Alignment.BottomCenter
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = alignment) {
        val currentLine = lines.getOrNull(activeIndex)
        val currentWords = remember(currentLine) { currentLine?.let { ensureWords(it) }.orEmpty() }
        val currentWordIdx = currentWordIndex(currentWords, nowMs()).coerceIn(0, (currentWords.size - 1).coerceAtLeast(0))

        when {
            looking && lines.isEmpty() -> {
                CircularProgressIndicator(
                    color = Color.White.copy(alpha = 0.7f),
                    strokeWidth = 2.dp,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            lines.isEmpty() -> {
                Text(
                    text = "No lyrics found",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White.copy(alpha = 0.55f),
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            style == LyricStyle.BROADCAST && currentLine != null -> {
                BroadcastSceneView(currentLine, currentWords, currentWordIdx, nowMs(), highlightColor, clampedScale, onSeekToLine)
            }
            style == LyricStyle.CODESTYLE || style == LyricStyle.CODESTYLE_VISUAL -> {
                CodestyleSceneView(
                    lines = lines,
                    activeIndex = activeIndex,
                    positionMs = nowMs(),
                    highlightColor = highlightColor,
                    scale = clampedScale,
                    showIcons = style == LyricStyle.CODESTYLE_VISUAL,
                    onSeekToLine = onSeekToLine,
                    wordsFor = ::ensureWords,
                )
            }
            style == LyricStyle.BRANCHES && currentLine != null -> {
                BranchesSceneView(currentLine, currentWords, currentWordIdx, highlightColor, clampedScale, onSeekToLine)
            }
            style == LyricStyle.WEB && currentLine != null -> {
                WebSceneView(currentLine, currentWords, currentWordIdx, highlightColor, clampedScale, onSeekToLine)
            }
            style == LyricStyle.CONSTELLATION && currentLine != null -> {
                ConstellationSceneView(currentLine, activeIndex, currentWords, currentWordIdx, highlightColor, clampedScale, onSeekToLine)
            }
            (style == LyricStyle.RECORD || style == LyricStyle.MAGNETIC_ROSE) && currentLine != null -> {
                MagneticDotSceneView(
                    line = currentLine,
                    words = currentWords,
                    currentWordIdx = currentWordIdx,
                    highlightColor = highlightColor,
                    scale = clampedScale,
                    isRose = style == LyricStyle.MAGNETIC_ROSE,
                    reduceMotion = reduceMotion,
                    onSeekToLine = onSeekToLine,
                )
            }
            style == LyricStyle.MONEY -> {
                MoneySceneView(lines, activeIndex, highlightColor, onSeekToLine)
            }
            style == LyricStyle.MAP -> {
                MapSceneView(lines, activeIndex, highlightColor, clampedScale, onSeekToLine)
            }
            style == LyricStyle.NOTIFICATIONS -> {
                NotificationsSceneView(lines, activeIndex, highlightColor, onSeekToLine)
            }
            style == LyricStyle.SHIP -> {
                ShipLyricsStage(lines, activeIndex, nowMs, highlightColor, clampedScale, reduceMotion, onSeekToLine)
            }
            style == LyricStyle.FISHEYE || style == LyricStyle.FISHEYE_VISUAL || style == LyricStyle.VISUAL -> {
                FisheyeLyricsStage(
                    lines = lines,
                    activeIndex = activeIndex,
                    positionMs = nowMs,
                    highlightColor = highlightColor,
                    scale = clampedScale,
                    position = position,
                    reduceMotion = reduceMotion,
                    showIcons = style != LyricStyle.FISHEYE,
                    onSeekToLine = onSeekToLine,
                )
            }
            style == LyricStyle.SLOT -> {
                SlotLyricsStage(
                    lines = lines,
                    activeIndex = activeIndex,
                    positionMs = nowMs,
                    highlightColor = highlightColor,
                    scale = clampedScale,
                    position = position,
                    reduceMotion = reduceMotion,
                    onSeekToLine = onSeekToLine,
                )
            }
            style == LyricStyle.BUTTER -> {
                ButterLyricsStage(
                    lines = lines,
                    subLines = subLines,
                    activeIndex = activeIndex,
                    positionMs = nowMs,
                    highlightColor = highlightColor,
                    scale = clampedScale,
                    position = position,
                    reduceMotion = reduceMotion,
                    onSeekToLine = onSeekToLine,
                )
            }
            else -> {
                ScrollableKineticStage(
                    lines = lines,
                    subLines = subLines,
                    activeIndex = activeIndex,
                    positionMs = nowMs,
                    style = style,
                    highlightColor = highlightColor,
                    scale = clampedScale,
                    position = position,
                    blurEnabled = blurEnabled,
                    reduceMotion = reduceMotion,
                    onSeekToLine = onSeekToLine,
                )
            }
        }
    }
}

@Composable
private fun ShipLyricsStage(
    lines: List<LyricLine>,
    activeIndex: Int,
    positionMs: () -> Long,
    highlightColor: Color,
    scale: Float,
    reduceMotion: Boolean,
    onSeekToLine: (Long) -> Unit,
) {
    val start = (activeIndex - 1).coerceAtLeast(0)
    val end = (activeIndex + 2).coerceAtMost(lines.lastIndex)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 32.dp)
            .graphicsLayer {
                if (!reduceMotion) {
                    rotationY = -12f
                    rotationX = 5f
                    cameraDistance = 12f * density
                }
            },
        verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
    ) {
        for (idx in start..end) {
            val line = lines[idx]
            val isActive = idx == activeIndex
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(if (isActive) 1f else 0.36f)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onSeekToLine(line.timeMs) },
            ) {
                KineticWordFlow(
                    line = line,
                    isActiveLine = isActive,
                    isPastLine = idx < activeIndex,
                    positionMs = positionMs,
                    fontSize = (if (isActive) 34f else 24f).times(scale).sp,
                    style = LyricStyle.SHIP,
                    highlightColor = highlightColor,
                    reduceMotion = reduceMotion,
                    textAlign = TextAlign.Start,
                )
            }
        }
    }
}

@Composable
private fun ScrollableKineticStage(
    lines: List<LyricLine>,
    subLines: List<LyricLine>?,
    activeIndex: Int,
    positionMs: () -> Long,
    style: LyricStyle,
    highlightColor: Color,
    scale: Float,
    position: LyricPosition,
    blurEnabled: Boolean,
    reduceMotion: Boolean,
    onSeekToLine: (Long) -> Unit,
) {
    val listState = rememberLazyListState()

    LaunchedEffect(activeIndex, lines.size) {
        if (activeIndex in lines.indices) {
            if (reduceMotion) {
                listState.scrollToItem(activeIndex)
            } else {
                listState.animateScrollToItem(
                    index = (activeIndex - 1).coerceAtLeast(0),
                    scrollOffset = 0,
                )
            }
        }
    }

    val topPad = when (position) {
        LyricPosition.TOP -> 44.dp
        LyricPosition.CENTER -> 140.dp
        LyricPosition.BOTTOM -> 220.dp
    }
    val bottomPad = when (position) {
        LyricPosition.TOP -> 220.dp
        LyricPosition.CENTER -> 160.dp
        LyricPosition.BOTTOM -> 64.dp
    }

    val baseFontSp = when (style) {
        LyricStyle.WALL -> 33f * scale
        LyricStyle.BUBBLE -> 22f * scale
        LyricStyle.SILK -> 30f * scale
        else -> 32f * scale
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = topPad, bottom = bottomPad, start = 20.dp, end = 20.dp),
        verticalArrangement = Arrangement.spacedBy(if (style == LyricStyle.WALL) 18.dp else 22.dp),
    ) {
        itemsIndexed(lines, key = { idx, line -> "${idx}_${line.timeMs}" }) { index, line ->
            val distance = index - activeIndex
            val isActive = distance == 0
            val absDist = abs(distance)
            val subText = subLines?.getOrNull(index)?.text?.takeIf { it.isNotBlank() }

            val targetAlpha = when {
                isActive -> 1f
                distance < 0 -> (0.34f - absDist * 0.08f).coerceAtLeast(0.10f)
                else -> (0.52f - absDist * 0.11f).coerceAtLeast(0.14f)
            }
            val targetScale = when (style) {
                LyricStyle.WALL -> if (isActive) 1.03f else 0.94f
                LyricStyle.SILK -> if (isActive) 1.0f else 0.96f
                else -> if (isActive) 1.02f else 0.95f
            }
            val targetBlurDp: Dp = if (!blurEnabled || isActive || reduceMotion) {
                0.dp
            } else {
                (absDist * 1.15f).coerceAtMost(3.8f).dp
            }

            val animAlpha by animateFloatAsState(
                targetValue = targetAlpha,
                animationSpec = tween(if (reduceMotion) 0 else 320),
                label = "kAlpha",
            )
            val animScale by animateFloatAsState(
                targetValue = targetScale,
                animationSpec = if (reduceMotion) tween(0) else spring(
                    dampingRatio = 0.72f,
                    stiffness = Spring.StiffnessMediumLow,
                ),
                label = "kScale",
            )
            val animBlur by animateDpAsState(
                targetValue = targetBlurDp,
                animationSpec = tween(if (reduceMotion) 0 else 320),
                label = "kBlur",
            )

            val bubbleBg = if (style == LyricStyle.BUBBLE) {
                if (isActive) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.07f)
            } else {
                Color.Transparent
            }
            val bubbleBorder = if (style == LyricStyle.BUBBLE) {
                if (isActive) highlightColor.copy(alpha = 0.42f) else Color.White.copy(alpha = 0.12f)
            } else {
                Color.Transparent
            }

            val rowAlign = when (style) {
                LyricStyle.BUBBLE -> if (index % 2 == 0) Alignment.Start else Alignment.End
                LyricStyle.WALL -> Alignment.Start
                else -> Alignment.Start
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = animAlpha
                        scaleX = animScale
                        scaleY = animScale
                    }
                    .then(
                        if (animBlur > 0.2.dp) Modifier.blur(animBlur, BlurredEdgeTreatment.Unbounded)
                        else Modifier,
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onSeekToLine(line.timeMs) },
                contentAlignment = when (rowAlign) {
                    Alignment.End -> Alignment.CenterEnd
                    else -> Alignment.CenterStart
                },
            ) {
                Column(
                    modifier = if (style == LyricStyle.BUBBLE) {
                        Modifier
                            .clip(RoundedCornerShape(22.dp))
                            .background(bubbleBg)
                            .border(0.75.dp, bubbleBorder, RoundedCornerShape(22.dp))
                            .padding(horizontal = 18.dp, vertical = 12.dp)
                    } else {
                        Modifier.fillMaxWidth()
                    },
                ) {
                    KineticWordFlow(
                        line = line,
                        isActiveLine = isActive,
                        isPastLine = distance < 0,
                        positionMs = positionMs,
                        fontSize = baseFontSp.sp,
                        style = style,
                        highlightColor = highlightColor,
                        reduceMotion = reduceMotion,
                        textAlign = if (style == LyricStyle.BUBBLE && index % 2 != 0) TextAlign.End else TextAlign.Start,
                    )
                    if (subText != null) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = subText,
                            color = Color.White.copy(alpha = if (isActive) 0.70f else 0.45f),
                            fontSize = (baseFontSp * 0.48f).coerceAtLeast(12f).sp,
                            lineHeight = (baseFontSp * 0.68f).coerceAtLeast(18f).sp,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                lineHeightStyle = LineHeightStyle(
                                    alignment = LineHeightStyle.Alignment.Center,
                                    trim = LineHeightStyle.Trim.None,
                                ),
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FisheyeLyricsStage(
    lines: List<LyricLine>,
    activeIndex: Int,
    positionMs: () -> Long,
    highlightColor: Color,
    scale: Float,
    position: LyricPosition,
    reduceMotion: Boolean,
    showIcons: Boolean = false,
    onSeekToLine: (Long) -> Unit,
) {
    val activeLine = lines.getOrNull(activeIndex) ?: return
    val words = remember(activeLine) { ensureWords(activeLine) }
    val pos = positionMs()
    val currentWordIdx = remember(words, pos) { currentWordIndex(words, pos) }.coerceIn(0, (words.size - 1).coerceAtLeast(0))
    val window = ((currentWordIdx - 1).coerceAtLeast(0)..(currentWordIdx + 1).coerceAtMost(words.lastIndex))

    val verticalAlign = when (position) {
        LyricPosition.TOP -> Arrangement.Top
        LyricPosition.CENTER -> Arrangement.Center
        LyricPosition.BOTTOM -> Arrangement.Bottom
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 48.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onSeekToLine(activeLine.timeMs) },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = verticalAlign,
    ) {
        for (idx in window) {
            val word = words[idx]
            val dist = abs(idx - currentWordIdx)
            val isCurrent = dist == 0
            val wordSize = (if (isCurrent) 48f else 30f) * scale
            val targetAlpha = if (isCurrent) 1f else 0.44f
            val targetScale = if (isCurrent) 1.08f else 0.86f
            val icon = if (showIcons) WordIcons.forWord(word.text) else null
            val animScale by animateFloatAsState(
                targetValue = targetScale,
                animationSpec = if (reduceMotion) tween(0) else spring(0.65f, 340f),
                label = "fishScale",
            )
            Text(
                text = if (icon != null) "$icon ${word.text}" else word.text,
                color = if (isCurrent) highlightColor else Color.White.copy(alpha = targetAlpha),
                fontSize = wordSize.sp,
                lineHeight = (wordSize * 1.38f).sp,
                fontWeight = if (isCurrent) FontWeight.Black else FontWeight.Bold,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.displaySmall.copy(
                    lineHeightStyle = LineHeightStyle(
                        alignment = LineHeightStyle.Alignment.Center,
                        trim = LineHeightStyle.Trim.None,
                    ),
                    shadow = if (isCurrent) {
                        Shadow(highlightColor.copy(alpha = 0.65f), Offset.Zero, 26f)
                    } else null,
                ),
                modifier = Modifier
                    .padding(vertical = 4.dp)
                    .graphicsLayer {
                        scaleX = animScale
                        scaleY = animScale
                    },
            )
        }
    }
}

@Composable
private fun SlotLyricsStage(
    lines: List<LyricLine>,
    activeIndex: Int,
    positionMs: () -> Long,
    highlightColor: Color,
    scale: Float,
    position: LyricPosition,
    reduceMotion: Boolean,
    onSeekToLine: (Long) -> Unit,
) {
    val activeLine = lines.getOrNull(activeIndex) ?: return
    val words = remember(activeLine) { ensureWords(activeLine) }
    val pos = positionMs()
    val currentWordIdx = currentWordIndex(words, pos).coerceIn(0, (words.size - 1).coerceAtLeast(0))
    val groupStart = (currentWordIdx / 3) * 3
    val trio = words.subList(groupStart, (groupStart + 3).coerceAtMost(words.size))

    val verticalAlign = when (position) {
        LyricPosition.TOP -> Arrangement.Top
        LyricPosition.CENTER -> Arrangement.Center
        LyricPosition.BOTTOM -> Arrangement.Bottom
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 48.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onSeekToLine(activeLine.timeMs) },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = verticalAlign,
    ) {
        AnimatedContent(
            targetState = "$activeIndex:$groupStart",
            transitionSpec = {
                if (reduceMotion) {
                    fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                } else {
                    (slideInVertically(spring(0.72f, 360f)) { it / 2 } + fadeIn(tween(180)) + scaleIn(initialScale = 0.92f)) togetherWith
                        (slideOutVertically(tween(180)) { -it / 2 } + fadeOut(tween(150)))
                }
            },
            label = "slotReel",
        ) { _ ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                trio.forEachIndexed { localIdx, word ->
                    val globalIdx = groupStart + localIdx
                    val isCurrent = globalIdx == currentWordIdx
                    val isSung = globalIdx < currentWordIdx
                    val fontSp = (if (isCurrent) 42f else 34f) * scale
                    Text(
                        text = word.text,
                        color = when {
                            isCurrent -> highlightColor
                            isSung -> Color.White.copy(alpha = 0.85f)
                            else -> Color.White.copy(alpha = 0.34f)
                        },
                        fontSize = fontSp.sp,
                        lineHeight = (fontSp * 1.38f).sp,
                        fontWeight = FontWeight.Black,
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.displaySmall.copy(
                            lineHeightStyle = LineHeightStyle(
                                alignment = LineHeightStyle.Alignment.Center,
                                trim = LineHeightStyle.Trim.None,
                            ),
                            shadow = if (isCurrent) Shadow(highlightColor.copy(alpha = 0.58f), Offset.Zero, 22f) else null,
                        ),
                        modifier = Modifier.padding(vertical = 3.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ButterLyricsStage(
    lines: List<LyricLine>,
    subLines: List<LyricLine>?,
    activeIndex: Int,
    positionMs: () -> Long,
    highlightColor: Color,
    scale: Float,
    position: LyricPosition,
    reduceMotion: Boolean,
    onSeekToLine: (Long) -> Unit,
) {
    val activeLine = lines.getOrNull(activeIndex) ?: return
    val nextLine = lines.getOrNull(activeIndex + 1)
    val subText = subLines?.getOrNull(activeIndex)?.text?.takeIf { it.isNotBlank() }

    val verticalAlign = when (position) {
        LyricPosition.TOP -> Arrangement.Top
        LyricPosition.CENTER -> Arrangement.Center
        LyricPosition.BOTTOM -> Arrangement.Bottom
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 26.dp, vertical = 52.dp),
        verticalArrangement = verticalAlign,
    ) {
        AnimatedContent(
            targetState = activeIndex,
            transitionSpec = {
                if (reduceMotion) {
                    fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                } else {
                    (slideInVertically(spring(0.8f, 280f)) { it / 3 } + fadeIn(tween(280))) togetherWith
                        (slideOutVertically(tween(220)) { -it / 4 } + fadeOut(tween(200)))
                }
            },
            label = "butterLine",
        ) { idx ->
            val shown = lines.getOrNull(idx) ?: activeLine
            Column(
                modifier = Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { onSeekToLine(shown.timeMs) },
            ) {
                KineticWordFlow(
                    line = shown,
                    isActiveLine = idx == activeIndex,
                    isPastLine = false,
                    positionMs = positionMs,
                    fontSize = (34f * scale).sp,
                    style = LyricStyle.BUTTER,
                    highlightColor = highlightColor,
                    reduceMotion = reduceMotion,
                    textAlign = TextAlign.Start,
                )
                if (subText != null && idx == activeIndex) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = subText,
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = (16f * scale).sp,
                        lineHeight = (24f * scale).sp,
                    )
                }
            }
        }
        if (nextLine != null) {
            Spacer(Modifier.height(18.dp))
            Text(
                text = nextLine.text,
                color = Color.White.copy(alpha = 0.34f),
                fontSize = (20f * scale).sp,
                lineHeight = (28f * scale).sp,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.titleMedium.copy(
                    lineHeightStyle = LineHeightStyle(
                        alignment = LineHeightStyle.Alignment.Center,
                        trim = LineHeightStyle.Trim.None,
                    ),
                ),
                modifier = Modifier
                    .alpha(0.85f)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onSeekToLine(nextLine.timeMs) },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KineticWordFlow(
    line: LyricLine,
    isActiveLine: Boolean,
    isPastLine: Boolean,
    positionMs: () -> Long,
    fontSize: TextUnit,
    style: LyricStyle,
    highlightColor: Color,
    reduceMotion: Boolean,
    textAlign: TextAlign,
) {
    val words = remember(line) { ensureWords(line) }
    val pos = positionMs()
    val currentWordIdx = if (isActiveLine) currentWordIndex(words, pos) else -1
    val horizontalArrange = if (textAlign == TextAlign.End) Arrangement.End else Arrangement.Start

    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = horizontalArrange,
        verticalArrangement = Arrangement.Center,
    ) {
        words.forEachIndexed { idx, word ->
            val isCurrent = isActiveLine && idx == currentWordIdx
            val isSung = isPastLine || (isActiveLine && (idx < currentWordIdx || (currentWordIdx == -1 && pos >= word.endMs)))

            val wordScale by animateFloatAsState(
                targetValue = when {
                    !isCurrent || reduceMotion -> 1f
                    style == LyricStyle.WALL -> 1.09f
                    style == LyricStyle.SILK -> 1.03f
                    else -> 1.06f
                },
                animationSpec = if (reduceMotion) tween(0) else spring(
                    dampingRatio = 0.68f,
                    stiffness = Spring.StiffnessMedium,
                ),
                label = "wScale",
            )
            val wordRise by animateFloatAsState(
                targetValue = if (isCurrent && !reduceMotion && style != LyricStyle.SILK) -4f else 0f,
                animationSpec = if (reduceMotion) tween(0) else spring(
                    dampingRatio = 0.72f,
                    stiffness = Spring.StiffnessMedium,
                ),
                label = "wRise",
            )

            val wordColor = when {
                isCurrent -> highlightColor
                isSung -> Color.White.copy(alpha = if (isActiveLine) 0.94f else 0.72f)
                isActiveLine -> Color.White.copy(alpha = 0.36f)
                else -> Color.White.copy(alpha = 0.68f)
            }

            val shadow = if (isCurrent) {
                Shadow(
                    color = highlightColor.copy(alpha = if (style == LyricStyle.SILK) 0.42f else 0.68f),
                    offset = Offset.Zero,
                    blurRadius = if (style == LyricStyle.KINETIC_GLOW) 26f else 18f,
                )
            } else null

            Text(
                text = word.text,
                color = wordColor,
                fontSize = fontSize,
                lineHeight = fontSize * 1.40f,
                fontWeight = when {
                    isCurrent -> FontWeight.Black
                    style == LyricStyle.WALL -> FontWeight.ExtraBold
                    isActiveLine -> FontWeight.Bold
                    else -> FontWeight.SemiBold
                },
                style = MaterialTheme.typography.headlineMedium.copy(
                    shadow = shadow,
                    lineHeightStyle = LineHeightStyle(
                        alignment = LineHeightStyle.Alignment.Center,
                        trim = LineHeightStyle.Trim.None,
                    ),
                ),
                modifier = Modifier
                    .padding(end = 9.dp, top = 2.dp, bottom = 2.dp)
                    .graphicsLayer {
                        scaleX = wordScale
                        scaleY = wordScale
                        translationY = wordRise
                    },
            )
        }
    }
}

private fun ensureWords(line: LyricLine): List<LyricWord> {
    if (line.words.isNotEmpty()) return line.words
    val parts = line.text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (parts.isEmpty()) return emptyList()
    val start = line.timeMs
    val totalMs = (((line.sungUntilMs ?: (start + 2_400L)) - start).coerceAtLeast(1_800L))
    val step = totalMs / parts.size
    return parts.mapIndexed { idx, part ->
        val wStart = start + idx * step
        val wEnd = if (idx == parts.lastIndex) start + totalMs else wStart + step
        LyricWord(startMs = wStart, endMs = wEnd, text = part)
    }
}

private fun currentWordIndex(words: List<LyricWord>, posMs: Long): Int {
    if (words.isEmpty()) return -1
    for (i in words.indices) {
        if (posMs >= words[i].startMs && posMs < words[i].endMs) return i
    }
    return if (posMs >= words.last().endMs) words.lastIndex else -1
}

private fun ensureBrightLyricColor(color: Color): Color {
    val maxChannel = maxOf(color.red, color.green, color.blue)
    if (maxChannel <= 0.01f) return Color(0xFFF2F6FA)
    val lift = if (maxChannel < 0.78f) 0.92f / maxChannel else 1f
    return Color(
        red = (color.red * lift).coerceIn(0f, 1f),
        green = (color.green * lift).coerceIn(0f, 1f),
        blue = (color.blue * lift).coerceIn(0f, 1f),
        alpha = 1f,
    )
}

/** Public preview entry point used by the Settings screen without exposing internal LyricPlayhead. */
@Composable
fun KineticLyricsPreview(
    lines: List<LyricLine>,
    style: LyricStyle,
    scale: Float,
    colorMode: LyricColorMode,
    customColor: Int,
    position: LyricPosition,
    demoTimeMs: Long,
    modifier: Modifier = Modifier,
) {
    KineticLyricsView(
        lines = lines,
        subLines = null,
        trackKey = "preview",
        playhead = null,
        looking = false,
        isPlaying = true,
        active = true,
        style = style,
        scale = scale,
        colorMode = colorMode,
        customColor = customColor,
        position = position,
        blurEnabled = true,
        reduceMotion = false,
        onSeekToLine = {},
        demoTimeMs = demoTimeMs,
        modifier = modifier,
    )
}

