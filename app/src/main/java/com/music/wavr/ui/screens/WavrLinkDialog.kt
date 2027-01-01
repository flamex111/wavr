package com.music.wavr.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.QrCodeScanner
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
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

private enum class WavrLinkMode { ENTER_CODE, SCAN_QR, SHOW_QR }

private data class ParsedPairPayload(
    val target: WavrLinkTarget?,
    val hostPort: String?,
    val code: String?,
)

/**
 * Obsidian Liquid Glass pairing dialog for linking Android TV and Windows desktop
 * over local Wi-Fi — supports scanning the remote QR code, entering IP + 6-digit
 * code manually (with automatic IP:port typo normalization), and showing a pairing QR.
 */
@Composable
internal fun WavrLinkDialog(
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val spDc by AppSettings.spotifySpdcToken.collectAsStateWithLifecycle()
    val spKey by AppSettings.spotifySpKey.collectAsStateWithLifecycle()
    var target by remember { mutableStateOf(WavrLinkTarget.TV) }
    var mode by remember { mutableStateOf(WavrLinkMode.SCAN_QR) }
    var hostInput by remember { mutableStateOf("") }
    var codeInput by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var statusOk by remember { mutableStateOf(false) }
    val localIp = remember { findLanIpv4() ?: "Wi-Fi IP" }
    val pairCode = remember(target) {
        (100000 + Random.nextInt(900000)).toString()
    }
    val qrBitmap = remember(target, localIp, pairCode, mode) {
        if (mode != WavrLinkMode.SHOW_QR) null
        else generateQrBitmap(
            "wavr://pair?kind=${target.name.lowercase()}&host=$localIp:${target.defaultPort}&code=$pairCode",
            size = 512,
        )
    }

    val startPairing: (WavrLinkTarget, String, String) -> Unit = { resolvedTarget, rawHost, rawCode ->
        val endpointHost = normalizeEndpointHost(rawHost, resolvedTarget.defaultPort)
        val cleanCode = rawCode.filter(Char::isDigit).take(6)
        when {
            endpointHost == null -> {
                statusOk = false
                // The code alone cannot reach the TV — say so plainly instead
                // of looking like nothing happens after typing the number.
                status = if (rawHost.filter(Char::isDigit).length == 6 && '.' !in rawHost) {
                    "That looks like the 6-digit code. Put it in the code box below, and the ${resolvedTarget.label} IP (shown on the TV, e.g. 192.168.1.24) in the IP box."
                } else {
                    "Enter a valid ${resolvedTarget.label} IP (example: 192.168.1.24:${resolvedTarget.defaultPort})."
                }
            }
            cleanCode.length != 6 -> {
                statusOk = false
                status = "Enter the 6-digit code shown on ${resolvedTarget.label}."
            }
            resolvedTarget == WavrLinkTarget.TV && spDc.isBlank() -> {
                statusOk = false
                status = "Sign in to Spotify on mobile first so your account can sync to TV."
            }
            else -> {
                hostInput = endpointHost
                codeInput = cleanCode
                busy = true
                status = "Connecting to ${resolvedTarget.label} at $endpointHost…"
                statusOk = true
                scope.launch {
                    val (ok, msg) = pairWithRemoteDevice(
                        target = resolvedTarget,
                        endpointHost = endpointHost,
                        code = cleanCode,
                        spotifyToken = spDc,
                        spotifyKey = spKey,
                    )
                    busy = false
                    statusOk = ok
                    status = msg
                }
            }
        }
    }

    val qrScannerLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        val raw = result.contents?.trim().orEmpty()
        if (raw.isEmpty()) return@rememberLauncherForActivityResult
        val parsed = parsePairingQr(raw, target.defaultPort)
        val resolvedTarget = parsed?.target ?: target
        target = resolvedTarget
        val resolvedHost = parsed?.hostPort
        val resolvedCode = parsed?.code
        if (resolvedHost != null) {
            hostInput = resolvedHost
        }
        if (resolvedCode != null) {
            codeInput = resolvedCode
        }
        if (resolvedHost != null && resolvedCode != null) {
            mode = WavrLinkMode.ENTER_CODE
            startPairing(resolvedTarget, resolvedHost, resolvedCode)
        } else if (resolvedHost != null) {
            mode = WavrLinkMode.ENTER_CODE
            statusOk = true
            status = "Found ${resolvedTarget.label} at $resolvedHost. Enter the 6-digit code shown on screen."
        } else {
            statusOk = false
            status = "That QR code isn't a Wavr TV or Windows pairing code."
        }
    }

    val launchScanner: () -> Unit = {
        val options = ScanOptions().apply {
            setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            setPrompt("Scan the QR code on Wavr TV or Windows")
            setBeepEnabled(false)
            // Our own capture activity, declared portrait in the manifest —
            // the library's is sensorLandscape. orientationLocked stays
            // false: that is what lets the manifest declaration govern,
            // rather than locking the scanner to however the phone happens
            // to be held when it opens. See PortraitCaptureActivity.
            setCaptureActivity(PortraitCaptureActivity::class.java)
            setOrientationLocked(false)
        }
        qrScannerLauncher.launch(options)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            launchScanner()
        } else {
            statusOk = false
            status = "Camera permission is needed to scan the QR code. You can also use Enter code."
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp)
                .padding(horizontal = 20.dp, vertical = 16.dp)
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
                .verticalScroll(rememberScrollState())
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
                        text = "Same Wi-Fi pairing · sync Spotify & remote",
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
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ModePill("Scan QR", selected = mode == WavrLinkMode.SCAN_QR, modifier = Modifier.weight(1f)) {
                    mode = WavrLinkMode.SCAN_QR
                    status = null
                }
                ModePill("Enter code", selected = mode == WavrLinkMode.ENTER_CODE, modifier = Modifier.weight(1f)) {
                    mode = WavrLinkMode.ENTER_CODE
                    status = null
                }
                ModePill("Show QR", selected = mode == WavrLinkMode.SHOW_QR, modifier = Modifier.weight(1f)) {
                    mode = WavrLinkMode.SHOW_QR
                    status = null
                }
            }

            Spacer(Modifier.height(14.dp))

            when (mode) {
                WavrLinkMode.SCAN_QR -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(Color.White.copy(alpha = 0.05f))
                            .border(0.8.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(22.dp))
                            .padding(horizontal = 18.dp, vertical = 22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(76.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .background(Color(0xFFC9D6E2).copy(alpha = 0.14f))
                                .border(1.dp, Color(0xFFC9D6E2).copy(alpha = 0.36f), RoundedCornerShape(22.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.QrCodeScanner,
                                contentDescription = null,
                                tint = Color(0xFFE4ECF4),
                                modifier = Modifier.size(38.dp),
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "Scan ${target.label} QR Code",
                            color = Color.White,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Open Settings › Account › Link with Phone on ${target.label} and point your camera at its QR code.",
                            color = Color(0xFF9AA7B4),
                            fontSize = 12.2.sp,
                            textAlign = TextAlign.Center,
                        )
                        if (status != null) {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = status.orEmpty(),
                                color = if (statusOk) Color(0xFF8BE2B0) else Color(0xFFFFA5A5),
                                fontSize = 12.5.sp,
                                textAlign = TextAlign.Center,
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        Button(
                            onClick = {
                                status = null
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.CAMERA,
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    launchScanner()
                                } else {
                                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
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
                            Icon(
                                imageVector = Icons.Rounded.QrCodeScanner,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Open Camera Scanner",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                            )
                        }
                    }
                }

                WavrLinkMode.SHOW_QR -> {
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
                }

                WavrLinkMode.ENTER_CODE -> {
                    Text(
                        text = target.hint,
                        color = Color(0xFFB5C2CF),
                        fontSize = 12.5.sp,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = hostInput,
                        onValueChange = { hostInput = it; status = null },
                        label = { Text("${target.label} IP:port") },
                        placeholder = { Text("192.168.1.24:${target.defaultPort}") },
                        supportingText = {
                            Text(
                                text = "Use a colon (:) before port, e.g. 192.168.1.24:8765",
                                color = Color(0xFF8C9AA8),
                                fontSize = 11.sp,
                            )
                        },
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
                    Spacer(Modifier.height(8.dp))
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
                        onClick = { startPairing(target, hostInput, codeInput) },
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
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

private val DOT_PORT_REGEX = Regex("""^(\d{1,3}\.\d{1,3}\.\d{1,3}\.\d{1,3})\.(\d{2,5})$""")
private val HOST_PORT_REGEX = Regex("""^(\d{1,3}\.\d{1,3}\.\d{1,3}\.\d{1,3}|[a-zA-Z0-9-]+(?:\.[a-zA-Z0-9-]+)*):(\d{1,5})$""")
private val IPV4_ONLY_REGEX = Regex("""^(\d{1,3}\.\d{1,3}\.\d{1,3}\.\d{1,3})$""")

/**
 * Normalizes user-entered LAN addresses like "http://192.168.1.205.8765/" or
 * "192.168.1.205" into a valid "host:port" string, catching the common dot-for-colon typo.
 */
private fun normalizeEndpointHost(raw: String, defaultPort: String): String? {
    var cleaned = raw.trim()
        .removePrefix("http://")
        .removePrefix("https://")
        .substringBefore('/')
        .substringBefore('?')
        .trim()
    if (cleaned.isEmpty()) return null
    val dotPort = DOT_PORT_REGEX.matchEntire(cleaned)
    if (dotPort != null) {
        val portNum = dotPort.groupValues[2].toIntOrNull()
        if (portNum != null && portNum in 1..65535) {
            cleaned = "${dotPort.groupValues[1]}:${dotPort.groupValues[2]}"
        }
    }
    if (IPV4_ONLY_REGEX.matches(cleaned)) {
        cleaned = "$cleaned:$defaultPort"
    } else if (':' !in cleaned) {
        cleaned = "$cleaned:$defaultPort"
    }
    val match = HOST_PORT_REGEX.matchEntire(cleaned) ?: return null
    val host = match.groupValues[1]
    val port = match.groupValues[2].toIntOrNull() ?: return null
    if (port !in 1..65535) return null
    if (IPV4_ONLY_REGEX.matches(host)) {
        val octets = host.split('.').map { it.toIntOrNull() ?: return null }
        if (octets.any { it !in 0..255 }) return null
    }
    return "$host:$port"
}

private fun parsePairingQr(raw: String, defaultPort: String): ParsedPairPayload? = runCatching {
    val uri = Uri.parse(raw)
    when (uri.scheme?.lowercase()) {
        "wavr" -> {
            val kind = when (uri.getQueryParameter("kind")?.lowercase()) {
                "windows", "desktop", "pc" -> WavrLinkTarget.WINDOWS
                "tv", "androidtv" -> WavrLinkTarget.TV
                else -> null
            }
            val host = uri.getQueryParameter("host")?.let { normalizeEndpointHost(it, defaultPort) }
            val code = uri.getQueryParameter("code")?.filter(Char::isDigit)?.take(6)?.takeIf { it.length == 6 }
            if (host != null || code != null) ParsedPairPayload(kind, host, code) else null
        }
        "http", "https" -> {
            val hostRaw = buildString {
                append(uri.host ?: return null)
                if (uri.port > 0) append(':').append(uri.port)
            }
            val host = normalizeEndpointHost(hostRaw, defaultPort) ?: return null
            val code = uri.getQueryParameter("code")?.filter(Char::isDigit)?.take(6)?.takeIf { it.length == 6 }
            ParsedPairPayload(null, host, code)
        }
        else -> null
    }
}.getOrNull()

private suspend fun pairWithRemoteDevice(
    target: WavrLinkTarget,
    endpointHost: String,
    code: String,
    spotifyToken: String,
    spotifyKey: String,
): Pair<Boolean, String> = withContext(Dispatchers.IO) {
    runCatching {
        val url = if (target == WavrLinkTarget.TV) {
            URL("http://$endpointHost/submit")
        } else {
            URL("http://$endpointHost/api/pair")
        }
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 5000
            readTimeout = 5000
            doOutput = true
            if (target == WavrLinkTarget.TV) {
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            } else {
                setRequestProperty("Content-Type", "application/json")
            }
        }
        // sp_key goes with sp_dc — transferring sp_dc alone left the TV
        // showing "Spotify Connected" while token minting (and therefore
        // Home/Library) failed once Spotify rotated the pair.
        val payload = if (target == WavrLinkTarget.TV) {
            val encodedCookie = URLEncoder.encode(spotifyToken, "UTF-8")
            val encodedKey = URLEncoder.encode(spotifyKey, "UTF-8")
            "cookie=$encodedCookie&spotifyToken=$encodedCookie&spotifyKey=$encodedKey&code=$code&source=wavr_mobile"
        } else {
            JSONObject()
                .put("code", code)
                .put("source", "wavr_mobile")
                .put("spotifyToken", spotifyToken)
                .put("spotifyKey", spotifyKey)
                .toString()
        }
        conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
        val responseCode = conn.responseCode
        val errorBody = if (responseCode !in 200..299) {
            runCatching { conn.errorStream?.bufferedReader()?.readText() }.getOrNull().orEmpty()
        } else ""
        conn.disconnect()
        if (responseCode in 200..299) {
            true to "Connected to ${target.label} ($endpointHost). Your Spotify session is syncing now."
        } else if (responseCode == 403) {
            false to "Invalid 6-digit code for ${target.label}. Check the code shown on screen."
        } else {
            val hint = errorBody.takeIf { it.isNotBlank() && it.length < 120 }?.let { " — $it" }.orEmpty()
            false to "${target.label} returned HTTP $responseCode$hint. Verify IP, code, and Wi-Fi."
        }
    }.getOrElse { err ->
        val msg = err.message.orEmpty()
        val friendly = when {
            msg.contains("Cleartext", ignoreCase = true) ->
                "Local Wi-Fi HTTP was blocked by the system. Please install the latest Wavr APK."
            msg.contains("timed out", ignoreCase = true) || msg.contains("ECONNREFUSED", ignoreCase = true) ->
                "Make sure ${target.label} is open on the Link screen and both devices are on the same Wi-Fi."
            else -> msg.ifBlank { "check same Wi-Fi" }
        }
        false to "Could not reach ${target.label} at $endpointHost ($friendly)."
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
