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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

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
        // Warm the Turnstile session beside the search -- cache hits
        // included: a hit returns at once and stream() follows
        // immediately, so skipping the prewarm there put the whole
        // mint back inside the race deadline. Minting inside stream()
        // put a WebView wait inside that deadline and the probe was
        // cancelled before it ever ran.
        searchScope.launch { MonochromeProvider.prewarmSession() }
        cachedSearch(cacheKey)?.let { return it }
        val startedAt = System.currentTimeMillis()
        // One shared lookup per query in a detached scope: the race
        // asks the same question from several looks at once, and a
        // race deadline cancelling its await must not kill the search
        // the next look is about to join (or cache its empty corpse
        // for ten minutes, which is what "Monochrome nhi chala" was).
        val shared = synchronized(inFlightSearches) {
            inFlightSearches.getOrPut(cacheKey) {
                searchScope.async { MonochromeProvider.search(query, limit) }
            }
        }
        shared.invokeOnCompletion {
            synchronized(inFlightSearches) {
                if (inFlightSearches[cacheKey] === shared) {
                    inFlightSearches.remove(cacheKey)
                }
            }
        }
        var failed = false
        val found = try {
            shared.await()
        } catch (e: CancellationException) {
            // Our await was cancelled (race deadline); the shared
            // search lives on for the next look. Never cache this.
            throw e
        } catch (e: Exception) {
            failed = true
            TrackLog.w(TAG, "Monochrome search failed: ${e.message}")
            emptyList()
        }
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
        if (!failed) rememberSearch(cacheKey, found)
        TrackLog.d(TAG, "Monochrome search '${query.take(48)}' -> ${found.size} in ${System.currentTimeMillis() - startedAt}ms")
        return found
    }

    override suspend fun stream(trackId: String, request: StreamRequest): SourceStream? {
        val startedAt = System.currentTimeMillis()
        val providerTrackId = SourceRegistry.parseTrackKey(trackId)?.second
            ?: trackId.removePrefix("${config.id}:")
        val stream = try {
            MonochromeProvider.stream(providerTrackId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TrackLog.w(TAG, "Monochrome stream failed: ${e.message}")
            null
        } ?: run {
            TrackLog.w(
                TAG,
                "Monochrome stream null for $providerTrackId " +
                    "in ${System.currentTimeMillis() - startedAt}ms (reason logged above)",
            )
            return null
        }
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
        // A genuine empty answer is cached briefly only: the server
        // is slow (searches landing at 6-8s, timing out at 8s), and a
        // ten-minute empty cache turned one slow minute into
        // Monochrome being dead for the session.
        private const val EMPTY_SEARCH_TTL_MS = 60_000L

        private val searchScope =
            CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val inFlightSearches =
            HashMap<String, Deferred<List<LosslessTrack>>>()
    }
}
