package com.music.wavr.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.wavr.data.settings.LyricStyle

private val PickerFamilies = listOf("Default", "Kinetic Type", "Motion Scenes", "Magnetic", "Native Design")

/**
 * Compact frosted-glass pill floating inside the player lyrics view so users
 * can switch between Classic and all 20 Verci-inspired animated styles live
 * mid-song without leaving the player.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InPlayerLyricStylePill(modifier: Modifier = Modifier) {
    val current by PlayerSettings.lyricStyle.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Color(0xFF0C1018).copy(alpha = 0.62f))
            .border(0.75.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(999.dp))
            .clickable { open = true }
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "${current.label} ▾",
            color = Color.White.copy(alpha = 0.90f),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }

    if (open) {
        Dialog(onDismissRequest = { open = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0xFF0B0E14).copy(alpha = 0.94f))
                    .border(0.85.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(22.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Lyrics Style",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                    )
                    Text(
                        text = "Done",
                        color = Color(0xFFC9D6E2),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable { open = false }.padding(4.dp),
                    )
                }
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    PickerFamilies.forEach { family ->
                        val items = LyricStyle.entries.filter { it.family == family }
                        if (items.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = family.uppercase(),
                                    fontSize = 10.sp,
                                    letterSpacing = 1.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFF8FA5B8),
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    items.forEach { style ->
                                        val selected = current == style
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(if (selected) Color(0xFFC9D6E2).copy(alpha = 0.24f) else Color.White.copy(alpha = 0.06f))
                                                .border(
                                                    width = 0.8.dp,
                                                    color = if (selected) Color(0xFFC9D6E2).copy(alpha = 0.7f) else Color.White.copy(alpha = 0.14f),
                                                    shape = RoundedCornerShape(999.dp),
                                                )
                                                .clickable {
                                                    PlayerSettings.setLyricStyle(style)
                                                    open = false
                                                }
                                                .padding(horizontal = 12.dp, vertical = 7.dp),
                                        ) {
                                            Text(
                                                text = style.label,
                                                color = if (selected) Color.White else Color.White.copy(alpha = 0.78f),
                                                fontSize = 12.sp,
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
