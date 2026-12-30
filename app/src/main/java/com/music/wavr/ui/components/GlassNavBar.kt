/*
 * The bar's structure and its inline/expanded behaviour are
 * EchoMusicApp/Echo-Music's AppFloatingNavBar + FloatingMiniPlayer (GPL-3.0),
 * over the FloatingTabBar vendored in [com.music.wavr.ui.components.floatingtabbar].
 * Wavr's own tabs, song model, transport and haptics are wired through it in
 * place of Echo's Screens routing and PlayerConnection.
 */
@file:OptIn(ExperimentalSharedTransitionApi::class)

package com.music.wavr.ui.components

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.zIndex
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.wavr.R
import com.music.wavr.data.model.Song
import com.music.wavr.data.settings.AppSettings
import com.music.wavr.ui.components.floatingtabbar.FloatingTabBar
import com.music.wavr.ui.components.floatingtabbar.FloatingTabBarDefaults
import com.music.wavr.ui.components.floatingtabbar.FloatingTabBarScrollConnection
import com.music.wavr.ui.haptics.Haptic
import com.music.wavr.ui.theme.WavrGlass
import com.music.wavr.ui.theme.rememberArtworkPalette
import com.music.wavr.ui.haptics.rememberHaptics
import com.music.wavr.playback.MusicOnlyPlayback
import com.music.wavr.ui.player.PlayerDock
import com.music.wavr.ui.player.rememberPlayerSkipMotion
import com.music.wavr.ui.player.PlayerPlayPauseGlyph
import com.music.wavr.ui.player.rememberPlayerPlayPauseMotion
import com.music.wavr.ui.player.AndroidMusicVideo
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.fillMaxSize

/**
 * The liquid glass navigation bar: the iOS 26 shape where the now playing
 * controls and the tabs are one component rather than two stacked bars.
 *
 * Expanded, it is a full width now playing pill sitting over the tab pill, with
 * Search as the pill's last tab. Scrolling down collapses it inline — the tabs
 * fold down to just the selected one, the now playing controls narrow into the
 * gap between it and Search, and the whole thing becomes a single row the width
 * of the screen. Scrolling back up expands it. The fold is driven by
 * [scrollConnection], which the page's scroll has to be dispatched into for any
 * of this to move; see MainActivity's `nestedScroll`.
 *
 * Every surface here samples the app backdrop through [Modifier.liquidGlass], so
 * this is only ever used where that is supported and switched on — off either,
 * MainActivity draws [MiniPlayer] and [FloatingBottomBar] instead.
 *
 * [song] null means nothing is playing, and the accessory is simply absent: the
 * bar is then the tab pill and Search alone, and the collapse still works.
 */
@Composable
fun GlassNavBar(
    tabs: List<BottomTab>,
    selectedIndex: Int,
    onTabSelected: (Int) -> Unit,
    scrollConnection: FloatingTabBarScrollConnection,
    song: Song?,
    isPlaying: Boolean,
    isLoading: Boolean,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onExpand: () -> Unit,
    /** @see com.music.wavr.data.listentogether.ListenTogether.State.controlsLocked */
    controlsLocked: Boolean = false,
    onBlockedControl: () -> Unit = {},
    /** Where the player's artwork lands when it closes into this bar. */
    dock: PlayerDock? = null,
    /** Dragging the bar's player up into the full player. */
    pull: MiniPlayerPull? = null,
    /** False while the expanded player covers either accessory density. */
    animationsActive: Boolean = true,
    modifier: Modifier = Modifier,
    /** Called when the user taps the currently active tab (scroll-to-top). */
    onActiveTabTap: () -> Unit = {},
    autoMixArtwork: (@Composable (String?, Modifier) -> Unit)? = null,
) {
    // Held for the same reason [tabs] is. The glass factory below closes over
    // this shape, and a fresh RoundedCornerShape each pass means a fresh factory
    // lambda, which the tab bar sees as a changed argument and recomposes on.
    val pillShape = remember { RoundedCornerShape(percent = 50) }
    val contentColor = glassContentColor()
    // Reference layout: nav + mini player wear the playing album's
    // colours as tinted glass, accent on the selected tab.
    val navPalette = rememberArtworkPalette(rememberRemoteArtworkUrl(song))
    val selectedColor = if (song != null) navPalette.accent else contentColor
    val unselectedColor = contentColor.copy(alpha = 0.58f)
    val haptics = rememberHaptics()

    // The tab content lambdas below are captured once per contentKey and held
    // until it changes, so a click handler that reached back to this call's
    // `onTabSelected` would go stale the moment anything it closes over moved.
    // Held through a state that is always current instead, which also keeps the
    // handler out of the key.
    val currentOnTabSelected by rememberUpdatedState(onTabSelected)

    // Search is the odd one out when collapsed: a circle of its own at the end
    // of the row. It is the last tab in Wavr's order, which is where the
    // shape wants it anyway. Expanded, it is folded back into the pill.
    val standaloneIndex = tabs.lastIndex

    // A factory, not a value — see the note in FloatingTabBar's header. Each of
    // the three surfaces gets its own glass modifier and so its own shape cache.
    // The theme's own glass tint, as the liquid top bar has it — no white wash.
    // Keep this on one line exactly as written: the CI Velora round-nav
    // patch anchors on this line and inserts the round glass bar after it.
    val orbShape = remember { RoundedCornerShape(percent = 50) }
    val glassSurface: @Composable () -> Modifier = { Modifier.liquidGlass(shape = pillShape) }
    val accent = if (song != null) navPalette.accent else if (contentColor.red > 0.5f) Color(0xFFE8F1F8) else Color(0xFF1A2A3B)
    val isDarkGlass = contentColor.red > 0.5f
    val inline = scrollConnection.isInline && song != null

    Column(
        modifier = modifier
            .windowInsetsPadding(floatingBarInsets)
            .padding(horizontal = NAV_BAR_GUTTER)
            .padding(bottom = 10.dp)
            .fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        androidx.compose.animation.AnimatedContent(
            targetState = inline,
            transitionSpec = {
                (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220)) +
                    androidx.compose.animation.scaleIn(
                        initialScale = 0.94f,
                        animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
                    )) togetherWith (
                    androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(160)) +
                        androidx.compose.animation.scaleOut(
                            targetScale = 0.94f,
                            animationSpec = androidx.compose.animation.core.tween(160),
                        )
                    )
            },
            contentAlignment = Alignment.BottomCenter,
            label = "wavrOrbMorph",
        ) { collapsed ->
            if (collapsed && song != null) {
                // Collapsed morph (AZ9dCiIm style): [Active/Home orb] [Mini Player pill] [Search orb]
                val leadIndex = if (selectedIndex in 0 until standaloneIndex) selectedIndex else 0
                val leadTab = tabs.getOrNull(leadIndex)
                val searchTab = tabs.getOrNull(standaloneIndex)
                Row(
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (leadTab != null) {
                        WavrGlassOrbButton(
                            tab = leadTab,
                            isSelected = true,
                            accent = accent,
                            contentColor = contentColor,
                            isDarkGlass = isDarkGlass,
                            navWash = navPalette.wash,
                            orbShape = orbShape,
                            size = 50.dp,
                            onClick = {
                                if (selectedIndex == leadIndex) onActiveTabTap() else haptics.play(Haptic.Select)
                                currentOnTabSelected(leadIndex)
                            },
                        )
                    }
                    GlassNowPlaying(
                        song = song,
                        isInline = true,
                        isPlaying = isPlaying,
                        isLoading = isLoading,
                        animationsActive = animationsActive,
                        contentColor = contentColor,
                        onPlayPause = onPlayPause,
                        onNext = onNext,
                        onPrevious = onPrevious,
                        onExpand = onExpand,
                        controlsLocked = controlsLocked,
                        onBlockedControl = onBlockedControl,
                        dock = dock,
                        pull = pull,
                        modifier = Modifier
                            .weight(1f)
                            .then(glassSurface()),
                        autoMixArtwork = autoMixArtwork,
                    )
                    if (searchTab != null) {
                        WavrGlassOrbButton(
                            tab = searchTab,
                            isSelected = selectedIndex == standaloneIndex,
                            accent = accent,
                            contentColor = contentColor,
                            isDarkGlass = isDarkGlass,
                            navWash = navPalette.wash,
                            orbShape = orbShape,
                            size = 50.dp,
                            onClick = {
                                if (selectedIndex == standaloneIndex) onActiveTabTap() else haptics.play(Haptic.Select)
                                currentOnTabSelected(standaloneIndex)
                            },
                        )
                    }
                }
            } else {
                // Expanded resting dock (user-loved layout): full mini-player above 4 sculpted liquid-glass orbs
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (song != null) {
                        GlassNowPlaying(
                            song = song,
                            isInline = false,
                            isPlaying = isPlaying,
                            isLoading = isLoading,
                            animationsActive = animationsActive,
                            contentColor = contentColor,
                            onPlayPause = onPlayPause,
                            onNext = onNext,
                            onPrevious = onPrevious,
                            onExpand = onExpand,
                            controlsLocked = controlsLocked,
                            onBlockedControl = onBlockedControl,
                            dock = dock,
                            pull = pull,
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(glassSurface()),
                            autoMixArtwork = autoMixArtwork,
                        )
                        Spacer(Modifier.size(10.dp))
                    }
                    Row(
                        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(vertical = 2.dp),
                    ) {
                        tabs.forEachIndexed { index, tab ->
                            val isSelected = index == selectedIndex
                            WavrGlassOrbButton(
                                tab = tab,
                                isSelected = isSelected,
                                accent = accent,
                                contentColor = contentColor,
                                isDarkGlass = isDarkGlass,
                                navWash = navPalette.wash,
                                orbShape = orbShape,
                                size = 50.dp,
                                onClick = {
                                    if (isSelected) {
                                        onActiveTabTap()
                                    } else {
                                        haptics.play(Haptic.Select)
                                    }
                                    currentOnTabSelected(index)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WavrGlassOrbButton(
    tab: BottomTab,
    isSelected: Boolean,
    accent: Color,
    contentColor: Color,
    isDarkGlass: Boolean,
    navWash: Color,
    orbShape: RoundedCornerShape,
    size: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
) {
    val orbScale by animateFloatAsState(
        targetValue = if (isSelected) 1.08f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "wavrOrbScale",
    )
    val tint = if (isSelected) accent else contentColor.copy(alpha = if (isDarkGlass) 0.78f else 0.72f)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .graphicsLayer {
                scaleX = orbScale
                scaleY = orbScale
            }
            .then(Modifier.liquidGlass(shape = orbShape))
            .background(
                brush = when {
                    isSelected && isDarkGlass -> androidx.compose.ui.graphics.Brush.linearGradient(
                        listOf(
                            accent.copy(alpha = 0.30f),
                            navWash.copy(alpha = 0.36f),
                            Color.White.copy(alpha = 0.10f),
                        ),
                    )
                    isSelected -> androidx.compose.ui.graphics.Brush.linearGradient(
                        listOf(
                            Color.White.copy(alpha = 0.78f),
                            accent.copy(alpha = 0.22f),
                        ),
                    )
                    isDarkGlass -> androidx.compose.ui.graphics.Brush.linearGradient(
                        listOf(
                            Color.White.copy(alpha = 0.16f),
                            Color(0xFF0A1018).copy(alpha = 0.38f),
                        ),
                    )
                    else -> androidx.compose.ui.graphics.Brush.linearGradient(
                        listOf(
                            Color.White.copy(alpha = 0.68f),
                            Color(0xFFD8E3EE).copy(alpha = 0.42f),
                        ),
                    )
                },
                shape = orbShape,
            )
            .border(
                width = if (isSelected) 1.2.dp else 0.85.dp,
                brush = androidx.compose.ui.graphics.Brush.linearGradient(
                    when {
                        isSelected && isDarkGlass -> listOf(
                            Color.White.copy(alpha = 0.82f),
                            accent.copy(alpha = 0.75f),
                            Color.White.copy(alpha = 0.20f),
                        )
                        isSelected -> listOf(
                            Color.White,
                            accent.copy(alpha = 0.55f),
                        )
                        isDarkGlass -> listOf(
                            Color.White.copy(alpha = 0.42f),
                            Color.White.copy(alpha = 0.10f),
                        )
                        else -> listOf(
                            Color.White.copy(alpha = 0.92f),
                            Color.Black.copy(alpha = 0.10f),
                        )
                    },
                ),
                shape = orbShape,
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
    ) {
        Icon(
            imageVector = tab.icon,
            contentDescription = tab.label,
            tint = tint,
            modifier = Modifier.size(22.dp),
        )
        if (isSelected) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 5.dp)
                    .size(width = 10.dp, height = 2.5.dp)
                    .clip(orbShape)
                    .background(accent),
            )
        }
    }
}

/**
 * The now playing controls docked into [GlassNavBar] as its accessory.
 *
 * Two densities of the same row rather than two components, so the shared
 * element carrying it between the bar's states has one thing to interpolate:
 * [isInline] drops the skip button and draws the play button smaller. The
 * artwork and the type are the same at both, as they are in Apple's accessory,
 * which only changes width between its two placements.
 *
 * The content is [MiniPlayer]'s — same artwork, same transport, same haptics —
 * and not Echo's, which reaches into a player connection this app doesn't have.
 * The press response is Echo's, and belongs to the glass rather than the row:
 * a surface you can push on is the whole point of the material.
 */
@Composable
private fun GlassNowPlaying(
    song: Song,
    isInline: Boolean,
    isPlaying: Boolean,
    isLoading: Boolean,
    animationsActive: Boolean,
    contentColor: Color,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onExpand: () -> Unit,
    controlsLocked: Boolean,
    onBlockedControl: () -> Unit,
    dock: PlayerDock?,
    pull: MiniPlayerPull?,
    modifier: Modifier = Modifier,
    autoMixArtwork: (@Composable (String?, Modifier) -> Unit)?,
) {
    val haptics = rememberHaptics()
    val miniPalette = rememberArtworkPalette(rememberRemoteArtworkUrl(song))
    val pressSource = remember { MutableInteractionSource() }
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val nextMotion = rememberPlayerSkipMotion(active = animationsActive, reduceMotion = reduceAnimation)
    val playPauseMotion = rememberPlayerPlayPauseMotion(
        isPlaying = isPlaying,
        active = animationsActive && !isLoading,
        reduceMotion = reduceAnimation,
    )
    val isPressed by pressSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 1.04f else 1f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessHigh),
        label = "accessoryPressScale",
    )

    val titleStyle = MaterialTheme.typography.titleMedium.copy(
        fontSize = ACCESSORY_TITLE_SIZE,
        fontWeight = ACCESSORY_TITLE_WEIGHT,
        letterSpacing = ACCESSORY_TITLE_TRACKING,
    )
    val artistStyle = MaterialTheme.typography.bodyMedium.copy(
        fontSize = ACCESSORY_ARTIST_SIZE,
        letterSpacing = ACCESSORY_ARTIST_TRACKING,
    )
    val glyphSlot = if (isInline) 32.dp else 40.dp
    val glyphSize = if (isInline) 24.dp else EXPANDED_GLYPH_SIZE

    // Outer box, unclipped: the settled snow must overflow above the
    // pill. Inside the pill box it was clipped twice over — by the
    // accessory modifier's clip(accessoryShape) and by liquidGlass's
    // drawBackdrop shape — so no snow ever showed (1.12.4). The pill
    // box below keeps every gesture, the glass and the clip; the snow
    // is its sibling here, outside both clips.
    Box {
    Box(
        // Inline, the accessory is stretched to the row's height by the tab bar
        // (`fillMaxHeight` on a row measured at IntrinsicSize.Max), and this row
        // is shorter than that — the tab pill beside it, with a 28dp glyph in
        // 10dp of padding, is the tallest thing in the row and sets the height.
        // A Box defaults to TopStart, so the artwork and the transport sat a
        // couple of dp above the pill's centre line. Expanded the Box wraps its
        // content, so centring is a no-op there.
        contentAlignment = Alignment.Center,
        // The gestures and the tap belong to the whole glass surface, not the
        // row centred in it. Inline, that row is shorter than the pill it sits
        // in, and a pull started in the strip above or below it went nowhere —
        // on a bar only 48dp tall to begin with.
        modifier = Modifier
            // Outside the press scale, which it lifts along with everything else.
            .miniPlayerGestures(
                pull = pull,
                onNext = {
                    haptics.play(Haptic.SkipNext)
                    onNext()
                },
                onPrevious = {
                    haptics.play(Haptic.SkipPrevious)
                    onPrevious()
                },
                locked = controlsLocked,
                onBlocked = onBlockedControl,
            )
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .then(modifier)
            .background(
                androidx.compose.ui.graphics.Brush.linearGradient(
                    listOf(
                        miniPalette.wash.copy(alpha = 0.36f),
                        miniPalette.background.copy(alpha = 0.42f),
                        Color.White.copy(alpha = 0.08f),
                    ),
                ),
                RoundedCornerShape(percent = 50),
            )
            .border(
                width = 0.9.dp,
                brush = androidx.compose.ui.graphics.Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = 0.45f),
                        miniPalette.accent.copy(alpha = 0.24f),
                        Color.White.copy(alpha = 0.12f),
                    ),
                ),
                shape = RoundedCornerShape(percent = 50),
            )
            .clickable(
                interactionSource = pressSource,
                indication = null,
                onClick = onExpand,
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    // The artwork sits in the end of a capsule, which curves
                    // away from it; at 8dp its corner met the curve.
                    start = 16.dp,
                    end = if (isInline) 8.dp else 12.dp,
                    // Expanded, the 40dp play button and these come to the 48dp
                    // Apple's accessory is.
                    top = 4.dp,
                    bottom = 4.dp,
                ),
        ) {
            // A music video plays in the cover's place at its own 16:9, as in
            // the floating mini player; the full player takes it over when up.
            val showsPicture = song.isVideo && MusicOnlyPlayback.showsPicture(song.pictureVideoId ?: song.videoId)
            val artWidth by animateDpAsState(
                targetValue = if (showsPicture && !VideoThumbnails.square) ACCESSORY_ART_SIZE * (16f / 9f) else ACCESSORY_ART_SIZE,
                label = "glassMiniArtWidth",
            )
            Box(
                modifier = Modifier
                    .size(width = artWidth, height = ACCESSORY_ART_SIZE)
                    // Whichever of the two densities is on screen is the one
                    // the player flies to: only one is composed at rest.
                    .playerDockArt(dock, ACCESSORY_ART_CORNER)
                    .clip(RoundedCornerShape(ACCESSORY_ART_CORNER))
                    .border(
                        WavrGlass.edgeWidth, WavrGlass.edge,
                        RoundedCornerShape(ACCESSORY_ART_CORNER),
                    )
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                MiniPlayerArtwork(song, autoMixArtwork)
                if (showsPicture) {
                    AndroidMusicVideo(
                        // A converted row's own id is its audio; the picture
                        // is the upload it pinned.
                        videoId = song.pictureVideoId ?: song.videoId,
                        fit = false,
                        onRenderedChanged = {},
                        modifier = Modifier.fillMaxSize(),
                        priority = 0,
                    )
                }
            }
            Spacer(Modifier.width(if (isInline) 8.dp else 9.dp))
            // Title and artist at both densities, as Apple Music has them, in its
            // small, openly spaced type (see [ACCESSORY_TITLE_SIZE]). The inline
            // row shares its width with the tab pill and the Search circle, so
            // a long line fades out at its end, as Apple's does.
            Column(Modifier.weight(1f)) {
                val secondary = contentColor.copy(alpha = 0.68f)
                ExplicitSongTitle(
                    song = song,
                    style = titleStyle,
                    color = contentColor,
                    badgeColor = secondary,
                    fadeOverflow = true,
                )
                FadingLine(
                    text = song.artist,
                    style = artistStyle,
                    color = secondary,
                )
            }
            if (isLoading) {
                Box(Modifier.size(glyphSlot), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        color = contentColor,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(if (isInline) 18.dp else 20.dp),
                    )
                }
            } else {
                IconButton(
                    onClick = {
                        haptics.play(if (isPlaying) Haptic.Pause else Haptic.Resume)
                        playPauseMotion.onTap()
                        onPlayPause()
                    },
                    modifier = Modifier.size(glyphSlot),
                ) {
                    PlayerPlayPauseGlyph(
                        motion = playPauseMotion,
                        play = Icons.Rounded.PlayArrow,
                        pause = Icons.Rounded.Pause,
                        playPainter = rememberVectorPainter(Icons.Rounded.PlayArrow),
                        pausePainter = rememberVectorPainter(Icons.Rounded.Pause),
                        contentDescription = stringResource(if (isPlaying) R.string.pause else R.string.play),
                        tint = contentColor,
                        modifier = Modifier.size(glyphSize),
                    )
                }
            }
            // Dropped inline: the collapsed row is sharing its width with the
            // tab pill and the Search circle, and the title is what has to
            // survive that, not a second transport button.
            if (!isInline) {
                // Glyph centres 44dp apart, as Apple's are.
                Spacer(Modifier.width(4.dp))
                IconButton(
                    onClick = {
                        haptics.play(Haptic.SkipNext)
                        nextMotion.onTap()
                        onNext()
                    },
                    enabled = !controlsLocked,
                    modifier = Modifier.size(glyphSlot),
                ) {
                    MiniPlayerNextGlyph(
                        motion = nextMotion,
                        tint = contentColor.copy(alpha = if (controlsLocked) 0.3f else 1f),
                    )
                }
            }
        }
    }
    }
}

/** The collapsed row's margin at either side of the screen, and its items' spacing. */
private val INLINE_GUTTER = 28.dp
private val INLINE_SPACING = 14.dp

/**
 * Half the difference between the expanded tab row, 62dp, and the collapsed
 * one, 48 — a 28dp glyph in 10dp of padding — so the one folds onto the
 * other's centre line.
 */
private val INLINE_LIFT = 7.dp

/**
 * The accessory's type, measured off Apple's, collapsed and expanded alike:
 * 13pt over 12pt, set looser than the scale's 16 and 14 as SF Pro Text spaces
 * these sizes — the title less so than measured, tuned by eye on device: in
 * Semibold +0.4 read loose and the cut's own spacing tight.
 */
private val ACCESSORY_TITLE_SIZE = 13.5.sp

/**
 * W700, which in this app's family draws the Semibold cut (see SFProDisplay):
 * Apple's accessory sets its title in Semibold, and the scale's W600 — the
 * Medium cut — read thin at 13sp.
 */
private val ACCESSORY_TITLE_WEIGHT = FontWeight.W700
private val ACCESSORY_TITLE_TRACKING = 0.15.sp
private val ACCESSORY_ARTIST_SIZE = 12.sp
private val ACCESSORY_ARTIST_TRACKING = 0.35.sp

/**
 * The accessory's artwork at both densities, and its corner. Grown past
 * Apple's 30pt so the cover carries the pill the way the reference
 * floating mini player's does; the 40dp transport slot still sets the
 * expanded row's height, so the bar does not grow with it.
 */
private val ACCESSORY_ART_SIZE = 34.dp
private val ACCESSORY_ART_CORNER = 8.dp

/** The expanded play glyph: its triangle about Apple's 15pt tall. */
private val EXPANDED_GLYPH_SIZE = 29.dp
