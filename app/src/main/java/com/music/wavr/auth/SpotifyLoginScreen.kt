package com.music.wavr.auth

import android.annotation.SuppressLint
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.graphics.Brush
import com.music.wavr.ui.components.wavrGlass
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.music.wavr.R
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import com.music.wavr.data.web.QuietWebChromeClient

private const val LOGIN_URL =
    "https://accounts.spotify.com/login?continue=https%3A%2F%2Fopen.spotify.com%2F"

private val SPOTIFY_COOKIE_URLS = listOf(
    "https://open.spotify.com",
    "https://accounts.spotify.com",
    "https://www.spotify.com",
    "https://spotify.com",
)

private val LOGIN_HOST_SUFFIXES = listOf(
    "spotify.com", "scdn.co", "google.com", "gstatic.com", "facebook.com", "apple.com",
)

private fun hostMatches(uri: Uri?, suffixes: List<String>): Boolean {
    if (uri?.scheme != "https") return false
    val host = uri.host?.lowercase() ?: return false
    return suffixes.any { host == it || host.endsWith(".$it") }
}

private fun isLoginHost(uri: Uri?) = hostMatches(uri, LOGIN_HOST_SUFFIXES)

/**
 * Signs the login WebView out of Spotify. Disconnecting only forgot the
 * stored cookie, and the WebView's own jar would have signed the next
 * "Sign in" straight back in. Only Spotify's cookies go — the same jar holds
 * the YouTube Music sign-in.
 */
fun clearSpotifyWebSession() {
    val cookies = CookieManager.getInstance()
    for (url in SPOTIFY_COOKIE_URLS) {
        val names = cookies.getCookie(url)?.split(";")
            ?.map { it.substringBefore("=").trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()
        for (name in names) {
            val expired = "$name=; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Path=/"
            cookies.setCookie(url, expired)
            cookies.setCookie(url, "$expired; Domain=.spotify.com")
        }
    }
    cookies.flush()
    // Spotify's player also keeps session data in WebStorage. Expiring the
    // cookies alone leaves that behind for the next account on a shared device.
    runCatching {
        val storage = WebStorage.getInstance()
        SPOTIFY_COOKIE_URLS.forEach { storage.deleteOrigin(it) }
    }
}

/**
 * In-app Spotify sign-in. Lets the real accounts.spotify.com page handle the
 * login, then hands the `sp_dc` cookie to [onConnected] once the page lands on
 * open.spotify.com.
 *
 * Must be hosted as a root overlay, like [DiscordLoginScreen], never inside the
 * page content: that subtree is the `hazeSource` and the glass backdrop, both of
 * which record it into a layer and draw it a second time. A WebView drawn twice
 * flickers, drops parts of the page, and on some devices takes the app down in
 * Chromium's draw functor.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SpotifyLoginScreen(
    /**
     * The web session the login produced: sp_dc, and sp_key when the jar had
     * one. Both are needed to mint reliably - sp_dc alone stops working the
     * moment Spotify rotates the pair.
     */
    onConnected: (String, String?) -> Unit,
    modifier: Modifier = Modifier,
    /**
     * TV: hand the WebView real Android focus so the remote's D-pad moves
     * inside the page and OK on a field opens the TV keyboard. Without it
     * focus stayed on the Compose header (Cancel) and there was no way to
     * type without a mouse. Off on phone, where touch drives the page.
     */
    autoFocusWebView: Boolean = false,
) {
    var webView by remember { mutableStateOf<WebView?>(null) }
    var canGoBack by remember { mutableStateOf(false) }
    // Branded loading state from first frame (1.11.55): pressing login
    // showed a black box for ~10s while accounts.spotify.com loaded.
    var pageLoading by remember { mutableStateOf(true) }

    Box(modifier.fillMaxSize()) {
    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { context ->
            WebView(context).apply {
                // MATCH_PARENT, not the WRAP_CONTENT Compose hands a bare view:
                // see DiscordLoginScreen — a zero layout viewport collapses
                // any page sized off `height: 100%`, and Spotify's is.
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                // Remote/D-pad focus on TV; harmless on phone touch.
                isFocusable = true
                isFocusableInTouchMode = true
                descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
                if (autoFocusWebView) {
                    post { requestFocus() }
                }
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                // The device's own mobile Chrome, minus the WebView markers. A
                // desktop user agent served the desktop layout scaled into a
                // phone, where part of the page fell off screen.
                settings.userAgentString = browserUserAgent(settings.userAgentString)
                // wavr black, matching the login header above the page.
                // Sign-in is once-only: cookies persist in this WebView's
                // jar and the caller stores sp_dc; nothing here clears them.
                setBackgroundColor(0xFF000000.toInt())
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

                webChromeClient = object : QuietWebChromeClient() {
                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                        if (newProgress >= 70) pageLoading = false
                    }
                }
                var sent = false
                webViewClient = object : WebViewClient() {
                    // Spotify's own pages and the identity providers its sign-in
                    // hands off to; anything else is not part of logging in.
                    override fun shouldOverrideUrlLoading(
                        view: WebView,
                        request: WebResourceRequest,
                    ): Boolean {
                        // Capture before open.spotify.com renders its web
                        // player: that page shows "Playback disabled" in a
                        // WebView (EME), which is not a login failure.
                        if (request.url.host == "open.spotify.com" && capture(view)) return true
                        return !isLoginHost(request.url)
                    }

                    private fun capture(view: WebView): Boolean {
                        if (sent) return true
                        val jar = listOf("https://open.spotify.com", "https://accounts.spotify.com")
                            .firstNotNullOfOrNull { CookieManager.getInstance().getCookie(it) }
                            ?.split(";")?.map { it.trim() }
                            ?: return false
                        fun cookie(name: String) = jar
                            .firstOrNull { it.startsWith("$name=") }
                            ?.substringAfter("=")?.takeIf { it.isNotBlank() }
                        val token = cookie("sp_dc") ?: return false
                        // sp_key comes with it. Keeping only sp_dc is what made
                        // a rotated session fail with nothing to show for it.
                        val key = cookie("sp_key")
                        sent = true
                        view.visibility = View.GONE
                        view.stopLoading()
                        onConnected(token, key)
                        return true
                    }

                    override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                        if (url?.contains("open.spotify.com") == true) capture(view)
                    }

                    override fun onPageFinished(view: WebView, url: String?) {
                        pageLoading = false
                        canGoBack = view.canGoBack()
                        if (autoFocusWebView && !view.hasFocus()) {
                            view.post { view.requestFocus() }
                        }
                        if (url?.startsWith("https://open.spotify.com") == true) capture(view)
                    }
                }
                webView = this
                loadUrl(LOGIN_URL)
            }
        },
        onRelease = { it.destroy() },
    )
    if (pageLoading) {
        Box(
            Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF070B19), Color(0xFF151B3E), Color(0xFF20183A)))),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(300.dp, 230.dp)) { com.music.wavr.ui.onboarding.WavrWave() }
                Text("Opening Spotify…", color = Color(0xFFF2F5F9))
                Spacer(Modifier.height(16.dp))
                androidx.compose.material3.LinearProgressIndicator(color = Color(0xFFA6EBEF))
            }
        }
    }
    }

    BackHandler(enabled = canGoBack) {
        webView?.goBack()
    }
}
