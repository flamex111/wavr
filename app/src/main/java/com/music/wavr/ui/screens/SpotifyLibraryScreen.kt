package com.music.wavr.ui.screens

import com.music.wavr.ui.player.DotArtworkImage

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import org.jetbrains.compose.resources.painterResource
import com.music.wavr.sharedui.resources.spotify_logo
import com.music.wavr.sharedui.resources.Res
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.music.wavr.ui.components.wavrGlass
import com.music.wavr.ui.components.wavrPageBackground
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.music.wavr.R
import com.music.wavr.data.settings.AppSettings
import com.music.wavr.data.spotify.SpotifyLibrary
import com.music.wavr.data.spotify.SpotifyLibraryStore
import androidx.compose.ui.platform.LocalContext
import com.music.wavr.data.spotify.SpotifyPlaylist
import com.music.wavr.data.spotify.SpotifyTrack

/**
 * The signed-in Spotify account's playlists. A tap opens one as an ordinary
 * playlist page ([onOpenPlaylist]) — this screen is only the way in.
 */
@Composable
fun SpotifyLibraryScreen(
    onOpenPlaylist: (SpotifyPlaylist) -> Unit,
    onOpenLogin: () -> Unit,
    onOpenTokenSetup: () -> Unit,
    contentPadding: PaddingValues,
    onOpenCatchup: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val cookie by AppSettings.spotifySpdcToken.collectAsStateWithLifecycle()
    val primaryCatalog by AppSettings.spotifyPrimaryCatalog.collectAsStateWithLifecycle()
    val playCountMirror by AppSettings.spotifyPlayCountMirror.collectAsStateWithLifecycle()
    val mirrorState by com.music.wavr.data.spotify.SpotifyPlayMirror.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // Cache-first (1.11.67): last list on screen instantly, refresh behind it.
    var playlists by remember(cookie) { mutableStateOf(SpotifyLibraryStore.load(context)) }
    var loading by remember(cookie) { mutableStateOf(false) }
    var paused by remember(cookie) { mutableStateOf(false) }
    var error by remember(cookie) { mutableStateOf<String?>(null) }
    var reload by remember(cookie) { mutableStateOf(0) }
    LaunchedEffect(cookie, reload) {
        if (cookie.isBlank()) {
            playlists = emptyList()
            return@LaunchedEffect
        }
        error = null
        try {
            for (attempt in 0..1) {
                var wait = SpotifyLibrary.rateLimitRemainingMs()
                if (wait > 0L) {
                    loading = false
                    paused = true
                    error = if (playlists.isEmpty()) "Spotify has paused library updates." else "Showing your saved library."
                    while (wait > 0L) {
                        kotlinx.coroutines.delay(wait + 700L)
                        wait = SpotifyLibrary.rateLimitRemainingMs()
                    }
                }
                paused = false
                if (cookie != AppSettings.spotifySpdcToken.value) break
                loading = true
                error = null
                try {
                    val items = SpotifyLibrary.playlists()
                    if (cookie == AppSettings.spotifySpdcToken.value && items.isNotEmpty()) {
                        playlists = items.distinctBy { it.id }
                        SpotifyLibraryStore.save(context, playlists)
                    }
                    break
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    if (SpotifyLibrary.rateLimitRemainingMs() == 0L || attempt == 1) {
                        loading = false
                        paused = SpotifyLibrary.rateLimitRemainingMs() > 0L
                        error = if (playlists.isEmpty()) "Couldn’t sync your playlists." else "Showing your saved library."
                        while (SpotifyLibrary.rateLimitRemainingMs() > 0L)
                            kotlinx.coroutines.delay(SpotifyLibrary.rateLimitRemainingMs() + 300L)
                        paused = false
                        break
                    }
                }
            }
        } finally {
            loading = false
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().wavrPageBackground(),
        contentPadding = contentPadding,
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 14.dp),
            ) {
                Icon(
                    painter = painterResource(Res.drawable.spotify_logo),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(38.dp),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.spotify),
                    style = MaterialTheme.typography.displayLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
        }
        item {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).wavrGlass().padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Spotify is the catalogue",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = "Home, Search and Library come from Spotify. " +
                                "Convert plays the artist's official video.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = primaryCatalog,
                        onCheckedChange = { AppSettings.setSpotifyPrimaryCatalog(it) },
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Mirror plays to Spotify",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = "Plays the same track muted in a hidden Spotify " +
                                "Web Player so Spotify registers the listen and " +
                                "Recently played counts it. Best-effort mirroring — " +
                                "Spotify's terms may treat automated playback as misuse. " +
                                when (mirrorState) {
                                    com.music.wavr.data.spotify.SpotifyPlayMirror.State.OFF -> "Off."
                                    com.music.wavr.data.spotify.SpotifyPlayMirror.State.NEEDS_LOGIN -> "Sign in to Spotify first."
                                    com.music.wavr.data.spotify.SpotifyPlayMirror.State.READY -> "Ready: the next play will be mirrored."
                                    com.music.wavr.data.spotify.SpotifyPlayMirror.State.COUNTING -> "Counting this play on Spotify."
                                },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = playCountMirror,
                        onCheckedChange = { AppSettings.setSpotifyPlayCountMirror(it) },
                    )
                }
                Spacer(Modifier.height(16.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(onClick = onOpenCatchup)
                        .padding(vertical = 10.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Spotify Catchup",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = "Missed plays, sent afterwards. " +
                                "Sent for as long as you listened. Never twice.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = "Open",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
        }
        if (cookie.isBlank()) {
            item {
                Column(Modifier.padding(horizontal = 20.dp)) {
                    Text(
                        text = "Sign in to load your playlists, Liked Songs and mixes.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = onOpenLogin) {
                        Text(stringResource(R.string.spotify_sign_in))
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = onOpenTokenSetup) {
                        Text(stringResource(R.string.spotify_use_spdc_token))
                    }
                }
            }
        } else {
            if (loading && playlists.isEmpty()) {
                item {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            }
            error?.let { message ->
                item {
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                        Text(
                            text = message,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        if (!paused && !loading) TextButton(onClick = { reload++ }) { Text("Retry") }
                    }
                }
            }
            item {
                Text(
                    text = "Playlists · Albums · Artists",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
            }
            // Liked Songs is a normal playlist row here — never pinned or
            // sorted to the top as a hero. The library fetch prepends it, so
            // it is moved after the account's own playlists (stable order).
            items(
                playlists.ifEmpty { listOf(SpotifyPlaylist(SpotifyLibrary.LIKED_ID, "Liked Songs", null, null)) }
                    .distinctBy { it.id }.sortedBy { it.id == SpotifyLibrary.LIKED_ID },
                key = { it.id },
            ) { item ->
                LibraryRow(
                    title = item.name,
                    subtitle = item.owner.orEmpty(),
                    imageUrl = if (item.id == SpotifyLibrary.LIKED_ID) null else item.imageUrl,
                    liked = item.id == SpotifyLibrary.LIKED_ID,
                    onClick = { onOpenPlaylist(item) },
                )
            }
        }
    }
}

@Composable
private fun LibraryRow(
    title: String,
    subtitle: String,
    imageUrl: String?,
    liked: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (liked) {
            val isLight = MaterialTheme.colorScheme.background.red > 0.5f
            androidx.compose.foundation.Image(
                painter = androidx.compose.ui.res.painterResource(R.drawable.wavr_mark_silver_android),
                contentDescription = null, contentScale = ContentScale.Fit,
                colorFilter = if (isLight) androidx.compose.ui.graphics.ColorFilter.tint(androidx.compose.ui.graphics.Color(0xFF0A0A0D)) else null,
                modifier = Modifier.size(52.dp).wavrGlass(RoundedCornerShape(15.dp)).padding(7.dp),
            )
        } else DotArtworkImage(
            model = imageUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)),
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
