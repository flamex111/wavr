package com.music.bitchord.ui.onboarding

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.music.bitchord.R
import com.music.bitchord.data.LocalMediaRepository
import com.music.bitchord.data.settings.AppSettings
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.sources.SourceKind
import com.music.bitchord.data.sources.SourceRegistry
import com.music.bitchord.data.sources.lossless.LosslessProvider
import com.music.bitchord.data.spotify.SpotifyCatalog
import com.music.bitchord.ui.icons.BitChordIcons
import com.music.bitchord.ui.player.MeshGradientBackground
import com.music.bitchord.ui.player.WelcomeMeshPalettes
import com.music.bitchord.ui.theme.SFProDisplay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// wavr's own black-and-gold theme, unchanged.
private val Gold = Color(0xFFD8C39A)
private val GoldDeep = Color(0xFFB08D57)
private val Champagne = Color(0xFFF1E3C2)
private val Bronze = Color(0xFF6E5636)
private val SheetBg = Color(0xFF161410)
private val Ink = Color(0xFF0A0906)

private val BUNDLED_COVERS = listOf(
    "https://is1-ssl.mzstatic.com/image/thumb/Music125/v4/2b/b9/fe/2bb9fef5-d7f3-8345-25a9-db0e79fde4e4/20UMGIM11048.rgb.jpg/600x600bb.jpg",
    "https://is1-ssl.mzstatic.com/image/thumb/Music115/v4/15/e6/e8/15e6e8a4-4190-6a8b-86c3-ab4a51b88288/190295851286.jpg/600x600bb.jpg",
    "https://is1-ssl.mzstatic.com/image/thumb/Music115/v4/02/ed/8c/02ed8cab-c089-2fdd-7ce6-ab334a9a4e19/21UMGIM26093.rgb.jpg/600x600bb.jpg",
    "https://is1-ssl.mzstatic.com/image/thumb/Music122/v4/67/b5/01/67b501d5-362e-797e-7dbd-942b9e273084/22UM1IM24801.rgb.jpg/600x600bb.jpg",
    "https://is1-ssl.mzstatic.com/image/thumb/Music126/v4/2a/19/fb/2a19fb85-2f70-9e44-f2a9-82abe679b88e/886449990061.jpg/600x600bb.jpg",
    "https://is1-ssl.mzstatic.com/image/thumb/Music221/v4/bb/23/ee/bb23eeed-0c35-4f1d-2b11-485622777ae4/8902894353007_cover.jpg/600x600bb.jpg",
)

/**
 * wavr welcome (1.11.47), exactly the reference flow: dark gold glow up top
 * with the italic wavr wordmark inside a thin gold ring that draws itself,
 * real album cards orbiting it, and a bottom sheet carrying Connect Spotify
 * -> Spotify connected (name from the account) -> Almost there -> Getting
 * things ready -> Start listening. SF Pro everywhere. No name page, no
 * background/battery popup; sign-in is Spotify's own page in the existing
 * persistent login WebView, so it happens once. A soft original Japanese
 * zen flute loop (synthesised in code, no sampled audio) plays under the
 * welcome with a mute toggle and stops on Start listening.
 */
@Composable
fun OnboardingScreen(
    signedIn: Boolean,
    onSignIn: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var page by rememberSaveable { mutableIntStateOf(PAGE_CONNECT) }
    var muted by rememberSaveable { mutableStateOf(false) }
    // Reference intro: ring draws centre-screen, album cards drift in dim,
    // then the sheet rises and the hero settles small. Outro mirrors it.
    var introDone by remember { mutableStateOf(false) }
    var outro by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(2_600); introDone = true }
    LaunchedEffect(outro) {
        if (outro) { kotlinx.coroutines.delay(1_100); ZenFlute.stop(); onFinish() }
    }
    val sheetIn by animateFloatAsState(
        targetValue = if (introDone && !outro) 1f else 0f,
        animationSpec = tween(720, easing = FastOutSlowInEasing), label = "sheetIn",
    )
    BackHandler(enabled = page > PAGE_CONNECT) { page -= 1 }

    // Zen flute loop: starts audibly with the welcome; mute pauses it,
    // unmute resumes; stops on finish/dispose.
    DisposableEffect(Unit) {
        ZenFlute.start()
        onDispose { ZenFlute.stop() }
    }
    LaunchedEffect(muted) { ZenFlute.setMuted(muted) }


    Box(modifier.fillMaxSize().background(Ink)) {
        MeshGradientBackground(
            palette = WelcomeMeshPalettes.first(),
            modifier = Modifier.fillMaxSize(),
        )
        // The mesh carries its own light scrim; album cards ride on top.
        Box(
            Modifier.fillMaxSize().background(
                Brush.radialGradient(
                    colors = listOf(
                        Gold.copy(alpha = 0.10f),
                        Color.Transparent,
                    ),
                ),
            ),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.45f),
                    0.45f to Color.Transparent,
                    1f to Color.Black.copy(alpha = 0.60f),
                ),
            ),
        )
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            // Hero: gold glow, ring + wordmark, orbiting real album cards.
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Hero(page = page, intro = !introDone, outro = outro)
                Box(
                    Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 18.dp)
                        .size(40.dp).clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(1.dp, Gold.copy(alpha = 0.25f), CircleShape)
                        .clickable { muted = !muted },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (muted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                        contentDescription = if (muted) "Unmute flute music" else "Mute flute music",
                        tint = Gold,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
            // Bottom sheet.
            Box(
                Modifier.fillMaxWidth().fillMaxHeight(0.60f)
                    .graphicsLayer {
                        translationY = (1f - sheetIn) * 900f
                        alpha = sheetIn
                    }
                    .clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp))
                    .background(SheetBg.copy(alpha = 0.97f))
                    .border(
                        1.dp, Gold.copy(alpha = 0.16f),
                        RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
                    ),
            ) {
                AnimatedContent(
                    targetState = page,
                    transitionSpec = {
                        val forward = targetState > initialState
                        val slide = tween<IntOffset>(480, easing = FastOutSlowInEasing)
                        (slideInHorizontally(slide) { if (forward) it / 3 else -it / 3 } +
                            fadeIn(tween(360, 120)))
                            .togetherWith(
                                slideOutHorizontally(slide) { if (forward) -it / 3 else it / 3 } +
                                    fadeOut(tween(220)),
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
                                else -> GettingReadyPage(
                                    signedIn = signedIn,
                                    onBack = { page = PAGE_ALMOST },
                                    onFinish = { outro = true },
                                )
                            }
                        }
                    }
                }
            }
        }
        if (outro) {
            Text(
                text = "SPOTIFY  ·  LOSSLESS  ·  YOURS",
                fontFamily = SFProDisplay, fontSize = 11.sp,
                fontWeight = FontWeight.W700, letterSpacing = 3.sp,
                color = Gold.copy(alpha = 0.85f),
                modifier = Modifier.align(Alignment.Center).offset(y = 150.dp),
            )
        }
    }
}

/**
 * Hero: the thin gold ring draws itself around the italic wavr wordmark,
 * glow breathing behind it; on Connect, real album cards orbit the ring on
 * one shared ellipse, centred exactly on their orbit points. Later pages
 * the ring settles smaller, as in the reference.
 */
@Composable
private fun Hero(page: Int, intro: Boolean = false, outro: Boolean = false) {
    val transition = rememberInfiniteTransition(label = "hero")
    val angle by transition.animateFloat(
        initialValue = 0f, targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(46_000, easing = LinearEasing), RepeatMode.Restart),
        label = "orbitAngle",
    )
    val pulse by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3_600, easing = LinearEasing), RepeatMode.Reverse),
        label = "glowPulse",
    )
    var drawn by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { drawn = true }
    val ringDraw by animateFloatAsState(
        targetValue = if (drawn) 1f else 0f,
        animationSpec = tween(1_500, easing = FastOutSlowInEasing),
        label = "ringDraw",
    )
    val ringSize by animateDpAsState(
        targetValue = if (intro || outro) 150.dp else if (page == PAGE_CONNECT) 104.dp else 84.dp,
        animationSpec = tween(560, easing = FastOutSlowInEasing),
        label = "ringSize",
    )
    val cardsAlpha by animateFloatAsState(
        targetValue = if (intro || outro) 0.95f else if (page == PAGE_CONNECT) 0.80f else 0.30f,
        animationSpec = tween(420),
        label = "cardsAlpha",
    )
    // Real album artwork from the first frame, pre-login: bundled public
    // chart-cover URLs (After Hours, ÷, SOUR, Midnights, Harry's House,
    // Aashiqui 2) show immediately and are disk-cached by Coil; live
    // Spotify covers replace them when the catalogue answers. Never a
    // gold placeholder card.
    var artUrls by remember { mutableStateOf(BUNDLED_COVERS) }
    LaunchedEffect(Unit) {
        val live = runCatching {
            val albums = runCatching { SpotifyCatalog.newReleases(12) }.getOrDefault(emptyList())
                .mapNotNull { it.imageUrl }
            val playlists = runCatching { SpotifyCatalog.featuredPlaylists(12) }.getOrDefault(emptyList())
                .mapNotNull { it.imageUrl }
            (albums + playlists).distinct().take(10)
        }.getOrDefault(emptyList())
        if (live.size >= 3) artUrls = (live + BUNDLED_COVERS).distinct().take(10)
    }
    val cardGradients = listOf(
        listOf(Champagne, GoldDeep), listOf(Gold, Bronze), listOf(Color(0xFF2A2118), GoldDeep),
        listOf(GoldDeep, Color(0xFF3A2C1A)), listOf(Champagne, Bronze), listOf(Bronze, Color(0xFF171208)),
    )
    // One ellipse for every card: same centre, same radii, evenly spaced.
    val orbitX = 150f
    val orbitY = 88f
    Box(Modifier.fillMaxWidth().height(252.dp), contentAlignment = Alignment.Center) {
        // Breathing gold glow behind the ring.
        Box(
            Modifier.size(ringSize * (1.9f + 0.18f * pulse)).clip(CircleShape).background(
                Brush.radialGradient(
                    listOf(Gold.copy(alpha = 0.14f + 0.06f * pulse), Color.Transparent),
                ),
            ),
        )
        // Faint orbit ellipse the cards travel on.
        Canvas(Modifier.size(width = (orbitX * 2).dp, height = (orbitY * 2).dp)) {
            drawOval(
                color = Gold.copy(alpha = 0.13f * cardsAlpha),
                style = Stroke(width = 1f),
            )
        }
        if (cardsAlpha > 0.01f) {
            // Ten real album covers on the one ellipse (1.11.51): bundled
            // chart art first frame, live Spotify covers replace/add.
            val cardCount = maxOf(artUrls.size, 6).coerceAtMost(10)
            repeat(cardCount) { i ->
                val colors = cardGradients[i % cardGradients.size]
                val a = angle + i * (2 * PI / cardCount).toFloat()
                val depth = (sin(a) + 1f) / 2f // 0 far side, 1 near side
                val cardSize = 42f + 20f * depth
                AlbumCard(
                    colors = colors,
                    imageUrl = artUrls.getOrNull(i % artUrls.size),
                    modifier = Modifier
                        .offset(x = (cos(a) * orbitX).dp, y = (sin(a) * orbitY).dp)
                        .size(cardSize.dp)
                        .graphicsLayer {
                            alpha = cardsAlpha * (0.45f + 0.55f * depth) * ringDraw
                            rotationZ = -6f + 12f * depth
                        },
                )
            }
        }
        // The ring itself, drawing in, wordmark centred inside it.
        Box(Modifier.size(ringSize), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 1.6.dp.toPx()
                val inset = stroke / 2f + 1f
                drawArc(
                    brush = Brush.linearGradient(listOf(Champagne, GoldDeep, Gold)),
                    startAngle = -90f,
                    sweepAngle = 360f * ringDraw,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - inset * 2, size.height - inset * 2),
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
            // The real wavr app icon Kris sent, bundled on the branch, drawn
            // inside the ring. Local, so the reveal is never a blank ring while
            // a network image loads.
            Image(
                painter = painterResource(R.drawable.wavr_icon_round),
                contentDescription = "wavr",
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(ringSize * 0.82f).clip(CircleShape)
                    .graphicsLayer { alpha = ringDraw },
            )
        }
    }
}

/**
 * One orbiting card: always a real album cover (bundled chart art first,
 * live Spotify art when it arrives). No placeholder drawing exists.
 */
@Composable
private fun AlbumCard(colors: List<Color>, modifier: Modifier = Modifier, imageUrl: String? = null) {
    Box(
        modifier.clip(RoundedCornerShape(12.dp))
            .background(Brush.linearGradient(colors))
            .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(12.dp)),
    ) {
        AsyncImage(
            model = imageUrl ?: BUNDLED_COVERS.first(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun ColumnScope.ConnectPage(
    signedIn: Boolean,
    onSignIn: () -> Unit,
    onContinue: () -> Unit,
    onSkip: () -> Unit,
) {
    Spacer(Modifier.height(26.dp))
    SheetTitle("Connect Spotify")
    Spacer(Modifier.height(8.dp))
    SheetSubtitle(
        "Sign in once — wavr stays signed in. Your playlists, Liked Songs " +
            "and library come with you.",
    )
    if (signedIn) {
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
                Modifier.size(44.dp).clip(CircleShape).border(2.dp, Gold, CircleShape)
                    .background(Brush.linearGradient(listOf(Champagne, GoldDeep))),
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
                color = Gold,
            )
        }
        Spacer(Modifier.height(22.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                .background(Color.White.copy(alpha = 0.05f))
                .border(1.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(18.dp))
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(40.dp).clip(CircleShape)
                    .background(Brush.linearGradient(listOf(Champagne, GoldDeep))),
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
        Spacer(Modifier.weight(1f))
        PillButton(label = "Continue", onClick = onContinue, primary = true)
        Spacer(Modifier.height(22.dp))
        return
    }
    Spacer(Modifier.height(26.dp))
    Column(
        Modifier.weight(1f).verticalScroll(rememberScrollState()),
    ) {
        // Every method is Spotify's own page in the existing login WebView:
        // email+password, email code, Google and sign-up all live there.
        // wavr never sees the password.
        PillButton("Continue with email & password", onSignIn, primary = true)
        Spacer(Modifier.height(12.dp))
        PillButton("Email me a sign-in code", onSignIn, primary = false)
        Spacer(Modifier.height(12.dp))
        PillButton("Sign in with Google", onSignIn, primary = false)
        Spacer(Modifier.height(12.dp))
        PillButton("More ways to sign in", onSignIn, primary = false)
        Spacer(Modifier.height(16.dp))
        Text(
            text = "Sign-in happens on Spotify's own page — wavr never sees your password.",
            fontFamily = SFProDisplay,
            fontSize = 12.sp, lineHeight = 16.sp,
            color = Color.White.copy(alpha = 0.42f),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "New to Spotify? Sign up on the next screen — it takes a minute.",
            fontFamily = SFProDisplay,
            fontSize = 14.sp, color = Color.White.copy(alpha = 0.50f),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
    }
    Text(
        text = "Skip — add Spotify later",
        fontFamily = SFProDisplay,
        fontSize = 14.sp, fontWeight = FontWeight.W600,
        color = Color.White.copy(alpha = 0.50f),
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().clip(CircleShape)
            .clickable(onClick = onSkip).padding(vertical = 14.dp),
    )
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun ColumnScope.AlmostPage(onBack: () -> Unit, onNext: () -> Unit) {
    val context = LocalContext.current

    // Notifications: the switch is Android's own permission, not a local flag.
    // Turning it on asks the system. Once it has been refused, or when it is on
    // and somebody wants it off, only the system page can change it.
    fun notificationsGranted() =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
    var notificationsOn by remember { mutableStateOf(notificationsGranted()) }
    var notificationsDenied by remember { mutableStateOf(false) }
    val askNotifications = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        notificationsOn = granted
        notificationsDenied = !granted
    }
    // Back from that system page: read the answer rather than trust the switch.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val now = notificationsGranted()
        notificationsOn = now
        if (now) notificationsDenied = false
    }
    val openNotificationSettings = {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
            )
        }
    }

    // Music files: the row is the app's own folder picker, the same
    // OpenDocumentTree flow Settings > Local music uses, so the persisted grant
    // and the stored URI are the ones the library already reads.
    val localMusicFolder by AppSettings.localMusicFolderUri.collectAsStateWithLifecycle()
    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { folder ->
        if (folder == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                folder,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        AppSettings.setLocalMusicFolderUri(folder.toString())
    }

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
    ToggleRow(
        Icons.Rounded.Notifications, "Notifications",
        "New releases, downloads and replies", notificationsOn,
    ) { want ->
        if (want && !notificationsDenied &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        ) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (want && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            notificationsOn = true
        } else {
            openNotificationSettings()
        }
    }
    Spacer(Modifier.height(12.dp))
    NoteRow(
        Icons.Rounded.PlayArrow, "Background play",
        "Music keeps playing with the screen off.",
    )
    Spacer(Modifier.height(12.dp))
    TapRow(
        Icons.Rounded.Folder, "Music files on this device",
        LocalMediaRepository.selectedFolderLabel(localMusicFolder)
            ?: "Show local songs in your library",
    ) { folderPicker.launch(null) }
    Spacer(Modifier.height(16.dp))
    Text(
        text = "No background-run popup: wavr asks the system only when a feature needs it.",
        fontFamily = SFProDisplay,
        fontSize = 13.sp, lineHeight = 18.sp,
        color = Color.White.copy(alpha = 0.45f),
    )
    Spacer(Modifier.weight(1f))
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
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(20.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(38.dp).clip(CircleShape)
                .background(Gold.copy(alpha = 0.12f))
                .border(1.dp, Gold.copy(alpha = 0.28f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = Gold, modifier = Modifier.size(18.dp))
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
                checkedThumbColor = Color.Black, checkedTrackColor = Gold,
                checkedBorderColor = Color.Transparent,
                uncheckedThumbColor = Color.White.copy(alpha = 0.75f),
                uncheckedTrackColor = Color.White.copy(alpha = 0.16f),
                uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}

/** Same card as a toggle, but the whole row is the action and a chevron says so. */
@Composable
private fun TapRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(38.dp).clip(CircleShape)
                .background(Gold.copy(alpha = 0.12f))
                .border(1.dp, Gold.copy(alpha = 0.28f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = Gold, modifier = Modifier.size(18.dp))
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
        Icon(
            BitChordIcons.ChevronRight, contentDescription = null,
            tint = Color.White.copy(alpha = 0.45f), modifier = Modifier.size(18.dp),
        )
    }
}

/** A row that has nothing to choose: it states what the app does. */
@Composable
private fun NoteRow(icon: ImageVector, title: String, body: String) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(20.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(38.dp).clip(CircleShape)
                .background(Gold.copy(alpha = 0.12f)).border(1.dp, Gold.copy(alpha = 0.28f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = Gold, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title, fontFamily = SFProDisplay,
                fontSize = 16.sp, fontWeight = FontWeight.W700, color = Color.White,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                body, fontFamily = SFProDisplay,
                fontSize = 13.sp, color = Color.White.copy(alpha = 0.52f),
            )
        }
    }
}

@Composable
private fun ColumnScope.GettingReadyPage(signedIn: Boolean, onBack: () -> Unit, onFinish: () -> Unit) {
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
    Spacer(Modifier.height(26.dp))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            SheetTitle("Getting things ready")
            Spacer(Modifier.height(8.dp))
            SheetSubtitle("Lossless sources, in your play order.")
        }
        BackButton(onBack)
    }
    Spacer(Modifier.height(22.dp))
    Box(
        Modifier.fillMaxWidth().height(3.dp).clip(CircleShape)
            .background(Color.White.copy(alpha = 0.10f)),
    ) {
        Box(
            Modifier.fillMaxWidth(progress).height(3.dp).clip(CircleShape)
                .background(Brush.horizontalGradient(listOf(GoldDeep, Champagne))),
        )
    }
    Spacer(Modifier.height(14.dp))
    Column(
        Modifier.weight(1f).verticalScroll(rememberScrollState()),
    ) {
        sources.forEachIndexed { i, (name, state) ->
            val settled = i < step
            Row(
                Modifier.fillMaxWidth().padding(vertical = 12.dp)
                    .graphicsLayer { alpha = if (settled) 1f else 0.45f },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TickCircle(done = settled && state == "Ready")
                Spacer(Modifier.width(15.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        name, fontFamily = SFProDisplay,
                        fontSize = 16.sp, fontWeight = FontWeight.W700, color = Color.White,
                    )
                    Text(
                        state, fontFamily = SFProDisplay,
                        fontSize = 13.sp,
                        color = if (state == "Ready") Gold.copy(alpha = 0.9f)
                        else Color.White.copy(alpha = 0.50f),
                    )
                }
            }
            if (i < sources.lastIndex) {
                Box(
                    Modifier.fillMaxWidth().height(1.dp)
                        .background(Color.White.copy(alpha = 0.06f)),
                )
            }
        }
    }
    Spacer(Modifier.height(16.dp))
    if (step >= sources.size) {
        PillButton(label = "Start listening", onClick = onFinish, primary = true)
    } else {
        Spacer(Modifier.height(56.dp))
    }
    Spacer(Modifier.height(22.dp))
}

/** Gold tick in a ring for ready sources; quiet hollow ring otherwise. */
@Composable
private fun TickCircle(done: Boolean) {
    val tick by animateFloatAsState(if (done) 1f else 0f, tween(380), label = "tickDraw")
    Box(
        Modifier.size(27.dp).clip(CircleShape)
            .background(if (done) Gold.copy(alpha = 0.16f) else Color.Transparent)
            .border(1.dp, if (done) Gold else Color.White.copy(alpha = 0.30f), CircleShape),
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
                    path, color = Gold,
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
        fontSize = 29.sp, lineHeight = 34.sp, letterSpacing = (-0.6).sp,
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
        color = Color.White.copy(alpha = 0.58f),
    )
}

@Composable
private fun PillButton(
    label: String,
    onClick: () -> Unit,
    primary: Boolean,
    enabled: Boolean = true,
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
        Text(
            text = label, fontFamily = SFProDisplay, fontSize = 16.sp,
            fontWeight = FontWeight.W700,
            color = if (primary) Color.Black else Color.White,
            textAlign = TextAlign.Center, maxLines = 1,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
    }
}

@Composable
private fun BackButton(onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape)
            .background(Color.White.copy(alpha = 0.08f))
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

/** Big real wavr badge for the sign-in header. */
@Composable
private fun WavrBadge(size: Dp) {
    AsyncImage(
        model = "https://raw.githubusercontent.com/flamex111/wavr/main/docs/assets/1-wavr-badge.png",
        contentDescription = "wavr",
        contentScale = ContentScale.Crop,
        modifier = Modifier.size(size).clip(CircleShape)
            .border(
                width = 2.dp,
                brush = Brush.linearGradient(listOf(Champagne, GoldDeep, Gold)),
                shape = CircleShape,
            ),
    )
}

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
            WavrBadge(size = 92.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "wavr",
                    fontFamily = SFProDisplay,
                    fontStyle = FontStyle.Italic, letterSpacing = (-0.5).sp,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.W600, color = Gold,
                )
                Text(
                    text = "Sign in with Spotify",
                    fontFamily = SFProDisplay,
                    fontSize = 18.sp,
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
                Text(
                    text = "✕", fontFamily = SFProDisplay,
                    color = Color.White, fontSize = 15.sp,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Once only — wavr keeps you signed in. Lossless, official video, your library.",
            fontFamily = SFProDisplay,
            fontSize = 14.sp,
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

/**
 * Soft original Japanese zen flute loop for the welcome, synthesised live —
 * no audio file, nothing sampled or copied: a breathy shakuhachi-style tone
 * (sine + soft harmonics + breath noise, slow vibrato, long attack/release)
 * wandering a pentatonic phrase over a quiet drone, very low volume.
 * Starts with onboarding; stops on mute, Start listening, and dispose.
 */
private object ZenFlute {
    @Volatile private var muted = false
    private var track: AudioTrack? = null

    // Original phrase, in-pitch pentatonic (D F G A C), Hz + seconds.
    // First note is immediate and full so the welcome is audible at once.
    private val phrase = listOf(
        587.33 to 3.2, 0.0 to 0.7, 523.25 to 2.6, 440.00 to 3.8, 0.0 to 0.9,
        392.00 to 2.8, 349.23 to 3.4, 0.0 to 0.8, 440.00 to 2.4, 587.33 to 4.2,
        0.0 to 1.0, 523.25 to 2.6, 440.00 to 3.0, 392.00 to 2.6, 293.66 to 4.6,
        0.0 to 1.2,
    )
    private const val DRONE = 146.83 // D3

    @Synchronized
    fun start() {
        if (track != null) {
            if (!muted) runCatching { track?.play() }
            return
        }
        val sampleRate = 44_100
        val pcm = renderLoop(sampleRate)
        val audioTrack = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .build(),
                )
                .setBufferSizeInBytes(pcm.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
        }.getOrNull() ?: return
        runCatching { audioTrack.write(pcm, 0, pcm.size) }
        runCatching { audioTrack.setLoopPoints(0, pcm.size / 2, -1) }
        runCatching { audioTrack.setVolume(1.0f) }
        track = audioTrack
        if (!muted) runCatching { audioTrack.play() }
    }

    @Synchronized
    fun setMuted(value: Boolean) {
        muted = value
        val t = track ?: return
        if (value) runCatching { t.pause() } else runCatching { t.play() }
    }

    @Synchronized
    fun stop() {
        runCatching { track?.pause() }
        runCatching { track?.flush() }
        runCatching { track?.release() }
        track = null
    }

    // Pre-render one full loop, stereo, so playback starts instantly and
    // never starves on a writer thread. Proper zen voicing (1.11.51): the
    // old mono render was harsh — loud drone, 0.35 breath noise and hard
    // linear envelopes. Now: smoothstep attack/release, soft harmonics,
    // whisper-quiet breath, a low drone, gentle stereo echo (temple-room
    // feel) and soft clipping. Original phrase, nothing sampled.
    private fun renderLoop(sampleRate: Int): ShortArray {
        val totalSeconds = phrase.sumOf { it.second }
        val total = (totalSeconds * sampleRate).toInt()
        val mono = DoubleArray(total)
        var phase = 0.0
        var noise = 0.0
        var seed = 12_345L
        fun smooth(x: Double): Double {
            val c = x.coerceIn(0.0, 1.0)
            return c * c * (3.0 - 2.0 * c)
        }
        for (sample in 0 until total) {
            val t = sample.toDouble() / sampleRate
            var pos = t
            var freq = 0.0
            var noteT = 0.0
            var noteLen = 1.0
            for ((f, len) in phrase) {
                if (pos < len) { freq = f; noteT = pos; noteLen = len; break }
                pos -= len
            }
            var flute = 0.0
            if (freq > 0.0) {
                // Long breath in, longer breath out — shakuhachi, not synth.
                val env = smooth(noteT / 0.55) * smooth((noteLen - noteT) / 1.1)
                val vibDepth = 0.0035 * smooth((noteT - 0.7) / 1.4)
                val vib = 1.0 + vibDepth * sin(2 * PI * 4.4 * t)
                val scoop = 1.0 - 0.008 * kotlin.math.exp(-noteT * 2.2)
                phase += 2 * PI * freq * vib * scoop / sampleRate
                seed = seed * 6_364_136_223_846_793_005L + 1_442_695_040_888_963_407L
                val white = ((seed ushr 33).toDouble() / (Int.MAX_VALUE.toDouble() / 2.0)) - 1.0
                noise += 0.025 * (white - noise)
                flute = env * (
                    sin(phase) +
                        0.16 * sin(2 * phase) +
                        0.04 * sin(3 * phase) +
                        0.10 * noise
                    )
            }
            val drone = 0.07 * sin(2 * PI * DRONE * t) +
                0.02 * sin(2 * PI * DRONE * 2 * t)
            val fadeIn = smooth(t / 0.8)
            mono[sample] = (flute * 0.42 + drone) * fadeIn
        }
        // Stereo echo: two quiet taps, slightly different per ear.
        val out = ShortArray(total * 2)
        val tapL = (0.31 * sampleRate).toInt()
        val tapR = (0.43 * sampleRate).toInt()
        for (sample in 0 until total) {
            val dry = mono[sample]
            val echoL = if (sample >= tapL) mono[sample - tapL] * 0.22 else 0.0
            val echoR = if (sample >= tapR) mono[sample - tapR] * 0.18 else 0.0
            val left = kotlin.math.tanh((dry + echoL) * 1.15) * 0.72
            val right = kotlin.math.tanh((dry + echoR) * 1.15) * 0.72
            out[sample * 2] = (left * Short.MAX_VALUE).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            out[sample * 2 + 1] = (right * Short.MAX_VALUE).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }
}
