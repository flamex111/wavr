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

    Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - part(.84f, 1f) }, contentAlignment = Alignment.Center) {
        CinematicBackdrop(glow = { 0.45f + 0.55f * part(.0f, .52f) })
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            ChromeLogo(
                Modifier.width(210.dp).graphicsLayer {
                    val s = 0.94f + 0.06f * part(.04f, .56f)
                    scaleX = s
                    scaleY = s
                },
                reveal = { part(.06f, .48f) },
                sweep = { part(.44f, .78f) },
                trace = { 0f },
            )
            Spacer(Modifier.height(18.dp))
            Text(
                "wavr",
                color = Color(0xFFF4F7FB),
                fontSize = 30.sp,
                letterSpacing = (-0.8).sp,
                fontFamily = SFProDisplay,
                fontWeight = FontWeight.W700,
                modifier = Modifier.graphicsLayer {
                    alpha = part(.34f, .66f)
                    translationY = (1f - part(.34f, .66f)) * 10.dp.toPx()
                },
            )
        }
    }
}
