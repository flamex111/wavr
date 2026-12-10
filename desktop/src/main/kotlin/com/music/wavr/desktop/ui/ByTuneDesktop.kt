package com.music.wavr.desktop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.Song
import com.music.wavr.desktop.services.ByTuneStore
import com.music.wavr.desktop.services.Explore
import com.music.wavr.desktop.services.ImportedTrack
import com.music.wavr.desktop.services.LocalLibrary
import com.music.wavr.desktop.services.OutputDevices
import com.music.wavr.desktop.services.PlaylistIO
import com.music.wavr.desktop.services.WrappedStats
import com.music.wavr.desktop.state.WavrTab
import com.music.wavr.desktop.theme.WavrThemeTokens
import java.io.File
import kotlinx.coroutines.delay
import kotlin.math.sin

/** Overlay switches shared by the shortcut handler, Settings and the shell. */
object ByTuneUi {
    var showVisualizer by mutableStateOf(false)
    var miniFolded by mutableStateOf(false)
}

private fun currentLyricLine(app: com.music.wavr.desktop.state.WavrAppState): String? {
    val ui = app.ui.value
    val track = app.player.state.value.currentTrack ?: return null
    if (ui.lyrics.trackId != track.videoId) return null
    val pos = app.player.state.value.positionMs + ByTuneStore.lyricsNudgeMs(track.videoId)
    return ui.lyrics.lines.lastOrNull { it.timeMs <= pos && it.text.isNotBlank() }?.text
}

@Composable
private fun BtCard(title: String, content: @Composable () -> Unit) {
    val colors = WavrThemeTokens.colors
    Column(
        Modifier.widthIn(max = 760.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp))
            .background(colors.surface).border(1.dp, colors.divider, RoundedCornerShape(22.dp))
            .padding(22.dp),
    ) {
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
        Spacer(Modifier.height(12.dp))
        content()
    }
}

@Composable
private fun BtPill(text: String, selected: Boolean = false, onClick: () -> Unit) {
    val colors = WavrThemeTokens.colors
    Box(
        Modifier.clip(CircleShape)
            .background(if (selected) colors.accent else colors.pillBackground)
            .border(1.dp, if (selected) colors.accent else colors.divider, CircleShape)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            color = if (selected) colors.onAccent else colors.textPrimary, maxLines = 1)
    }
}

@Composable
private fun BtToggle(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val colors = WavrThemeTokens.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
            Text(subtitle, fontSize = 11.sp, color = colors.textSecondary)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

private fun pickFile(save: Boolean, title: String): File? {
    val dialog = java.awt.FileDialog(
        null as java.awt.Frame?, title,
        if (save) java.awt.FileDialog.SAVE else java.awt.FileDialog.LOAD,
    )
    dialog.isVisible = true
    val name = dialog.file ?: return null
    return File(dialog.directory, name)
}

private fun pickFolder(): File? {
    val chooser = javax.swing.JFileChooser()
    chooser.fileSelectionMode = javax.swing.JFileChooser.DIRECTORIES_ONLY
    chooser.dialogTitle = "Choose a music folder"
    return if (chooser.showOpenDialog(null) == javax.swing.JFileChooser.APPROVE_OPTION) chooser.selectedFile else null
}

/** All ByTune-inspired desktop cards, in wavr's Obsidian/champagne theme. */
@Composable
fun ByTuneSettingsCards() {
    val app = ExtrasHost.app ?: return
    val ui by app.ui.collectAsState()
    val playback by app.player.state.collectAsState()
    val colors = WavrThemeTokens.colors
    val x = ui.settings.extras
    var reducedMotion by remember { mutableStateOf(ByTuneStore.reducedMotion) }
    var device by remember { mutableStateOf(ByTuneStore.outputDevice) }
    var folders by remember { mutableStateOf(ByTuneStore.localFolders) }
    var localSongs by remember { mutableStateOf<List<Song>>(emptyList()) }
    var localGroup by remember { mutableStateOf("Songs") }
    var hideClips by remember { mutableStateOf(true) }
    var unmatched by remember { mutableStateOf<List<ImportedTrack>>(emptyList()) }
    var importMsg by remember { mutableStateOf("") }
    var nudge by remember(playback.currentTrack?.videoId) {
        mutableStateOf(playback.currentTrack?.let { ByTuneStore.lyricsNudgeMs(it.videoId) } ?: 0)
    }
    val wrapped = remember { WrappedStats.from(app.playLog.read()) }

    BtCard("Keyboard shortcuts") {
        listOf(
            "Space" to "Play / pause", "← / →" to "Seek 5 seconds (Shift: 15)",
            "↑ / ↓" to "Volume", "S" to "Shuffle", "R" to "Repeat",
            "Q" to "Queue", "L" to "Lyrics panel", "/" to "Search",
            "V" to "Fullscreen visualizer", "M" to "Mini player",
            "Esc" to "Close visualizer / Now Playing",
        ).forEach { (key, desc) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(desc, fontSize = 13.sp, color = colors.textSecondary)
                Text(key, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colors.accent)
            }
        }
        Text("Single keys pause while you type in Search or Settings fields.",
            fontSize = 11.sp, color = colors.textTertiary, modifier = Modifier.padding(top = 6.dp))
    }

    BtCard("Mini player & visualizer") {
        BtToggle("Mini player with lyrics", "Small always-on-top window; fold it to a thin bar. Shows the synced lyric line.",
            x.miniPlayer) { on -> app.updateExtras { it.copy(miniPlayer = on) } }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BtPill("Open fullscreen visualizer") { ByTuneUi.showVisualizer = true }
            BtPill(if (ByTuneUi.miniFolded) "Unfold mini player" else "Fold mini player") {
                ByTuneUi.miniFolded = !ByTuneUi.miniFolded
            }
        }
        BtToggle("Reduced motion", "Calms the visualizer and turns off animated artwork + art transitions.",
            reducedMotion) { on ->
            reducedMotion = on; ByTuneStore.reducedMotion = on
            if (on) { app.setAnimatedArtwork(false); app.setAutomixArtTransition(false) }
        }
    }

    BtCard("Output device") {
        val devices = remember { OutputDevices.names() }
        if (devices.isEmpty()) {
            Text("No Java Sound output devices found on this machine.", fontSize = 12.sp, color = colors.textSecondary)
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BtPill("System default", device.isBlank()) { device = ""; ByTuneStore.outputDevice = "" }
                devices.forEach { name ->
                    BtPill(name, device == name) { device = name; ByTuneStore.outputDevice = name }
                }
            }
        }
        Text("Applies to the FFmpeg engine's Java Sound sink from the next track. The mpv engine follows the Windows default device.",
            fontSize = 11.sp, color = colors.textTertiary, modifier = Modifier.padding(top = 8.dp))
    }

    BtCard("Playback speed (pitch preserved)") {
        Text("${"%.2f".format(x.speed)}×", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = colors.accent)
        Slider(
            value = x.speed, onValueChange = { v -> app.updateExtras { it.copy(speed = (v * 20).toInt() / 20f) } },
            valueRange = 0.5f..2f,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0.75f, 1f, 1.25f, 1.5f, 2f).forEach { sp ->
                BtPill("${sp}×", x.speed == sp) { app.updateExtras { it.copy(speed = sp) } }
            }
        }
    }

    BtCard("Lyrics timing") {
        val track = playback.currentTrack
        Text(
            if (track == null) "Play a song to nudge its lyric timing."
            else "${track.title} — source: ${ui.lyrics.source?.label ?: "not loaded yet"}",
            fontSize = 12.sp, color = colors.textSecondary,
        )
        if (track != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 8.dp)) {
                BtPill("−100 ms") { nudge = (nudge - 100).coerceAtLeast(-10_000); ByTuneStore.setLyricsNudgeMs(track.videoId, nudge) }
                Text("${if (nudge > 0) "+" else ""}$nudge ms", fontSize = 14.sp,
                    fontWeight = FontWeight.Bold, color = colors.accent)
                BtPill("+100 ms") { nudge = (nudge + 100).coerceAtMost(10_000); ByTuneStore.setLyricsNudgeMs(track.videoId, nudge) }
                BtPill("Reset") { nudge = 0; ByTuneStore.setLyricsNudgeMs(track.videoId, 0) }
            }
            Text("Saved per song on this PC; the mini player and visualizer follow it.",
                fontSize = 11.sp, color = colors.textTertiary, modifier = Modifier.padding(top = 6.dp))
        }
    }

    BtCard("Playlist export & import") {
        Text("Export liked songs or any saved playlist as .m3u8 / JSON. Import m3u8, JSON, CSV, " +
            "Apple Music Library.xml, a Spotify/Apple CSV export, or a plain \"Title - Artist\" list. " +
            "Unmatched songs are listed, never silently dropped.",
            fontSize = 12.sp, color = colors.textSecondary)
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BtPill("Export liked (.m3u8)") {
                pickFile(true, "Export liked songs")?.let { f ->
                    f.writeText(PlaylistIO.exportM3u8("Liked songs", ui.likedSongs))
                    app.showToast("Exported ${ui.likedSongs.size} songs to ${f.name}")
                }
            }
            BtPill("Export liked (JSON)") {
                pickFile(true, "Export liked songs")?.let { f ->
                    f.writeText(PlaylistIO.exportJson("Liked songs", ui.likedSongs))
                    app.showToast("Exported ${ui.likedSongs.size} songs to ${f.name}")
                }
            }
            ui.savedPlaylists.take(6).forEach { pl ->
                BtPill("Export ${pl.name} (.m3u8)") {
                    pickFile(true, "Export ${pl.name}")?.let { f ->
                        f.writeText(PlaylistIO.exportM3u8(pl.name, pl.tracks.map { it.toSong() }))
                        app.showToast("Exported ${pl.tracks.size} songs to ${f.name}")
                    }
                }
            }
            BtPill("Import playlist…", selected = true) {
                val f = pickFile(false, "Import playlist") ?: return@BtPill
                app.runBg {
                    val rows = PlaylistIO.parse(f.readText(), f.name)
                    val library = ui.likedSongs + ui.history +
                        ui.savedPlaylists.flatMap { pl -> pl.tracks.map { it.toSong() } }
                    val (matched, missing) = PlaylistIO.matchLocally(rows, library)
                    val resolved = matched.toMutableList()
                    val stillMissing = mutableListOf<ImportedTrack>()
                    // Resolve the rest against YouTube Music, one by one.
                    missing.forEach { row ->
                        val hit = runCatching {
                            com.music.bitchord.data.YtMusicRepository
                                .search("${row.title} ${row.artist}".trim(), SearchFilter.SONGS)
                                .getOrNull()?.firstNotNullOfOrNull { r ->
                                    when (r) {
                                        is SearchResult.TopTrack -> r.song
                                        is SearchResult.Track -> r.song
                                        else -> null
                                    }
                                }
                        }.getOrNull()
                        if (hit != null) resolved += hit else stillMissing += row
                    }
                    unmatched = stillMissing
                    importMsg = "Imported ${resolved.size} of ${rows.size} from ${f.name}" +
                        if (stillMissing.isEmpty()) "." else " — ${stillMissing.size} unmatched below."
                    if (resolved.isNotEmpty()) app.saveSongsAsPlaylist(resolved)
                }
            }
            BtPill("Spotify import") { app.selectTab(WavrTab.SPOTIFY) }
        }
        if (importMsg.isNotBlank()) Text(importMsg, fontSize = 12.sp, color = colors.textPrimary,
            modifier = Modifier.padding(top = 8.dp))
        unmatched.take(30).forEach { row ->
            Text("Unmatched: ${row.title}" + if (row.artist.isNotBlank()) " — ${row.artist}" else "",
                fontSize = 11.sp, color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }

    BtCard("Local folders") {
        folders.forEach { path ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(path, fontSize = 12.sp, color = colors.textPrimary, modifier = Modifier.weight(1f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                BtPill("Remove") {
                    folders = folders - path; ByTuneStore.localFolders = folders
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            BtPill("Add folder…") {
                pickFolder()?.let { dir ->
                    if (dir.absolutePath !in folders) {
                        folders = folders + dir.absolutePath; ByTuneStore.localFolders = folders
                    }
                }
            }
            BtPill("Scan", selected = true) {
                app.runBg { localSongs = LocalLibrary.scan(folders, hideClips) }
            }
            BtPill(if (hideClips) "Clips/voice notes: hidden" else "Clips/voice notes: shown") {
                hideClips = !hideClips
            }
        }
        if (localSongs.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Songs", "Albums", "Artists").forEach { g ->
                    BtPill(g, localGroup == g) { localGroup = g }
                }
                BtPill("Play all") { app.player.playTracks(localSongs, 0) }
                BtPill("Add to library") { app.addLocalSongs(localSongs) }
            }
            Spacer(Modifier.height(8.dp))
            when (localGroup) {
                "Albums" -> LocalLibrary.byAlbum(localSongs).entries.take(20).forEach { (album, songs) ->
                    Row(Modifier.fillMaxWidth().clickable { app.player.playTracks(songs, 0) }.padding(vertical = 4.dp)) {
                        Text(album, fontSize = 13.sp, color = colors.textPrimary, modifier = Modifier.weight(1f), maxLines = 1)
                        Text("${songs.size} songs", fontSize = 11.sp, color = colors.textSecondary)
                    }
                }
                "Artists" -> LocalLibrary.byArtist(localSongs).entries.take(20).forEach { (artist, songs) ->
                    Row(Modifier.fillMaxWidth().clickable { app.player.playTracks(songs, 0) }.padding(vertical = 4.dp)) {
                        Text(artist, fontSize = 13.sp, color = colors.textPrimary, modifier = Modifier.weight(1f), maxLines = 1)
                        Text("${songs.size} songs", fontSize = 11.sp, color = colors.textSecondary)
                    }
                }
                else -> localSongs.take(30).forEachIndexed { i, s ->
                    Row(Modifier.fillMaxWidth().clickable { app.player.playTracks(localSongs, i) }.padding(vertical = 4.dp)) {
                        Text(s.title, fontSize = 13.sp, color = colors.textPrimary, modifier = Modifier.weight(1f), maxLines = 1)
                        Text(s.artist, fontSize = 11.sp, color = colors.textSecondary, maxLines = 1)
                    }
                }
            }
            Text("${localSongs.size} local songs in ${folders.size} folder(s).",
                fontSize = 11.sp, color = colors.textTertiary, modifier = Modifier.padding(top = 6.dp))
        }
    }

    BtCard("Your listening") {
        Text(
            "Streak: ${wrapped.currentStreakDays} day(s) now · longest ${wrapped.longestStreakDays}" +
                (wrapped.topHour?.let { " · you listen most around $it:00" } ?: ""),
            fontSize = 13.sp, color = colors.textPrimary,
        )
        Text("Full story lives in Replay (sidebar). Home learns from what you play and skip on this PC.",
            fontSize = 11.sp, color = colors.textTertiary, modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(10.dp))
        Text("Explore moods", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(vertical = 6.dp)) {
            Explore.moods.forEach { (label, query) ->
                BtPill(label) { app.selectTab(WavrTab.SEARCH); app.submitSearch(query) }
            }
        }
        Text("Explore genres", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(vertical = 6.dp)) {
            Explore.genres.forEach { (label, query) ->
                BtPill(label) { app.selectTab(WavrTab.SEARCH); app.submitSearch(query) }
            }
            ByTuneStore.topArtists(3).forEach { artist ->
                BtPill("More $artist") { app.selectTab(WavrTab.SEARCH); app.submitSearch(artist) }
            }
        }
    }

    BtCard("Rooms (Listen Together)") {
        val room by app.together.state.collectAsState()
        Text(
            if (room.code.isBlank()) "Host or join from the Listen Together tab — rooms now hold up to 10 listeners."
            else "Room ${room.code} · ${room.members.size}/${room.maxMembers} listeners · ${room.status}",
            fontSize = 12.sp, color = colors.textSecondary,
        )
        if (room.code.isNotBlank()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                BtPill("Copy invite code") {
                    runCatching {
                        java.awt.Toolkit.getDefaultToolkit().systemClipboard
                            .setContents(java.awt.datatransfer.StringSelection(room.code), null)
                    }
                    app.showToast("Invite code copied: ${room.code}")
                }
            }
            BtToggle("Host-only control", "Only the host can play, pause and seek for the room.",
                room.hostOnlyControl) { on -> app.together.setHostOnlyControl(on) }
        }
    }
}

/** Mini player with the synced lyric line; folds to a thin bar. */
@Composable
fun ByTuneMiniPlayer() {
    val app = ExtrasHost.app ?: return
    val playback by app.player.state.collectAsState()
    val colors = WavrThemeTokens.colors
    var lyric by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(playback.currentTrack?.videoId) {
        while (true) { lyric = currentLyricLine(app); delay(400) }
    }
    val track = playback.currentTrack
    if (ByTuneUi.miniFolded) {
        Row(
            Modifier.fillMaxSize().background(colors.background).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BtPill(if (playback.isPlaying) "Pause" else "Play", selected = true) { app.player.togglePlayPause() }
            Text(lyric ?: track?.title ?: "Nothing playing", fontSize = 12.sp, color = colors.accent,
                modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BtPill("Unfold") { ByTuneUi.miniFolded = false }
        }
        return
    }
    Column(Modifier.fillMaxSize().background(colors.background).padding(14.dp),
        verticalArrangement = Arrangement.Center) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            WavrArtwork(url = track?.thumbnailUrl, title = track?.title ?: "",
                modifier = Modifier.size(52.dp), shape = RoundedCornerShape(10.dp))
            Column(Modifier.weight(1f)) {
                Text(track?.title ?: "Nothing playing", fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track?.artist ?: "", fontSize = 12.sp, color = colors.textSecondary, maxLines = 1)
            }
            BtPill("Fold") { ByTuneUi.miniFolded = true }
        }
        Text(lyric ?: "♪", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = colors.accent,
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(vertical = 8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BtPill("Prev") { app.player.previous() }
            BtPill(if (playback.isPlaying) "Pause" else "Play", selected = true) { app.player.togglePlayPause() }
            BtPill("Next") { app.player.next() }
        }
    }
}

/** Fullscreen visualizer: big art, live bars, synced lyrics. Esc / V closes. */
@Composable
fun ByTuneVisualizer() {
    val app = ExtrasHost.app ?: return
    val playback by app.player.state.collectAsState()
    val ui by app.ui.collectAsState()
    val colors = WavrThemeTokens.colors
    var tick by remember { mutableStateOf(0L) }
    var lyric by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        while (true) {
            lyric = currentLyricLine(app)
            if (!ByTuneStore.reducedMotion && app.player.state.value.isPlaying) tick++
            delay(50)
        }
    }
    val track = playback.currentTrack
    Box(Modifier.fillMaxSize().background(Color(0xFF09090B))) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(36.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            WavrArtwork(url = track?.thumbnailUrl, title = track?.title ?: "",
                modifier = Modifier.size(320.dp), shape = RoundedCornerShape(24.dp))
            Spacer(Modifier.height(20.dp))
            Text(track?.title ?: "Nothing playing", fontSize = 28.sp, fontWeight = FontWeight.Bold,
                color = Color(0xFFF6F3EC), textAlign = TextAlign.Center, maxLines = 2)
            Text(track?.artist ?: "", fontSize = 16.sp, color = Color(0xFFD8C3A5), textAlign = TextAlign.Center)
            Spacer(Modifier.height(18.dp))
            Canvas(Modifier.fillMaxWidth().height(90.dp)) {
                val bars = 48
                val slot = size.width / bars
                for (i in 0 until bars) {
                    val phase = tick * 0.18 + i * 0.55
                    val amp = if (playback.isPlaying && !ByTuneStore.reducedMotion)
                        (0.25 + 0.75 * kotlin.math.abs(sin(phase) * sin(phase * 0.37 + i))).toFloat()
                    else 0.18f
                    val h = size.height * amp
                    drawLine(
                        color = Color(0xFFD8C3A5),
                        start = Offset(slot * i + slot / 2, size.height / 2 - h / 2),
                        end = Offset(slot * i + slot / 2, size.height / 2 + h / 2),
                        strokeWidth = slot * 0.45f,
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(lyric ?: "", fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
                color = Color(0xFFF6F3EC), textAlign = TextAlign.Center, maxLines = 3)
            if (ui.lyrics.source != null) {
                Text("Lyrics: ${ui.lyrics.source?.label}", fontSize = 11.sp, color = Color(0xFF9B7E52),
                    modifier = Modifier.padding(top = 8.dp))
            }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BtPill("Prev") { app.player.previous() }
                BtPill(if (playback.isPlaying) "Pause" else "Play", selected = true) { app.player.togglePlayPause() }
                BtPill("Next") { app.player.next() }
                BtPill("Close (Esc)") { ByTuneUi.showVisualizer = false }
            }
        }
    }
}

/**
 * Home shelf that learns: full plays lift an artist, early skips sink them.
 * Also the Explore entry (moods/genres) on Home.
 */
@Composable
fun ByTuneHomeShelf() {
    val app = ExtrasHost.app ?: return
    val ui by app.ui.collectAsState()
    val playback by app.player.state.collectAsState()
    val colors = WavrThemeTokens.colors

    // Watch track changes: leaving before 30s / half the song is a skip.
    var lastId by remember { mutableStateOf<String?>(null) }
    var lastSong by remember { mutableStateOf<Song?>(null) }
    var lastPos by remember { mutableStateOf(0L) }
    var lastDur by remember { mutableStateOf(0L) }
    LaunchedEffect(playback.currentTrack?.videoId) {
        val prev = lastSong
        if (prev != null && prev.videoId != playback.currentTrack?.videoId && prev.videoId.isNotBlank()) {
            val heardEnough = lastPos > 30_000 || (lastDur > 0 && lastPos > lastDur / 2)
            ByTuneStore.recordTaste(if (heardEnough) "play" else "skip", prev)
        }
        lastSong = playback.currentTrack
        lastId = playback.currentTrack?.videoId
    }
    LaunchedEffect(playback.positionMs) {
        lastPos = playback.positionMs; lastDur = playback.durationMs
    }

    val scores = remember(ui.history, playback.currentTrack?.videoId) { ByTuneStore.tasteScores() }
    val picks = remember(ui.history, ui.likedSongs, scores) {
        (ui.history + ui.likedSongs).distinctBy { it.videoId }
            .filter { (scores[it.artist.lowercase()] ?: 0) >= 0 }
            .sortedByDescending { scores[it.artist.lowercase()] ?: 0 }
            .take(10)
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 8.dp)) {
        Text("FOR YOU", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = colors.accent)
        Text(if (picks.isEmpty()) "Explore" else "Because you listened",
            fontSize = 20.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
        if (picks.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            picks.take(5).forEachIndexed { i, s ->
                Row(Modifier.fillMaxWidth().clickable { app.player.playTracks(picks, i) }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    WavrArtwork(url = s.thumbnailUrl, title = s.title,
                        modifier = Modifier.size(40.dp), shape = RoundedCornerShape(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.title, fontSize = 13.sp, color = colors.textPrimary, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                        Text(s.artist, fontSize = 11.sp, color = colors.textSecondary, maxLines = 1)
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Explore.moods.take(4).forEach { (label, query) ->
                BtPill(label) { app.selectTab(WavrTab.SEARCH); app.submitSearch(query) }
            }
            Explore.genres.take(4).forEach { (label, query) ->
                BtPill(label) { app.selectTab(WavrTab.SEARCH); app.submitSearch(query) }
            }
        }
    }
}
