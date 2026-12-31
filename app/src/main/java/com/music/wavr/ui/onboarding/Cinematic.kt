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

/** Black and midnight navy with slow liquid-chrome ribbons at two depths. */
@Composable
internal fun CinematicBackdrop(glow: () -> Float = { 1f }) {
    val t by loop(14000)
    Canvas(Modifier.fillMaxSize().background(Color(0xFF030406))) {
        val g = glow()
        drawRect(Brush.radialGradient(listOf(Color(0xFF14233A).copy(alpha = g), Color.Transparent),
            Offset(size.width * .5f, size.height * .3f), size.width * 1.1f))
        repeat(6) { i ->
            val depth = if (i < 3) 1f else -1f
            val base = size.height * (if (i < 3) .24f else .66f) + i % 3 * 18.dp.toPx()
            val path = Path()
            for (s in 0..48) {
                val x = s / 48f
                val y = base + size.height * .07f * sin(x * 5f + depth * t * 6.2832f + i % 3 * .5f)
                if (s == 0) path.moveTo(0f, y) else path.lineTo(x * size.width, y)
            }
            val sheen = Brush.horizontalGradient(listOf(Color.Transparent, Color(0xFFC9D6E2), Color.Transparent))
            drawPath(path, sheen, alpha = .05f * g, style = Stroke(22.dp.toPx()))
            drawPath(path, sheen, alpha = .2f * g, style = Stroke(1.dp.toPx()))
        }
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
