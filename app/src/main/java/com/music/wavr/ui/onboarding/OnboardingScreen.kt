package com.music.wavr.ui.onboarding

import com.music.wavr.ui.player.MeshGradientBackground
import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import androidx.compose.foundation.Image
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.music.wavr.R
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.wavr.data.sources.SourceKind
import com.music.wavr.data.sources.SourceRegistry
import com.music.wavr.data.sources.lossless.LosslessProvider
import com.music.wavr.data.spotify.SpotifyCatalog
import com.music.wavr.ui.icons.WavrIcons
import com.music.wavr.ui.theme.SFProDisplay
import com.music.wavr.ui.theme.WavrGlass
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// wavr's black-silver-ice theme (1.11.76), the opening animation's colours:
// silver ink, ice accent, near-black ground. The album covers orbiting the
// badge keep their own colours; only the chrome around them is silver.
private val Silver = Color(0xFFC9D6E2)
private val SilverDeep = Color(0xFF8FA5B8)
private val Frost = Color(0xFFEEF3F8)
private val Slate = Color(0xFF46586A)
private val Ink = Color(0xFF030303)

private val BUNDLED_COVERS = listOf(
    "https://is1-ssl.mzstatic.com/image/thumb/Music125/v4/2b/b9/fe/2bb9fef5-d7f3-8345-25a9-db0e79fde4e4/20UMGIM11048.rgb.jpg/600x600bb.jpg",
    "https://is1-ssl.mzstatic.com/image/thumb/Music115/v4/15/e6/e8/15e6e8a4-4190-6a8b-86c3-ab4a51b88288/190295851286.jpg/600x600bb.jpg",
    "https://is1-ssl.mzstatic.com/image/thumb/Music115/v4/02/ed/8c/02ed8cab-c089-2fdd-7ce6-ab334a9a4e19/21UMGIM26093.rgb.jpg/600x600bb.jpg",
    "https://is1-ssl.mzstatic.com/image/thumb/Music122/v4/67/b5/01/67b501d5-362e-797e-7dbd-942b9e273084/22UM1IM24801.rgb.jpg/600x600bb.jpg",
    "https://is1-ssl.mzstatic.com/image/thumb/Music126/v4/2a/19/fb/2a19fb85-2f70-9e44-f2a9-82abe679b88e/886449990061.jpg/600x600bb.jpg",
    "https://is1-ssl.mzstatic.com/image/thumb/Music221/v4/bb/23/ee/bb23eeed-0c35-4f1d-2b11-485622777ae4/8902894353007_cover.jpg/600x600bb.jpg",
)

/**
 * wavr welcome (1.11.47), exactly the reference flow: dark silver glow up top
 * with the italic wavr wordmark inside a thin silver ring that draws itself,
 * real album cards orbiting it, and a bottom sheet carrying Connect Spotify
 * -> Spotify connected (name from the account) -> Almost there -> Getting
 * things ready -> Start listening. SF Pro everywhere. No name page, no
 * background/battery popup; sign-in is Spotify's own page in the existing
 * persistent login WebView, so it happens once. No login music.
 */
@Composable
fun OnboardingScreen(
    signedIn: Boolean,
    onSignIn: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var page by rememberSaveable { mutableIntStateOf(PAGE_CONNECT) }
    // Reference intro: ring draws centre-screen, album cards drift in dim,
    // then the sheet rises and the hero settles small. Outro mirrors it.
    var introDone by remember { mutableStateOf(false) }
    var outro by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(2_600); introDone = true }
    LaunchedEffect(outro) {
        if (outro) { kotlinx.coroutines.delay(1_100); onFinish() }
    }
    val sheetIn by animateFloatAsState(
        targetValue = if (introDone && !outro) 1f else 0f,
        animationSpec = tween(720, easing = FastOutSlowInEasing), label = "sheetIn",
    )
    BackHandler(enabled = page > PAGE_CONNECT) { page -= 1 }


    Box(modifier.fillMaxSize().background(Ink)) {
        val onboardingPalette = remember {
            com.music.wavr.ui.player.MeshPalette(
                listOf(Color(0xFF0A111A), Color(0xFF162436), Color(0xFF0E1722), Color(0xFF060A0F)),
            )
        }
        MeshGradientBackground(
            palette = onboardingPalette,
            trackKey = "onboarding",
            modifier = Modifier.fillMaxSize(),
            continuous = true,
            blurRadius = 32.dp,
        )
        // The mesh carries its own light scrim; the opening's black fabric
        // ground is carried into the login below: a pool
        // of silver light up top, album cards riding on it.
        // Cinematic light: one silver pool over the hero, a colder ice
        // pool low in the frame, then a vignette that melts both into
        // the black ground the sheet rises from. Same light in all
        // three scenes; only the sheet's page changes.
        Box(
            Modifier.fillMaxSize().background(
                Brush.radialGradient(
                    colors = listOf(
                        Silver.copy(alpha = 0.16f),
                        Silver.copy(alpha = 0.05f),
                        Color.Transparent,
                    ),
                ),
            ),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.radialGradient(
                    colors = listOf(
                        Color.Transparent,
                        SilverDeep.copy(alpha = 0.10f),
                    ),
                ),
            ),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.50f),
                    0.38f to Color.Transparent,
                    0.72f to Color.Black.copy(alpha = 0.28f),
                    1f to Color.Black.copy(alpha = 0.72f),
                ),
            ),
        )
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            // Hero: silver glow, ring + wordmark, orbiting real album cards.
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Hero(page = page, intro = !introDone, outro = outro)
            }
            // Bottom sheet.
            Box(
                Modifier.fillMaxWidth().fillMaxHeight(0.60f)
                    .graphicsLayer {
                        translationY = (1f - sheetIn) * 900f
                        alpha = sheetIn
                    }
                    .clip(RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp))
                    // Translucent ice-black: the scene's light stays
                    // faintly alive behind the sheet instead of the
                    // sheet reading as a flat card pasted over it.
                    .background(WavrGlass.sheet.copy(alpha = 0.88f))
                    .border(
                        1.dp, WavrGlass.sheetEdge,
                        RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp),
                    ),
            ) {
                // Lit top edge + grab handle, the glass sheet's rim.
                Box(
                    Modifier.align(Alignment.TopCenter).padding(top = 10.dp)
                        .size(width = 42.dp, height = 4.dp).clip(CircleShape)
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    Silver.copy(alpha = 0.25f),
                                    Frost.copy(alpha = 0.75f),
                                    Silver.copy(alpha = 0.25f),
                                ),
                            ),
                        ),
                )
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
        // Three scenes, three marks: the current one stretches into a
        // silver dash, the others stay as quiet frost dots.
        if (introDone && !outro) {
            Row(
                modifier = Modifier.align(Alignment.TopCenter)
                    .systemBarsPadding().padding(top = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(3) { scene ->
                    val active = scene == page
                    val markWidth by animateDpAsState(
                        targetValue = if (active) 26.dp else 7.dp,
                        animationSpec = tween(420, easing = FastOutSlowInEasing),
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
                                            Color.White.copy(alpha = 0.28f),
                                            Color.White.copy(alpha = 0.28f),
                                        ),
                                    )
                                },
                            ),
                    )
                }
            }
        }
        if (outro) {
            Text(
                text = "SPOTIFY  ·  LOSSLESS  ·  YOURS",
                fontFamily = SFProDisplay, fontSize = 11.sp,
                fontWeight = FontWeight.W700, letterSpacing = 3.sp,
                color = Silver.copy(alpha = 0.85f),
                modifier = Modifier.align(Alignment.Center).offset(y = 150.dp),
            )
        }
    }
}

/**
 * Hero: the thin silver ring draws itself around the italic wavr wordmark,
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
    // silver placeholder card.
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
        listOf(Frost, SilverDeep), listOf(Silver, Slate), listOf(Color(0xFF1A232E), SilverDeep),
        listOf(SilverDeep, Color(0xFF141B23)), listOf(Frost, Slate), listOf(Slate, Color(0xFF0C1015)),
    )
    // One ellipse for every card: same centre, same radii, evenly spaced.
    val orbitX = 150f
    val orbitY = 88f
    Box(Modifier.fillMaxWidth().height(252.dp), contentAlignment = Alignment.Center) {
        // Breathing silver glow behind the ring.
        Box(
            Modifier.size(ringSize * (2.1f + 0.18f * pulse)).clip(CircleShape).background(
                Brush.radialGradient(
                    listOf(
                        Frost.copy(alpha = 0.10f + 0.04f * pulse),
                        Silver.copy(alpha = 0.12f + 0.05f * pulse),
                        Color.Transparent,
                    ),
                ),
            ),
        )
        // Faint orbit ellipse the cards travel on.
        Canvas(Modifier.size(width = (orbitX * 2).dp, height = (orbitY * 2).dp)) {
            drawOval(
                color = Silver.copy(alpha = 0.18f * cardsAlpha),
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
                val stroke = 2.dp.toPx()
                val inset = stroke / 2f + 1f
                drawArc(
                    brush = Brush.linearGradient(listOf(Frost, SilverDeep, Silver)),
                    startAngle = -90f,
                    sweepAngle = 360f * ringDraw,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - inset * 2, size.height - inset * 2),
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
            // Local badge resource, first frame (1.11.55): the raw
            // GitHub URL left a plain ring whenever it had not loaded.
            Image(
                painter = painterResource(R.drawable.wavr_logo_round),
                contentDescription = "wavr",
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(ringSize * 0.82f).clip(CircleShape)
                    .graphicsLayer { alpha = ringDraw },
            )
            Text(
                text = "wavr",
                fontFamily = SFProDisplay,
                fontStyle = FontStyle.Italic,
                fontWeight = FontWeight.W600,
                fontSize = if (intro || outro) 32.sp else 22.sp,
                letterSpacing = (-0.5).sp,
                color = Frost.copy(alpha = 0f),
                modifier = Modifier.graphicsLayer { alpha = ringDraw },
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
    var url by remember(imageUrl) { mutableStateOf(imageUrl ?: BUNDLED_COVERS.first()) }
    val context = LocalContext.current
    Box(
        modifier
            .shadow(18.dp, RoundedCornerShape(14.dp), clip = false)
            .clip(RoundedCornerShape(14.dp))
            .background(Ink)
            .border(1.dp, Frost.copy(alpha = 0.30f), RoundedCornerShape(14.dp)),
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(url)
                .crossfade(true)
                .build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
            onError = {
                val next = BUNDLED_COVERS[(BUNDLED_COVERS.indexOf(url) + 1).mod(BUNDLED_COVERS.size)]
                if (next != url) url = next
            },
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
                .background(Color.White.copy(alpha = 0.07f))
                .border(1.dp, Silver.copy(alpha = 0.16f), RoundedCornerShape(22.dp))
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
        PillButton("Sign in with Spotify", onSignIn, primary = false)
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
            .background(Color.White.copy(alpha = 0.07f))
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
                .background(Brush.horizontalGradient(listOf(SilverDeep, Frost))),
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
                        color = if (state == "Ready") Silver.copy(alpha = 0.9f)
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
                if (primary) Brush.horizontalGradient(listOf(Frost, Silver, SilverDeep))
                else Brush.horizontalGradient(
                    listOf(Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.06f)),
                ),
            )
            .border(
                1.dp,
                if (primary) Frost.copy(alpha = 0.55f) else Silver.copy(alpha = 0.32f),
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
        painter = painterResource(R.drawable.wavr_logo_round),
        contentDescription = "wavr",
        contentScale = ContentScale.Crop,
        modifier = Modifier.size(size).clip(CircleShape)
            .border(
                width = 2.dp,
                brush = Brush.linearGradient(listOf(Frost, SilverDeep, Silver)),
                shape = CircleShape,
            ),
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
                    listOf(WavrGlass.sheet, Color.Black),
                ),
            )
            .systemBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            WavrBadge(size = 76.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "wavr",
                    fontFamily = SFProDisplay,
                    fontStyle = FontStyle.Italic, letterSpacing = (-0.5).sp,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.W600, color = Silver,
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
                    listOf(Color.Transparent, Silver.copy(alpha = 0.55f), Color.Transparent),
                ),
            ),
        )
    }
}
