package com.music.wavr.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.music.wavr.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import java.io.File
import java.security.MessageDigest

/**
 * Wavr ships as a sideloaded APK off GitHub Releases rather than through
 * a store, so there's nothing to push an update notice on its own — this
 * polls the repo's "latest release" once per launch and compares its tag
 * against the running build.
 *
 * The update itself is also handled here: the release's `.apk` asset is
 * downloaded into the app's cache and handed to the system package installer,
 * so the whole round trip stays inside the app instead of bouncing out to a
 * browser.
 */
object AppUpdateChecker {

    data class UpdateInfo(
        val version: String,
        val releaseUrl: String,
        val apkUrl: String?,
        /** SHA-256 GitHub published for the asset, without the `sha256:` prefix. */
        val apkSha256: String? = null,
        val apkSize: Long? = null,
        /** The release's own Markdown body, shown as this update's "what's new". */
        val notes: String?,
    )

    internal data class UpdateAsset(
        val name: String,
        val url: String,
        val sha256: String?,
        val size: Long?,
    )

    private const val CACHE_SUBDIR = "updates"

    private const val LATEST_RELEASE_URL =
        "https://api.github.com/repos/flamex111/wavr/releases/latest"

    private val json = Json { ignoreUnknownKeys = true }

    private val _available = MutableStateFlow<UpdateInfo?>(null)
    val available = _available.asStateFlow()

    private val _checking = MutableStateFlow(false)
    val checking = _checking.asStateFlow()

    private val _lastCheckStatus = MutableStateFlow<String?>(null)
    val lastCheckStatus = _lastCheckStatus.asStateFlow()

    /** Where this update's APK download currently stands, for the dialog's progress row. */
    sealed interface DownloadState {
        data object Idle : DownloadState
        data class Downloading(val fraction: Float) : DownloadState
        data class Ready(val file: File) : DownloadState
        data class Failed(val message: String) : DownloadState
    }

    private val _download = MutableStateFlow<DownloadState>(DownloadState.Idle)
    val download = _download.asStateFlow()

    /** Set from the UI thread when the user cancels; polled between network reads. */
    @Volatile
    private var downloadCancelled = false

    private const val CHECK_TTL_MS = 6L * 60 * 60 * 1000

    suspend fun check(force: Boolean = false, context: Context? = null) = withContext(Dispatchers.IO) {
        if (_checking.value) return@withContext
        // Automatic checks at most once per TTL across cold starts; the
        // Settings button passes force=true and always checks.
        val prefs = context?.getSharedPreferences("wavr_update_check", Context.MODE_PRIVATE)
        if (!force && prefs != null) {
            val last = prefs.getLong("last_check_ms", 0L)
            if (System.currentTimeMillis() - last < CHECK_TTL_MS) return@withContext
        }
        prefs?.edit()?.putLong("last_check_ms", System.currentTimeMillis())?.apply()
        _checking.value = true
        if (force) _lastCheckStatus.value = "Checking GitHub Releases…"
        try {
            runCatching {
                val request = Request.Builder()
                    .url(LATEST_RELEASE_URL)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "wavr-android/${BuildConfig.VERSION_NAME}")
                    .build()
                val body = Http.apiClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        if (force) _lastCheckStatus.value = "Update check failed (HTTP ${response.code})"
                        null
                    } else response.body?.string()
                } ?: return@runCatching
                val release = json.parseToJsonElement(body) as? JsonObject ?: return@runCatching
                val tag = release["tag_name"]?.jsonPrimitive?.contentOrNull ?: return@runCatching
                val url = release["html_url"]?.jsonPrimitive?.contentOrNull ?: return@runCatching
                val glass = BuildConfig.VERSION_NAME.substringAfterLast("-glass", "").toIntOrNull()
                val asset = if (glass != null) {
                    val candidate = release["assets"]?.jsonArray.orEmpty().filterIsInstance<JsonObject>()
                        .mapNotNull { entry ->
                            val name = entry["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                            val number = Regex("WAVR-v([0-9]+)-arm64[.]apk", RegexOption.IGNORE_CASE)
                                .matchEntire(name)?.groupValues?.get(1)?.toIntOrNull() ?: return@mapNotNull null
                            if (number <= glass || entry["state"]?.jsonPrimitive?.contentOrNull != "uploaded") return@mapNotNull null
                            val href = entry["browser_download_url"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                            val hash = entry["digest"]?.jsonPrimitive?.contentOrNull?.removePrefix("sha256:") ?: return@mapNotNull null
                            if (!hash.matches(Regex("[a-fA-F0-9]{64}"))) return@mapNotNull null
                            number to UpdateAsset(name, href, hash, entry["size"]?.jsonPrimitive?.contentOrNull?.toLongOrNull())
                        }.maxByOrNull { it.first }?.second
                    if (candidate == null) {
                        _available.value = null
                        _lastCheckStatus.value = "You’re on the latest version"
                        return@runCatching
                    }
                    candidate
                } else selectUpdateApk(release, Build.SUPPORTED_ABIS.toList(), BuildConfig.UPDATE_APK_PREFIX)
                val notes = release["body"]?.jsonPrimitive?.contentOrNull
                val latest = if (glass != null) asset!!.name.drop(6).substringBefore("-") else tag.removePrefix("v")
                if (glass != null || isNewer(latest, BuildConfig.VERSION_NAME)) {
                    _available.value = UpdateInfo(
                        version = latest,
                        releaseUrl = url,
                        apkUrl = asset?.url,
                        apkSha256 = asset?.sha256,
                        apkSize = asset?.size,
                        notes = notes,
                    )
                    _lastCheckStatus.value = "Update available: v$latest"
                } else {
                    _available.value = null
                    _lastCheckStatus.value = "Up to date (v${BuildConfig.VERSION_NAME})"
                }
            }.onFailure { err ->
                if (force) _lastCheckStatus.value = "Couldn’t check: ${err.message ?: "network error"}"
            }
        } finally {
            _checking.value = false
        }
    }

    /**
     * Wipes any APK left over from a previous run. Called once at cold start
     * so a downloaded update is only ever "Install Now" for the session that
     * downloaded it — the next launch starts clean rather than trying to work
     * out whether a leftover file is still good.
     */
    suspend fun clearCache(context: Context) = withContext(Dispatchers.IO) {
        File(context.cacheDir, CACHE_SUBDIR).listFiles()?.forEach { it.delete() }
    }

    /**
     * One release carries the phone app and the TV app, each as a universal
     * APK (the release workflow uploads exactly these two files):
     *
     *     wavr-mobile-v1.11.1.apk
     *     wavr-tv-v1.11.1.apk
     *
     * so this app's APK is the one named with its own
     * [BuildConfig.UPDATE_APK_PREFIX] — "wavr-mobile-" never matches a TV
     * file, and vice versa. The universal build (no `_ABI`
     * suffix) is taken first, as it installs anywhere; failing that, the split
     * for this device's ABI. A release with neither leaves
     * [UpdateInfo.apkUrl] null and the UI falls back to opening the releases
     * page.
     */
    /**
     * Pick this device's APK: its own ABI split first, then the universal file.
     * Every asset's published digest and size travel with it so the download
     * can be verified before the installer sees it.
     */
    internal fun selectUpdateApk(
        release: JsonObject,
        supportedAbis: List<String>,
        prefix: String,
    ): UpdateAsset? {
        val apks = release["assets"]?.jsonArray
            ?.mapNotNull { it as? JsonObject }
            ?.mapNotNull { asset ->
                val name = asset["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val url = asset["browser_download_url"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val ours = name.startsWith(prefix, ignoreCase = true) &&
                    name.endsWith(".apk", ignoreCase = true) &&
                    asset["state"]?.jsonPrimitive?.contentOrNull == "uploaded"
                if (!ours) return@mapNotNull null
                val digest = asset["digest"]?.jsonPrimitive?.contentOrNull
                    ?.removePrefix("sha256:")
                    ?.takeIf { it.length == 64 }
                val size = asset["size"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
                UpdateAsset(name, url, digest, size)
            }
            .orEmpty()

        // Release assets are named wavr-mobile-vX.Y.Z-arm64.apk (short ABI,
        // hyphen), older ones Wavr-vX.Y.Z_arm64-v8a.apk. Accept both, or the
        // arm64 phone silently downloads the much larger universal APK.
        val shortAbi = mapOf(
            "arm64-v8a" to "arm64",
            "armeabi-v7a" to "armeabi",
            "x86_64" to "x86_64",
            "x86" to "x86",
        )
        supportedAbis.forEach { abi ->
            val names = listOfNotNull(abi, shortAbi[abi]).distinct()
            apks.firstOrNull { asset ->
                val stem = asset.name.substringBeforeLast('.')
                names.any { stem.endsWith("_$it", ignoreCase = true) || stem.endsWith("-$it", ignoreCase = true) }
            }?.let { return it }
        }
        return apks.firstOrNull { asset ->
            val stem = asset.name.substringBeforeLast('.').substringAfter(prefix)
            stem.none { it == '_' } && shortAbi.values.none { stem.endsWith("-$it", ignoreCase = true) }
        }
    }

    /**
     * Streams the current update's APK into the app cache, reporting progress
     * through [download]. A finished file survives a cancelled dialog: until
     * the state is reset, "Install Now" comes straight back without a second
     * download.
     */
    suspend fun downloadApk(context: Context): Unit = withContext(Dispatchers.IO) {
        val info = _available.value ?: return@withContext
        val url = info.apkUrl ?: return@withContext
        downloadCancelled = false
        _download.value = DownloadState.Downloading(0f)

        runCatching {
            val dir = File(context.cacheDir, CACHE_SUBDIR).apply { mkdirs() }
            // Drop anything left over from an earlier attempt.
            dir.listFiles()?.forEach { it.delete() }
            val target = File(dir, "wavr-${info.version}.apk")

            val request = Request.Builder().url(url).build()
            val digest = MessageDigest.getInstance("SHA-256")
            var readTotal = 0L
            Http.client.newCall(request).execute().use { response ->
                check(response.isSuccessful) { "Download failed: HTTP ${response.code}" }
                val body = response.body ?: error("Empty download body")
                val total = body.contentLength().takeIf { it > 0 }

                body.byteStream().use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            if (downloadCancelled) {
                                target.delete()
                                _download.value = DownloadState.Idle
                                return@withContext
                            }
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            readTotal += read
                            total?.let {
                                _download.value =
                                    DownloadState.Downloading((readTotal.toFloat() / it).coerceIn(0f, 1f))
                            }
                        }
                    }
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }
            val expectedSize = info.apkSize
            val failure = when {
                expectedSize != null && readTotal != expectedSize -> "Downloaded APK size does not match the release"
                info.apkSha256 != null && !info.apkSha256.equals(actual, ignoreCase = true) ->
                    "Downloaded APK failed its SHA-256 check"
                else -> null
            }
            if (failure != null) {
                // Never leave a file that failed verification where a later
                // install could pick it up.
                target.delete()
                error(failure)
            }
            _download.value = DownloadState.Ready(target)
        }.onFailure { error ->
            _download.value = if (downloadCancelled) {
                DownloadState.Idle
            } else {
                DownloadState.Failed(error.message ?: "Download failed")
            }
        }
    }

    /** Stops an in-flight download; the next read loop sees this and bails. */
    fun cancelDownload() {
        downloadCancelled = true
    }

    /** Back to square one after a failure, so the dialog offers Download again. */
    fun resetDownload() {
        _download.value = DownloadState.Idle
    }

    /**
     * Hands a downloaded APK to the system installer.
     *
     * Sideloaded apps need the user's blessing per app ("install unknown apps");
     * without it the installer intent silently does nothing on most ROMs, so
     * the user is sent to that one switch first and taps Install again after.
     * Some TV builds have no such settings screen; there the installer is
     * launched anyway and shows its own "not allowed" prompt with a way in.
     */
    fun installApk(context: Context, file: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val opened = runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
                        .setData(Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }.isSuccess
            if (opened) return
        }
        // Digest and size are checked before this point; also refuse an APK
        // that is a different package, which would otherwise hand the user a
        // silent failed install after a 100 MB download.
        //
        // Reported through the download state, never thrown: both the phone
        // and TV dialogs call this straight from a click handler, so an
        // exception here would crash the app (e.g. a dev build offered the
        // release package).
        val archive = runCatching { context.packageManager.getPackageArchiveInfo(file.absolutePath, 0) }.getOrNull()
        if (!isExpectedPackage(archive?.packageName, context.packageName)) {
            file.delete()
            _download.value = DownloadState.Failed("Downloaded APK is not ${context.packageName}")
            return
        }
        if (BuildConfig.VERSION_NAME.contains("-glass")) {
            @Suppress("DEPRECATION")
            val compatible = runCatching {
                val pm = context.packageManager
                val flags = android.content.pm.PackageManager.GET_SIGNATURES
                val installed = pm.getPackageInfo(context.packageName, flags)
                val incoming = pm.getPackageArchiveInfo(file.absolutePath, flags) ?: return@runCatching false
                val signers = installed.signatures?.toSet().orEmpty()
                signers.isNotEmpty() && signers == incoming.signatures?.toSet() && incoming.versionCode > installed.versionCode
            }.getOrDefault(false)
            if (!compatible) {
                file.delete()
                _download.value = DownloadState.Failed("This update needs a newer WAVR build with the same signing certificate.")
                return
            }
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val launched = runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            Intent.FLAG_ACTIVITY_NEW_TASK,
                    ),
            )
        }
        launched.onFailure { err ->
            _download.value = DownloadState.Failed(
                err.message ?: "Could not open package installer",
            )
        }
    }

    /** Whether a downloaded APK's package is the one installed; an unreadable archive is not. */
    internal fun isExpectedPackage(archivePackage: String?, ownPackage: String): Boolean =
        archivePackage != null && archivePackage == ownPackage

    /** A version split into its numeric dotted parts and whether it carries a "-suffix" (e.g. "-beta2"). */
    private data class ParsedVersion(val parts: List<Int>, val isPreRelease: Boolean)

    private fun parseVersion(raw: String): ParsedVersion {
        val dash = raw.indexOf('-')
        val base = if (dash >= 0) raw.substring(0, dash) else raw
        return ParsedVersion(base.split(".").map { it.toIntOrNull() ?: 0 }, dash >= 0)
    }

    /**
     * Numeric, dot-separated comparison — "1.10" outranks "1.9" — with one
     * extra rule: a "-betaN" build (see the debug build type's
     * `versionNameSuffix` in app/build.gradle.kts) is treated as older than a
     * plain release of the same numbers, since the beta by definition predates
     * the tag it was testing toward. Without this, a beta and the release it
     * matches compare equal and testers never get nudged onto the real build.
     */
    private fun isNewer(latest: String, current: String): Boolean {
        val l = parseVersion(latest)
        val c = parseVersion(current)
        for (i in 0 until maxOf(l.parts.size, c.parts.size)) {
            val a = l.parts.getOrElse(i) { 0 }
            val b = c.parts.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return c.isPreRelease && !l.isPreRelease
    }
}
