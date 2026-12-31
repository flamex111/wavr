package com.music.wavr.ui.onboarding

import androidx.activity.compose.BackHandler
import com.music.wavr.sharedui.resources.spotify_logo
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import com.music.wavr.data.settings.AppSettings
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import kotlin.math.sin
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
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import com.music.wavr.R
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.wavr.data.sources.SourceKind
import com.music.wavr.data.sources.SourceRegistry
import com.music.wavr.data.sources.lossless.LosslessProvider
import com.music.wavr.data.spotify.SpotifyCatalog
import com.music.wavr.ui.icons.WavrIcons
import com.music.wavr.ui.theme.SFProDisplay

// wavr's black-silver-ice theme (1.11.76), the opening animation's colours:
// Silver ink on a midnight base.
private val Silver = Color(0xFFC9D6E2)
private val SilverDeep = Color(0xFF8FA5B8)
private val Frost = Color(0xFFEEF3F8)
private val Slate = Color(0xFF46586A)
private val Ink = Color(0xFF030303)

@Composable
fun OnboardingScreen(
    signedIn: Boolean,
    onSignIn: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var page by rememberSaveable { mutableIntStateOf(PAGE_CONNECT) }
    // The controls arrive during the first wave, independently of the connection.
    var introDone by remember { mutableStateOf(false) }
    var outro by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(100); introDone = true }
    LaunchedEffect(outro) {
        if (outro) { kotlinx.coroutines.delay(380); onFinish() }
    }
    val sheetIn by animateFloatAsState(
        targetValue = if (introDone && !outro) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.88f, stiffness = 260f), label = "sheetIn",
    )
    BackHandler(enabled = page > PAGE_CONNECT) { page -= 1 }


    Box(modifier.fillMaxSize().background(Ink)) {
        CinematicBackdrop()
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            // Animated silver mark + crisp SF Pro wavr wordmark.
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                WavrWave(page = page, outro = outro)
            }
            // Seamless frosted obsidian bottom sheet (no harsh outer line or glowing dash).
            Box(
                Modifier.fillMaxWidth().fillMaxHeight(if (page == PAGE_CONNECT && !signedIn) .46f else .56f)
                    .graphicsLayer {
                        translationY = (1f - sheetIn) * 72.dp.toPx()
                        alpha = sheetIn.coerceIn(0f, 1f)
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .clip(RoundedCornerShape(36.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color(0xCC121923),
                                Color(0xE6090C11),
                                Color(0xF007090D),
                            ),
                        ),
                    )
                    .border(
                        0.6.dp,
                        Brush.verticalGradient(
                            listOf(
                                Color(0x28F2F5FA),
                                Color(0x08FFFFFF),
                                Color.Transparent,
                            ),
                        ),
                        RoundedCornerShape(36.dp),
                    ),
            ) {
                AnimatedContent(
                    targetState = page,
                    transitionSpec = {
                        val forward = targetState > initialState
                        val slide = tween<IntOffset>(420, easing = FastOutSlowInEasing)
                        (slideInHorizontally(slide) { if (forward) it / 4 else -it / 4 } +
                            fadeIn(tween(320, 80)))
                            .togetherWith(
                                slideOutHorizontally(slide) { if (forward) -it / 4 else it / 4 } +
                                    fadeOut(tween(180)),
                            )
                    },
                    label = "onboardingPage",
                    modifier = Modifier.fillMaxSize(),
                ) { shown ->
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        Column(
                            Modifier.fillMaxSize().widthIn(max = 520.dp)
                                .padding(horizontal = 26.dp),
                        ) {
                            when (shown) {
                                PAGE_CONNECT -> ConnectPage(
                                    signedIn = signedIn,
                                    onSignIn = onSignIn,
                                    onContinue = { page = PAGE_ALMOST },
                                    onSkip = { page = PAGE_ALMOST },
                                )
                                PAGE_ALMOST -> AlmostPage(
                                    onBack = { page = PAGE_CONNECT },
                                    onNext = { page = PAGE_READY },
                                )
                                else -> Unit
                            }
                        }
                    }
                }
            }
        }
        // Subtle step indicator only once past the initial sign-in screen.
        if (introDone && !outro && page == PAGE_ALMOST) {
            Row(
                modifier = Modifier.align(Alignment.TopCenter)
                    .systemBarsPadding().padding(top = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(3) { scene ->
                    val active = scene == page
                    val markWidth by animateDpAsState(
                        targetValue = if (active) 24.dp else 6.dp,
                        animationSpec = tween(360, easing = FastOutSlowInEasing),
                        label = "sceneMark",
                    )
                    Box(
                        Modifier.size(width = markWidth, height = 3.dp)
                            .clip(CircleShape)
                            .background(
                                if (active) {
                                    Brush.horizontalGradient(listOf(Frost, SilverDeep))
                                } else {
                                    Brush.horizontalGradient(
                                        listOf(
                                            Color.White.copy(alpha = 0.24f),
                                            Color.White.copy(alpha = 0.24f),
                                        ),
                                    )
                                },
                            ),
                    )
                }
            }
        }
        if (page == PAGE_READY) {
            ReadyScreen(signedIn, onBack = { page = PAGE_ALMOST }, onFinish = { outro = true })
        }
        if (outro) {
            Text(
                text = "spotify  ·  lossless  ·  yours",
                fontFamily = SFProDisplay, fontSize = 12.sp,
                fontWeight = FontWeight.W600, letterSpacing = 1.6.sp,
                color = Silver.copy(alpha = 0.85f),
                modifier = Modifier.align(Alignment.Center).offset(y = 148.dp),
            )
        }
    }
}

/** The chrome emblem with crisp SF Pro Display wavr wordmark. */
@Composable
internal fun WavrWave(page: Int = 0, outro: Boolean = false) {
    val t by loop(5200)
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        ChromeLogo(
            Modifier.fillMaxWidth(.46f).widthIn(max = 220.dp).rise(0),
            sweep = { ((t * 1.9f) - 0.15f).coerceIn(0f, 1f) },
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = "wavr",
            fontFamily = SFProDisplay,
            fontSize = 30.sp,
            fontWeight = FontWeight.W700,
            letterSpacing = (-0.8).sp,
            color = Color(0xFFF4F7FB),
            modifier = Modifier.rise(90),
        )
    }
}

/** Fades and lifts an element in after [delayMs], so the login builds top to bottom. */
@Composable
private fun Modifier.rise(delayMs: Int): Modifier {
    val reduced by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val p = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) { p.animateTo(1f, tween(520, delayMs, FastOutSlowInEasing)) }
    return graphicsLayer {
        alpha = p.value
        translationY = (1f - p.value) * 24.dp.toPx()
    }
}

@Composable
private fun ColumnScope.ConnectPage(
    signedIn: Boolean,
    onSignIn: () -> Unit,
    onContinue: () -> Unit,
    onSkip: () -> Unit,
) {
    if (!signedIn) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 26.dp),
            verticalArrangement = Arrangement.Bottom) {
            Text("Your music.\nYour universe.", color = Color(0xFFF2F0E8), fontSize = 34.sp,
                lineHeight = 39.sp, fontWeight = FontWeight.Bold, fontFamily = SFProDisplay,
                letterSpacing = (-1).sp, modifier = Modifier.rise(80))
            Spacer(Modifier.height(12.dp))
            Text("Everything you love about music, beautifully connected.",
                color = Color(0xFFA7A7A7), fontFamily = SFProDisplay, fontSize = 16.sp,
                lineHeight = 22.sp, modifier = Modifier.rise(180))
            Spacer(Modifier.height(30.dp))
            Box(Modifier.rise(300)) { PillButton("Continue with Spotify", onSignIn, primary = true) }
            Spacer(Modifier.height(12.dp))
            Box(Modifier.rise(400)) { PillButton("Explore without signing in", onSkip, primary = false) }
        }
        return
    }
    Spacer(Modifier.height(26.dp))
    SheetTitle("You’re connected")
    Spacer(Modifier.height(8.dp))
    SheetSubtitle("Your Spotify library is ready to explore.")
    if (signedIn) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        // Spotify connected: name/avatar straight from the account.
        var accountName by remember { mutableStateOf<String?>(null) }
        var accountImage by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(Unit) {
            runCatching { SpotifyCatalog.account() }.getOrNull()?.let {
                accountName = it.name
                accountImage = it.imageUrl
            }
        }
        Spacer(Modifier.height(30.dp))
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).border(2.dp, Silver, CircleShape)
                    .background(Brush.linearGradient(listOf(Frost, SilverDeep))),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size(18.dp)) {
                    val path = Path().apply {
                        moveTo(size.width * 0.14f, size.height * 0.54f)
                        lineTo(size.width * 0.40f, size.height * 0.80f)
                        lineTo(size.width * 0.86f, size.height * 0.22f)
                    }
                    drawPath(
                        path, color = Color.Black,
                        style = Stroke(width = 3.2f, cap = StrokeCap.Round),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = "SPOTIFY CONNECTED",
                fontFamily = SFProDisplay,
                fontSize = 11.sp, fontWeight = FontWeight.W700, letterSpacing = 2.2.sp,
                color = Silver,
            )
        }
        Spacer(Modifier.height(22.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
                .background(Color.White.copy(alpha = 0.13f))
                .border(1.dp, Silver.copy(alpha = 0.39f), RoundedCornerShape(22.dp))
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(40.dp).clip(CircleShape)
                    .background(Brush.linearGradient(listOf(Frost, SilverDeep))),
                contentAlignment = Alignment.Center,
            ) {
                if (!accountImage.isNullOrBlank()) {
                    AsyncImage(
                        model = accountImage,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text(
                        text = (accountName?.firstOrNull() ?: 'S').uppercase(),
                        fontFamily = SFProDisplay,
                        fontSize = 17.sp, fontWeight = FontWeight.W700, color = Color.Black,
                    )
                }
            }
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = accountName ?: "Spotify account",
                    fontFamily = SFProDisplay,
                    fontSize = 16.sp, fontWeight = FontWeight.W700, color = Color.White,
                )
                Text(
                    text = "Signed in with Spotify",
                    fontFamily = SFProDisplay,
                    fontSize = 13.sp, color = Color.White.copy(alpha = 0.55f),
                )
            }
            Text(
                text = "Change",
                fontFamily = SFProDisplay,
                fontSize = 14.sp, fontWeight = FontWeight.W600,
                color = Color.White.copy(alpha = 0.65f),
                modifier = Modifier.clip(CircleShape).clickable(onClick = onSignIn)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            )
        }
        }
        PillButton(label = "Continue", onClick = onContinue, primary = true)
        Spacer(Modifier.height(22.dp))
        return
    }
}

@Composable
private fun ColumnScope.AlmostPage(onBack: () -> Unit, onNext: () -> Unit) {
    var notifications by rememberSaveable { mutableStateOf(true) }
    var backgroundPlay by rememberSaveable { mutableStateOf(true) }
    var musicFiles by rememberSaveable { mutableStateOf(false) }
    Spacer(Modifier.height(26.dp))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            SheetTitle("Almost there")
            Spacer(Modifier.height(8.dp))
            SheetSubtitle("Optional — each of these can be changed later in Settings.")
        }
        BackButton(onBack)
    }
    Spacer(Modifier.height(26.dp))
    // The sheet is a fixed share of the screen, so on short phones or
    // large font scales the toggles alone are taller than it. They
    // scroll in the space left over; Continue stays pinned below the
    // scroll area, always visible above the navigation bar (the parent
    // column already applies systemBarsPadding).
    Column(
        Modifier.weight(1f).verticalScroll(rememberScrollState()),
    ) {
        ToggleRow(
            Icons.Rounded.Notifications, "Notifications",
            "New releases, downloads and replies", notifications,
        ) { notifications = it }
        Spacer(Modifier.height(12.dp))
        ToggleRow(
            Icons.Rounded.PlayArrow, "Background play",
            "Keeps playing with the screen off", backgroundPlay,
        ) { backgroundPlay = it }
        Spacer(Modifier.height(12.dp))
        ToggleRow(
            Icons.Rounded.Folder, "Music files on this device",
            "Show local songs in your library", musicFiles,
        ) { musicFiles = it }
        Spacer(Modifier.height(16.dp))
        Text(
            text = "No background-run popup: wavr asks the system only when a feature needs it.",
            fontFamily = SFProDisplay,
            fontSize = 13.sp, lineHeight = 18.sp,
            color = Color.White.copy(alpha = 0.45f),
        )
        Spacer(Modifier.height(16.dp))
    }
    Spacer(Modifier.height(16.dp))
    PillButton(label = "Continue", onClick = onNext, primary = true)
    Spacer(Modifier.height(22.dp))
}

@Composable
private fun ToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
            .background(Color.White.copy(alpha = 0.13f))
            .border(1.dp, Silver.copy(alpha = 0.14f), RoundedCornerShape(22.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(38.dp).clip(CircleShape)
                .background(Silver.copy(alpha = 0.12f))
                .border(1.dp, Silver.copy(alpha = 0.28f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = Silver, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title, fontFamily = SFProDisplay,
                fontSize = 16.sp, fontWeight = FontWeight.W700, color = Color.White,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                subtitle, fontFamily = SFProDisplay,
                fontSize = 13.sp, color = Color.White.copy(alpha = 0.52f),
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.Black, checkedTrackColor = Silver,
                checkedBorderColor = Color.Transparent,
                uncheckedThumbColor = Color.White.copy(alpha = 0.75f),
                uncheckedTrackColor = Color.White.copy(alpha = 0.16f),
                uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}

@Composable
private fun ReadyScreen(signedIn: Boolean, onBack: () -> Unit, onFinish: () -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    // Real states (1.11.52): rows read the actual source switches —
    // Qobuz/Tidal/Monochrome ship ON with silent session renewal, so
    // "Connects when you turn it on" was a lie that read as
    // "not connected". FLAC Bridge is the only optional one.
    val configs by SourceRegistry.configs.collectAsStateWithLifecycle()
    fun ready(kind: SourceKind): String =
        if (configs.any { it.kind == kind && it.enabled }) "Ready" else "Off — turn on in Sources"
    val bridgeReady = configs.any {
        it.kind == SourceKind.ADDON && it.enabled && it.isComplete
    }
    LaunchedEffect(Unit) {
        // Start silent Tidal/Qobuz session renewal here, so the first
        // song already has a warm lossless session. No verify, ever.
        LosslessProvider.all.forEach { provider ->
            runCatching { provider.session.renewOrCheck() }
        }
    }
    val sources = listOf(
        "FLAC Bridge Multi" to if (bridgeReady) "Ready" else "Optional — add in Sources",
        "Qobuz" to ready(SourceKind.QOBUZ),
        "Tidal" to ready(SourceKind.TIDAL),
        "Monochrome" to ready(SourceKind.MONOCHROME),
        "Official video" to "Ready",
        "Your library" to if (signedIn) "Ready" else "Add Spotify anytime",
    )
    LaunchedEffect(Unit) {
        while (step < sources.size) { kotlinx.coroutines.delay(420); step += 1 }
    }
    val progress by animateFloatAsState(
        targetValue = step.toFloat() / sources.size, animationSpec = tween(460), label = "readyProgress",
    )
    val t by loop(2600)
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val done = step >= sources.size
    LaunchedEffect(done) {
        if (done) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
    }
    Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null) {}) {
        CinematicBackdrop()
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().padding(top = 12.dp)) { BackButton(onBack) }
            Spacer(Modifier.weight(1f))
            Box(Modifier.size(270.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    drawCircle(Color.White.copy(alpha = .08f), style = Stroke(1.5.dp.toPx()))
                    drawArc(Brush.sweepGradient(listOf(SilverDeep, Color.White, SilverDeep)),
                        -90f, 360f * progress, false, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
                }
                ChromeLogo(Modifier.width(176.dp), sweep = { t }, trace = { t })
            }
            Spacer(Modifier.height(44.dp))
            Text("Preparing your universe", color = Frost, fontSize = 26.sp,
                fontWeight = FontWeight.W700, fontFamily = SFProDisplay, textAlign = TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            Text("Getting your music experience ready.", color = Silver, fontSize = 15.sp,
                fontFamily = SFProDisplay, textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            val (name, state) = sources[step.coerceAtMost(sources.lastIndex)]
            Text("$name: $state", color = SilverDeep, fontSize = 13.sp, fontFamily = SFProDisplay)
            Spacer(Modifier.weight(1f))
            Box(Modifier.height(80.dp)) {
                if (done) PillButton("Start listening", onFinish, primary = true)
            }
        }
    }
}

/** Silver tick in a ring for ready sources; quiet hollow ring otherwise. */
@Composable
private fun TickCircle(done: Boolean) {
    val tick by animateFloatAsState(if (done) 1f else 0f, tween(380), label = "tickDraw")
    Box(
        Modifier.size(27.dp).clip(CircleShape)
            .background(if (done) Silver.copy(alpha = 0.16f) else Color.Transparent)
            .border(1.dp, if (done) Silver else Color.White.copy(alpha = 0.30f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (done) {
            Canvas(Modifier.size(13.dp)) {
                val path = Path().apply {
                    moveTo(size.width * 0.12f, size.height * 0.55f)
                    lineTo(size.width * 0.40f, size.height * 0.82f)
                    lineTo(size.width * 0.88f, size.height * 0.20f)
                }
                drawPath(
                    path, color = Silver,
                    style = Stroke(width = 2.4f, cap = StrokeCap.Round),
                    alpha = tick,
                )
            }
        }
    }
}

@Composable
private fun SheetTitle(text: String) {
    Text(
        text = text,
        fontFamily = SFProDisplay,
        fontSize = 32.sp, lineHeight = 37.sp, letterSpacing = (-0.7).sp,
        fontWeight = FontWeight.W700,
        color = Color.White,
    )
}

@Composable
private fun SheetSubtitle(text: String) {
    Text(
        text = text,
        fontFamily = SFProDisplay,
        fontSize = 15.sp, lineHeight = 21.sp,
        color = Frost.copy(alpha = 0.66f),
    )
}

@Composable
private fun PillButton(
    label: String,
    onClick: () -> Unit,
    primary: Boolean,
    enabled: Boolean = true,
) {
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, spring(stiffness = 900f), label = "pillScale")
    val alpha by animateFloatAsState(if (enabled) 1f else 0.45f, tween(180), label = "pillAlpha")
    Box(
        Modifier.fillMaxWidth().height(58.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale; this.alpha = alpha }
            .shadow(if (primary) 16.dp else 0.dp, CircleShape, clip = false)
            .clip(CircleShape)
            .background(
                if (primary) Brush.horizontalGradient(listOf(Color(0xFFF2F0E8), Color(0xFFF2F0E8)))
                else Brush.horizontalGradient(
                    listOf(Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.06f)),
                ),
            )
            .border(
                1.dp,
                if (primary) Frost.copy(alpha = 0.55f) else Silver.copy(alpha = 0.32f),
                CircleShape,
            )
            .clickable(interactionSource = interaction, indication = null, enabled = enabled) {
                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
            if (label == "Continue with Spotify") Icon(
                org.jetbrains.compose.resources.painterResource(com.music.wavr.sharedui.resources.Res.drawable.spotify_logo),
                contentDescription = null, tint = Color(0xFF0F172A), modifier = Modifier.size(23.dp))
            Text(
                text = label, fontFamily = SFProDisplay, fontSize = 16.sp,
                fontWeight = FontWeight.W700,
                color = if (primary) Color.Black else Color.White,
                textAlign = TextAlign.Center, maxLines = 2, lineHeight = 18.sp,
            )
        }
    }
}

@Composable
private fun BackButton(onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape)
            .background(Color.White.copy(alpha = 0.08f))
            .border(1.dp, Silver.copy(alpha = 0.22f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = WavrIcons.ChevronRight,
            contentDescription = "Back", tint = Color.White,
            modifier = Modifier.size(18.dp).graphicsLayer { scaleX = -1f },
        )
    }
}

private const val PAGE_CONNECT = 0
private const val PAGE_ALMOST = 1
private const val PAGE_READY = 2

/** Big real wavr badge for the sign-in header. */
@Composable
private fun WavrBadge(size: Dp) {
    Image(
        painter = painterResource(R.drawable.wavr_mark_silver_android),
        contentDescription = "WAVR",
        contentScale = ContentScale.Fit,
        modifier = Modifier.size(size).padding(6.dp),
    )
}

/**
 * Login header above Spotify's own page: real badge, silver wordmark, and the
 * sign-in-once promise. The WebView below it is the existing persistent one.
 */
@Composable
fun WavrLoginHeader(onClose: () -> Unit) {
    Column(
        Modifier.fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF263D60), Color(0xFF102435)),
                ),
            )
            .systemBarsPadding().padding(horizontal = 20.dp, vertical = 6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            WavrBadge(size = 52.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Sign in with Spotify",
                    fontFamily = SFProDisplay,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.W700, color = Color.White,
                )
            }
            Box(
                Modifier.size(40.dp).clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.12f))
                    .border(1.dp, Silver.copy(alpha = 0.30f), CircleShape)
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "✕", fontFamily = SFProDisplay,
                    color = Color.White, fontSize = 15.sp,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Use the Spotify account you want to connect to WAVR.",
            fontFamily = SFProDisplay,
            fontSize = 14.sp,
            color = Color.White.copy(alpha = 0.68f),
        )
        Spacer(Modifier.height(14.dp))
        Box(
            Modifier.fillMaxWidth().height(1.dp).background(
                Brush.horizontalGradient(
                    listOf(Color.Transparent, Silver.copy(alpha = 0.55f), Color.Transparent),
                ),
            ),
        )
    }
}
