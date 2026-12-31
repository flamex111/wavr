package com.music.wavr.ui.screens

import com.music.wavr.ui.components.wavrGlass
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.music.wavr.data.extras.BlockedSongs
import com.music.wavr.data.lyrics.LyricsSource
import com.music.wavr.data.settings.AppSettings
import com.music.wavr.data.settings.PlayerTheme
import com.music.wavr.data.settings.ThemeMode
import com.music.wavr.data.sources.SourceConfig
import com.music.wavr.data.sources.SourceKind
import com.music.wavr.data.sources.SourceRegistry
import com.music.wavr.auth.LosslessVerifyDialog
import com.music.wavr.data.sources.lossless.LosslessProvider
import com.music.wavr.data.sources.lossless.LosslessSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Extensions, the Spotishit way: a Discover / Lossless / Search / Installed
 * catalogue of every extension, with the important ones already installed.
 *
 * Every row does the real thing behind it — no dead rows:
 * - Built-in sources (Qobuz, Tidal, Monochrome, JioSaavn, SoundCloud)
 *   carry their real source switch. SoundCloud needs no link: it is in
 *   the app, searched from Search, Sources.
 * - No row asks for a link or a check it does not need: built-in rows
 *   switch on and play, broker sessions start and renew by themselves,
 *   and the one-time broker check is offered only when the broker itself
 *   demands it (captchaRequired), never merely because a session is
 *   between renewals.
 * - SpotiFLAC and Lossless FLAC are the switches for the lossless group
 *   they name (the Tidal/Qobuz broker pair, and the whole FLAC trio).
 * - FLAC Bridge Multi switches every addon the listener added; with none
 *   added yet, Install opens the add-source editor, because a bridge
 *   with no server behind it cannot play anything.
 * - LRCLIB, Lyrics Romanizer, Never Play, Blocks Demo (Poster player),
 *   Sunset Look (warm light), Fresh Home, Live Radio autoplay and
 *   Downloads Wi-Fi-only are real switches over the settings they name.
 * - WebDAV opens its own editor, JioSaavn its confirm dialog, NoteBurner
 *   its server-link editor until a link exists.
 * - Extensions wavr does not bundle (Sidify, Melzo, Culture, Ak1ra, Cyan,
 *   Personal music server) say so: Add link opens the addon editor with
 *   the name kept, and once the listener pastes that extension's addon
 *   server link it plays in wavr and the row reads Installed. Their
 *   signed packages are not in wavr, so no tap here pretends to fetch one.
 */
private enum class ExtAction {
    SOURCE, GROUP, BRIDGE, ADDON_LINK, LYRICS, WEBDAV, POSTER, SUNSET,
    FRESH_HOME, RADIO, DOWNLOADS, ROMANIZER, NEVER_PLAY, ALWAYS_ON,
}

private data class ExtensionEntry(
    val name: String,
    val category: String,
    val lossless: Boolean = false,
    val action: ExtAction,
    val kind: SourceKind? = null,
    val kinds: List<SourceKind> = emptyList(),
    val note: String,
)

private val CATALOG = listOf(
    // The built-in lossless trio first and together, on every tab: these
    // are the extensions that play Hi-Res with no server link to add.
    ExtensionEntry("Monochrome", "Lossless audio", lossless = true, action = ExtAction.SOURCE, kind = SourceKind.MONOCHROME, note = "Built in. Lossless Hi-Res FLAC, no account; its quick check runs by itself."),
    ExtensionEntry("Qobuz", "Lossless audio", lossless = true, action = ExtAction.SOURCE, kind = SourceKind.QOBUZ, note = "Built in. Lossless Hi-Res FLAC. The session starts and renews by itself."),
    ExtensionEntry("Tidal", "Lossless audio", lossless = true, action = ExtAction.SOURCE, kind = SourceKind.TIDAL, note = "Built in. Lossless Hi-Res FLAC. The session starts and renews by itself."),
    ExtensionEntry("SpotiFLAC", "Lossless audio", lossless = true, action = ExtAction.GROUP, kinds = listOf(SourceKind.TIDAL, SourceKind.QOBUZ), note = "The FLAC broker behind Tidal and Qobuz. This switch controls both."),
    ExtensionEntry("Lossless FLAC", "Lossless audio", lossless = true, action = ExtAction.GROUP, kinds = listOf(SourceKind.QOBUZ, SourceKind.TIDAL, SourceKind.MONOCHROME), note = "Qobuz, Tidal and Monochrome FLAC. This switch controls all three."),
    ExtensionEntry("FLAC Bridge Multi", "Lossless audio", lossless = true, action = ExtAction.BRIDGE, note = "Your addon sources, tried first. This switch controls every addon you added."),
    ExtensionEntry("Ak1ra 2.0", "Lossless audio", lossless = true, action = ExtAction.ADDON_LINK, note = "Ak1ra 2.0 needs its server: it is not bundled in wavr, so there is nothing to install here. Paste its server link once and it plays in wavr; without that link it cannot play."),
    ExtensionEntry("Cyan", "Lossless audio", lossless = true, action = ExtAction.ADDON_LINK, note = "Not bundled in wavr: its backend is a separate server, so there is nothing to install here. Paste its server link once and it plays in wavr; without that link it cannot play."),
    ExtensionEntry("NoteBurner", "Music source", action = ExtAction.SOURCE, kind = SourceKind.NOTEBURNER, note = "AAC 256 kbps. Its backend is a separate signed extension that is not in wavr, so it cannot play until its server link is added once."),
    ExtensionEntry("YouTube & Alternative", "Music source", action = ExtAction.ALWAYS_ON, kind = SourceKind.YOUTUBE, note = "Always on: official video and audio fallback."),
    ExtensionEntry("Sidify", "Music source", action = ExtAction.ADDON_LINK, note = "Not bundled in wavr: its backend is a separate server, so there is nothing to install here. Paste its server link once and it plays in wavr; without that link it cannot play."),
    ExtensionEntry("LRCLIB Lyrics", "Lyrics", action = ExtAction.LYRICS, note = "Whole-line synced lyrics from LRCLIB."),
    ExtensionEntry("Blocks Demo", "Player", action = ExtAction.POSTER, note = "Poster player: full-bleed cover, big lyric line, side rail. Portrait only. Off returns to Default."),
    ExtensionEntry("Sunset Look", "Look", action = ExtAction.SUNSET, note = "Warm ivory and gold light look. Off returns to black-gold dark."),
    ExtensionEntry("Lyrics Romanizer", "Lyrics", action = ExtAction.ROMANIZER, note = "Romanizes every track's lyrics by itself in the player."),
    ExtensionEntry("JioSaavn", "Music source", action = ExtAction.SOURCE, kind = SourceKind.JIOSAAVN, note = "Built in and on. Fallback only, after lossless; it can occasionally match a different version of a song."),
    ExtensionEntry("SoundCloud", "Music source", action = ExtAction.SOURCE, kind = SourceKind.SOUNDCLOUD, note = "Built in, no link needed. Search it in Search, Sources. 128 kbps MP3."),
    ExtensionEntry("Personal music server", "Music source", action = ExtAction.ADDON_LINK, note = "Not bundled in wavr: its backend is a separate server, so there is nothing to install here. Paste its server link once and it plays in wavr; without that link it cannot play."),
    ExtensionEntry("Home Server (WebDAV)", "Your library", action = ExtAction.WEBDAV, note = "Your own files over WebDAV, in your library."),
    ExtensionEntry("Melzo — Spotify Pro", "Music source", action = ExtAction.ADDON_LINK, note = "Not bundled in wavr: its backend is a separate server, so there is nothing to install here. Paste its server link once and it plays in wavr; without that link it cannot play."),
    ExtensionEntry("Melzo Upgrade", "Music source", action = ExtAction.ADDON_LINK, note = "Not bundled in wavr: its backend is a separate server, so there is nothing to install here. Paste its server link once and it plays in wavr; without that link it cannot play."),
    ExtensionEntry("Culture", "Music source", action = ExtAction.ADDON_LINK, note = "Not bundled in wavr: its backend is a separate server, so there is nothing to install here. Paste its server link once and it plays in wavr; without that link it cannot play."),
    ExtensionEntry("Fresh Home", "Home", action = ExtAction.FRESH_HOME, note = "Clean Home: hides Recents, Top Picks, Moods and home videos. Off shows them all again."),
    ExtensionEntry("Track downloads", "Downloads", action = ExtAction.DOWNLOADS, note = "Downloads only when you press download. Switch is Wi-Fi only."),
    ExtensionEntry("Live Radio", "Radio", action = ExtAction.RADIO, note = "Radio tab mixes. Switch is autoplay: similar music when the queue ends."),
    ExtensionEntry("Never Play", "Blocklist", action = ExtAction.NEVER_PLAY, note = "Blocked songs are skipped in queues, radio and autoplay. Tap a song directly and it still plays."),
)

private val TABS = listOf("Discover", "Lossless", "Search", "Installed")

@Composable
fun ExtensionsScreen(
    contentPadding: PaddingValues,
    onOpenSources: () -> Unit,
    onInstallAddon: (String) -> Unit,
    onEditSource: (SourceConfig) -> Unit,
    onConfirmJioSaavn: () -> Unit,
    onEditWebDav: () -> Unit,
    onOpenLyricsSources: () -> Unit,
    onOpenSettingsSection: (SettingsCategory) -> Unit,
    onOpenRadio: () -> Unit,
    onOpenDownloads: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { BlockedSongs.init(context) }

    val configs by SourceRegistry.configs.collectAsState()
    val lyricsSources by AppSettings.lyricsSources.collectAsState()
    val webdavUrl by AppSettings.webdavUrl.collectAsState()
    val playerTheme by AppSettings.playerTheme.collectAsState()
    val themeMode by AppSettings.themeMode.collectAsState()
    val hideRecents by AppSettings.hideRecents.collectAsState()
    val hideHomeVideos by AppSettings.hideHomeVideos.collectAsState()
    val hideTopPicks by AppSettings.hideTopPicks.collectAsState()
    val hideHomeMoods by AppSettings.hideHomeMoods.collectAsState()
    val autoplay by AppSettings.autoplay.collectAsState()
    val wifiOnlyDownloads by AppSettings.wifiOnlyDownloads.collectAsState()
    val downloadQuality by AppSettings.downloadQuality.collectAsState()
    val lyricsRomanizer by AppSettings.lyricsRomanizer.collectAsState()
    val neverPlayEnabled by AppSettings.neverPlayEnabled.collectAsState()
    val tidalVerified by LosslessProvider.Tidal.session.verified.collectAsState()
    val qobuzVerified by LosslessProvider.Qobuz.session.verified.collectAsState()
    val tidalCaptcha by LosslessProvider.Tidal.session.captchaRequired.collectAsState()
    val qobuzCaptcha by LosslessProvider.Qobuz.session.captchaRequired.collectAsState()
    val extensionColours by AppSettings.extensionColours.collectAsState()
    val extensionAutoChecks by AppSettings.extensionAutoChecks.collectAsState()
    val scope = rememberCoroutineScope()
    // Opening Extensions settles the broker sessions silently, the
    // Spotishit way: a session between renewals renews here instead of
    // the row reading "Verify once" until the watcher next wakes.
    // Automatic checks: with the toggle off, opening the store checks
    // nothing by itself; the rows still work, sessions renew on play.
    LaunchedEffect(extensionAutoChecks) {
        if (!extensionAutoChecks) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            LosslessProvider.all.forEach { runCatching { it.session.renewOrCheck() } }
        }
    }
    var verifying by remember { mutableStateOf<LosslessProvider?>(null) }
    verifying?.let { provider ->
        LosslessVerifyDialog(provider) { verifying = null }
    }
    val blockedKeys by BlockedSongs.blocked.collectAsState()
    val blockedMeta by BlockedSongs.blockedMeta.collectAsState()

    var colourFor by remember { mutableStateOf<String?>(null) }
    var installFileMessage by remember { mutableStateOf<String?>(null) }
    // Install from file: an extension file is a small text/JSON card with
    // the extension's name and its server link. The link found in it opens
    // the same add-source editor every addon uses, prefilled — nothing is
    // installed silently, and a file with no link says so.
    val installFromFile = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.readText()
        }.getOrNull().orEmpty()
        val url = Regex("""https?://[^\s"']+""").find(text)?.value?.trimEnd(',', '}', ']')
        val name = Regex("""(?i)"?(?:name|label)"?\s*[:=]\s*"?([^"\n,}]+)""")
            .find(text)?.groupValues?.get(1)?.trim()
            ?.takeIf { it.isNotBlank() } ?: "Extension from file"
        if (url.isNullOrBlank()) {
            installFileMessage = "No server link was found in that file, so " +
                "there is nothing wavr can install from it."
        } else {
            onEditSource(SourceConfig(kind = SourceKind.ADDON, label = name, baseUrl = url))
        }
    }
    var tab by remember { mutableStateOf("Discover") }
    var query by remember { mutableStateOf("") }
    var showNeverPlayList by remember { mutableStateOf(false) }

    fun configFor(kind: SourceKind?) = kind?.let { k -> configs.firstOrNull { it.kind == k } }
    fun addonConfigs() = configs.filter { it.kind.isUserAdded }
    fun groupOn(entry: ExtensionEntry) =
        entry.kinds.isNotEmpty() && entry.kinds.all { configFor(it)?.enabled == true }
    fun freshHomeOn() = hideRecents && hideHomeVideos && hideTopPicks && hideHomeMoods
    fun brokerVerified(kind: SourceKind?) = when (kind) {
        SourceKind.TIDAL -> tidalVerified
        SourceKind.QOBUZ -> qobuzVerified
        else -> true
    }
    fun brokerCaptcha(kind: SourceKind?) = when (kind) {
        SourceKind.TIDAL -> tidalCaptcha
        SourceKind.QOBUZ -> qobuzCaptcha
        else -> false
    }
    // "Verify once" used to show whenever no session was usable that
    // second — mid-renewal, just expired, watcher not yet awake — so it
    // kept coming back after verifying. The check is offered only when
    // the broker itself demanded it (captchaRequired); every other
    // unverified moment is a silent renewal already in flight and the
    // row says so instead of prompting.
    fun needsVerify(entry: ExtensionEntry): Boolean = when (entry.action) {
        ExtAction.SOURCE ->
            entry.kind?.isBrokerLossless == true && brokerCaptcha(entry.kind)
        ExtAction.GROUP ->
            entry.kinds.any { it.isBrokerLossless && brokerCaptcha(it) }
        else -> false
    }
    fun brokerRenewing(entry: ExtensionEntry): Boolean = when (entry.action) {
        ExtAction.SOURCE -> entry.kind?.isBrokerLossless == true &&
            !brokerVerified(entry.kind) && !brokerCaptcha(entry.kind)
        ExtAction.GROUP -> entry.kinds.any {
            it.isBrokerLossless && !brokerVerified(it) && !brokerCaptcha(it)
        }
        else -> false
    }
    // Switching a broker row on starts its session silently first; the
    // one-time check dialog opens only if the broker answers that
    // attempt with its captcha. No prompt when it grants outright.
    fun verifyFirstUnverified(entry: ExtensionEntry) {
        val kinds = when (entry.action) {
            ExtAction.SOURCE -> listOfNotNull(entry.kind)
            ExtAction.GROUP -> entry.kinds
            else -> emptyList()
        }.filter { it.isBrokerLossless && !brokerVerified(it) }
        if (kinds.isEmpty()) return
        scope.launch {
            val captchaKind = withContext(Dispatchers.IO) {
                kinds.firstOrNull { kind ->
                    val provider = LosslessSource.providerFor(kind)
                    runCatching { provider.session.renewOrCheck() }
                    provider.session.captchaRequired.value &&
                        !provider.session.verified.value
                }
            }
            if (captchaKind != null) {
                verifying = LosslessSource.providerFor(captchaKind)
            }
        }
    }

    fun isInstalled(entry: ExtensionEntry): Boolean = when (entry.action) {
        ExtAction.SOURCE -> configFor(entry.kind)?.enabled == true
        ExtAction.GROUP -> groupOn(entry)
        ExtAction.BRIDGE -> addonConfigs().any { it.enabled }
        ExtAction.ADDON_LINK -> configs.any {
            it.kind.isUserAdded && (it.label.equals(entry.name, ignoreCase = true) ||
                // Ak1ra was renamed Ak1ra 2.0; an addon added under the old
                // name is still that extension, installed.
                it.label.equals(entry.name.removeSuffix(" 2.0"), ignoreCase = true))
        }
        ExtAction.LYRICS -> LyricsSource.LRCLIB in lyricsSources
        ExtAction.WEBDAV -> webdavUrl.isNotBlank()
        ExtAction.POSTER -> playerTheme == PlayerTheme.POSTER
        ExtAction.SUNSET -> themeMode == ThemeMode.LIGHT
        ExtAction.FRESH_HOME -> freshHomeOn()
        ExtAction.RADIO, ExtAction.DOWNLOADS, ExtAction.ALWAYS_ON -> true
        ExtAction.ROMANIZER -> lyricsRomanizer
        ExtAction.NEVER_PLAY -> neverPlayEnabled
    }

    val shown = CATALOG.filter { entry ->
        val config = configFor(entry.kind)
        val isUnconfiguredLinkRow = when (entry.action) {
            ExtAction.BRIDGE -> addonConfigs().isEmpty()
            ExtAction.ADDON_LINK -> !isInstalled(entry)
            ExtAction.SOURCE -> config != null && !config.isComplete
            else -> false
        }
        if (isUnconfiguredLinkRow) return@filter false
        val inTab = when (tab) {
            "Lossless" -> entry.lossless
            "Installed" -> isInstalled(entry)
            else -> true
        }
        inTab && (query.isBlank() ||
            entry.name.contains(query, ignoreCase = true) ||
            entry.category.contains(query, ignoreCase = true))
    }

    if (showNeverPlayList) {
        // Recomputed on every recomposition while open, so unblocking a row
        // takes it off this list at once.
        blockedKeys.size + blockedMeta.size
        val listed = BlockedSongs.listedSongs()
        AlertDialog(
            onDismissRequest = { showNeverPlayList = false },
            title = { Text("Never Play") },
            text = {
                Column(
                    Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    if (listed.isEmpty()) {
                        Text(
                            "No songs blocked yet. Open a song's menu and tap " +
                                "\"Never play this song\".",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    } else {
                        Text(
                            "${listed.size} song(s) blocked. They are skipped in " +
                                "queues, radio and autoplay.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.height(8.dp))
                        listed.forEach { song ->
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        song.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (song.artist.isNotBlank()) {
                                        Text(
                                            song.artist,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                TextButton(onClick = { BlockedSongs.unblockListed(song) }) {
                                    Text("Allow")
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (listed.isNotEmpty()) {
                    TextButton(onClick = { BlockedSongs.unblockAll() }) {
                        Text("Allow all")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showNeverPlayList = false }) { Text("Close") }
            },
        )
    }

    colourFor?.let { name ->
        val swatches = listOf(
            0xFFD4AF37, 0xFF1DB954, 0xFF3E6AE1, 0xFF8E44AD, 0xFFE74C3C,
            0xFFFF7A1A, 0xFF00A8A8, 0xFF111111, 0xFF5B4636, 0xFFB03060,
        )
        AlertDialog(
            onDismissRequest = { colourFor = null },
            title = { Text("$name colour") },
            text = {
                Column {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        swatches.take(5).forEach { argb ->
                            ColourSwatch(argb, extensionColours[name] == argb.toInt()) {
                                AppSettings.setExtensionColour(name, argb.toInt())
                                colourFor = null
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        swatches.drop(5).forEach { argb ->
                            ColourSwatch(argb, extensionColours[name] == argb.toInt()) {
                                AppSettings.setExtensionColour(name, argb.toInt())
                                colourFor = null
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    AppSettings.setExtensionColour(name, null)
                    colourFor = null
                }) { Text("wavr default") }
            },
            dismissButton = {
                TextButton(onClick = { colourFor = null }) { Text("Cancel") }
            },
        )
    }
    installFileMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { installFileMessage = null },
            title = { Text("Install from file") },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = { installFileMessage = null }) { Text("OK") }
            },
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        item {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text(
                    text = "Play and save songs in lossless FLAC",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Monochrome, Qobuz and Tidal are built in and on; " +
                        "their sessions start and renew by themselves. " +
                        "Extensions wavr does not bundle run on their own " +
                        "server, so those rows need that server link once.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it; if (it.isNotBlank()) tab = "Search" },
                    singleLine = true,
                    placeholder = { Text("Search extensions") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TABS.forEach { name ->
                        FilterChip(
                            selected = tab == name,
                            onClick = { tab = name },
                            label = { Text(name) },
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = when (tab) {
                        "Lossless" -> "Lossless sources"
                        "Installed" -> "Installed"
                        "Search" -> "Search"
                        else -> "Top charts"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = 10.dp, bottom = 4.dp),
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Automatic checks",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Check extensions and renew sessions by itself.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = extensionAutoChecks,
                        onCheckedChange = AppSettings::setExtensionAutoChecks,
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { installFromFile.launch(arrayOf("*/*")) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Install from file")
                }
                Text(
                    text = "Tap an extension's tile to pick its colour.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
        if (shown.isEmpty()) {
            item {
                Text(
                    text = "No extensions match.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                )
            }
        }
        itemsIndexed(shown, key = { _, entry -> entry.name }) { index, entry ->
            val rank = index + 1
            val config = configFor(entry.kind)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 5.dp)
                    .wavrGlass(RoundedCornerShape(22.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "$rank",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(24.dp),
                )
                val tileColour = extensionColours[entry.name]?.let { Color(it) }
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .wavrGlass(RoundedCornerShape(14.dp), tileColour)
                        .clickable { colourFor = entry.name },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = entry.name.firstOrNull()?.uppercase() ?: "E",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (tileColour != null) {
                            Color.White
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        },
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = entry.name,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "wavr · ${entry.category}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (entry.lossless) {
                            Text(
                                text = "Lossless",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF1DB954),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(Color(0xFF1DB954).copy(alpha = 0.15f))
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                    }
                    Text(
                        text = when (entry.action) {
                            ExtAction.DOWNLOADS ->
                                entry.note + " Quality: ${downloadQuality.label}."
                            ExtAction.NEVER_PLAY -> {
                                val count = BlockedSongs.listedSongs().size
                                if (count == 0) entry.note
                                else entry.note + " $count song(s) blocked."
                            }
                            ExtAction.WEBDAV -> {
                                val host = webdavUrl
                                    .substringAfter("://", webdavUrl)
                                    .substringBefore("/")
                                if (host.isBlank()) entry.note
                                else entry.note + " Connected: $host."
                            }
                            ExtAction.BRIDGE -> {
                                val count = addonConfigs().size
                                if (count == 0) {
                                    "No addon added yet. Add link opens the editor " +
                                        "for your addon server link."
                                } else {
                                    entry.note + " $count addon(s) added."
                                }
                            }
                            else -> entry.note
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(8.dp))
                ExtensionControl(
                    entry = entry,
                    config = config,
                    groupOn = groupOn(entry),
                    bridgeAddons = addonConfigs(),
                    lrclibOn = LyricsSource.LRCLIB in lyricsSources,
                    lrclibOnlySource = lyricsSources.size <= 1 &&
                        LyricsSource.LRCLIB in lyricsSources,
                    webdavConfigured = webdavUrl.isNotBlank(),
                    posterOn = playerTheme == PlayerTheme.POSTER,
                    sunsetOn = themeMode == ThemeMode.LIGHT,
                    freshHomeOn = freshHomeOn(),
                    autoplayOn = autoplay,
                    wifiOnlyOn = wifiOnlyDownloads,
                    romanizerOn = lyricsRomanizer,
                    neverPlayOn = neverPlayEnabled,
                    addonInstalled = isInstalled(entry),
                    needsVerify = needsVerify(entry),
                    brokerRenewing = brokerRenewing(entry),
                    onVerify = { verifyFirstUnverified(entry) },
                    onOpenSources = onOpenSources,
                    onInstallAddon = onInstallAddon,
                    onEditSource = onEditSource,
                    onConfirmJioSaavn = onConfirmJioSaavn,
                    onEditWebDav = onEditWebDav,
                    onOpenLyricsSources = onOpenLyricsSources,
                    onOpenSettingsSection = onOpenSettingsSection,
                    onOpenRadio = onOpenRadio,
                    onOpenDownloads = onOpenDownloads,
                    onOpenNeverPlayList = { showNeverPlayList = true },
                )
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun ExtensionControl(
    entry: ExtensionEntry,
    config: SourceConfig?,
    groupOn: Boolean,
    bridgeAddons: List<SourceConfig>,
    lrclibOn: Boolean,
    lrclibOnlySource: Boolean,
    webdavConfigured: Boolean,
    posterOn: Boolean,
    sunsetOn: Boolean,
    freshHomeOn: Boolean,
    autoplayOn: Boolean,
    wifiOnlyOn: Boolean,
    romanizerOn: Boolean,
    neverPlayOn: Boolean,
    addonInstalled: Boolean,
    needsVerify: Boolean,
    brokerRenewing: Boolean,
    onVerify: () -> Unit,
    onOpenSources: () -> Unit,
    onInstallAddon: (String) -> Unit,
    onEditSource: (SourceConfig) -> Unit,
    onConfirmJioSaavn: () -> Unit,
    onEditWebDav: () -> Unit,
    onOpenLyricsSources: () -> Unit,
    onOpenSettingsSection: (SettingsCategory) -> Unit,
    onOpenRadio: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenNeverPlayList: () -> Unit,
) {
    @Composable
    fun switchWithState(
        checked: Boolean,
        stateText: String,
        enabled: Boolean = true,
        onChange: (Boolean) -> Unit,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
            Text(
                text = stateText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    when (entry.action) {
        ExtAction.SOURCE -> {
            // NoteBurner with no server link yet: Install is the editor,
            // not a switch that flips over nothing.
            if (config != null && !config.isComplete) {
                Button(
                    onClick = { onEditSource(config) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1DB954)),
                ) { Text("Add link") }
            } else if (config != null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    switchWithState(
                        checked = config.enabled,
                        stateText = when {
                            config.enabled && needsVerify -> "One-time check"
                            config.enabled && brokerRenewing -> "On · auto-renew"
                            config.enabled -> "Installed"
                            else -> "Off"
                        },
                    ) { enabled ->
                        // No confirm prompt: the switch is the choice, and
                        // the row note already states the matching risk.
                        SourceRegistry.setEnabled(config.id, enabled)
                        if (enabled) onVerify()
                    }
                    if (config.enabled && needsVerify) {
                        TextButton(onClick = onVerify) { Text("Verify") }
                    }
                }
            } else {
                OutlinedButton(onClick = onOpenSources) { Text("Open") }
            }
        }
        ExtAction.GROUP -> {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                switchWithState(
                    checked = groupOn,
                    stateText = when {
                        groupOn && needsVerify -> "One-time check"
                        groupOn && brokerRenewing -> "On · auto-renew"
                        groupOn -> "Installed"
                        else -> "Off"
                    },
                ) { enabled ->
                    entry.kinds.forEach { kind ->
                        SourceRegistry.configs.value
                            .firstOrNull { it.kind == kind }
                            ?.let { SourceRegistry.setEnabled(it.id, enabled) }
                    }
                    if (enabled) onVerify()
                }
                if (groupOn && needsVerify) {
                    TextButton(onClick = onVerify) { Text("Verify") }
                }
            }
        }
        ExtAction.BRIDGE -> {
            if (bridgeAddons.isEmpty()) {
                Button(
                    onClick = { onInstallAddon(entry.name) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1DB954)),
                ) { Text("Add link") }
            } else {
                val anyOn = bridgeAddons.any { it.enabled }
                switchWithState(
                    checked = anyOn,
                    stateText = if (anyOn) "Installed" else "Off",
                ) { enabled ->
                    bridgeAddons.forEach { SourceRegistry.setEnabled(it.id, enabled) }
                }
            }
        }
        ExtAction.ADDON_LINK -> {
            if (addonInstalled) {
                OutlinedButton(onClick = onOpenSources) { Text("Open") }
            } else {
                Button(
                    onClick = { onInstallAddon(entry.name) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1DB954)),
                ) { Text("Add link") }
            }
        }
        ExtAction.LYRICS -> {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                switchWithState(
                    checked = lrclibOn,
                    stateText = when {
                        lrclibOnlySource -> "Only source"
                        lrclibOn -> "Installed"
                        else -> "Off"
                    },
                    enabled = !lrclibOnlySource,
                ) { enabled ->
                    val current = AppSettings.lyricsSources.value
                    if (enabled) {
                        AppSettings.setLyricsSources(current + LyricsSource.LRCLIB)
                        AppSettings.setSyncedLyrics(true)
                    } else if (current.size > 1) {
                        AppSettings.setLyricsSources(current - LyricsSource.LRCLIB)
                    }
                }
                TextButton(onClick = onOpenLyricsSources) { Text("Open") }
            }
        }
        ExtAction.WEBDAV -> {
            if (webdavConfigured) {
                OutlinedButton(onClick = onEditWebDav) { Text("Open") }
            } else {
                Button(
                    onClick = onEditWebDav,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1DB954)),
                ) { Text("Set up") }
            }
        }
        ExtAction.POSTER -> {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                switchWithState(
                    checked = posterOn,
                    stateText = if (posterOn) "On" else "Off",
                ) { enabled ->
                    AppSettings.setPlayerTheme(
                        if (enabled) PlayerTheme.POSTER else PlayerTheme.DEFAULT,
                    )
                }
                TextButton(
                    onClick = { onOpenSettingsSection(SettingsCategory.APPEARANCE) },
                ) { Text("Open") }
            }
        }
        ExtAction.SUNSET -> {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                switchWithState(
                    checked = sunsetOn,
                    stateText = if (sunsetOn) "On" else "Off",
                ) { enabled ->
                    AppSettings.setThemeMode(
                        if (enabled) ThemeMode.LIGHT else ThemeMode.DARK,
                    )
                }
                TextButton(
                    onClick = { onOpenSettingsSection(SettingsCategory.APPEARANCE) },
                ) { Text("Open") }
            }
        }
        ExtAction.FRESH_HOME -> {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                switchWithState(
                    checked = freshHomeOn,
                    stateText = if (freshHomeOn) "On" else "Off",
                ) { enabled ->
                    AppSettings.setHideRecents(enabled)
                    AppSettings.setHideHomeVideos(enabled)
                    AppSettings.setHideTopPicks(enabled)
                    AppSettings.setHideHomeMoods(enabled)
                }
                TextButton(
                    onClick = {
                        onOpenSettingsSection(SettingsCategory.CONTENT_PREFERENCES)
                    },
                ) { Text("Open") }
            }
        }
        ExtAction.RADIO -> {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                switchWithState(
                    checked = autoplayOn,
                    stateText = if (autoplayOn) "Autoplay on" else "Autoplay off",
                ) { enabled -> AppSettings.setAutoplay(enabled) }
                TextButton(onClick = onOpenRadio) { Text("Open") }
            }
        }
        ExtAction.DOWNLOADS -> {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                switchWithState(
                    checked = wifiOnlyOn,
                    stateText = if (wifiOnlyOn) "Wi-Fi only" else "Any network",
                ) { enabled -> AppSettings.setWifiOnlyDownloads(enabled) }
                TextButton(onClick = onOpenDownloads) { Text("Open") }
            }
        }
        ExtAction.ROMANIZER -> {
            switchWithState(
                checked = romanizerOn,
                stateText = if (romanizerOn) "Installed" else "Off",
            ) { enabled ->
                AppSettings.setLyricsRomanizer(enabled)
                if (enabled) AppSettings.setSyncedLyrics(true)
            }
        }
        ExtAction.NEVER_PLAY -> {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                switchWithState(
                    checked = neverPlayOn,
                    stateText = if (neverPlayOn) "Installed" else "Off",
                ) { enabled -> AppSettings.setNeverPlayEnabled(enabled) }
                TextButton(onClick = onOpenNeverPlayList) { Text("List") }
            }
        }
        ExtAction.ALWAYS_ON -> {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                OutlinedButton(onClick = onOpenSources) { Text("Open") }
                Text(
                    text = "Always on",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}


@Composable
private fun ColourSwatch(argb: Long, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(argb))
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) Color(0xFFD4AF37) else Color.Transparent,
                shape = RoundedCornerShape(12.dp),
            )
            .clickable(onClick = onClick),
    )
}
