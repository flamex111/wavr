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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.dp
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
 * Christmas theme: layered falling snow, a thin gold sparkle edge
 * below the status bar, gold sparkles and a soft snow drift along the bottom, over the black-gold theme.
 * Pure decoration - no pointer input, so every tap passes through. Turned
 * off in Settings, Appearance, Winter theme, and it removes itself for good
 * on 5 January 2027 whatever the toggle says. In the New Year window
 * (31 December 18:00 to 2 January 00:00 local) the same layer swaps its
 * pieces: sparse gold confetti instead of snow, and no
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

    Canvas(modifier.fillMaxSize()) {
        // One thin gold sparkle edge just below the status bar (Home
        // only): a hairline of candle-gold with small four-point
        // sparkles along it, instead of the two light swags that
        // crowded the top of the screen.
        if (fullIntensity) {
            val edgeY = statusBarTopPx + 6f * density
            drawLine(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color(0xFFD4AF37).copy(alpha = 0.55f * glow),
                        Color(0xFFFFE9B8).copy(alpha = 0.8f * glow),
                        Color(0xFFD4AF37).copy(alpha = 0.55f * glow),
                        Color.Transparent,
                    ),
                ),
                start = Offset(0f, edgeY),
                end = Offset(size.width, edgeY),
                strokeWidth = 1.2f * density,
            )
            val edgeSparkles = 9
            for (i in 0 until edgeSparkles) {
                val x = size.width * (i + 0.5f) / edgeSparkles
                val pulse = 0.5f + 0.5f * sin(elapsed * 1.9f + i * 1.37f)
                val arm = (2.6f + 2.2f * pulse) * density
                val colour = Color(0xFFF6E3AC).copy(alpha = 0.35f + 0.5f * pulse)
                drawLine(colour, Offset(x - arm, edgeY), Offset(x + arm, edgeY), strokeWidth = 1.1f * density)
                drawLine(colour, Offset(x, edgeY - arm), Offset(x, edgeY + arm), strokeWidth = 1.1f * density)
                drawCircle(colour, radius = 1.3f * density, center = Offset(x, edgeY))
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

/**
 * Claude-style snow settled on a bar's top edge (Krishna, 2026-12-25):
 * soft uneven white piles, thicker mounds at both ends, a thin wavy
 * layer through the middle, a few tiny specks. Christmas layer only —
 * same 5 January 2027 auto-off as [WinterOverlay], gone in the New
 * Year window. Pure Canvas decoration: no pointer input, so taps,
 * text and buttons under it are untouched.
 */
@Composable
fun SnowCap(modifier: Modifier = Modifier) {
    if (!remember { LocalDate.now().isBefore(LocalDate.of(2027, 1, 5)) }) return
    if (remember { isNewYearWindow() }) return
    Canvas(modifier.fillMaxWidth().height(14.dp)) {
        val w = size.width
        val h = size.height
        // Snow surface: high mounds at the ends, dipping thin and
        // wavy through the middle, like snow that settled on a ledge.
        val cap = Path().apply {
            moveTo(0f, h)
            lineTo(0f, h * 0.42f)
            cubicTo(w * 0.04f, h * 0.08f, w * 0.10f, h * 0.10f, w * 0.16f, h * 0.34f)
            cubicTo(w * 0.24f, h * 0.58f, w * 0.32f, h * 0.52f, w * 0.42f, h * 0.60f)
            cubicTo(w * 0.50f, h * 0.66f, w * 0.56f, h * 0.54f, w * 0.65f, h * 0.58f)
            cubicTo(w * 0.74f, h * 0.62f, w * 0.80f, h * 0.40f, w * 0.87f, h * 0.26f)
            cubicTo(w * 0.93f, h * 0.10f, w * 0.97f, h * 0.12f, w, h * 0.38f)
            lineTo(w, h)
            close()
        }
        drawPath(
            cap,
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.96f),
                    Color(0xFFF4F7FF).copy(alpha = 0.88f),
                    Color.White.copy(alpha = 0.25f),
                ),
                startY = 0f,
                endY = h,
            ),
        )
        // Tiny settled specks on the mounds.
        val specks = listOf(0.06f, 0.13f, 0.30f, 0.48f, 0.70f, 0.90f, 0.96f)
        for ((i, fx) in specks.withIndex()) {
            drawCircle(
                Color.White.copy(alpha = 0.85f),
                radius = (0.9f + (i % 3) * 0.45f) * density,
                center = Offset(w * fx, h * (0.30f + (i % 2) * 0.14f)),
            )
        }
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
