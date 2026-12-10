package com.music.wavr.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.data.model.Song
import com.music.wavr.desktop.services.AudioInfo
import com.music.wavr.desktop.services.AudioProbe
import com.music.wavr.desktop.services.DesktopMissing
import com.music.wavr.desktop.services.LibraryCheck
import com.music.wavr.desktop.services.LibraryReport
import com.music.wavr.desktop.services.Lrc
import com.music.wavr.desktop.services.LrcLine
import com.music.wavr.desktop.services.LsStore
import com.music.wavr.desktop.services.PerSongEq
import com.music.wavr.desktop.services.QueuePriority
import com.music.wavr.desktop.services.SmartCondition
import com.music.wavr.desktop.services.SmartField
import com.music.wavr.desktop.services.SmartPlaylists
import com.music.wavr.desktop.services.SmartRule
import com.music.wavr.desktop.services.WrappedGenre
import com.music.wavr.desktop.state.WavrAppState
import com.music.wavr.desktop.theme.WavrFonts
import com.music.wavr.desktop.theme.WavrThemeTokens
import java.io.File

/**
 * Looper + Songsta desktop cards, in wavr's Obsidian/champagne theme.
 * Additive Settings cards only: no existing screen, bar or behaviour is
 * redesigned, and every default matches how the app already behaves.
 */

/** Track-change hook (wired in the shell): per-song EQ auto-apply/restore. */
object LooperSongstaHooks {
    private var savedGlobal: Triple<String, List<Float>, Boolean>? = null
    private var overrideActive = false
    private var lastVideoId: String? = null

    @Synchronized
    fun onTrackChanged(app: WavrAppState) {
        val track = app.player.state.value.currentTrack ?: return
        if (track.videoId == lastVideoId) return
        lastVideoId = track.videoId
        val assignments = LsStore.perSongEq()
        if (assignments.isEmpty() && !overrideActive) return // untouched default
        val extras = app.ui.value.settings.extras
        if (!overrideActive && assignments.containsKey(track.videoId)) {
            savedGlobal = Triple(extras.eqPreset ?: "", extras.eqGains, extras.eqEnabled)
        }
        when (val decision = PerSongEq.decide(track.videoId, assignments, savedGlobal, overrideActive)) {
            is PerSongEq.Decision.Apply -> {
                app.updateExtras {
                    it.copy(eqEnabled = true, eqPreset = decision.preset, eqGains = decision.gains)
                }
                app.applyAudioFx()
                overrideActive = true
            }
            is PerSongEq.Decision.Restore -> {
                app.updateExtras {
                    it.copy(eqEnabled = decision.enabled, eqPreset = decision.preset, eqGains = decision.gains)
                }
                app.applyAudioFx()
                overrideActive = false
                savedGlobal = null
            }
            PerSongEq.Decision.None -> Unit
        }
    }
}

@Composable
private fun LsCard(title: String, content: @Composable () -> Unit) {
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
private fun LsPill(text: String, selected: Boolean = false, onClick: () -> Unit) {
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
private fun LsToggle(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val colors = WavrThemeTokens.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
            Text(subtitle, fontSize = 11.sp, color = colors.textSecondary)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun LsField(value: String, placeholder: String, onChange: (String) -> Unit) {
    val colors = WavrThemeTokens.colors
    Box(
        Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(12.dp))
            .background(colors.surfaceElevated)
            .border(1.dp, colors.divider, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) Text(placeholder, fontSize = 12.sp, color = colors.textTertiary)
        BasicTextField(
            value = value, onValueChange = onChange, singleLine = true,
            textStyle = TextStyle(fontFamily = WavrFonts.sans, fontSize = 12.sp, color = colors.textPrimary),
            cursorBrush = SolidColor(colors.accent),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun LsRow(label: String, value: String) {
    val colors = WavrThemeTokens.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, fontSize = 11.5.sp, color = colors.textTertiary, modifier = Modifier.widthIn(min = 86.dp))
        Text(value, fontSize = 11.5.sp, color = colors.textSecondary, modifier = Modifier.weight(1f))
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

@Composable
fun LooperSongstaSettingsCards() {
    val app = ExtrasHost.app ?: return
    val ui by app.ui.collectAsState()
    val playback by app.player.state.collectAsState()
    val colors = WavrThemeTokens.colors
    val track = playback.currentTrack

    // ---------------------------------------------------------- audio info
    var probed by remember { mutableStateOf<AudioInfo?>(null) }
    var probedName by remember { mutableStateOf("") }
    LsCard("Audio info") {
        if (track == null) {
            Text("Play a song to see its codec, bitrate and sample rate.",
                fontSize = 12.sp, color = colors.textSecondary)
        } else {
            Text("${track.title} — ${track.artist}", fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold, color = colors.textPrimary, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            val local = track.localPath?.let { File(it) }?.takeIf { it.isFile }
            val info = remember(track.videoId, track.localPath) {
                if (local != null) {
                    AudioProbe.probeFile(local, playback.durationMs.takeIf { it > 0 })
                } else {
                    val cap = ui.settings.audioQualityKbps
                    AudioInfo(
                        codec = if (track.isVideo) "Stream (music video)" else "Stream",
                        bitrateKbps = cap.takeIf { it != Int.MAX_VALUE },
                        source = if (cap == Int.MAX_VALUE) {
                            "streamed track — the player does not expose codec/sample rate; quality is set to Best Available"
                        } else {
                            "streamed track — bitrate is your quality cap; codec/sample rate are not exposed by the player"
                        },
                    )
                }
            }
            info.lines().forEach { (label, value) -> LsRow(label, value) }
            track.durationText?.let { LsRow("Duration", it) }
        }
        Spacer(Modifier.height(10.dp))
        LsPill("Probe a local audio file…") {
            pickFile(false, "Choose an audio file")?.let { f ->
                probed = AudioProbe.probeFile(f)
                probedName = f.name
            }
        }
        probed?.let { info ->
            Spacer(Modifier.height(8.dp))
            Text(probedName, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
            info.lines().forEach { (label, value) -> LsRow(label, value) }
        }
    }

    // ---------------------------------------------------------- lyrics tools
    var lyricQuery by remember { mutableStateOf("") }
    var lrcLines by remember { mutableStateOf<List<LrcLine>>(emptyList()) }
    var lrcName by remember { mutableStateOf("") }
    LsCard("Lyrics search & .lrc file") {
        Text(
            "Search inside the current song's synced lyrics, or load your own .lrc file. " +
                "Tap a line to jump there. A loaded .lrc stays in this card — the lyrics panel is untouched.",
            fontSize = 12.sp, color = colors.textSecondary,
        )
        Spacer(Modifier.height(10.dp))
        LsField(lyricQuery, "Search a lyric line…") { lyricQuery = it }
        val currentLines = remember(ui.lyrics.trackId, ui.lyrics.lines) {
            ui.lyrics.lines.map { LrcLine(it.timeMs, it.text) }
        }
        val hits = remember(currentLines, lyricQuery) { Lrc.search(currentLines, lyricQuery) }
        if (lyricQuery.isNotBlank()) {
            Text(
                if (currentLines.isEmpty()) "No synced lyrics loaded for this song yet."
                else "${hits.size} matching line(s)" +
                    (ui.lyrics.source?.label?.let { " · source: $it" } ?: ""),
                fontSize = 11.sp, color = colors.textTertiary,
                modifier = Modifier.padding(vertical = 6.dp),
            )
            hits.take(12).forEach { line ->
                Row(
                    Modifier.fillMaxWidth().clickable { app.player.seekTo(line.timeMs) }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(Lrc.formatTime(line.timeMs), fontSize = 12.sp,
                        fontWeight = FontWeight.Bold, color = colors.accent)
                    Text(line.text, fontSize = 12.sp, color = colors.textPrimary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LsPill("Load .lrc file…", selected = true) {
                pickFile(false, "Choose an .lrc file")?.let { f ->
                    val text = runCatching { f.readText() }.getOrDefault("")
                    lrcLines = Lrc.parse(text)
                    lrcName = f.name
                    if (lrcLines.isEmpty()) app.showToast("No timed lines found in ${f.name}")
                    else app.showToast("Loaded ${lrcLines.size} lyric lines from ${f.name}")
                }
            }
            if (lrcLines.isNotEmpty() && track != null) {
                LsPill("Save for this song") {
                    val text = lrcLines.joinToString("\n") {
                        "[${Lrc.formatTime(it.timeMs)}.${(it.timeMs % 1000) / 10}]${it.text}"
                    }
                    LsStore.saveLrcOverride(track.videoId, text)
                    app.showToast("Saved .lrc for '${track.title}' on this PC")
                }
            }
            val hasSavedLrc = remember(track?.videoId) {
                track?.let { LsStore.loadLrcOverride(it.videoId) } != null
            }
            if (track != null && hasSavedLrc) {
                LsPill("Open saved .lrc") {
                    lrcLines = Lrc.parse(LsStore.loadLrcOverride(track.videoId).orEmpty())
                    lrcName = "saved for ${track.title}"
                }
            }
        }
        if (lrcLines.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text("$lrcName · ${lrcLines.size} lines — tap to seek",
                fontSize = 11.sp, color = colors.textTertiary)
            val pos = playback.positionMs
            val activeIdx = lrcLines.indexOfLast { it.timeMs <= pos }
            val window = lrcLines.withIndex().filter { it.index in (activeIdx - 2)..(activeIdx + 6) }
            window.forEach { (idx, line) ->
                Row(
                    Modifier.fillMaxWidth().clickable { app.player.seekTo(line.timeMs) }
                        .padding(vertical = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(Lrc.formatTime(line.timeMs), fontSize = 11.sp, color = colors.textTertiary)
                    Text(
                        line.text, fontSize = 12.sp,
                        fontWeight = if (idx == activeIdx) FontWeight.Bold else FontWeight.Normal,
                        color = if (idx == activeIdx) colors.accent else colors.textPrimary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }

    // ---------------------------------------------------------- wrapped genre + busiest day
    val wrapped = remember { WrappedGenre.from(app.playLog.read()) }
    LsCard("Wrapped: genre & busiest day") {
        if (wrapped.plays == 0) {
            Text("Play some songs on this PC and your genre mix and busiest day will show here.",
                fontSize = 12.sp, color = colors.textSecondary)
        } else {
            wrapped.topGenres.forEach { (genre, count) ->
                LsRow(genre, "$count plays (${count * 100 / wrapped.plays}%)")
            }
            wrapped.busiestDayLabel?.let {
                LsRow("Busiest day", "$it — ${wrapped.busiestDayPlays} plays")
            }
            wrapped.busiestWeekday?.let {
                LsRow("Busiest weekday", "$it — ${wrapped.busiestWeekdayPlays} plays")
            }
            Text(
                "Genre is estimated from song/artist names — the play log has no genre field. " +
                    "Busiest day is counted from your real play log on this PC.",
                fontSize = 11.sp, color = colors.textTertiary, modifier = Modifier.padding(top = 6.dp),
            )
        }
    }

    // ---------------------------------------------------------- per-song EQ
    var eqAssignments by remember { mutableStateOf(LsStore.perSongEq()) }
    LsCard("Per-song EQ preset") {
        if (track == null) {
            Text("Play a song, then give it its own EQ preset. It applies automatically " +
                "whenever that song plays; other songs keep your normal EQ.",
                fontSize = 12.sp, color = colors.textSecondary)
        } else {
            val current = eqAssignments[track.videoId]
            Text(
                "${track.title} — ${current?.let { "preset: $it" } ?: "no per-song preset (uses your normal EQ)"}",
                fontSize = 12.sp, color = colors.textSecondary,
            )
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PerSongEq.presets.keys.forEach { preset ->
                    LsPill(preset, selected = current == preset) {
                        LsStore.setPerSongEq(track.videoId, preset)
                        eqAssignments = LsStore.perSongEq()
                        val gains = PerSongEq.presets[preset].orEmpty()
                        app.updateExtras { it.copy(eqEnabled = true, eqPreset = preset, eqGains = gains) }
                        app.applyAudioFx()
                        app.showToast("'$preset' EQ saved for '${track.title}'")
                    }
                }
                if (current != null) {
                    LsPill("Remove preset") {
                        LsStore.setPerSongEq(track.videoId, null)
                        eqAssignments = LsStore.perSongEq()
                        app.showToast("Per-song EQ removed for '${track.title}'")
                    }
                }
            }
            Text("${eqAssignments.size} song(s) have their own EQ preset on this PC.",
                fontSize = 11.sp, color = colors.textTertiary, modifier = Modifier.padding(top = 8.dp))
        }
    }

    // ---------------------------------------------------------- block / mute song
    var songBlocked by remember(track?.videoId) {
        mutableStateOf(track?.let { DesktopMissing.isBlocked(it) } ?: false)
    }
    var artistBlocked by remember(track?.videoId) {
        mutableStateOf(track?.let { DesktopMissing.isArtistBlocked(it) } ?: false)
    }
    LsCard("Block / mute a song") {
        if (track == null) {
            Text("Play a song to block it or its artist. Blocked songs are skipped automatically, everywhere.",
                fontSize = 12.sp, color = colors.textSecondary)
        } else {
            Text("${track.title} — ${track.artist}", fontSize = 12.sp, color = colors.textSecondary,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LsPill(if (songBlocked) "Unblock song" else "Block song", selected = songBlocked) {
                    DesktopMissing.toggleBlockSong(app, track)
                    songBlocked = DesktopMissing.isBlocked(track)
                }
                LsPill(if (artistBlocked) "Unblock artist" else "Block artist", selected = artistBlocked) {
                    DesktopMissing.toggleBlockArtist(app, track)
                    artistBlocked = DesktopMissing.isArtistBlocked(track)
                    songBlocked = DesktopMissing.isBlocked(track)
                }
            }
            Text("Same blocklist as the track menu — nothing new to learn, and unblocking is one tap.",
                fontSize = 11.sp, color = colors.textTertiary, modifier = Modifier.padding(top = 8.dp))
        }
    }

    // ---------------------------------------------------------- smart playlists
    var smartArtist by remember { mutableStateOf("") }
    var smartTitle by remember { mutableStateOf("") }
    var smartPreview by remember { mutableStateOf<List<Song>>(emptyList()) }
    var smartName by remember { mutableStateOf("") }
    LsCard("Smart playlists") {
        Text(
            "Rules over your own library (liked, history and saved playlists). " +
                "Preview first, then save as a normal playlist — your library itself is not changed.",
            fontSize = 12.sp, color = colors.textSecondary,
        )
        Spacer(Modifier.height(10.dp))
        LsField(smartArtist, "Artist contains… (optional)") { smartArtist = it }
        Spacer(Modifier.height(8.dp))
        LsField(smartTitle, "Title contains… (optional)") { smartTitle = it }
        Spacer(Modifier.height(10.dp))

        fun libraryPool(): List<Song> =
            ui.likedSongs + ui.history + ui.savedPlaylists.flatMap { pl -> pl.tracks.map { it.toSong() } }
        fun preview(rule: SmartRule) {
            val entries = app.playLog.read()
            val counts = entries.groupingBy { it.videoId }.eachCount()
            val recent = entries.sortedByDescending { it.at }.take(100).map { it.videoId }.toSet()
            smartPreview = SmartPlaylists.evaluate(
                libraryPool(), rule, counts,
                likedIds = ui.likedSongs.map { it.videoId }.toSet(),
                recentIds = recent,
            )
            smartName = rule.name
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SmartPlaylists.presets.forEach { rule ->
                LsPill(rule.name, selected = smartName == rule.name) { preview(rule) }
            }
            if (smartArtist.isNotBlank() || smartTitle.isNotBlank()) {
                LsPill("My rule", selected = smartName == "My rule") {
                    val conditions = buildList {
                        if (smartArtist.isNotBlank()) add(SmartCondition(SmartField.ARTIST, smartArtist.trim()))
                        if (smartTitle.isNotBlank()) add(SmartCondition(SmartField.TITLE, smartTitle.trim()))
                    }
                    preview(SmartRule("My rule", conditions))
                }
            }
        }
        if (smartName.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text("$smartName — ${smartPreview.size} song(s) match",
                fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
            smartPreview.take(8).forEach { song ->
                Text("${song.title} — ${song.artist}", fontSize = 11.sp, color = colors.textSecondary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(vertical = 2.dp))
            }
            if (smartPreview.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LsPill("Play", selected = true) { app.player.playTracks(smartPreview, 0) }
                    LsPill("Save as playlist") { app.saveSongsAsPlaylist(smartPreview) }
                }
            }
        }
    }

    // ---------------------------------------------------------- privacy
    var onlineLyrics by remember { mutableStateOf(LsStore.privacyOnlineLyrics) }
    var animatedArt by remember { mutableStateOf(LsStore.privacyAnimatedArtwork) }
    var listenTogether by remember { mutableStateOf(LsStore.privacyListenTogether) }
    var externalResolve by remember { mutableStateOf(LsStore.privacyExternalResolve) }
    LsCard("Privacy — external services") {
        Text("Everything is ON by default, exactly as wavr behaves today. Turn a service off only if you want to.",
            fontSize = 12.sp, color = colors.textSecondary)
        LsToggle("Online lyrics", "Fetch synced lyrics from lyrics services. Off = no lyrics requests; .lrc files still work.",
            onlineLyrics) { on -> onlineLyrics = on; LsStore.privacyOnlineLyrics = on }
        LsToggle("Animated artwork", "Canvas/animated art from online sources. Off also calms art transitions.",
            animatedArt) { on ->
            animatedArt = on; LsStore.privacyAnimatedArtwork = on
            app.setAnimatedArtwork(on)
            if (!on) app.setAutomixArtTransition(false)
        }
        LsToggle("Listen Together relay", "Rooms connect to the relay server only when you host or join. Off hides nothing else.",
            listenTogether) { on ->
            listenTogether = on; LsStore.privacyListenTogether = on
            app.updateExtras { it.copy(togetherEnabled = on) }
        }
        LsToggle("Online resolve in extras", "Allow these extra tools to look songs up online. Off keeps them library-only.",
            externalResolve) { on -> externalResolve = on; LsStore.privacyExternalResolve = on }
    }

    // ---------------------------------------------------------- library check
    var report by remember { mutableStateOf<LibraryReport?>(null) }
    LsCard("Library check") {
        Text("Duplicates, missing details and local files that moved — a report only. Nothing is deleted or changed.",
            fontSize = 12.sp, color = colors.textSecondary)
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LsPill("Run check", selected = true) {
                val songs = ui.likedSongs + ui.history +
                    ui.savedPlaylists.flatMap { pl -> pl.tracks.map { it.toSong() } } +
                    ui.savedAlbums.flatMap { album -> album.tracks.map { it.toSong() } }
                report = LibraryCheck.analyze(songs)
            }
            report?.let { r ->
                LsPill("Export report (.txt)") {
                    pickFile(true, "Save library report")?.let { f ->
                        f.writeText(r.render())
                        app.showToast("Library report saved to ${f.name}")
                    }
                }
            }
        }
        report?.let { r ->
            Spacer(Modifier.height(8.dp))
            Text(r.summary(), fontSize = 12.sp, color = colors.textPrimary)
            r.duplicateTitleArtist.take(6).forEach { (key, count) ->
                Text("Repeat: $key × $count", fontSize = 11.sp, color = colors.textSecondary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            r.missingLocalFiles.take(6).forEach { path ->
                Text("Missing file: $path", fontSize = 11.sp, color = colors.textSecondary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }

    // ---------------------------------------------------------- queue priority
    var priorityOn by remember { mutableStateOf(LsStore.queuePriorityEnabled) }
    var priorityIds by remember { mutableStateOf(LsStore.priorityIds()) }
    LsCard("Queue: manual priority") {
        LsToggle(
            "Manual picks first",
            "Off by default — the queue behaves exactly as today. On: songs you mark here " +
                "play before radio/autoplay additions, in the order you marked them.",
            priorityOn,
        ) { on -> priorityOn = on; LsStore.queuePriorityEnabled = on }
        if (priorityOn) {
            val upcoming = playback.queue.drop(playback.queueIndex + 1)
            Text(
                if (upcoming.isEmpty()) "Queue is empty after this song."
                else "Up next: " + upcoming.take(5).joinToString(" · ") { it.title },
                fontSize = 11.sp, color = colors.textSecondary, maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
            Text("Mark from liked / history:", fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
            (ui.likedSongs + ui.history).distinctBy { it.videoId }.take(8).forEach { song ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("${song.title} — ${song.artist}", fontSize = 12.sp, color = colors.textPrimary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    LsPill(if (song.videoId in priorityIds) "Priority ✓" else "Priority",
                        selected = song.videoId in priorityIds) {
                        if (song.videoId in priorityIds) {
                            priorityIds = priorityIds - song.videoId
                            LsStore.setPriorityIds(priorityIds)
                        } else {
                            // Insert at the end of the existing priority block.
                            val before = playback.queue.map { it.videoId }
                            val target = QueuePriority.insertIndex(before, playback.queueIndex, priorityIds)
                            app.player.playNext(song) // lands at queueIndex + 1
                            val after = app.player.state.value
                            val from = after.queueIndex + 1
                            if (target > from && target <= after.queue.lastIndex) {
                                app.player.moveInQueue(from, target)
                            }
                            priorityIds = priorityIds + song.videoId
                            LsStore.setPriorityIds(priorityIds)
                            app.showToast("Priority: '${song.title}' plays before radio picks")
                        }
                    }
                }
            }
            if (priorityIds.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LsPill("Re-assert priority order") {
                        val ids = playback.queue.map { it.videoId }
                        val wanted = QueuePriority.upcomingOrder(ids, playback.queueIndex, priorityIds)
                        // Bubble each wanted song into place with the player's own move.
                        wanted.forEachIndexed { offset, id ->
                            val current = app.player.state.value
                            val from = current.queue.indexOfFirst { it.videoId == id }
                            val to = current.queueIndex + 1 + offset
                            if (from > to && to in current.queue.indices) {
                                app.player.moveInQueue(from, to)
                            }
                        }
                        app.showToast("Priority songs moved to the front of the queue")
                    }
                    LsPill("Clear priority marks") {
                        priorityIds = emptyList(); LsStore.setPriorityIds(emptyList())
                    }
                }
            }
        }
    }
}
