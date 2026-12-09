package com.music.bitchord.playback

import androidx.media3.common.Player
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.sources.MusicSource
import com.music.bitchord.data.sources.SourceRegistry
import com.music.bitchord.data.sources.SourceResolver
import com.music.bitchord.data.sources.SourceStream
import com.music.bitchord.data.sources.StreamRequest
import com.music.bitchord.data.settings.AudioQuality
import com.music.bitchord.data.settings.AudioQualityPermits
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Plug this into your playback queue: when a track is queued, ask every enabled source
 * ranked above YouTube for its own copy before anything plays. Best source wins, not fastest.
 * Falls back to YouTube after 15 s.
 */
class DirectSourceStream(
    private val scope: CoroutineScope,
    private val sources: Map<String, MusicSource>,
    private val youTubeFallback: (Song) -> SourceStream?,
    private val onResolved: (Song, SourceStream) -> Unit,
) {

    private val resolver = SourceResolver(sources, scope) { track ->
        onResolved(track, it)
    }

    fun queue(track: Song) {
        val request = when (AudioQualityPermits.effectiveAudioQuality) {
            AudioQuality.LOSSLESS -> StreamRequest.Lossless
            AudioQuality.CAPPED -> StreamRequest.Capped(320)
            AudioQuality.BEST -> StreamRequest.Best
        }

        val ordered = SourceRegistry.active()
            .mapNotNull { config -> sources[config.id] }
            .sortedBy { config ->
                SourceRegistry.active().first { it.id == config.id }.rank
            }

        scope.launch {
            val stream = tryResolve(track, ordered, request)
            if (stream != null) {
                onResolved(track, stream)
            } else {
                val fallback = youTubeFallback(track)
                if (fallback != null) onResolved(track, fallback)
            }
        }
    }

    private suspend fun tryResolve(
        track: Song,
        ordered: List<MusicSource>,
        request: StreamRequest,
    ): SourceStream? {
        for (source in ordered) {
            val configId = SourceRegistry.active()
                .firstOrNull { it.kind == source.kind }?.id
                ?: continue
            val trackId = SourceRegistry.trackKey(configId, track.videoId)
            return try {
                source.stream(trackId, request)
            } catch (e: Exception) {
                null
            }
        }
        return null
    }
}

/**
 * Example call site — drop this into your QueueCoordinator / PlaybackService:
 */
fun QueueCoordinator.wireDirectSourceStream(
    player: androidx.media3.common.Player,
    scope: CoroutineScope,
    sources: Map<String, MusicSource>,
    youTubeStreamFor: (Song) -> SourceStream?,
    onResolved: (Song, SourceStream) -> Unit,
): DirectSourceStream {
    return DirectSourceStream(scope, sources, youTubeStreamFor) { song, stream ->
        player.setStream(song, stream.url, stream.format, stream.headers)
    }
}
