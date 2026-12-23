package com.music.wavr.data.discord

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.os.Process
import com.discord.socialsdk.rpc.IDiscordRpcCallback
import com.discord.socialsdk.rpc.IDiscordRpcConnection
import com.discord.socialsdk.rpc.IDiscordRpcService
import com.music.wavr.data.TrackLog
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.coroutines.resume

/**
 * Discord presence over the Discord app's own IPC service, not the gateway.
 *
 * Ported from LastWave (github.com/Clash-Projects/LastWave-Native, GPL-3.0-only,
 * `com.lastwave.app.presence`), which is why this route exists at all: LastWave's
 * card shows on the same phone and the same account where wavr's and Wavr's
 * do not. Both of those open a gateway socket and IDENTIFY with the account's own
 * user token; Discord answers that with close code 4004, on this account, for
 * both apps. LastWave cannot be refused that way because it never sends a token:
 * it binds Discord's exported RPC service over Android IPC and hands the running
 * Discord app an activity to display, exactly as the desktop client does down its
 * named pipe. The Discord app owns the session; we only ask it to show a card.
 *
 * The one dependency, and it is a real one: this only works while the Discord
 * Android app is installed and signed in on the phone that is playing. Nothing
 * here can conjure a card without it, and every path that cannot reach Discord
 * says so in the log rather than failing silently.
 *
 * Presence is decoration on playback. Every method reports failure as a value and
 * never throws: a Discord that is missing, killed, signed out or refusing must
 * not surface as a crash, a stall, or a playback problem.
 */
class DiscordIpcTransport private constructor(
    private val context: Context,
    private val serviceConnection: ServiceConnection,
    private val rpcConnection: IDiscordRpcConnection,
) {

    @Volatile
    private var closed = false

    val isOpen: Boolean
        get() = !closed && runCatching { rpcConnection.asBinder().isBinderAlive }.getOrDefault(false)

    /** Pushes one activity. False means the connection is gone; reconnect on the next publish. */
    fun setActivity(activity: JsonObject): Boolean {
        if (!isOpen) return false
        return send(setActivityFrame(activity, Process.myPid(), nonce()))
    }

    /** Hides the card. Discord treats a null activity as "no card", so it is the same command. */
    fun clearActivity(): Boolean {
        if (!isOpen) return false
        return send(clearActivityFrame(Process.myPid(), nonce()))
    }

    fun close() {
        if (closed) return
        closed = true
        runCatching { rpcConnection.disconnect() }
            .onFailure { TrackLog.d(TAG, "Discord IPC disconnect ignored: ${it.message}") }
        runCatching { context.unbindService(serviceConnection) }
            .onFailure { TrackLog.d(TAG, "Discord IPC unbind ignored: ${it.message}") }
    }

    private fun send(frame: String): Boolean {
        if (!isOpen) return false
        return runCatching {
            rpcConnection.sendFrame(frame)
            true
        }.onFailure {
            TrackLog.w(TAG, "Discord IPC sendFrame failed; dropping the connection: ${it.message}")
        }.getOrDefault(false)
    }

    companion object {
        private const val TAG = "DiscordIpc"
        private const val RPC_ACTION = "com.discord.socialsdk.rpc.IDiscordRpcService"
        private const val RPC_VERSION = "1"

        /** Every Discord build that can host the RPC service, in the order to try them. */
        private val DISCORD_PACKAGES = listOf(
            "com.discord",
            "com.discord.canary",
            "com.discord.ptb",
            "com.discord.debug",
        )

        private data class BoundRpc(
            val binder: IBinder,
            val connection: ServiceConnection,
        )

        /**
         * Connects and handshakes with Discord's RPC service, or returns null.
         *
         * The bind is explicit (a ComponentName), because an implicit intent for
         * the action string is what makes this route fail silently when a Discord
         * build renames it. The binder is captured on the main-thread callback and
         * the blocking `connect()` handshake runs on [Dispatchers.IO] afterwards,
         * never on the main thread. A bind that times out always unbinds, so a
         * retry does not leak a connection.
         */
        suspend fun connectOrNull(context: Context, timeoutMs: Long = 3_000L): DiscordIpcTransport? =
            withContext(Dispatchers.IO) {
                val component = runCatching { findRpcComponent(context) }.getOrNull()
                if (component == null) {
                    TrackLog.w(
                        TAG,
                        "Discord app not found: no exported RPC service in " +
                            DISCORD_PACKAGES.joinToString() + " (installed? signed in?)",
                    )
                    return@withContext null
                }
                val appContext = context.applicationContext
                val intent = Intent(RPC_ACTION).setComponent(component)

                val bound = withTimeoutOrNull(timeoutMs) {
                    suspendCancellableCoroutine { continuation ->
                        val resumed = java.util.concurrent.atomic.AtomicBoolean(false)
                        fun safeResume(result: BoundRpc?) {
                            if (resumed.compareAndSet(false, true) && continuation.isActive) {
                                continuation.resume(result)
                            }
                        }

                        val connection = object : ServiceConnection {
                            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                                if (binder == null) {
                                    TrackLog.w(TAG, "Discord IPC onServiceConnected with a null binder")
                                    safeResume(null)
                                    return
                                }
                                safeResume(BoundRpc(binder, this))
                            }

                            override fun onServiceDisconnected(name: ComponentName?) {
                                TrackLog.d(TAG, "Discord IPC service disconnected")
                            }

                            override fun onBindingDied(name: ComponentName?) {
                                TrackLog.w(TAG, "Discord IPC binding died")
                                safeResume(null)
                            }

                            override fun onNullBinding(name: ComponentName?) {
                                TrackLog.w(TAG, "Discord IPC null binding for $component")
                                safeResume(null)
                            }
                        }

                        val ok = runCatching {
                            appContext.bindService(intent, connection, Context.BIND_AUTO_CREATE)
                        }.onFailure {
                            TrackLog.w(TAG, "Discord IPC bindService threw for $component: ${it.message}")
                        }.getOrDefault(false)

                        if (!ok) {
                            TrackLog.w(TAG, "Discord IPC bindService returned false for $component")
                            safeResume(null)
                            return@suspendCancellableCoroutine
                        }

                        continuation.invokeOnCancellation {
                            resumed.set(true)
                            runCatching { appContext.unbindService(connection) }
                                .onFailure { TrackLog.d(TAG, "Discord IPC unbind ignored on cancel") }
                        }
                    }
                }

                if (bound == null) {
                    TrackLog.w(TAG, "Discord IPC bind timed out after ${timeoutMs}ms for $component")
                    return@withContext null
                }

                val descriptor = runCatching { bound.binder.interfaceDescriptor }.getOrNull()
                if (descriptor != RPC_ACTION) {
                    runCatching { appContext.unbindService(bound.connection) }
                    TrackLog.w(TAG, "Discord RPC service does not expose the expected interface")
                    return@withContext null
                }
                val rpcService = IDiscordRpcService.Stub.asInterface(bound.binder)
                val callback = object : IDiscordRpcCallback.Stub() {
                    override fun onFrame(frame: String?) {}

                    override fun onClose(code: Int, message: String?) {
                        TrackLog.d(TAG, "Discord IPC closed: $code ${message.orEmpty()}")
                    }
                }
                val rpcConnection = runCatching {
                    rpcService.connect(DiscordApplication.ID.toLong(), RPC_VERSION, callback)
                }.onFailure {
                    TrackLog.w(
                        TAG,
                        "Discord IPC connect() failed for appId=${DiscordApplication.ID}: ${it.message}",
                    )
                }.getOrNull()

                if (rpcConnection == null) {
                    TrackLog.w(TAG, "Discord IPC connect() returned null for $component; unbinding")
                    runCatching { appContext.unbindService(bound.connection) }
                    return@withContext null
                }

                TrackLog.d(TAG, "Discord IPC connected via $component")
                DiscordIpcTransport(appContext, bound.connection, rpcConnection)
            }

        /**
         * Which installed Discord package hosts the RPC service, or null.
         *
         * Per package: enumerate its exported services and take any class name
         * containing "rpc" (immune to action-string drift), then fall back to the
         * documented action with API-correct flags. The manifest's `<queries>` block
         * is what makes the packages visible at all on Android 11 and later.
         */
        fun findRpcComponent(context: Context): ComponentName? {
            val pm = context.packageManager
            for (pkg in DISCORD_PACKAGES) {
                runCatching { resolveRpcComponent(pm, pkg) }.getOrNull()?.let { return it }
                runCatching { exportedRpcComponent(pm, pkg) }.getOrNull()?.let { return it }
            }
            return null
        }

        private fun exportedRpcComponent(pm: PackageManager, pkg: String): ComponentName? {
            val services = if (Build.VERSION.SDK_INT >= 33) {
                pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(PackageManager.GET_SERVICES.toLong())).services
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(pkg, PackageManager.GET_SERVICES).services
            } ?: return null
            for (info in services) {
                if (!info.exported) continue
                if (info.name.orEmpty().contains("rpc", ignoreCase = true)) {
                    return ComponentName(pkg, info.name)
                }
            }
            return null
        }

        private fun resolveRpcComponent(pm: PackageManager, pkg: String): ComponentName? {
            val intent = Intent(RPC_ACTION).setPackage(pkg)
            val queried = if (Build.VERSION.SDK_INT >= 33) {
                pm.queryIntentServices(
                    intent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()),
                )
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentServices(intent, PackageManager.MATCH_ALL)
            }
            queried.firstOrNull()?.serviceInfo?.let { return ComponentName(it.packageName, it.name) }
            val resolved = if (Build.VERSION.SDK_INT >= 33) {
                pm.resolveService(
                    intent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()),
                )
            } else {
                @Suppress("DEPRECATION")
                pm.resolveService(intent, PackageManager.MATCH_ALL)
            }
            return resolved?.serviceInfo?.let { ComponentName(it.packageName, it.name) }
        }

        private fun nonce(): String = UUID.randomUUID().toString()

        /** `{"cmd":"SET_ACTIVITY","args":{"pid":…,"activity":…},"nonce":…}` */
        private fun setActivityFrame(activity: JsonObject, pid: Int, nonce: String): String =
            buildJsonObject {
                put("cmd", "SET_ACTIVITY")
                put(
                    "args",
                    buildJsonObject {
                        put("pid", pid)
                        put("activity", activity)
                    },
                )
                put("nonce", nonce)
            }.toString()

        private fun clearActivityFrame(pid: Int, nonce: String): String =
            buildJsonObject {
                put("cmd", "SET_ACTIVITY")
                put(
                    "args",
                    buildJsonObject {
                        put("pid", pid)
                        put("activity", JsonNull)
                    },
                )
                put("nonce", nonce)
            }.toString()
    }
}
