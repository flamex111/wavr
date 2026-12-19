package com.music.wavr.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.music.bitchord.data.sources.lossless.LosslessProvider
import com.music.wavr.desktop.WavrDesktopLossless
import com.music.wavr.desktop.storage.DesktopPlayerEngine
import com.music.wavr.desktop.storage.DesktopEchoPreferences
import com.music.wavr.desktop.storage.PlayerEnginePreference
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.wavr.desktop.player.MpvStatus
import com.music.wavr.desktop.storage.DesktopSettings
import com.music.wavr.desktop.storage.WavrThemeMode
import com.music.wavr.desktop.theme.WavrFonts
import com.music.wavr.desktop.theme.WavrThemeTokens
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    settings: DesktopSettings,
    mpvStatus: MpvStatus,
    onSelectTheme: (WavrThemeMode) -> Unit,
    onSelectQuality: (Int) -> Unit,
    onMpvPathChange: (String) -> Unit,
    onRedetectMpv: () -> Unit,
    onToggleGapless: (Boolean) -> Unit,
    onToggleAutoplay: (Boolean) -> Unit,
    onSpotifySpdcChange: (String) -> Unit = {},
    onToggleSpotifyPrimary: (Boolean) -> Unit = {},
) {
    val colors = WavrThemeTokens.colors

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 36.dp, end = 36.dp, top = 12.dp, bottom = 100.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        // Appearance: Obsidian vs Bone
        item {
            SettingsCard(title = "Appearance") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    ThemePreviewCard(
                        name = "Obsidian",
                        subtitle = "Pure black · warm champagne",
                        bgColor = Color(0xFF09090B),
                        accentColor = Color(0xFFD8C3A5),
                        textColor = Color(0xFFF6F3EC),
                        selected = settings.theme == WavrThemeMode.OBSIDIAN,
                        onClick = { onSelectTheme(WavrThemeMode.OBSIDIAN) },
                        modifier = Modifier.weight(1f),
                    )
                    ThemePreviewCard(
                        name = "Bone",
                        subtitle = "Warm cream · charcoal ink",
                        bgColor = Color(0xFFF6F3EC),
                        accentColor = Color(0xFF9B7E52),
                        textColor = Color(0xFF141413),
                        selected = settings.theme == WavrThemeMode.BONE,
                        onClick = { onSelectTheme(WavrThemeMode.BONE) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // Audio Engine (mpv) & Quality
        item {
            SettingsCard(title = "Playback & mpv Engine") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.backgroundElevated)
                        .border(1.dp, colors.divider, RoundedCornerShape(14.dp))
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = if (mpvStatus.available) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = if (mpvStatus.available) colors.success else colors.error,
                        modifier = Modifier.size(20.dp),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = if (mpvStatus.available) "mpv ready" else "mpv not detected",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                        )
                        Text(
                            text = mpvStatus.versionLine ?: mpvStatus.installHint,
                            fontSize = 11.sp,
                            color = colors.textSecondary,
                        )
                    }
                    Text(
                        text = "Re-check",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.accent,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.accentMuted)
                            .clickable(onClick = onRedetectMpv)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }

                Spacer(Modifier.height(14.dp))

                Text("Custom mpv executable path (optional)", fontSize = 12.sp, color = colors.textSecondary)
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surfaceElevated)
                        .border(1.dp, colors.divider, RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (settings.mpvCustomPath.isEmpty()) {
                        Text("Auto-detected from app bundle or PATH", fontSize = 12.sp, color = colors.textTertiary)
                    }
                    BasicTextField(
                        value = settings.mpvCustomPath,
                        onValueChange = onMpvPathChange,
                        singleLine = true,
                        textStyle = TextStyle(fontFamily = WavrFonts.sans, fontSize = 12.sp, color = colors.textPrimary),
                        cursorBrush = SolidColor(colors.accent),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Spacer(Modifier.height(16.dp))

                Text("Audio Quality", fontSize = 12.sp, color = colors.textSecondary)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        128 to "128 kbps",
                        256 to "256 kbps",
                        Int.MAX_VALUE to "Best Available",
                    ).forEach { (kbps, label) ->
                        val active = settings.audioQualityKbps == kbps
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (active) colors.accent else colors.pillBackground)
                                .border(1.dp, if (active) colors.accent else colors.divider, CircleShape)
                                .clickable { onSelectQuality(kbps) }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = label,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (active) colors.onAccent else colors.textSecondary,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                SettingsSwitchRow(
                    title = "Gapless playback",
                    subtitle = "Seamless track transitions inside mpv",
                    checked = settings.gaplessEnabled,
                    onCheckedChange = onToggleGapless,
                )
                SettingsSwitchRow(
                    title = "Autoplay radio",
                    subtitle = "Extend queue with related tracks",
                    checked = settings.autoplayEnabled,
                    onCheckedChange = onToggleAutoplay,
                )
            }
        }

        // Spotify primary catalogue (1.11.44). No in-app login window on
        // desktop yet: paste the sp_dc cookie from open.spotify.com.
        item {
            SettingsCard(title = "Spotify") {
                Text(
                    "Spotify session cookie (sp_dc) — from open.spotify.com in your browser",
                    fontSize = 12.sp,
                    color = colors.textSecondary,
                )
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surfaceElevated)
                        .border(1.dp, colors.divider, RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (settings.spotifySpdc.isEmpty()) {
                        Text(
                            "Not connected — paste sp_dc to connect Spotify",
                            fontSize = 12.sp,
                            color = colors.textTertiary,
                        )
                    }
                    BasicTextField(
                        value = settings.spotifySpdc,
                        onValueChange = onSpotifySpdcChange,
                        singleLine = true,
                        textStyle = TextStyle(
                            fontFamily = WavrFonts.sans,
                            fontSize = 12.sp,
                            color = colors.textPrimary,
                        ),
                        cursorBrush = SolidColor(colors.accent),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.height(14.dp))
                SettingsSwitchRow(
                    title = "Spotify is the catalogue",
                    subtitle = "Home and Search come from Spotify when connected. " +
                        "Convert plays the artist's official video.",
                    checked = settings.spotifyPrimaryCatalog,
                    onCheckedChange = onToggleSpotifyPrimary,
                )
            }
        }

        // Lossless sources: no verification step is shown — sessions
        // renew silently, as on Android. The switch is the session.
        // Order: Qobuz, Tidal, Monochrome (1.11.44).
        item {
            SettingsCard(title = "Lossless Sources") {
                // FLAC Bridge Multi: the addon/multi-source host is
                // phone-only today; desktop has no bridge to configure,
                // so this row labels that honestly instead of faking a
                // toggle. Qobuz/Tidal/Monochrome below are desktop's
                // lossless sources; auto-download is phone-only too.
                Text(
                    "FLAC Bridge Multi — addon/multi sources are configured on the phone app; " +
                        "desktop has no bridge host yet.",
                    fontSize = 12.sp, color = colors.textSecondary,
                )
                LosslessSourceRow(provider = LosslessProvider.Qobuz)
                LosslessSourceRow(provider = LosslessProvider.Tidal)
                // Monochrome: third lossless source, independent of the
                // Tidal/Qobuz sessions above.
                val monochromeEnabled by DesktopEchoPreferences.monochromeEnabled.collectAsState()
                SettingsSwitchRow(
                    title = "Monochrome",
                    subtitle = "Lossless FLAC · no verification needed",
                    checked = monochromeEnabled,
                    onCheckedChange = DesktopEchoPreferences::setMonochromeEnabled,
                )
                // NoteBurner AAC256 (not lossless), after the FLAC trio as on
                // phone. No backend is bundled on desktop and desktop has no
                // addon host yet, so this is labelled, not a fake toggle.
                Text(
                    "NoteBurner — AAC 256 kbps (not lossless) · no backend bundled " +
                        "on desktop yet; configure it in the phone app's Sources.",
                    fontSize = 12.sp, color = colors.textSecondary,
                )
            }
        }

        // Player engine: FFmpeg in-process by default (as in BitChord Desktop
        // Revived); mpv and JavaFX stay available. Applies from the next
        // track; a picked engine that cannot start falls through to the rest.
        item {
            SettingsCard(title = "Player") {
                var pickedEngine by remember { mutableStateOf(PlayerEnginePreference.current) }
                DesktopPlayerEngine.entries.forEach { engine ->
                    val selected = pickedEngine == engine
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) colors.accentMuted else colors.backgroundElevated)
                            .border(
                                1.dp,
                                if (selected) colors.accent else colors.divider,
                                RoundedCornerShape(14.dp),
                            )
                            .clickable {
                                pickedEngine = engine
                                PlayerEnginePreference.select(engine)
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .border(2.dp, if (selected) colors.accent else colors.divider, CircleShape)
                                .background(if (selected) colors.accent else Color.Transparent),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = engine.label,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary,
                            )
                            Text(
                                text = engine.subtitle,
                                fontSize = 11.sp,
                                color = colors.textSecondary,
                            )
                        }
                        if (selected) {
                            Text(
                                text = "Next track",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.accent,
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Text(
                    text = "Applies from the next track. If the picked player cannot start, wavr falls back to the others instead of going silent.",
                    fontSize = 11.sp,
                    color = colors.textSecondary,
                )
            }
        }

        // Smart Crossmix + art transitions (Player Settings, as on phone).
        item {
            SettingsCard(title = "Crossmix & Art") {
                val crossmixStyle by DesktopEchoPreferences.crossmixStyle.collectAsState()
                val crossmixLength by DesktopEchoPreferences.crossmixLength.collectAsState()
                val crossmixStunts by DesktopEchoPreferences.crossmixStunts.collectAsState()
                val artwork by DesktopEchoPreferences.artwork.collectAsState()
                val fullBleedArtwork by DesktopEchoPreferences.fullBleedArtwork.collectAsState()
                // Tap-to-cycle choice rows, same shape as the switch rows.
                listOf(
                    Triple("Crossmix transition style", crossmixStyle.subtitle, crossmixStyle.label) to
                        { DesktopEchoPreferences.setCrossmixStyle(crossmixStyle.next()) },
                    Triple(
                        "Crossmix length",
                        "How long the transition overlaps the two tracks",
                        crossmixLength.label,
                    ) to { DesktopEchoPreferences.setCrossmixLength(crossmixLength.next()) },
                ).forEach { (row, onCycle) ->
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .clickable { onCycle() }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(row.first, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                            Text(row.second, fontSize = 11.sp, color = colors.textSecondary)
                        }
                        Text(row.third, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.accent)
                    }
                }
                SettingsSwitchRow(
                    title = "Crossmix DJ stunts",
                    subtitle = "Allow energy lifts, filter sweeps, echo and tape-stop transitions",
                    checked = crossmixStunts,
                    onCheckedChange = DesktopEchoPreferences::setCrossmixStunts,
                )
                val animatedArtwork by DesktopEchoPreferences.animatedArtwork.collectAsState()
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .clickable { DesktopEchoPreferences.setAnimatedArtwork(!animatedArtwork) }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Artwork style", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                        Text(
                            if (animatedArtwork) "Animated: 5-second looping artwork, Apple Music style"
                            else "Simple: still album artwork",
                            fontSize = 11.sp, color = colors.textSecondary,
                        )
                    }
                    Text(
                        if (animatedArtwork) "Animated" else "Simple",
                        fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.accent,
                    )
                }
                SettingsSwitchRow(
                    title = "Full-screen album art",
                    subtitle = "Album art and animated clips fill the player, fading into the background",
                    checked = fullBleedArtwork,
                    onCheckedChange = DesktopEchoPreferences::setFullBleedArtwork,
                )
                SettingsSwitchRow(
                    title = "Art transition",
                    subtitle = "Smoothly blends cover art between tracks during AutoMix",
                    checked = artwork.artTransition,
                    onCheckedChange = DesktopEchoPreferences::setArtTransition,
                )
                SettingsSwitchRow(
                    title = "Mini-player art transition",
                    subtitle = "Shows artwork transitions in the mini-player during AutoMix",
                    checked = artwork.miniPlayerTransition,
                    onCheckedChange = DesktopEchoPreferences::setMiniPlayerTransition,
                )
            }
        }

        // Keyboard shortcuts
        item {
            SettingsCard(title = "Keyboard Shortcuts") {
                val shortcuts = listOf(
                    "Space" to "Play / Pause",
                    "Ctrl / ⌘ + ←  /  →" to "Seek backward / forward 5 seconds",
                    "Ctrl / ⌘ + ↑  /  ↓" to "Volume up / down",
                    "Ctrl / ⌘ + F" to "Jump to Search",
                    "Ctrl / ⌘ + L" to "Toggle Now Playing & Word-Synced Lyrics",
                    "Ctrl / ⌘ + Q" to "Toggle Queue drawer",
                    "Ctrl / ⌘ + M" to "Mute / Unmute",
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    shortcuts.forEach { (key, desc) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(desc, fontSize = 13.sp, color = colors.textSecondary)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.pillBackground)
                                    .border(1.dp, colors.divider, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            ) {
                                Text(key, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                            }
                        }
                    }
                }
            }
        }

        // About & GPL-3.0 licence
        item {
            SettingsCard(title = "About & License") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    WavrWordmark(fontSize = 26.sp)
                    Text("Desktop v1.10.1", fontSize = 13.sp, color = colors.textSecondary)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "wavr is a free, open-source music player released under the GNU General Public License v3.0 (GPL-3.0).",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = colors.textSecondary,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Repo: github.com/flamex111/wavr  ·  Discord: discord.gg/s6CJGHwfEP",
                    fontSize = 11.sp,
                    color = colors.accent,
                )
            }
        }
    }
}

/**
 * One broker-backed lossless source's switch, mirroring the Android sources
 * screen: no verification is asked of the listener — turning it on connects
 * silently and the session renews itself (see [WavrDesktopLossless.verify]);
 * the switch itself reads the session, so it turns back off on its own when
 * no session was granted or a held one is lost.
 */
@Composable
private fun LosslessSourceRow(provider: LosslessProvider) {
    val scope = rememberCoroutineScope()
    val verified by provider.session.verified.collectAsState()
    val expired by provider.session.expired.collectAsState()
    val until by provider.session.expiresAtMs.collectAsState()
    var verifying by remember { mutableStateOf(false) }
    val status = when {
        verifying -> "Lossless FLAC · connecting silently…"
        verified -> until?.let {
            "Lossless FLAC · session renews silently · until ${losslessVerifiedUntilText(it)}"
        } ?: "Lossless FLAC · session renews silently"
        expired -> "Lossless FLAC · no verification — session renews silently"
        else -> "Lossless FLAC · no verification — session renews silently"
    }
    SettingsSwitchRow(
        title = provider.label,
        subtitle = status,
        checked = verified || verifying,
        onCheckedChange = { on ->
            val target = WavrDesktopLossless.toggled(on, provider)
            if (target != null) {
                verifying = true
                scope.launch {
                    runCatching { WavrDesktopLossless.verify(target) }
                    verifying = false
                }
            }
        },
    )
}

/** A held lossless session's end, in the same format the Android sources row uses. */
private fun losslessVerifiedUntilText(epochMs: Long): String =
    java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
        .format(java.util.Date(epochMs))

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit,
) {
    val colors = WavrThemeTokens.colors
    Column(
        modifier = Modifier
            .widthIn(max = 760.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(colors.surface)
            .border(1.dp, colors.divider, RoundedCornerShape(22.dp))
            .padding(22.dp),
    ) {
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
        Spacer(Modifier.height(14.dp))
        content()
    }
}

@Composable
private fun ThemePreviewCard(
    name: String,
    subtitle: String,
    bgColor: Color,
    accentColor: Color,
    textColor: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = WavrThemeTokens.colors
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(bgColor)
            .border(if (selected) 2.dp else 1.dp, if (selected) colors.accent else colors.divider, shape)
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column {
            Text(name, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = textColor)
            Text(subtitle, fontSize = 11.sp, color = textColor.copy(alpha = 0.68f))
        }
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(accentColor),
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = WavrThemeTokens.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
            Text(subtitle, fontSize = 11.sp, color = colors.textSecondary)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onAccent,
                checkedTrackColor = colors.accent,
                uncheckedThumbColor = colors.textSecondary,
                uncheckedTrackColor = colors.pillBackground,
            ),
        )
    }
}
