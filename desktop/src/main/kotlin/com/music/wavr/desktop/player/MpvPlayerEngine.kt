package com.music.wavr.desktop.player

import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.innertube.StreamResolver
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.durationMillis
import com.music.bitchord.playback.PlaybackPosition
import com.music.bitchord.playback.QueueBuilder
import com.music.wavr.desktop.storage.DesktopOs
import com.music.wavr.desktop.storage.DesktopPaths
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.Closeable
import java.io.File
import java.util.UUID
import kotlin.math.roundToLong

enum class DesktopRepeatMode { OFF, ALL, ONE }

data class DesktopPlaybackState(
    val currentTrack: Song? = null,
    val queue: List<Song> = emptyList(),
    val queueIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volume: Int = 85,
    val isMuted: Boolean = false,
    val shuffleEnabled: Boolean = false,
    val repeatMode: DesktopRepeatMode = DesktopRepeatMode.OFF,
    val videoMode: Boolean = false,
    val mpvStatus: MpvStatus = MpvStatus(false, null, null, "Checking mpv..."),
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val karaokeEnabled: Boolean = false,
)

/**
 * Desktop playback engine powered by `mpv` JSON IPC + `:shared`'s [StreamResolver] and [QueueBuilder].
 * Updates both [state] and `:sharedUi`'s [playbackPosition] so word-synced lyrics run smoothly at 60fps.
 */
class MpvPlayerEngine(
    private val onTrackStarted: (Song) -> Unit = {},
) : Closeable {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(DesktopPlaybackState())
    val state: StateFlow<DesktopPlaybackState> = _state.asStateFlow()

    /** Shared playhead read by `:sharedUi`'s [com.music.bitchord.ui.player.SyncedLyricsPanel]. */
    val playbackPosition = PlaybackPosition()

    private var process: Process? = null
    private var ipc: MpvIpcClient? = null
    private var ipcFile: File? = null
    private var loadJob: Job? = null
    private var radioJob: Job? = null
    private var customMpvPath: String = ""
    private var autoplayEnabled: Boolean = true
    private var gaplessEnabled: Boolean = true
    private var currentStreamUrl: String? = null
    /** Seek asked for while mpv/IPC was not up yet; applied on file-loaded. */
    @Volatile private var pendingSeekMs: Long? = null
    /** One fresh-stream retry per track load, never a retry loop. */
    @Volatile private var errorRetriedFor: String? = null
    /** Guards the eof-reached + end-file double next() (queue skip). */
    @Volatile private var lastEofAdvanceAtMs: Long = 0L
    @Volatile private var lastEofTrackId: String? = null

    fun refreshMpvStatus(customPath: String = customMpvPath): MpvStatus {
        customMpvPath = customPath
        val status = MpvDiscovery.discover(customPath)
        _state.update { it.copy(mpvStatus = status) }
        return status
    }

    fun configure(
        customMpvPath: String,
        audioQualityKbps: Int,
        gapless: Boolean,
        autoplay: Boolean,
        videoMode: Boolean,
        volume: Int,
    ) {
        this.customMpvPath = customMpvPath
        this.gaplessEnabled = gapless
        this.autoplayEnabled = autoplay
        StreamResolver.maxKbps = { audioQualityKbps }
        val status = MpvDiscovery.discover(customMpvPath)
        _state.update {
            it.copy(
                mpvStatus = status,
                videoMode = videoMode,
                volume = volume.coerceIn(0, 100),
            )
        }
        ipc?.sendCommand("set_property", "volume", volume.coerceIn(0, 100))
    }

    fun playTracks(tracks: List<Song>, startIndex: Int = 0) {
        if (tracks.isEmpty()) return
        errorRetriedFor = null
        pendingSeekMs = null
        val idx = startIndex.coerceIn(0, tracks.lastIndex)
        _state.update {
            it.copy(
                queue = tracks,
                queueIndex = idx,
                errorMessage = null,
            )
        }
        loadIndex(idx)
    }

    fun playSingle(song: Song) {
        playTracks(listOf(song), 0)
    }

    fun addToQueue(song: Song) {
        _state.update { s ->
            if (s.queue.isEmpty()) {
                s.copy(queue = listOf(song), queueIndex = 0)
            } else {
                s.copy(queue = s.queue + song)
            }
        }
        if (_state.value.currentTrack == null) {
            loadIndex(0)
        }
    }

    fun playNext(song: Song) {
        _state.update { s ->
            if (s.queue.isEmpty() || s.queueIndex < 0) {
                s.copy(queue = listOf(song), queueIndex = 0)
            } else {
                val mutable = s.queue.toMutableList()
                mutable.add((s.queueIndex + 1).coerceAtMost(mutable.size), song)
                s.copy(queue = mutable)
            }
        }
        if (_state.value.currentTrack == null) {
            loadIndex(0)
        }
    }

    /**
     * Swaps everything after the playing track for [tracks] without touching
     * playback — starting radio from the song that is already on.
     */
    fun replaceUpcoming(tracks: List<Song>) {
        _state.update { s ->
            if (s.queueIndex < 0) {
                s.copy(queue = tracks, queueIndex = 0)
            } else {
                s.copy(queue = s.queue.take(s.queueIndex + 1) + tracks)
            }
        }
        if (_state.value.currentTrack == null && tracks.isNotEmpty()) {
            loadIndex(0)
        }
    }

    fun removeFromQueue(index: Int) {
        val current = _state.value
        if (index !in current.queue.indices) return
        val nextQueue = current.queue.toMutableList().apply { removeAt(index) }
        val nextIdx = when {
            nextQueue.isEmpty() -> -1
            index < current.queueIndex -> current.queueIndex - 1
            index == current.queueIndex -> current.queueIndex.coerceAtMost(nextQueue.lastIndex)
            else -> current.queueIndex
        }
        _state.update { it.copy(queue = nextQueue, queueIndex = nextIdx) }
        if (index == current.queueIndex) {
            if (nextIdx >= 0) loadIndex(nextIdx) else stop()
        }
    }

    /** Drag-reorder from the Now Playing queue; the playing track stays playing. */
    fun moveInQueue(from: Int, to: Int) {
        val current = _state.value
        if (from !in current.queue.indices || to !in current.queue.indices || from == to) return
        val nextQueue = current.queue.toMutableList().apply { add(to, removeAt(from)) }
        val nextIdx = when {
            current.queueIndex == from -> to
            from < current.queueIndex && to >= current.queueIndex -> current.queueIndex - 1
            from > current.queueIndex && to <= current.queueIndex -> current.queueIndex + 1
            else -> current.queueIndex
        }
        _state.update { it.copy(queue = nextQueue, queueIndex = nextIdx) }
    }

    /** Bulk remove from the Now Playing queue selection bar. */
    fun removeQueueEntries(identities: List<com.music.bitchord.data.model.QueueEntryIdentity>) {
        if (identities.isEmpty()) return
        val current = _state.value
        val occurrenceByIndex = IntArray(current.queue.size)
        val occurrences = HashMap<Pair<String, String?>, Int>()
        current.queue.forEachIndexed { index, song ->
            val key = song.videoId to song.queueEntryId
            val occurrence = occurrences[key] ?: 0
            occurrenceByIndex[index] = occurrence
            occurrences[key] = occurrence + 1
        }
        val wanted = identities.map { Triple(it.mediaId, it.queueEntryId, it.occurrence) }.toSet()
        val removeIdx = current.queue.indices.filter { i ->
            Triple(current.queue[i].videoId, current.queue[i].queueEntryId, occurrenceByIndex[i]) in wanted
        }.toSet()
        if (removeIdx.isEmpty()) return
        val nextQueue = current.queue.filterIndexed { i, _ -> i !in removeIdx }
        val removedBefore = removeIdx.count { it < current.queueIndex }
        val currentRemoved = current.queueIndex in removeIdx
        val nextIdx = when {
            nextQueue.isEmpty() -> -1
            currentRemoved -> (current.queueIndex - removedBefore).coerceAtMost(nextQueue.lastIndex)
            else -> current.queueIndex - removedBefore
        }
        _state.update { it.copy(queue = nextQueue, queueIndex = nextIdx) }
        if (currentRemoved) {
            if (nextIdx >= 0) loadIndex(nextIdx) else stop()
        }
    }

    fun clearQueue() {
        stop()
        _state.update { it.copy(queue = emptyList(), queueIndex = -1, currentTrack = null) }
    }

    fun jumpToQueueIndex(index: Int) {
        if (index in _state.value.queue.indices) {
            loadIndex(index)
        }
    }

    fun togglePlayPause() {
        val s = _state.value
        if (s.currentTrack == null && s.queue.isNotEmpty()) {
            loadIndex(s.queueIndex.coerceAtLeast(0))
            return
        }
        val activeIpc = ipc
        if (activeIpc != null && activeIpc.connected) {
            val nextPause = s.isPlaying
            activeIpc.sendCommand("set_property", "pause", nextPause)
            _state.update { it.copy(isPlaying = !nextPause) }
            playbackPosition.report(_state.value.positionMs, System.nanoTime(), !nextPause)
        } else if (s.currentTrack != null) {
            loadIndex(s.queueIndex.coerceAtLeast(0))
        }
    }

    fun next() {
        val s = _state.value
        if (s.queue.isEmpty()) return
        val nextIdx = when {
            s.repeatMode == DesktopRepeatMode.ONE -> s.queueIndex.coerceAtLeast(0)
            s.shuffleEnabled && s.queue.size > 1 -> {
                // Smart shuffle artist spacing (idea from Spotishit,
                // AGPL-3.0; reimplemented here, no Spotishit code): never
                // land on the same primary artist twice in a row when the
                // queue offers anyone else.
                val currentArtist = primaryArtist(s.currentTrack?.artist)
                val choices = s.queue.indices.filter { it != s.queueIndex }
                val spaced = choices.filter {
                    primaryArtist(s.queue[it].artist) != currentArtist
                }
                (spaced.ifEmpty { choices }).random()
            }
            s.queueIndex + 1 < s.queue.size -> s.queueIndex + 1
            s.repeatMode == DesktopRepeatMode.ALL -> 0
            else -> {
                // Reached end of queue; try extending with YouTube Music radio if enabled
                val seed = s.currentTrack
                if (autoplayEnabled && seed != null) {
                    extendQueueWithRadioAndPlay(seed)
                } else {
                    _state.update { it.copy(isPlaying = false) }
                }
                return
            }
        }
        loadIndex(nextIdx)
    }

    fun previous() {
        val s = _state.value
        if (s.positionMs > 4_000L) {
            seekTo(0L)
            return
        }
        if (s.queue.isEmpty()) return
        val prevIdx = when {
            s.queueIndex > 0 -> s.queueIndex - 1
            s.repeatMode == DesktopRepeatMode.ALL -> s.queue.lastIndex
            else -> 0
        }
        loadIndex(prevIdx)
    }

    fun seekTo(positionMs: Long) {
        val duration = _state.value.durationMs
        // Clamp inside the track: seeking to/past the end reads as a
        // stuck player or an instant skip, never as a seek. Unknown
        // duration (still resolving) only clamps at zero.
        val clamped = if (duration > 1_000L) {
            positionMs.coerceIn(0L, duration - 500L)
        } else {
            positionMs.coerceAtLeast(0L)
        }
        playbackPosition.seeks += 1
        playbackPosition.advancing = false
        playbackPosition.report(clamped, System.nanoTime(), _state.value.isPlaying)
        _state.update { it.copy(positionMs = clamped) }
        val activeIpc = ipc
        if (activeIpc != null && activeIpc.connected) {
            // exact: keyframe seeking lands seconds away from where the
            // listener dropped the scrubber (seek aage-peeche dikkat).
            activeIpc.sendCommand("seek", clamped / 1000.0, "absolute+exact")
        } else {
            // Never silently drop a seek because mpv is still starting:
            // it lands on file-loaded instead of snapping back to 0.
            pendingSeekMs = clamped
        }
    }

    /** Karaoke vocal reduction (centre-cut) via mpv's pan filter. */
    fun setKaraoke(enabled: Boolean) {
        _state.update { it.copy(karaokeEnabled = enabled) }
        applyKaraokeFilter()
    }

    fun toggleKaraoke() = setKaraoke(!_state.value.karaokeEnabled)

    private fun applyKaraokeFilter() {
        val activeIpc = ipc ?: return
        if (!activeIpc.connected) return
        if (_state.value.karaokeEnabled) {
            activeIpc.sendCommand("af", "set", "pan=stereo|c0=c0-c1|c1=c1-c0")
        } else {
            activeIpc.sendCommand("af", "clr", "")
        }
    }

    fun seekRelative(deltaMs: Long) {
        val target = (_state.value.positionMs + deltaMs).coerceIn(0L, _state.value.durationMs.coerceAtLeast(1L))
        seekTo(target)
    }

    fun setVolume(volume: Int) {
        val clamped = volume.coerceIn(0, 100)
        _state.update { it.copy(volume = clamped, isMuted = clamped == 0) }
        ipc?.sendCommand("set_property", "volume", clamped)
        ipc?.sendCommand("set_property", "mute", clamped == 0)
    }

    fun toggleMute() {
        val nextMuted = !_state.value.isMuted
        _state.update { it.copy(isMuted = nextMuted) }
        ipc?.sendCommand("set_property", "mute", nextMuted)
    }

    private fun primaryArtist(artist: String?): String =
        artist.orEmpty().lowercase()
            .split(Regex("[,&/]| feat\\.? | ft\\.? | x "))
            .firstOrNull()?.trim().orEmpty()

    fun toggleShuffle() {
        _state.update { it.copy(shuffleEnabled = !it.shuffleEnabled) }
    }

    fun cycleRepeatMode() {
        _state.update { s ->
            val next = when (s.repeatMode) {
                DesktopRepeatMode.OFF -> DesktopRepeatMode.ALL
                DesktopRepeatMode.ALL -> DesktopRepeatMode.ONE
                DesktopRepeatMode.ONE -> DesktopRepeatMode.OFF
            }
            s.copy(repeatMode = next)
        }
    }

    fun toggleVideoMode() {
        // Flag only: the audio engine always stays audio-only (--no-video).
        // The flag drives the embedded libmpv video surface, which decodes
        // the matching video stream muted and follows the audio clock, the
        // same split the Android app uses.
        _state.update { it.copy(videoMode = !it.videoMode) }
    }

    fun setVideoMode(on: Boolean) {
        _state.update { it.copy(videoMode = on) }
    }

    /**
     * Convert-to-video / convert-to-audio: replaces the current queue item
     * with [song] (the other cut of the same recording) and keeps playing
     * from [positionMs] in the new cut, mirroring Android's version swap.
     * The reload itself is the ordinary [loadIndex] path — whichever
     * backend (FFmpeg / mpv / JavaFX) is engaged takes the new stream —
     * and the seek lands as soon as the new cut is actually playing, so
     * no backend needs a start-position of its own. A paused listener
     * stays paused. If the listener moves to another track while the new
     * cut loads, the pending seek is dropped rather than applied there.
     */
    fun swapCurrentTrackVersion(song: Song, positionMs: Long, videoMode: Boolean) {
        val before = _state.value
        val index = before.queueIndex
        if (index !in before.queue.indices) return
        val wasPlaying = before.isPlaying
        _state.update { s ->
            s.copy(
                queue = s.queue.toMutableList().also { it[index] = song },
                videoMode = videoMode,
            )
        }
        loadIndex(index)
        if (positionMs <= 0L && wasPlaying) return
        scope.launch {
            val deadline = System.currentTimeMillis() + 20_000L
            while (System.currentTimeMillis() < deadline) {
                val now = _state.value
                if (now.currentTrack?.videoId != song.videoId) return@launch
                if (now.isPlaying) break
                if (now.errorMessage != null) return@launch
                delay(100L)
            }
            if (_state.value.currentTrack?.videoId != song.videoId) return@launch
            if (positionMs > 0L) seekTo(positionMs)
            if (!wasPlaying && _state.value.isPlaying) togglePlayPause()
        }
    }

    fun stop() {
        loadJob?.cancel()
        ipc?.sendCommand("stop")
        _state.update {
            it.copy(
                isPlaying = false,
                isBuffering = false,
                positionMs = 0L,
            )
        }
        playbackPosition.seeks += 1
        playbackPosition.report(0L, System.nanoTime(), false)
    }

    /** Directly play a raw audio URL or local file path (useful for smoke tests & local files). */
    fun loadDirectMedia(urlOrPath: String, title: String = "Stream"): Boolean {
        val status = refreshMpvStatus()
        if (!status.available) return false
        loadJob?.cancel()
        loadJob = scope.launch {
            if (ensureMpvRunning()) {
                ipc?.sendCommand("loadfile", urlOrPath, "replace")
                ipc?.sendCommand("set_property", "pause", false)
                _state.update { it.copy(isPlaying = true, statusMessage = "Playing $title", errorMessage = null) }
            }
        }
        return true
    }

    private fun loadIndex(index: Int) {
        val queue = _state.value.queue
        val song = queue.getOrNull(index) ?: return

        loadJob?.cancel()
        playbackPosition.seeks += 1
        playbackPosition.advancing = false
        playbackPosition.report(0L, System.nanoTime(), false)

        val fallbackDuration = song.durationMillis()
        _state.update {
            it.copy(
                currentTrack = song,
                queueIndex = index,
                isBuffering = true,
                isPlaying = false,
                positionMs = 0L,
                durationMs = fallbackDuration,
                statusMessage = "Resolving stream for ${song.title}…",
                errorMessage = null,
            )
        }
        onTrackStarted(song)

        loadJob = scope.launch {
            val status = refreshMpvStatus()
            if (!status.available) {
                _state.update {
                    it.copy(
                        isBuffering = false,
                        isPlaying = false,
                        statusMessage = null,
                        errorMessage = status.installHint,
                    )
                }
                return@launch
            }

            // Local file fast path
            val localFile = song.localPath?.takeIf { File(it).isFile }
            val resolvedUrl = if (localFile != null) {
                localFile
            } else {
                runCatching { StreamResolver.resolve(song.videoId) }
                    .onFailure { err ->
                        _state.update {
                            it.copy(
                                isBuffering = false,
                                isPlaying = false,
                                statusMessage = null,
                                errorMessage = "Stream error: ${err.message ?: err.javaClass.simpleName}",

                            )
                        }
                    }
                    .getOrNull() ?: return@launch
            }

            currentStreamUrl = resolvedUrl
            if (!ensureMpvRunning()) {
                _state.update {
                    it.copy(
                        isBuffering = false,
                        isPlaying = false,
                        statusMessage = null,
                        errorMessage = "Could not connect to mpv IPC socket.",
                    )
                }
                return@launch
            }

            // Forward InnerTubeX / NewPipe headers to mpv so YouTube CDN accepts the request
            val headers = StreamResolver.mediaHeadersFor(resolvedUrl)
            headers["User-Agent"]?.let { ua ->
                ipc?.sendCommand("set_property", "user-agent", ua)
            }
            val extraHeaders = headers.entries
                .filterNot { it.key.equals("User-Agent", ignoreCase = true) }
                .map { "${it.key}: ${it.value}" }
            if (extraHeaders.isNotEmpty()) {
                ipc?.sendCommand("set_property", "http-header-fields", extraHeaders)
            }

            ipc?.sendCommand("set_property", "volume", _state.value.volume)
            ipc?.sendCommand("set_property", "mute", _state.value.isMuted)
            ipc?.sendCommand("loadfile", resolvedUrl, "replace")
            ipc?.sendCommand("set_property", "pause", false)

            _state.update {
                it.copy(
                    statusMessage = "Streaming via mpv",
                    errorMessage = null,
                )
            }

            // Pre-extend radio queue in the background if we are near the end
            if (autoplayEnabled && index >= queue.lastIndex - 2) {
                prefetchRadio(song)
            }
        }
    }

    private fun prefetchRadio(seed: Song) {
        radioJob?.cancel()
        radioJob = scope.launch {
            val candidates = YtMusicRepository.radio(seed.videoId).getOrNull().orEmpty()
            if (candidates.isEmpty()) return@launch
            val added = QueueBuilder.extend(_state.value.queue, candidates, limit = 15)
            if (added.isNotEmpty()) {
                _state.update { s -> s.copy(queue = s.queue + added) }
            }
        }
    }

    private fun extendQueueWithRadioAndPlay(seed: Song) {
        scope.launch {
            val candidates = YtMusicRepository.radio(seed.videoId).getOrNull().orEmpty()
            val added = QueueBuilder.extend(_state.value.queue, candidates, limit = 15)
            if (added.isNotEmpty()) {
                val nextIndex = _state.value.queue.size
                _state.update { s -> s.copy(queue = s.queue + added) }
                loadIndex(nextIndex)
            } else {
                _state.update { it.copy(isPlaying = false) }
            }
        }
    }

    private suspend fun ensureMpvRunning(): Boolean {
        val currentProc = process
        val currentIpc = ipc
        if (currentProc != null && currentProc.isAlive && currentIpc != null && currentIpc.connected) {
            return true
        }
        restartMpvProcess()

        val status = refreshMpvStatus()
        val exe = status.executablePath ?: return false

        val token = UUID.randomUUID().toString().take(8)
        val ipcPath = if (DesktopPaths.os == DesktopOs.WINDOWS) {
            "\\\\.\\pipe\\wavr-mpv-$token"
        } else {
            val sock = File(DesktopPaths.cacheDir, "wavr-mpv-$token.sock")
            sock.delete()
            ipcFile = sock
            sock.absolutePath
        }

        val cmd = mutableListOf(
            exe,
            "--idle=yes",
            "--force-window=no",
            "--audio-display=no",
            "--audio-fallback-to-null=yes",
            "--ytdl=no",
            "--cache=yes",
            "--demuxer-max-bytes=64MiB",
            "--demuxer-max-back-bytes=32MiB",
            "--hr-seek=yes",
            "--cache-pause=no",
            "--input-ipc-server=$ipcPath",
            "--volume=${_state.value.volume}",
        )
        // The audio engine never decodes video; the video surface has its
        // own libmpv instance for that.
        cmd.add("--no-video")
        if (gaplessEnabled) {
            cmd.add("--gapless-audio=yes")
        }

        val started = runCatching {
            ProcessBuilder(cmd)
                .redirectErrorStream(true)
                .start()
        }.getOrNull() ?: return false

        process = started
        // Drain stdout/stderr so mpv never blocks on a full pipe buffer
        scope.launch(Dispatchers.IO) {
            runCatching { started.inputStream.bufferedReader().forEachLine { /* consume */ } }
        }

        val client = MpvIpcClient(ipcPath, scope, ::handleMpvEvent)
        if (!client.connectWithRetry()) {
            client.close()
            started.destroyForcibly()
            return false
        }
        ipc = client

        // Observe live playback properties
        client.sendCommand("observe_property", 1, "time-pos")
        client.sendCommand("observe_property", 2, "duration")
        client.sendCommand("observe_property", 3, "pause")
        client.sendCommand("observe_property", 4, "paused-for-cache")
        client.sendCommand("observe_property", 5, "eof-reached")
        return true
    }

    private fun handleMpvEvent(obj: JsonObject) {
        val eventName = obj["event"]?.jsonPrimitive?.content
        when (eventName) {
            "property-change" -> {
                val propName = obj["name"]?.jsonPrimitive?.content ?: return
                val data = obj["data"]
                when (propName) {
                    "time-pos" -> {
                        val secs = data?.jsonPrimitive?.doubleOrNull ?: return
                        val ms = (secs * 1000.0).roundToLong().coerceAtLeast(0L)
                        val playing = _state.value.isPlaying
                        playbackPosition.advancing = playing
                        playbackPosition.report(ms, System.nanoTime(), playing)
                        _state.update { it.copy(positionMs = ms, isBuffering = false) }
                    }
                    "duration" -> {
                        val secs = data?.jsonPrimitive?.doubleOrNull ?: return
                        val ms = (secs * 1000.0).roundToLong().coerceAtLeast(0L)
                        if (ms > 0L) {
                            _state.update { it.copy(durationMs = ms) }
                        }
                    }
                    "pause" -> {
                        val paused = data?.jsonPrimitive?.booleanOrNull ?: return
                        val playing = !paused
                        playbackPosition.advancing = playing
                        playbackPosition.report(_state.value.positionMs, System.nanoTime(), playing)
                        _state.update { it.copy(isPlaying = playing) }
                    }
                    "paused-for-cache" -> {
                        val buffering = data?.jsonPrimitive?.booleanOrNull ?: return
                        playbackPosition.advancing = !buffering && _state.value.isPlaying
                        _state.update { it.copy(isBuffering = buffering) }
                    }
                    "eof-reached" -> {
                        val eof = data?.jsonPrimitive?.booleanOrNull ?: return
                        if (eof) advanceOnceOnEof()
                    }
                }
            }
            "start-file" -> {
                _state.update { it.copy(isBuffering = true) }
            }
            "file-loaded" -> {
                _state.update { it.copy(isBuffering = false, isPlaying = true, statusMessage = null) }
                applyKaraokeFilter()
                pendingSeekMs?.let { target ->
                    pendingSeekMs = null
                    if (target > 0L) seekTo(target)
                }
            }
            "end-file" -> {
                val reason = obj["reason"]?.jsonPrimitive?.content
                if (reason == "eof") {
                    advanceOnceOnEof()
                } else if (reason == "error") {
                    val fileErr = obj["file_error"]?.jsonPrimitive?.content ?: "playback error"
                    currentStreamUrl?.let { StreamResolver.onPlaybackRefused(it, 403) }
                    val track = _state.value.currentTrack
                    val resumeAt = _state.value.positionMs
                    if (track != null && errorRetriedFor != track.videoId) {
                        // Windows player error path: a refused/expired
                        // stream URL is not the end — re-resolve once
                        // and resume where it died instead of stopping
                        // on an error message.
                        errorRetriedFor = track.videoId
                        _state.update {
                            it.copy(
                                isBuffering = true,
                                statusMessage = "Stream refused — retrying ${track.title}…",
                                errorMessage = null,
                            )
                        }
                        pendingSeekMs = resumeAt.takeIf { it > 3_000L }
                        loadIndex(_state.value.queueIndex.coerceAtLeast(0))
                    } else {
                        _state.update {
                            it.copy(
                                isBuffering = false,
                                isPlaying = false,
                                errorMessage = "mpv: $fileErr",
                            )
                        }
                    }
                }
            }
        }
    }

    /**
     * mpv reports a natural end twice (eof-reached property and
     * end-file/eof event); answering both skipped a queue track.
     * One advance per track end, however many signals arrive.
     */
    private fun advanceOnceOnEof() {
        val trackId = _state.value.currentTrack?.videoId
        val now = System.currentTimeMillis()
        if (trackId != null && trackId == lastEofTrackId && now - lastEofAdvanceAtMs < 2_000L) return
        lastEofTrackId = trackId
        lastEofAdvanceAtMs = now
        scope.launch {
            delay(120)
            next()
        }
    }

    private fun restartMpvProcess() {
        runCatching { ipc?.sendCommand("quit") }
        runCatching { ipc?.close() }
        ipc = null
        runCatching { process?.destroy() }
        process = null
        runCatching { ipcFile?.delete() }
        ipcFile = null
    }

    override fun close() {
        loadJob?.cancel()
        radioJob?.cancel()
        restartMpvProcess()
        scope.cancel()
    }
}
