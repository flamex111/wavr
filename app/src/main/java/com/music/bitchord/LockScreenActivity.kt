package com.music.bitchord

import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import kotlinx.coroutines.delay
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

@Composable
private fun LockScreen(preview: Boolean = false, onClose: () -> Unit) {
    val controller = rememberMediaController()
    val state = rememberPlayerState(controller)
    // A preview run (adb: --ez wavr_lock_preview true) draws this same screen
    // with fixed data, so the design can be rendered without a track playing.
    val song = if (preview) PREVIEW_SONG else state.song
    val positionMs = if (preview) PREVIEW_POSITION_MS else state.position.positionMs
    val durationMs = if (preview) PREVIEW_DURATION_MS else state.durationMs
    val playing = if (preview) true else state.isPlaying
    val lyrics by ServiceLyrics.lines.collectAsState()
    // Lyrics come from wavr's own lookup (the same providers and order as the Lyrics screen, lrc.red included).
    // Re-runs when the track changes and once the real duration arrives: the
    // duration is not known the instant a track starts, and the sources that
    // match by length cannot answer without it.
    val durationKnown = state.durationMs > 0L
    LaunchedEffect(song?.videoId, durationKnown) {
        val s = song ?: return@LaunchedEffect
        if (preview) return@LaunchedEffect
        ServiceLyrics.lines.value = ServiceLyrics.cache[s.videoId]
        if (!AppSettings.syncedLyrics.value) return@LaunchedEffect
        if (ServiceLyrics.cache.containsKey(s.videoId)) return@LaunchedEffect
        if (!durationKnown) return@LaunchedEffect
        val found = withContext(Dispatchers.IO) {
            runCatching {
                LyricsRepository.lyrics(
                    videoId = s.videoId,
                    title = s.title,
                    artist = s.artist,
                    durationMs = state.durationMs,
                    album = s.albumName,
                    sources = AppSettings.lyricsSources.value,
                    order = AppSettings.lyricsSourceOrder.value,
                    prioritizeSyllableSync = AppSettings.prioritizeSyllableSync.value,
                )
            }.getOrNull()
        }
        val got = found?.lines?.takeIf(EmbeddedLyrics::isSynced) ?: found?.lines
        if (!got.isNullOrEmpty()) ServiceLyrics.cache[s.videoId] = got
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
                    onDragEnd = { if (dragged < -size.height / 5f) onClose() },
                )
            },
    ) {
        // The cover blurred over the whole screen, as a wallpaper would be.
        // Android 11 and older draw no blur, so there the backdrop is dimmed to
        // stay behind the cover.
        AsyncImage(
            model = song?.thumbnailUrl.artworkAt(BACKDROP_PX),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .blur(48.dp, BlurredEdgeTreatment.Rectangle)
                .graphicsLayer { if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) alpha = 0.35f },
        )
        // The player's scrim, so white type holds over any cover in both themes.
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.62f),
                        0.45f to Color.Black.copy(alpha = 0.42f),
                        1f to Color.Black.copy(alpha = 0.88f),
                    ),
                ),
        )
        // The sleeve runs edge to edge and under the status bar, the way the
        // player draws it on a phone, and dissolves into the blurred cover at
        // its foot instead of ending on a hard line across the screen.
        AsyncImage(
            model = song?.thumbnailUrl.artworkAt(COVER_PX),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .align(Alignment.TopCenter)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .sleeveBottomFade(),
        )
        // The clock sits over the sleeve, as it sits over a wallpaper.
        Column(
            Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .safeDrawingPadding()
                .padding(horizontal = gutter, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Clock(ink)
        }
        // Everything under the sleeve keeps the player's gutter and its rhythm:
        // credits, lyric, scrubber, transport.
        Column(
            Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .safeDrawingPadding()
                .padding(horizontal = gutter, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (song != null) {
                Row(
                    Modifier.fillMaxWidth().height(60.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            song.title,
                            color = ink,
                            fontSize = 20.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            song.artist,
                            color = ink.copy(alpha = 0.55f),
                            fontSize = 20.sp,
                            fontWeight = FontWeight.W500,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (signedIn && song.localUri == null) {
                        Spacer(Modifier.width(10.dp))
                        val liked = likes[song.videoId] == LikeStatus.LIKE
                        CircleGlyph(
                            icon = if (liked) BitChordIcons.StarFilled else BitChordIcons.Star,
                            contentDescription = stringResource(R.string.lock_screen_like),
                            onClick = { controller?.toggleFavorite() },
                            active = liked,
                        )
                    }
                }
            }
            val lines = if (preview) PREVIEW_LYRICS else lyrics
            // The lyric panel runs a playhead of its own, and a preview run has no
            // player behind it: the real position stays at zero, so every line
            // would be drawn as still unsung. The fixed preview position is what
            // marks the sung line as the current one.
            val previewPlayhead = remember(preview) {
                PlaybackPosition().apply {
                    seeks++
                    report(PREVIEW_POSITION_MS, isPlaying = true)
                }
            }
            if (song != null && lines != null && lines.any { it.timeMs > 0 }) {
                // The block is a line shorter than the panel draws, so the line
                // above the sung one would be cut through the middle of its glyphs
                // at the top edge and read as half a word. This fades the top of
                // the block out instead, so a line on its way out dissolves rather
                // than getting chopped.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(116.dp)
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            drawRect(
                                brush = Brush.verticalGradient(
                                    0f to Color.Transparent,
                                    1f to Color.Black,
                                    startY = 0f,
                                    endY = 30.dp.toPx(),
                                ),
                                blendMode = BlendMode.DstIn,
                            )
                        },
                ) {
                    SyncedLyricsPanel(
                        lines = lines,
                        trackKey = song.videoId,
                        position = if (preview) previewPlayhead else state.position,
                        looking = false,
                        isPlaying = state.isPlaying,
                        onSeekToLine = { if (lyricsInteractive) controller?.seekTo(it) },
                        centerFocus = true,
                        ink = ink,
                        modifier = Modifier.fillMaxSize(),
                    )
                    // Read-only unless the setting says otherwise: this takes the
                    // touches so the lines can be neither tapped nor scrolled,
                    // and leaves them unconsumed for the swipe-up behind.
                    if (!lyricsInteractive) {
                        Box(
                            Modifier.fillMaxSize().pointerInput(Unit) {
                                awaitPointerEventScope { while (true) awaitPointerEvent() }
                            },
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            Spacer(Modifier.height(18.dp))
            if (showProgress && durationMs > 0L) {
                // The player's own scrubber, so the bar, the hairline track and
                // the two times under it are the same ones the app draws.
                PlayerScrubber(
                    shown = { scrub ?: (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) },
                    durationMs = durationMs,
                    loading = false,
                    mixing = false,
                    transitionWindow = null,
                    onScrub = { scrub = it },
                    onScrubFinished = {
                        scrub?.let { controller?.seekTo((it * durationMs).toLong()) }
                        scrub = null
                    },
                )
                Spacer(Modifier.height(14.dp))
            }
            // The player's transport row: same glyphs, same sizes, same spread.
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
            Text(
                stringResource(R.string.lock_screen_unlock),
                color = ink.copy(alpha = 0.5f),
                fontSize = 13.sp,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onClose)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}

/** How much of the sleeve's foot dissolves into the backdrop, as in the player. */
private const val SLEEVE_FADE_FRACTION = 0.42f

/**
 * The player's own fade at the foot of a full-bleed sleeve: the cover dissolves
 * into the blurred backdrop rather than ending on a hard line across the screen.
 * The stops follow the player's smootherstep curve.
 */
private fun Modifier.sleeveBottomFade(): Modifier = drawWithContent {
    drawContent()
    drawRect(
        brush = Brush.verticalGradient(
            colorStops = arrayOf(
                0.00f to Color.Black,
                0.20f to Color.Black.copy(alpha = 0.94f),
                0.40f to Color.Black.copy(alpha = 0.68f),
                0.60f to Color.Black.copy(alpha = 0.32f),
                0.80f to Color.Black.copy(alpha = 0.06f),
                1.00f to Color.Transparent,
            ),
            startY = size.height * (1f - SLEEVE_FADE_FRACTION),
            endY = size.height,
        ),
        blendMode = BlendMode.DstIn,
    )
}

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
