package com.music.wavr.playback

import com.music.wavr.data.NerdStats
import com.music.wavr.data.TrackLog
import com.music.wavr.data.YtMusicRepository
import com.music.wavr.data.listentogether.ListenTogether
import com.music.wavr.data.settings.AppSettings
import com.music.wavr.data.sources.SourceResolver
import com.music.wavr.data.sources.SourceStream
import com.music.wavr.data.sources.StreamFormat
import com.music.wavr.data.sources.TrackMatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

/**
 * Direct Source Stream: a YouTube-queued track plays from an addon ranked
 * above YouTube from its first note, and nothing is fetched for a track until
 * it is about to play.
 *
 * Without it, a track starts on whichever of YouTube and the addons answers
 * first. That is nearly always YouTube, because read-ahead warmed its URL, and
 * then [QualityUpgrade] swaps the addon's copy in mid-song. That is two
 * resolves, two streams and a seam for every track. Read-ahead adds load on
 * top: it runs on every play, skip and seek, for tracks that may never be
 * reached.
 *
 * With it on, three things change:
 *
 *  1. **One resolve, one stream, when an addon answers.** [lookup] asks the
 *     addons and the caller waits for the answer, which then plays to the end.
 *     YouTube is only the fallback when no addon answered in time, and then
 *     the track is left to [QualityUpgrade] exactly as it is with this off —
 *     see [startedOnYouTube].
 *  2. **Nothing is fetched early.** A track that is neither playing nor next
 *     within [WINDOW_MS] of its transition is held at the resolver — see
 *     [awaitOpen]. That covers ExoPlayer's own gapless preparation of the next
 *     item as well as read-ahead, because both open through the same resolver.
 *     A skip interrupts the loader thread, which cancels the wait.
 *  3. **The window opens on playback alone.** [PlaybackService] opens it from
 *     a tick, only while playing and only once the playhead has run on its own
 *     past the last seek. Skipping or scrubbing never triggers a fetch for the
 *     track after.
 *
 * Automix analysis is outside all of this: its `automix_opus` reads resolve
 * to YouTube before this gate is consulted, so it keeps measuring the Opus
 * copy it always has.
 */
object DirectSourceGate {

    private const val TAG = "Wavr"

    /** How far ahead of a transition the next track may be resolved and read ahead. */
    const val WINDOW_MS = 25_000L

    /**
     * How long playback waits for the addons before falling back to YouTube.
     *
     * Spotishit's process, which Krishna asked for by name (1.11.77,
     * behaviour reimplemented with credit, no code copied): at a lossless
     * tier the ordered source chain resolves *before* the first note —
     * lossless sources asked staggered in parallel, first playable answer
     * plays from 0 — and there is no lossy instant-start while a lossless
     * lookup is still pending, and no mid-track swap afterwards at all.
     *
     * Wavr had the same shape here and then undercut it: this wait was
     * 2.5s, while a Monochrome search alone runs 6-12s and a cold session
     * mint ~9s, so the direct lookup almost never landed inside it. The
     * track started on YouTube Opus and the FLAC arrived 40s+ later
     * through the audition + replaceMediaItem swap, seam and all
     * (1.11.76 log) — the exact process Spotishit does not have.
     *
     * 9s aligns the wait with the direct lookup's own budget
     * (SourceResolver's DIRECT_BUDGET_MS), so a lookup that is going to
     * answer is waited for and plays from the first note. A lookup that
     * answers empty returns at once and YouTube starts then, not at the
     * cap; the YouTube hedge resolve runs beside the wait either way.
     * For a next track the lookup starts inside [WINDOW_MS] while the
     * current song plays, so the wait is spent under music, not silence;
     * only a cold tap pays it in front of the first note, which is the
     * Spotishit trade Krishna chose over an Opus start plus a swap.
     */
    const val LOOKUP_TIMEOUT_MS = 1_500L

    /**
     * Whether Direct Source Stream is on *and* has an addon to stream from.
     *
     * Never during a Listen Together party: a party seeks every member to the
     * host's position and expects the track to be there, and a fetch held
     * until the window opens would leave this phone behind the others.
     */
    fun isActive(): Boolean =
        AppSettings.directSourceStream.value && !ListenTogether.state.value.inParty &&
            SourceResolver.directSources().isNotEmpty()

    private data class Open(val playing: Set<String>, val next: String?, val current: String? = null)

    private val open = MutableStateFlow(Open(emptySet(), null))

    /**
     * What is audible right now: the session's track and, mid-crossfade, the
     * other player's. Main thread. A change closes the window on whatever was
     * next, so a skip never inherits the previous track's read-ahead.
     *
     * @return whether anything changed.
     */
    fun onPlaying(mediaIds: Set<String>): Boolean {
        val now = open.value
        if (now.playing == mediaIds) return false
        open.value = Open(mediaIds, now.next?.takeIf { it in mediaIds }, now.current)
        return true
    }

    /**
     * The item the player is pointed at, whatever it is doing.
     *
     * This is what the gate was missing. It only knew what was *audible* and
     * what was next, so a track the listener had just selected was neither -
     * it had not started yet, and it was not the next one either - and its
     * resolve was held until the track before it came within the window. That
     * is a wait measured in the length of the previous song's remaining time:
     * one log shows 37 seconds between a finished resolve and the first sound.
     * The window exists to keep a *substitute being prepared* from opening
     * early, not to make the listener wait for the track they chose.
     */
    fun onCurrent(mediaId: String?) {
        val now = open.value
        if (now.current == mediaId) return
        open.value = now.copy(current = mediaId)
    }

    /** Opens the window on [mediaId]. Returns false when it was already open. */
    fun openNext(mediaId: String): Boolean {
        val now = open.value
        if (now.next == mediaId || mediaId in now.playing) return false
        open.value = now.copy(next = mediaId)
        return true
    }

    private fun Open.admits(mediaId: String) =
        mediaId == current || mediaId in playing || mediaId == next

    /**
     * Blocks a resolve for [mediaId] until it is playing or next inside the
     * window. Returns at once when the gate is off, the track is already
     * admitted, or the calling thread is inside [ungated].
     *
     * Runs on a loader thread under `runBlocking`. A released media period
     * interrupts that thread, which cancels the wait, so a skipped track never
     * leaves a loader parked here.
     */
    suspend fun awaitOpen(mediaId: String) {
        if (bypass.get() == true || !isActive() || open.value.admits(mediaId)) return
        // Nothing is playing and nothing is next: there is no transition to be
        // within 25 seconds of, so there is nothing to wait for. Without this a
        // cold start held its first track until something else opened a window
        // that only opens once a track is already playing.
        val state = open.value
        if (state.playing.isEmpty() && state.next == null && state.current == null) return
        TrackLog.d(TAG, "holding $mediaId until it is within ${WINDOW_MS / 1000}s of playing", about = mediaId)
        combine(open, AppSettings.directSourceStream, ListenTogether.state) { state, on, party ->
            !on || party.inParty || state.admits(mediaId)
        }
            .first { it }
        TrackLog.d(TAG, "released $mediaId", about = mediaId)
    }

    /** How much of the next track has to be on disk before it counts as ready to blend into. */
    private const val READY_BYTES = 512L * 1024

    /** How often [isStreamReady] may look at the cache for a track that isn't ready yet. */
    private const val READY_RECHECK_MS = 1_000L

    /** The last track asked about, whether it was ready, and when the cache was last asked. */
    private var readyCheck: Triple<String, Boolean, Long>? = null

    /**
     * Whether [item]'s audio is on disk far enough to start playing it, for
     * the Automix marker on the seek bar. Main thread.
     *
     * A file on the device is always ready. A streamed track needs its opening
     * [READY_BYTES] cached — written by [AudioCache.prefetchDirect] or by the
     * player's own preparation, or left over from an earlier play.
     *
     * Asked every crossfade tick, so the cache is read at most once a
     * [READY_RECHECK_MS] per track, and a yes is kept: bytes on disk do not
     * stop being there mid-song.
     */
    fun isStreamReady(item: androidx.media3.common.MediaItem): Boolean {
        val uri = item.localConfiguration?.uri ?: return true
        if (uri.scheme != "wavr") return true
        val now = android.os.SystemClock.elapsedRealtime()
        readyCheck?.let { (id, ready, at) ->
            if (id == item.mediaId && (ready || now - at < READY_RECHECK_MS)) return ready
        }
        // Or the whole file, for a track shorter than the threshold.
        val ready = AudioCache.cachedPrefixBytes(uri) >= READY_BYTES || AudioCache.isFullyCached(uri)
        readyCheck = Triple(item.mediaId, ready, now)
        return ready
    }

    private val bypass = ThreadLocal<Boolean>()

    /**
     * Runs [block] with the gate open, for a resolve made on behalf of
     * something other than this device's player. A Cast receiver is handed
     * URLs for items the phone is not playing.
     */
    fun <T> ungated(block: () -> T): T {
        val was = bypass.get()
        bypass.set(true)
        try {
            return block()
        } finally {
            bypass.set(was)
        }
    }

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private class Lookup(val work: Deferred<SourceStream?>, val startedAtMs: Long)

    private val lookups = ConcurrentHashMap<String, Lookup>()

    /**
     * The addon stream for [videoId], shared between whoever asks for it at
     * once. Read-ahead opening the window and the player's own resolve arrive
     * together, and should cost one search, not two.
     *
     * The wait is bounded by [LOOKUP_TIMEOUT_MS] from when the lookup started,
     * however late the caller joined it. Null means no addon had it in time,
     * and the caller falls back to YouTube and says so with [startedOnYouTube].
     */
    suspend fun lookup(videoId: String, target: TrackMatcher.Target): SourceStream? {
        val fresh = Lookup(
            work = scope.async(TrackLog.about(videoId), start = CoroutineStart.LAZY) {
                SourceResolver.directStream(target, lengthOf = { youTubeLength(videoId) })
            },
            startedAtMs = android.os.SystemClock.elapsedRealtime(),
        )
        val running = lookups.putIfAbsent(videoId, fresh)
        if (running != null) {
            fresh.work.cancel()
        } else {
            fresh.work.invokeOnCompletion { lookups.remove(videoId, fresh) }
            fresh.work.start()
        }
        val lookup = running ?: fresh
        val waited = android.os.SystemClock.elapsedRealtime() - lookup.startedAtMs
        return withTimeoutOrNull(LOOKUP_TIMEOUT_MS - waited) { lookup.work.await() }
    }

    /**
     * YouTube's runtimes for tracks queued without one, looked up for the
     * addon match and kept so playback's decoded-length check measures against
     * the same figure. Bounded: a long session queues a lot of tracks.
     */
    private val lengths = object : LinkedHashMap<String, Int>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Int>?) = size > LENGTHS_KEPT
    }

    /** YouTube's runtime for [videoId], when [youTubeLength] has looked it up. */
    fun knownLength(videoId: String): Int? = synchronized(lengths) { lengths[videoId] }

    /**
     * YouTube's runtime for [videoId], from its watch-queue entry: metadata
     * only, one `next` call, no audio. Asked only for a track whose queue row
     * carried no duration — nearly every row in the app shows one, and that
     * figure rides in the playback URI already — and only alongside the addon
     * search, so it costs no time of its own. See [SourceResolver.directStream].
     */
    private suspend fun youTubeLength(videoId: String): Int? {
        knownLength(videoId)?.let { return it }
        val seconds = withTimeoutOrNull(LENGTH_TIMEOUT_MS) {
            YtMusicRepository.trackLinks(videoId).getOrNull()
                ?.durationText
                ?.let(TrackMatcher::secondsOf)
        }
        if (seconds == null) {
            TrackLog.d(TAG, "no YouTube runtime for $videoId; matching addons on title and artist", about = videoId)
            return null
        }
        synchronized(lengths) { lengths[videoId] = seconds }
        TrackLog.d(TAG, "YouTube runtime for $videoId is ${seconds}s; matching addons against it", about = videoId)
        return seconds
    }

    private const val LENGTHS_KEPT = 256

    /** Well inside an addon search's time, which is what it runs beside. */
    private const val LENGTH_TIMEOUT_MS = 5_000L

    /** The lookup for [videoId] if it is still going, past the point anyone waits for it. */
    fun stillLooking(videoId: String): Deferred<SourceStream?>? = lookups[videoId]?.work

    /**
     * [videoId] is about to play from YouTube because the addons did not
     * answer in time, so it gets the second look it would get with Direct
     * Source Stream off. A lookup still running is handed over and swaps in
     * when it lands; one that came back empty leaves the second look to search
     * for itself.
     *
     * Called only once the YouTube URL is in hand, because that walk is what
     * sets the bitrate a candidate has to beat.
     */
    fun startedOnYouTube(videoId: String, target: TrackMatcher.Target) {
        val pending = QualityUpgrade.settledForLess(
            mediaId = videoId,
            target = target,
            inFlight = stillLooking(videoId),
            playing = NerdStats.pickedBitrateKbps(videoId)?.let { StreamFormat(kbps = it) },
        )
        if (!pending) NerdStats.onLosslessRaceEnd(videoId)
    }

    /**
     * [videoId] is about to play from its cached lossy copy because the
     * addons did not answer with a lossless one inside the gate — the
     * cached twin of [startedOnYouTube] (1.11.78). The gate has already
     * been waited out before the first cached byte was served, so this
     * is not the old instant-start: it is the fallback after the same
     * pre-resolve an uncached track gets. A lookup still running is
     * handed to the second look; one that came back empty leaves it to
     * search for itself. [playingKbps] is the cached copy's rough
     * bitrate, the floor a candidate has to beat.
     */
    fun startedOnCachedLossy(videoId: String, target: TrackMatcher.Target, playingKbps: Int?) {
        val pending = QualityUpgrade.settledForLess(
            mediaId = videoId,
            target = target,
            inFlight = stillLooking(videoId),
            playing = playingKbps?.let { StreamFormat(kbps = it) },
        )
        if (!pending) NerdStats.onLosslessRaceEnd(videoId)
    }
}
