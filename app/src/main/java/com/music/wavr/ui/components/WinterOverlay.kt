package com.music.wavr.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.geometry.Size
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Christmas theme: layered falling snow, two swags of festive lights, gold
 * sparkles and a soft snow drift along the bottom, over the black-gold theme.
 * Pure decoration - no pointer input, so every tap passes through. Turned
 * off in Settings, Appearance, Winter theme, and it removes itself for good
 * on 5 January 2027 whatever the toggle says. In the New Year window
 * (31 December 18:00 to 2 January 00:00 local) the same layer swaps its
 * pieces: sparse gold confetti instead of snow, gold-only lights, and no
 * snow drift. The app underneath never changes.
 */
@Composable
fun WinterOverlay(
    modifier: Modifier = Modifier,
    /**
     * Home gets the full dressing; Settings/Search/Library get the light
     * one — fewer, fainter flakes and no light strings over the text.
     */
    fullIntensity: Boolean = true,
) {
    if (!remember { LocalDate.now().isBefore(LocalDate.of(2027, 1, 5)) }) return
    val newYear = remember { isNewYearWindow() }
    // Named apart from DrawScope.density (the Float the canvas maths
    // below uses): shadowing it with the Density object broke every
    // `* density` in the draw block.
    val localDensity = LocalDensity.current
    val statusBarTopPx = WindowInsets.statusBars.getTop(localDensity).toFloat()
    val flakeAlphaScale = if (fullIntensity) 1f else 0.5f
    var elapsed by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameMillis { it }
        var lastShown = 0L
        while (true) {
            withFrameMillis { now ->
                // ~30fps cap: snow at display rate redrew the whole
                // screen every frame for decoration.
                if (now - lastShown >= 33L) {
                    elapsed = (now - start) / 1000f
                    lastShown = now
                }
            }
        }
    }
    val transition = rememberInfiniteTransition(label = "winter")
    val glow by transition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_600, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "lights",
    )
    val flakes = remember(fullIntensity, newYear) {
        val random = Random(20261225)
        List(when {
            !fullIntensity -> 48
            newYear -> 64
            else -> 128
        }) { index ->
            val layer = index % 3
            Flake(
                x = random.nextFloat(),
                y = random.nextFloat(),
                radius = when (layer) {
                    0 -> 0.8f + random.nextFloat() * 1.1f
                    1 -> 1.6f + random.nextFloat() * 1.6f
                    else -> 2.8f + random.nextFloat() * 2.2f
                },
                speed = 0.035f + layer * 0.022f + random.nextFloat() * 0.045f,
                sway = random.nextFloat() * (2f * PI.toFloat()),
                alpha = 0.16f + layer * 0.14f + random.nextFloat() * 0.26f,
            )
        }.sortedBy { it.radius }
    }
    val sparkles = remember {
        val random = Random(20261224)
        List(18) {
            Sparkle(
                x = random.nextFloat(),
                y = random.nextFloat() * 0.55f,
                phase = random.nextFloat() * (2f * PI.toFloat()),
                size = 3f + random.nextFloat() * 5f,
            )
        }
    }
    val bulbColors = remember(newYear) {
        // Warm candlelight only - gold, champagne, cream and deep red.
        // No rainbow bulbs: that is what made the old theme look cheap.
        // New Year drops the red: gold and cream only.
        if (newYear) {
            listOf(
                Color(0xFFD4AF37), Color(0xFFFFE9B8), Color(0xFFF3D98B),
                Color(0xFFFFF6E0), Color(0xFFB8860B), Color(0xFFF6E3AC),
            )
        } else {
            listOf(
                Color(0xFFD4AF37), Color(0xFFFFE9B8), Color(0xFFC62828),
                Color(0xFFF3D98B), Color(0xFFFFF6E0), Color(0xFFB8860B),
            )
        }
    }

    Canvas(modifier.fillMaxSize()) {
        // Light strings only at full intensity (Home), hanging below
        // the status bar — over the clock they read as clutter on the
        // system icons.
        for (swag in if (fullIntensity) 0..1 else IntRange.EMPTY) {
            val bulbs = 12
            val wireY = statusBarTopPx + (8f + swag * 26f) * density
            val sagDepth = (16f - swag * 5f) * density
            var previous: Offset? = null
            for (i in 0..bulbs) {
                val x = size.width * i / bulbs
                val sag = sin(i.toFloat() / bulbs * PI.toFloat()) * sagDepth
                val point = Offset(x, wireY + sag)
                previous?.let {
                    drawLine(Color.White.copy(alpha = 0.28f), it, point, strokeWidth = 1.5f * density)
                }
                previous = point
                if (i in 1 until bulbs) {
                    val color = bulbColors[(i + swag * 3) % bulbColors.size]
                    val twinkle = if ((i + swag) % 2 == 0) glow else 1.55f - glow
                    val centre = point + Offset(0f, 9f * density)
                    drawCircle(color.copy(alpha = 0.13f * twinkle), radius = 20f * density, center = centre)
                    drawCircle(color.copy(alpha = 0.26f * twinkle), radius = 11f * density, center = centre)
                    drawCircle(color.copy(alpha = 0.95f * twinkle), radius = 4.8f * density, center = centre)
                    drawCircle(
                        Color.White.copy(alpha = 0.85f * twinkle),
                        radius = 1.6f * density,
                        center = centre + Offset(-1.4f * density, -1.4f * density),
                    )
                }
            }
        }
        for (sparkle in if (fullIntensity) sparkles else emptyList()) {
            val pulse = 0.5f + 0.5f * sin(sparkle.phase + elapsed * 1.7f)
            val centre = Offset(sparkle.x * size.width, sparkle.y * size.height)
            val arm = sparkle.size * density * (0.55f + 0.45f * pulse)
            val colour = Color(0xFFD4AF37).copy(alpha = 0.55f * pulse)
            drawLine(colour, centre - Offset(arm, 0f), centre + Offset(arm, 0f), strokeWidth = 1.4f * density)
            drawLine(colour, centre - Offset(0f, arm), centre + Offset(0f, arm), strokeWidth = 1.4f * density)
            drawCircle(colour, radius = 1.8f * density, center = centre)
        }
        for ((index, flake) in flakes.withIndex()) {
            // Confetti falls slower than snow.
            val fall = if (newYear) flake.speed * 0.55f else flake.speed
            val y = ((flake.y + elapsed * fall) % 1f) * size.height
            val x = ((flake.x + elapsed * 0.006f) % 1f) * size.width +
                sin(flake.sway + elapsed * (0.6f + flake.speed * 8f)) * 14f * density
            if (newYear) {
                // Small gold and cream pieces, turning as they fall.
                val w = (3f + flake.radius * 1.6f) * density
                val h = w * 0.58f
                val colour = if (index % 4 == 0) Color(0xFFFFF6E0) else Color(0xFFD4AF37)
                rotate(flake.sway * 57f + elapsed * (30f + flake.speed * 500f), pivot = Offset(x, y)) {
                    drawRect(
                        colour.copy(alpha = ((flake.alpha + 0.25f) * flakeAlphaScale).coerceAtMost(0.9f)),
                        topLeft = Offset(x - w / 2f, y - h / 2f),
                        size = Size(w, h),
                    )
                }
                continue
            }
            if (flake.radius > 2.6f) {
                drawCircle(
                    Color.White.copy(alpha = flake.alpha * 0.22f * flakeAlphaScale),
                    radius = flake.radius * 2.1f * density,
                    center = Offset(x, y),
                )
            }
            drawCircle(
                Color.White.copy(alpha = flake.alpha * flakeAlphaScale),
                radius = flake.radius * density,
                center = Offset(x, y),
            )
        }
        if (newYear || !fullIntensity) return@Canvas
        val driftTop = size.height - 34f * density
        val drift = Path().apply {
            moveTo(0f, size.height)
            lineTo(0f, driftTop + 12f * density)
            cubicTo(
                size.width * 0.25f, driftTop - 8f * density,
                size.width * 0.45f, driftTop + 16f * density,
                size.width * 0.68f, driftTop + 4f * density,
            )
            cubicTo(
                size.width * 0.85f, driftTop - 4f * density,
                size.width * 0.95f, driftTop + 10f * density,
                size.width, driftTop + 6f * density,
            )
            lineTo(size.width, size.height)
            close()
        }
        drawPath(
            drift,
            brush = Brush.verticalGradient(
                colors = listOf(Color.White.copy(alpha = 0.03f), Color(0xFFFFF6E0).copy(alpha = 0.14f)),
                startY = driftTop,
                endY = size.height,
            ),
        )
        drawPath(drift, color = Color(0xFFD4AF37).copy(alpha = 0.22f), style = Stroke(width = 1.2f * density))
    }
}

private data class Flake(
    val x: Float,
    val y: Float,
    val radius: Float,
    val speed: Float,
    val sway: Float,
    val alpha: Float,
)

private data class Sparkle(
    val x: Float,
    val y: Float,
    val phase: Float,
    val size: Float,
)
