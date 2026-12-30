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
    return clip(shape)
        .background(colors.surfaceVariant.copy(alpha = .64f))
        .background(Brush.linearGradient(listOf(Color.White.copy(alpha = .085f), Color.Transparent, colors.primary.copy(alpha = .045f))))
        .border(1.dp, Brush.verticalGradient(listOf(colors.onSurface.copy(alpha = .18f), colors.onSurface.copy(alpha = .055f))), shape)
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
