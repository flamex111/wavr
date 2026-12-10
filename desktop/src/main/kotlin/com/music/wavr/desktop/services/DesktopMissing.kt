package com.music.wavr.desktop.services

import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.model.Song
import com.music.wavr.desktop.LocalEmbeddedArt
import com.music.wavr.desktop.state.WavrAppState
import com.music.wavr.desktop.storage.DesktopPaths
import com.music.wavr.desktop.storage.SavedAlbum
import com.music.wavr.desktop.storage.SavedPlaylist
import com.music.wavr.desktop.storage.StoredSong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.FontMetrics
import java.awt.GradientPaint
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.Properties
import java.util.concurrent.atomic.AtomicBoolean
import javax.imageio.ImageIO
import javax.swing.JFileChooser
import javax.swing.SwingUtilities
import javax.swing.filechooser.FileNameExtensionFilter
import kotlin.math.roundToInt

/**
 * The desktop features that had no home yet: sleep timer, song/artist
 * blocklist, lyrics-translation language, auto-download of liked songs,
 * headphone EQ profiles, local-file import, library backup export/import
 * and a shareable lyrics card.
 *
 * Everything here is self-contained state (its own small files under
 * [DesktopPaths.dataDir]) plus calls into [WavrAppState]; nothing in this
 * object touches the library store directly. All file dialogs run on the
 * Swing EDT; all slow work (downloads, backup IO, card rendering) runs on
 * [WavrAppState.runBg]. Failures surface as toasts, never as crashes.
 *
 * Wiring assumptions (methods the wiring hunk adds to [WavrAppState]):
 *  - `addLocalSongs(songs: List<Song>)`
 *  - `applyImportedLibrary(liked: List<Song>, playlists: List<SavedPlaylist>, albums: List<SavedAlbum>)`
 *    which merges (dedupes) into the current library and persists.
 */
object DesktopMissing {

    // ------------------------------------------------------------------
    // Shared plumbing
    // ------------------------------------------------------------------

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Any()

    private val blocklistFile: File get() = File(DesktopPaths.dataDir, "blocklist.properties")
    private val prefsFile: File get() = File(DesktopPaths.dataDir, "desktop-missing.properties")

    /** Runs [block] on the Swing EDT (immediately if already there). */
    private inline fun onEdt(noinline block: () -> Unit) {
        if (SwingUtilities.isEventDispatchThread()) block() else SwingUtilities.invokeLater(block)
    }

    private fun loadProperties(file: File): Properties {
        val props = Properties()
        runCatching {
            if (file.isFile) FileInputStream(file).use { props.load(it) }
        }
        return props
    }

    /** Atomic-ish properties write; false if the disk said no. */
    private fun saveProperties(file: File, props: Properties, comment: String): Boolean = runCatching {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, "${file.name}.tmp")
        FileOutputStream(tmp).use { props.store(it, comment) }
        if (!tmp.renameTo(file)) {
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        }
        true
    }.getOrDefault(false)

    private fun savePrefs(): Boolean {
        val props = Properties()
        props.setProperty("translation.language", _translationLanguage.value)
        props.setProperty("liked.autoDownload", _likedAutoDownload.value.toString())
        return saveProperties(prefsFile, props, "wavr desktop preferences")
    }

    // ------------------------------------------------------------------
    // Sleep timer: fade the volume over the last 20 s, pause, restore.
    // ------------------------------------------------------------------

    private val _sleepActive = MutableStateFlow(false)
    val sleepActive: StateFlow<Boolean> = _sleepActive.asStateFlow()

    /** Countdown label like "Sleep · 04:59", null when no timer is running. */
    private val _sleepLabel = MutableStateFlow<String?>(null)
    val sleepLabel: StateFlow<String?> = _sleepLabel.asStateFlow()

    private var sleepJob: Job? = null
    private var sleepGeneration = 0

    /** Volume captured when the fade began; restored on end/cancel. */
    @Volatile
    private var sleepFadeOriginalVolume: Int? = null

    /**
     * Starts (or replaces) the sleep timer. `minutes <= 0` means "off" and
     * cancels any running timer. In the last 20 seconds the player volume
     * fades to zero; then playback pauses (if playing) and the pre-fade
     * volume is restored so the next play starts at the usual level.
     * Volume is driven through `app.player.setVolume` directly so the faded
     * values are never persisted into settings.
     */
    fun startSleepTimer(app: WavrAppState, minutes: Int) {
        if (minutes <= 0) {
            cancelSleepTimer(app)
            return
        }
        val totalMs = minutes.coerceAtMost(24 * 60).toLong() * 60_000L
        val generation: Int
        synchronized(lock) {
            sleepJob?.cancel()
            generation = ++sleepGeneration
            // A replaced timer mid-fade: put the volume back before the new
            // countdown starts, so the fade baseline is the real volume.
            sleepFadeOriginalVolume?.let { app.player.setVolume(it) }
            sleepFadeOriginalVolume = null
        }
        _sleepActive.value = true
        _sleepLabel.value = sleepLabelFor(totalMs)
        app.showToast("Sleep timer set for $minutes min")
        sleepJob = scope.launch {
            val fadeMs = minOf(20_000L, totalMs)
            val deadline = System.currentTimeMillis() + totalMs
            var originalVolume: Int? = null
            while (true) {
                val remaining = deadline - System.currentTimeMillis()
                if (remaining <= 0L) break
                synchronized(lock) { if (generation != sleepGeneration) return@launch }
                _sleepLabel.value = sleepLabelFor(remaining)
                if (remaining <= fadeMs) {
                    if (originalVolume == null) {
                        originalVolume = app.player.state.value.volume
                        sleepFadeOriginalVolume = originalVolume
                    }
                    val faded = (originalVolume * remaining.toDouble() / fadeMs).roundToInt()
                    app.player.setVolume(faded.coerceIn(0, 100))
                    delay(minOf(250L, remaining))
                } else {
                    // Wake once a second for the label, sooner at fade start.
                    delay(minOf(1_000L, remaining - fadeMs))
                }
            }
            synchronized(lock) { if (generation != sleepGeneration) return@launch }
            if (app.player.state.value.isPlaying) app.player.togglePlayPause()
            (originalVolume ?: sleepFadeOriginalVolume)?.let { app.player.setVolume(it) }
            synchronized(lock) {
                if (generation == sleepGeneration) {
                    sleepFadeOriginalVolume = null
                    sleepJob = null
                }
            }
            _sleepActive.value = false
            _sleepLabel.value = null
            app.showToast("Sleep timer ended — playback paused")
        }
    }

    fun cancelSleepTimer(app: WavrAppState) {
        val wasActive: Boolean
        synchronized(lock) {
            wasActive = _sleepActive.value
            sleepGeneration++
            sleepJob?.cancel()
            sleepJob = null
            sleepFadeOriginalVolume?.let { app.player.setVolume(it) }
            sleepFadeOriginalVolume = null
        }
        _sleepActive.value = false
        _sleepLabel.value = null
        if (wasActive) app.showToast("Sleep timer cancelled")
    }

    private fun sleepLabelFor(remainingMs: Long): String {
        val totalSeconds = (remainingMs + 999L) / 1_000L
        val hours = totalSeconds / 3_600L
        val minutes = (totalSeconds % 3_600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            "Sleep · %d:%02d:%02d".format(Locale.ROOT, hours, minutes, seconds)
        } else {
            "Sleep · %02d:%02d".format(Locale.ROOT, minutes, seconds)
        }
    }

    // ------------------------------------------------------------------
    // Blocklist: songs and artists, persisted in blocklist.properties.
    // ------------------------------------------------------------------

    @Volatile
    private var blockedSongIds: Set<String> = emptySet()

    /** Entries are "id:<artistId>" and/or "name:<normalized artist name>". */
    @Volatile
    private var blockedArtists: Set<String> = emptySet()

    private fun saveBlocklist(): Boolean {
        val props = Properties()
        props.setProperty("version", "1")
        blockedSongIds.sorted().forEachIndexed { i, id -> props.setProperty("song.$i", id) }
        blockedArtists.sorted().forEachIndexed { i, entry -> props.setProperty("artist.$i", entry) }
        return saveProperties(blocklistFile, props, "wavr blocked songs and artists")
    }

    private fun artistKeys(song: Song): List<String> {
        val keys = mutableListOf<String>()
        song.artistId?.takeIf(String::isNotBlank)?.let { keys += "id:$it" }
        normalizeArtist(song.artist).takeIf(String::isNotBlank)?.let { keys += "name:$it" }
        return keys
    }

    private fun normalizeArtist(name: String): String = name
        .trim()
        .lowercase(Locale.ROOT)
        .removeSuffix("- topic")
        .trim()
        .replace(Regex("\\s+"), " ")

    fun isArtistBlocked(song: Song): Boolean =
        artistKeys(song).any { it in blockedArtists }

    /** True when the song itself or its artist is blocked. */
    fun isBlocked(song: Song): Boolean =
        song.videoId in blockedSongIds || isArtistBlocked(song)

    fun toggleBlockSong(app: WavrAppState, song: Song) {
        val nowBlocked: Boolean
        synchronized(lock) {
            nowBlocked = song.videoId !in blockedSongIds
            blockedSongIds = if (nowBlocked) blockedSongIds + song.videoId else blockedSongIds - song.videoId
        }
        val saved = saveBlocklist()
        app.showToast(
            when {
                !saved -> "Couldn't save the blocklist"
                nowBlocked -> "Blocked '${song.title}'"
                else -> "Unblocked '${song.title}'"
            },
        )
        skipIfCurrentBlocked(app)
    }

    fun toggleBlockArtist(app: WavrAppState, song: Song) {
        val keys = artistKeys(song)
        if (keys.isEmpty()) {
            app.showToast("No artist to block for '${song.title}'")
            return
        }
        val nowBlocked: Boolean
        synchronized(lock) {
            nowBlocked = keys.none { it in blockedArtists }
            blockedArtists = if (nowBlocked) blockedArtists + keys else blockedArtists - keys.toSet()
        }
        val saved = saveBlocklist()
        app.showToast(
            when {
                !saved -> "Couldn't save the blocklist"
                nowBlocked -> "Blocked artist ${song.artist}"
                else -> "Unblocked artist ${song.artist}"
            },
        )
        skipIfCurrentBlocked(app)
    }

    private fun skipIfCurrentBlocked(app: WavrAppState) {
        val current = app.player.state.value.currentTrack ?: return
        if (isBlocked(current)) app.player.next()
    }

    // ------------------------------------------------------------------
    // Lyrics translation language (persisted; default "" (Auto)).
    // ------------------------------------------------------------------

    private val _translationLanguage = MutableStateFlow("")
    val translationLanguage: StateFlow<String> = _translationLanguage.asStateFlow()

    fun setTranslationLanguage(code: String) {
        val clean = code.trim().lowercase(Locale.ROOT)
        if (clean.isBlank()) return
        _translationLanguage.value = clean
        savePrefs()
    }

    // ------------------------------------------------------------------
    // Auto-download liked songs.
    // ------------------------------------------------------------------

    private val _likedAutoDownload = MutableStateFlow(false)
    val likedAutoDownload: StateFlow<Boolean> = _likedAutoDownload.asStateFlow()

    private val likedDownloadRunning = AtomicBoolean(false)

    // Loads persisted state. Declared here, after every flow it touches,
    // because init blocks run in textual order with property initializers.
    init {
        val props = loadProperties(blocklistFile)
        blockedSongIds = props.stringPropertyNames()
            .filter { it.startsWith("song.") }
            .mapNotNull { props.getProperty(it)?.takeIf(String::isNotBlank) }
            .toSet()
        blockedArtists = props.stringPropertyNames()
            .filter { it.startsWith("artist.") }
            .mapNotNull { props.getProperty(it)?.takeIf(String::isNotBlank) }
            .toSet()

        val prefs = loadProperties(prefsFile)
        _translationLanguage.value = prefs.getProperty("translation.language")
            ?: ""
        _likedAutoDownload.value = prefs.getProperty("liked.autoDownload")?.toBooleanStrictOrNull() ?: false
    }

    fun setLikedAutoDownload(app: WavrAppState, on: Boolean) {
        _likedAutoDownload.value = on
        val saved = savePrefs()
        app.showToast(
            when {
                !saved -> "Couldn't save that setting"
                on -> "Liked songs will download automatically"
                else -> "Auto-download of liked songs off"
            },
        )
        if (on) onLikedChanged(app)
    }

    /**
     * Call whenever the liked list changes. When auto-download is on, every
     * liked song that is not already on disk is downloaded (sequentially, in
     * the background). Local files and already-downloaded songs are skipped;
     * overlapping calls collapse into the run already in flight.
     */
    fun onLikedChanged(app: WavrAppState) {
        if (!_likedAutoDownload.value) return
        if (!likedDownloadRunning.compareAndSet(false, true)) return
        app.runBg {
            try {
                val saveLyrics = app.ui.value.settings.extras.downloadLyrics
                val missing = app.ui.value.likedSongs.filter { song ->
                    song.videoId.isNotBlank() &&
                        !song.videoId.startsWith("local:") &&
                        song.localPath == null &&
                        !app.downloads.isDownloaded(song.videoId)
                }
                if (missing.isEmpty()) return@runBg
                var saved = 0
                var failed = 0
                for (song in missing) {
                    // download() is blocking; runBg is the app's IO scope.
                    if (app.downloads.download(song, saveLyrics).isSuccess) saved++ else failed++
                }
                app.showToast(
                    when {
                        failed == 0 -> "Downloaded $saved liked song${if (saved == 1) "" else "s"}"
                        saved == 0 -> "Couldn't download liked songs"
                        else -> "Downloaded $saved liked songs · $failed failed"
                    },
                )
            } catch (e: Exception) {
                app.showToast("Liked-song download failed: ${e.message ?: "unknown error"}")
            } finally {
                likedDownloadRunning.set(false)
            }
        }
    }

    // ------------------------------------------------------------------
    // Headphone EQ profiles (AutoEq-style corrective curves).
    //
    // Gains are dB per band for the app's 10-band EQ
    // (31.25 / 62.5 / 125 / 250 / 500 / 1k / 2k / 4k / 8k / 16k Hz),
    // hand-tuned approximations of each model's known tonal balance —
    // taming boomy bass and harsh treble toward a flatter response.
    // They are starting points, not lab measurements.
    // ------------------------------------------------------------------

    private val autoEqCurves: Map<String, List<Float>> = linkedMapOf(
        "realme Buds Air 5 Pro" to listOf(-3f, -3.5f, -2.5f, -1f, 0f, 0.5f, 1f, -1f, -2f, -1f),
        "realme Buds T300" to listOf(-2.5f, -3f, -2f, -0.5f, 0.5f, 1f, 0.5f, -1.5f, -2.5f, -1.5f),
        "boAt Airdopes 141" to listOf(-4f, -4f, -3f, -1.5f, 0f, 1f, 1.5f, 0.5f, -1f, -2f),
        "Nothing Ear (a)" to listOf(-2f, -2.5f, -1.5f, -0.5f, 0f, 0.5f, 1f, -0.5f, -1.5f, -0.5f),
        "AirPods Pro (2nd gen)" to listOf(-1.5f, -1.5f, -1f, -0.5f, 0f, 0.5f, 1f, 0f, -1f, 0.5f),
        "Sony WH-1000XM5" to listOf(-3f, -3f, -2f, -0.5f, 0.5f, 1.5f, 2f, 1f, 0.5f, 1f),
        "JBL Tune 770NC" to listOf(-3.5f, -3.5f, -2.5f, -1f, 0f, 1f, 1.5f, 0f, -1f, -0.5f),
        "Sennheiser Momentum 4" to listOf(-1.5f, -1.5f, -1f, 0f, 0.5f, 1f, 1f, 0.5f, 0f, 0.5f),
    )

    val autoEqProfiles: List<String> get() = autoEqCurves.keys.toList()

    fun applyAutoEq(app: WavrAppState, name: String) {
        val entry = autoEqCurves.entries.firstOrNull { it.key.equals(name.trim(), ignoreCase = true) }
        if (entry == null) {
            app.showToast("No EQ profile named '$name'")
            return
        }
        runCatching {
            app.updateExtras {
                it.copy(eqEnabled = true, eqPreset = entry.key, eqGains = entry.value)
            }
            app.applyAudioFx()
        }.onSuccess {
            app.showToast("EQ profile applied: ${entry.key}")
        }.onFailure {
            app.showToast("Couldn't apply EQ profile: ${it.message ?: "unknown error"}")
        }
    }

    // ------------------------------------------------------------------
    // Local file import.
    // ------------------------------------------------------------------

    private val audioExtensions = listOf(
        "mp3", "flac", "m4a", "aac", "ogg", "opus", "wav", "wma", "aiff", "aif", "alac", "webm",
    )

    /**
     * Multi-select audio file picker on the EDT. Each file becomes a [Song]
     * with `localPath`/`localUri` set and a stable `local:<hash>` id derived
     * from its absolute path, handed to `app.addLocalSongs(...)`.
     */
    fun importLocalFiles(app: WavrAppState) {
        onEdt {
            runCatching {
                val chooser = JFileChooser().apply {
                    dialogTitle = "Import local music"
                    isMultiSelectionEnabled = true
                    fileSelectionMode = JFileChooser.FILES_ONLY
                    fileFilter = FileNameExtensionFilter(
                        "Audio files (${audioExtensions.joinToString(", ")})",
                        *audioExtensions.toTypedArray(),
                    )
                    val musicDir = File(System.getProperty("user.home"), "Music")
                    if (musicDir.isDirectory) currentDirectory = musicDir
                }
                if (chooser.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) return@onEdt
                val files = chooser.selectedFiles.filter { it.isFile }
                if (files.isEmpty()) {
                    app.showToast("No audio files selected")
                    return@onEdt
                }
                // Tag/cover extraction is file IO: off the EDT, so picking
                // a folder of FLACs doesn't freeze the window.
                scope.launch(Dispatchers.IO) {
                    val songs = files.map(::songFromLocalFile).distinctBy { it.videoId }
                    app.addLocalSongs(songs)
                    app.showToast("Imported ${songs.size} local song${if (songs.size == 1) "" else "s"}")
                }
            }.onFailure {
                app.showToast("Import failed: ${it.message ?: "unknown error"}")
            }
        }
    }

    private fun songFromLocalFile(file: File): Song {
        val path = file.absolutePath
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(path.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(Locale.ROOT, it) }
            .take(24)
        // "Artist - Title.ext" is the common naming; otherwise the whole
        // file name is the title and the artist stays unknown.
        val base = file.nameWithoutExtension.replace('_', ' ').trim()
        val separator = base.indexOf(" - ")
        val artist = if (separator > 0) base.substring(0, separator).trim() else "Unknown Artist"
        val title = if (separator > 0) base.substring(separator + 3).trim() else base
        return Song(
            videoId = "local:$hash",
            title = title.ifBlank { file.name },
            artist = artist.ifBlank { "Unknown Artist" },
            // The file's own embedded cover (or its folder cover), cached
            // as an image — never null just because the track is local.
            thumbnailUrl = LocalEmbeddedArt.coverUriFor(file),
            localUri = file.toURI().toString(),
            localPath = path,
        )
    }

    // ------------------------------------------------------------------
    // Library backup export / import (JSON).
    // ------------------------------------------------------------------

    @Serializable
    private data class BackupFile(
        val version: Int = 1,
        val exportedAtEpochMs: Long = 0L,
        val liked: List<StoredSong> = emptyList(),
        val playlists: List<SavedPlaylist> = emptyList(),
        val albums: List<SavedAlbum> = emptyList(),
        val blockedSongs: List<String> = emptyList(),
        val blockedArtists: List<String> = emptyList(),
        val translationLanguage: String = "",
        val likedAutoDownload: Boolean = false,
    )

    private val backupJson = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun exportBackup(app: WavrAppState) {
        val ui = app.ui.value
        val backup = BackupFile(
            version = 1,
            exportedAtEpochMs = System.currentTimeMillis(),
            liked = ui.likedSongs.map(StoredSong::from),
            playlists = ui.savedPlaylists,
            albums = ui.savedAlbums,
            blockedSongs = blockedSongIds.sorted(),
            blockedArtists = blockedArtists.sorted(),
            translationLanguage = _translationLanguage.value,
            likedAutoDownload = _likedAutoDownload.value,
        )
        onEdt {
            runCatching {
                val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmm"))
                val chooser = JFileChooser().apply {
                    dialogTitle = "Export wavr backup"
                    fileFilter = FileNameExtensionFilter("wavr backup (JSON)", "json")
                    selectedFile = File("wavr-backup-$stamp.json")
                    val home = File(System.getProperty("user.home"))
                    if (home.isDirectory) currentDirectory = home
                }
                if (chooser.showSaveDialog(null) != JFileChooser.APPROVE_OPTION) return@onEdt
                var target = chooser.selectedFile
                if (!target.name.lowercase(Locale.ROOT).endsWith(".json")) {
                    target = File(target.parentFile, "${target.name}.json")
                }
                app.runBg {
                    runCatching {
                        target.parentFile?.mkdirs()
                        target.writeText(backupJson.encodeToString(backup))
                    }.onSuccess {
                        app.showToast(
                            "Backup saved · ${backup.liked.size} liked, " +
                                "${backup.playlists.size} playlists, ${backup.albums.size} albums",
                        )
                    }.onFailure {
                        app.showToast("Backup failed: ${it.message ?: "unknown error"}")
                    }
                }
            }.onFailure {
                app.showToast("Backup failed: ${it.message ?: "unknown error"}")
            }
        }
    }

    /**
     * Imports a backup made by [exportBackup]. Library contents merge via
     * `app.applyImportedLibrary(...)` (nothing is deleted); the blocklist is
     * unioned with the current one; translation language and the
     * liked-auto-download switch are restored from the file.
     */
    fun importBackup(app: WavrAppState) {
        onEdt {
            runCatching {
                val chooser = JFileChooser().apply {
                    dialogTitle = "Import wavr backup"
                    fileSelectionMode = JFileChooser.FILES_ONLY
                    fileFilter = FileNameExtensionFilter("wavr backup (JSON)", "json")
                    val home = File(System.getProperty("user.home"))
                    if (home.isDirectory) currentDirectory = home
                }
                if (chooser.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) return@onEdt
                val source = chooser.selectedFile
                app.runBg {
                    runCatching {
                        val backup = backupJson.decodeFromString<BackupFile>(source.readText())
                        app.applyImportedLibrary(
                            backup.liked.map(StoredSong::toSong),
                            backup.playlists,
                            backup.albums,
                        )
                        synchronized(lock) {
                            blockedSongIds = blockedSongIds + backup.blockedSongs
                            blockedArtists = blockedArtists + backup.blockedArtists
                        }
                        saveBlocklist()
                        if (backup.translationLanguage.isNotBlank()) {
                            setTranslationLanguage(backup.translationLanguage)
                        }
                        // Restores the switch; turning it on also downloads
                        // any liked songs the import just brought in.
                        if (backup.likedAutoDownload != _likedAutoDownload.value) {
                            setLikedAutoDownload(app, backup.likedAutoDownload)
                        } else if (backup.likedAutoDownload) {
                            onLikedChanged(app)
                        }
                        skipIfCurrentBlocked(app)
                        backup
                    }.onSuccess { backup ->
                        app.showToast(
                            "Backup imported · ${backup.liked.size} liked, " +
                                "${backup.playlists.size} playlists, ${backup.albums.size} albums",
                        )
                    }.onFailure {
                        app.showToast("Import failed: ${it.message ?: "not a wavr backup file"}")
                    }
                }
            }.onFailure {
                app.showToast("Import failed: ${it.message ?: "unknown error"}")
            }
        }
    }

    // ------------------------------------------------------------------
    // Lyrics card: 1080x1350 PNG in the Obsidian / champagne theme.
    // ------------------------------------------------------------------

    private val obsidian = Color(0x09, 0x09, 0x0B)
    private val obsidianLift = Color(0x16, 0x15, 0x18)
    private val champagne = Color(0xD8, 0xC3, 0xA5)
    private val cream = Color(0xF6, 0xF3, 0xEC)

    /**
     * Renders a shareable lyrics card centred on the line being sung right
     * now (when [song] is the playing track; otherwise on the first lines),
     * then asks where to save the PNG.
     */
    fun exportLyricsCard(app: WavrAppState, song: Song, lines: List<LyricLine>) {
        val sung = lines.filter { it.text.isNotBlank() }
        if (sung.isEmpty()) {
            app.showToast("No lyrics to put on a card for '${song.title}'")
            return
        }
        val playback = app.player.state.value
        val positionMs = if (playback.currentTrack?.videoId == song.videoId) playback.positionMs else 0L
        val centre = sung.indexOfLast { it.timeMs <= positionMs }.coerceAtLeast(0)
        val window = sung.subList(
            (centre - 2).coerceAtLeast(0),
            (centre + 3).coerceAtMost(sung.size),
        )
        val centreInWindow = centre - (centre - 2).coerceAtLeast(0)

        onEdt {
            runCatching {
                val safeTitle = song.title.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().take(60)
                    .ifBlank { "lyrics" }
                val chooser = JFileChooser().apply {
                    dialogTitle = "Save lyrics card"
                    fileFilter = FileNameExtensionFilter("PNG image", "png")
                    selectedFile = File("$safeTitle-lyrics.png")
                    val pictures = File(System.getProperty("user.home"), "Pictures")
                    currentDirectory = if (pictures.isDirectory) pictures else File(System.getProperty("user.home"))
                }
                if (chooser.showSaveDialog(null) != JFileChooser.APPROVE_OPTION) return@onEdt
                var target = chooser.selectedFile
                if (!target.name.lowercase(Locale.ROOT).endsWith(".png")) {
                    target = File(target.parentFile, "${target.name}.png")
                }
                app.runBg {
                    runCatching {
                        val image = renderLyricsCard(song, window, centreInWindow)
                        target.parentFile?.mkdirs()
                        check(ImageIO.write(image, "png", target)) { "PNG writer unavailable" }
                    }.onSuccess {
                        app.showToast("Lyrics card saved to ${target.name}")
                    }.onFailure {
                        app.showToast("Couldn't save lyrics card: ${it.message ?: "unknown error"}")
                    }
                }
            }.onFailure {
                app.showToast("Couldn't save lyrics card: ${it.message ?: "unknown error"}")
            }
        }
    }

    private fun cardFont(style: Int, size: Int): Font {
        // Krishna's theme face when the system has it, clean sans otherwise.
        val family = if (Font("SF Pro Display", Font.PLAIN, 12).family == "SF Pro Display") {
            "SF Pro Display"
        } else {
            Font.SANS_SERIF
        }
        return Font(family, style, size)
    }

    /** Word-wraps [text] to [maxWidth], at most [maxLines] lines (ellipsised). */
    private fun wrapText(text: String, metrics: FontMetrics, maxWidth: Int, maxLines: Int): List<String> {
        val words = text.trim().split(Regex("\\s+")).filter(String::isNotEmpty)
        if (words.isEmpty()) return emptyList()
        val lines = mutableListOf<String>()
        var current = ""
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (metrics.stringWidth(candidate) <= maxWidth || current.isEmpty()) {
                current = candidate
            } else {
                lines += current
                current = word
                if (lines.size == maxLines) break
            }
        }
        if (lines.size < maxLines && current.isNotEmpty()) lines += current
        val joined = lines.joinToString(" ")
        if (joined.length < words.joinToString(" ").length && lines.isNotEmpty()) {
            var last = lines.last()
            while (last.isNotEmpty() && metrics.stringWidth("$last…") > maxWidth) {
                last = last.dropLast(1).trimEnd()
            }
            lines[lines.lastIndex] = "$last…"
        }
        return lines
    }

    private fun renderLyricsCard(song: Song, window: List<LyricLine>, centreInWindow: Int): BufferedImage {
        val width = 1080
        val height = 1350
        val margin = 96
        val textWidth = width - margin * 2
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics() as Graphics2D
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)

            // Obsidian ground with a soft champagne glow, top right.
            g.paint = GradientPaint(0f, 0f, obsidianLift, 0f, height.toFloat(), obsidian)
            g.fillRect(0, 0, width, height)
            for (i in 24 downTo 1) {
                val radius = i * 34
                g.color = Color(champagne.red, champagne.green, champagne.blue, 3)
                g.fillOval(width - radius / 2, -radius / 2, radius, radius)
            }
            // Hairline champagne frame.
            g.color = Color(champagne.red, champagne.green, champagne.blue, 90)
            g.stroke = BasicStroke(2f)
            g.drawRoundRect(36, 36, width - 72, height - 72, 48, 48)

            var y = margin + 36
            // Wordmark.
            g.font = cardFont(Font.BOLD, 40)
            g.color = champagne
            g.drawString("wavr", margin, y)
            y += 92

            // Title (up to two lines) and artist.
            g.font = cardFont(Font.BOLD, 64)
            g.color = cream
            for (line in wrapText(song.title, g.fontMetrics, textWidth, maxLines = 2)) {
                g.drawString(line, margin, y)
                y += 76
            }
            g.font = cardFont(Font.PLAIN, 40)
            g.color = champagne
            wrapText(song.artist, g.fontMetrics, textWidth, maxLines = 1)
                .firstOrNull()?.let { g.drawString(it, margin, y + 6) }
            y += 72

            // Accent rule.
            g.color = champagne
            g.fillRoundRect(margin, y, 120, 6, 6, 6)
            y += 96

            // Lyric window: current line large in champagne, neighbours dim.
            // Outer lines drop away if wrapping would overflow the card.
            val entries = window.mapIndexed { index, line -> line.text.trim() to (index == centreInWindow) }
                .toMutableList()
            fun wrapped(entry: Pair<String, Boolean>): List<String> {
                g.font = cardFont(if (entry.second) Font.BOLD else Font.PLAIN, if (entry.second) 54 else 46)
                return wrapText(entry.first, g.fontMetrics, textWidth, maxLines = 2)
            }
            fun blockHeight(): Int = entries.sumOf { wrapped(it).size * 64 + 30 }
            while (entries.size > 1 && y + blockHeight() > height - 170) {
                val centreIndex = entries.indexOfFirst { it.second }.coerceAtLeast(0)
                if (centreIndex >= entries.size / 2 && entries.size > 1) entries.removeAt(0)
                else entries.removeAt(entries.lastIndex)
            }
            for (entry in entries) {
                val isCurrent = entry.second
                g.font = cardFont(if (isCurrent) Font.BOLD else Font.PLAIN, if (isCurrent) 54 else 46)
                g.color = if (isCurrent) champagne else Color(cream.red, cream.green, cream.blue, 165)
                for (line in wrapText(entry.first, g.fontMetrics, textWidth, maxLines = 2)) {
                    g.drawString(line, margin, y)
                    y += 64
                }
                y += 30
            }

            // Footer.
            g.font = cardFont(Font.PLAIN, 30)
            g.color = Color(cream.red, cream.green, cream.blue, 130)
            g.drawString("wavr · lyrics", margin, height - margin)
        } finally {
            g.dispose()
        }
        return image
    }
}
