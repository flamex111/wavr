package com.music.wavr.desktop.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.wavr.desktop.storage.DesktopPaths
import com.music.wavr.desktop.theme.WavrFonts
import com.music.wavr.desktop.theme.WavrThemeTokens
import java.io.File
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Upgraded Replay looks. Spotify style is a full-window story flow, Apple
 * style mirrors the Replay highlight-reel / milestones / all-time layout,
 * and wavr style is the premium Obsidian-and-champagne glass treatment.
 * Layout-and-feel homage only — no logos, no trademarks, wavr wordmark.
 * Every number comes from the local play log; screens with no real data
 * behind them are skipped rather than filled in.
 */

internal fun artworkUrl(videoId: String?): String? =
    videoId?.takeIf { it.isNotBlank() }?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }

// ── Story overlay engine ────────────────────────────────────────────────────

private class StoryScreen(
    val background: @Composable () -> Unit,
    val content: @Composable () -> Unit,
)

@Composable
internal fun ReplayStoryOverlay(
    d: ReplayData,
    style: DesktopReplayStyle,
    onClose: () -> Unit,
    onSave: () -> Unit,
) {
    val screens = remember(d, style) {
        when (style) {
            DesktopReplayStyle.SPOTIFY -> spotifyScreens(d, onSave)
            DesktopReplayStyle.APPLE -> appleScreens(d, onSave)
            DesktopReplayStyle.WAVR -> wavrScreens(d, onSave)
        }
    }
    var index by remember(style) { mutableStateOf(0) }
    var direction by remember(style) { mutableStateOf(1) }
    val last = screens.lastIndex.coerceAtLeast(0)
    fun next() {
        direction = 1
        if (index < last) index++ else onClose()
    }
    fun prev() {
        direction = -1
        if (index > 0) index--
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val dark = style != DesktopReplayStyle.APPLE
    val chrome = if (dark) Color.White else Color.Black

    Box(
        Modifier.fillMaxSize()
            .clip(RoundedCornerShape(20.dp))
            .background(if (dark) Color.Black else Color.White)
            .focusRequester(focus)
            .focusable()
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) {
                    false
                } else {
                    when (event.key) {
                        Key.DirectionRight, Key.Spacebar, Key.Enter -> {
                            next(); true
                        }
                        Key.DirectionLeft -> {
                            prev(); true
                        }
                        Key.Escape -> {
                            onClose(); true
                        }
                        else -> false
                    }
                }
            },
    ) {
        // Spotify story: slide + fade + scale page transitions in the
        // direction of travel. Apple / wavr keep their instant swap.
        AnimatedContent(
            targetState = index.coerceIn(0, last),
            transitionSpec = {
                if (style == DesktopReplayStyle.SPOTIFY) {
                    val dir = direction
                    (slideInHorizontally(tween(480, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))) {
                        (it * 0.38f * dir).toInt()
                    } + fadeIn(tween(420)) + scaleIn(tween(480), initialScale = 0.94f)) togetherWith
                        (slideOutHorizontally(tween(420, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))) {
                            (-it * 0.26f * dir).toInt()
                        } + fadeOut(tween(340)) + scaleOut(tween(420), targetScale = 0.97f))
                } else {
                    EnterTransition.None togetherWith ExitTransition.None
                }
            },
            label = "storyPage",
        ) { page ->
            Box(Modifier.fillMaxSize()) {
                screens[page].background()
                screens[page].content()
            }
        }
        // Click zones: left third goes back, the rest goes forward. Buttons
        // and flip cards sit above these and keep their own clicks.
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxHeight().weight(1f).clickable { prev() })
            Box(Modifier.fillMaxHeight().weight(2f).clickable { next() })
        }
        Column(Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 16.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                screens.forEachIndexed { i, _ ->
                    val fill by animateFloatAsState(
                        targetValue = if (i <= index) 1f else 0f,
                        animationSpec = if (style == DesktopReplayStyle.SPOTIFY) {
                            tween(520, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))
                        } else {
                            snap()
                        },
                        label = "storyProgress",
                    )
                    Box(
                        Modifier.weight(1f).height(4.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(chrome.copy(alpha = 0.30f)),
                    ) {
                        if (fill > 0f) {
                            Box(
                                Modifier.fillMaxWidth(fill).fillMaxHeight()
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(chrome),
                            )
                        }
                    }
                }
                Spacer(Modifier.width(10.dp))
                Box(
                    Modifier.size(34.dp).clip(CircleShape)
                        .background(chrome.copy(alpha = 0.16f))
                        .clickable { onClose() },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("✕", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = chrome)
                }
            }
            Spacer(Modifier.weight(1f))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StoryNavButton("‹  Back", chrome, enabled = index > 0) { prev() }
                Text(
                    (index + 1).toString() + " / " + screens.size,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = chrome.copy(alpha = 0.75f),
                )
                StoryNavButton(
                    if (index < last) "Next  ›" else "Done  ✓",
                    chrome,
                    enabled = true,
                ) { next() }
            }
        }
    }
}

@Composable
private fun StoryNavButton(label: String, ink: Color, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(999.dp))
            .background(ink.copy(alpha = if (enabled) 0.20f else 0.07f))
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 18.dp, vertical = 10.dp),
    ) {
        Text(
            label,
            fontSize = 13.sp,
            fontWeight = FontWeight.ExtraBold,
            color = ink.copy(alpha = if (enabled) 1f else 0.4f),
        )
    }
}

// ── Shared story pieces ─────────────────────────────────────────────────────

@Composable
private fun RippleBackground(top: Color, mid: Color, glow: Color) {
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(top, mid)))) {
        Canvas(Modifier.fillMaxSize()) {
            val cx = size.width * 0.72f
            val cy = size.height * 0.30f
            val maxR = size.maxDimension * 0.85f
            var ring = 0
            var radius = maxR * 0.10f
            while (radius < maxR) {
                val path = Path()
                val steps = 90
                for (s in 0..steps) {
                    val angle = (s.toFloat() / steps) * 2f * PI.toFloat()
                    val wobble = 1f + 0.055f * sin(angle * 5f + ring * 0.9f) +
                        0.03f * sin(angle * 9f - ring * 0.6f)
                    val x = cx + cos(angle) * radius * wobble
                    val y = cy + sin(angle) * radius * wobble * 0.82f
                    if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                drawPath(
                    path,
                    color = glow.copy(alpha = (0.34f - ring * 0.022f).coerceAtLeast(0.05f)),
                    style = Stroke(width = 15f),
                )
                ring++
                radius += maxR * 0.085f
            }
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(glow.copy(alpha = 0.55f), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = maxR * 0.45f,
                ),
                radius = maxR * 0.45f,
                center = Offset(cx, cy),
            )
        }
    }
}

@Composable
private fun CountUp(target: Long, fontSize: Int, color: Color) {
    val anim = remember(target) { Animatable(0f) }
    LaunchedEffect(target) {
        anim.animateTo(target.toFloat(), tween(durationMillis = 1500))
    }
    Text(
        grouped(anim.value.toLong()),
        fontSize = fontSize.sp,
        lineHeight = (fontSize + 4).sp,
        fontWeight = FontWeight.Black,
        letterSpacing = (-1).sp,
        color = color,
    )
}

@Composable
private fun StoryColumn(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().padding(horizontal = 56.dp, vertical = 72.dp)) {
        Column(
            Modifier.fillMaxSize().widthIn(max = 760.dp).align(Alignment.Center),
            verticalArrangement = Arrangement.Center,
        ) { content() }
    }
}

@Composable
private fun Eyebrow(text: String, color: Color) {
    Text(
        text,
        fontSize = 13.sp,
        letterSpacing = 3.sp,
        fontWeight = FontWeight.Black,
        color = color.copy(alpha = 0.85f),
    )
}

@Composable
private fun BigLine(text: String, size: Int, color: Color) {
    Text(
        text,
        fontSize = size.sp,
        lineHeight = (size + 6).sp,
        fontWeight = FontWeight.Black,
        letterSpacing = (-0.5).sp,
        color = color,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun SubLine(text: String, color: Color) {
    Text(
        text,
        fontSize = 19.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.Bold,
        color = color.copy(alpha = 0.92f),
    )
}

private fun soundStatus(share: Float): Pair<String, String> = when {
    share >= 0.40f -> "Superfan energy" to
        "One artist owned your year — ${(share * 100).roundToInt()}% of everything you played."
    share >= 0.25f -> "Loyal listener" to
        "Your top artist took ${(share * 100).roundToInt()}% of your plays. Devoted, with range."
    share >= 0.15f -> "Devoted but curious" to
        "Your top artist was ${(share * 100).roundToInt()}% of your plays — a favourite, not a rut."
    else -> "Free spirit" to
        "No single artist topped ${(share * 100).roundToInt()}% of your plays. You wander, happily."
}


// ── Spotify Wrapped animation pieces (Spotify style only) ──────────────────

/** Staggered entrance: fade + rise + slight scale, delayed per element. */
@Composable
private fun Reveal(delayMs: Int = 0, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (delayMs > 0) delay(delayMs.toLong())
        shown = true
    }
    val p by animateFloatAsState(
        if (shown) 1f else 0f,
        tween(680, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)),
        label = "reveal",
    )
    Box(
        modifier.graphicsLayer {
            alpha = p
            translationY = (1f - p) * 46f
            scaleX = 0.965f + 0.035f * p
            scaleY = 0.965f + 0.035f * p
        },
    ) { content() }
}

private fun easeOutBack(t: Float): Float {
    val c1 = 1.70158f
    val c3 = c1 + 1f
    val u = t - 1f
    return 1f + c3 * u * u * u + c1 * u * u
}

/** Count-up with cubic ease-out and a scale pop as it lands. */
@Composable
private fun WrappedCountUp(target: Long, fontSize: Int, color: Color, delayMs: Int = 120) {
    val anim = remember(target) { Animatable(0f) }
    LaunchedEffect(target) {
        if (delayMs > 0) delay(delayMs.toLong())
        anim.animateTo(
            1f,
            tween(1700, easing = CubicBezierEasing(0.12f, 0.9f, 0.18f, 1f)),
        )
    }
    val progress = anim.value.coerceIn(0f, 1f)
    val eased = 1f - (1f - progress) * (1f - progress) * (1f - progress)
    val pop = 0.72f + 0.28f * easeOutBack(progress)
    Text(
        grouped((target * eased).toLong()),
        fontSize = fontSize.sp,
        lineHeight = (fontSize + 4).sp,
        fontWeight = FontWeight.Black,
        letterSpacing = (-1).sp,
        color = color,
        modifier = Modifier.graphicsLayer {
            scaleX = pop
            scaleY = pop
            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
        },
    )
}

/**
 * Animated ripple-wave background: morphing filled purple / green / pink
 * bands around a slowly drifting centre, sine-wave ribbons along the
 * bottom and drifting confetti dots. Phase comes from an infinite
 * transition, so the whole field keeps moving like a Wrapped story.
 */
@Composable
private fun AnimatedRippleBackground(
    top: Color,
    mid: Color,
    glow: Color,
    variant: Int,
    modifier: Modifier = Modifier.fillMaxSize(),
) {
    val transition = rememberInfiniteTransition(label = "ripple")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(11000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ripplePhase",
    )
    val bandColors = listOf(
        Color(0xFF7B2FF7), // purple
        Color(0xFF1DB954), // green
        Color(0xFFFF2E93), // pink
        Color(0xFF4A0E8F), // deep violet
        Color(0xFF69F0AE), // mint
        Color(0xFFD81B60), // magenta
    )
    val shift = ((variant % bandColors.size) + bandColors.size) % bandColors.size
    val bands = bandColors.drop(shift) + bandColors.take(shift)
    Box(
        modifier.background(
            Brush.verticalGradient(
                listOf(
                    lerp(top, bands[0], 0.35f + 0.20f * sin(phase * 2f * PI.toFloat())),
                    lerp(mid, bands[2], 0.30f + 0.20f * cos(phase * 2f * PI.toFloat())),
                ),
            ),
        ),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val tau = phase * 2f * PI.toFloat()
            // Centre drifts in a slow ellipse — the ripple source moves.
            val cx = size.width * (0.70f + 0.15f * sin(tau))
            val cy = size.height * (0.34f + 0.15f * cos(tau * 0.9f))
            val maxR = size.maxDimension * 0.95f
            // Filled morphing bands, largest first so each ring shows.
            for (ring in 9 downTo 0) {
                val pulse = 1f + 0.035f * sin(tau * 2f - ring * 0.75f)
                val radius = maxR * (0.13f + ring * 0.105f) * pulse
                val path = Path()
                val steps = 80
                for (s in 0..steps) {
                    val angle = (s.toFloat() / steps) * 2f * PI.toFloat()
                    val wobble = 1f +
                        0.070f * sin(angle * 5f + tau + ring * 0.9f) +
                        0.045f * sin(angle * 9f - tau * 1.4f - ring * 0.6f) +
                        0.025f * sin(angle * 3f - tau * 0.6f + ring)
                    val x = cx + cos(angle) * radius * wobble
                    val y = cy + sin(angle) * radius * wobble * 0.84f
                    if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                val band = bands[ring % bands.size]
                drawPath(path, color = band.copy(alpha = 0.34f + 0.045f * (9 - ring)))
                drawPath(
                    path,
                    color = Color.White.copy(alpha = 0.13f),
                    style = Stroke(width = 2.5f),
                )
                drawPath(
                    path,
                    color = glow.copy(alpha = 0.30f),
                    style = Stroke(width = 7f),
                )
            }
            // Sine-wave ribbons sweeping the lower third.
            for (wave in 0..2) {
                val baseY = size.height * (0.76f + wave * 0.085f)
                val path = Path()
                path.moveTo(0f, size.height)
                var x = 0f
                while (x <= size.width) {
                    val y = baseY +
                        sin(x / size.width * 4.2f * PI.toFloat() + tau * 2f + wave * 1.3f) *
                        size.height * 0.035f
                    path.lineTo(x, y)
                    x += size.width / 48f
                }
                path.lineTo(size.width, size.height)
                path.close()
                drawPath(
                    path,
                    color = bands[(wave + 1) % bands.size].copy(alpha = 0.30f),
                )
            }
            // Drifting confetti dots.
            for (i in 0..17) {
                val fx = ((i * 0.618f + phase * (0.03f + (i % 4) * 0.012f)) % 1f)
                val fy = ((i * 0.381f + 0.06f * sin(tau + i * 1.7f)) % 1f)
                drawCircle(
                    color = bands[i % bands.size].copy(alpha = 0.75f),
                    radius = 4f + (i % 3) * 3f,
                    center = Offset(size.width * fx, size.height * fy),
                )
            }
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(glow.copy(alpha = 0.50f), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = maxR * 0.42f,
                ),
                radius = maxR * 0.42f,
                center = Offset(cx, cy),
            )
        }
        // Readability scrim where the text sits; colour stays vivid right.
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(
                    listOf(Color.Black.copy(alpha = 0.36f), Color.Transparent),
                    startX = 0f,
                    endX = 1100f,
                ),
            ),
        )
    }
}

/** Slowly rotating starburst sticker with a steady, readable label. */
@Composable
private fun StarburstSticker(
    label: String,
    color: Color,
    sizeDp: Int = 112,
    ink: Color = Color.Black,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "sticker")
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(18000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "stickerSpin",
    )
    Box(modifier.size(sizeDp.dp), contentAlignment = Alignment.Center) {
        Canvas(
            Modifier.fillMaxSize().graphicsLayer { rotationZ = rotation },
        ) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val outer = size.minDimension / 2f
            val inner = outer * 0.78f
            val points = 14
            val path = Path()
            for (i in 0 until points * 2) {
                val angle = (i.toFloat() / (points * 2)) * 2f * PI.toFloat()
                val r = if (i % 2 == 0) outer else inner
                val x = cx + cos(angle) * r
                val y = cy + sin(angle) * r
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            drawPath(path, color = color)
            drawPath(path, color = Color.White.copy(alpha = 0.85f), style = Stroke(width = 3f))
            drawCircle(color = Color.White.copy(alpha = 0.22f), radius = inner * 0.62f)
        }
        Text(
            label,
            fontSize = (sizeDp / 4.6f).sp,
            lineHeight = (sizeDp / 4.2f).sp,
            fontWeight = FontWeight.Black,
            color = ink,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 14.dp),
        )
    }
}

/**
 * Countdown / #1 artwork: spring zoom with a tilt settle, a shine sweep
 * across the art and a rotating starburst rank sticker on the corner.
 */
@Composable
private fun WrappedZoomArtwork(
    url: String?,
    title: String,
    sizeDp: Int,
    shape: Shape,
    stickerLabel: String,
    stickerColor: Color,
) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val scale by animateFloatAsState(
        if (shown) 1f else 0.55f,
        spring(dampingRatio = 0.52f, stiffness = 105f),
        label = "artZoomSpring",
    )
    val tilt by animateFloatAsState(
        if (shown) 0f else -6f,
        spring(dampingRatio = 0.58f, stiffness = 95f),
        label = "artTilt",
    )
    val fade by animateFloatAsState(
        if (shown) 1f else 0f,
        tween(520),
        label = "artFade",
    )
    val transition = rememberInfiniteTransition(label = "artShine")
    val shine by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(3400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "artShinePhase",
    )
    Box(
        Modifier.size((sizeDp + 56).dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(sizeDp.dp).graphicsLayer {
                scaleX = scale
                scaleY = scale
                rotationZ = tilt
                alpha = fade
            },
        ) {
            WavrArtwork(url, title, Modifier.fillMaxSize(), shape)
            val sweep = -sizeDp * 1.4f + shine * sizeDp * 2.8f
            Box(
                Modifier.fillMaxSize().clip(shape).background(
                    Brush.linearGradient(
                        listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = 0.20f),
                            Color.Transparent,
                        ),
                        start = Offset(sweep, 0f),
                        end = Offset(sweep + sizeDp * 0.9f, sizeDp * 1.2f),
                    ),
                ),
            )
        }
        Reveal(delayMs = 420, modifier = Modifier.align(Alignment.TopEnd)) {
            StarburstSticker(stickerLabel, stickerColor, sizeDp = 104)
        }
    }
}

// ── Spotify-style story flow ────────────────────────────────────────────────

private val SpotifyPalettes = listOf(
    Triple(Color(0xFF2B0A4A), Color(0xFF6A1B9A), Color(0xFF1DB954)),
    Triple(Color(0xFF062B1B), Color(0xFF0E7A3E), Color(0xFFFF2E93)),
    Triple(Color(0xFF3A0A4A), Color(0xFF9C27B0), Color(0xFF69F0AE)),
    Triple(Color(0xFF4A0A2B), Color(0xFFD81B60), Color(0xFFFFD02F)),
    Triple(Color(0xFF1A0533), Color(0xFF7B2FF7), Color(0xFF1DB954)),
    Triple(Color(0xFF0B3D2E), Color(0xFF1DB954), Color(0xFFFF2E93)),
)

private fun spotifyScreens(d: ReplayData, onSave: () -> Unit): List<StoryScreen> {
    val screens = mutableListOf<StoryScreen>()
    var palette = 0
    fun add(content: @Composable () -> Unit) {
        val variant = palette
        val p = SpotifyPalettes[variant % SpotifyPalettes.size]
        palette++
        screens += StoryScreen(
            background = { AnimatedRippleBackground(p.first, p.second, p.third, variant) },
            content = content,
        )
    }
    val ink = Color.White

    add {
        Box(Modifier.fillMaxSize()) {
            StoryColumn {
                Reveal(0) { Eyebrow("WAVR  ·  YOUR YEAR IN MUSIC", ink) }
                Spacer(Modifier.height(18.dp))
                Reveal(140) { BigLine("Buckle up.", 84, ink) }
                Spacer(Modifier.height(14.dp))
                Reveal(300) {
                    SubLine(
                        "This is your listening, wrapped up" +
                            (d.sinceLabel?.let { " since $it" } ?: "") + ".",
                        ink,
                    )
                }
            }
            Reveal(520, Modifier.align(Alignment.TopEnd).padding(top = 84.dp, end = 64.dp)) {
                StarburstSticker("wavr", Color(0xFFFFD02F), sizeDp = 124)
            }
        }
    }
    add {
        StoryColumn {
            Reveal(0) { Eyebrow("YOU LISTENED FOR", ink) }
            Spacer(Modifier.height(10.dp))
            WrappedCountUp(d.approxMinutes, 110, ink)
            Reveal(260) { BigLine("approx. minutes", 44, ink) }
            Spacer(Modifier.height(14.dp))
            Reveal(420) {
                SubLine(
                    "Across " + grouped(d.plays.toLong()) + " plays on this PC. " +
                        "That's about " + grouped(d.approxMinutes / 60) + " hours of music.",
                    ink,
                )
            }
        }
    }
    // No release-year data in the play log, so no invented "listening age":
    // the real exploration numbers take that slot instead.
    add {
        StoryColumn {
            Reveal(0) { Eyebrow("YOUR LISTENING UNIVERSE", ink) }
            Spacer(Modifier.height(16.dp))
            WrappedCountUp(d.distinctSongs.toLong(), 96, ink)
            Reveal(260) { BigLine("different songs", 42, ink) }
            Spacer(Modifier.height(14.dp))
            Reveal(420) {
                SubLine(
                    "From " + grouped(d.distinctArtists.toLong()) + " artists" +
                        (if (d.distinctAlbums > 0) {
                            " and " + grouped(d.distinctAlbums.toLong()) + " albums"
                        } else {
                            ""
                        }) + ". You did not stay in one lane.",
                    ink,
                )
            }
        }
    }
    // No genre data in the play log either: artists are the honest version
    // of "you jumped between N genres".
    if (d.topArtistEntries.isNotEmpty()) {
        add {
            StoryColumn {
                Reveal(0) { Eyebrow("YOU JUMPED BETWEEN", ink) }
                Spacer(Modifier.height(10.dp))
                WrappedCountUp(d.distinctArtists.toLong(), 96, ink)
                Reveal(260) { BigLine("artists", 42, ink) }
                Spacer(Modifier.height(20.dp))
                d.topArtistEntries.take(5).forEachIndexed { rowIndex, artist ->
                  Reveal(380 + rowIndex * 110) {
                    Row(
                        Modifier.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        WavrArtwork(
                            artworkUrl(artist.videoId),
                            artist.name,
                            Modifier.size(44.dp),
                            CircleShape,
                        )
                        Spacer(Modifier.width(14.dp))
                        Text(
                            artist.name,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                  }
                }
            }
        }
    }
    if (d.topArtistEntries.isNotEmpty()) {
        val (status, blurb) = soundStatus(d.topArtistShare)
        add {
            StoryColumn {
                Reveal(0) { Eyebrow("YOUR SOUND STATUS", ink) }
                Spacer(Modifier.height(16.dp))
                Reveal(150) { BigLine(status, 64, ink) }
                Spacer(Modifier.height(14.dp))
                Reveal(320) { SubLine(blurb, ink) }
                d.topArtistEntries.firstOrNull()?.let { top ->
                    Spacer(Modifier.height(22.dp))
                    Reveal(480) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        WavrArtwork(
                            artworkUrl(top.videoId),
                            top.name,
                            Modifier.size(64.dp),
                            RoundedCornerShape(14.dp),
                        )
                        Spacer(Modifier.width(16.dp))
                        Column {
                            Text(
                                top.name,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Black,
                                color = ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                top.plays.toString() + " plays",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = ink.copy(alpha = 0.85f),
                            )
                        }
                    }
                    }
                }
            }
        }
    }
    val countdown = d.topSongEntries.take(5)
    if (countdown.size >= 2) {
        add {
            StoryColumn {
                Reveal(0) { Eyebrow("YOUR TOP SONGS", ink) }
                Spacer(Modifier.height(16.dp))
                Reveal(150) { BigLine("The countdown.", 64, ink) }
                Spacer(Modifier.height(12.dp))
                Reveal(320) {
                    SubLine("From #" + countdown.size + " all the way to your #1.", ink)
                }
            }
        }
        countdown.asReversed().forEachIndexed { revIndex, song ->
            val rank = countdown.size - revIndex
            add {
                Box(Modifier.fillMaxSize().padding(horizontal = 56.dp, vertical = 72.dp)) {
                    Column(
                        Modifier.fillMaxSize().widthIn(max = 760.dp)
                            .align(Alignment.Center),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Reveal(0) { Eyebrow("#" + rank, ink) }
                        Spacer(Modifier.height(18.dp))
                        WrappedZoomArtwork(
                            artworkUrl(song.videoId),
                            song.name,
                            sizeDp = 300,
                            shape = RoundedCornerShape(24.dp),
                            stickerLabel = "#" + rank,
                            stickerColor = if (rank == 1) {
                                Color(0xFFFFD02F)
                            } else {
                                Color(0xFF69F0AE)
                            },
                        )
                        Spacer(Modifier.height(22.dp))
                        Reveal(380) {
                        Text(
                            song.name,
                            fontSize = 40.sp,
                            lineHeight = 44.sp,
                            fontWeight = FontWeight.Black,
                            color = ink,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        }
                        Spacer(Modifier.height(8.dp))
                        Reveal(540) {
                            SubLine(
                                listOfNotNull(song.detail, song.plays.toString() + " plays")
                                    .joinToString("  ·  "),
                                ink,
                            )
                        }
                    }
                }
            }
        }
    }
    if (d.topSongEntries.isNotEmpty()) {
        add {
            StoryColumn {
                Reveal(0) { Eyebrow("YOUR TOP SONGS", ink) }
                Spacer(Modifier.height(18.dp))
                d.topSongEntries.take(5).forEachIndexed { i, song ->
                  Reveal(140 + i * 120) {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            (i + 1).toString(),
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Black,
                            color = ink,
                            modifier = Modifier.width(44.dp),
                        )
                        WavrArtwork(
                            artworkUrl(song.videoId),
                            song.name,
                            Modifier.size(56.dp),
                            RoundedCornerShape(12.dp),
                        )
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                song.name,
                                fontSize = 21.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            song.detail?.let {
                                Text(
                                    it,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = ink.copy(alpha = 0.8f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Text(
                            song.plays.toString(),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = ink.copy(alpha = 0.85f),
                        )
                    }
                  }
                }
            }
        }
    }
    if (d.topArtistEntries.size >= 2) {
        add { TradingCards(d) }
    }
    d.topArtistEntries.firstOrNull()?.let { top ->
        add {
            Box(Modifier.fillMaxSize().padding(horizontal = 56.dp, vertical = 72.dp)) {
                Column(
                    Modifier.fillMaxSize().widthIn(max = 760.dp).align(Alignment.Center),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Reveal(0) { Eyebrow("YOUR #1 ARTIST", ink) }
                    Spacer(Modifier.height(20.dp))
                    WrappedZoomArtwork(
                        artworkUrl(top.videoId),
                        top.name,
                        sizeDp = 280,
                        shape = CircleShape,
                        stickerLabel = "#1",
                        stickerColor = Color(0xFFFF2E93),
                    )
                    Spacer(Modifier.height(22.dp))
                    Reveal(400) {
                    Text(
                        top.name,
                        fontSize = 52.sp,
                        lineHeight = 56.sp,
                        fontWeight = FontWeight.Black,
                        color = ink,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    }
                    Spacer(Modifier.height(10.dp))
                    Reveal(560) {
                        SubLine(
                            top.plays.toString() + " plays — " +
                                (d.topArtistShare * 100).roundToInt() +
                                "% of everything you heard.",
                            ink,
                        )
                    }
                }
            }
        }
    }
    add {
        Box(Modifier.fillMaxSize()) {
            Reveal(60) { SummaryCard(d, onSave, spotify = true) }
            Reveal(520, Modifier.align(Alignment.TopEnd).padding(top = 84.dp, end = 64.dp)) {
                StarburstSticker("wavr", Color(0xFF1DB954), sizeDp = 116)
            }
        }
    }
    return screens
}

@Composable
private fun TradingCards(d: ReplayData) {
    val artists = d.topArtistEntries.take(5)
    var cardIndex by remember { mutableStateOf(0) }
    var flipped by remember(cardIndex) { mutableStateOf(false) }
    val artist = artists[cardIndex.coerceIn(0, artists.lastIndex)]
    val flip by animateFloatAsState(
        if (flipped) 180f else 0f,
        spring(dampingRatio = 0.55f, stiffness = 120f),
        label = "cardFlip",
    )
    val shineTransition = rememberInfiniteTransition(label = "cardShine")
    val shinePhase by shineTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(3000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "cardShinePhase",
    )
    StoryColumn {
        Reveal(0) { Eyebrow("YOUR TOP ARTISTS — THE PACK", Color.White) }
        Spacer(Modifier.height(8.dp))
        Reveal(140) { SubLine("Tap the card to flip it.", Color.White) }
        Spacer(Modifier.height(20.dp))
        Box(
            Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
          key(cardIndex) {
           Reveal(120) {
            Box(Modifier.width(348.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier.width(300.dp).height(420.dp)
                    .graphicsLayer {
                        rotationY = flip
                        cameraDistance = 14f * density
                        val pop = 1f + 0.07f * sin(flip * PI.toFloat() / 180f)
                        scaleX = pop
                        scaleY = pop
                    }
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF1DB954), Color(0xFF0E6B3A)),
                        ),
                    )
                    .border(3.dp, Color.White.copy(alpha = 0.85f), RoundedCornerShape(22.dp))
                    .clickable { flipped = !flipped }
                    .padding(20.dp),
            ) {
                if (flip <= 90f) {
                    Column(Modifier.fillMaxSize()) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                "#" + (cardIndex + 1),
                                fontSize = 26.sp,
                                fontWeight = FontWeight.Black,
                                color = Color.Black,
                            )
                            Text(
                                "wavr",
                                fontFamily = WavrFonts.serifItalic,
                                fontStyle = FontStyle.Italic,
                                fontSize = 22.sp,
                                color = Color.Black,
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        WavrArtwork(
                            artworkUrl(artist.videoId),
                            artist.name,
                            Modifier.fillMaxWidth().height(230.dp),
                            RoundedCornerShape(16.dp),
                        )
                        Spacer(Modifier.height(16.dp))
                        Text(
                            artist.name,
                            fontSize = 30.sp,
                            lineHeight = 33.sp,
                            fontWeight = FontWeight.Black,
                            color = Color.Black,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            "TOP ARTIST  ·  TAP TO FLIP",
                            fontSize = 11.sp,
                            letterSpacing = 2.sp,
                            fontWeight = FontWeight.Black,
                            color = Color.Black.copy(alpha = 0.65f),
                        )
                    }
                } else {
                    Column(
                        Modifier.fillMaxSize().graphicsLayer { rotationY = 180f },
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Eyebrow("THE NUMBERS", Color.Black)
                        Spacer(Modifier.height(16.dp))
                        BigLine(artist.plays.toString() + " plays", 44, Color.Black)
                        Spacer(Modifier.height(12.dp))
                        SubLine(
                            (artist.plays.toFloat() / d.plays.coerceAtLeast(1) * 100)
                                .roundToInt().toString() +
                                "% of everything you played" +
                                (artist.detail?.let { ", including $it" } ?: "") + ".",
                            Color.Black,
                        )
                        Spacer(Modifier.height(18.dp))
                        Text(
                            "Rank #" + (cardIndex + 1) + " of your top " + artists.size,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.Black.copy(alpha = 0.75f),
                        )
                    }
                }
                // Holographic shine sweeping the card face.
                val sweepX = -260f + shinePhase * 820f
                Box(
                    Modifier.matchParentSize().clip(RoundedCornerShape(22.dp)).background(
                        Brush.linearGradient(
                            listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = 0.28f),
                                Color(0xFFFF2E93).copy(alpha = 0.14f),
                                Color.Transparent,
                            ),
                            start = Offset(sweepX, 0f),
                            end = Offset(sweepX + 240f, 420f),
                        ),
                    ),
                )
            }
            StarburstSticker(
                "#" + (cardIndex + 1),
                Color(0xFFFFD02F),
                sizeDp = 92,
                modifier = Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-22).dp),
            )
            }
           }
          }
        }
        Spacer(Modifier.height(20.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StoryNavButton("‹  Prev card", Color.White, enabled = cardIndex > 0) {
                if (cardIndex > 0) cardIndex--
            }
            Spacer(Modifier.width(16.dp))
            Text(
                (cardIndex + 1).toString() + " / " + artists.size,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White.copy(alpha = 0.85f),
            )
            Spacer(Modifier.width(16.dp))
            StoryNavButton(
                "Next card  ›",
                Color.White,
                enabled = cardIndex < artists.lastIndex,
            ) {
                if (cardIndex < artists.lastIndex) cardIndex++
            }
        }
    }
}

@Composable
private fun SummaryCard(d: ReplayData, onSave: () -> Unit, spotify: Boolean) {
    val ink = if (spotify) Color.Black else Color.White
    StoryColumn {
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                .background(if (spotify) Color(0xFFF2F2F2) else Obsidian)
                .then(
                    if (spotify) {
                        Modifier
                    } else {
                        Modifier.border(
                            1.dp,
                            Champagne.copy(alpha = 0.5f),
                            RoundedCornerShape(24.dp),
                        )
                    },
                )
                .padding(30.dp),
        ) {
            Column {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "wavr",
                        fontFamily = WavrFonts.serifItalic,
                        fontStyle = FontStyle.Italic,
                        fontSize = 34.sp,
                        color = if (spotify) ink else Champagne,
                    )
                    Text(
                        "REPLAY",
                        fontSize = 12.sp,
                        letterSpacing = 3.sp,
                        fontWeight = FontWeight.Black,
                        color = ink.copy(alpha = 0.6f),
                    )
                }
                Spacer(Modifier.height(20.dp))
                Row {
                    SummaryColumn(
                        "Top Artists",
                        d.topArtistEntries.map { it.name },
                        ink,
                        Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(24.dp))
                    SummaryColumn(
                        "Top Songs",
                        d.topSongEntries.map { it.name },
                        ink,
                        Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(22.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(36.dp)) {
                    Column {
                        Text(
                            grouped(d.approxMinutes),
                            fontSize = 36.sp,
                            fontWeight = FontWeight.Black,
                            color = ink,
                        )
                        Text(
                            "approx. minutes",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = ink.copy(alpha = 0.6f),
                        )
                    }
                    Column {
                        Text(
                            d.distinctArtists.toString(),
                            fontSize = 36.sp,
                            fontWeight = FontWeight.Black,
                            color = ink,
                        )
                        Text(
                            "artists explored",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = ink.copy(alpha = 0.6f),
                        )
                    }
                    d.topAlbums.firstOrNull()?.let { (album, _) ->
                        Column(Modifier.weight(1f)) {
                            Text(
                                album,
                                fontSize = 24.sp,
                                lineHeight = 27.sp,
                                fontWeight = FontWeight.Black,
                                color = ink,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "top album",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = ink.copy(alpha = 0.6f),
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        Box(
            Modifier.clip(RoundedCornerShape(999.dp))
                .background(if (spotify) Color(0xFF1DB954) else Champagne)
                .clickable { onSave() }
                .padding(horizontal = 24.dp, vertical = 13.dp),
        ) {
            Text(
                "Save card image",
                fontSize = 15.sp,
                fontWeight = FontWeight.Black,
                color = Color.Black,
            )
        }
    }
}

@Composable
private fun SummaryColumn(
    title: String,
    rows: List<String>,
    ink: Color,
    modifier: Modifier,
) {
    Column(modifier) {
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.Black, color = ink)
        Spacer(Modifier.height(9.dp))
        if (rows.isEmpty()) {
            Text("Nothing yet", fontSize = 14.sp, color = ink.copy(alpha = 0.55f))
        }
        rows.take(5).forEachIndexed { i, name ->
            Text(
                (i + 1).toString() + ". " + name,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(vertical = 3.dp),
            )
        }
    }
}

@Composable
internal fun SpotifyReplayPage(d: ReplayData, onPlayStory: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)),
        ) {
            AnimatedRippleBackground(
                Color(0xFF2B0A4A),
                Color(0xFF6A1B9A),
                Color(0xFF1DB954),
                variant = 0,
                modifier = Modifier.matchParentSize(),
            )
            Column(Modifier.padding(30.dp)) {
                Reveal(0) { Eyebrow("YOUR MUSIC, WRAPPED", Color.White) }
                Spacer(Modifier.height(14.dp))
                Reveal(130) { BigLine("Buckle up.", 56, Color.White) }
                Spacer(Modifier.height(10.dp))
                Reveal(260) {
                    SubLine(
                        grouped(d.approxMinutes) + " approx. minutes, " +
                            grouped(d.plays.toLong()) + " plays" +
                            (d.topArtistEntries.firstOrNull()?.let { ", and ${it.name} on top" }
                                ?: "") + ".",
                        Color.White,
                    )
                }
                Spacer(Modifier.height(22.dp))
                Reveal(400) {
                Box(
                    Modifier.clip(RoundedCornerShape(999.dp))
                        .background(Color(0xFF1DB954))
                        .clickable { onPlayStory() }
                        .padding(horizontal = 26.dp, vertical = 14.dp),
                ) {
                    Text(
                        "▶  Play your story",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Black,
                        color = Color.Black,
                    )
                }
                }
                Spacer(Modifier.height(10.dp))
                Reveal(520) {
                    Text(
                        "Tap through, or use ← → keys. Esc closes.",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.75f),
                    )
                }
            }
            Reveal(620, Modifier.align(Alignment.TopEnd).padding(top = 22.dp, end = 26.dp)) {
                StarburstSticker("wavr", Color(0xFFFF2E93), sizeDp = 104, ink = Color.White)
            }
        }
        SummaryPreview(d)
    }
}

@Composable
private fun SummaryPreview(d: ReplayData) {
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(Color(0xFFF2F2F2))
            .padding(26.dp),
    ) {
        Column {
            Text(
                "YOUR TOP 5",
                fontSize = 11.sp,
                letterSpacing = 2.sp,
                fontWeight = FontWeight.Black,
                color = Color.Black.copy(alpha = 0.6f),
            )
            Spacer(Modifier.height(14.dp))
            Row {
                SummaryColumn(
                    "Top Songs",
                    d.topSongEntries.map { it.name },
                    Color.Black,
                    Modifier.weight(1f),
                )
                Spacer(Modifier.width(24.dp))
                SummaryColumn(
                    "Top Artists",
                    d.topArtistEntries.map { it.name },
                    Color.Black,
                    Modifier.weight(1f),
                )
                Spacer(Modifier.width(24.dp))
                SummaryColumn(
                    "Top Albums",
                    d.topAlbumEntries.map { it.name },
                    Color.Black,
                    Modifier.weight(1f),
                )
            }
        }
    }
}

// ── Apple-style Replay ──────────────────────────────────────────────────────

private val AppleRed = Color(0xFFFA2C55)
private val AppleCardBg = Color(0xFFF5F5F7)

private data class MedalTier(val label: String, val threshold: Long, val color: Color)

private fun medalTiers(kind: String): List<MedalTier> = when (kind) {
    "minutes" -> listOf(
        MedalTier("Bronze", 500, Color(0xFFCD7F32)),
        MedalTier("Silver", 2_500, Color(0xFF9E9EA7)),
        MedalTier("Gold", 10_000, Color(0xFFFFC531)),
    )
    "tracks" -> listOf(
        MedalTier("Bronze", 50, Color(0xFFCD7F32)),
        MedalTier("Silver", 250, Color(0xFF9E9EA7)),
        MedalTier("Gold", 1_000, Color(0xFFFFC531)),
    )
    else -> listOf(
        MedalTier("Bronze", 10, Color(0xFFCD7F32)),
        MedalTier("Silver", 50, Color(0xFF9E9EA7)),
        MedalTier("Gold", 200, Color(0xFFFFC531)),
    )
}

@Composable
internal fun AppleReplayPage(
    d: ReplayData,
    onPlayReel: () -> Unit,
    onSaved: (String?) -> Unit,
) {
    val (next, fraction) = milestone(d.approxMinutes)
    var picked by remember { mutableStateOf<List<String>>(emptyList()) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // White, clean hero — huge minutes, like the real Replay page.
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                .background(Color.White)
                .border(1.dp, Color.Black.copy(alpha = 0.08f), RoundedCornerShape(24.dp))
                .padding(30.dp),
        ) {
            Column {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Replay",
                        fontSize = 40.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.Black,
                    )
                    Text(
                        "wavr",
                        fontFamily = WavrFonts.serifItalic,
                        fontStyle = FontStyle.Italic,
                        fontSize = 26.sp,
                        color = Color.Black.copy(alpha = 0.55f),
                    )
                }
                Text(
                    "HIGHLIGHT REEL" +
                        (d.sinceLabel?.let { "  ·  SINCE " + it.uppercase() } ?: ""),
                    fontSize = 11.sp,
                    letterSpacing = 2.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = AppleRed,
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    grouped(d.approxMinutes),
                    fontSize = 96.sp,
                    lineHeight = 96.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-2).sp,
                    color = Color.Black,
                )
                Text(
                    "approx. minutes listened",
                    fontSize = 21.sp,
                    color = Color.Black.copy(alpha = 0.55f),
                )
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(30.dp)) {
                    AppleStat(grouped(d.plays.toLong()), "plays")
                    AppleStat(d.distinctSongs.toString(), "songs")
                    AppleStat(d.distinctArtists.toString(), "artists")
                    AppleStat(d.distinctAlbums.toString(), "albums")
                }
                Spacer(Modifier.height(22.dp))
                Box(
                    Modifier.clip(RoundedCornerShape(999.dp))
                        .background(AppleRed)
                        .clickable { onPlayReel() }
                        .padding(horizontal = 24.dp, vertical = 13.dp),
                ) {
                    Text(
                        "▶  Play Highlight Reel",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                    )
                }
            }
        }

        // Milestone banner + medals.
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                .background(
                    Brush.linearGradient(
                        listOf(AppleRed, Color(0xFFFC5C7D), Color(0xFFFF8A5C)),
                    ),
                )
                .padding(26.dp),
        ) {
            Column {
                Text(
                    "MILESTONE",
                    fontSize = 11.sp,
                    letterSpacing = 2.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White.copy(alpha = 0.85f),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    grouped(d.approxMinutes) + " minutes reached",
                    fontSize = 38.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                )
                Text(
                    grouped(next - d.approxMinutes) + " to go until " + grouped(next),
                    fontSize = 15.sp,
                    color = Color.White.copy(alpha = 0.92f),
                )
                Spacer(Modifier.height(14.dp))
                Box(
                    Modifier.fillMaxWidth().height(7.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.White.copy(alpha = 0.35f)),
                ) {
                    Box(
                        Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(7.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White),
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            MedalCard("Minutes", d.approxMinutes, medalTiers("minutes"), Modifier.weight(1f))
            MedalCard(
                "Tracks",
                d.distinctSongs.toLong(),
                medalTiers("tracks"),
                Modifier.weight(1f),
            )
            MedalCard(
                "Artists",
                d.distinctArtists.toLong(),
                medalTiers("artists"),
                Modifier.weight(1f),
            )
        }

        // Hero cards with real artwork.
        d.topArtistEntries.firstOrNull()?.let { top ->
            AppleHeroCard("TOP ARTIST", top, circular = true) {
                onSaved(runCatching { saveHighlightCard("Top Artist", listOf(top.name, top.plays.toString() + " plays")).absolutePath }.getOrNull())
            }
        }
        d.topSongEntries.firstOrNull()?.let { top ->
            AppleHeroCard("TOP SONG", top, circular = false) {
                onSaved(runCatching { saveHighlightCard("Top Song", listOf(top.name, listOfNotNull(top.detail, top.plays.toString() + " plays").joinToString("  ·  "))).absolutePath }.getOrNull())
            }
        }
        d.topAlbumEntries.firstOrNull()?.let { top ->
            AppleHeroCard("TOP ALBUM", top, circular = false) {
                onSaved(runCatching { saveHighlightCard("Top Album", listOf(top.name, top.plays.toString() + " plays")).absolutePath }.getOrNull())
            }
        }

        // Top artist per month.
        if (d.monthlyTopArtists.isNotEmpty()) {
            AppleSectionCard("Top artist by month") {
                d.monthlyTopArtists.forEach { month ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        WavrArtwork(
                            artworkUrl(month.videoId),
                            month.artist,
                            Modifier.size(46.dp),
                            CircleShape,
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                month.artist,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.Black,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                month.label,
                                fontSize = 13.sp,
                                color = Color.Black.copy(alpha = 0.5f),
                            )
                        }
                        Text(
                            month.plays.toString() + " plays",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.Black.copy(alpha = 0.55f),
                        )
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            AppleTopList("Top Songs", d.topSongEntries, Modifier.weight(1f))
            AppleTopList("Top Albums", d.topAlbumEntries, Modifier.weight(1f))
        }
        AppleTopList("Top Artists", d.topArtistEntries, Modifier.fillMaxWidth())

        // Year over year, only when a prior year really exists in the log.
        val years = d.minutesByYear.keys.sorted()
        if (years.size >= 2) {
            val current = years.last()
            val previous = years[years.size - 2]
            val curMin = d.minutesByYear[current] ?: 0L
            val prevMin = d.minutesByYear[previous] ?: 0L
            AppleSectionCard("Year over year") {
                Row(horizontalArrangement = Arrangement.spacedBy(36.dp)) {
                    AppleStat(grouped(prevMin), previous.toString() + " minutes")
                    AppleStat(grouped(curMin), current.toString() + " minutes")
                    if (prevMin > 0) {
                        val change = ((curMin - prevMin).toFloat() / prevMin * 100).roundToInt()
                        AppleStat(
                            (if (change >= 0) "+" else "") + change + "%",
                            "vs " + previous,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    grouped((d.playsByYear[current] ?: 0).toLong()) + " plays in " +
                        current + ", " +
                        grouped((d.playsByYear[previous] ?: 0).toLong()) +
                        " in " + previous + ".",
                    fontSize = 14.sp,
                    color = Color.Black.copy(alpha = 0.55f),
                )
            }
        }

        // All Time dashboard.
        AppleSectionCard("All Time") {
            Text(
                "Everything since your first stream" +
                    (d.sinceLabel?.let { " in $it" } ?: "") + ".",
                fontSize = 14.sp,
                color = Color.Black.copy(alpha = 0.55f),
            )
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(30.dp)) {
                AppleStat(grouped(d.approxMinutes), "total minutes")
                AppleStat(grouped(d.plays.toLong()), "total plays")
                AppleStat(d.distinctSongs.toString(), "songs")
                AppleStat(d.distinctArtists.toString(), "artists")
            }
            Spacer(Modifier.height(16.dp))
            Row {
                SummaryColumn(
                    "Top Artists",
                    d.topArtistEntries.map { it.name },
                    Color.Black,
                    Modifier.weight(1f),
                )
                Spacer(Modifier.width(24.dp))
                SummaryColumn(
                    "Top Songs",
                    d.topSongEntries.map { it.name },
                    Color.Black,
                    Modifier.weight(1f),
                )
                Spacer(Modifier.width(24.dp))
                SummaryColumn(
                    "Top Albums",
                    d.topAlbumEntries.map { it.name },
                    Color.Black,
                    Modifier.weight(1f),
                )
            }
        }

        // Pick up to 6 highlight cards to save as one image.
        val highlights = highlightOptions(d)
        if (highlights.isNotEmpty()) {
            AppleSectionCard("Your highlight cards") {
                Text(
                    "Pick up to 6, then save them as one card image. " +
                        picked.size + " / 6 picked.",
                    fontSize = 14.sp,
                    color = Color.Black.copy(alpha = 0.55f),
                )
                Spacer(Modifier.height(14.dp))
                highlights.forEach { (title, value) ->
                    val selected = title in picked
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (selected) AppleRed.copy(alpha = 0.10f) else Color.White)
                            .border(
                                1.dp,
                                if (selected) AppleRed else Color.Black.copy(alpha = 0.10f),
                                RoundedCornerShape(16.dp),
                            )
                            .clickable {
                                picked = when {
                                    selected -> picked - title
                                    picked.size < 6 -> picked + title
                                    else -> picked
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(24.dp).clip(CircleShape)
                                .background(if (selected) AppleRed else Color.Black.copy(alpha = 0.10f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                if (selected) "✓" else "+",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (selected) Color.White else Color.Black.copy(alpha = 0.55f),
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                title,
                                fontSize = 12.sp,
                                letterSpacing = 1.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = AppleRed,
                            )
                            Text(
                                value,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.Black,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Box(
                    Modifier.clip(RoundedCornerShape(999.dp))
                        .background(if (picked.isEmpty()) Color.Black.copy(alpha = 0.15f) else Color.Black)
                        .clickable(enabled = picked.isNotEmpty()) {
                            val lines = highlights
                                .filter { it.first in picked }
                                .flatMap { listOf(it.first.uppercase(), it.second) }
                            onSaved(
                                runCatching {
                                    saveHighlightCard("Replay Highlights", lines).absolutePath
                                }.getOrNull(),
                            )
                        }
                        .padding(horizontal = 22.dp, vertical = 12.dp),
                ) {
                    Text(
                        "Save picked cards as image",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                    )
                }
            }
        }
    }
}

private fun highlightOptions(d: ReplayData): List<Pair<String, String>> = buildList {
    add("Minutes" to grouped(d.approxMinutes) + " approx. minutes")
    add("Plays" to grouped(d.plays.toLong()) + " plays")
    d.topArtistEntries.firstOrNull()?.let {
        add("Top Artist" to it.name + " — " + it.plays + " plays")
    }
    d.topSongEntries.firstOrNull()?.let {
        add("Top Song" to it.name + " — " + it.plays + " plays")
    }
    d.topAlbumEntries.firstOrNull()?.let {
        add("Top Album" to it.name + " — " + it.plays + " plays")
    }
    add("Artists explored" to d.distinctArtists.toString() + " artists")
    add("Songs explored" to d.distinctSongs.toString() + " songs")
    d.peakHour?.let { add("Peak hour" to "You listen most around $it:00") }
    d.busiestDay?.let { add("Biggest day" to it + " — " + d.busiestDayPlays + " plays") }
    d.monthlyTopArtists.lastOrNull()?.let {
        add("Artist of the month" to it.artist + " — " + it.label)
    }
}

@Composable
private fun AppleStat(value: String, label: String) {
    Column {
        Text(value, fontSize = 27.sp, fontWeight = FontWeight.ExtraBold, color = Color.Black)
        Text(label, fontSize = 13.sp, color = Color.Black.copy(alpha = 0.5f))
    }
}

@Composable
private fun AppleSectionCard(title: String, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
            .background(AppleCardBg)
            .padding(24.dp),
    ) {
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Color.Black)
        Spacer(Modifier.height(12.dp))
        content()
    }
}

@Composable
private fun MedalCard(
    title: String,
    value: Long,
    tiers: List<MedalTier>,
    modifier: Modifier,
) {
    val earned = tiers.lastOrNull { value >= it.threshold }
    val nextTier = tiers.firstOrNull { value < it.threshold }
    Column(
        modifier.clip(RoundedCornerShape(24.dp))
            .background(AppleCardBg)
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(58.dp).clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(
                            earned?.color ?: Color.Black.copy(alpha = 0.12f),
                            (earned?.color ?: Color.Black.copy(alpha = 0.12f))
                                .copy(alpha = 0.65f),
                        ),
                    ),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "★",
                fontSize = 26.sp,
                fontWeight = FontWeight.Black,
                color = if (earned != null) Color.White else Color.Black.copy(alpha = 0.35f),
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            (earned?.label ?: "No medal yet") + " · " + title,
            fontSize = 15.sp,
            fontWeight = FontWeight.ExtraBold,
            color = Color.Black,
            textAlign = TextAlign.Center,
        )
        Text(
            grouped(value) + " " + title.lowercase(),
            fontSize = 13.sp,
            color = Color.Black.copy(alpha = 0.55f),
        )
        if (nextTier != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                grouped(nextTier.threshold - value) + " to " + nextTier.label,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = AppleRed,
            )
        }
    }
}

@Composable
private fun AppleHeroCard(
    eyebrow: String,
    entry: ReplayEntry,
    circular: Boolean,
    onSave: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
            .background(AppleCardBg)
            .padding(22.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WavrArtwork(
            artworkUrl(entry.videoId),
            entry.name,
            Modifier.size(84.dp),
            if (circular) CircleShape else RoundedCornerShape(18.dp),
        )
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            Text(
                eyebrow,
                fontSize = 11.sp,
                letterSpacing = 2.sp,
                fontWeight = FontWeight.ExtraBold,
                color = AppleRed,
            )
            Text(
                entry.name,
                fontSize = 29.sp,
                lineHeight = 33.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.Black,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOfNotNull(entry.detail, entry.plays.toString() + " plays")
                    .joinToString("  ·  "),
                fontSize = 14.sp,
                color = Color.Black.copy(alpha = 0.55f),
            )
        }
        Box(
            Modifier.clip(RoundedCornerShape(999.dp))
                .background(Color.Black)
                .clickable { onSave() }
                .padding(horizontal = 16.dp, vertical = 9.dp),
        ) {
            Text(
                "Save image",
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
            )
        }
    }
}

@Composable
private fun AppleTopList(title: String, rows: List<ReplayEntry>, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(24.dp))
            .background(AppleCardBg)
            .padding(20.dp),
    ) {
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Color.Black)
        Spacer(Modifier.height(10.dp))
        if (rows.isEmpty()) {
            Text("Nothing yet", fontSize = 13.sp, color = Color.Black.copy(alpha = 0.45f))
        }
        rows.take(5).forEachIndexed { i, entry ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    (i + 1).toString(),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = AppleRed,
                    modifier = Modifier.width(28.dp),
                )
                WavrArtwork(
                    artworkUrl(entry.videoId),
                    entry.name,
                    Modifier.size(40.dp),
                    RoundedCornerShape(9.dp),
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        entry.name,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.Black,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    entry.detail?.let {
                        Text(
                            it,
                            fontSize = 12.sp,
                            color = Color.Black.copy(alpha = 0.5f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Text(
                    entry.plays.toString(),
                    fontSize = 12.sp,
                    color = Color.Black.copy(alpha = 0.45f),
                )
            }
        }
    }
}

/** White Replay-style PNG for one highlight card (or the picked set). */
internal fun saveHighlightCard(title: String, lines: List<String>): File {
    val width = 1080
    val height = 1350
    val image = java.awt.image.BufferedImage(
        width,
        height,
        java.awt.image.BufferedImage.TYPE_INT_RGB,
    )
    val g = image.createGraphics()
    g.color = java.awt.Color(0xF5, 0xF5, 0xF7)
    g.fillRect(0, 0, width, height)
    fun text(value: String, x: Int, y: Int, size: Int, bold: Boolean, color: java.awt.Color) {
        g.color = color
        g.font = java.awt.Font(
            java.awt.Font.SANS_SERIF,
            if (bold) java.awt.Font.BOLD else java.awt.Font.PLAIN,
            size,
        )
        g.drawString(value.take(40), x, y)
    }
    text("REPLAY", 80, 170, 44, true, java.awt.Color(0xFA, 0x2C, 0x55))
    text(title, 80, 260, 64, true, java.awt.Color.BLACK)
    var y = 400
    lines.take(14).forEachIndexed { i, line ->
        val isLabel = line == line.uppercase() && line.any { it.isLetter() }
        text(
            line,
            80,
            y,
            if (isLabel) 34 else 46,
            isLabel || i == 0,
            if (isLabel) java.awt.Color(0xFA, 0x2C, 0x55) else java.awt.Color.BLACK,
        )
        y += if (isLabel) 58 else 74
    }
    text("wavr", 80, height - 90, 44, true, java.awt.Color(0x8E, 0x8E, 0x93))
    g.dispose()
    val out = File(DesktopPaths.dataDir, "replay-highlight.png")
    out.parentFile?.mkdirs()
    javax.imageio.ImageIO.write(image, "png", out)
    return out
}

private fun appleScreens(d: ReplayData, onSave: () -> Unit): List<StoryScreen> {
    val screens = mutableListOf<StoryScreen>()
    fun add(content: @Composable () -> Unit) {
        screens += StoryScreen(
            background = { Box(Modifier.fillMaxSize().background(Color.White)) },
            content = content,
        )
    }
    add {
        StoryColumn {
            Text(
                "Replay",
                fontSize = 64.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-1).sp,
                color = Color.Black,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Your Highlight Reel" +
                    (d.sinceLabel?.let { " since $it" } ?: "") + ".",
                fontSize = 20.sp,
                color = Color.Black.copy(alpha = 0.55f),
            )
            d.topArtistEntries.firstOrNull()?.let { top ->
                Spacer(Modifier.height(26.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    WavrArtwork(
                        artworkUrl(top.videoId),
                        top.name,
                        Modifier.size(76.dp),
                        CircleShape,
                    )
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text(
                            "FEATURING",
                            fontSize = 11.sp,
                            letterSpacing = 2.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = AppleRed,
                        )
                        Text(
                            top.name,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.Black,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
    add {
        StoryColumn {
            Text(
                "MINUTES LISTENED",
                fontSize = 12.sp,
                letterSpacing = 2.sp,
                fontWeight = FontWeight.ExtraBold,
                color = AppleRed,
            )
            Spacer(Modifier.height(10.dp))
            CountUp(d.approxMinutes, 104, Color.Black)
            Text(
                "approx. minutes across " + grouped(d.plays.toLong()) + " plays",
                fontSize = 20.sp,
                color = Color.Black.copy(alpha = 0.55f),
            )
        }
    }
    val (next, _) = milestone(d.approxMinutes)
    add {
        StoryColumn {
            Text(
                "MILESTONE",
                fontSize = 12.sp,
                letterSpacing = 2.sp,
                fontWeight = FontWeight.ExtraBold,
                color = AppleRed,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                grouped(d.approxMinutes) + " minutes reached",
                fontSize = 52.sp,
                lineHeight = 58.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.Black,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                grouped(next - d.approxMinutes) + " to go until " + grouped(next) + ".",
                fontSize = 20.sp,
                color = Color.Black.copy(alpha = 0.55f),
            )
            Spacer(Modifier.height(22.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                MedalCard("Minutes", d.approxMinutes, medalTiers("minutes"), Modifier.weight(1f))
                MedalCard("Tracks", d.distinctSongs.toLong(), medalTiers("tracks"), Modifier.weight(1f))
                MedalCard("Artists", d.distinctArtists.toLong(), medalTiers("artists"), Modifier.weight(1f))
            }
        }
    }
    d.topArtistEntries.firstOrNull()?.let { top ->
        add { AppleReelHero("TOP ARTIST", top, circular = true) }
    }
    d.topSongEntries.firstOrNull()?.let { top ->
        add { AppleReelHero("TOP SONG", top, circular = false) }
    }
    d.topAlbumEntries.firstOrNull()?.let { top ->
        add { AppleReelHero("TOP ALBUM", top, circular = false) }
    }
    if (d.monthlyTopArtists.isNotEmpty()) {
        screens += StoryScreen(
            background = { Box(Modifier.fillMaxSize().background(Color.White)) },
            content = { AppleMonthlyScreen(d) },
        )
    }
    val years = d.minutesByYear.keys.sorted()
    if (years.size >= 2) {
        val current = years.last()
        val previous = years[years.size - 2]
        val curMin = d.minutesByYear[current] ?: 0L
        val prevMin = d.minutesByYear[previous] ?: 0L
        add {
            StoryColumn {
                Text(
                    "YEAR OVER YEAR",
                    fontSize = 12.sp,
                    letterSpacing = 2.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = AppleRed,
                )
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(44.dp)) {
                    AppleStat(grouped(prevMin), previous.toString() + " minutes")
                    AppleStat(grouped(curMin), current.toString() + " minutes")
                }
                if (prevMin > 0) {
                    val change = ((curMin - prevMin).toFloat() / prevMin * 100).roundToInt()
                    Spacer(Modifier.height(16.dp))
                    Text(
                        (if (change >= 0) "+" else "") + change + "% vs " + previous,
                        fontSize = 34.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = AppleRed,
                    )
                }
            }
        }
    }
    add {
        StoryColumn {
            Text(
                "ALL TIME",
                fontSize = 12.sp,
                letterSpacing = 2.sp,
                fontWeight = FontWeight.ExtraBold,
                color = AppleRed,
            )
            Spacer(Modifier.height(14.dp))
            Text(
                grouped(d.approxMinutes) + " minutes",
                fontSize = 56.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.Black,
            )
            Text(
                "since your first stream" +
                    (d.sinceLabel?.let { " in $it" } ?: "") + ".",
                fontSize = 19.sp,
                color = Color.Black.copy(alpha = 0.55f),
            )
            Spacer(Modifier.height(22.dp))
            Row {
                SummaryColumn(
                    "Top Artists",
                    d.topArtistEntries.map { it.name },
                    Color.Black,
                    Modifier.weight(1f),
                )
                Spacer(Modifier.width(24.dp))
                SummaryColumn(
                    "Top Songs",
                    d.topSongEntries.map { it.name },
                    Color.Black,
                    Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(24.dp))
            Box(
                Modifier.clip(RoundedCornerShape(999.dp))
                    .background(AppleRed)
                    .clickable { onSave() }
                    .padding(horizontal = 24.dp, vertical = 13.dp),
            ) {
                Text(
                    "Save card image",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                )
            }
        }
    }
    return screens
}


/**
 * Apple-style "Top Artist by Month" screen: artist photo hero melting via
 * gradient into a solid colour derived from the artist, Replay'YY header,
 * month rows with round photos, and side dot indicators. wavr wordmark,
 * real monthly play-log data only.
 */
@Composable
private fun AppleMonthlyScreen(d: ReplayData) {
    val months = d.monthlyTopArtists
    val hero = months.last()
    val yearLabel = hero.label.substringAfterLast(" ").toIntOrNull()
        ?.let { "Replay'" + (it % 100).toString().padStart(2, '0') } ?: "Replay"
    // Solid colour derived from the hero artist (stable per artist).
    val hue = (hero.artist.hashCode().mod(360)).toFloat()
    val solid = Color.hsv(hue, 0.55f, 0.42f)
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().fillMaxHeight(0.42f)) {
                WavrArtwork(
                    artworkUrl(hero.videoId),
                    hero.artist,
                    Modifier.fillMaxSize(),
                    RoundedCornerShape(0.dp),
                )
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Transparent,
                                solid.copy(alpha = 0.55f),
                                solid,
                            ),
                        ),
                    ),
                )
                Row(
                    Modifier.fillMaxWidth()
                        .padding(horizontal = 28.dp, vertical = 52.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        yearLabel,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                    )
                    Text(
                        "wavr",
                        fontFamily = WavrFonts.serifItalic,
                        fontStyle = FontStyle.Italic,
                        fontSize = 24.sp,
                        color = Color.White.copy(alpha = 0.9f),
                    )
                }
                Column(
                    Modifier.align(Alignment.BottomStart)
                        .padding(horizontal = 36.dp, vertical = 18.dp),
                ) {
                    Text(
                        "Top Artist by Month",
                        fontSize = 40.sp,
                        lineHeight = 44.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                    )
                    Text(
                        hero.artist + " closed out " + hero.label + ".",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.85f),
                    )
                }
            }
            Column(
                Modifier.fillMaxSize().background(solid)
                    .padding(horizontal = 36.dp, vertical = 14.dp),
            ) {
                months.forEach { month ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        WavrArtwork(
                            artworkUrl(month.videoId),
                            month.artist,
                            Modifier.size(52.dp),
                            CircleShape,
                        )
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                month.artist,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                month.label,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White.copy(alpha = 0.75f),
                            )
                        }
                        Text(
                            month.plays.toString() + " plays",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White.copy(alpha = 0.85f),
                        )
                    }
                }
            }
        }
        // Side dot indicators, one per month, latest highlighted.
        Column(
            Modifier.align(Alignment.CenterEnd).padding(end = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            months.forEachIndexed { i, _ ->
                val active = i == months.lastIndex
                Box(
                    Modifier.size(if (active) 9.dp else 6.dp).clip(CircleShape)
                        .background(
                            if (active) Color.White else Color.White.copy(alpha = 0.45f),
                        ),
                )
            }
        }
    }
}

@Composable
private fun AppleReelHero(eyebrow: String, entry: ReplayEntry, circular: Boolean) {
    Box(Modifier.fillMaxSize().padding(horizontal = 56.dp, vertical = 72.dp)) {
        Column(
            Modifier.fillMaxSize().widthIn(max = 760.dp).align(Alignment.Center),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                eyebrow,
                fontSize = 12.sp,
                letterSpacing = 2.sp,
                fontWeight = FontWeight.ExtraBold,
                color = AppleRed,
            )
            Spacer(Modifier.height(22.dp))
            var zoomed by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { zoomed = true }
            val scale by animateFloatAsState(
                if (zoomed) 1f else 0.78f,
                tween(durationMillis = 900),
                label = "reelZoom",
            )
            WavrArtwork(
                artworkUrl(entry.videoId),
                entry.name,
                Modifier.size(290.dp).graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                },
                if (circular) CircleShape else RoundedCornerShape(28.dp),
            )
            Spacer(Modifier.height(24.dp))
            Text(
                entry.name,
                fontSize = 48.sp,
                lineHeight = 52.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.Black,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                listOfNotNull(entry.detail, entry.plays.toString() + " plays")
                    .joinToString("  ·  "),
                fontSize = 18.sp,
                color = Color.Black.copy(alpha = 0.55f),
            )
        }
    }
}

// ── wavr premium ────────────────────────────────────────────────────────────

private val ChampagneBright = Color(0xFFF0E2C8)
private val ChampagneDeep = Color(0xFF9B7E52)

/** Hairline rim catching light on the top edge of a glass surface. */
private fun Modifier.wavrGlassRim(radius: Int) = border(
    width = 1.dp,
    brush = Brush.linearGradient(
        listOf(
            Color.White.copy(alpha = 0.36f),
            Champagne.copy(alpha = 0.40f),
            Champagne.copy(alpha = 0.10f),
        ),
    ),
    shape = RoundedCornerShape(radius.dp),
)

/** Fine film grain so the obsidian never reads as a flat AI gradient. */
@Composable
private fun WavrGrain(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val step = 30f
        var row = 0
        var y = step / 2f
        while (y < size.height) {
            var x = if (row % 2 == 0) step / 2f else step
            while (x < size.width) {
                drawCircle(Color.White.copy(alpha = 0.026f), radius = 1.2f, center = Offset(x, y))
                x += step
            }
            y += step
            row++
        }
    }
}

/** wavr's own motif: a champagne waveform at uneven heights. */
@Composable
private fun WavrWaveform(modifier: Modifier = Modifier, bars: Int = 56) {
    Canvas(modifier) {
        val gap = size.width / bars
        for (i in 0 until bars) {
            val t = i.toFloat() / bars
            val h = (0.22f + 0.78f * kotlin.math.abs(sin(t * 9.4f)) *
                (0.55f + 0.45f * sin(t * 3.1f + 1.2f))) * size.height
            drawLine(
                color = Champagne.copy(alpha = 0.16f + 0.5f * (h / size.height)),
                start = Offset(gap * i + gap / 2f, (size.height - h) / 2f),
                end = Offset(gap * i + gap / 2f, (size.height + h) / 2f),
                strokeWidth = gap * 0.42f,
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
            )
        }
    }
}

@Composable
private fun RingsMotif(modifier: Modifier, alpha: Float = 1f) {
    Canvas(modifier) {
        val stroke = Stroke(width = 2.5f)
        listOf(0.98f, 0.78f, 0.58f, 0.39f, 0.21f).forEachIndexed { index, scale ->
            drawCircle(
                color = Champagne.copy(alpha = (0.62f - index * 0.11f) * alpha),
                radius = size.minDimension / 2f * scale,
                center = Offset(size.width / 2f, size.height / 2f),
                style = stroke,
            )
        }
        drawCircle(
            Champagne.copy(alpha = alpha),
            radius = 6f,
            center = Offset(size.width / 2f, size.height / 2f),
        )
    }
}

@Composable
private fun WavrGlass(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val colors = WavrThemeTokens.colors
    Box(
        modifier.shadow(22.dp, RoundedCornerShape(28.dp), clip = false)
            .clip(RoundedCornerShape(28.dp))
            .background(
                Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = 0.085f),
                        Color.White.copy(alpha = 0.028f),
                        Champagne.copy(alpha = 0.05f),
                    ),
                ),
            )
            .background(colors.glassBackground)
            .wavrGlassRim(28)
            .padding(26.dp),
    ) {
        Column { content() }
    }
}

@Composable
internal fun WavrReplayPage(d: ReplayData, onPlayStory: () -> Unit) {
    val colors = WavrThemeTokens.colors
    val (next, fraction) = milestone(d.approxMinutes)
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Hero: obsidian glass, concentric rings, serif wordmark, ring gauge.
        Box(
            Modifier.fillMaxWidth()
                .shadow(30.dp, RoundedCornerShape(34.dp), clip = false)
                .clip(RoundedCornerShape(34.dp))
                .background(Obsidian)
                .wavrGlassRim(34),
        ) {
            // Real frosted glass: the year's artwork blurred behind obsidian.
            d.topArtistEntries.firstOrNull()?.let { top ->
                WavrArtwork(
                    artworkUrl(top.videoId),
                    top.name,
                    Modifier.matchParentSize().blur(72.dp),
                    RoundedCornerShape(0.dp),
                )
            }
            Box(
                Modifier.matchParentSize().background(
                    Brush.verticalGradient(
                        listOf(
                            Obsidian.copy(alpha = 0.60f),
                            Obsidian.copy(alpha = 0.86f),
                            Obsidian.copy(alpha = 0.97f),
                        ),
                    ),
                ),
            )
            Box(
                Modifier.matchParentSize().background(
                    Brush.radialGradient(
                        listOf(Champagne.copy(alpha = 0.20f), Color.Transparent),
                        center = Offset(0f, 0f),
                        radius = 1100f,
                    ),
                ),
            )
            WavrGrain(Modifier.matchParentSize())
            RingsMotif(Modifier.size(340.dp).align(Alignment.TopEnd), alpha = 0.85f)
            Column(Modifier.padding(38.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "wavr",
                        fontFamily = WavrFonts.serifItalic,
                        fontStyle = FontStyle.Italic,
                        fontSize = 54.sp,
                        color = Champagne,
                    )
                    Text(
                        "REPLAY" +
                            (d.sinceLabel?.let { "  ·  SINCE " + it.uppercase() } ?: ""),
                        fontSize = 11.sp,
                        letterSpacing = 4.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.55f),
                    )
                    Spacer(Modifier.height(26.dp))
                    CountUp(d.approxMinutes, 92, Color.White)
                    Text(
                        "approx. minutes  ·  " + grouped(d.plays.toLong()) + " plays",
                        fontFamily = WavrFonts.sans,
                        fontSize = 15.sp,
                        letterSpacing = 0.2.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Champagne,
                    )
                    d.topArtistEntries.firstOrNull()?.let { top ->
                        Spacer(Modifier.height(16.dp))
                        Text(
                            top.name + " led the way — " + top.plays + " plays.",
                            fontSize = 17.sp,
                            fontFamily = WavrFonts.serifItalic,
                            fontStyle = FontStyle.Italic,
                            color = Color.White.copy(alpha = 0.9f),
                        )
                    }
                    Spacer(Modifier.height(26.dp))
                    Box(
                        Modifier.clip(RoundedCornerShape(999.dp))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(ChampagneBright, Champagne, ChampagneDeep),
                                ),
                            )
                            .clickable { onPlayStory() }
                            .padding(horizontal = 26.dp, vertical = 14.dp),
                    ) {
                        Text(
                            "▶  Play your wavr story",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Obsidian,
                        )
                    }
                }
                Spacer(Modifier.width(28.dp))
                // Milestone ring gauge.
                Box(Modifier.size(190.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val stroke = Stroke(width = 13f)
                        drawArc(
                            color = Color.White.copy(alpha = 0.10f),
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = stroke,
                        )
                        drawArc(
                            brush = Brush.sweepGradient(
                                listOf(ChampagneDeep, Champagne, ChampagneBright),
                            ),
                            startAngle = -90f,
                            sweepAngle = 360f * fraction.coerceIn(0f, 1f),
                            useCenter = false,
                            style = stroke,
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            (fraction * 100).roundToInt().toString() + "%",
                            fontFamily = WavrFonts.sans,
                            letterSpacing = (-1).sp,
                            fontSize = 38.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                        )
                        Text(
                            "to " + grouped(next),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = Champagne,
                        )
                        Text(
                            grouped(next - d.approxMinutes) + " min to go",
                            fontSize = 11.sp,
                            color = Color.White.copy(alpha = 0.55f),
                        )
                    }
                }
            }
            Spacer(Modifier.height(26.dp))
            WavrWaveform(Modifier.fillMaxWidth().height(42.dp))
            }
        }

        // Glass stat tiles.
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            WavrStatTile(grouped(d.plays.toLong()), "plays", Modifier.weight(1f))
            WavrStatTile(d.distinctSongs.toString(), "songs", Modifier.weight(1f))
            WavrStatTile(d.distinctArtists.toString(), "artists", Modifier.weight(1f))
            WavrStatTile(d.distinctAlbums.toString(), "albums", Modifier.weight(1f))
        }

        // Spotlight artist in glass with rings.
        d.topArtistEntries.firstOrNull()?.let { top ->
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF14110D), Obsidian),
                        ),
                    )
                    .border(1.dp, Champagne.copy(alpha = 0.4f), RoundedCornerShape(28.dp))
                    .padding(28.dp),
            ) {
                RingsMotif(Modifier.size(230.dp).align(Alignment.CenterEnd), alpha = 0.65f)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    WavrArtwork(
                        artworkUrl(top.videoId),
                        top.name,
                        Modifier.size(118.dp),
                        CircleShape,
                    )
                    Spacer(Modifier.width(24.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "ARTIST OF YOUR YEAR",
                            fontSize = 11.sp,
                            letterSpacing = 3.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Champagne,
                        )
                        Text(
                            top.name,
                            fontSize = 42.sp,
                            lineHeight = 46.sp,
                            fontFamily = WavrFonts.serifRegular,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            top.plays.toString() + " plays  ·  " +
                                (d.topArtistShare * 100).roundToInt() +
                                "% of your listening",
                            fontSize = 14.sp,
                            color = Color.White.copy(alpha = 0.65f),
                        )
                    }
                }
            }
        }

        // Top songs with artwork, glass.
        if (d.topSongEntries.isNotEmpty()) {
            WavrGlass(Modifier.fillMaxWidth()) {
                Text(
                    "TOP SONGS",
                    fontSize = 11.sp,
                    letterSpacing = 3.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Champagne,
                )
                Spacer(Modifier.height(14.dp))
                d.topSongEntries.take(5).forEachIndexed { i, song ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(30.dp).clip(CircleShape)
                                .border(1.dp, Champagne.copy(alpha = 0.7f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                (i + 1).toString(),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Champagne,
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        WavrArtwork(
                            artworkUrl(song.videoId),
                            song.name,
                            Modifier.size(52.dp),
                            RoundedCornerShape(12.dp),
                        )
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                song.name,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            song.detail?.let {
                                Text(
                                    it,
                                    fontSize = 13.sp,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Text(
                            song.plays.toString() + " plays",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textTertiary,
                        )
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            WavrGlassList("Top Artists", d.topArtistEntries, Modifier.weight(1f))
            WavrGlassList("Top Albums", d.topAlbumEntries, Modifier.weight(1f))
        }

        val habits = buildList {
            d.peakHour?.let { add("You listen most around $it:00") }
            d.busiestDay?.let { add("Biggest day: $it (${d.busiestDayPlays} plays)") }
            add(d.distinctSongs.toString() + " songs · " + d.distinctArtists + " artists")
        }
        Text(
            habits.joinToString("   ·   "),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = Champagne,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

@Composable
private fun WavrStatTile(value: String, label: String, modifier: Modifier) {
    val colors = WavrThemeTokens.colors
    Column(
        modifier.clip(RoundedCornerShape(22.dp))
            .background(colors.glassBackground)
            .border(1.dp, Champagne.copy(alpha = 0.30f), RoundedCornerShape(22.dp))
            .padding(vertical = 20.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            value,
            fontFamily = WavrFonts.sans,
            fontSize = 32.sp,
            letterSpacing = (-0.8).sp,
            fontWeight = FontWeight.ExtraBold,
            color = ChampagneBright,
        )
        Text(
            label.uppercase(),
            fontSize = 10.sp,
            letterSpacing = 2.sp,
            fontWeight = FontWeight.ExtraBold,
            color = Champagne,
        )
    }
}

@Composable
private fun WavrGlassList(title: String, rows: List<ReplayEntry>, modifier: Modifier) {
    val colors = WavrThemeTokens.colors
    WavrGlass(modifier) {
        Text(
            title.uppercase(),
            fontSize = 11.sp,
            letterSpacing = 3.sp,
            fontWeight = FontWeight.ExtraBold,
            color = Champagne,
        )
        Spacer(Modifier.height(12.dp))
        if (rows.isEmpty()) {
            Text("Nothing yet", fontSize = 13.sp, color = colors.textTertiary)
        }
        rows.take(5).forEachIndexed { i, entry ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    (i + 1).toString(),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Champagne,
                    modifier = Modifier.width(26.dp),
                )
                Text(
                    entry.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    entry.plays.toString(),
                    fontSize = 12.sp,
                    color = colors.textTertiary,
                )
            }
        }
    }
}

private fun wavrScreens(d: ReplayData, onSave: () -> Unit): List<StoryScreen> {
    val screens = mutableListOf<StoryScreen>()
    fun add(content: @Composable () -> Unit) {
        screens += StoryScreen(
            background = {
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.linearGradient(
                            listOf(Obsidian, Color(0xFF171410), Obsidian),
                        ),
                    ),
                ) {
                    RingsMotif(
                        Modifier.size(560.dp).align(Alignment.TopEnd),
                        alpha = 0.55f,
                    )
                    RingsMotif(
                        Modifier.size(380.dp).align(Alignment.BottomStart),
                        alpha = 0.35f,
                    )
                }
            },
            content = content,
        )
    }
    add {
        StoryColumn {
            Text(
                "wavr",
                fontFamily = WavrFonts.serifItalic,
                fontStyle = FontStyle.Italic,
                fontSize = 84.sp,
                color = Champagne,
            )
            Spacer(Modifier.height(10.dp))
            Eyebrow(
                "REPLAY" + (d.sinceLabel?.let { "  ·  SINCE " + it.uppercase() } ?: ""),
                Color.White,
            )
            Spacer(Modifier.height(18.dp))
            Text(
                "Your year, in champagne and obsidian.",
                fontSize = 22.sp,
                fontFamily = WavrFonts.serifItalic,
                fontStyle = FontStyle.Italic,
                color = Color.White.copy(alpha = 0.85f),
            )
        }
    }
    add {
        StoryColumn {
            Eyebrow("YOU LISTENED FOR", Champagne)
            Spacer(Modifier.height(10.dp))
            CountUp(d.approxMinutes, 104, Color.White)
            Text(
                "approx. minutes",
                fontSize = 30.sp,
                fontFamily = WavrFonts.serifItalic,
                fontStyle = FontStyle.Italic,
                color = Champagne,
            )
            Spacer(Modifier.height(14.dp))
            SubLine(
                grouped(d.plays.toLong()) + " plays, " +
                    grouped(d.distinctSongs.toLong()) + " songs, " +
                    grouped(d.distinctArtists.toLong()) + " artists.",
                Color.White,
            )
        }
    }
    d.topArtistEntries.firstOrNull()?.let { top ->
        add {
            Box(Modifier.fillMaxSize().padding(horizontal = 56.dp, vertical = 72.dp)) {
                Column(
                    Modifier.fillMaxSize().widthIn(max = 760.dp).align(Alignment.Center),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Eyebrow("ARTIST OF YOUR YEAR", Champagne)
                    Spacer(Modifier.height(22.dp))
                    Box(contentAlignment = Alignment.Center) {
                        RingsMotif(Modifier.size(360.dp), alpha = 0.8f)
                        WavrArtwork(
                            artworkUrl(top.videoId),
                            top.name,
                            Modifier.size(240.dp),
                            CircleShape,
                        )
                    }
                    Spacer(Modifier.height(22.dp))
                    Text(
                        top.name,
                        fontSize = 50.sp,
                        lineHeight = 54.sp,
                        fontFamily = WavrFonts.serifRegular,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(8.dp))
                    SubLine(
                        top.plays.toString() + " plays  ·  " +
                            (d.topArtistShare * 100).roundToInt() +
                            "% of your listening",
                        Champagne,
                    )
                }
            }
        }
    }
    if (d.topSongEntries.isNotEmpty()) {
        add {
            StoryColumn {
                Eyebrow("TOP SONGS", Champagne)
                Spacer(Modifier.height(18.dp))
                d.topSongEntries.take(5).forEachIndexed { i, song ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(32.dp).clip(CircleShape)
                                .border(1.dp, Champagne.copy(alpha = 0.7f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                (i + 1).toString(),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Champagne,
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        WavrArtwork(
                            artworkUrl(song.videoId),
                            song.name,
                            Modifier.size(56.dp),
                            RoundedCornerShape(12.dp),
                        )
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                song.name,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            song.detail?.let {
                                Text(
                                    it,
                                    fontSize = 14.sp,
                                    color = Color.White.copy(alpha = 0.6f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Text(
                            song.plays.toString(),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = Champagne,
                        )
                    }
                }
            }
        }
    }
    val (next, fraction) = milestone(d.approxMinutes)
    add {
        StoryColumn {
            Eyebrow("THE NEXT RING", Champagne)
            Spacer(Modifier.height(22.dp))
            Box(
                Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(260.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val stroke = Stroke(width = 16f)
                        drawArc(
                            color = Color.White.copy(alpha = 0.10f),
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = stroke,
                        )
                        drawArc(
                            brush = Brush.sweepGradient(
                                listOf(ChampagneDeep, Champagne, ChampagneBright),
                            ),
                            startAngle = -90f,
                            sweepAngle = 360f * fraction.coerceIn(0f, 1f),
                            useCenter = false,
                            style = stroke,
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            (fraction * 100).roundToInt().toString() + "%",
                            fontSize = 48.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                        )
                        Text(
                            "to " + grouped(next) + " minutes",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = Champagne,
                        )
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            SubLine(
                grouped(next - d.approxMinutes) +
                    " approx. minutes until the ring closes.",
                Color.White,
            )
        }
    }
    add { SummaryCard(d, onSave, spotify = false) }
    return screens
}
