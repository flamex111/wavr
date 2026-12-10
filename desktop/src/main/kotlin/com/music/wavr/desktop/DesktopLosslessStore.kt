package com.music.wavr.desktop

import java.io.File

/**
 * The desktop backing for the lossless broker sessions: plain files under
 * `~/.config/wavr/lossless_sessions`, and DASH manifests under
 * `~/.config/wavr/lossless_manifests`. [WavrDesktopLossless.install] points
 * the data layer's `LosslessStore` seam (in `data.sources.lossless`) at
 * these three lambdas at startup.
 *
 * NOT sealed — Laya encrypts the equivalent records with DPAPI; porting
 * that sealing is a follow-up, as it was in the test repo's desktop store.
 */
object DesktopLosslessStore {
    private val configDir = File(System.getProperty("user.home"), ".config/wavr")
    private val sessionsDir = File(configDir, "lossless_sessions")

    init {
        configDir.mkdirs()
        sessionsDir.mkdirs()
    }

    var read: (key: String) -> String? = { key ->
        val f = File(sessionsDir, key)
        if (f.exists()) f.readText() else null
    }

    var write: (key: String, value: String?) -> Unit = { key, value ->
        val f = File(sessionsDir, key)
        if (value == null) f.delete() else f.writeText(value)
    }

    var manifestFile: (name: String, mpd: String) -> String? = { name, mpd ->
        val manifestsDir = File(configDir, "lossless_manifests")
        manifestsDir.mkdirs()
        val f = File(manifestsDir, name)
        f.writeText(mpd)
        // A file:// URI, not the bare path — same contract as Android's
        // store (Laya hands back Uri.fromFile(...)): consumers open this
        // as a URL, and a schemeless path is where Tidal's DASH manifest
        // died on the phone while Qobuz's https FLAC played.
        f.toURI().toString()
    }
}
