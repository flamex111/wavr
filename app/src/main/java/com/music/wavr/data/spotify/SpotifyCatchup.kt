package com.music.wavr.data.spotify

import android.content.Context
import android.content.SharedPreferences
import com.music.wavr.data.TrackLog as Log
import com.music.wavr.data.settings.AppSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Spotify Catchup queue (Spotishit 2.2.1 behaviour, reimplemented; idea
 * credited, no code copied): when the play-count mirror misses a play —
 * no login yet, the page refused, an ad held the start, the app was
 * offline — the play is recorded here and replayed later on the same
 * muted page, for the duration that was actually listened to, so Spotify
 * registers the listen it missed.
 *
 * This object owns only the record: persistence, de-duplication and the
 * eligibility rules. The replay itself lives in [SpotifyPlayMirror],
 * which owns the page. A play is removed from the queue (and written to
 * the in-flight slot) before its replay starts, and its replay progress
 * is persisted as it goes, so the same play is never sent twice — a
 * process death mid-replay re-queues only the unplayed remainder.
 */
object SpotifyCatchup {

    private const val TAG = "SpotifyCatchup"
    private const val PREFS_NAME = "spotify_catchup"
    private const val KEY_QUEUE = "queue"
    private const val KEY_IN_FLIGHT = "in_flight"

    /** Shortest listened duration worth recording: below Spotify's own
     *  ~30s count threshold a replay cannot register a play anyway. */
    const val MIN_LISTENED_MS = 30_000L

    /** Longest single replay. A stuck session must not queue an afternoon. */
    const val MAX_REPLAY_MS = 15 * 60_000L

    /** Queue bound; oldest entries drop first. */
    const val MAX_QUEUE = 100

    /** Replay attempts before a play is given up on (page keeps refusing). */
    const val MAX_ATTEMPTS = 5

    /** One missed play, or the unplayed remainder of one. */
    data class MissedPlay(
        /** Stable identity: track + when the original play started. The
         *  de-duplication key — the same play recorded twice is one entry. */
        val id: String,
        val trackId: String,
        /** How much of the track still has to be replayed (track-ms). */
        val listenedMs: Long,
        /** Where in the track the replay starts: the part the mirror
         *  already counted live is not sent again. */
        val startOffsetMs: Long,
        /** When the original play started (wall clock). */
        val startedAtMs: Long,
        /** True when the missed item was an advertisement. Never recorded
         *  while "leave out advertisements" is on; kept in the record so
         *  the rule is data, not a guess at replay time. */
        val isAd: Boolean = false,
        val attempts: Int = 0,
        /** Earliest next replay attempt (backoff after a refusal). */
        val nextAttemptAtMs: Long = 0L,
    )

    enum class State {
        /** Catchup switch off, or no Spotify login to replay under. */
        OFF,
        /** Nothing waiting. */
        IDLE,
        /** Plays waiting, eligible to replay when local playback stops. */
        WAITING,
        /** Plays waiting but held for Wi-Fi (mobile data not allowed). */
        WAITING_WIFI,
        /** A replay is on the page now. */
        CATCHING_UP,
    }

    private var prefs: SharedPreferences? = null
    private val queue = mutableListOf<MissedPlay>()
    private var inFlight: MissedPlay? = null
    private var inFlightPlayedMs = 0L

    private val _pending = MutableStateFlow<List<MissedPlay>>(emptyList())
    /** The waiting plays, oldest first. The settings UI binds to this. */
    val pending: StateFlow<List<MissedPlay>> = _pending.asStateFlow()

    private val _state = MutableStateFlow(State.OFF)
    val state: StateFlow<State> = _state.asStateFlow()

    /** The play being replayed right now, or null. */
    private val _current = MutableStateFlow<MissedPlay?>(null)
    val current: StateFlow<MissedPlay?> = _current.asStateFlow()

    val pendingCount: Int get() = queue.size

    @Synchronized
    fun init(context: Context) {
        if (prefs != null) return
        prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        queue.clear()
        queue += decode(prefs?.getString(KEY_QUEUE, null))
        // A replay interrupted by process death: only its unplayed
        // remainder goes back on the queue, never the whole play again.
        decode(prefs?.getString(KEY_IN_FLIGHT, null)).firstOrNull()?.let { flight ->
            val remaining = flight.listenedMs - inFlightPlayedOf(flight)
            if (remaining >= MIN_LISTENED_MS && queue.none { it.id == flight.id }) {
                queue.add(
                    0,
                    flight.copy(
                        listenedMs = remaining,
                        startOffsetMs = flight.startOffsetMs + inFlightPlayedOf(flight),
                    ),
                )
                Log.d(TAG, "catchup recovered interrupted replay of ${flight.trackId}: ${remaining}ms left")
            }
        }
        prefs?.edit()?.remove(KEY_IN_FLIGHT)?.apply()
        publish()
        Log.d(TAG, "catchup queue loaded: ${queue.size} missed play(s)")
    }

    // The in-flight slot stores playedMs inside listenedMs' companion key;
    // see encodeInFlight. Recovered here without a second decode pass.
    private fun inFlightPlayedOf(flight: MissedPlay): Long =
        runCatching {
            val raw = prefs?.getString(KEY_IN_FLIGHT, null) ?: return 0L
            JSONObject(JSONArray(raw).optJSONObject(0)?.toString() ?: "{}")
                .optLong("playedMs", 0L)
        }.getOrDefault(0L).coerceIn(0L, flight.listenedMs)

    /**
     * Records a play the mirror missed. Returns true when it was queued.
     * [countedMs] is how much of [listenedMs] the page already played
     * live; only the remainder is queued, starting at that offset, so no
     * second of the track is ever sent twice.
     */
    @Synchronized
    fun record(
        trackId: String?,
        listenedMs: Long,
        countedMs: Long,
        startedAtMs: Long,
        isAd: Boolean = false,
    ): Boolean {
        if (trackId.isNullOrBlank()) return false
        if (!AppSettings.spotifyCatchupEnabled.value) return false
        if (isAd && AppSettings.spotifyCatchupLeaveOutAds.value) return false
        val remainder = (listenedMs - countedMs).coerceAtMost(MAX_REPLAY_MS)
        // A remainder too small to register, on a play the page already
        // covered past the count threshold, is counted — not missed.
        if (remainder < MIN_LISTENED_MS) return false
        val id = "$trackId@$startedAtMs"
        if (queue.any { it.id == id } || inFlight?.id == id) return false
        queue += MissedPlay(
            id = id,
            trackId = trackId,
            listenedMs = remainder,
            startOffsetMs = countedMs.coerceAtLeast(0L),
            startedAtMs = startedAtMs,
            isAd = isAd,
        )
        while (queue.size > MAX_QUEUE) queue.removeAt(0)
        persist()
        publish()
        Log.d(
            TAG,
            "catchup recorded spotify:track:$trackId listened=${listenedMs}ms " +
                "counted=${countedMs}ms queued=${remainder}ms (queue=${queue.size})",
        )
        return true
    }

    /** Whether a replay may spend the connection in hand right now. */
    fun networkAllowed(): Boolean =
        AppSettings.spotifyCatchupUseMobileData.value ||
            AppSettings.meteredConnection.value != true

    /** Whether catchup may run at all: switch on and a login to replay under. */
    fun enabled(): Boolean =
        AppSettings.spotifyCatchupEnabled.value &&
            AppSettings.spotifyPlayCountMirror.value &&
            AppSettings.spotifySpdcToken.value.isNotBlank()

    /**
     * Takes the next eligible play off the queue and marks it in-flight
     * (persisted), or null when nothing may replay now. The caller must
     * report the outcome through [complete], [requeue] or [progress].
     */
    @Synchronized
    fun next(nowMs: Long = System.currentTimeMillis()): MissedPlay? {
        if (inFlight != null || !enabled() || !networkAllowed()) {
            publish()
            return null
        }
        val entry = queue.firstOrNull { it.nextAttemptAtMs <= nowMs } ?: run {
            publish()
            return null
        }
        queue.remove(entry)
        inFlight = entry
        inFlightPlayedMs = 0L
        persist()
        publish()
        return entry
    }

    /**
     * How long until the earliest waiting play may be attempted, or
     * 0 when one may go now / nothing waits. The mirror schedules its
     * wake-up from this; without it a backoff-waiting queue had no
     * trigger and sat at "Waiting" until some unrelated event.
     */
    @Synchronized
    fun nextAttemptDelayMs(nowMs: Long = System.currentTimeMillis()): Long {
        val earliest = queue.minOfOrNull { it.nextAttemptAtMs } ?: return 0L
        return (earliest - nowMs).coerceAtLeast(0L)
    }

    /** Persists how much of the in-flight replay has actually played. */
    @Synchronized
    fun progress(playedMs: Long) {
        val flight = inFlight ?: return
        if (playedMs <= inFlightPlayedMs) return
        inFlightPlayedMs = playedMs
        prefs?.edit()?.putString(KEY_IN_FLIGHT, encodeInFlight(flight, playedMs))?.apply()
    }

    /** The in-flight replay finished: it is gone for good, never resent. */
    @Synchronized
    fun complete() {
        inFlight?.let { Log.d(TAG, "catchup replayed spotify:track:${it.trackId} (${it.listenedMs}ms)") }
        inFlight = null
        inFlightPlayedMs = 0L
        prefs?.edit()?.remove(KEY_IN_FLIGHT)?.apply()
        publish()
    }

    /**
     * The in-flight replay was interrupted (local playback resumed, the
     * page refused, the network went metered). Only the unplayed
     * remainder returns to the queue, with backoff when [refused].
     */
    @Synchronized
    fun requeue(playedMs: Long, refused: Boolean) {
        val flight = inFlight ?: return
        inFlight = null
        inFlightPlayedMs = 0L
        prefs?.edit()?.remove(KEY_IN_FLIGHT)?.apply()
        val remaining = flight.listenedMs - playedMs.coerceAtLeast(0L)
        val attempts = if (refused) flight.attempts + 1 else flight.attempts
        if (remaining >= MIN_LISTENED_MS && attempts < MAX_ATTEMPTS &&
            queue.none { it.id == flight.id }
        ) {
            queue.add(
                0,
                flight.copy(
                    listenedMs = remaining,
                    startOffsetMs = flight.startOffsetMs + playedMs.coerceAtLeast(0L),
                    attempts = attempts,
                    nextAttemptAtMs = if (refused) {
                        System.currentTimeMillis() + backoffMs(attempts)
                    } else {
                        0L
                    },
                ),
            )
            Log.d(TAG, "catchup requeued spotify:track:${flight.trackId}: ${remaining}ms left, attempts=$attempts")
        } else if (remaining >= MIN_LISTENED_MS) {
            Log.w(TAG, "catchup gave up on spotify:track:${flight.trackId} after $attempts attempts")
        }
        persist()
        publish()
    }

    /** Drops every waiting play (settings "clear" action). In-flight is untouched. */
    @Synchronized
    fun clear() {
        queue.clear()
        persist()
        publish()
    }

    /** Drops one waiting play by [MissedPlay.id]. */
    @Synchronized
    fun remove(id: String) {
        queue.removeAll { it.id == id }
        persist()
        publish()
    }

    /** Recomputes [state] after a settings/network change. */
    @Synchronized
    fun refreshState() = publish()

    private fun backoffMs(attempts: Int): Long =
        (15 * 60_000L shl (attempts - 1).coerceIn(0, 3)).coerceAtMost(2 * 60 * 60_000L)

    private fun publish() {
        _pending.value = queue.toList()
        _current.value = inFlight
        _state.value = when {
            !enabled() -> State.OFF
            inFlight != null -> State.CATCHING_UP
            queue.isEmpty() -> State.IDLE
            !networkAllowed() -> State.WAITING_WIFI
            else -> State.WAITING
        }
    }

    private fun persist() {
        prefs?.edit()?.putString(KEY_QUEUE, encode(queue))?.apply()
    }

    private fun encode(entries: List<MissedPlay>): String {
        val array = JSONArray()
        entries.forEach { array.put(it.toJson()) }
        return array.toString()
    }

    private fun encodeInFlight(entry: MissedPlay, playedMs: Long): String =
        JSONArray().put(entry.toJson().put("playedMs", playedMs)).toString()

    private fun MissedPlay.toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("trackId", trackId)
        .put("listenedMs", listenedMs)
        .put("startOffsetMs", startOffsetMs)
        .put("startedAtMs", startedAtMs)
        .put("isAd", isAd)
        .put("attempts", attempts)
        .put("nextAttemptAtMs", nextAttemptAtMs)

    private fun decode(raw: String?): List<MissedPlay> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                val trackId = o.optString("trackId").takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                MissedPlay(
                    id = o.optString("id").ifBlank { "$trackId@${o.optLong("startedAtMs")}" },
                    trackId = trackId,
                    listenedMs = o.optLong("listenedMs"),
                    startOffsetMs = o.optLong("startOffsetMs"),
                    startedAtMs = o.optLong("startedAtMs"),
                    isAd = o.optBoolean("isAd"),
                    attempts = o.optInt("attempts"),
                    nextAttemptAtMs = o.optLong("nextAttemptAtMs"),
                ).takeIf { it.listenedMs >= MIN_LISTENED_MS }
            }
        }.getOrDefault(emptyList())
    }
}
