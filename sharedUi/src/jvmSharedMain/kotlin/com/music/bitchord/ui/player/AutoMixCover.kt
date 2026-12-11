package com.music.bitchord.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import coil3.BitmapImage
import coil3.Image as CoilImage
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.compose.asPainter
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.crossfade
import com.music.bitchord.data.model.QueueEntryIdentity
import com.music.bitchord.data.model.Song
import com.music.bitchord.playback.AutoMixArtworkTuning
import com.music.bitchord.playback.AutoMixVisualPhase
import com.music.bitchord.playback.AutoMixVisualState

/** Hold pixels and hold-over key without retaining a request's platform context. */
internal class DecodedAutoMixCover(
    val image: CoilImage,
    val cacheKey: MemoryCache.Key?,
    val painter: Painter? = null,
)

internal fun SuccessResult.decodedAutoMixCover(painter: Painter? = null): DecodedAutoMixCover? {
    val bitmap = image as? BitmapImage ?: return null
    return DecodedAutoMixCover(bitmap, memoryCacheKey, painter)
}

/** The actual Phase 1 results, retained separately by surface size. Main only. */
internal object AutoMixPreparedCover {
    private var latest: Pair<Long, DecodedAutoMixCover>? = null
    private var latestMini: Pair<Long, DecodedAutoMixCover>? = null

    fun retain(generation: Long, result: SuccessResult) {
        latest = result.decodedAutoMixCover()?.let { generation to it }
    }

    fun forGeneration(generation: Long): DecodedAutoMixCover? =
        latest?.takeIf { it.first == generation }?.second

    fun retainMini(generation: Long, result: SuccessResult) {
        latestMini = result.decodedAutoMixCover()?.let { generation to it }
    }

    fun miniForGeneration(generation: Long): DecodedAutoMixCover? =
        latestMini?.takeIf { it.first == generation }?.second
}

internal fun coverOccurrence(song: Song, queue: List<Song>, index: Int): QueueEntryIdentity? {
    val current = queue.getOrNull(index) ?: return null
    if (current.videoId != song.videoId || current.queueEntryId != song.queueEntryId) return null
    val ordinal = (0 until index).count {
        queue[it].videoId == song.videoId && queue[it].queueEntryId == song.queueEntryId
    }
    return QueueEntryIdentity(song.videoId, song.queueEntryId, ordinal)
}

internal class AutoMixCoverState(
    private val miniOutgoing: ((AutoMixVisualState) -> DecodedAutoMixCover?)? = null,
    private val preparedIncoming: (Long) -> DecodedAutoMixCover? = if (miniOutgoing == null) {
        AutoMixPreparedCover::forGeneration
    } else AutoMixPreparedCover::miniForGeneration,
) {
    private class PairFrames(
        val generation: Long,
        val outgoing: QueueEntryIdentity,
        val incoming: QueueEntryIdentity,
        val frames: AutoMixCoverFrames,
    )

    private var current: QueueEntryIdentity? = null
    private var currentArt: PlayerArtwork? = null
    private var armedArt: PlayerArtwork? = null
    private var armedCover: DecodedAutoMixCover? = null
    private var armedGeneration: Long? = null
    private var seenMix: Long? = null
    private var frozen: PairFrames? = null
    private var active by mutableStateOf<PairFrames?>(null)
    private var promoted by mutableStateOf<Pair<QueueEntryIdentity, AutoMixCoverFrames>?>(null)
    private var progress by mutableFloatStateOf(0f)
    private var latest: AutoMixVisualState? = null

    fun bind(occurrence: QueueEntryIdentity?, art: PlayerArtwork?, visual: AutoMixVisualState?) {
        if (current != occurrence) {
            // Session metadata can move before the collector consumes the mix.
            // Retain this exact outgoing occurrence, not a general previous track.
            if (visual?.mixActive == true && visual.outgoing.identity == current && visual.incoming.identity == occurrence &&
                seenMix != visual.generation
            ) {
                armedGeneration = visual.generation
                armedArt = currentArt
                armedCover = promoted?.takeIf { it.first == current }?.second?.base
            }
            if (promoted?.first == current) promoted = null
            // Skip to a third track: no pin from the old pair may resurrect.
            val pair = active
            if (pair != null && occurrence != pair.outgoing && occurrence != pair.incoming) {
                active = null; frozen = null; armedArt = null; armedCover = null; armedGeneration = null
            }
            if (promoted != null && promoted?.first != occurrence) promoted = null
        }
        current = occurrence
        currentArt = art
        if (visual?.phase == AutoMixVisualPhase.ARMED && visual.outgoing.identity == current) {
            armedGeneration = visual.generation
            armedArt = art
            armedCover = promoted?.takeIf { it.first == current }?.second?.base
        }
    }

    fun update(visual: AutoMixVisualState?, gate: AutoMixArtworkGate = AutoMixArtworkGate()) {
        latest = visual
        if (visual == null || visual.phase == AutoMixVisualPhase.CANCELLED || !gate.allows(visual.generation)) {
            if (visual != null) seenMix = visual.generation
            val pair = active
            // If the session already owns a decoded member of the pair, snap to it
            // without a Coil arrival fade. A new occurrence ignores this single frame.
            if (pair != null && visual?.generation == pair.generation) {
                val selection = current
                if (selection != null) pair.selectedFrames(selection)?.let { promoted = selection to it }
            }
            active = null
            frozen = null
            armedArt = null
            armedCover = null
            armedGeneration = null
            return
        }
        when (visual.phase) {
            AutoMixVisualPhase.ARMED -> {
                active = null
                frozen = null
                armedGeneration = visual.generation
                armedArt = currentArt.takeIf { visual.outgoing.identity == current }
                armedCover = promoted?.takeIf { it.first == visual.outgoing.identity }?.second?.base
            }
            AutoMixVisualPhase.MIXING -> {
                if (seenMix != visual.generation) {
                    // Choose once from pixels prepared before the overlap. Do not change
                    // the layer stack if a decode finishes after this generation starts.
                    seenMix = visual.generation
                    val outgoing = promoted?.takeIf { it.first == visual.outgoing.identity }?.second?.base
                        ?: armedCover.takeIf { armedGeneration == visual.generation }
                        ?: miniOutgoing?.invoke(visual)
                        ?: (armedArt.takeIf { armedGeneration == visual.generation }
                            ?: currentArt.takeIf { visual.outgoing.identity == current })
                            ?.decodedCoverBefore(visual.generation)
                    val incoming = preparedIncoming(visual.generation)
                    frozen = if (outgoing != null && incoming != null && visual.artworkProgress < 1f) {
                        PairFrames(
                            visual.generation, visual.outgoing.identity, visual.incoming.identity,
                            AutoMixCoverFrames(outgoing, incoming, visual.generation) {
                                AutoMixRevealClock.progress(latest?.takeIf { it.generation == visual.generation }, progress)
                            },
                        )
                    } else null
                    armedArt = null
                    armedCover = null
                }
                if (visual.swapSeconds != null && visual.artworkWindow == null) frozen = null
                val pair = frozen
                progress = visual.artworkProgress
                if (pair != null && visual.artworkWindow != null && visual.artworkProgress >= 1f) {
                    promote(pair)
                } else {
                    // The session may publish its new item before the clock sample
                    // for the swap. Keep the outgoing pixels pinned at zero through it.
                    active = pair
                }
            }
            AutoMixVisualPhase.COMPLETED -> {
                seenMix = visual.generation
                // Completion may be conflated with the final progress tick.
                frozen?.takeIf { it.generation == visual.generation && visual.artworkWindow != null }
                    ?.let(::promote)
                active = null
                frozen = null
                armedArt = null
                armedCover = null
            }
            AutoMixVisualPhase.CANCELLED -> Unit // handled above
        }
    }

    private fun promote(pair: PairFrames) {
        if (current != pair.incoming) return
        val incoming = pair.frames.incoming ?: return
        promoted = pair.incoming to AutoMixCoverFrames(incoming)
        active = null
        frozen = null
    }

    private fun PairFrames.selectedFrames(occurrence: QueueEntryIdentity?): AutoMixCoverFrames? =
        when (occurrence) {
            outgoing -> AutoMixCoverFrames(frames.base)
            incoming -> frames.incoming?.let { AutoMixCoverFrames(it) }
            else -> null
        }

    fun framesFor(
        occurrence: QueueEntryIdentity?,
        gate: AutoMixArtworkGate = AutoMixArtworkGate(),
        visual: AutoMixVisualState? = null,
    ): AutoMixCoverFrames? {
        val pair = active
        if (pair != null && (occurrence == pair.outgoing || occurrence == pair.incoming)) {
            // The pair (outgoing base + incoming reveal) may only draw while
            // this exact mix is verifiably live. If the terminal sample was
            // missed, conflated or the session already moved on, drawing the
            // pair pinned the previous cover over the whole next song — and
            // because the fallback AsyncImage is not composed while frames
            // exist, the new cover never even started loading. Fall back to
            // the selected occurrence's own pixels, or to the live request.
            val live = visual != null && visual.generation == pair.generation &&
                visual.mixActive && visual.artworkProgress < 1f
            return if (live && gate.allows(pair.generation)) pair.frames else pair.selectedFrames(occurrence)
        }
        return promoted?.takeIf { it.first == occurrence }?.second
    }

    fun promotedFor(occurrence: QueueEntryIdentity?): DecodedAutoMixCover? =
        promoted?.takeIf { it.first == occurrence }?.second?.base
}

@Composable
internal fun rememberAutoMixCover(
    occurrence: QueueEntryIdentity?,
    art: PlayerArtwork,
    gate: AutoMixArtworkGate,
): AutoMixCoverState {
    val feed = PlayerPlatform.host.autoMixVisualState
    val cover = remember(feed) { AutoMixCoverState() }
    SideEffect {
        cover.bind(occurrence, art, feed?.value?.takeIf { gate.allows(it.generation) })
    }
    LaunchedEffect(feed, cover, gate) { feed?.collect { cover.update(it, gate) } }
    AutoMixRevealClockEffect()
    return cover
}

private class DisplayedMiniCovers {
    private class Frame(
        val occurrence: QueueEntryIdentity,
        val cover: DecodedAutoMixCover,
        val decodedDuring: Long?,
    )

    private var latest: Frame? = null
    private var previous: Frame? = null

    fun before(visual: AutoMixVisualState): DecodedAutoMixCover? =
        latest.eligibleFor(visual)
            // The new row may report a success before the collector sees the mix.
            ?: previous.eligibleFor(visual).takeIf { latest?.decodedDuring == visual.generation }

    private fun Frame?.eligibleFor(visual: AutoMixVisualState): DecodedAutoMixCover? =
        this?.takeIf { it.occurrence == visual.outgoing.identity && it.decodedDuring != visual.generation }?.cover

    fun rememberSuccess(occurrence: QueueEntryIdentity, state: AsyncImagePainter.State.Success, visual: AutoMixVisualState?) {
        // Coil's success painter is the decoded endpoint, not its arrival crossfade.
        val cover = state.result.decodedAutoMixCover(state.painter) ?: return
        val active = visual?.takeIf { it.mixActive }
        if (active != null && active.outgoing.identity == occurrence && before(active) != null) return
        if (latest?.occurrence != occurrence) previous = latest
        latest = Frame(occurrence, cover, active?.generation)
    }
}

/** Own once above the mini layouts; invoke the returned artwork slot inside their existing frames. */
@Composable
fun rememberMiniAutoMixArtwork(
    song: Song?,
    queue: List<Song>,
    index: Int,
): @Composable (String?, Modifier) -> Unit {
    val occurrence = remember(song?.videoId, song?.queueEntryId, queue, index) {
        song?.let { coverOccurrence(it, queue, index) }
    }
    val feed = PlayerPlatform.host.autoMixVisualState
    val displayed = remember(feed) { DisplayedMiniCovers() }
    val cover = remember(feed) { AutoMixCoverState(displayed::before) }
    val gate = autoMixArtworkGate(mini = true)
    SideEffect { cover.bind(occurrence, null, feed?.value?.takeIf { gate.allows(it.generation) }) }
    LaunchedEffect(feed, cover, gate) { feed?.collect { cover.update(it, gate) } }
    AutoMixRevealClockEffect()

    return { model, modifier ->
        // Whether this surface has already shown a different song, read
        // outside the key below (the key resets everything inside it).
        val shown = remember { ShownCoverOwner() }
        val slideIn = remember(occurrence) {
            shown.owner != null && shown.owner != occurrence
        }
        SideEffect { if (occurrence != null) shown.owner = occurrence }
        // Keyed by the playing occurrence: a new song gets a fresh painter,
        // never the previous song's pixels held over while it loads.
        androidx.compose.runtime.key(occurrence ?: model) {
            AutoMixCover(
                cover.framesFor(occurrence, gate, feed?.value), modifier,
                blur = false, slideIn = slideIn,
                slideKey = occurrence?.hashCode()?.toLong() ?: 0L,
            ) { artworkModifier ->
                // No loader crossfade: keyed to the new song, the painter
                // has nothing to fade from but the empty tile, and that
                // fade stacked on the slide-in is the mini player's flicker.
                val context = LocalPlatformContext.current
                val request = remember(model) {
                    ImageRequest.Builder(context).data(model).crossfade(false).build()
                }
                AsyncImage(
                    model = request,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    onSuccess = { state ->
                        if (occurrence != null && state.result.request.data == model) {
                            displayed.rememberSuccess(occurrence, state, feed?.value)
                        }
                    },
                    modifier = artworkModifier,
                )
            }
        }
    }
}

internal class AutoMixCoverFrames(
    val base: DecodedAutoMixCover,
    val incoming: DecodedAutoMixCover? = null,
    val generation: Long = 0L,
    val progress: () -> Float = { 0f },
)

/** The frame, clip, shadow and any still/video masks belong to the caller. */
@Composable
internal fun AutoMixCover(
    frames: AutoMixCoverFrames?,
    modifier: Modifier,
    blur: Boolean,
    /** The song changed under an already-shown cover: slide/blur the new one in. */
    slideIn: Boolean = false,
    slideKey: Long = 0L,
    fallback: @Composable (Modifier) -> Unit,
) {
    // Outside an AutoMix blend the live request draws directly. The old
    // SongChangeReveal kept the previous cover mounted underneath and faded
    // the new one in over it on a fixed clock, regardless of whether the new
    // cover had loaded; combined with Coil's hold-over placeholder that
    // pinned the previous artwork for as long as the new load took — the
    // whole song when it failed. No layer here may draw a cover that does
    // not belong to the current song: on a song change the previous cover is
    // gone in the same frame, and only the NEW cover slides in, sharpening
    // out of a blur (Laya's feel, without its outgoing underlay). The slide
    // starts on the change frame and never gates the load: the fallback is
    // composed at once, so Coil starts fetching immediately and whatever
    // pixels exist ride the same motion.
    // Owned here, above the frames toggle: if a live AutoMix pair covers the
    // change and the fallback only returns after it, the slide has already
    // run and must not replay mid-song.
    val appReduced = PlayerSettings.reduceAnimation.collectAsState()
    val systemMotion = rememberCoroutineScope().coroutineContext[MotionDurationScale]
    val reduced = appReduced.value || systemMotion?.scaleFactor == 0f
    val slideProgress = remember(slideKey, slideIn) {
        Animatable(if (slideIn && !reduced) 0f else 1f)
    }
    LaunchedEffect(slideKey, slideIn) {
        if (slideIn && slideProgress.value < 1f) {
            slideProgress.animateTo(1f, tween(SONG_CHANGE_SLIDE_MS, easing = FastOutSlowInEasing))
        }
    }
    if (frames == null) {
        if (!slideIn) {
            fallback(modifier)
        } else {
            SongChangeSlideBlur(modifier, blur, slideKey, slideProgress, fallback)
        }
        return
    }
    val base = frames.base
    val incoming = frames.incoming
    Box(modifier) {
        if (incoming == null) {
            DecodedCover(base, Modifier.fillMaxSize())
        } else {
            val eased = { AutoMixArtworkTuning.revealProgress(frames.progress()) }
            DecodedCover(base, Modifier.fillMaxSize())
            AutoMixIncomingStill(incoming, eased, frames.generation, blur = blur)
        }
    }
}

/** Only the incoming still is isolated by the effect, never the outgoing Canvas. */
@Composable
internal fun AutoMixIncomingStill(
    result: DecodedAutoMixCover,
    eased: () -> Float,
    generation: Long,
    polish: Boolean = true,
    blur: Boolean = true,
) {
    DecodedCover(result, Modifier.fillMaxSize().then(autoMixIncomingMask(eased, generation, polish, blur)))
}

@Composable
private fun autoMixIncomingMask(eased: () -> Float, generation: Long, polish: Boolean, blur: Boolean): Modifier {
    val appReduced = PlayerSettings.reduceAnimation.collectAsState()
    val systemMotion = rememberCoroutineScope().coroutineContext[MotionDurationScale]
    val reducedMotion = { appReduced.value || systemMotion?.scaleFactor == 0f }
    return if (polish) PlayerPlatform.host.autoMixIncomingReveal(eased, reducedMotion, generation, blur)
    else Modifier.graphicsLayer { alpha = eased() }
}

/** The sleeve measures and clips both pictures, then feathers the composite once. */
@Composable
internal fun AutoMixGestureCover(
    art: PlayerArtwork,
    frames: AutoMixCoverFrames?,
    pair: AutoMixCanvasTracks,
    outgoing: () -> ImageBitmap?,
) {
    val matching = frames?.takeIf { it.generation == pair.generation }
    Box(Modifier.fillMaxSize()) {
        AutoMixPlayerCover(art, matching?.let { AutoMixCoverFrames(it.base) }, Modifier.fillMaxSize())
        outgoing()?.let {
            Image(it, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        val incoming = pair.gestureIncoming?.takeIf { pair.liveIncoming && !pair.sharesClip }?.image
        if (incoming != null) {
            val mask = autoMixIncomingMask(pair::reveal, pair.generation, polish = true, blur = true)
            Image(incoming, contentDescription = null, modifier = Modifier.fillMaxSize().then(mask), contentScale = ContentScale.Crop)
        } else if (!pair.sharesClip) {
            matching?.incoming?.let { AutoMixIncomingStill(it, pair::reveal, pair.generation) }
        }
    }
}

@Composable
internal fun DecodedCover(result: DecodedAutoMixCover, modifier: Modifier) {
    val context = LocalPlatformContext.current
    val painter = result.painter ?: remember(result.image, context) { result.image.asPainter(context) }
    Image(painter, contentDescription = null, modifier = modifier, contentScale = ContentScale.Crop)
}

@Composable
internal fun AutoMixPlayerCover(art: PlayerArtwork, frames: AutoMixCoverFrames?, modifier: Modifier) {
    // Whether the sleeve has already shown a different song, read outside
    // the key below (the key resets everything inside it). The first cover
    // a fresh player shows does not slide; every change after it does.
    val shown = remember { ShownCoverOwner() }
    val slideIn = remember(art.ownerKey) {
        shown.owner != null && shown.owner != art.ownerKey
    }
    SideEffect { shown.owner = art.ownerKey }
    // Strictly keyed by the owning song: on a track change the painter is
    // recreated for the new song in the same frame, so the previous cover
    // cannot survive as a placeholder, a crossfade source or a stale state.
    // Until the new cover loads the sleeve's empty tile shows under the
    // incoming slide — honest, and only ever for the load itself.
    androidx.compose.runtime.key(art.ownerKey) {
        AutoMixCover(
            frames, modifier, blur = true, slideIn = slideIn,
            slideKey = art.ownerKey.hashCode().toLong(),
        ) { artworkModifier ->
            AsyncImage(
                model = art.request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onState = art::onState,
                modifier = artworkModifier,
            )
        }
    }
}

/** The last cover owner a surface showed, so a change can slide and a first show cannot. */
private class ShownCoverOwner {
    var owner: Any? = null
}

/**
 * The new song's cover arriving, Apple Music style: it settles from a
 * slight overscale while sharpening out of a blur, starting on the very frame the song changes.
 * The previous cover is never composed here — zero frames of it — and the
 * content is composed immediately, so its load is never delayed by the
 * motion. Reduce-animation (app or system) makes it a cut.
 */
@Composable
private fun SongChangeSlideBlur(
    modifier: Modifier,
    blur: Boolean,
    slideKey: Long,
    progress: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>,
    content: @Composable (Modifier) -> Unit,
) {
    val appReduced = PlayerSettings.reduceAnimation.collectAsState()
    val systemMotion = rememberCoroutineScope().coroutineContext[MotionDurationScale]
    val reduced = appReduced.value || systemMotion?.scaleFactor == 0f
    // A floor under the reveal so the incoming cover is visible — blurred
    // and offset — from its first frame, not a fade out of nothing.
    val reveal = { 0.15f + 0.85f * progress.value }
    val reducedMotion = { reduced }
    val blurReveal = PlayerPlatform.host.autoMixIncomingReveal(
        reveal, reducedMotion, slideKey, blur,
    )
    Box(modifier) {
        content(
            Modifier.fillMaxSize()
                .graphicsLayer {
                    // Apple Music style: no sideways slide. The new sleeve
                    // settles from a slight overscale while sharpening out
                    // of blur (blurReveal) and fading up — centred, calm,
                    // and the old cover is still never composed under it.
                    val remaining = 1f - progress.value
                    alpha = 0.35f + 0.65f * progress.value
                    scaleX = 1f + remaining * 0.08f
                    scaleY = 1f + remaining * 0.08f
                }
                .then(blurReveal),
        )
    }
}

/** Long enough to read as a slide, short enough to never feel like waiting. */
/** Apple-style settle: long enough to read, short enough to never feel like waiting. */
private const val SONG_CHANGE_SLIDE_MS = 520

/**
 * The song-change dissolve for the layer above the still: the animated clip. A skip used to
 * cut the clip over from the last frame to the new one; here it comes in over the still that is
 * dissolving underneath it, on the same clock and the same curve as the AutoMix reveal. Reduce
 * animation makes it a cut. AutoMix keeps its own blend reveal and never reaches this.
 * Ported from art-reveal-clip; the still underneath keeps the lossless branch's slide/blur
 * (the old SongChangeReveal underlay stays removed, so no stale cover can pin).
 */
@Composable
internal fun rememberClipSongChangeReveal(key: Any?): CanvasOrganicReveal {
    val reduced by PlayerSettings.reduceAnimation.collectAsState()
    val reveal = remember(key) {
        androidx.compose.animation.core.Animatable(if (reduced) 1f else 0f)
    }
    LaunchedEffect(key) {
        if (reveal.value < 1f) {
            reveal.animateTo(
                1f,
                androidx.compose.animation.core.tween(
                    (AutoMixArtworkTuning.WINDOW_SECONDS * 1000f).toInt(),
                    easing = androidx.compose.animation.core.LinearEasing,
                ),
            )
        }
    }
    val p = reveal.value
    val eased = AutoMixArtworkTuning.ease(p)
    val revealed = eased + (p - eased) * AutoMixArtworkTuning.LINEAR_REVEAL_WEIGHT
    return remember(revealed) { CanvasOrganicReveal(0L, { revealed }, allowSpatialMask = true) }
}
