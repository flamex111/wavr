package com.music.bitchord.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.music.bitchord.R
import com.music.bitchord.data.spotify.SpotifyCatalog
import com.music.bitchord.ui.theme.SFProDisplay
import com.music.bitchord.ui.icons.BitChordIcons
import com.music.bitchord.ui.player.MeshGradientBackground
import com.music.bitchord.ui.player.WelcomeMeshPalettes
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// wavr's own black-and-gold theme, unchanged.
private val Gold = Color(0xFFD8C39A)
private val GoldDeep = Color(0xFFB08D57)
private val Champagne = Color(0xFFF1E3C2)
private val Bronze = Color(0xFF6E5636)

/**
 * wavr welcome (1.11.47): Connect Spotify -> Almost there -> Getting ready.
 * No name page — the name comes from the Spotify account. No background /
 * battery permission popup here. The real wavr badge (bundled
 * res/drawable-nodpi/wavr_badge.png) sits in a gold ring with album cards
 * slowly orbiting it; sign-in itself is Spotify's own page in the existing
 * persistent login WebView, so it happens once.
 */
@Composable
fun OnboardingScreen(
    signedIn: Boolean,
    onSignIn: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var page by rememberSaveable { mutableIntStateOf(PAGE_CONNECT) }
    // Advance past Connect once when a session exists (returning user, or
    // just signed in) — but never bounce the user forward again if they
    // deliberately step back to look at the Connect page.
    var autoAdvanced by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = page > PAGE_CONNECT) { page -= 1 }
    LaunchedEffect(signedIn, page) {
        if (signedIn && page == PAGE_CONNECT && !autoAdvanced) {
            autoAdvanced = true
            page = PAGE_ALMOST
        }
    }
    Box(modifier.fillMaxSize().background(Color.Black)) {
        MeshGradientBackground(
            palette = WelcomeMeshPalettes.first(),
            modifier = Modifier.fillMaxSize(),
        )
        // The mesh carries its own light scrim; album cards ride on top.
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
                val slide = tween<IntOffset>(480)
                (slideInHorizontally(slide) { if (forward) it / 3 else -it / 3 } + fadeIn(tween(360, 120)))
                    .togetherWith(
                        slideOutHorizontally(slide) { if (forward) -it / 3 else it / 3 } + fadeOut(tween(220)),
                    )
            },
            label = "onboardingPage",
            modifier = Modifier.fillMaxSize().systemBarsPadding(),
        ) { shown ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier.fillMaxSize().widthIn(max = 520.dp).padding(horizontal = 28.dp),
                ) {
                    when (shown) {
                        PAGE_CONNECT -> ConnectPage(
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

/** The real wavr badge in a gold ring, glow breathing softly behind it. */
@Composable
private fun WavrBadge(size: androidx.compose.ui.unit.Dp, glowPulse: Float = 0f) {
    Box(contentAlignment = Alignment.Center) {
        if (glowPulse > 0f) {
            Box(
                Modifier.size(size * (1.55f + 0.18f * glowPulse)).clip(CircleShape).background(
                    Brush.radialGradient(
                        listOf(Gold.copy(alpha = 0.30f + 0.12f * glowPulse), Color.Transparent),
                    ),
                ),
            )
        }
        Image(
            painter = painterResource(R.drawable.wavr_badge),
            contentDescription = "wavr",
            modifier = Modifier.size(size).clip(CircleShape).border(
                width = 1.5.dp,
                brush = Brush.linearGradient(listOf(Champagne, GoldDeep, Gold)),
                shape = CircleShape,
            ),
        )
    }
}

/**
 * Album-card placeholders in gold gradients orbiting the badge on a slow
 * ellipse, nearer cards larger and brighter — parallax, not moving lines.
 */
@Composable
private fun AlbumOrbit() {
    val transition = rememberInfiniteTransition(label = "albumOrbit")
    val angle by transition.animateFloat(
        initialValue = 0f, targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(52_000, easing = LinearEasing), RepeatMode.Restart),
        label = "orbitAngle",
    )
    val pulse by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3_400, easing = LinearEasing), RepeatMode.Reverse),
        label = "badgeGlow",
    )
    // Real song album art orbiting: Spotify new releases first, then
    // trending/featured playlist covers. Pre-login Spotify may refuse;
    // then cards stay gold-gradient with the badge fallback (never fake art).
    var artUrls by remember { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(Unit) {
        artUrls = runCatching {
            val albums = runCatching { SpotifyCatalog.newReleases(12) }.getOrDefault(emptyList())
                .mapNotNull { it.imageUrl }
            val playlists = runCatching { SpotifyCatalog.featuredPlaylists(12) }.getOrDefault(emptyList())
                .mapNotNull { it.imageUrl }
            (albums + playlists).distinct().take(6)
        }.getOrDefault(emptyList())
    }
    val cardGradients = listOf(
        listOf(Champagne, GoldDeep), listOf(Gold, Bronze), listOf(Color(0xFF2A2118), GoldDeep),
        listOf(GoldDeep, Color(0xFF3A2C1A)), listOf(Champagne, Bronze), listOf(Bronze, Color(0xFF171208)),
    )
    Box(Modifier.fillMaxWidth().height(252.dp), contentAlignment = Alignment.Center) {
        // Faint orbit ring the cards travel on.
        Box(
            Modifier.size(width = 252.dp, height = 176.dp).clip(CircleShape)
                .border(1.dp, Gold.copy(alpha = 0.14f), CircleShape),
        )
        cardGradients.forEachIndexed { i, colors ->
            val a = angle + i * (2 * PI / cardGradients.size).toFloat()
            val depth = (sin(a) + 1f) / 2f // 0 far side, 1 near side
            val cardSize = 52f + 16f * depth
            AlbumCard(
                colors = colors,
                imageUrl = artUrls.getOrNull(i),
                modifier = Modifier
                    .offset(x = (cos(a) * 126f).dp, y = (sin(a) * 88f).dp)
                    .size(cardSize.dp)
                    .graphicsLayer {
                        alpha = 0.45f + 0.55f * depth
                        rotationZ = -7f + 14f * depth
                    },
            )
        }
        WavrBadge(size = 132.dp, glowPulse = pulse)
    }
}

/** One gold-gradient album placeholder: vinyl disc, track lines. */
@Composable
private fun AlbumCard(colors: List<Color>, modifier: Modifier = Modifier, imageUrl: String? = null) {
    Box(
        modifier.clip(RoundedCornerShape(14.dp))
            .background(Brush.linearGradient(colors))
            .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(14.dp)),
    ) {
        if (!imageUrl.isNullOrBlank()) {
            AsyncImage(
                model = imageUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            return@Box
        }
        Box(Modifier.fillMaxSize().padding(9.dp)) {
        Box(
            Modifier.size(22.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.72f))
                .border(1.dp, Gold.copy(alpha = 0.55f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(Gold))
        }
        Column(
            Modifier.align(Alignment.BottomStart),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(Modifier.width(30.dp).height(3.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)))
            Box(Modifier.width(20.dp).height(3.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.30f)))
        }
        }
    }
}

@Composable
private fun ColumnScope.ConnectPage(onSignIn: () -> Unit, onSkip: () -> Unit) {
    Spacer(Modifier.height(14.dp))
    TopBar(page = PAGE_CONNECT, onBack = null)
    Column(
        Modifier.weight(1f).verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AlbumOrbit()
        Title("Millions of songs,\none sign-in.", centered = true)
        Spacer(Modifier.height(14.dp))
        Text(
            text = "Connect Spotify — your playlists, Liked Songs, new releases " +
                "and trending, in wavr and lossless where it counts. Sign in " +
                "once; wavr keeps you signed in, and your name comes from " +
                "your Spotify account.",
            style = MaterialTheme.typography.bodyLarge,
            fontSize = 16.sp, lineHeight = 22.sp,
            color = Color.White.copy(alpha = 0.72f),
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(28.dp))
        // Every method is Spotify's own page in the existing login WebView:
        // email+password, email code, Google, Apple/Facebook where offered,
        // and sign-up all live there. wavr never sees the password.
        PillButton("Continue with email & password", onSignIn, primary = true, monogram = "@")
        Spacer(Modifier.height(12.dp))
        PillButton("Email me a sign-in code", onSignIn, primary = false, monogram = "123")
        Spacer(Modifier.height(12.dp))
        PillButton("Sign in with Google", onSignIn, primary = false, monogram = "G")
        Spacer(Modifier.height(12.dp))
        PillButton("More ways to sign in", onSignIn, primary = false, monogram = "···")
        Spacer(Modifier.height(18.dp))
        Text(
            text = "New to Spotify? Sign up on the next screen — it takes a minute.",
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.55f),
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
    }
    Text(
        text = "Skip — add Spotify later",
        style = MaterialTheme.typography.titleMedium,
        fontSize = 16.sp, fontWeight = FontWeight.W600,
        color = Color.White.copy(alpha = 0.65f),
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().clip(CircleShape)
            .clickable(onClick = onSkip).padding(vertical = 14.dp),
    )
    Spacer(Modifier.height(10.dp))
}

@Composable
private fun ColumnScope.AlmostPage(onBack: () -> Unit, onNext: () -> Unit) {
    var notifications by rememberSaveable { mutableStateOf(true) }
    var backgroundPlay by rememberSaveable { mutableStateOf(true) }
    var musicFiles by rememberSaveable { mutableStateOf(false) }
    Spacer(Modifier.height(14.dp))
    TopBar(page = PAGE_ALMOST, onBack = onBack)
    Spacer(Modifier.height(28.dp))
    Title("Almost there")
    Spacer(Modifier.height(14.dp))
    Text(
        text = "Optional, and changeable anytime in Settings. No system " +
            "popup now — wavr asks only when a feature actually needs it.",
        style = MaterialTheme.typography.bodyLarge, fontSize = 16.sp, lineHeight = 22.sp,
        color = Color.White.copy(alpha = 0.72f),
    )
    Spacer(Modifier.height(28.dp))
    ToggleRow("Notifications", "New releases and downloads", notifications) { notifications = it }
    Spacer(Modifier.height(12.dp))
    ToggleRow("Background play", "Keep music playing with the screen off", backgroundPlay) { backgroundPlay = it }
    Spacer(Modifier.height(12.dp))
    ToggleRow("Music files on this device", "Show local songs in your library", musicFiles) { musicFiles = it }
    Spacer(Modifier.weight(1f))
    PillButton(label = "Continue", onClick = onNext, primary = true)
    Spacer(Modifier.height(16.dp))
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .border(1.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(20.dp))
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White)
            Spacer(Modifier.height(2.dp))
            Text(
                subtitle, style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.58f),
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.Black, checkedTrackColor = Gold,
                checkedBorderColor = Color.Transparent,
                uncheckedThumbColor = Color.White.copy(alpha = 0.75f),
                uncheckedTrackColor = Color.White.copy(alpha = 0.16f),
                uncheckedBorderColor = Color.Transparent,
            ),
        )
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
        while (step < sources.size) { kotlinx.coroutines.delay(300); step += 1 }
    }
    val progress by animateFloatAsState(
        targetValue = step.toFloat() / sources.size, animationSpec = tween(420), label = "readyProgress",
    )
    Spacer(Modifier.height(14.dp))
    TopBar(page = PAGE_READY, onBack = onBack)
    Spacer(Modifier.height(28.dp))
    Title("Getting things\nready")
    Spacer(Modifier.height(14.dp))
    Text(
        text = "Lossless sources, in play order. Nothing fake installs — a " +
            "source that needs setup says so, and works once you add it in Sources.",
        style = MaterialTheme.typography.bodyLarge, fontSize = 16.sp, lineHeight = 22.sp,
        color = Color.White.copy(alpha = 0.72f),
    )
    Spacer(Modifier.height(24.dp))
    Box(
        Modifier.fillMaxWidth().height(4.dp).clip(CircleShape)
            .background(Color.White.copy(alpha = 0.12f)),
    ) {
        Box(
            Modifier.fillMaxWidth(progress).height(4.dp).clip(CircleShape)
                .background(Brush.horizontalGradient(listOf(GoldDeep, Champagne))),
        )
    }
    Spacer(Modifier.height(20.dp))
    Column(
        Modifier.weight(1f).verticalScroll(rememberScrollState())
            .clip(RoundedCornerShape(24.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .border(1.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(24.dp))
            .padding(horizontal = 18.dp, vertical = 8.dp),
    ) {
        sources.forEachIndexed { i, (name, state) ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TickCircle(done = i < step)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.titleMedium, color = Color.White)
                    Text(
                        state, style = MaterialTheme.typography.bodyMedium,
                        color = if (state == "Ready") Gold.copy(alpha = 0.9f)
                        else Color.White.copy(alpha = 0.55f),
                    )
                }
            }
            if (i < sources.lastIndex) {
                Box(
                    Modifier.fillMaxWidth().height(1.dp)
                        .background(Color.White.copy(alpha = 0.07f)),
                )
            }
        }
    }
    Spacer(Modifier.height(20.dp))
    PillButton(
        label = if (step >= sources.size) "Start listening" else "Getting ready…",
        onClick = onFinish, primary = true, enabled = step >= sources.size,
    )
    Spacer(Modifier.height(16.dp))
}

/** Gold ring that fills with a drawn tick as each source settles. */
@Composable
private fun TickCircle(done: Boolean) {
    val tick by animateFloatAsState(if (done) 1f else 0f, tween(380), label = "tickDraw")
    Box(
        Modifier.size(28.dp).clip(CircleShape)
            .background(if (done) Gold.copy(alpha = 0.16f) else Color.Transparent)
            .border(1.dp, if (done) Gold else Color.White.copy(alpha = 0.28f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (done) {
            Canvas(Modifier.size(14.dp)) {
                val path = Path().apply {
                    moveTo(size.width * 0.12f, size.height * 0.55f)
                    lineTo(size.width * 0.40f, size.height * 0.82f)
                    lineTo(size.width * 0.88f, size.height * 0.20f)
                }
                drawPath(
                    path, color = Gold,
                    style = Stroke(width = 2.4f, cap = StrokeCap.Round),
                    alpha = tick,
                )
            }
        } else {
            Box(Modifier.size(5.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.35f)))
        }
    }
}

/** Badge + wordmark (or back) on the left, step dots on the right. */
@Composable
private fun TopBar(page: Int, onBack: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            BackButton(onBack)
        } else {
            WavrBadge(size = 38.dp)
            Spacer(Modifier.width(10.dp))
            Text(
                text = "wavr",
                style = MaterialTheme.typography.titleLarge.copy(
                    fontFamily = SFProDisplay, fontStyle = FontStyle.Italic, letterSpacing = (-0.4).sp,
                ),
                fontWeight = FontWeight.W600, color = Gold,
            )
        }
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            repeat(3) { i ->
                val width by animateDpAsState(if (i == page) 22.dp else 7.dp, tween(360), label = "stepDot")
                Box(
                    Modifier.width(width).height(7.dp).clip(CircleShape)
                        .background(if (i == page) Gold else Color.White.copy(alpha = 0.25f)),
                )
            }
        }
    }
}

@Composable
private fun Title(text: String, centered: Boolean = false) {
    Text(
        text = text,
        style = MaterialTheme.typography.displayLarge.copy(
            fontFamily = SFProDisplay, fontSize = 40.sp, lineHeight = 44.sp, letterSpacing = (-1.2).sp,
        ),
        color = Color.White,
        textAlign = if (centered) TextAlign.Center else TextAlign.Start,
    )
}

@Composable
private fun PillButton(
    label: String,
    onClick: () -> Unit,
    primary: Boolean,
    enabled: Boolean = true,
    monogram: String? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, spring(stiffness = 900f), label = "pillScale")
    val alpha by animateFloatAsState(if (enabled) 1f else 0.45f, tween(180), label = "pillAlpha")
    Box(
        Modifier.fillMaxWidth().height(56.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale; this.alpha = alpha }
            .clip(CircleShape)
            .background(
                if (primary) Brush.horizontalGradient(listOf(Champagne, Gold, GoldDeep))
                else Brush.horizontalGradient(
                    listOf(Color.White.copy(alpha = 0.09f), Color.White.copy(alpha = 0.05f)),
                ),
            )
            .border(
                1.dp,
                if (primary) Color.Transparent else Gold.copy(alpha = 0.24f),
                CircleShape,
            )
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (monogram != null) {
            Box(
                Modifier.align(Alignment.CenterStart).padding(start = 11.dp)
                    .size(34.dp).clip(CircleShape)
                    .border(
                        1.dp,
                        if (primary) Color.Black.copy(alpha = 0.35f) else Gold.copy(alpha = 0.4f),
                        CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = monogram, fontSize = 13.sp, fontWeight = FontWeight.W700,
                    color = if (primary) Color.Black else Gold,
                )
            }
        }
        Text(
            text = label, style = MaterialTheme.typography.titleMedium, fontSize = 16.sp,
            fontWeight = FontWeight.W700,
            color = if (primary) Color.Black else Color.White,
            textAlign = TextAlign.Center, maxLines = 1,
            modifier = Modifier.padding(horizontal = 52.dp),
        )
    }
}

@Composable
private fun BackButton(onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape)
            .background(Color.White.copy(alpha = 0.10f))
            .border(1.dp, Gold.copy(alpha = 0.22f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = BitChordIcons.ChevronRight,
            contentDescription = "Back", tint = Color.White,
            modifier = Modifier.size(18.dp).graphicsLayer { scaleX = -1f },
        )
    }
}

private const val PAGE_CONNECT = 0
private const val PAGE_ALMOST = 1
private const val PAGE_READY = 2

/**
 * Login header above Spotify's own page: real badge, gold wordmark, and the
 * sign-in-once promise. The WebView below it is the existing persistent one.
 */
@Composable
fun WavrLoginHeader(onClose: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(Color.Black)
            .systemBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            WavrBadge(size = 48.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "wavr",
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontFamily = SFProDisplay, fontStyle = FontStyle.Italic, letterSpacing = (-0.5).sp,
                    ),
                    fontWeight = FontWeight.W600, color = Gold,
                )
                Text(
                    text = "Sign in with Spotify",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.W700, color = Color.White,
                )
            }
            Box(
                Modifier.size(40.dp).clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.10f))
                    .border(1.dp, Gold.copy(alpha = 0.22f), CircleShape)
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = "✕", color = Color.White, fontSize = 15.sp)
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Once only — wavr keeps you signed in. Lossless, official video, your library.",
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.68f),
        )
        Spacer(Modifier.height(14.dp))
        Box(
            Modifier.fillMaxWidth().height(1.dp).background(
                Brush.horizontalGradient(
                    listOf(Color.Transparent, Gold.copy(alpha = 0.55f), Color.Transparent),
                ),
            ),
        )
    }
}
