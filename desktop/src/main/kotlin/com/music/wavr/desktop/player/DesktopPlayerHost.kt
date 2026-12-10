package com.music.wavr.desktop.player

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.music.bitchord.data.canvas.CanvasArtwork
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.lyrics.LyricsSource
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AudioQuality
import com.music.bitchord.data.settings.LastPlayerScreen
import com.music.bitchord.data.settings.MixBlend
import com.music.bitchord.data.settings.MixTransitionView
import com.music.bitchord.data.settings.PlayerTheme
import com.music.bitchord.data.settings.SmartAnalysis
import com.music.bitchord.data.settings.TransitionWindow
import com.music.bitchord.ui.player.AudioOutputDevice
import com.music.bitchord.ui.player.AutoMixArtworkPreferences
import com.music.wavr.desktop.storage.DesktopEchoPreferences
import com.music.bitchord.ui.player.CanvasVideoSpec
import com.music.bitchord.ui.player.LyricsRomanizationResult
import com.music.bitchord.ui.player.LyricsTranslationResult
import com.music.bitchord.ui.player.OutputFormatUi
import com.music.bitchord.ui.player.PartyUi
import com.music.bitchord.ui.player.PlayerHost
import com.music.bitchord.ui.player.PlayerPlatform
import com.music.bitchord.ui.player.PlayerSettingsSource
import com.music.bitchord.ui.player.SystemVolume
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Desktop [PlayerHost] installed into `:sharedUi`'s [PlayerPlatform] so shared
 * player components such as [com.music.bitchord.ui.player.SyncedLyricsPanel]
 * run natively on macOS, Windows, and Linux.
 */
object DesktopPlayerHost : PlayerHost {
    private val lastScreenFlow = MutableStateFlow(LastPlayerScreen.MAIN)
    private val lyricsOffsetFlow = MutableStateFlow(0)
    private val volumeLevelFlow = MutableStateFlow(0.85f)

    override val settings: PlayerSettingsSource = object : PlayerSettingsSource {
        override val animatedCanvas: StateFlow<Boolean> = DesktopEchoPreferences.animatedArtwork
        override val audioQualityCellular: StateFlow<AudioQuality> = MutableStateFlow(AudioQuality.HIGH)
        override val audioQualityWifi: StateFlow<AudioQuality> = MutableStateFlow(AudioQuality.HIGH)
        override val canvasOverCellular: StateFlow<Boolean> = MutableStateFlow(false)
        override val fullBleedArtwork: StateFlow<Boolean> = DesktopEchoPreferences.fullBleedArtwork
        override val showTotalDuration: StateFlow<Boolean> = MutableStateFlow(true)
        override val hideSongStatus: StateFlow<Boolean> = MutableStateFlow(false)
        override val hideLyricsPreview: StateFlow<Boolean> = MutableStateFlow(false)
        override val showQueueHistory: StateFlow<Boolean> = MutableStateFlow(false)
        override val hideVolumeBar: StateFlow<Boolean> = MutableStateFlow(false)
        override val hideStatusBar: StateFlow<Boolean> = MutableStateFlow(false)
        override val lastPlayerScreen: StateFlow<LastPlayerScreen> = lastScreenFlow
        override val playerTheme: StateFlow<PlayerTheme> = MutableStateFlow(PlayerTheme.SIMPLE)
        override val lyricsBlur: StateFlow<Boolean> = MutableStateFlow(true)
        override val lyricsOffsetMs: StateFlow<Int> = lyricsOffsetFlow
        override val lyricsSourceOrder: StateFlow<List<LyricsSource>> = MutableStateFlow(LyricsSource.entries)
        override val meteredConnection: StateFlow<Boolean?> = MutableStateFlow(false)
        override val streamCeilingOverride: StateFlow<AudioQuality?> = MutableStateFlow(null)
        override val preferUsbDac: StateFlow<Boolean> = MutableStateFlow(false)
        override val disableSpotifyCanvas: StateFlow<Boolean> = MutableStateFlow(true)
        override val prioritizeSpotifyCanvas: StateFlow<Boolean> = MutableStateFlow(false)
        override val reduceAnimation: StateFlow<Boolean> = MutableStateFlow(false)
        override val reduceDynamicBlur: StateFlow<Boolean> = MutableStateFlow(false)
        override val disableBlendEffects: StateFlow<Boolean> = MutableStateFlow(false)
        override val showNerdStats: StateFlow<Boolean> = MutableStateFlow(false)
        override val showBestPart: StateFlow<Boolean> = MutableStateFlow(false)
        override val showListenTogetherButton: StateFlow<Boolean> = MutableStateFlow(false)
        override val smartAnalysis: StateFlow<SmartAnalysis> = MutableStateFlow(SmartAnalysis())
        override val automixDetail: StateFlow<String?> = MutableStateFlow(null)
        override val smartFadeEnabled: StateFlow<Boolean> = MutableStateFlow(false)
        // Art / mini-player art transitions: listener's persisted choice,
        // both ON by default (Settings → Crossmix & Art).
        override val autoMixArtwork: StateFlow<AutoMixArtworkPreferences> =
            DesktopEchoPreferences.artwork
        override val smartMixInProgress: StateFlow<Boolean> = MutableStateFlow(false)
        override val smartMixBlend: StateFlow<MixBlend?> = MutableStateFlow(null)
        override val smartMixView: StateFlow<MixTransitionView?> = MutableStateFlow(null)
        override val smartMixProgress: StateFlow<Float> = MutableStateFlow(0f)
        override val smartMixPreview: StateFlow<MixTransitionView?> = MutableStateFlow(null)
        override val smartTransitionWindow: StateFlow<TransitionWindow?> = MutableStateFlow(null)
        override val spotifyCanvasAutoHide: StateFlow<Boolean> = MutableStateFlow(true)
        override val syncedLyrics: StateFlow<Boolean> = MutableStateFlow(true)
        override val translationLanguage: StateFlow<String> = MutableStateFlow("")
        override val versionAlignmentInProgress: StateFlow<Boolean> = MutableStateFlow(false)

        override fun setLastPlayerScreen(value: LastPlayerScreen) {
            lastScreenFlow.value = value
        }

        override fun setLyricsOffsetMs(value: Int) {
            lyricsOffsetFlow.value = value
        }

        override fun setMixViewOpen(open: Boolean) = Unit
    }

    override fun cachedCanvas(song: Song): CanvasArtwork? = null
    override suspend fun canvasFor(song: Song): CanvasArtwork? = null

    @Composable
    override fun CanvasVideo(spec: CanvasVideoSpec, modifier: Modifier) = Unit

    @Composable
    override fun rememberRemoteArtworkUrl(song: Song?): String? {
        // Local tracks imported before embedded covers were extracted (or
        // opened by any other route) carry no thumbnail; resolve the
        // file's own cover here so the player/queue/mini all show it.
        // Cache hits are an exists() check; a miss walks the tag once.
        val localPath = song?.localPath
        val resolved = remember(song?.videoId, song?.thumbnailUrl, localPath) {
            song?.thumbnailUrl ?: localPath?.let { path ->
                runCatching { com.music.wavr.desktop.LocalEmbeddedArt.coverUriFor(java.io.File(path)) }
                    .getOrNull()
            }
        }
        return resolved
    }

    /** Toast sink for sharedUi notices (lyrics translate/romanize feedback); set by the app state. */
    var messageHandler: ((String) -> Unit)? = null

    override val volume: SystemVolume = object : SystemVolume {
        override val level: StateFlow<Float> = volumeLevelFlow
        override fun set(level: Float) {
            val clamped = level.coerceIn(0f, 1f)
            volumeLevelFlow.value = clamped
            // The Now Playing volume bar drives this; without the engine call
            // it moved on screen and changed nothing audible.
            engineRef?.setVolume((clamped * 100f).toInt())
        }
        override fun refresh() {
            engineRef?.state?.value?.let { volumeLevelFlow.value = it.volume / 100f }
        }
    }

    @Composable
    // Desktop plays through the system default output; listing it (active)
    // keeps the output drawer from opening empty. Switching devices is the
    // OS sound panel's job, so selecting the one row is a no-op by design.
    override fun rememberAudioOutputs(): List<AudioOutputDevice> = listOf(
        AudioOutputDevice(id = 0, name = "This PC", kind = com.music.bitchord.ui.player.AudioOutputKind.OTHER, isActive = true),
    )

    @Composable
    override fun rememberOutputPicker(onOpen: () -> Unit): () -> Unit = onOpen

    override fun selectAudioOutput(id: Int?) = Unit

    override val outputFormat: StateFlow<OutputFormatUi> = MutableStateFlow(OutputFormatUi(summary = "mpv audio"))
    override val party: StateFlow<PartyUi> = MutableStateFlow(PartyUi())

    override suspend fun translateLyrics(
        trackId: String,
        lines: List<LyricLine>,
        targetLanguageTag: String,
    ): LyricsTranslationResult = LyricsTranslationResult.Unavailable

    override suspend fun romanizeLyrics(
        trackId: String,
        lines: List<LyricLine>,
        targetLanguageTag: String,
    ): LyricsRomanizationResult = LyricsRomanizationResult.Unavailable

    override fun showMessage(message: String) {
        messageHandler?.invoke(message)
    }

    @Composable
    override fun AudioPipelineDialog(hazeState: HazeState, isPlaying: Boolean, onDismiss: () -> Unit) {
        val engineState = engineRef?.state?.collectAsState()?.value
        Dialog(onDismissRequest = onDismiss) {
            Column(
                modifier = Modifier
                    .background(Color(0xFF141416), RoundedCornerShape(20.dp))
                    .padding(22.dp),
            ) {
                Text(
                    "Audio pipeline",
                    color = Color(0xFFF6F3EC),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.padding(top = 10.dp))
                val track = engineState?.currentTrack
                Text(
                    listOfNotNull(
                        track?.let { "Track: ${it.title} — ${it.artist}" },
                        "Output: This PC (system default)",
                        "Engine: ${outputFormat.value.summary}",
                        engineState?.let { "Volume: ${it.volume}%" + if (it.isMuted) " (muted)" else "" },
                        if (isPlaying) "Playing" else "Paused",
                    ).joinToString("\n"),
                    color = Color(0xFFD8C3A5),
                    fontSize = 13.sp,
                )
                Spacer(Modifier.padding(top = 16.dp))
                Text(
                    "Close",
                    color = Color(0xFFD8C3A5),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .background(Color(0x33D8C3A5), CircleShape)
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
    }
    // --- Music video (embedded libmpv software render) ----------------------

    private var engineRef: MpvPlayerEngine? = null

    /** Compose-observable mirror of the engine's video-mode flag, so sharedUi
     *  recomposes the moment the listener switches between Video and Audio. */
    private val videoModeVisible = mutableStateOf(false)

    private val videoAspectFlow = MutableStateFlow(16f / 9f)

    /** Wires the playback engine in; called once from the app state. */
    fun attach(engine: MpvPlayerEngine) {
        engineRef = engine
    }

    /** Mirrors [DesktopPlaybackState.videoMode] into Compose state. */
    fun setVideoMode(on: Boolean) {
        videoModeVisible.value = on
    }

    override val musicVideoSupported: Boolean
        get() = videoSupported

    // Not a lazy: a failed first probe (libmpv not found yet, render context
    // refused) must not brand video unsupported for the whole run -- that is
    // exactly how the Windows build ended up thumbnail-only with no way back.
    // Success is cached; failure is retried on the next query.
    @Volatile private var videoSupportedCache: Boolean = false
    private val videoSupported: Boolean
        get() = videoSupportedCache || MpvVideoCore.supported().also { videoSupportedCache = it }

    override fun showsMusicVideoPicture(videoId: String): Boolean = videoModeVisible.value

    override val musicVideoAspect: StateFlow<Float> = videoAspectFlow

    /**
     * The playing video's picture, rendered by [MpvVideoCore]. Mirrors the
     * Android app's design: the main player keeps the audio, this surface
     * decodes the matching video stream muted and follows the audio clock.
     */
    @Composable
    override fun MusicVideo(
        videoId: String,
        fit: Boolean,
        onRenderedChanged: (Boolean) -> Unit,
        modifier: Modifier,
    ) {
        val engine = engineRef ?: return
        val core = MpvVideoCore.shared
        val playback by engine.state.collectAsState()
        var frame by remember(videoId) { mutableStateOf<ImageBitmap?>(null) }
        var announced by remember(videoId) { mutableStateOf(false) }
        // Only frames decoded for THIS video may show: the core keeps the
        // previous clip's last bitmap in latestFrame across a load, and
        // announcing that stale frame hid the loading state (and could flash
        // the wrong picture) on every convert.
        var loadAccepted by remember(videoId) { mutableStateOf(false) }
        var staleFrame by remember(videoId) { mutableStateOf<ImageBitmap?>(null) }

        LaunchedEffect(videoId) {
            announced = false
            loadAccepted = false
            onRenderedChanged(false)
            frame = null
            val local = engine.state.value.currentTrack
                ?.takeIf { it.videoId == videoId }
                ?.localPath
            // A prefetched load's existing frame IS this video's picture and
            // may show at once; any other pre-load bitmap is the last clip's.
            staleFrame = if (core.isLoaded(videoId)) null else core.latestFrame.value
            if (core.load(videoId, local)) {
                loadAccepted = true
                // A prefetched picture is already decoded and paused: seek it
                // onto the audio clock and let it run in the same breath, so
                // tap-to-picture is one seek, not a resolve + load + seek.
                // Position 0 during the convert swap's audio reload is not a
                // real playhead yet -- leave the prefetched frame where it is
                // and let the drift guard land it once audio is playing.
                val posMs = engine.state.value.positionMs
                if (posMs > 0L) core.seekToSeconds(posMs / 1000.0)
                core.setPaused(!engine.state.value.isPlaying)
            }
        }

        LaunchedEffect(playback.isPlaying) {
            core.setPaused(!playback.isPlaying)
        }

        // Drift guard: audio owns the clock; re-sync the picture when it
        // wanders (Android does the same dance). Only while playing, and
        // generously: every seek pauses rendering briefly to let mpv settle.
        LaunchedEffect(videoId) {
            while (true) {
                if (engine.state.value.isPlaying && core.renderedFrame) {
                    val audioPos = engine.state.value.positionMs / 1000.0
                    val videoPos = core.positionSeconds()
                    if (kotlin.math.abs(audioPos - videoPos) > 0.5) {
                        core.seekToSeconds(audioPos)
                    }
                }
                kotlinx.coroutines.delay(500)
            }
        }

        BoxWithConstraints(modifier) {
            val w = constraints.maxWidth
            val h = constraints.maxHeight
            LaunchedEffect(videoId, w, h) {
                core.setTargetSize(w, h)
            }
            val latest = core.latestFrame.value
            LaunchedEffect(latest, loadAccepted) {
                if (latest != null && loadAccepted && latest !== staleFrame) {
                    frame = latest
                    if (core.streamAspect > 0f) videoAspectFlow.value = core.streamAspect
                    if (!announced) {
                        announced = true
                        onRenderedChanged(true)
                    }
                }
            }
            frame?.let {
                Image(
                    bitmap = it,
                    contentDescription = null,
                    contentScale = if (fit) ContentScale.Fit else ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }

    fun install() {
        PlayerPlatform.install(this)
    }
}
