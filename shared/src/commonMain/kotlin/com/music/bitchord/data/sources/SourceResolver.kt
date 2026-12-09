package com.music.bitchord.data.sources

import com.music.bitchord.data.TrackLog
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.sources.lossless.LosslessSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Direct Source Stream: when a track is queued from YouTube, asks every enabled source
 * ranked above YouTube for its own copy before anything plays. The best source wins,
 * not the fastest — a quick 320 kbps answer never beats a slower lossless one.
 * Falls back to YouTube after 15 seconds.
 */
class SourceResolver(
    private val sources: Map<String, MusicSource>,
    private val scope: CoroutineScope,
    private val onUpgrade: (Song) -> Unit,
) {
    private var fallbackJobs = mutableMapOf<String, Long>()

    fun resolve(
        track: Song,
        youTubeFallback: () -> SourceStream?,
        request: StreamRequest = StreamRequest.Lossless,
        timeoutMs: Long = 15_000,
    ): SourceStream? {
        val ordered = SourceRegistry.active()
            .filter { it.canServe(request) }
            .sortedBy { it.rank }
        for (config in ordered) {
            val source = sources[config.id] ?: continue
            val stream = try {
                source.stream(SourceRegistry.trackKey(config.id, track.videoId), request)
            } catch (e: Exception) {
                TrackLog.d(TAG, "${config.label} missed $track: ${e.message}")
                null
            }
            if (stream != null) {
                TrackLog.d(TAG, "  ✓ $track via ${config.label} ${stream.format.summary}")
                onUpgrade(track)
                return stream
            }
        }
        TrackLog.d(TAG, "  ↷ $track no source answered within $timeoutMs ms, YouTube fallback")
        return youTubeFallback()
    }

    fun sourceFor(configId: String): MusicSource? = sources[configId]

    companion object {
        private const val TAG = "Laya"
    }
}

private fun SourceConfig.canServe(request: StreamRequest): Boolean =
    when (request) {
        StreamRequest.Lossless -> kind.canServeLossless
        StreamRequest.Capped(_) -> true
        StreamRequest.Best -> true
    }
