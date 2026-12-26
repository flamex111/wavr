/*
 * Ported from Spotishit's ConnectManager (github.com/obeliskbots/spotishit,
 * AGPL-3.0) with the author's permission. Slimmed to wavr's needs: register
 * as a Spotify Connect device (Spotishit registers one too - removing
 * it would lose dealer commands and takeover detection), report what
 * it plays, and obey the transport commands Spotify's own apps send
 * back. The device registers as "wavr", never under the phone's
 * name, and stays inactive while the Web Player mirror counts.
 */
package com.music.wavr.data.spotify.connect

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.music.wavr.BuildConfig
import com.music.wavr.data.TrackLog as Log
import com.music.wavr.data.spotify.connect.auth.ClientTokenClient
import com.music.wavr.data.spotify.connect.auth.WavrSpotifyTokenProvider
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Application-scoped entry point for Spotify Connect. Call [init] once from the
 * application; everything else is safe to call from any thread.
 */
object SpotifyConnect {

    private const val TAG = "SpotifyConnect"
    private const val PREFS_NAME = "wavr_spotify_connect"
    private const val SAMPLE_INTERVAL_MS = 1_000L

    private val lock = Any()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile private var storage: SharedPreferencesConnectStorage? = null
    @Volatile private var host: WavrConnectHost? = null
    @Volatile private var coordinator: ConnectSessionCoordinator? = null
    @Volatile private var sampling = false
    @Volatile private var watching = false
    private val scope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default,
    )

    private val sampleTick = object : Runnable {
        override fun run() {
            val h = host ?: return
            val c = coordinator ?: return
            val snapshot = runCatching { h.currentSnapshot() }
                .onFailure { Log.w(TAG, "snapshot failed: ${it.message}") }
                .getOrNull()
            if (snapshot != null) {
                runCatching { c.onPlaybackSnapshot(snapshot) }
                    .onFailure { Log.w(TAG, "snapshot failed: ${it.message}") }
                // Spotishit feeds its play-count mirror this same snapshot
                // about once a second (PlayCountMirror.onLocal). wavr only
                // told the mirror on a play/pause flip, with the row's own
                // spotifyId - null for a YouTube row whose id the resolver
                // above only lands a tick later - so the mirror skipped
                // once and was never asked again: no page, no landed, no
                // Recents count (Supreme, 1.11.71 log). The snapshot is
                // where the resolved id and the live position are.
                runCatching {
                    com.music.wavr.data.spotify.SpotifyPlayMirror.onTrackCurrent(
                        snapshot.spotifyTrackId,
                        isPlaying = snapshot.state == ConnectPlaybackState.PLAYING,
                        positionMs = snapshot.positionMs,
                    )
                }.onFailure { Log.w(TAG, "mirror tick failed: ${it.message}") }
            }
            // 1s while playing (the mirror aligns on this tick); 5s
            // otherwise — an idle/paused service waking every second
            // forever is pure battery cost.
            val interval = if (snapshot?.state == ConnectPlaybackState.PLAYING) {
                SAMPLE_INTERVAL_MS
            } else {
                SAMPLE_INTERVAL_MS * 5
            }
            if (sampling) mainHandler.postDelayed(this, interval)
        }
    }

    /** Identifies this build in the in-app log, so a device log says which one ran. */
    const val BUILD_MARKER = "connect-port-4"

    @JvmStatic
    fun init(context: Context) {
        val app = context.applicationContext
        // First line, before anything that can fail: a device log with no
        // SpotifyConnect lines at all is otherwise indistinguishable from a
        // build that never carried the port.
        Log.i(
            TAG,
            "START build=$BUILD_MARKER spotifyMode=${SpotifyMode.enabled(app)} " +
                "sessionCookie=${if (com.music.wavr.data.settings.AppSettings.spotifySpdcToken.value.isNotBlank()) "present" else "absent"}",
        )
        synchronized(lock) {
            if (coordinator != null) return
            val prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val store = SharedPreferencesConnectStorage(prefs)
            storage = store
            val clientToken = ClientTokenClient(
                store = store,
                softwareVersion = "${BuildConfig.VERSION_NAME}.wavr",
            )
            val bridge = WavrConnectHost(app)
            host = bridge
            val coord = ConnectSessionCoordinator(
                storage = store,
                tokenProvider = WavrSpotifyTokenProvider(app),
                clientTokenClient = clientToken,
                softwareVersion = BuildConfig.VERSION_NAME,
                // "wavr", not the phone's name: the Nothing Phone (2a)
                // entry Krishna kept seeing connecting instead of the
                // Web Player. The phone name is passed only so a
                // sibling Spotify app on this handset is recognised.
                displayName = "wavr",
                siblingName = ConnectDeviceName.of(app),
                isModeEnabled = { SpotifyMode.enabled(app) },
                // Spotishit wires both of these in ConnectManager; the port
                // had the parameters and never passed them, so the mirror
                // page's device read as a foreign takeover and local
                // playback paused itself.
                mirrorHolds = { com.music.wavr.data.spotify.SpotifyPlayMirror.holds },
                mirrorWantsHold = { com.music.wavr.data.spotify.SpotifyPlayMirror.wantsHold },
                mirrorReassert = { com.music.wavr.data.spotify.SpotifyPlayMirror.onForeignTakeover() },
                mirrorDeviceIds = { com.music.wavr.data.spotify.SpotifyPlayMirror.deviceIds },
            )
            coordinator = coord
            coord.initialize(control = bridge) { status ->
                Log.d(TAG, "status: ${status.statusText} ready=${status.ready} auth=${status.authenticated}")
            }
            startSampling()
            Log.i(TAG, "INIT device='wavr' enabled=${SpotifyMode.enabled(app)} storeEnabled=${store.isConnectEnabled()} build=$BUILD_MARKER")
            watchSpotifySession(app)
            probeOnce(clientToken, coord)
        }
    }

    /**
     * Re-arms the coordinator whenever the Spotify side changes underneath it:
     * the session cookie appearing after a sign-in, the catalogue switch being
     * turned on, or either going away. Without this the manager evaluated once
     * at process start and, on a first launch with no session yet, stayed idle
     * for the rest of the process with nothing in the log to say why.
     */
    private fun watchSpotifySession(context: Context) {
        if (watching) return
        watching = true
        scope.launch {
            combine(
                com.music.wavr.data.settings.AppSettings.spotifySpdcToken,
                com.music.wavr.data.settings.AppSettings.spotifyPrimaryCatalog,
            ) { cookie, catalogue -> (cookie.isNotBlank()) to catalogue }
                .distinctUntilChanged()
                .collect { (hasSession, catalogue) ->
                    Log.i(
                        TAG,
                        "STATE sessionCookie=${if (hasSession) "present" else "absent"} " +
                            "catalogue=$catalogue enabled=${SpotifyMode.enabled(context)}",
                    )
                    coordinator?.onAuthenticationOrModeChanged()
                }
        }
    }

    /**
     * One deliberate, logged probe of the two credentials Connect needs, so a
     * single device run says whether the failure is "no bearer", "no
     * client-token", or "both fine and Spotify still does not list us". Runs
     * once per process, after the WebView harvest has had time to finish.
     */
    private fun probeOnce(clientToken: ClientTokenClient, coord: ConnectSessionCoordinator) {
        scope.launch {
            kotlinx.coroutines.delay(8_000)
            val bearer = runCatching {
                runBlocking(kotlinx.coroutines.Dispatchers.IO) {
                    com.music.wavr.data.canvas.SpotifyToken.accessToken()
                }
            }.getOrNull()
            Log.i(TAG, "PROBE bearer=${if (bearer.isNullOrBlank()) "absent" else "len=${bearer.length}"}")
            val ct = runCatching { clientToken.getOrFetch() }.getOrNull()
            Log.i(TAG, "PROBE clientToken=${if (ct.isNullOrBlank()) "absent" else "len=${ct.length}"}")
            val status = coord.queryStatus()
            Log.i(TAG, "PROBE status ready=${status.ready} auth=${status.authenticated} text='${status.statusText}'")
            coord.logsSnapshot().takeLast(6).forEach { Log.i(TAG, "PROBE coord: $it") }
        }
    }

    private fun startSampling() {
        if (sampling) return
        sampling = true
        mainHandler.postDelayed(sampleTick, SAMPLE_INTERVAL_MS)
    }

    @JvmStatic
    fun onAuthChanged(context: Context) {
        init(context)
        coordinator?.onAuthenticationOrModeChanged()
    }

    /**
     * A fresh Spotify bearer exists — minted by the token path, not by us. Wake
     * the coordinator so the dealer opens now.
     *
     * WaitingForAuth schedules no retry of its own, so without this signal a
     * token that arrives after the one evaluate the app makes at cold start
     * leaves the device unregistered for the rest of the process. Spotishit
     * calls its equivalent from its token provider on every fresh mint; the
     * port had lost it.
     */
    /** See [ConnectSessionCoordinator.onMirrorChanged]. */
    @JvmStatic
    fun onMirrorChanged() {
        coordinator?.onMirrorChanged()
    }

    @JvmStatic
    fun onTokenAvailable() {
        coordinator?.onAuthenticationOrModeChanged()
    }

    @JvmStatic
    fun onScreenStateChanged(interactive: Boolean) {
        coordinator?.onScreenStateChanged(interactive)
    }

    @JvmStatic
    fun isEnabled(context: Context): Boolean {
        val store = storage ?: SharedPreferencesConnectStorage(
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
        )
        return store.isConnectEnabled()
    }

    @JvmStatic
    fun setEnabled(context: Context, enabled: Boolean) {
        init(context)
        coordinator?.setConnectEnabled(enabled)
    }

    @JvmStatic
    fun queryStatus(): ConnectStatus = coordinator?.queryStatus() ?: ConnectStatus()

    @JvmStatic
    fun getRemoteDevices(): List<ConnectDevice> = coordinator?.getRemoteDevices().orEmpty()

    @JvmStatic
    fun logs(): List<String> = coordinator?.logsSnapshot().orEmpty()

    /** Spotishit ConnectManager.playOnMirrorDevice: start the song on the mirror page device. */
    fun playOnMirrorDevice(pageDeviceId: String, trackId: String, positionMs: Long): ConnectResult =
        coordinator?.playOnMirrorDevice(pageDeviceId, trackId, positionMs)
            ?: ConnectResult.failure("Connect not ready")

    /** Hands playback to another device on the account, as Spotify's own picker does. */
    @JvmStatic
    fun transferTo(deviceId: String): ConnectResult {
        val c = coordinator ?: return ConnectResult.failure("Connect is not initialized")
        val snap = host?.currentSnapshot()
        return c.transferToRemote(deviceId, snap?.spotifyTrackId.orEmpty(), snap?.positionMs ?: 0L)
    }

    @JvmStatic
    fun reconnect() {
        coordinator?.reconnectNow()
    }
}
