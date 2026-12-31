package com.music.wavr.ui.onboarding

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.music.wavr.R
import com.music.wavr.data.settings.AppSettings
import kotlin.math.*

private val W = listOf(0.0409f to 0.3823f,0.3883f to 0.2495f,0.1853f to 0.4668f,0.2711f to 0.6942f,0.4496f to 0.3843f,0.5313f to 0.6217f,0.9591f to 0.0604f,0.5163f to 0.8732f,0.4264f to 0.6358f,0.2398f to 0.9396f)

/** 0..1 loop, frozen when the listener reduces animation. */
@Composable
internal fun loop(ms: Int): State<Float> {
    val reduced by AppSettings.reduceAnimation.collectAsState()
    val a = remember { Animatable(0f) }
    LaunchedEffect(reduced) {
        while (!reduced) { a.snapTo(0f); a.animateTo(1f, tween(ms, easing = LinearEasing)) }
    }
    return a.asState()
}

/** Calm, zero-allocation obsidian studio backdrop (no AI-style wavy ribbons). */
@Composable
internal fun CinematicBackdrop(glow: () -> Float = { 1f }) {
    val reduced by AppSettings.reduceAnimation.collectAsState()
    val t = if (reduced) remember { mutableFloatStateOf(0.35f) } else loop(18000)
    Canvas(Modifier.fillMaxSize().background(Color(0xFF030407))) {
        val g = glow().coerceIn(0f, 1f)
        val drift = sin(t.value * 6.2831855f) * size.width * 0.06f
        val lift = cos(t.value * 6.2831855f) * size.height * 0.025f
        // Primary cool studio spotlight centered behind the chrome W.
        drawRect(
            Brush.radialGradient(
                colors = listOf(
                    Color(0xFF1A2A42).copy(alpha = 0.68f * g),
                    Color(0xFF0B1320).copy(alpha = 0.34f * g),
                    Color.Transparent,
                ),
                center = Offset(size.width * 0.5f + drift, size.height * 0.28f + lift),
                radius = size.maxDimension * 0.58f,
            ),
        )
        // Subtle lower-right cool slate counterbalance for depth.
        drawRect(
            Brush.radialGradient(
                colors = listOf(
                    Color(0xFF162133).copy(alpha = 0.36f * g),
                    Color.Transparent,
                ),
                center = Offset(size.width * 0.85f - drift * 0.5f, size.height * 0.78f),
                radius = size.width * 0.9f,
            ),
        )
        // Razor-thin faint horizontal hairline horizon behind the mark.
        drawLine(
            brush = Brush.horizontalGradient(
                listOf(Color.Transparent, Color(0xFFD6E2EE).copy(alpha = 0.09f * g), Color.Transparent),
            ),
            start = Offset(size.width * 0.08f, size.height * 0.31f),
            end = Offset(size.width * 0.92f, size.height * 0.31f),
            strokeWidth = 1.dp.toPx(),
        )
    }
}

/** The chrome W. [reveal] uncovers it left to right, [sweep] moves the reflection,
 * [trace] (0..1) runs a narrow light around its edges. */
@Composable
internal fun ChromeLogo(
    modifier: Modifier,
    reveal: () -> Float = { 1f },
    sweep: () -> Float = { 0f },
    trace: () -> Float = { 0f },
) {
    Box(modifier.aspectRatio(734f / 497f)) {
        Image(painterResource(R.drawable.wavr_mark_chrome), "WAVR",
            Modifier.fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    clipRect(right = size.width * reveal()) { this@drawWithContent.drawContent() }
                    val x = size.width * (-.4f + 1.8f * sweep())
                    drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White, Color.Transparent),
                        Offset(x - size.width * .14f, 0f), Offset(x + size.width * .14f, size.height * .3f)),
                        blendMode = BlendMode.SrcAtop)
                })
        Canvas(Modifier.fillMaxSize()) {
            val p = trace()
            if (p <= 0f || p >= 1f) return@Canvas
            val path = Path()
            W.forEachIndexed { i, (x, y) ->
                if (i == 0) path.moveTo(x * size.width, y * size.height)
                else path.lineTo(x * size.width, y * size.height)
            }
            path.close()
            val measure = PathMeasure().apply { setPath(path, false) }
            val head = measure.length * p
            val seg = Path()
            measure.getSegment(max(0f, head - measure.length * .14f), head, seg, true)
            drawPath(seg, Color(0xFFBCD8F5), alpha = .35f, style = Stroke(7.dp.toPx(), cap = StrokeCap.Round))
            drawPath(seg, Color.White, style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round))
        }
    }
}
