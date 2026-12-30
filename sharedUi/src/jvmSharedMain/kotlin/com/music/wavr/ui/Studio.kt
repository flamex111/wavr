package com.music.wavr.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.text.font.FontWeight

@Composable
fun Modifier.studioPanel(radius: Dp = 22.dp): Modifier {
    val shape = RoundedCornerShape(radius)
    val colors = MaterialTheme.colorScheme
    return background(colors.surface.copy(alpha=.24f),shape).facet(shape,colors.onSurface,.14f)
}

// Same viewBox, outline and stops as desktop LogoMark.
@Composable
fun DesktopBrand(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(52.dp).background(Color(0xff09090b), RoundedCornerShape(16.dp))) {
            val k = size.minDimension / 100f
            val path = Path().apply {
                moveTo(86*k,28.9f*k)
                lineTo(55.5f*k,55.4f*k)
                lineTo(49.5f*k,44.5f*k)
                lineTo(36.6f*k,60.2f*k)
                lineTo(30.4f*k,48.6f*k)
                lineTo(45.1f*k,38*k)
                lineTo(20.1f*k,44.6f*k)
                lineTo(34.4f*k,71.7f*k)
                lineTo(47.9f*k,56.9f*k)
                lineTo(54.2f*k,68.5f*k)
                close()
            }
            drawPath(path, Brush.linearGradient(0f to Color.White, .52f to Color(0xffd7e1ec), 1f to Color(0xff98aec4),
                start = Offset(20*k,30*k), end = Offset(86*k,72*k)))
        }
        Text("WAVR", Modifier.padding(start = 10.dp), color = MaterialTheme.colorScheme.onBackground,
            fontSize = 23.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp, maxLines = 1)
    }
}

/** Large areas of colour sit behind the glass. Text remains in the foreground. */
@Composable
fun Modifier.spectrumBackdrop(art: String? = null, warm: Boolean = false): Modifier {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < .5f
    val cover = com.music.wavr.ui.theme.rememberArtworkPalette(art, dark = dark)
    val dawn = if (warm) Color(0xff963f63) else Color(0xff42509f)
    val dusk = if (warm) Color(0xffae7049) else Color(0xff147e85)
    val a = if (art == null) dawn else cover.accent
    val b = if (art == null) dusk else cover.wash
    return background(scheme.background)
        .background(Brush.linearGradient(listOf(a.copy(alpha = if (dark) .48f else .19f),
            b.copy(alpha = if (dark) .34f else .13f), Color.Transparent)))
        .background(Brush.verticalGradient(listOf(Color.Transparent, scheme.background.copy(alpha = .7f))))
}

/** Small glass surfaces use specular edges and a directional tint. */
fun Modifier.facet(shape: Shape, tint: Color, opacity: Float = .12f): Modifier =
    clip(shape)
        .background(Brush.linearGradient(listOf(tint.copy(alpha = opacity),
            tint.copy(alpha = opacity * .42f), Color.White.copy(alpha = opacity * .6f))))
        .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = .28f),
            tint.copy(alpha = .055f), Color.White.copy(alpha = .13f))), shape)

/** The discovery cover on a first launch is drawn at the device's resolution. */
@Composable
fun Horizon(launch: () -> Unit) {
    Box(Modifier.fillMaxWidth().heightIn(min = 260.dp).clickable(onClick = launch)) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            val sun = Offset(w * .66f, h * .38f)
            drawRect(Brush.verticalGradient(listOf(Color(0xff161735), Color(0xff694170),
                Color(0xfffd7966), Color(0xff25182f))))
            drawCircle(Brush.radialGradient(listOf(Color(0xaaffb363), Color.Transparent),sun,h*.47f), h*.47f,sun)
            drawCircle(Brush.verticalGradient(listOf(Color(0xffffefb6),Color(0xffffac68)),h*.15f,h*.57f),h*.205f,sun)
            repeat(4) { layer ->
                val ridge = Path()
                ridge.moveTo(0f,h)
                for (k in 0..160) {
                    val t = k / 160f
                    val wave = kotlin.math.sin(7f*t + layer*1.5f)*.068f +
                        kotlin.math.sin(21f*t+layer)*.025f + kotlin.math.cos(t*56f+layer)*.009f
                    ridge.lineTo(w*t, h*(.46f + .089f*layer + wave + .09f*t))
                }
                ridge.lineTo(w,h)
                ridge.close()
                drawPath(ridge, listOf(Color(0xffbb535f),Color(0xff803953),
                    Color(0xff412540),Color(0xff201931))[layer])
            }
            drawRect(Brush.verticalGradient(listOf(Color.Transparent,Color(0xff211a32)),h*.4f,h))
        }
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 22.dp, vertical = 18.dp)) {
            Text("DISCOVERY", color = Color(0xffffc4ad), fontSize = 11.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
            Text("Find your sound", color = Color.White, fontSize = 33.sp, lineHeight = 37.sp,
                fontWeight = FontWeight.Black, letterSpacing = (-1).sp)
            Spacer(Modifier.height(10.dp))
            Text("Search music    ↗", Modifier.facet(RoundedCornerShape(28.dp),Color.White,.19f)
                .padding(horizontal=16.dp, vertical=10.dp), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
