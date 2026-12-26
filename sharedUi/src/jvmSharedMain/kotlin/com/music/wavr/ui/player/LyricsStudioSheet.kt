package com.music.wavr.ui.player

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun LyricsStudioSheet(
    config: LyricsVisualConfig,
    onUpdate: ((LyricsVisualConfig) -> LyricsVisualConfig) -> Unit,
    onResetColors: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var tab by remember { mutableIntStateOf(0) } // 0=Styles, 1=Text & Color, 2=Ambient
    val tabs = listOf("Styles" to Icons.Rounded.AutoAwesome, "Text & Color" to Icons.Rounded.TextFields, "Ambient" to Icons.Rounded.Palette)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = 560.dp)
            .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
            .background(Color(0xE8101218))
            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)),
    ) {
        Column(Modifier.fillMaxWidth()) {
            // Header
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, top = 14.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text("Lyrics & Ambient Studio", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text("19 styles · 7 fonts · Lumn rim light", color = Color.White.copy(alpha = 0.55f), fontSize = 11.5.sp)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close studio", tint = Color.White.copy(alpha = 0.78f))
                }
            }

            // Tab pills
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                tabs.forEachIndexed { idx, (label, icon) ->
                    val selected = tab == idx
                    Row(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) Color.White else Color.White.copy(alpha = 0.08f))
                            .clickable { tab = idx }
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(icon, contentDescription = null, tint = if (selected) Color.Black else Color.White.copy(alpha = 0.75f), modifier = Modifier.size(15.dp))
                        Text(
                            label,
                            color = if (selected) Color.Black else Color.White.copy(alpha = 0.78f),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (tab) {
                    0 -> StylesTab(config, onUpdate)
                    1 -> TextAndColorTab(config, onUpdate, onResetColors)
                    else -> AmbientTab(config, onUpdate)
                }
                Spacer(Modifier.height(22.dp))
            }
        }
    }
}

@Composable
private fun StylesTab(
    config: LyricsVisualConfig,
    onUpdate: ((LyricsVisualConfig) -> LyricsVisualConfig) -> Unit,
) {
    LyricStyleCategory.entries.forEach { cat ->
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                cat.label.uppercase(),
                color = Color.White.copy(alpha = 0.48f),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
            )
            val items = LyricVisualStyle.entries.filter { it.category == cat }
            items.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { item ->
                        val selected = config.style == item
                        Column(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (selected) Color.White.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.05f))
                                .border(1.dp, if (selected) Color.White.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.1f), RoundedCornerShape(14.dp))
                                .clickable { onUpdate { it.copy(style = item) } }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Text(item.label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(item.shortDesc, color = Color.White.copy(alpha = 0.56f), fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun TextAndColorTab(
    config: LyricsVisualConfig,
    onUpdate: ((LyricsVisualConfig) -> LyricsVisualConfig) -> Unit,
    onResetColors: () -> Unit,
) {
    Text("FONT", color = Color.White.copy(alpha = 0.48f), fontSize = 10.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LyricFontChoice.entries.forEach { font ->
            val selected = config.font == font
            Box(
                Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selected) Color.White else Color.White.copy(alpha = 0.08f))
                    .clickable { onUpdate { it.copy(font = font) } }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(font.label, color = if (selected) Color.Black else Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }

    StudioSliderRow("Text Size", "${config.textSizePercent}%", config.textSizePercent.toFloat(), 70f..150f) {
        onUpdate { c -> c.copy(textSizePercent = it.toInt()) }
    }
    StudioToggleRow("Keep Screen Awake", "Stay lit while lyrics play", config.keepScreenAwake) { v ->
        onUpdate { it.copy(keepScreenAwake = v) }
    }
    StudioToggleRow("Auto Sync", "Follow active word automatically", config.autoSync) { v ->
        onUpdate { it.copy(autoSync = v) }
    }
    StudioToggleRow("Match Album Cover", "Pull glowing palette from artwork", config.matchAlbumColor) { v ->
        onUpdate { it.copy(matchAlbumColor = v) }
    }
    StudioToggleRow("Multi-Color Lyrics", "Spread album hues across words", config.multiColorLyrics) { v ->
        onUpdate { it.copy(multiColorLyrics = v) }
    }
    ColorSwatchRow("Highlight Color", config.highlightColorHex) { hex ->
        onUpdate { it.copy(highlightColorHex = hex) }
    }
    ColorSwatchRow("Secondary Text Color", config.secondaryColorHex) { hex ->
        onUpdate { it.copy(secondaryColorHex = hex) }
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onResetColors).padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Refresh, contentDescription = null, tint = Color.White.copy(alpha = 0.72f), modifier = Modifier.size(15.dp))
        Spacer(Modifier.size(6.dp))
        Text("Reset Colors", color = Color.White.copy(alpha = 0.78f), fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun AmbientTab(
    config: LyricsVisualConfig,
    onUpdate: ((LyricsVisualConfig) -> LyricsVisualConfig) -> Unit,
) {
    StudioToggleRow("Ambient Edge Light", "Glow around the entire screen rim", config.ambientEnabled) { v ->
        onUpdate { it.copy(ambientEnabled = v) }
    }
    SegmentedRow(
        "Gradient",
        AmbientGradientMode.entries.map { it.label },
        AmbientGradientMode.entries.indexOf(config.ambientGradient),
    ) { idx -> onUpdate { it.copy(ambientGradient = AmbientGradientMode.entries[idx]) } }

    SegmentedRow(
        "Animation",
        AmbientAnimationMode.entries.map { it.label },
        AmbientAnimationMode.entries.indexOf(config.ambientAnimation),
    ) { idx -> onUpdate { it.copy(ambientAnimation = AmbientAnimationMode.entries[idx]) } }

    StudioSliderRow("Thickness", "${config.ambientThicknessDp} dp", config.ambientThicknessDp.toFloat(), 2f..24f) {
        onUpdate { c -> c.copy(ambientThicknessDp = it.toInt()) }
    }
    StudioSliderRow("Glow", "${config.ambientGlowPercent}%", config.ambientGlowPercent.toFloat(), 0f..100f) {
        onUpdate { c -> c.copy(ambientGlowPercent = it.toInt()) }
    }
    StudioToggleRow("Override Album Color", "Custom Primary 60% / Secondary 40%", config.overrideAlbumColor) { v ->
        onUpdate { it.copy(overrideAlbumColor = v) }
    }
    ColorSwatchRow("Primary (60%)", config.ambientPrimaryHex) { hex ->
        onUpdate { it.copy(ambientPrimaryHex = hex) }
    }
    ColorSwatchRow("Secondary (40%)", config.ambientSecondaryHex) { hex ->
        onUpdate { it.copy(ambientSecondaryHex = hex) }
    }

    SegmentedRow(
        "Lyrics Stage",
        LyricsStageLayout.entries.map { it.label },
        LyricsStageLayout.entries.indexOf(config.stageLayout),
    ) { idx -> onUpdate { it.copy(stageLayout = LyricsStageLayout.entries[idx]) } }

    StudioSliderRow("Album Art Size", "${config.albumArtSizePercent}%", config.albumArtSizePercent.toFloat(), 60f..160f) {
        onUpdate { c -> c.copy(albumArtSizePercent = it.toInt()) }
    }
    StudioSliderRow("Album Art Glow", "${config.albumArtGlowPercent}%", config.albumArtGlowPercent.toFloat(), 0f..100f) {
        onUpdate { c -> c.copy(albumArtGlowPercent = it.toInt()) }
    }
    StudioToggleRow("3D Camera Drift", "Subtle handheld depth motion", config.camera3d) { v ->
        onUpdate { it.copy(camera3d = v) }
    }
    StudioToggleRow("Lock Screen Player", "Show ambient glow on lock screen", config.lockScreenPlayer) { v ->
        onUpdate { it.copy(lockScreenPlayer = v) }
    }
    StudioToggleRow("Show in Dock", "Keep mini dock controls visible", config.showInDock) { v ->
        onUpdate { it.copy(showInDock = v) }
    }
}

@Composable
private fun StudioToggleRow(
    label: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label, color = Color.White.copy(alpha = 0.92f), fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = Color.White.copy(alpha = 0.52f), fontSize = 11.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = Color.White),
        )
    }
}

@Composable
private fun StudioSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = Color.White.copy(alpha = 0.88f), fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
            Text(valueText, color = Color.White.copy(alpha = 0.58f), fontSize = 12.sp)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White),
        )
    }
}

@Composable
private fun SegmentedRow(
    label: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = Color.White.copy(alpha = 0.88f), fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEachIndexed { idx, text ->
                val selected = idx == selectedIndex
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) Color.White else Color.White.copy(alpha = 0.08f))
                        .clickable { onSelect(idx) }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text, color = if (selected) Color.Black else Color.White.copy(alpha = 0.8f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun ColorSwatchRow(
    label: String,
    selectedHex: Long,
    onSelect: (Long) -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = Color.White.copy(alpha = 0.88f), fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            STUDIO_COLOR_PRESETS.forEach { hex ->
                val selected = hex == selectedHex
                Box(
                    Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(hex.toInt()))
                        .border(if (selected) 2.5.dp else 1.dp, if (selected) Color.White else Color.White.copy(alpha = 0.28f), CircleShape)
                        .clickable { onSelect(hex) },
                )
            }
        }
    }
}
