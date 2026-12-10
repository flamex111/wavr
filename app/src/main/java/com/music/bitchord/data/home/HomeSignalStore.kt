package com.music.bitchord.data.home

import android.content.Context
import android.content.SharedPreferences
import com.music.bitchord.data.TopPicks
import kotlin.math.pow

/**
 * What the home feed learns from how a track actually went: played through,
 * or skipped away from.
 *
 * Deliberately small and local. Each finished track nudges its artist's score
 * — a full play up, an early skip down — with older nudges decaying by half
 * every [HALF_LIFE_DAYS] days so last month's obsession does not run the feed
 * forever. The scores are handed to [TopPicks] as a ranking adjustment; with
 * no signals recorded the adjustment is empty and home ranks exactly as it
 * always did.
 */
object HomeSignalStore {

    private const val PREF_NAME = "wavr_home_signals"
    private const val KEY_SIGNALS = "artist_signals"
    private const val HALF_LIFE_DAYS = 21.0
    private const val MAX_ARTISTS = 300

    /** A play-through is worth this; an early skip costs a little less. */
    private const val FULL_PLAY_WEIGHT = 1.0
    private const val SKIP_WEIGHT = -0.7

    private lateinit var prefs: SharedPreferences

    /** artistId → (score, epochDay last touched) */
    private val signals = LinkedHashMap<String, Pair<Double, Long>>()

    fun init(context: Context) {
        prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        load()
        publish()
    }

    /**
     * One track ended. [playedMs] is time actually heard (the recorder's
     * figure, never the playhead), [lengthMs] the track's length when known.
     * Only the clear cases count: heard most of it, or left almost at once.
     * The middle — half a song, a pause that became a stop — teaches nothing.
     */
    @Synchronized
    fun onTrackEnded(artistId: String?, playedMs: Long, lengthMs: Long) {
        val id = artistId?.takeIf { it.startsWith("UC") } ?: return
        val weight = classify(playedMs, lengthMs) ?: return
        val today = epochDay()
        val (score, touched) = signals[id] ?: (0.0 to today)
        val decayed = score * decayFactor(today - touched)
        signals[id] = (decayed + weight) to today
        trim()
        persist()
        publish()
    }

    /** The ranking adjustment for [TopPicks]: decayed scores, strongest first. */
    @Synchronized
    fun artistBoosts(): Map<String, Double> {
        val today = epochDay()
        return signals.mapValues { (_, value) ->
            value.first * decayFactor(today - value.second)
        }.filterValues { it != 0.0 }
    }

    private fun publish() {
        TopPicks.artistSignalBoost = artistBoosts()
    }

    internal fun classify(playedMs: Long, lengthMs: Long): Double? = when {
        // Played through: most of a known length, or four solid minutes.
        lengthMs > 0 && playedMs >= lengthMs * 4 / 5 -> FULL_PLAY_WEIGHT
        playedMs >= 240_000L -> FULL_PLAY_WEIGHT
        // Skipped: gone inside half a minute and inside the first quarter.
        playedMs in 3_000L until 30_000L &&
            (lengthMs <= 0 || playedMs < lengthMs / 4) -> SKIP_WEIGHT
        else -> null
    }

    internal fun decayFactor(ageDays: Long): Double =
        if (ageDays <= 0) 1.0 else 0.5.pow(ageDays / HALF_LIFE_DAYS)

    private fun epochDay(): Long = System.currentTimeMillis() / 86_400_000L

    private fun trim() {
        if (signals.size <= MAX_ARTISTS) return
        val today = epochDay()
        val keep = signals.entries
            .sortedByDescending { kotlin.math.abs(it.value.first * decayFactor(today - it.value.second)) }
            .take(MAX_ARTISTS).map { it.key }.toSet()
        signals.keys.retainAll(keep)
    }

    private fun load() {
        if (!this::prefs.isInitialized) return
        val raw = prefs.getString(KEY_SIGNALS, null) ?: return
        runCatching {
            for (entry in raw.split(';')) {
                val parts = entry.split('|')
                if (parts.size != 3) continue
                val score = parts[1].toDoubleOrNull() ?: continue
                val day = parts[2].toLongOrNull() ?: continue
                if (parts[0].isNotBlank()) signals[parts[0]] = score to day
            }
        }
    }

    private fun persist() {
        if (!this::prefs.isInitialized) return
        val raw = signals.entries.joinToString(";") { (id, value) ->
            "$id|${value.first}|${value.second}"
        }
        prefs.edit().putString(KEY_SIGNALS, raw).apply()
    }
}
