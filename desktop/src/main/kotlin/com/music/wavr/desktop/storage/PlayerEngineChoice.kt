package com.music.wavr.desktop.storage

import java.io.File
import java.util.Properties

/**
 * The desktop audio player engines wavr can play through, in fallback order.
 *
 * [FFMPEG] is the default: FFmpeg decodes inside the wavr process (JavaCPP
 * bindings) and plays through Java Sound — the same in-process approach
 * BitChord Desktop Revived uses as its only player. [MPV] shells out to the
 * bundled mpv binary over JSON IPC. [JAVAFX] is the JavaFX MediaPlayer
 * fallback. Whichever engine is picked in Settings goes first on the next
 * track; if it cannot start, the remaining engines still take over in this
 * order, so a broken engine never means silence.
 */
enum class DesktopPlayerEngine(val label: String, val subtitle: String) {
    FFMPEG("FFmpeg (in-process)", "Default · decodes inside wavr, no external player"),
    MPV("mpv", "Bundled mpv player process"),
    JAVAFX("JavaFX", "Fallback media player"),
}

/**
 * The listener's picked player engine (Settings → Player), persisted beside
 * the other desktop data. Read by the playback engine at every track start,
 * so a change applies from the next track without a restart.
 */
object PlayerEnginePreference {
    private val file: File
        get() = File(DesktopPaths.dataDir, "player-engine.properties")

    @Volatile
    var current: DesktopPlayerEngine = load()
        private set

    private fun load(): DesktopPlayerEngine = runCatching {
        if (!file.isFile) return DesktopPlayerEngine.FFMPEG
        val props = Properties()
        file.inputStream().use(props::load)
        DesktopPlayerEngine.valueOf(props.getProperty("engine") ?: "")
    }.getOrDefault(DesktopPlayerEngine.FFMPEG)

    fun select(engine: DesktopPlayerEngine) {
        current = engine
        runCatching {
            file.parentFile?.mkdirs()
            val props = Properties()
            props.setProperty("engine", engine.name)
            file.outputStream().use { props.store(it, "wavr desktop player engine") }
        }
    }
}
