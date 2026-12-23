package com.music.wavr.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Winter theme: gentle falling snow and a string of festive lights along
 * the top, drawn over the app without touching its black-gold theme.
 * Pure decoration - no pointer input, so every tap passes through to the
 * page underneath. Turned off in Settings, Appearance, Winter theme.
 */
@Composable
fun WinterOverlay(modifier: Modifier = Modifier) {
    var elapsed by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameMillis { it }
        while (true) withFrameMillis { elapsed = (it - start) / 1000f }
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
    // Fixed seed: the same sky every frame, only the fall moves.
    val flakes = remember {
        val random = Random(20261225)
        List(170) {
            Flake(
                x = random.nextFloat(),
                y = random.nextFloat(),
                radius = 0.9f + random.nextFloat() * 2.3f,
                speed = 0.045f + random.nextFloat() * 0.065f,
                sway = random.nextFloat() * (2f * PI.toFloat()),
                alpha = 0.35f + random.nextFloat() * 0.60f,
            )
        }.sortedBy { it.radius }
    }
    val bulbColors = remember {
        listOf(
            Color(0xFFE53935), Color(0xFFFFC107), Color(0xFF43A047),
            Color(0xFF1E88E5), Color(0xFFAB47BC), Color(0xFFFF7043),
        )
    }

    Canvas(modifier.fillMaxSize()) {
        // Festive lights: bulbs sagging on a wire across the top.
        val bulbs = 14
        val wireY = 10f * density
        var previous: Offset? = null
        for (i in 0..bulbs) {
            val x = size.width * i / bulbs
            val sag = sin(i.toFloat() / bulbs * PI.toFloat()) * 14f * density
            val point = Offset(x, wireY + sag)
            previous?.let { drawLine(Color.White.copy(alpha = 0.25f), it, point, strokeWidth = 1.5f * density) }
            previous = point
            if (i in 1 until bulbs) {
                val color = bulbColors[i % bulbColors.size]
                val twinkle = if (i % 2 == 0) glow else 1.55f - glow
                drawCircle(color.copy(alpha = 0.30f * twinkle), radius = 11f * density, center = point + Offset(0f, 9f * density))
                drawCircle(color.copy(alpha = 0.95f * twinkle), radius = 4.5f * density, center = point + Offset(0f, 9f * density))
            }
        }
        // Snow.
        for (flake in flakes) {
            val y = ((flake.y + elapsed * flake.speed) % 1f) * size.height
            val x = ((flake.x + elapsed * 0.006f) % 1f) * size.width +
                sin(flake.sway + elapsed * (0.6f + flake.speed * 8f)) * 14f * density
            drawCircle(
                Color.White.copy(alpha = flake.alpha),
                radius = flake.radius * density,
                center = Offset(x, y),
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
