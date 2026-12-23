/*
 * Ported from Spotishit (github.com/obeliskbots/spotishit, AGPL-3.0) with the
 * author's permission. Adapted to wavr's own Spotify web-player token.
 */
package com.music.wavr.data.spotify.connect.auth

import android.content.Context
import com.music.wavr.data.canvas.SpotifyToken as WebPlayerToken
import com.music.wavr.data.spotify.connect.SpotifyMode
import com.music.wavr.data.settings.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

data class SpotifyToken(
    val accessToken: String,
    val clientToken: String? = null,
    val expiresAtEpochMs: Long = 0L,
) {
    override fun toString(): String = "SpotifyToken(expiresAtEpochMs=$expiresAtEpochMs)"
}

/**
 * Abstraction for obtaining and refreshing the user's Spotify web access token.
 */
interface SpotifyTokenProvider {
    fun currentToken(): SpotifyToken?
    fun refreshToken(rejectedAccessToken: String?): SpotifyToken?
    fun markRejected(accessToken: String)
    fun clearRejection()
}

/**
 * Supplies Spotify web access tokens for Connect.
 *
 * The bearer is minted straight from the listener's `sp_dc` cookie by
 * [SpotifyAuth] — the web player's own `/api/token` endpoint, signed with the
 * TOTP it publishes — the way Spotishit does it. No WebView is involved: three
 * plain HTTPS GETs on the IO dispatcher, so a cold start has a token before
 * Connect's first evaluate returns.
 *
 * The minted bearer is kept in [WebPlayerToken] and shared with the catalogue
 * and the canvas, so one mint serves the whole process until shortly before it
 * expires.
 */
class WavrSpotifyTokenProvider(
    context: Context,
) : SpotifyTokenProvider {

    private val appContext = context.applicationContext
    private var rejectedBearer: String? = null

    /**
     * A failed mint is not retried on every call: the coordinator reads the token
     * on every status publish (once a second while something plays), and each
     * read that mints is three HTTP requests.
     */
    private var lastFailureAtMs = 0L

    @Synchronized
    override fun currentToken(): SpotifyToken? {
        if (!SpotifyMode.enabled(appContext)) return null
        val cookie = AppSettings.spotifySpdcToken.value
        if (cookie.isBlank()) return null
        // A bearer already minted for this process is reused until shortly
        // before it expires; the mint below is paid on the first call and on
        // expiry, not once per status publish.
        val cached = WebPlayerToken.cachedAccessToken()
        if (cached != null && cached != rejectedBearer) return SpotifyToken(accessToken = cached)
        if (System.currentTimeMillis() - lastFailureAtMs < FAILURE_BACKOFF_MS) return null
        return mint(cookie)
    }

    @Synchronized
    override fun refreshToken(rejectedAccessToken: String?): SpotifyToken? {
        if (!rejectedAccessToken.isNullOrBlank()) rejectedBearer = rejectedAccessToken
        if (!SpotifyMode.enabled(appContext)) return null
        val cookie = AppSettings.spotifySpdcToken.value
        if (cookie.isBlank()) return null
        WebPlayerToken.invalidate()
        return mint(cookie)
    }

    @Synchronized
    override fun markRejected(accessToken: String) {
        if (accessToken.isNotEmpty()) rejectedBearer = accessToken
    }

    @Synchronized
    override fun clearRejection() {
        rejectedBearer = null
    }

    private fun mint(cookie: String): SpotifyToken? {
        val result = runCatching {
            runBlocking(Dispatchers.IO) { SpotifyAuth.fetchAccessToken(cookie) }
        }.getOrNull()?.getOrNull()
        val bearer = result?.accessToken?.takeIf { it.isNotBlank() }
        if (result == null || bearer == null || bearer == rejectedBearer) {
            lastFailureAtMs = System.currentTimeMillis()
            return null
        }
        lastFailureAtMs = 0L
        WebPlayerToken.remember(bearer, result.accessTokenExpirationTimestampMs, result.clientId)
        rejectedBearer = null
        // The port lost this wake-up: upstream tells Connect the moment a token
        // exists, so the dealer opens on its own instead of waiting for the next
        // evaluate (which, on a cold start, has already happened).
        com.music.wavr.data.spotify.connect.SpotifyConnect.onTokenAvailable()
        return SpotifyToken(accessToken = bearer)
    }

    private companion object {
        const val FAILURE_BACKOFF_MS = 30_000L
    }
}
