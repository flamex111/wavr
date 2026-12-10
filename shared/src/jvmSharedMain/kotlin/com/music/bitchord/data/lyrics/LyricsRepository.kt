package com.music.bitchord.data.lyrics

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/**
 * Where the player gets its lyrics.
 *
 * Sources tried in [order] — the user's own priority list in Settings,
 * defaulting to [LyricsSource.offered]; a [hidden][LyricsSource.hidden] one is
 * never asked, whatever the saved settings say:
 *
 *  - [LrcRed] — Apple Music TTML filed by ISRC, and the catalogue
 *    [BiniLyrics] itself answers from.
 *  - [BetterLyrics] and [BiniLyrics] — Apple Music TTML,
 *    per-syllable, from independent hosts so one having a bad day
 *    doesn't cost the timing.
 *  - [LyricsPlus] — the YouLy+ backend; finest timing of the lot, flakiest hosting.
 *  - [SimpMusicLyrics] — keyed on the video id, so it can't fetch the wrong edit.
 *  - [Unison] — contributed rather than licensed; thin, and occasionally the
 *    only place a track exists.
 *  - [LrcLib], [KuGou] — line-synced only, but between them
 *    almost always up, and [KuGou] carries a lot that the others don't.
 *
 * Every enabled source is asked *at the same time*, and answers are taken
 * as they land: the first good synced result is shown at once rather than
 * held hostage behind a slower source ahead of it in [order] (awaiting in
 * priority sequence meant one hanging provider ate the whole cap while
 * sources behind it had already answered — the sheet sat on "Checking for
 * lyrics" for 10-15s). [order] still breaks ties among answers in hand,
 * and a short grace window lets a better class of result (word-synced over
 * line-synced over plain) arrive before a lesser one is settled for.
 *
 * A word-timed answer wins outright. Failing that, a line-timed one is taken
 * from the highest-priority source that had it — better a whole line lighting
 * up in sync than the right animation on lyrics that don't exist.
 *
 * ### Matching on the recording
 *
 * Everything above matches a *name*, and a name is ambiguous in a way that
 * matters: a single and its album cut share a title, an artist and very nearly
 * a length, and routinely differ in the words. An ISRC names one recording and
 * settles it. Two sources accept one — [BiniLyrics] and [LyricsPlus] — and
 * [BiniLyrics] is also the one that hands them out, reporting the ISRC of
 * whatever its own search matched.
 *
 * So the recording is settled *before* anybody is asked for words: one small
 * search against [BiniLyrics], whose answer is a name every other source can
 * use. It costs a round trip at the head of the lookup, which is why it is
 * capped at [IDENTIFY_TIMEOUT_MS] and why its result is kept against the video
 * id — a track asked about twice pays for this once. A downloaded or local file
 * can skip it entirely: its own tags name the recording, which is what the
 * [isrc] parameter is for.
 *
 * Only run when the user has [LyricsSource.BINI_LYRICS] enabled. It is a
 * request to a third party like any other, and a source somebody has turned off
 * is a source this app does not contact — not even for something it would only
 * use to help the sources they left on.
 */
object LyricsRepository {

    /**
     * Where provider races run. Deliberately not a child of the caller's
     * scope: providers block on OkHttp calls that cancellation cannot
     * interrupt, and a structured scope waits for every loser to finish
     * its blocking call before returning — answers already in hand sat
     * unshown for tens of seconds behind that wait. Losers are cancelled
     * in the finally below and simply not awaited.
     */
    private val raceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Lyrics, and which source they turned out to come from. */
    data class Result(val source: LyricsSource, val lines: List<LyricLine>)

    /**
     * [sources] is the user's pick from Settings; anything not in it is not
     * contacted at all. An empty set means no lyrics, which is the same answer
     * as switching the feature off. [order] is tried first-to-last; a source
     * missing from it (an upgrade that added one after the order was last
     * saved) falls in after everything named, in [LyricsSource]'s own order.
     *
     * [prioritizeSyllableSync] decides what happens once *something* has come
     * back: off, the highest-priority source's own answer is taken as-is,
     * word-synced or not — priority is priority, and second-guessing it with
     * more network calls after it has already answered is not what "first"
     * was supposed to mean. On, a merely line-synced answer is kept only as a
     * fallback, and the search keeps going through the rest of [order] for a
     * word-synced one, taking the top-priority source that has one.
     */
    suspend fun lyrics(
        videoId: String,
        title: String,
        artist: String,
        durationMs: Long,
        album: String? = null,
        sources: Set<LyricsSource> = LyricsSource.entries.toSet(),
        order: List<LyricsSource> = LyricsSource.entries,
        prioritizeSyllableSync: Boolean = false,
        isrc: String? = null,
        /** Called from the provider job itself, including for lazily-started providers. */
        onSourceStarted: ((LyricsSource) -> Unit)? = null,
        /**
         * Reports a completed provider attempt. A null result is a genuine miss;
         * a cancelled race loser is deliberately not reported as one.
         */
        onSourceResult: ((LyricsSource, Result?) -> Unit)? = null,
        /** Lets callers turn a cancelled race loser back into "not fetched". */
        onSourceCancelled: ((LyricsSource) -> Unit)? = null,
    ): Result? {
        // lrc.red is pinned first, whatever order was saved before it
        // existed or however Settings was last rearranged: it is the
        // catalogue the other Apple hosts answer from, asked directly.
        // A source the listener switched off is still never contacted.
        val sequence = (listOf(LyricsSource.LRC_RED) + order + LyricsSource.offered)
            .distinct()
            .filter { it in sources && !it.hidden }
        if (sequence.isEmpty()) return null

        // One cache for every surface: the sheet, the panel and the lock
        // screen all ask here, so lyrics found in-app are already in hand
        // when the lock screen opens instead of being raced for again from
        // scratch (which left the lock line absent for a track whose lyrics
        // the sheet had already shown).
        val cacheKey = cacheKey(videoId, sequence, prioritizeSyllableSync)
        results[cacheKey]?.let { cached ->
            onSourceResult?.invoke(cached.source, cached)
            return cached
        }

        // Every source but [SimpMusicLyrics] is asked for a name, and
        // YouTube's is not the name anyone catalogued. Cleaned once, here,
        // rather than by whichever source thought to do it for itself.
        val searchTitle = title.forLyricsSearch()
        val searchArtist = artist.artistForLyricsSearch()

        // Settled before anyone is asked for words, so every source that can
        // name the recording does. What the caller knows beats what we worked
        // out last time, and both beat asking again.
        val known = isrc?.takeIf { it.isNotBlank() } ?: isrcs[videoId]
        // Identifying the recording used to sit in series ahead of the
        // whole race: every track paid up to the identify cap before any
        // source was even asked, although only the ISRC-capable sources
        // can use the answer. It now runs beside the race and only those
        // sources wait for it; everyone else starts at once.
        val identifyJob = if (known == null && LyricsSource.BINI_LYRICS in sequence) {
            raceScope.async {
                identify(videoId, searchTitle, searchArtist, durationMs, album, sequence)
            }
        } else {
            null
        }
        val documents = SharedDocuments(raceScope)

        // Genius is a plain text web scraper. To preserve bandwidth and avoid rate-limiting,
        // it starts lazily and is only contacted if all higher-priority synced sources miss.
        val racing: List<Pair<LyricsSource, Deferred<Result?>>> = sequence.map { source ->
            val startMode = if (source == LyricsSource.GENIUS) kotlinx.coroutines.CoroutineStart.LAZY else kotlinx.coroutines.CoroutineStart.DEFAULT
            source to raceScope.async(start = startMode) {
                onSourceStarted?.invoke(source)
                try {
                    // Only the sources that can name the recording wait
                    // for identify; the rest were already racing.
                    val hit = if (source in ISRC_SOURCES) identifyJob?.await() else null
                    val recording = known ?: hit?.isrc?.takeIf { it.isNotBlank() }
                    val found = fetch(
                        source,
                        videoId,
                        searchTitle,
                        searchArtist,
                        durationMs,
                        album,
                        recording,
                        hit,
                        documents::get,
                    )?.let { result(source, it) }
                    onSourceResult?.invoke(source, found)
                    found
                } catch (cancelled: CancellationException) {
                    onSourceCancelled?.invoke(source)
                    throw cancelled
                } catch (_: Exception) {
                    onSourceResult?.invoke(source, null)
                    null
                }
            }
        }

        return try {
            pick(racing.map { (source, job) -> source to suspend { job.await() } }, prioritizeSyllableSync)
                ?.also { if (it.lines.isNotEmpty()) results[cacheKey] = it }
        } finally {
            // Whoever lost the race is no longer worth waiting on, and
            // coroutineScope will not return while they are still running.
            racing.forEach { it.second.cancel() }
            identifyJob?.cancel()
            documents.cancel()
        }
    }

    /**
     * The first good answer as it lands, not the first in priority order:
     * providers race concurrently and completions are taken in arrival
     * order, so a slow or hanging source ahead in the order cannot hold a
     * result another source already produced hostage.
     *
     * A word-synced result wins the moment it arrives. A line-synced one
     * does too, unless [prioritizeSyllableSync] asks to keep looking for
     * word timing — then it is held as the fallback for a short grace
     * window ([GRACE_MS]), not for the whole race. A plain result is held
     * the same way while synced sources are still out. Among answers in
     * hand when the grace ends, priority order breaks the tie. Genius is
     * the lazy last resort: started only when nothing else produced
     * anything, and bounded by the same overall deadline.
     */
    internal suspend fun pick(
        racing: List<Pair<LyricsSource, suspend () -> Result?>>,
        prioritizeSyllableSync: Boolean,
    ): Result? = coroutineScope {
        val startedAt = System.nanoTime()
        fun elapsedMs() = (System.nanoTime() - startedAt) / 1_000_000

        val genius = racing.firstOrNull { it.first == LyricsSource.GENIUS }
        val priority = racing.mapIndexed { index, (source, _) -> source to index }.toMap()
        val pending = racing
            .filter { it.first != LyricsSource.GENIUS }
            .map { (source, await) ->
                source to async {
                        try { await() } catch (cancelled: CancellationException) { throw cancelled }
                        catch (_: Exception) { null }
                    }
            }
            .toMutableList()

        var lineSynced: Result? = null
        var plain: Result? = null
        // Once something usable is in hand, only this long is spent hoping
        // for a better class of answer before showing what we have.
        var graceEndsAtMs: Long? = null

        fun better(candidate: Result, current: Result?): Result =
            if (current == null ||
                (priority[candidate.source] ?: Int.MAX_VALUE) <
                (priority[current.source] ?: Int.MAX_VALUE)
            ) candidate else current

        try {
            while (pending.isNotEmpty()) {
                val waitMs = minOf(PICK_DEADLINE_MS, graceEndsAtMs ?: PICK_DEADLINE_MS) - elapsedMs()
                if (waitMs <= 0) break
                val (source, found) = withTimeoutOrNull(waitMs) {
                    // Explicit type: with clauses registered in a loop the
                    // compiler cannot infer select's result type, and the
                    // destructuring above fails to compile.
                    select<Pair<LyricsSource, Result?>> {
                        pending.forEach { (pendingSource, job) ->
                            job.onAwait { pendingSource to it }
                        }
                    }
                } ?: break
                pending.removeAll { it.first == source }
                if (found == null || found.lines.isEmpty()) continue
                when {
                    found.lines.any { it.isWordSynced } -> return@coroutineScope found
                    found.lines.any { it.timeMs > 0 } -> {
                        if (!prioritizeSyllableSync) return@coroutineScope found
                        lineSynced = better(found, lineSynced)
                        if (graceEndsAtMs == null) graceEndsAtMs = elapsedMs() + GRACE_MS
                    }
                    else -> {
                        plain = better(found, plain)
                        if (graceEndsAtMs == null) graceEndsAtMs = elapsedMs() + GRACE_MS
                    }
                }
            }
        } finally {
            // Losers are no longer worth waiting on, and coroutineScope
            // will not return while they are still running. Cancelling a
            // wrapper only stops waiting on the provider job; the caller's
            // own finally cancels the jobs themselves.
            pending.forEach { it.second.cancel() }
        }

        lineSynced ?: plain ?: genius?.let { (_, await) ->
            val waitMs = minOf(GENIUS_CAP_MS, PICK_DEADLINE_MS + GENIUS_CAP_MS - elapsedMs())
            if (waitMs <= 0) null
            else withTimeoutOrNull(waitMs) {
                try { await() } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { null }
            }
        }
    }

    private suspend fun fetch(
        source: LyricsSource,
        videoId: String,
        title: String,
        artist: String,
        durationMs: Long,
        album: String?,
        isrc: String?,
        /** What [identify] already found, where it ran; saves a second search. */
        hit: BiniLyrics.Hit?,
        /** Fetches a document once per lookup, however many sources want it. */
        get: suspend (String) -> String?,
    ): List<LyricLine>? {
        val found = when (source) {
            LyricsSource.LRC_RED -> LrcRed.lyrics(title, artist, durationMs, isrc, get)
            LyricsSource.BETTER_LYRICS -> BetterLyrics.lyrics(title, artist, durationMs, album)
            LyricsSource.BETTER_LYRICS_PORTATO -> BetterLyrics.portato(title, artist, durationMs, album)
            LyricsSource.LYRICS_PLUS -> LyricsPlus.lyrics(title, artist, durationMs, album, isrc)
            LyricsSource.BINI_LYRICS ->
                (hit?.let { BiniLyrics.lyricsFor(it, get) }
                    ?: BiniLyrics.lyrics(title, artist, durationMs, album, isrc, get))
                    ?.also { remember(videoId, it.isrc) }
                    ?.lines
            LyricsSource.UNISON -> Unison.lyrics(title, artist, durationMs, album)
            LyricsSource.SIMP_MUSIC -> SimpMusicLyrics.lyrics(videoId, durationMs)
            LyricsSource.YOUTUBE_TRANSCRIPT -> YouTubeTranscriptLyrics.lyrics(videoId)
            LyricsSource.YOUTUBE_MUSIC -> YouTubeMusicLyrics.lyrics(videoId)
            LyricsSource.LRCLIB -> LrcLib.lyrics(title, artist, durationMs)
            LyricsSource.KUGOU -> KuGou.lyrics(title, artist, durationMs, album)
            LyricsSource.MEGALOBIZ -> Megalobiz.lyrics(title, artist)
            LyricsSource.GENIUS -> Genius.lyrics(title, artist)
        }
        // An instrumental's "pure music, please enjoy" is no lyrics, whoever relays it.
        return found?.takeUnless(KuGou::isInstrumentalNotice)
    }

    /**
     * Whichever source won, its lines get the same last pass: the answering
     * vocal split off the lead so it can be drawn under it. Done here rather
     * than in each parser because most of them write it as a bracket and only
     * [TtmlLyrics] knows it structurally — [withBackgroundVocals] leaves that
     * one's own split alone.
     */
    private fun result(source: LyricsSource, lines: List<LyricLine>) =
        Result(source, lines.withBackgroundVocals())

    /**
     * Longest the lookup will wait to find out which recording this is.
     *
     * Short on purpose. Knowing the recording makes every match better, but not
     * knowing it only puts things back where they were a release ago, and a
     * lyrics panel sitting empty because one host is having a slow morning is a
     * worse failure than a fuzzy match.
     */
    /**
     * Sources that wait for identify's ISRC before asking. [LyricsSource.LRC_RED]
     * is deliberately not one: pinned first but made to wait on BiniLyrics'
     * search, it started every race up to [IDENTIFY_TIMEOUT_MS] behind
     * sources that began at once and lost to slower catalogues answering
     * sooner. It searches lrc.red itself when no ISRC is already known.
     */
    private val ISRC_SOURCES = setOf(
        LyricsSource.BINI_LYRICS,
        LyricsSource.LYRICS_PLUS,
    )

    private const val IDENTIFY_TIMEOUT_MS = 900L

    /** Hard deadline for the synced-source race, from the race start. */
    private const val PICK_DEADLINE_MS = 10_000L

    /**
     * How long a usable-but-lesser answer waits for a better class of one
     * (word-synced over line-synced, synced over plain) before it is shown.
     */
    private const val GRACE_MS = 1_200L

    /** Longest [pick] waits on the lazy Genius scrape once it is reached. */
    private const val GENIUS_CAP_MS = 3_000L

    /** How many tracks' lyrics to keep in hand; see [results]. */
    private const val REMEMBERED_RESULTS = 50

    /**
     * Lyrics already found, by track and the settings that chose them, so
     * every surface — sheet, panel, lock screen — shares one answer instead
     * of each racing the providers again. In memory only, like [isrcs]:
     * losing it costs one lookup, keeping it on disk would keep a wrong
     * answer on disk too. Only non-empty results are kept; a miss is
     * retried next time.
     */
    private val results: MutableMap<String, Result> = Collections.synchronizedMap(
        object : LinkedHashMap<String, Result>(REMEMBERED_RESULTS, 0.75f, true) {
            override fun removeEldestEntry(eldest: Map.Entry<String, Result>) =
                size > REMEMBERED_RESULTS
        },
    )

    private fun cacheKey(
        videoId: String,
        sequence: List<LyricsSource>,
        prioritizeSyllableSync: Boolean,
    ): String = buildString {
        append(videoId)
        append('|')
        sequence.forEach { append(it.name).append(',') }
        append('|').append(prioritizeSyllableSync)
    }

    /**
     * The one request made before the race: which recording is this?
     *
     * Skipped entirely when the source that answers it is switched off, and
     * given up on rather than waited out — see [IDENTIFY_TIMEOUT_MS]. What it
     * finds is remembered, so a track pays for this once rather than once per
     * lookup, and the hit is handed back so [BiniLyrics] need not search twice.
     */
    private suspend fun identify(
        videoId: String,
        title: String,
        artist: String,
        durationMs: Long,
        album: String?,
        sequence: List<LyricsSource>,
    ): BiniLyrics.Hit? {
        if (LyricsSource.BINI_LYRICS !in sequence) return null
        val hit = withTimeoutOrNull(IDENTIFY_TIMEOUT_MS) {
            try {
                BiniLyrics.identify(title, artist, durationMs, album)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        }
        if (hit == null) return null
        remember(videoId, hit.isrc)
        return hit
    }

    /** How many recordings to keep in hand; see [isrcs]. */
    private const val REMEMBERED = 100

    /**
     * The recording behind a video id, once something has worked it out.
     *
     * Bounded, least-recently-used, and in memory only. This is a shortcut,
     * not a store: losing it costs one fuzzy match, which is what every lookup
     * did before any of this, and keeping it on disk would mean keeping a
     * wrong answer on disk too.
     */
    private val isrcs: MutableMap<String, String> = Collections.synchronizedMap(
        object : LinkedHashMap<String, String>(REMEMBERED, 0.75f, true) {
            override fun removeEldestEntry(eldest: Map.Entry<String, String>) = size > REMEMBERED
        },
    )

    private fun remember(videoId: String, isrc: String?) {
        if (isrc.isNullOrBlank() || videoId.isEmpty()) return
        isrcs.put(videoId, isrc)
    }

    /**
     * Documents fetched during one lookup, by URL, so two sources after the
     * same file make one request between them. That is the ordinary case, not
     * an edge: [BiniLyrics]' search answers with an [LrcRed] URL, and [LrcRed],
     * handed the ISRC that search found, asks for exactly that URL too.
     *
     * Each download runs in the lookup's own scope rather than the asking
     * source's, so the source that started it losing the race doesn't take
     * the other one's copy down with it; [cancel] ends whatever is left.
     */
    private class SharedDocuments(private val scope: CoroutineScope) {
        private val inFlight = ConcurrentHashMap<String, Deferred<String?>>()

        suspend fun get(url: String): String? =
            inFlight.computeIfAbsent(url) { scope.async(Dispatchers.IO) { lyricsGet(url) } }.await()

        fun cancel() = inFlight.values.forEach { it.cancel() }
    }
}
