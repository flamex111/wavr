package com.music.bitchord.platform

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys
import java.io.File

actual object LosslessStore {
    private val prefs: EncryptedSharedPreferences by lazy {
        val context: Context = AppContextHolder.context
        val masterKey = MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SCHEME)
        EncryptedSharedPreferences.create(
            "wavr_lossless_store",
            masterKey,
            context,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    private val cacheDir: File by lazy {
        File(AppContextHolder.context.cacheDir, "lossless_manifests")
    }

    init {
        cacheDir.mkdirs()
    }

    actual var read: (key: String) -> String? = { key ->
        prefs.getString(key, null)
    }

    actual var write: (key: String, value: String?) -> Unit = { key, value ->
        prefs.edit().apply {
            if (value == null) remove(key) else putString(key, value)
        }.apply()
    }

    actual var manifestFile: (name: String, mpd: String) -> String? = { name, mpd ->
        val f = File(cacheDir, name)
        f.writeText(mpd)
        f.absolutePath
    }
}

object AppContextHolder {
    var context: Context? = null
}
