package com.music.wavr.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.music.wavr.data.settings.AmbientColorMode
import com.music.wavr.data.settings.AmbientLightMode
import com.music.wavr.ui.theme.ArtworkPalette
import kotlin.math.cos
import kotlin.math.sin

/**
 * Lumn-inspired screen-edge ambient lighting drawn strictly around the four
 * perimeter edges using lightweight GPU gradients.
 *
 * Original implementation tuned for wavr's obsidian/silver glass aesthetic:
 * reacts to the beat via [rememberAmbientPulse], supports single-color and
 * dual-color gradients derived from [palette], and adds zero touch overhead.
 */
@Composable
fun AmbientEdgeLighting(
    palette: ArtworkPalette,
    enabled: Boolean,
    intensity: Float,
    colorMode: AmbientColorMode,
    lightMode: AmbientLightMode,
    isPlaying: Boolean,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    val (primaryColor, secondaryColor) = remember(palette, colorMode) {
        resolveAmbientColors(palette, colorMode)
    }
    AmbientEdgeLighting(
        primaryColor = primaryColor,
        secondaryColor = secondaryColor,
        enabled = enabled,
        intensity = intensity,
        lightMode = lightMode,
        isPlaying = isPlaying,
        reduceMotion = reduceMotion,
        modifier = modifier,
    )
}

@Composable
fun AmbientEdgeLighting(
    primaryColor: Color,
    secondaryColor: Color,
    enabled: Boolean,
    intensity: Float,
    lightMode: AmbientLightMode,
    isPlaying: Boolean,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    if (!enabled) return

    val clampedIntensity = intensity.coerceIn(0.15f, 1.0f)
    val pulseState = rememberAmbientPulse(
        enabled = enabled,
        isPlaying = isPlaying,
        mode = lightMode,
        reduceMotion = reduceMotion,
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        val pulse = pulseState.value
        val strength = (clampedIntensity * (0.48f + 0.72f * pulse)).coerceIn(0.08f, 0.92f)
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val edgeThickness = (minOf(w, h) * (0.14f + 0.16f * clampedIntensity) * (0.85f + 0.28f * pulse))
            .coerceAtLeast(36f)
        val phase = pulse * 1.4f

        // Top sweeping glow bar
        drawRect(
            brush = Brush.verticalGradient(
                0f to primaryColor.copy(alpha = strength * 0.78f),
                0.45f to primaryColor.copy(alpha = strength * 0.24f),
                1f to Color.Transparent,
                startY = 0f,
                endY = edgeThickness * 1.15f,
            ),
            topLeft = Offset.Zero,
            size = Size(w, edgeThickness * 1.15f),
            blendMode = BlendMode.Screen,
        )

        // Bottom sweeping glow bar
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color.Transparent,
                0.55f to secondaryColor.copy(alpha = strength * 0.24f),
                1f to secondaryColor.copy(alpha = strength * 0.80f),
                startY = h - edgeThickness * 1.2f,
                endY = h,
            ),
            topLeft = Offset(0f, h - edgeThickness * 1.2f),
            size = Size(w, edgeThickness * 1.2f),
            blendMode = BlendMode.Screen,
        )

        // Left rim glow
        drawRect(
            brush = Brush.horizontalGradient(
                0f to lerp(primaryColor, secondaryColor, 0.25f).copy(alpha = strength * 0.68f),
                0.48f to lerp(primaryColor, secondaryColor, 0.25f).copy(alpha = strength * 0.18f),
                1f to Color.Transparent,
                startX = 0f,
                endX = edgeThickness,
            ),
            topLeft = Offset.Zero,
            size = Size(edgeThickness, h),
            blendMode = BlendMode.Screen,
        )

        // Right rim glow
        drawRect(
            brush = Brush.horizontalGradient(
                0f to Color.Transparent,
                0.52f to lerp(secondaryColor, primaryColor, 0.25f).copy(alpha = strength * 0.18f),
                1f to lerp(secondaryColor, primaryColor, 0.25f).copy(alpha = strength * 0.68f),
                startX = w - edgeThickness,
                endX = w,
            ),
            topLeft = Offset(w - edgeThickness, 0f),
            size = Size(edgeThickness, h),
            blendMode = BlendMode.Screen,
        )

        // Two corner blooms that gently drift with the pulse so the light feels dimensional.
        val cornerRadius = minOf(w, h) * (0.58f + 0.16f * pulse)
        val driftX = w * 0.08f * sin(phase)
        val driftY = h * 0.05f * cos(phase)

        drawCircle(
            brush = Brush.radialGradient(
                0f to primaryColor.copy(alpha = strength * 0.48f),
                0.55f to primaryColor.copy(alpha = strength * 0.14f),
                1f to Color.Transparent,
                center = Offset(w * 0.12f + driftX, h * 0.08f + driftY),
                radius = cornerRadius,
            ),
            radius = cornerRadius,
            center = Offset(w * 0.12f + driftX, h * 0.08f + driftY),
            blendMode = BlendMode.Screen,
        )

        drawCircle(
            brush = Brush.radialGradient(
                0f to secondaryColor.copy(alpha = strength * 0.46f),
                0.55f to secondaryColor.copy(alpha = strength * 0.12f),
                1f to Color.Transparent,
                center = Offset(w * 0.88f - driftX, h * 0.92f - driftY),
                radius = cornerRadius,
            ),
            radius = cornerRadius,
            center = Offset(w * 0.88f - driftX, h * 0.92f - driftY),
            blendMode = BlendMode.Screen,
        )

        // Crisp Lumn-style neon perimeter rim hugging all four screen edges.
        val rimGlowAlpha = (strength * 0.92f).coerceIn(0.18f, 0.96f)
        drawRect(
            brush = Brush.linearGradient(
                0f to primaryColor.copy(alpha = rimGlowAlpha),
                0.5f to lerp(primaryColor, Color.White, 0.18f).copy(alpha = rimGlowAlpha * 0.88f),
                1f to secondaryColor.copy(alpha = rimGlowAlpha),
                start = Offset.Zero,
                end = Offset(w, h),
            ),
            topLeft = Offset(1.5f, 1.5f),
            size = Size((w - 3f).coerceAtLeast(1f), (h - 3f).coerceAtLeast(1f)),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = (3.5f + clampedIntensity * 3.5f)),
            blendMode = BlendMode.Screen,
        )
        drawRect(
            brush = Brush.linearGradient(
                0f to primaryColor.copy(alpha = rimGlowAlpha * 0.55f),
                1f to secondaryColor.copy(alpha = rimGlowAlpha * 0.55f),
                start = Offset.Zero,
                end = Offset(w, h),
            ),
            topLeft = Offset(5f, 5f),
            size = Size((w - 10f).coerceAtLeast(1f), (h - 10f).coerceAtLeast(1f)),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = (10f + clampedIntensity * 12f)),
            blendMode = BlendMode.Screen,
        )
    }
}

/** Picks primary/secondary edge glow colors from an extracted artwork color list. */
fun resolveAmbientColorPair(colors: List<Color>, mode: AmbientColorMode): Pair<Color, Color> {
    val silver = Color(0xFFC9D6E2)
    val ice = Color(0xFF8FA5B8)
    val first = ensureLuminous(colors.getOrNull(0) ?: ice)
    val second = ensureLuminous(colors.getOrNull(1) ?: colors.getOrNull(2) ?: lerp(first, silver, 0.35f))
    return when (mode) {
        AmbientColorMode.DUAL -> first to second
        AmbientColorMode.SINGLE -> first to first
        AmbientColorMode.ALBUM_ACCENT -> lerp(first, silver, 0.24f) to lerp(second, silver, 0.16f)
    }
}

private fun resolveAmbientColors(palette: ArtworkPalette, mode: AmbientColorMode): Pair<Color, Color> {
    val silver = Color(0xFFC9D6E2)
    val accent = ensureLuminous(palette.accent)
    val wash = ensureLuminous(lerp(palette.wash, palette.accent, 0.52f))
    return when (mode) {
        AmbientColorMode.DUAL -> accent to wash
        AmbientColorMode.SINGLE -> accent to accent
        AmbientColorMode.ALBUM_ACCENT -> lerp(accent, silver, 0.22f) to lerp(wash, silver, 0.14f)
    }
}

private fun ensureLuminous(color: Color): Color {
    val maxChannel = maxOf(color.red, color.green, color.blue)
    if (maxChannel <= 0.01f) return Color(0xFF8FA5B8) // wavr ice silver fallback
    val lift = if (maxChannel < 0.62f) 0.72f / maxChannel else 1f
    return Color(
        red = (color.red * lift).coerceIn(0f, 1f),
        green = (color.green * lift).coerceIn(0f, 1f),
        blue = (color.blue * lift).coerceIn(0f, 1f),
        alpha = 1f,
    )
}
