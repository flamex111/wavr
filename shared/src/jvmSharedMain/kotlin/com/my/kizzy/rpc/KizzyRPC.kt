/*
 *
 *  ******************************************************************
 *  *  * Copyright (C) 2022
 *  *  * KizzyRPC.kt is part of Kizzy
 *  *  *  and can not be copied and/or distributed without the express
 *  *  * permission of yzziK(Vaibhav)
 *  *  *****************************************************************
 *
 *
 */

package com.my.kizzy.rpc

import com.my.kizzy.gateway.DiscordWebSocket
import com.my.kizzy.gateway.entities.presence.Activity
import com.my.kizzy.gateway.entities.presence.Assets
import com.my.kizzy.gateway.entities.presence.Metadata
import com.my.kizzy.gateway.entities.presence.Presence
import com.my.kizzy.gateway.entities.presence.Timestamps
import com.music.wavr.data.Http
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Modified by Zion Huang
 */
open class KizzyRPC(
    private val token: String,
    os: String = "Android",
    browser: String = "Discord Android",
    device: String = "Generic Android Device",
    private val userAgent: String = "Discord-Android/314013;RNA",
    private val superPropertiesBase64: String? = null,
) {
    private val discordWebSocket = DiscordWebSocket(token, os, browser, device)
    // The OkHttp-backed engine, as upstream had it: the external-image mirror
    // (fetchExternalAsset) goes through the app's own transport client, so a
    // missing or misconfigured default engine cannot silently cost the card
    // its artwork.
    //
    // A solo client, not the shared one. Ktor's OkHttp engine shuts down the
    // dispatcher and evicts the connection pool of every client it was built
    // on when its HttpClient closes, and closeRPC() closes this one. Built on
    // the shared transport that killed playback for the rest of the process:
    // media3 enqueues its range fetches, and every one of them failed with
    // "executor rejected" from the first Discord teardown on. See
    // [Http.soloClient].
    private val discordApiClient = HttpClient(OkHttp) {
        engine { preconfigured = Http.soloClient() }
    }

    fun closeRPC() {
        discordWebSocket.close()
        discordApiClient.close()
    }

    fun isRpcRunning(): Boolean {
        return discordWebSocket.isWebSocketConnected()
    }

    /** True when the gateway instance is spent and must be replaced. */
    fun isClosed(): Boolean = discordWebSocket.isClosed()

    /** Why the socket is or is not up, for the presence log line. */
    fun gatewayOutcome(): String = discordWebSocket.lastGatewayOutcome()

    /**
     * Tells the gateway that conditions have changed and it is worth trying
     * again now — a network coming back, typically.
     *
     * Connects if nothing is connected, and cuts short a reconnect backoff that
     * has climbed while there was no network to reconnect over.
     */
    fun wakeUp() {
        discordWebSocket.connect()
        discordWebSocket.retryNow()
    }

    /**
     * Clears the card by publishing a presence with no activities.
     *
     * Routed through the socket's own clear rather than sent as a plain presence
     * so that it becomes the payload a later reconnect replays: otherwise the
     * last *song* stays queued, and a socket that dropped while paused comes
     * back advertising a track that stopped minutes ago.
     */
    open suspend fun close() {
        discordWebSocket.clearActivity()
    }

    suspend fun setActivity(
        name: String,
        state: String?,
        stateUrl: String? = null,
        details: String?,
        detailsUrl: String? = null,
        largeImage: RpcImage?,
        smallImage: RpcImage?,
        largeText: String? = null,
        smallText: String? = null,
        buttons: List<Pair<String, String>>? = null,
        startTime: Long? = null,
        endTime: Long? = null,
        type: Type = Type.LISTENING,
        statusDisplayType: StatusDisplayType = StatusDisplayType.NAME,
        streamUrl: String? = null,
        applicationId: String? = null,
        status: String? = "online",
        since: Long? = null,
    ) {
        // Kicked off before the artwork is mirrored below, so a handshake the
        // push is going to need anyway overlaps the round trip to Discord's CDN
        // instead of queueing behind it. A no-op when a session is already up.
        discordWebSocket.connect()
        discordWebSocket.retryNow()

        val resolveExternal: suspend (String) -> String? = { image ->
            if (applicationId.isNullOrBlank()) {
                null
            } else {
                // Bounded. Mirroring the sleeve to Discord's CDN held the whole
                // activity back - a device log showed "presence sending" and
                // then "presence sent" 42 seconds later, with no card on the
                // profile in between. Eight seconds is long enough for a cold
                // mirror to finish on mobile data, and a mirror that still misses
                // now sends a card with no artwork instead of a raw URL key
                // Discord refuses.
                withTimeoutOrNull(MIRROR_BUDGET_MS) {
                    fetchExternalAsset(
                        client = discordApiClient,
                        applicationId = applicationId,
                        token = token,
                        imageUrl = image,
                        userAgent = userAgent,
                        superPropertiesBase64 = superPropertiesBase64,
                    )
                }
            }
        }

        val largeKey = largeImage?.resolveImage(resolveExternal)
        val smallKey = smallImage?.resolveImage(resolveExternal)
        // What actually goes out as an asset key, in the app's own log so a
        // release build shows it too (DebugLog has no sink there). The app's
        // "presence push" line can only name the URL handed in; this is the key
        // Discord was given, which is the one thing that decides whether the
        // card draws at all.
        com.music.wavr.data.TrackLog.d(
            "Wavr",
            "Discord activity assets: large=${largeKey?.take(40) ?: "none"} " +
                "small=${smallKey?.take(40) ?: "none"} app=${applicationId ?: "none"}",
        )

        val presence = Presence(
            activities = listOf(
                Activity(
                    name = name,
                    state = state,
                    stateUrl = stateUrl,
                    details = details,
                    detailsUrl = detailsUrl,
                    type = type.value,
                    statusDisplayType = statusDisplayType.value,
                    timestamps = Timestamps(startTime, endTime),
                    // No assets at all when neither key resolved: an Assets with a
                    // null large_image is not the same thing to Discord as no
                    // assets, and it is the one that gets the whole activity
                    // dropped. Each text line rides on its own key for the same
                    // reason.
                    assets = if (largeKey == null && smallKey == null) {
                        null
                    } else {
                        Assets(
                            largeImage = largeKey,
                            smallImage = smallKey,
                            largeText = largeText?.takeIf { largeKey != null },
                            smallText = smallText?.takeIf { smallKey != null },
                        )
                    },
                    buttons = buttons?.map { it.first },
                    metadata = Metadata(buttonUrls = buttons?.map { it.second }),
                    // Always sent. Hiding both buttons used to remove the app id
                    // too, and a presence without one is a card with nothing to
                    // draw at all.
                    applicationId = applicationId,
                    url = streamUrl,
                ),
            ),
            afk = false,
            since = since,
            status = status ?: "online",
        )
        discordWebSocket.sendActivity(presence)
    }

    enum class Type(val value: Int) {
        PLAYING(0),
        STREAMING(1),
        LISTENING(2),
        WATCHING(3),
        COMPETING(5),
    }

    enum class StatusDisplayType(val value: Int) {
        NAME(0),
        STATE(1),
        DETAILS(2),
    }

    companion object {
        /**
         * How long the sleeve may spend being mirrored to Discord's CDN before
         * the card goes without artwork. Was 2.5 s, which a cold mirror never
         * made; the presence then carried a raw URL as its asset key and Discord
         * dropped it.
         */
        private const val MIRROR_BUDGET_MS = 8_000L

        suspend fun getUserInfo(
            token: String,
            userAgent: String = "Discord-Android/314013;RNA",
            superPropertiesBase64: String? = null,
        ): Result<UserInfo> = runCatching {
            // Solo for the same reason as [discordApiClient]: this one is
            // closed below, and a closed Ktor client takes its OkHttp
            // dispatcher down with it.
            val client = HttpClient(OkHttp) {
                engine { preconfigured = Http.soloClient() }
            }
            val response = client.get("https://discord.com/api/v9/users/@me") {
                header("Authorization", token)
                header("User-Agent", userAgent)
                if (superPropertiesBase64 != null) {
                    header("X-Super-Properties", superPropertiesBase64)
                }
            }.bodyAsText()
            // kotlinx rather than org.json: this module is shared with the
            // desktop, which has no Android JSON on its classpath.
            val json = Json { ignoreUnknownKeys = true }
                .parseToJsonElement(response).jsonObject
            fun field(name: String): String? =
                json[name]?.jsonPrimitive?.contentOrNull?.takeIf { it != "null" }
            val id = field("id") ?: error("Discord returned no user id")
            val username = field("username") ?: error("Discord returned no username")
            val name = field("global_name") ?: username
            val avatarHash = field("avatar").orEmpty()
            val avatar = if (avatarHash.isNotEmpty()) {
                "https://cdn.discordapp.com/avatars/$id/$avatarHash.png"
            } else {
                null
            }
            client.close()

            UserInfo(id, username, name, avatar)
        }
    }
}
