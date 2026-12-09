package com.music.bitchord.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.music.bitchord.playback.audio.ReverbPreset
import com.music.bitchord.playback.audio.WavrFx

private val FxBg = Color(0xFF121110)
private val FxCard = Color(0xFF1C1A17)
private val FxChip = Color(0xFF26231F)
private val FxText = Color(0xFFEDE6D6)
private val FxMuted = Color(0xFF9A9384)
private val FxAccent = Color(0xFFD6C39A)

@Composable
private fun FxCardBox(title: String, subtitle: String, on: Boolean?, onToggle: (Boolean) -> Unit, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(FxCard).padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = FxText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = FxMuted, fontSize = 12.sp)
            }
            if (on != null) {
                Switch(
                    checked = on,
                    onCheckedChange = onToggle,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = FxBg,
                        checkedTrackColor = FxAccent,
                        uncheckedThumbColor = FxMuted,
                        uncheckedTrackColor = FxChip,
                        uncheckedBorderColor = FxChip,
                    ),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun FxSlider(label: String, left: String, right: String, value: Float, enabled: Boolean, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text(label, color = FxText, fontSize = 13.sp)
        Slider(
            value = value,
            onValueChange = onChange,
            enabled = enabled,
            valueRange = 0f..1f,
            colors = SliderDefaults.colors(
                thumbColor = FxAccent,
                activeTrackColor = FxAccent,
                inactiveTrackColor = FxChip,
                disabledThumbColor = FxMuted,
                disabledActiveTrackColor = FxMuted,
                disabledInactiveTrackColor = FxChip,
            ),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(left, color = FxMuted, fontSize = 11.sp)
            Text(right, color = FxMuted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun FxChipButton(text: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) FxAccent else FxChip)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (selected) FxBg else FxText,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

/** wavr's advanced audio screen: 8D, reverb, dynamics and saved presets. */
@Composable
fun WavrFxDialog(onDismiss: () -> Unit) {
    val p by WavrFx.flow.collectAsState()
    val presets by WavrFx.presets.collectAsState()
    var presetName by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .fillMaxWidth(0.94f)
                .clip(RoundedCornerShape(26.dp))
                .background(FxBg)
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Advanced audio", color = FxText, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("Effects stack on top of the equalizer. Best with headphones.", color = FxMuted, fontSize = 12.sp)
                }
                Text(
                    "Done",
                    color = FxAccent,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onDismiss).padding(8.dp),
                )
            }

            FxCardBox("8D audio", "Sound orbits around your head in a full circle", p.eightD, { v -> WavrFx.update { it.copy(eightD = v) } }) {
                FxSlider("Orbit speed", "Slow", "Fast", p.orbit, p.eightD) { v -> WavrFx.update { it.copy(orbit = v) } }
                FxSlider("Spatial ambience", "Dry", "Roomy", p.ambience, p.eightD) { v -> WavrFx.update { it.copy(ambience = v) } }
            }

            FxCardBox("Reverb", "Place the music in a room", null, {}) {
                val all = ReverbPreset.values().toList()
                all.chunked(3).forEach { rowItems ->
                    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowItems.forEach { item ->
                            FxChipButton(item.label, p.reverb == item, Modifier.weight(1f)) {
                                WavrFx.update { it.copy(reverb = item) }
                            }
                        }
                    }
                }
                FxSlider("Intensity", "Subtle", "Lush", p.reverbAmount, p.reverb != ReverbPreset.NONE) { v ->
                    WavrFx.update { it.copy(reverbAmount = v) }
                }
            }

            FxCardBox("Dynamics", "Compressor with auto level, evens out loud and quiet parts", p.dynamics, { v -> WavrFx.update { it.copy(dynamics = v) } }) {
                FxSlider("Amount", "Gentle", "Strong", p.dynamicsAmount, p.dynamics) { v -> WavrFx.update { it.copy(dynamicsAmount = v) } }
            }

            FxCardBox("Presets", "Save the whole combination and bring it back later", null, {}) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(FxChip).padding(horizontal = 12.dp, vertical = 12.dp),
                    ) {
                        if (presetName.isEmpty()) Text("Preset name", color = FxMuted, fontSize = 14.sp)
                        BasicTextField(
                            value = presetName,
                            onValueChange = { presetName = it.take(32) },
                            singleLine = true,
                            textStyle = TextStyle(color = FxText, fontSize = 14.sp),
                            cursorBrush = SolidColor(FxAccent),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    FxChipButton("Save", true, Modifier) {
                        WavrFx.savePreset(presetName)
                        presetName = ""
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (presets.isEmpty()) {
                    Text("No saved presets yet.", color = FxMuted, fontSize = 12.sp)
                }
                presets.forEach { (name, params) ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(name, color = FxText, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1)
                        FxChipButton("Load", false, Modifier) { WavrFx.apply(params) }
                        FxChipButton("Delete", false, Modifier) { WavrFx.deletePreset(name) }
                    }
                }
            }

            Text(
                "Turning an effect on switches off audio offload and Dolby passthrough for those songs, so battery use is a little higher.",
                color = FxMuted,
                fontSize = 11.sp,
            )
        }
    }
}
