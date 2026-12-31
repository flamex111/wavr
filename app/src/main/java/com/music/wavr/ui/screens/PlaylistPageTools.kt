package com.music.wavr.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.music.wavr.data.model.Song
import com.music.wavr.data.settings.SongSort
import com.music.wavr.ui.theme.ArtworkPalette
import java.io.File

/**
 * The playlist page's own tools (Spotishit 2.2.1, in wavr's black-gold):
 * Add, Edit with undo/redo, Sort, Select and Name & details, drawn as one
 * row of glass pills under the header of every playlist-shaped page —
 * a playlist, Liked Songs, Downloaded and Cached alike, so the four read
 * as the same kind of page. [DetailScreen] owns the state behind them;
 * this file is the row, the sheets it opens, and the file facts
 * (extension, quality, size) Downloaded/Cached sort and filter by.
 */

// ---- File facts for Downloaded / Cached ------------------------------------

/** The file extension a downloaded/cached song sits in, upper-case, or null. */
fun Song.fileExtension(): String? {
    val path = localPath ?: localUri ?: videoId
    val name = path.substringBefore('?').substringAfterLast('/')
    val ext = name.substringAfterLast('.', "")
    return ext.takeIf { it.length in 2..5 && it.all { c -> c.isLetterOrDigit() } }
        ?.uppercase()
}

/** Quality rank for sorting: Hi-Res lossless first, unknown last. */
fun Song.qualityRank(): Int = when {
    sourceHiRes -> 0
    sourceQuality?.uppercase() in setOf("LOSSLESS", "FLAC", "ALAC", "WAV") -> 1
    fileExtension() in setOf("FLAC", "ALAC", "WAV", "AIFF") -> 1
    sourceQuality?.uppercase() in setOf("HIGH", "320") -> 2
    fileExtension() in setOf("MP3", "AAC", "M4A", "OGG", "OPUS") -> 3
    else -> 4
}

/** One-word quality for a file row; plain lossy shows nothing (no "Lossy" label). */
fun Song.qualityWord(): String = when (qualityRank()) {
    0 -> "Hi-Res Lossless"
    1 -> "Lossless"
    2 -> "High quality"
    else -> ""
}

/** Bytes on disk where the path is a plain file; 0 where it cannot be read. */
fun Song.fileSizeBytes(): Long {
    val path = localPath ?: return 0L
    return runCatching { File(path).takeIf { it.isFile }?.length() ?: 0L }.getOrDefault(0L)
}

/** How Downloaded/Cached order their files, beyond the page's own sort. */
enum class FileSort(val label: String) {
    PAGE_ORDER("Playlist order"),
    EXTENSION("Extension"),
    QUALITY("Quality"),
    SIZE("Size"),
    TITLE("Title"),
}

fun List<Song>.sortedForFiles(sort: FileSort): List<Song> = when (sort) {
    FileSort.PAGE_ORDER -> this
    FileSort.EXTENSION -> sortedWith(
        compareBy<Song> { it.fileExtension() ?: "ZZZ" }.thenBy { it.title.lowercase() },
    )
    FileSort.QUALITY -> sortedWith(
        compareBy<Song> { it.qualityRank() }.thenBy { it.title.lowercase() },
    )
    FileSort.SIZE -> sortedByDescending { it.fileSizeBytes() }
    FileSort.TITLE -> sortedBy { it.title.lowercase() }
}

// ---- The tools row ----------------------------------------------------------

@Composable
fun PlaylistToolsRow(
    palette: ArtworkPalette,
    canAdd: Boolean,
    canEdit: Boolean,
    editing: Boolean,
    selecting: Boolean,
    sortLabel: String,
    onAdd: () -> Unit,
    onEdit: () -> Unit,
    onSort: () -> Unit,
    onSelect: () -> Unit,
    onNameDetails: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (canAdd) ToolPill(Icons.Rounded.Add, "Add", palette, false, onAdd)
        if (canEdit) {
            ToolPill(
                Icons.Rounded.Edit,
                if (editing) "Editing" else "Edit",
                palette,
                editing,
                onEdit,
            )
        }
        ToolPill(null, "Sort · $sortLabel", palette, false, onSort)
        ToolPill(
            Icons.Rounded.Check,
            if (selecting) "Selecting" else "Select",
            palette,
            selecting,
            onSelect,
        )
        ToolPill(null, "Name & details", palette, false, onNameDetails)
    }
}

@Composable
private fun ToolPill(
    icon: ImageVector?,
    label: String,
    palette: ArtworkPalette,
    active: Boolean,
    onClick: () -> Unit,
) {
    val isDark = palette.onBackground.red > 0.5f
    val accentInk = if (isDark) Color(0xFFEAF2FB) else palette.accent
    val bgBrush = if (active) {
        Brush.verticalGradient(
            listOf(
                palette.accent.copy(alpha = if (isDark) 0.34f else 0.24f),
                palette.accent.copy(alpha = if (isDark) 0.20f else 0.14f),
            ),
        )
    } else if (isDark) {
        Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.08f)),
        )
    } else {
        Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.80f), Color.White.copy(alpha = 0.52f)),
        )
    }
    val borderBrush = if (active) {
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.72f), palette.accent.copy(alpha = 0.55f)))
    } else if (isDark) {
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.36f), Color.White.copy(alpha = 0.10f)))
    } else {
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.95f), Color.Black.copy(alpha = 0.10f)))
    }
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(bgBrush, CircleShape)
            .border(0.9.dp, borderBrush, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (active) accentInk else palette.onBackground,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = if (active) accentInk else palette.onBackground,
            maxLines = 1,
        )
    }
}

/** Extension filter chips for Downloaded/Cached: All, then one chip per extension present. */
@Composable
fun ExtensionFilterRow(
    extensions: List<String>,
    selected: String?,
    palette: ArtworkPalette,
    onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (extensions.size < 2) return
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ToolPill(null, "All", palette, selected == null) { onSelect(null) }
        extensions.forEach { ext ->
            ToolPill(null, ext, palette, selected == ext) {
                onSelect(if (selected == ext) null else ext)
            }
        }
    }
}

// ---- Edit / Select bars -----------------------------------------------------

/**
 * While editing: every change is already on screen; Undo/Redo walk the
 * edit history, Done saves, Cancel throws the whole edit away.
 */
@Composable
fun PlaylistEditBar(
    palette: ArtworkPalette,
    canUndo: Boolean,
    canRedo: Boolean,
    changed: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onCancel: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ToolPill(Icons.AutoMirrored.Rounded.Undo, "Undo", palette, false) {
            if (canUndo) onUndo()
        }
        ToolPill(Icons.AutoMirrored.Rounded.Redo, "Redo", palette, false) {
            if (canRedo) onRedo()
        }
        Spacer(Modifier.weight(1f))
        TextButton(onClick = onCancel) { Text("Cancel") }
        TextButton(onClick = onDone, enabled = changed) {
            Text("Done", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun PlaylistSelectBar(
    palette: ArtworkPalette,
    count: Int,
    canRemove: Boolean,
    onPlay: () -> Unit,
    onRemove: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "$count selected",
            style = MaterialTheme.typography.labelLarge,
            color = palette.onBackground,
        )
        Spacer(Modifier.weight(1f))
        ToolPill(Icons.Rounded.PlayArrow, "Play", palette, false) {
            if (count > 0) onPlay()
        }
        if (canRemove) {
            ToolPill(Icons.Rounded.Delete, "Remove", palette, false) {
                if (count > 0) onRemove()
            }
        }
        ToolPill(Icons.Rounded.Close, "Clear", palette, false, onClear)
    }
}

/** One row while editing/selecting: tick or move/remove controls, changes at once. */
@Composable
fun PlaylistEditRow(
    song: Song,
    palette: ArtworkPalette,
    selecting: Boolean,
    selected: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
    onToggleSelect: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = selecting, onClick = onToggleSelect)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selecting) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(
                        if (selected) Color(0xFFC9D6E2) else Color.Transparent,
                    )
                    .border(1.dp, palette.divider, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = null,
                        tint = Color.Black,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.bodyLarge,
                color = palette.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = song.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onBackgroundVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!selecting) {
            Icon(
                Icons.Rounded.KeyboardArrowUp,
                contentDescription = "Move up",
                tint = if (isFirst) palette.divider else palette.onBackground,
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable(enabled = !isFirst, onClick = onMoveUp)
                    .padding(4.dp),
            )
            Icon(
                Icons.Rounded.KeyboardArrowDown,
                contentDescription = "Move down",
                tint = if (isLast) palette.divider else palette.onBackground,
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable(enabled = !isLast, onClick = onMoveDown)
                    .padding(4.dp),
            )
            Icon(
                Icons.Rounded.Delete,
                contentDescription = "Remove from playlist",
                tint = palette.onBackground,
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onRemove)
                    .padding(4.dp),
            )
        }
    }
}

// ---- Sheets -----------------------------------------------------------------

@Composable
fun PlaylistSortDialog(
    current: SongSort,
    fileSort: FileSort?,
    onPick: (SongSort) -> Unit,
    onPickFile: (FileSort) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sort") },
        text = {
            Column {
                if (fileSort != null) {
                    FileSort.entries.forEach { sort ->
                        SortOption(sort.label, sort == fileSort) { onPickFile(sort) }
                    }
                } else {
                    SortOption("Playlist order", current == SongSort.DEFAULT) {
                        onPick(SongSort.DEFAULT)
                    }
                    SortOption("Title A–Z", current == SongSort.TITLE_ASC) {
                        onPick(SongSort.TITLE_ASC)
                    }
                    SortOption("Title Z–A", current == SongSort.TITLE_DESC) {
                        onPick(SongSort.TITLE_DESC)
                    }
                    SortOption("Date added, oldest first", current == SongSort.DATE_ADDED_ASC) {
                        onPick(SongSort.DATE_ADDED_ASC)
                    }
                    SortOption("Date added, newest first", current == SongSort.DATE_ADDED_DESC) {
                        onPick(SongSort.DATE_ADDED_DESC)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun SortOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = null,
                tint = Color(0xFFC9D6E2),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** Add songs: what the catalogue suggests for this playlist, added at once. */
@Composable
fun PlaylistAddDialog(
    suggested: List<Song>,
    alreadyIn: Set<String>,
    onAdd: (Song) -> Unit,
    onDismiss: () -> Unit,
) {
    var added by remember { mutableStateOf<Set<String>>(emptySet()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add songs") },
        text = {
            Column {
                if (suggested.isEmpty()) {
                    Text(
                        "No suggestions for this playlist yet. Search for a song " +
                            "and use its menu to add it here.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    suggested.take(30).forEach { song ->
                        val done = song.videoId in added || song.videoId in alreadyIn
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    song.title,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    song.artist,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            TextButton(
                                enabled = !done,
                                onClick = {
                                    added = added + song.videoId
                                    onAdd(song)
                                },
                            ) {
                                Text(if (done) "Added" else "Add")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

/** Name & details: rename where the playlist is the listener's; details read as they are. */
@Composable
fun PlaylistNameDetailsDialog(
    name: String,
    details: String,
    canRename: Boolean,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember(name) { mutableStateOf(name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Name & details") },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Name") },
                    singleLine = true,
                    enabled = canRename,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!canRename) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "This playlist is not yours to rename.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (details.isNotBlank()) {
                    Spacer(Modifier.height(14.dp))
                    Text(
                        details,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = canRename && text.isNotBlank() && text.trim() != name,
                onClick = { onSave(text.trim()) },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
