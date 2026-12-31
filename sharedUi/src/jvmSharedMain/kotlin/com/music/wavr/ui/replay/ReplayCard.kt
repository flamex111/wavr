package com.music.wavr.ui.replay

import androidx.compose.foundation.border
import androidx.compose.foundation.background
import com.music.wavr.ui.player.DotArtworkImage
import com.music.wavr.ui.theme.rememberArtworkPalette
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.music.wavr.sharedui.resources.*
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import com.music.wavr.ui.player.MeshGradientBackground
import com.music.wavr.ui.player.rememberArtworkColors
import java.util.Locale

/** A clickable listening summary with a full-bleed sleeve and frosted caption. */
@Composable
fun ReplayCreditCard(
    label: String,
    value: String,
    detail: String?,
    artworkUrl: String?,
    /** Whose card it is. Empty falls back to the localized listener label. */
    holder: String,
    /** `MM/YY`, or null when there is nothing to date it from. */
    memberSince: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = rememberArtworkPalette(artworkUrl, dark = true)
    val fallback = listOf(Color(0xFF225870), Color(0xFF514781), Color(0xFF82474F), Color(0xFF175756))
    val tone = if (artworkUrl.isNullOrBlank()) fallback[label.hashCode() and 3] else palette.wash
    Box(
        modifier.aspectRatio(1.68f).clip(CardShape)
            .background(Brush.linearGradient(listOf(tone, Color(0xFF132332))))
            .border(.85.dp, Brush.linearGradient(listOf(
                Color.White.copy(alpha = .56f), Color.Transparent, Color.White.copy(alpha = .24f)
            )), CardShape).clickable(onClick = onClick)
    ) {
        if (!artworkUrl.isNullOrBlank()) {
            DotArtworkImage(model = artworkUrl, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize())
        }
        Box(Modifier.matchParentSize().background(Brush.horizontalGradient(listOf(
            tone, tone.copy(alpha = .86f), Color.Transparent
        ))).background(Brush.verticalGradient(listOf(
            Color(0x28000000), Color(0x60000000), Color(0xB4090E18)
        ))))
        Column(Modifier.fillMaxSize().padding(horizontal = 17.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = MaterialTheme.typography.labelLarge, color = Color.White,
                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f))
                androidx.compose.foundation.Image(painterResource(Res.drawable.wavr_mark_silver),
                    null, modifier = Modifier.size(28.dp, 18.dp))
            }
            Spacer(Modifier.weight(1f))
            Text(value, fontWeight = FontWeight.Bold, fontSize = if (value.length < 8) 37.sp else 23.sp,
                lineHeight = if (value.length < 8) 40.sp else 25.sp,
                color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(8.dp))
            val capsule = RoundedCornerShape(50)
            Text(detail?.takeIf(String::isNotBlank) ?: holder.ifBlank { stringResource(Res.string.default_replay_holder) },
                color = Color.White, style = MaterialTheme.typography.labelMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clip(capsule).background(Color.White.copy(alpha = .13f))
                    .border(.7.dp, Color.White.copy(alpha = .26f), capsule)
                    .padding(horizontal = 11.dp, vertical = 5.dp))
        }
    }
}

/**
 * A rank badge. Number one is the accent; the rest are quiet, because a chart
 * where every position shouts has no first place.
 */
@Composable
fun RankBadge(rank: Int, accent: Color, modifier: Modifier = Modifier) {
    Text(
        text = rank.toString(),
        style = if (rank == 1) {
            MaterialTheme.typography.titleLarge
        } else {
            MaterialTheme.typography.titleMedium
        },
        fontWeight = FontWeight.W800,
        color = if (rank == 1) accent else Color.White.copy(alpha = 0.45f),
        modifier = modifier.width(28.dp),
    )
}

/**
 * A stand-in cover for a row that has no artwork — a genre, which is a word
 * rather than a release. Its initial on a colour derived from the word itself,
 * so the same genre is the same colour every time the page is opened.
 */
@Composable
fun InitialTile(text: String, size: Dp, shape: Shape) {
    val hue = (text.hashCode().toFloat() % 360f + 360f) % 360f
    val color = Color.hsl(hue, 0.55f, 0.45f)
    Box(
        Modifier
            .size(size)
            .clip(shape)
            .background(Brush.linearGradient(listOf(color, color.copy(alpha = 0.55f)))),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text.take(1).uppercase(Locale.ROOT),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.W800,
            color = Color.White,
        )
    }
}

private val CardShape = RoundedCornerShape(25.dp)
