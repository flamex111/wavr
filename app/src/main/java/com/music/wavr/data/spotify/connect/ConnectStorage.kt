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

import android.content.SharedPreferences
import com.music.wavr.data.spotify.connect.auth.ClientTokenClient
import com.music.wavr.data.spotify.connect.auth.ClientTokenStore
import com.music.wavr.data.spotify.connect.protocol.ConnectDeviceType
import java.security.SecureRandom
import java.util.Locale

/**
 * Persistence abstraction for device identities, user preferences, and client-token cache.
 */
interface ConnectStorage : ClientTokenStore {
    fun getOrCreateDeviceId(): String
    fun getOrCreateObserverId(): String
    fun isConnectEnabled(): Boolean
    fun setConnectEnabled(enabled: Boolean)
    fun getDeviceTypePreference(): String
    fun setDeviceTypePreference(raw: String)

    /**
     * Device ids of the other Spotify app on this same handset (1.11.61).
     *
     * Spotishit registers its own Connect device on the same phone, under the
     * same system device name this app reports, so it is not in our own ids and
     * used to read as a foreign device taking the active slot. Learned rather
     * than guessed: an id is remembered once a device list or cluster shows a
     * device with our own name that is not ours, and stays excluded from then
     * on even if the name changes.
     */
    fun getSiblingDeviceIds(): Set<String>

    fun addSiblingDeviceId(id: String)
}

/**
 * [SharedPreferences]-backed implementation of [ConnectStorage].
 */
class SharedPreferencesConnectStorage(
    private val prefs: SharedPreferences,
) : ConnectStorage {

    override fun getOrCreateDeviceId(): String {
        val existing = prefs.getString(KEY_DEVICE_ID, "").orEmpty()
        if (HEX_40_REGEX.matches(existing)) return existing
        val generated = randomHex(20)
        prefs.edit().putString(KEY_DEVICE_ID, generated).apply()
        return generated
    }

    override fun getOrCreateObserverId(): String {
        val existing = prefs.getString(KEY_OBSERVER_ID, "").orEmpty()
        if (existing.startsWith("hobs_") && existing.length == 45) return existing
        val generated = "hobs_${randomHex(20)}"
        prefs.edit().putString(KEY_OBSERVER_ID, generated).apply()
        return generated
    }

    override fun isConnectEnabled(): Boolean = prefs.getBoolean(KEY_ENABLED, true)

    override fun setConnectEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    override fun getSiblingDeviceIds(): Set<String> =
        prefs.getStringSet(KEY_SIBLING_DEVICE_IDS, emptySet()).orEmpty().toSet()

    override fun addSiblingDeviceId(id: String) {
        if (id.isEmpty() || id.startsWith("hobs_")) return
        val current = prefs.getStringSet(KEY_SIBLING_DEVICE_IDS, emptySet()).orEmpty()
        if (id in current) return
        // Copied before writing: SharedPreferences keeps the set instance it was
        // handed, and mutating it afterwards is the documented way to corrupt it.
        prefs.edit().putStringSet(KEY_SIBLING_DEVICE_IDS, HashSet(current + id)).apply()
    }

    override fun getDeviceTypePreference(): String =
        // The TV build is reported as a television, so other devices show it with a TV glyph.
        prefs.getString(KEY_DEVICE_TYPE, null)
            ?: "smartphone"

    override fun setDeviceTypePreference(raw: String) {
        val normalized = ConnectDeviceType.fromPreference(raw).label.lowercase(Locale.ROOT)
        prefs.edit().putString(KEY_DEVICE_TYPE, normalized).apply()
    }

    override fun loadToken(): Pair<String?, Long> {
        val value = prefs.getString(KEY_CLIENT_TOKEN, null)
        val refreshAt = prefs.getLong(KEY_CLIENT_TOKEN_REFRESH_AT, 0L)
        return value to refreshAt
    }

    override fun saveToken(token: String, refreshAtEpochMs: Long) {
        prefs.edit()
            .putString(KEY_CLIENT_TOKEN, token)
            .putLong(KEY_CLIENT_TOKEN_REFRESH_AT, refreshAtEpochMs)
            .apply()
    }

    override fun getOrCreateClientDeviceId(): String {
        val existing = prefs.getString(KEY_CLIENT_DEVICE_ID, "").orEmpty()
        if (HEX_32_REGEX.matches(existing)) return existing
        val generated = ClientTokenClient.randomHex(16)
        prefs.edit().putString(KEY_CLIENT_DEVICE_ID, generated).apply()
        return generated
    }

    companion object {
        private const val KEY_DEVICE_ID = "connect_device_id"
        private const val KEY_OBSERVER_ID = "connect_observer_id"
        private const val KEY_ENABLED = "connect_enabled"
        private const val KEY_DEVICE_TYPE = "connect_device_type"
        private const val KEY_SIBLING_DEVICE_IDS = "connect_sibling_device_ids"
        private const val KEY_CLIENT_TOKEN = "client_token_value"
        private const val KEY_CLIENT_TOKEN_REFRESH_AT = "client_token_refresh_at"
        private const val KEY_CLIENT_DEVICE_ID = "client_token_device_id"

        private val HEX_40_REGEX = Regex("^[0-9a-f]{40}$")
        private val HEX_32_REGEX = Regex("^[0-9a-f]{32}$")
        private val RANDOM = SecureRandom()

        internal fun randomHex(byteCount: Int): String {
            val bytes = ByteArray(byteCount)
            RANDOM.nextBytes(bytes)
            val sb = StringBuilder(bytes.size * 2)
            for (b in bytes) {
                sb.append(String.format(Locale.US, "%02x", b.toInt() and 0xff))
            }
            return sb.toString()
        }
    }
}
