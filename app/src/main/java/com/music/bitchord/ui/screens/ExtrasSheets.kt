package com.music.bitchord.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.LocalMediaRepository
import com.music.bitchord.data.OfflinePlaylists
import com.music.bitchord.data.extras.LibraryReport
import com.music.bitchord.data.extras.SmartCandidate
import com.music.bitchord.data.extras.SmartPlaylists
import com.music.bitchord.data.extras.SmartRule
import com.music.bitchord.data.extras.checkLibrary
import com.music.bitchord.data.extras.evaluateSmartRule
import com.music.bitchord.data.lyrics.LyricsSource
import com.music.bitchord.data.model.PlaybackSourceType
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.stats.ArtistFacts
import com.music.bitchord.data.stats.ListeningStats
import com.music.bitchord.data.stats.ReplayPeriod
import com.music.bitchord.playback.QueueSource
import com.music.bitchord.playback.playBoundedContext
import com.music.bitchord.playback.rememberMediaController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val ExtrasObsidian = Color(0xFF09090B)
private val ExtrasChampagne = Color(0xFFD8C3A5)

@Composable
private fun ExtrasDialog(title: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ExtrasObsidian,
        title = { Text(title, color = ExtrasChampagne, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState()),
            ) { content() }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done", color = ExtrasChampagne) }
        },
    )
}

@Composable
private fun ExtrasNote(text: String) {
    Text(text, color = Color.White.copy(alpha = 0.65f), fontSize = 13.sp)
    Spacer(Modifier.height(10.dp))
}

@Composable
private fun ExtrasToggle(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable { onCheckedChange(!checked) }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 15.sp)
            Text(subtitle, color = Color.White.copy(alpha = 0.55f), fontSize = 12.sp)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/**
 * Privacy controls (Songsta-style): one place that says which outside
 * services Wavr may talk to. Every switch is an existing setting — this
 * screen only gathers them, so turning one here is the same as turning
 * it where it always lived, and the defaults are untouched.
 */
@Composable
fun PrivacyControlsSheet(onDismiss: () -> Unit) {
    val lyricsSources by AppSettings.lyricsSources.collectAsStateWithLifecycle()
    val syncedLyrics by AppSettings.syncedLyrics.collectAsStateWithLifecycle()
    val animatedCanvas by AppSettings.animatedCanvas.collectAsStateWithLifecycle()
    val disableSpotifyCanvas by AppSettings.disableSpotifyCanvas.collectAsStateWithLifecycle()
    val replayGenres by AppSettings.replayGenres.collectAsStateWithLifecycle()
    val scrobbling by AppSettings.lastfmScrobbleEnabled.collectAsStateWithLifecycle()

    ExtrasDialog("Privacy controls", onDismiss) {
        ExtrasNote("Which outside services Wavr may contact. Off means not contacted at all.")
        ExtrasToggle(
            title = "Lyrics services",
            subtitle = if (lyricsSources.isEmpty()) {
                "Off — no lyrics provider is contacted"
            } else {
                "${lyricsSources.size} providers allowed"
            },
            checked = lyricsSources.isNotEmpty(),
        ) { on ->
            AppSettings.setLyricsSources(
                if (on) LyricsSource.offered.toSet() else emptySet(),
            )
        }
        ExtrasToggle(
            title = "Synced lyrics",
            subtitle = "Word-by-word lyrics in the player",
            checked = syncedLyrics,
            onCheckedChange = AppSettings::setSyncedLyrics,
        )
        ExtrasToggle(
            title = "Animated covers",
            subtitle = "Canvas clips fetched for the playing song",
            checked = animatedCanvas,
            onCheckedChange = AppSettings::setAnimatedCanvas,
        )
        ExtrasToggle(
            title = "Spotify canvas",
            subtitle = "Spotify's animated covers specifically",
            checked = !disableSpotifyCanvas,
        ) { on -> AppSettings.setDisableSpotifyCanvas(!on) }
        ExtrasToggle(
            title = "Genre lookups",
            subtitle = "Artist genres for Replay, looked up by name",
            checked = replayGenres,
            onCheckedChange = AppSettings::setReplayGenres,
        )
        ExtrasToggle(
            title = "Scrobbling",
            subtitle = "Send plays to Last.fm (needs your account connected)",
            checked = scrobbling,
            onCheckedChange = AppSettings::setLastfmScrobbleEnabled,
        )
    }
}

/** Smart playlists: rules over the listening record, evaluated live. */
@Composable
fun SmartPlaylistsSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val controller = rememberMediaController()
    LaunchedEffect(Unit) { SmartPlaylists.init(context) }
    val rules by SmartPlaylists.rules.collectAsStateWithLifecycle()
    var candidates by remember { mutableStateOf<List<SmartCandidate>?>(null) }
    var status by remember { mutableStateOf<String?>(null) }

    var name by remember { mutableStateOf("") }
    var artist by remember { mutableStateOf("") }
    var genre by remember { mutableStateOf("") }
    var minPlays by remember { mutableStateOf("") }
    var likedOnly by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        candidates = withContext(Dispatchers.IO) {
            val summary = runCatching { ListeningStats.summary(ReplayPeriod.ALL_TIME) }
                .getOrNull()
            val likedKeys = OfflinePlaylists.playlists.value
                .firstOrNull { it.isLiked }?.songs
                ?.mapNotNull { it.localUri }?.toSet() ?: emptySet()
            summary?.songs?.map { ranked ->
                SmartCandidate(
                    song = ranked.song,
                    plays = ranked.plays,
                    liked = ranked.song.localUri?.let { it in likedKeys } == true,
                    genres = ArtistFacts.genresFor(ranked.song.artist),
                )
            } ?: emptyList()
        }
    }

    ExtrasDialog("Smart playlists", onDismiss) {
        ExtrasNote(
            "Rules over what you've played — artist, genre, play count, liked. " +
                "The list is worked out fresh every time, so it stays current on its own.",
        )
        if (candidates == null) {
            ExtrasNote("Reading your listening record…")
        } else if (candidates!!.isEmpty()) {
            ExtrasNote("Nothing recorded yet — play some songs first.")
        }
        rules.forEach { rule ->
            val songs = candidates?.let { evaluateSmartRule(rule, it) } ?: emptyList()
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.06f))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(rule.name, color = Color.White, fontWeight = FontWeight.SemiBold)
                    Text(
                        "${rule.describe()} · ${songs.size} songs",
                        color = Color.White.copy(alpha = 0.55f),
                        fontSize = 12.sp,
                    )
                }
                TextButton(
                    enabled = songs.isNotEmpty() && controller != null,
                    onClick = {
                        val c = controller ?: return@TextButton
                        scope.launch {
                            runCatching {
                                c.playBoundedContext(
                                    songs = songs,
                                    startIndex = 0,
                                    source = QueueSource(
                                        title = rule.name,
                                        type = PlaybackSourceType.QUEUE,
                                    ),
                                    continuationToken = null,
                                    shuffle = false,
                                )
                            }.onSuccess { status = "Playing ${rule.name}" }
                                .onFailure { status = "Couldn't start playback" }
                        }
                    },
                ) { Text("Play", color = ExtrasChampagne) }
                TextButton(onClick = { SmartPlaylists.delete(rule.id) }) {
                    Text("Delete", color = Color.White.copy(alpha = 0.6f))
                }
            }
        }
        status?.let { ExtrasNote(it) }
        Spacer(Modifier.height(8.dp))
        Text("New smart playlist", color = ExtrasChampagne, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = name, onValueChange = { name = it },
            label = { Text("Name") }, modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = artist, onValueChange = { artist = it },
            label = { Text("Artist contains (optional)") },
            modifier = Modifier.fillMaxWidth(), singleLine = true,
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = genre, onValueChange = { genre = it },
            label = { Text("Genre contains (optional)") },
            modifier = Modifier.fillMaxWidth(), singleLine = true,
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = minPlays, onValueChange = { minPlays = it.filter(Char::isDigit) },
            label = { Text("Played at least (times, optional)") },
            modifier = Modifier.fillMaxWidth(), singleLine = true,
        )
        ExtrasToggle(
            title = "Liked only",
            subtitle = "Only songs in your Liked playlist",
            checked = likedOnly,
        ) { likedOnly = it }
        Button(
            enabled = name.isNotBlank(),
            onClick = {
                SmartPlaylists.add(
                    SmartRule(
                        name = name.trim(),
                        artist = artist.trim(),
                        genre = genre.trim(),
                        minPlays = minPlays.toIntOrNull() ?: 0,
                        likedOnly = likedOnly,
                    ),
                )
                name = ""; artist = ""; genre = ""; minPlays = ""; likedOnly = false
            },
            colors = ButtonDefaults.buttonColors(
                containerColor = ExtrasChampagne,
                contentColor = ExtrasObsidian,
            ),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Create") }
    }
}

/** Library check: missing covers and likely duplicates, report only. */
@Composable
fun LibraryCheckSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var report by remember { mutableStateOf<LibraryReport?>(null) }
    var failed by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        report = runCatching {
            val local = LocalMediaRepository.getLocalMusic(context)
            val downloaded = LocalMediaRepository.getDownloadedSongs(context)
            val offline = OfflinePlaylists.playlists.value.flatMap { it.songs }
            checkLibrary(local + downloaded + offline)
        }.getOrElse {
            failed = true
            null
        }
    }

    ExtrasDialog("Library check", onDismiss) {
        val current = report
        when {
            failed -> ExtrasNote("Couldn't read the library on this device.")
            current == null -> ExtrasNote("Checking your library…")
            else -> {
                ExtrasNote(
                    "${current.total} songs on this device · " +
                        "${current.missingCover.size} without cover art · " +
                        "${current.duplicateCount} likely duplicates. " +
                        "Nothing is changed — this is only a report.",
                )
                if (current.missingCover.isNotEmpty()) {
                    Text(
                        "Missing cover art",
                        color = ExtrasChampagne,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(6.dp))
                    current.missingCover.take(30).forEach { song -> SongLine(song) }
                    if (current.missingCover.size > 30) {
                        ExtrasNote("…and ${current.missingCover.size - 30} more")
                    }
                    Spacer(Modifier.height(10.dp))
                }
                if (current.duplicateGroups.isNotEmpty()) {
                    Text(
                        "Likely duplicates",
                        color = ExtrasChampagne,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(6.dp))
                    current.duplicateGroups.take(20).forEach { group ->
                        group.forEach { song -> SongLine(song) }
                        Spacer(Modifier.height(6.dp))
                    }
                }
                if (current.missingCover.isEmpty() && current.duplicateGroups.isEmpty()) {
                    ExtrasNote("All clean — every song has cover art and no duplicates found.")
                }
            }
        }
    }
}

@Composable
private fun SongLine(song: Song) {
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(song.title, color = Color.White, fontSize = 14.sp, maxLines = 1)
        Text(
            song.artist,
            color = Color.White.copy(alpha = 0.55f),
            fontSize = 12.sp,
            maxLines = 1,
        )
    }
}
