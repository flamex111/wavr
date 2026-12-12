package com.music.bitchord.data.canvas

import kotlinx.coroutines.coroutineScope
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
    private class Entry(val artwork: CanvasArtwork?, val withAlbum: Boolean, val atMs: Long = System.currentTimeMillis())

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
        val key = cacheKey("song|${song.videoId}", spotifyFirst, spotifyDisabled)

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
        val published = resolve(key, album != null, shouldCache = { it != null || !publishedTimedOut }) {
            val apple: suspend () -> CanvasArtwork? = {
                // Apple motion artwork hangs off the album, not the track
                // (the Lyricify Live Album Cover approach: album-level
                // editorialVideo, CC BY-SA 4.0, Lyricify/WXRIW — see
                // NOTICE.md). The song search misses releases whose motion
                // art only the album record carries, so fall back to the
                // album lookup and retitle it to this track: identity was
                // established by album+artist scoring inside searchAlbum.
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
        }
        if (published != null) return published
        // No published animated art: fall back to a looping clip cut from
        // the song's own official video, Spotify-Canvas style, for every
        // song that has one. Only the animated-art switch gates it: a
        // published clip already streams on metered data, so holding the
        // video loop back there left exactly the no-canvas songs with no
        // clip at all. Its own cache key, so a provider miss and a video
        // hit/miss settle independently.
        val videoKey = "$key|video"
        // Convert to video may have proven a video exists after this
        // fallback cached a miss; that miss must not keep answering
        // "no animated clip" without re-asking.
        if (YtMusicRepository.cachedVideoVersion(song.videoId) != null) {
            synchronized(cache) {
                if (cache[videoKey]?.artwork == null) cache.remove(videoKey)
            }
        }
        // Race the official-video loop against the remaining published
        // sources: whichever answers first is shown, the loser is cancelled.
        // Sequentially this chain was Apple+Tidal+Community+Spotify+pairing+
        // extraction end to end, which is the 20-second searching state.
        return coroutineScope {
            val loop = async {
                if (AppSettings.animatedCanvas.value) {
                    // A loop miss is never cached: it is usually transient
                    // (twin not warmed yet, extraction refused once) and
                    // caching it for five minutes is exactly "Convert to
                    // video works but No animated clip found" (Starboy).
                    // A true no-twin answer stays cheap via resolveVideo's
                    // own miss cache.
                    resolve(videoKey, withAlbum = true, shouldCache = { it != null }) {
                        OfficialVideoCanvas.search(song)
                    }
                } else null
            }
            val other = async {
                resolve("$key|other", album != null) {
                    firstHit(
                        { TidalCanvas.search(title, artist, album) },
                        { CommunityCanvas.search(title, artist, album) },
                    ) { it.matches(title, artist, album) }
                }
            }
            val first = select<CanvasArtwork?> {
                loop.onAwait { it }
                other.onAwait { it }
            }
            if (first != null) {
                loop.cancel(); other.cancel(); first
            } else {
                // First to answer was a miss; the other may still hit.
                val second = if (loop.isCompleted) other.await() else loop.await()
                second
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
            base = "song|${song.videoId}",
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
        if (shouldCache(found)) synchronized(cache) { cache[key] = Entry(found, withAlbum) }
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
            (System.currentTimeMillis() - atMs < MISS_TTL_MS &&
                (this.withAlbum || !withAlbum))

    private const val MISS_TTL_MS = 5L * 60 * 1000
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
            val found = runCatching { withTimeoutOrNull(timeoutMs) { source() } }
                .onFailure {
                    TrackLog.w(TAG, "canvas $name failed for '${song.title}': ${it.message}", song.videoId)
                }
                .getOrNull()
            val took = System.currentTimeMillis() - startedAt
            return when {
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
        val firstJob = async(Dispatchers.IO) { timed(firstName, cap(firstName), first) }
        val secondJob = async(Dispatchers.IO) { timed(secondName, cap(secondName), second) }
        val headStart = withTimeoutOrNull(5_000L) { firstJob.await() }
        when {
            headStart?.artwork != null -> {
                secondJob.cancel()
                headStart
            }
            headStart != null -> {
                val rest = secondJob.await()
                Outcome(rest.artwork, headStart.timedOut || rest.timedOut)
            }
            else -> select<Outcome> {
                firstJob.onAwait { it }
                secondJob.onAwait { it }
            }.let { winner ->
                if (winner.artwork != null) {
                    firstJob.cancel(); secondJob.cancel()
                    winner
                } else {
                    val rest = if (firstJob.isCompleted) secondJob.await() else firstJob.await()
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
            // One slow provider must not hold the whole chain: 4s each,
            // then it counts as a miss for this pass.
            val found = runCatching { withTimeoutOrNull(4_000L) { source() } }
                .onFailure { Log.d(TAG, "source failed: ${it.message}") }
                .getOrNull()
                ?: continue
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
