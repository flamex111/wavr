package com.music.wavr.auth

import android.annotation.SuppressLint
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JsResult
import android.webkit.WebChromeClient
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.music.wavr.data.TrackLog
import com.music.wavr.data.web.QuietWebChromeClient

/**
 * Reads the token out of a completed login by dropping an iframe into the page
 * and returning `localStorage.token` from it.
 *
 * The iframe is not decoration: Discord takes `localStorage` away from the
 * top-level window once the app boots, specifically so a snippet like this
 * can't read it. A fresh same-origin iframe gets an untouched handle on the
 * same store, where the key is still there. The value comes back through the
 * `evaluateJavascript` result callback (1.11.67), not `alert`: the page can
 * replace `window.alert`, and a capture that depends on it fails silently
 * with the Friends page sitting on screen. Returning `''` on a miss matters
 * for the same reason — the caller polls, and a snippet that dies silently
 * would leave the screen waiting forever.
 */
private const val TOKEN_SNIPPET = """
    (function () {
      try {
        var frame = document.createElement('iframe');
        document.body.appendChild(frame);
        var store = frame.contentWindow.localStorage;
        var token = store.token || store.getItem('token') || '';
        if (!token) {
          for (var i = 0; i < store.length; i++) {
            var key = store.key(i);
            if (key && key.toLowerCase().indexOf('token') >= 0) {
              var value = store.getItem(key);
              if (value && String(value).split('.').length === 3) {
                token = value;
                break;
              }
            }
          }
        }
        document.body.removeChild(frame);
        return token ? String(token) : '';
      } catch (e) {
        return '';
      }
    })()
"""

/**
 * One authenticated read with the captured token, for its status code alone.
 *
 * Off the main thread, and never the body: this exists to say whether Discord
 * accepts the credential, not to look at the account.
 */
private fun checkTokenAgainstRest(token: String) {
    kotlin.concurrent.thread(name = "discord-token-check", isDaemon = true) {
        val code = runCatching {
            val request = okhttp3.Request.Builder()
                .url("https://discord.com/api/v9/users/@me")
                .header("Authorization", token)
                .header("User-Agent", "Discord-Android/314013;RNA")
                .build()
            com.music.wavr.data.Http.client.newCall(request).execute().use { it.code }
        }.getOrElse { -1 }
        TrackLog.d("Discord", "token check: HTTP $code (len=${token.length} tail=${token.takeLast(4)})")
    }
}

/**
 * The token only lands in `localStorage` once the client has finished booting,
 * which is a moment or two after it starts navigating to `/app`, so the first
 * read usually comes back empty. Polling is bounded by time, not by a count
 * of reads (1.11.67): the old twelve-attempt cap was spent by the navigation
 * hooks themselves — `doUpdateVisitedHistory` and `onPageFinished` fire again
 * and again while the client routes itself, each one burning an attempt — so
 * the cap ran out before Discord had written the token, capture stopped, and
 * the Friends page stayed on screen with the account still "Not connected".
 * Sixty seconds of half-second polls covers a slow boot on mobile data
 * without spinning indefinitely on an account that never signed in.
 */
private const val TOKEN_POLL_WINDOW_MS = 60_000L
private const val TOKEN_RETRY_MS = 500L

/** Discord login may only navigate on Discord's own hosts. */
internal fun isAllowedDiscordWebUrl(url: String?): Boolean {
    val host = runCatching { java.net.URI(url ?: return false).host?.lowercase() }.getOrNull() ?: return false
    return host == "discord.com" || host.endsWith(".discord.com") ||
        host == "discordapp.com" || host.endsWith(".discordapp.com")
}

/**
 * Forgets the Discord login held by the in-app WebView. Discord keeps cookies
 * and WebStorage separately from the app's encrypted token; disconnecting the
 * account must clear both without touching Google's or Spotify's sessions in
 * the same process-wide jar.
 */
fun clearDiscordWebSession() {
    val cookies = runCatching { CookieManager.getInstance() }.getOrNull()
    if (cookies != null) {
        DISCORD_SESSION_ORIGINS.forEach { origin ->
            val names = cookies.getCookie(origin)?.split(";")
                ?.map { it.substringBefore("=").trim() }
                ?.filter { it.isNotEmpty() }
                .orEmpty()
            for (name in names) {
                val expired = "$name=; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Path=/"
                cookies.setCookie(origin, expired)
                cookies.setCookie(origin, "$expired; Domain=.discord.com")
                cookies.setCookie(origin, "$expired; Domain=.discordapp.com")
            }
        }
        runCatching { cookies.flush() }
    }
    runCatching {
        val storage = WebStorage.getInstance()
        DISCORD_SESSION_ORIGINS.forEach { storage.deleteOrigin(it) }
    }
}

private val DISCORD_SESSION_ORIGINS = listOf(
    "https://discord.com",
    "https://discordapp.com",
)

/**
 * The token as Discord stored it, without the quotes a JSON-encoded value
 * carries.
 *
 * `localStorage.token` is sometimes the raw string and sometimes a JSON string
 * with surrounding double quotes, and the capture used to strip the first and
 * last character unconditionally. On a raw value that is a silent corruption:
 * the result still has three segments and still looks like a token, so nothing
 * caught it and Discord answered 4004 to every identify.
 */
internal fun normalizeDiscordToken(raw: String): String {
    val trimmed = raw.trim()
    return if (trimmed.length >= 2 && trimmed.first() == '"' && trimmed.last() == '"') {
        trimmed.substring(1, trimmed.length - 1)
    } else {
        trimmed
    }
}

/**
 * Discord user tokens are three dot-separated segments, and the first two are
 * base64 of things with a known shape: the account id (digits) and the issue
 * time (digits). This is a shape check, not authentication - it keeps arbitrary
 * alert text out of the credential store, and (1.11.63) it is also what tells a
 * truncated token from a rejected one, which the length-and-dots test could not.
 */
internal fun isDiscordTokenShape(token: String): Boolean {
    if (token.length < 50 || token.any { it.isWhitespace() }) return false
    val parts = token.split('.')
    if (parts.size != 3 || parts.any { it.isEmpty() }) return false
    val id = decodeBase64Segment(parts[0]) ?: return false
    // Only the first segment is base64 of digits (the account id). The
    // second segment is base64 of the issue time's raw bytes, not of
    // digit text (1.11.68): requiring digits there rejected every real
    // token, so capture polled a token it already held for 60s and
    // gave up with the account still "Not connected" - login detected,
    // page hidden, token missing. Wavr's check never asked this.
    return id.isNotEmpty() && id.all { it.isDigit() } &&
        parts[1].all { it.isLetterOrDigit() || it == '-' || it == '_' }
}

/** A token segment as text, padded back to a multiple of four. */
private fun decodeBase64Segment(segment: String): String? = runCatching {
    val padded = segment + "=".repeat((4 - segment.length % 4) % 4)
    String(android.util.Base64.decode(padded, android.util.Base64.URL_SAFE), Charsets.UTF_8)
}.getOrNull()

private val WEBVIEW_VERSION_TOKEN = Regex("""Version/\d+(\.\d+)*\s*""")

/**
 * Used only if the platform hands us a user agent we don't recognise, so that a
 * blank login page can never be the outcome of the string being unparseable.
 */
private const val FALLBACK_USER_AGENT =
    "Mozilla/5.0 (Linux; Android 14; SM-S921U; Build/UP1A.231005.007) " +
        "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/129.0.0.0 Mobile Safari/537.36"

/**
 * Strips the two tokens that mark a user agent as coming from a WebView.
 *
 * Discord's parser reads the `; wv` and `Version/4.0` pair as "Android Browser
 * 4.0" — something it dropped support for years ago — and serves a shell that
 * never renders the login form, leaving the screen blank. Confirmed on a Galaxy
 * S22, where the page logs `WebRTC is not supported on Android Browser 4.0` and
 * then paints nothing. Kizzy hit the same wall and read it as a Motorola quirk
 * (dead8309/Kizzy#345), but the offending tokens are in every Android WebView's
 * user agent; only Discord's tolerance for them has changed.
 *
 * Editing the platform string rather than substituting a constant keeps the
 * real device and the real Chrome version in there, so this doesn't rot into
 * claiming to be a two-year-old browser the next time Discord raises the floor.
 */
internal fun browserUserAgent(platformUserAgent: String?): String {
    val stripped = platformUserAgent
        ?.replace("; wv", "")
        ?.replace(WEBVIEW_VERSION_TOKEN, "")
        ?.replace("  ", " ")
        ?.trim()
    return stripped?.takeIf { it.contains("Chrome/") } ?: FALLBACK_USER_AGENT
}

/**
 * True once the page has left the sign-in flow, which is the point the token is
 * in `localStorage` and worth reading. Deliberately not a match on one path:
 * a completed login lands on `/app` or `/channels/@me` depending on how the
 * session was established, and matching the wrong one means a sign-in that
 * appears to succeed and then does nothing.
 */
private fun isSignedIn(url: String?): Boolean =
    url != null &&
        url.startsWith("https://discord.com/") &&
        !url.contains("/login") &&
        !url.contains("/register")

/**
 * In-app Discord sign-in for Rich Presence.
 *
 * Loads discord.com/login and lets the real page handle authentication — 2FA,
 * passkeys, the lot. Once the page leaves the sign-in flow this starts lifting
 * the session token out of it, handing it to [onTokenCaptured] once.
 *
 * There is no OAuth scope that lets a third party set a user's presence, so the
 * account's own token is the only credential that can do this. It goes straight
 * into the encrypted [AuthStore] and is never sent anywhere but Discord.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun DiscordLoginScreen(
    onTokenCaptured: (token: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var webView by remember { mutableStateOf<WebView?>(null) }
    var canGoBack by remember { mutableStateOf(false) }

    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { context ->
            WebView(context).apply {
                // Not cosmetic, and not redundant with the modifier above.
                // A WebView whose LayoutParams height is WRAP_CONTENT — which is
                // what Compose hands a bare view — makes Chromium set
                // force_zero_layout_height, so the *layout* viewport becomes 0
                // while the visual one stays correct. Discord sizes its entire
                // client off a `height: 100%` chain, so every box in it collapses
                // and the login form lays out to nothing: a fully populated DOM
                // that paints an empty screen, with no CSS able to fix it. The
                // YouTube login next door survives the same quirk only because
                // that page is ordinary document flow.
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )

                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.userAgentString = browserUserAgent(settings.userAgentString)

                var captured = false
                var polling = false
                var reads = 0
                var pollDeadlineMs = 0L

                fun captureToken(token: String) {
                    if (captured) return
                    captured = true
                    polling = false
                    // Length and the last four characters only: a truncated
                    // or re-quoted value can be told from a rejected one
                    // without the token ever reaching the log.
                    TrackLog.d(
                        "Discord",
                        "token captured after $reads read(s): " +
                            "len=${token.length} tail=${token.takeLast(4)}",
                        about = null,
                    )
                    // Hide before handing the token over, so the Discord
                    // client we're sitting on doesn't flash up as the
                    // overlay tears down.
                    visibility = View.GONE
                    // Asked of REST before the gateway is, and only the
                    // status code is kept. A 200 means Discord accepts the
                    // credential and a later 4004 is about the identify
                    // itself; a 401 means the token is the thing that is
                    // wrong. Without this the two look identical in the log.
                    checkTokenAgainstRest(token)
                    onTokenCaptured(token)
                }

                fun pollForToken() {
                    if (captured || !polling) return
                    if (System.currentTimeMillis() > pollDeadlineMs) {
                        polling = false
                        // Say why, with no token material: how many reads,
                        // and which page they were read from. Then give the
                        // page back rather than stranding the listener on a
                        // black screen — they can close and retry.
                        val where = runCatching {
                            val uri = java.net.URI(url ?: "")
                            "${uri.host}${uri.path}"
                        }.getOrDefault("unknown")
                        TrackLog.w(
                            "Discord",
                            "no token captured after $reads read(s) in " +
                                "${TOKEN_POLL_WINDOW_MS / 1000}s at $where",
                            about = null,
                        )
                        visibility = View.VISIBLE
                        return
                    }
                    reads++
                    evaluateJavascript(TOKEN_SNIPPET) { result ->
                        if (captured || !polling) return@evaluateJavascript
                        val raw = runCatching {
                            org.json.JSONTokener(result ?: "null").nextValue() as? String
                        }.getOrNull().orEmpty()
                        val candidate = normalizeDiscordToken(raw)
                        if (isAllowedDiscordWebUrl(url) && isDiscordTokenShape(candidate)) {
                            captureToken(candidate)
                        } else {
                            postDelayed({ pollForToken() }, TOKEN_RETRY_MS)
                        }
                    }
                }

                /**
                 * Login has succeeded and the client is routing to the app.
                 * Hide the WebView at once — the Friends page is not part of
                 * signing in to wavr, and seeing it was the regression: the
                 * old flow took the token and went straight back to the
                 * Discord screen with the account on it — then poll until
                 * the token is written. INVISIBLE, not GONE, so the view
                 * stays attached and `evaluateJavascript` keeps running.
                 */
                fun startHarvest() {
                    if (captured || polling) return
                    polling = true
                    reads = 0
                    pollDeadlineMs = System.currentTimeMillis() + TOKEN_POLL_WINDOW_MS
                    visibility = View.INVISIBLE
                    TrackLog.d("Discord", "login detected; capturing token", about = null)
                    pollForToken()
                }

                webViewClient = object : WebViewClient() {
                    @Deprecated("Deprecated in Java")
                    override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean {
                        if (!isAllowedDiscordWebUrl(url)) return true
                        if (isSignedIn(url)) startHarvest()
                        return false
                    }

                    /**
                     * The one hook that also fires for `pushState`. Discord's
                     * client routes itself from the login form to the app without
                     * a real navigation, so [shouldOverrideUrlLoading] alone can
                     * miss the moment the token appears — and which URL it lands
                     * on differs between `/app` and `/channels/@me` depending on
                     * how the session was established.
                     */
                    override fun doUpdateVisitedHistory(
                        view: WebView?,
                        url: String?,
                        isReload: Boolean,
                    ) {
                        if (isAllowedDiscordWebUrl(url) && isSignedIn(url)) startHarvest()
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        canGoBack = view?.canGoBack() == true
                        if (isAllowedDiscordWebUrl(url) && isSignedIn(url)) startHarvest()
                    }
                }

                webChromeClient = object : QuietWebChromeClient() {
                    // Capture no longer rides on alert() (1.11.67); a page
                    // alert is just confirmed and dropped.
                    override fun onJsAlert(
                        view: WebView,
                        url: String,
                        message: String,
                        result: JsResult,
                    ): Boolean {
                        result.confirm()
                        return true
                    }
                }

                webView = this
                loadUrl("https://discord.com/login")
            }
        },
        onRelease = { view ->
            view.stopLoading()
            view.webViewClient = WebViewClient()
            view.destroy()
            if (webView === view) webView = null
        },
    )

    BackHandler(enabled = canGoBack) {
        webView?.goBack()
    }
}
