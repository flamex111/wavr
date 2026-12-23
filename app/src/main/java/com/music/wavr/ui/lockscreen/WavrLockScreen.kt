package com.music.wavr.ui.lockscreen

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Date
import java.util.Locale

/**
 * The lock-screen player, adapted from Krishna's supplied `WavrLockScreen.kt`
 * (standalone Compose, package `com.wavr.lockscreen`) into wavr's own tree.
 *
 * What is kept from the supplied file: the slow background zoom, the
 * gradient-and-stroke clock, the frosted card with its hand-drawn transport
 * (star / skip / play-pause / quote, no icon dependency), the canvas seek
 * bar, the torch and shortcut circles, and the word-lit [WavrLockLyricsView].
 *
 * What is merged in from Krishna's reference screenshots, which the supplied
 * file did not have: the sung lyric line centred under the clock while the
 * full lyrics are closed, a dark glass card (not the supplied light frost),
 * seek bar and times always on the card, and the volume row and output
 * (device) pill inside the card — the last two are slots, so the activity
 * keeps its existing system-volume and audio-output wiring.
 *
 * State stays with the caller: this file draws and reports taps/drags, it
 * does not own the player, the lyrics lookup, or the expanded-lyrics mode.
 * Back handling likewise stays with the caller (collapse lyrics first,
 * then close), as it already did.
 */

data class LockWord(val text: String, val startMs: Long, val endMs: Long)

data class LockLine(
    val startMs: Long,
    val text: String,
    val words: List<LockWord> = emptyList(), // empty = line-synced LRC
    val alignEnd: Boolean = false,           // second singer
)

data class LockTrack(
    val id: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val isFavourite: Boolean,
)

@Composable
fun WavrLockScreen(
    track: LockTrack,
    isPlaying: Boolean,
    /** Display position: the caller folds any scrub/pending-seek hold into this. */
    positionMs: Long,
    /** The line being sung now, drawn under the clock while lyrics are closed. */
    currentLyric: String?,
    /** Identity of that line (track + start), so a repeated line still hands over. */
    currentLyricKey: String?,
    lyricsExpanded: Boolean,
    accent: Color, // from album art; tints the foot of the scrim
    reducedMotion: Boolean,
    /**
     * Full-bleed background: blurred artwork, with the animated artwork /
     * music-video picture over it when there is one. It must never be
     * replaced by a still cover alone when a moving picture exists.
     */
    background: @Composable () -> Unit,
    /**
     * The expanded lyric view. The activity passes wavr's own synced-lyrics
     * panel (word timing, convert-to-video clock mapping); when null the
     * supplied [WavrLockLyricsView] draws [lyrics] instead.
     */
    lyricsContent: (@Composable () -> Unit)? = null,
    lyrics: List<LockLine> = emptyList(),
    /** Volume row and output pill, drawn inside the card under the transport. */
    volumeRow: @Composable () -> Unit = {},
    outputPill: @Composable () -> Unit = {},
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    /** Seek bar drag in progress (fraction, or null when released): the caller
     *  uses it to keep swipe-up-to-close from claiming the scrub. */
    onScrubChange: (Float?) -> Unit,
    /** Seek bar released at this fraction of the track. */
    onSeekFraction: (Float) -> Unit,
    onSeekLine: (Long) -> Unit = {},
    onFavourite: () -> Unit,
    onToggleLyrics: () -> Unit,
    onShortcut: () -> Unit,
    onClose: () -> Unit,
) {
    // The background breathes very slowly, as in the supplied file; reduce
    // animation (the same switch the player reads) holds it still.
    val zoom by rememberInfiniteTransition(label = "bg").animateFloat(
        initialValue = 1.04f,
        targetValue = if (reducedMotion) 1.04f else 1.14f,
        animationSpec = infiniteRepeatable(
            tween(18_000, easing = LinearEasing), RepeatMode.Reverse,
        ),
        label = "zoom",
    )
    // Opening the lyrics pushes the picture back: more blur, more dim.
    // Modifier.blur works on Android 12+ only; older phones just get the dim.
    val blur by animateDpAsState(
        if (lyricsExpanded) 48.dp else 0.dp, tween(500), label = "blur",
    )
    val tint by animateColorAsState(accent, tween(900), label = "tint")
    val dim by animateFloatAsState(
        if (lyricsExpanded) 0.45f else 0.08f, tween(500), label = "dim",
    )

    val entrance = remember { Animatable(if (reducedMotion) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!reducedMotion) {
            entrance.animateTo(1f, tween(600, easing = FastOutSlowInEasing))
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = zoom
                    scaleY = zoom
                    translationX = (zoom - 1.09f) * 120f
                }
                .blur(blur),
        ) {
            Crossfade(track.id, animationSpec = tween(700), label = "song") { id ->
                key(id) { background() }
            }
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = dim + 0.20f),
                    0.4f to Color.Black.copy(alpha = dim + 0.08f),
                    1f to lerp(tint, Color.Black, 0.7f).copy(alpha = 0.85f),
                ),
            ),
        )

        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .graphicsLayer {
                    alpha = entrance.value
                    translationY = (1f - entrance.value) * 60f
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AnimatedContent(
                targetState = lyricsExpanded,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                transitionSpec = { fadeIn(tween(450)) togetherWith fadeOut(tween(250)) },
                label = "mode",
            ) { open ->
                if (open) {
                    if (lyricsContent != null) {
                        lyricsContent()
                    } else {
                        WavrLockLyricsView(lyrics, positionMs, onSeekLine)
                    }
                } else {
                    Box(Modifier.fillMaxSize()) {
                        // The chevron that closes the overlay, keeping its
                        // corner as in the reference.
                        Box(Modifier.align(Alignment.TopStart).padding(start = 18.dp, top = 6.dp)) {
                            DismissButton(onClose)
                        }
                        Column(
                            Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            LockClock()
                            Spacer(Modifier.height(10.dp))
                            // The sung line under the clock; a tap opens the
                            // full lyrics, as the quote button does.
                            LockLyricLine(
                                text = currentLyric,
                                lineKey = currentLyricKey,
                                reducedMotion = reducedMotion,
                                onClick = onToggleLyrics,
                            )
                        }
                    }
                }
            }
            PlayerCard(
                track = track,
                isPlaying = isPlaying,
                positionMs = positionMs,
                lyricsOpen = lyricsExpanded,
                volumeRow = volumeRow,
                outputPill = outputPill,
                onPlayPause = onPlayPause,
                onPrevious = onPrevious,
                onNext = onNext,
                onScrubChange = onScrubChange,
                onSeekFraction = onSeekFraction,
                onFavourite = onFavourite,
                onLyrics = onToggleLyrics,
            )
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 36.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                TorchButton()
                CircleButton("Shortcut", on = false, onClick = onShortcut) {
                    waves(Color.White)
                }
            }
        }
    }
}

@Composable
private fun DismissButton(onClose: () -> Unit) {
    Box(
        Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.14f))
            .clickable(onClick = onClose)
            .semantics { contentDescription = "Unlock" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(22.dp)) {
            val s = size.width
            drawPath(
                Path().apply {
                    moveTo(s * 0.2f, s * 0.38f)
                    lineTo(s * 0.5f, s * 0.66f)
                    lineTo(s * 0.8f, s * 0.38f)
                },
                Color.White,
                style = Stroke(s * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}

@Composable
private fun LockClock() {
    val context = LocalContext.current
    var now by remember { mutableStateOf(Date()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = Date()
            delay(1000 - System.currentTimeMillis() % 1000)
        }
    }
    // New formatter each tick so timezone / 12-24h changes apply.
    val time = java.text.SimpleDateFormat(
        if (DateFormat.is24HourFormat(context)) "H:mm" else "h:mm", Locale.getDefault(),
    ).format(now)
    val date = java.text.SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(now)
    val base = TextStyle(
        fontSize = 104.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-2).sp,
    )

    Column(Modifier.padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        BasicText(date, style = TextStyle(Color.White, 21.sp, FontWeight.SemiBold))
        Box {
            BasicText(
                time,
                style = base.copy(
                    brush = Brush.verticalGradient(
                        listOf(Color.White.copy(0.55f), Color.White.copy(0.22f)),
                    ),
                ),
            )
            BasicText(
                time,
                style = base.copy(color = Color.White.copy(0.6f), drawStyle = Stroke(3f)),
            )
        }
    }
}

/**
 * The resting lyric: one line, centred under the clock. One line gives way
 * to the next with a drift up and fade (280 in / 180 out, the card's own
 * timing), keyed on the line's identity so a position tick never replays
 * the handover and a repeated line still hands over.
 */
@Composable
private fun LockLyricLine(
    text: String?,
    lineKey: String?,
    reducedMotion: Boolean,
    onClick: () -> Unit,
) {
    AnimatedContent(
        targetState = lineKey to text.orEmpty(),
        transitionSpec = {
            if (reducedMotion) {
                fadeIn(snap()) togetherWith fadeOut(snap())
            } else {
                (fadeIn(tween(280, easing = FastOutSlowInEasing)) +
                    slideInVertically(tween(280, easing = FastOutSlowInEasing)) { it / 3 })
                    .togetherWith(
                        fadeOut(tween(180, easing = FastOutSlowInEasing)) +
                            slideOutVertically(tween(180, easing = FastOutSlowInEasing)) { -it / 3 },
                    )
            }
        },
        contentAlignment = Alignment.Center,
        label = "lockLyricLine",
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 28.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 28.dp, vertical = 6.dp),
    ) { (_, line) ->
        BasicText(
            text = line,
            style = TextStyle(
                Color.White, 21.sp, FontWeight.SemiBold,
                lineHeight = 29.sp, textAlign = TextAlign.Center,
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * The supplied file's expanded lyrics: lines fade by distance from the sung
 * one, the sung line lights word by word when word timings exist, and a tap
 * seeks to the line. Kept as the fallback when the caller does not pass its
 * own lyric panel.
 */
@Composable
fun WavrLockLyricsView(lines: List<LockLine>, positionMs: Long, onSeek: (Long) -> Unit) {
    if (lines.isEmpty()) {
        Box(Modifier.fillMaxSize(), Alignment.Center) {
            BasicText("No synced lyrics", style = TextStyle(Color.White.copy(0.7f), 20.sp))
        }
        return
    }
    val active = lines.indexOfLast { it.startMs <= positionMs }
    val state = rememberLazyListState(maxOf(active - 1, 0))
    LaunchedEffect(active) { state.animateScrollToItem(maxOf(active - 1, 0)) }

    LazyColumn(
        state = state,
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 320.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(
                    Brush.verticalGradient(
                        0f to Color.Transparent, 0.08f to Color.Black,
                        0.85f to Color.Black, 1f to Color.Transparent,
                    ),
                    blendMode = BlendMode.DstIn,
                )
            },
    ) {
        itemsIndexed(lines) { i, line ->
            val alpha by animateFloatAsState(
                if (i == active) 1f else if (i < active) 0.28f else 0.42f,
                tween(350), label = "line",
            )
            val text = buildAnnotatedString {
                if (i != active || line.words.isEmpty()) {
                    append(line.text)
                } else {
                    line.words.forEachIndexed { w, word ->
                        val f = ((positionMs - word.startMs).toFloat() /
                            (word.endMs - word.startMs).coerceAtLeast(1)).coerceIn(0f, 1f)
                        val lit = (word.text.length * f).toInt()
                        append(word.text.take(lit))
                        withStyle(SpanStyle(color = Color.White.copy(0.45f))) {
                            append(word.text.drop(lit))
                        }
                        if (w != line.words.lastIndex) append(" ")
                    }
                }
            }
            BasicText(
                text,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { this.alpha = alpha }
                    .clickable { onSeek(line.startMs) },
                style = TextStyle(
                    Color.White, 28.sp, FontWeight.Bold, lineHeight = 34.sp,
                    textAlign = if (line.alignEnd) TextAlign.End else TextAlign.Start,
                ),
            )
        }
    }
}

@Composable
private fun PlayerCard(
    track: LockTrack,
    isPlaying: Boolean,
    positionMs: Long,
    lyricsOpen: Boolean,
    volumeRow: @Composable () -> Unit,
    outputPill: @Composable () -> Unit,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onScrubChange: (Float?) -> Unit,
    onSeekFraction: (Float) -> Unit,
    onFavourite: () -> Unit,
    onLyrics: () -> Unit,
) {
    val shape = RoundedCornerShape(32.dp)
    val duration = track.durationMs.coerceAtLeast(1)
    val pos = positionMs.coerceIn(0, duration)
    var drag by remember(track.id) { mutableStateOf<Float?>(null) }
    val scrubChanged by rememberUpdatedState(onScrubChange)
    val seekFraction by rememberUpdatedState(onSeekFraction)

    Column(
        Modifier
            .padding(horizontal = 14.dp)
            .fillMaxWidth()
            .shadow(18.dp, shape, clip = false, ambientColor = Color.Black.copy(0.25f))
            .clip(shape)
            // Dark glass, as the reference draws it — the supplied file's
            // light frost washed out over a bright blurred cover.
            .background(
                Brush.verticalGradient(
                    listOf(Color.Black.copy(0.62f), Color.Black.copy(0.48f)),
                ),
            )
            .border(1.dp, Color.White.copy(0.14f), shape)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BasicText(
            track.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = TextStyle(Color.White, 17.sp, FontWeight.SemiBold),
        )
        BasicText(
            track.artist, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = TextStyle(Color.White.copy(0.55f), 16.sp),
        )
        // Seek and times, always: the reference card never drops them.
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            TimeText(clockText((drag?.let { (it * duration).toLong() } ?: pos)))
            Canvas(
                Modifier
                    .weight(1f)
                    .height(28.dp)
                    .padding(horizontal = 12.dp)
                    .semantics { contentDescription = "Seek bar" }
                    .pointerInput(track.id) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            fun at(x: Float) = (x / size.width).coerceIn(0f, 1f)
                            drag = at(down.position.x)
                            scrubChanged(drag)
                            val done = horizontalDrag(down.id) {
                                drag = at(it.position.x)
                                scrubChanged(drag)
                                it.consume()
                            }
                            if (done) drag?.let { seekFraction(it) }
                            drag = null
                            scrubChanged(null)
                        }
                    },
            ) {
                val h = 8.dp.toPx()
                val top = Offset(0f, (size.height - h) / 2)
                drawRoundRect(Color.White.copy(0.3f), top, Size(size.width, h), CornerRadius(h))
                drawRoundRect(
                    Color.White, top,
                    Size(size.width * (drag ?: (pos.toFloat() / duration)), h),
                    CornerRadius(h),
                )
            }
            TimeText("-" + clockText(duration - (drag?.let { (it * duration).toLong() } ?: pos)))
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            IconTap(if (track.isFavourite) "Remove favourite" else "Favourite", onFavourite) {
                star(track.isFavourite)
            }
            IconTap("Previous", onPrevious) { skip(forward = false) }
            IconTap(if (isPlaying) "Pause" else "Play", onPlayPause) { playPause(isPlaying) }
            IconTap("Next", onNext) { skip(forward = true) }
            IconTap("Lyrics", onLyrics) { quote(lyricsOpen) }
        }
        Spacer(Modifier.height(6.dp))
        volumeRow()
        Spacer(Modifier.height(10.dp))
        // The reference centres the output pill at the card's foot.
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            outputPill()
        }
    }
}

private fun clockText(ms: Long) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)

@Composable
private fun TimeText(t: String) =
    BasicText(t, style = TextStyle(Color.White.copy(0.75f), 12.sp, fontFeatureSettings = "tnum"))

@Composable
private fun IconTap(label: String, onClick: () -> Unit, draw: DrawScope.() -> Unit) {
    val haptic = LocalHapticFeedback.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.8f else 1f, spring(), label = "press")
    Box(
        Modifier
            .size(52.dp)
            .scale(scale)
            .clickable(source, null) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            }
            .semantics { contentDescription = label },
        Alignment.Center,
    ) { Canvas(Modifier.size(26.dp), draw) }
}

@Composable
private fun CircleButton(
    label: String,
    on: Boolean,
    onClick: () -> Unit,
    draw: DrawScope.() -> Unit,
) {
    Box(
        Modifier
            .clip(CircleShape)
            .background(if (on) Color.White else Color.White.copy(0.12f))
            .border(1.dp, Color.White.copy(0.15f), CircleShape),
    ) { IconTap(label, onClick, draw) }
}

@Composable
private fun TorchButton() {
    val context = LocalContext.current
    val manager = remember { context.getSystemService(Context.CAMERA_SERVICE) as CameraManager }
    val id = remember {
        runCatching {
            manager.cameraIdList.firstOrNull {
                manager.getCameraCharacteristics(it)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.getOrNull()
    } ?: run { Spacer(Modifier.size(52.dp)); return }

    var on by remember { mutableStateOf(false) }
    DisposableEffect(id) {
        val callback = object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                if (cameraId == id) on = enabled
            }
        }
        manager.registerTorchCallback(callback, null)
        onDispose { manager.unregisterTorchCallback(callback) }
    }
    CircleButton("Flashlight", on, { runCatching { manager.setTorchMode(id, !on) } }) {
        val c = if (on) Color.Black else Color.White
        val w = size.width
        drawRect(c, Offset(w * 0.32f, w * 0.1f), Size(w * 0.36f, w * 0.2f))
        drawRoundRect(
            c, Offset(w * 0.39f, w * 0.34f), Size(w * 0.22f, w * 0.56f),
            CornerRadius(w * 0.05f),
        )
    }
}

// Icons are drawn here so no icon dependency is needed.
private fun DrawScope.triangle(x: Float, width: Float, forward: Boolean) {
    val s = size.width
    val tip = if (forward) x + width else x
    val back = if (forward) x else x + width
    drawPath(
        Path().apply {
            moveTo(back, s * 0.2f); lineTo(tip, s * 0.5f); lineTo(back, s * 0.8f); close()
        },
        Color.White,
    )
}

private fun DrawScope.skip(forward: Boolean) {
    triangle(0f, size.width * 0.52f, forward)
    triangle(size.width * 0.48f, size.width * 0.52f, forward)
}

private fun DrawScope.playPause(playing: Boolean) {
    val s = size.width
    if (playing) {
        listOf(0.2f, 0.6f).forEach {
            drawRoundRect(
                Color.White, Offset(s * it, s * 0.1f), Size(s * 0.2f, s * 0.8f),
                CornerRadius(3f),
            )
        }
    } else {
        drawPath(
            Path().apply {
                moveTo(s * 0.2f, s * 0.08f); lineTo(s * 0.9f, s * 0.5f)
                lineTo(s * 0.2f, s * 0.92f); close()
            },
            Color.White,
        )
    }
}

private fun DrawScope.star(filled: Boolean) {
    val r = size.width / 2
    val path = Path()
    for (i in 0 until 10) {
        val radius = if (i % 2 == 0) r * 0.92f else r * 0.42f
        val a = Math.toRadians(i * 36.0 - 90)
        val x = r + (radius * kotlin.math.cos(a)).toFloat()
        val y = r + (radius * kotlin.math.sin(a)).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(
        path, Color.White,
        style = if (filled) Fill else Stroke(2.dp.toPx(), join = StrokeJoin.Round),
    )
}

private fun DrawScope.quote(active: Boolean) {
    val s = size.width
    drawRoundRect(
        Color.White, Offset(s * 0.08f, s * 0.1f), Size(s * 0.84f, s * 0.66f),
        CornerRadius(s * 0.16f),
        style = if (active) Fill else Stroke(2.dp.toPx()),
    )
    val ink = if (active) Color.Black.copy(0.7f) else Color.White
    listOf(0.38f, 0.62f).forEach {
        drawCircle(ink, s * 0.07f, Offset(s * it, s * 0.38f))
        drawLine(ink, Offset(s * (it + 0.05f), s * 0.4f), Offset(s * (it - 0.03f), s * 0.56f), s * 0.06f)
    }
    drawLine(Color.White, Offset(s * 0.3f, s * 0.76f), Offset(s * 0.22f, s * 0.94f), 2.dp.toPx())
}

private fun DrawScope.waves(color: Color) {
    val s = size.width
    listOf(0.25f, 0.5f, 0.75f).forEach { y ->
        drawPath(
            Path().apply {
                moveTo(s * 0.08f, s * (y + 0.08f))
                quadraticBezierTo(s * 0.5f, s * (y - 0.1f), s * 0.92f, s * (y + 0.08f))
            },
            color, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}
