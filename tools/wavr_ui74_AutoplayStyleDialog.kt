package com.music.bitchord.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.music.bitchord.playback.AutoplayStyle

private val AsBg = Color(0xFF121110)
private val AsRow = Color(0xFF1C1A17)
private val AsText = Color(0xFFEDE6D6)
private val AsMuted = Color(0xFF9A9384)
private val AsAccent = Color(0xFFD6C39A)

/** Picker for what AutoPlay keeps adding: similar, same artist, discover, or a mood/genre. */
@Composable
fun AutoplayStyleDialog(onDismiss: () -> Unit) {
    val current by AutoplayStyle.style.collectAsState()
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .fillMaxWidth(0.92f)
                .clip(RoundedCornerShape(26.dp))
                .background(AsBg)
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("AutoPlay style", color = AsText, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text("Pick what kind of songs play after your queue ends. Applies to new suggestions.", color = AsMuted, fontSize = 12.sp)
            AutoplayStyle.Style.values().forEach { item ->
                val on = item == current
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (on) AsAccent else AsRow)
                        .clickable {
                            AutoplayStyle.set(item)
                            onDismiss()
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(item.label, color = if (on) AsBg else AsText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(item.hint, color = if (on) AsBg else AsMuted, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}
