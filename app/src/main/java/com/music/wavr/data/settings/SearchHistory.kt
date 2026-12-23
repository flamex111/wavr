package com.music.wavr.data.settings

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import com.music.wavr.data.model.SearchHistoryEntity
import com.music.wavr.data.model.withCorrectedType

/**
 * What's been searched for lately, kept on this device only.
 *
 * YouTube Music has an account-level search history, but reading it back needs
 * a separate signed-in call on every keystroke's worth of empty query — and it
 * would be wrong for a signed-out user. A local list is instant, works either
 * way, and is what Spotify and Apple Music show in the same spot.
 *
 * Stored as JSON rather than a delimited string: a query can contain any
 * character, separators included.
 *
 * Surviving an update is the whole point of how this is written now. Krishna
 * installs a new build almost daily and the history kept coming back empty
 * after an update, which Spotishit's never does. Three things were able to
 * lose it, and all three are closed here:
 *
 *  - Saves used `apply()`, which only schedules the disk write. Installing
 *    the next APK kills the process, and a write still queued at that moment
 *    never landed. Saves now `commit()`, so what is on screen is on disk.
 *  - Decoding was all-or-nothing with a strict [Json]: one entry written by
 *    a build whose shape differed even slightly (a field added or renamed
 *    between versions) failed the whole list, the flow served empty, and
 *    the next search overwrote the stored history with that empty list plus
 *    one. Decoding is now tolerant — unknown fields are ignored and each
 *    entry is read on its own, so a single unreadable row costs that row,
 *    never the history.
 *  - The list lived only inside the shared settings file, which other
 *    machinery rewrites wholesale (backup import, secret migration). A
 *    mirror copy is kept in its own preference file, written on every save;
 *    if the main copy ever comes back empty while the mirror still holds
 *    entries, the mirror is restored instead of showing an empty history.
 *    Clearing the history from the UI clears both copies, so an explicit
 *    clear still sticks.
 */
object SearchHistory {

    /** Deep enough to be useful, shallow enough that the list stays scannable. */
    private const val MAX_ENTRIES = 20

    private lateinit var prefs: SharedPreferences
    private lateinit var mirror: SharedPreferences

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }
    private val serializer = ListSerializer(SearchHistoryEntity.serializer())
    private val addonSerializer = ListSerializer(String.serializer())

    private val _recent = MutableStateFlow<List<SearchHistoryEntity>>(emptyList())

    /** Most recent first. */
    val recent: StateFlow<List<SearchHistoryEntity>> = _recent.asStateFlow()

    private val _addonRecent = MutableStateFlow<List<String>>(emptyList())

    /**
     * What was typed into the Addons search, most recent first. Text only: an
     * addon search has no entity worth remembering, and re-running the words
     * is what a tap on it should do.
     */
    val addonRecent: StateFlow<List<String>> = _addonRecent.asStateFlow()

    fun recordAddonQuery(query: String) {
        val text = query.trim()
        if (text.isEmpty()) return
        saveAddon((listOf(text) + _addonRecent.value.filterNot { it.equals(text, ignoreCase = true) }).take(MAX_ENTRIES))
    }

    fun removeAddonQuery(query: String) = saveAddon(_addonRecent.value.filterNot { it == query })

    fun clearAddonQueries() = saveAddon(emptyList())

    private fun saveAddon(value: List<String>) {
        _addonRecent.value = value
        if (!this::prefs.isInitialized) return
        val encoded = json.encodeToString(addonSerializer, value)
        // commit(), not apply(): an update install kills the process, and a
        // queued apply() write dies with it.
        prefs.edit().putString(KEY_ADDON_HISTORY, encoded).commit()
        if (this::mirror.isInitialized) {
            mirror.edit().putString(KEY_ADDON_HISTORY, encoded).commit()
        }
    }

    fun init(context: Context) {
        prefs = context.getSharedPreferences("wavr_settings", Context.MODE_PRIVATE)
        mirror = context.getSharedPreferences("wavr_search_history", Context.MODE_PRIVATE)
        reload()
    }

    /**
     * Re-reads the list off disk.
     *
     * This shares its preference file with [AppSettings], so an import replaces
     * what is stored here without ever calling [record] — and the flow above
     * would otherwise go on serving the list the old device had.
     *
     * If the shared file comes back with nothing (wiped, replaced, or written
     * by a build whose entries no longer decode) while the mirror copy still
     * holds the history, the mirror wins and is written back — an update must
     * never present as "your searches are gone".
     */
    fun reload() {
        if (!this::prefs.isInitialized) return
        val stored = decodeEntities(prefs.getString(KEY_HISTORY, null))
        val mirrored = if (this::mirror.isInitialized) {
            decodeEntities(mirror.getString(KEY_HISTORY, null))
        } else {
            emptyList()
        }
        _recent.value = when {
            stored.isNotEmpty() -> stored
            mirrored.isNotEmpty() -> {
                // Restore the main copy from the mirror so the two agree again.
                prefs.edit()
                    .putString(KEY_HISTORY, json.encodeToString(serializer, mirrored))
                    .commit()
                mirrored
            }
            else -> emptyList()
        }

        val storedAddon = decodeAddon(prefs.getString(KEY_ADDON_HISTORY, null))
        val mirroredAddon = if (this::mirror.isInitialized) {
            decodeAddon(mirror.getString(KEY_ADDON_HISTORY, null))
        } else {
            emptyList()
        }
        _addonRecent.value = when {
            storedAddon.isNotEmpty() -> storedAddon
            mirroredAddon.isNotEmpty() -> {
                prefs.edit()
                    .putString(KEY_ADDON_HISTORY, json.encodeToString(addonSerializer, mirroredAddon))
                    .commit()
                mirroredAddon
            }
            else -> emptyList()
        }
    }

    /**
     * Reads the stored entities one by one. A row this build cannot read
     * (written by a version with a different shape) is skipped on its own;
     * it must not take the rest of the history down with it.
     */
    private fun decodeEntities(raw: String?): List<SearchHistoryEntity> {
        if (raw.isNullOrBlank()) return emptyList()
        val array = runCatching { json.parseToJsonElement(raw) as? JsonArray }.getOrNull()
            ?: return runCatching { json.decodeFromString(serializer, raw) }
                .getOrDefault(emptyList())
                .map { it.withCorrectedType() }
        return array.mapNotNull { element ->
            runCatching {
                json.decodeFromJsonElement(SearchHistoryEntity.serializer(), element)
                    .withCorrectedType()
            }.getOrNull()
        }
    }

    private fun decodeAddon(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString(addonSerializer, raw) }
            .getOrDefault(emptyList())
    }

    /**
     * Records [entity], or moves it back to the top if it's already there.
     * Matching is by id so re-tapping an existing entity updates its timestamp.
     */
    fun record(entity: SearchHistoryEntity) {
        val deduped = _recent.value.filterNot { it.id.equals(entity.id, ignoreCase = true) }
        save((listOf(entity) + deduped).take(MAX_ENTRIES))
    }

    fun remove(id: String) {
        save(_recent.value.filterNot { it.id.equals(id, ignoreCase = true) })
    }

    fun clear() = save(emptyList())

    private fun save(value: List<SearchHistoryEntity>) {
        _recent.value = value
        if (!this::prefs.isInitialized) return
        val encoded = json.encodeToString(serializer, value)
        // commit(), not apply(): see the class doc. The mirror is written in
        // the same breath, including for an explicit clear, so a cleared
        // history is not resurrected from the mirror on the next launch.
        prefs.edit().putString(KEY_HISTORY, encoded).commit()
        if (this::mirror.isInitialized) {
            mirror.edit().putString(KEY_HISTORY, encoded).commit()
        }
    }

    private const val KEY_HISTORY = "search_history"
    private const val KEY_ADDON_HISTORY = "addon_search_history"
}
