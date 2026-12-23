package com.music.wavr.ui.onboarding

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.wavr.ui.theme.SFProDisplay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/*
 * wavr opening (1.11.76) — Krishna's WAVR.html, rebuilt natively in Compose.
 * No WebView, no binary asset: the wordmark outline and the pen route below
 * are traced from that file's own 920x284 mask and stroke data, so the light
 * writes the same cursive "wavr" in the same order.
 *
 * Sequence (the HTML's 10.6 s timeline compressed to a launch-length 3.25 s,
 * phases and proportions kept): black woven fabric fades in carrying a bass
 * wave, a thin silver line vibrates across the cloth, then light travels
 * along the lettering and reveals it — bright silver-white at the pen tip,
 * cooling to silver-ivory behind it — a shine sweep, one soft pulse ring,
 * and "FEEL EVERY FREQUENCY." settling under the wordmark. A tap skips to
 * the end, exactly like a pointer-down in the HTML. The wordmark's centre
 * is the window's centre: the tagline hangs below it and never shifts it.
 */

// Opening palette, from WAVR.html: near-black ground, ice accent, silver ink.
private val OpeningBlack = Color(0xFF030303)
private val OpeningIce = Color(0xFF8FA5B8)
private val OpeningSilverBright = Color(0xFFEEF3FB)
private val OpeningSilver = Color(0xFFC9D6E2)

// Timeline, milliseconds from the first frame. See NOTES.md for the mapping
// back to the HTML's seconds.
private const val OPENING_TOTAL_MS = 3_250L
private const val OPENING_FADE_MS = 300L
private const val REVEAL_START_MS = 1_150L
private const val REVEAL_MS = 1_400f
private const val INK_LAG_MS = 350L

/** Smoothstep, clamped — the HTML's `sm`. */
private fun sm(v: Float): Float {
    val c = v.coerceIn(0f, 1f)
    return c * c * (3f - 2f * c)
}

/** The HTML's `wr`: mostly linear with softened ends, for pen travel. */
private fun wr(v: Float): Float {
    val c = v.coerceIn(0f, 1f)
    return 0.55f * c + 0.45f * sm(c)
}

/*
 * The cursive wordmark outline in the HTML's 920x284 space: five contours
 * (w, a, v, r and the counter of the a), traced from its mask at 1.2 units
 * of tolerance and rounded to whole units. Drawn with even-odd fill so the
 * a's counter stays open. Ink bounds are x 14..906, y 14..270, so the ink
 * centre is the box centre (460, 142) — centring the box centres the word.
 */
private const val WORDMARK_CONTOURS = "78,14;91,14;101,19;108,30;110,44;106,67;64,229;65,245;70,251;76,253;90,249;103,238;119,215;135,185;148,153;160,116;182,22;187,16;211,16;214,21;175,221;174,240;177,247;181,251;187,253;197,252;211,245;224,233;238,215;250,193;260,168;269,131;272,105;270,83;259,41;260,22;265,16;272,14;283,16;288,22;292,42;292,87;288,120;280,156;267,189;250,221;230,247;211,262;197,268;182,270;167,268;157,262;149,251;145,241;143,226;146,205;144,202;141,204;127,228;113,247;101,259;92,265;80,270;61,270;49,264;39,253;34,238;35,218;75,66;76,48;74,44;70,42;63,42;54,47;42,64;23,107;20,109;16,109;14,103;27,68;42,41;60,22;78,14|425,14;441,14;452,17;472,33;476,31;488,18;495,16;497,18;497,26;456,204;452,226;453,234;457,240;465,242;474,240;481,232;488,220;504,178;506,176;510,175;514,178;513,185;500,230;490,248;480,260;471,265;464,268;449,270;433,265;424,254;420,240;421,217;429,182;428,180;426,180;394,229;373,253;358,264;345,270;334,270;322,267;312,260;306,249;300,221;300,197;303,173;308,152;317,126;337,87;363,52;377,39;395,26;411,18;425,14|590,14;603,14;615,20;620,28;623,43;620,61;579,219;578,230;580,242;584,249;590,252;600,253;611,250;621,244;635,232;650,214;661,197;679,158;687,127;689,103;686,77;672,40;671,28;674,20;683,14;692,14;700,19;705,27;708,37;711,65;708,101;700,138;688,172;670,207;650,235;633,252;619,262;610,266;600,270;588,270;570,266;558,257;550,243;547,226;550,207;588,61;588,46;583,42;577,42;566,48;552,69;536,107;533,110;529,110;526,104;538,71;554,42;571,23;581,16;590,14|783,14;795,14;803,16;809,22;813,29;815,45;807,88;808,92;811,90;830,53;842,35;853,23;866,16;886,14;897,18;905,30;906,46;900,60;895,64;888,66;882,66;875,63;863,42;856,42;846,51;828,81;803,140;782,203;766,263;762,266;738,266;735,261;781,65;782,48;780,44;776,42;770,42;760,48;746,67;728,107;725,110;720,109;718,103;732,66;748,40;767,21;783,14|428,26;414,32;407,37;385,60;364,95;350,127;339,164;333,204;334,233;338,241;343,244;349,246;360,242;369,236;386,218;410,182;435,130;451,81;454,63;454,47;451,37;445,29;437,26;428,26"

/*
 * The pen route light travels, same 920x284 space: four strokes of points,
 * each followed by its retrace flags (1 = the pen retraces its own line and
 * travels fast there, as in the HTML). Pen lifts between strokes are short
 * jumps that reveal nothing.
 */
private const val PEN_STROKES = "22,96;39,56;53,38;78,29;85,29;90,34;92,48;89,72;49,226;52,246;59,257;66,261;87,259;99,252;108,243;131,209;135,199;161,184;178,119;195,34;203,25;195,34;178,119;161,182;159,211;159,230;165,252;178,261;197,260;217,250;236,230;250,209;267,171;276,139;281,99;281,64;276,40#000000000000000000001110000000000000|488,30;484,39;471,49;464,99;444,164;442,194;437,222;439,246;445,253;455,255;478,248;486,240;495,224;508,185;500,212;486,240;472,251;450,255;441,249;437,237;438,212;445,164;419,177;388,227;373,243;357,253;338,257;329,254;321,244;316,216;320,170;334,124;351,89;375,55;388,41;405,28;417,22;431,19;450,23;470,48#000000000000011111111000000000000000000|534,97;552,55;566,38;591,29;597,29;603,35;605,47;601,75;565,208;563,229;568,248;579,259;597,261;611,258;628,248;648,228;668,199;687,157;695,127;699,83;698,61;691,41#000000000000000000000|726,98;743,58;763,35;790,29;796,35;798,44;791,111;772,173;753,251;749,255;753,251;772,173;791,109;815,95;835,55;850,36;859,32;877,29;884,35;886,40#0000000001110000000"

private class PenVertex(val x: Float, val y: Float, val weight: Float, val jump: Boolean)

private val penVertices: List<PenVertex> by lazy {
    val out = mutableListOf<PenVertex>()
    var weight = 0f
    var px = 0f
    var py = 0f
    PEN_STROKES.split('|').forEachIndexed { strokeIndex, stroke ->
        val (points, retraces) = stroke.split('#')
        points.split(';').forEachIndexed { i, point ->
            val (x, y) = point.split(',').map { it.toFloat() }
            when {
                i == 0 && strokeIndex == 0 -> out += PenVertex(x, y, 0f, jump = false)
                i == 0 -> {
                    weight += hypot(x - px, y - py) * 0.1f + 12f
                    out += PenVertex(x, y, weight, jump = true)
                }
                else -> {
                    val retrace = retraces.getOrNull(i - 1) == '1'
                    weight += hypot(x - px, y - py) * if (retrace) 0.07f else 1f
                    out += PenVertex(x, y, weight, jump = false)
                }
            }
            px = x
            py = y
        }
    }
    out
}

private val penTotalWeight: Float by lazy { penVertices.last().weight }

/** Pen position at [progress], in 920x284 space, and whether it is lifted. */
private fun penAt(progress: Float): Pair<Offset, Boolean> {
    val target = progress.coerceIn(0f, 1f) * penTotalWeight
    val vertices = penVertices
    var lo = 0
    var hi = vertices.lastIndex
    while (lo < hi) {
        val mid = (lo + hi) / 2
        if (vertices[mid].weight < target) lo = mid + 1 else hi = mid
    }
    if (lo == 0) return Offset(vertices[0].x, vertices[0].y) to false
    val a = vertices[lo - 1]
    val b = vertices[lo]
    val f = ((target - a.weight) / (b.weight - a.weight).coerceAtLeast(1e-6f)).coerceIn(0f, 1f)
    return Offset(a.x + (b.x - a.x) * f, a.y + (b.y - a.y) * f) to b.jump
}

/** The reveal mask path: the pen route up to [progress], scaled into place. */
private fun penPath(progress: Float, origin: Offset, scale: Float): Path {
    val path = Path()
    if (progress <= 0f) return path
    val target = progress.coerceIn(0f, 1f) * penTotalWeight
    val vertices = penVertices
    path.moveTo(origin.x + vertices[0].x * scale, origin.y + vertices[0].y * scale)
    for (i in 1..vertices.lastIndex) {
        val a = vertices[i - 1]
        val b = vertices[i]
        if (b.weight <= target) {
            if (b.jump) {
                path.moveTo(origin.x + b.x * scale, origin.y + b.y * scale)
            } else {
                path.lineTo(origin.x + b.x * scale, origin.y + b.y * scale)
            }
        } else {
            if (!b.jump && a.weight < target) {
                val f = (target - a.weight) / (b.weight - a.weight).coerceAtLeast(1e-6f)
                path.lineTo(
                    origin.x + (a.x + (b.x - a.x) * f) * scale,
                    origin.y + (a.y + (b.y - a.y) * f) * scale,
                )
            }
            break
        }
    }
    return path
}

private val wordmarkContours: List<List<Offset>> by lazy {
    WORDMARK_CONTOURS.split('|').map { contour ->
        contour.split(';').map { point ->
            val (x, y) = point.split(',').map { it.toFloat() }
            Offset(x, y)
        }
    }
}

/** The filled wordmark outline, scaled into place. */
private fun wordmarkPath(origin: Offset, scale: Float): Path {
    val path = Path()
    path.fillType = PathFillType.EvenOdd
    wordmarkContours.forEach { contour ->
        contour.forEachIndexed { i, point ->
            val px = origin.x + point.x * scale
            val py = origin.y + point.y * scale
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
    }
    return path
}

/**
 * The full-screen opening. Drawn over the app while it loads underneath, so
 * nothing waits on it; [onFinished] fires once it has faded away. Shown once
 * per cold launch — the caller keeps the done flag across rotation.
 */
@Composable
fun WavrOpening(onFinished: () -> Unit) {
    val context = LocalContext.current
    // Reduced motion (animator scale off): settle on the final frame quickly
    // and silently, mirroring the HTML's prefers-reduced-motion speed-up.
    val reducedMotion = remember {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }
    // The clock survives rotation, so turning the phone mid-opening neither
    // restarts the writing nor replays the sound.
    val startMs = rememberSaveable { SystemClock.elapsedRealtime() }
    var elapsedMs by remember { mutableLongStateOf(0L) }
    var skipped by rememberSaveable { mutableStateOf(false) }
    var sfxPlayed by rememberSaveable { mutableStateOf(false) }
    var finishAtMs by rememberSaveable { mutableLongStateOf(-1L) }
    val sfx = remember { OpeningSfx() }

    LaunchedEffect(Unit) {
        while (true) {
            withFrameMillis { elapsedMs = SystemClock.elapsedRealtime() - startMs }
            val total = if (reducedMotion) 800L else OPENING_TOTAL_MS
            if (finishAtMs < 0L && (skipped || elapsedMs >= total)) finishAtMs = elapsedMs
            if (finishAtMs >= 0L && elapsedMs - finishAtMs >= OPENING_FADE_MS) break
        }
        onFinished()
    }
    DisposableEffect(Unit) { onDispose { sfx.stop() } }
    // Back skips the opening rather than navigating underneath it.
    BackHandler {
        skipped = true
        sfx.stop()
    }

    // The soft writing sound, timed to the pen. Rendered ahead so it starts
    // with the first stroke; checked against silent mode and any music
    // already playing at the moment it would sound, so it never talks over
    // the login flute or a track resumed from the widget.
    LaunchedEffect(Unit) {
        if (reducedMotion || sfxPlayed) return@LaunchedEffect
        val pcm = withContext(Dispatchers.Default) { OpeningSfx.render() }
        val wait = REVEAL_START_MS - (SystemClock.elapsedRealtime() - startMs)
        if (wait > 0L) delay(wait)
        if (!skipped && !sfxPlayed && OpeningSfx.mayPlay(context)) {
            sfxPlayed = true
            sfx.play(pcm)
        }
    }

    val overlayAlpha = if (finishAtMs < 0L || elapsedMs <= finishAtMs) {
        1f
    } else {
        1f - (elapsedMs - finishAtMs).toFloat() / OPENING_FADE_MS
    }.coerceIn(0f, 1f)
    // Reduced motion shows the settled frame, fading in.
    val t = if (reducedMotion) {
        (OPENING_TOTAL_MS - 700L + elapsedMs).coerceAtMost(OPENING_TOTAL_MS).toFloat()
    } else {
        elapsedMs.toFloat()
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(OpeningBlack)
            .graphicsLayer { alpha = overlayAlpha }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                skipped = true
                sfx.stop()
            },
    ) {
        // The HTML's stage: min(88vw, 460px) wide, centred on the window.
        val logoWidth = min(maxWidth.value * 0.88f, 460f).dp
        val logoHeight = logoWidth * (284f / 920f)

        Canvas(Modifier.fillMaxSize()) {
            drawFabric(t)
            drawSilverLine(t)
            drawWordmark(t)
        }

        // The tagline hangs below the wordmark; it is not part of the
        // centred box, so the word itself stays dead centre. Letter spacing
        // settles from wide to its rest width as it fades in, and the text
        // is nudged right by half the spacing so the trailing space Compose
        // adds after the last letter does not pull it off centre.
        val tagAlpha = sm((t - 2_780f) / 420f)
        if (tagAlpha > 0f) {
            val spacing = 7.1f - 1.35f * sm((t - 2_780f) / 900f)
            Text(
                text = "FEEL EVERY FREQUENCY.",
                fontFamily = SFProDisplay,
                fontWeight = FontWeight.W400,
                fontSize = 11.5.sp,
                letterSpacing = spacing.sp,
                color = OpeningIce.copy(alpha = tagAlpha),
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset(x = (spacing / 2f).dp, y = logoHeight / 2 + 38.dp),
            )
        }
    }
}

/**
 * The black woven fabric: a slow pool of light, diagonal folds, a fine
 * weave, bass rings breathing out of the centre and a vignette — the native
 * stand-in for the HTML's WebGL cloth shader, kept to a few batched paths.
 */
private fun DrawScope.drawFabric(t: Float) {
    val alpha = sm((t - 90f) / 760f)
    if (alpha <= 0f) return
    val centre = Offset(size.width / 2f, size.height / 2f)
    val seconds = t / 1000f

    // Pool of light drifting slowly, as in the shader.
    val lightCentre = Offset(
        centre.x + size.width * 0.10f * sin(seconds * 0.35f),
        centre.y - size.height * 0.05f + size.height * 0.06f * cos(seconds * 0.27f),
    )
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFF232B35).copy(alpha = 0.85f * alpha),
                Color(0xFF10141A).copy(alpha = 0.45f * alpha),
                Color.Transparent,
            ),
            center = lightCentre,
            radius = size.maxDimension * 0.72f,
        ),
    )

    // Diagonal folds: wide soft bands, drifting almost imperceptibly.
    withTransform({ rotate(-18f, centre) }) {
        val band = size.width / 5.5f
        val drift = (seconds * 6f) % (band * 2f)
        var x = -size.width + drift
        var i = 0
        while (x < size.width * 2f) {
            val lift = if (i % 2 == 0) 0.050f else 0.018f
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color(0xFFB9C9D9).copy(alpha = lift * alpha),
                        Color.Transparent,
                    ),
                    startX = x,
                    endX = x + band,
                ),
                topLeft = Offset(x, -size.height),
                size = Size(band, size.height * 3f),
            )
            x += band
            i++
        }
    }

    // The weave itself: two batched paths of hairlines.
    val step = 5f
    val vertical = Path()
    var x = 0f
    while (x <= size.width) {
        vertical.moveTo(x, 0f)
        vertical.lineTo(x, size.height)
        x += step
    }
    val horizontal = Path()
    var y = 0f
    while (y <= size.height) {
        horizontal.moveTo(0f, y)
        horizontal.lineTo(size.width, y)
        y += step
    }
    drawPath(vertical, Color.White.copy(alpha = 0.028f * alpha), style = Stroke(width = 1f))
    drawPath(horizontal, Color.Black.copy(alpha = 0.30f * alpha), style = Stroke(width = 1f))

    // Bass wave: soft rings leaving the centre while the cloth is sounding.
    val bass = sm((t - 150f) / 550f) * (1f - sm((t - 1_500f) / 750f))
    if (bass > 0f) {
        val maxRadius = size.maxDimension * 0.62f
        for (ring in 0..2) {
            val phase = ((seconds * 0.32f + ring / 3f) % 1f)
            val radius = phase * maxRadius
            val ringAlpha = (1f - phase) * 0.10f * bass
            drawCircle(
                color = OpeningSilver.copy(alpha = ringAlpha * 0.35f),
                radius = radius,
                center = centre,
                style = Stroke(width = 26f),
            )
            drawCircle(
                color = OpeningSilver.copy(alpha = ringAlpha),
                radius = radius,
                center = centre,
                style = Stroke(width = 2f),
            )
        }
    }

    // One pulse ring as the shine passes, the HTML's late ripple.
    val pulse = sm((t - 2_580f) / 120f) * (1f - sm((t - 3_000f) / 250f))
    if (pulse > 0f) {
        val phase = ((t - 2_580f) / 700f).coerceIn(0f, 1f)
        drawCircle(
            color = OpeningSilver.copy(alpha = 0.12f * pulse * (1f - phase)),
            radius = phase * size.maxDimension * 0.55f,
            center = centre,
            style = Stroke(width = 2f),
        )
    }

    // Vignette.
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f * alpha)),
            center = centre,
            radius = size.maxDimension * 0.78f,
        ),
    )
}

/**
 * The thin silver line that vibrates the cloth: it sweeps in from the left
 * along the exact middle, humming with a small sine, then dies away as the
 * lettering takes over.
 */
private fun DrawScope.drawSilverLine(t: Float) {
    val lineAlpha = sm((t - 510f) / 160f) * (1f - sm((t - 1_560f) / 420f))
    if (lineAlpha <= 0f) return
    val head = wr((t - 540f) / 700f)
    if (head <= 0f) return
    val centreY = size.height / 2f
    val amplitude = size.height * 0.012f *
        sm((t - 660f) / 360f) * (1f - 0.8f * sm((t - 1_440f) / 420f))
    val seconds = t / 1000f
    val headX = head * size.width

    fun lineY(x: Float): Float =
        centreY + amplitude * sin((x / size.width - 0.5f) * 9f - seconds * 2.4f)

    val path = Path()
    var x = 0f
    path.moveTo(0f, lineY(0f))
    while (x < headX) {
        x = min(x + 14f, headX)
        path.lineTo(x, lineY(x))
    }
    drawPath(
        path,
        OpeningSilverBright.copy(alpha = 0.14f * lineAlpha),
        style = Stroke(width = 9f, cap = StrokeCap.Round),
    )
    drawPath(
        path,
        Color(0xFFDCE7F2).copy(alpha = 0.85f * lineAlpha),
        style = Stroke(width = 1.6f, cap = StrokeCap.Round),
    )
    // The travelling head's glow, gone once the line has crossed.
    if (head < 0.98f) {
        val headCentre = Offset(headX, lineY(headX))
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.75f * lineAlpha),
                    Color.Transparent,
                ),
                center = headCentre,
                radius = 42f,
            ),
            radius = 42f,
            center = headCentre,
        )
    }
}

/**
 * The wordmark, dead centre: bright silver-white where the pen has just
 * passed, cooling to silver-ivory behind it, then one shine sweep. Each
 * layer is the filled outline masked by the pen route — the HTML's double
 * mask, done with an offscreen layer and DstIn.
 */
private fun DrawScope.drawWordmark(t: Float) {
    val logoWidth = min(size.width * 0.88f, 460.dp.toPx())
    val scale = logoWidth / 920f
    val logoHeight = 284f * scale
    val origin = Offset(
        (size.width - logoWidth) / 2f,
        (size.height - logoHeight) / 2f,
    )
    val wordmark = wordmarkPath(origin, scale)
    val bounds = Rect(origin, Size(logoWidth, logoHeight))

    val reveal = wr((t - REVEAL_START_MS) / REVEAL_MS)
    val ink = wr((t - REVEAL_START_MS - INK_LAG_MS) / REVEAL_MS)
    if (reveal <= 0f && ink <= 0f) return

    // Soft shadow the HTML blurs under the lettering.
    withTransform({ translate(5f * scale, 9f * scale) }) {
        drawPath(wordmark, Color.Black.copy(alpha = 0.45f * reveal))
    }

    val (tip, lifted) = penAt(reveal)
    val tipPx = Offset(origin.x + tip.x * scale, origin.y + tip.y * scale)
    val penGlow = sm((t - 1_050f) / 160f) * (1f - sm((t - 2_600f) / 140f))

    // Bright layer, with the pen's glow inside the lettering.
    drawRevealedLayer(bounds, wordmark, penPath(reveal, origin, scale), scale) {
        drawRect(OpeningSilverBright, topLeft = origin, size = bounds.size)
        if (!lifted && penGlow > 0f) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.85f * penGlow),
                        Color.Transparent,
                    ),
                    center = tipPx,
                    radius = 38f * scale,
                ),
                radius = 38f * scale,
                center = tipPx,
            )
        }
    }

    // Cooling ink behind it: silver-ivory gradient with the faint diagonal
    // thread the HTML patterns into the fill.
    if (ink > 0f) {
        drawRevealedLayer(bounds, wordmark, penPath(ink, origin, scale), scale) {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFFF8FAFC),
                        Color(0xFFEEF3F8),
                        Color(0xFFD7DEE6),
                    ),
                    startY = origin.y,
                    endY = origin.y + logoHeight,
                ),
                topLeft = origin,
                size = bounds.size,
            )
            val thread = Path()
            var tx = origin.x - logoHeight
            while (tx < origin.x + logoWidth) {
                thread.moveTo(tx, origin.y + logoHeight)
                thread.lineTo(tx + logoHeight * 0.8f, origin.y)
                tx += 7f * scale.coerceAtLeast(0.6f)
            }
            drawPath(
                thread,
                Color(0xFF5A6B7A).copy(alpha = 0.10f),
                style = Stroke(width = 1.4f * scale.coerceAtLeast(0.6f)),
            )
        }
    }

    // Shine sweep across the finished word.
    val shine = sm((t - 2_620f) / 520f)
    if (shine > 0f && shine < 1f) {
        val bandWidth = 170f * scale
        val bandX = origin.x + (-120f + shine * 1_180f) * scale
        // Compose's DrawTransform has no skew, so the slanted band is drawn
        // as a parallelogram: x shifts by -0.32 per unit of y, exactly the
        // skew the HTML shine uses.
        val bandTop = origin.y - 20f * scale
        val bandBottom = origin.y + logoHeight + 20f * scale
        val bandTopX = bandX - 0.32f * (bandTop - origin.y)
        val bandBottomX = bandX - 0.32f * (bandBottom - origin.y)
        val band = Path()
        band.moveTo(bandTopX, bandTop)
        band.lineTo(bandTopX + bandWidth, bandTop)
        band.lineTo(bandBottomX + bandWidth, bandBottom)
        band.lineTo(bandBottomX, bandBottom)
        band.close()
        clipPath(wordmark) {
        drawPath(
            band,
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color.Transparent,
                    Color.White.copy(alpha = 0.55f),
                    Color.Transparent,
                ),
                startX = bandX - 0.32f * (logoHeight / 2f),
                endX = bandX - 0.32f * (logoHeight / 2f) + bandWidth,
            ),
        )
        }
    }

    // The pen tip itself: a small halo and a bright core, riding the route.
    if (penGlow > 0f && reveal > 0f && reveal < 1f) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.80f * penGlow),
                    Color.Transparent,
                ),
                center = tipPx,
                radius = 15f * scale * 2.2f,
            ),
            radius = 15f * scale * 2.2f,
            center = tipPx,
        )
        drawCircle(
            color = Color.White.copy(alpha = penGlow),
            radius = 2.2f * scale * 1.6f,
            center = tipPx,
        )
    }
}

/**
 * One reveal layer: [paint] fills the wordmark's box, clipped to the part
 * of the filled outline the pen route has already covered — bright ink only
 * where the pen has written the letter. The covered part is the geometric
 * intersection of the outline with the pen stroke's own outline, clipped
 * rather than masked with an offscreen DstIn layer: on Krishna's phone the
 * DstIn mask was a no-op and the whole silver box showed as a white strip
 * where the word should be (1.11.76). Clipping cannot fail that way.
 */
private fun DrawScope.drawRevealedLayer(
    bounds: Rect,
    wordmark: Path,
    pen: Path,
    scale: Float,
    paint: DrawScope.() -> Unit,
) {
    val penPaint = android.graphics.Paint().apply {
        style = android.graphics.Paint.Style.STROKE
        strokeWidth = 45.9f * scale
        strokeCap = android.graphics.Paint.Cap.ROUND
        strokeJoin = android.graphics.Paint.Join.ROUND
    }
    val ribbon = android.graphics.Path()
    penPaint.getFillPath(pen.asAndroidPath(), ribbon)
    val revealed = Path().apply {
        op(wordmark, ribbon.asComposePath(), PathOperation.Intersect)
    }
    clipPath(revealed) { paint() }
}

/**
 * The writing sound: four soft sine notes, one per letter as the pen reaches
 * it, over a low swell — synthesised, no audio asset, very quiet. Played on
 * the music stream so the volume keys and silent mode govern it, and only
 * when nothing else is already sounding.
 */
private class OpeningSfx {
    private var track: AudioTrack? = null

    fun play(pcm: ShortArray) {
        stop()
        val audioTrack = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .build(),
                )
                .setBufferSizeInBytes(pcm.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
        }.getOrNull() ?: return
        runCatching { audioTrack.write(pcm, 0, pcm.size) }
        runCatching { audioTrack.setVolume(0.5f) }
        track = audioTrack
        runCatching { audioTrack.play() }
    }

    fun stop() {
        runCatching { track?.pause() }
        runCatching { track?.flush() }
        runCatching { track?.release() }
        track = null
    }

    companion object {
        private const val SAMPLE_RATE = 44_100

        /** Silent or vibrate, muted music stream, or music already playing: no sound. */
        fun mayPlay(context: Context): Boolean {
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                ?: return false
            if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return false
            if (audio.getStreamVolume(AudioManager.STREAM_MUSIC) <= 0) return false
            if (audio.isMusicActive) return false
            return true
        }

        /**
         * 1.6 s stereo: A4, C#5, E5, A5 staggered as w, a, v, r are written,
         * each a sine with a whisper of second harmonic and a long decay,
         * over a 110 Hz swell. Peak stays near -18 dBFS before track volume.
         */
        fun render(): ShortArray {
            val seconds = 1.6
            val total = (seconds * SAMPLE_RATE).toInt()
            val notes = listOf(
                440.00 to 0.00,
                554.37 to 0.35,
                659.25 to 0.70,
                880.00 to 1.05,
            )
            val out = ShortArray(total * 2)
            for (sample in 0 until total) {
                val t = sample.toDouble() / SAMPLE_RATE
                var value = 0.05 * sin(2 * PI * 110.0 * t) * sm((t / 0.5).toFloat()) *
                    exp(-t * 1.4)
                for ((freq, start) in notes) {
                    val local = t - start
                    if (local < 0.0) continue
                    val env = sm((local / 0.06).toFloat()) * exp(-local * 3.2)
                    value += 0.16 * env * (
                        sin(2 * PI * freq * local) +
                            0.25 * sin(2 * PI * freq * 2 * local)
                        )
                }
                val clamped = value.coerceIn(-0.5, 0.5)
                out[sample * 2] = (clamped * Short.MAX_VALUE).toInt().toShort()
                out[sample * 2 + 1] = (clamped * 0.92 * Short.MAX_VALUE).toInt().toShort()
            }
            return out
        }
    }
}
