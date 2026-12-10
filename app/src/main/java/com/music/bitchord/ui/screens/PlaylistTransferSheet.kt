package com.music.bitchord.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.Http
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.spotify.LocalPlaylistStore
import com.music.bitchord.data.spotify.SpotifyImportTrack
import com.music.bitchord.data.spotify.SpotifyImporter
import com.music.bitchord.data.transfer.PlaylistTransfer
import com.music.bitchord.data.transfer.TransferPlaylist
import com.music.bitchord.data.transfer.TransferTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request

private val Obsidian = Color(0xFF09090B)
private val Champagne = Color(0xFFD8C3A5)

/**
 * Playlist transfer: bring a playlist in from Spotify, Apple Music, an
 * M3U8/JSON file, a CSV, or a pasted list — and send a local playlist back
 * out as M3U8 or JSON. Imported playlists land in the same local store the
 * Spotify import uses, and anything that could not be matched is listed,
 * never silently dropped.
 */
@Composable
fun PlaylistTransferSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { LocalPlaylistStore.init(context) }
    val localPlaylists by LocalPlaylistStore.playlists.collectAsStateWithLifecycle()

    var input by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    var unmatched by remember { mutableStateOf<List<TransferTrack>>(emptyList()) }
    var pendingExport by remember { mutableStateOf<String?>(null) }

    fun writeExport(target: Uri?) {
        val content = pendingExport ?: return
        pendingExport = null
        if (target == null) return
        scope.launch {
            status = runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(target)?.use {
                        it.write(content.toByteArray(Charsets.UTF_8))
                    } ?: error("Could not open that file")
                }
                "Playlist exported"
            }.getOrElse { "Export failed: ${it.message.orEmpty()}" }
        }
    }

    val exportM3u8 = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("audio/x-mpegurl"),
    ) { writeExport(it) }
    val exportJson = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { writeExport(it) }

    suspend fun importPlaylist(playlist: TransferPlaylist) {
        if (playlist.tracks.isEmpty()) error("No tracks found in that playlist")
        val exact = playlist.tracks.filter { !it.videoId.isNullOrBlank() }
        val toMatch = playlist.tracks.filter { it.videoId.isNullOrBlank() }
        val songs = exact.map { track ->
            Song(
                videoId = track.videoId!!,
                title = track.title,
                artist = track.artist,
                thumbnailUrl = null,
                albumName = track.album,
                localUri = track.uri,
            )
        }.toMutableList()
        var missed: List<TransferTrack> = emptyList()
        if (toMatch.isNotEmpty()) {
            val (resolved, missedTracks) = SpotifyImporter.resolveToSongs(
                toMatch.map { SpotifyImportTrack(it.title, it.artist) },
            ) { done, total -> status = "Matching $done of $total…" }
            songs += resolved
            missed = missedTracks.map { TransferTrack(it.title, it.artist) }
        }
        if (songs.isEmpty()) error("None of those tracks could be matched")
        LocalPlaylistStore.init(context)
        LocalPlaylistStore.savePlaylist(playlist.title, songs)
        unmatched = missed
        status = "Imported “${playlist.title}” · ${songs.size} songs" +
            if (missed.isEmpty()) "" else " · ${missed.size} unmatched below"
    }

    fun runImport(block: suspend () -> TransferPlaylist) {
        if (working) return
        working = true
        unmatched = emptyList()
        scope.launch {
            try {
                importPlaylist(block())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status = "Import failed: ${e.message.orEmpty()}"
            }
            working = false
        }
    }

    val importFile = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runImport {
            val text = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.use {
                    it.readBytes().toString(Charsets.UTF_8)
                } ?: error("Could not read that file")
            }
            PlaylistTransfer.parse(text)
        }
    }

    AlertDialog(
        onDismissRequest = { if (!working) onDismiss() },
        containerColor = Obsidian,
        title = { Text("Playlist transfer", color = Color.White, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                Modifier
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    "Paste a Spotify or Apple Music playlist link, a CSV, or one " +
                        "song per line (Artist - Title). Or import an .m3u8 / .json file.",
                    color = Color.White.copy(alpha = 0.65f),
                    fontSize = 13.sp,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    label = { Text("Link, CSV or song list") },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp, max = 140.dp),
                    enabled = !working,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val text = input.trim()
                            runImport {
                                val spotifyId = SpotifyImporter.extractPlaylistId(text)
                                when {
                                    spotifyId != null -> {
                                        val (name, tracks) =
                                            SpotifyImporter.fetchPlaylistTracks(spotifyId)
                                        TransferPlaylist(
                                            name,
                                            tracks.map { TransferTrack(it.title, it.artist) },
                                        )
                                    }
                                    PlaylistTransfer.isAppleMusicPlaylistUrl(text) -> {
                                        val html = withContext(Dispatchers.IO) {
                                            val request = Request.Builder().url(text)
                                                .header(
                                                    "User-Agent",
                                                    "Mozilla/5.0 (Linux; Android 14) " +
                                                        "AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36",
                                                )
                                                .build()
                                            Http.client.newCall(request).execute().use { response ->
                                                if (!response.isSuccessful) {
                                                    error("Apple Music page failed (HTTP ${response.code})")
                                                }
                                                response.body?.string().orEmpty()
                                            }
                                        }
                                        PlaylistTransfer.parseAppleMusicPage(html).also {
                                            if (it.tracks.isEmpty()) {
                                                error("No tracks found — is that Apple Music playlist public?")
                                            }
                                        }
                                    }
                                    else -> PlaylistTransfer.parse(text)
                                }
                            }
                        },
                        enabled = !working && input.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Champagne,
                            contentColor = Obsidian,
                        ),
                    ) { Text(if (working) "Working…" else "Import") }
                    TextButton(
                        onClick = { importFile.launch(arrayOf("*/*")) },
                        enabled = !working,
                    ) { Text("Import file", color = Champagne) }
                }

                status?.let {
                    Spacer(Modifier.height(10.dp))
                    Text(it, color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
                }
                if (unmatched.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Unmatched (${unmatched.size})",
                        color = Champagne,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                    )
                    unmatched.take(50).forEach { track ->
                        Text(
                            "• ${track.title}" +
                                if (track.artist.isBlank()) "" else " — ${track.artist}",
                            color = Color.White.copy(alpha = 0.6f),
                            fontSize = 12.sp,
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))
                Text(
                    "Export a local playlist",
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                )
                if (localPlaylists.isEmpty()) {
                    Text(
                        "No local playlists yet — import one above first.",
                        color = Color.White.copy(alpha = 0.55f),
                        fontSize = 13.sp,
                    )
                }
                localPlaylists.forEach { playlist ->
                    Spacer(Modifier.height(8.dp))
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.05f))
                            .padding(12.dp),
                    ) {
                        Text(
                            playlist.title,
                            color = Color.White,
                            fontWeight = FontWeight.Medium,
                            fontSize = 14.sp,
                        )
                        Text(
                            "${playlist.songs.size} songs",
                            color = Color.White.copy(alpha = 0.5f),
                            fontSize = 12.sp,
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("M3U8", "JSON").forEach { format ->
                                Text(
                                    text = format,
                                    color = Obsidian,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(Champagne)
                                        .clickable(enabled = !working) {
                                            val transfer = TransferPlaylist(
                                                playlist.title,
                                                playlist.songs.map { song ->
                                                    TransferTrack(
                                                        title = song.title,
                                                        artist = song.artist,
                                                        album = song.albumName,
                                                        videoId = song.videoId
                                                            .takeIf { song.localUri == null },
                                                        uri = song.localUri,
                                                    )
                                                },
                                            )
                                            if (format == "M3U8") {
                                                pendingExport = PlaylistTransfer.toM3u8(transfer)
                                                exportM3u8.launch("${playlist.title}.m3u8")
                                            } else {
                                                pendingExport = PlaylistTransfer.toJson(transfer)
                                                exportJson.launch("${playlist.title}.json")
                                            }
                                        }
                                        .padding(horizontal = 14.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, enabled = !working) {
                Text("Close", color = Champagne)
            }
        },
    )
}
