package com.music.wavr.data.spotify

import android.annotation.SuppressLint
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.music.wavr.data.TrackLog as Log
import com.music.wavr.data.settings.AppSettings
import com.music.wavr.data.web.QuietWebChromeClient

/**
 * Play-count mirroring, the Spotishit mechanism reimplemented (Spotishit by
 * obeliskbots, AGPL-3.0 — idea credited, no code copied): while wavr plays
 * a track, a hidden Spotify Web Player plays the same track muted, so
 * Spotify's own player registers the listen on the account.
 *
 * Honest limits, also stated in the settings UI: this is mirroring, not a
 * guarantee. wavr cannot prove Spotify counted any given play (the web
 * player may refuse, throttle, or require interaction), and Spotify's
 * terms may treat automated playback as misuse. It only runs when the
 * listener leaves [AppSettings.spotifyPlayCountMirror] on, only for tracks
 * that carry a Spotify id, and it never touches wavr's own audio.
 */
object SpotifyPlayMirror {
    private const val TAG = "SpotifyPlayMirror"

    /** Name the page device registers under. It used to be the phone's
     *  Connect name (Nothing Phone (2a)), so even a correctly
     *  registered web device read as the phone in Spotify's device
     *  list and could not be told apart from wavr's own Connect
     *  device. A desktop web player registers as this. */
    private const val PAGE_DEVICE_NAME = "Web Player (Chrome)"

    /** A shell load / loaded shell younger than this is waited on,
     *  never reloaded; older than this with no device it is stale. */
    private const val SHELL_STALE_MS = 20_000L

    /** Continuous local idle before Catchup may take the page. */
    private const val CATCHUP_IDLE_GRACE_MS = 30_000L

    @Volatile private var appContext: Context? = null

    private val mainHandler = Handler(Looper.getMainLooper())

    /** How often the page is asked what it is doing. */
    /** Device-id fallback probe only (page state arrives by event), so
     *  this can be slow: battery over immediacy. */
    private const val PROBE_INTERVAL_MS = 15_000L

    /** A stopped mirror keeps its page this long before unloading it. */
    private const val IDLE_UNLOAD_MS = 180_000L
    private var webView: WebView? = null
    private var mirroredTrackId: String? = null
    private var wantPlaying = false
    private var mirroredPositionMs = 0L

    /** The page's own clock, as last probed. -1 means it has no media element yet. */
    private var pagePositionMs = -1L
    private var pageDurationMs = 0L
    private var pagePaused = true
    private var pageBuffering = false
    /** Wall-clock time [pagePositionMs] was true at (page.js `timestamp`).
     *  The page reports positionAsOfTimestamp: an anchor that does NOT
     *  advance between player events. Spotishit extrapolates it
     *  (PlayCountPage.PageState.positionAt); wavr used the raw anchor, so
     *  the page looked stuck at 2-5s while it played, drift fired every
     *  align interval, and each seek restarted the page track - history
     *  registered, minutes never accumulated. */
    private var pageTimestampMs = 0L
    /** No align/went-on reaction to our own commands until this time. */
    private var echoUntilMs = 0L
    private var alignsForTrack = 0
    private var lastSeekTargetMs = -1L
    private var lastSeekAtMs = 0L
    /** A seek restarted the page track: never seek this track again, let
     *  it play through so the listen actually counts. */
    private var seekRestartsTrack = false
    private var pageUri: String? = null
    /** Whether the page is Spotify Connect's active device (page.js `active`);
     *  null until the page reports it. Spotishit only counts a start as landed
     *  while the page device is not inactive: a state report from a page that
     *  is not the active device is not this song playing, and seeking such a
     *  page just reloads the track from the start. wavr ignored `active`, so
     *  it landed and aligned on a page that held nothing. */
    private var pageActive: Boolean? = null
    /** When the current track landed on the page; alignment waits out a
     *  settle window after this (see maybeAlign). */
    private var landedAtMs = 0L
    /** Wall-clock time [mirroredPositionMs] was sampled, so a resume only
     *  seeks the page when the local position it would seek to is fresh. */
    private var mirroredPositionAtMs = 0L
    /** Debounced start (Spotishit queueStart): fast skips reach the page as
     *  one start for the track that stays, not a start per skipped track. */
    private var pendingStart: Runnable? = null
    private var pageAdShowing = false
    private var adSinceMs = 0L
    /** Last resume sent to a paused advertisement item on the page. */
    private var lastAdResumeAtMs = 0L
    /** Page stopped by itself while landed+active (Spotishit resumeStopped). */
    private var stoppedCheck: Runnable? = null
    private var lastStoppedResumeAtMs = 0L
    /** Since when the page last reported itself not the active device. */
    private var pageInactiveSinceMs = 0L
    /** Spotify answered a start with 429: no new start before this time. */
    private var rateLimitedUntilMs = 0L
    private var lastAlignAtMs = 0L
    private var startsForTrack = 0
    private var probe: Runnable? = null

    // ── Catchup + session accounting ────────────────────────────────────
    // What the listener actually heard of the current local play, and how
    // much of it the page played live. The difference at track end is
    // what SpotifyCatchup queues; see finalizeSession.
    private var localPlaying = false
    private var sessionTrackId: String? = null
    private var sessionStartedAtMs = 0L
    private var sessionListenedMs = 0L
    private var sessionCountedMs = 0L
    private var lastAccountWallMs = 0L
    private var lastAccountPositionMs = 0L
    private var lastAccountPlaying = false
    private var lastPageStateWallMs = 0L
    /** Whether the previous page report was this track actually playing;
     *  counted time books the interval that report opened, not the one
     *  the current report closes. */
    private var lastPagePlaying = false
    private var lastPageTrackId: String? = null
    /** When local playback last stopped. Catchup may only take the page
     *  after a continuous idle grace: a buffering/seek/track-change flip
     *  to not-playing used to start a replay of an old missed play in the
     *  middle of the current song, and the account then fought itself —
     *  mirror flipping between tracks, remote pause commands, the lot
     *  (Straight Up log, 1.11.86). */
    private var localIdleSinceMs = 0L
    private var catchupIdleTimer: Runnable? = null

    /** The missed play being replayed on the page now, if any. While set,
     *  mirroredTrackId/wantPlaying describe the replay, not local play. */
    private var catchupEntry: SpotifyCatchup.MissedPlay? = null
    private var catchupPlayedMs = 0L
    private var catchupProgressSavedMs = 0L
    private var catchupWatchdog: Runnable? = null

    /** Wakes a Catchup queue waiting only on a refusal backoff. */
    private var catchupRetryTimer: Runnable? = null

    /** Next start round after the page refused a whole round. */
    private var mirrorRetryTimer: Runnable? = null

    /**
     * What the mirror is actually doing, so the screen can say it instead of
     * showing a switch that is on while nothing happens.
     */
    enum class State { OFF, NEEDS_LOGIN, READY, COUNTING }

    /**
     * True while the muted page holds the account's playback for wavr's song.
     * Read by Connect (Spotishit's PlayCountMirror.holds, same contract): while
     * this is true the Connect device stays registered but does not claim the
     * active slot, so the page device and the Connect device never fight over
     * it. Without this wiring the page looked like a foreign takeover and
     * wavr paused itself - the 1.11.60 device log.
     */
    @Volatile
    var holds: Boolean = false
        private set

    /**
     * True from the moment a playing track is handed to the mirror until it
     * lands or gives up. Connect must not claim the active slot in that
     * window either: claiming first and handing over when the page lands is
     * exactly the Nothing Phone (2a) -> Web Player flip Krishna sees, and
     * every flip risks the count. The page is the only active device while
     * wavr plays a mirrored track.
     */
    @Volatile
    var wantsHold: Boolean = false
        private set

    private var reassertsForTrack = 0
    private var lastReassertAtMs = 0L

    /** Page device ids seen this process (Spotishit PlayCountMirror.deviceIds). */
    @Volatile var deviceIds: Set<String> = emptySet(); private set
    @Volatile private var pageDeviceId: String? = null
    private var landed = false
    private var lastSkipReason: String? = null
    private var pageReady = false
    private var landCheck: Runnable? = null

    /** Constant offset the page landed with: local position minus page
     *  position at the first landed report. The shell + registration +
     *  Connect start take seconds, so the page almost always lands
     *  5-6s behind wavr and then plays at the same speed - that offset
     *  never grows and is not drift. Aligning it away (Krishna's
     *  1.11.77 log: realigning page=18513ms local=23628ms) seeked a
     *  page that was playing steadily, and a forward seek only cuts
     *  the seconds Spotify would have counted. maybeAlign therefore
     *  compares against the expected page position
     *  (local - [landingLagMs]) and only seeks when the page has
     *  diverged beyond the offset it landed with. */
    private var landingLagMs = 0L
    private var landingLagKnown = false
    /** Do not sample [landingLagMs] before this time (after an align
     *  seek, state reports still carry the pre-seek anchor). */
    private var lagSampleAfterMs = 0L
    /** Consecutive ticks the page was diverged beyond its landing
     *  lag. One stale anchor must not cause a seek; two ticks must. */
    private var alignCandidateCount = 0
    /** When the current start was sent and the position it asked for,
     *  so the expected page position extrapolates from the start
     *  instead of treating landing delay as drift. */
    private var startSentAtMs = 0L
    private var startPositionMs = 0L
    /** Timestamp when a playing skip momentarily had no Spotify track ID yet;
     *  hold Web Player briefly so SpotifyTrackResolver can finish without
     *  wavr hijacking Connect active=true or flashing wavr's Discord card. */
    private var unresolvedHoldStartedAtMs = 0L

    /** Shell-load guard. A second track arriving while the shell was
     *  still loading (or loaded but not yet registered) used to call
     *  loadUrl again, restarting registration - Krishna's 1.11.77 log
     *  shows the shell finishing twice ~2.6s apart. One load is kept
     *  until it is plainly stale (see loadShellIfNeeded). */
    /**
     * Start commands are issued one at a time, in order. Each used to
     * run on its own thread, so a slow start for the previous track
     * could land after the current track's start and put the page
     * back on the song just left (landed on the previous track, then
     * the current one had to start again). Serialising means the
     * last start issued is the last one Spotify hears.
     */
    private val startExecutor =
        java.util.concurrent.Executors.newSingleThreadExecutor { r ->
            Thread(r, "wavr-mirror-start").apply { isDaemon = true }
        }
    /** Bumped on every track change/stop; a queued start for an older
     *  generation is dropped instead of issued. */
    @Volatile private var startGeneration = 0

    private var shellLoading = false
    private var shellLoadStartedAtMs = 0L
    private var shellLoadedAtMs = 0L

    /** Blanks the kept page after a long idle (Spotishit: 3 minutes). */
    private var idleUnload: Runnable? = null

    private fun setHolds(value: Boolean) {
        if (holds == value) return
        holds = value
        com.music.wavr.data.spotify.connect.SpotifyConnect.onMirrorChanged()
    }

    private fun setWantsHold(value: Boolean) {
        if (wantsHold == value) return
        wantsHold = value
        com.music.wavr.data.spotify.connect.SpotifyConnect.onMirrorChanged()
    }

    /**
     * Another device (Spotify app opening onto the buds is the usual one)
     * took the active slot while wavr is playing. Krishna's order: stay on
     * the Web Player. Re-assert the page instead of pausing local play,
     * spaced out so it is not a start loop, and never yield the slot
     * while wavr keeps playing - the old three-try budget handed it to
     * the phone/Buds device and counting stopped. Pausing wavr hands
     * the slot over.
     */
    fun onForeignTakeover() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            Handler(Looper.getMainLooper()).post { onForeignTakeover() }
            return
        }
        val trackId = mirroredTrackId ?: return
        if (!wantPlaying || (!localPlaying && catchupEntry == null)) return
        val now = System.currentTimeMillis()
        if (now - lastReassertAtMs < PlayCountRules.AGAIN_GAP_MS) return
        // A start is already on its way to the page: a cluster update
        // naming the previous device is not a takeover yet, and a
        // second start on top only risks a rate limit.
        if (!landed && startSentAtMs > 0L &&
            now - startSentAtMs < PlayCountRules.LAND_MS
        ) return
        // No give-up budget while wavr is playing: yielding flipped the
        // slot to the phone/Buds device and killed the card and the
        // count (Krishna: Web Player pe rahe). Re-asserts stay spaced
        // by AGAIN_GAP_MS, so this resists an automatic takeover
        // (Spotify app opening onto the buds) without a start loop.
        // Pausing wavr is what hands the slot over.
        reassertsForTrack++
        lastReassertAtMs = now
        landed = false
        updateSpotifyCardActive()
        landedAtMs = 0L
        startsForTrack = 0
        Log.d(TAG, "mirror re-asserting Web Player for spotify:track:$trackId (try $reassertsForTrack)")
        if (pageDeviceId != null && pageReady) sendStart()
        else webView?.let { loadShellIfNeeded(it, "reassert") }
    }

    private val _state = MutableStateFlow(State.OFF)
    val state: StateFlow<State> = _state.asStateFlow()

    /**
     * True only while the page is really playing wavr's track as the
     * active device — the moments Discord's own "Listening to Spotify"
     * card is up. PlaybackService reads this to take the wavr card down
     * so the profile never shows both cards at once. Buffering does not
     * clear it: Discord keeps the Spotify card through a stall.
     */
    private val _spotifyCardActive = MutableStateFlow(false)
    val spotifyCardActive: StateFlow<Boolean> = _spotifyCardActive.asStateFlow()

    private fun updateSpotifyCardActive() {
        _spotifyCardActive.value = landed && wantPlaying && !pagePaused &&
            !pageAdShowing && pageActive != false &&
            mirroredTrackId != null && pageUri == "spotify:track:$mirroredTrackId"
    }

    // Card choice never gates this mirror. Discord's Spotify card
    // follows the active Spotify device, and the page playing as that
    // device is exactly what counts the play - so a wavr-card-only
    // display cannot be had without killing counting, and counting
    // wins (Krishna, 2026-12-26: the card toggle left the mirror off
    // and Catchup waiting). The preference only decides how the wavr
    // card is styled/suppressed in PlaybackService; the mirror runs
    // whenever the count switch is on and Spotify is signed in.

    @Volatile
    private var adFilter: PageAdFilter? = null

    fun init(context: Context) {
        appContext = context.applicationContext
        if (adFilter == null) {
            runCatching {
                val text = context.assets.open("playcount/page-filter.txt").bufferedReader().use { it.readText() }
                adFilter = PageAdFilter(PageAdFilter.parse(text))
            }.onFailure { Log.w(TAG, "page-filter.txt not loaded: ${it.message}") }
        }
        SpotifyCatchup.init(context)
        refreshState()
        // The stored cookie and the toggle are read off disk after this runs,
        // so the state computed just above said "needs login" to a listener who
        // was signed in, and only a track change ever corrected it. Watching
        // both settings is what keeps the line under the switch true on its
        // own — including the moment a login lands.
        if (!watchingSettings) {
            watchingSettings = true
            val scope = CoroutineScope(Dispatchers.Main.immediate)
            scope.launch {
                combine(
                    AppSettings.spotifySpdcToken,
                    AppSettings.spotifyPlayCountMirror,
                ) { _, _ -> Unit }.collect {
                    refreshState()
                    // Login landing / count switch back on can make a
                    // waiting Catchup queue sendable right away.
                    maybeStartCatchup()
                }
            }
            // A speed change mid-track moves the page with the listener:
            // at 2x a 1x page falls behind and alignment seeks would cut
            // the counted seconds; at 0.5x it runs ahead into the next
            // track. The page plays at the listener's speed (page.js
            // "rate"), so counting holds across 0.5x-2x.
            scope.launch {
                AppSettings.playbackSpeed.collect {
                    if (mirroredTrackId != null && catchupEntry == null) sendRateAndAdMode()
                }
            }
            // Catchup eligibility: Wi-Fi arriving, the toggles flipping,
            // or a login landing can all make a waiting queue replayable.
            scope.launch {
                combine(
                    AppSettings.meteredConnection,
                    AppSettings.spotifyCatchupEnabled,
                    AppSettings.spotifyCatchupUseMobileData,
                    AppSettings.spotifySpdcToken,
                    AppSettings.spotifyPlayCountMirror,
                ) { _, _, _, _, _ -> Unit }.collect {
                    SpotifyCatchup.refreshState()
                    maybeStartCatchup()
                }
            }
            // Plays missed in a previous process replay once things settle.
            mainHandler.postDelayed({ maybeStartCatchup() }, 3_000L)
        }
    }

    @Volatile private var watchingSettings = false

    private fun refreshState() {
        updateSpotifyCardActive()
        _state.value = when {
            !AppSettings.spotifyPlayCountMirror.value -> State.OFF
            AppSettings.spotifySpdcToken.value.isBlank() -> State.NEEDS_LOGIN
            mirroredTrackId != null && wantPlaying -> State.COUNTING
            else -> State.READY
        }
    }


    /** The speed the page should play at: the listener's, or 1x for catchup. */
    private fun pageRate(): Float =
        if (catchupEntry != null) 1f
        else AppSettings.playbackSpeed.value.coerceIn(0.5f, 2f)

    private fun sendRateAndAdMode() {
        runPageCommand("rate", rate = pageRate())
        // Leave-out-ads shortens page ads (page.js adMode); with it off an
        // ad plays through. Either way ad time is never counted.
        runPageCommand("adMode", on = AppSettings.spotifyCatchupLeaveOutAds.value)
    }

    /**
     * Books one local tick against the current play session. Listened
     * time comes from position deltas between the ~1s Connect ticks,
     * capped by wall time at the listener's speed so a seek forward is
     * not booked as listening and a seek back still books the seconds
     * heard. Runs whether or not the mirror can run — a play missed
     * because there was no login is exactly what catchup records.
     */
    private fun accountTick(trackId: String?, isPlaying: Boolean, positionMs: Long) {
        val now = System.currentTimeMillis()
        val wrapped = trackId != null && trackId == sessionTrackId &&
            lastAccountPositionMs > 30_000L && positionMs < lastAccountPositionMs - 10_000L &&
            isPlaying
        if (trackId != sessionTrackId || wrapped) {
            finalizeSession()
            sessionTrackId = trackId
            sessionStartedAtMs = now
            sessionListenedMs = 0L
            sessionCountedMs = 0L
            lastAccountWallMs = now
            lastAccountPositionMs = positionMs
            lastAccountPlaying = isPlaying
            return
        }
        if (trackId == null) return
        val wallMs = now - lastAccountWallMs
        if (lastAccountPlaying && wallMs in 1..10_000L) {
            val speed = AppSettings.playbackSpeed.value.coerceIn(0.5f, 2f)
            val heardCapMs = (wallMs * speed * 1.6f + 1_500f).toLong()
            val deltaMs = positionMs - lastAccountPositionMs
            sessionListenedMs += when {
                deltaMs in 0..heardCapMs -> deltaMs
                // Seek back / repeat wrap / seek forward: the wall clock
                // at speed is what was heard, not the jump.
                else -> (wallMs * speed).toLong()
            }
        }
        lastAccountWallMs = now
        lastAccountPositionMs = positionMs
        lastAccountPlaying = isPlaying
    }

    /**
     * Closes the current play session: whatever the page did not play
     * live is queued for catchup (SpotifyCatchup.record applies the
     * thresholds and de-duplication). Called on track change and stop.
     */
    private fun finalizeSession() {
        val trackId = sessionTrackId ?: return
        if (sessionListenedMs > 0L) {
            SpotifyCatchup.record(
                trackId = trackId,
                listenedMs = sessionListenedMs,
                countedMs = sessionCountedMs,
                startedAtMs = sessionStartedAtMs,
            )
        }
        sessionTrackId = null
        sessionListenedMs = 0L
        sessionCountedMs = 0L
        lastAccountPlaying = false
        // Track end with nothing playing next: the play just queued
        // (and anything older) may send now instead of waiting for
        // some later trigger. While the next track plays the page is
        // counting it live, so the queue waits for idle as before.
        if (!localPlaying) mainHandler.post { maybeStartCatchup() }
    }

    /**
     * Starts replaying the next missed play on the page, when nothing is
     * playing locally and catchup is eligible (switch, login, network).
     * The replay reuses the mirror's own start/land machinery with
     * [catchupEntry] set; local playback resuming cancels it and only
     * the unplayed remainder returns to the queue.
     */
    private fun noteLocalPlaying(playing: Boolean) {
        if (playing) {
            localIdleSinceMs = 0L
            catchupIdleTimer?.let { mainHandler.removeCallbacks(it) }
            catchupIdleTimer = null
        } else if (localIdleSinceMs == 0L) {
            localIdleSinceMs = System.currentTimeMillis()
        }
    }

    private fun scheduleCatchupAfterIdle() {
        if (catchupIdleTimer != null) return
        val waitMs = (CATCHUP_IDLE_GRACE_MS -
            (System.currentTimeMillis() - localIdleSinceMs)).coerceAtLeast(1_000L)
        val timer = Runnable {
            catchupIdleTimer = null
            maybeStartCatchup()
        }
        catchupIdleTimer = timer
        mainHandler.postDelayed(timer, waitMs)
    }

    private fun scheduleCatchupRetry() {
        if (catchupRetryTimer != null) return
        val waitMs = SpotifyCatchup.nextAttemptDelayMs()
            .coerceIn(5_000L, 60_000L)
        val timer = Runnable {
            catchupRetryTimer = null
            maybeStartCatchup()
        }
        catchupRetryTimer = timer
        mainHandler.postDelayed(timer, waitMs)
        Log.d(TAG, "catchup waiting on backoff; retrying in ${waitMs}ms")
    }

    /**
     * The page refused a whole round of starts for the track wavr is
     * still playing. The old path released the hold, Connect claimed
     * the slot as the phone device, and nothing ever asked the page
     * again for that track. Keep the hold (Connect stays silent) and
     * start a fresh round after a spaced pause; the missed seconds
     * queue for Catchup either way.
     */
    private fun scheduleMirrorRetry(trackId: String) {
        setWantsHold(true)
        setHolds(true)
        // Replace, not keep: a pending retry for the previous track
        // must not swallow this track's.
        mirrorRetryTimer?.let { mainHandler.removeCallbacks(it) }
        val timer = Runnable {
            mirrorRetryTimer = null
            if (mirroredTrackId != trackId || !wantPlaying || !localPlaying) return@Runnable
            if (landed) return@Runnable
            startsForTrack = 0
            Log.d(TAG, "mirror retrying spotify:track:$trackId after refused starts")
            if (pageDeviceId != null && pageReady) sendStart()
            else webView?.let { loadShellIfNeeded(it, "retry") }
        }
        mirrorRetryTimer = timer
        mainHandler.postDelayed(timer, PlayCountRules.AGAIN_GAP_MS)
    }

    fun catchupNow() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { catchupNow() }
            return
        }
        localIdleSinceMs = 0L
        maybeStartCatchup()
    }

    fun maybeStartCatchup() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { maybeStartCatchup() }
            return
        }
        if (catchupEntry != null || localPlaying) return
        // Idle grace: never steal the page during a track transition.
        // A fresh process with no local session yet (idleSince still 0)
        // may replay at once — that is the previous process's queue.
        if (localIdleSinceMs != 0L &&
            System.currentTimeMillis() - localIdleSinceMs < CATCHUP_IDLE_GRACE_MS
        ) {
            scheduleCatchupAfterIdle()
            return
        }
        val entry = SpotifyCatchup.next() ?: run {
            // Waiting only on a refusal backoff: nothing else would
            // ever re-ask, so the queue sat at "Waiting" forever.
            // Wake up when the backoff ends (capped, so a long one is
            // re-checked rather than trusted blindly).
            if (SpotifyCatchup.pendingCount > 0 &&
                SpotifyCatchup.enabled() && SpotifyCatchup.networkAllowed()
            ) {
                scheduleCatchupRetry()
            }
            return
        }
        val view = ensureWebView()
        if (view == null) {
            // No page can be built (login vanished between checks): put
            // it back without burning an attempt.
            catchupEntry = entry
            catchupPlayedMs = 0L
            cancelCatchup(refused = false)
            return
        }
        catchupEntry = entry
        catchupPlayedMs = 0L
        catchupProgressSavedMs = 0L
        idleUnload?.let { mainHandler.removeCallbacks(it) }; idleUnload = null
        startGeneration++
        startsForTrack = 0
        alignsForTrack = 0
        seekRestartsTrack = false
        landed = false
        landedAtMs = 0L
        landingLagKnown = false
        mirroredTrackId = entry.trackId
        wantPlaying = true
        mirroredPositionMs = entry.startOffsetMs
        mirroredPositionAtMs = System.currentTimeMillis()
        echoUntilMs = System.currentTimeMillis() + PlayCountRules.PLAY_ECHO_MS
        Log.d(
            TAG,
            "catchup replaying spotify:track:${entry.trackId} " +
                "${entry.listenedMs}ms from ${entry.startOffsetMs}ms " +
                "(missed at ${entry.startedAtMs}, attempt ${entry.attempts + 1})",
        )
        startProbe()
        refreshState()
        if (pageDeviceId != null && pageReady) {
            queueStart(PlayCountRules.START_DELAY_MS)
        } else {
            loadShellIfNeeded(view, "catchup")
        }
        // Watchdog: page state drives completion, but a page that stalls
        // (paused ad, refused start that never lands) must not hold the
        // queue — or the account's playback — forever.
        catchupWatchdog?.let { mainHandler.removeCallbacks(it) }
        val watchdog = Runnable {
            catchupWatchdog = null
            val current = catchupEntry ?: return@Runnable
            if (current.id != entry.id) return@Runnable
            if (catchupPlayedMs >= current.listenedMs) {
                completeCatchup()
            } else {
                Log.w(TAG, "catchup replay of ${current.trackId} stalled at ${catchupPlayedMs}ms; requeueing")
                cancelCatchup(refused = true)
                mainHandler.postDelayed({ maybeStartCatchup() }, 5_000L)
            }
        }
        catchupWatchdog = watchdog
        mainHandler.postDelayed(watchdog, entry.listenedMs + 180_000L)
    }

    /** The replay played its full listened duration: done, never resent. */
    private fun completeCatchup() {
        if (catchupEntry == null) return
        catchupEntry = null
        catchupWatchdog?.let { mainHandler.removeCallbacks(it) }; catchupWatchdog = null
        SpotifyCatchup.complete()
        stop(finalizeSession = false)
        // Straight on to the next missed play, if any.
        maybeStartCatchup()
    }

    /**
     * Ends the replay early. Only the unplayed remainder returns to the
     * queue ([SpotifyCatchup.requeue]); [refused] adds backoff.
     */
    private fun cancelCatchup(refused: Boolean) {
        val entry = catchupEntry ?: return
        catchupEntry = null
        catchupWatchdog?.let { mainHandler.removeCallbacks(it) }; catchupWatchdog = null
        SpotifyCatchup.requeue(playedMs = catchupPlayedMs, refused = refused)
        Log.d(TAG, "catchup replay of ${entry.trackId} ended early at ${catchupPlayedMs}ms (refused=$refused)")
        stop(finalizeSession = false)
    }

    /**
     * The track now current in wavr. [spotifyId] null (a YouTube/local row)
     * stops the mirror rather than leaving the previous song counting.
     */
    fun onTrackCurrent(spotifyId: String?, isPlaying: Boolean, positionMs: Long = 0L) {
        // WebView lives on the main thread, whoever noticed the track change.
        if (Looper.myLooper() != Looper.getMainLooper()) {
            Handler(Looper.getMainLooper()).post { onTrackCurrent(spotifyId, isPlaying, positionMs) }
            return
        }
        localPlaying = isPlaying
        noteLocalPlaying(isPlaying)
        if (catchupEntry != null) {
            if (isPlaying) {
                // The listener is back: the replay yields the page at
                // once and only its unplayed remainder is requeued.
                cancelCatchup(refused = false)
            } else {
                // Paused/idle local tick: the replay owns the page.
                return
            }
        }
        accountTick(spotifyId, isPlaying, positionMs)
        val skip = PlayCountRules.skipReason(
            enabled = AppSettings.spotifyPlayCountMirror.value,
            signedIn = AppSettings.spotifySpdcToken.value.isNotBlank(),
            trackId = spotifyId,
            supported = appContext != null,
        )
        if (skip != null) {
            val transientNoTrack = skip == "the row carries no Spotify track" &&
                isPlaying &&
                AppSettings.spotifyPlayCountMirror.value &&
                AppSettings.spotifySpdcToken.value.isNotBlank() &&
                (wantsHold || holds)
            if (transientNoTrack) {
                val now = System.currentTimeMillis()
                if (unresolvedHoldStartedAtMs == 0L) unresolvedHoldStartedAtMs = now
                if (now - unresolvedHoldStartedAtMs < 2_500L) {
                    // Keep Web Player holding Spotify Connect & keep Discord steady
                    // during the brief window before SpotifyTrackResolver attaches the ID.
                    return
                }
            }
            unresolvedHoldStartedAtMs = 0L
            if (skip != lastSkipReason) Log.d(TAG, "mirror skipped: $skip")
            lastSkipReason = skip
            setWantsHold(false)
            if (mirroredTrackId != null) stop()
            if (!isPlaying) maybeStartCatchup()
            return
        }
        unresolvedHoldStartedAtMs = 0L
        lastSkipReason = null
        idleUnload?.let { mainHandler.removeCallbacks(it) }; idleUnload = null
        val wasPlaying = wantPlaying
        mirroredPositionMs = positionMs
        mirroredPositionAtMs = System.currentTimeMillis()
        wantPlaying = isPlaying
        if (spotifyId == mirroredTrackId && webView != null) {
            // Spotishit onLocal tick (about once a second from the Connect
            // snapshot): the position stays fresh for alignment, a page
            // that became ready after the song started starts now, and
            // pause/resume only on a real transition - not a resume
            // command every second.
            if (isPlaying && !landed && startsForTrack == 0 && pageReady && pageDeviceId != null) {
                sendStart()
            } else if (isPlaying && !landed && startsForTrack == 0 &&
                (pageDeviceId == null || !pageReady)
            ) {
                // Shell still loading/registering: wait for
                // onPageDevice/onPageReady, which send the start.
                // Only a plainly stale shell is loaded again.
                webView?.let { loadShellIfNeeded(it, "tick") }
            } else if (isPlaying != wasPlaying) {
                applyPlayState()
            } else if (isPlaying) {
                maybeAlign()
                // Not landed, a start already spent, and no land check
                // pending (it was cancelled when an earlier track
                // landed, then the page went elsewhere): nothing else
                // would ever retry this track.
                if (!landed && startsForTrack > 0 && landCheck == null &&
                    startsForTrack < PlayCountRules.MAX_STARTS
                ) {
                    scheduleLandCheck(PlayCountRules.REFUSED_RETRY_MS)
                }
            }
            refreshState()
            return
        }
        if (spotifyId != mirroredTrackId) {
            startGeneration++
            startsForTrack = 0
            reassertsForTrack = 0
            lastReassertAtMs = 0L
            alignsForTrack = 0
            seekRestartsTrack = false
            lastSeekTargetMs = -1L
            pagePositionMs = -1L
            landedAtMs = 0L
            landingLagMs = 0L
            landingLagKnown = false
            lagSampleAfterMs = 0L
            alignCandidateCount = 0
            // Spotishit echo(PLAY_ECHO_MS) on every track change: answers to
            // the page's earlier track are not reacted to, and no alignment
            // seek is sent while the new start is still on its way. wavr had
            // no track-change echo and only 2.5s from sendStart, so the first
            // landed report (page=199ms, local=6286ms in Krishna's 1.11.76
            // log - plain startup lag) was treated as drift and seeked.
            echoUntilMs = System.currentTimeMillis() + PlayCountRules.PLAY_ECHO_MS
            pendingStart?.let { mainHandler.removeCallbacks(it) }; pendingStart = null
        }
        mirroredTrackId = spotifyId
        if (isPlaying) setWantsHold(true)
        if (startsForTrack >= PlayCountRules.MAX_STARTS) {
            // The page has refused this track every time it was asked. Asking
            // again is a loop that costs the listener battery and shows them
            // nothing, so the mirror gives this track up and says so.
            Log.w(TAG, "mirror gave up on spotify:track:$spotifyId after $startsForTrack starts")
            stop()
            return
        }
        val view = ensureWebView() ?: return
        // No setHolds here: holds starts in sendStart(), when the page
        // device actually exists. Claiming the hold before the page is
        // ready inactivated the Connect device with nothing to take the
        // slot (the 1.11.68 clusterActive=none symptom).
        Log.d(TAG, "mirror track synced: spotify:track:$spotifyId at ${positionMs}ms device=$PAGE_DEVICE_NAME (muted web player)")
        Log.d(TAG, "mirror page started for spotify:track:$spotifyId")
        // lastAlignAtMs is deliberately NOT reset here (Spotishit keeps it
        // across tracks): resetting it made sinceAlign infinite on every new
        // track, so the first tick after landing could align immediately.
        adSinceMs = 0L
        startProbe()
        refreshState()
        landed = false
        if (pageDeviceId != null && pageReady) {
            queueStart(PlayCountRules.START_DELAY_MS)
        } else {
            // Load the player shell once (Spotishit /preferences, not
            // /track/<id>): page.js intercepts device registration and
            // reports the device id, then onPageDevice/onPageReady call
            // sendStart(). No autoplay hope. If a load is already in
            // flight, or the shell loaded moments ago and registration
            // is still on its way, this waits instead of loading again
            // and restarting registration (the double shell load in
            // Krishna's 1.11.77 log). A shell that never registers is
            // reloaded once it is stale, from here or from the tick.
            loadShellIfNeeded(view, "track")
        }
    }

    fun onPlayingChanged(isPlaying: Boolean) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            Handler(Looper.getMainLooper()).post { onPlayingChanged(isPlaying) }
            return
        }
        localPlaying = isPlaying
        noteLocalPlaying(isPlaying)
        if (catchupEntry != null) {
            if (isPlaying) cancelCatchup(refused = false) else return
        }
        // Book the partial second since the last tick at the listener's
        // speed; the next tick's position delta would otherwise span the
        // whole pause and be capped away.
        val now = System.currentTimeMillis()
        val speed = AppSettings.playbackSpeed.value.coerceIn(0.5f, 2f)
        val estimated = lastAccountPositionMs +
            if (lastAccountPlaying) ((now - lastAccountWallMs).coerceIn(0L, 10_000L) * speed).toLong() else 0L
        accountTick(sessionTrackId, isPlaying, estimated)
        wantPlaying = isPlaying
        refreshState()
        if (mirroredTrackId != null) applyPlayState()
        // Local playback stopped: waiting missed plays may replay now.
        if (!isPlaying) maybeStartCatchup()
    }

    fun stop(finalizeSession: Boolean = true) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            Handler(Looper.getMainLooper()).post { stop(finalizeSession) }
            return
        }
        if (catchupEntry != null && finalizeSession) {
            cancelCatchup(refused = false)
            return
        }
        if (finalizeSession) finalizeSession()
        catchupIdleTimer?.let { mainHandler.removeCallbacks(it) }
        catchupIdleTimer = null
        mirrorRetryTimer?.let { mainHandler.removeCallbacks(it) }
        mirrorRetryTimer = null
        startGeneration++
        mirroredTrackId = null
        wantPlaying = false
        landed = false
        landedAtMs = 0L
        pendingStart?.let { mainHandler.removeCallbacks(it) }; pendingStart = null
        alignsForTrack = 0
        seekRestartsTrack = false
        setWantsHold(false)
        setHolds(false)
        startsForTrack = 0
        stopProbe()
        landCheck?.let { mainHandler.removeCallbacks(it) }; landCheck = null
        refreshState()
        if (webView == null) return
        // Spotishit release: pause, keep the page and its device. Blanking
        // here forced a full shell reload + registration race on the next
        // track (every id-less row in between cost the next song its
        // start). The page is only unloaded after a long idle.
        // Spotishit release: pause through the page player API only. The
        // old script set element muted=true/volume=0 and clicked the
        // pause button: through page.js's fake setters the page then
        // believed itself muted at volume 0 for the next track, and the
        // button acts on whichever device is active, not just the page.
        stoppedCheck?.let { mainHandler.removeCallbacks(it) }; stoppedCheck = null
        pageInactiveSinceMs = 0L
        runPageCommand("pause")
        idleUnload?.let { mainHandler.removeCallbacks(it) }
        val unload = Runnable {
            idleUnload = null
            if (mirroredTrackId == null) {
                pageReady = false
                pageDeviceId = null
                shellLoading = false
                shellLoadStartedAtMs = 0L
                shellLoadedAtMs = 0L
                runCatching { webView?.loadUrl("about:blank") }
            }
        }
        idleUnload = unload
        mainHandler.postDelayed(unload, IDLE_UNLOAD_MS)
    }

    private fun enabled(): Boolean =
        AppSettings.spotifyPlayCountMirror.value &&
            AppSettings.spotifySpdcToken.value.isNotBlank()

    @SuppressLint("SetJavaScriptEnabled")
    private fun ensureWebView(): WebView? {
        webView?.let { return it }
        val context = appContext ?: return null
        val cookie = AppSettings.spotifySpdcToken.value
        if (cookie.isBlank()) return null
        val key = AppSettings.spotifySpKey.value
        val cookies = CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setCookie(
                "https://open.spotify.com/",
                "sp_dc=$cookie; Domain=.spotify.com; Path=/; Secure; HttpOnly; SameSite=Lax",
            )
            // The other half of the session. sp_dc alone is accepted only while
            // the pair agrees; sending both is what a rotated login needs.
            if (key.isNotBlank()) {
                setCookie(
                    "https://open.spotify.com/",
                    "sp_key=$key; Domain=.spotify.com; Path=/; Secure; HttpOnly; SameSite=Lax",
                )
            }
            flush()
        }
        return HiddenWebView(context).apply {
            // Never attached/drawn; HiddenWebView reports VISIBLE to Chromium.
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            // Media must be allowed to start without a tap, or the mirror
            // would sit paused forever; it is muted in the page instead.
            settings.mediaPlaybackRequiresUserGesture = false
            settings.cacheMode = android.webkit.WebSettings.LOAD_DEFAULT
            settings.blockNetworkImage = true
            // The Web Player is offered to desktop browsers only
            // (Spotishit PlayCountPage): with the Android UA the page
            // never registers as the web/laptop device that counts the
            // play, and only wavr's smartphone Connect device shows in
            // Spotify. The UA is built from this WebView's own Chrome
            // major (Spotishit's desktopUserAgent), not the fixed
            // Chrome/122 catalogue UA: a UA string and client hints that
            // disagree with the engine underneath are how the page kept
            // registering as a phone.
            settings.userAgentString = desktopUserAgent(context)
            applyDesktopUaMetadata(this, context)
            cookies.setAcceptThirdPartyCookies(this, true)
            addJavascriptInterface(PageBridge(), "WavrPlayCount")
            webChromeClient = object : WebChromeClient() {
                override fun onPermissionRequest(request: PermissionRequest) {
                    // Widevine protected media only; nothing else granted.
                    val allowed = request.resources.filter { it == PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID }
                    if (allowed.isEmpty()) request.deny() else request.grant(allowed.toTypedArray())
                }
            }
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String?) {
                    // A finish is not a request: Spotify may finish the
                    // same shell twice (redirect/SPA) without wavr
                    // loading it twice. "shell load requested" below is
                    // the line that proves wavr asked.
                    if (url?.contains("open.spotify.com") == true) {
                        shellLoading = false
                        shellLoadedAtMs = System.currentTimeMillis()
                    }
                    Log.d(TAG, "mirror shell loaded: $url")
                }

                override fun shouldInterceptRequest(
                    view: WebView,
                    request: android.webkit.WebResourceRequest,
                ): android.webkit.WebResourceResponse? {
                    val url = request.url?.toString() ?: return null
                    if (PageAdFilter.isStyle(url)) {
                        return android.webkit.WebResourceResponse(
                            "text/css",
                            "utf-8",
                            java.io.ByteArrayInputStream(ByteArray(0)),
                        )
                    }
                    val filter = adFilter ?: return null
                    if (filter.declines(url, System.currentTimeMillis(), AppSettings.spotifyCatchupLeaveOutAds.value)) {
                        return android.webkit.WebResourceResponse(
                            "text/plain",
                            "utf-8",
                            204,
                            "No Content",
                            emptyMap(),
                            java.io.ByteArrayInputStream(ByteArray(0)),
                        )
                    }
                    return null
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView,
                    request: android.webkit.WebResourceRequest,
                ): Boolean {
                    val url = request.url?.toString().orEmpty()
                    if (url.contains("accounts.spotify.com") && url.contains("login")) {
                        Log.w(TAG, "mirror redirected to Spotify login; marking NEEDS_LOGIN")
                        shellLoading = false
                        pageReady = false
                        landed = false
                        _state.value = State.NEEDS_LOGIN
                        updateSpotifyCardActive()
                        return true
                    }
                    return false
                }

                override fun onRenderProcessGone(
                    view: WebView,
                    detail: android.webkit.RenderProcessGoneDetail,
                ): Boolean {
                    Log.w(TAG, "mirror WebView renderer gone (didCrash=${detail.didCrash()}); rebuilding")
                    if (webView === view) webView = null
                    shellLoading = false
                    pageReady = false
                    landed = false
                    updateSpotifyCardActive()
                    runCatching { view.destroy() }
                    return true
                }
            }
            installPageScript(this, context)
            onResume()
            resumeTimers()
            webView = this
        }
    }

    /** wavr's position extrapolated to [now] from the last tick sample,
     *  or null when that sample is too old to extrapolate honestly.
     *  Seek/start targets use this, never the raw sample: the sample
     *  is up to a tick old, and seeking to it lands the page behind
     *  by that much again. */
    private fun localPositionAt(now: Long): Long? {
        if (mirroredPositionAtMs <= 0L) return null
        val ageMs = now - mirroredPositionAtMs
        if (ageMs < 0L || ageMs > 2_500L) return null
        // At 2x the listener's position advances twice wall time; at
        // 0.5x half. Extrapolating at 1x made every seek/start target
        // wrong by the speed factor.
        return mirroredPositionMs + (ageMs * pageRate()).toLong()
    }

    /**
     * Loads the Spotify shell unless a load is already in flight or a
     * just-loaded shell is still registering. Returns true when a load
     * was requested. This is the only place the shell is loaded, so
     * "shell load requested" in the log counts wavr's own loads; a
     * repeated "shell loaded" without it is Spotify finishing the
     * same shell again, not wavr restarting registration.
     */
    private fun loadShellIfNeeded(view: WebView, reason: String): Boolean {
        val now = System.currentTimeMillis()
        val loadAgeMs = if (shellLoadStartedAtMs > 0L) now - shellLoadStartedAtMs else Long.MAX_VALUE
        val loadedAgeMs = if (shellLoadedAtMs > 0L) now - shellLoadedAtMs else Long.MAX_VALUE
        if ((shellLoading && loadAgeMs < SHELL_STALE_MS) ||
            (!shellLoading && loadedAgeMs < SHELL_STALE_MS)
        ) {
            if (reason == "track") {
                Log.d(TAG, "mirror shell already loading/registering; waiting, not reloading")
            }
            return false
        }
        pageReady = false
        pageDeviceId = null
        shellLoading = true
        shellLoadStartedAtMs = now
        shellLoadedAtMs = 0L
        Log.d(TAG, "mirror shell load requested ($reason)")
        view.loadUrl("https://open.spotify.com/preferences")
        return true
    }

    /**
     * Watches the page while it is mirroring: an ad, a restart, drift, or the
     * page moving on to a track nobody asked for. Spotishit's rules, ported
     * (Spotishit by obeliskbots, AGPL-3.0 - behaviour, not code).
     */
    private fun startProbe() {
        if (probe != null) return
        val runnable = object : Runnable {
            override fun run() {
                if (mirroredTrackId == null || webView == null) {
                    probe = null
                    return
                }
                readPageState()
                mainHandler.postDelayed(this, PROBE_INTERVAL_MS)
            }
        }
        probe = runnable
        mainHandler.postDelayed(runnable, PROBE_INTERVAL_MS)
    }

    private fun stopProbe() {
        probe?.let { mainHandler.removeCallbacks(it) }
        probe = null
    }

    private fun readPageState() {
        val view = webView ?: return
        runCatching {
            view.evaluateJavascript(PROBE_SCRIPT) { raw ->
                val json = raw?.trim()?.removeSurrounding("\"")?.replace("\\\"", "\"")
                if (json.isNullOrBlank() || json == "null") return@evaluateJavascript
                runCatching {
                    val o = org.json.JSONObject(json)
                    // Device-id fallback only. Spotishit has no DOM probe:
                    // the page script's state report is the only position
                    // authority. wavr's probe also read the first media
                    // element in the DOM (not the player's clock - MSE,
                    // preview and ad elements share the page), marked the
                    // track landed from the now-playing link, and ran the
                    // page rules on that second clock until page.js state
                    // arrived. Two clocks alternating is a realigning loop,
                    // so position/landed/rules now come from page.js only.
                    o.optString("device").takeIf { it.isNotBlank() && it != "null" }?.let { id ->
                        if (id != pageDeviceId) {
                            pageDeviceId = id
                            deviceIds = (deviceIds + id).let { if (it.size > 4) it.drop(it.size - 4).toSet() else it }
                            Log.d(TAG, "mirror page device ${id.take(8)}")
                            mirroredTrackId?.let { t -> if (wantPlaying) onTrackCurrent(t, true, mirroredPositionMs) }
                        }
                    }
                }.onFailure { Log.d(TAG, "mirror probe parse failed: ${it.message}") }
            }
        }.onFailure { Log.d(TAG, "mirror probe failed: ${it.message}") }
    }

    private fun applyPageRules(now: Long) {
        val trackId = mirroredTrackId ?: return
        val wantUri = "spotify:track:$trackId"
        if (pageAdShowing) {
            if (adSinceMs == 0L) {
                adSinceMs = now
                Log.d(TAG, "mirror waiting out an ad before aligning $wantUri")
            }
            // Spotishit resumes a paused advertisement item: Spotify starts
            // no track on the page until the ad item has played, and an ad
            // paused together with the previous song would hold every later
            // start. Throttled so state reports do not send a resume each.
            if (pagePaused && wantPlaying && now >= echoUntilMs &&
                now - lastAdResumeAtMs >= PlayCountRules.AD_RESUME_GAP_MS
            ) {
                lastAdResumeAtMs = now
                Log.d(TAG, "mirror resuming a paused ad on the page so the song can follow")
                runPageCommand("resume")
            }
            if (PlayCountRules.waitForAd(adShowing = true, adSince = adSinceMs, now = now)) return
            adSinceMs = 0L
        } else {
            adSinceMs = 0L
        }
        if (now < echoUntilMs) return
        // The page went on to another track by itself: stop it rather than let
        // it count something the listener is not hearing.
        if (PlayCountRules.wentOnByItself(
                pageUri = pageUri,
                wantUri = wantUri,
                ad = pageAdShowing,
                paused = pagePaused,
            )
        ) {
            // No pause first: pausing the page published a real Spotify
            // pause and Discord's Spotify card came down, then the restart
            // put it back - the flicker. A start for the wanted track
            // replaces the stray one in one step (Spotishit behaviour).
            Log.d(TAG, "mirror page went on by itself to ${pageUri}; re-asserting wanted track")
            landed = false
            landedAtMs = 0L
            if (wantPlaying && startsForTrack < PlayCountRules.MAX_STARTS) {
                startsForTrack = 0
                // sendStart schedules its own LAND_MS check; a second
                // 2.5s check here fired checkLanded mid-start and sent a
                // duplicate spclient play command (429 amplifier).
                sendStart()
            }
            return
        }
        // Alignment is decided on the local tick (maybeAlign, from
        // onTrackCurrent) like Spotishit's onLocal - never here. Page
        // callbacks carry an anchored position; reacting to them with a
        // seek is the restart loop this replaces.
    }

    /** Where the page stands now: anchor + elapsed while it plays. */
    private fun pagePositionAt(now: Long): Long {
        if (pagePositionMs < 0L) return -1L
        val extrapolated = if (pagePaused || pageBuffering || pageTimestampMs <= 0L) {
            pagePositionMs
        } else {
            pagePositionMs + ((now - pageTimestampMs).coerceAtLeast(0L) * pageRate()).toLong()
        }
        return if (pageDurationMs > 0L) extrapolated.coerceAtMost(pageDurationMs) else extrapolated
    }

    /**
     * Spotishit onLocal alignment, with two safety rails Spotishit does
     * not need because its position was already extrapolated: a seek
     * that visibly restarted the page track disables seeking for the
     * rest of the track, and aligns are capped per track. A page left
     * playing steadily is what Spotify counts; a page seeked every
     * 10 seconds never accumulates a counted listen.
     */
    private fun maybeAlign() {
        if (catchupEntry != null) return
        val trackId = mirroredTrackId ?: return
        if (!landed || !wantPlaying || pagePaused || pageBuffering || pageAdShowing) return
        if (pageActive == false) return
        if (pageUri != "spotify:track:$trackId") return
        val now = System.currentTimeMillis()
        if (now < echoUntilMs) return
        // Startup lag is not drift. The page lands seconds after wavr
        // started the song, at position ~0; aligning that first report
        // (page=199ms against local=6286ms) seeked a page whose media had
        // barely loaded, the seek reloaded the track, and the loop
        // repeated every align interval - continuous play never reached
        // the length Spotify counts. Spotishit's 6s start echo covers
        // most of this; the settle after landing covers a slow land.
        // Left alone, a page a few seconds behind still counts the listen.
        if (landedAtMs > 0L && now - landedAtMs < PlayCountRules.LAND_SETTLE_MS) return
        val pageMs = pagePositionAt(now)
        if (pageMs < 0L) return
        // A seek that visibly restarted the page track disables seeking for
        // the rest of the track. The old thresholds (target and local both
        // past 30s) were blind to exactly the early-track seeks the loop
        // consisted of, so it ran its full four aligns before stopping.
        if (lastSeekTargetMs > 5_000L && pageMs < 3_000L && mirroredPositionMs > lastSeekTargetMs &&
            now - lastSeekAtMs > PlayCountRules.ECHO_MS
        ) {
            if (!seekRestartsTrack) {
                seekRestartsTrack = true
                Log.w(
                    TAG,
                    "mirror seek restarted the page track (page=${pageMs}ms local=${mirroredPositionMs}ms); " +
                        "leaving it to play through so the listen counts",
                )
            }
            return
        }
        if (seekRestartsTrack || alignsForTrack >= PlayCountRules.MAX_ALIGNS) return
        // No lag sample yet: the page is playing steadily, which is
        // what counts. Waiting for the sample is safer than seeking
        // on an assumed offset of zero - that assumption is exactly
        // what turned 5.1s of landing lag into a realign seek in
        // Krishna's 1.11.77 log (page=18513ms local=23628ms).
        if (!landingLagKnown) return
        val localMs = localPositionAt(now) ?: return
        val sinceAlign = if (lastAlignAtMs == 0L) Long.MAX_VALUE else now - lastAlignAtMs
        if (!PlayCountRules.shouldAlign(pageMs, localMs, landingLagMs, sinceAlign)) {
            alignCandidateCount = 0
            return
        }
        // Diverged beyond the landing offset on this tick. Require a
        // second consecutive tick before seeking: one stale page
        // anchor (or one tick sampled across a wavr seek) must not
        // restart a page that is counting.
        alignCandidateCount++
        if (alignCandidateCount < 2) return
        alignCandidateCount = 0
        // Seek to where wavr is at seek time, extrapolated again -
        // not to the position sampled when this tick began.
        val targetMs = localPositionAt(System.currentTimeMillis()) ?: localMs
        Log.d(
            TAG,
            "mirror realigning $trackId: page=${pageMs}ms local=${targetMs}ms " +
                "landingLag=${landingLagMs}ms excess=${(targetMs - pageMs) - landingLagMs}ms",
        )
        alignsForTrack++
        lastAlignAtMs = now
        seekPage(targetMs)
    }

    private fun seekPage(positionMs: Long) {
        lastSeekTargetMs = positionMs
        lastSeekAtMs = System.currentTimeMillis()
        echoUntilMs = lastSeekAtMs + PlayCountRules.ECHO_MS
        // The seek itself lands with its own small lag (rebuffer).
        // Re-sample the offset from the first state report after the
        // echo instead of assuming the page is now exactly on wavr,
        // or that rebuffer lag reads as fresh drift 10s later.
        landingLagKnown = false
        lagSampleAfterMs = echoUntilMs
        runPageCommand("seek", positionMs)
    }

    private fun runPageCommand(
        cmd: String,
        positionMs: Long? = null,
        rate: Float? = null,
        on: Boolean? = null,
    ) {
        val view = webView ?: return
        if (!pageReady) return
        val arg = buildString {
            append("{cmd:'$cmd'")
            if (positionMs != null) append(",positionMs:$positionMs")
            if (rate != null) append(",rate:$rate")
            if (on != null) append(",on:$on")
            append("}")
        }
        runCatching {
            view.evaluateJavascript("window.__wavrPlayCount && window.__wavrPlayCount.run($arg)", null)
        }
    }

    /** Spotishit queueStart: a start for a track that just became current
     *  waits [PlayCountRules.START_DELAY_MS] so fast skips reach the page as
     *  one start; a page that became ready after the song started starts at
     *  once (delay 0, straight to sendStart). */
    private fun queueStart(delayMs: Long) {
        pendingStart?.let { mainHandler.removeCallbacks(it) }; pendingStart = null
        if (delayMs <= 0L) {
            sendStart()
            return
        }
        val r = Runnable {
            pendingStart = null
            if (mirroredTrackId != null && wantPlaying && !landed) sendStart()
        }
        pendingStart = r
        mainHandler.postDelayed(r, delayMs)
    }

    /** Spotishit sendStart + checkLanded: Connect command to page device,
     *  landed within LAND_MS or retry, max MAX_STARTS. */
    private fun sendStart() {
        val trackId = mirroredTrackId ?: return
        val device = pageDeviceId ?: return
        if (!wantPlaying || !pageReady) return
        val rateWaitMs = rateLimitedUntilMs - System.currentTimeMillis()
        if (rateWaitMs > 0L) {
            // 429 is not a refusal of this track: wait it out, keep the
            // hold, and do not spend a start (or pause the page) on it.
            Log.d(TAG, "mirror start held ${rateWaitMs}ms by Spotify rate limit")
            scheduleLandCheck(rateWaitMs)
            return
        }
        // A queued start for this same track must not fire after this
        // one and reset landed/echo mid-flight (double start).
        pendingStart?.let { mainHandler.removeCallbacks(it) }; pendingStart = null
        if (startsForTrack >= PlayCountRules.MAX_STARTS) {
            Log.w(TAG, "mirror starts refused for spotify:track:$trackId; holding Web Player, retrying spaced")
            if (catchupEntry != null) {
                cancelCatchup(refused = true)
                mainHandler.postDelayed({ maybeStartCatchup() }, 5_000L)
            } else {
                // No pause, and no releasing the hold: that let the
                // phone Connect device claim the slot (the Nothing
                // Phone entry) and nothing asked the page again.
                scheduleMirrorRetry(trackId)
            }
            return
        }
        startsForTrack++
        landed = false
        landedAtMs = 0L
        landingLagMs = 0L
        landingLagKnown = false
        lagSampleAfterMs = System.currentTimeMillis() + 1_000L
        alignCandidateCount = 0
        // Spotishit echo(PLAY_ECHO_MS) on sendStart, not the 2.5s command
        // echo: the page needs seconds to load and start, and nothing -
        // alignment included - reacts to its reports meanwhile.
        echoUntilMs = System.currentTimeMillis() + PlayCountRules.PLAY_ECHO_MS
        setHolds(true)
        runPageCommand("lowQuality")
        sendRateAndAdMode()
        // Ask for where wavr is now, not where the last tick sampled
        // it: queueStart's delay plus a tick of age otherwise adds
        // straight onto the landing lag. A stale sample is used as-is
        // rather than extrapolated into fiction.
        val positionMs = localPositionAt(System.currentTimeMillis()) ?: mirroredPositionMs
        startSentAtMs = System.currentTimeMillis()
        startPositionMs = positionMs
        Log.d(TAG, "mirror starting spotify:track:$trackId at ${positionMs}ms (try $startsForTrack)")
        val generation = startGeneration
        startExecutor.execute {
            // Superseded while queued behind an earlier start: issuing
            // it now would put the page on a track already left.
            if (generation != startGeneration || mirroredTrackId != trackId) {
                Log.d(TAG, "mirror start for spotify:track:$trackId dropped (superseded)")
                return@execute
            }
            val r = com.music.wavr.data.spotify.connect.SpotifyConnect
                .playOnMirrorDevice(device, trackId, positionMs)
            Log.d(TAG, "mirror start on page device: ${r.isSuccess} ${r.message}")
            if (!r.isSuccess) {
                mainHandler.post {
                    if (mirroredTrackId == trackId && !landed) {
                        landCheck?.let { mainHandler.removeCallbacks(it) }
                        if (r.retryAfterMs > 0L) {
                            // 429: honour Retry-After (capped), refund the
                            // start so rate limiting alone never exhausts
                            // MAX_STARTS into the give-up path.
                            rateLimitedUntilMs = System.currentTimeMillis() +
                                r.retryAfterMs.coerceIn(1_000L, 60_000L)
                            if (startsForTrack > 0) startsForTrack--
                            scheduleLandCheck(rateLimitedUntilMs - System.currentTimeMillis())
                        } else {
                            scheduleLandCheck(PlayCountRules.REFUSED_RETRY_MS)
                        }
                    }
                }
            }
        }
        scheduleLandCheck(PlayCountRules.LAND_MS)
    }

    private fun scheduleLandCheck(delayMs: Long) {
        landCheck?.let { mainHandler.removeCallbacks(it) }
        val r = Runnable { checkLanded() }
        landCheck = r
        mainHandler.postDelayed(r, delayMs)
    }

    private fun checkLanded() {
        landCheck = null
        val trackId = mirroredTrackId ?: return
        if (landed || !wantPlaying) return
        val now = System.currentTimeMillis()
        if (PlayCountRules.waitForAd(pageAdShowing, adSinceMs, now)) {
            scheduleLandCheck(PlayCountRules.LAND_MS)
            return
        }
        if (startsForTrack < PlayCountRules.MAX_STARTS) {
            Log.d(TAG, "mirror spotify:track:$trackId did not land; retrying")
            sendStart()
        } else {
            Log.w(TAG, "mirror spotify:track:$trackId did not land; holding Web Player, retrying spaced")
            if (catchupEntry != null) {
                cancelCatchup(refused = true)
                mainHandler.postDelayed({ maybeStartCatchup() }, 5_000L)
            } else {
                // No pause, and no releasing the hold: that let the
                // phone Connect device claim the slot (the Nothing
                // Phone entry) and nothing asked the page again.
                scheduleMirrorRetry(trackId)
            }
        }
    }

    private fun onPageReady() {
        pageReady = true
        runPageCommand("lowQuality")
        sendRateAndAdMode()
        if (mirroredTrackId != null && wantPlaying && !landed) sendStart()
    }

    private fun onPageDevice(id: String) {
        if (id == pageDeviceId) return
        pageDeviceId = id
        deviceIds = (deviceIds + id).let { if (it.size > 4) it.drop(it.size - 4).toSet() else it }
        Log.d(TAG, "mirror page device ${id.take(8)}")
        if (mirroredTrackId != null && wantPlaying && !landed) sendStart()
    }

    private fun onPageState(o: org.json.JSONObject) {
        val now = System.currentTimeMillis()
        pagePositionMs = o.optLong("positionMs", -1L)
        pageTimestampMs = o.optLong("timestamp", now).takeIf { it > 0L } ?: now
        pageDurationMs = o.optLong("durationMs", 0L)
        pagePaused = o.optBoolean("paused", true)
        pageBuffering = o.optBoolean("buffering", false)
        pageUri = o.optString("uri").takeIf { it.isNotBlank() && it != "null" }
        pageAdShowing = o.optBoolean("ad", false)
        if (adFilter?.noteItem(pageAdShowing, now) == true) {
            Log.w(TAG, "mirror ad stalled; PageAdFilter entering pass-through")
        }
        pageActive = if (o.has("active") && !o.isNull("active")) o.optBoolean("active") else null
        // Spotishit landed rule: right track, playing, and the page device
        // is not inactive. Without the active check wavr counted a start as
        // landed (and seeked to align it) while Spotify still held the
        // account's playback on wavr's smartphone Connect device - the
        // Nothing Phone (2a) Krishna kept seeing instead of a web device.
        if (pageUri == "spotify:track:$mirroredTrackId" && !pagePaused && pageActive != false) {
            if (!landed) {
                landedAtMs = now
                Log.d(TAG, "mirror landed on spotify:track:$mirroredTrackId")
            }
            landed = true
            landCheck?.let { mainHandler.removeCallbacks(it) }; landCheck = null
            if (!landingLagKnown && !pageBuffering && now >= lagSampleAfterMs) {
                sampleLandingLag(now)
            }
        }
        // Book page playing time: live-counted for the session, or
        // replay progress for catchup. Ad time books to neither —
        // advertisements are left out of both counts.
        val pageWallMs = if (lastPageStateWallMs > 0L) now - lastPageStateWallMs else 0L
        lastPageStateWallMs = now
        val pagePlayingNow = landed && pageActive != false && !pagePaused && !pageBuffering &&
            !pageAdShowing && pageUri == "spotify:track:$mirroredTrackId"
        if (lastPagePlaying && lastPageTrackId == mirroredTrackId &&
            pageWallMs in 1..15_000L
        ) {
            val playedMs = (pageWallMs * pageRate()).toLong()
            val entry = catchupEntry
            if (entry != null) {
                catchupPlayedMs += playedMs
                mirroredPositionMs = entry.startOffsetMs + catchupPlayedMs
                mirroredPositionAtMs = now
                if (catchupPlayedMs - catchupProgressSavedMs >= 10_000L) {
                    catchupProgressSavedMs = catchupPlayedMs
                    SpotifyCatchup.progress(catchupPlayedMs)
                }
                if (catchupPlayedMs >= entry.listenedMs) {
                    completeCatchup()
                    return
                }
            } else if (sessionTrackId == mirroredTrackId) {
                sessionCountedMs += playedMs
            }
        }
        lastPagePlaying = pagePlayingNow
        lastPageTrackId = mirroredTrackId
        // Landed, then the slot moved elsewhere (Spotify app/buds): landed
        // used to stay true forever, so nothing ever re-started the page and
        // the count silently stopped. Treat it as a takeover to re-assert,
        // but only once it has lasted (Spotishit IDLE_PAGE_MS): one
        // transient active=false reading (getDevices race right after
        // landing) used to fire a full re-assert start at a page that
        // still held the slot, and the 429/refusal chain then paused it.
        if (pageActive != false) {
            pageInactiveSinceMs = 0L
        } else if (pageInactiveSinceMs == 0L) {
            pageInactiveSinceMs = now
        }
        if (pageActive == false && landed && wantPlaying && now >= echoUntilMs &&
            pageInactiveSinceMs > 0L && now - pageInactiveSinceMs >= PlayCountRules.IDLE_PAGE_MS
        ) {
            Log.d(TAG, "mirror page lost the active slot; re-asserting Web Player")
            pageInactiveSinceMs = 0L
            onForeignTakeover()
        }
        // Page paused by itself while it is still the active device and
        // wavr plays on (Spotishit resumeStopped): nothing in wavr ever
        // resumed it - applyPlayState runs only on a local transition,
        // maybeAlign returns on pagePaused - so the Spotify presence
        // stayed paused and the card dropped for the rest of the track.
        if (landed && wantPlaying && pagePaused && !pageAdShowing &&
            pageActive == true && pageUri == "spotify:track:$mirroredTrackId" &&
            now >= echoUntilMs
        ) {
            if (stoppedCheck == null) {
                val check = Runnable {
                    stoppedCheck = null
                    resumeStoppedPage()
                }
                stoppedCheck = check
                mainHandler.postDelayed(check, PlayCountRules.STOPPED_MS)
            }
        } else if (!pagePaused) {
            stoppedCheck?.let { mainHandler.removeCallbacks(it) }
            stoppedCheck = null
        }
        applyPageRules(now)
        updateSpotifyCardActive()
    }

    /** Spotishit resumeStopped: still paused, still active, wavr still
     *  playing, no other device asked for it - seek to wavr and resume,
     *  at most once per STOPPED_GAP_MS. */
    private fun resumeStoppedPage() {
        val now = System.currentTimeMillis()
        if (!landed || !wantPlaying || !pagePaused || pageAdShowing) return
        if (pageActive != true || pageUri != "spotify:track:$mirroredTrackId") return
        if (lastStoppedResumeAtMs > 0L && now - lastStoppedResumeAtMs < PlayCountRules.STOPPED_GAP_MS) return
        lastStoppedResumeAtMs = now
        echoUntilMs = now + PlayCountRules.ECHO_MS
        val targetMs = localPositionAt(now)
        Log.d(TAG, "mirror page stopped by itself; resuming at ${targetMs ?: mirroredPositionMs}ms")
        if (targetMs != null) {
            landingLagKnown = false
            lagSampleAfterMs = echoUntilMs
            runPageCommand("seek", targetMs)
        }
        runPageCommand("resume")
    }

    /**
     * Records the constant offset this landing carries: expected page
     * position from here on is local - [landingLagMs] (equivalently,
     * the start position extrapolated from [startSentAtMs] minus the
     * delay the start took to land). Left unseeked, the page plays
     * the whole track a few seconds behind wavr and every second of
     * it counts; seeked forward to wavr, those seconds are skipped
     * and the seek may reload the track. Only divergence beyond this
     * offset is drift (see maybeAlign).
     */
    private fun sampleLandingLag(now: Long) {
        val pageMs = pagePositionAt(now)
        if (pageMs < 0L) return
        val localMs = localPositionAt(now) ?: return
        if (startSentAtMs > 0L && now - startSentAtMs < 3_500L &&
            kotlin.math.abs(pageMs - startPositionMs) > 12_000L
        ) {
            return
        }
        landingLagMs = (localMs - pageMs).coerceIn(-15_000L, 45_000L)
        landingLagKnown = true
        Log.d(
            TAG,
            "mirror landing lag ${landingLagMs}ms (page=${pageMs}ms local=${localMs}ms " +
                "start=${startPositionMs}ms" +
                (if (startSentAtMs > 0L) " sent ${now - startSentAtMs}ms ago" else "") + "); " +
                "leaving page to play through",
        )
    }

    /** Bridge from page.js: window.WavrPlayCount.postMessage(json). */
    private class PageBridge {
        @JavascriptInterface
        fun postMessage(text: String) {
            mainHandler.post {
                runCatching {
                    val o = org.json.JSONObject(text)
                    when (o.optString("t")) {
                        "ready" -> onPageReady()
                        "device" -> o.optString("id").takeIf { it.isNotBlank() }?.let { onPageDevice(it) }
                        "state" -> onPageState(o)
                        "log", "error" -> Log.d(TAG, "mirror page: ${o.optString("m")}")
                    }
                }.onFailure { Log.d(TAG, "mirror bridge parse failed: ${it.message}") }
            }
        }
    }

    /** This WebView's Chrome major version, for a desktop UA that agrees
     *  with the engine underneath it (Spotishit PlayCountPage). */
    private fun chromeMajor(context: Context): String {
        val ua = runCatching {
            android.webkit.WebSettings.getDefaultUserAgent(context)
        }.getOrDefault("")
        return Regex("Chrome/(\\d+)").find(ua)?.groupValues?.get(1) ?: "131"
    }

    private fun desktopUserAgent(context: Context): String =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/${chromeMajor(context)}.0.0.0 Safari/537.36"

    /**
     * Client-hints half of the desktop identity (Spotishit
     * PlayCountPage): platform Windows, not mobile, empty model,
     * brands Chromium + Google Chrome at this WebView's Chrome major
     * with full versions. Without it the page sends Android/mobile
     * client hints (sec-ch-ua-mobile, platform Android, the phone
     * model) under a desktop UA string, and Spotify registers the
     * page as a smartphone instead of a web/laptop device.
     *
     * Direct AndroidX WebKit calls, not reflection. The previous
     * version reached WebViewFeature.isFeatureSupported(String),
     * UserAgentMetadata.Builder and
     * WebSettingsCompat.setUserAgentMetadata(WebSettings,
     * UserAgentMetadata) only through Class.forName/getMethod
     * strings. That signature is the real one (androidx.webkit
     * 1.12.1 is a declared dependency in app/build.gradle.kts), but
     * release builds run R8 with minification on: -dontobfuscate in
     * proguard-rules.pro stops renaming, it does not stop
     * tree-shaking, and a method referenced only by a reflection
     * string looks unused, so R8 stripped it. On device that was
     * Krishna's 1.11.77 log line "mirror UA metadata skipped:
     * androidx.webkit.WebViewFeature.isFeatureSupported [class
     * java.lang.String]" - a NoSuchMethodException, every time, so
     * the metadata never applied. Compile-time references are what
     * R8 traces and keeps; the isFeatureSupported guard is still
     * required because the feature depends on the installed WebView
     * provider, and runCatching keeps an old provider from crashing
     * the mirror instead of just keeping the desktop UA string.
     */
    private fun applyDesktopUaMetadata(view: WebView, context: Context) {
        runCatching {
            if (!WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) {
                Log.d(TAG, "mirror UA metadata unsupported on this WebView")
                return
            }
            val major = chromeMajor(context)
            fun brand(name: String): UserAgentMetadata.BrandVersion =
                UserAgentMetadata.BrandVersion.Builder()
                    .setBrand(name)
                    .setMajorVersion(major)
                    .setFullVersion("$major.0.0.0")
                    .build()
            val metadata = UserAgentMetadata.Builder()
                .setBrandVersionList(listOf(brand("Chromium"), brand("Google Chrome")))
                .setFullVersion("$major.0.0.0")
                .setPlatform("Windows")
                .setPlatformVersion("10.0.0")
                .setArchitecture("x86")
                .setBitness(64)
                .setMobile(false)
                .setModel("")
                .build()
            WebSettingsCompat.setUserAgentMetadata(view.settings, metadata)
            Log.d(TAG, "mirror UA metadata applied: Windows desktop, Chrome $major")
        }.onFailure { Log.d(TAG, "mirror UA metadata skipped: ${it.message}") }
    }

    /**
     * Document-start injection via AndroidX WebKit
     * (WebViewCompat.addDocumentStartJavaScript, gated by
     * WebViewFeature.DOCUMENT_START_SCRIPT); otherwise the script is
     * evaluated on page start. Direct calls for the same reason as
     * applyDesktopUaMetadata: the reflection version's
     * isFeatureSupported lookup was stripped by R8 in release
     * builds, so document-start silently never installed and the
     * fallback injection raced Spotify's device registration.
     * androidx.webkit 1.12.1 is a declared dependency, so these
     * references compile and are kept.
     */
    private fun installPageScript(view: WebView, context: Context) {
        val script = runCatching {
            context.assets.open("playcount/page.js").bufferedReader().use { it.readText() }
        }.getOrDefault("")
            // Web-player name, not the phone's Connect name: see
            // PAGE_DEVICE_NAME. The constant carries no quote or
            // backslash, so it needs no escaping into the script.
            .replace("__DEVICE_NAME__", PAGE_DEVICE_NAME)
            .replace("__SHORT_ADS__", "1")
        if (script.isBlank()) {
            Log.w(TAG, "mirror page.js asset missing")
            return
        }
        val installed = runCatching {
            if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                return@runCatching false
            }
            WebViewCompat.addDocumentStartJavaScript(
                view, script, setOf("https://open.spotify.com"),
            )
            true
        }.getOrDefault(false)
        Log.d(TAG, "mirror page script document-start=$installed")
        if (!installed) {
            // Fallback: inject as early as the client allows. Registration may
            // race; page.js also reports device from the device list after 15s.
            val previous = view.webViewClient
            view.webViewClient = object : WebViewClient() {
                override fun onPageStarted(v: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                    if (url?.contains("open.spotify.com") == true) v.evaluateJavascript(script, null)
                    previous?.onPageStarted(v, url, favicon)
                }
                override fun onPageFinished(v: WebView, url: String?) {
                    previous?.onPageFinished(v, url)
                }
            }
        }
    }

    /**
     * Never attached to a window, never drawn — but Chromium is told it is
     * visible, otherwise the renderer suspends and media never starts
     * (Spotishit HiddenWebView, same contract).
     */
    private class HiddenWebView(context: Context) : WebView(context) {
        init { super.onWindowVisibilityChanged(View.VISIBLE) }
        override fun getVisibility(): Int = View.VISIBLE
        override fun getWindowVisibility(): Int = View.VISIBLE
        override fun onWindowVisibilityChanged(visibility: Int) {
            super.onWindowVisibilityChanged(View.VISIBLE)
        }
    }

    private fun applyPlayState() {
        val view = webView ?: return
        if (!enabled()) {
            stop()
            return
        }
        // App pause -> page pause; resume -> seek to wavr's position, then
        // resume (Spotishit's resume, page.js player API). A bare resume
        // left the page wherever it had paused, and the drift was then
        // corrected by an alignment seek seconds later. The seek only runs
        // on a fresh local sample: onPlayingChanged alone carries the
        // position from before the pause, and seeking to that would move
        // the page backwards.
        echoUntilMs = System.currentTimeMillis() + PlayCountRules.ECHO_MS
        alignCandidateCount = 0
        if (wantPlaying) {
            val resumeTargetMs = localPositionAt(System.currentTimeMillis())
            if (landed && pageActive != false && resumeTargetMs != null) {
                // A resume seek lands with its own lag too; re-sample
                // the offset after the echo, as seekPage does.
                landingLagKnown = false
                lagSampleAfterMs = echoUntilMs
                runPageCommand("seek", resumeTargetMs)
            }
            sendRateAndAdMode()
            runPageCommand("resume")
        } else {
            runPageCommand("pause")
        }
    }

    /** The page device id from local storage, as one JSON object. Fallback
     *  for a registration the page script missed; nothing else is read from
     *  the DOM (see readPageState). */
    private const val PROBE_SCRIPT = """
        (function () {
          return JSON.stringify({
            device: (function(){ try {
              var raw = localStorage.getItem('connect-device-id') || '';
              return raw || null;
            } catch(e){ return null; } })()
          });
        })();
    """

    /**
     * The mirror's decisions, free of Android so they read as rules rather
     * than as conditionals buried in a WebView callback. Ported from
     * Spotishit's PlayCountRules (Spotishit by obeliskbots, AGPL-3.0): the
     * behaviour is theirs, the code is written for wavr.
     */
    object PlayCountRules {
        /** The page is moved to the player's position past this divergence. */
        const val DRIFT_MS = 5_000L

        /** Two alignments of the page are at least this far apart. */
        const val ALIGN_INTERVAL_MS = 10_000L

        /** How many times one track is started on the page before it is given up. */
        const val MAX_STARTS = 3

        /** Answers to a command sent to the page are expected within this
         *  time (Spotishit PlayCountRules.ECHO_MS): no alignment reaction
         *  to our own seek/resume echoes. */
        const val ECHO_MS = 2_500L

        /** Echo window for a track change and for a start command
         *  (Spotishit's PLAY_ECHO_MS): the page takes seconds to load and
         *  start a song, and nothing reacts to its reports meanwhile. wavr
         *  used ECHO_MS for starts and nothing on track change, so startup
         *  lag was read as drift and seeked - the realigning loop. */
        const val PLAY_ECHO_MS = 6_000L

        /** Track starts closer together than this (fast skips) reach the
         *  page as one start (Spotishit PlayCountRules.START_DELAY_MS). */
        const val START_DELAY_MS = 400L

        /** No alignment seek this long after the track lands on the page:
         *  the first landed report is startup lag, not drift, and seeking
         *  a page whose media just loaded reloads the track. */
        const val LAND_SETTLE_MS = 4_000L

        /** Align seeks allowed per track. Past this the page is left to
         *  play steadily - steady play is what counts, not sync. */
        const val MAX_ALIGNS = 4

        /** A start must land on the page within this long, else retry. */
        const val LAND_MS = 9_000L

        /** A refused start is retried after this long. */
        const val REFUSED_RETRY_MS = 2_500L

        /** A start waits at most this long for an advertisement to end. */
        const val AD_WAIT_MS = 120_000L

        /** Shortest time between two resumes of a paused advertisement item
         *  on the page (Spotishit PlayCountRules.AD_RESUME_GAP_MS). */
        const val AD_RESUME_GAP_MS = 4_000L

        /** Spotishit: page not active this long before it is started again. */
        const val IDLE_PAGE_MS = 5_000L

        /** Spotishit: a page that stopped by itself is resumed after this
         *  long, at most every [STOPPED_GAP_MS]. */
        const val STOPPED_MS = 2_500L
        const val STOPPED_GAP_MS = 15_000L

        /** Spotishit: shortest gap between start-again/re-assert attempts. */
        const val AGAIN_GAP_MS = 30_000L

        /** Why a track is not mirrored, or null when it is. */
        fun skipReason(
            enabled: Boolean,
            signedIn: Boolean,
            trackId: String?,
            supported: Boolean,
        ): String? = when {
            !enabled -> "the switch is off"
            !supported -> "this device cannot host the page"
            !signedIn -> "not signed in to Spotify (sp_dc missing)"
            trackId.isNullOrBlank() -> "the row carries no Spotify track"
            else -> null
        }

        /** The page started the track again from the beginning. */
        fun restarted(previousPositionMs: Long, durationMs: Long, positionMs: Long): Boolean =
            durationMs > 0L && previousPositionMs >= durationMs - 5_000L && positionMs < 3_000L

        /**
         * Whether the page should be moved to the player's position
         * now. Divergence is measured against the expected page
         * position (local - [landingLagMs]), not against local
         * itself: the constant offset the page landed with is not
         * drift, and seeking it away cuts counted seconds. Only
         * divergence beyond that offset - a wavr seek the page did
         * not follow, a page that buffered and fell further behind,
         * a page that ran ahead - is aligned, past [DRIFT_MS] and at
         * most once per [ALIGN_INTERVAL_MS].
         */
        fun shouldAlign(
            pageMs: Long,
            localMs: Long,
            landingLagMs: Long,
            sinceLastAlignMs: Long,
        ): Boolean =
            kotlin.math.abs((localMs - pageMs) - landingLagMs) > DRIFT_MS &&
                sinceLastAlignMs >= ALIGN_INTERVAL_MS

        /**
         * The page plays a track other than the one asked for: it went on by
         * itself (its own track ended first, or Spotify continued with related
         * tracks), so it is paused rather than followed.
         */
        fun wentOnByItself(pageUri: String?, wantUri: String, ad: Boolean, paused: Boolean): Boolean =
            !ad && !paused && pageUri != null &&
                pageUri.startsWith("spotify:track:") && pageUri != wantUri

        /** Whether a start should wait instead of being sent again. */
        fun waitForAd(adShowing: Boolean, adSince: Long, now: Long): Boolean =
            adShowing && adSince > 0L && now - adSince < AD_WAIT_MS
    }
}
