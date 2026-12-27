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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.wavr.data.lyrics.LyricLine
import com.music.wavr.data.lyrics.LyricWord
import com.music.wavr.data.settings.AmbientColorMode
import com.music.wavr.data.settings.AmbientLightMode
import com.music.wavr.data.settings.AppSettings
import com.music.wavr.data.settings.LyricColorMode
import com.music.wavr.data.settings.LyricPosition
import com.music.wavr.data.settings.LyricStyle
import com.music.wavr.ui.player.KineticLyricsPreview
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private val CustomLyricSwatches = listOf(
    0xFFC9D6E2.toInt(), // Silver Ice
    0xFFFFFFFF.toInt(), // Pure White
    0xFF67E8F9.toInt(), // Cyan Mist
    0xFFA78BFA.toInt(), // Soft Violet
    0xFFF472B6.toInt(), // Rose Glow
    0xFFFBBF24.toInt(), // Warm Amber
    0xFF4ADE80.toInt(), // Mint
    0xFFFB7185.toInt(), // Coral
)

private val StyleFamilies = listOf("Default", "Kinetic Type", "Motion Scenes", "Magnetic", "Native Design")

private val DemoLyricsLines = listOf(
    LyricLine(
        timeMs = 0L,
        text = "Wait another minute under starlight",
        sungUntilMs = 2_800L,
        words = listOf(
            LyricWord(0L, 550L, "Wait"),
            LyricWord(550L, 1_150L, "another"),
            LyricWord(1_150L, 1_700L, "minute"),
            LyricWord(1_700L, 2_150L, "under"),
            LyricWord(2_150L, 2_800L, "starlight"),
        ),
    ),
    LyricLine(
        timeMs = 2_800L,
        text = "रात के सितारे दिल में प्यार लाएं",
        sungUntilMs = 6_000L,
        words = listOf(
            LyricWord(2_800L, 3_300L, "रात"),
            LyricWord(3_300L, 3_650L, "के"),
            LyricWord(3_650L, 4_350L, "सितारे"),
            LyricWord(4_350L, 4_750L, "दिल"),
            LyricWord(4_750L, 5_050L, "में"),
            LyricWord(5_050L, 5_550L, "प्यार"),
            LyricWord(5_550L, 6_000L, "लाएं"),
        ),
    ),
    LyricLine(
        timeMs = 6_000L,
        text = "Feel every frequency glow tonight",
        sungUntilMs = 9_200L,
        words = listOf(
            LyricWord(6_000L, 6_550L, "Feel"),
            LyricWord(6_550L, 7_100L, "every"),
            LyricWord(7_100L, 7_900L, "frequency"),
            LyricWord(7_900L, 8_500L, "glow"),
            LyricWord(8_500L, 9_200L, "tonight"),
        ),
    ),
)

/**
 * Appearance settings card for all 21 free lyric styles (Classic default +
 * 20 Verci-inspired styles across Kinetic Type, Motion Scenes, Magnetic dots,
 * and Native Design) plus a live preview stage and Lumn-style edge lighting.
 */
@Composable
fun LyricsAndLightingSettingsSection(modifier: Modifier = Modifier) {
    val lyricStyle by AppSettings.lyricStyle.collectAsStateWithLifecycle()
    val lyricScale by AppSettings.lyricScale.collectAsStateWithLifecycle()
    val lyricColorMode by AppSettings.lyricColorMode.collectAsStateWithLifecycle()
    val lyricCustomColor by AppSettings.lyricCustomColor.collectAsStateWithLifecycle()
    val lyricPosition by AppSettings.lyricPosition.collectAsStateWithLifecycle()
    val miniLyrics by AppSettings.miniPlayerLyrics.collectAsStateWithLifecycle()

    val ambientEnabled by AppSettings.ambientLightingEnabled.collectAsStateWithLifecycle()
    val ambientIntensity by AppSettings.ambientLightIntensity.collectAsStateWithLifecycle()
    val ambientMode by AppSettings.ambientLightMode.collectAsStateWithLifecycle()
    val ambientColorMode by AppSettings.ambientColorMode.collectAsStateWithLifecycle()
    val ambientMotionArtwork by AppSettings.ambientMotionArtwork.collectAsStateWithLifecycle()
    val lockScreenAmbient by AppSettings.lockScreenAmbientLight.collectAsStateWithLifecycle()

    val cardBg = Color(0xFF101317).copy(alpha = 0.72f)
    val cardBorder = Color.White.copy(alpha = 0.12f)
    val selectedBg = Color(0xFFC9D6E2).copy(alpha = 0.22f)
    val selectedBorder = Color(0xFFC9D6E2).copy(alpha = 0.65f)
    val accent = MaterialTheme.colorScheme.primary

    var demoTimeMs by remember { mutableLongStateOf(800L) }
    LaunchedEffect(lyricStyle) {
        if (lyricStyle == LyricStyle.CLASSIC) return@LaunchedEffect
        val start = System.currentTimeMillis()
        while (true) {
            demoTimeMs = (System.currentTimeMillis() - start) % 9_200L
            delay(50L)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // ---- Lyrics Style Card ----
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(cardBg)
                .border(0.75.dp, cardBorder, RoundedCornerShape(18.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Lyrics Style (${LyricStyle.entries.size} Styles)",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "Keep Classic or pick from Kinetic Type, Motion Scenes, Magnetic dots, and Native Design — completely free. Powered by lrc.red & fallbacks.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // Live animated preview stage (English + Hindi loop)
            if (lyricStyle != LyricStyle.CLASSIC) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            Brush.radialGradient(
                                listOf(Color(0xFF8FA5B8).copy(alpha = 0.24f), Color(0xFF080A0F)),
                            ),
                        )
                        .border(0.75.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp)),
                ) {
                    KineticLyricsPreview(
                        lines = DemoLyricsLines,
                        style = lyricStyle,
                        scale = (lyricScale * 0.78f).coerceIn(0.65f, 1.15f),
                        colorMode = lyricColorMode,
                        customColor = lyricCustomColor,
                        position = lyricPosition,
                        demoTimeMs = demoTimeMs,
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.Black.copy(alpha = 0.48f))
                            .border(0.6.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(999.dp))
                            .padding(horizontal = 10.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = "Live Preview · ${lyricStyle.label}",
                            fontSize = 10.sp,
                            color = Color.White.copy(alpha = 0.82f),
                        )
                    }
                }
            }

            // Family-grouped chips
            StyleFamilies.forEach { family ->
                val familyStyles = LyricStyle.entries.filter { it.family == family }
                if (familyStyles.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = family.uppercase(),
                            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            familyStyles.forEach { style ->
                                GlassOptionChip(
                                    label = style.label,
                                    selected = lyricStyle == style,
                                    selectedBg = selectedBg,
                                    selectedBorder = selectedBorder,
                                    onClick = { AppSettings.setLyricStyle(style) },
                                )
                            }
                        }
                    }
                }
            }

            if (lyricStyle != LyricStyle.CLASSIC) {
                Text(
                    text = lyricStyle.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = accent,
                )

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Font Size", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                        Text("${(lyricScale * 100).roundToInt()}%", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Slider(
                        value = lyricScale,
                        onValueChange = { AppSettings.setLyricScale(it) },
                        valueRange = 0.75f..1.5f,
                        colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent),
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Highlight Color", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LyricColorMode.entries.forEach { mode ->
                            GlassOptionChip(
                                label = mode.label,
                                selected = lyricColorMode == mode,
                                selectedBg = selectedBg,
                                selectedBorder = selectedBorder,
                                onClick = { AppSettings.setLyricColorMode(mode) },
                            )
                        }
                    }
                    if (lyricColorMode == LyricColorMode.CUSTOM) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CustomLyricSwatches.forEach { colorInt ->
                                val selected = lyricCustomColor == colorInt
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(Color(colorInt))
                                        .border(
                                            width = if (selected) 2.5.dp else 1.dp,
                                            color = if (selected) Color.White else Color.White.copy(alpha = 0.25f),
                                            shape = CircleShape,
                                        )
                                        .clickable { AppSettings.setLyricCustomColor(colorInt) },
                                )
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Lyric Position", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LyricPosition.entries.forEach { pos ->
                            GlassOptionChip(
                                label = pos.label,
                                selected = lyricPosition == pos,
                                selectedBg = selectedBg,
                                selectedBorder = selectedBorder,
                                onClick = { AppSettings.setLyricPosition(pos) },
                            )
                        }
                    }
                }
            }

            SettingsSwitchRow(
                title = "Mini Player Lyrics",
                subtitle = "Show live synced lyric line inside the mini player bar",
                checked = miniLyrics,
                onCheckedChange = { AppSettings.setMiniPlayerLyrics(it) },
            )
        }

        // ---- Ambient Edge Lighting Card ----
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(cardBg)
                .border(0.75.dp, cardBorder, RoundedCornerShape(18.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SettingsSwitchRow(
                title = "Ambient Edge Lighting",
                subtitle = "Soft glow around screen edges colored by the album cover",
                checked = ambientEnabled,
                onCheckedChange = { AppSettings.setAmbientLightingEnabled(it) },
            )

            if (ambientEnabled) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Intensity", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                        Text("${(ambientIntensity * 100).roundToInt()}%", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Slider(
                        value = ambientIntensity,
                        onValueChange = { AppSettings.setAmbientLightIntensity(it) },
                        valueRange = 0.15f..1.0f,
                        colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent),
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Gradient Mode", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AmbientColorMode.entries.forEach { mode ->
                            GlassOptionChip(
                                label = mode.label,
                                selected = ambientColorMode == mode,
                                selectedBg = selectedBg,
                                selectedBorder = selectedBorder,
                                onClick = { AppSettings.setAmbientColorMode(mode) },
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Motion", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AmbientLightMode.entries.forEach { mode ->
                            GlassOptionChip(
                                label = mode.label,
                                selected = ambientMode == mode,
                                selectedBg = selectedBg,
                                selectedBorder = selectedBorder,
                                onClick = { AppSettings.setAmbientLightMode(mode) },
                            )
                        }
                    }
                    Text(
                        text = ambientMode.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                SettingsSwitchRow(
                    title = "Motion Artwork Pulse",
                    subtitle = "Subtle breathing motion on full-screen album artwork",
                    checked = ambientMotionArtwork,
                    onCheckedChange = { AppSettings.setAmbientMotionArtwork(it) },
                )

                SettingsSwitchRow(
                    title = "Lock Screen Glow",
                    subtitle = "Show edge lighting around the lock screen player",
                    checked = lockScreenAmbient,
                    onCheckedChange = { AppSettings.setLockScreenAmbientLight(it) },
                )
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun GlassOptionChip(
    label: String,
    selected: Boolean,
    selectedBg: Color,
    selectedBorder: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) selectedBg else Color.White.copy(alpha = 0.06f))
            .border(
                width = 0.8.dp,
                color = if (selected) selectedBorder else Color.White.copy(alpha = 0.14f),
                shape = RoundedCornerShape(999.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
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
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
