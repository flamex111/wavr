package com.music.wavr.data.discord

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent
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
    @Volatile private var pending: JsonObject? = null
    @Volatile private var reconnectAttempt = 0
    @Volatile private var appContext: Context? = null
    private val assetCache = mutableMapOf<String, String>()

    fun isLoggedIn(context: Context): Boolean =
        prefs(context).getString("access_token", null) != null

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
        io.execute {
            sendPresence(null)
            socket?.close(1000, "logout")
            socket = null
            ready = false
            sessionId = null
            lastSentKey = null
        }
    }

    /** Exchanges the callback code for tokens. Called off the main thread. */
    fun handleCallback(context: Context, uri: Uri): Boolean {
        val code = uri.getQueryParameter("code") ?: return false
        val state = uri.getQueryParameter("state")
        val savedState = prefs(context).getString("pkce_state", null)
        if (state == null || state != savedState) return false
        val verifier = prefs(context).getString("pkce_verifier", null) ?: return false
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

    private fun exchangeToken(context: Context, body: FormBody): Boolean = runCatching {
        http.newCall(
            Request.Builder().url("https://discord.com/api/v10/oauth2/token").post(body).build(),
        ).execute().use { response ->
            if (!response.isSuccessful) {
                TrackLog.w("wavr", "Discord login token exchange refused: HTTP ${response.code}")
                return false
            }
            val json = Json.parseToJsonElement(response.body.string()).jsonObject
            val access = json["access_token"]?.jsonPrimitive?.content ?: return false
            val scope = json["scope"]?.jsonPrimitive?.content.orEmpty()
            if ("sdk.social_layer_presence" !in scope) {
                TrackLog.w("wavr", "Discord login came back without the presence scope")
                return false
            }
            val expiresIn = json["expires_in"]?.jsonPrimitive?.longOrNull ?: 604_800L
            prefs(context).edit()
                .putString("access_token", access)
                .putString("refresh_token", json["refresh_token"]?.jsonPrimitive?.content)
                .putLong("expires_at", System.currentTimeMillis() + expiresIn * 1000L)
                .remove("pkce_verifier")
                .remove("pkce_state")
                .apply()
            true
        }
    }.getOrElse {
        TrackLog.w("wavr", "Discord login token exchange failed: ${it.message}")
        false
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
        io.execute {
            pending = activity
            ensureConnected()
            flushPending()
        }
        return true
    }

    fun clear(context: Context) {
        if (!isLoggedIn(context)) return
        appContext = context.applicationContext
        io.execute {
            pending = null
            lastSentKey = null
            if (ready) sendPresence(null)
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
        socket = http.newWebSocket(
            Request.Builder().url(url).build(),
            Listener(context, token),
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
            io.schedule({ flushPending() }, wait, TimeUnit.MILLISECONDS)
            return
        }
        pending = null
        lastSentKey = key
        lastSentAt = System.currentTimeMillis()
        sendPresence(resolveAssets(activity))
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
    private fun resolveAssets(activity: JsonObject): JsonObject {
        val context = appContext ?: return activity
        val assets = activity["assets"]?.jsonObject ?: return activity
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
        val resolved = buildJsonObject {
            assets.forEach { (k, v) ->
                val raw = v.jsonPrimitive.content
                put(k, assetCache[raw] ?: raw)
            }
        }
        return buildJsonObject {
            activity.forEach { (k, v) -> if (k == "assets") put(k, resolved) else put(k, v) }
        }
    }

    private class Listener(
        private val context: Context,
        private val token: String,
    ) : WebSocketListener() {
        override fun onMessage(webSocket: WebSocket, text: String) {
            val frame = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return
            val op = frame["op"]?.jsonPrimitive?.content?.toIntOrNull() ?: return
            frame["s"]?.jsonPrimitive?.longOrNull?.let { lastSeq = it }
            val d = frame["d"]?.jsonObject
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
                    sessionId = null
                    lastSeq = null
                    webSocket.close(4000, "invalid session")
                }
            }
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            onGone(code)
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            onGone(response?.code ?: -1)
        }

        private fun onGone(code: Int) {
            ready = false
            socket = null
            TrackLog.w("wavr", "Discord gateway closed: $code")
            if (code == 4004) {
                // Token refused: one refresh, then the listener must log in again.
                io.execute {
                    if (refreshToken(context)) scheduleReconnect() else {
                        prefs(context).edit().remove("access_token").apply()
                    }
                }
                return
            }
            if (code in listOf(4001, 4002, 4010, 4011, 4012, 4013, 4014)) return
            scheduleReconnect()
        }

        private fun scheduleReconnect() {
            if (!isLoggedIn(context)) return
            val delay = if (reconnectAttempt >= 8) 128L
                else (1L shl reconnectAttempt.coerceAtMost(7))
            reconnectAttempt++
            io.schedule({ ensureConnected() }, delay, TimeUnit.SECONDS)
        }

        private fun scheduleHeartbeat(webSocket: WebSocket) {
            io.schedule({
                if (socket === webSocket) {
                    webSocket.send(buildJsonObject {
                        put("op", 1)
                        if (lastSeq != null) put("d", lastSeq) else put("d", kotlinx.serialization.json.JsonNull)
                    }.toString())
                    scheduleHeartbeat(webSocket)
                }
            }, (heartbeatMs * 0.9).toLong(), TimeUnit.MILLISECONDS)
        }
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun randomToken(bytes: Int): String {
        val raw = ByteArray(bytes)
        SecureRandom().nextBytes(raw)
        return Base64.encodeToString(
            raw, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
        )
    }
}
