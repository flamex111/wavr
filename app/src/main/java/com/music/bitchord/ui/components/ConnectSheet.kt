package com.music.bitchord.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.playback.WavrConnect

/** Wavr Connect device picker: enter the code shown on Windows, then remote-control it. */
@Composable
fun ConnectSheet(onDismiss: () -> Unit) {
    val state by WavrConnect.state.collectAsStateWithLifecycle()
    var code by remember { mutableStateOf("") }
    var volume by remember { mutableFloatStateOf(0.7f) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Wavr Connect") },
        text = {
            Column {
                Text(
                    "Open Wavr on Windows → Connect, then enter the code shown there. " +
                        "Playback moves to Windows; this phone becomes the remote.",
                    fontSize = 13.sp,
                )
                Spacer(Modifier.height(12.dp))
                if (!state.connected) {
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it.uppercase().filter { c -> c.isLetterOrDigit() }.take(6) },
                        label = { Text("Code from Windows") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { WavrConnect.connect(code) },
                        enabled = code.length == 6 && !state.connecting,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(if (state.connecting) "Connecting…" else "Play on Windows") }
                } else {
                    Text("● ${state.deviceName ?: "Windows"}", fontWeight = FontWeight.Bold)
                    state.title?.let { Text(it, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
                    state.artist?.let { Text(it, fontSize = 13.sp) }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
                        TextButton(onClick = { WavrConnect.previous() }) { Text("⏮ Prev") }
                        Button(onClick = { WavrConnect.playPause() }) {
                            Text(if (state.isPlaying) "⏸ Pause" else "▶ Play")
                        }
                        TextButton(onClick = { WavrConnect.next() }) { Text("Next ⏭") }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Windows volume", fontSize = 12.sp)
                    Slider(
                        value = volume,
                        onValueChange = { volume = it },
                        onValueChangeFinished = { WavrConnect.setVolume((volume * 100).toInt()) },
                    )
                    TextButton(onClick = { WavrConnect.transfer() }) { Text("Transfer current song again") }
                    TextButton(onClick = { WavrConnect.disconnect() }) { Text("Disconnect (play here)") }
                }
                Spacer(Modifier.height(8.dp))
                Text(state.status, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
