package com.music.wavr.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Canvas as GraphicsCanvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.text.drawText
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow as TextOverflowMode
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import androidx.compose.ui.layout.ContentScale
import com.music.wavr.data.canvas.CanvasArtwork
import com.music.wavr.data.settings.PlayerTheme
import com.music.wavr.ui.graphics.forPixelAccess
import com.music.wavr.ui.graphics.toImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.music.wavr.data.lyrics.LyricLine
import com.music.wavr.data.model.LikeStatus
import com.music.wavr.data.model.Song
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

private val DotRed = Color(0xFFE60012)
private val DotPanel = Color(0xFF1C1C1E)
private val DotGrey = Color(0xFF8E8E93)

/**
 * Liquid-glass surface for dot-theme controls: translucent panel, top-light
 * gradient and a hairline rim, so the black page and cover colours show
 * through softly while dot text/icons stay readable. The shared UI module
 * has no backdrop-blur pipeline (that lives in the app module's nav/mini
 * player), so this is the lightweight glass match, not a sampled blur.
 */
private fun Modifier.dotGlass(shape: androidx.compose.ui.graphics.Shape): Modifier =
    clip(shape)
        .background(
            Brush.verticalGradient(
                listOf(Color.White.copy(alpha = 0.16f), Color(0xFF1C1C1E).copy(alpha = 0.55f)),
            ),
            shape,
        )
        .border(0.5.dp, Color.White.copy(alpha = 0.18f), shape)

private class DotSample(
    val widthPx: Int,
    val heightPx: Int,
    val points: List<Offset>,
    val radiusPx: Float,
)

/**
 * Fine dot-matrix text: the real letterforms are rendered once, then
 * sampled on a small, even dot grid, so names, numbers and lyrics read as
 * clean rows of tiny dots (like the Nothing screenshots) instead of coarse
 * 5x7 blobs. Any script works, Hindi included, because it samples the
 * rendered text rather than a fixed glyph table.
 */
private fun sampleDotText(
    text: String,
    dot: Dp,
    maxLines: Int,
    maxWidthPx: Int,
    measurer: androidx.compose.ui.text.TextMeasurer,
    density: Density,
): DotSample {
    val style = TextStyle(
        fontSize = (dot.value * 8.4f).sp,
        fontWeight = FontWeight.Bold,
        lineHeight = (dot.value * 10.2f).sp,
        letterSpacing = (dot.value * 0.18f).sp,
    )
    val constraints =
        if (maxWidthPx == Int.MAX_VALUE) Constraints() else Constraints(maxWidth = maxWidthPx)
    val layout = measurer.measure(
        AnnotatedString(text),
        style = style,
        overflow = TextOverflowMode.Visible,
        softWrap = true,
        maxLines = maxLines,
        constraints = constraints,
    )
    val width = layout.size.width.coerceAtLeast(1)
    val height = layout.size.height.coerceAtLeast(1)
    val bitmap = ImageBitmap(width, height)
    CanvasDrawScope().draw(
        density,
        LayoutDirection.Ltr,
        GraphicsCanvas(bitmap),
        Size(width.toFloat(), height.toFloat()),
    ) {
        drawText(layout, color = Color.White)
    }
    val pixels = IntArray(width * height)
    bitmap.readPixels(pixels)
    val step = with(density) { (dot * 0.5f).toPx() }.coerceAtLeast(2.5f)
    val points = mutableListOf<Offset>()
    // Area-averaged alpha per cell with a uniform dot radius, so letters
    // stay whole and even instead of breaking on single-pixel samples.
    var cy = 0f
    while (cy < height) {
        var cx = 0f
        while (cx < width) {
            val x1 = minOf(width, (cx + step).toInt().coerceAtLeast(cx.toInt() + 1))
            val y1 = minOf(height, (cy + step).toInt().coerceAtLeast(cy.toInt() + 1))
            var sum = 0L
            var count = 0
            for (yy in cy.toInt() until y1) for (xx in cx.toInt() until x1) {
                sum += (pixels[yy * width + xx] ushr 24) and 0xFF
                count++
            }
            if (count > 0 && sum / count > 90) points += Offset(cx + step / 2f, cy + step / 2f)
            cx += step
        }
        cy += step
    }
    return DotSample(width, height, points, step * 0.42f)
}

/**
 * Clean SF text at the size the old dot sampling used. Krishna's 1.11.81
 * device verdict: sampled dot type was unreadable everywhere (rows,
 * headings, lyrics, times), so text is plain SF again and only the
 * artwork keeps the dot rendering. Same API and size mapping, so every
 * call site keeps its layout.
 */
@Composable
fun DotText(
    text: String,
    color: Color = Color.White,
    dot: Dp = 3.dp,
    maxLines: Int = 2,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        color = color,
        style = TextStyle(
            fontSize = (dot.value * 8.4f).sp,
            fontWeight = FontWeight.Bold,
            lineHeight = (dot.value * 10.6f).sp,
        ),
        maxLines = maxLines,
        overflow = TextOverflowMode.Ellipsis,
        modifier = modifier,
    )
}

private class DotArtGrid(val colors: IntArray, val radii: FloatArray, val grid: Int)

/** Sampled cover grids, kept per artwork so returning to a song is instant. */
private val dotArtCache = mutableMapOf<String, DotArtGrid>()

private fun buildDotArtGrid(pixels: IntArray, grid: Int): DotArtGrid {
    val luminance = FloatArray(grid * grid)
    var min = Float.MAX_VALUE
    var maxLum = 0f
    for (i in pixels.indices) {
        val argb = pixels[i]
        val alpha = ((argb ushr 24) and 0xFF) / 255f
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        val lum = (0.2126f * r + 0.7152f * g + 0.0722f * b) / 255f * alpha
        luminance[i] = lum
        if (lum < min) min = lum
        if (lum > maxLum) maxLum = lum
    }
    // Percentile contrast stretch: ignore outlier pixels so faces and
    // mid-tones keep detail instead of washing out.
    val sorted = luminance.sortedArray()
    val lo = sorted[(sorted.size * 0.02f).toInt().coerceIn(0, sorted.size - 1)]
    val hi = sorted[(sorted.size * 0.98f).toInt().coerceIn(0, sorted.size - 1)]
    val range = (hi - lo).coerceAtLeast(0.05f)
    val colors = IntArray(grid * grid)
    val radii = FloatArray(grid * grid)
    for (i in pixels.indices) {
        val argb = pixels[i]
        // Contrast-stretched brightness so the picture stays recognisable
        // in dots; the cover's own colour is kept in the dots, mostly
        // drained to grey with a hint of the real hue.
        val norm = ((luminance[i] - lo) / range).coerceIn(0f, 1f)
        // The cover's real colours, only gently lifted so dark art stays
        // readable in dots. The old saturation boost + coarse quantization
        // washed home covers into flat mint/pink bands (1.11.81 verdict).
        val lift = 0.92f + 0.16f * norm
        val r = ((argb shr 16) and 0xFF) * lift
        val g = ((argb shr 8) and 0xFF) * lift
        val b = (argb and 0xFF) * lift
        colors[i] = (0xFF shl 24) or
            (r.toInt().coerceIn(0, 255) shl 16) or
            (g.toInt().coerceIn(0, 255) shl 8) or
            b.toInt().coerceIn(0, 255)
        radii[i] = 0.47f
    }
    return DotArtGrid(colors, radii, grid)
}

/**
 * Album artwork sampled into a dot grid: every dot's brightness, size and
 * size come from the real cover pixel under it, so the artwork
 * itself is recognisable in dots. Dim dot pattern
 * while loading or when there is no art.
 */
@Composable
fun DotHeading(text: String, modifier: Modifier = Modifier) {
    // Clean SF heading in every theme (1.11.81 dot type was unreadable).
    Text(
        text = text,
        style = MaterialTheme.typography.displayLarge,
        color = MaterialTheme.colorScheme.onBackground,
        maxLines = 1,
        overflow = TextOverflowMode.Ellipsis,
        modifier = modifier,
    )
}

/** App-wide label: clean SF text in every theme; only artwork is dots. */
@Composable
fun DotLabel(
    text: String,
    color: Color = Color.White,
    dot: Dp = 1.9.dp,
    maxLines: Int = 1,
    style: TextStyle? = null,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = style ?: MaterialTheme.typography.bodyMedium,
        color = color,
        maxLines = maxLines,
        overflow = TextOverflowMode.Ellipsis,
        modifier = modifier,
    )
}

@Composable
fun rememberDotMatrixTheme(): Boolean {
    val theme by PlayerSettings.playerTheme.collectAsState()
    return theme == PlayerTheme.DOT_MATRIX
}

/**
 * Cover image that becomes sampled colour dots under Dot Matrix, everywhere
 * covers appear (home, search, library, detail, queue rows and cards).
 * Small grid + shared cache keeps lists cheap; normal cover otherwise.
 */
@Composable
fun DotArtworkImage(
    model: String?,
    contentDescription: String? = null,
    contentScale: ContentScale = ContentScale.Crop,
    modifier: Modifier = Modifier,
) {
    if (rememberDotMatrixTheme()) {
        DotMatrixArtwork(model, modifier, grid = 48, circular = false)
    } else {
        var failed by remember(model) { mutableStateOf(false) }
        var attempt by remember(model) { mutableStateOf(0) }
        if (failed && attempt == 0 && model?.startsWith("https://") == true) {
            LaunchedEffect(model) {
                kotlinx.coroutines.delay(750L)
                attempt++
                failed = false
            }
        }
        androidx.compose.runtime.key(model, attempt) {
            AsyncImage(model = model, contentDescription = contentDescription,
                contentScale = contentScale, modifier = modifier,
                onError = { if (attempt == 0) failed = true })
        }
    }
}

@Composable
fun DotMatrixArtwork(
    artworkUrl: String?,
    modifier: Modifier = Modifier,
    grid: Int = 64,
    circular: Boolean = false,
) {
    val context = LocalPlatformContext.current
    var sampled by remember(artworkUrl, grid) {
        mutableStateOf(artworkUrl?.let { dotArtCache["$grid|$it"] })
    }
    LaunchedEffect(artworkUrl, grid) {
        if (artworkUrl == null || sampled != null) return@LaunchedEffect
        // Root cause of the blank cover: drawing the AsyncImagePainter into
        // a tiny canvas read back transparent pixels (hardware bitmap, no
        // pixel access), so every dot sampled black. Load through Coil
        // with forPixelAccess like the mesh backdrop does, then sample the
        // decoded bitmap's centre square.
        val decodePx = (grid * 6).coerceAtLeast(144)
        val request = ImageRequest.Builder(context)
            .data(artworkUrl)
            .size(decodePx)
            .forPixelAccess()
            .build()
        val result = runCatching {
            SingletonImageLoader.get(context).execute(request)
        }.getOrNull()
        val bitmap = (result as? SuccessResult)?.image?.let {
            runCatching { it.toImageBitmap() }.getOrNull()
        }
        if (bitmap == null || bitmap.width <= 0 || bitmap.height <= 0) {
            return@LaunchedEffect
        }
        val built = withContext(Dispatchers.Default) { dotGridFromBitmap(bitmap, grid) }
        sampled = built
        if (built != null) {
            if (dotArtCache.size > 64) dotArtCache.clear()
            dotArtCache["$grid|$artworkUrl"] = built
        }
    }
    Box(modifier) {
        if (sampled == null && artworkUrl != null) {
            // Never a blank square: the real cover shows while dots are
            // sampled, and stays if sampling fails.
            AsyncImage(
                model = artworkUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Canvas(Modifier.fillMaxSize()) {
            if (sampled != null) drawRect(Color.Black)
            // Fill the whole card, edge to edge: the old min-dimension
            // centre square left wide home cards cropped/letterboxed.
            val stepX = size.width / grid
            val stepY = size.height / grid
            val step = minOf(stepX, stepY)
            val centre = Offset(size.width / 2f, size.height / 2f)
            val outer = size.minDimension / 2f
            val art = sampled
            for (row in 0 until grid) {
                for (col in 0 until grid) {
                    val point = Offset(
                        (col + 0.5f) * stepX,
                        (row + 0.5f) * stepY,
                    )
                    if (circular) {
                        val dx = point.x - centre.x
                        val dy = point.y - centre.y
                        if (sqrt(dx * dx + dy * dy) > outer - step * 0.4f) continue
                    }
                    if (art != null) {
                        val index = row * grid + col
                        drawCircle(
                            color = Color(art.colors[index]),
                            radius = step * art.radii[index],
                            center = point,
                        )
                    }
                }
            }
        }
    }
}


private fun dotGridFromBitmap(bitmap: ImageBitmap, grid: Int): DotArtGrid? {
    if (bitmap.width <= 0 || bitmap.height <= 0) return null
    // Full frame, never centre-cropped: home radio/artist art is not
    // square, and cropping it cut faces and titles off the dot cover
    // (1.11.81 verdict). The whole picture maps onto the grid.
    val sideX = bitmap.width
    val sideY = bitmap.height
    val x0 = 0
    val y0 = 0
    val all = IntArray(bitmap.width * bitmap.height)
    bitmap.readPixels(all)
    val pixels = IntArray(grid * grid)
    // Box-average each cell instead of single-pixel sampling, so the
    // dot artwork is smooth and recognisable, not noisy.
    for (row in 0 until grid) for (col in 0 until grid) {
        val sx0 = x0 + (col.toFloat() / grid * sideX).toInt()
        val sx1 = (x0 + ((col + 1).toFloat() / grid * sideX).toInt()).coerceAtLeast(sx0 + 1)
        val sy0 = y0 + (row.toFloat() / grid * sideY).toInt()
        val sy1 = (y0 + ((row + 1).toFloat() / grid * sideY).toInt()).coerceAtLeast(sy0 + 1)
        var rSum = 0L; var gSum = 0L; var bSum = 0L; var aSum = 0L; var count = 0
        for (yy in sy0 until minOf(sy1, y0 + sideY)) for (xx in sx0 until minOf(sx1, x0 + sideX)) {
            val px = all[yy * bitmap.width + xx]
            aSum += (px ushr 24) and 0xFF
            rSum += (px shr 16) and 0xFF
            gSum += (px shr 8) and 0xFF
            bSum += px and 0xFF
            count++
        }
        pixels[row * grid + col] = if (count == 0) 0 else
            (((aSum / count).toInt()) shl 24) or (((rSum / count).toInt()) shl 16) or
                (((gSum / count).toInt()) shl 8) or (bSum / count).toInt()
    }
    return buildDotArtGrid(pixels, grid)
}

/**
 * Animated album art (Apple first, Spotify canvas next — the caller's
 * existing priority) rendered in dot style: the clip plays underneath
 * and its frames are sampled into the same colour-dot grid as the still
 * cover, so the artwork moves in dots. Static dot cover until the
 * first frame lands, and for good if the clip never renders.
 */
@Composable
fun DotAnimatedArtwork(
    canvas: CanvasArtwork,
    isPlaying: Boolean,
    artworkUrl: String?,
    modifier: Modifier = Modifier,
    grid: Int = 64,
    paused: Boolean = false,
) {
    var frame by remember(canvas.url, grid) { mutableStateOf<DotArtGrid?>(null) }
    Box(modifier.then(if (frame != null || artworkUrl != null) Modifier.background(Color.Black) else Modifier)) {
        CanvasArtworkPlayer(
            canvas = canvas,
            isPlaying = isPlaying,
            modifier = Modifier.fillMaxSize(),
            frameCapturePx = 168,
            refreshFrameEveryMs = 140L,
            pausedForTransition = paused,
            onFrameCaptured = { bitmap ->
                dotGridFromBitmap(bitmap, grid)?.let { frame = it }
            },
        )
        val art = frame
        if (art == null) {
            // No frame yet: static dot cover, or the black ground alone
            // when there is no still artwork either (home cards).
            if (artworkUrl != null) {
                DotMatrixArtwork(artworkUrl, Modifier.fillMaxSize(), grid = grid, circular = false)
            }
        } else {
            Canvas(Modifier.fillMaxSize()) {
                drawRect(Color.Black)
                val stepX = size.width / grid
                val stepY = size.height / grid
                val step = minOf(stepX, stepY)
                for (row in 0 until grid) for (col in 0 until grid) {
                    val index = row * grid + col
                    drawCircle(
                        color = Color(art.colors[index]),
                        radius = step * art.radii[index],
                        center = Offset(
                            (col + 0.5f) * stepX,
                            (row + 0.5f) * stepY,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun DotCircleButton(icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape)
            .then(if (selected) Modifier.background(Color.White) else Modifier.dotGlass(CircleShape))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = if (selected) Color.Black else DotGrey, modifier = Modifier.size(20.dp))
    }
}

/** Wide white pill for the selected mode, bare grey glyphs for the rest. */
@Composable
private fun DotPillButton(icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(width = 52.dp, height = 36.dp).clip(RoundedCornerShape(50))
            .background(if (selected) Color.White else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (selected) Color.Black else DotGrey,
            modifier = Modifier.size(20.dp),
        )
    }
}

private fun dotTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return "${total / 60}:${(total % 60).toString().padStart(2, '0')}"
}

/**
 * Dot Matrix player: rounded-square dot-rendered cover, dot
 * title, pill mode row, dotted progress with red playhead and big rounded
 * transport blocks. Existing actions row (lyrics/queue/shuffle/repeat/
 * output) is reused untouched below, so nothing functional is lost.
 */
@Composable
internal fun DotMatrixPlayer(
    song: Song,
    artworkUrl: String?,
    isPlaying: Boolean,
    isLoading: Boolean,
    shown: () -> Float,
    durationMs: Long,
    likeStatus: LikeStatus,
    previousEnabled: Boolean,
    nextEnabled: Boolean,
    onToggleLike: () -> Unit,
    onOpenMenu: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenQueue: () -> Unit,
    canvas: CanvasArtwork? = null,
    panel: (@Composable () -> Unit)? = null,
    panelIsQueue: Boolean = false,
    onClosePanel: () -> Unit = {},
    actions: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fraction = shown().coerceIn(0f, 1f)
    // Same composition as the default player Krishna called perfect:
    // the cover's own colours wash the whole screen (blurred artwork
    // under a dark gradient, like the lyrics glass), a large square
    // cover, clean title/artist, slim progress, plain big transport.
    // Dot Matrix changes the rendering (dot cover, dot type), not the
    // layout. No opaque black page, no extra pill row, no blocks.
    Box(modifier.fillMaxSize()) {
        if (artworkUrl != null) {
            AsyncImage(
                model = artworkUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().blur(72.dp).alpha(0.85f),
            )
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    listOf(
                        Color.Black.copy(alpha = 0.18f),
                        Color.Black.copy(alpha = 0.42f),
                        Color.Black.copy(alpha = 0.66f),
                    ),
                ),
            ),
        )
    Column(
        Modifier.fillMaxSize().statusBarsPadding()
            .navigationBarsPadding().padding(horizontal = 24.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            DotCircleButton(Icons.Rounded.MoreHoriz, selected = false, onClick = onOpenMenu)
        }
        Spacer(Modifier.height(14.dp))
        // Square album cover sampled into dots: the whole artwork, in
        // dots, edge to edge with only a slight corner rounding, so no
        // part of the cover is cropped away. The
        // weight above bounds it by the space left between the header
        // and the pill row, so the controls below never clip.
        if (panel != null) {
            Column(Modifier.fillMaxWidth().weight(1f)) {
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DotMatrixArtwork(
                        artworkUrl,
                        Modifier.size(54.dp).clip(RoundedCornerShape(10.dp)),
                        grid = 24,
                        circular = false,
                    )
                    Spacer(Modifier.size(14.dp))
                    Column(Modifier.weight(1f)) {
                        DotText(song.title, dot = 2.6.dp, maxLines = 1)
                        Text(
                            text = song.artist,
                            style = MaterialTheme.typography.bodyMedium,
                            color = DotGrey,
                            maxLines = 1,
                            overflow = TextOverflowMode.Ellipsis,
                        )
                    }
                }
                Box(Modifier.fillMaxWidth().weight(1f)) { panel() }
            }
        } else BoxWithConstraints(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            val size = minOf(maxWidth, maxHeight, 380.dp)
            val frame = RoundedCornerShape(16.dp)
            Box(
                Modifier.size(size).clip(frame).background(Color.Black)
                    .border(1.dp, Color(0xFF2C2C2E), frame),
            ) {
                if (canvas != null) {
                    DotAnimatedArtwork(canvas, isPlaying, artworkUrl, Modifier.fillMaxSize(), grid = 72)
                } else {
                    DotMatrixArtwork(artworkUrl, Modifier.fillMaxSize(), grid = 72, circular = false)
                }
            }
        }
        Spacer(Modifier.height(28.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            DotText(song.title, dot = 3.0.dp, maxLines = 2, modifier = Modifier.weight(1f))
            Spacer(Modifier.size(14.dp))
            Box(
                Modifier.size(36.dp).clip(CircleShape).dotGlass(CircleShape).clickable(onClick = onToggleLike),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (likeStatus == LikeStatus.LIKE) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = null,
                    tint = if (likeStatus == LikeStatus.LIKE) DotRed else Color.White,
                    modifier = Modifier.size(23.dp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        // Artist in the app's SF font (MaterialTheme typography carries
        // SFProDisplay), not dot text; the title above stays dot-matrix.
        Text(
            text = song.artist,
            style = MaterialTheme.typography.bodyLarge,
            color = DotGrey,
            maxLines = 1,
            overflow = TextOverflowMode.Visible,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(16.dp))
        // Dotted progress, red playhead, tap or drag to seek.
        Canvas(
            Modifier.fillMaxWidth().height(20.dp)
                .pointerInput(durationMs) {
                    detectTapGestures { offset ->
                        if (size.width > 0) onSeekFraction((offset.x / size.width).coerceIn(0f, 1f))
                    }
                }
                .pointerInput(durationMs) {
                    detectDragGestures { change, _ ->
                        if (size.width > 0) {
                            onSeekFraction((change.position.x / size.width).coerceIn(0f, 1f))
                        }
                    }
                },
        ) {
            // Dotted waveform: each column's height varies like the
            // screenshot, played dots white, the rest dim, red playhead.
            val cols = 72
            val stepX = size.width / cols
            val stepY = size.height / 7f
            for (col in 0 until cols) {
                val played = col.toFloat() / cols <= fraction
                val wave = 0.25f + 0.75f * abs(sin(col * 0.62f) * 0.65f + sin(col * 0.23f + 1.7f) * 0.35f)
                val rows = (wave * 5f).toInt().coerceIn(1, 5)
                val top = (5 - rows) / 2f
                for (row in 0 until rows) {
                    drawCircle(
                        color = if (played) Color.White else Color(0xFF3A3A3C),
                        radius = stepY * 0.24f,
                        center = Offset(
                            col * stepX + stepX / 2,
                            (top + row) * stepY + stepY / 2,
                        ),
                    )
                }
            }
            val headX = fraction * size.width
            for (row in 0 until 9) {
                drawCircle(
                    color = DotRed,
                    radius = stepY * 0.3f,
                    center = Offset(headX, (row - 1f) * stepY + stepY / 2),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth()) {
            DotText(dotTime((fraction * durationMs).toLong()), dot = 2.2.dp, maxLines = 1)
            Spacer(Modifier.weight(1f))
            DotText(dotTime(durationMs), color = DotGrey, dot = 2.2.dp, maxLines = 1)
        }
        // Hi-Res / Lossless / Hi-Quality badge, same measured label as the
        // old player, centred under the progress times.
        Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
            PlaybackQualityLabel(song = song, isLoading = isLoading)
        }
        Spacer(Modifier.height(14.dp))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(64.dp).alpha(if (previousEnabled) 1f else 0.35f)
                    .clickable(enabled = previousEnabled, onClick = onPrevious),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.SkipPrevious, contentDescription = null, tint = Color.White, modifier = Modifier.size(44.dp))
            }
            Box(
                Modifier.size(72.dp).clickable(onClick = onPlayPause),
                contentAlignment = Alignment.Center,
            ) {
                if (isLoading) {
                    CircularProgressIndicator(color = Color.White)
                } else {
                    Icon(
                        if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null, tint = Color.White, modifier = Modifier.size(56.dp),
                    )
                }
            }
            Box(
                Modifier.size(64.dp).alpha(if (nextEnabled) 1f else 0.35f)
                    .clickable(enabled = nextEnabled, onClick = onNext),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.SkipNext, contentDescription = null, tint = Color.White, modifier = Modifier.size(44.dp))
            }
        }
        Spacer(Modifier.height(14.dp))
        actions()
        Spacer(Modifier.height(8.dp))
    }
    }
}

/**
 * Dot-matrix lyrics with the Spotify-style animation Krishna asked for:
 * the active line is the biggest, brightest dot text near the top, its
 * words light up one by one as they are sung (current word red), lines
 * fade and shrink with distance from the active one, and the list
 * smooth-scrolls to keep the active line in the upper third. Same lines,
 * same timings, same tap-to-seek as the normal panel; the header (cover,
 * title, share) is the player's existing collapsed header above this
 * panel. Dot text is sampled once per line/word and cached by remember;
 * animation only moves alpha, scale and colour, never resamples per
 * frame. No blur modifier (shared TV/desktop sources): distance fade is
 * alpha + scale.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DotLyricsPanel(
    lines: List<LyricLine>,
    positionMs: () -> Long,
    onSeekToLine: (Long) -> Unit,
    modifier: Modifier = Modifier,
    /** Cover art for the glass backdrop behind the lyrics, as in the
     * current app: blurred artwork under a dark glass wash. */
    artworkUrl: String? = null,
) {
    var now by remember { mutableLongStateOf(positionMs()) }
    LaunchedEffect(lines) {
        while (true) {
            now = positionMs()
            delay(120)
        }
    }
    val active = remember(lines, now) {
        lines.indexOfLast { it.timeMs <= now && it.text.isNotBlank() }
    }
    val listState = rememberLazyListState()
    LaunchedEffect(active) {
        // One past line stays visible above, active line in the upper
        // third like the screenshot; animated, never a jump.
        if (active > 0) listState.animateScrollToItem(active - 1)
    }
    // Glass backdrop like the current app: the cover, heavily blurred,
    // under a dark gradient wash, with the dot lyrics on the glass.
    Box(modifier.fillMaxSize().clip(RoundedCornerShape(24.dp))) {
        if (artworkUrl != null) {
            AsyncImage(
                model = artworkUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().blur(56.dp).alpha(0.35f),
            )
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    listOf(
                        Color.Black.copy(alpha = 0.30f),
                        Color.Black.copy(alpha = 0.55f),
                    ),
                ),
            ).border(0.5.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(24.dp)),
        )
        if (lines.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                DotText("No lyrics", color = DotGrey, dot = 2.4.dp, maxLines = 1)
            }
            return@Box
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
            contentPadding = PaddingValues(top = 20.dp, bottom = 320.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
        itemsIndexed(lines) { index, line ->
            if (line.text.isBlank()) {
                Spacer(Modifier.height(10.dp))
            } else {
                val distance = abs(index - active)
                val isActive = index == active
                // Bright and readable (1.11.81 verdict: dim/grey): only a
                // gentle falloff away from the sung line.
                val targetAlpha = when {
                    isActive -> 1f
                    distance == 1 -> 0.88f
                    distance == 2 -> 0.74f
                    distance == 3 -> 0.64f
                    else -> 0.55f
                }
                val lineAlpha by animateFloatAsState(
                    targetValue = targetAlpha,
                    animationSpec = tween(durationMillis = 450),
                    label = "dotLyricAlpha",
                )
                val lineScale by animateFloatAsState(
                    targetValue = if (isActive) 1f else 0.97f,
                    animationSpec = spring(dampingRatio = 0.85f, stiffness = 220f),
                    label = "dotLyricScale",
                )
                Box(
                    Modifier.fillMaxWidth()
                        .graphicsLayer {
                            alpha = lineAlpha
                            scaleX = lineScale
                            scaleY = lineScale
                            transformOrigin = TransformOrigin(0f, 0.5f)
                        }
                        .clickable { onSeekToLine(line.timeMs) },
                ) {
                    if (isActive && line.words.isNotEmpty()) {
                        FlowRow(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            line.words.forEach { word ->
                                val sung = now >= word.startMs
                                val current = sung && now < word.endMs
                                val wordColor by animateColorAsState(
                                    targetValue = when {
                                        current -> DotRed
                                        sung -> Color.White
                                        else -> Color(0xFFD1D1D6)
                                    },
                                    animationSpec = tween(durationMillis = 280),
                                    label = "dotLyricWord",
                                )
                                DotText(word.text, color = wordColor, dot = 3.0.dp, maxLines = 2)
                            }
                        }
                    } else {
                        DotText(
                            line.text,
                            color = Color.White,
                            dot = if (isActive) 3.0.dp else 2.5.dp,
                            maxLines = 8,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
    }
}
