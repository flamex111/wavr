package com.music.wavr.data.sources

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.util.Log
import com.music.wavr.auth.EncryptedPrefs
import com.music.wavr.data.TrackLog
import com.music.wavr.data.settings.AppSettings
import com.music.wavr.data.settings.permits
import com.music.wavr.data.sources.addon.AddonAuth
import com.music.wavr.data.sources.addon.AddonClient
import com.music.wavr.data.sources.addon.AddonException
import com.music.wavr.data.sources.addon.AddonQualityOption
import com.music.wavr.data.sources.addon.DetectedFormat
import com.music.wavr.data.sources.addon.SourceFormats
import com.music.wavr.data.sources.lossless.LosslessSource
import com.music.wavr.data.settings.AudioQuality
import com.music.wavr.playback.audio.LosslessOutput
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import java.util.UUID

/**
 * One configured source: which protocol, which index.
 *
 * Stored in encrypted prefs — [baseUrl] is a module index the user called
 * "for my private use", not something to leave sitting in plain-text
 * SharedPreferences on a device someone else might get into.
 */
@Serializable
data class SourceConfig(
    val id: String = UUID.randomUUID().toString(),
    val kind: SourceKind,
    /** What the user called it. Blank falls back to the server's host, or the kind's own label. */
    val label: String = "",
    val baseUrl: String = "",
    /**
     * Built-in sources that can play with no setup are on: JioSaavn
     * included (fallback rank, after lossless; its row states the
     * matching risk). The lossless trio is switched on by the one-time
     * migration below so a deliberate off afterwards sticks; NoteBurner
     * has no bundled backend and stays off until its server link exists;
     * SoundCloud is switched on by the same one-time migration.
     */
    // Lossless trio on by default (Krishna: all sources ON, no verify
    // prompts); NoteBurner/SoundCloud stay off (no backend / search-only).
    val enabled: Boolean = kind != SourceKind.NOTEBURNER && kind != SourceKind.SOUNDCLOUD,
    /**
     * The addon's `allowDownloads`, as its manifest last said. Stored rather
     * than asked each time so the answer is there without a request — see
     * [checkValidLossless] for why that matters.
     */
    val allowDownloads: Boolean = true,
    /**
     * The addon's `checkValidLossless`, as its manifest last said. Has to be
     * stored: the promise is that a gated addon is not contacted at all while
     * no lossless output is connected, and asking it for its manifest would
     * already break that. Refreshed whenever the manifest is next read.
     */
    val checkValidLossless: Boolean = false,
    /**
     * The addon's `quality` choices, as its manifest last said. Stored for the
     * same reason as [checkValidLossless]: the editor has to be able to list
     * them for a gated addon without contacting it.
     */
    val qualityOptions: List<AddonQualityOption> = emptyList(),
    /** Which of [qualityOptions] the user chose, or null for the first one listed. */
    val pickedQuality: String? = null,
    /**
     * Whether the addon's manifest declares `wavrAuth`, as it last said;
     * null until it has been read. Addons that don't are out of date. They are
     * still searched and streamed from, without credentials, but the sources
     * screen flags them and tells the user to ask the developer to update.
     * Stored so the flag shows while the addon is down, and refreshed whenever
     * the manifest is next read.
     */
    val wavrAuth: Boolean? = null,
    /**
     * Automatic lossless download (1.11.44): when this source's FLAC is
     * proved in playback (audition passed, swap landed), the track is
     * queued for download without a tap. On by default for the built-in
     * lossless kinds — installing/verifying one is the opt-in — and
     * switchable per source on the Sources screen.
     */
    val autoDownload: Boolean = false, // manual download only; kept for stored-config compat
    /**
     * Per-extension colour (ARGB), chosen in the extension store and
     * persisted with the config so the row/badge keeps its colour
     * across restarts and updates. Null = the store's default colour
     * for the kind. See ExtensionStore.
     */
    val colourArgb: Long? = null,
    /** Extension version as its manifest/catalog last stated it. */
    val extensionVersion: String? = null,
    /** When the automatic extension check last reached this extension. */
    val lastCheckedAtMs: Long = 0L,
    /** The last check saw a newer version than [extensionVersion]. */
    val updateAvailable: Boolean = false,
) {
    /** The entry of [qualityOptions] in force: the pick while the addon still lists it, else its first. */
    val activeQuality: AddonQualityOption?
        get() = qualityOptions.firstOrNull { it.value == pickedQuality } ?: qualityOptions.firstOrNull()

    /** Whether this source is shut out right now because it needs an output that isn't connected. */
    val awaitsLosslessOutput: Boolean
        get() = checkValidLossless && !LosslessOutput.capable

    /**
     * Whether this is an addon known to be out of date: its manifest doesn't
     * declare `wavrAuth`, or it has no manifest at all. Not yet knowing
     * (null) doesn't count. Only flagged, never gated on: see [wavrAuth].
     */
    val needsAddonUpdate: Boolean
        get() = kind == SourceKind.ADDON && wavrAuth == false

    /** What the manifest last said, without the parts of the config the user set. */
    internal fun withPolicyOf(other: SourceConfig) =
        copy(
            allowDownloads = other.allowDownloads,
            checkValidLossless = other.checkValidLossless,
            qualityOptions = other.qualityOptions,
            wavrAuth = other.wavrAuth,
            autoDownload = other.autoDownload,
            colourArgb = other.colourArgb,
            extensionVersion = other.extensionVersion,
            lastCheckedAtMs = other.lastCheckedAtMs,
            updateAvailable = other.updateAvailable,
        )

    /** What the sources screen and the player show. Never blank. */
    val displayName: String
        get() = label.ifBlank {
            baseUrl.takeIf { it.isNotBlank() }
                ?.let { runCatching { Uri.parse(it).host }.getOrNull() }
                ?: kind.label
        }

    /** Whether this has enough filled in to be worth contacting at all. */
    val isComplete: Boolean
        get() = !kind.needsServer || baseUrl.isNotBlank()
}

/**
 * The user's sources, always tried in the fixed order [SourceKind] declares:
 * their own addons first, then JioSaavn, then YouTube Music.
 *
 * [SourceKind.YOUTUBE] is seeded on first run and cannot be deleted, only
 * disabled — it needs no configuration, so a "remove" would delete something
 * the user could not then re-create by typing anything in, it would just be a
 * switch that hides itself. Addons are entirely optional: with none
 * configured, YouTube is the only active source on a fresh install. JioSaavn
 * is present but off until the user accepts its catalogue-matching risk.
 */
object SourceRegistry {

    private const val TAG = "Wavr"

    private lateinit var prefs: SharedPreferences

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /** Every configured source, enabled or not. */
    val configs = MutableStateFlow<List<SourceConfig>>(emptyList())

    /**
     * Built instances, keyed by config id, rebuilt whenever [configs] changes.
     *
     * Held rather than constructed per call so that a source with any warmed
     * state — a module whose index has already been fetched — keeps it across
     * tracks instead of re-probing on every resolve.
     */
    private var instances: Map<String, MusicSource> = emptyMap()

    fun init(context: Context) {
        // Same repair and degradation as AuthStore; see EncryptedPrefs.
        prefs = EncryptedPrefs.open(context, "wavr_sources", "wavr_sources_plain")

        val stored = prefs.getString(KEY_SOURCES, null)?.let(::decodeStored) ?: emptyList()
        val jioOptInMigrationDone = prefs.getBoolean(KEY_JIOSAAVN_OPT_IN_V1, false)
        val losslessOrderDone = prefs.getBoolean(KEY_LOSSLESS_ORDER_V1, false)
        val monochromeDefaultOnDone = prefs.getBoolean(KEY_LOSSLESS_ALL_ON_V3, false)
        val builtInsOnDone = prefs.getBoolean(KEY_BUILT_INS_ON_V4, false)
        val losslessOnAgainDone = prefs.getBoolean(KEY_LOSSLESS_ALL_ON_V5, false)
        val losslessOnV6Done = prefs.getBoolean(KEY_LOSSLESS_ALL_ON_V6, false)
        val after = sourcesForInit(
            stored,
            forceJioSaavnOff = !jioOptInMigrationDone,
            orderLosslessDefault = !losslessOrderDone,
            enableMonochromeDefault = !monochromeDefaultOnDone,
            enableBuiltInsDefault = !builtInsOnDone,
            forceLosslessOn = !losslessOnAgainDone || !losslessOnV6Done,
        )

        // Publish state and the migration marker in one preferences edit. If a
        // process dies after recording the marker but before recording the
        // disabled source, the next launch would otherwise believe the forced
        // opt-out had already happened and silently restore the old on state.
        publish(after, persist = false)
        if (after != stored || !jioOptInMigrationDone || !losslessOrderDone ||
            !monochromeDefaultOnDone || !builtInsOnDone || !losslessOnAgainDone ||
            !losslessOnV6Done
        ) {
            prefs.edit()
                .putString(KEY_SOURCES, json.encodeToString(ListSerializer(SourceConfig.serializer()), after))
                .putBoolean(KEY_JIOSAAVN_OPT_IN_V1, true)
                .putBoolean(KEY_LOSSLESS_ORDER_V1, true)
                .putBoolean(KEY_LOSSLESS_ALL_ON_V3, true)
                .putBoolean(KEY_BUILT_INS_ON_V4, true)
                .putBoolean(KEY_LOSSLESS_ALL_ON_V5, true)
                .putBoolean(KEY_LOSSLESS_ALL_ON_V6, true)
                .apply()
        }
    }

    /**
     * Built-in seeding and one-time source migrations, kept pure for tests.
     *
     * [forceJioSaavnOff] is true exactly once for every install that first runs
     * this version, including upgrades whose stored config currently says on.
     * Once the marker is written, a user who deliberately enables JioSaavn is
     * left enabled on subsequent launches.
     */
    internal fun sourcesForInit(
        stored: List<SourceConfig>,
        forceJioSaavnOff: Boolean,
        orderLosslessDefault: Boolean = false,
        enableMonochromeDefault: Boolean = false,
        enableBuiltInsDefault: Boolean = false,
        forceLosslessOn: Boolean = false,
    ): List<SourceConfig> {
        // Seeded rather than persisted-on-first-write, so a build adding a new
        // built-in kind picks it up for existing installs too. SourceConfig's
        // default is the policy: JioSaavn off, YouTube on.
        val seeded = stored + BUILT_IN_KINDS
            .filter { kind -> stored.none { it.kind == kind } }
            .map { SourceConfig(kind = it) }

        // The retired built-in module is removed, while a custom module entered
        // by the user is preserved.
        val migrated = seeded
            .filterNot { it.kind == SourceKind.MODULE }
            .map { config ->
                when {
                    config.kind == SourceKind.YOUTUBE && !config.enabled -> config.copy(enabled = true)
                    // Lossless-first (1.11.49): Monochrome needs no account or
                    // verification, so it is on by default — otherwise every
                    // Spotify track fell through to YouTube Opus because no
                    // lossless source was ever asked. One-time only: turning
                    // it off afterwards sticks. Tidal/Qobuz/Monochrome all on, no
                    // verification (1.11.49, like Spotishit) — sessions renew silently.
                    // 1.11.87: the trio on again, once. A restored backup
                    // (fresh install after the signing change) brought back
                    // stored configs with the trio off and every earlier
                    // one-time marker already spent, so direct/upgrade
                    // lookups asked JioSaavn alone and lossless never had a
                    // chance to answer (Straight Up log, 1.11.86). A
                    // deliberate off after this sticks.
                    forceLosslessOn && config.kind.isLossless ->
                        config.copy(enabled = true)
                    enableMonochromeDefault && config.kind.isLossless ->
                        config.copy(enabled = true)
                    // 1.11.77: every built-in that can play with no setup
                    // is on, Spotishit-style — JioSaavn (fallback after
                    // lossless) and SoundCloud (search rows only, never
                    // replaces a Spotify track), plus the lossless trio
                    // re-asserted once in case a lost session switched
                    // one off. One-time only: a deliberate off afterwards
                    // sticks. NoteBurner is excluded: no backend is
                    // bundled, so on would be a switch over nothing.
                    enableBuiltInsDefault &&
                        (config.kind.isLossless ||
                            config.kind == SourceKind.JIOSAAVN ||
                            config.kind == SourceKind.SOUNDCLOUD) ->
                        config.copy(enabled = true)
                    config.kind == SourceKind.JIOSAAVN && forceJioSaavnOff -> config.copy(enabled = false)
                    else -> config
                }
            }
        if (!orderLosslessDefault) return migrated
        // One-time default order for the lossless walk: Qobuz, then Tidal,
        // then Monochrome (1.11.44). The stored list order is the priority
        // among same-rank kinds, and the Sources screen drag rewrites it
        // from here on — this only sets the starting order once.
        val lossless = migrated.filter { it.kind.isInLosslessOrder }
            .sortedBy { LOSSLESS_DEFAULT_ORDER.indexOf(it.kind) }
        if (lossless.isEmpty()) return migrated
        var next = 0
        return migrated.map { config ->
            if (config.kind.isInLosslessOrder) lossless[next++] else config
        }
    }

    /**
     * Decodes a stored source list one entry at a time rather than as a
     * single list, so one entry naming a kind this build no longer has —
     * left over from before a kind was retired — doesn't take every other
     * entry down with it. A strict `List<SourceConfig>` decode fails whole:
     * one bad enum value and the user's real, working module config is
     * silently gone along with it.
     */
    private fun decodeStored(raw: String): List<SourceConfig> {
        val elements = runCatching { json.parseToJsonElement(raw).jsonArray }
            .getOrElse { return emptyList() }
        return elements.mapNotNull { element ->
            runCatching { json.decodeFromJsonElement(SourceConfig.serializer(), element) }
                .onFailure { TrackLog.w(TAG, "dropping unreadable stored source: ${it.message}") }
                .getOrNull()
        }
    }

    /**
     * The enabled sources, module first and YouTube last, however they're stored.
     *
     * The user's standing choice and nothing else. Both playback and downloads
     * start here, so disabling JioSaavn or an addon excludes it from both. A
     * stream is budgeted further by [activeForPlayback]; downloads deliberately
     * apply no connection-quality ceiling — see [SourceResolver.forDownload].
     */
    fun active(): List<MusicSource> {
        val unverified = AddonAuth.standingRefusal() != null
        return enabledConfigs(configs.value)
            // Not in the walk at all while it would be refused anyway: an addon
            // that asked for a lossless output costs nothing — not even a timed
            // out search — while there isn't one. See [SourceConfig.checkValidLossless].
            .filterNot { it.awaitsLosslessOutput }
            // Nor, for an addon that asks for auth, while this device was just
            // refused verification: back in the walk once the backoff lapses,
            // when the next resolve asks the auth service again.
            .filterNot { unverified && it.kind == SourceKind.ADDON && it.wavrAuth == true }
            .sortedBy { it.kind.rank }
            .mapNotNull { instances[it.id] }
    }

    /**
     * [active], minus the addons whose manifest said `allowDownloads: 0`. A
     * download walks this instead, so the next source in line serves it.
     */
    fun activeForDownload(): List<MusicSource> =
        active().filter { config(it.configId)?.allowDownloads != false }

    /** Why an enabled addon has no part in downloads right now — see [addonsLeftOutOfDownloads]. */
    enum class DownloadExclusion {
        /** Its manifest says `allowDownloads: 0`. */
        DOWNLOADS_NOT_ALLOWED,

        /** It asks for a lossless output (`checkValidLossless`) and none is connected. */
        NEEDS_LOSSLESS_OUTPUT,
    }

    /**
     * The enabled addons [activeForDownload] leaves out, and why.
     *
     * Both are the addon's own rules, and both used to be applied in silence: a
     * listener with an addon connected watched downloads arrive from JioSaavn
     * or YouTube with nothing to say the addon had been passed over on purpose.
     * The second is the one that catches people out — the phone speaker and
     * ordinary Bluetooth don't count as lossless outputs.
     */
    fun addonsLeftOutOfDownloads(): List<Pair<SourceConfig, DownloadExclusion>> =
        enabledConfigs(configs.value)
            .filter { it.kind == SourceKind.ADDON }
            .mapNotNull { config ->
                when {
                    !config.allowDownloads -> config to DownloadExclusion.DOWNLOADS_NOT_ALLOWED
                    config.awaitsLosslessOutput -> config to DownloadExclusion.NEEDS_LOSSLESS_OUTPUT
                    else -> null
                }
            }

    /**
     * Records what an addon's manifest said about downloads, lossless output
     * and its quality choices, if it changed.
     *
     * Does not rebuild the source the way an edit does — see [configuredBy] —
     * because nothing about where it points has changed, and this is called
     * from inside that source's own requests.
     */
    fun updatePolicy(
        configId: String,
        allowDownloads: Boolean,
        checkValidLossless: Boolean,
        qualityOptions: List<AddonQualityOption>,
        wavrAuth: Boolean,
    ) {
        val current = config(configId) ?: return
        if (current.allowDownloads == allowDownloads &&
            current.checkValidLossless == checkValidLossless &&
            current.qualityOptions == qualityOptions &&
            current.wavrAuth == wavrAuth
        ) {
            return
        }
        TrackLog.d(
            TAG,
            "${current.displayName}: manifest now says allowDownloads=$allowDownloads " +
                "checkValidLossless=$checkValidLossless qualityOptions=${qualityOptions.map { it.value }} " +
                "wavrAuth=$wavrAuth",
        )
        publish(
            configs.value.map {
                if (it.id == configId) {
                    it.copy(
                        allowDownloads = allowDownloads,
                        checkValidLossless = checkValidLossless,
                        qualityOptions = qualityOptions,
                        wavrAuth = wavrAuth,
                    )
                } else {
                    it
                }
            },
        )
    }

    /**
     * Records that an addon is out of date because it has no usable manifest,
     * and so cannot declare `wavrAuth`. The other stored policy is left as
     * it was: there is nothing new to replace it with.
     */
    fun markAddonOutdated(configId: String) {
        val current = config(configId) ?: return
        if (current.wavrAuth == false) return
        TrackLog.d(TAG, "${current.displayName}: no usable manifest, so it can't declare wavrAuth")
        publish(configs.value.map { if (it.id == configId) it.copy(wavrAuth = false) else it })
    }

    /** The common eligibility gate used by playback and download source walks. */
    internal fun enabledConfigs(configs: List<SourceConfig>): List<SourceConfig> =
        configs.filter { it.enabled && it.isComplete }

    /**
     * [active], minus the sources the ceiling on the connection in hand does
     * not pay for — see [AudioQuality.permits].
     *
     * Every path that starts or plans a *stream* asks this rather than
     * [active], so the Wi-Fi and mobile-data rungs stay two independent
     * answers to "what does this minute cost" and switching networks switches
     * between them. Downloads deliberately keep asking [active]: what a saved
     * file is worth is [DownloadQuality][com.music.wavr.data.settings.DownloadQuality]'s
     * question, and when it may be fetched is
     * [AppSettings.wifiOnlyDownloads][com.music.wavr.data.settings.AppSettings.wifiOnlyDownloads]'s.
     */
    fun activeForPlayback(): List<MusicSource> {
        val ceiling = AppSettings.effectiveAudioQuality
        return active().filter { ceiling.permits(it.kind) }
    }

    /**
     * Whether a stream [configId] served may still be played under the ceiling
     * in force — the same test as [activeForPlayback], asked of a stream that
     * was found earlier, under whatever ceiling applied then.
     *
     * Null or unknown is a yes: a stream that names no source is YouTube's own,
     * and YouTube is permitted on every rung.
     */
    fun permitsForPlayback(
        configId: String?,
        ceiling: AudioQuality = AppSettings.effectiveAudioQuality,
    ): Boolean {
        val kind = configId?.let { config(it)?.kind } ?: return true
        return ceiling.permits(kind)
    }

    fun instance(configId: String): MusicSource? = instances[configId]

    fun config(configId: String): SourceConfig? = configs.value.firstOrNull { it.id == configId }

    /**
     * Drops completed addon track answers for an explicit quality retry.
     *
     * Empty responses are normally legitimate and cached, but an addon whose
     * upstream was temporarily down can express that outage as HTTP 200 with
     * no rows. The listener pressing "Upgrade quality" is an explicit request
     * to ask again now, not to repeat that cached answer or a previously issued
     * stream URL. In-flight calls stay shared so a quick second press cannot
     * duplicate work already on the wire.
     */
    fun clearCompletedAddonTrackCalls() {
        instances.values
            .filterIsInstance<AddonSource>()
            .forEach(AddonSource::clearCompletedTrackCalls)
    }

    // ── Editing ─────────────────────────────────────────────────────────

    fun add(config: SourceConfig) = publish(configs.value + config.tidied())

    fun update(config: SourceConfig) =
        config.tidied().let { tidied ->
            publish(configs.value.map { if (it.id == tidied.id) tidied else it })
        }

    /**
     * The config as it should be stored, rather than as it was typed.
     *
     * Only addons have anything to tidy, and only their URL: the two forms
     * people paste — the addon's root and its `manifest.json` — address the
     * same server, and storing them as typed makes two configs that behave
     * identically look different on screen and compare unequal in
     * [configuredBy], which would rebuild a warm source over a cosmetic edit.
     * Normalising here rather than in the editor keeps it true for every caller
     * and not just the one with a text field.
     */
    private fun SourceConfig.tidied(): SourceConfig =
        if (kind == SourceKind.ADDON) copy(baseUrl = AddonClient.normalizeBase(baseUrl)) else this

    fun remove(configId: String) {
        val target = config(configId) ?: return
        if (target.kind in BUILT_IN_KINDS) return
        publish(configs.value.filterNot { it.id == configId })
    }

    /**
     * Turns one source on or off.
     *
     * YouTube is not switchable and silently ignores a request to disable it.
     * It is the only source that can supply a home feed, radio or related
     * tracks, and nothing else holds the full catalogue — switching it off
     * doesn't even stop it being played, because a YouTube-queued track whose
     * substitutes all miss still falls back to it. A switch that cannot honour
     * its own off position is worse than no switch, so it isn't offered one:
     * see [SourcesScreen][com.music.wavr.ui.screens.SourcesScreen].
     */
    fun setEnabled(configId: String, enabled: Boolean) {
        if (!enabled && config(configId)?.kind == SourceKind.YOUTUBE) return
        publish(configs.value.map { if (it.id == configId) it.copy(enabled = enabled) else it })
    }

    /**
     * Puts the addons in [orderedIds], which is the order they will be asked in.
     *
     * The stored list *is* the priority order and needs no rank field to carry
     * it: [active] sorts by [SourceKind.ordinal] and Kotlin's sort is stable,
     * so two sources of the same kind keep the order they are held in here.
     * Writing a rank alongside would be a second source of truth for a fact the
     * list already states, and the two would drift the first time one was
     * written without the other.
     *
     * Ids that name nothing are dropped and addons the caller forgot to mention
     * are appended, so a list that has moved on since the drag started — an
     * addon removed on another screen, say — reorders what it can rather than
     * deleting the rest. Everything that is not an addon keeps its place, since
     * its rank is decided by its kind and is not the user's to set.
     */
    fun reorderAddons(orderedIds: List<String>) {
        val addons = configs.value.filter { it.kind.isUserAdded }
        if (addons.size < 2) return
        val byId = addons.associateBy { it.id }
        val moved = orderedIds.mapNotNull(byId::get)
        val missed = addons.filterNot { config -> moved.any { it.id == config.id } }
        val reordered = moved + missed
        if (reordered.map { it.id } == addons.map { it.id }) return
        publish(reordered + configs.value.filterNot { it.kind.isUserAdded })
    }

    /** Per-extension colour from the store; null restores the default. */
    fun setColour(configId: String, colourArgb: Long?) {
        publish(configs.value.map {
            if (it.id == configId) it.copy(colourArgb = colourArgb) else it
        })
    }

    /** Records an automatic/manual extension check outcome. */
    fun recordExtensionCheck(
        configId: String,
        version: String?,
        updateAvailable: Boolean,
        checkedAtMs: Long = System.currentTimeMillis(),
    ) {
        publish(configs.value.map {
            if (it.id == configId) {
                it.copy(
                    extensionVersion = version ?: it.extensionVersion,
                    updateAvailable = updateAvailable,
                    lastCheckedAtMs = checkedAtMs,
                )
            } else {
                it
            }
        })
    }

    /** Per-source automatic lossless download switch (Sources screen). */
    fun setAutoDownload(configId: String, enabled: Boolean) {
        publish(configs.value.map {
            if (it.id == configId) it.copy(autoDownload = enabled) else it
        })
    }

    /**
     * Puts the built-in lossless sources in [orderedIds] — Qobuz/Tidal/
     * Monochrome in whichever order the listener dragged them. Same
     * stored-list-is-priority rule as [reorderAddons]: [active] sorts by
     * rank with a stable sort, so same-rank lossless kinds keep this order.
     */
    fun reorderLossless(orderedIds: List<String>) {
        val lossless = configs.value.filter { it.kind.isInLosslessOrder }
        if (lossless.size < 2) return
        val byId = lossless.associateBy { it.id }
        val moved = orderedIds.mapNotNull(byId::get)
        val missed = lossless.filterNot { config -> moved.any { it.id == config.id } }
        val reordered = moved + missed
        if (reordered.map { it.id } == lossless.map { it.id }) return
        var next = 0
        publish(configs.value.map { config ->
            if (config.kind.isInLosslessOrder) reordered[next++] else config
        })
    }

    private fun publish(next: List<SourceConfig>, persist: Boolean = true) {
        configs.value = next
        // Rebuilt against the previous map so that an untouched source keeps
        // the instance it already had, rather than being replaced by an
        // identical-but-cold one every time an unrelated row is toggled.
        val previous = instances
        instances = next.associate { config ->
            val existing = previous[config.id]?.takeIf { it.configuredBy(config) }
            config.id to (existing ?: build(config))
        }
        // Whatever the rebuild above left behind, told so. An addon that was
        // edited or removed is holding a manifest, a set of search answers and
        // a handful of stream URLs that all describe the server it used to
        // point at, and its client's own scope keeps them alive whether or not
        // anything still references the source. Serving one of those afterwards
        // would be answering a question about the old address with the new one
        // selected.
        previous.values.filterNot { it in instances.values }
            .filterIsInstance<AddonSource>()
            .forEach { it.release() }
        if (persist && ::prefs.isInitialized) {
            prefs.edit()
                .putString(KEY_SOURCES, json.encodeToString(ListSerializer(SourceConfig.serializer()), next))
                .apply()
        }
    }

    /**
     * Works out what is at [url] and returns a config that speaks to it, or a
     * refusal saying what was found instead.
     *
     * This is what makes the editor accept "any JSON" rather than one shape.
     * The kind is *detected* rather than chosen up front: pasting an addon's
     * root, an addon's `manifest.json`, or a module index all end here, and
     * which [MusicSource] gets built is decided by what the server actually
     * returned. Anything recognised but unplayable — an extension registry, a
     * manifest that cannot stream — comes back as a failure carrying a line
     * written for the person reading it.
     *
     * [existing] is carried through so editing a saved source keeps its id and
     * its on/off state; a new source gets a fresh config.
     */
    suspend fun identify(url: String, existing: SourceConfig? = null): Result<SourceConfig> {
        val detected = SourceFormats.identify(url).getOrElse { return Result.failure(it) }
        return when (detected) {
            is DetectedFormat.Addon -> Result.success(
                (existing ?: SourceConfig(kind = SourceKind.ADDON)).copy(
                    // Editing the NoteBurner row keeps its kind (and its place
                    // in the lossless order); the protocol is the addon one.
                    kind = if (existing?.kind == SourceKind.NOTEBURNER) {
                        SourceKind.NOTEBURNER
                    } else {
                        SourceKind.ADDON
                    },
                    baseUrl = detected.baseUrl,
                    // A name already on the row wins: installing "Sidify"
                    // from Extensions must stay Sidify, not become whatever
                    // the manifest calls itself, or the row never reads
                    // Installed afterwards.
                    label = existing?.label?.takeIf { it.isNotBlank() }
                        ?: detected.manifest.displayName,
                    allowDownloads = detected.manifest.downloadsAllowed,
                    checkValidLossless = detected.manifest.requiresLosslessOutput,
                    qualityOptions = detected.manifest.qualityOptions,
                    wavrAuth = detected.manifest.requiresWavrAuth,
                    // The address may now name a different addon, whose list
                    // this pick was never on.
                    pickedQuality = existing?.pickedQuality?.takeIf { picked ->
                        detected.manifest.qualityOptions.any { it.value == picked }
                    },
                    colourArgb = existing?.colourArgb,
                    extensionVersion = detected.manifest.version.ifBlank {
                        existing?.extensionVersion
                    },
                    lastCheckedAtMs = existing?.lastCheckedAtMs ?: 0L,
                    updateAvailable = false,
                ),
            )
            is DetectedFormat.ModuleIndex -> Result.success(
                (existing ?: SourceConfig(kind = SourceKind.CUSTOM_MODULE)).copy(
                    kind = SourceKind.CUSTOM_MODULE,
                    // The index URL itself, not a base: a module index is the
                    // document, where an addon's manifest only points at one.
                    baseUrl = detected.url,
                    label = existing?.label.orEmpty(),
                    qualityOptions = emptyList(),
                    pickedQuality = null,
                    colourArgb = existing?.colourArgb,
                    extensionVersion = existing?.extensionVersion,
                    lastCheckedAtMs = existing?.lastCheckedAtMs ?: 0L,
                    updateAvailable = existing?.updateAvailable ?: false,
                ),
            )
            is DetectedFormat.Unsupported -> Result.failure(AddonException(detected.reason))
        }
    }

    /**
     * The already-configured source pointing at [url], if there is one.
     *
     * Compared after [identify] has run rather than on the raw text, which is
     * what makes this catch the cases worth catching: an addon's root and its
     * `manifest.json` are the same server typed two ways, and both normalise to
     * one base before they reach here. A trailing slash, a `MANIFEST.JSON`, and
     * a host in a different case are all the same source too.
     *
     * [exceptId] is the source being edited, which is not its own duplicate —
     * without it, saving an existing addon without touching its URL would
     * refuse itself.
     */
    fun duplicateOf(url: String, exceptId: String? = null): SourceConfig? {
        val wanted = canonicalUrl(url)
        if (wanted.isEmpty()) return null
        return configs.value.firstOrNull { it.id != exceptId && canonicalUrl(it.baseUrl) == wanted }
    }

    /**
     * A URL reduced to the form two spellings of the same address share.
     *
     * Scheme and host are lowercased because they are case-insensitive; the
     * path deliberately is not, because on this protocol the path can carry a
     * user's token and two tokens differing only in case are two different
     * credentials. Falls back to the trimmed text when the URL will not parse,
     * so a malformed entry still compares equal to itself.
     */
    private fun canonicalUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        val parsed = trimmed.toHttpUrlOrNull() ?: return trimmed
        val path = parsed.encodedPath.trimEnd('/')
        val query = parsed.encodedQuery?.let { "?$it" }.orEmpty()
        return "${parsed.scheme}://${parsed.host}${if (parsed.port != defaultPort(parsed.scheme)) ":${parsed.port}" else ""}$path$query"
    }

    private fun defaultPort(scheme: String) = if (scheme == "https") 443 else 80

    /**
     * Health-checks a config that hasn't been saved — what the editor's Test
     * button asks.
     *
     * Built fresh and thrown away rather than routed through [instances],
     * which hold the *stored* config: testing one of those would report on the
     * old address, which is precisely the state the user is in the middle of
     * correcting.
     */
    suspend fun probeCandidate(config: SourceConfig): SourceHealth = build(config).health()

    private fun build(config: SourceConfig): MusicSource = when (config.kind) {
        SourceKind.ADDON -> AddonSource(config)
        // Same protocol, same implementation — the kinds differ only in rank.
        SourceKind.CUSTOM_MODULE -> ModuleSource(config)
        SourceKind.MODULE -> ModuleSource(config)
        SourceKind.JIOSAAVN -> JioSaavnSource(config)
        // The built-in broker-backed pair; both are the one implementation
        // over a different provider — see LosslessSource.providerFor.
        SourceKind.TIDAL -> LosslessSource(config)
        SourceKind.QOBUZ -> LosslessSource(config)
        SourceKind.MONOCHROME -> com.music.wavr.data.sources.lossless.MonochromeSource(config)
        // NoteBurner AAC256 over the existing addon protocol; incomplete
        // (no URL) configs never reach the resolver — see enabledConfigs.
        SourceKind.NOTEBURNER -> AddonSource(config)
        SourceKind.YOUTUBE -> YouTubeSource(config)
        SourceKind.SOUNDCLOUD -> SoundCloudSource(config)
    }

    /**
     * Whether an already-built instance still matches its stored config —
     * false after an edit that changes where it points, which is exactly when
     * the warm instance must be thrown away. The manifest switches are left
     * out: they change no address, and a source reads them live from here.
     */
    private fun MusicSource.configuredBy(config: SourceConfig): Boolean =
        this is ConfigBacked && this.config.withPolicyOf(config) == config

    /** Implemented by sources that carry their [SourceConfig], so [publish] can tell a real edit from a no-op. */
    internal interface ConfigBacked {
        val config: SourceConfig
    }

    // ── Track identity ──────────────────────────────────────────────────

    /**
     * A source-backed track's id, as it travels through the queue.
     *
     * Packed into the existing [Song.videoId][com.music.wavr.data.model.Song.videoId]
     * rather than added beside it: that field is the app's media id everywhere —
     * the queue, the notification, the history, the like state — and a second
     * identity field would have to be threaded through every one of them, with
     * each place that forgot silently falling back to treating the track as
     * YouTube's.
     */
    fun trackKey(configId: String, trackId: String) = "$PREFIX$configId$SEPARATOR$trackId"

    /** The `(configId, trackId)` inside a [trackKey], or null if this is an ordinary YouTube id. */
    fun parseTrackKey(key: String): Pair<String, String>? = SourceTrackKeys.parse(key)

    /** The playback URI for a source-backed track; [PlaybackService] resolves it at open time. */
    fun trackUri(configId: String, trackId: String): String =
        Uri.Builder()
            .scheme("wavr")
            .authority("source")
            .appendQueryParameter("s", configId)
            .appendQueryParameter("t", trackId)
            .build()
            .toString()

    private val BUILT_IN_KINDS = listOf(SourceKind.QOBUZ, SourceKind.TIDAL, SourceKind.MONOCHROME, SourceKind.NOTEBURNER, SourceKind.JIOSAAVN, SourceKind.YOUTUBE, SourceKind.SOUNDCLOUD)

    /** Default lossless walk order: Qobuz first, then Tidal, then Monochrome. */
    private val LOSSLESS_DEFAULT_ORDER =
        listOf(SourceKind.QOBUZ, SourceKind.TIDAL, SourceKind.MONOCHROME, SourceKind.NOTEBURNER)

    private const val KEY_SOURCES = "sources"
    /** One-shot migration: existing users must explicitly opt in again. */
    private const val KEY_JIOSAAVN_OPT_IN_V1 = "jiosaavn_opt_in_v1"
    /** One-shot migration: lossless default order Qobuz, Tidal, Monochrome. */
    private const val KEY_LOSSLESS_ORDER_V1 = "lossless_order_v1"
    /** One-shot migration v2 (1.11.51): Qobuz+Tidal+Monochrome all on, no
     * verify, Spotishit-style. New key because v1 may already have run when
     * only Monochrome was forced on, leaving Tidal/Qobuz off. */
    private const val KEY_LOSSLESS_ALL_ON_V3 = "lossless_all_on_v3"
    /** One-shot migration (1.11.77): built-ins that play with no setup on. */
    private const val KEY_BUILT_INS_ON_V4 = "built_ins_on_v4"
    /** One-shot migration (1.11.87): lossless trio on again after a
     *  backup restore revived off configs with spent markers. */
    private const val KEY_LOSSLESS_ALL_ON_V5 = "lossless_all_on_v5"
    /** One-shot migration v6 (1.12.4): trio on again — wgft log showed
     * upgrade asking only Qobuz/Tidal with Monochrome off on device. */
    private const val KEY_LOSSLESS_ALL_ON_V6 = "lossless_all_on_v6"
    private const val PREFIX = "src:"
    private const val SEPARATOR = "::"
}
