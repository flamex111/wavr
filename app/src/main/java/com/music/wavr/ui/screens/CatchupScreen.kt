package com.music.wavr.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.music.wavr.data.settings.AppSettings
import com.music.wavr.data.spotify.SpotifyCatchup
import com.music.wavr.data.spotify.SpotifyPlayMirror

/** One play the mirror missed and Catchup still owes Spotify. */
data class CatchupMissedPlay(
    val title: String,
    val artist: String,
    /** How long it was actually listened to — what gets sent, no more. */
    val listenedSeconds: Int,
    val artworkUrl: String? = null,
)

/**
 * Spotify Catchup (Spotishit 2.2.1, in wavr's black-gold): the plays the
 * mirror missed, waiting to be sent, and the listener's three switches
 * over the sending. The queue itself is the mirror backend's — it hands
 * this screen [missedPlays]; with none, the page is the reference's
 * "Nothing to send" state. Toggles are [AppSettings] flows the backend
 * reads: catchupEnabled, catchupMobileData, catchupLeaveAds.
 */
@Composable
fun CatchupScreen(
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    missedPlays: List<CatchupMissedPlay>? = null,
) {
    val queued by SpotifyCatchup.pending.collectAsStateWithLifecycle()
    val missedPlays = missedPlays ?: queued.map { play ->
        CatchupMissedPlay(
            title = "Missed play",
            artist = "Waiting to send to Spotify",
            listenedSeconds = (play.listenedMs / 1000L).toInt(),
        )
    }
    val enabled by AppSettings.catchupEnabled.collectAsStateWithLifecycle()
    val mobileData by AppSettings.catchupMobileData.collectAsStateWithLifecycle()
    val leaveAds by AppSettings.catchupLeaveAds.collectAsStateWithLifecycle()
    val mirrorState by SpotifyPlayMirror.state.collectAsStateWithLifecycle()
    val catchupState by SpotifyCatchup.state.collectAsStateWithLifecycle()
    val gold = Color(0xFFD4AF37)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        item {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(gold.copy(alpha = 0.16f))
                            .border(1.dp, gold.copy(alpha = 0.55f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.History,
                            contentDescription = null,
                            tint = gold,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(
                            text = "Spotify Catchup",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = when {
                                catchupState == SpotifyCatchup.State.CATCHING_UP ->
                                    "Sending a missed play now"
                                catchupState == SpotifyCatchup.State.WAITING_WIFI ->
                                    "Waiting for Wi-Fi to send"
                                catchupState == SpotifyCatchup.State.WAITING ->
                                    "Waiting to send when playback is idle"
                                else -> when (mirrorState) {
                                    SpotifyPlayMirror.State.OFF -> "Mirror is off"
                                    SpotifyPlayMirror.State.NEEDS_LOGIN -> "Sign in to Spotify first"
                                    SpotifyPlayMirror.State.READY -> "Mirror ready"
                                    SpotifyPlayMirror.State.COUNTING -> "Counting this play"
                                }
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "Plays Spotify missed — offline, busy, or the app was " +
                        "closed — are sent afterwards, so your listening still counts.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(18.dp))
            }
        }

        if (missedPlays.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant,
                            RoundedCornerShape(20.dp),
                        )
                        .padding(horizontal = 20.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(gold.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = null,
                            tint = gold,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = "Nothing to send",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Every play has reached Spotify. Missed plays " +
                            "will wait here until they can be sent.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(22.dp))
            }
        } else {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Waiting to send · ${missedPlays.size}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    androidx.compose.material3.TextButton(
                        onClick = { SpotifyPlayMirror.catchupNow() },
                        enabled = enabled && catchupState != SpotifyCatchup.State.CATCHING_UP,
                    ) {
                        Text(
                            text = "Catch up now",
                            color = gold,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
            items(missedPlays, key = { it.title + it.artist + it.listenedSeconds }) { play ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    AsyncImage(
                        model = play.artworkUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = play.title,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = play.artist,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = "${play.listenedSeconds / 60}:" +
                            "%02d".format(play.listenedSeconds % 60),
                        style = MaterialTheme.typography.bodyMedium,
                        color = gold,
                    )
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }

        item {
            Column(Modifier.padding(horizontal = 20.dp)) {
                CatchupToggle(
                    title = "Catchup",
                    subtitle = "Send missed plays to Spotify when they can go.",
                    checked = enabled,
                    onCheckedChange = AppSettings::setCatchupEnabled,
                )
                CatchupToggle(
                    title = "Use mobile data",
                    subtitle = "Send on mobile data too. Off waits for Wi-Fi.",
                    checked = mobileData,
                    enabled = enabled,
                    onCheckedChange = AppSettings::setCatchupMobileData,
                )
                CatchupToggle(
                    title = "Leave out advertisements",
                    subtitle = "Advertisements are never sent as listening.",
                    checked = leaveAds,
                    enabled = enabled,
                    onCheckedChange = AppSettings::setCatchupLeaveAds,
                )
                Spacer(Modifier.height(18.dp))
                Text(
                    text = "Sent for as long as you listened. Never twice.",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = gold,
                )
                Spacer(Modifier.height(28.dp))
            }
        }
    }
}

@Composable
private fun CatchupToggle(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(14.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
        )
    }
}
