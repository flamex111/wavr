/*
 * A Spotify id for a row that did not come from Spotify.
 *
 * The Connect device mirrors the playing track to Spotify by id, and only rows
 * that arrived through Spotify import carry one. A row played from wavr's own
 * search, a playlist built in the app, or a YouTube-only match has no id, so
 * the mirror went out with no track and Spotify's own apps showed an empty
 * player while the phone played. That is the gap this closes: look the row up
 * on Spotify once, keep the answer, and let the next snapshot carry it.
 *
 * A lookup that finds nothing is remembered as a miss for a while, so a song
 * Spotify does not have is not searched again every second the way the
 * sample loop runs. A lookup Spotify could not answer (429, network) is
 * never a miss: it waits out the cooldown and asks again.
 */
package com.music.wavr.data.spotify.connect

import com.music.wavr.data.TrackLog
import com.music.wavr.data.model.Song
import com.music.wavr.data.model.durationMillis
import com.music.wavr.data.spotify.SpotifyCatalog
import com.music.wavr.data.spotify.SpotifyLibrary
import com.music.wavr.data.spotify.SpotifyRateLimitedException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

object SpotifyTrackResolver {

    private const val TAG = "SpotifyTrackResolver"

    /** Lookups are bounded: a long session must not grow this without limit. */
    private const val MAX_ENTRIES = 400

    /** key -> Spotify track id. Only a real answer is ever stored here. */
    private val cache = ConcurrentHashMap<String, String>()

    /** key -> epoch ms until which a genuine no-match is not re-searched. */
    private val missUntil = ConcurrentHashMap<String, Long>()

    private const val MAX_ATTEMPTS = 3
    // Two minutes, not ten: a miss parked for ten outlives the song, so the
    // mirror never counts it and Discord keeps the search link (After Hours
    // log, 1.12.3). Re-asking after two is one search, not a hammer.
    private const val MISS_TTL_MS = 2 * 60_000L
    private val inflight = ConcurrentHashMap.newKeySet<String>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** The id if it is already known, without touching the network. */
    fun cached(song: Song): String? = cache[keyOf(song)]?.takeIf { it.isNotEmpty() }

    /**
     * Look [song] up on Spotify in the background. [onResolved] runs on a
     * background thread once an id is known, so the caller can mark the mirror
     * dirty; a genuine miss calls nothing and is parked for [MISS_TTL_MS],
     * while a busy/unreachable Spotify is retried after its cooldown.
     */
    fun request(song: Song, onResolved: () -> Unit) {
        val key = keyOf(song)
        if (cache.containsKey(key)) return
        if ((missUntil[key] ?: 0L) > System.currentTimeMillis()) return
        if (!inflight.add(key)) return
        scope.launch {
            var attempt = 0
            while (true) {
                attempt++
                try {
                    val id = lookup(song)
                    if (cache.size >= MAX_ENTRIES) cache.clear()
                    if (id != null) {
                        cache[key] = id
                        missUntil.remove(key)
                        TrackLog.i(TAG, "resolved '${song.title}' - '${song.artist}' to $id")
                        onResolved()
                    } else {
                        // A real no-match, not a busy Spotify: park it for a
                        // while, never for the life of the process. Said for
                        // this cache key, not for the song (1.11.63): the
                        // same track arriving with a different byline is a
                        // different key, so a second lookup can resolve a
                        // moment later.
                        missUntil[key] = System.currentTimeMillis() + MISS_TTL_MS
                        TrackLog.d(TAG, "no Spotify match for this key: '${song.title}' - '${song.artist}'")
                    }
                    break
                } catch (limited: SpotifyRateLimitedException) {
                    // 1.11.73 (Jackpot log): this used to be cached as a
                    // permanent miss, so the mirror skipped the song
                    // forever and Discord fell back to a search link. Wait
                    // out the cooldown Spotify named, then ask again - the
                    // song is still playing, and the 1s snapshot tick picks
                    // the id up the moment it lands. The retry is after the
                    // window, never inside it.
                    if (attempt >= MAX_ATTEMPTS) {
                        missUntil[key] = System.currentTimeMillis() + MISS_TTL_MS
                        TrackLog.w(TAG, "lookup '${song.title}' still busy after $attempt tries; parked")
                        break
                    }
                    val wait = (limited.retryAfterMs + 250L).coerceIn(1_000L, 65_000L)
                    TrackLog.w(TAG, "lookup '${song.title}' busy; retry in ${wait}ms (try $attempt)")
                    delay(wait)
                } catch (failure: Exception) {
                    if (attempt >= MAX_ATTEMPTS) {
                        missUntil[key] = System.currentTimeMillis() + MISS_TTL_MS
                        TrackLog.w(TAG, "lookup '${song.title}' failed: ${failure.message}")
                        break
                    }
                    delay(15_000L)
                }
            }
            inflight.remove(key)
        }
    }

    private suspend fun lookup(song: Song): String? {
        val title = normalize(song.title)
        if (title.isEmpty()) return null
        val artist = normalize(song.artist)
        // Limit 20, not 8: searchDesktop spends its page across tracks,
        // albums and artists, so a famous title ("After Hours" is also the
        // album) can push the track itself past an 8-row page and read as
        // no match at all.
        val results = SpotifyCatalog.search("${song.title} ${song.artist}".trim(), limit = 20)
        var sawCandidates = results.tracks.isNotEmpty()
        val match = results.tracks.firstOrNull { candidate -> agrees(candidate, title, artist) }
            ?: if (SpotifyLibrary.rateLimitRemainingMs("searchDesktop") == 0L) {
                // Title-only second ask, accepted only on exact title +
                // runtime agreement: a byline Spotify spells differently
                // ("feat." credits, a channel name) must not cost the
                // count, and a wrong id is still never accepted.
                val wantedMs = song.durationMillis()
                val byTitle = SpotifyCatalog.search(song.title, limit = 20)
                if (byTitle.tracks.isNotEmpty()) sawCandidates = true
                byTitle.tracks.firstOrNull { candidate ->
                    normalize(candidate.title) == title && wantedMs > 0 &&
                        candidate.durationMs > 0 &&
                        kotlin.math.abs(candidate.durationMs - wantedMs) <= 3_000L
                }
            } else null
        if (match == null && !sawCandidates) {
            // SpotifyCatalog.search never throws for a 429 or a dead
            // network - it answers empty so the UI shows no busy error.
            // Empty here is therefore "Spotify could not answer", never a
            // genuine no-match: throw so request() retries instead of
            // parking the song as a miss (After Hours, 1.12.3: mirror
            // skipped, Discord search link, play never counted).
            throw IllegalStateException("Spotify search answered empty for '${song.title}'")
        }
        if (match == null) {
            TrackLog.d(
                TAG,
                "lookup '${song.title}' - '${song.artist}' saw " +
                    results.tracks.take(3).joinToString { "'${it.title}' - '${it.artist}'" },
            )
        }
        // A wrong id is worse than no id: Spotify would draw another song on
        // every device. Only an exact-ish title with an agreeing artist counts.
        return match?.id
    }

    private fun agrees(
        candidate: com.music.wavr.data.spotify.SpotifyTrack,
        title: String,
        artist: String,
    ): Boolean {
        val candidateTitle = normalize(candidate.title)
        val titleAgrees = candidateTitle == title ||
            candidateTitle.startsWith("$title ") ||
            candidateTitle.endsWith(" $title")
        // Any one of the credited names agreeing is enough: Spotify
        // bylines list every featured artist, the row often names one.
        val artistAgrees = artist.isEmpty() ||
            normalize(candidate.artist).contains(artist) ||
            candidate.artist.split(",").any { name ->
                val one = normalize(name)
                one.isNotEmpty() && (artist.contains(one) || one.contains(artist))
            }
        return titleAgrees && artistAgrees
    }

    private fun keyOf(song: Song): String =
        "${normalize(song.title)}|${normalize(song.artist)}"

    private fun normalize(text: String): String = text
        .lowercase()
        .substringBefore("(")
        .substringBefore("[")
        .replace(Regex("\\(.*?\\)|\\[.*?]"), " ")
        .replace(Regex("[^a-z0-9 ]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
}

