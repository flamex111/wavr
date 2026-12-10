package com.music.bitchord.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.playback.PlaybackPosition
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.delay

/**
 * Wavr's Dynamic Island: a small floating pill at the top of the screen that
 * mirrors whatever is playing, in the obsidian/champagne language of the
 * desktop theme. Written for wavr from the island *concept* (a compact
 * live-activity pill that springs open into mini controls) — no third-party
 * code or assets.
 *
 * It is deliberately a guest, not a second mini player: the bottom bar keeps
 * its job untouched. The island shows itself on a track change or a resume,
 * shrinks to artwork + equalizer bars after a few idle seconds, and leaves
 * altogether a few seconds after a pause. Tapping it springs it open into
 * seek / previous / play-pause / next / like; tapping the artwork or title
 * while open goes to the full player. Settings → Dynamic Island turns it
 * off outright (see [AppSettings.dynamicIsland]).
 */

/** Obsidian glass, matching the desktop theme's near-black ground. */
private val IslandGround = Color(0xF209090B)

/** Champagne, the desktop theme's accent. */
private val IslandAccent = Color(0xFFD8C3A5)

private val IslandText = Color.White
private val IslandSubText = Color.White.copy(alpha = 0.62f)

/** Idle seconds before the compact pill shrinks to artwork + bars. */
private const val ISLAND_SHRINK_MS = 5_000L

/** Idle seconds before an open island folds back down. */
private const val ISLAND_FOLD_MS = 9_000L

/** Paused seconds before the island leaves the screen. */
private const val ISLAND_LEAVE_MS = 4_000L

@Composable
fun DynamicIslandPlayer(
    song: Song,
    isPlaying: Boolean,
    isLoading: Boolean,
    /** Read only inside the expanded seek row, so its tick recomposes nothing else. */
    position: PlaybackPosition,
    durationMs: Long,
    liked: Boolean,
    controlsLocked: Boolean,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onToggleLike: () -> Unit,
    onOpenPlayer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()

    var visible by remember { mutableStateOf(true) }
    var expanded by remember { mutableStateOf(false) }
    var mini by remember { mutableStateOf(false) }
    // Bumped by every touch, so the idle timers below restart from the
    // listener's last interaction rather than from when the pill appeared.
    var interaction by remember { mutableIntStateOf(0) }

    val active = isPlaying || isLoading

    // A new track always announces itself, compact.
    LaunchedEffect(song.videoId) {
        visible = true
        expanded = false
        mini = false
    }

    LaunchedEffect(song.videoId, active, expanded, interaction) {
        if (!active) {
            delay(ISLAND_LEAVE_MS)
            expanded = false
            visible = false
        } else {
            visible = true
            if (expanded) {
                delay(ISLAND_FOLD_MS)
                expanded = false
                mini = true
            } else if (!mini) {
                delay(ISLAND_SHRINK_MS)
                mini = true
            }
        }
    }

    val shape = RoundedCornerShape(if (expanded) 28.dp else 50.dp)
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(220)) + slideInVertically(tween(320)) { -it / 2 },
        exit = fadeOut(tween(200)) + slideOutVertically(tween(260)) { -it / 2 },
        modifier = modifier,
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = if (expanded) 340.dp else 300.dp)
                .animateContentSize(
                    animationSpec = if (reduceAnimation) {
                        tween(160)
                    } else {
                        spring(
                            dampingRatio = 0.72f,
                            stiffness = Spring.StiffnessMediumLow,
                        )
                    },
                )
                .shadow(18.dp, shape, clip = false)
                .clip(shape)
                .background(IslandGround)
                .border(0.5.dp, IslandAccent.copy(alpha = 0.35f), shape)
                .clickable(enabled = !expanded) {
                    haptics.play(Haptic.Select)
                    interaction++
                    mini = false
                    expanded = true
                },
        ) {
            if (expanded) {
                IslandExpanded(
                    song = song,
                    isPlaying = isPlaying,
                    isLoading = isLoading,
                    position = position,
                    durationMs = durationMs,
                    liked = liked,
                    controlsLocked = controlsLocked,
                    reduceAnimation = reduceAnimation,
                    onPlayPause = {
                        interaction++
                        onPlayPause()
                    },
                    onNext = {
                        interaction++
                        onNext()
                    },
                    onPrevious = {
                        interaction++
                        onPrevious()
                    },
                    onSeekFraction = { fraction ->
                        interaction++
                        onSeekFraction(fraction)
                    },
                    onToggleLike = {
                        interaction++
                        onToggleLike()
                    },
                    onOpenPlayer = onOpenPlayer,
                    onCollapse = {
                        haptics.play(Haptic.Select)
                        interaction++
                        expanded = false
                        mini = true
                    },
                )
            } else if (mini) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IslandArtwork(song, 26.dp)
                    Spacer(Modifier.width(8.dp))
                    IslandEqBars(isPlaying = isPlaying, reduceAnimation = reduceAnimation)
                }
            } else {
                Row(
                    modifier = Modifier.padding(start = 8.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IslandArtwork(song, 30.dp)
                    Spacer(Modifier.width(9.dp))
                    Column(Modifier.weight(1f, fill = false)) {
                        Text(
                            text = song.title,
                            color = IslandText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = song.artist,
                            color = IslandSubText,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(9.dp))
                    IslandEqBars(isPlaying = isPlaying, reduceAnimation = reduceAnimation)
                    IslandGlyphButton(
                        icon = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        description = stringResource(if (isPlaying) R.string.pause else R.string.play),
                        loading = isLoading,
                        onClick = {
                            haptics.play(if (isPlaying) Haptic.Pause else Haptic.Resume)
                            interaction++
                            onPlayPause()
                        },
                    )
                    IslandGlyphButton(
                        icon = Icons.Rounded.SkipNext,
                        description = stringResource(R.string.widget_next),
                        enabled = !controlsLocked,
                        onClick = {
                            haptics.play(Haptic.SkipNext)
                            interaction++
                            onNext()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun IslandExpanded(
    song: Song,
    isPlaying: Boolean,
    isLoading: Boolean,
    position: PlaybackPosition,
    durationMs: Long,
    liked: Boolean,
    controlsLocked: Boolean,
    reduceAnimation: Boolean,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onToggleLike: () -> Unit,
    onOpenPlayer: () -> Unit,
    onCollapse: () -> Unit,
) {
    val haptics = rememberHaptics()
    Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onOpenPlayer),
            ) {
                IslandArtwork(song, 44.dp)
            }
            Spacer(Modifier.width(11.dp))
            Column(
                Modifier
                    .weight(1f)
                    .clickable(onClick = onOpenPlayer),
            ) {
                Text(
                    text = song.title,
                    color = IslandText,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = song.artist,
                    color = IslandSubText,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IslandEqBars(isPlaying = isPlaying, reduceAnimation = reduceAnimation)
            IslandGlyphButton(
                icon = Icons.Rounded.Close,
                description = stringResource(R.string.cancel),
                size = 30.dp,
                onClick = onCollapse,
            )
        }

        Spacer(Modifier.height(6.dp))
        IslandSeekRow(
            position = position,
            durationMs = durationMs,
            enabled = !controlsLocked,
            onSeekFraction = onSeekFraction,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IslandGlyphButton(
                icon = if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                description = stringResource(
                    if (liked) R.string.remove_from_liked else R.string.like,
                ),
                tint = if (liked) IslandAccent else IslandText,
                size = 40.dp,
                onClick = {
                    haptics.play(Haptic.Select)
                    onToggleLike()
                },
            )
            IslandGlyphButton(
                icon = Icons.Rounded.SkipPrevious,
                description = stringResource(R.string.widget_previous),
                enabled = !controlsLocked,
                size = 44.dp,
                onClick = {
                    haptics.play(Haptic.SkipPrevious)
                    onPrevious()
                },
            )
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(IslandAccent)
                    .clickable {
                        haptics.play(if (isPlaying) Haptic.Pause else Haptic.Resume)
                        onPlayPause()
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        color = IslandGround,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(22.dp),
                    )
                } else {
                    Icon(
                        imageVector = if (isPlaying) {
                            Icons.Rounded.Pause
                        } else {
                            Icons.Rounded.PlayArrow
                        },
                        contentDescription = stringResource(
                            if (isPlaying) R.string.pause else R.string.play,
                        ),
                        tint = IslandGround,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
            IslandGlyphButton(
                icon = Icons.Rounded.SkipNext,
                description = stringResource(R.string.widget_next),
                enabled = !controlsLocked,
                size = 44.dp,
                onClick = {
                    haptics.play(Haptic.SkipNext)
                    onNext()
                },
            )
            // Balances the like button so the transport stays centred.
            Spacer(Modifier.size(40.dp))
        }
    }
}

/**
 * The seek row, in its own composable so the playhead's twice-a-second tick
 * recomposes this row alone — the same isolation [PlaybackPosition] asks for
 * everywhere else.
 */
@Composable
private fun IslandSeekRow(
    position: PlaybackPosition,
    durationMs: Long,
    enabled: Boolean,
    onSeekFraction: (Float) -> Unit,
) {
    var scrubbing by remember { mutableStateOf<Float?>(null) }
    val played = if (durationMs > 0L) {
        (position.positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val shown = scrubbing ?: played
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = islandTime((shown * durationMs).toLong()),
            color = IslandSubText,
            fontSize = 10.sp,
        )
        Slider(
            value = shown,
            onValueChange = { scrubbing = it },
            onValueChangeFinished = {
                scrubbing?.let(onSeekFraction)
                scrubbing = null
            },
            enabled = enabled && durationMs > 0L,
            colors = SliderDefaults.colors(
                thumbColor = IslandAccent,
                activeTrackColor = IslandAccent,
                inactiveTrackColor = Color.White.copy(alpha = 0.22f),
                disabledThumbColor = IslandAccent.copy(alpha = 0.4f),
                disabledActiveTrackColor = IslandAccent.copy(alpha = 0.4f),
                disabledInactiveTrackColor = Color.White.copy(alpha = 0.12f),
            ),
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp),
        )
        Text(
            text = islandTime(durationMs),
            color = IslandSubText,
            fontSize = 10.sp,
        )
    }
}

@Composable
private fun IslandArtwork(song: Song, size: androidx.compose.ui.unit.Dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(size / 4))
            .background(Color.White.copy(alpha = 0.10f)),
    ) {
        // The mini player's own artwork loader, so the island, the bar and
        // the player never disagree about which cover a track wears.
        MiniPlayerArtwork(song, null)
    }
}

/** Four champagne bars breathing while music plays; still when it doesn't. */
@Composable
private fun IslandEqBars(isPlaying: Boolean, reduceAnimation: Boolean) {
    val phase = if (isPlaying && !reduceAnimation) {
        val transition = rememberInfiniteTransition(label = "islandEq")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "islandEqPhase",
        )
        value
    } else {
        0f
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.height(16.dp),
    ) {
        for (bar in 0 until 4) {
            val level = if (isPlaying && !reduceAnimation) {
                0.35f + 0.65f * (0.5f + 0.5f * sin(phase + bar * 1.35f))
            } else if (isPlaying) {
                0.7f
            } else {
                0.3f
            }
            Box(
                Modifier
                    .width(3.dp)
                    .height((4f + 12f * level).dp)
                    .clip(RoundedCornerShape(50))
                    .background(IslandAccent.copy(alpha = if (isPlaying) 1f else 0.45f)),
            )
        }
    }
}

@Composable
private fun IslandGlyphButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    tint: Color = IslandText,
    size: androidx.compose.ui.unit.Dp = 36.dp,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.size(size),
    ) {
        if (loading) {
            CircularProgressIndicator(
                color = tint,
                strokeWidth = 2.dp,
                modifier = Modifier.size(18.dp),
            )
        } else {
            Icon(
                imageVector = icon,
                contentDescription = description,
                tint = tint.copy(alpha = if (enabled) 1f else 0.3f),
                modifier = Modifier.size(size * 0.62f),
            )
        }
    }
}

private fun islandTime(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSeconds = ms / 1_000L
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "%d:%02d".format(minutes, seconds)
}
