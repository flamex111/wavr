package com.music.bitchord.platform

import java.io.File

actual object LosslessStore {
    private val configDir = File(System.getProperty("user.home"), ".config/wavr")
    private val sessionsDir = File(configDir, "lossless_sessions")

    init {
        configDir.mkdirs()
        sessionsDir.mkdirs()
    }

    actual var read: (key: String) -> String? = { key ->
        val f = File(sessionsDir, key)
        if (f.exists()) f.readText() else null
    }

    actual var write: (key: String, value: String?) -> Unit = { key, value ->
        val f = File(sessionsDir, key)
        if (value == null) f.delete() else f.writeText(value)
    }

    actual var manifestFile: (name: String, mpd: String) -> String? = { name, mpd ->
        val manifestsDir = File(configDir, "lossless_manifests")
        manifestsDir.mkdirs()
        val f = File(manifestsDir, name)
        f.writeText(mpd)
        f.absolutePath
    }
}
