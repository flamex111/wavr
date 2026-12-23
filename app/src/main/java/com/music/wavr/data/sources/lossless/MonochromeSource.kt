package com.music.wavr.data.sources.lossless

import com.music.wavr.data.TrackLog
import com.music.wavr.data.model.Song
import com.music.wavr.data.sources.MusicSource
import com.music.wavr.data.sources.SourceConfig
import com.music.wavr.data.sources.SourceHealth
import com.music.wavr.data.sources.SourceKind
import com.music.wavr.data.sources.SourceRegistry
import com.music.wavr.data.sources.SourceStream
import com.music.wavr.data.sources.StreamRequest
import com.music.wavr.data.sources.TrackMatcher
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
        cachedSearch(cacheKey)?.let { hit ->
            // Silent before, and that is how a source looks skipped: a device
            // log showed the session minting for 'Skyline To' with no search
            // line at all, which reads as "Monochrome never asked" when it can
            // equally be a cached answer - including a cached empty one.
            TrackLog.d(TAG, "Monochrome search '${query.take(48)}' -> ${hit.size} (cached)")
            return hit
        }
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
            // Our await was cancelled (race deadline); the shared search lives
            // on for the next look. Never cache this - and say so, because a
            // cancelled await used to leave no line anywhere and the source
            // then looked like it had never been asked. A cold session mints in
            // ~9s, well past the race deadline, so this is the likely shape of
            // a lossless track that played as opus with the session ready.
            TrackLog.d(
                TAG,
                "Monochrome search '${query.take(48)}' cancelled by the race deadline " +
                    "after ${System.currentTimeMillis() - startedAt}ms; the shared search continues",
            )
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
        // A target means somebody is trying to *play* a particular recording,
        // and the rows this server returns for a query are its own order, not a
        // judgement: a search for one song can come back with another at the
        // top. Playback ranks and drops through TrackMatcher, but every caller
        // has to remember to — the search screen does not, and a near miss that
        // reaches a caller as a row is a different song playing under the right
        // title. So the filter lives here, where no caller can skip it, and
        // what it drops is named rather than silently lost.
        val kept = if (target == null) found else TrackMatcher.ranked(found, target)
        if (target != null && kept.size != found.size) {
            TrackLog.d(
                TAG,
                "Monochrome search '${query.take(40)}': dropped ${found.size - kept.size} row(s) that are not " +
                    "'${target.title}': " + found.filter { it !in kept }.joinToString { "'${it.title}' ${it.durationText ?: "?"}" },
            )
        }
        // The runtime the catalogue claimed for each row it kept, so the stream
        // can be measured against the recording that was actually asked for —
        // see MonochromeProvider.stream.
        // Read once into a local: durationSec is a public property on a type
        // from another module, so the compiler will not smart-cast it across
        // the null check, and the loop below would not compile.
        val wantedSeconds = target?.durationSec
        if (wantedSeconds != null) {
            kept.forEach { song -> expectedSeconds[song.videoId] = wantedSeconds }
        }
        if (!failed) rememberSearch(cacheKey, found)
        TrackLog.d(TAG, "Monochrome search '${query.take(48)}' -> ${found.size} in ${System.currentTimeMillis() - startedAt}ms")
        return kept
    }

    override suspend fun stream(trackId: String, request: StreamRequest): SourceStream? {
        val startedAt = System.currentTimeMillis()
        val providerTrackId = SourceRegistry.parseTrackKey(trackId)?.second
            ?: trackId.removePrefix("${config.id}:")
        val stream = try {
            MonochromeProvider.stream(providerTrackId, expectedSeconds[trackId])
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

        /**
         * The runtime asked for, per track key, for the rows a search kept.
         * Handed to the stream so the FLAC's own length can be checked against
         * it: a catalogue row can name one recording and point at another, and
         * the bytes are the only witness that cannot lie about it.
         */
        private val expectedSeconds = java.util.concurrent.ConcurrentHashMap<String, Int>()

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
