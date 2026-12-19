package com.music.bitchord.data.spotify

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import com.music.bitchord.data.DebugLog as Log
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.web.QuietWebChromeClient

/**
 * Play-count mirroring, the Spotishit mechanism reimplemented (Spotishit by
 * obeliskbots, AGPL-3.0 — idea credited, no code copied): while wavr plays
 * a track, a hidden Spotify Web Player plays the same track muted, so
 * Spotify's own player registers the listen on the account.
 *
 * Honest limits, also stated in the settings UI: this is mirroring, not a
 * guarantee. wavr cannot prove Spotify counted any given play (the web
 * player may refuse, throttle, or require interaction), and Spotify's
 * terms may treat automated playback as misuse. It only runs when the
 * listener leaves [AppSettings.spotifyPlayCountMirror] on, only for tracks
 * that carry a Spotify id, and it never touches wavr's own audio.
 */
object SpotifyPlayMirror {
    private const val TAG = "SpotifyPlayMirror"

    @Volatile private var appContext: Context? = null
    private var webView: WebView? = null
    private var mirroredTrackId: String? = null
    private var wantPlaying = false
    private var mirroredPositionMs = 0L

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    /**
     * The track now current in wavr. [spotifyId] null (a YouTube/local row)
     * stops the mirror rather than leaving the previous song counting.
     */
    fun onTrackCurrent(spotifyId: String?, isPlaying: Boolean, positionMs: Long = 0L) {
        // WebView lives on the main thread, whoever noticed the track change.
        if (Looper.myLooper() != Looper.getMainLooper()) {
            Handler(Looper.getMainLooper()).post { onTrackCurrent(spotifyId, isPlaying, positionMs) }
            return
        }
        if (!enabled() || spotifyId.isNullOrBlank()) {
            Log.d(TAG, "mirror skipped: enabled=${enabled()} spotifyId=${spotifyId != null}")
            stop()
            return
        }
        mirroredPositionMs = positionMs
        wantPlaying = isPlaying
        if (spotifyId == mirroredTrackId && webView != null) {
            applyPlayState()
            return
        }
        mirroredTrackId = spotifyId
        val view = ensureWebView() ?: return
        Log.d(TAG, "mirror track synced: spotify:track:$spotifyId at ${positionMs}ms device=${android.os.Build.MODEL} (muted web player, best-effort; Connect device-name rewrite not in this build)")
        view.loadUrl("https://open.spotify.com/track/$spotifyId")
    }

    fun onPlayingChanged(isPlaying: Boolean) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            Handler(Looper.getMainLooper()).post { onPlayingChanged(isPlaying) }
            return
        }
        wantPlaying = isPlaying
        if (mirroredTrackId != null) applyPlayState()
    }

    fun stop() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            Handler(Looper.getMainLooper()).post { stop() }
            return
        }
        mirroredTrackId = null
        wantPlaying = false
        val view = webView ?: return
        runCatching {
            view.evaluateJavascript(PAUSE_SCRIPT, null)
            view.loadUrl("about:blank")
        }
    }

    private fun enabled(): Boolean =
        AppSettings.spotifyPlayCountMirror.value &&
            AppSettings.spotifySpdcToken.value.isNotBlank()

    @SuppressLint("SetJavaScriptEnabled")
    private fun ensureWebView(): WebView? {
        webView?.let { return it }
        val context = appContext ?: return null
        val cookie = AppSettings.spotifySpdcToken.value
        if (cookie.isBlank()) return null
        val cookies = CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setCookie(
                "https://open.spotify.com/",
                "sp_dc=$cookie; Domain=.spotify.com; Path=/; Secure",
            )
            flush()
        }
        return WebView(context).apply {
            visibility = View.GONE
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            // Media must be allowed to start without a tap, or the mirror
            // would sit paused forever; it is muted in the page instead.
            settings.mediaPlaybackRequiresUserGesture = false
            cookies.setAcceptThirdPartyCookies(this, true)
            webChromeClient = QuietWebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String?) {
                    if (url?.contains("open.spotify.com/track/") == true) {
                        Log.d(TAG, "mirror page ready: $mirroredTrackId")
                        applyPlayState()
                        if (mirroredPositionMs > 1_500L) {
                            view.evaluateJavascript(
                                "(function(){document.querySelectorAll('audio,video').forEach(function(m){try{m.currentTime=${mirroredPositionMs / 1000.0};}catch(e){}});})();",
                                null,
                            )
                        }
                    }
                }
            }
            webView = this
        }
    }

    private fun applyPlayState() {
        val view = webView ?: return
        if (!enabled()) {
            stop()
            return
        }
        view.evaluateJavascript(if (wantPlaying) PLAY_SCRIPT else PAUSE_SCRIPT, null)
    }

    // Mute every media element and press the player's own play button.
    // Retried a few times: the web player builds its controls after load.
    private const val PLAY_SCRIPT = """
        (function () {
          var tries = 0;
          var attempt = function () {
            tries++;
            document.querySelectorAll('audio,video').forEach(function (m) {
              m.muted = true; m.volume = 0;
            });
            var btn = document.querySelector(
              'button[data-testid="play-button"], button[aria-label="Play"], ' +
              'button[aria-label^="Play "]'
            );
            if (btn) { btn.click(); return; }
            if (tries < 12) setTimeout(attempt, 1000);
          };
          attempt();
        })();
    """

    private const val PAUSE_SCRIPT = """
        (function () {
          document.querySelectorAll('audio,video').forEach(function (m) {
            m.muted = true; m.volume = 0; try { m.pause(); } catch (e) {}
          });
          var btn = document.querySelector(
            'button[data-testid="play-button"][aria-label="Pause"], ' +
            'button[aria-label="Pause"]'
          );
          if (btn) btn.click();
        })();
    """
}
