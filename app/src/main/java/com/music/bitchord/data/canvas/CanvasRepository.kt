package com.music.bitchord.data.canvas

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.async
import com.music.bitchord.data.DebugLog as Log
import com.music.bitchord.data.TrackLog
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.selects.select

/**
 * Finds the looping video that belongs behind a track's or a release's cover
 * art — Spotify's Canvas, Apple's motion artwork.
 *
 * Four sources, asked in turn until one answers. They cover genuinely
 * different ground rather than being four routes to the same catalogue:
 * Apple has the most, Tidal has square covers on a lot of what Apple misses,
 * the community index is the only one that reaches back catalogue, and
 * Spotify has the original Canvas but needs the listener's own session
 * cookie to reach (see [SpotifyCanvas]) and is a free no-op without one.
 * Spotify goes last by default even once it's set up: it's the heaviest of the
 * four to reach (an offscreen WebView, not just a request) and the other three
 * between them already cover most of what it would have answered. The Spotify
 * integration setting can deliberately put it first when its original Canvas
 * is more important to the listener than that lookup cost.
 *
 * Every one of them is a public endpoint belonging to someone else, reached
 * without an account, and all of them will confidently answer a search with
 * the wrong record. So the shape of this is: ask, then re-check the answer
 * against what was asked for ([CanvasArtwork.matches]), and treat any failure
 * — network, parse, mismatch — as simply no canvas. The still art is always
 * underneath, so nothing here can break the player or the album page.
 *
 * Results are cached, misses included: nothing having a canvas is the common
 * case, and without negative caching every revisit would pay for three
 * lookups again to learn the same thing.
 */
object CanvasRepository {

    private const val TAG = "CanvasRepository"

    // Detached lane for work whose caller may stop waiting: the
    // published (Apple/Spotify) lookup keeps running and caching after
    // the floor has already been shown, and a provider stuck in a
    // blocking call past its cap is abandoned, not awaited — a plain
    // withTimeoutOrNull waits for the cancelled blocking job to finish,
    // which made every cap soft (searching for a minute).
    private val detachedScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** [source] under a hard cap: past [timeoutMs] the answer is null, now. */
    private suspend fun hardTimeout(
        timeoutMs: Long,
        source: suspend () -> CanvasArtwork?,
    ): CanvasArtwork? {
        val deferred = detachedScope.async { source() }
        val found = try {
            withTimeoutOrNull(timeoutMs) { deferred.await() }
        } catch (e: CancellationException) {
            deferred.cancel()
            // Our own cancellation propagates; a provider throwing
            // CancellationException from its own internals while we are
            // still active is just a failed source.
            if (!currentCoroutineContext().isActive) throw e
            null
        }
        if (found == null && !deferred.isCompleted) deferred.cancel()
        return found
    }
    private const val CACHE_SIZE = 64

    /**
     * A settled answer for one track or release.
     *
     * [withAlbum] records whether the album name was known when this was
     * worked out. It is the one thing that can turn a miss into a hit later:
     * the album is what makes the catalogue searches land, and on the player
     * it resolves a beat after the track starts. A miss reached without it is
     * therefore provisional; everything else is final.
     */
    private class Entry(val artwork: CanvasArtwork?, val withAlbum: Boolean, val atMs: Long = System.currentTimeMillis(), val missTtlMs: Long = MISS_TTL_MS)

    private val cache = object : LinkedHashMap<String, Entry>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>) =
            size > CACHE_SIZE
    }

    // One lock per cache key, not one for everything: a single global lock
    // serialised the current track behind next/prev prefetch lookups, which
    // is most of the ~20s "Searching animated clip..." wait. Same key still
    // serialises (no duplicate fetch for one song); different songs proceed
    // in parallel, bounded by the per-provider timeout in firstHit.
    private val keyLocks = object : LinkedHashMap<String, Mutex>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Mutex>) = size > 128
    }
    private fun lockFor(key: String): Mutex = synchronized(keyLocks) { keyLocks.getOrPut(key) { Mutex() } }

    /**
     * The canvas for [song], or null when there isn't one. Never throws.
     *
     * A local file with no catalogue identity (no [Song.videoId]) is answered
     * as a miss without a request — there is nothing to search on.  Downloaded
     * tracks carry a videoId and full metadata, so they get the same canvas
     * lookup as streaming ones; network guards live in the caller
     * ([NowPlayingScreen], which checks [AppSettings.canvasOverCellular]).
     */
    suspend fun canvasFor(song: Song): CanvasArtwork? {
        // Only skip when there is no catalogue identity to search on.
        if (song.videoId.isBlank() && (song.localUri != null || song.localPath != null)) return null

        val title = song.title.cleaned()
        val artist = song.artist.cleaned()
        if (title.isBlank() || artist.isBlank()) return null

        // Keyed on the track alone. The album is deliberately not part of
        // this: it arrives after the player opens, and keying on it made the
        // late arrival look like a different question and run the whole chain
        // a second time. [reusable] decides when the earlier answer still
        // stands instead.
        val album = song.albumName
        val spotifyFirst = AppSettings.effectivePrioritizeSpotifyCanvas.value
        val spotifyDisabled = AppSettings.disableSpotifyCanvas.value
        // Keyed on song identity, not the twin id: the audio and video
        // cuts of one song share the clip, and keying on videoId made a
        // hit found under one twin invisible under the other.
        val key = cacheKey(
            "song|${title.lowercase()}|${artist.substringBefore(',').substringBefore('&').trim().lowercase()}",
            spotifyFirst, spotifyDisabled,
        )

        // Krishna's order: Apple Music animated art first, then Spotify
        // canvas, then the 5-6s official-video loop. Tidal/community are
        // not dropped, but they no longer sit in front of the loop: they
        // race it below, first hit wins.
        // Apple and Spotify race in parallel, Apple preferred: sequential
        // firstHit under a 4s cap could never hear Apple cold — its token
        // scrape alone is two HTTP fetches with 8s timeouts, and blocking
        // OkHttp ignores coroutine cancellation, so the answer was always
        // discarded as a timeout and then cached as a miss. That is
        // "No animated clip found" on Starboy. A timeout is not an
        // answered miss either: it must not be cached for five minutes.
        var publishedTimedOut = false
        // The loop/other race starts NOW, alongside Apple/Spotify, not
        // after them: sequential published-then-loop left ~8-12s of dead
        // time in which the menu/user concluded "not available" (Laya
        // asks its sources without a per-provider cap and never claims
        // a miss; Krishna's order still decides what is shown — a
        // published hit cancels the loop, the loop is only the floor).
        val videoKey = "$key|video"
        if (YtMusicRepository.cachedVideoVersion(song.videoId) != null) {
            synchronized(cache) {
                if (cache[videoKey]?.artwork == null) cache.remove(videoKey)
            }
        }
        val startedAtMs = System.currentTimeMillis()
        return coroutineScope {
            val loop = detachedScope.async {
                if (AppSettings.animatedCanvas.value) {
                    // A loop miss is cached only briefly: transient
                    // (twin not warmed yet, extraction refused once),
                    // but re-running the twin search on every player
                    // retry kept the menu "searching" for ~40s. A
                    // proved twin evicts this miss above, immediately.
                    resolve(videoKey, withAlbum = true, missTtlMs = { LOOP_MISS_TTL_MS }) {
                        OfficialVideoCanvas.search(song)
                    }
                } else null
            }
            val other = detachedScope.async {
                resolve("$key|other", album != null) {
                    firstHit(
                        { TidalCanvas.search(title, artist, album) },
                        { CommunityCanvas.search(title, artist, album) },
                    ) { it.matches(title, artist, album) }
                }
            }
            // Detached: returning the floor below must not wait on this
            // lane (coroutineScope waits for every child), and it must
            // keep running to cache Apple/Spotify for the upgrade pass.
            val publishedJob = detachedScope.async { resolve(key, album != null, missTtlMs = { if (publishedTimedOut) TIMEOUT_MISS_TTL_MS else MISS_TTL_MS }) {
                val apple: suspend () -> CanvasArtwork? = {
                    AppleMusicCanvas.search(title, artist, album)
                        ?: album?.takeIf { it.isNotBlank() }?.let { albumName ->
                            AppleMusicCanvas.searchAlbum(albumName, artist)
                                ?.copy(title = title, artist = artist, album = albumName)
                        }
                }
                val spotify: suspend () -> CanvasArtwork? = {
                    if (AppSettings.disableSpotifyCanvas.value) null
                    else SpotifyCanvas.search(title, artist, album)
                }
                val (firstName, first, secondName, second) = if (spotifyFirst) {
                    Quad("spotify", spotify, "apple", apple)
                } else {
                    Quad("apple", apple, "spotify", spotify)
                }
                val outcome = prioritized(firstName, first, secondName, second, song) {
                    it.matches(title, artist, album)
                }
                publishedTimedOut = outcome.timedOut
                outcome.artwork
            } }
            // Floor early, preference final: give Apple/Spotify a short
            // grace, then show loop/other instead of searching ~75s.
            // PlayerState rechecks and upgrades to Apple when it lands.
            val grace = withTimeoutOrNull(2_500L) { publishedJob.await() }
            if (grace != null) {
                loop.cancel(); other.cancel()
                return@coroutineScope grace
            }
            if (publishedJob.isCompleted) {
                // Published answered (miss) inside grace: loop/other get
                // only the remaining budget, not an unbounded await.
                val leftMs = (startedAtMs + CANVAS_BUDGET_MS - System.currentTimeMillis())
                    .coerceAtLeast(0L)
                val first = withTimeoutOrNull(leftMs) {
                    select<CanvasArtwork?> { loop.onAwait { it }; other.onAwait { it } }
                }
                if (first != null) {
                    loop.cancel(); other.cancel(); return@coroutineScope first
                }
                val lanes = listOf(loop, other).filter { !it.isCompleted }
                if (lanes.isEmpty()) return@coroutineScope null
                val left2Ms = (startedAtMs + CANVAS_BUDGET_MS - System.currentTimeMillis())
                    .coerceAtLeast(0L)
                return@coroutineScope withTimeoutOrNull(left2Ms) {
                    select<CanvasArtwork?> { lanes.forEach { lane -> lane.onAwait { it } } }
                }
            }
            val floor = withTimeoutOrNull(1_500L) {
                select<CanvasArtwork?> { loop.onAwait { it }; other.onAwait { it } }
            }
            if (floor != null) {
                TrackLog.d(TAG, "canvas floor showing for '${song.title}' from ${floor.source}; published still searching", song.videoId)
                loop.cancel(); other.cancel()
                return@coroutineScope floor
            }
            // Total budget: past ~9s this call answers null and the
            // detached lanes keep running into cache for the retry /
            // upgrade pass. Awaiting published (12s Apple cap) and
            // then loop/other unbounded is what kept bloodline on
            // "Searching animated clip..." through every retry.
            val remainingMs = (startedAtMs + CANVAS_BUDGET_MS - System.currentTimeMillis())
                .coerceAtLeast(0L)
            val settled = withTimeoutOrNull(remainingMs) {
                select<CanvasArtwork?> {
                    publishedJob.onAwait { it }
                    loop.onAwait { it }
                    other.onAwait { it }
                }
            }
            if (settled != null) return@coroutineScope settled
            // One lane answered null; give the rest only the budget
            // that is left, never a fresh unbounded await.
            val leftMs = (startedAtMs + CANVAS_BUDGET_MS - System.currentTimeMillis())
                .coerceAtLeast(0L)
            if (leftMs == 0L) return@coroutineScope null
            withTimeoutOrNull(leftMs) {
                val lanes = listOf(publishedJob, loop, other).filter { !it.isCompleted }
                if (lanes.isEmpty()) null
                else select<CanvasArtwork?> { lanes.forEach { lane -> lane.onAwait { it } } }
            }
        }
    }

    /**
     * The animated covers the lyrics share can offer for [song], by source.
     *
     * Starts from the clip the player is already showing ([cached]) — that is
     * the one the listener has seen, and it was found with the album in hand,
     * which is what lets Apple's search land. Searching again here without it
     * was turning the player's own clip down. Whatever source the player's
     * clip didn't come from is then looked up on its own, Apple and Spotify
     * each, rather than first-hit-wins. A clip from Tidal or the community
     * index comes back under [CanvasSource.OTHER]. Each search is held to
     * [CanvasArtwork.matches].
     */
    suspend fun shareClipsFor(song: Song): Map<CanvasSource, CanvasArtwork> = coroutineScope {
        val playing = cached(song)
        val title = song.title.cleaned()
        val artist = song.artist.cleaned()
        if (title.isBlank() || artist.isBlank()) {
            return@coroutineScope playing?.let { mapOf(it.source to it) }.orEmpty()
        }
        val album = song.albumName ?: playing?.album
        fun CanvasArtwork?.ok() = this?.takeIf { it.matches(title, artist, album) }
        val apple = async(Dispatchers.IO) {
            if (playing?.source == CanvasSource.APPLE) playing
            else runCatching { AppleMusicCanvas.search(title, artist, album) }.getOrNull().ok()
        }
        val spotify = async(Dispatchers.IO) {
            when {
                AppSettings.disableSpotifyCanvas.value -> null
                playing?.source == CanvasSource.SPOTIFY -> playing
                else -> runCatching { SpotifyCanvas.search(title, artist, album) }.getOrNull().ok()
            }
        }
        buildMap {
            if (playing?.source == CanvasSource.OTHER) put(CanvasSource.OTHER, playing)
            apple.await()?.let { put(CanvasSource.APPLE, it) }
            spotify.await()?.let { put(CanvasSource.SPOTIFY, it) }
        }
    }

    /**
     * A canvas already worked out for [song], without going near the network.
     *
     * Lets a caller paint what it knows before it starts waiting on anything —
     * reopening the player on a track resolved a minute ago should not go
     * through the settling delay again to arrive back at the same clip.
     */
    fun cached(song: Song): CanvasArtwork? {
        val key = cacheKey(
            base = "song|${song.title.cleaned().lowercase()}|" +
                song.artist.cleaned().substringBefore(',').substringBefore('&').trim().lowercase(),
            spotifyFirst = AppSettings.effectivePrioritizeSpotifyCanvas.value,
            spotifyDisabled = AppSettings.disableSpotifyCanvas.value,
        )
        return synchronized(cache) {
            cache[key]?.artwork ?: cache["$key|other"]?.artwork ?: cache["$key|video"]?.artwork
        }?.takeUnless { AppSettings.disableSpotifyCanvas.value && it.source == CanvasSource.SPOTIFY }
    }

    /**
     * The canvas for a release, for the album page's header artwork.
     *
     * A separate lookup rather than the first track's: the services hang
     * motion artwork off the album, so asking for it directly is both fewer
     * requests and a better match than picking a song and hoping it sits on
     * the right edition.
     */
    suspend fun canvasForAlbum(album: String, artist: String): CanvasArtwork? {
        val name = album.cleaned()
        val credit = artist.cleaned()
        if (name.isBlank() || credit.isBlank()) return null

        val spotifyFirst = AppSettings.effectivePrioritizeSpotifyCanvas.value
        val spotifyDisabled = AppSettings.disableSpotifyCanvas.value
        return resolve(cacheKey("album|$name|$credit", spotifyFirst, spotifyDisabled), withAlbum = true) {
            if (spotifyFirst) {
                firstHit(
                    { if (AppSettings.disableSpotifyCanvas.value) null else SpotifyCanvas.searchAlbum(name, credit) },
                    { AppleMusicCanvas.searchAlbum(name, credit) },
                    { TidalCanvas.searchAlbum(name, credit) },
                    { CommunityCanvas.searchAlbum(name, credit) },
                ) { it.matches(name, credit, name) }
            } else {
                firstHit(
                    { AppleMusicCanvas.searchAlbum(name, credit) },
                    { if (AppSettings.disableSpotifyCanvas.value) null else SpotifyCanvas.searchAlbum(name, credit) },
                    { TidalCanvas.searchAlbum(name, credit) },
                    { CommunityCanvas.searchAlbum(name, credit) },
                ) { it.matches(name, credit, name) }
            }
        }
    }

    /** Provider settings are part of the question, not just the search order. */
    private fun cacheKey(base: String, spotifyFirst: Boolean, spotifyDisabled: Boolean): String =
        "$base|spotifyFirst=$spotifyFirst|spotifyDisabled=$spotifyDisabled"

    private suspend fun resolve(
        key: String,
        withAlbum: Boolean,
        shouldCache: (CanvasArtwork?) -> Boolean = { true },
        missTtlMs: () -> Long = { MISS_TTL_MS },
        lookUp: suspend () -> CanvasArtwork?,
    ): CanvasArtwork? = lockFor(key).withLock {
        synchronized(cache) {
            cache[key]?.let {
                if (it.reusable(withAlbum) &&
                    !(AppSettings.disableSpotifyCanvas.value && it.artwork?.source == CanvasSource.SPOTIFY)
                ) return@withLock it.artwork
            }
        }
        val found = withContext(Dispatchers.IO) { lookUp() }
        if (AppSettings.disableSpotifyCanvas.value && found?.source == CanvasSource.SPOTIFY) return@withLock null
        if (shouldCache(found)) synchronized(cache) { cache[key] = Entry(found, withAlbum, missTtlMs = missTtlMs()) }
        found
    }

    /**
     * Whether this answer can stand in for a lookup that now knows [withAlbum].
     *
     * A hit is a hit — the album could only have confirmed it. A miss stands
     * too, unless it was reached blind and there is now an album name to try,
     * which is the one case worth spending a second round of requests on.
     */
    private fun Entry.reusable(withAlbum: Boolean): Boolean =
        // A published clip's URL is stable; the video fallback's is a
        // minted googlevideo URL that dies in hours, so its hit expires
        // and is re-minted instead of pinning a dead URL all session.
        (artwork != null &&
            (artwork.source != CanvasSource.VIDEO ||
                System.currentTimeMillis() - atMs < VIDEO_TTL_MS)) ||
            // A miss is only settled for a few minutes: providers fail
            // transiently (token scrape, regional hiccup) and a session-long
            // negative cache turned one bad minute into "no clip" all day.
            (System.currentTimeMillis() - atMs < missTtlMs &&
                (this.withAlbum || !withAlbum))

    private const val MISS_TTL_MS = 5L * 60 * 1000
    private const val LOOP_MISS_TTL_MS = 20_000L
    // A provider timeout is not an answered miss, but leaving it
    // uncached made every PlayerState retry re-pay Apple's full 12s
    // cap (bloodline searching for most of the song). Short-cache it:
    // retries settle fast, the provider is re-asked after a minute.
    private const val TIMEOUT_MISS_TTL_MS = 60_000L
    private const val CANVAS_BUDGET_MS = 9_000L
    private const val VIDEO_TTL_MS = 60L * 60 * 1000

    private data class Quad(
        val firstName: String,
        val first: suspend () -> CanvasArtwork?,
        val secondName: String,
        val second: suspend () -> CanvasArtwork?,
    )

    private class Outcome(val artwork: CanvasArtwork?, val timedOut: Boolean)

    /**
     * [first] preferred (Krishna's order: Apple, then Spotify), both asked
     * at once. [first] gets a head start to answer; after that whichever
     * hits first is shown, so a slow preferred source cannot hold a clip
     * the other already found. Every outcome is written to the track log:
     * canvas failures used to be invisible in Copy log (DebugLog is silent
     * on release phone builds), which made "no animated clip" undiagnosable.
     */
    private suspend fun prioritized(
        firstName: String,
        first: suspend () -> CanvasArtwork?,
        secondName: String,
        second: suspend () -> CanvasArtwork?,
        song: Song,
        accept: (CanvasArtwork) -> Boolean,
    ): Outcome = coroutineScope {
        suspend fun timed(
            name: String,
            timeoutMs: Long,
            source: suspend () -> CanvasArtwork?,
        ): Outcome {
            val startedAt = System.currentTimeMillis()
            var transient = false
            val found = try {
                hardTimeout(timeoutMs, source)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Token-not-ready / catalog read failed: the source
                // never answered, so this must not be cached as a
                // miss (1.11.21: apple miss in 1ms, every song).
                transient = e is AppleMusicCanvas.TransientFailure
                TrackLog.w(
                    TAG,
                    "canvas $name ${if (transient) "unavailable (transient, will retry)" else "failed"} for '${song.title}': ${e.message}",
                    song.videoId,
                )
                null
            }
            val took = System.currentTimeMillis() - startedAt
            return when {
                found == null && transient -> Outcome(null, timedOut = true)
                found == null && took >= timeoutMs -> {
                    TrackLog.w(TAG, "canvas $name timed out after ${took}ms for '${song.title}'", song.videoId)
                    Outcome(null, timedOut = true)
                }
                found == null -> {
                    TrackLog.d(TAG, "canvas $name miss for '${song.title}' in ${took}ms", song.videoId)
                    Outcome(null, timedOut = false)
                }
                !accept(found) -> {
                    TrackLog.w(
                        TAG,
                        "canvas $name rejected '${found.title}' by '${found.artist}' for '${song.title}'",
                        song.videoId,
                    )
                    Outcome(null, timedOut = false)
                }
                else -> {
                    TrackLog.d(TAG, "canvas $name hit for '${song.title}' in ${took}ms", song.videoId)
                    Outcome(found, timedOut = false)
                }
            }
        }
        // Apple cold pays a token scrape; Spotify pays a session/WebView
        // path. Neither fits the old flat 4s cap on mobile data.
        fun cap(name: String) = if (name == "apple") 12_000L else 8_000L
        // Absolute deadlines from the start: each wait below spends only
        // what is left of a provider's cap, never a fresh cap of its own
        // (head-start + grace + rest used to stack past every cap).
        val startedAt = System.currentTimeMillis()
        fun remaining(name: String): Long =
            (startedAt + cap(name) + 500L - System.currentTimeMillis()).coerceAtLeast(0L)
        val firstJob = async(Dispatchers.IO) { timed(firstName, cap(firstName), first) }
        val secondJob = async(Dispatchers.IO) { timed(secondName, cap(secondName), second) }
        val headStart = withTimeoutOrNull(5_000L) { firstJob.await() }
        when {
            headStart?.artwork != null -> {
                secondJob.cancel()
                headStart
            }
            headStart != null -> {
                val rest = withTimeoutOrNull(remaining(secondName)) { secondJob.await() }
                    ?: Outcome(null, timedOut = true)
                Outcome(rest.artwork, headStart.timedOut || rest.timedOut)
            }
            else -> select<Outcome> {
                firstJob.onAwait { it }
                secondJob.onAwait { it }
            }.let { winner ->
                if (winner.artwork != null) {
                    // Strict priority: Spotify/loop must not beat a
                    // still-searching Apple that would have hit — but
                    // only inside Apple's own remaining deadline.
                    val preferred = if (!firstJob.isCompleted) {
                        withTimeoutOrNull(minOf(3_000L, remaining(firstName))) { firstJob.await() }
                    } else null
                    firstJob.cancel(); secondJob.cancel()
                    preferred?.takeIf { it.artwork != null } ?: winner
                } else {
                    val restName = if (firstJob.isCompleted) secondName else firstName
                    val rest = withTimeoutOrNull(remaining(restName)) {
                        if (firstJob.isCompleted) secondJob.await() else firstJob.await()
                    } ?: Outcome(null, timedOut = true)
                    Outcome(rest.artwork, winner.timedOut || rest.timedOut)
                }
            }
        }
    }

    /**
     * The first source that answers with something that survives [accept].
     *
     * Sources are passed unevaluated so each is only reached — and only paid
     * for — if the ones before it came up empty. One that throws is treated as
     * one that found nothing: none of these hosts are ours, and a missing
     * canvas is not worth surfacing as an error.
     */
    private suspend fun firstHit(
        vararg sources: suspend () -> CanvasArtwork?,
        accept: (CanvasArtwork) -> Boolean,
    ): CanvasArtwork? {
        for (source in sources) {
            // One slow provider must not hold the whole chain: 6s each,
            // then it counts as a miss for this pass.
            val found = try {
                hardTimeout(6_000L, source)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.d(TAG, "source failed: ${e.message}")
                null
            } ?: continue
            if (!accept(found)) {
                Log.d(TAG, "rejected '${found.title}' by '${found.artist}'")
                continue
            }
            return found
        }
        return null
    }

    /**
     * YouTube Music titles carry packaging the catalogue services never see —
     * "| Official Video", bracketed tags, "(Lyrical)". Searching with it finds
     * nothing and matching against it rejects everything, so it comes off
     * before either. Same treatment as the lyrics lookup gives it.
     */
    private fun String.cleaned(): String = replace(NOISE, " ")
        .substringBefore(" | ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .ifBlank { this }

    private val NOISE = Regex(
        """\((?:from|official|lyrical|video|audio)[^)]*\)|\[[^]]*]|""" +
            """\b(?:official (?:video|audio|music video)|lyrical|full song|4k video)\b""",
        RegexOption.IGNORE_CASE,
    )
}
