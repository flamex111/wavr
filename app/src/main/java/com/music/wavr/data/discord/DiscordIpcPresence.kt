package com.music.wavr.data.discord

import android.content.Context
import com.music.wavr.data.TrackLog
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject

/**
 * The one Discord IPC connection, shared by everything that publishes.
 *
 * Ported from LastWave (GPL-3.0-only). Presence goes to the Discord app on the
 * phone over Android IPC instead of to Discord's gateway with the account's own
 * user token, which is what wavr and Wavr both did and what Discord answers
 * with close code 4004 on this account.
 *
 * A connection is opened on the first publish and kept until the player stops
 * publishing. Nothing here retries in a loop: a failed connect is recorded once
 * and the next publish tries again, so a phone without Discord installed costs
 * one bind attempt per track change and nothing else.
 */
object DiscordIpcPresence {

    private const val TAG = "DiscordIpc"

    private val lock = Mutex()
    private var transport: DiscordIpcTransport? = null

    /** The last thing that went wrong, for the presence log line and the settings screen. */
    @Volatile
    private var lastError: String? = null

    /** True while a connection is believed live. */
    @Volatile
    private var live = false

    fun status(): String = when {
        live -> "ipc-open"
        lastError != null -> "ipc-failed: $lastError"
        else -> "ipc-idle"
    }

    /**
     * Publishes [activity], connecting first if needed.
     *
     * Returns false when Discord could not be reached; the caller logs that, and
     * playback is never affected either way.
     */
    suspend fun publish(context: Context, activity: JsonObject): Boolean = lock.withLock {
        val open = transport ?: connect(context) ?: return@withLock false
        if (open.setActivity(activity)) {
            live = true
            lastError = null
            return@withLock true
        }
        // The connection went away between publishes: drop it and try once more
        // on a fresh one. A single retry, never a loop.
        TrackLog.w(TAG, "Discord IPC publish failed; reconnecting once")
        drop()
        val again = connect(context) ?: return@withLock false
        val sent = again.setActivity(activity)
        if (sent) {
            live = true
            lastError = null
        } else {
            live = false
            lastError = "send failed"
            drop()
        }
        sent
    }

    /** Hides the card while keeping the IPC connection warm for instant skip updates. */
    suspend fun clear() = lock.withLock {
        val t = transport ?: return@withLock
        if (!t.clearActivity()) {
            drop()
        }
    }

    /** Closes without sending anything. Called when the app is done publishing. */
    suspend fun close() = lock.withLock { drop() }

    private suspend fun connect(context: Context): DiscordIpcTransport? {
        val opened = DiscordIpcTransport.connectOrNull(context)
        if (opened == null) {
            live = false
            lastError = "no Discord app to publish to"
            // Once per failure, not per publish: this is the line that explains a
            // card that never appears, and it names the reason.
            TrackLog.w(
                TAG,
                "Discord presence cannot be published: the Discord app is not installed, " +
                    "not signed in, or its RPC service is unreachable",
            )
            return null
        }
        transport = opened
        live = true
        lastError = null
        return opened
    }

    private fun drop() {
        transport?.close()
        transport = null
        live = false
    }
}
