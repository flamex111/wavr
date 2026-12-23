package com.music.wavr.data.sources

import android.content.Context
import android.net.Uri
import com.music.wavr.data.TrackLog
import com.music.wavr.data.settings.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Extension store backend (Spotishit 2.2.1 store behaviour,
 * reimplemented): the catalog the store screen lists, per-extension
 * colours, install-from-file, and automatic checks of installed
 * extensions. The UI binds to [catalog], [checking] and
 * [SourceRegistry.configs] (colour/version/update state live on
 * [SourceConfig] so they persist with the extension itself).
 *
 * Honest limit, stated in the catalog entry itself: server-backed
 * extensions (Ak1ra, NoteBurner and friends) have no backend bundled
 * in wavr. Their server link is not in Spotishit's code and wavr does
 * not have it, so installing one records the entry and it serves audio
 * only once its server link is added. Nothing here fakes a working
 * extension.
 */
object ExtensionStore {

    private const val TAG = "ExtensionStore"

    /** Automatic checks run at most this often per extension. */
    const val CHECK_INTERVAL_MS = 24 * 60 * 60_000L

    data class CatalogEntry(
        val id: String,
        val name: String,
        val version: String,
        val detail: String,
        val labels: List<String>,
        /** Default per-extension colour (ARGB) until the user picks one. */
        val colourArgb: Long,
        /** True when a server link must be added before it can play. */
        val needsServerLink: Boolean,
        /** The source kind installing this entry creates. */
        val kind: SourceKind = SourceKind.ADDON,
    )

    val catalog: List<CatalogEntry> = listOf(
        CatalogEntry(
            id = "ak1ra",
            name = "Ak1ra",
            version = "2.0",
            detail = "Ak1ra 2.0 lossless extension. Its backend is a separate " +
                "server that is not bundled in wavr, so it plays only after " +
                "its server link is added once.",
            labels = listOf("FLAC", "Lossless", "Hi-Res"),
            colourArgb = 0xFF7C4DFF,
            needsServerLink = true,
        ),
        CatalogEntry(
            id = "noteburner",
            name = "NoteBurner",
            version = "",
            detail = "AAC 256 kbps (not lossless). Its backend is a separate " +
                "server that is not bundled in wavr, so it plays only after " +
                "its server link is added once.",
            labels = listOf("AAC", "256 kbps", "Not lossless"),
            colourArgb = 0xFFFF7043,
            needsServerLink = true,
            kind = SourceKind.NOTEBURNER,
        ),
    )

    fun catalogEntry(id: String): CatalogEntry? = catalog.firstOrNull { it.id == id }

    /** The colour a config's row/badge should use: the user's pick, else
     *  the catalog default for its name, else null (theme default). */
    fun colourFor(config: SourceConfig): Long? =
        config.colourArgb
            ?: AppSettings.extensionColours.value[config.displayName]
                ?.toLong()?.and(0xFFFFFFFFL)
            ?: catalog.firstOrNull { it.name.equals(config.displayName, ignoreCase = true) }
                ?.colourArgb

    private val _checking = MutableStateFlow(false)
    /** True while an automatic/manual extension check is running. */
    val checking: StateFlow<Boolean> = _checking.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var checkedThisProcess = false

    /**
     * Installs a catalog entry. With no [serverUrl] a server-backed
     * entry is recorded incomplete and off (present in the list, honest
     * about needing its link); with one it is identified against the
     * server first and only then added.
     */
    suspend fun installCatalogEntry(
        entry: CatalogEntry,
        serverUrl: String? = null,
    ): Result<SourceConfig> {
        val existing = SourceRegistry.configs.value.firstOrNull {
            it.displayName.equals(entry.name, ignoreCase = true)
        }
        if (serverUrl.isNullOrBlank()) {
            if (existing != null) return Result.success(existing)
            val config = SourceConfig(
                kind = entry.kind,
                label = entry.name,
                enabled = false,
                colourArgb = entry.colourArgb,
                extensionVersion = entry.version.ifBlank { null },
            )
            SourceRegistry.add(config)
            return Result.success(config)
        }
        val identified = SourceRegistry.identify(serverUrl, existing)
            .getOrElse { return Result.failure(it) }
        val config = identified.copy(
            label = entry.name,
            colourArgb = existing?.colourArgb ?: entry.colourArgb,
            extensionVersion = identified.extensionVersion ?: entry.version.ifBlank { null },
            enabled = true,
        )
        if (existing != null) SourceRegistry.update(config) else SourceRegistry.add(config)
        return Result.success(config)
    }

    /**
     * Installs an extension from a file the user picked: a registry
     * entry JSON (`{name, url|baseUrl, version, colour}`), a plain URL,
     * or an addon manifest/module index document that carries its own
     * server URL. A manifest with no URL in it cannot be installed —
     * there is nothing to talk to — and says so instead of pretending.
     */
    suspend fun installFromFile(context: Context, uri: Uri): Result<SourceConfig> {
        val text = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
        } ?: return Result.failure(IllegalStateException("Could not read that file"))
        return installFromText(text)
    }

    /** [installFromFile] on already-read text; the file picker binds to either. */
    suspend fun installFromText(text: String): Result<SourceConfig> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalStateException("That file is empty"))
        }
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            return installFromUrl(trimmed.lineSequence().first().trim())
        }
        val root = runCatching { Json.parseToJsonElement(trimmed).jsonObject }.getOrNull()
            ?: return Result.failure(
                IllegalStateException("That file is not an extension registry entry or manifest"),
            )
        val url = listOf("url", "baseUrl", "server", "serverUrl", "manifest", "index")
            .firstNotNullOfOrNull { key -> root.string(key)?.takeIf { it.startsWith("http") } }
            ?: return Result.failure(
                IllegalStateException(
                    "That file names no server link, so there is nothing to install. " +
                        "Add the extension's server link instead.",
                ),
            )
        val name = root.string("name") ?: root.string("label")
        val version = root.string("version")
        val colour = root.colour()
        val identified = SourceRegistry.identify(url).getOrElse { return Result.failure(it) }
        SourceRegistry.duplicateOf(identified.baseUrl)?.let { duplicate ->
            return Result.success(duplicate)
        }
        val config = identified.copy(
            label = name?.takeIf { it.isNotBlank() } ?: identified.label,
            colourArgb = colour ?: identified.colourArgb,
            extensionVersion = version ?: identified.extensionVersion,
            enabled = true,
        )
        SourceRegistry.add(config)
        TrackLog.d(TAG, "installed extension ${config.displayName} from file")
        return Result.success(config)
    }

    private suspend fun installFromUrl(url: String): Result<SourceConfig> {
        val identified = SourceRegistry.identify(url).getOrElse { return Result.failure(it) }
        SourceRegistry.duplicateOf(identified.baseUrl)?.let { return Result.success(it) }
        val config = identified.copy(enabled = true)
        SourceRegistry.add(config)
        return Result.success(config)
    }

    private fun JsonObject.string(key: String): String? =
        runCatching { this[key]?.jsonPrimitive?.contentOrNull }.getOrNull()
            ?.takeIf { it.isNotBlank() }

    /** Colour as ARGB long, "#RRGGBB"/"#AARRGGBB" string, under colour/color. */
    private fun JsonObject.colour(): Long? {
        for (key in listOf("colour", "color", "colourArgb", "colorArgb")) {
            val primitive = runCatching { this[key]?.jsonPrimitive }.getOrNull() ?: continue
            primitive.longOrNull?.let { return it }
            val hex = primitive.contentOrNull?.trim()?.removePrefix("#") ?: continue
            val parsed = hex.toLongOrNull(16) ?: continue
            return if (hex.length <= 6) parsed or 0xFF000000L else parsed
        }
        return null
    }

    /**
     * Called when the app becomes visible: runs the automatic check
     * once per process when the toggle is on. Each installed extension
     * is re-identified at most once per [CHECK_INTERVAL_MS]; a newer
     * manifest version flags [SourceConfig.updateAvailable] for the
     * store screen instead of silently swapping anything.
     */
    fun onAppVisible() {
        if (checkedThisProcess || !AppSettings.extensionAutoChecks.value) return
        checkedThisProcess = true
        scope.launch { checkInstalled(force = false) }
    }

    /** Automatic (or forced manual) check of every installed extension. */
    suspend fun checkInstalled(force: Boolean = false) {
        if (!force && !AppSettings.extensionAutoChecks.value) return
        if (_checking.value) return
        _checking.value = true
        try {
            val now = System.currentTimeMillis()
            val due = SourceRegistry.configs.value.filter { config ->
                config.baseUrl.isNotBlank() &&
                    (config.kind == SourceKind.ADDON ||
                        config.kind == SourceKind.NOTEBURNER ||
                        config.kind == SourceKind.CUSTOM_MODULE) &&
                    (force || now - config.lastCheckedAtMs >= CHECK_INTERVAL_MS)
            }
            for (config in due) {
                runCatching {
                    val identified = SourceRegistry.identify(config.baseUrl, config)
                        .getOrElse { throw it }
                    val newVersion = identified.extensionVersion
                    val update = newVersion != null &&
                        config.extensionVersion != null &&
                        compareVersions(newVersion, config.extensionVersion) > 0
                    // Refresh stored manifest policy alongside the check.
                    SourceRegistry.update(
                        identified.copy(
                            colourArgb = config.colourArgb,
                            lastCheckedAtMs = now,
                            updateAvailable = update,
                        ),
                    )
                    TrackLog.d(
                        TAG,
                        "checked ${config.displayName}: version=${newVersion ?: "?"} update=$update",
                    )
                }.onFailure {
                    // Unreachable is not an update and not a removal:
                    // stamp the check so it is not retried every launch.
                    SourceRegistry.recordExtensionCheck(
                        config.id,
                        version = null,
                        updateAvailable = config.updateAvailable,
                        checkedAtMs = now,
                    )
                    TrackLog.d(TAG, "check of ${config.displayName} failed: ${it.message}")
                }
            }
        } finally {
            _checking.value = false
        }
    }

    /** Dotted-version compare: "2.0" > "1.9", "2.0.1" > "2.0". */
    internal fun compareVersions(a: String, b: String): Int {
        val left = a.split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val right = b.split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(left.size, right.size)) {
            val diff = (left.getOrElse(i) { 0 }).compareTo(right.getOrElse(i) { 0 })
            if (diff != 0) return diff
        }
        return 0
    }
}
