package com.music.bitchord.ui.player

import android.content.Context
import android.view.TextureView
import android.view.ViewGroup
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.metrolist.innertubex.extraction.StreamResolveException
import com.music.bitchord.data.Http
import com.music.bitchord.data.TrackLog
import com.music.bitchord.data.innertube.InnerTubeXResolver
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.playback.ChunkedDataSource
import com.music.bitchord.playback.MusicOnlyPlayback
import com.music.bitchord.playback.toSong
import com.music.bitchord.ui.rememberIsForeground
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.isActive
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A music video's picture, the way the web player's videoDeck plays one: a
 * second ExoPlayer, video only and silent, held to the main player's clock.
 *
 * The audio is untouched — it stays in [com.music.bitchord.playback.PlaybackService]
 * with everything that runs on it (the cache, the EQ, crossfade, Listen
 * Together) — and stays the clock. The picture follows it: its rate nudged a
 * few percent for small drift, a seek for a large one. It streams only while a
 * surface wants it, so a music video playing with the screen off or the player
 * shut costs no more data than the song.
 *
 * Surfaces take turns holding the one decoder, the last one mounted in front —
 * the full player over the mini player, the landscape player over either — as
 * only one of them is ever on screen at a time.
 */
@OptIn(UnstableApi::class)
object MusicVideoEngine {

    private const val TAG = "MusicVideo"

    /**
     * Past this the picture jumps to the audio; under it, its rate is nudged.
     * Deliberately loose: at 200ms a high-ping connection spent its life
     * seek-buffer-seek (drift -3s, a range request for every jump, refused
     * ranges, seconds with no frame) instead of playing. A picture a few
     * hundred ms off, closing gently, reads as smooth; one that keeps
     * jumping to exact sync reads as broken.
     */
    private const val SEEK_DRIFT_MS = 750L

    /** The one seek that must land exact: convert/preload commit onto the audio. */
    private const val COMMIT_SEEK_DRIFT_MS = 250L
    private const val IGNORE_DRIFT_MS = 120L
    private const val SYNC_EVERY_MS = 500L

    /** Behind by more than this, rate-nudging can't close it: seek even unbuffered. */
    private const val SEEK_NUDGE_MAX_MS = 6_000L

    /** No second seek inside this, while the first is still landing. */
    private const val SEEK_COOLDOWN_MS = 8_000L

    /** A sync seek only lands where this much cushion is already buffered past it. */
    private const val SEEK_BUFFER_CUSHION_MS = 2_000L

    /** Mid-play stalls at one height before stepping a rung down (720 -> 480 -> 360). */
    private const val STALLS_BEFORE_STEP_DOWN = 2

    /** How long the picture outlives its last surface: a rotation, a sheet reopened. */
    private const val RELEASE_GRACE_MS = 4_000L

    /** How long the convert tap waits on the picture check before letting the load judge. */
    private const val HAS_PICTURE_TIMEOUT_MS = 900L

    /** How long a preload waits for its audio swap before giving the decoder back. */
    private const val PRELOAD_EXPIRY_MS = 30_000L

    /**
     * Bounded ranges, for the same reason as the audio — see
     * [ChunkedDataSource]. Do not enlarge to cut range requests on a
     * high-ping connection: some clients' URLs are only authorised
     * 1 MiB at a time ("CDN 403 after 1 MiB"), so a bigger chunk is a
     * refused range, not fewer requests. Smoothness comes from the
     * buffer window and the quality cap instead.
     */
    private const val CHUNK_BYTES = 1L * 1024 * 1024

    /** A googlevideo URL lives about six hours; a resolved stream is reused well inside that. */
    private const val STREAM_TTL_MS = 60 * 60 * 1000L

    private val scope = MainScope()

    private var controller: Player? = null
    private var player: ExoPlayer? = null
    private class Surface(val view: TextureView, val priority: Int)

    private val surfaces = ArrayList<Surface>()

    /** The surface in front: the highest priority, the latest of equals. */
    private fun top(): TextureView? = surfaces.lastOrNull { s -> surfaces.none { it.priority > s.priority } }?.view

    /** The video loaded (or loading) into [player]. */
    private var loadedId: String? = null

    /**
     * The video actually handed to the decoder (setMediaSource done),
     * and the load generation that handed it over. [loadedId] alone
     * stamped "shown" for a load still resolving — or for the previous
     * track's frames after a fast skip (Cheema Y mismatch): a first
     * frame only counts when it is the decoder's own item.
     */
    private var decoderId: String? = null
    private var loadGeneration = 0

    /**
     * A picture loaded ahead of its audio swap (convert-to-video): buffered
     * and playing at the aligned moment while the catalogue audio is still
     * the current item, so the swap commits onto frames that are already
     * moving instead of starting the decoder then. [refresh] keeps it
     * through the wait; it expires if the swap never lands.
     */
    private var preloadedId: String? = null
    private var commitSeekPending = false

    /** The track a preload belongs to; a preload whose source moved on is dropped. */
    private var preloadedSourceId: String? = null

    /** Preload asked before any surface mounted: kept, not degraded to a URL warm. */
    private var pendingPreload: Triple<String, Long, String?>? = null
    private var preloadExpiryJob: Job? = null

    /** Picture-stream resolves already running, joined rather than repeated. */
    private val resolving = HashMap<String, Deferred<InnerTubeXResolver.VideoStream?>>()
    private var loadJob: Job? = null
    private var refreshJob: Job? = null
    private var syncJob: Job? = null
    private var releaseJob: Job? = null
    private var lastSeekAt = 0L
    private var lastSyncLogAt = 0L
    private var seekStartedAt = 0L

    /** Mid-play buffering stalls in the current load, for the step-down in [playerListener]. */
    private var stallsThisLoad = 0

    /** When the last counted stall landed; old stalls decay, they don't accumulate all song. */
    private var lastStallAt = 0L

    /** Actual height of the loaded stream (cap asked may be higher). */
    private var loadedHeight = 0

    /** How far ahead of the audio a seek is aimed: what the last one took to land. */
    private var seekLeadMs = 250L

    /** Resolved streams by video: the stream, the height it was asked at, and when. */
    private val streams = LinkedHashMap<String, Triple<InnerTubeXResolver.VideoStream, Int, Long>>()

    /**
     * Tracks with no picture to show, so a track change back to one doesn't ask
     * again — until the session changes, which can open an age gate.
     */
    private val noPicture = HashSet<String>()

    /** Videos the age gate stopped, asked as age-restricted from the start. */
    private val ageGated = HashSet<String>()

    /** Clients whose picture googlevideo refused mid-playback, by video. */
    private val refused = HashMap<String, MutableSet<String>>()

    /** The client that minted the loaded picture, for [refused]. */
    private var loadedProfile: String? = null

    init {
        // Signing in is what opens an age gate, so every "no picture" verdict
        // and every URL minted for the old session is owed a fresh ask.
        scope.launch {
            InnerTubeXResolver.sessionGeneration.drop(1).collect {
                noPicture.clear()
                streams.clear()
                refused.clear()
                refresh()
            }
        }
        scope.launch {
            AppSettings.preferMusicOnly.drop(1).collect { refresh() }
        }
    }

    private val _shownVideoId = MutableStateFlow<String?>(null)

    /** The video whose frames are on screen now, once its first one has landed. */
    val shownVideoId: StateFlow<String?> = _shownVideoId.asStateFlow()

    private val _frameOn = MutableStateFlow<TextureView?>(null)

    /** The surface the last frame was drawn to. */
    internal val frameOn: StateFlow<TextureView?> = _frameOn.asStateFlow()

    private val _quality = MutableStateFlow(MusicVideoQualityUi())

    /** The heights the loaded video offers, the held one, and the one on screen. */
    val quality: StateFlow<MusicVideoQualityUi> = _quality.asStateFlow()

    private var prefs: android.content.SharedPreferences? = null

    /** What the loaded stream was asked for, so a failed high one can step down once. */
    private var loadedCap = 0

    /** Videos whose held height wouldn't decode here, played at [AUTO_HEIGHT] instead. */
    private val stepDown = HashSet<String>()

    /** Fresh-URL re-extractions after a NewPipe refusal, by video. */
    private val newPipeRetries = HashMap<String, Int>()

    /** Cap a refused picture recovers at (lower than the one refused). */
    private val recoveryCap = HashMap<String, Int>()

    private val _playing = MutableStateFlow(false)

    /** Whether the audio the picture follows is playing — what keeps the screen awake. */
    val playing: StateFlow<Boolean> = _playing.asStateFlow()

    private val _aspect = MutableStateFlow(16f / 9f)

    /**
     * Last known aspect per video. [_aspect] alone carried the previous
     * track's shape into the next surface: expanding (or a track change)
     * laid the picture out at the old aspect, then jumped when
     * onVideoSizeChanged landed — the thumbnail size-jump glitch.
     * Restoring the video's own shape at claim/load makes the first
     * layout the final one.
     */
    private val aspectById = HashMap<String, Float>()

    /** The picture's width over its height. */
    val aspect: StateFlow<Float> = _aspect.asStateFlow()

    private val controllerListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = refresh()
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _playing.value = isPlaying
            sync()
        }
        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) = sync()
        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            // A seek on the audio: follow it at once rather than on the next tick.
            lastSeekAt = 0L
            sync()
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onRenderedFirstFrame() {
            // Only the decoder's own item may stamp shown: a frame from
            // the previous load (fast skip, unload race) must not mark
            // the new track's picture as rendered.
            if (decoderId == null || decoderId != loadedId) {
                TrackLog.d(TAG, "video: firstFrame ignored decoder=$decoderId loaded=$loadedId gen=$loadGeneration", about = loadedId.orEmpty())
                return
            }
            _frameOn.value = top()
            _shownVideoId.value = decoderId
            TrackLog.d(TAG, "video: firstFrame id=$decoderId gen=$loadGeneration", about = decoderId.orEmpty())
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            val width = videoSize.width * videoSize.pixelWidthHeightRatio
            if (width > 0f && videoSize.height > 0) {
                _aspect.value = width / videoSize.height
                loadedId?.let { aspectById[it] = _aspect.value }
                _quality.value = _quality.value.copy(activeHeight = videoSize.height)
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY && seekStartedAt > 0L) {
                val took = System.currentTimeMillis() - seekStartedAt
                seekLeadMs = ((seekLeadMs + took) / 2).coerceIn(0L, 500L)
                seekStartedAt = 0L
            }
            // Smooth over sharp: a picture that keeps stalling at this
            // height (high ping, held 1080p) steps one rung down and
            // resumes at the audio position, instead of atak-atak at a
            // height the connection cannot sustain. Only stalls after a
            // frame has shown count — the opening buffer is not a stall —
            // and the ladder floors at 360p, so this cannot loop.
            val id = loadedId
            // A BUFFERING right after our own seek is not a network
            // stall: ExoPlayer reports it even when the seek target
            // sits inside 30s+ of buffer (Bulleya: stall counted with
            // 31s and 82s buffered ahead, then 1080p stepped down to
            // the 720p already playing). Count only real starvation:
            // little buffered ahead, and not seek-induced.
            val aheadMs = (player?.bufferedPosition ?: 0L) - (player?.currentPosition ?: 0L)
            val seekAgeMs = System.currentTimeMillis() - lastSeekAt
            if (playbackState == Player.STATE_BUFFERING && id != null &&
                _shownVideoId.value == id && controller?.isPlaying == true &&
                loadedHeight > 360 && aheadMs < 2_000L && seekAgeMs > 3_000L
            ) {
                val nowMs = System.currentTimeMillis()
                if (nowMs - lastStallAt > 90_000L) stallsThisLoad = 0
                lastStallAt = nowMs
                stallsThisLoad++
                TrackLog.d(
                    TAG,
                    "video: stall $stallsThisLoad at ${loadedHeight}p bufferedTo=${player?.bufferedPosition}ms ahead=${aheadMs}ms seekAge=${seekAgeMs}ms",
                    about = id,
                )
                if (stallsThisLoad >= STALLS_BEFORE_STEP_DOWN) {
                    val lower = nextLowerCap(loadedHeight)
                    TrackLog.w(TAG, "video: repeated stalls; stepping ${loadedHeight}p -> ${lower}p", about = id)
                    recoveryCap[id] = lower
                    streams.remove(id)
                    load(id)
                    commitSeekPending = true
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val id = loadedId ?: return
            TrackLog.w(TAG, "video: playback failed at ${loadedCap}p (${error.errorCodeName})", about = id)
            streams.remove(id)
            // googlevideo turned this client's URL away: the next client in
            // InnerTubeX's catalog gets a turn, as the audio's probe does.
            val profile = loadedProfile
            // NewPipe refusal = expired URL, not a dead profile: skipping
            // NEWPIPE_VISIONOS here left only the exhausted InnerTubeX
            // catalog, so the picture died for the session (52 Bars 720p
            // BAD_HTTP, then no frame and the cover fallback). Re-extract
            // a fresh URL from the same profile, one rung lower.
            if (profile == "NEWPIPE_VISIONOS" && isRefusal(error)) {
                val retries = (newPipeRetries[id] ?: 0) + 1
                if (retries <= 2) {
                    newPipeRetries[id] = retries
                    // One rung down per refusal (720 -> 480 -> 360), not
                    // straight to 360p for a single refused range.
                    recoveryCap[id] = nextLowerCap(loadedCap)
                    TrackLog.w(
                        TAG,
                        "video: NEWPIPE_VISIONOS refused; fresh URL retry $retries at ${recoveryCap[id]}p",
                        about = id,
                    )
                    com.music.bitchord.data.innertube.StreamResolver.invalidateNewPipeVideo(id)
                    // Resume where it stopped: load starts at the live
                    // audio position and the commit seek pins the first
                    // frames to it — never a restart from zero.
                    load(id)
                    commitSeekPending = true
                    return
                }
            }
            if (profile != null && isRefusal(error)) {
                val skip = refused.getOrPut(id) { HashSet() }
                if (skip.add(profile) && skip.size <= MAX_REFUSED_CLIENTS) {
                    // A refused range at a high height is also a height
                    // problem: recover one rung lower, resuming at the
                    // audio position, not at the same height that just
                    // failed (1080p held -> refused -> 1080p again).
                    if (loadedCap > 360) recoveryCap[id] = nextLowerCap(loadedCap)
                    TrackLog.w(
                        TAG,
                        "video: $profile refused; asking the next client at ${recoveryCap[id] ?: loadedCap}p",
                        about = id,
                    )
                    InnerTubeXResolver.onVideoRefused()
                    load(id)
                    commitSeekPending = true
                    return
                }
            }
            // Above 1080p YouTube serves VP9 and AV1, which not every phone
            // decodes: one more try on the H.264 ladder before giving up.
            if (loadedCap > AUTO_HEIGHT && stepDown.add(id)) {
                load(id)
                commitSeekPending = true
                return
            }
            noPicture += id
            unload()
        }
    }

    /** The app's MediaController, whose position the picture follows. Main thread. */
    fun attach(controller: Player?) {
        if (this.controller === controller) return
        this.controller?.removeListener(controllerListener)
        this.controller = controller
        controller?.addListener(controllerListener)
        _playing.value = controller?.isPlaying == true
        refresh()
    }

    /**
     * Puts the picture on [view] until the returned release is called, unless
     * a surface of higher [priority] holds it — the full player's outranks the
     * mini player's, whichever was mounted last. Main thread.
     */
    internal fun claim(view: TextureView, priority: Int): () -> Unit {
        releaseJob?.cancel()
        surfaces.removeAll { it.view === view }
        surfaces += Surface(view, priority)
        val app = view.context.applicationContext
        if (prefs == null) {
            prefs = app.getSharedPreferences("music_video", Context.MODE_PRIVATE).also { stored ->
                val held = stored.getInt(KEY_QUALITY, 0).takeIf { it > 0 }
                _quality.value = _quality.value.copy(held = held)
            }
        }
        val exo = ensurePlayer(app)
        loadedId?.let { id -> aspectById[id]?.let { _aspect.value = it } }
        if (top() === view) {
            exo.setVideoTextureView(view)
            // Wanted-check first: a parked picture whose track is no
            // longer current (or a preload whose source moved on) must
            // not stamp shown on the new track. Returning from minimize
            // to the same decoder item counts as shown at once — no
            // spinner while the first frame re-lands on the new surface.
            val stillWanted = loadedId != null &&
                (wanted()?.videoId == loadedId ||
                    (loadedId == preloadedId &&
                        (preloadedSourceId == null ||
                            controller?.currentMediaItem?.mediaId == preloadedSourceId)))
            _frameOn.value =
                if (stillWanted && decoderId == loadedId &&
                    _shownVideoId.value == loadedId) view else null
            repaint()
        }
        pendingPreload?.let { (pendingId, pendingPos, pendingSource) ->
            if (pendingSource == null ||
                controller?.currentMediaItem?.mediaId == pendingSource ||
                wanted()?.videoId == pendingId
            ) {
                pendingPreload = null
                preloadPicture(pendingId, pendingPos, pendingSource)
            }
        }
        refresh()
        return release@{
            val wasTop = top() === view
            surfaces.removeAll { it.view === view }
            if (!wasTop) return@release
            if (_frameOn.value === view) _frameOn.value = null
            val next = top()
            if (next != null) {
                exo.setVideoTextureView(next)
                // Minimizing: hand the frame claim to the mini surface
                // at once, symmetric with claim()'s expand path. It was
                // only cleared, so the thumbnail fell back to the cover
                // and popped back to video when/if a first-frame event
                // re-fired on the new surface — the minimize flicker.
                // The composable fades over the cover underneath, so a
                // frame that has not landed yet is never a black box.
                if (loadedId != null && decoderId == loadedId &&
                    _shownVideoId.value == loadedId
                ) {
                    _frameOn.value = next
                }
                repaint()
            } else {
                exo.clearVideoTextureView(view)
                // Park, don't unload: minimizing used to stop() and clear
                // the item after the grace, so returning paid a full
                // re-resolve/re-prepare and a spinner. The item, its
                // buffer and the shown state stay; only playback and the
                // sync loop stop, so nothing streams in the background.
                // refresh() on the next claim resumes from the buffer,
                // and a track change while away still unloads via
                // refresh()'s wanted() check. The grace job only drops a
                // picture whose track is no longer the current one.
                exo.playWhenReady = false
                syncJob?.cancel()
                syncJob = null
                TrackLog.d(TAG, "video: surface gone; parked loaded=$loadedId", about = loadedId.orEmpty())
                releaseJob = scope.launch {
                    delay(RELEASE_GRACE_MS)
                    if (surfaces.isEmpty() && wanted()?.videoId != loadedId) unload()
                }
            }
        }
    }

    private fun ensurePlayer(context: Context): ExoPlayer = player ?: ExoPlayer.Builder(context)
        // Smooth over first-frame-fast. Starting on 500ms and resuming
        // after a stall on 3s meant a high-ping connection stalled,
        // resumed, and stalled again all song (video atak / FPS drop).
        // 1.5s to first frame and an 8s cushion after a rebuffer trade a
        // beat of opening wait for playback that stays playing; the
        // 30s/90s window is real readahead only with time-over-size on,
        // otherwise the default byte cap cut a 720p/1080p buffer far
        // short of the durations asked for. The 15s back buffer keeps a
        // backward drift seek inside already-fetched bytes instead of
        // paying a fresh (sometimes refused) range request for it.
        .setLoadControl(
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(30_000, 90_000, 1_500, 8_000)
                .setPrioritizeTimeOverSizeThresholds(true)
                .setBackBuffer(15_000, true)
                .build(),
        )
        .build()
        .apply {
            volume = 0f
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                .build()
            addListener(playerListener)
        }
        .also { player = it }

    /** A paused decoder handed a new surface draws nothing until asked to. */
    private fun repaint() {
        val exo = player ?: return
        if (!exo.playWhenReady && exo.playbackState != Player.STATE_IDLE) {
            exo.seekTo(exo.currentPosition)
        }
    }

    /** The track the picture should be of: the controller's, when it is a music video. */
    private fun wanted(): Song? {
        val song = controller?.currentMediaItem?.toSong() ?: return null
        return song.takeIf {
            it.isVideo && it.videoId !in noPicture && MusicOnlyPlayback.showsPicture(it.videoId)
        }
    }

    private val prefetching = HashSet<String>()

    /**
     * Resolves the next queue item's video ahead of its turn, so the picture
     * opens from a ready stream. Called from [refresh]; only while a surface shows.
     */
    private fun prefetchNext() {
        val c = controller ?: return
        if (surfaces.isEmpty() || !c.hasNextMediaItem()) return
        val next = runCatching { c.getMediaItemAt(c.nextMediaItemIndex).toSong() }.getOrNull() ?: return
        prefetch(next.videoId, next.isVideo)
    }

    private fun prefetch(videoId: String, isVideo: Boolean) {
        if (!isVideo || videoId in noPicture || videoId == loadedId || videoId in prefetching) return
        val cap = capFor(videoId)
        if (cachedStream(videoId, cap) != null) return
        prefetching += videoId
        scope.launch {
            try {
                resolveStream(videoId, cap)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Best effort: the load asks again when its turn comes.
            } finally {
                prefetching -= videoId
            }
        }
    }

    /**
     * [videoId]'s picture stream, from cache or one shared resolve: the
     * prefetch, the convert tap's [hasPicture] and the load itself used to
     * each start their own extraction of the same stream and wait on their
     * own copy. Main thread (the map is only touched there); the extraction
     * itself runs on IO inside [resolve].
     */
    private suspend fun resolveStream(
        videoId: String,
        cap: Int,
    ): InnerTubeXResolver.VideoStream? {
        cachedStream(videoId, cap)?.let { return it }
        val key = "$videoId|$cap"
        val running = resolving.getOrPut(key) {
            scope.async {
                // Hard bound: plain-then-age-restricted extraction serially
                // timing out left Convert on a spinner for 14s+. Past the
                // bound, retry once at 360p which extracts far more often.
                // 12s: the NewPipe failsafe under an exhausted InnerTubeX
                // needs room; working clients return long before this.
                val first = try {
                    withTimeoutOrNull(12_000L) { resolve(videoId, cap) }
                } catch (e: StreamResolveException) {
                    TrackLog.w(TAG, "video: picture resolve failed (${e.reason}); retrying one rung down", about = videoId)
                    null
                }
                var askedCap = cap
                // One rung down, not straight to 360p: a slow 1080p
                // resolve used to land a blurry 360p picture for the
                // whole session even though 720p extracts fine.
                val stream = first ?: if (cap > 360) {
                    val lower = nextLowerCap(cap)
                    TrackLog.w(TAG, "video: picture resolve slow for $videoId; retrying at ${lower}p", about = videoId)
                    askedCap = lower
                    try { withTimeoutOrNull(12_000L) { resolve(videoId, lower) } }
                    catch (e: StreamResolveException) { null }
                } else null
                stream?.also {
                    // Cached under the height actually asked for: a 360p
                    // slow-retry stream filed as held 720p was served as
                    // satisfying the held quality for the whole TTL.
                    streams[videoId] = Triple(it, askedCap, System.currentTimeMillis())
                }
            }
        }
        running.invokeOnCompletion { resolving.remove(key, running) }
        return running.await()
    }

    /**
     * Whether [videoId] has a real picture (not a cover held still), so a video
     * switch isn't offered for nothing. A failed lookup counts as yes: the
     * load itself is the judge then.
     */
    suspend fun hasPicture(videoId: String): Boolean {
        if (videoId in noPicture) return false
        val cap = capFor(videoId)
        // Bounded, and joined to any resolve already running: this check
        // sits on the convert tap, ahead of the swap, and an unbounded
        // extraction here was seconds of the tap-to-picture wait. Past the
        // bound the answer is the same as a failed lookup's — yes, and the
        // load (which joins the same resolve) is the judge.
        val outcome = withTimeoutOrNull(HAS_PICTURE_TIMEOUT_MS) {
            runCatching { resolveStream(videoId, cap) }
        } ?: return true
        val stream = outcome.getOrElse { e ->
            if (e is CancellationException) throw e
            return true
        }
        if (stream == null) {
            // Transient extractor failure, not proof of no picture — the
            // same answer as a failed/timed-out lookup above: yes, and
            // the load is the judge. Returning false here made Convert
            // report "no distinct video" for a proved official video
            // whenever extraction hiccuped (no playable clients), and
            // the caller greyed the menu for the session.
            return true
        }
        if (stream.aspect < MIN_VIDEO_ASPECT) {
            noPicture += videoId
            return false
        }
        return true
    }

    /** Warms [videoId]'s picture stream ahead of a convert-to-video tap. */
    fun prefetchPicture(videoId: String) = prefetch(videoId, isVideo = true)

    /**
     * Loads [videoId]'s picture into the decoder at [positionMs] — the
     * aligned moment in the video — while the audio swap is still being
     * prepared, so buffering overlaps the swap instead of starting after
     * it. Main thread. Without a surface or a player there is nothing to
     * preload into, and the stream warm is all that happens.
     */
    /** Drops a preload whose swap was called off (no picture after all). */
    fun cancelPreload(videoId: String) {
        if (preloadedId == videoId && wanted()?.videoId != videoId) unload()
    }

    fun preloadPicture(videoId: String, positionMs: Long, sourceId: String? = null) {
        if (videoId in noPicture) return
        if (loadedId == videoId) return
        if (surfaces.isEmpty() || player == null) {
            // Store the intent: degrading to a URL warm meant the
            // decoder never got an item and no frame ever landed.
            pendingPreload = Triple(videoId, positionMs, sourceId)
            prefetchPicture(videoId)
            return
        }
        pendingPreload = null
        load(videoId, startPositionMs = positionMs, preload = true)
        // After load(): its unload() nulls the source tie.
        preloadedSourceId = sourceId
        preloadExpiryJob?.cancel()
        preloadExpiryJob = scope.launch {
            delay(PRELOAD_EXPIRY_MS)
            if (preloadedId == videoId && wanted()?.videoId != videoId &&
                controller?.currentMediaItem?.mediaId != preloadedSourceId) unload()
        }
    }

    /** A preload is only kept while its source track is still current. */
    private fun preloadStillTied(): Boolean =
        loadedId != null && loadedId == preloadedId &&
            (preloadedSourceId == null ||
                controller?.currentMediaItem?.mediaId == preloadedSourceId ||
                wanted()?.videoId == loadedId)

    private fun refresh() {
        prefetchNext()
        val song = if (surfaces.isEmpty()) null else wanted()
        if (song == null) {
            // A preload waiting on its audio swap is kept, not dropped for
            // not being wanted yet — but only while its source track is
            // still current; a skip away drops it instead of showing the
            // old song's picture over the new one.
            if (preloadStillTied() && surfaces.isNotEmpty()) return
            // The picture is kept through the grace period after its last
            // surface goes; a track change to one with none drops it now.
            if (surfaces.isNotEmpty() || wanted()?.videoId != loadedId) unload()
            return
        }
        if (song.videoId == loadedId) {
            // Resume only the decoder's own item. A loadedId whose load
            // never reached the decoder (resolve failed/cancelled) is
            // not a picture to resume — reload it instead of syncing a
            // stale frame under this track's name.
            if (decoderId != loadedId && loadJob?.isActive != true) {
                load(song.videoId)
                return
            }
            TrackLog.d(TAG, "video: resuming loaded picture, no reload", about = song.videoId)
            // The swap landed on the preload: it is the picture now.
            val wasPreload = preloadedId != null
            preloadedId = null
            preloadedSourceId = null
            preloadExpiryJob?.cancel()
            // Convert landed: picture must jump to where audio is NOW,
            // not where it was at tap/preload time. Only a preload
            // landing arms this: arming it on every resume made
            // commit seeks oscillate +-470ms and each seek's
            // BUFFERING counted as a stall (Bulleya downgrade).
            if (wasPreload) commitSeekPending = true
            startSync()
            sync()
            return
        }
        load(song.videoId)
    }

    /**
     * Holds the picture at [height] from now on, or lets it choose with null —
     * the web player's quality box. The playing video reloads at once, at the
     * moment the audio is at.
     */
    fun setQuality(height: Int?) {
        prefs?.edit()?.apply {
            if (height == null) remove(KEY_QUALITY) else putInt(KEY_QUALITY, height)
        }?.apply()
        _quality.value = _quality.value.copy(held = height)
        val id = loadedId ?: return
        streams.remove(id)
        stepDown.remove(id)
        recoveryCap.remove(id)
        newPipeRetries.remove(id)
        load(id)
    }

    /** One rung down the smooth ladder; floors at 360p. */
    private fun nextLowerCap(cap: Int): Int = when {
        cap > 720 -> 720
        cap > 480 -> 480
        else -> 360
    }

    /** The height asked for: the held one, else what Auto opens at for this connection. */
    private fun capFor(videoId: String): Int {
        recoveryCap[videoId]?.let { return it }
        val metered = AppSettings.meteredConnection.value == true
        val auto = if (metered) METERED_HEIGHT else AUTO_HEIGHT
        val held = _quality.value.held ?: return auto
        // A held height is the listener's explicit pick and wins, up
        // to 1080p: clamping it to AUTO_HEIGHT made the menu say
        // FullHD while a 720p stream played (blurry on a 1080p+
        // screen). The stall risk is already covered — two stalls or
        // a refusal step this video down a rung (stepDown/recoveryCap)
        // and re-picking quality clears that. Above 1080p the codec
        // risk (VP9/AV1-only rungs) is not worth it on a phone.
        return if (videoId in stepDown) minOf(held, AUTO_HEIGHT) else minOf(held, 1080)
    }

    /** A refusal from googlevideo itself, as opposed to a decoder or network failure. */
    private fun isRefusal(error: PlaybackException): Boolean =
        generateSequence<Throwable>(error) { it.cause }
            .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
            .any { it.responseCode in REFUSAL_CODES }

    /**
     * [videoId]'s picture, asked plainly and then — when that found nothing —
     * as age-restricted, which InnerTubeX needs told: see
     * [InnerTubeXResolver.extractVideo]. A video that needed it is asked that
     * way from the start next time.
     */
    private suspend fun resolve(videoId: String, cap: Int): InnerTubeXResolver.VideoStream? {
        val skip = refused[videoId].orEmpty().toSet()
        if (videoId !in ageGated || skip.isNotEmpty()) {
            val plain = try {
                withContext(Dispatchers.IO) { InnerTubeXResolver.extractVideo(videoId, cap, skip) }
            } catch (e: StreamResolveException) {
                if (e.reason !in ESCALATED_REASONS) throw e
                null
            }
            if (plain != null) return plain
            // Clients already minted and refused: exhaustion is not an
            // age gate, and a second full catalog walk only doubles the
            // warm-up before the same miss.
            if (skip.isNotEmpty()) return null
            TrackLog.d(TAG, "video: nothing asked plainly; asking as age-restricted", about = videoId)
        }
        return withContext(Dispatchers.IO) {
            InnerTubeXResolver.extractVideo(videoId, cap, skip, ageRestricted = true)
        }?.also { ageGated += videoId }
    }

    private fun load(
        videoId: String,
        startPositionMs: Long? = null,
        preload: Boolean = false,
    ) {
        // Reloading the picture already on screen (quality change, client retry): keep its last frame up meanwhile.
        unload(keepPicture = videoId == loadedId && _shownVideoId.value == videoId)
        val generation = ++loadGeneration
        stallsThisLoad = 0
        loadedId = videoId
        if (preload) preloadedId = videoId
        val cap = capFor(videoId)
        loadedCap = cap
        loadJob = scope.launch {
            val stream = try {
                resolveStream(videoId, cap)
            } catch (e: CancellationException) {
                throw e
            } catch (e: StreamResolveException) {
                TrackLog.w(TAG, "video: no picture (${e.reason}): ${e.message}", about = videoId)
                if (loadedId != videoId) return@launch
                loadedId = null
                // Settled until something changes it: the age gate by a sign-in
                // (which clears [noPicture]), the rest not at all. A network
                // failure is asked again on the next surface or track change.
                if (e.reason != StreamResolveException.Reason.NETWORK &&
                    e.reason != StreamResolveException.Reason.NO_PLAYABLE_STREAM &&
                    e.reason != StreamResolveException.Reason.UNAVAILABLE
                ) noPicture += videoId
                return@launch
            } catch (e: Exception) {
                // Not remembered as pictureless: the next surface or track
                // change asks again.
                TrackLog.w(TAG, "video: couldn't resolve the picture: ${e.message}", about = videoId)
                if (loadedId == videoId) loadedId = null
                return@launch
            }
            if (loadedId != videoId || generation != loadGeneration) return@launch
            // A catalogue track's "video" is its cover held still; nothing to show.
            if (stream == null || stream.aspect < MIN_VIDEO_ASPECT) {
                // Only a proved still-cover aspect settles pictureless;
                // a null stream is a transient extractor/probe miss and
                // the next surface or track change asks again.
                if (stream != null) noPicture += videoId
                loadedId = null
                return@launch
            }
            val exo = player ?: return@launch
            val upstream = OkHttpDataSource.Factory(Http.client)
                .setDefaultRequestProperties(stream.headers)
            val source = ProgressiveMediaSource.Factory(ChunkedDataSource.Factory(upstream, CHUNK_BYTES))
                // Two retries for a transient network failure (a ping
                // spike timing a range out used to kill the picture and
                // pay a whole client switch + re-extract). A refused URL
                // still goes straight to onPlayerError: the default
                // policy does not retry 403/404/410/416.
                .setLoadErrorHandlingPolicy(
                    androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy(2),
                )
                .createMediaSource(MediaItem.fromUri(stream.url))
            if (stream.aspect > 0f) {
                _aspect.value = stream.aspect
                aspectById[videoId] = stream.aspect
            }
            _quality.value = _quality.value.copy(heights = stream.heights, activeHeight = stream.height)
            loadedHeight = stream.height
            loadedProfile = stream.profileId
            TrackLog.d(
                TAG,
                "video: loaded cap=${cap}p height=${stream.height}p held=${_quality.value.held} profile=${stream.profileId}",
                about = videoId,
            )
            val audioNow = controller?.currentPosition?.coerceAtLeast(0L) ?: 0L
            val start = if (preload && wanted()?.videoId == videoId) {
                // Swap already landed while resolving: tap-time start is stale.
                commitSeekPending = true
                audioNow
            } else {
                startPositionMs?.coerceAtLeast(0L) ?: audioNow
            }
            TrackLog.d(TAG, "video: preload start=${start}ms audio=${audioNow}ms stale=${audioNow-start}ms", about = videoId)
            decoderId = videoId
            exo.setMediaSource(source, start + seekLeadMs)
            // A preload plays from the aligned moment at the audio's rate,
            // so its frames are already moving in step when the swap lands;
            // sync() only takes over once the video is the current item,
            // because until then the controller's clock is the catalogue
            // cut's, not this one's.
            controller?.playbackParameters?.speed?.let { setSpeed(exo, it) }
            exo.playWhenReady = controller?.isPlaying == true && surfaces.isNotEmpty()
            exo.prepare()
            lastSeekAt = System.currentTimeMillis()
            seekStartedAt = lastSeekAt
            if (!preload || wanted()?.videoId == videoId) startSync()
            scheduleUrlRefresh(videoId, stream)
            // Frame watchdog: a warmed/probed stream that never renders
            // (no first frame, no error) sat black/blank for 20s+.
            // A fresh re-extract one rung down, resuming at the audio
            // position, instead of waiting for the cover fallback.
            // 8s, not 6: on a high-ping connection the first frame can
            // legitimately need longer, and reloading at 6s threw away
            // a buffer that was about to land (no frame at 7s in log).
            scope.launch {
                delay(8_000L)
                if (loadedId == videoId && generation == loadGeneration &&
                    _shownVideoId.value != videoId && surfaces.isNotEmpty() &&
                    (newPipeRetries[videoId] ?: 0) < 2
                ) {
                    TrackLog.w(
                        TAG,
                        "video: no frame in 8s; fresh ${nextLowerCap(cap)}p retry",
                        about = videoId,
                    )
                    newPipeRetries[videoId] = (newPipeRetries[videoId] ?: 0) + 1
                    recoveryCap[videoId] = nextLowerCap(cap)
                    streams.remove(videoId)
                    if (loadedProfile == "NEWPIPE_VISIONOS") {
                        com.music.bitchord.data.innertube.StreamResolver
                            .invalidateNewPipeVideo(videoId)
                    }
                    load(videoId)
                    commitSeekPending = true
                }
            }
        }
    }

    /**
     * Re-extracts the picture URL before googlevideo expires it, resuming
     * at the exact audio position, instead of waiting for the mid-play
     * refusal and recovering from a dead frame. The URL's own `expire`
     * stamp wins; otherwise refresh inside the stream cache TTL.
     */
    private fun scheduleUrlRefresh(
        videoId: String,
        stream: InnerTubeXResolver.VideoStream,
    ) {
        refreshJob?.cancel()
        val expireSec = Regex("[?&]expire=(\\d+)").find(stream.url)
            ?.groupValues?.get(1)?.toLongOrNull()
        val nowMs = System.currentTimeMillis()
        val refreshInMs = if (expireSec != null) {
            (expireSec * 1000L - 90_000L - nowMs).coerceIn(30_000L, 50 * 60_000L)
        } else {
            50 * 60_000L
        }
        refreshJob = scope.launch {
            delay(refreshInMs)
            if (loadedId != videoId || wanted()?.videoId != videoId ||
                surfaces.isEmpty()
            ) return@launch
            TrackLog.d(
                TAG,
                "video: proactive URL refresh for $videoId at ${controller?.currentPosition}ms",
                about = videoId,
            )
            streams.remove(videoId)
            if (loadedProfile == "NEWPIPE_VISIONOS") {
                com.music.bitchord.data.innertube.StreamResolver
                    .invalidateNewPipeVideo(videoId)
            }
            load(videoId)
            commitSeekPending = true
        }
    }

    private fun cachedStream(videoId: String, cap: Int): InnerTubeXResolver.VideoStream? {
        val (stream, askedCap, at) = streams[videoId] ?: return null
        // A stream warmed at Auto 720p must not satisfy a held
        // 1080p load for the whole TTL (blurry HD menu): re-resolve
        // at the held cap. Auto serving a lower warmed stream is
        // unchanged (fast/smooth opening).
        if (cap > 720 && stream.height in 1 until cap && askedCap < cap) return null
        if (System.currentTimeMillis() - at > STREAM_TTL_MS) {
            streams.remove(videoId)
            return null
        }
        // A warmed stream at or under the cap is a picture: a lower
        // cap mismatch (held quality read late, metered flip, 360
        // slow-retry) must not throw it away and pay a full
        // re-extraction that dies past the deadline. A stream ABOVE
        // the cap is not served, though: `height >= 360` here let a
        // warmed 1080p stream play straight through the 720p cap.
        // Height 0 is unknown, not over.
        if (stream.height <= cap) return stream
        return null
    }

    private fun unload(keepPicture: Boolean = false) {
        refreshJob?.cancel()
        refreshJob = null
        loadJob?.cancel()
        loadJob = null
        syncJob?.cancel()
        syncJob = null
        preloadExpiryJob?.cancel()
        preloadExpiryJob = null
        preloadedId = null
        commitSeekPending = false
        preloadedSourceId = null
        loadedId = null
        decoderId = null
        loadGeneration++
        loadedProfile = null
        if (!keepPicture) {
            _shownVideoId.value = null
            _frameOn.value = null
        }
        _quality.value = _quality.value.copy(heights = emptyList(), activeHeight = null)
        player?.let {
            it.stop()
            it.clearMediaItems()
        }
        while (streams.size > 8) streams.remove(streams.keys.first())
    }

    private fun startSync() {
        if (syncJob?.isActive == true) return
        syncJob = scope.launch {
            while (isActive) {
                sync()
                // Preload the next picture's stream while this one still
                // has ~30s to run, not only at the track change: on a
                // slow connection the resolve then overlaps the tail of
                // this song instead of opening the next one. prefetch()
                // is a no-op once the stream is cached or in flight.
                val c = controller
                if (c != null && c.isPlaying && c.duration > 0L) {
                    val remaining = c.duration - c.currentPosition
                    if (remaining in 1..30_000L) prefetchNext()
                }
                delay(SYNC_EVERY_MS)
            }
        }
    }

    /** Holds the picture to the audio: same play state, same rate, the same moment. */
    private fun sync() {
        // No surface (minimized / player shut): the picture is parked, item
        // and buffer kept. Controller events still arrive back here and
        // must not restart it — claim() + refresh() resume it on return.
        if (surfaces.isEmpty()) return
        val audio = controller ?: return
        val exo = player ?: return
        if (loadedId == null || exo.playbackState == Player.STATE_IDLE || exo.playbackState == Player.STATE_ENDED) return
        // A preload's clock is the video's while the controller still runs
        // the catalogue cut; holding it to that clock would seek it back by
        // the intro. It free-runs at the audio's rate until the swap lands.
        if (loadedId == preloadedId && wanted()?.videoId != loadedId) return
        val speed = audio.playbackParameters.speed
        val audioPos = audio.currentPosition
        val now = System.currentTimeMillis()
        if (!audio.isPlaying) {
            exo.playWhenReady = false
            setSpeed(exo, speed)
            // Paused: follow a scrub, but not every 40ms of it — a seek
            // per scrub tick is a range request per tick.
            if (abs(exo.currentPosition - audioPos) > 150L && now - lastSeekAt > 250L) seek(exo, audioPos)
            return
        }
        exo.playWhenReady = true
        val drift0 = exo.currentPosition - audioPos
        if (commitSeekPending && kotlin.math.abs(drift0) > COMMIT_SEEK_DRIFT_MS) {
            commitSeekPending = false
            // Lead only pays for an unbuffered target; inside the
            // buffer the seek lands instantly and the lead is pure
            // overshoot (+470ms oscillation, Bulleya).
            val lead = if (exo.bufferedPosition >= audioPos + SEEK_BUFFER_CUSHION_MS) 0L else seekLeadMs
            TrackLog.d(TAG, "video: commit seek drift=${drift0}ms -> ${audioPos + lead}ms", about = loadedId)
            seek(exo, audioPos + lead)
            return
        }
        if (commitSeekPending && kotlin.math.abs(drift0) <= COMMIT_SEEK_DRIFT_MS) commitSeekPending = false
        if (exo.playbackState == Player.STATE_BUFFERING) return
        val drift = exo.currentPosition - audioPos
        if (abs(drift) > SEEK_DRIFT_MS) {
            val lead = if (exo.bufferedPosition >= audioPos + SEEK_BUFFER_CUSHION_MS) 0L else seekLeadMs
            val target = audioPos + lead
            // Seeking to a moment the buffer hasn't reached throws the
            // cushion away and pays a fresh stall; when the picture is
            // only moderately behind (the usual buffering case, e.g.
            // drift -3s) closing the gap by rate is cheaper than
            // seek-buffer-seek. A seek still happens for a large gap,
            // for a target with real cushion already buffered past it,
            // or backwards (drift > 0) into the retained back buffer.
            val bufferedWithCushion = target + SEEK_BUFFER_CUSHION_MS <= exo.bufferedPosition
            if (abs(drift) > SEEK_NUDGE_MAX_MS || bufferedWithCushion || drift > 0L) {
                if (now - lastSeekAt > SEEK_COOLDOWN_MS) {
                    TrackLog.d(
                        TAG,
                        "video: sync seek drift=${drift}ms bufferedTo=${exo.bufferedPosition}ms",
                        about = loadedId,
                    )
                    seek(exo, target)
                    return
                }
                // Seek deferred by cooldown: fall through to the rate
                // nudge instead of doing nothing for seconds.
            }
        }
        if (abs(drift) > IGNORE_DRIFT_MS && now - lastSyncLogAt > 2_000L) {
            lastSyncLogAt = now
            TrackLog.d(
                TAG,
                "video sync drift=${drift}ms lead=${seekLeadMs}ms bufferedTo=${exo.bufferedPosition}ms",
                about = loadedId,
            )
        }
        // Catch up (or wait) over about four seconds at most ±8%:
        // ±25% closing in a second, re-aimed every tick, was visible
        // as FPS judder. Gentle and steady reads as smooth.
        val nudge = if (abs(drift) > IGNORE_DRIFT_MS) (-drift / 4000f).coerceIn(-0.08f, 0.08f) else 0f
        setSpeed(exo, speed * (1f + nudge))
    }

    private fun seek(exo: ExoPlayer, positionMs: Long) {
        lastSeekAt = System.currentTimeMillis()
        seekStartedAt = lastSeekAt
        exo.seekTo(positionMs.coerceAtLeast(0L))
    }

    private fun setSpeed(exo: ExoPlayer, speed: Float) {
        // 1% hysteresis: smaller re-aims only churn the decoder's rate.
        if (abs(exo.playbackParameters.speed - speed) > 0.01f) {
            exo.playbackParameters = PlaybackParameters(speed)
        }
    }

    /** Narrower than this is a cover held still, not a picture worth showing. */
    private const val MIN_VIDEO_ASPECT = 1.2f

    /**
     * The smooth cap Auto opens at (see [capFor]). 720p opens fast
     * and holds sync; an explicit held HD pick asks up to 1080p and
     * steps back down here if it stalls.
     */
    private const val AUTO_HEIGHT = 720
    private const val METERED_HEIGHT = 720 // 480 read as broken on a phone screen; stalls step down to it
    private const val KEY_QUALITY = "quality"

    /** googlevideo's ways of refusing a URL/range: 416 is a refused range. */
    private val REFUSAL_CODES = setOf(403, 404, 410, 416)

    /** How many refused clients a picture is worth before it's given up — the audio's three. */
    private const val MAX_REFUSED_CLIENTS = 3

    /**
     * What the plain ask fails with when the age gate is why: InnerTubeX names
     * the gate only when no client answered at all, and otherwise reports the
     * clients that answered without a picture as no playable stream.
     */
    private val ESCALATED_REASONS = setOf(
        StreamResolveException.Reason.AGE_RESTRICTED,
        StreamResolveException.Reason.NO_PLAYABLE_STREAM,
    )
}

/**
 * Where the playing music video shows: [videoId]'s picture, fitted into or
 * cropped to these bounds. Shows nothing until a frame of that video has
 * landed here, so a caller keeps its still artwork underneath and the picture
 * fades in over it. Holds the picture only while the app is on screen.
 */
@OptIn(UnstableApi::class)
@Composable
internal fun AndroidMusicVideo(
    videoId: String,
    fit: Boolean,
    onRenderedChanged: (Boolean) -> Unit,
    modifier: Modifier,
    /** Which surface wins when two are mounted: the full player's, over the mini player's. */
    priority: Int = 1,
) {
    val foreground = rememberIsForeground()
    var view by remember { mutableStateOf<TextureView?>(null) }
    DisposableEffect(view, foreground, priority) {
        val target = view
        val release = if (target != null && foreground) MusicVideoEngine.claim(target, priority) else null
        onDispose { release?.invoke() }
    }

    val shown by MusicVideoEngine.shownVideoId.collectAsStateWithLifecycle()
    val frameOn by MusicVideoEngine.frameOn.collectAsStateWithLifecycle()
    val aspect by MusicVideoEngine.aspect.collectAsStateWithLifecycle()
    val rendered = view != null && frameOn === view && shown == videoId
    val playing by MusicVideoEngine.playing.collectAsStateWithLifecycle()

    // A video being watched keeps the screen awake, as any video player does —
    // only while it plays, and only on the surface its frames are reaching.
    val awake = rendered && playing
    LaunchedEffect(view, awake) { view?.keepScreenOn = awake }

    val report by rememberUpdatedState(onRenderedChanged)
    LaunchedEffect(rendered) { report(rendered) }
    DisposableEffect(Unit) { onDispose { report(false) } }

    // A short fade over the cover underneath, not a 0ms pop: a fresh
    // TextureView (every expand/minimize mounts one) has no frame for
    // its first moments, and snapping alpha to 1 showed that empty
    // surface as a black/transparent flash over the artwork. 180ms
    // covers the first frame landing; the cover is the fallback
    // throughout, and a parked picture is never reloaded for this.
    val alpha by animateFloatAsState(
        targetValue = if (rendered) 1f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "musicVideoAlpha",
    )

    Box(modifier.clipToBounds(), contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { context ->
                TextureView(context).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    // Blend rather than punch a hole: the still art stays
                    // visible underneath for the length of the fade.
                    isOpaque = false
                    this.alpha = 0f
                    view = this
                }
            },
            update = { it.alpha = alpha },
            onRelease = { if (view === it) view = null },
            // The picture at its own shape: letterboxed into the bounds, or
            // overflowing them and cropped by the clip above.
            modifier = Modifier.layout { measurable, constraints ->
                val width = constraints.maxWidth
                val height = if (constraints.hasBoundedHeight) {
                    constraints.maxHeight
                } else {
                    (width / aspect).roundToInt()
                }
                val boundsAspect = width.toFloat() / height.coerceAtLeast(1)
                val wider = boundsAspect > aspect
                val (w, h) = if (wider == fit) {
                    (height * aspect).roundToInt() to height
                } else {
                    width to (width / aspect).roundToInt()
                }
                val placeable = measurable.measure(Constraints.fixed(w.coerceAtLeast(1), h.coerceAtLeast(1)))
                layout(width, height) {
                    placeable.place((width - w) / 2, (height - h) / 2)
                }
            },
        )
    }
}
