package com.music.wavr

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import coil3.compose.AsyncImage
import com.music.wavr.auth.SignedIn
import com.music.wavr.data.LikeState
import com.music.wavr.data.lyrics.EmbeddedLyrics
import com.music.wavr.data.lyrics.LyricLine
import com.music.wavr.data.lyrics.LyricsRepository
import com.music.wavr.data.model.LikeStatus
import com.music.wavr.data.model.Song
import com.music.wavr.data.model.artworkAt
import com.music.wavr.data.settings.AppSettings
import com.music.wavr.playback.ACTION_TOGGLE_FAVORITE
import com.music.wavr.playback.PlaybackPosition
import com.music.wavr.playback.ServiceLyrics
import com.music.wavr.playback.rememberMediaController
import com.music.wavr.playback.rememberPlayerState
import com.music.wavr.ui.lockscreen.LockTrack
import com.music.wavr.ui.lockscreen.WavrLockScreen
import com.music.wavr.ui.player.AndroidMusicVideo
import com.music.wavr.ui.player.PlayerPlatform
import com.music.wavr.ui.player.SyncedLyricsPanel
import com.music.wavr.ui.player.ThinSlider
import com.music.wavr.ui.player.rememberAudioOutputName
import com.music.wavr.ui.theme.WavrTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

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
            WavrTheme(darkTheme = isSystemInDarkTheme(), font = appFont) {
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

        /**
         * Puts the player up from the background, by "Display over other
         * apps" (Laya v1.9.8). Without it, nothing: the system lock
         * screen's media card stands.
         */
        fun show(context: Context) {
            if (Settings.canDrawOverlays(context)) runCatching { context.startActivity(intent(context)) }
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

/** Size the blurred backdrop is fetched at: it needs little. */
private const val BACKDROP_PX = 240

/** How long the blurred backdrop takes to crossfade on a change of song: the player's own backdrop fade. */
private const val BACKDROP_FADE_MS = 320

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
                    .blur(72.dp, BlurredEdgeTreatment.Rectangle)
                    .graphicsLayer {
                        this.alpha = alpha * if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) 0.35f else 1f
                    },
            )
        }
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
    val reducedMotion by AppSettings.reduceAnimation.collectAsState()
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

    val liked = song != null && likes[song.videoId] == LikeStatus.LIKE
    // What the card's seek bar and times draw: the scrub drop point while it
    // is held, else the player's own position.
    val displayPositionMs = (scrub ?: pendingSeek)
        ?.let { (it * durationMs).toLong() } ?: positionMs

    Box(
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
        // Krishna's supplied WavrLockScreen design, merged with his reference
        // screenshots: blurred artwork full-screen with the moving picture
        // over it, date and big clock, the sung lyric under the clock, and
        // the dark glass card carrying seek/times, transport, volume and the
        // output pill. All state and wiring above stays this activity's.
        WavrLockScreen(
            track = LockTrack(
                id = song?.videoId.orEmpty(),
                title = song?.title.orEmpty(),
                artist = song?.artist.orEmpty(),
                durationMs = durationMs,
                isFavourite = liked,
            ),
            isPlaying = playing,
            positionMs = displayPositionMs,
            currentLyric = currentLine,
            currentLyricKey = currentLyric?.let { "${song?.videoId}:${it.timeMs}" },
            lyricsExpanded = lyricsExpanded && lines != null,
            // No palette is read here yet, so the scrim foot stays neutral
            // rather than tinting every cover the same colour.
            accent = Color(0xFF1A1A1A),
            reducedMotion = reducedMotion,
            background = {
                Box(Modifier.fillMaxSize()) {
                    // The cover blurred over the whole screen, as a wallpaper
                    // would be, crossfading on a change of song as the
                    // player's backdrop does.
                    LockBackdrop(model = song?.thumbnailUrl.artworkAt(BACKDROP_PX))
                    // The moving picture over the blur, so animated artwork /
                    // a converted music video never disappears behind the
                    // still cover. It shows nothing until a frame lands, so
                    // the blurred cover stands underneath throughout, and it
                    // must not hold the display awake on the lock screen.
                    val pictureId = song?.takeIf { it.isVideo }
                        ?.let { it.pictureVideoId ?: it.videoId }
                    if (!preview && pictureId != null) {
                        AndroidMusicVideo(
                            videoId = pictureId,
                            fit = false,
                            onRenderedChanged = {},
                            modifier = Modifier.fillMaxSize(),
                            // In front of the full player's surface (1): the
                            // lock screen is what is on screen.
                            priority = 2,
                            keepScreenAwake = false,
                        )
                    }
                }
            },
            lyricsContent = {
                val ls = lines
                if (ls != null) Box(Modifier.fillMaxSize()) {
                    SyncedLyricsPanel(
                        lines = ls,
                        trackKey = song?.videoId.orEmpty(),
                        position = if (preview) previewPlayhead else state.position,
                        looking = false,
                        isPlaying = playing,
                        onSeekToLine = { lineMs ->
                            if (lyricsInteractive) {
                                controller?.seekTo(
                                    activeLyricTiming?.seekPositionMs(lineMs) ?: lineMs,
                                )
                            }
                        },
                        lyricPositionTransform = { pos ->
                            activeLyricTiming?.lyricPositionMs(pos) ?: pos
                        },
                        lyricTransformKey = activeLyricTiming,
                        centerFocus = true,
                        ink = ink,
                        modifier = Modifier
                            .fillMaxSize()
                            .safeDrawingPadding()
                            .padding(start = 24.dp, end = 24.dp, top = 32.dp, bottom = 340.dp),
                    )
                    // Any tap puts the small line back, so the panel under
                    // this never takes the touch and the expanded view is
                    // never a dead end.
                    if (!lyricsInteractive) Box(
                        Modifier
                            .fillMaxSize()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) { lyricsExpanded = false },
                    )
                }
            },
            volumeRow = { LockVolumeRow(onDraggingChange = { volumeDragging = it }) },
            outputPill = { OutputPill() },
            onPlayPause = {
                controller?.run { if (isPlaying) pause() else play() }
            },
            onPrevious = { controller?.seekToPrevious() },
            onNext = { controller?.seekToNext() },
            onScrubChange = { scrub = it },
            onSeekFraction = { fraction ->
                pendingSeek = fraction
                // The controller's own duration is the freshest scale there
                // is; the composed durationMs lags a track change by however
                // long the session takes to report the new one, and scaling
                // by it seeks to the wrong place in the current song.
                val scale = controller?.duration?.takeIf { it > 0L } ?: durationMs
                controller?.seekTo((fraction * scale).toLong())
            },
            onFavourite = { controller?.toggleFavorite() },
            onToggleLyrics = { if (lines != null) lyricsExpanded = !lyricsExpanded },
            onShortcut = {
                // The waves shortcut opens wavr itself; the system lock
                // underneath still asks for the PIN or fingerprint as usual.
                runCatching {
                    context.startActivity(
                        Intent(context, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
                onClose()
            },
            onClose = onClose,
        )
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
