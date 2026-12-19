/*
 * Ported from Spotishit (github.com/obeliskbots/spotishit, AGPL-3.0) with the
 * author's permission. Adapted to wavr's own Spotify web-player token.
 */
package com.music.bitchord.data.spotify.connect.auth

import android.content.Context
import com.music.bitchord.data.canvas.SpotifyToken as WebPlayerToken
import com.music.bitchord.data.spotify.connect.SpotifyMode
import com.music.bitchord.data.settings.AppSettings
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
 * Supplies Spotify web access tokens from wavr's own web-player harvest
 * ([WebPlayerToken], minted from the listener's sp_dc cookie in an offscreen
 * WebView). No developer client id or API key is involved: the same bearer the
 * open.spotify.com player mints for itself is the one spclient accepts.
 */
class WavrSpotifyTokenProvider(
    context: Context,
) : SpotifyTokenProvider {

    private val appContext = context.applicationContext
    private var rejectedBearer: String? = null

    @Synchronized
    override fun currentToken(): SpotifyToken? {
        if (!SpotifyMode.enabled(appContext)) return null
        if (AppSettings.spotifySpdcToken.value.isBlank()) return null
        val current = runBlocking(Dispatchers.IO) { WebPlayerToken.accessToken() } ?: return null
        if (current == rejectedBearer) return null
        return SpotifyToken(accessToken = current)
    }

    @Synchronized
    override fun refreshToken(rejectedAccessToken: String?): SpotifyToken? {
        if (!rejectedAccessToken.isNullOrBlank()) rejectedBearer = rejectedAccessToken
        if (!SpotifyMode.enabled(appContext)) return null
        if (AppSettings.spotifySpdcToken.value.isBlank()) return null
        WebPlayerToken.invalidate()
        val minted = runBlocking(Dispatchers.IO) { WebPlayerToken.accessToken() } ?: return null
        if (minted == rejectedBearer) return null
        rejectedBearer = null
        return SpotifyToken(accessToken = minted)
    }

    @Synchronized
    override fun markRejected(accessToken: String) {
        if (accessToken.isNotEmpty()) rejectedBearer = accessToken
    }

    @Synchronized
    override fun clearRejection() {
        rejectedBearer = null
    }
}
