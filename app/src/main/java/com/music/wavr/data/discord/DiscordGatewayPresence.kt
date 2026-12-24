package com.music.wavr.data.discord

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent
import com.music.wavr.auth.EncryptedPrefs
import com.music.wavr.data.TrackLog
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.add
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/**
 * Discord presence the Metrolist way (thank you to Metrolist for the
 * reference): OAuth2 with PKCE and the Social SDK presence scope, then a
 * Gateway v10 socket identified with the OAuth Bearer token. No Discord app
 * needs to be running on the phone; the listener signs in once in wavr.
 *
 * This sits beside the local IPC route, it does not replace it: when no
 * account is connected here, [DiscordRPC] keeps handing the card to the
 * Discord app on the phone exactly as before.
 *
 * Portal requirement: the wavr Discord application must have the Social
 * Layer presence scope enabled and `wavr-auth://discord/callback`
 * registered as a redirect URI, or Discord refuses the login. That switch
 * lives in the developer portal, not in code.
 */
object DiscordGatewayPresence {
    const val REDIRECT_URI = "wavr-auth://discord/callback"
    private const val SCOPES = "openid sdk.social_layer_presence"
    private const val PREFS = "wavr_discord_gateway"
    private const val MIN_SEND_GAP_MS = 5_000L

    private val http = OkHttpClient.Builder()
        .pingInterval(30, TimeUnit.SECONDS)
        .build()
    private val io: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "wavr-discord-gateway").apply { isDaemon = true }
    }

    @Volatile private var socket: WebSocket? = null
    @Volatile private var ready = false
    @Volatile private var heartbeatMs = 41_250L
    @Volatile private var lastSeq: Long? = null
    @Volatile private var sessionId: String? = null
    @Volatile private var resumeUrl: String? = null
    @Volatile private var lastSentAt = 0L
    @Volatile private var lastSentKey: String? = null

    /**
     * Bumped on every publish and clear. A scheduled clear captures the
     * sequence at clear time and only fires if nothing newer was published
     * meanwhile — the old code let a previous track's clear erase the new
     * track's card seconds after it was pushed (1.11.89 Alfaaz log).
     */
    @Volatile private var presenceSeq: Long = 0
    @Volatile private var pending: JsonObject? = null
    @Volatile private var reconnectAttempt = 0
    @Volatile private var appContext: Context? = null
    /** Bumped on every new socket and on logout, so a stale listener from
     *  an old session can never resurrect state or schedule reconnects. */
    @Volatile private var generation = 0
    @Volatile private var heartbeatAckPending = false
    @Volatile private var heartbeatSentAt = 0L
    @Volatile private var nextReconnectDelayMs: Long? = null
    @Volatile private var flushScheduled = false
    @Volatile private var assetRetryKey: String? = null
    @Volatile private var assetRetryCount = 0
    /** Bounded: artwork urls are per-track and would otherwise grow forever. */
    private val assetCache = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>) =
            size > 128
    }

    private val _loggedIn = MutableStateFlow<Boolean?>(null)
    val loggedIn: StateFlow<Boolean?> = _loggedIn.asStateFlow()
    private val _username = MutableStateFlow<String?>(null)
    val username: StateFlow<String?> = _username.asStateFlow()
    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    fun isLoggedIn(context: Context): Boolean =
        prefs(context).getString("access_token", null) != null

    /** Publishes the stored account state for the settings screen. */
    fun refreshState(context: Context) {
        _loggedIn.value = isLoggedIn(context)
        _username.value = prefs(context).getString("username", null)
    }

    fun status(context: Context): String = when {
        !isLoggedIn(context) -> "not connected"
        ready -> "gateway connected"
        socket != null -> "gateway connecting"
        else -> "connected, gateway idle"
    }

    /**
     * Opens Discord's authorize page the Metrolist way: inside the Discord
     * app itself first (its `discord://action/...` deep link), so the
     * listener authorizes there and Discord redirects straight back to
     * [DiscordAuthActivity] — the login never leaves for a browser tab.
     * Only when no Discord app answers does it fall back to an in-app
     * Custom Tab, and only then to the plain browser.
     */
    fun startLogin(context: Context) {
        val verifier = randomToken(48)
        val state = randomToken(16)
        prefs(context).edit()
            .putString("pkce_verifier", verifier)
            .putString("pkce_state", state)
            .apply()
        val challenge = Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
        )
        val url = Uri.parse("https://discord.com/oauth2/authorize").buildUpon()
            .appendQueryParameter("client_id", DiscordApplication.ID)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("scope", SCOPES)
            .appendQueryParameter("state", state)
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .build()
        openAuthorize(context, url)
    }

    private fun openAuthorize(context: Context, url: Uri) {
        // Metrolist's Android opener, copied: rewrite the authorize URL to
        // the Discord app's own action scheme so authorization happens in
        // the Discord app, which then redirects to wavr-auth://discord/callback.
        val actionUri = url.toString()
            .replace("https://discord.com", "discord://action")
            .let { Uri.parse(it) }
        try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, actionUri)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return
        } catch (_: ActivityNotFoundException) {
            // No Discord app on the phone: stay in-app with a Custom Tab.
        }
        val customTabsPackage = CustomTabsClient.getPackageName(context, null)
        if (customTabsPackage != null) {
            val launched = runCatching {
                CustomTabsIntent.Builder().build().launchUrl(context, url)
            }.isSuccess
            if (launched) return
        }
        context.startActivity(
            Intent(Intent.ACTION_VIEW, url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    fun logout(context: Context) {
        prefs(context).edit().clear().apply()
        _loggedIn.value = false
        _username.value = null
        _lastError.value = null
        generation++
        io.execute {
            sendPresence(null)
            lastSentAt = System.currentTimeMillis()
            socket?.close(1000, "logout")
            socket = null
            ready = false
            sessionId = null
            resumeUrl = null
            lastSeq = null
            pending = null
            lastSentKey = null
        }
    }

    /** Exchanges the callback code for tokens. Called off the main thread. */
    fun handleCallback(context: Context, uri: Uri): Boolean {
        if (uri.scheme != "wavr-auth" || uri.host != "discord" || uri.path != "/callback") {
            return false
        }
        // The pending PKCE pair is single-use: clear it before anything
        // else so a replayed callback can never exchange twice.
        val savedState = prefs(context).getString("pkce_state", null)
        val verifier = prefs(context).getString("pkce_verifier", null)
        prefs(context).edit().remove("pkce_verifier").remove("pkce_state").apply()
        uri.getQueryParameter("error")?.let { error ->
            _lastError.value = if (error == "access_denied") {
                "Discord login was cancelled"
            } else {
                "Discord login was refused ($error)"
            }
            return false
        }
        val code = uri.getQueryParameter("code") ?: return false
        val state = uri.getQueryParameter("state")
        if (state == null || state != savedState || verifier == null) {
            _lastError.value = "Discord login did not match this request; try again"
            return false
        }
        return exchangeToken(
            context,
            FormBody.Builder()
                .add("client_id", DiscordApplication.ID)
                .add("grant_type", "authorization_code")
                .add("code", code)
                .add("redirect_uri", REDIRECT_URI)
                .add("code_verifier", verifier)
                .build(),
        )
    }

    private fun refreshToken(context: Context): Boolean {
        val refresh = prefs(context).getString("refresh_token", null) ?: return false
        return exchangeToken(
            context,
            FormBody.Builder()
                .add("client_id", DiscordApplication.ID)
                .add("grant_type", "refresh_token")
                .add("refresh_token", refresh)
                .build(),
        )
    }

    private fun exchangeToken(context: Context, body: FormBody): Boolean {
        // One retry on a rate limit or a Discord 5xx, honouring
        // retry_after; an invalid_grant means the stored login is dead
        // and must not be retried or kept.
        repeat(2) { attempt ->
            val outcome = runCatching {
                http.newCall(
                    Request.Builder().url("https://discord.com/api/v10/oauth2/token")
                        .post(body).build(),
                ).execute().use { response ->
                    val text = response.body.string()
                    when {
                        response.isSuccessful -> storeTokens(context, text)
                        response.code == 429 || response.code >= 500 -> {
                            val waitMs = retryAfterMs(response, text)
                            TrackLog.w(
                                "wavr",
                                "Discord token exchange HTTP ${response.code}; " +
                                    "retry in ${waitMs}ms",
                            )
                            if (attempt == 0) Thread.sleep(waitMs)
                            RETRY
                        }
                        else -> {
                            val error = runCatching {
                                Json.parseToJsonElement(text).jsonObject["error"]
                                    ?.jsonPrimitive?.content
                            }.getOrNull()
                            TrackLog.w(
                                "wavr",
                                "Discord login token exchange refused: " +
                                    "HTTP ${response.code} $error",
                            )
                            if (error == "invalid_grant") {
                                prefs(context).edit()
                                    .remove("access_token").remove("refresh_token")
                                    .remove("username").apply()
                                _loggedIn.value = false
                                _username.value = null
                                _lastError.value =
                                    "Discord login expired; connect again"
                            } else {
                                _lastError.value =
                                    "Discord login was refused (HTTP ${response.code})"
                            }
                            false
                        }
                    }
                }
            }.getOrElse {
                TrackLog.w("wavr", "Discord login token exchange failed: ${it.message}")
                _lastError.value = "Discord login could not reach Discord"
                false
            }
            if (outcome != RETRY) return outcome as Boolean
        }
        return false
    }

    private val RETRY = Any()

    private fun retryAfterMs(response: Response, body: String): Long {
        val fromBody = runCatching {
            Json.parseToJsonElement(body).jsonObject["retry_after"]
                ?.jsonPrimitive?.doubleOrNull
        }.getOrNull()
        val seconds = fromBody
            ?: response.header("Retry-After")?.toDoubleOrNull()
            ?: 1.0
        return (seconds * 1000).toLong().coerceIn(250L, 10_000L)
    }

    private fun storeTokens(context: Context, text: String): Boolean {
        val json = Json.parseToJsonElement(text).jsonObject
        val access = json["access_token"]?.jsonPrimitive?.content ?: return false
        if (!json["token_type"]?.jsonPrimitive?.content.equals("Bearer", ignoreCase = true)) {
            TrackLog.w("wavr", "Discord login came back with a non-Bearer token")
            return false
        }
        val scopes = json["scope"]?.jsonPrimitive?.content.orEmpty()
            .split(' ').filter { it.isNotEmpty() }.toSet()
        if (!scopes.containsAll(SCOPES.split(' '))) {
            TrackLog.w("wavr", "Discord login came back without the presence scope")
            _lastError.value = "Discord login did not grant presence access"
            return false
        }
        val expiresIn = json["expires_in"]?.jsonPrimitive?.longOrNull ?: 604_800L
        val edit = prefs(context).edit()
            .putString("access_token", access)
            .putLong("expires_at", System.currentTimeMillis() + expiresIn * 1000L)
        // Discord does not always rotate the refresh token; only replace
        // it when a new one actually arrives, never overwrite with null.
        json["refresh_token"]?.jsonPrimitive?.content?.let {
            edit.putString("refresh_token", it)
        }
        edit.apply()
        _loggedIn.value = true
        _lastError.value = null
        fetchCurrentUser(context, access)
        return true
    }

    /** Names the connected account on the settings screen. Best effort. */
    private fun fetchCurrentUser(context: Context, access: String) {
        runCatching {
            http.newCall(
                Request.Builder().url("https://discord.com/api/v10/users/@me")
                    .header("Authorization", "Bearer $access").build(),
            ).execute().use { response ->
                if (!response.isSuccessful) return@use
                val json = Json.parseToJsonElement(response.body.string()).jsonObject
                val name = json["global_name"]?.jsonPrimitive?.content
                    ?: json["username"]?.jsonPrimitive?.content
                if (name != null) {
                    prefs(context).edit().putString("username", name).apply()
                    _username.value = name
                }
            }
        }
    }

    /**
     * Publishes [activity] (gateway shape: ms timestamps, label buttons plus
     * metadata urls, raw https asset urls). Latest wins, at most one send
     * every five seconds, identical cards are not re-sent. Returns false when
     * no account is connected so the caller can use the IPC route instead.
     */
    fun publish(context: Context, activity: JsonObject): Boolean {
        if (!isLoggedIn(context)) return false
        appContext = context.applicationContext
        // Only claim the card when the gateway is actually up. While it
        // is connecting or down the card is still queued here, but the
        // caller also sends it over IPC so it never silently vanishes;
        // the gateway re-send of the same card is harmless.
        val gatewayUp = ready
        io.execute {
            pending = activity
            presenceSeq++
            ensureConnected()
            flushPending()
        }
        return gatewayUp
    }

    fun clear(context: Context) {
        if (!isLoggedIn(context)) return
        appContext = context.applicationContext
        io.execute {
            pending = null
            lastSentKey = null
            val seq = ++presenceSeq
            if (!ready) return@execute
            // Respect the same send gap as a card, or Discord's rate
            // limit can drop the next card after a clear. The scheduled
            // clear only fires if no newer publish landed meanwhile
            // (sequence unchanged) — a new track's card must never be
            // erased by the previous track's clear (1.11.89 Alfaaz log).
            val wait = MIN_SEND_GAP_MS - (System.currentTimeMillis() - lastSentAt)
            if (wait > 0) {
                io.schedule({
                    if (ready && pending == null && presenceSeq == seq) {
                        lastSentAt = System.currentTimeMillis()
                        TrackLog.d("Wavr", "Discord gateway presence cleared")
                        sendPresence(null)
                    }
                }, wait, TimeUnit.MILLISECONDS)
            } else if (presenceSeq == seq) {
                lastSentAt = System.currentTimeMillis()
                TrackLog.d("Wavr", "Discord gateway presence cleared")
                sendPresence(null)
            }
        }
    }

    private fun ensureConnected() {
        if (socket != null) return
        val context = appContext ?: return
        val expiresAt = prefs(context).getLong("expires_at", 0L)
        if (expiresAt in 1..(System.currentTimeMillis() + 3_600_000L)) {
            if (!refreshToken(context)) {
                TrackLog.w("wavr", "Discord token refresh failed; gateway not started")
                return
            }
        }
        val token = prefs(context).getString("access_token", null) ?: return
        val url = resumeUrl ?: "wss://gateway.discord.gg/?v=10&encoding=json"
        heartbeatAckPending = false
        socket = http.newWebSocket(
            Request.Builder().url(url).build(),
            Listener(context, token, ++generation),
        )
    }

    private fun flushPending() {
        val activity = pending ?: return
        if (!ready) return
        val key = activity.toString().replace(Regex("\"(start|end)\":\\d+"), "\"$1\":0")
        if (key == lastSentKey) {
            pending = null
            return
        }
        val wait = MIN_SEND_GAP_MS - (System.currentTimeMillis() - lastSentAt)
        if (wait > 0) {
            if (!flushScheduled) {
                flushScheduled = true
                io.schedule({
                    flushScheduled = false
                    flushPending()
                }, wait, TimeUnit.MILLISECONDS)
            }
            return
        }
        pending = null
        lastSentKey = key
        lastSentAt = System.currentTimeMillis()
        TrackLog.d("Wavr", "Discord gateway presence flushed")
        val (resolved, unresolved) = resolveAssets(activity)
        sendPresence(resolved)
        if (unresolved) {
            // Artwork could not be registered yet; the card went out
            // without a blank sleeve. Re-send the same card once the
            // asset resolves, at most twice per card.
            if (assetRetryKey != key) {
                assetRetryKey = key
                assetRetryCount = 0
            }
            if (assetRetryCount < 2) {
                assetRetryCount++
                io.schedule({
                    if (lastSentKey == key && pending == null) {
                        lastSentKey = null
                        pending = activity
                        flushPending()
                    }
                }, 15, TimeUnit.SECONDS)
            }
        }
    }

    private fun sendPresence(activity: JsonObject?) {
        val frame = buildJsonObject {
            put("op", 3)
            put("d", buildJsonObject {
                put("since", 0)
                putJsonArray("activities") { activity?.let { add(it) } }
                put("status", "online")
                put("afk", false)
            })
        }
        socket?.send(frame.toString())
    }

    /** Raw https artwork must become mp:external/... before Discord draws it. */
    private fun resolveAssets(activity: JsonObject): Pair<JsonObject, Boolean> {
        val context = appContext ?: return activity to false
        val assets = activity["assets"]?.jsonObject ?: return activity to false
        val urls = listOf("large_image", "small_image")
            .mapNotNull { assets[it]?.jsonPrimitive?.content }
            .filter { it.startsWith("https://") && it !in assetCache }
        if (urls.isNotEmpty()) {
            runCatching {
                val token = prefs(context).getString("access_token", null) ?: return@runCatching
                val body = buildJsonObject {
                    putJsonArray("urls") { urls.forEach { add(it) } }
                }.toString().toRequestBody("application/json".toMediaType())
                http.newCall(
                    Request.Builder()
                        .url("https://discord.com/api/v10/applications/${DiscordApplication.ID}/external-assets")
                        .header("Authorization", "Bearer $token")
                        .post(body)
                        .build(),
                ).execute().use { response ->
                    if (!response.isSuccessful) return@use
                    val arr = Json.parseToJsonElement(response.body.string())
                    val items = (arr as? kotlinx.serialization.json.JsonArray) ?: return@use
                    items.forEach { item ->
                        val obj = item.jsonObject
                        val url = obj["url"]?.jsonPrimitive?.content
                        val path = obj["external_asset_path"]?.jsonPrimitive?.content
                        if (url != null && path != null) assetCache[url] = "mp:$path"
                    }
                }
            }
        }
        var unresolved = false
        val resolved = buildJsonObject {
            assets.forEach { (k, v) ->
                val raw = v.jsonPrimitive.content
                val mapped = assetCache[raw]
                when {
                    mapped != null -> put(k, mapped)
                    // A raw https url in assets draws nothing on Discord;
                    // leave the image out until it is registered.
                    (k == "large_image" || k == "small_image") &&
                        raw.startsWith("https://") -> unresolved = true
                    else -> put(k, raw)
                }
            }
        }
        val out = buildJsonObject {
            activity.forEach { (k, v) -> if (k == "assets") put(k, resolved) else put(k, v) }
        }
        return out to unresolved
    }

    private class Listener(
        private val context: Context,
        private val token: String,
        private val gen: Int,
    ) : WebSocketListener() {
        override fun onMessage(webSocket: WebSocket, text: String) {
            if (gen != generation) return
            val frame = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return
            val op = frame["op"]?.jsonPrimitive?.content?.toIntOrNull() ?: return
            frame["s"]?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.longOrNull }
                ?.let { lastSeq = it }
            // d is an object only for dispatch/hello; for op 7/9/11 it is
            // a primitive or null, and .jsonObject would throw and kill
            // the socket on the first heartbeat ACK.
            val d = frame["d"] as? JsonObject
            when (op) {
                10 -> {
                    heartbeatMs = d?.get("heartbeat_interval")?.jsonPrimitive?.longOrNull ?: heartbeatMs
                    scheduleHeartbeat(webSocket)
                    if (sessionId != null && lastSeq != null) {
                        webSocket.send(buildJsonObject {
                            put("op", 6)
                            put("d", buildJsonObject {
                                put("token", "Bearer $token")
                                put("session_id", sessionId)
                                put("seq", lastSeq)
                            })
                        }.toString())
                    } else {
                        webSocket.send(buildJsonObject {
                            put("op", 2)
                            put("d", buildJsonObject {
                                put("token", "Bearer $token")
                                put("intents", 0)
                                put("properties", buildJsonObject {
                                    put("os", "Android")
                                    put("browser", "wavr")
                                    put("device", "wavr")
                                })
                                put("compress", false)
                            })
                        }.toString())
                    }
                }
                0 -> {
                    when (frame["t"]?.jsonPrimitive?.content) {
                        "READY" -> {
                            sessionId = d?.get("session_id")?.jsonPrimitive?.content
                            resumeUrl = d?.get("resume_gateway_url")?.jsonPrimitive?.content
                                ?.takeIf { it.startsWith("wss://gateway") }
                                ?.let { "$it/?v=10&encoding=json" }
                            ready = true
                            reconnectAttempt = 0
                            io.execute { flushPending() }
                        }
                        "RESUMED" -> {
                            ready = true
                            reconnectAttempt = 0
                            io.execute { flushPending() }
                        }
                    }
                }
                7 -> webSocket.close(4000, "reconnect requested")
                9 -> {
                    // Invalid session: Discord asks for a 1-5s wait, and
                    // only a resumable session may keep its id/sequence.
                    val resumable = frame["d"]?.jsonPrimitive?.booleanOrNull ?: false
                    if (!resumable) {
                        sessionId = null
                        lastSeq = null
                        resumeUrl = null
                    }
                    nextReconnectDelayMs = (1_000L..5_000L).random()
                    webSocket.close(4000, "invalid session")
                }
                11 -> heartbeatAckPending = false
            }
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            onGone(code)
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            onGone(response?.code ?: -1)
        }

        private fun onGone(code: Int) {
            if (gen != generation) return
            ready = false
            socket = null
            heartbeatAckPending = false
            TrackLog.w("wavr", "Discord gateway closed: $code")
            if (code == 4004) {
                // Token refused: forget the old session (a new token must
                // never resume it), one refresh, then log in again.
                sessionId = null
                lastSeq = null
                resumeUrl = null
                io.execute {
                    if (refreshToken(context)) scheduleReconnect() else {
                        prefs(context).edit().remove("access_token").apply()
                        _loggedIn.value = false
                        _lastError.value = "Discord login expired; connect again"
                    }
                }
                return
            }
            if (code in listOf(4001, 4002, 4010, 4011, 4012, 4013, 4014)) return
            scheduleReconnect()
        }

        private fun scheduleReconnect() {
            if (!isLoggedIn(context)) return
            val forced = nextReconnectDelayMs
            nextReconnectDelayMs = null
            val delayMs = forced ?: run {
                val delay = if (reconnectAttempt >= 8) 128L
                    else (1L shl reconnectAttempt.coerceAtMost(7))
                reconnectAttempt++
                delay * 1000L
            }
            val scheduledGen = generation
            io.schedule(
                { if (scheduledGen == generation) ensureConnected() },
                delayMs, TimeUnit.MILLISECONDS,
            )
        }

        private fun scheduleHeartbeat(webSocket: WebSocket) {
            io.schedule({
                if (socket === webSocket && gen == generation) {
                    // No ACK for the last heartbeat within a full
                    // interval: the socket is a zombie, reconnect.
                    if (heartbeatAckPending &&
                        System.currentTimeMillis() - heartbeatSentAt > heartbeatMs
                    ) {
                        TrackLog.w("wavr", "Discord gateway heartbeat unanswered; reconnecting")
                        webSocket.close(4000, "heartbeat timeout")
                        return@schedule
                    }
                    heartbeatAckPending = true
                    heartbeatSentAt = System.currentTimeMillis()
                    webSocket.send(buildJsonObject {
                        put("op", 1)
                        if (lastSeq != null) put("d", lastSeq) else put("d", kotlinx.serialization.json.JsonNull)
                    }.toString())
                    scheduleHeartbeat(webSocket)
                }
            }, (heartbeatMs * 0.9).toLong(), TimeUnit.MILLISECONDS)
        }
    }

    /**
     * Tokens live in the Keystore-encrypted store; EncryptedPrefs moves
     * anything the old plain file held into it and deletes the plain
     * copy, so an existing login survives the upgrade.
     */
    private fun prefs(context: Context) =
        EncryptedPrefs.open(context, "wavr_discord_gateway_enc", PREFS)

    private fun randomToken(bytes: Int): String {
        val raw = ByteArray(bytes)
        SecureRandom().nextBytes(raw)
        return Base64.encodeToString(
            raw, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
        )
    }
}
