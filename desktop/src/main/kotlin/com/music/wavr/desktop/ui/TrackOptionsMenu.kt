package com.music.wavr.desktop.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.sources.lossless.LosslessProvider
import com.music.bitchord.ui.components.liveMenuFrost
import com.music.wavr.desktop.WavrDesktopLossless
import com.music.wavr.desktop.services.DesktopMissing
import dev.chrisbanes.haze.HazeState
import com.music.wavr.desktop.state.WavrAppState
import com.music.wavr.desktop.theme.ObsidianColors
import com.music.wavr.desktop.theme.WavrColors
import com.music.wavr.desktop.theme.WavrThemeTokens

/**
 * The live [WavrAppState] the track-options menu acts on, set once by
 * [WavrDesktopApp] — the same host pattern the extras screens use, so every
 * surface (player bar, Now Playing, track rows) opens the identical menu
 * without threading a dozen callbacks through each of them. Null only in
 * preview renders, where the menu shows the track header and info alone
 * rather than items that would do nothing.
 */
object TrackMenuHost {
    var app: WavrAppState? = null
}

/**
 * The ⋮ button plus its menu, for the player bar and track rows. The menu is
 * a [DropdownMenu], so it flips to stay in the window and dismisses on an
 * outside click or Esc.
 */
@Composable
fun TrackOptionsButton(
    song: Song?,
    modifier: Modifier = Modifier,
    tint: Color? = null,
    buttonSize: Dp = 32.dp,
    iconSize: Dp = 18.dp,
) {
    val colors = WavrThemeTokens.colors
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        IconButton(
            onClick = { expanded = true },
            enabled = song != null,
            modifier = Modifier.size(buttonSize),
        ) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = "Track options",
                tint = if (song == null) colors.textTertiary else tint ?: colors.textSecondary,
                modifier = Modifier.size(iconSize),
            )
        }
        if (song != null) {
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                shape = RoundedCornerShape(18.dp),
                containerColor = colors.surfaceElevated.copy(alpha = if (colors.isDark) 0.72f else 0.82f),
                shadowElevation = 24.dp,
                border = BorderStroke(1.dp, colors.glassBorder),
                modifier = Modifier.width(288.dp).wavrFrostedGlass(RoundedCornerShape(18.dp)),
            ) {
                TrackOptionsContent(song = song, darkOverlay = false, onDismiss = { expanded = false })
            }
        }
    }
}

/**
 * The Now Playing form of the menu: a frosted Obsidian panel laid over the
 * artwork area (the reference player's feel), not a small dropdown. A dim
 * scrim behind it takes the outside click; Esc closes it too.
 */
@Composable
fun NowPlayingTrackOptionsOverlay(
    song: Song,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null,
) {
    val colors = ObsidianColors
    val focusRequester = remember { FocusRequester() }
    val entry = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) {
        entry.animateTo(1f, androidx.compose.animation.core.tween(240, easing = androidx.compose.animation.core.FastOutSlowInEasing))
    }
    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.18f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            )
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                    onDismiss()
                    true
                } else {
                    false
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val shape = RoundedCornerShape(18.dp)
        Column(
            modifier = Modifier
                // Over the right half of the centred artwork, spilling a
                // little below it, like the reference panel.
                .offset(x = 132.dp, y = 24.dp)
                .width(284.dp)
                .heightIn(max = 660.dp)
                .graphicsLayer {
                    val p = entry.value
                    alpha = p
                    val s = 0.94f + 0.06f * p
                    scaleX = s
                    scaleY = s
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.85f, 0.12f)
                }
                .then(
                    if (hazeState != null) {
                        Modifier.liveMenuFrost(hazeState, fill = Color(0xFF14100B), alpha = 0.46f)
                    } else {
                        Modifier
                    },
                )
                .wavrFrostedGlass(shape, darkOverlay = true)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .verticalScroll(rememberScrollState())
                .padding(vertical = 6.dp),
        ) {
            TrackOptionsContent(song = song, darkOverlay = true, onDismiss = onDismiss)
        }
    }
}

@Composable
private fun TrackOptionsContent(
    song: Song,
    darkOverlay: Boolean,
    onDismiss: () -> Unit,
) {
    val colors = if (darkOverlay) ObsidianColors else WavrThemeTokens.colors
    val app = TrackMenuHost.app
    var playlistsOpen by remember(song.videoId) { mutableStateOf(false) }
    var newPlaylistOpen by remember(song.videoId) { mutableStateOf(false) }
    var newPlaylistName by remember(song.videoId) { mutableStateOf("") }
    var infoOpen by remember(song.videoId) { mutableStateOf(false) }
    var qualityOpen by remember(song.videoId) { mutableStateOf(false) }
    var sleepOpen by remember(song.videoId) { mutableStateOf(false) }

    // Header: the track the menu is about.
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        WavrArtwork(
            url = song.thumbnailUrl,
            title = song.title,
            shape = RoundedCornerShape(9.dp),
            modifier = Modifier.size(44.dp),
            sizePx = 144,
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = song.title,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = song.artist,
                fontSize = 12.sp,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }

    if (app == null) {
        // Preview renders have no live app behind them; info only, no
        // items that would tap through to nothing.
        MenuDivider(colors)
        SongInfoRows(song, colors)
        return
    }

    val ui by app.ui.collectAsState()
    val playback by app.player.state.collectAsState()
    val convertInProgress by app.convertInProgress.collectAsState()
    val sleepActive by DesktopMissing.sleepActive.collectAsState()
    val sleepLabel by DesktopMissing.sleepLabel.collectAsState()
    // Blocked state is a plain query on the core side, so mirror it locally
    // (seeded per track) to flip the label in place on tap, like Like does.
    var songBlocked by remember(song.videoId) { mutableStateOf(DesktopMissing.isBlocked(song)) }
    var artistBlocked by remember(song.videoId) { mutableStateOf(DesktopMissing.isArtistBlocked(song)) }
    val isCurrent = playback.currentTrack?.videoId == song.videoId
    val liked = ui.likedSongs.any { it.videoId == song.videoId }
    val artistBrowseId = song.artistId ?: song.artists.firstOrNull { !it.browseId.isNullOrBlank() }?.browseId

    // Top row, the reference menu's Like / Share strip. Like flips in place
    // so its state is visible; Share copies the track link.
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        TopAction(
            icon = if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            label = if (liked) "Liked" else "Like",
            active = liked,
            colors = colors,
            modifier = Modifier.weight(1f),
        ) { app.toggleLike(song) }
        TopAction(
            icon = Icons.Rounded.Share,
            label = "Share",
            active = false,
            colors = colors,
            modifier = Modifier.weight(1f),
        ) {
            onDismiss()
            app.copyTrackLink(song)
        }
        if (isCurrent) {
            TopAction(
                icon = Icons.Rounded.Lyrics,
                label = "Lyrics",
                active = ui.showLyricsPanel,
                colors = colors,
                modifier = Modifier.weight(1f),
            ) {
                onDismiss()
                app.toggleLyricsPanel()
            }
        }
    }

    MenuDivider(colors)

    if (isCurrent) {
        MenuItem(
            icon = if (song.isVideo) Icons.Rounded.MusicNote else Icons.Rounded.Movie,
            label = when {
                convertInProgress && song.isVideo -> "Finding audio…"
                convertInProgress -> "Finding video…"
                song.isVideo -> "Convert to audio"
                else -> "Convert to video"
            },
            colors = colors,
            enabled = !convertInProgress,
        ) {
            onDismiss()
            if (song.isVideo) app.convertCurrentToAudio() else app.convertCurrentToVideo()
        }
    }

    // Phone-menu parity: quality upgrade + picker, Best Part, download.
    if (isCurrent) {
        val losslessReady = LosslessProvider.all.any { WavrDesktopLossless.verified(it) }
        MenuItem(
            icon = Icons.Rounded.Bolt,
            label = "Upgrade quality",
            subtitle = if (losslessReady) "Lossless source verified · best stream" else "Best available stream",
            colors = colors,
        ) {
            onDismiss()
            app.setAudioQuality(Int.MAX_VALUE)
            app.showToast(
                if (losslessReady) {
                    "Quality upgraded — lossless source verified, best stream on"
                } else {
                    "Quality upgraded to best available — verify Tidal/Qobuz in Settings for lossless"
                },
            )
        }
    }
    MenuItem(
        icon = Icons.Rounded.GraphicEq,
        label = "Audio quality",
        subtitle = when (ui.settings.audioQualityKbps) {
            128 -> "128 kbps"
            256 -> "256 kbps"
            else -> "Best available"
        },
        colors = colors,
        trailing = {
            Icon(
                imageVector = if (qualityOpen) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = colors.textTertiary,
                modifier = Modifier.size(16.dp),
            )
        },
    ) { qualityOpen = !qualityOpen }
    if (qualityOpen) {
        listOf(
            128 to "128 kbps",
            256 to "256 kbps",
            Int.MAX_VALUE to "Best available",
        ).forEach { (kbps, label) ->
            val active = ui.settings.audioQualityKbps == kbps
            MenuItem(
                icon = if (active) Icons.Rounded.Check else Icons.Rounded.GraphicEq,
                label = label,
                colors = colors,
                active = active,
                indent = true,
            ) {
                app.setAudioQuality(kbps)
                app.showToast("Audio quality: $label")
            }
        }
    }
    if (isCurrent && playback.durationMs > 45_000L) {
        MenuItem(
            icon = Icons.Rounded.AutoAwesome,
            label = "Best Part",
            subtitle = "Jump to the best part",
            colors = colors,
        ) {
            onDismiss()
            val target = (playback.durationMs * 35L / 100L / 5_000L) * 5_000L
            app.player.seekTo(target)
        }
    }
    MenuItem(
        icon = Icons.Rounded.Download,
        label = "Download",
        colors = colors,
    ) {
        onDismiss()
        app.downloadSong(song)
    }

    MenuItem(
        icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
        label = "Add to playlist",
        colors = colors,
        trailing = {
            Icon(
                imageVector = if (playlistsOpen) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = colors.textTertiary,
                modifier = Modifier.size(16.dp),
            )
        },
    ) { playlistsOpen = !playlistsOpen }
    if (playlistsOpen) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 196.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            ui.savedPlaylists.forEach { playlist ->
                val inPlaylist = playlist.tracks.any { it.videoId == song.videoId }
                MenuItem(
                    icon = if (inPlaylist) Icons.Rounded.Check else Icons.AutoMirrored.Rounded.QueueMusic,
                    label = playlist.name,
                    subtitle = "${playlist.tracks.size} tracks",
                    colors = colors,
                    active = inPlaylist,
                    indent = true,
                ) { app.toggleSongInPlaylist(song, playlist.id) }
            }
            MenuItem(
                icon = Icons.Rounded.Add,
                label = "New playlist",
                colors = colors,
                indent = true,
            ) { newPlaylistOpen = !newPlaylistOpen }
            if (newPlaylistOpen) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 46.dp, end = 12.dp, top = 2.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val fieldShape = RoundedCornerShape(10.dp)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(fieldShape)
                            .background(colors.pillBackground)
                            .border(1.dp, colors.divider, fieldShape)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        if (newPlaylistName.isEmpty()) {
                            Text("Playlist name", fontSize = 12.5.sp, color = colors.textTertiary)
                        }
                        BasicTextField(
                            value = newPlaylistName,
                            onValueChange = { newPlaylistName = it },
                            singleLine = true,
                            textStyle = TextStyle(fontSize = 12.5.sp, color = colors.textPrimary),
                            cursorBrush = SolidColor(colors.accent),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    val canCreate = newPlaylistName.isNotBlank()
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (canCreate) colors.accent else colors.pillBackground)
                            .clickable(enabled = canCreate) {
                                app.createPlaylistWithSong(newPlaylistName.trim(), song)
                                newPlaylistName = ""
                                newPlaylistOpen = false
                                onDismiss()
                            }
                            .padding(horizontal = 13.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = "Create",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (canCreate) colors.onAccent else colors.textTertiary,
                        )
                    }
                }
            }
        }
    }

    MenuDivider(colors)

    MenuItem(
        icon = Icons.Rounded.Radio,
        label = "Start radio",
        colors = colors,
    ) {
        onDismiss()
        app.startRadio(song)
    }
    MenuItem(
        icon = Icons.AutoMirrored.Rounded.Redo,
        label = "Play next",
        colors = colors,
    ) {
        onDismiss()
        app.playNext(song)
    }
    MenuItem(
        icon = Icons.AutoMirrored.Rounded.QueueMusic,
        label = "Add to queue",
        colors = colors,
    ) {
        onDismiss()
        app.addToQueue(song)
    }

    MenuDivider(colors)

    // Sleep timer: expandable like Add to playlist; the running timer's
    // label rides on the row so its state is visible without opening it.
    val sleepLabelText = sleepLabel?.takeIf { it.isNotBlank() }
    MenuItem(
        icon = Icons.Rounded.Bedtime,
        label = if (sleepActive && sleepLabelText != null) "Sleep timer · $sleepLabelText" else "Sleep timer",
        colors = colors,
        active = sleepActive,
        trailing = {
            Icon(
                imageVector = if (sleepOpen) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = colors.textTertiary,
                modifier = Modifier.size(16.dp),
            )
        },
    ) { sleepOpen = !sleepOpen }
    if (sleepOpen) {
        listOf(15, 30, 60).forEach { minutes ->
            MenuItem(
                icon = Icons.Rounded.Timer,
                label = "$minutes minutes",
                colors = colors,
                indent = true,
            ) {
                onDismiss()
                DesktopMissing.startSleepTimer(app, minutes)
            }
        }
        if (sleepActive) {
            MenuItem(
                icon = Icons.Rounded.Close,
                label = "Cancel sleep timer",
                subtitle = sleepLabelText,
                colors = colors,
                indent = true,
            ) {
                onDismiss()
                DesktopMissing.cancelSleepTimer(app)
            }
        }
    }
    MenuItem(
        icon = Icons.Rounded.Block,
        label = if (songBlocked) "Unblock song" else "Block song",
        colors = colors,
        active = songBlocked,
    ) {
        songBlocked = !songBlocked
        DesktopMissing.toggleBlockSong(app, song)
    }
    MenuItem(
        icon = Icons.Rounded.PersonOff,
        label = if (artistBlocked) "Unblock artist" else "Block artist",
        subtitle = song.artist,
        colors = colors,
        active = artistBlocked,
    ) {
        artistBlocked = !artistBlocked
        DesktopMissing.toggleBlockArtist(app, song)
    }

    MenuDivider(colors)

    if (!song.albumId.isNullOrBlank()) {
        MenuItem(
            icon = Icons.Rounded.Album,
            label = "Open album",
            subtitle = song.albumName,
            colors = colors,
        ) {
            onDismiss()
            app.openSongAlbum(song)
        }
    }
    if (!artistBrowseId.isNullOrBlank()) {
        MenuItem(
            icon = Icons.Rounded.Mic,
            label = "Open artist",
            subtitle = song.artist,
            colors = colors,
        ) {
            onDismiss()
            app.openSongArtist(artistBrowseId, song.artist)
        }
    }
    MenuItem(
        icon = Icons.Rounded.Info,
        label = "Song info",
        colors = colors,
        trailing = {
            Icon(
                imageVector = if (infoOpen) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = colors.textTertiary,
                modifier = Modifier.size(16.dp),
            )
        },
    ) { infoOpen = !infoOpen }
    if (infoOpen) {
        SongInfoRows(song, colors)
    }
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun SongInfoRows(song: Song, colors: WavrColors) {
    val rows = listOfNotNull(
        "Title" to song.title,
        "Artist" to song.artist,
        song.albumName?.takeIf { it.isNotBlank() }?.let { "Album" to it },
        song.durationText?.takeIf { it.isNotBlank() }?.let { "Duration" to it },
        "Type" to if (song.isVideo) "Music video" else "Song",
        song.videoId.takeIf { it.isNotBlank() }?.let { "Track ID" to it },
    )
    Column(modifier = Modifier.fillMaxWidth().padding(start = 46.dp, end = 14.dp, top = 2.dp, bottom = 8.dp)) {
        rows.forEach { (label, value) ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(label, fontSize = 11.5.sp, color = colors.textTertiary, modifier = Modifier.width(58.dp))
                Text(
                    text = value,
                    fontSize = 11.5.sp,
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun MenuDivider(colors: WavrColors) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 5.dp)
            .height(1.dp)
            .background(colors.divider),
    )
}

@Composable
private fun TopAction(
    icon: ImageVector,
    label: String,
    active: Boolean,
    colors: WavrColors,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (hovered) colors.accentMuted else Color.Transparent)
            .hoverable(interaction)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) colors.accent else colors.textPrimary,
            modifier = Modifier.size(19.dp),
        )
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = if (active) colors.accent else colors.textSecondary,
        )
    }
}

@Composable
private fun MenuItem(
    icon: ImageVector,
    label: String,
    colors: WavrColors,
    subtitle: String? = null,
    active: Boolean = false,
    enabled: Boolean = true,
    indent: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (hovered && enabled) colors.accentMuted else Color.Transparent)
            .hoverable(interaction)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(start = if (indent) 34.dp else 10.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = when {
                !enabled -> colors.textTertiary
                active -> colors.accent
                else -> colors.textSecondary
            },
            modifier = Modifier.size(17.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = label,
                fontSize = 13.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                color = when {
                    !enabled -> colors.textTertiary
                    active -> colors.accent
                    else -> colors.textPrimary
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    color = colors.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing?.invoke()
    }
}
