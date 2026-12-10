package com.music.bitchord.platform

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.io.File

/**
 * The Android backing for the lossless broker sessions: an encrypted store
 * for the session records and a cache directory for DASH manifests.
 *
 * A plain object rather than an expect/actual pair: in this repo the
 * platform seams live in `:shared` only where both targets need them, and
 * this store is Android-only — the desktop keeps its own file-backed one.
 * [BitChordApplication] points the data layer's `LosslessStore` seam (in
 * `data.sources.lossless`) at these three lambdas at startup.
 */
object LosslessStore {
    private val prefs: SharedPreferences by lazy {
        // AppContextHolder.context is nullable; the previous merge assigned
        // it to a non-null Context, which does not compile.
        val context: Context = AppContextHolder.context
            ?: error("AppContextHolder.context is not set - wire it at app startup before using LosslessStore")
        // security-crypto 1.1.0-alpha06: MasterKeys/AES256_GCM_SCHEME are gone;
        // MasterKey.Builder is the current API (same pattern as this app's
        // EncryptedPrefs), and create() returns SharedPreferences, context first.
        val masterKey = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        EncryptedSharedPreferences.create(
            context,
            "wavr_lossless_store",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    private val cacheDir: File by lazy {
        val context: Context = AppContextHolder.context
            ?: error("AppContextHolder.context is not set - wire it at app startup before using LosslessStore")
        File(context.cacheDir, "lossless_manifests")
    }

    init {
        cacheDir.mkdirs()
    }

    var read: (key: String) -> String? = { key ->
        prefs.getString(key, null)
    }

    var write: (key: String, value: String?) -> Unit = { key, value ->
        prefs.edit().apply {
            if (value == null) remove(key) else putString(key, value)
        }.commit()
    }

    var manifestFile: (name: String, mpd: String) -> String? = { name, mpd ->
        val f = File(cacheDir, name)
        f.writeText(mpd)
        // A file:// URI, not the bare path: the player opens this through
        // its data-source chain, which dispatches on scheme — a schemeless
        // path is a relative URI nothing there can open, which is why
        // Tidal's DASH manifest never played while Qobuz's https FLAC did.
        Uri.fromFile(f).toString()
    }
}

object AppContextHolder {
    var context: Context? = null
}
