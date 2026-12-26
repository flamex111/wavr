package com.music.wavr.ui.player

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.sin

/**
 * Lumn-style 3-layer screen-edge ambient light rendered with pure Compose Canvas.
 * Supports Default / Music Sync gradient modes, Idle / No Animation, Thickness & Glow
 * controls, and explicit Primary (60%) / Secondary (40%) custom color overrides.
 */
@Composable
fun AmbientEdgeLight(
    palette: LyricGlowPalette,
    config: LyricsVisualConfig,
    playing: Boolean,
    beatSeed: Int = 0,
    modifier: Modifier = Modifier,
    cornerRadiusDp: Float = 28f,
) {
    if (!config.ambientEnabled) return

    val spinEnabled = config.ambientAnimation == AmbientAnimationMode.IDLE
    val musicSync = config.ambientGradient == AmbientGradientMode.MUSIC_SYNC
    val transition = rememberInfiniteTransition(label = "ambientEdge")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (musicSync && playing) 9500 else 18000,
                easing = LinearEasing,
            ),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ambientSpin",
    )
    val breathe by transition.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2.0).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ambientBreathe",
    )
    val pulse by animateFloatAsState(
        targetValue = if (musicSync && playing && beatSeed % 2 == 0) 1f else 0.7f,
        animationSpec = tween(220),
        label = "ambientPulse",
    )

    val glowFactor = (config.ambientGlowPercent / 100f).coerceIn(0f, 1f)
    val energy = when {
        !playing -> 0.5f
        musicSync -> (0.72f + 0.16f * sin(breathe) + 0.14f * pulse).coerceIn(0.45f, 1.15f)
        else -> 0.85f
    }

    val baseStops: List<Pair<Float, Color>> = if (config.overrideAlbumColor) {
        val p = config.ambientPrimary
        val s = config.ambientSecondary
        // Explicit Primary 60% / Secondary 40% distribution around the perimeter.
        listOf(
            0.00f to p,
            0.44f to p,
            0.60f to s,
            0.88f to s,
        )
    } else {
        listOf(
            0.00f to palette.primary,
            0.26f to palette.secondary,
            0.52f to palette.accent,
            0.78f to palette.spark,
        )
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val radius = CornerRadius(cornerRadiusDp.dp.toPx(), cornerRadiusDp.dp.toPx())
        val baseStroke = config.ambientThicknessDp.dp.toPx()
        val shift = if (spinEnabled) (angle / 360f) % 1f else 0f
        val shifted = baseStops
            .map { (pos, color) -> ((pos + shift) % 1f) to color }
            .sortedBy { it.first }
        val firstColor = shifted.first().second
        val wrappedStops = Array(shifted.size + 2) { idx ->
            when (idx) {
                0 -> 0f to firstColor
                shifted.size + 1 -> 1f to firstColor
                else -> shifted[idx - 1]
            }
        }
        val brush = Brush.sweepGradient(colorStops = wrappedStops, center = center)

        // Layer 1: Wide atmospheric bloom
        if (glowFactor > 0.02f) {
            drawRoundRect(
                brush = brush,
                cornerRadius = radius,
                style = Stroke(width = baseStroke * (4.2f + glowFactor * 4.0f)),
                alpha = (0.14f * glowFactor * energy).coerceIn(0f, 0.36f),
            )
            // Layer 2: Smooth mid glow
            drawRoundRect(
                brush = brush,
                cornerRadius = radius,
                style = Stroke(width = baseStroke * (2.0f + glowFactor * 1.9f)),
                alpha = (0.28f * glowFactor * energy).coerceIn(0f, 0.56f),
            )
        }
        // Layer 3: Crisp luminous edge border
        drawRoundRect(
            brush = brush,
            cornerRadius = radius,
            style = Stroke(width = baseStroke.coerceAtLeast(2.dp.toPx())),
            alpha = ((0.54f + glowFactor * 0.40f) * energy).coerceIn(0.30f, 0.96f),
        )
    }
}
