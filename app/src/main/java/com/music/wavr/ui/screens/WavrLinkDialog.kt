package com.music.wavr.ui.screens

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.music.wavr.data.settings.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URL
import java.net.URLEncoder
import kotlin.random.Random

private enum class WavrLinkTarget(val label: String, val defaultPort: String, val hint: String) {
    TV("Android TV", "8765", "Enter the TV IP & 6-digit code shown on Wavr TV"),
    WINDOWS("Windows", "8765", "Enter your PC IP & 6-digit code shown on Wavr Desktop"),
}

/**
 * Obsidian Liquid Glass pairing dialog for linking Android TV and Windows desktop
 * over local Wi-Fi — supports both entering the remote device's IP + 6-digit code
 * and displaying a scannable pairing QR generated with ZXing.
 */
@Composable
internal fun WavrLinkDialog(
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val spDc by AppSettings.spotifySpdcToken.collectAsStateWithLifecycle()
    var target by remember { mutableStateOf(WavrLinkTarget.TV) }
    var hostInput by remember { mutableStateOf("") }
    var codeInput by remember { mutableStateOf("") }
    var showQr by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var statusOk by remember { mutableStateOf(false) }
    val localIp = remember { findLanIpv4() ?: "Wi-Fi IP" }
    val pairCode = remember(target) {
        (100000 + Random.nextInt(900000)).toString()
    }
    val qrBitmap = remember(target, localIp, pairCode, showQr) {
        if (!showQr) null
        else generateQrBitmap(
            "wavr://pair?kind=${target.name.lowercase()}&host=$localIp:${target.defaultPort}&code=$pairCode",
            size = 512,
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xF5141923), Color(0xF70A0D13)),
                    ),
                )
                .border(
                    1.dp,
                    Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.08f)),
                    ),
                    RoundedCornerShape(28.dp),
                )
                .padding(20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Link TV & Windows",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Same Wi-Fi pairing · sync session & remote",
                        color = Color(0xFF9AA7B4),
                        fontSize = 12.5.sp,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
                }
            }

            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                WavrLinkTarget.entries.forEach { entry ->
                    val active = target == entry
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (active) Color(0xFFC9D6E2) else Color.Transparent,
                            )
                            .clickable {
                                target = entry
                                status = null
                            }
                            .padding(vertical = 9.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (entry == WavrLinkTarget.TV) Icons.Rounded.Tv else Icons.Rounded.Computer,
                            contentDescription = null,
                            tint = if (active) Color(0xFF0A0D13) else Color.White.copy(alpha = 0.78f),
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = entry.label,
                            color = if (active) Color(0xFF0A0D13) else Color.White.copy(alpha = 0.85f),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ModePill("Enter code", selected = !showQr, modifier = Modifier.weight(1f)) {
                    showQr = false
                }
                ModePill("Show QR", selected = showQr, modifier = Modifier.weight(1f)) {
                    showQr = true
                }
            }

            Spacer(Modifier.height(14.dp))

            if (showQr) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (qrBitmap != null) {
                        Box(
                            modifier = Modifier
                                .size(196.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(Color.White)
                                .border(2.dp, Color(0xFFC9D6E2), RoundedCornerShape(20.dp))
                                .padding(10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Image(
                                bitmap = qrBitmap.asImageBitmap(),
                                contentDescription = "Wavr pairing QR code",
                                modifier = Modifier.size(176.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        pairCode.forEach { digit ->
                            Box(
                                modifier = Modifier
                                    .size(width = 36.dp, height = 44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.White.copy(alpha = 0.08f))
                                    .border(1.dp, Color(0xFFC9D6E2).copy(alpha = 0.35f), RoundedCornerShape(10.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = digit.toString(),
                                    color = Color.White,
                                    fontSize = 19.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Scan or enter this code in Wavr ${target.label} · $localIp",
                        color = Color(0xFF9AA7B4),
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                Text(
                    text = target.hint,
                    color = Color(0xFFB5C2CF),
                    fontSize = 12.5.sp,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = hostInput,
                    onValueChange = { hostInput = it; status = null },
                    label = { Text("${target.label} IP (or IP:port)") },
                    placeholder = { Text("192.168.1.24:${target.defaultPort}") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = Color(0xFFC9D6E2),
                        unfocusedBorderColor = Color.White.copy(alpha = 0.24f),
                        focusedLabelColor = Color(0xFFC9D6E2),
                        unfocusedLabelColor = Color(0xFF9AA7B4),
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = codeInput,
                    onValueChange = { raw ->
                        codeInput = raw.filter(Char::isDigit).take(6)
                        status = null
                    },
                    label = { Text("6-digit pairing code") },
                    placeholder = { Text("613148") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = Color(0xFFC9D6E2),
                        unfocusedBorderColor = Color.White.copy(alpha = 0.24f),
                        focusedLabelColor = Color(0xFFC9D6E2),
                        unfocusedLabelColor = Color(0xFF9AA7B4),
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                if (status != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = status.orEmpty(),
                        color = if (statusOk) Color(0xFF8BE2B0) else Color(0xFFFFA5A5),
                        fontSize = 12.5.sp,
                    )
                }

                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = {
                        val cleaned = hostInput.trim().removePrefix("http://").removePrefix("https://").trimEnd('/')
                        val endpointHost = if (':' in cleaned) cleaned else "$cleaned:${target.defaultPort}"
                        if (cleaned.isBlank()) {
                            statusOk = false
                            status = "Enter the ${target.label} IP address shown on screen."
                            return@Button
                        }
                        if (codeInput.length != 6) {
                            statusOk = false
                            status = "Enter the 6-digit code shown on ${target.label}."
                            return@Button
                        }
                        busy = true
                        status = null
                        scope.launch {
                            val (ok, msg) = pairWithRemoteDevice(
                                target = target,
                                endpointHost = endpointHost,
                                code = codeInput,
                                spotifyToken = spDc,
                            )
                            busy = false
                            statusOk = ok
                            status = msg
                        }
                    },
                    enabled = !busy,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFE4ECF4),
                        contentColor = Color(0xFF0A0D13),
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp),
                ) {
                    if (busy) {
                        CircularProgressIndicator(
                            color = Color(0xFF0A0D13),
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp),
                        )
                    } else {
                        Text(
                            text = "Link ${target.label}",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModePill(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(if (selected) Color.White.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.06f))
            .border(
                0.8.dp,
                if (selected) Color.White.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.14f),
                CircleShape,
            )
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = Color.White.copy(alpha = if (selected) 1f else 0.72f),
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

private suspend fun pairWithRemoteDevice(
    target: WavrLinkTarget,
    endpointHost: String,
    code: String,
    spotifyToken: String,
): Pair<Boolean, String> = withContext(Dispatchers.IO) {
    runCatching {
        val url = if (target == WavrLinkTarget.TV) {
            URL("http://$endpointHost/submit")
        } else {
            URL("http://$endpointHost/api/pair")
        }
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 4500
            readTimeout = 4500
            doOutput = true
            if (target == WavrLinkTarget.TV) {
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            } else {
                setRequestProperty("Content-Type", "application/json")
            }
        }
        val payload = if (target == WavrLinkTarget.TV) {
            val encodedCookie = URLEncoder.encode(spotifyToken, "UTF-8")
            "cookie=$encodedCookie&code=$code&source=wavr_mobile"
        } else {
            JSONObject()
                .put("code", code)
                .put("source", "wavr_mobile")
                .put("spotifyToken", spotifyToken)
                .toString()
        }
        conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
        val responseCode = conn.responseCode
        conn.disconnect()
        if (responseCode in 200..299) {
            true to "Connected to ${target.label} ($endpointHost)."
        } else {
            false to "${target.label} returned HTTP $responseCode. Verify the IP, code, and Wi-Fi."
        }
    }.getOrElse { err ->
        false to "Could not reach ${target.label} at $endpointHost (${err.message ?: "check same Wi-Fi"})."
    }
}

private fun findLanIpv4(): String? = runCatching {
    NetworkInterface.getNetworkInterfaces()?.toList()
        .orEmpty()
        .asSequence()
        .filter { !it.isLoopback && it.isUp }
        .flatMap { it.inetAddresses.toList().asSequence() }
        .filterIsInstance<Inet4Address>()
        .mapNotNull { it.hostAddress }
        .firstOrNull { ip ->
            ip.startsWith("192.168.") || ip.startsWith("10.") || ip.startsWith("172.")
        }
}.getOrNull()

private fun generateQrBitmap(content: String, size: Int): Bitmap? = runCatching {
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size)
    val pixels = IntArray(size * size)
    for (y in 0 until size) {
        val rowOffset = y * size
        for (x in 0 until size) {
            pixels[rowOffset + x] = if (matrix.get(x, y)) AndroidColor.BLACK else AndroidColor.WHITE
        }
    }
    Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
}.getOrNull()
