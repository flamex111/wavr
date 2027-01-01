package com.music.wavr

import android.app.Application
import androidx.annotation.OptIn
import androidx.compose.ui.ComposeUiFlags
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.media3.common.util.UnstableApi
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.svg.SvgDecoder
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import okhttp3.OkHttpClient
import com.music.wavr.auth.AuthStore
import com.music.wavr.data.DebugLog
import com.music.wavr.data.YouTubeThumbnailFallback
import com.music.wavr.data.lyrics.LyricsTranslation
import androidx.appcompat.app.AppCompatDelegate
import com.music.wavr.ui.player.AndroidPlayerHost
import com.music.wavr.ui.player.PlayerPlatform
import com.music.wavr.data.canvas.CanvasCache
import com.music.wavr.data.smb.SmbCoverFetcher
import com.music.wavr.data.webdav.WebDavCoilAuth
import com.music.wavr.data.canvas.SpotifyToken
import com.music.wavr.data.spotify.SpotifyLibrary
import com.music.wavr.playback.AudioCache
import com.music.wavr.playback.LastPlayed
import com.music.wavr.playback.BoundedContextPersistence
import com.music.wavr.playback.OriginalVersion
import com.music.wavr.data.innertube.Innertube
import com.music.wavr.data.innertube.AndroidStreamHooks
import com.music.wavr.data.listentogether.ListenTogether
import com.music.wavr.data.scrobbling.LastFM
import com.music.wavr.data.scrobbling.ScrobbleRetry
import com.music.wavr.data.settings.AppSettings
import com.music.wavr.data.settings.SearchHistory
import com.music.wavr.data.sources.SourceRegistry
import com.music.wavr.data.stats.ArtistFacts
import com.music.wavr.data.stats.ListeningStats
import com.music.wavr.download.Downloads
import com.music.wavr.download.PlaylistSync
import androidx.work.Configuration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.concurrent.thread

class WavrApplication : Application(), SingletonImageLoader.Factory, Configuration.Provider {

    init {
        // SLF4J (through Ktor) has no provider here and says so on System.err, which
        // R8's Log stripping cannot reach. Only errors from its own setup in a release
        // build. In the constructor, ahead of the content providers that can reach it first.
        if (!BuildConfig.DEBUG) System.setProperty("slf4j.internal.verbosity", "ERROR")
    }

    /** Asked for on first use rather than at launch; see [PlaylistSync.init]. */
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().build()

    @OptIn(UnstableApi::class)
    @kotlin.OptIn(ExperimentalComposeUiApi::class)
    override fun onCreate() {
        super.onCreate()
        PlayerRecovery.install(this)
        // The player is drawn by the shared UI module; this is what it reads
        // underneath — settings, the Canvas decoder, outputs, the party.
        AndroidStreamHooks.installEarly()
        PlayerPlatform.install(AndroidPlayerHost(this))
        com.music.wavr.playback.LockScreenHost.install(this)
        com.music.wavr.ui.AppUi.install(com.music.wavr.ui.AndroidAppUiHost)
        // The shared data layer (lyrics, the YouTube Music client) logs to
        // logcat on debug builds only, as the app's own DebugLog always has.
        if (BuildConfig.DEBUG) {
            DebugLog.sink = DebugLog.Sink { level, tag, message, error ->
                when (level) {
                    'D' -> android.util.Log.d(tag, message, error)
                    'I' -> android.util.Log.i(tag, message, error)
                    'W' -> android.util.Log.w(tag, message, error)
                    else -> android.util.Log.e(tag, message, error)
                }
            }
        } else {
            // R8 strips android.util.Log from a release build (proguard-rules.pro);
            // this stops Media3 composing the lines it would have handed it.
            androidx.media3.common.util.Log.setLogLevel(androidx.media3.common.util.Log.LOG_LEVEL_OFF)
            // java.util.logging reaches logcat without android.util.Log, through
            // the handler Android installs on its root logger — the Discord
            // gateway's connection chatter went out that way.
            java.util.logging.LogManager.getLogManager().reset()
            java.util.logging.Logger.getLogger("").level = java.util.logging.Level.OFF
        }
        // Compose re-votes the window's frame rate from dispatchDraw on every
        // frame (API 35+), and Samsung's View logs each vote together with a
        // stack walk of its caller: measured on an S22, 8,000 lines in two
        // minutes, two stack traces built on the main thread per frame. The app
        // asks for its refresh rate itself (MainActivity.applyPerformanceMode),
        // so those votes buy nothing — and they kept resetting that request.
        ComposeUiFlags.isAdaptiveRefreshRateEnabled = false
        // The Spotify library and import live in the shared module; the tokens are the WebView's.
        SpotifyLibrary.auth = SpotifyLibrary.Auth {
            SpotifyToken.accessToken()?.let { SpotifyLibrary.Tokens(it, SpotifyToken.clientToken()) }
        }
        // The per-app language picker, which YouTube Music's `hl` follows.
        // Full tag (zh-Hant / zh-Hans preserved); Innertube maps to hl/gl.
        Innertube.appLanguage = { AppCompatDelegate.getApplicationLocales().get(0)?.toLanguageTag() }
        migrateScriptOnlyAppLocale()
        LyricsTranslation.cacheDir = cacheDir
        registerActivityLifecycleCallbacks(object : android.app.Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: android.app.Activity) {
                if (activity is MainActivity) com.music.wavr.ui.screens.LockScreenPrompt.maybeAsk(activity)
            }
            override fun onActivityCreated(activity: android.app.Activity, savedInstanceState: android.os.Bundle?) {}
            override fun onActivityStarted(activity: android.app.Activity) {}
            override fun onActivityPaused(activity: android.app.Activity) {}
            override fun onActivityStopped(activity: android.app.Activity) {}
            override fun onActivitySaveInstanceState(activity: android.app.Activity, outState: android.os.Bundle) {}
            override fun onActivityDestroyed(activity: android.app.Activity) {}
        })
        // PlaybackService shares this process, so seeding the cookie here means
        // stream resolution is authenticated from the first play onwards.
        authStore = AuthStore(this)
        // Opened off the main thread, alongside everything below: none of these
        // reads a setting or the session, and between them they are the slowest
        // opens at startup — SourceRegistry's encrypted store most of all.
        // Started only once [AuthStore] exists, because both encrypted stores
        // share one keystore master key and a first launch must not have two
        // threads racing to create it. Joined before onCreate returns, so
        // nothing that runs after startup can see any of them half open.
        val backgroundInit = thread(name = "startup-init") {
            // Tidal/Qobuz broker sessions are secrets, so they are kept in the encrypted
            // platform store; wired before the registry builds those sources, which read
            // it. AppContextHolder first: the Android LosslessStore errors without
            // it, and its init already touches the cache dir. This is what makes the
            // broker's one-time captcha check survive a restart — without it the session
            // lives in memory only and the check is asked for again on every launch.
            com.music.wavr.platform.AppContextHolder.context = this
            com.music.wavr.data.sources.lossless.LosslessStore.read =
                com.music.wavr.platform.LosslessStore.read
            com.music.wavr.data.sources.lossless.LosslessStore.write =
                com.music.wavr.platform.LosslessStore.write
            com.music.wavr.data.sources.lossless.LosslessStore.manifestFile =
                com.music.wavr.platform.LosslessStore.manifestFile
            // A session that ran out while the app was closed is reported (and its source
            // switched off by the watcher below) like any other.
            com.music.wavr.data.sources.lossless.LosslessProvider.all.forEach { it.session.reload() }
            SourceRegistry.init(this)
            // Renews a held Tidal/Qobuz session in its last hour — no captcha — and
            // switches its source off if the session is lost instead. "In use" is a
            // lossless source being switched on: the registry's own configs are the
            // standing record of the switches. The notice is logged; there is no
            // Toast at startup.
            com.music.wavr.data.sources.lossless.LosslessSource.watchExpiry(
                scope = CoroutineScope(Dispatchers.Main),
                inUse = SourceRegistry.configs.map { configs ->
                    configs.any { it.enabled && it.kind.isLossless }
                },
                notifyCaptcha = { provider ->
                    // One toast per captcha episode, persisted across
                    // restarts; later watcher passes stay silent.
                    if (provider.session.consumeCaptchaNotice()) {
                        com.music.wavr.data.TrackLog.w(
                            "Wavr",
                            "${provider.label}: one-time verify needed in Settings > Sources (captcha); Monochrome keeps serving meanwhile",
                        )
                        android.os.Handler(android.os.Looper.getMainLooper()).post {
                            android.widget.Toast.makeText(
                                this,
                                "${provider.label} needs a one-time verify in Settings → Sources",
                                android.widget.Toast.LENGTH_LONG,
                            ).show()
                        }
                    }
                },
                notify = { provider ->
                    com.music.wavr.data.TrackLog.w(
                        "Wavr",
                        "${provider.label}: lossless session expired; verify again on the Sources screen",
                    )
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        android.widget.Toast.makeText(
                            this,
                            "${provider.label} session expired — verify again in Settings → Sources",
                            android.widget.Toast.LENGTH_LONG,
                        ).show()
                    }
                },
            )
            // Laya's closed-app piece: T-60/T-30 alarms renew the
            // Tidal/Qobuz session in the background (no captcha), so a
            // session verified once survives a day-plus unseen.
            com.music.wavr.data.sources.LosslessReminderAlarms.install(
                this,
                CoroutineScope(Dispatchers.Main),
            )
            // Warm Apple's scraped canvas token off the first track.
            thread(name = "canvas-token-warm") {
                runCatching { com.music.wavr.data.canvas.AppleMusicCanvas.prewarm() }
            }
            AndroidStreamHooks.initInnerTubeX(this)
            // Its own directory: canvas clips are looping video, not audio, and
            // belong in a cache AudioCache's own limit and eviction policy were
            // never sized for. See CanvasCache's doc for why this one exists at
            // all — it is the fix for canvas clips re-fetching the same few
            // seconds of video from the network on every loop.
            CanvasCache.init(this)
        }
        // Migration-safe: an old single cookie becomes the first encrypted
        // session, while newer installs restore the profile the listener chose.
        val restoredSession = authStore.activeSession
        if (restoredSession != null && authStore.activeAccountId == null) {
            authStore.select(restoredSession.accountId, restoredSession.activeProfileId)
        }
        authStore.cookie = restoredSession?.cookie
        Innertube.cookie = restoredSession?.cookie
        // Which account that cookie actually acts as. Read here rather than on
        // demand so the answer is usually in hand before the first request needs
        // it: a play registered under the wrong account is indistinguishable, to
        // the listener, from one that was never registered at all. Fire and
        // forget — every caller works without it, just less precisely.
        if (restoredSession != null) {
            // After the cookie, never before: setting the cookie clears any
            // channel the last session was acting as, so restoring the choice
            // first would restore it into the value about to be wiped.
            restoredSession.profiles.firstOrNull { it.profileId == restoredSession.activeProfileId }
                ?.let { Innertube.selectChannel(it.pageId, it.dataSyncId, it.authUser) }
            CoroutineScope(Dispatchers.IO).launch { Innertube.ensureSessionScope() }
        }
        AppSettings.init(this, authStore)
        // The durable scrobble queue: it has to be open before the first listen
        // can be accepted, and delivery starts from the flush below.
        ScrobbleRetry.install(this)
        // After AppSettings: fetches Automix's models as soon as Automix is on,
        // rather than waiting for the first song it would mix.
        com.music.wavr.playback.smart.AutomixModels.install(this)
        // Restores the addon token, so the first search after a process restart
        // doesn't have to attest the device again.
        com.music.wavr.data.sources.addon.AddonAuth.init(this)
        // Before anything resolves a track: an addon with `checkValidLossless`
        // is gated on this, and the gate reads "no" until it has looked.
        com.music.wavr.playback.audio.LosslessOutput.init(this)
        // Restores a party this device is still a member of, so a process death
        // mid-session is something the rest of the party never sees. The socket
        // and the clock offset are not restored — both are re-established on
        // the next connect, which is the only way to be sure they are current.
        ListenTogether.init(this)
        SearchHistory.init(this)
        LastPlayed.init(this)
        // Additive extras: blocked songs, per-song EQ presets, smart
        // playlists and the listener's own .lrc files. All empty by
        // default, so a fresh install behaves exactly as before.
        com.music.wavr.data.extras.BlockedSongs.init(this)
        com.music.wavr.data.extras.PerSongEq.init(this)
        com.music.wavr.data.extras.SmartPlaylists.init(this)
        com.music.wavr.data.extras.CustomLyrics.init(this)
        com.music.wavr.data.lyrics.LyricsRepository.customLyricsProvider =
            com.music.wavr.data.extras.CustomLyrics::linesFor
        BoundedContextPersistence.init(this)
        com.music.wavr.playback.PartyPersonalQueueStash.init(this)
        // Which tracks the listener has reverted to YouTube's own upload. Read
        // by [Song.toMediaItem], so it has to be open before the restart
        // snapshot below is turned back into queue items.
        OriginalVersion.init(this)
        // What's already saved to Downloads, and the playlist sync that reads
        // it. Both parsed on their own thread: [Downloads.init] decodes three
        // JSON blobs whose size follows the size of someone's download library,
        // and doing that between process start and the first frame is a cost
        // that only grows with use.
        //
        // Started here rather than in [backgroundInit] because PlaylistSync
        // reads a setting as well as the record, so it has to follow
        // [AppSettings.init] above; joined below, so everything after startup —
        // including the orphan reclamation, which treats the record as its list
        // of live files — still sees a fully loaded one.
        val recordInit = thread(name = "startup-records") {
            Downloads.init(this)
        }
        // The device's own listening record. Opened here rather than in
        // PlaybackService because the Replay page reads it from the UI side and
        // both live in this process — one owner, one directory.
        ListeningStats.init(this)
        // Home-feed learning from full plays vs skips; local only.
        com.music.wavr.data.home.HomeSignalStore.init(this)
        // After AppSettings, whose switch decides whether half of it runs.
        ArtistFacts.init(this)
        // One cache directory can only be opened once per process, and
        // PlaybackService shares this one — so it's opened here, not there.
        AudioCache.init(this)
        // The offscreen WebView that mints a Spotify access token from the
        // listener's own session cookie needs a Context, and nothing in the
        // suspend call chain that reaches it (a track's canvas lookup) has
        // one to hand — see SpotifyToken's doc for why.
        SpotifyToken.init(this)
        // Spotify Connect: register this phone as a device Spotify's own apps
        // can see and control (ported from Spotishit, AGPL-3.0, with permission).
        // Unmistakable build marker: printed before the manager is touched, so a
        // device log proves which APK ran even if the port itself fails to load.
        com.music.wavr.data.TrackLog.i(
            "ConnectPort",
            "BUILD MARKER connect-port-4 — Spotify Connect manager present in this APK " +
                "(version=${BuildConfig.VERSION_NAME} code=${BuildConfig.VERSION_CODE})",
        )
        runCatching { com.music.wavr.data.spotify.SpotifyPlayMirror.init(this) }
            .onFailure { com.music.wavr.data.DebugLog.w("SpotifyPlayMirror", "init failed: ${it.message}") }
        runCatching { com.music.wavr.data.spotify.connect.SpotifyConnect.init(this) }
            .onFailure { com.music.wavr.data.DebugLog.w("SpotifyConnect", "init failed: ${it.message}") }
        // A sideloaded update is just a new APK over the old one, so app data —
        // including whatever the old build left in the image cache — survives
        // it untouched. Wipe that on the first launch of a higher versionCode so
        // a format change between builds can't serve stale bytes.
        //
        // The song cache is deliberately *not* wiped here any more. It is the
        // Cached songs folder and what plays offline, and clearing it on every
        // update is what made the whole folder disappear overnight whenever a
        // new build was installed. A build that really does change its keys or
        // its bytes says so through AudioCache's own cache format instead.
        // Image cache is NOT wiped on update any more: Krishna installs a
        // new build almost daily, and wiping meant every cover downloaded
        // again from network - art "der se load" after every update. Coil
        // keys are URLs; a format change can bump the cache directory name.
        AppSettings.consumeVersionUpdate(BuildConfig.VERSION_CODE)
        recordInit.join()
        // Deliberately still on the main thread: init registers a lifecycle
        // observer, and Android refuses addObserver off it. The join above is
        // what lets it read a record that is already loaded rather than racing
        // the decode.
        PlaylistSync.init(this)
        // Before anything could run a scheduled backup: its worker reads the
        // account and the schedule this loads.
        com.music.wavr.data.backup.DriveBackup.init(this)
        // Initialize LastFM with saved settings if available
        initLastfm()
        // The public "apps open right now" count; see Presence.
        com.music.wavr.data.presence.AndroidPresence.install(this)
        backgroundInit.join()
        // Offline packages no record points at are reclaimed away from the
        // startup path: a save interrupted by process death, or a re-download
        // whose directory moved, leaves the whole package — segments, lyrics
        // and cover — with nothing that will ever read it. Deliberately after
        // [Downloads.init] (the record is the reference) and off the joined
        // thread, because deleting files is not something the first frame should
        // wait for, and the age guard means nothing in flight can match.
        CoroutineScope(Dispatchers.IO).launch {
            Downloads.reclaimOrphanedPackages(this@WavrApplication)
            Downloads.reclaimOrphanedArtwork(this@WavrApplication)
        }
        // Listens queued before the app was killed go out now rather than
        // waiting for the next play to trigger a flush. Off the joined thread:
        // a service that is slow to answer must not delay the first frame.
        ScrobbleRetry.flushAsync()
    }

    /**
     * Coil's own transport, separate from [Http][com.music.wavr.data.Http]'s
     * playback-tuned client.
     *
     * Wikimedia (which serves signature art) answers generic clients with
     * HTTP 403 under its User-Agent policy, so every image request carries an
     * identifying agent. Anything else falls through to Coil's own fetchers.
     */
    private val coilHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dispatcher(okhttp3.Dispatcher().apply { maxRequestsPerHost = 10 })
            .connectTimeout(5, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(9, java.util.concurrent.TimeUnit.SECONDS)
            .addInterceptor { chain ->
                chain.proceed(
                    chain.request().newBuilder()
                        .header(
                            "User-Agent",
                            "Wavr/${BuildConfig.VERSION_NAME} (Android; +https://github.com/kushagrasinghx/Wavr)",
                        )
                        .build(),
                )
            }
            .build()
    }

    /**
     * Artwork loading, which was previously left entirely on Coil's defaults.
     *
     * The defaults aren't unreasonable, but the disk cache is sized at 2% of
     * free space — which on a full phone is the 10MB floor, a few screens of
     * covers, and covers are exactly the thing worth still having tomorrow.
     * Naming a directory alongside it keeps that cache somewhere identifiable
     * rather than in the process's temp dir.
     */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            // Covers on the WebDAV server need the credential or every one
            // of them 401s — which reads as "this track has no artwork".
            // Coil's own transport never sees Http.client's interceptor, so
            // the header is attached per request instead. See WebDavCoilAuth.
            .components {
                add(WebDavCoilAuth())
                // A larger YouTube cover than the video has 404s; this
                // falls back to the size every video has. See the class.
                add(YouTubeThumbnailFallback())
                // Covers filed on the SMB share; anything else falls
                // through to Coil's own fetchers. See SmbCoverFetcher.
                add(SmbCoverFetcher.Factory())
                // Artist signatures are usually SVG, which Coil can't
                // decode without this. See ArtistSignatureRepository.
                add(SvgDecoder.Factory())
                // Wikimedia 403s Coil's default client; see [coilHttpClient].
                add(OkHttpNetworkFetcherFactory(callFactory = { coilHttpClient }))
            }
            .memoryCache {
                val am = context.getSystemService(android.app.ActivityManager::class.java)
                val lowRam = am == null || am.isLowRamDevice || am.memoryClass <= 192
                MemoryCache.Builder()
                    .maxSizePercent(context, if (lowRam) 0.08 else 0.12)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(64L * 1024 * 1024)
                    .build()
            }
            // Covers arriving with a hard cut read as the list flickering as
            // it scrolls; a short fade reads as them developing (off on low-RAM
            // devices to avoid holding two bitmap buffers per tile).
            .crossfade(
                run {
                    val am = context.getSystemService(android.app.ActivityManager::class.java)
                    if (am == null || am.isLowRamDevice || am.memoryClass <= 192) 0 else 60
                },
            )
            .allowHardware(!emulatedGpu)
            .build()

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        val shouldClear = level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
        if (shouldClear) {
            runCatching { SingletonImageLoader.get(this).memoryCache?.clear() }
            runCatching { com.music.wavr.ui.player.clearArtworkBackdropCaches() }
            runCatching { com.music.wavr.ui.player.clearArtworkPaletteCache() }
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        runCatching { SingletonImageLoader.get(this).memoryCache?.clear() }
        runCatching { com.music.wavr.ui.player.clearArtworkBackdropCaches() }
        runCatching { com.music.wavr.ui.player.clearArtworkPaletteCache() }
    }

    /**
     * Whether graphics here go through an emulator's GL translator rather than
     * a real GPU driver — see [newImageLoader].
     *
     * On BlueStacks (Android 9) uploading a hardware bitmap aborts the whole
     * process: the renderer turns a cover into a texture, the translator
     * answers GL_INVALID_ENUM, and hwui's own error check kills the app —
     * `glGenTextures error! GL_INVALID_ENUM`, from RenderThread, each time the
     * app came back to the foreground with a 640px cover to decode. Covers in
     * ordinary bitmaps never take that path.
     *
     * Asked of the driver on disk rather than of build properties, because
     * emulators spoof those — BlueStacks reports itself as a Qualcomm Galaxy
     * S22. `libEGL_emulation` is the AOSP emulator's translator, which no
     * phone ships.
     */
    private val emulatedGpu: Boolean by lazy {
        listOf("/vendor/lib64", "/vendor/lib", "/system/lib64", "/system/lib")
            .any { java.io.File("$it/egl/libEGL_emulation.so").exists() }
    }

    private fun initLastfm() {
        val sessionKey = AppSettings.lastfmSessionKey.value
        if (sessionKey.isBlank()) return
        val endpoint = AppSettings.lastfmEndpoint.value.ifBlank { LastFM.DEFAULT_API_ENDPOINT }
        val apiKey = AppSettings.lastfmApiKey.value.trim()
        val secret = AppSettings.lastfmSecret.value.trim()
        if (apiKey.isBlank() || secret.isBlank()) return
        LastFM.configure(
            endpoint = endpoint,
            apiKey = apiKey,
            secret = secret,
            sessionKey = sessionKey,
        )
    }

    companion object {
        lateinit var authStore: AuthStore
            private set

        /**
         * One-time move from region-less script tags to regional ones.
         *
         * Early builds of the Simplified/Traditional picker stored `zh-Hant` /
         * `zh-Hans`. Android Views resolve those (script qualifiers), but the
         * shared Compose resources only match language + region — so Settings
         * read Traditional while the player read Simplified. Regional tags
         * match on both systems. Bare `zh` is left alone: it historically
         * meant Simplified.
         */
        private fun migrateScriptOnlyAppLocale() {
            val current = AppCompatDelegate.getApplicationLocales().get(0)?.toLanguageTag()
            val replacement = when (current) {
                "zh-Hant" -> "zh-TW"
                "zh-Hans" -> "zh-CN"
                else -> return
            }
            AppCompatDelegate.setApplicationLocales(
                androidx.core.os.LocaleListCompat.forLanguageTags(replacement),
            )
        }
    }
}
