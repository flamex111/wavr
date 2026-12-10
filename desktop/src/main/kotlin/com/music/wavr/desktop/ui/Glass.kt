package com.music.wavr.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.music.wavr.desktop.theme.WavrThemeTokens

/**
 * Krishna's Obsidian/Bone glass language.
 *
 * Compose Desktop has no general backdrop-blur modifier for arbitrary
 * surfaces. The player bar keeps its real Haze blur; these helpers give the
 * remaining surfaces the same layered read — a mostly-opaque theme tint, a
 * soft top highlight, a champagne hairline and a quiet shadow — without
 * letting content underneath bleed through text. Overlay panels stay near
 * opaque on purpose: the queue drawer lesson was that pretty translucency is
 * worthless when rows show through it.
 */
@Composable
fun wavrGlassEdge(): Brush {
    val colors = WavrThemeTokens.colors
    val top = if (colors.isDark) {
        Color.White.copy(alpha = 0.24f)
    } else {
        Color.White.copy(alpha = 0.98f)
    }
    val bottom = if (colors.isDark) {
        colors.accent.copy(alpha = 0.16f)
    } else {
        colors.accent.copy(alpha = 0.42f)
    }
    return Brush.verticalGradient(listOf(top, bottom))
}

@Composable
private fun Modifier.wavrGlassLayers(
    shape: Shape,
    top: Color,
    bottom: Color,
    highlightAlpha: Float,
    shadowElevation: Dp,
    active: Boolean = false,
): Modifier {
    val colors = WavrThemeTokens.colors
    var modifier = this
    if (shadowElevation > 0.dp) {
        modifier = modifier.shadow(
            elevation = shadowElevation,
            shape = shape,
            ambientColor = colors.shadowColor,
            spotColor = colors.shadowColor,
        )
    }
    modifier = modifier
        .clip(shape)
        .background(Brush.verticalGradient(listOf(top, bottom)))
        .background(
            Brush.verticalGradient(
                0f to Color.White.copy(alpha = highlightAlpha),
                0.38f to Color.Transparent,
                1f to colors.accent.copy(alpha = if (colors.isDark) 0.045f else 0.035f),
            ),
        )
    if (active) {
        modifier = modifier.background(colors.accentMuted)
    }
    return modifier.border(1.dp, wavrGlassEdge(), shape)
}

/** Cards and rows sitting on the app's warm colour wash. */
@Composable
fun Modifier.wavrGlassCard(
    shape: Shape = RoundedCornerShape(18.dp),
    active: Boolean = false,
    shadowElevation: Dp = 8.dp,
): Modifier {
    val colors = WavrThemeTokens.colors
    return wavrGlassLayers(
        shape = shape,
        top = colors.surfaceElevated.copy(alpha = if (colors.isDark) 0.80f else 0.90f),
        bottom = colors.surface.copy(alpha = if (colors.isDark) 0.72f else 0.82f),
        highlightAlpha = if (colors.isDark) 0.10f else 0.55f,
        shadowElevation = shadowElevation,
        active = active,
    )
}

/**
 * Drawers, sheets, toasts and dialogs over live content. Deliberately much
 * more opaque than [wavrGlassCard], so nothing underneath competes with text.
 */
@Composable
fun Modifier.wavrGlassPanel(
    shape: Shape = RectangleShape,
    shadowElevation: Dp = 24.dp,
): Modifier {
    val colors = WavrThemeTokens.colors
    return wavrGlassLayers(
        shape = shape,
        top = colors.surfaceElevated.copy(alpha = if (colors.isDark) 0.985f else 0.99f),
        bottom = colors.surface.copy(alpha = if (colors.isDark) 0.97f else 0.98f),
        highlightAlpha = if (colors.isDark) 0.11f else 0.60f,
        shadowElevation = shadowElevation,
    )
}

/** The full-height navigation rail: translucent over the wash, never over rows. */
@Composable
fun Modifier.wavrGlassSidebar(): Modifier {
    val colors = WavrThemeTokens.colors
    return wavrGlassLayers(
        shape = RectangleShape,
        top = colors.backgroundElevated.copy(alpha = if (colors.isDark) 0.78f else 0.90f),
        bottom = colors.background.copy(alpha = if (colors.isDark) 0.88f else 0.95f),
        highlightAlpha = if (colors.isDark) 0.075f else 0.48f,
        shadowElevation = 0.dp,
    )
}

/** Small pills and circular controls. [darkOverlay] is for controls over artwork/video. */
@Composable
fun Modifier.wavrGlassControl(
    shape: Shape = RoundedCornerShape(50),
    active: Boolean = false,
    darkOverlay: Boolean = false,
    shadowElevation: Dp = 6.dp,
): Modifier {
    val colors = WavrThemeTokens.colors
    if (darkOverlay) {
        var modifier = this
            .shadow(shadowElevation, shape, ambientColor = Color.Black.copy(alpha = 0.55f), spotColor = Color.Black.copy(alpha = 0.55f))
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color.Black.copy(alpha = if (active) 0.48f else 0.62f),
                        Color.Black.copy(alpha = if (active) 0.36f else 0.50f),
                    ),
                ),
            )
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.16f),
                        Color.Transparent,
                    ),
                ),
            )
        if (active) modifier = modifier.background(colors.accent.copy(alpha = 0.20f))
        return modifier.border(1.dp, wavrGlassEdge(), shape)
    }
    return wavrGlassLayers(
        shape = shape,
        top = colors.surfaceElevated.copy(alpha = if (colors.isDark) 0.92f else 0.96f),
        bottom = colors.pillBackground.copy(alpha = if (colors.isDark) 0.88f else 0.92f),
        highlightAlpha = if (colors.isDark) 0.12f else 0.60f,
        shadowElevation = shadowElevation,
        active = active,
    )
}

/** A glass rim and lift for artwork cards; the artwork itself stays untouched. */
@Composable
fun Modifier.wavrGlassFrame(
    shape: Shape,
    shadowElevation: Dp = 12.dp,
): Modifier {
    val colors = WavrThemeTokens.colors
    return this
        .shadow(
            elevation = shadowElevation,
            shape = shape,
            ambientColor = colors.shadowColor,
            spotColor = colors.shadowColor,
        )
        .clip(shape)
        .border(1.dp, wavrGlassEdge(), shape)
}
/**
 * The reference player's menu material: artwork colours bleed through a
 * translucent slab under a bright top highlight and a hairline rim. Used
 * where a live backdrop blur cannot reach (popup dropdowns); the Now
 * Playing panel layers this over a real Haze blur of the artwork.
 */
@Composable
fun Modifier.wavrFrostedGlass(
    shape: Shape = RoundedCornerShape(18.dp),
    darkOverlay: Boolean = false,
    shadowElevation: Dp = 28.dp,
): Modifier {
    val colors = WavrThemeTokens.colors
    val top = when {
        darkOverlay -> Color.White.copy(alpha = 0.16f)
        colors.isDark -> Color.White.copy(alpha = 0.13f)
        else -> Color.White.copy(alpha = 0.72f)
    }
    val slabTop = when {
        darkOverlay -> Color(0xFF17130E).copy(alpha = 0.52f)
        colors.isDark -> colors.surfaceElevated.copy(alpha = 0.58f)
        else -> colors.surfaceElevated.copy(alpha = 0.72f)
    }
    val slabBottom = when {
        darkOverlay -> Color(0xFF0B0906).copy(alpha = 0.66f)
        colors.isDark -> colors.surface.copy(alpha = 0.70f)
        else -> colors.surface.copy(alpha = 0.82f)
    }
    return this
        .shadow(shadowElevation, shape, ambientColor = Color.Black.copy(alpha = 0.6f), spotColor = Color.Black.copy(alpha = 0.6f))
        .clip(shape)
        .background(Brush.verticalGradient(listOf(slabTop, slabBottom)))
        .background(
            Brush.verticalGradient(
                0f to top,
                0.22f to Color.Transparent,
                1f to colors.accent.copy(alpha = 0.07f),
            ),
        )
        .border(1.dp, wavrGlassEdge(), shape)
}
