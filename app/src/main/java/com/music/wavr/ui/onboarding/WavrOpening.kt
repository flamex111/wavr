package com.music.wavr.ui.onboarding

import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.wavr.data.settings.AppSettings
import com.music.wavr.ui.theme.SFProDisplay

/** Darkness, a spotlight, a beam that unveils the W, a chrome sweep, the wordmark. */
@Composable
fun WavrOpening(onFinished: () -> Unit) {
    val finish by rememberUpdatedState(onFinished)
    val haptic = LocalHapticFeedback.current
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (!AppSettings.reduceAnimation.value) t.animateTo(1f, tween(1550, easing = LinearEasing))
        finish()
    }
    val lit by remember { derivedStateOf { t.value > .55f } }
    LaunchedEffect(lit) { if (lit) haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
    fun part(a: Float, b: Float) = FastOutSlowInEasing.transform(((t.value - a) / (b - a)).coerceIn(0f, 1f))

    Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - part(.86f, 1f) }, contentAlignment = Alignment.Center) {
        CinematicBackdrop(glow = { part(.04f, .62f) })
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            ChromeLogo(Modifier.width(230.dp), reveal = { part(.10f, .52f) },
                sweep = { part(.50f, .82f) }, trace = { part(.08f, .55f) })
            Spacer(Modifier.height(24.dp))
            Text("WAVR", color = Color(0xFFF2F0E8), fontSize = 19.sp, letterSpacing = 14.sp,
                fontFamily = SFProDisplay, fontWeight = FontWeight.W600,
                modifier = Modifier.graphicsLayer {
                    alpha = part(.52f, .76f)
                    translationY = (1f - alpha) * 8.dp.toPx()
                })
        }
    }
}
