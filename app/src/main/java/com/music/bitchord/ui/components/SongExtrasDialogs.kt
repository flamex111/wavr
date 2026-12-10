package com.music.bitchord.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.data.extras.CustomLyrics
import com.music.bitchord.data.extras.PerSongEq
import com.music.bitchord.data.extras.lyricTimestamp
import com.music.bitchord.data.extras.searchLyricLines
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.lyrics.LyricsRepository
import com.music.bitchord.data.model.Song
import com.music.bitchord.playback.EqualizerPreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val ExtrasObsidian = Color(0xFF09090B)
private val ExtrasChampagne = Color(0xFFD8C3A5)

private fun presetLabel(preset: EqualizerPreset): String =
    preset.name.lowercase().replace('_', ' ')
        .replaceFirstChar { it.uppercase() }

/** Per-song EQ preset picker: preset only, applied now and on every play. */
@Composable
internal fun PerSongEqDialog(song: Song, onDismiss: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { PerSongEq.init(context) }
    var saved by remember(song.videoId) { mutableStateOf(PerSongEq.presetFor(song)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ExtrasObsidian,
        title = {
            Text(
                "Equalizer preset for this song",
                color = ExtrasChampagne,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    "Applied whenever this song plays. Other songs keep the " +
                        "equalizer as it is.",
                    color = Color.White.copy(alpha = 0.65f),
                    fontSize = 13.sp,
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            PerSongEq.save(song, null)
                            saved = null
                            onDismiss()
                        }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "No preset for this song",
                        color = Color.White,
                        modifier = Modifier.weight(1f),
                    )
                    if (saved == null) Text("✓", color = ExtrasChampagne)
                }
                EqualizerPreset.entries
                    .filter { it != EqualizerPreset.CUSTOM }
                    .forEach { preset ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    PerSongEq.save(song, preset)
                                    saved = preset
                                    onDismiss()
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                presetLabel(preset),
                                color = Color.White,
                                modifier = Modifier.weight(1f),
                            )
                            if (saved == preset) Text("✓", color = ExtrasChampagne)
                        }
                    }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done", color = ExtrasChampagne) }
        },
    )
}

/**
 * Search inside this song's cached lyrics, and load your own .lrc file
 * for it. The search reads only what is already cached (plus a custom
 * file) — it never starts a provider race.
 */
@Composable
internal fun LyricsSearchDialog(song: Song, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { CustomLyrics.init(context) }
    var query by remember { mutableStateOf("") }
    var lines by remember(song.videoId) { mutableStateOf<List<LyricLine>?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var hasCustom by remember(song.videoId) { mutableStateOf(CustomLyrics.has(song)) }

    suspend fun reload() {
        lines = withContext(Dispatchers.IO) {
            CustomLyrics.linesFor(song.title, song.artist)
                ?: LyricsRepository.cachedLyrics(song.title, song.artist)
        }
    }
    LaunchedEffect(song.videoId) { reload() }

    val pickLrc = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val count = withContext(Dispatchers.IO) {
                val text = runCatching {
                    context.contentResolver.openInputStream(uri)
                        ?.bufferedReader()?.use { it.readText() }
                }.getOrNull() ?: return@withContext 0
                CustomLyrics.save(song, text)
            }
            if (count > 0) {
                hasCustom = true
                status = "Your .lrc is saved for this song ($count lines). " +
                    "It plays from the next time the song starts."
                reload()
            } else {
                status = "That file had no lyric lines I could read."
            }
        }
    }

    val matches = remember(lines, query) {
        lines?.let { searchLyricLines(it, query) } ?: emptyList()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ExtrasObsidian,
        title = {
            Text("Lyrics", color = ExtrasChampagne, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                when {
                    lines == null -> Text(
                        "Reading cached lyrics…",
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = 13.sp,
                    )
                    lines!!.isEmpty() -> Text(
                        "No cached lyrics for this song yet — play it once " +
                            "with lyrics on, or load your own .lrc below.",
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = 13.sp,
                    )
                    else -> {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            label = { Text("Search a line") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )
                        Spacer(Modifier.height(10.dp))
                        if (query.isBlank()) {
                            Text(
                                "${lines!!.size} cached lines. Type to search them.",
                                color = Color.White.copy(alpha = 0.65f),
                                fontSize = 13.sp,
                            )
                        } else if (matches.isEmpty()) {
                            Text(
                                "No line matches \"$query\".",
                                color = Color.White.copy(alpha = 0.65f),
                                fontSize = 13.sp,
                            )
                        } else {
                            matches.take(50).forEach { line ->
                                Row(
                                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                ) {
                                    Text(
                                        lyricTimestamp(line.timeMs),
                                        color = ExtrasChampagne,
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(end = 10.dp),
                                    )
                                    Text(line.text, color = Color.White, fontSize = 14.sp)
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                TextButton(
                    onClick = { pickLrc.launch(arrayOf("text/plain", "*/*")) },
                ) {
                    Text(
                        if (hasCustom) "Replace with another .lrc file"
                        else "Load my own .lrc file for this song",
                        color = ExtrasChampagne,
                    )
                }
                if (hasCustom) {
                    TextButton(onClick = {
                        CustomLyrics.clear(song)
                        hasCustom = false
                        status = "Your .lrc was removed; providers answer again."
                        scope.launch { reload() }
                    }) {
                        Text(
                            "Remove my .lrc file",
                            color = Color.White.copy(alpha = 0.6f),
                        )
                    }
                }
                status?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, color = Color.White.copy(alpha = 0.65f), fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done", color = ExtrasChampagne) }
        },
    )
}
