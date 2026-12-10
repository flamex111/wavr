package com.music.bitchord

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import android.media.AudioManager
import com.music.bitchord.ui.player.PlayerPlatform
import com.music.bitchord.ui.player.ThinSlider
import com.music.bitchord.ui.player.rememberAudioOutputName
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import coil3.compose.AsyncImage
import com.music.bitchord.auth.SignedIn
import com.music.bitchord.data.LikeState
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.playback.ACTION_TOGGLE_FAVORITE
import com.music.bitchord.playback.ServiceLyrics
import com.music.bitchord.data.lyrics.EmbeddedLyrics
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.lyrics.LyricsRepository
import com.music.bitchord.data.model.Song
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.music.bitchord.playback.PlaybackPosition
import com.music.bitchord.playback.rememberMediaController
import com.music.bitchord.playback.rememberPlayerState
import com.music.bitchord.ui.player.SyncedLyricsPanel
import com.music.bitchord.ui.player.CircleGlyph
import com.music.bitchord.ui.player.PlayerScrubber
import com.music.bitchord.ui.player.TransportRow
import com.music.bitchord.ui.icons.BitChordIcons
import com.music.bitchord.ui.theme.BitChordTheme
import com.music.bitchord.ui.theme.SFProDisplay
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import java.util.Date
import java.util.Locale

// Ported from Laya (github.com/impin2rex/Laya, GPL-3.0): lock-screen player, without its AutoMix artwork or lyrics translation.
/**
 * The lock-screen player: the playing track's artwork full-bleed, a clock,
 * its synced lyrics and the transport, drawn over the keyguard. Started by
 * PlaybackService as the screen comes on (see `screenOnReceiver` there) when
 * [AppSettings.lockScreenPlayer] is on.
 *
 * Closing it — Unlock, swipe up, Back — only finishes it: the system lock
 * screen is still underneath and asks for the PIN or fingerprint as usual.
 * It also goes as soon as the phone is unlocked some other way, and (being
 * `noHistory`) when the screen goes off.
 */
class LockScreenActivity : ComponentActivity() {

    private val unlockedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = close()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        // Arrived by way of the full-screen notification: it has done its job.
        getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
        // White type on a dark cover in both themes, so the status bar icons
        // stay light even when the system is in light mode: dark icons over
        // this backdrop disappear.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        ContextCompat.registerReceiver(
            this,
            unlockedReceiver,
            IntentFilter(Intent.ACTION_USER_PRESENT),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        setContent {
            val appFont by AppSettings.appFont.collectAsState()
            BitChordTheme(darkTheme = isSystemInDarkTheme(), font = appFont) {
                LockScreen(
                    preview = intent.getBooleanExtra("wavr_lock_preview", false),
                    previewLyrics = intent.getBooleanExtra("wavr_lock_preview_lyrics", false),
                    onClose = ::close,
                )
            }
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(unlockedReceiver) }
        if (isFinishing) closedAt = SystemClock.elapsedRealtime()
        super.onDestroy()
    }

    private fun close() {
        closedAt = SystemClock.elapsedRealtime()
        finish()
    }

    companion object {
        @Volatile private var closedAt = 0L

        private const val CHANNEL_ID = "laya_lock_screen"
        private const val NOTIFICATION_ID = 10_023

        /**
         * Puts the player up from the background. Directly with "Display over
         * other apps"; otherwise by a full-screen notification, which the system
         * turns into the activity itself while the keyguard is up. With neither
         * allowed, nothing: the system lock screen's media card stands.
         */
        fun show(context: Context) {
            val intent = intent(context)
            if (Settings.canDrawOverlays(context) && runCatching { context.startActivity(intent) }.isSuccess) return
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (Build.VERSION.SDK_INT >= 34 && !manager.canUseFullScreenIntent()) return
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.lock_screen_player),
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    setSound(null, null)
                    enableVibration(false)
                    setShowBadge(false)
                },
            )
            val pending = PendingIntent.getActivity(
                context,
                NOTIFICATION_ID,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_logo)
                .setContentTitle(context.getString(R.string.lock_screen_player))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setFullScreenIntent(pending, true)
                .setAutoCancel(true)
                .setSilent(true)
                .build()
            runCatching { manager.notify(NOTIFICATION_ID, notification) }
        }

        /**
         * True for a moment after this screen closed. Its task going away can
         * reach PlaybackService.onTaskRemoved without saying whose task it was,
         * and that must not read as the app being swiped away.
         */
        fun closedRecently(): Boolean = SystemClock.elapsedRealtime() - closedAt < 1_000L

        fun intent(context: Context): Intent = Intent(context, LockScreenActivity::class.java)
            .addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS,
            )
    }
}

/** Where the sharp cover's bottom edge sits, as a share of the screen's height: just above the controls. */
private const val COVER_BOTTOM = 0.78f

/** How much of the cover's height fades into the blur, at its top and again at its bottom. */
private const val COVER_FEATHER = 0.2f

/** How soft the mirror images are: enough to lose detail, not the shapes. */
private val REFLECTION_BLUR = 7.dp

/** How far past the screen the blurred layer reaches. */
private val BLUR_MARGIN = 40.dp

/** Sizes the two covers are fetched at: the sharp one fills a phone's width; the blurred one needs little. */
private const val COVER_PX = 1080
private const val BACKDROP_PX = 240

/** How long the blurred backdrop takes to crossfade on a change of song: the player's own backdrop fade. */
private const val BACKDROP_FADE_MS = 320

/** How long a change of song takes to reveal the new cover: the player's own song-change dissolve. */
private const val COVER_REVEAL_MS = 2_600
private const val COVER_REVEAL_BLUR_STEPS = 64

/**
 * The cover blurred over the whole screen, crossfading on a change of song
 * with the player's own backdrop timing (320ms, FastOutSlowIn — the same
 * transition ArtworkMeshBackdrop's FullBlurTrackFade runs). The outgoing
 * colours stay up until the new ones have faded in, so the screen never
 * flashes through black or the old cover. Reduce animation — the same
 * AppSettings switch the player reads — makes it a cut.
 */
@Composable
private fun LockBackdrop(model: String?) {
    val reduced by AppSettings.reduceAnimation.collectAsState()
    val fade = updateTransition(model, label = "lockBackdrop")
    val visible = remember { mutableStateListOf(fade.currentState) }
    if (fade.currentState == fade.targetState && visible.size > 1) {
        visible.removeAll { it != fade.targetState }
    }
    if (fade.targetState !in visible) visible.add(fade.targetState)
    for (layer in visible) {
        key(layer) {
            val alpha by fade.animateFloat(
                transitionSpec = { if (reduced) snap() else tween(BACKDROP_FADE_MS, easing = FastOutSlowInEasing) },
                label = "lockBackdropAlpha",
            ) { if (it == layer) 1f else 0f }
            // Android 11 and older draw no blur, so there the backdrop is
            // dimmed to stay behind the cover.
            AsyncImage(
                model = layer,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(48.dp, BlurredEdgeTreatment.Rectangle)
                    .graphicsLayer {
                        this.alpha = alpha * if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) 0.35f else 1f
                    },
            )
        }
    }
}

private class ShownLockCover {
    var key: String? = null
}

/**
 * The cover, changing as the player's own cover does (AutoMixCover's
 * SongChangeReveal): on a change of song the last cover stays underneath
 * while the new one is revealed over it, sharpening out of a blur over
 * [COVER_REVEAL_MS]. Reduce animation makes it a cut, as there.
 */
@Composable
private fun LockCover(model: String?, modifier: Modifier = Modifier) {
    val reduced by AppSettings.reduceAnimation.collectAsState()
    val shown = remember { ShownLockCover() }
    val outgoing = remember(model) {
        val before = shown.key
        if (model != null && before != null && before != model && !reduced) before else null
    }
    SideEffect { if (model != null) shown.key = model }
    val reveal = remember(model) { Animatable(if (outgoing == null) 1f else 0f) }
    var done by remember(model) { mutableStateOf(outgoing == null) }
    LaunchedEffect(model) {
        if (outgoing == null) return@LaunchedEffect
        reveal.animateTo(1f, tween(COVER_REVEAL_MS, easing = LinearEasing))
        done = true
    }
    val density = LocalDensity.current.density
    val blurs = remember(density) { arrayOfNulls<RenderEffect>(COVER_REVEAL_BLUR_STEPS + 1) }
    Box(modifier) {
        if (!done && outgoing != null) {
            AsyncImage(
                model = outgoing,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        AsyncImage(
            model = model,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = if (done) {
                Modifier.fillMaxSize()
            } else {
                Modifier.fillMaxSize().graphicsLayer {
                    val p = reveal.value
                    val eased = p * p * (3f - 2f * p)
                    val revealed = eased + (p - eased) * 0.25f
                    alpha = revealed
                    renderEffect = if (revealed >= 0.85f) null else {
                        val left = 1f - revealed / 0.85f
                        val step = Math.round(left * left * COVER_REVEAL_BLUR_STEPS)
                        if (step == 0) null else blurs[step] ?: run {
                            val radius = 20f * density * step / COVER_REVEAL_BLUR_STEPS
                            BlurEffect(radius, radius, TileMode.Clamp).also { blurs[step] = it }
                        }
                    }
                }
            },
        )
    }
}

@Composable
private fun LockScreen(
    preview: Boolean = false,
    /** Preview only: draw the expanded lyric view, which a tap opens on device. */
    previewLyrics: Boolean = false,
    onClose: () -> Unit,
) {
    val controller = rememberMediaController()
    val state = rememberPlayerState(controller)
    // A preview run (adb: --ez wavr_lock_preview true) draws this same screen
    // with fixed data, so the design can be rendered without a track playing.
    val song = if (preview) PREVIEW_SONG else state.song
    val positionMs = if (preview) PREVIEW_POSITION_MS else state.position.positionMs
    val durationMs = if (preview) PREVIEW_DURATION_MS else state.durationMs
    val playing = if (preview) true else state.isPlaying
    val lyrics by ServiceLyrics.lines.collectAsState()
    // After a convert-to-video the lines are the catalogue recording's and
    // this maps the video's clock back onto them; null for a track started
    // directly. Corrected in place when a late alignment measurement lands.
    val lyricTiming by ServiceLyrics.timing.collectAsState()
    val activeLyricTiming = lyricTiming?.takeIf { it.videoId == song?.videoId }
    val lyricsOffsetMs by AppSettings.lyricsOffsetMs.collectAsState()
    // Lyrics come from wavr's own lookup (the same providers and order as the Lyrics screen, lrc.red included).
    // Re-runs when the track changes and once the real duration arrives: the
    // duration is not known the instant a track starts, and the sources that
    // match by length cannot answer without it.
    val durationKnown = state.durationMs > 0L
    LaunchedEffect(song?.videoId, durationKnown) {
        val s = song ?: return@LaunchedEffect
        if (preview) return@LaunchedEffect
        // Converted to video: the catalogue recording is the lyric identity,
        // however the lines arrived. Its cache entry is the synced one;
        // the video's own lookup would race providers against a runtime
        // (intro included) they never catalogued.
        val timing = ServiceLyrics.timing.value?.takeIf { it.videoId == s.videoId }
        val lyricId = timing?.sourceId ?: s.videoId
        ServiceLyrics.lines.value =
            ServiceLyrics.cache[s.videoId] ?: ServiceLyrics.cache[lyricId]
        if (!AppSettings.syncedLyrics.value) return@LaunchedEffect
        if (ServiceLyrics.cache.containsKey(s.videoId) ||
            ServiceLyrics.cache.containsKey(lyricId)
        ) {
            return@LaunchedEffect
        }
        if (!durationKnown) return@LaunchedEffect
        // One retry: a transient provider failure used to leave the lyric
        // line absent for the whole track, because nothing re-asked until
        // the track changed or the lock screen was rebuilt.
        var found: LyricsRepository.Result? = null
        for (attempt in 0..1) {
            if (attempt > 0) kotlinx.coroutines.delay(4_000)
            found = withContext(Dispatchers.IO) {
                runCatching {
                    LyricsRepository.lyrics(
                        videoId = lyricId,
                        title = s.title,
                        artist = s.artist,
                        // A video's runtime includes its visual intro/outro,
                        // which the lyric sources never catalogued: matching
                        // against it rejects the right words on length alone
                        // (their tolerance is seconds). Unknown duration lets
                        // title/artist decide, as it does for a queue row
                        // that never carried one.
                        durationMs = if (s.isVideo) 0L else state.durationMs,
                        album = s.albumName,
                        sources = AppSettings.lyricsSources.value,
                        order = AppSettings.lyricsSourceOrder.value,
                        prioritizeSyllableSync = AppSettings.prioritizeSyllableSync.value,
                    )
                }.getOrNull()
            }
            if (!found?.lines.isNullOrEmpty()) break
        }
        val got = found?.lines?.takeIf(EmbeddedLyrics::isSynced) ?: found?.lines
        if (!got.isNullOrEmpty()) {
            ServiceLyrics.cache[lyricId] = got
            ServiceLyrics.cache[s.videoId] = got
        }
        ServiceLyrics.lines.value = got
    }
    val likes by LikeState.overrides.collectAsState()
    val context = LocalContext.current
    val signedIn by SignedIn.state(context).collectAsState()
    val lyricsInteractive by AppSettings.lockScreenLyricsInteractive.collectAsState()
    val showProgressSetting by AppSettings.lockScreenProgress.collectAsState()
    // The preview run always draws the progress row. The setting is off by
    // default, so a preview without this override would not show the seek bar
    // the redesign added at all.
    val showProgress = preview || showProgressSetting

    // The app's own now-playing screen is the source of truth for this one:
    // its gutter, its square sleeve, its credits row, its scrubber, its
    // transport and its lyric type. Copying it is what makes the lock screen
    // read as the same app rather than a lookalike of it.
    val gutter = 30.dp
    // The player has no light variant — it sets white type on a dark backdrop
    // over the cover — so the lock screen follows it in both themes instead of
    // inventing one.
    val ink = Color.White
    var scrub by remember { mutableStateOf<Float?>(null) }
    // Where the handle was dropped, held until the player's position catches
    // up with it — the in-app scrubber's own rule (PlayerScrub.pendingSeek).
    // Without the hold, releasing a scrub snapped the bar and its times back
    // to the pre-seek position until buffering reported the new one, which
    // read as the seek not taking at all.
    var pendingSeek by remember { mutableStateOf<Float?>(null) }
    // Released as soon as the reported position agrees with the drop point,
    // and unconditionally a few seconds later whether it agrees or not, so a
    // clamped or rejected seek can never freeze the bar at the drop point.
    LaunchedEffect(pendingSeek, durationMs) {
        val target = pendingSeek ?: return@LaunchedEffect
        if (durationMs <= 0L) return@LaunchedEffect
        snapshotFlow { state.position.positionMs }.first { position ->
            abs(position - (target * durationMs).toLong()) < SEEK_SETTLE_TOLERANCE_MS
        }
        pendingSeek = null
    }
    LaunchedEffect(pendingSeek) {
        if (pendingSeek == null) return@LaunchedEffect
        delay(SEEK_SETTLE_TIMEOUT_MS)
        pendingSeek = null
    }
    LaunchedEffect(song?.videoId) { pendingSeek = null }
    // A finger on either bar owns the gesture: the swipe-up-to-close below
    // must not also claim a scrub that drifted upward.
    var volumeDragging by remember { mutableStateOf(false) }

    // The lyric is a mode of its own: the resting line sits centred under
    // the clock, a tap takes it full screen, and back collapses it before it
    // can close the overlay.
    var lyricsExpanded by remember { mutableStateOf(previewLyrics) }
    BackHandler(enabled = lyricsExpanded) { lyricsExpanded = false }

    val lines = if (preview) PREVIEW_LYRICS else lyrics
    // The catalogue-clock moment being sung, not the raw position: in
    // convert-to-video mode the raw clock runs ahead of the singing by
    // the video's intro. The reader's own offset applies on top, as in
    // the player.
    val playheadMs = if (preview) {
        PREVIEW_POSITION_MS
    } else {
        (activeLyricTiming?.lyricPositionMs(positionMs) ?: positionMs) - lyricsOffsetMs
    }
    val currentLyric = lines
        ?.takeIf { it.isNotEmpty() }
        ?.let { all -> all.lastOrNull { it.timeMs <= playheadMs } ?: all.first() }
    val currentLine = currentLyric?.text
    // The lyric panel runs a playhead of its own, and a preview run has no
    // player behind it: the real position stays at zero, so every line would
    // be drawn as still unsung. The fixed preview position marks the sung line.
    val previewPlayhead = remember(preview) {
        PlaybackPosition().apply {
            seeks++
            report(PREVIEW_POSITION_MS, isPlaying = true)
        }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                // Swipe up to close, as on the system lock screen.
                var dragged = 0f
                detectVerticalDragGestures(
                    onDragStart = { dragged = 0f },
                    onVerticalDrag = { _, dy -> dragged += dy },
                    // Never while a finger is scrubbing or riding the volume
                    // bar: that gesture is the bar's, however far up it drifted.
                    onDragEnd = {
                        if (dragged < -size.height / 5f && scrub == null && !volumeDragging) onClose()
                    },
                )
            },
    ) {
        // Captured here, in BoxWithConstraintsScope itself: inside the nested
        // AnimatedVisibility/Box/Column lambdas below the constraints are no
        // longer reachable through an implicit receiver (the compiler rejects
        // a bare maxHeight there), so the card and clock read these instead.
        val screenWidth = maxWidth
        val screenHeight = maxHeight
        // The cover blurred over the whole screen, as a wallpaper would be,
        // crossfading on a change of song as the player's backdrop does.
        LockBackdrop(model = song?.thumbnailUrl.artworkAt(BACKDROP_PX))
        // The player's scrim, so white type holds over any cover in both themes.
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.50f),
                        0.45f to Color.Black.copy(alpha = 0.34f),
                        1f to Color.Black.copy(alpha = 0.80f),
                    ),
                ),
        )

        // The card and the full lyric view cross-fade rather than cutting, as
        // the player's own modes do.
        AnimatedVisibility(
            visible = lyricsExpanded && lines != null,
            enter = fadeIn(tween(280)),
            exit = fadeOut(tween(180)),
        ) {
            val ls = lines
            if (ls != null) Box(Modifier.fillMaxSize()) {
            SyncedLyricsPanel(
                lines = ls,
                trackKey = song?.videoId.orEmpty(),
                position = if (preview) previewPlayhead else state.position,
                looking = false,
                isPlaying = playing,
                onSeekToLine = { },
                lyricPositionTransform = { pos ->
                    activeLyricTiming?.lyricPositionMs(pos) ?: pos
                },
                lyricTransformKey = activeLyricTiming,
                centerFocus = true,
                ink = ink,
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .padding(horizontal = 24.dp, vertical = 32.dp),
            )
            // Any tap puts the small line back, so the panel under this never
            // takes the touch and the expanded view is never a dead end.
            Box(
                Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { lyricsExpanded = false },
            )
            }
        }
        AnimatedVisibility(
            visible = !(lyricsExpanded && lines != null),
            enter = fadeIn(tween(280)),
            exit = fadeOut(tween(180)),
        ) {
            // One card, as the reference draws it: the cover, the credits, the
            // scrubber, the transport, the volume and the output, on a frosted
            // panel over the blurred cover.
            val cardPadding = 20.dp
            val artSide = minOf(
                screenWidth - 40.dp - cardPadding * 2,
                screenHeight - CARD_CHROME - HEADER_BLOCK,
            ).coerceAtLeast(96.dp)
            Column(
                Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .padding(horizontal = 24.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // The iPhone lock screen's header: the date and a big clock,
                // centred, with the chevron keeping its corner.
                Box(Modifier.fillMaxWidth()) {
                    Box(Modifier.align(Alignment.TopStart)) {
                        DismissButton(onClose)
                    }
                    HeaderClock(
                        ink,
                        compact = screenHeight < 700.dp,
                        modifier = Modifier.align(Alignment.TopCenter),
                    )
                }
                Spacer(Modifier.height(8.dp))
                LockLyricLine(
                    text = currentLine,
                    // Identity, not just words: a repeated line ("As it was"
                    // twice over) still hands over, and a new track never
                    // inherits the old track's line as if it were the same.
                    lineKey = currentLyric?.let { "${song?.videoId}:${it.timeMs}" },
                    onClick = { if (lines != null) lyricsExpanded = true },
                )
                Spacer(Modifier.height(14.dp))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(28.dp))
                        .background(Color.Black.copy(alpha = 0.45f))
                        .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(28.dp))
                        .padding(cardPadding),
                ) {
                    LockCover(
                        model = song?.thumbnailUrl.artworkAt(COVER_PX),
                        modifier = Modifier
                            .size(artSide)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            // The cover opens the lyric view too, as the line
                            // above the card does.
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) { if (lines != null) lyricsExpanded = true },
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                song?.title.orEmpty(),
                                color = ink,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                song?.artist.orEmpty(),
                                color = ink.copy(alpha = 0.65f),
                                fontSize = 17.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        WaveformGlyph()
                    }
                    Spacer(Modifier.height(12.dp))
                    if (showProgress && durationMs > 0L) {
                        PlayerScrubber(
                            shown = {
                                scrub ?: pendingSeek
                                    ?: (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
                            },
                            durationMs = durationMs,
                            loading = false,
                            mixing = false,
                            transitionWindow = null,
                            onScrub = { scrub = it },
                            onScrubFinished = {
                                scrub?.let { fraction ->
                                    pendingSeek = fraction
                                    // The controller's own duration is the
                                    // freshest scale there is; the composed
                                    // durationMs lags a track change by however
                                    // long the session takes to report the new
                                    // one, and scaling by it seeks to the wrong
                                    // place in the current song.
                                    val scale = controller?.duration?.takeIf { it > 0L }
                                        ?: durationMs
                                    controller?.seekTo((fraction * scale).toLong())
                                }
                                scrub = null
                            },
                            // A medium-weight capsule, as on the reference —
                            // never a hairline.
                            idleHeight = 8.dp,
                            activeHeight = 13.dp,
                        )
                        Spacer(Modifier.height(4.dp))
                    }
                    TransportRow(
                        isPlaying = playing,
                        isLoading = false,
                        previousEnabled = true,
                        nextEnabled = true,
                        onPrevious = { controller?.seekToPrevious() },
                        onPlayPause = { controller?.run { if (isPlaying) pause() else play() } },
                        onNext = { controller?.seekToNext() },
                    )
                    Spacer(Modifier.height(10.dp))
                    LockVolumeRow(onDraggingChange = { volumeDragging = it })
                    Spacer(Modifier.height(12.dp))
                    // The reference centres the output pill at the card's foot.
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        OutputPill()
                    }
                }
            }
        }
    }
}

/** The chevron that closes the overlay, in the reference's rounded square. */
@Composable
private fun DismissButton(onClose: () -> Unit) {
    Box(
        Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.14f))
            .clickable(onClick = onClose),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Rounded.KeyboardArrowDown,
            contentDescription = stringResource(R.string.lock_screen_unlock),
            tint = Color.White,
            modifier = Modifier.size(26.dp),
        )
    }
}

/**
 * The clock as the iPhone lock screen draws it: the date in a medium weight
 * over the time set large, both centred. Short screens step the type down
 * rather than letting the header shove the card off the bottom.
 */
@Composable
private fun HeaderClock(ink: Color, compact: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val now by produceState(Date()) {
        while (true) {
            value = Date()
            delay(60_000L - System.currentTimeMillis() % 60_000L)
        }
    }
    val locale = Locale.getDefault()
    val time = DateFormat.format(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm", now).toString()
    val date = DateFormat.format(DateFormat.getBestDateTimePattern(locale, "EEEEMMMMd"), now).toString()
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            date,
            color = ink.copy(alpha = 0.9f),
            fontFamily = SFProDisplay,
            fontSize = if (compact) 15.sp else 17.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
        Text(
            time,
            color = ink,
            fontFamily = SFProDisplay,
            fontSize = if (compact) 64.sp else 80.sp,
            lineHeight = if (compact) 66.sp else 82.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-1).sp,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

/**
 * The resting lyric: one line, centred under the clock and above the card.
 * Tapping it opens the full-screen lyric view.
 *
 * Set in SF Pro Display, the app's own face: the reference sets its lyric in
 * Apple's serif cut (New York), but no cut of it is bundled anywhere in the
 * app or the desktop branch, so the lyric follows Krishna's ruling — SF
 * throughout — until a New York file can be added, when this one family is
 * the only line that changes.
 */
@Composable
private fun LockLyricLine(text: String?, lineKey: String?, onClick: () -> Unit) {
    // One line gives way to the next the way the card and the full lyric
    // view already trade places (280 in / 180 out): the sung line drifts up
    // and fades as its successor settles in from just below, instead of the
    // hard cut this used to be. Keyed on the line's identity, so the same
    // line re-emitting on a position tick never replays the handover, while
    // a seek or a track change simply fades to wherever the playhead now is.
    // The height rides the same animation, so a one-line lyric following a
    // two-line one (or the reverse) eases the card instead of shoving it.
    // Reduce animation makes it a cut, as the backdrop and cover already do.
    val reduced by AppSettings.reduceAnimation.collectAsState()
    AnimatedContent(
        targetState = lineKey to text.orEmpty(),
        transitionSpec = {
            if (reduced) {
                fadeIn(snap()) togetherWith fadeOut(snap())
            } else {
                (fadeIn(tween(280, easing = FastOutSlowInEasing)) +
                    slideInVertically(tween(280, easing = FastOutSlowInEasing)) { it / 3 })
                    .togetherWith(
                        fadeOut(tween(180, easing = FastOutSlowInEasing)) +
                            slideOutVertically(tween(180, easing = FastOutSlowInEasing)) { -it / 3 },
                    )
                    .using(SizeTransform(clip = false) { _, _ -> tween(280, easing = FastOutSlowInEasing) })
            }
        },
        contentAlignment = Alignment.Center,
        label = "lockLyricLine",
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 28.dp)
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
    ) { (_, line) ->
        Text(
            text = line,
            color = Color.White,
            fontFamily = SFProDisplay,
            fontWeight = FontWeight.Medium,
            fontSize = 20.sp,
            lineHeight = 28.sp,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** The four-bar mark the reference puts at the end of the credits row. */
@Composable
private fun WaveformGlyph() {
    Canvas(Modifier.size(width = 18.dp, height = 14.dp)) {
        val barWidth = size.width / 7f
        val heights = floatArrayOf(0.45f, 0.85f, 0.6f, 1f)
        heights.forEachIndexed { index, share ->
            val left = index * (size.width / 4f)
            drawRoundRect(
                color = Color.White.copy(alpha = 0.55f),
                topLeft = Offset(left, size.height * (1f - share) / 2f),
                size = Size(barWidth, size.height * share),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
            )
        }
    }
}

/** The volume bar, with a speaker at each end, as the reference draws it. */
@Composable
private fun LockVolumeRow(onDraggingChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    fun systemLevel(): Float? = runCatching {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (max > 0) audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max else null
    }.getOrNull()
    var level by remember { mutableStateOf(systemLevel() ?: 0.7f) }
    var dragging by remember { mutableStateOf(false) }
    // The hardware keys and the buds change the level behind this bar's back.
    // Follow the system while no finger is on it, or the bar sits stale and
    // the next drag jumps the volume to wherever the stale reading was.
    LaunchedEffect(dragging) {
        if (dragging) return@LaunchedEffect
        while (true) {
            systemLevel()?.let { system ->
                if (abs(system - level) > 0.001f) level = system
            }
            delay(500)
        }
    }
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.AutoMirrored.Rounded.VolumeDown,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.55f),
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        ThinSlider(
            value = level,
            onValueChange = { next ->
                dragging = true
                onDraggingChange(true)
                level = next
                runCatching {
                    val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    audio.setStreamVolume(AudioManager.STREAM_MUSIC, (next * max).roundToInt(), 0)
                }
            },
            onValueChangeFinished = {
                dragging = false
                onDraggingChange(false)
            },
            idleHeight = 8.dp,
            activeHeight = 13.dp,
            modifier = Modifier.weight(1f),
            activeColor = Color.White.copy(alpha = 0.92f),
            inactiveColor = Color.White.copy(alpha = 0.26f),
        )
        Spacer(Modifier.width(10.dp))
        Icon(
            Icons.AutoMirrored.Rounded.VolumeUp,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.55f),
            modifier = Modifier.size(18.dp),
        )
    }
}

/** Where the sound is going, in a pill, as the reference ends its card. */
@Composable
private fun OutputPill() {
    val name = rememberAudioOutputName(null)
    val outputs = PlayerPlatform.host.rememberAudioOutputs()
    Row(
        Modifier
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.14f))
            // Tapping moves the music to the next output — buds to phone
            // speaker and back, as the reference's pill behaves. It makes the
            // same selection the in-app output drawer makes, so the name
            // drawn here and the sound can never disagree. With a single
            // output there is nowhere to move to, so the pill stays a label.
            .clickable(enabled = outputs.size > 1) {
                val active = outputs.indexOfFirst { it.isActive }
                val next = outputs[(active + 1).mod(outputs.size)]
                PlayerPlatform.host.selectAudioOutput(next.id)
            }
            .padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.AutoMirrored.Rounded.VolumeUp,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.85f),
            modifier = Modifier.size(14.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(name, color = Color.White.copy(alpha = 0.9f), fontSize = 13.sp, maxLines = 1)
    }
}

/**
 * How close the reported position has to get to a released scrub before the
 * handle stops being drawn where it was dropped, and how long it is held
 * there regardless — the in-app scrubber's own numbers
 * (SEEK_SETTLE_TOLERANCE_MS / SEEK_SETTLE_TIMEOUT_MS there), kept in step so
 * the two bars settle the same way.
 */
private const val SEEK_SETTLE_TOLERANCE_MS = 1_500L
private const val SEEK_SETTLE_TIMEOUT_MS = 4_000L

/** The height the card's chrome and the header take, so the cover can be sized to fit. */
private val CARD_CHROME = 246.dp
private val HEADER_BLOCK = 236.dp

@Composable
private fun Clock(ink: Color) {
    val context = LocalContext.current
    val now by produceState(Date()) {
        while (true) {
            value = Date()
            delay(60_000L - System.currentTimeMillis() % 60_000L)
        }
    }
    val locale = Locale.getDefault()
    val time = DateFormat.format(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm", now).toString()
    val date = DateFormat.format(DateFormat.getBestDateTimePattern(locale, "EEEMMMd"), now).toString()
    Row(verticalAlignment = Alignment.Bottom) {
        Text(time, color = ink, fontSize = 68.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.size(12.dp))
        Text(
            date,
            color = ink.copy(alpha = 0.75f),
            fontSize = 15.sp,
            modifier = Modifier.padding(bottom = 16.dp),
        )
    }
}




/** The same session command the notification's and widget's Favorite send. */
private fun MediaController.toggleFavorite() {
    sendCustomCommand(SessionCommand(ACTION_TOGGLE_FAVORITE, Bundle.EMPTY), Bundle.EMPTY)
}

// Fixed data for the preview run: this track's real cover and its first lyric lines,
// so a screenshot shows the screen the way a playing track draws it.
private val PREVIEW_SONG = Song(
    videoId = "INUM72303096",
    title = "GOOD LIFE GOOD THOUGHTS",
    artist = "Baggh-E SMG, Farmaan SMG, Big Kay SMG",
    thumbnailUrl = "https://lrc.red/s/INUM72303096.webp",
    albumName = "WHEN WE RIDE - EP",
)
private const val PREVIEW_POSITION_MS = 74_000L
private const val PREVIEW_DURATION_MS = 210_581L
private val PREVIEW_LYRICS = listOf(
    LyricLine(12_100, "Hanessy shbaab challe"),
    LyricLine(13_930, "Teri meri baat challe"),
    LyricLine(16_000, "Arsha te fogg udde"),
    LyricLine(17_330, "Dukkha di braat challe"),
    LyricLine(19_130, "Good life, good thoughts"),
    LyricLine(21_500, "Ni main chaldi ravaan"),
)
