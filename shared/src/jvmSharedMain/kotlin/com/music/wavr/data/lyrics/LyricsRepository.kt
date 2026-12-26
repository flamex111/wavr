@file:OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)

package com.music.wavr.data.lyrics

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.security.MessageDigest
import kotlin.io.encoding.Base64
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
 *  - [SimpMusicLyrics] and [Megalobiz] — last resorts after [Genius],
 *    only asked when the canonical series above missed; [SimpMusicLyrics]
 *    is keyed on the video id, so it can't fetch the wrong edit.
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
     * The listener's own .lrc for a song, when the app has one stored.
     * Checked before every provider and before the cache: a file the
     * listener chose themselves outranks anything fetched. Null (the
     * default, and desktop) leaves the race exactly as it was.
     */
    @Volatile
    var customLyricsProvider: ((title: String, artist: String) -> List<LyricLine>?)? = null

    /**
     * Lyrics already in hand for this song — memory or disk cache, plus a
     * custom .lrc — without contacting any provider. For searching the
     * cached lines; a miss is simply empty.
     */
    fun cachedLyrics(title: String, artist: String): List<LyricLine> {
        customLyricsProvider?.invoke(title, artist)
            ?.takeIf { it.isNotEmpty() }?.let { return it }
        val key = songKey(title, artist)
        val cached = cachedProviders(key, 0L, LyricsSource.offered)
        return bestOf(cached.values, LyricsSource.offered)?.lines ?: emptyList()
    }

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
    /**
     * One provider race per song, however many surfaces ask at once.
     *
     * This is the auto-load fix. A track change used to start up to seven
     * full races for overlapping songs — the player UI, the playback
     * service, and prefetch for the next five queue tracks — each asking
     * every provider on the same bounded IO pool with blocking HTTP. The
     * playing track's own providers queued behind its own prefetch storm,
     * their budgets expired, and the sheet settled on "Tap to fetch" for
     * providers the automatic race never got a thread for; a later manual
     * tap, one provider with the pool drained, then worked. That was
     * "khud se load nahi, tap se ho jata hai" on every queued song.
     *
     * Now concurrent [lyrics] calls for the same song join one flight:
     * one race, callbacks fanned out to every caller, and a caller who
     * joins mid-race is first replayed what already started, landed, or
     * was cancelled, so its provider sheet is never missing rows the race
     * already settled. The race runs in [raceScope], so one caller going
     * away (track skipped, lookup cap) does not cancel it for the others.
     */
    private val flights = ConcurrentHashMap<String, LyricsFlight>()
    private val flightLock = Any()

    /** One caller's provider callbacks, fanned out to by its flight. */
    private class FlightListener(
        val onStarted: ((LyricsSource) -> Unit)?,
        val onResult: ((LyricsSource, Result?) -> Unit)?,
        val onCancelled: ((LyricsSource) -> Unit)?,
    )

    private class LyricsFlight(
        val sequence: List<LyricsSource>,
        val durationMs: Long,
        val prioritizeSyllableSync: Boolean,
    ) {
        lateinit var deferred: Deferred<Result?>

        private val lock = Any()
        private val listeners = mutableListOf<FlightListener>()
        private val started = mutableSetOf<LyricsSource>()
        private val results = mutableMapOf<LyricsSource, Result?>()
        private val cancelled = mutableSetOf<LyricsSource>()

        /**
         * Registers [listener] and returns what it missed, for [replayTo].
         * Registration and the snapshot are one step, so no event can fall
         * between them; replay itself runs outside the lock, because a
         * callback may ask this repository for something else.
         */
        fun addListener(
            listener: FlightListener,
        ): Triple<Set<LyricsSource>, Map<LyricsSource, Result?>, Set<LyricsSource>> =
            synchronized(lock) {
                listeners += listener
                Triple(started.toSet(), results.toMap(), cancelled.toSet())
            }

        fun replayTo(
            listener: FlightListener,
            missed: Triple<Set<LyricsSource>, Map<LyricsSource, Result?>, Set<LyricsSource>>,
        ) {
            val (missedStarted, missedResults, missedCancelled) = missed
            missedStarted.forEach { source -> safely { listener.onStarted?.invoke(source) } }
            missedResults.forEach { (source, result) ->
                safely { listener.onResult?.invoke(source, result) }
            }
            // A result supersedes an earlier cancellation of the same
            // provider (a late hit after the pick gave up on it).
            missedCancelled.filter { it !in missedResults }.forEach { source ->
                safely { listener.onCancelled?.invoke(source) }
            }
        }

        fun emitStarted(source: LyricsSource) {
            val targets = synchronized(lock) {
                started += source
                listeners.toList()
            }
            targets.forEach { safely { it.onStarted?.invoke(source) } }
        }

        fun emitResult(source: LyricsSource, result: Result?) {
            val targets = synchronized(lock) {
                results[source] = result
                cancelled -= source
                listeners.toList()
            }
            targets.forEach { safely { it.onResult?.invoke(source, result) } }
        }

        fun emitCancelled(source: LyricsSource) {
            val targets = synchronized(lock) {
                // Already answered: a cancellation must not demote a hit.
                if (source in results) return
                cancelled += source
                listeners.toList()
            }
            targets.forEach { safely { it.onCancelled?.invoke(source) } }
        }

        /** One caller's callback throwing must not kill the shared race. */
        private inline fun safely(block: () -> Unit) {
            try {
                block()
            } catch (_: Exception) {
            }
        }
    }

    private val prefetching = ConcurrentHashMap.newKeySet<String>()

    /**
     * When a song was last prefetched, hit or miss. A miss used to leave
     * no trace, so every player sync event re-raced the next five songs
     * against the playing track's own lookup, all song long. A prefetched
     * song is not prefetched again for [PREFETCH_NEGATIVE_TTL_MS]; the
     * playing track's own [lyrics] call is never blocked by this.
     */
    private val prefetchAttempted = ConcurrentHashMap<String, Long>()

    /** One prefetch race at a time; the playing track always goes first. */
    private val prefetchGate = Semaphore(1)

    /**
     * Warm the cache for an upcoming queue track; deduped, fire-and-forget.
     *
     * Deliberately the lowest priority work in this object: it waits
     * [startDelayMs] (the caller staggers the next five), then takes the
     * single prefetch slot, then waits for any *other* song's race — the
     * playing track's above all — to finish before asking anybody. If the
     * queue keeps moving and that wait runs out, the prefetch is dropped
     * without recording an attempt, so a later track change may queue it
     * again; by then it may simply be the playing track, whose own lookup
     * needs no warming.
     */
    fun prefetch(
        videoId: String, title: String, artist: String, durationMs: Long,
        album: String? = null,
        sources: Set<LyricsSource> = LyricsSource.entries.toSet(),
        order: List<LyricsSource> = LyricsSource.entries,
        prioritizeSyllableSync: Boolean = false,
        startDelayMs: Long = PREFETCH_DELAY_MS,
    ) {
        if (durationMs <= 0L) return
        val key = songKey(title, artist)
        val lastAttempt = prefetchAttempted[key]
        if (lastAttempt != null &&
            System.currentTimeMillis() - lastAttempt < PREFETCH_NEGATIVE_TTL_MS
        ) {
            return
        }
        if (!prefetching.add(key)) return
        raceScope.launch {
            try {
                if (startDelayMs > 0L) delay(startDelayMs)
                prefetchGate.withPermit {
                    var waitedMs = 0L
                    while (flights.keys.any { it != key } && waitedMs < PREFETCH_MAX_WAIT_MS) {
                        delay(PREFETCH_PRIORITY_POLL_MS)
                        waitedMs += PREFETCH_PRIORITY_POLL_MS
                    }
                    if (flights.keys.any { it != key }) return@withPermit
                    val attemptedAt = prefetchAttempted[key]
                    if (attemptedAt != null &&
                        System.currentTimeMillis() - attemptedAt < PREFETCH_NEGATIVE_TTL_MS
                    ) {
                        return@withPermit
                    }
                    prefetchAttempted[key] = System.currentTimeMillis()
                    if (prefetchAttempted.size > PREFETCH_ATTEMPTED_CAP) {
                        val cutoff = System.currentTimeMillis() - PREFETCH_NEGATIVE_TTL_MS
                        prefetchAttempted.keys
                            .filter { (prefetchAttempted[it] ?: 0L) < cutoff }
                            .forEach { prefetchAttempted.remove(it) }
                    }
                    lyrics(
                        videoId, title, artist, durationMs, album, sources, order,
                        prioritizeSyllableSync = prioritizeSyllableSync,
                    )
                }
            } catch (_: Exception) {
            } finally {
                prefetching.remove(key)
            }
        }
    }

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
        // The listener's own .lrc wins outright, even with every provider
        // switched off — it is not a service being contacted.
        customLyricsProvider?.invoke(title, artist)
            ?.takeIf { it.isNotEmpty() }
            ?.let { return Result(LyricsSource.CUSTOM_FILE, it) }
        // Canonical provider order, series-wise (BitChord v1.12 mechanism,
        // adapted with credit): lrc.red main first, then BiniLyrics,
        // BetterLyrics, BetterLyrics Portato, LyricsPlus, Unison,
        // Official captions, Official lyrics, KuGou, LRCLIB, Genius, and
        // only then SimpMusic and Megalobiz as last resorts.
        // That is LyricsSource.offered declaration order; a stale saved
        // order must not reshuffle it (Official sources were being moved
        // behind KuGou/LRCLIB, and the sheet disagreed with the race).
        // A source switched off is still never contacted, and a manual
        // single-provider fetch still asks only that provider.
        val sequence = LyricsSource.offered.filter { it in sources }
        if (sequence.isEmpty()) return null

        // Join the race already running for this song instead of starting
        // a second (or seventh) one — see [flights]. A caller only joins
        // a flight that asks at least the sources it asked for, under the
        // same syllable preference, matched against a compatible length:
        // a flight started before the duration landed must not be joined
        // by a caller who knows it (its match, and the cache entry it
        // writes, would be made against no length at all), and a length
        // seconds away is a different edit. Anything else starts its own
        // race and becomes the flight later callers join; the older race
        // still answers its own callers and cannot evict the newer one.
        val songKey = songKey(title, artist)
        val listener = FlightListener(onSourceStarted, onSourceResult, onSourceCancelled)
        val flight: LyricsFlight
        val missed: Triple<Set<LyricsSource>, Map<LyricsSource, Result?>, Set<LyricsSource>>
        synchronized(flightLock) {
            val existing = flights[songKey]
            val joinable = existing != null &&
                existing.prioritizeSyllableSync == prioritizeSyllableSync &&
                existing.sequence.containsAll(sequence) &&
                !(existing.durationMs <= 0L && durationMs > 0L) &&
                !(existing.durationMs > 0L && durationMs > 0L &&
                    kotlin.math.abs(existing.durationMs - durationMs) > DURATION_TOLERANCE_MS)
            flight = if (joinable) {
                existing!!
            } else {
                LyricsFlight(sequence, durationMs, prioritizeSyllableSync).also { created ->
                    created.deferred = raceScope.async {
                        runRace(
                            videoId, title, artist, durationMs, album, sequence,
                            prioritizeSyllableSync, isrc, songKey, created,
                        )
                    }
                    flights[songKey] = created
                    created.deferred.invokeOnCompletion {
                        flights.remove(songKey, created)
                    }
                }
            }
            missed = flight.addListener(listener)
        }
        flight.replayTo(listener, missed)
        // Awaiting a raceScope deferred: this caller being cancelled
        // (skipped track, lookup cap) leaves the race running for every
        // other caller and for the cache.
        return flight.deferred.await()
    }

    /** The one shared race behind [lyrics]; callbacks go through [flight]. */
    private suspend fun runRace(
        videoId: String,
        title: String,
        artist: String,
        durationMs: Long,
        album: String?,
        sequence: List<LyricsSource>,
        prioritizeSyllableSync: Boolean,
        isrc: String?,
        songKey: String,
        flight: LyricsFlight,
    ): Result? {

        // One cache for every surface: the sheet, the panel and the lock
        // screen all ask here, so lyrics found in-app are already in hand
        // when the lock screen opens instead of being raced for again from
        // scratch (which left the lock line absent for a track whose lyrics
        // the sheet had already shown).
        //
        // The cache is keyed on the *song* (cleaned title + artist, with the
        // duration checked on read), not the video id and not the settings
        // that chose the answer. The old key — videoId|sequence|prioritize,
        // in memory only, holding just the race winner — missed on replay
        // after a restart, after a lossless substitution swapped the id
        // under the same song, after any Settings reorder, and for every
        // manual single-provider fetch (a different sequence). Each miss
        // re-raced every provider, and a provider having a bad minute then
        // reported "not found" for lyrics it had already handed over once.
        // Now every provider's hit is kept, in memory and on disk, and a
        // replay is answered from it before anyone is asked again.
        val cached = withContext(Dispatchers.IO) { cachedProviders(songKey, durationMs, sequence) }
        cached.values.forEach { flight.emitResult(it.source, it) }
        val cachedBest = bestOf(cached.values, sequence)
        if (cachedBest != null && cachedBest.lines.any { it.timeMs > 0 } &&
            (cachedBest.lines.any { it.isWordSynced } ||
                !prioritizeSyllableSync ||
                LyricsSource.LRC_RED !in sequence ||
                LyricsSource.LRC_RED in cached)
        ) {
            // Synced lyrics already in hand and no better class left to
            // hope for from the pinned first source: answer now, no race,
            // no "Getting the lyrics" on a song already known.
            return cachedBest
        }
        // A lesser cached answer (plain, or line-synced with lrc.red still
        // untried) has already been reported above so the caller can show
        // it at once; the race below is only an upgrade hunt, and its
        // result is merged with the cache before returning.

        // Every source but [SimpMusicLyrics] is asked for a name, and
        // YouTube's is not the name anyone catalogued. Cleaned once, here,
        // rather than by whichever source thought to do it for itself.
        val searchTitle = title.forLyricsSearch()
        val searchArtist = artist.artistForLyricsSearch().primaryLyricsArtist()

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

        // Genius, SimpMusic and Megalobiz are last resorts after the
        // canonical series: they start lazily and are only contacted if
        // everything above them missed or offered a lesser class of
        // timing, so enabling them adds no load to a song the series
        // already answered. See [pick].
        val racing: List<Pair<LyricsSource, Deferred<Result?>>> = sequence.map { source ->
            val startMode = if (source in LAST_RESORT_SOURCES) kotlinx.coroutines.CoroutineStart.LAZY else kotlinx.coroutines.CoroutineStart.DEFAULT
            source to raceScope.async(start = startMode) {
                flight.emitStarted(source)
                try {
                    // Only the sources that can name the recording wait
                    // for identify; the rest were already racing.
                    val hit = if (source in ISRC_SOURCES) identifyJob?.await() else null
                    val recording = known ?: hit?.isrc?.takeIf { it.isNotBlank() }
                    val fetchStartedAt = System.nanoTime()
                    var found = withTimeoutOrNull(PROVIDER_BUDGET_MS) { fetch(
                        source,
                        videoId,
                        searchTitle,
                        searchArtist,
                        durationMs,
                        album,
                        recording,
                        hit,
                        documents::get,
                    ) }?.let { result(source, it) }
                    // Budget expiry is not a miss: a provider cut off
                    // mid-search must not be reported NOT_FOUND (the
                    // sheet lied on every slow song). It reports as
                    // cancelled -> NOT_FETCHED, tap retries it.
                    var timedOut = found == null &&
                        (System.nanoTime() - fetchStartedAt) / 1_000_000 >= PROVIDER_BUDGET_MS - 50
                    // lrc.red searched by name and missed: the recording
                    // identify found meanwhile names it exactly, and
                    // lrc.red files by ISRC — ask once more by code
                    // before giving the pinned first source up as a miss.
                    if (found == null && !timedOut && source == LyricsSource.LRC_RED &&
                        recording == null && identifyJob != null
                    ) {
                        val identified = withTimeoutOrNull(IDENTIFY_TIMEOUT_MS + 2_000L) {
                            identifyJob.await()
                        }?.isrc?.takeIf { it.isNotBlank() }
                        if (identified != null) {
                            // Same budget as the first ask: this second
                            // fetch used to run unbounded, so one hung
                            // lrc.red document left its sheet row on
                            // "Fetching" long after lyrics were showing.
                            val secondStartedAt = System.nanoTime()
                            found = withTimeoutOrNull(PROVIDER_BUDGET_MS) {
                                fetch(
                                    source, videoId, searchTitle, searchArtist,
                                    durationMs, album, identified, null, documents::get,
                                )
                            }?.let { result(source, it) }
                            if (found == null &&
                                (System.nanoTime() - secondStartedAt) / 1_000_000 >=
                                PROVIDER_BUDGET_MS - 50
                            ) {
                                timedOut = true
                            }
                        }
                    }
                    if (found != null && found.lines.isNotEmpty()) {
                        rememberProvider(songKey, durationMs, found)
                    }
                    if (timedOut) flight.emitCancelled(source)
                    else flight.emitResult(source, found)
                    found
                } catch (cancelled: CancellationException) {
                    flight.emitCancelled(source)
                    throw cancelled
                } catch (_: Exception) {
                    // A network/host failure is not a genuine miss.
                    // BitChord reports only a completed null answer as
                    // NOT_FOUND; an errored provider stays NOT_FETCHED
                    // (tap retries) instead of the sheet claiming
                    // "not found" on every provider after one bad minute.
                    flight.emitCancelled(source)
                    null
                }
            }
        }

        var pickedResult: Result? = null
        return try {
            val picked = pick(
                racing.map { (source, job) -> source to suspend { job.await() } },
                prioritizeSyllableSync,
            )
            pickedResult = picked
            // Never settle for less than the cache already held: a race
            // that timed out or came back plain must not displace a synced
            // answer found on an earlier play.
            val merged = bestOf(
                listOfNotNull(picked, cachedBest) +
                    withContext(Dispatchers.IO) {
                        cachedProviders(songKey, durationMs, sequence)
                    }.values,
                sequence,
            )
            merged
        } finally {
            // A synced answer is already showing: cancel the losers now
            // so their sheet rows settle at once instead of spinning
            // "Fetching" behind lyrics the listener can already see.
            // Only a plain/no answer keeps the short late-hit grace,
            // where a late synced hit can still upgrade the panel.
            val settledSynced = pickedResult?.lines?.any { it.timeMs > 0 } == true ||
                cachedBest?.lines?.any { it.timeMs > 0 } == true
            if (settledSynced) {
                racing.forEach { it.second.cancel() }
                identifyJob?.cancel()
                documents.cancel()
            } else {
                raceScope.launch {
                    delay(LATE_HIT_GRACE_MS)
                    racing.forEach { it.second.cancel() }
                    identifyJob?.cancel()
                    documents.cancel()
                }
            }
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
     * hand when the grace ends, priority order breaks the tie. Genius,
     * SimpMusic and Megalobiz are the lazy last resorts after the canonical
     * series: started one at a time, in that order, only when what is in
     * hand is a lesser class of timing than they could offer — Genius's
     * plain text never displaces plain or line-synced words already
     * showing, SimpMusic's word timing may displace either, Megalobiz's
     * lines may displace plain text — each bounded by [LAST_RESORT_CAP_MS].
     */
    internal suspend fun pick(
        racing: List<Pair<LyricsSource, suspend () -> Result?>>,
        prioritizeSyllableSync: Boolean,
    ): Result? = coroutineScope {
        val startedAt = System.nanoTime()
        fun elapsedMs() = (System.nanoTime() - startedAt) / 1_000_000

        val lastResorts = racing.filter { it.first in LAST_RESORT_SOURCES }
        val priority = racing.mapIndexed { index, (source, _) -> source to index }.toMap()
        val pending = racing
            .filter { it.first !in LAST_RESORT_SOURCES }
            .map { (source, await) ->
                source to async {
                        try { await() } catch (cancelled: CancellationException) { throw cancelled }
                        catch (_: Exception) { null }
                    }
            }
            .toMutableList()

        var lineSynced: Result? = null
        var plain: Result? = null
        var wordSynced: Result? = null
        // lrc.red is pinned first and gets its chance to answer before
        // the race settles on anyone else: settling early cancelled it
        // mid-search (the caller's finally), so faster line-only sources
        // — YouTube above all — won by speed, not by priority. Answers
        // in hand are still reported to the caller the moment they land
        // (onSourceResult), so the panel shows synced words at once;
        // only the final pick waits, and only until lrc.red resolves
        // or [LRC_RED_GRACE_MS] passes.
        var lrcRedPending = pending.any { it.first == LyricsSource.LRC_RED }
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
                // While lrc.red is still out, the lesser-answer grace
                // must not cut its wait short.
                val waitMs = (if (lrcRedPending) {
                    minOf(PICK_DEADLINE_MS, LRC_RED_GRACE_MS)
                } else {
                    minOf(PICK_DEADLINE_MS, graceEndsAtMs ?: PICK_DEADLINE_MS)
                }) - elapsedMs()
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
                if (source == LyricsSource.LRC_RED) lrcRedPending = false
                if (found != null && found.lines.isNotEmpty()) {
                    when {
                        found.lines.any { it.isWordSynced } ->
                            wordSynced = better(found, wordSynced)
                        found.lines.any { it.timeMs > 0 } ->
                            lineSynced = better(found, lineSynced)
                        else -> plain = better(found, plain)
                    }
                    if (graceEndsAtMs == null) graceEndsAtMs = elapsedMs() + GRACE_MS
                }
                // Settle once lrc.red has had its say (hit or miss), or
                // its grace has run out. A word-synced answer settles at
                // once after that; a line-synced one too, unless syllable
                // sync is prioritised and no word answer is in yet.
                if (!lrcRedPending || elapsedMs() >= LRC_RED_GRACE_MS) {
                    wordSynced?.let { return@coroutineScope it }
                    if (!prioritizeSyllableSync) {
                        lineSynced?.let { return@coroutineScope it }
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

        if (wordSynced != null) return@coroutineScope wordSynced
        if (lineSynced != null && !prioritizeSyllableSync) return@coroutineScope lineSynced

        // Last resorts, in series order. A manual single-provider fetch
        // for one of them lands here too, with nothing in hand.
        fun rank(result: Result?): Int = when {
            result == null || result.lines.isEmpty() -> -1
            result.lines.any { it.isWordSynced } -> 2
            result.lines.any { it.timeMs > 0 } -> 1
            else -> 0
        }
        var best: Result? = lineSynced ?: plain
        for ((source, await) in lastResorts) {
            // The best class this source could offer; asking it when that
            // cannot beat what is already showing is load for nothing.
            val bestPossible = when (source) {
                LyricsSource.SIMP_MUSIC -> 2
                LyricsSource.MEGALOBIZ -> 1
                else -> 0
            }
            if (bestPossible <= rank(best)) continue
            val waitMs = minOf(
                LAST_RESORT_CAP_MS,
                PICK_DEADLINE_MS + LAST_RESORT_CAP_MS * lastResorts.size - elapsedMs(),
            )
            if (waitMs <= 0) break
            val found = withTimeoutOrNull(waitMs) {
                try { await() } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { null }
            }
            if (found != null && found.lines.isNotEmpty() && rank(found) > rank(best)) {
                best = found
            }
        }
        best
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
            // Keyed on the exact YouTube video: a catalogue id that is not
            // one ("sp:…" and friends) can only miss, so it is not asked.
            LyricsSource.SIMP_MUSIC ->
                if (':' in videoId) null else SimpMusicLyrics.lyrics(videoId, durationMs)
            LyricsSource.YOUTUBE_TRANSCRIPT ->
                if (':' in videoId) null else YouTubeTranscriptLyrics.lyrics(videoId)
            LyricsSource.YOUTUBE_MUSIC ->
                if (':' in videoId) null else YouTubeMusicLyrics.lyrics(videoId)
            LyricsSource.LRCLIB -> LrcLib.lyrics(title, artist, durationMs)
            LyricsSource.KUGOU -> KuGou.lyrics(title, artist, durationMs, album)
            LyricsSource.MEGALOBIZ -> Megalobiz.lyrics(title, artist)
            LyricsSource.GENIUS -> Genius.lyrics(title, artist)
            // Never fetched: answered from the listener's file before the race.
            LyricsSource.CUSTOM_FILE -> null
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
    private const val PICK_DEADLINE_MS = 7_000L

    /**
     * How long a usable-but-lesser answer waits for a better class of one
     * (word-synced over line-synced, synced over plain) before it is shown.
     */
    private const val GRACE_MS = 800L

    /**
     * Longest the pick waits for pinned-first lrc.red before settling on
     * a faster source's answer already in hand. Its search + document is
     * two requests; four seconds covers a slow morning without leaving
     * the panel on a lesser answer for the whole race.
     */
    private const val LRC_RED_GRACE_MS = 2_500L

    /** Per-provider budget: multi-request providers (search+document,
     *  mirror races) used to chain 6s HTTP timeouts into 12-18s of
     *  sheet FETCHING on every song. Cut off = not fetched, not a miss. */
    private const val PROVIDER_BUDGET_MS = 6_000L

    /** Late hits may still land in cache this long after the pick. */
    private const val LATE_HIT_GRACE_MS = 4_000L

    /** Longest [pick] waits on each lazy last resort once it is reached. */
    private const val LAST_RESORT_CAP_MS = 3_000L

    /**
     * Asked only after the canonical series, one at a time and lazily:
     * Genius, then SimpMusic, then Megalobiz, in declaration order.
     */
    private val LAST_RESORT_SOURCES = setOf(
        LyricsSource.GENIUS,
        LyricsSource.SIMP_MUSIC,
        LyricsSource.MEGALOBIZ,
    )

    /** A prefetched song, hit or miss, is not prefetched again this soon. */
    private const val PREFETCH_NEGATIVE_TTL_MS = 10 * 60_000L

    /** Default wait before a prefetch asks anybody; callers stagger more. */
    private const val PREFETCH_DELAY_MS = 4_000L

    /** Longest a prefetch waits for another song's race before dropping. */
    private const val PREFETCH_MAX_WAIT_MS = 30_000L

    private const val PREFETCH_PRIORITY_POLL_MS = 500L

    /** Bound on [prefetchAttempted]; expired entries are pruned past it. */
    private const val PREFETCH_ATTEMPTED_CAP = 200

    /** How many songs' provider hits to keep in hand; see [providerCache]. */
    private const val REMEMBERED_SONGS = 100

    /**
     * Every provider hit for a song, by [songKey] then source. In memory
     * for speed, mirrored to disk (see [installCacheDir]) so a replay
     * after a restart is still answered without a race. Only hits are
     * kept — a miss is retried next time, never remembered as fact.
     */
    private val providerCache: MutableMap<String, MutableMap<LyricsSource, Result>> =
        Collections.synchronizedMap(
            object : LinkedHashMap<String, MutableMap<LyricsSource, Result>>(
                REMEMBERED_SONGS, 0.75f, true,
            ) {
                override fun removeEldestEntry(
                    eldest: Map.Entry<String, MutableMap<LyricsSource, Result>>,
                ) = size > REMEMBERED_SONGS
            },
        )

    /** Where provider hits persist; set by the app, see [installCacheDir]. */
    @Volatile
    private var diskDir: File? = null

    /**
     * Points the persistent lyrics cache at [dir] (the app's files dir on
     * Android). Until this is called — desktop, tests — the cache falls
     * back to `~/.wavr/lyrics-cache` when a home directory exists, and to
     * memory-only when it does not. Safe to call repeatedly.
     */
    fun installCacheDir(dir: File) {
        diskDir = dir
    }

    private fun cacheDir(): File? {
        diskDir?.let { return it }
        val home = System.getProperty("user.home")?.takeIf { it.isNotBlank() }
            ?: return null
        return File(home, ".wavr/lyrics-cache").also { diskDir = it }
    }

    /**
     * The song, not the upload: cleaned title + artist, case- and
     * punctuation-folded. The same recording reached through a different
     * video id (lossless substitution, a re-upload, search vs library)
     * lands on the same key; the duration stored beside the lyrics is
     * checked on read so a different edit of the same name is refused.
     */
    private fun songKey(title: String, artist: String): String {
        fun fold(value: String) = value.lowercase()
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
        val raw = fold(title.forLyricsSearch()) + "|" + fold(artist.artistForLyricsSearch())
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    /** Best of [candidates]: word-synced, then line-synced, then plain; ties by [sequence]. */
    private fun bestOf(candidates: Collection<Result>, sequence: List<LyricsSource>): Result? {
        fun rank(result: Result) = when {
            result.lines.any { it.isWordSynced } -> 2
            result.lines.any { it.timeMs > 0 } -> 1
            else -> 0
        }
        return candidates.filter { it.lines.isNotEmpty() }
            .maxWithOrNull(
                compareBy<Result> { rank(it) }
                    .thenBy { -(sequence.indexOf(it.source).takeIf { i -> i >= 0 } ?: sequence.size) },
            )
    }

    /**
     * Provider hits already held for [songKey] among [sequence], loading
     * any that are only on disk. A stored hit whose duration disagrees
     * with [durationMs] by more than a few seconds is a different edit
     * and is left out (but not deleted: another play may match it).
     */
    private fun cachedProviders(
        songKey: String,
        durationMs: Long,
        sequence: List<LyricsSource>,
    ): Map<LyricsSource, Result> {
        val held = synchronized(providerCache) {
            providerCache.getOrPut(songKey) { ConcurrentHashMap() }
        }
        val found = mutableMapOf<LyricsSource, Result>()
        for (source in sequence) {
            held[source]?.let { found[source] = it; continue }
            val fromDisk = readDisk(songKey, source, durationMs) ?: continue
            held[source] = fromDisk
            found[source] = fromDisk
        }
        return found
    }

    private fun rememberProvider(songKey: String, durationMs: Long, result: Result) {
        synchronized(providerCache) {
            providerCache.getOrPut(songKey) { ConcurrentHashMap() }[result.source] = result
        }
        // Disk write off the provider's path: the answer is already in
        // hand and must not wait on the filesystem to be shown.
        raceScope.launch { writeDisk(songKey, durationMs, result) }
    }

    private fun diskFile(songKey: String, source: LyricsSource): File? =
        cacheDir()?.let { File(it, "$songKey-${source.name}.lyr") }

    private fun readDisk(songKey: String, source: LyricsSource, durationMs: Long): Result? {
        val file = diskFile(songKey, source) ?: return null
        return try {
            if (!file.isFile) return null
            val lines = file.readLines(Charsets.UTF_8)
            if (lines.size < 3 || lines[0] != CACHE_FORMAT) return null
            val storedDuration = lines[1].toLongOrNull() ?: return null
            if (durationMs > 0 && storedDuration > 0 &&
                kotlin.math.abs(storedDuration - durationMs) > DURATION_TOLERANCE_MS
            ) {
                return null
            }
            if (lines[2] != source.name) return null
            val decoded = lines.drop(3).mapNotNull { decodeLine(it) }
            decoded.takeIf { it.isNotEmpty() }?.let { Result(source, it) }
        } catch (_: Exception) {
            null
        }
    }

    private fun writeDisk(songKey: String, durationMs: Long, result: Result) {
        try {
            val file = diskFile(songKey, result.source) ?: return
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(
                buildString {
                    appendLine(CACHE_FORMAT)
                    appendLine(durationMs)
                    appendLine(result.source.name)
                    result.lines.forEach { appendLine(encodeLine(it)) }
                },
                Charsets.UTF_8,
            )
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
            pruneDisk(file.parentFile)
        } catch (_: Exception) {
            // A cache that cannot write is still a cache in memory.
        }
    }

    /** Keeps the disk cache bounded; oldest provider files go first. */
    private fun pruneDisk(dir: File?) {
        val files = dir?.listFiles { f -> f.name.endsWith(".lyr") } ?: return
        if (files.size <= MAX_DISK_FILES) return
        files.sortedBy { it.lastModified() }
            .take(files.size - MAX_DISK_FILES)
            .forEach { it.delete() }
    }

    private const val CACHE_FORMAT = "wavr-lyrics-cache-v1"
    private const val DURATION_TOLERANCE_MS = 4_000L
    private const val MAX_DISK_FILES = 400

    // One line per lyric line, tab-separated, text Base64 so no lyric can
    // break the framing: timeMs, sungUntilMs (-1 = none), alignment,
    // text, words, background. A word is start,end,syllables,text with
    // syllables as start:end:startChar:endChar joined by ';', words
    // joined by ','. Background is a nested line encoding after a '|'
    // (backgrounds never nest further). timingSource is display-only
    // translation state and is deliberately not persisted.
    private fun encodeText(text: String): String =
        Base64.UrlSafe.encode(text.toByteArray(Charsets.UTF_8))

    private fun decodeText(text: String): String =
        Base64.UrlSafe.decode(text).decodeToString()

    private fun encodeLine(line: LyricLine): String {
        val words = line.words.joinToString(",") { word ->
            val syllables = word.syllables.joinToString(";") {
                "${it.startMs}:${it.endMs}:${it.startChar}:${it.endChar}"
            }
            "${word.startMs},${word.endMs},$syllables,${encodeText(word.text)}"
        }
        val head = listOf(
            line.timeMs.toString(),
            (line.sungUntilMs ?: -1L).toString(),
            line.alignment.name,
            encodeText(line.text),
            words,
        ).joinToString("\t")
        val background = line.background ?: return head
        return head + "|" + encodeLine(background.copy(background = null))
    }

    private fun decodeLine(raw: String): LyricLine? = try {
        val (head, backgroundRaw) = raw.split("|", limit = 2)
            .let { it[0] to it.getOrNull(1) }
        val fields = head.split("\t")
        if (fields.size < 5) {
            null
        } else {
            val words = fields[4].takeIf { it.isNotEmpty() }
                ?.split(",")
                ?.chunked(4)
                ?.mapNotNull { parts ->
                    if (parts.size < 4) return@mapNotNull null
                    val syllables = parts[2].takeIf { it.isNotEmpty() }
                        ?.split(";")
                        ?.mapNotNull { syllable ->
                            val nums = syllable.split(":").mapNotNull { it.toLongOrNull() }
                            if (nums.size < 4) null else LyricSyllable(
                                nums[0], nums[1], nums[2].toInt(), nums[3].toInt(),
                            )
                        }
                        ?: emptyList()
                    LyricWord(
                        startMs = parts[0].toLong(),
                        endMs = parts[1].toLong(),
                        text = decodeText(parts[3]),
                        syllables = syllables,
                    )
                }
                ?: emptyList()
            LyricLine(
                timeMs = fields[0].toLong(),
                text = decodeText(fields[3]),
                words = words,
                sungUntilMs = fields[1].toLong().takeIf { it >= 0 },
                background = backgroundRaw?.let { decodeLine(it) },
                alignment = runCatching { LyricAlignment.valueOf(fields[2]) }
                    .getOrDefault(LyricAlignment.Start),
            )
        }
    } catch (_: Exception) {
        null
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
        private val inFlight = ConcurrentHashMap<String, Deferred<kotlin.Result<String?>>>()

        suspend fun get(url: String): String? =
            inFlight.computeIfAbsent(url) {
                scope.async(Dispatchers.IO) { runCatching { lyricsGet(url) } }
            }.await().getOrThrow()

        fun cancel() = inFlight.values.forEach { it.cancel() }
    }
}
