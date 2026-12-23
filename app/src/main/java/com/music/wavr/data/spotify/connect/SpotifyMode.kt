/*
 * Ported from Spotishit (github.com/obeliskbots/spotishit, AGPL-3.0) with the
 * author's permission. Adapted to wavr's own settings.
 */
package com.music.wavr.data.spotify.connect

import android.content.Context
import com.music.wavr.data.settings.AppSettings

/**
 * Reports whether Spotify Connect may run: a Spotify session cookie exists on
 * this device and wavr is in its Spotify mode (Spotify as the primary catalogue).
 */
object SpotifyMode {
    @JvmStatic
    fun enabled(context: Context): Boolean {
        return AppSettings.spotifyPrimaryActive
    }
}
