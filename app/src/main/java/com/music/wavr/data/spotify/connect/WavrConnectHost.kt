/*
 * Ported from Spotishit's ConnectPlayerBridge (github.com/obeliskbots/spotishit,
 * AGPL-3.0) with the author's permission. Rewritten against wavr's own player.
 */
package com.music.wavr.data.spotify.connect

import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.music.wavr.data.DebugLog as Log
import com.music.wavr.data.model.Song
import com.music.wavr.data.model.spotifyTrackId
import com.music.wavr.data.spotify.SpotifyImporter
import com.music.wavr.data.spotify.SpotifyTrack
import com.music.wavr.data.spotify.connect.protocol.TrackUri
import com.music.wavr.playback.PlaybackService
import com.music.wavr.playback.toMediaItem
import com.music.wavr.playback.toSong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * Connects [ConnectSessionCoordinator] to wavr's player through a
 * [MediaController] on [PlaybackService]: reads what is playing (including the
 * track's Spotify id, which every wavr media item carries) and executes the
 * transport commands Spotify's own apps send to a Connect device.
 */
class WavrConnectHost(context: Context) : ConnectHostControl {

    private val appContext = context.applicationContext

    @Volatile private var controller: MediaController? = null
    @Volatile private var connecting = false
    private val resolveGeneration = AtomicLong(0L)

    private fun controller(): MediaController? {
        controller?.let { if (it.isConnected) return it }
        if (connecting) return controller
        connecting = true
        runCatching {
            val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
            val future = MediaController.Builder(appContext, token).buildAsync()
            future.addListener({
                controller = runCatching { future.get() }.getOrNull()
                connecting = false
                Log.d(TAG, "media controller ${if (controller != null) "connected" else "unavailable"}")
            }, ContextCompat.getMainExecutor(appContext))
        }.onFailure {
            connecting = false
            Log.w(TAG, "media controller build failed: ${it.message}")
        }
        return controller
    }

    /**
     * The controller, waiting briefly for a build that is still in flight.
     *
     * A transfer from another Spotify app is the one command that arrives out
     * of nowhere, and the first one after the app has been idle found
     * [controller] still null while the MediaController was connecting - the
     * command was answered "wavr's player is not running" and the listener's
     * press of play in Spotify did nothing (the 17:17 "endpoint=transfer
     * handled=false" pair in the 1.11.62 log). Waiting up to [timeoutMs] turns
     * that into a handled command whenever the player is simply coming up.
     */
    private fun controllerWaiting(timeoutMs: Long = 1_500L): MediaController? {
        controller()?.let { return it }
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            runCatching { Thread.sleep(50) }
            val c = controller
            if (c != null && c.isConnected) return c
        }
        return controller?.takeIf { it.isConnected }
    }

    /**
     * Runs [block] on the main thread and waits for it. A MediaController
     * may only be touched from its looper thread; Connect commands arrive
     * on the dealer thread, so every pause/resume/seek threw "MediaController
     * method is called from a wrong thread" and was answered handled=false —
     * Spotify then resent the pause every second or so (Straight Up log,
     * 1.11.86). Network work (track resolve) stays off this path: callers
     * resolve first, then hand only the controller calls here.
     */
    private fun <T> onMain(block: () -> T): T {
        if (Looper.myLooper() == Looper.getMainLooper()) return block()
        val latch = CountDownLatch(1)
        var result: Result<T>? = null
        Handler(Looper.getMainLooper()).post {
            result = runCatching(block)
            latch.countDown()
        }
        if (!latch.await(3, TimeUnit.SECONDS)) {
            throw IllegalStateException("main thread did not answer in time")
        }
        return result!!.getOrThrow()
    }

    /** Called from the sample loop: the item list as Spotify uris, cached per list identity. */
    private var queueUriCache: Pair<String, List<String>>? = null

    private fun queueUris(c: MediaController): List<String> {
        val count = c.mediaItemCount
        // Count alone went stale when a same-size queue replaced another:
        // the first and last rows are part of the identity too.
        val firstId = if (count > 0) {
            runCatching { c.getMediaItemAt(0).toSong().videoId }.getOrDefault("")
        } else ""
        val lastId = if (count > 0) {
            runCatching { c.getMediaItemAt(count - 1).toSong().videoId }.getOrDefault("")
        } else ""
        val cacheKey = "$count|$firstId|$lastId"
        queueUriCache?.let { (cachedKey, uris) -> if (cachedKey == cacheKey) return uris }
        val uris = ArrayList<String>(count)
        for (i in 0 until count) {
            val song = runCatching { c.getMediaItemAt(i).toSong() }.getOrNull() ?: continue
            val id = song.spotifyTrackId?.takeIf { TrackUri.isValidTrackId(it) }
                ?: SpotifyTrackResolver.cached(song)
            val uri = TrackUri.toTrackUri(id)
            if (uri != null) uris.add(uri) else if (song.videoId.isNotBlank()) uris.add(song.videoId)
        }
        queueUriCache = cacheKey to uris
        return uris
    }

    override fun currentSnapshot(): ConnectSnapshot = runCatching {
        onMain { currentSnapshotOnMain() }
    }.getOrElse {
        ConnectSnapshot(state = ConnectPlaybackState.IDLE, timestampElapsedMs = SystemClock.elapsedRealtime())
    }

    private fun currentSnapshotOnMain(): ConnectSnapshot {
        val c = controller()
            ?: return ConnectSnapshot(state = ConnectPlaybackState.IDLE, timestampElapsedMs = SystemClock.elapsedRealtime())
        val item = runCatching { c.currentMediaItem }.getOrNull()
        val song = runCatching { item?.toSong() }.getOrNull()
        // A row that did not come from Spotify has no id, and a mirror without
        // one is a device that plays nothing as far as Spotify's apps are
        // concerned. Ask for one in the background; the next snapshot carries
        // it and the mirror starts on its own.
        // spotifyTrackId, not spotifyId: a Spotify row still carrying its
        // id in the sp:/sp-miss: videoId prefix counts too (the same
        // extension Discord/share read).
        val knownId = song?.spotifyTrackId?.takeIf { TrackUri.isValidTrackId(it) }
            ?: song?.let { SpotifyTrackResolver.cached(it) }
        if (song != null && knownId == null) {
            SpotifyTrackResolver.request(song) { }
        }
        // Warm the next row too: its id must exist when it starts, not a
        // lookup later (and never inside a 429 the current song just hit).
        runCatching {
            val next = c.getMediaItemAt(c.currentMediaItemIndex + 1).toSong()
            if (next.spotifyTrackId == null && SpotifyTrackResolver.cached(next) == null) {
                SpotifyTrackResolver.request(next) { }
            }
        }
        val trackId = knownId
        val playing = runCatching { c.isPlaying }.getOrDefault(false)
        val position = runCatching { c.currentPosition.coerceAtLeast(0L) }.getOrDefault(0L)
        val duration = runCatching { c.duration.coerceAtLeast(0L) }.getOrDefault(0L)
        val shuffle = runCatching { c.shuffleModeEnabled }.getOrDefault(false)
        val repeat = runCatching {
            when (c.repeatMode) {
                Player.REPEAT_MODE_ONE -> ConnectRepeatMode.TRACK
                Player.REPEAT_MODE_ALL -> ConnectRepeatMode.CONTEXT
                else -> ConnectRepeatMode.OFF
            }
        }.getOrDefault(ConnectRepeatMode.OFF)
        return ConnectSnapshot(
            state = when {
                song == null -> ConnectPlaybackState.IDLE
                playing -> ConnectPlaybackState.PLAYING
                else -> ConnectPlaybackState.PAUSED
            },
            spotifyTrackId = trackId,
            trackUri = trackId?.let { TrackUri.toTrackUri(it) } ?: song?.videoId,
            positionMs = position,
            durationMs = if (duration > 0) duration else (song?.durationText?.let { parseDuration(it) } ?: 0L),
            shuffleEnabled = shuffle,
            repeatMode = repeat,
            providerLabel = "wavr",
            // Only a track that carries a Spotify id can be reported as that
            // track. A row with none is looked up (see above) and reported from
            // the tick after the lookup lands; until then the device stays
            // registered and simply does not claim to be playing.
            reportableToExternalSync = trackId != null,
            queueUris = runCatching { queueUris(c) }.getOrDefault(emptyList()),
            queueIndex = runCatching { c.currentMediaItemIndex }.getOrDefault(0),
            contextUri = trackId?.let { TrackUri.toTrackUri(it) },
            pauseReason = ConnectPauseReason.NONE,
            timestampElapsedMs = SystemClock.elapsedRealtime(),
        )
    }

    private fun parseDuration(text: String): Long {
        val parts = text.split(":").mapNotNull { it.trim().toLongOrNull() }
        return when (parts.size) {
            2 -> (parts[0] * 60 + parts[1]) * 1000
            3 -> (parts[0] * 3600 + parts[1] * 60 + parts[2]) * 1000
            else -> 0L
        }
    }

    override fun isOtherAudioActive(): Boolean = false

    override fun executeRemoteCommand(command: ConnectCommand): ConnectResult {
        // A PLAY pick resolves over the network first (off-main), then
        // playSpotifyTrack hands only the controller calls to the main thread.
        if (command.commandType == ConnectCommandType.PLAY) {
            val id = TrackUri.extractTrackId(command.trackUri)
            if (id != null) {
                val c = controller() ?: return ConnectResult.failure("wavr's player is not running")
                return playSpotifyTrack(c, id, command.positionMs, startPaused = false)
            }
        }
        return runCatching {
            onMain {
                val c = controller()
                    ?: return@onMain ConnectResult.failure("wavr's player is not running")
                when (command.commandType) {
                ConnectCommandType.PAUSE -> c.pause()
                ConnectCommandType.RESUME -> c.play()
                ConnectCommandType.SKIP_NEXT -> c.seekToNextMediaItem()
                ConnectCommandType.SKIP_PREV -> c.seekToPreviousMediaItem()
                ConnectCommandType.SEEK -> c.seekTo(command.positionMs.coerceAtLeast(0L))
                ConnectCommandType.SET_SHUFFLE -> c.shuffleModeEnabled = command.boolValue
                ConnectCommandType.SET_REPEAT -> c.repeatMode = when (command.intValue) {
                    ConnectRepeatMode.TRACK -> Player.REPEAT_MODE_ONE
                    ConnectRepeatMode.CONTEXT -> Player.REPEAT_MODE_ALL
                    else -> Player.REPEAT_MODE_OFF
                }
                // A PLAY with a track id was resolved above, off-main;
                // only the bare resume reaches here.
                ConnectCommandType.PLAY -> c.play()
                ConnectCommandType.TRANSFER -> {
                    if (command.positionMs > 0) c.seekTo(command.positionMs)
                    if (!command.boolValue) c.play()
                    ConnectResult.ok()
                }
                    else -> ConnectResult.ok()
                }
                ConnectResult.ok()
            }
        }.getOrElse { ConnectResult.failure(it.message ?: "command failed") }
    }

    override fun playWithContext(
        contextUri: String?,
        trackUri: String?,
        trackIndex: Int,
        positionMs: Long,
        startPaused: Boolean,
    ): ConnectResult {
        val c = controllerWaiting() ?: return ConnectResult.failure("wavr's player is not running")
        val id = TrackUri.extractTrackId(trackUri) ?: TrackUri.extractTrackId(contextUri)
            ?: return ConnectResult.failure("no Spotify track in the request")
        return playSpotifyTrack(c, id, positionMs, startPaused)
    }

    override fun transferPlayback(
        targetDeviceId: String?,
        trackUri: String?,
        positionMs: Long,
        startPaused: Boolean,
    ): ConnectResult {
        val c = controllerWaiting() ?: return ConnectResult.failure("wavr's player is not running")
        val id = TrackUri.extractTrackId(trackUri)
        if (id != null) return playSpotifyTrack(c, id, positionMs, startPaused)
        return runCatching {
            onMain {
                if (positionMs > 0) c.seekTo(positionMs)
                if (!startPaused) c.play()
            }
            ConnectResult.ok()
        }.getOrElse { ConnectResult.failure(it.message ?: "transfer failed") }
    }

    override fun setShuffle(enabled: Boolean): ConnectResult {
        val c = controller() ?: return ConnectResult.failure("wavr's player is not running")
        return runCatching { onMain { c.shuffleModeEnabled = enabled }; ConnectResult.ok() }
            .getOrElse { ConnectResult.failure(it.message ?: "shuffle failed") }
    }

    override fun setRepeatMode(repeatMode: Int): ConnectResult {
        val c = controller() ?: return ConnectResult.failure("wavr's player is not running")
        return runCatching {
            onMain {
                c.repeatMode = when (repeatMode) {
                    ConnectRepeatMode.TRACK -> Player.REPEAT_MODE_ONE
                    ConnectRepeatMode.CONTEXT -> Player.REPEAT_MODE_ALL
                    else -> Player.REPEAT_MODE_OFF
                }
            }
            ConnectResult.ok()
        }.getOrElse { ConnectResult.failure(it.message ?: "repeat failed") }
    }

    override fun alignQueue(queueTrackUris: List<String>, currentIndex: Int): ConnectResult = ConnectResult.ok()

    /**
     * A Spotify track another device asked this phone to play: fetch its
     * metadata, match it to a wavr song, and start it on the local player.
     */
    private fun playSpotifyTrack(
        c: MediaController,
        spotifyId: String,
        positionMs: Long,
        startPaused: Boolean,
    ): ConnectResult {
        val generation = resolveGeneration.incrementAndGet()
        val song = resolve(spotifyId)
            ?: return ConnectResult.failure("track $spotifyId could not be matched to a wavr song")
        if (resolveGeneration.get() != generation) return ConnectResult.ok()
        return runCatching {
            onMain {
                c.setMediaItem(song.toMediaItem())
                c.prepare()
                if (positionMs > 0) c.seekTo(positionMs)
                if (!startPaused) c.play()
            }
            ConnectResult.ok()
        }.getOrElse { ConnectResult.failure(it.message ?: "play failed") }
    }

    private fun resolve(spotifyId: String): Song? = runBlocking(Dispatchers.IO) {
        withContext(Dispatchers.IO) {
            val track = fetchTrack(spotifyId) ?: return@withContext null
            SpotifyImporter.matchTrack(track)
        }
    }

    /** `GET /v1/tracks/{id}` with the web-player bearer wavr already mints. */
    private fun fetchTrack(id: String): SpotifyTrack? = runCatching {
        val bearer = runBlocking(Dispatchers.IO) { com.music.wavr.data.canvas.SpotifyToken.accessToken() }
            ?: return@runCatching null
        val request = okhttp3.Request.Builder()
            .url("https://api.spotify.com/v1/tracks/$id")
            .header("Authorization", "Bearer $bearer")
            .header("Accept", "application/json")
            .build()
        com.music.wavr.data.Http.client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                Log.w(TAG, "track $id fetch http ${response.code}")
                return@use null
            }
            val body = response.body?.string() ?: return@use null
            val json = JSONObject(body)
            val artists = json.optJSONArray("artists")
            val artistName = (0 until (artists?.length() ?: 0))
                .mapNotNull { artists?.optJSONObject(it)?.optString("name")?.takeIf(String::isNotBlank) }
                .joinToString(", ")
            SpotifyTrack(
                id = json.optString("id", id),
                title = json.optString("name"),
                artist = artistName,
                album = json.optJSONObject("album")?.optString("name"),
                durationMs = json.optInt("duration_ms"),
                imageUrl = json.optJSONObject("album")
                    ?.optJSONArray("images")?.optJSONObject(0)?.optString("url"),
            )
        }
    }.getOrNull()

    private companion object {
        const val TAG = "WavrConnectHost"
    }
}
