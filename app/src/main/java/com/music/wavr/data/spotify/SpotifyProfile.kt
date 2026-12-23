package com.music.wavr.data.spotify

import android.content.Context
import android.content.SharedPreferences
import com.music.wavr.data.TrackLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The signed-in listener's Spotify profile, as the one place the app reads a
 * photo and a display name from.
 *
 * The account row used to draw no avatar at all: the YouTube [Account] the app
 * logs in with carries no image, and the code that could have shown one was
 * pointed at a field that does not exist. The photo does exist — it is on the
 * Spotify account the app already holds a session for, which is where the
 * catalogue, library and home shelves come from — so it is read from there,
 * once, and every surface that wants a face reads this instead of inventing
 * its own source.
 *
 * One fetch per session, cached in memory and shared by every caller; a failed
 * fetch is not cached, so a later surface can try again once the session is
 * ready rather than being stuck on the placeholder for the life of the process.
 */
object SpotifyProfile {

    private const val TAG = "Wavr"

    private val _avatarUrl = MutableStateFlow<String?>(null)

    /** The profile photo's URL, or null before the first successful read. */
    val avatarUrl: StateFlow<String?> = _avatarUrl.asStateFlow()

    private val _displayName = MutableStateFlow<String?>(null)

    /** The Spotify display name, when the profile answered with one. */
    val displayName: StateFlow<String?> = _displayName.asStateFlow()

    private val _followers = MutableStateFlow<Int?>(null)

    /** Followers, or null when the endpoint that carries the count did not answer. */
    val followers: StateFlow<Int?> = _followers.asStateFlow()

    private val _following = MutableStateFlow<Int?>(null)

    /** Accounts this listener follows, on the same terms. */
    val following: StateFlow<Int?> = _following.asStateFlow()

    private var prefs: SharedPreferences? = null

    /**
     * Seeds photo+name from disk before any request leaves (1.11.68), the
     * same first-paint shape as HomeFeedStore/Spotishit's seeded state:
     * Home used to draw the placeholder (purana YouTube wala look) until
     * the profile read landed seconds later.
     */
    fun init(context: Context) {
        val store = context.applicationContext
            .getSharedPreferences("spotify_profile", Context.MODE_PRIVATE)
        prefs = store
        if (_avatarUrl.value == null) {
            _avatarUrl.value = store.getString("avatar", null)?.takeIf { it.isNotBlank() }
        }
        if (_displayName.value == null) {
            _displayName.value = store.getString("name", null)?.takeIf { it.isNotBlank() }
        }
    }

    private val lock = Mutex()

    @Volatile
    private var loaded = false

    @Volatile
    private var lastAttemptMs = 0L

    /** A failed read is retried after this long, not on every recomposition. */
    private const val RETRY_AFTER_MS = 60_000L

    /** Consecutive failed reads, which decide how long the next wait is. */
    private var failures = 0

    /**
     * Reads the profile once, unless it has already been read or a recent
     * attempt failed. Safe to call from a composable's effect and from a
     * background coroutine: concurrent callers share one fetch.
     */
    suspend fun ensureLoaded(force: Boolean = false) {
        if (!force) {
            if (loaded) return
            val since = System.currentTimeMillis() - lastAttemptMs
            if (lastAttemptMs != 0L && since < backoffMs()) return
            // A read inside Spotify's own cooldown spends a request to be told
            // the same thing again: the profile does not change between two
            // 429s, and this was the call landing on a fresh track selection
            // while the rest of the app was backing off.
            if (SpotifyLibrary.rateLimitRemainingMs() > 0) return
        }
        lock.withLock {
            if (!force && loaded) return
            lastAttemptMs = System.currentTimeMillis()
            // A cancelled read is not a failed one. ensureLoaded runs from a
            // screen's effect, so closing the screen mid-read cancelled the
            // fetch, and runCatching counted that as a failure - starting the
            // 1/5/15-minute backoff for a profile Spotify had never refused.
            // "The coroutine scope left the composition" in the log was this.
            val account = try {
                SpotifyCatalog.account()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                failures++
                TrackLog.w(
                    TAG,
                    "Spotify profile read failed: ${failure.message}; " +
                        "next try in ${backoffMs() / 1000}s",
                )
                return
            }
            // Only a read that actually brought a photo is final. A profile
            // answer with a name and no image (or a REST avatar read skipped
            // inside a 429 cooldown) used to cache as loaded, and the
            // placeholder then stayed for the life of the process.
            loaded = account.imageUrl != null
            failures = 0
            _avatarUrl.value = account.imageUrl
            _displayName.value = account.name?.takeIf { it.isNotBlank() }
            _followers.value = account.followers
            _following.value = account.following
            prefs?.edit()
                ?.putString("avatar", account.imageUrl.orEmpty())
                ?.putString("name", account.name.orEmpty())
                ?.apply()
            TrackLog.d(
                TAG,
                "Spotify profile loaded id=${account.id} name=${account.name} " +
                    "avatar=${if (account.imageUrl != null) "yes" else "none"}",
            )
        }
    }

    /**
     * How long to wait before asking again: a minute, then five, then fifteen.
     * A profile read that keeps failing is a rate limit or an expired session,
     * and neither is fixed by asking every minute for the rest of the session.
     */
    private fun backoffMs(): Long = when {
        failures <= 1 -> RETRY_AFTER_MS
        failures == 2 -> 5 * 60_000L
        else -> 15 * 60_000L
    }

    /** Drops what was read, for a sign-out or a different account signing in. */
    fun clear() {
        prefs?.edit()?.clear()?.apply()
        loaded = false
        lastAttemptMs = 0L
        failures = 0
        _avatarUrl.value = null
        _displayName.value = null
        _followers.value = null
        _following.value = null
    }
}
