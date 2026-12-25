package com.music.wavr.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.runtime.mutableStateListOf
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.layout.layout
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
    val flakeAlphaScale = if (fullIntensity) 0.55f else 0.3f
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
            !fullIntensity -> 20
            newYear -> 40
            else -> 26
        }) { index ->
            val layer = index % 3
            Flake(
                x = random.nextFloat(),
                y = random.nextFloat(),
                radius = when (layer) {
                    0 -> 0.45f + random.nextFloat() * 0.55f
                    1 -> 0.75f + random.nextFloat() * 0.6f
                    else -> 1.1f + random.nextFloat() * 0.6f
                },
                speed = 0.035f + layer * 0.022f + random.nextFloat() * 0.045f,
                sway = random.nextFloat() * (2f * PI.toFloat()),
                alpha = 0.14f + layer * 0.10f + random.nextFloat() * 0.18f,
            )
        }.sortedBy { it.radius }
    }
    val sparkles = remember {
        val random = Random(20261224)
        List(8) {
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
            if (flake.radius > 1.9f) {
                drawCircle(
                    Color.White.copy(alpha = flake.alpha * 0.10f * flakeAlphaScale),
                    radius = flake.radius * 1.5f * density,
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
 * layer through the middle. Christmas layer only — same 5 January 2027
 * auto-off as [WinterOverlay], gone in the New Year window.
 *
 * Brushable (Krishna, 2026-12-26: "hath se htt jaye aisa"): a finger
 * dragged sideways along the strip wipes the snow down where it passes;
 * the piles then grow back slowly. Only a sideways drag is consumed —
 * a plain tap is left unconsumed so the pill under the strip still
 * expands, and a vertical pull still reaches the pill's own gestures.
 * Play/next sit below the strip and are never covered.
 *
 * The caller must place this OUTSIDE any clip shaped like the pill:
 * inside the glass accessory it was clipped to the pill shape and the
 * overflow above the edge never drew (1.12.4).
 */
@Composable
fun SnowCap(modifier: Modifier = Modifier) {
    if (!remember { LocalDate.now().isBefore(LocalDate.of(2027, 1, 5)) }) return
    if (remember { isNewYearWindow() }) return
    // Snow depth per column, 0..1 of the strip height. The resting
    // profile is thick at both ends, thin and wavy through the middle.
    val columns = 48
    val resting = remember {
        FloatArray(columns) { i ->
            val x = i.toFloat() / (columns - 1)
            // Claude video profile (Krishna 2026-12-26, 'aisa hi
            // phone pe kr'): a thick high rounded mound at the left
            // end, dipping through a thin wavy middle, then a low
            // gentle layer tapering to a thin point at the right.
            val leftMound = kotlin.math.exp(-((x - 0.14f) * (x - 0.14f)) / 0.012f) * 0.55f
            val rightLayer = kotlin.math.exp(-((x - 0.68f) * (x - 0.68f)) / 0.07f) * 0.18f
            val taperLeft = (x / 0.055f).coerceIn(0f, 1f)
            val smoothLeft = taperLeft * taperLeft * (3f - 2f * taperLeft)
            val taperRight = ((1f - x) / 0.10f).coerceIn(0.18f, 1f)
            (0.45f + leftMound + rightLayer + sin(x * 17f) * 0.03f) *
                smoothLeft * taperRight
        }
    }
    val depth = remember { mutableStateListOf<Float>().apply { addAll(resting.toList()) } }
    // Brush target per column: brushing lowers the target and the
    // mound eases down to it instead of vanishing instantly, while
    // snow particles scatter and fall where the finger passes
    // (Krishna 2026-12-26: 'hatane ka bhi acha sa').
    val brushTarget = remember { mutableStateListOf<Float>().apply { addAll(resting.toList()) } }
    val particles = remember { mutableStateListOf<SnowParticle>() }
    // Brushed snow fills back with a smooth visible animation,
    // full in about 6 seconds (Krishna 2026-12-26: 'aur faster
    // bhade barf', 'bharne ka animation ho'). Frame-driven so the
    // mounds rise gradually, never pop in steps.
    LaunchedEffect(Unit) {
        var lastFrameMs = 0L
        while (true) {
            withFrameMillis { frameMs ->
                if (lastFrameMs != 0L) {
                    val dtSec = (frameMs - lastFrameMs) / 1000f
                    // Fill back fast like the Claude video: full in
                    // about 6 seconds, mounds visibly rising.
                    val grow = 0.15f * dtSec
                    for (i in depth.indices) {
                        if (brushTarget[i] < resting[i]) {
                            brushTarget[i] = minOf(resting[i], brushTarget[i] + grow)
                        }
                        if (depth[i] > brushTarget[i]) {
                            // Smooth lowering under the finger.
                            depth[i] = maxOf(brushTarget[i], depth[i] - 2.4f * dtSec)
                        } else if (depth[i] < brushTarget[i]) {
                            depth[i] = minOf(brushTarget[i], depth[i] + 0.35f * dtSec)
                        }
                    }
                    // Falling brushed-off snow.
                    val iter = particles.listIterator()
                    while (iter.hasNext()) {
                        val p = iter.next()
                        p.life -= dtSec
                        if (p.life <= 0f) { iter.remove(); continue }
                        p.vy += 540f * dtSec
                        p.x += p.vx * dtSec
                        p.y += p.vy * dtSec
                    }
                }
                lastFrameMs = frameMs
            }
        }
    }
    Canvas(
        modifier
            .fillMaxWidth()
            // GEOMETRY (Krishna 2026-12-26, snow streaked INSIDE the
            // pill in 1.12.5): do not trust align+offset arithmetic
            // against a reported height. The old chain put
            // height(72dp) BEFORE layout{}, so the size modifier
            // coerced the layout's reported 19dp back to 72dp; the
            // outer box grew to 72dp, the 48dp pill sat centred in
            // it, and the cap landed ~24dp too low, across the
            // pill face. Here the layout reports ZERO height, so
            // the outer box is exactly the pill, and the canvas is
            // placed at y=-19dp from the pill's top edge: mound
            // zone is canvas y 0..19dp, so the snow base is at
            // -19+19 = 0 = the pill top border, every mound point
            // is at y<=0 above the border, and zero snow covers
            // the pill face. The extra canvas below y=19dp is
            // fall space for brushed flakes only.
            .layout { measurable, constraints ->
                val canvasH = 72.dp.roundToPx()
                val placeable = measurable.measure(
                    constraints.copy(minHeight = canvasH, maxHeight = canvasH),
                )
                layout(placeable.width, 0) {
                    placeable.place(0, -19.dp.roundToPx())
                }
            }
            .pointerInput(Unit) {
                val slop = viewConfiguration.touchSlop
                awaitPointerEventScope {
                    while (true) {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        // The canvas extends below the pill only so
                        // brushed flakes can fall past it (Claude
                        // video). A touch starting below the mound
                        // strip is never ours: wait it out without
                        // consuming so pill taps/gestures work.
                        if (down.position.y > 29.dp.toPx()) {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                            }
                            continue
                        }
                        var brushing = false
                        var totalX = 0f
                        var totalY = 0f
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            val delta = change.positionChange()
                            totalX += delta.x
                            totalY += delta.y
                            if (!brushing &&
                                kotlin.math.abs(totalX) > slop &&
                                kotlin.math.abs(totalX) > kotlin.math.abs(totalY) * 1.4f
                            ) {
                                brushing = true
                            }
                            if (brushing) {
                                change.consume()
                                // Wipe a soft brush-width of columns down
                                // to a thin film where the finger passes.
                                val centre = (change.position.x / size.width * columns).toInt()
                                for (i in (centre - 3)..(centre + 3)) {
                                    if (i in depth.indices) {
                                        val fall = 1f - kotlin.math.abs(i - centre) / 4f
                                        brushTarget[i] = minOf(
                                            brushTarget[i],
                                            0.06f + (1f - fall) * 0.16f,
                                        )
                                    }
                                }
                                // Scatter a few flakes off the mound.
                                repeat(6) {
                                    particles.add(
                                        SnowParticle(
                                            x = change.position.x + Random.nextFloat() * 22f - 11f,
                                            y = 19.dp.toPx() * (1f - depth[centre.coerceIn(depth.indices)]),
                                            vx = Random.nextFloat() * 220f - 110f,
                                            vy = -Random.nextFloat() * 55f,
                                            radius = 1.4f + Random.nextFloat() * 2.6f,
                                            life = 0.9f + Random.nextFloat() * 0.5f,
                                        ),
                                    )
                                }
                                while (particles.size > 240) particles.removeAt(0)
                            }
                        }
                    }
                }
            },
    ) {
        val w = size.width
        // Mound zone: top 19dp. The rest of the canvas hangs below
        // the pill purely as fall space for brushed-off flakes.
        val h = 19.dp.toPx()
        val step = w / (columns - 1)
        val cap = Path().apply {
            moveTo(0f, h)
            for (i in 0 until columns) {
                val x = i * step
                val y = h * (1f - depth[i].coerceIn(0f, 1f))
                if (i == 0) lineTo(x, y) else {
                    val prevX = (i - 1) * step
                    val prevY = h * (1f - depth[i - 1].coerceIn(0f, 1f))
                    quadraticBezierTo(prevX, prevY, (prevX + x) / 2f, (prevY + y) / 2f)
                }
            }
            // Base sits exactly on the pill's top BORDER line: the
            // caller offsets the strip so this bottom edge aligns
            // with the border (1.5dp seam only), mounds rise above
            // it, and no snow covers the pill face inside
            // (Krishna green line, 2026-12-26).
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
        // Soft shadow where the pile meets the pill.
        drawPath(
            cap,
            color = Color.Black.copy(alpha = 0.16f),
            style = Stroke(width = 2.2f * density),
        )
        drawPath(
            cap,
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.98f),
                    Color(0xFFE8EDF3).copy(alpha = 0.97f),
                    Color(0xFFD9E0E9).copy(alpha = 0.95f),
                ),
                startY = 0f,
                endY = h,
            ),
        )
        // A bright rim along the surface so the pile reads against
        // both dark cards and the pill's own artwork colours.
        val rim = Path().apply {
            for (i in 0 until columns) {
                val x = i * step
                val y = h * (1f - depth[i].coerceIn(0f, 1f))
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
        }
        drawPath(rim, color = Color.White, style = Stroke(width = 1.1f * density))
        // Brushed-off flakes falling and fading.
        for (p in particles) {
            drawCircle(
                color = Color.White.copy(alpha = (p.life * 1.6f).coerceIn(0f, 0.95f)),
                radius = p.radius * density,
                center = Offset(p.x, p.y),
            )
        }
    }
}

private class SnowParticle(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    val radius: Float,
    var life: Float,
)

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
