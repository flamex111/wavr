package com.music.wavr.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Presentation theme for synced lyrics on mobile, ported from wavr-desktop.
 */
enum class LyricsTheme(val label: String, val subtitle: String) {
    CLASSIC("Classic", "Apple Music-style synced lines"),
    DISPATCH("Dispatch", "Story cards: route map, vinyl, chat, voice & ticket"),
    CELESTIAL("Celestial", "Night-sky word constellations & star trails");

    fun next(): LyricsTheme = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromName(raw: String?): LyricsTheme =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: CLASSIC
    }
}

/** Compact frosted pill shown inside themed lyrics stages for instant theme cycling. */
@Composable
internal fun LyricsThemeChip(
    current: LyricsTheme,
    onCycle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.14f), CircleShape)
            .border(0.8.dp, Color.White.copy(alpha = 0.30f), CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onCycle,
            )
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = current.label,
            color = Color.White,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** Helper to find the active lyric index at [positionMs] with binary search. */
internal fun activeLyricIndex(lines: List<com.music.wavr.data.lyrics.LyricLine>, positionMs: Long): Int {
    if (lines.isEmpty()) return -1
    var lo = 0
    var hi = lines.lastIndex
    var best = -1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (lines[mid].timeMs <= positionMs) {
            best = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    return best
}

/** Weighted word start times for line-synced lyrics (ported from wavr-desktop). */
internal fun weightedWordStarts(tokens: List<String>, startMs: Long, spanMs: Long): LongArray {
    if (tokens.isEmpty()) return LongArray(0)
    val totalBudget = minOf(spanMs * 0.84, maxOf(600.0, tokens.size * 360.0))
    val weights = DoubleArray(tokens.size) { i ->
        val tok = tokens[i]
        val clean = tok.count { it.isLetterOrDigit() || it in '\u0900'..'\u097F' }
        val base = maxOf(2.2, clean + 1.2)
        if (tok.isNotEmpty() && tok.last() in ",;.!?…") base + 1.8 else base
    }
    val totalWeight = weights.sum().takeIf { it > 0.0 } ?: 1.0
    var acc = 0.0
    return LongArray(tokens.size) { i ->
        val t = startMs + ((acc / totalWeight) * totalBudget).toLong()
        acc += weights[i]
        t
    }
}
