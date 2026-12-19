package com.music.bitchord.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.sharedui.resources.Res
import com.music.bitchord.sharedui.resources.ic_logo
import com.music.bitchord.ui.icons.BitChordIcons
import com.music.bitchord.ui.player.MeshGradientBackground
import com.music.bitchord.ui.player.WelcomeMeshPalettes
import org.jetbrains.compose.resources.painterResource
import kotlin.math.PI
import kotlin.math.sin

/**
 * wavr welcome (1.11.46): name, then Connect Spotify. No YouTube account
 * page and no background/battery permission ask here — YouTube is only
 * the internal official-video source and is never presented. Animated
 * waves/equalizer in wavr's own black-and-gold theme (Spotishit-style
 * motion, reimplemented; no code copied).
 */
@Composable
fun OnboardingScreen(
    signedIn: Boolean,
    initialName: String,
    onNameChosen: (String) -> Unit,
    onSignIn: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var page by rememberSaveable { mutableIntStateOf(PAGE_NAME) }
    var name by rememberSaveable { mutableStateOf(initialName) }
    val focusManager = LocalFocusManager.current
    BackHandler(enabled = page > PAGE_NAME) { page -= 1 }
    LaunchedEffect(signedIn, page) {
        if (signedIn && page == PAGE_CONNECT) page = PAGE_ALMOST
    }
    Box(
        modifier.fillMaxSize().background(Color.Black)
            .pointerInput(Unit) { detectTapGestures { focusManager.clearFocus() } },
    ) {
        MeshGradientBackground(
            palette = WelcomeMeshPalettes.first(),
            modifier = Modifier.fillMaxSize(),
        )
        // The mesh carries its own light scrim; wavr waves ride on top.
        AnimatedWaves(page)
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.10f),
                    0.55f to Color.Transparent,
                    1f to Color.Black.copy(alpha = 0.55f),
                ),
            ),
        )
        AnimatedContent(
            targetState = page,
            transitionSpec = {
                val forward = targetState > initialState
                val slide = tween<IntOffset>(420)
                (slideInHorizontally(slide) { if (forward) it / 3 else -it / 3 } + fadeIn(tween(320, 100)))
                    .togetherWith(
                        slideOutHorizontally(slide) { if (forward) -it / 3 else it / 3 } + fadeOut(tween(200)),
                    )
            },
            label = "onboardingPage",
            modifier = Modifier.fillMaxSize().systemBarsPadding().imePadding(),
        ) { shown ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier.fillMaxSize().widthIn(max = 520.dp).padding(horizontal = 28.dp),
                ) {
                    when (shown) {
                        PAGE_NAME -> NamePage(
                            name = name,
                            onNameChange = { name = it.take(NAME_LIMIT) },
                            onNext = next@{
                                val chosen = name.trim()
                                if (chosen.isEmpty()) return@next
                                focusManager.clearFocus()
                                onNameChosen(chosen)
                                if (signedIn) onFinish() else page = PAGE_CONNECT
                            },
                        )
                        PAGE_CONNECT -> ConnectPage(
                            onBack = { page = PAGE_NAME },
                            onSignIn = onSignIn,
                            onSkip = { page = PAGE_ALMOST },
                        )
                        PAGE_ALMOST -> AlmostPage(
                            onBack = { page = PAGE_CONNECT },
                            onNext = { page = PAGE_READY },
                        )
                        else -> GettingReadyPage(
                            signedIn = signedIn,
                            onBack = { page = PAGE_ALMOST },
                            onFinish = onFinish,
                        )
                    }
                }
            }
        }
    }
}

/** Layered sine waves + equalizer bars, drifting forever, gold on black. */
@Composable
private fun AnimatedWaves(page: Int) {
    val transition = rememberInfiniteTransition(label = "wavrWaves")
    val phase by transition.animateFloat(
        initialValue = 0f, targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(9_000, easing = LinearEasing), RepeatMode.Restart),
        label = "wavePhase",
    )
    val pulse by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2_600, easing = LinearEasing), RepeatMode.Reverse),
        label = "wavePulse",
    )
    Canvas(Modifier.fillMaxSize()) {
        val gold = Color(0xFFD8C39A)
        val spotify = Color(0xFF1DB954)
        // Soft glow orbs.
        drawCircle(
            brush = Brush.radialGradient(
                listOf(gold.copy(alpha = 0.20f + 0.08f * pulse), Color.Transparent),
                center = Offset(size.width * 0.82f, size.height * 0.10f),
                radius = size.width * 0.75f,
            ),
            radius = size.width * 0.75f,
            center = Offset(size.width * 0.82f, size.height * 0.10f),
        )
        drawCircle(
            brush = Brush.radialGradient(
                listOf((if (page == PAGE_CONNECT) spotify else gold).copy(alpha = 0.14f), Color.Transparent),
                center = Offset(size.width * 0.08f, size.height * 0.42f),
                radius = size.width * 0.65f,
            ),
            radius = size.width * 0.65f,
            center = Offset(size.width * 0.08f, size.height * 0.42f),
        )
        // Three drifting wave lines across the upper half.
        for (layer in 0..2) {
            val baseY = size.height * (0.20f + layer * 0.055f)
            val amp = size.height * (0.028f + layer * 0.010f) * (0.8f + 0.4f * pulse)
            val path = Path()
            var x = 0f
            while (x <= size.width) {
                val y = baseY + amp * sin(phase + layer * 1.3f + x / size.width * (2.2f + layer * 0.7f) * PI.toFloat())
                if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
                x += 14f
            }
            drawPath(
                path,
                color = gold.copy(alpha = 0.34f - layer * 0.09f),
                style = Stroke(width = 3.2f - layer * 0.7f),
            )
        }
        // Equalizer bars along the lower third.
        val bars = 28
        val barW = size.width / (bars * 1.9f)
        for (i in 0 until bars) {
            val h = size.height * 0.05f *
                (0.35f + 0.65f * kotlin.math.abs(sin(phase * 1.7f + i * 0.55f)))
            val left = size.width * 0.06f + i * (size.width * 0.88f / bars)
            val top = size.height * 0.66f - h
            drawRoundRect(
                color = (if (page == PAGE_CONNECT && i % 5 == 0) spotify else gold)
                    .copy(alpha = 0.20f),
                topLeft = Offset(left, top),
                size = androidx.compose.ui.geometry.Size(barW, h),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(barW / 2f, barW / 2f),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.NamePage(name: String, onNameChange: (String) -> Unit, onNext: () -> Unit) {
    val keyboardUp = WindowInsets.isImeVisible
    if (!keyboardUp) {
        Spacer(Modifier.height(56.dp))
        Image(
            painter = painterResource(Res.drawable.ic_logo),
            contentDescription = null,
            modifier = Modifier.size(width = 46.dp, height = 30.dp),
        )
    }
    Spacer(Modifier.height(24.dp))
    Title("Millions of songs,\nstream on wavr")
    Spacer(Modifier.weight(1f))
    Text(
        text = "What should we call you?",
        style = MaterialTheme.typography.titleMedium,
        fontSize = 17.sp,
        color = Color.White.copy(alpha = 0.78f),
        modifier = Modifier.padding(start = 4.dp),
    )
    Spacer(Modifier.height(12.dp))
    NameField(value = name, onValueChange = onNameChange, onDone = onNext)
    Spacer(Modifier.height(10.dp))
    Text(
        text = "Friends see this when you Listen Together. You can change it later in Settings.",
        style = MaterialTheme.typography.bodyMedium,
        color = Color.White.copy(alpha = 0.55f),
        modifier = Modifier.padding(horizontal = 4.dp),
    )
    Spacer(Modifier.height(28.dp))
    PillButton(label = "Next", onClick = onNext, enabled = name.isNotBlank(), primary = true)
    Spacer(Modifier.height(16.dp))
}

@Composable
private fun ColumnScope.ConnectPage(onBack: () -> Unit, onSignIn: () -> Unit, onSkip: () -> Unit) {
    Spacer(Modifier.height(16.dp))
    BackButton(onBack)
    Spacer(Modifier.height(20.dp))
    Title("Connect your\nSpotify account")
    Spacer(Modifier.height(14.dp))
    Text(
        text = "Your playlists, Liked Songs, recently played, new releases and " +
            "trending — all in wavr, in lossless where it counts. Sign in once; " +
            "wavr keeps you signed in.",
        style = MaterialTheme.typography.bodyLarge,
        fontSize = 17.sp,
        lineHeight = 23.sp,
        color = Color.White.copy(alpha = 0.72f),
    )
    Spacer(Modifier.height(28.dp))
    // Every method is Spotify's own page in the existing login WebView:
    // email+password, email code, Google, Apple/Facebook where offered,
    // and sign-up all live there. wavr never sees the password.
    PillButton(label = "Continue with email & password", onClick = onSignIn, primary = true)
    Spacer(Modifier.height(12.dp))
    PillButton(label = "Email me a sign-in code", onClick = onSignIn, primary = false)
    Spacer(Modifier.height(12.dp))
    PillButton(label = "Sign in with Google", onClick = onSignIn, primary = false)
    Spacer(Modifier.height(12.dp))
    PillButton(label = "More ways to sign in", onClick = onSignIn, primary = false)
    Spacer(Modifier.height(18.dp))
    Text(
        text = "New to Spotify? Sign up on the next screen — it takes a minute.",
        style = MaterialTheme.typography.bodyMedium,
        color = Color.White.copy(alpha = 0.6f),
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.weight(1f))
    PillButton(label = "Skip the waits — add later", onClick = onSkip, primary = false)
    Spacer(Modifier.height(16.dp))
}

@Composable
private fun Title(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.displayLarge.copy(
            fontSize = 40.sp, lineHeight = 44.sp, letterSpacing = (-1.2).sp,
        ),
        color = Color.White,
    )
}

@Composable
private fun NameField(value: String, onValueChange: (String) -> Unit, onDone: () -> Unit) {
    val style = MaterialTheme.typography.displayLarge.copy(
        fontSize = 26.sp, lineHeight = 30.sp, letterSpacing = (-0.6).sp, color = Color.White,
    )
    Box(
        Modifier.fillMaxWidth().height(64.dp).clip(CircleShape)
            .background(Color.White.copy(alpha = 0.14f)).padding(horizontal = 24.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) {
            Text(
                text = "Your name", style = style,
                color = Color.White.copy(alpha = 0.38f), maxLines = 1,
            )
        }
        BasicTextField(
            value = value, onValueChange = onValueChange, singleLine = true,
            textStyle = style, cursorBrush = SolidColor(Color.White),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
                autoCorrectEnabled = false, imeAction = ImeAction.Next,
            ),
            keyboardActions = KeyboardActions(onNext = { onDone() }),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun PillButton(
    label: String, onClick: () -> Unit, primary: Boolean, enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, spring(stiffness = 900f), label = "pillScale")
    val alpha by animateFloatAsState(if (enabled) 1f else 0.4f, tween(180), label = "pillAlpha")
    Row(
        Modifier.fillMaxWidth().height(56.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale; this.alpha = alpha }
            .clip(CircleShape)
            .background(if (primary) Color.White else Color.White.copy(alpha = 0.16f))
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label, style = MaterialTheme.typography.titleMedium, fontSize = 17.sp,
            fontWeight = FontWeight.W700,
            color = if (primary) Color.Black else Color.White,
            textAlign = TextAlign.Center, maxLines = 1,
        )
    }
}

@Composable
private fun BackButton(onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape)
            .background(Color.White.copy(alpha = 0.16f)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = BitChordIcons.ChevronRight,
            contentDescription = "Back", tint = Color.White,
            modifier = Modifier.size(18.dp).graphicsLayer { scaleX = -1f },
        )
    }
}

private const val PAGE_NAME = 0
private const val PAGE_CONNECT = 1
private const val PAGE_ALMOST = 2
private const val PAGE_READY = 3
private const val NAME_LIMIT = 40


@Composable
private fun ColumnScope.AlmostPage(onBack: () -> Unit, onNext: () -> Unit) {
    var notifications by rememberSaveable { mutableStateOf(true) }
    var backgroundPlay by rememberSaveable { mutableStateOf(true) }
    var musicFiles by rememberSaveable { mutableStateOf(false) }
    Spacer(Modifier.height(16.dp)); BackButton(onBack); Spacer(Modifier.height(20.dp))
    Title("Almost there")
    Spacer(Modifier.height(14.dp))
    Text("Optional, change anytime in Settings. No system popup now.",
        style = MaterialTheme.typography.bodyLarge, color = Color.White.copy(alpha = 0.72f))
    Spacer(Modifier.height(28.dp))
    ToggleRow("Notifications", "New releases and downloads", notifications) { notifications = it }
    ToggleRow("Background play", "Keep music playing with screen off", backgroundPlay) { backgroundPlay = it }
    ToggleRow("Music files on this device", "Show local songs in your library", musicFiles) { musicFiles = it }
    Spacer(Modifier.weight(1f))
    PillButton(label = "Continue", onClick = onNext, primary = true)
    Spacer(Modifier.height(16.dp))
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.6f))
        }
        Switch(checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = Color(0xFFD8C39A)))
    }
}

@Composable
private fun ColumnScope.GettingReadyPage(signedIn: Boolean, onBack: () -> Unit, onFinish: () -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    val sources = listOf(
        "Spotify library" to if (signedIn) "Ready" else "Add account anytime",
        "FLAC Bridge Multi" to "Add a bridge in Sources",
        "Qobuz" to "Verifies when turned on",
        "Tidal" to "Verifies when turned on",
        "Monochrome" to "Ready",
        "Lossless play order" to "Ready",
        "Official video" to "Ready",
        "Your library" to "Ready",
    )
    LaunchedEffect(Unit) {
        while (step < sources.size) { kotlinx.coroutines.delay(260); step += 1 }
    }
    Spacer(Modifier.height(16.dp)); BackButton(onBack); Spacer(Modifier.height(20.dp))
    Title("Getting things\nready")
    Spacer(Modifier.height(14.dp))
    Text("Lossless sources, in play order. Nothing fake installs — " +
        "a source that needs setup says so, and works once you add it in Sources.",
        style = MaterialTheme.typography.bodyLarge, color = Color.White.copy(alpha = 0.72f))
    Spacer(Modifier.height(24.dp))
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        sources.forEachIndexed { i, (name, state) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (i < step) "✓" else "…", color = Color(0xFFD8C39A), fontSize = 18.sp,
                    modifier = Modifier.width(32.dp))
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.titleMedium, color = Color.White)
                    Text(state, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.6f))
                }
            }
        }
    }
    PillButton(label = "Start listening", onClick = onFinish, primary = true, enabled = step >= sources.size)
    Spacer(Modifier.height(16.dp))
}

/** Crazy wavr-style login header: animated waves, gold wordmark, Spotify line. */
@Composable
fun WavrLoginHeader(onClose: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(150.dp).background(Color.Black)) {
        AnimatedWaves(PAGE_CONNECT)
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 20.dp, vertical = 10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "wavr",
                    style = MaterialTheme.typography.displayLarge.copy(
                        fontSize = 34.sp, lineHeight = 36.sp, letterSpacing = (-1).sp,
                    ),
                    color = Color(0xFFD8C39A),
                    modifier = Modifier.weight(1f),
                )
                Box(
                    Modifier.size(40.dp).clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.16f)).clickable(onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = "✕", color = Color.White, fontSize = 16.sp)
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Sign in with Spotify",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.W700,
                color = Color.White,
            )
            Text(
                text = "Once only — wavr keeps you signed in. Lossless, official video, your library.",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.72f),
            )
        }
    }
}
