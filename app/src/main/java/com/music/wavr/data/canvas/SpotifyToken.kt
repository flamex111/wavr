package com.music.wavr.data.canvas

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import com.music.wavr.data.DebugLog as Log
import com.music.wavr.data.Http
import com.music.wavr.data.settings.AppSettings
import com.music.wavr.data.spotify.connect.auth.SpotifyAuth
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import com.music.wavr.data.web.QuietWebChromeClient
import java.util.Base64

/**
 * The bearer token behind Spotify's own web player, minted from the
 * listener's session cookie ([AppSettings.spotifySpdcToken]) rather than an
 * app credential — there is no public API for a track's Canvas, so this walks
 * the same door the web player itself uses to fetch one.
 *
 * Minting is [SpotifyAuth]: the web player's own `/api/token` endpoint, signed
 * with the TOTP it publishes, from the stored cookie. Three plain HTTPS GETs
 * on the IO dispatcher, about half a second, no WebView and no main-thread
 * hop — which is what lets Connect open its dealer on a cold start instead of
 * losing the race with a page load.
 *
 * Call [init] once at process start, same as [CanvasCache] and the other
 * app-scoped singletons — the fallback harvest needs a [Context] and none of
 * the suspend call chain that reaches [accessToken] has one to hand.
 *
 * ### Two ways to a token, and why both are kept
 *
 * The mint is the fast path: three plain HTTPS GETs, no WebView, no
 * main-thread hop. It is also the only one that can fail for a reason the
 * listener never sees — the TOTP secret unreachable, the device clock off,
 * `/api/token` answering non-200, a signature the server disagrees with —
 * and when it does, *every* Spotify surface in the app goes quiet at once:
 * Home on skeletons, the playlists row spinning forever, the artist page on
 * a 429 it can never retry out of. Before the mint existed, the WebView
 * harvest below was the only path and it worked, slowly.
 *
 * So the harvest stays as the fallback. A failed mint falls through to it in
 * the same call, and a bearer the API itself turns away ([noteTokenRejected],
 * called from the 401/429 path) makes the *next* call go straight to the
 * harvest instead of minting another one the server will refuse. Which path
 * served the token is logged on every success, because that is the one line
 * that tells a dead cookie from a broken mint.
 */

private val SPOTIFY_ORIGINS = listOf(
    "https://open.spotify.com",
    "https://accounts.spotify.com",
)

/** The canvas harvest may only run on Spotify's own player hosts. */
internal fun isAllowedSpotifyWebUrl(url: String?): Boolean {
    val host = runCatching { java.net.URI(url ?: return false).host?.lowercase() }.getOrNull() ?: return false
    return host == "open.spotify.com" || host == "accounts.spotify.com" || host.endsWith(".spotify.com")
}

object SpotifyToken {

    private const val TAG = "SpotifyToken"
    private const val BRIDGE_NAME = "WavrSpotifyTokenBridge"
    private const val HARVEST_TIMEOUT_MS = 20_000L
    private const val HARVEST_FAILURE_BACKOFF_MS = 60_000L
    private const val DEFAULT_TOKEN_LIFETIME_MS = 3_600_000L

    /** Short enough that a mint attempted before the network is up recovers on its own. */
    private const val MINT_FAILURE_BACKOFF_MS = 15_000L

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val harvestMutex = Mutex()

    @Volatile private var appContext: Context? = null

    @Volatile private var cachedBearer: String? = null
    @Volatile private var accessTokenExpiresAtMs = 0L
    @Volatile private var cachedClientId: String? = null

    /** Last failed mint, so a dead cookie is not re-minted on every track. */
    @Volatile private var lastMintFailureAtMs = 0L

    /** Last failed harvest, so a dead cookie is not re-harvested every track. */
    @Volatile private var lastHarvestFailureAtMs = 0L

    /**
     * Set when the API turned a freshly minted bearer away. The mint is not
     * wrong about the cookie, it is wrong about being believed, and only the
     * web player's own harvest produces a bearer api.spotify.com honours in
     * that state — so until a harvest succeeds, skip the mint.
     */
    @Volatile private var preferHarvest = false

    @Volatile private var cachedSession: SessionInfo? = null
    @Volatile private var cachedClientToken: String? = null
    @Volatile private var clientTokenExpiresAtMs = 0L

    private data class SessionInfo(val clientVersion: String, val deviceId: String)

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun invalidate() {
        cachedBearer = null
        accessTokenExpiresAtMs = 0L
        cachedClientId = null
        cachedClientToken = null
        clientTokenExpiresAtMs = 0L
    }

    /**
     * The bearer already minted for this process, or null when there is none or
     * it is inside the refresh margin. No network: callers that only need to
     * know whether a token is in hand (Connect's status, the provider's cache
     * check) use this instead of paying for a mint.
     */
    @Synchronized
    fun cachedAccessToken(): String? {
        val token = cachedBearer ?: return null
        return token.takeIf { System.currentTimeMillis() < accessTokenExpiresAtMs - 30_000 }
    }

    /** Keeps a bearer another caller minted, so the next call needs no network. */
    @Synchronized
    fun remember(token: String, expiresAtMs: Long, clientId: String? = null) {
        cachedBearer = token
        val now = System.currentTimeMillis()
        accessTokenExpiresAtMs = if (expiresAtMs > now) expiresAtMs else now + DEFAULT_TOKEN_LIFETIME_MS
        clientId?.takeIf { it.isNotBlank() }?.let { cachedClientId = it }
    }

    /**
     * The current bearer token, or null when there is no cookie to mint one
     * from, [init] was never called, or the mint failed. Cached until shortly
     * before it expires so a skip through a queue doesn't pay for this per
     * track.
     */
    suspend fun accessToken(): String? {
        val cookie = AppSettings.spotifySpdcToken.value
        if (cookie.isBlank()) return null
        if (appContext == null) {
            Log.w(TAG, "SpotifyToken.init was never called")
            return null
        }

        val now = System.currentTimeMillis()
        cachedBearer?.let { if (now < accessTokenExpiresAtMs - 30_000) return it }

        val token = harvestMutex.withLock {
            val stillNow = System.currentTimeMillis()
            cachedBearer?.let { if (stillNow < accessTokenExpiresAtMs - 30_000) return@withLock it }

            // Fast path first — but only while the API has not told us it
            // does not believe the mint. Silent renew, not a login loop: a
            // failed mint (expired cookie, no network) backs off briefly
            // instead of minting for every track in the queue.
            if (!preferHarvest && stillNow - lastMintFailureAtMs >= MINT_FAILURE_BACKOFF_MS) {
                val minted = runCatching {
                    withContext(Dispatchers.IO) { SpotifyAuth.fetchAccessToken(cookie) }
                }.getOrNull()?.getOrNull()
                if (minted != null) {
                    lastMintFailureAtMs = 0L
                    remember(minted.accessToken, minted.accessTokenExpirationTimestampMs, minted.clientId)
                    Log.d(
                        TAG,
                        "token served by mint (fast path), good until " +
                            "${java.util.Date(accessTokenExpiresAtMs)}",
                    )
                    return@withLock minted.accessToken
                }
                lastMintFailureAtMs = System.currentTimeMillis()
                Log.w(TAG, "token mint failed; falling back to the web player harvest")
            } else if (preferHarvest) {
                Log.d(TAG, "mint skipped: the API refused the last bearer it minted, harvesting instead")
            } else {
                Log.d(TAG, "mint backing off after a failure; harvesting instead")
            }

            // Fallback: the web player mints one for itself and the hook below
            // reads it. Slower (a page load) and the reason the app used to
            // take seconds to open Connect, but it is a bearer api.spotify.com
            // believes, which is the whole point of having it here.
            if (stillNow - lastHarvestFailureAtMs < HARVEST_FAILURE_BACKOFF_MS) {
                Log.d(TAG, "harvest backing off after a failure")
                return@withLock null
            }
            val context = appContext
            if (context == null) {
                Log.w(TAG, "SpotifyToken.init was never called; no context for the harvest")
                return@withLock null
            }
            val harvested = withContext(Dispatchers.Main) { harvestViaWebView(context, cookie) }
            if (harvested == null) {
                lastHarvestFailureAtMs = System.currentTimeMillis()
                Log.w(TAG, "token harvest failed or timed out")
                return@withLock null
            }
            lastHarvestFailureAtMs = 0L
            captureRotatedCookie(cookie)
            remember(harvested.token, harvested.expiresAt, harvested.clientId)
            preferHarvest = false
            Log.d(
                TAG,
                "token served by web player harvest, good until " +
                    "${java.util.Date(accessTokenExpiresAtMs)}",
            )
            harvested.token
        }
        // A fresh bearer is the one thing Connect waits for; tell it now rather
        // than leaving the dealer to wait for a timer that never comes.
        if (token != null) {
            runCatching { com.music.wavr.data.spotify.connect.SpotifyConnect.onTokenAvailable() }
        }
        return token
    }

    /**
     * Called when a request made with a freshly minted bearer came back 401 —
     * the API saying it does not accept this token, not that it is being asked
     * too often. A genuine 429 must NOT come through here: switching to the
     * harvest on a rate limit only adds a page load to a wait that the 429
     * handling elsewhere is already backing off.
     */
    @Synchronized
    fun noteTokenRejected(reason: String) {
        if (preferHarvest) return
        preferHarvest = true
        lastMintFailureAtMs = System.currentTimeMillis()
        cachedBearer = null
        accessTokenExpiresAtMs = 0L
        cachedClientToken = null
        clientTokenExpiresAtMs = 0L
        Log.w(TAG, "bearer refused ($reason); switching to the web player harvest")
    }

    /**
     * Spotify rotates `sp_dc` from time to time. The harvest loads the real
     * player with the stored cookie, so a rotated value is sitting in the
     * WebView jar afterwards — keep it, or the stored copy ages out and the
     * listener is asked to sign in again for no reason.
     */
    private fun captureRotatedCookie(previous: String) {
        runCatching {
            val raw = CookieManager.getInstance().getCookie("https://open.spotify.com")
                ?: return
            val rotated = raw.split(";")
                .map { it.trim() }
                .firstOrNull { it.startsWith("sp_dc=") }
                ?.substringAfter("=")
                ?.takeIf { it.isNotBlank() && it != previous }
                ?: return
            Log.d(TAG, "spotify session cookie rotated; keeping the new one")
            AppSettings.setSpotifySpdcToken(rotated)
        }
    }

    /**
     * Loads open.spotify.com for real in an offscreen WebView with the
     * listener's cookie applied, and reads the token the page mints for
     * itself by hooking fetch/XHR before its own bundle runs.
     *
     * This is the path that predates the mint, kept because it is the one the
     * API always believes: the token is minted by Spotify's own page, with its
     * own signature and its own timing, rather than by us.
     */
    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun harvestViaWebView(context: Context, cookie: String): HarvestedToken? {
        val deferred = CompletableDeferred<HarvestedToken?>()

        val cookieManager = CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setCookie("https://open.spotify.com/", "sp_dc=$cookie; Domain=.spotify.com; Path=/; Secure")
            setCookie("https://accounts.spotify.com/", "sp_dc=$cookie; Domain=.spotify.com; Path=/; Secure")
            flush()
        }
        // The player caches its token in web storage and skips a fresh
        // /api/token request if a live one is already sitting there, leaving
        // the hook with nothing to see — wipe storage so every harvest forces
        // a real mint. Only Spotify's own player storage is cleared; wiping
        // every origin would sign the listener out of unrelated WebView
        // integrations.
        runCatching {
            val storage = WebStorage.getInstance()
            SPOTIFY_ORIGINS.forEach { storage.deleteOrigin(it) }
        }

        // Written by the WebView client on the UI thread, read by the bridge on
        // WebView's JavaBridge thread: an AtomicReference, so the origin check
        // never sees a stale URL.
        val pageUrl = java.util.concurrent.atomic.AtomicReference<String?>(null)
        var webView: WebView? = null
        return try {
            webView = WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.userAgentString = CANVAS_UA
                cookieManager.setAcceptThirdPartyCookies(this, true)
                addJavascriptInterface(TokenBridge(deferred) { pageUrl.get() }, BRIDGE_NAME)
                webChromeClient = QuietWebChromeClient()

                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean =
                        !isAllowedSpotifyWebUrl(url)

                    override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                        super.onPageStarted(view, url, favicon)
                        pageUrl.set(url)
                        view.evaluateJavascript(HOOK_SCRIPT, null)
                    }

                    override fun onPageFinished(view: WebView, url: String?) {
                        super.onPageFinished(view, url)
                        pageUrl.set(url)
                        // Re-assert in case the player navigated client-side
                        // after the onPageStarted injection ran.
                        view.evaluateJavascript(HOOK_SCRIPT, null)
                    }
                }
                loadUrl("https://open.spotify.com/")
            }

            withTimeoutOrNull(HARVEST_TIMEOUT_MS) { deferred.await() }
        } catch (e: Exception) {
            Log.w(TAG, "token harvest threw: ${e.message}")
            null
        } finally {
            runCatching {
                webView?.removeJavascriptInterface(BRIDGE_NAME)
                webView?.stopLoading()
                webView?.destroy()
            }
        }
    }

    /** Receives raw `/api/token` response bodies from the hooked page. */
    private class TokenBridge(
        private val deferred: CompletableDeferred<HarvestedToken?>,
        private val pageUrl: () -> String?,
    ) {
        @JavascriptInterface
        fun onTokenPayload(payload: String?) {
            if (payload.isNullOrBlank() || deferred.isCompleted) return
            // A page that navigated off Spotify must not be able to feed the
            // bridge a token, even if it can reach the injected interface.
            if (!isAllowedSpotifyWebUrl(pageUrl())) return
            runCatching {
                val root = json.parseToJsonElement(payload).jsonObject
                val token = root["accessToken"]?.jsonPrimitive?.contentOrNull
                val anonymous = root["isAnonymous"]?.jsonPrimitive?.contentOrNull
                    ?.toBooleanStrictOrNull() ?: false
                // The player also mints an anonymous token before the cookie
                // takes effect; that one can't read canvases, so keep waiting
                // for the logged-in one.
                if (token.isNullOrBlank() || anonymous) return
                val expiresAt = root["accessTokenExpirationTimestampMs"]?.jsonPrimitive?.contentOrNull
                    ?.toLongOrNull()?.takeIf { it > System.currentTimeMillis() }
                    ?: (System.currentTimeMillis() + DEFAULT_TOKEN_LIFETIME_MS)
                val clientId = root["clientId"]?.jsonPrimitive?.contentOrNull
                deferred.complete(HarvestedToken(token, expiresAt, clientId))
            }
        }
    }

    private val HOOK_SCRIPT = """
        (function () {
          if (window.__wavrTokenHook) return;
          window.__wavrTokenHook = true;
          var report = function (body) {
            try { $BRIDGE_NAME.onTokenPayload(body); } catch (e) {}
          };
          var isToken = function (u) {
            try { return String(u).indexOf('/api/token') !== -1; } catch (e) { return false; }
          };
          var origFetch = window.fetch;
          if (origFetch) {
            window.fetch = function (input, init) {
              var url = (input && input.url) ? input.url : input;
              var result = origFetch.apply(this, arguments);
              if (isToken(url)) {
                try {
                  result.then(function (res) {
                    res.clone().text().then(report).catch(function () {});
                  }).catch(function () {});
                } catch (e) {}
              }
              return result;
            };
          }
          var origOpen = XMLHttpRequest.prototype.open;
          XMLHttpRequest.prototype.open = function (method, url) {
            this.__wavrUrl = url;
            return origOpen.apply(this, arguments);
          };
          var origSend = XMLHttpRequest.prototype.send;
          XMLHttpRequest.prototype.send = function () {
            var xhr = this;
            try {
              xhr.addEventListener('load', function () {
                if (isToken(xhr.__wavrUrl)) {
                  try { report(xhr.responseText); } catch (e) {}
                }
              });
            } catch (e) {}
            return origSend.apply(this, arguments);
          };
        })();
    """.trimIndent()

    private data class HarvestedToken(val token: String, val expiresAt: Long, val clientId: String?)

    /**
     * The second header these endpoints have started demanding alongside the
     * bearer token — api.spotify.com and spclient both turn away a request
     * that only carries [accessToken] with a 429. Best-effort: a caller with
     * no client token just sends the bearer alone and takes whatever the
     * endpoint does with that. Requires [accessToken] to have already
     * succeeded once, since the client id it needs comes off that response.
     */
    @Synchronized
    fun clientToken(): String? {
        val now = System.currentTimeMillis()
        cachedClientToken?.let { if (now < clientTokenExpiresAtMs - 30_000) return it }

        val clientId = cachedClientId
        if (clientId == null) {
            Log.w(TAG, "no client id yet (access token not minted); skipping client token")
            return null
        }
        val session = session() ?: return null

        val payload = buildJsonObject {
            putJsonObject("client_data") {
                put("client_version", session.clientVersion)
                put("client_id", clientId)
                putJsonObject("js_sdk_data") {
                    put("device_brand", "unknown")
                    put("device_model", "unknown")
                    put("os", "android")
                    put("os_version", android.os.Build.VERSION.RELEASE.orEmpty())
                    put("device_id", session.deviceId)
                    put("device_type", "smartphone")
                }
            }
        }

        // The ByteArray overload, deliberately: the String overload of
        // toRequestBody rewrites a charset-less MediaType to
        // "application/json; charset=utf-8", and clienttoken 400s on that
        // exact header rather than the bare "application/json" the real web
        // player sends.
        val request = Request.Builder()
            .url("https://clienttoken.spotify.com/v1/clienttoken")
            .post(payload.toString().toByteArray(Charsets.UTF_8).toRequestBody("application/json".toMediaType()))
            .header("Accept", "application/json")
            .header("User-Agent", CANVAS_UA)
            .build()

        var lastCode = -1
        val body = runCatching {
            Http.client.newCall(request).execute().use { response ->
                lastCode = response.code
                if (response.isSuccessful) response.body?.string() else null
            }
        }.onFailure { Log.w(TAG, "client-token request threw: ${it.message}") }.getOrNull()
        if (body == null) {
            Log.w(TAG, "client-token request failed, http $lastCode")
            return null
        }

        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
        if (root == null) {
            Log.w(TAG, "client-token response wasn't JSON")
            return null
        }
        val responseType = root["response_type"]?.jsonPrimitive?.contentOrNull
        if (responseType != "RESPONSE_GRANTED_TOKEN_RESPONSE") {
            Log.w(TAG, "client-token request rejected: $responseType")
            return null
        }
        val granted = root["granted_token"]?.jsonObject
        val token = granted?.get("token")?.jsonPrimitive?.contentOrNull
        if (token == null) {
            Log.w(TAG, "client-token response had no granted_token.token")
            return null
        }
        val ttlSeconds = granted["expires_after_seconds"]?.jsonPrimitive?.contentOrNull
            ?.toLongOrNull() ?: 3600L

        cachedClientToken = token
        clientTokenExpiresAtMs = now + ttlSeconds * 1000
        Log.d(TAG, "minted client token, good for ${ttlSeconds}s")
        return token
    }

    /**
     * [SessionInfo.clientVersion] and [SessionInfo.deviceId] both come off the
     * plain, unauthenticated web player page — the client version from a JSON
     * blob it embeds for itself, the device id from the `sp_t` cookie it hands
     * out to every visitor. Fetched once and held for the process: neither
     * changes inside a session.
     */
    private fun session(): SessionInfo? {
        cachedSession?.let { return it }

        val request = Request.Builder()
            .url("https://open.spotify.com")
            .header("User-Agent", CANVAS_UA)
            .build()
        val (html, deviceId) = runCatching {
            Http.client.newCall(request).execute().use { response ->
                val body = response.body?.string()
                val spT = response.headers("Set-Cookie").firstNotNullOfOrNull { header ->
                    Regex("""sp_t=([^;]+)""").find(header)?.groupValues?.get(1)
                }
                body to spT
            }
        }.getOrNull() ?: (null to null)
        if (html == null) {
            Log.w(TAG, "couldn't load the web player page for session info")
            return null
        }

        val configB64 = Regex("""<script id="appServerConfig" type="text/plain">([^<]+)</script>""")
            .find(html)?.groupValues?.get(1)
        if (configB64 == null) {
            Log.w(TAG, "web player page had no appServerConfig block")
            return null
        }
        val clientVersion = runCatching {
            val configJson = String(Base64.getDecoder().decode(configB64), Charsets.UTF_8)
            json.parseToJsonElement(configJson).jsonObject["clientVersion"]?.jsonPrimitive?.contentOrNull
        }.getOrNull()
        if (clientVersion == null) {
            Log.w(TAG, "appServerConfig had no clientVersion")
            return null
        }

        val session = SessionInfo(clientVersion, deviceId ?: java.util.UUID.randomUUID().toString())
        cachedSession = session
        return session
    }
}
