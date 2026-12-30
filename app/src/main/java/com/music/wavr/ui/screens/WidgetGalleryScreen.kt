package com.music.wavr.ui.screens

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.wavr.R
import com.music.wavr.ui.icons.SfIcons
import com.music.wavr.widget.MediaWidgetImmersive
import com.music.wavr.widget.MediaWidgetNowPlaying
import com.music.wavr.widget.MediaWidgetPill
import com.music.wavr.widget.MediaWidgetSquare
import com.music.wavr.widget.MediaWidgetWide

/**
 * The widget gallery: every WAVR home-screen widget, previewed in the
 * obsidian / ivory / silver identity it ships in, with a button that asks
 * the launcher to pin it (API 26+, where the launcher supports it) and the
 * manual route written out for launchers that do not.
 */
private data class WidgetEntry(
    val name: String,
    val size: String,
    val detail: String,
    val provider: Class<*>,
    val aspect: Float,
)

private val WIDGET_ENTRIES = listOf(
    WidgetEntry(
        name = "WAVR Signature",
        size = "4 × 2",
        detail = "The hero widget. Large artwork, progress, favourite and playback controls on obsidian tinted with the sleeve's colours.",
        provider = MediaWidgetWide::class.java,
        aspect = 2.27f,
    ),
    WidgetEntry(
        name = "WAVR Mini",
        size = "4 × 1",
        detail = "One quiet row: artwork, the track, and previous / play / next as bare glyphs.",
        provider = MediaWidgetPill::class.java,
        aspect = 3.9f,
    ),
    WidgetEntry(
        name = "WAVR Artwork",
        size = "2 × 2",
        detail = "The album cover full-bleed, with the track and a single play/pause control.",
        provider = MediaWidgetSquare::class.java,
        aspect = 1f,
    ),
    WidgetEntry(
        name = "WAVR Immersive",
        size = "4 × 3",
        detail = "Large artwork with room to breathe: progress with times, shuffle, repeat and favourite.",
        provider = MediaWidgetImmersive::class.java,
        aspect = 1.39f,
    ),
    WidgetEntry(
        name = "WAVR Now Playing",
        size = "4 × 4",
        detail = "The full dashboard: artwork, album, timeline and every control.",
        provider = MediaWidgetNowPlaying::class.java,
        aspect = 1f,
    ),
)

private val Obsidian = Color(0xFF050505)
private val Charcoal = Color(0xFF111111)
private val Ivory = Color(0xFFF2F0E8)
private val Silver = Color(0xFFA7A7A7)
private val BlueGrey = Color(0xFF758A9A)

@Composable
fun WidgetGalleryScreen(contentPadding: PaddingValues) {
    val context = LocalContext.current
    var pinMessage by remember { mutableStateOf<String?>(null) }
    val pinSupported = remember {
        runCatching {
            AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported
        }.getOrDefault(false)
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
    ) {
        SettingsPageTitle("Widgets")
        Text(
            text = "WAVR on your home screen, in obsidian and silver. Every widget " +
                "follows the playing track, its artwork colours and its progress, " +
                "and every button drives the same playback as the app.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        )
        Spacer(Modifier.height(12.dp))

        for (entry in WIDGET_ENTRIES) {
            SettingsGroup(topSpacing = 0.dp) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    WidgetPreview(entry)
                    Spacer(Modifier.height(14.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = entry.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = entry.size,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = entry.detail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (pinSupported) {
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = {
                                val asked = runCatching {
                                    AppWidgetManager.getInstance(context).requestPinAppWidget(
                                        ComponentName(context, entry.provider),
                                        null,
                                        null,
                                    )
                                }.getOrDefault(false)
                                pinMessage = if (asked) {
                                    "Follow the launcher prompt to place ${entry.name}."
                                } else {
                                    "This launcher did not accept the request. " +
                                        "Long-press the home screen, tap Widgets, then choose wavr."
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Ivory,
                                contentColor = Obsidian,
                            ),
                        ) {
                            Text("Add to home screen")
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        pinMessage?.let { message ->
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
        }

        SettingsGroup(topSpacing = 0.dp) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                Text(
                    text = "Adding a widget by hand",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "1. Long-press an empty space on your home screen.\n" +
                        "2. Tap Widgets.\n" +
                        "3. Find wavr and choose a widget.\n" +
                        "4. Drag it into place, then long-press it any time to resize.\n\n" +
                        "Tap the artwork or the song name on any widget to open wavr " +
                        "on the now-playing screen.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** A still of the widget in its shipped colours; the real one carries the live cover. */
@Composable
private fun WidgetPreview(entry: WidgetEntry) {
    val shape = RoundedCornerShape(24.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(entry.aspect)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF232D38), Charcoal, Obsidian),
                ),
            )
            .border(1.dp, Silver.copy(alpha = 0.3f), shape)
            .padding(16.dp),
    ) {
        when (entry.provider) {
            MediaWidgetSquare::class.java -> {
                Column(Modifier.fillMaxSize()) {
                    Image(
                        painter = painterResource(R.drawable.wavr_widget_logo),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(width = 27.dp, height = 18.dp),
                    )
                    Spacer(Modifier.weight(1f))
                    PreviewTrack(titleSize = 17, artistSize = 13)
                }
            }
            MediaWidgetNowPlaying::class.java -> {
                Column(Modifier.fillMaxSize()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(R.drawable.wavr_widget_logo),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(width = 27.dp, height = 18.dp),
                        )
                        Spacer(Modifier.weight(1f))
                        PreviewGlyph(R.drawable.ic_widget_star, 18)
                    }
                    Spacer(Modifier.height(14.dp))
                    PreviewCover(Modifier.fillMaxWidth().weight(1f))
                    Spacer(Modifier.height(14.dp))
                    PreviewTrack(titleSize = 18, artistSize = 13)
                    Spacer(Modifier.height(10.dp))
                    PreviewProgress()
                    Spacer(Modifier.height(10.dp))
                    PreviewTransport(full = true)
                }
            }
            MediaWidgetPill::class.java -> {
                Row(
                    Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PreviewCover(Modifier.size(48.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        PreviewTrack(titleSize = 15, artistSize = 12)
                    }
                    PreviewTransport(full = false)
                }
            }
            else -> {
                Row(
                    Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PreviewCover(
                        Modifier
                            .fillMaxWidth(0.36f)
                            .aspectRatio(1f),
                    )
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(
                                painter = painterResource(R.drawable.wavr_widget_logo),
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.size(width = 24.dp, height = 16.dp),
                            )
                            Spacer(Modifier.weight(1f))
                            PreviewGlyph(R.drawable.ic_widget_star, 16)
                        }
                        Spacer(Modifier.height(8.dp))
                        PreviewTrack(titleSize = 16, artistSize = 12)
                        Spacer(Modifier.height(10.dp))
                        PreviewProgress()
                        Spacer(Modifier.height(8.dp))
                        PreviewTransport(
                            full = entry.provider == MediaWidgetImmersive::class.java,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewCover(modifier: Modifier) {
    Box(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(
                Brush.linearGradient(listOf(BlueGrey, Color(0xFF2A3542), Obsidian)),
            )
            .border(1.dp, Silver.copy(alpha = 0.25f), RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = SfIcons.MusicNote,
            contentDescription = null,
            tint = Ivory.copy(alpha = 0.85f),
            modifier = Modifier.size(30.dp),
        )
    }
}

@Composable
private fun PreviewTrack(titleSize: Int, artistSize: Int) {
    Text(
        text = "Song title",
        color = Ivory,
        fontSize = titleSize.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
    )
    Text(
        text = "Artist",
        color = Silver,
        fontSize = artistSize.sp,
        maxLines = 1,
    )
}

@Composable
private fun PreviewProgress() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(3.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(Silver.copy(alpha = 0.25f)),
    ) {
        Box(
            Modifier
                .fillMaxWidth(0.38f)
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Brush.horizontalGradient(listOf(BlueGrey, Ivory))),
        )
    }
}

@Composable
private fun PreviewTransport(full: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (full) PreviewGlyph(R.drawable.ic_widget_shuffle, 17)
        PreviewGlyph(R.drawable.ic_widget_previous, 19)
        PreviewGlyph(R.drawable.ic_widget_play, 23)
        PreviewGlyph(R.drawable.ic_widget_next, 19)
        if (full) PreviewGlyph(R.drawable.ic_widget_repeat, 17)
    }
}

@Composable
private fun PreviewGlyph(drawable: Int, sizeDp: Int) {
    Icon(
        painter = painterResource(drawable),
        contentDescription = null,
        tint = Ivory,
        modifier = Modifier.size(sizeDp.dp),
    )
}
