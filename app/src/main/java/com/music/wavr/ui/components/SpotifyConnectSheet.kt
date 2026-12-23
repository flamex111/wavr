package com.music.wavr.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.wavr.data.spotify.connect.ConnectDevice
import com.music.wavr.data.spotify.connect.SpotifyConnect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Spotify's own device picker, in wavr's shapes: this phone (the Connect device
 * the port registers) plus every other device on the account. Tapping another
 * device hands playback to it, the same as picking one inside Spotify.
 */
@Composable
fun SpotifyConnectSheet(onDismiss: () -> Unit) {
    var devices by remember { mutableStateOf<List<ConnectDevice>>(emptyList()) }
    var status by remember { mutableStateOf("Connecting…") }

    LaunchedEffect(Unit) {
        while (true) {
            // Blocking HTTP plus a token mint that blocks internally: on the main
            // thread this is an ANR waiting to happen, so the poll runs on IO.
            val (next, text) = withContext(Dispatchers.IO) {
                SpotifyConnect.getRemoteDevices() to SpotifyConnect.queryStatus().statusText
            }
            devices = next
            status = text
            delay(1_500)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Listen on") },
        text = {
            Column {
                Text(status, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
                Text(
                    "This phone",
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                )
                devices.forEach { device ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                runCatching { SpotifyConnect.transferTo(device.deviceId) }
                                onDismiss()
                            }
                            .padding(vertical = 10.dp),
                    ) {
                        Text(
                            device.name.ifBlank { device.deviceType },
                            modifier = Modifier.weight(1f),
                        )
                        if (device.active) Text("Playing", fontSize = 12.sp)
                    }
                }
                if (devices.isEmpty()) {
                    Text("No other Spotify devices right now", fontSize = 12.sp)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
