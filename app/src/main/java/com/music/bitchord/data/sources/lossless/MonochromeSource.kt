package com.music.bitchord.data.sources.lossless

import com.music.bitchord.data.TrackLog
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.sources.MusicSource
import com.music.bitchord.data.sources.SourceConfig
import com.music.bitchord.data.sources.SourceHealth
import com.music.bitchord.data.sources.SourceKind
import com.music.bitchord.data.sources.SourceRegistry
import com.music.bitchord.data.sources.SourceStream
import com.music.bitchord.data.sources.StreamRequest
import com.music.bitchord.data.sources.TrackMatcher

/**
 * The built-in Monochrome source: lossless FLAC with no account and no
 * verification, independent of the Tidal/Qobuz broker sessions — see
 * [MonochromeProvider]. It joins the resolver's walk at the same rank as
 * Tidal/Qobuz, so whichever of the three answers with a verified match
 * first serves the track, and any one of them being off, unverified or
 * down leaves the other two untouched.
 *
 * Search results go through the same TrackMatcher scoring as every other
 * source; nothing here picks a row by position.
 */
class MonochromeSource(
    override val config: SourceConfig,
) : MusicSource, SourceRegistry.ConfigBacked {

    override val configId: String get() = config.id
    override val kind: SourceKind get() = config.kind
    override val displayName: String get() = config.label.ifBlank { kind.label }

    override suspend fun health(): SourceHealth =
        if (MonochromeProvider.reachable()) SourceHealth.Ok("Lossless FLAC · no verification")
        else SourceHealth.Unreachable("Monochrome server unreachable")

    override suspend fun search(
        query: String,
        limit: Int,
        waitForAll: Boolean,
        request: StreamRequest?,
        target: TrackMatcher.Target?,
    ): List<Song> {
        // Same short-lived cache as LosslessSource: one play asks the same
        // question up to three times (live race, second look, upgrade).
        val cacheKey = "$limit|${query.lowercase()}"
        cachedSearch(cacheKey)?.let { return it }
        val startedAt = System.currentTimeMillis()
        val found = runCatching { MonochromeProvider.search(query, limit) }
            .onFailure { TrackLog.w(TAG, "Monochrome search failed: ${it.message}") }
            .getOrDefault(emptyList())
            .map { track ->
                Song(
                    videoId = SourceRegistry.trackKey(config.id, track.id),
                    title = track.title,
                    artist = track.artist.ifBlank { "Unknown Artist" },
                    albumName = track.album,
                    thumbnailUrl = track.coverUrl,
                    durationText = track.durationSec?.let {
                        "${it / 60}:${(it % 60).toString().padStart(2, '0')}"
                    },
                    sourceQuality = "LOSSLESS",
                    isExplicit = track.explicit,
                )
            }
        rememberSearch(cacheKey, found)
        TrackLog.d(TAG, "Monochrome search '${query.take(48)}' -> ${found.size} in ${System.currentTimeMillis() - startedAt}ms")
        return found
    }

    override suspend fun stream(trackId: String, request: StreamRequest): SourceStream? {
        val startedAt = System.currentTimeMillis()
        val providerTrackId = SourceRegistry.parseTrackKey(trackId)?.second
            ?: trackId.removePrefix("${config.id}:")
        val stream = runCatching { MonochromeProvider.stream(providerTrackId) }
            .onFailure { TrackLog.w(TAG, "Monochrome stream failed: ${it.message}") }
            .getOrNull() ?: return null
        TrackLog.d(TAG, "  ✓ Monochrome ${stream.format.summary} in ${System.currentTimeMillis() - startedAt}ms")
        return SourceStream(url = stream.url, format = stream.format, headers = stream.headers)
    }

    companion object {
        private const val TAG = "Wavr"

        private class CachedSearch(val atMs: Long, val songs: List<Song>)

        private val searchCache = object : LinkedHashMap<String, CachedSearch>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedSearch>) =
                size > 64
        }

        private fun cachedSearch(key: String): List<Song>? = synchronized(searchCache) {
            val hit = searchCache[key] ?: return null
            val ttl = if (hit.songs.isEmpty()) EMPTY_SEARCH_TTL_MS else SEARCH_TTL_MS
            if (System.currentTimeMillis() - hit.atMs > ttl) {
                searchCache.remove(key)
                null
            } else {
                hit.songs
            }
        }

        private fun rememberSearch(key: String, songs: List<Song>) {
            synchronized(searchCache) {
                searchCache[key] = CachedSearch(System.currentTimeMillis(), songs)
            }
        }

        private const val SEARCH_TTL_MS = 10 * 60_000L
        // Empty/401 answers are server-side, not track-side: re-asking
        // every track wasted race time beside Qobuz. Ten minutes.
        private const val EMPTY_SEARCH_TTL_MS = 10 * 60_000L
    }
}
