/*
 * Spotishit - an open music player framework.
 * Copyright (C) 2026 Spotishit contributors. Portions are derived from the
 * upstream projects listed in NOTICE.md, whose authors retain their copyright.
 *
 * This file is part of Spotishit and is distributed under the terms of the
 * GNU Affero General Public License version 3. See LICENSE and NOTICE.md in
 * the project root. Spotishit is not affiliated with, endorsed by, or
 * sponsored by any music streaming service.
 */
package com.music.wavr.data.spotify.connect

import android.os.Build
import com.music.wavr.data.spotify.connect.auth.ClientTokenClient
import com.music.wavr.data.spotify.connect.auth.SpotifyToken
import com.music.wavr.data.spotify.connect.auth.SpotifyTokenProvider
import com.music.wavr.data.spotify.connect.core.ClusterParser
import com.music.wavr.data.spotify.connect.core.ClusterSnapshot
import com.music.wavr.data.spotify.connect.core.ConnectStateMachine
import com.music.wavr.data.spotify.connect.core.ConnectionEffect
import com.music.wavr.data.spotify.connect.core.DealerConnectionState
import com.music.wavr.data.spotify.connect.core.DealerFrame
import com.music.wavr.data.spotify.connect.core.FocusLossGuard
import com.music.wavr.data.spotify.connect.core.RemoteCommandParser
import com.music.wavr.data.spotify.connect.core.TakeoverGuard
import com.music.wavr.data.spotify.connect.net.ConnectHttpClient
import com.music.wavr.data.spotify.connect.net.DealerTransport
import com.music.wavr.data.spotify.connect.net.DealerWebSocket
import com.music.wavr.data.spotify.connect.protocol.ConnectDeviceType
import com.music.wavr.data.spotify.connect.protocol.ConnectStateProto
import com.music.wavr.data.spotify.connect.protocol.JsonCodec
import com.music.wavr.data.spotify.connect.protocol.PutStateReason
import com.music.wavr.data.spotify.connect.protocol.TrackUri
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.ArrayDeque
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Event-driven coordinator managing the Spotify Connect dealer connection, device presence
 * (`PutState`), cluster active-device tracking, and remote command dispatch through [ConnectHostControl].
 */
class ConnectSessionCoordinator(
    private val storage: ConnectStorage,
    private val tokenProvider: SpotifyTokenProvider,
    private val clientTokenClient: ClientTokenClient,
    private val clockElapsedMs: () -> Long = { System.nanoTime() / 1_000_000L },
    private val clockEpochMs: () -> Long = { System.currentTimeMillis() },
    private val softwareVersion: String = "1.0.0",
    private val displayName: String = "wavr",
    /**
     * The phone's own system device name, used only to recognise a
     * sibling Spotify app on this handset. It is never what wavr
     * registers as: Krishna ordered the phone-name device entry gone,
     * so this device registers as "wavr" and stays inactive while
     * the Web Player page counts.
     */
    private val siblingName: String = displayName,
    private val manufacturer: String = Build.MANUFACTURER.orEmpty(),
    private val model: String = Build.MODEL.orEmpty(),
    private val isModeEnabled: () -> Boolean = { true },
    private val socketFactory: (String, String, DealerTransport.Listener) -> DealerTransport = { host, token, listener ->
        DealerWebSocket(host = host, accessToken = token, listener = listener, userAgent = "wavr/$softwareVersion")
    },
    private val httpClientFactory: (onRejected: (String, Int) -> Unit) -> ConnectHttpClient = { onRejected ->
        ConnectHttpClient(clientTokenClient = clientTokenClient, onAuthRejected = onRejected)
    },
    private val executor: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "WavrConnectCoord").apply { isDaemon = true }
    },
    /**
     * True while the play count page (see `com.music.wavr.data.spotify.SpotifyPlayMirror`) holds the
     * account's playback for the song Spotishit plays. This device then stays registered but does
     * not claim to be the active player, so the two never compete for the active slot.
     */
    private val mirrorHolds: () -> Boolean = { false },
    /** Mirror is expected to hold (track handed over, page not landed yet). */
    private val mirrorWantsHold: () -> Boolean = { false },
    /** Foreign device took the slot while wavr plays: re-assert the page. */
    private val mirrorReassert: () -> Unit = {},
    /** Device ids of the play count page. They belong to this phone and are never a takeover. */
    private val mirrorDeviceIds: () -> Set<String> = { emptySet() },
) {
    private data class ActivePlay(
        val trackId: String,
        val playbackIdHex: String,
        var contextUri: String,
        var snapshot: ConnectSnapshot,
        var positionTimestampMs: Long,
        var totalPlayedMs: Long,
        var lastPositionMs: Long,
        var lastPlaying: Boolean,
        var lastRendering: Boolean,
    )

    private data class SelectedRemoteTarget(
        val deviceId: String,
        val selectedAtMs: Long,
    )

    private val stateMachine = ConnectStateMachine()
    private val focusLossGuard = FocusLossGuard()
    private val logRing = ArrayDeque<String>(MAX_LOG_ENTRIES)

    private val deviceId: String = storage.getOrCreateDeviceId()
    private val observerId: String = storage.getOrCreateObserverId()
    private val sessionId: String = SharedPreferencesConnectStorage.randomHex(16)
    private val coreIds: Set<String> = setOf(deviceId, observerId)

    /**
     * This phone's devices: its own Connect device, its observer, the play count
     * page, and any sibling Spotify app on the same handset.
     *
     * The sibling is the other app's own Connect device - a different id, the
     * same system device name - learned once by [learnSibling] (1.11.61). Left
     * out of this set it read as a foreign device: it showed twice in the device
     * list and pausing us for it is what "playback moved to another device" was
     * doing while the other device was in the same hand.
     */
    private val ownIds: Set<String>
        get() {
            var ids = coreIds
            val page = mirrorDeviceIds()
            if (page.isNotEmpty()) ids = ids + page
            val siblings = storage.getSiblingDeviceIds()
            if (siblings.isNotEmpty()) ids = ids + siblings
            return ids
        }

    /**
     * Remembers a device id that belongs to another Spotify app on this phone.
     *
     * Only a device that reports this phone's system name and is not
     * already ours is learned (the Spotify app on this handset);
     * anything else keeps taking the active slot, so a laptop or a
     * second phone still takes over as it should.
     */
    private fun learnSibling(id: String?, name: String?) {
        if (id.isNullOrEmpty() || name.isNullOrEmpty()) return
        if (id in coreIds || id.startsWith("hobs_")) return
        if (!name.equals(siblingName, ignoreCase = true)) return
        if (id in storage.getSiblingDeviceIds()) return
        storage.addSiblingDeviceId(id)
        appendLog("noting a sibling Spotify app on this phone: $id (\"$name\"); it is not a takeover")
    }

    private val httpClient: ConnectHttpClient = httpClientFactory { rejectedBearer, code ->
        executor.execute { handleHttpAuthRejection(rejectedBearer, code) }
    }

    @Volatile
    private var hostControl: ConnectHostControl? = null

    @Volatile
    private var onStatusChanged: ((ConnectStatus) -> Unit)? = null

    @Volatile
    private var lastClusterSnapshot: ClusterSnapshot? = null

    /**
     * Grows with every account change ([forgetAccountState]). A device list or cluster read
     * while it had an older value belongs to the previous account and is neither kept nor
     * returned.
     */
    private val accountMark = java.util.concurrent.atomic.AtomicLong(0L)

    /**
     * Held while [accountMark] is raised with the cluster cleared, and while a cluster or chosen
     * device read under a mark is kept, so nothing read for the previous account is kept after
     * [forgetAccountState] cleared it.
     */
    private val markLock = Any()

    /** Keeps [cluster] as the last cluster read when the account did not change since [mark]. */
    private fun keepCluster(mark: Long, cluster: ClusterSnapshot): Boolean = synchronized(markLock) {
        if (accountMark.get() != mark) return false
        lastClusterSnapshot = cluster
        true
    }

    /**
     * Forgets the devices of the account that was signed in: the last cluster read and the
     * remote device chosen from it, so another account never sees them, also not as the fallback
     * of a failed lookup. A token refresh of the same account does not call this, so the
     * cluster survives it. Called when the account data is retired (sign-in, sign-out, language
     * change; see `ConnectManager.init`).
     */
    fun forgetAccountState() {
        // The chosen device is cleared under the same lock as the mark, at once, so a device a
        // newer account chooses afterwards is never cleared by a delayed task (M45).
        synchronized(markLock) {
            accountMark.incrementAndGet()
            lastClusterSnapshot = null
            selectedRemote = null
        }
    }

    @Volatile
    private var currentStatus: ConnectStatus = ConnectStatus(
        ready = false,
        authenticated = false,
        statusText = "Waiting for playback",
        badgeLevel = ConnectBadgeLevel.NEUTRAL,
    )

    private var liveSocket: DealerTransport? = null
    private var screenInteractive: Boolean = true
    private var shutDown: Boolean = false

    private var activePlay: ActivePlay? = null
    private var isDeviceActive: Boolean = false
    private var activeSinceEpochMs: Long = 0L
    private var lastPutElapsedMs: Long = 0L

    /**
     * When this device last took the active slot for itself.
     *
     * The cluster snapshot that lands immediately after we register names
     * whatever was active a moment ago — usually Spotify's own app, if the
     * listener had it open — and reading that as a takeover is what made
     * Connect hand the device away seconds after it appeared. For a short
     * window after we claim the slot, a cluster naming another device is
     * that stale snapshot, not a transfer, so it is ignored and the device
     * stays ours. A deliberate transfer still lands after the window.
     */
    private var activeClaimedElapsedMs: Long = 0L

    /** How long after claiming the active slot a foreign cluster is ignored. */
    /**
     * Right after we put our state the cluster still describes the device that
     * was active before us. That window is the post-put grace and nothing more:
     * Spotishit uses 1500ms, and twelve seconds was wrong in both directions -
     * too slow to react to a real transfer, and no help at all against a flap
     * caused by our own mirror looking foreign.
     */
    private val takeoverSettleMs: Long = TakeoverGuard.POST_PUT_GRACE_MS
    private var lastSampleElapsedMs: Long = 0L
    private var handedOff: Boolean = false
    private var putDirty: Boolean = false
    /** A PutState that did not reach Spotify (Spotishit lostReason): resent
     *  a few times on the dealer ping beat. Without this a refused inactive
     *  state left the cluster believing this phone was still the active
     *  (paused) device, the page played but never held the slot, and
     *  Discord's Spotify card never appeared. */
    private var lostReason: PutStateReason? = null
    private var lostStates: Int = 0
    private var putMessageCounter: Int = 0
    private var lastCommandDeviceId: String? = null
    private var lastCommandId: Int = 0
    private var latestSnapshot: ConnectSnapshot? = null
    private var isRenderingLocally: Boolean = true
    @Volatile
    private var selectedRemote: SelectedRemoteTarget? = null
    private var lastClusterActiveDeviceId: String? = null
    private var lastClusterLogLine: String = ""
    private var lastClusterLogElapsedMs: Long = 0L

    private var retryFuture: ScheduledFuture<*>? = null
    private var debouncePutFuture: ScheduledFuture<*>? = null
    private var idleFuture: ScheduledFuture<*>? = null
    private var pingFuture: ScheduledFuture<*>? = null
    private var playingRefreshFuture: ScheduledFuture<*>? = null
    private var focusCheckFuture: ScheduledFuture<*>? = null
    private var authRetryFuture: ScheduledFuture<*>? = null

    fun initialize(
        control: ConnectHostControl?,
        initialScreenInteractive: Boolean = true,
        statusListener: ((ConnectStatus) -> Unit)? = null,
    ) {
        executor.execute {
            shutDown = false
            hostControl = control
            onStatusChanged = statusListener
            screenInteractive = initialScreenInteractive
            appendLog("connect initialized device=${deviceId.take(8)} enabled=${effectiveEnabled()}")
            evaluateConnection(clockElapsedMs())
        }
    }

    fun shutdown() {
        executor.execute {
            shutDown = true
            cancelAllTimers()
            if (isDeviceActive && stateMachine.state is DealerConnectionState.Connected) {
                sendPutState(PutStateReason.BECAME_INACTIVE, isActive = false)
            }
            isDeviceActive = false
            activePlay = null
            closeLiveSocket()
            releaseObserverAsync()
            hostControl = null
            onStatusChanged = null
            publishStatus()
        }
    }

    fun onAuthenticationOrModeChanged() {
        executor.execute {
            if (shutDown) return@execute
            tokenProvider.clearRejection()
            evaluateConnection(clockElapsedMs())
        }
    }

    fun queryStatus(): ConnectStatus = currentStatus

    /** wavr has its own now-playing UI; no Connect glyph is drawn for it. */
    fun miniPlayerOutput(): Int? = null

    fun onScreenStateChanged(interactive: Boolean) {
        executor.execute {
            if (shutDown || screenInteractive == interactive) return@execute
            screenInteractive = interactive
            // Presence refresh runs screen-off too (Spotishit): locked
            // phone, music playing, card must stay. Conditions inside
            // reschedule decide, not the screen.
            reschedulePlayingRefreshIfNeeded(clockElapsedMs())
        }
    }

    fun onPlaybackSnapshot(snapshot: ConnectSnapshot) {
        executor.execute {
            if (shutDown) return@execute
            handlePlaybackSnapshot(snapshot, clockElapsedMs())
        }
    }

    fun onPositionDiscontinuity(newPositionMs: Long, durationMs: Long) {
        executor.execute {
            if (shutDown) return@execute
            val current = latestSnapshot ?: return@execute
            val updated = current.copy(
                positionMs = newPositionMs.coerceAtLeast(0L),
                durationMs = if (durationMs > 0L) durationMs else current.durationMs,
            )
            handlePlaybackSnapshot(updated, clockElapsedMs())
        }
    }

    fun onQueueChanged(queueUris: List<String>, currentIndex: Int) {
        executor.execute {
            if (shutDown) return@execute
            val current = latestSnapshot ?: return@execute
            val updated = current.copy(queueUris = queueUris, queueIndex = currentIndex)
            handlePlaybackSnapshot(updated, clockElapsedMs())
        }
    }

    fun onAudioRenderingChanged(renderingLocally: Boolean) {
        executor.execute {
            if (shutDown) return@execute
            isRenderingLocally = renderingLocally
            activePlay?.let { play ->
                play.lastRendering = renderingLocally
            }
        }
    }

    /**
     * The play count page started or stopped holding the account's playback. While it holds, this
     * device reports itself inactive once; when it lets go, the current snapshot is applied again so
     * the device becomes the active player again while Spotishit plays.
     */
    fun onMirrorChanged() {
        executor.execute {
            if (shutDown) return@execute
            if (mirrorHolds() || mirrorWantsHold()) {
                // Spotishit's onMirrorChanged, restored in 1.11.73. The
                // 1.11.68 parallel claim existed because the page never
                // surfaced as a device - that was the mirror WebView's
                // Android user agent, fixed with the desktop UA. The
                // cluster has one active slot: while the page holds it,
                // this device reports inactive once instead of stealing
                // the slot back on every snapshot tick, which paused the
                // page and lost the count.
                cancelPlayingRefreshTimer()
                // The inactive state is owed even if the flag was already
                // false: an earlier active put may still be what the
                // cluster believes (dealer was down, or the put was
                // refused). Spotishit sends this state; silencing it kept
                // the stale claim alive.
                if (isDeviceActive) {
                    putDirty = true
                    isDeviceActive = false
                    cancelIdleTimer()
                    if (stateMachine.state is DealerConnectionState.Connected) {
                        sendPutState(PutStateReason.PLAYER_STATE_CHANGED, isActive = false)
                    }
                    appendLog("play count page holds playback; device inactive")
                }
                // Already inactive: send nothing (Spotishit reports
                // inactive once, then stays silent while the page holds).
                // A refused inactive put is resent on the ping beat via
                // lostReason; a dealer reconnect re-registers inactive at
                // the wire. Re-sending on every hold change only fed the
                // spclient rate limit that refused the mirror's starts.
            } else {
                val snapshot = latestSnapshot
                if (snapshot != null) {
                    putDirty = true
                    handlePlaybackSnapshot(snapshot, clockElapsedMs())
                }
            }
            publishStatus()
        }
    }

    /**
     * A Spotify Connect player command that reached the play count page from another device. The
     * page runs it on itself; this runs the same command on Spotishit's player, so the song that is
     * heard follows it. No reply is sent: the page replies on its own connection. Commands sent by
     * this phone's devices, and a play of [ignoreTrackId] (the page's own start), are not repeated.
     */
    fun onMirrorCommand(dealerText: String, ignoreTrackId: String?) {
        executor.execute {
            if (shutDown) return@execute
            val frame = RemoteCommandParser.parseDealerFrame(dealerText) as? DealerFrame.Request ?: return@execute
            val envelope = frame.envelope
            if (envelope.sentByDeviceId != null && envelope.sentByDeviceId in ownIds) return@execute
            val current = try {
                latestSnapshot ?: hostControl?.currentSnapshot()
            } catch (_: Throwable) {
                latestSnapshot
            }
            val command = envelope.resolveCommand(current)
            if (command == null) {
                appendLog("play count page command endpoint=${envelope.endpoint} not handled")
                return@execute
            }
            if (ignoreTrackId != null &&
                (command.commandType == ConnectCommandType.PLAY || command.commandType == ConnectCommandType.TRANSFER) &&
                command.spotifyTrackId == ignoreTrackId
            ) {
                return@execute
            }
            val result = executeHostCommand(command)
            appendLog("play count page command endpoint=${envelope.endpoint} handled=${result.isSuccess}")
        }
    }

    /** Runs [command] on Spotishit's player to follow a change asked of the play count page. */
    fun onMirrorFollow(command: ConnectCommand) {
        executor.execute {
            if (shutDown) return@execute
            val result = executeHostCommand(command)
            appendLog("play count page state followed type=${command.commandType} handled=${result.isSuccess}")
        }
    }

    /**
     * Starts [trackId] at [positionMs] on the play count page's own device [pageDeviceId]. Unlike
     * [transferToRemote], the page is not remembered as a selected remote output, because the song
     * keeps playing on Spotishit's own player.
     */
    fun playOnMirrorDevice(pageDeviceId: String, trackId: String, positionMs: Long): ConnectResult {
        if (pageDeviceId.isBlank() || !TrackUri.isValidTrackId(trackId)) {
            return ConnectResult.failure("No page device or track")
        }
        val token = tokenProvider.currentToken()
            ?: return ConnectResult.failure("Spotify authentication required")
        val spclient = sendSpclientPlayCommand(token, pageDeviceId, trackId, positionMs)
        if (spclient.isSuccess) return spclient
        // Rate limited: a Web API transfer on top only deepens the 429.
        // The mirror waits out retryAfterMs and starts again.
        if (spclient.retryAfterMs > 0L) return spclient
        val webApi = sendWebApiTransfer(token, pageDeviceId, trackId, positionMs)
        return if (webApi.isSuccess) {
            webApi
        } else {
            webApi.copy(message = "command: ${spclient.message}; Web API: ${webApi.message}")
        }
    }

    fun setConnectEnabled(value: Boolean) {
        storage.setConnectEnabled(value)
        executor.execute {
            appendLog("setting connect_enabled=$value")
            evaluateConnection(clockElapsedMs())
        }
    }

    fun setDeviceTypePreference(value: String) {
        if (value.isBlank()) return
        storage.setDeviceTypePreference(value)
        executor.execute {
            if (stateMachine.state is DealerConnectionState.Connected) {
                sendPutState(PutStateReason.PLAYER_STATE_CHANGED, isActive = isDeviceActive && activePlay != null)
            }
        }
    }

    fun reconnectNow() {
        executor.execute {
            tokenProvider.clearRejection()
            val enabled = effectiveEnabled()
            val token = if (enabled) tokenProvider.currentToken()?.accessToken else null
            val effects = stateMachine.forceReconnect(
                enabled = enabled,
                token = token,
                nowMs = clockElapsedMs(),
            )
            applyConnectionEffects(effects)
            publishStatus()
        }
    }

    fun getRemoteDevices(): List<ConnectDevice> {
        if (!effectiveEnabled()) return emptyList()
        val mark = accountMark.get()
        val token = tokenProvider.currentToken() ?: return emptyList()
        val cluster = fetchObserverCluster(token)
        if (accountMark.get() != mark) return emptyList()
        if (cluster != null) {
            if (!keepCluster(mark, cluster)) return emptyList()
            return cluster.devices
        }
        return try {
            val response = httpClient.requestJson(
                method = "GET",
                url = "${ConnectHttpClient.WEB_API_PLAYER_BASE}/devices",
                token = token,
                includeClientToken = false,
            )
            if (accountMark.get() != mark) return emptyList()
            if (!response.isSuccess) return lastClusterSnapshot?.devices ?: emptyList()
            val root = JsonCodec.parseObjectOrNull(String(response.body, StandardCharsets.UTF_8)) ?: return emptyList()
            ClusterParser.parseWebApiDevices(
                root = root,
                ownDeviceIds = ownIds,
                ownDeviceName = siblingName,
                onSiblingDevice = { id -> learnSibling(id, siblingName) },
            )
        } catch (_: Throwable) {
            lastClusterSnapshot?.devices ?: emptyList()
        }
    }

    fun getActiveRemoteDevice(): ConnectDevice? {
        val devices = getRemoteDevices()
        val active = devices.firstOrNull { it.active }
        if (active != null) return active

        val token = tokenProvider.currentToken() ?: return null
        return try {
            val response = httpClient.requestJson(
                method = "GET",
                url = ConnectHttpClient.WEB_API_PLAYER_BASE,
                token = token,
                includeClientToken = false,
            )
            if (!response.isSuccess) return null
            val root = JsonCodec.parseObjectOrNull(String(response.body, StandardCharsets.UTF_8)) ?: return null
            val activeId = ClusterParser.parseWebApiActiveDeviceId(root) ?: return null
            if (activeId in ownIds) return null
            devices.firstOrNull { it.deviceId == activeId }
        } catch (_: Throwable) {
            null
        }
    }

    fun transferToRemote(
        deviceId: String,
        spotifyTrackId: String,
        positionMs: Long,
    ): ConnectResult {
        if (deviceId.isBlank()) {
            return ConnectResult.failure("Target deviceId must not be blank")
        }
        val mark = accountMark.get()
        val token = tokenProvider.currentToken()
            ?: return ConnectResult.failure("Spotify authentication required to transfer playback")

        val validTrackId = spotifyTrackId.takeIf { TrackUri.isValidTrackId(it) }
        val spclientError = sendSpclientPlayCommand(token, deviceId, validTrackId, positionMs)
        val resultError = if (spclientError.isSuccess) {
            spclientError
        } else {
            sendWebApiTransfer(token, deviceId, validTrackId, positionMs)
        }

        if (resultError.isSuccess) {
            // A transfer answered after an account change chose a device of the previous account.
            synchronized(markLock) {
                if (accountMark.get() == mark) {
                    selectedRemote = SelectedRemoteTarget(deviceId = deviceId, selectedAtMs = clockElapsedMs())
                }
            }
        }
        return resultError
    }

    fun pauseRemote(deviceId: String): ConnectResult {
        if (deviceId.isBlank()) {
            return ConnectResult.failure("Target deviceId must not be blank")
        }
        val token = tokenProvider.currentToken()
            ?: return ConnectResult.failure("Spotify authentication required")
        val spclientError = sendSpclientPauseCommand(token, deviceId)
        val resultError = if (spclientError.isSuccess) {
            spclientError
        } else {
            sendWebApiPause(token, deviceId)
        }
        if (resultError.isSuccess && selectedRemote?.deviceId == deviceId) {
            selectedRemote = null
        }
        return resultError
    }

    fun queryRemoteTrackPosition(spotifyTrackId: String): Long {
        val mark = accountMark.get()
        val token = tokenProvider.currentToken() ?: return 0L
        val cluster = fetchObserverCluster(token) ?: lastClusterSnapshot ?: return 0L
        if (!keepCluster(mark, cluster)) return 0L
        return cluster.estimateTrackPositionMs(spotifyTrackId, clockEpochMs())
    }

    fun logsSnapshot(): List<String> = synchronized(logRing) { logRing.toList() }

    private fun effectiveEnabled(): Boolean = storage.isConnectEnabled() && isModeEnabled()

    private fun evaluateConnection(nowMs: Long) {
        if (shutDown) return
        val enabled = effectiveEnabled()
        val token = if (enabled) tokenProvider.currentToken()?.accessToken else null
        val effects = stateMachine.evaluate(enabled = enabled, token = token, nowMs = nowMs)
        applyConnectionEffects(effects)
        publishStatus()
        // With no bearer the state machine settles in WaitingForAuth, whose only
        // effect is CancelRetry - no timer of its own. The cold-start mint can
        // miss (WebView timeout, then a minute of backoff), and without a retry
        // the manager parks for the rest of the process with nothing in the log.
        // Upstream re-arms on every mint; here it simply tries again shortly.
        if (enabled && token.isNullOrEmpty()) {
            if (authRetryFuture?.isDone != false) {
                authRetryFuture?.cancel(false)
                authRetryFuture = try {
                    executor.schedule(
                        { evaluateConnection(clockEpochMs()) },
                        AUTH_RETRY_MS,
                        TimeUnit.MILLISECONDS,
                    )
                } catch (_: Throwable) {
                    null
                }
            }
        } else {
            authRetryFuture?.cancel(false)
            authRetryFuture = null
        }
    }

    private fun applyConnectionEffects(effects: List<ConnectionEffect>) {
        for (effect in effects) {
            when (effect) {
                is ConnectionEffect.CancelRetry -> {
                    retryFuture?.cancel(false)
                    retryFuture = null
                }
                is ConnectionEffect.CloseSocket -> {
                    val connId = effect.sendInactiveConnectionId
                    if (connId != null && isDeviceActive) {
                        sendPutState(PutStateReason.BECAME_INACTIVE, isActive = false, explicitConnectionId = connId)
                    }
                    isDeviceActive = false
                    cancelConnectionScopedTimers()
                    closeLiveSocket()
                }
                is ConnectionEffect.OpenSocket -> {
                    closeLiveSocket()
                    val socket = socketFactory(effect.host, effect.token, socketListener)
                    liveSocket = socket
                    appendLog("dealer connecting host=${effect.host}")
                    socket.start()
                }
                is ConnectionEffect.ScheduleRetry -> {
                    cancelConnectionScopedTimers()
                    retryFuture?.cancel(false)
                    appendLog("dealer scheduled retry in ${effect.delayMs}ms")
                    retryFuture = executor.schedule({
                        if (!shutDown) evaluateConnection(clockElapsedMs())
                    }, effect.delayMs, TimeUnit.MILLISECONDS)
                }
                is ConnectionEffect.RegisterConnectDevice -> {
                    // Dealer reconnect must not re-claim the slot from the
                    // Web Player page (cluster flip on every reconnect).
                    if (mirrorHolds() || mirrorWantsHold()) isDeviceActive = false
                    sendPutState(PutStateReason.NEW_DEVICE, isActive = isDeviceActive && activePlay != null)
                    startPingTimer()
                    reschedulePlayingRefreshIfNeeded(clockElapsedMs())
                }
            }
        }
    }

    private val socketListener = object : DealerTransport.Listener {
        override fun onMessage(source: DealerTransport, text: String) {
            executor.execute {
                if (shutDown || source !== liveSocket) return@execute
                handleDealerMessage(source, text)
            }
        }

        override fun onClosed(source: DealerTransport, reason: String) {
            executor.execute {
                if (source !== liveSocket) return@execute
                liveSocket = null
                cancelConnectionScopedTimers()
                if (shutDown) return@execute
                val effects = stateMachine.onSocketClosed(
                    reason = reason,
                    nowMs = clockElapsedMs(),
                    enabled = effectiveEnabled(),
                )
                appendLog("dealer closed reason=$reason")
                applyConnectionEffects(effects)
                publishStatus()
            }
        }
    }

    private fun handleDealerMessage(source: DealerTransport, text: String) {
        val now = clockElapsedMs()
        val frame = RemoteCommandParser.parseDealerFrame(text) ?: return
        when (frame) {
            is DealerFrame.ConnectionAssigned -> {
                val effects = stateMachine.onConnectionAssigned(frame.connectionId, now)
                appendLog("dealer connected id=${frame.connectionId.take(8)}")
                applyConnectionEffects(effects)
                publishStatus()
            }
            is DealerFrame.ClusterUpdate -> handleClusterUpdate(frame, now)
            is DealerFrame.Request -> handleRemoteRequest(source, frame, now)
            is DealerFrame.Logout -> {
                appendLog("Spotify requested Connect logout for this session")
                val effects = stateMachine.onLogout()
                applyConnectionEffects(effects)
                publishStatus()
            }
            is DealerFrame.Other -> Unit
        }
    }

    private fun handleClusterUpdate(frame: DealerFrame.ClusterUpdate, nowMs: Long) {
        val delta = ClusterParser.parseDealerCluster(frame.root) ?: return
        lastClusterActiveDeviceId = delta.activeDeviceId
        // Learned here as well as from the Web API list: the cluster names every
        // device it mentions, and this is the path that decides a takeover.
        delta.deviceNames.forEach { (id, name) -> learnSibling(id, name) }

        val foreignChanged = delta.changedDeviceIds.any { id -> id !in ownIds && !id.startsWith("hobs_") }
        if (foreignChanged) {
            focusLossGuard.onForeignClusterActivity(nowMs)
        }

        val activeLabel = when {
            delta.activeDeviceId.isNullOrEmpty() -> "none"
            else -> clusterLabel(delta.activeDeviceId, delta.deviceNames)
        }
        val changedLabels = delta.changedDeviceIds.joinToString(",") { id -> clusterLabel(id, delta.deviceNames) }
        val clusterLine = "Connect cluster reason=${delta.updateReason} active=$activeLabel changed=$changedLabels"
        if (clusterLine != lastClusterLogLine || nowMs - lastClusterLogElapsedMs > 60_000L || foreignChanged) {
            lastClusterLogLine = clusterLine
            lastClusterLogElapsedMs = nowMs
            appendLog(clusterLine)
        }

        val currentSelected = selectedRemote
        if (currentSelected != null && TakeoverGuard.shouldClearSelectedRemote(
                activeDeviceId = delta.activeDeviceId,
                selectedRemoteId = currentSelected.deviceId,
                selectedSinceMs = currentSelected.selectedAtMs,
                nowMs = nowMs,
            )
        ) {
            appendLog("clearing selected remote device; active moved")
            selectedRemote = null
        }

        // The cluster names a device that is not the page while the
        // page holds playback and wavr is playing: the Spotify app
        // opening on this phone (a learned sibling, exempt from the
        // takeover pause below), its buds, or a stale claim by this
        // device itself. Krishna: Web Player pe rahe - re-assert the
        // page (spaced inside the mirror) instead of letting the
        // slot sit on the phone/Buds entry. Only while the page
        // actually holds, not while it is still landing.
        val clusterActiveId = delta.activeDeviceId
        if (mirrorHolds() && activePlay?.lastPlaying == true &&
            !clusterActiveId.isNullOrEmpty() &&
            clusterActiveId !in mirrorDeviceIds()
        ) {
            appendLog(
                "cluster active=${clusterLabel(clusterActiveId, delta.deviceNames)} " +
                    "while Web Player holds; re-asserting Web Player",
            )
            mirrorReassert()
            publishStatus()
            return
        }

        if (TakeoverGuard.shouldPauseLocalOnClusterChange(
                activeDeviceId = delta.activeDeviceId,
                ownDeviceIds = ownIds,
                // While the play count page holds playback this device reports itself inactive,
                // yet the song still plays here, so a takeover by another device still pauses it.
                isLocallyActive = (isDeviceActive || mirrorHolds() || mirrorWantsHold()) &&
                    activePlay != null,
                nowMs = nowMs,
                lastPutMs = lastPutElapsedMs,
            )
        ) {
            val settledFor = nowMs - activeClaimedElapsedMs
            if (settledFor in 0L until takeoverSettleMs) {
                // See [activeClaimedElapsedMs]: right after we take the slot the
                // cluster still describes the device that was active before us.
                // Spotishit stays put here, and so does wavr — no pause, no
                // handing the device over, and the presence keep-alive below
                // goes on asserting us.
                appendLog(
                    "ignoring a cluster takeover ${settledFor}ms after claiming the device " +
                        "(settle ${takeoverSettleMs}ms); staying active",
                )
                // Treated as a put of our own: we are asserting the device
                // right here, so the post-put grace starts now rather than
                // leaving the guard believing no put has ever happened.
                lastPutElapsedMs = nowMs
                reschedulePlayingRefreshIfNeeded(nowMs)
                return
            }
            if ((mirrorHolds() || mirrorWantsHold()) && activePlay?.lastPlaying == true) {
                // Krishna: bss Web Player pe rhe. The Spotify app opening
                // onto the buds must not pause wavr or steal the count;
                // the mirror re-asserts its page, spaced, for as long
                // as wavr keeps playing; pausing wavr hands it over.
                appendLog("playback moved while mirror holds; re-asserting Web Player, local keeps playing")
                mirrorReassert()
                publishStatus()
                return
            }
            appendLog("playback moved to another device; pausing local wavr")
            if (activePlay?.lastPlaying == true) {
                executeHostCommand(ConnectCommand(commandType = ConnectCommandType.PAUSE))
            }
            handedOff = true
            isDeviceActive = false
            cancelIdleTimer()
            cancelPlayingRefreshTimer()
            publishStatus()
        }
    }

    private fun clusterLabel(id: String, names: Map<String, String>): String {
        // Own devices named apart: "spotishit" for all three hid whether
        // the cluster's active device was the page (good) or this phone's
        // Connect device claiming the slot back (the card-killer).
        if (id == deviceId) return "wavr-connect"
        if (id in mirrorDeviceIds()) return "web-player"
        if (id in ownIds || id.startsWith("hobs_")) return "sibling"
        val name = names[id]
        val prefix = id.take(6)
        return if (name.isNullOrEmpty()) prefix else "$name:$prefix"
    }

    private fun handleRemoteRequest(
        source: DealerTransport,
        frame: DealerFrame.Request,
        nowMs: Long,
    ) {
        val currentSnapshot = try {
            latestSnapshot ?: hostControl?.currentSnapshot()
        } catch (_: Throwable) {
            latestSnapshot
        }
        val envelope = frame.envelope
        val resolvedCommand = envelope.resolveCommand(currentSnapshot)
        lastCommandDeviceId = envelope.sentByDeviceId
        lastCommandId = envelope.messageId

        // A pick (PLAY) carries its position and paused state to the host, which applies both
        // when it starts the song; nothing is applied later from here, so a refused pick leaves
        // nothing behind.
        val result = resolvedCommand?.let { executeHostCommand(it) }
        val handled = result?.isSuccess == true

        // The reason, not just the outcome (1.11.63). "handled=false" was all
        // the log said when Spotify sent a transfer and nothing happened on
        // this phone, which left "our player is not up" and "the command could
        // not be applied" looking the same.
        appendLog(
            "remote command endpoint=${envelope.endpoint} handled=$handled" +
                if (handled) "" else " (${result?.message?.takeIf { it.isNotBlank() } ?: "unmapped endpoint"})",
        )
        val replyJson = RemoteCommandParser.buildReplyJson(envelope.key, handled)
        source.send(replyJson)
        if (handled) {
            putDirty = true
            scheduleDebouncedPut(DELAYED_COMMAND_PUT_MS)
        }
    }

    private fun executeHostCommand(command: ConnectCommand): ConnectResult {
        val control = hostControl ?: return ConnectResult.failure("Host playback control unavailable")
        return try {
            when (command.commandType) {
                ConnectCommandType.PLAY -> control.playWithContext(
                    command.contextUri, command.trackUri, command.queueIndex, command.positionMs, command.boolValue,
                )
                ConnectCommandType.TRANSFER -> control.transferPlayback(
                    command.targetDeviceId, command.trackUri, command.positionMs, command.boolValue,
                )
                ConnectCommandType.SET_SHUFFLE -> control.setShuffle(command.boolValue)
                ConnectCommandType.SET_REPEAT -> control.setRepeatMode(command.intValue)
                ConnectCommandType.ALIGN_QUEUE -> control.alignQueue(command.queueTrackUris, command.queueIndex)
                else -> control.executeRemoteCommand(command)
            }
        } catch (error: Throwable) {
            ConnectResult.failure(error.message ?: "Host playback command failed")
        }
    }

    private fun handlePlaybackSnapshot(snapshot: ConnectSnapshot, nowMs: Long) {
        latestSnapshot = snapshot
        val playing = snapshot.state == ConnectPlaybackState.PLAYING
        val trackId = snapshot.spotifyTrackId?.takeIf { TrackUri.isValidTrackId(it) }
            ?: TrackUri.extractTrackId(snapshot.trackUri)
        val reportable = snapshot.reportableToExternalSync && trackId != null

        if (!playing && snapshot.pauseReason == ConnectPauseReason.AUDIO_FOCUS_LOSS) {
            focusLossGuard.onAudioFocusLost(nowMs)
            scheduleFocusCheck()
        }

        val currentRemote = selectedRemote
        if (currentRemote != null && TakeoverGuard.shouldReleaseRemoteOnLocalResume(
                isLocalPlaying = playing && reportable,
                selectedRemoteId = currentRemote.deviceId,
                selectedSinceMs = currentRemote.selectedAtMs,
                nowMs = nowMs,
            )
        ) {
            selectedRemote = null
            pauseRemote(currentRemote.deviceId)
        }

        val elapsed = if (lastSampleElapsedMs == 0L) {
            0L
        } else {
            (nowMs - lastSampleElapsedMs).coerceIn(0L, 3_000L)
        }
        lastSampleElapsedMs = nowMs

        val currentPlay = activePlay
        val restarted = currentPlay != null &&
            currentPlay.lastPositionMs > 20_000L &&
            snapshot.positionMs < 3_000L &&
            snapshot.durationMs > 0L &&
            currentPlay.lastPositionMs >= snapshot.durationMs - 4_000L

        if (currentPlay != null && (!reportable || currentPlay.trackId != trackId || restarted)) {
            appendLog("local track ended track=${currentPlay.trackId}")
            activePlay = null
        }

        var newlyStarted = false
        if (reportable && activePlay == null && (playing || snapshot.positionMs > 0L)) {
            handedOff = false
            newlyStarted = true
            val resolvedTrackId = requireNotNull(trackId)
            val contextUri = resolveContextUri(snapshot, resolvedTrackId)
            activePlay = ActivePlay(
                trackId = resolvedTrackId,
                playbackIdHex = SharedPreferencesConnectStorage.randomHex(16),
                contextUri = contextUri,
                snapshot = snapshot,
                positionTimestampMs = clockEpochMs(),
                totalPlayedMs = 0L,
                lastPositionMs = snapshot.positionMs,
                lastPlaying = playing,
                lastRendering = isRenderingLocally && playing,
            )
            putDirty = true
            cancelIdleTimer()
        }

        val active = activePlay
        if (active != null) {
            if (!newlyStarted) {
                val renderingNow = isRenderingLocally && playing
                if (renderingNow && active.lastRendering) {
                    val delta = snapshot.positionMs - active.lastPositionMs
                    if (delta in 0L..(elapsed + 3_500L)) {
                        active.totalPlayedMs += minOf(elapsed, delta)
                    }
                }
                val expectedPos = active.lastPositionMs + if (active.lastPlaying) elapsed else 0L
                if (abs(snapshot.positionMs - expectedPos) > 3_500L && active.lastPositionMs > 0L) {
                    putDirty = true
                }
                if (playing != active.lastPlaying && !handedOff) {
                    putDirty = true
                }
                if (snapshot.shuffleEnabled != active.snapshot.shuffleEnabled ||
                    snapshot.repeatMode != active.snapshot.repeatMode ||
                    snapshot.queueIndex != active.snapshot.queueIndex
                ) {
                    putDirty = true
                }
                // A lossless source swap reports PAUSED for a moment while the
                // same audio keeps coming. Publishing that as the transport
                // state is what made Spotify show a stopped track every few
                // seconds: the position moving is the truth, the flag is not.
                val positionAdvanced = snapshot.positionMs > active.lastPositionMs + 250L
                val believePlaying = playing || (positionAdvanced && !handedOff)
                // Store the believed state, not the transient PAUSED flag:
                // PutState reads snapshot.state, so a source-swap pause was
                // published to Spotify (and Discord's Spotify card) as a
                // real pause, then Playing again - the card flicker.
                active.snapshot = if (believePlaying && !playing) {
                    snapshot.copy(state = ConnectPlaybackState.PLAYING)
                } else snapshot
                active.contextUri = resolveContextUri(snapshot, active.trackId)
                active.positionTimestampMs = clockEpochMs()
                active.lastPositionMs = snapshot.positionMs
                val wasPlaying = active.lastPlaying
                active.lastPlaying = believePlaying
                active.lastRendering = renderingNow
                if (handedOff && playing && !wasPlaying) {
                    handedOff = false
                    putDirty = true
                }
            }
            // Spotishit: only playback makes this phone the active device.
            // A paused song merely shown here claimed the slot as
            // "Paused <phone>", the cluster stayed on it, and the page /
            // Discord card never got the slot. While the mirror holds or
            // wants it, the flag is forced down here too, not only in
            // onMirrorChanged (a claim made between tracks must not live).
            if (mirrorHolds() || mirrorWantsHold()) {
                if (isDeviceActive) {
                    isDeviceActive = false
                    cancelPlayingRefreshTimer()
                    putDirty = true
                }
            } else if (active.lastPlaying && !isDeviceActive && !handedOff) {
                isDeviceActive = true
                activeSinceEpochMs = clockEpochMs()
                activeClaimedElapsedMs = clockElapsedMs()
                putDirty = true
            }
            cancelIdleTimer()
        } else {
            if (isDeviceActive && idleFuture == null) {
                idleFuture = executor.schedule({
                    if (shutDown) return@schedule
                    if (isDeviceActive && activePlay == null) {
                        isDeviceActive = false
                        idleFuture = null
                        sendPutState(PutStateReason.BECAME_INACTIVE, isActive = false)
                        reschedulePlayingRefreshIfNeeded(clockElapsedMs())
                        publishStatus()
                    }
                }, IDLE_INACTIVE_DELAY_MS, TimeUnit.MILLISECONDS)
            }
        }

        if (stateMachine.state is DealerConnectionState.Connected && putDirty) {
            scheduleDebouncedPut(DEBOUNCE_PUT_DELAY_MS)
        }
        reschedulePlayingRefreshIfNeeded(nowMs)
        publishStatus()
    }

    private fun resolveContextUri(snapshot: ConnectSnapshot, trackId: String): String {
        val extraContext = snapshot.contextUri?.trim()
        return if (!extraContext.isNullOrEmpty()) extraContext else "${TrackUri.TRACK_PREFIX}$trackId"
    }

    private fun scheduleDebouncedPut(delayMs: Long) {
        if (stateMachine.state !is DealerConnectionState.Connected) return
        // While the page holds/wants the slot this device is inactive and
        // stays silent (Spotishit keepConnection returns when not active):
        // every dirty snapshot (queue/shuffle/position jump/playing flip)
        // was another inactive PLAYER_STATE_CHANGED on spclient, competing
        // with the mirror's play command until it was rate limited.
        // putDirty stays set, so releasing the mirror flushes one state.
        // A lost/refused state is still resent on the ping beat.
        if ((mirrorHolds() || mirrorWantsHold()) && !isDeviceActive) return
        // Spotishit sends the inactive state while the page holds the
        // slot (isActive=false, flag down). Silencing these puts kept a
        // stale server-side active claim alive when the one immediate
        // inactive put was refused or the dealer was down: cluster stayed
        // on this phone paused, page landed but never held, no card.
        val sinceLast = clockElapsedMs() - lastPutElapsedMs
        if (sinceLast >= DEBOUNCE_PUT_DELAY_MS && delayMs == DEBOUNCE_PUT_DELAY_MS) {
            debouncePutFuture?.cancel(false)
            debouncePutFuture = null
            sendPutState(PutStateReason.PLAYER_STATE_CHANGED, isActive = isDeviceActive && activePlay != null)
            return
        }
        debouncePutFuture?.cancel(false)
        debouncePutFuture = executor.schedule({
            debouncePutFuture = null
            if (!shutDown && putDirty && stateMachine.state is DealerConnectionState.Connected) {
                sendPutState(PutStateReason.PLAYER_STATE_CHANGED, isActive = isDeviceActive && activePlay != null)
            }
        }, delayMs, TimeUnit.MILLISECONDS)
    }

    private fun sendPutState(
        reason: PutStateReason,
        isActive: Boolean,
        explicitConnectionId: String? = null,
    ) {
        val connId = explicitConnectionId ?: (stateMachine.state as? DealerConnectionState.Connected)?.connectionId ?: return
        val token = tokenProvider.currentToken() ?: return
        putDirty = false
        lastPutElapsedMs = clockElapsedMs()
        // Kill the claim at the wire, whatever path asked: while the page
        // holds/wants the slot no PutState from this device may say
        // active (refresh timer, focus resume, device-type change and
        // dealer re-register all bypassed the snapshot guard). BECAME_
        // INACTIVE while a track is current is answered HTTP 422, so the
        // inactive state goes as PLAYER_STATE_CHANGED (Spotishit).
        val mirrorOwns = mirrorHolds() || mirrorWantsHold()
        if (mirrorOwns) isDeviceActive = false
        val effectiveActive = isActive && !mirrorOwns
        val effectiveReason = if (mirrorOwns && reason == PutStateReason.BECAME_INACTIVE) {
            PutStateReason.PLAYER_STATE_CHANGED
        } else {
            reason
        }

        val active = activePlay
        val nowEpoch = clockEpochMs()
        val descriptor = ConnectStateProto.DeviceDescriptor(
            deviceId = deviceId,
            sessionId = sessionId,
            displayName = displayName,
            clientId = ClientTokenClient.DEFAULT_WEB_CLIENT_ID,
            softwareVersion = softwareVersion,
            deviceType = ConnectDeviceType.fromPreference(storage.getDeviceTypePreference()),
            manufacturer = manufacturer,
            model = model,
        )
        val activeState = if (effectiveActive && active != null) {
            ConnectStateProto.ActivePlayerState(
                snapshot = active.snapshot,
                trackId = active.trackId,
                playbackIdHex = active.playbackIdHex,
                contextUri = active.contextUri,
                positionTimestampMs = active.positionTimestampMs,
                activeSinceMs = activeSinceEpochMs,
                totalPlayedMs = active.totalPlayedMs,
            )
        } else {
            null
        }
        val payload = ConnectStateProto.buildPutState(
            device = descriptor,
            reason = effectiveReason,
            messageId = ++putMessageCounter,
            nowMs = nowEpoch,
            isActive = effectiveActive && activeState != null,
            playerState = activeState,
            lastCommandDeviceId = lastCommandDeviceId,
            lastCommandId = lastCommandId,
        )

        val url = "${ConnectHttpClient.SPCLIENT_BASE}connect-state/v1/devices/$deviceId"
        try {
            val response = httpClient.requestProtobuf(
                method = "PUT",
                url = url,
                token = token,
                body = payload,
                connectionId = connId,
            )
            if (response.isSuccess) {
                lostReason = null
                lostStates = 0
                val activeDevice = ConnectStateProto.parseActiveDeviceId(response.body)
                appendLog(
                    "PutState ${effectiveReason.label} ok active=$effectiveActive clusterActive=" +
                        when {
                            activeDevice == null -> "none"
                            activeDevice == deviceId -> "self"
                            else -> "other"
                        },
                )
                if (effectiveReason == PutStateReason.NEW_DEVICE) appendLog("device registered")
                return
            }
            // Refused (422 included): the state is owed again, bounded
            // resends on the ping beat (Spotishit keepConnection). The
            // old code dropped it, so a refused inactive state left the
            // cluster on this phone and the card absent.
            appendLog("PutState ${effectiveReason.label} HTTP ${response.code}; will resend")
        } catch (error: Throwable) {
            appendLog("PutState ${effectiveReason.label} failed ${error.javaClass.simpleName}; will resend")
        }
        if (lostReason != PutStateReason.NEW_DEVICE) lostReason = effectiveReason
        lostStates++
    }

    private fun startPingTimer() {
        pingFuture?.cancel(false)
        pingFuture = executor.scheduleWithFixedDelay({
            if (!shutDown && stateMachine.state is DealerConnectionState.Connected) {
                liveSocket?.send("{\"type\":\"ping\"}")
                val lost = lostReason.takeIf { lostStates <= LOST_STATE_REPEATS }
                if (lost != null) {
                    val reason = if (lost == PutStateReason.NEW_DEVICE) {
                        lost
                    } else {
                        PutStateReason.PLAYER_STATE_CHANGED
                    }
                    sendPutState(reason, isActive = isDeviceActive && activePlay != null)
                }
            }
        }, DEALER_PING_INTERVAL_MS, DEALER_PING_INTERVAL_MS, TimeUnit.MILLISECONDS)
    }

    /**
     * Keeps this device's Connect presence fresh.
     *
     * Not only while it is the active player: a device that has handed playback
     * to another one stops sending anything at all, and Spotify's cluster entry
     * for it then expires — the device vanishes from every other app's list and
     * does not come back until something re-registers it. That is what a device
     * log showed after a takeover: pause in Spotify, resume in wavr, open Spotify
     * again, and this phone is no longer a device there at all.
     *
     * So the refresh is a presence keep-alive while the dealer is up, and it says
     * what is actually true: active only while this phone is the one playing.
     */
    private fun reschedulePlayingRefreshIfNeeded(nowMs: Long) {
        // Spotishit's condition, and the guard against fighting another device:
        // the assertion only runs while this device believes it is the active
        // player and is actually playing. The moment the cluster names another
        // device the takeover handler clears isDeviceActive (and pauses), so a
        // laptop that starts playing is not dragged back every 45 seconds.
        // No screen gate (Spotishit keepConnection has none): phone locked
        // and music playing is exactly when presence must stay fresh.
        val shouldKeepAlive = !shutDown &&
            stateMachine.state is DealerConnectionState.Connected &&
            isDeviceActive &&
            !handedOff &&
            !mirrorHolds() && !mirrorWantsHold() &&
            activePlay?.lastPlaying == true
        if (!shouldKeepAlive) {
            cancelPlayingRefreshTimer()
            return
        }
        if (playingRefreshFuture != null && !playingRefreshFuture!!.isCancelled) return
        val initialDelay = (ACTIVE_REFRESH_INTERVAL_MS - (nowMs - lastPutElapsedMs)).coerceIn(1_000L, ACTIVE_REFRESH_INTERVAL_MS)
        playingRefreshFuture = executor.scheduleWithFixedDelay({
            if (!shutDown && isDeviceActive &&
                !handedOff && !mirrorHolds() && !mirrorWantsHold() &&
                activePlay?.lastPlaying == true
            ) {
                // Spotishit sends the flag, never a hardcoded true: a
                // hardcoded active refresh re-claimed the slot from the
                // Web Player page every 45s.
                sendPutState(
                    PutStateReason.PLAYER_STATE_CHANGED,
                    isActive = isDeviceActive && activePlay != null,
                )
            } else {
                cancelPlayingRefreshTimer()
            }
        }, initialDelay, ACTIVE_REFRESH_INTERVAL_MS, TimeUnit.MILLISECONDS)
    }

    private fun scheduleFocusCheck() {
        focusCheckFuture?.cancel(false)
        focusCheckFuture = executor.schedule({
            if (shutDown) return@schedule
            // A handoff is exactly when this matters, and excluding it was why
            // the resume could never fire in the case it exists for: we had
            // already paused and marked ourselves inactive, so connectPlaying
            // was false by the time the check ran, and the only thing left to
            // do with a coinciding cluster change was to pause again. That is
            // the pause, resume once, pause again in his log.
            val connectPlaying = (isDeviceActive || handedOff) && activePlay?.lastPlaying == true
            val otherAudio = hostControl?.isOtherAudioActive() == true
            if (focusLossGuard.evaluateResume(clockElapsedMs(), connectPlaying, otherAudioActive = otherAudio)) {
                appendLog("resuming playback after transient audio focus loss")
                executeHostCommand(ConnectCommand(commandType = ConnectCommandType.RESUME))
                // Spotishit resumes only; it never claims the device here.
                // The claim this used to make bypassed the mirror guard and
                // took the slot back from the Web Player page. The next
                // playing snapshot claims normally when no mirror holds.
                handedOff = false
                putDirty = true
                if (!mirrorHolds() && !mirrorWantsHold()) {
                    scheduleDebouncedPut(DEBOUNCE_PUT_DELAY_MS)
                }
                reschedulePlayingRefreshIfNeeded(clockElapsedMs())
                publishStatus()
            }
        }, FocusLossGuard.FOCUS_CHECK_DELAY_MS, TimeUnit.MILLISECONDS)
    }

    private fun handleHttpAuthRejection(rejectedBearer: String, code: Int) {
        if (shutDown) return
        appendLog("HTTP $code auth rejected")
        tokenProvider.markRejected(rejectedBearer)
        val refreshed = tokenProvider.refreshToken(rejectedBearer)
        if (refreshed != null && refreshed.accessToken != rejectedBearer) {
            evaluateConnection(clockElapsedMs())
            return
        }
        val effects = stateMachine.onAuthRejected()
        applyConnectionEffects(effects)
        publishStatus()
    }

    private fun fetchObserverCluster(token: SpotifyToken): ClusterSnapshot? {
        val connId = (stateMachine.state as? DealerConnectionState.Connected)?.connectionId
        val body = "{\"member_type\":\"CONNECT_STATE\",\"device\":{\"device_info\":{\"capabilities\":{\"can_be_player\":false,\"hidden\":true,\"needs_full_player_state\":true}}}}"
        val url = "${ConnectHttpClient.SPCLIENT_BASE}connect-state/v1/devices/$observerId"
        return try {
            val response = httpClient.requestJson(
                method = "PUT",
                url = url,
                token = token,
                jsonBody = body,
                connectionId = connId,
            )
            if (!response.isSuccess) return null
            val root = JsonCodec.parseObjectOrNull(String(response.body, StandardCharsets.UTF_8)) ?: return null
            ClusterParser.parseObserverSnapshot(root, ownIds)
        } catch (_: Throwable) {
            null
        }
    }

    private fun releaseObserverAsync() {
        val token = tokenProvider.currentToken() ?: return
        val connId = (stateMachine.state as? DealerConnectionState.Connected)?.connectionId
        val url = "${ConnectHttpClient.SPCLIENT_BASE}connect-state/v1/devices/$observerId"
        try {
            httpClient.requestJson(method = "DELETE", url = url, token = token, connectionId = connId)
        } catch (_: Throwable) {
        }
    }

    private fun sendSpclientPlayCommand(
        token: SpotifyToken,
        targetDeviceId: String,
        trackId: String?,
        positionMs: Long,
    ): ConnectResult {
        val connId = (stateMachine.state as? DealerConnectionState.Connected)?.connectionId
        val commandObj = if (trackId != null) {
            val uri = "${TrackUri.TRACK_PREFIX}$trackId"
            val options = mutableMapOf<String, Any?>(
                "license" to "on-demand",
                "skip_to" to JsonCodec.obj("track_uri" to uri),
                "player_options_override" to JsonCodec.obj(),
            )
            if (positionMs > 1_500L) {
                options["seek_to"] = positionMs
            }
            JsonCodec.obj(
                "endpoint" to "play",
                "context" to JsonCodec.obj("uri" to uri, "url" to "context://$uri", "metadata" to JsonCodec.obj()),
                "play_origin" to JsonCodec.obj("feature_identifier" to "spotishit", "feature_version" to "connect"),
                "options" to JsonCodec.obj(*options.map { it.key to it.value }.toTypedArray()),
            )
        } else {
            JsonCodec.obj("endpoint" to "transfer")
        }
        val url = "${ConnectHttpClient.SPCLIENT_BASE}connect-state/v1/player/command/from/$observerId/to/$targetDeviceId"
        val payload = JsonCodec.stringify(JsonCodec.obj("command" to commandObj))
        return executeControlHttp(method = "POST", url = url, token = token, body = payload, connId = connId, includeClientToken = true)
    }

    private fun sendWebApiTransfer(
        token: SpotifyToken,
        targetDeviceId: String,
        trackId: String?,
        positionMs: Long,
    ): ConnectResult {
        val encoded = URLEncoder.encode(targetDeviceId, StandardCharsets.UTF_8.name())
        return if (trackId != null) {
            val body = JsonCodec.stringify(
                JsonCodec.obj(
                    "uris" to JsonCodec.arr("${TrackUri.TRACK_PREFIX}$trackId"),
                    "position_ms" to positionMs.coerceAtLeast(0L),
                ),
            )
            executeControlHttp(
                method = "PUT",
                url = "${ConnectHttpClient.WEB_API_PLAYER_BASE}/play?device_id=$encoded",
                token = token,
                body = body,
                connId = null,
                includeClientToken = false,
            )
        } else {
            val body = JsonCodec.stringify(
                JsonCodec.obj(
                    "device_ids" to JsonCodec.arr(targetDeviceId),
                    "play" to true,
                ),
            )
            executeControlHttp(
                method = "PUT",
                url = ConnectHttpClient.WEB_API_PLAYER_BASE,
                token = token,
                body = body,
                connId = null,
                includeClientToken = false,
            )
        }
    }

    private fun sendSpclientPauseCommand(token: SpotifyToken, targetDeviceId: String): ConnectResult {
        val connId = (stateMachine.state as? DealerConnectionState.Connected)?.connectionId
        val url = "${ConnectHttpClient.SPCLIENT_BASE}connect-state/v1/player/command/from/$observerId/to/$targetDeviceId"
        val body = JsonCodec.stringify(JsonCodec.obj("command" to JsonCodec.obj("endpoint" to "pause")))
        return executeControlHttp(method = "POST", url = url, token = token, body = body, connId = connId, includeClientToken = true)
    }

    private fun sendWebApiPause(token: SpotifyToken, targetDeviceId: String): ConnectResult {
        val encoded = URLEncoder.encode(targetDeviceId, StandardCharsets.UTF_8.name())
        return executeControlHttp(
            method = "PUT",
            url = "${ConnectHttpClient.WEB_API_PLAYER_BASE}/pause?device_id=$encoded",
            token = token,
            body = "",
            connId = null,
            includeClientToken = false,
        )
    }

    private fun executeControlHttp(
        method: String,
        url: String,
        token: SpotifyToken,
        body: String?,
        connId: String?,
        includeClientToken: Boolean,
    ): ConnectResult {
        return try {
            val response = httpClient.requestJson(
                method = method,
                url = url,
                token = token,
                jsonBody = body,
                connectionId = connId,
                includeClientToken = includeClientToken,
            )
            when {
                response.isSuccess -> ConnectResult.ok()
                response.code == 401 || response.code == 403 -> ConnectResult.failure(
                    "Spotify authorization required (HTTP ${response.code})",
                )
                response.code == 429 -> ConnectResult.failure(
                    "Rate limited by Spotify Connect",
                    retryable = true,
                    retryAfterMs = response.retryAfterSeconds.coerceAtLeast(1L) * 1000L,
                )
                response.code == 404 -> ConnectResult.failure("Remote device not found")
                else -> ConnectResult.failure(
                    "Connect command failed (HTTP ${response.code})",
                    retryable = response.code >= 500,
                )
            }
        } catch (error: Throwable) {
            ConnectResult.failure(error.message ?: "Network failure", retryable = true)
        }
    }

    private fun publishStatus() {
        val next = computeConnectStatus()
        if (next == currentStatus) return
        currentStatus = next
        onStatusChanged?.invoke(next)
    }

    private fun computeConnectStatus(): ConnectStatus {
        val snapshot = latestSnapshot
        val connState = stateMachine.state
        val ready = connState is DealerConnectionState.Connected
        val authenticated = tokenProvider.currentToken() != null &&
            connState !is DealerConnectionState.WaitingForAuth &&
            connState !is DealerConnectionState.LoggedOut

        val (text, badge) = when (connState) {
            is DealerConnectionState.Disabled -> "Off" to ConnectBadgeLevel.NEUTRAL
            is DealerConnectionState.WaitingForAuth -> connState.reason to ConnectBadgeLevel.WARN
            is DealerConnectionState.LoggedOut -> "Signed out for this session" to ConnectBadgeLevel.WARN
            is DealerConnectionState.Connecting -> "Connecting to Spotify" to ConnectBadgeLevel.NEUTRAL
            is DealerConnectionState.BackoffWaiting -> "Reconnecting to Spotify" to ConnectBadgeLevel.WARN
            is DealerConnectionState.Connected -> {
                val reportable = snapshot != null &&
                    snapshot.reportableToExternalSync &&
                    (snapshot.spotifyTrackId != null || TrackUri.extractTrackId(snapshot.trackUri) != null)
                when {
                    handedOff -> "Playback moved to another device" to ConnectBadgeLevel.OK
                    snapshot != null && !snapshot.reportableToExternalSync && snapshot.trackUri != null ->
                        "Playing from ${snapshot.providerLabel.ifBlank { "external source" }} · not shared" to ConnectBadgeLevel.NEUTRAL
                    !reportable -> "Connected · Ready for Connect playback" to ConnectBadgeLevel.OK
                    activePlay?.lastPlaying == true && (mirrorHolds() || mirrorWantsHold()) ->
                        "Playing on Spotify as Web Player" to ConnectBadgeLevel.OK
                    activePlay?.lastPlaying == true -> "Playing on Spotify as $displayName" to ConnectBadgeLevel.OK
                    !isDeviceActive && !mirrorHolds() && !mirrorWantsHold() ->
                        "Connected · Ready for Connect playback" to ConnectBadgeLevel.OK
                    else -> "Paused on Spotify as $displayName" to ConnectBadgeLevel.OK
                }
            }
        }

        val label = if (ready && activePlay != null) displayName else null
        return ConnectStatus(
            ready = ready,
            authenticated = authenticated,
            statusText = text,
            nowPlayingLabel = label,
            badgeLevel = badge,
        )
    }

    private fun closeLiveSocket() {
        liveSocket?.close()
        liveSocket = null
    }

    private fun cancelIdleTimer() {
        idleFuture?.cancel(false)
        idleFuture = null
    }

    private fun cancelPlayingRefreshTimer() {
        playingRefreshFuture?.cancel(false)
        playingRefreshFuture = null
    }

    private fun cancelConnectionScopedTimers() {
        pingFuture?.cancel(false)
        pingFuture = null
        debouncePutFuture?.cancel(false)
        debouncePutFuture = null
        cancelIdleTimer()
        cancelPlayingRefreshTimer()
    }

    private fun cancelAllTimers() {
        retryFuture?.cancel(false)
        retryFuture = null
        focusCheckFuture?.cancel(false)
        focusCheckFuture = null
        authRetryFuture?.cancel(false)
        authRetryFuture = null
        cancelConnectionScopedTimers()
    }

    private fun appendLog(line: String) {
        val formatted = String.format(Locale.US, "%tT %s", clockEpochMs(), line)
        synchronized(logRing) {
            logRing.addLast(formatted)
            while (logRing.size > MAX_LOG_ENTRIES) {
                logRing.removeFirst()
            }
        }
        // Every line reaches TrackLog. This used to be a whitelist with an
        // `else -> null`, so the lines that explain a failure - "dealer closed
        // reason", "PutState NEW_DEVICE HTTP 403", "HTTP 401 auth rejected" -
        // were the exact ones a device log never showed.
        try {
            com.music.wavr.data.TrackLog.i(
                "WavrConnect",
                String.format(Locale.US, "%tT %s", clockEpochMs(), line),
            )
        } catch (_: Throwable) {
        }
    }

    companion object {
        const val DEBOUNCE_PUT_DELAY_MS: Long = 400L
        const val DELAYED_COMMAND_PUT_MS: Long = 600L
        const val IDLE_INACTIVE_DELAY_MS: Long = 10_000L
        const val DEALER_PING_INTERVAL_MS: Long = 30_000L
        const val ACTIVE_REFRESH_INTERVAL_MS: Long = 45_000L
        const val LOST_STATE_REPEATS: Int = 3
        const val AUTH_RETRY_MS: Long = 15_000L
        private const val MAX_LOG_ENTRIES = 60
    }
}
