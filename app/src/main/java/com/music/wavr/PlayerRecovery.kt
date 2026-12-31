package com.music.wavr

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.music.wavr.data.model.Song
import kotlinx.coroutines.flow.MutableStateFlow

internal object PlayerRecovery {
    val enabled = MutableStateFlow(false)
    @Volatile var open = false
    private lateinit var prefs: SharedPreferences
    fun set(on: Boolean) {
        prefs.edit().putBoolean("lite", on).apply()
        enabled.value = on
    }
    fun report() = prefs.getString("last", null)
    fun install(app: Context) {
        prefs = app.getSharedPreferences("wavr_player_health", Context.MODE_PRIVATE)
        enabled.value = prefs.getBoolean("lite", false)
        val previous = Thread.getDefaultUncaughtExceptionHandler() ?: return
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                if (!enabled.value && (open || thread === android.os.Looper.getMainLooper().thread)) {
                    val causes = generateSequence(error) { it.cause }.take(4).toList()
                    val frames = causes.flatMap { it.stackTrace.toList() }
                    if (frames.any { it.className.startsWith("com.music.wavr.ui.player.") } ||
                        (open && thread === android.os.Looper.getMainLooper().thread)) {
                        // No messages, arguments, URLs or track/account details.
                        val trace = causes.joinToString("\n") { cause ->
                            cause.javaClass.name + "\n" + cause.stackTrace.take(10)
                                .joinToString("\n") { it.className + "." + it.methodName + " (" + it.lineNumber + ")" }
                        }
                        prefs.edit().putBoolean("lite", true).putString("last", trace.take(4096)).commit()
                    }
                }
            } finally {
                previous.uncaughtException(thread, error)
            }
        }
    }
}

@Composable
internal fun RecoveryPlayer(song: Song, playing: Boolean, previous: () -> Unit, play: () -> Unit,
    next: () -> Unit, canSkip: Boolean, close: () -> Unit) {
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val context = LocalContext.current
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Column(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(
                Color(0xFF283E55),Color(0xFF121629),Color(0xFF07121E))))
                .systemBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
                TextButton(onClick = close) { Text("Minimize",color = Color.White) }
                AsyncImage(song.thumbnailUrl, null,
                    Modifier.widthIn(max = 304.dp).fillMaxWidth().aspectRatio(1f)
                        .clip(RoundedCornerShape(28.dp)).background(Color(0x17FFFFFF)),
                    contentScale = ContentScale.Crop)
                Text(song.title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                Text(song.artist, color = Color(0xFFCDDBEF), textAlign = TextAlign.Center)
                Row(Modifier.widthIn(max = 410.dp).fillMaxWidth()
                    .background(Color(0x21FFFFFF),CircleShape).border(1.dp, Color(0x50FFFFFF),CircleShape)
                    .padding(10.dp), horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton(previous, Modifier.semantics { contentDescription = "Previous" }) { Text("◀◀") }
                    FilledTonalButton(onClick = play) { Text(if (playing) "Pause" else "Play") }
                    IconButton(next, Modifier.semantics { contentDescription = "Next" }, enabled = canSkip) { Text("▶▶") }
                }
                Text("Lightweight player", style = MaterialTheme.typography.labelMedium)
                TextButton(onClick = { close(); PlayerRecovery.set(false) }) {
                    Text("Restore full player", color = Color.White)
                }
                PlayerRecovery.report()?.let { report ->
                    TextButton(onClick = {
                        val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                        clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("WAVR crash", report))
                    }) { Text("Copy crash report", color = Color.White) }
                }
            }
        }
    }
}
