package com.music.wavr.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import com.music.wavr.MainActivity
import com.music.wavr.R
import com.music.wavr.playback.PlayerDeepLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/**
 * The WAVR home-screen widgets: one family in obsidian, ivory and silver,
 * tinted with the playing sleeve's own colours.
 *
 * Four providers here — Artwork 2×2, Signature 4×2, Immersive 4×3 and
 * Now Playing 4×4 — plus the Mini 4×1 in [MediaWidgetPill]. Each has its
 * own layout, drawn for its size rather than scaled from a bigger one.
 * Artwork and Signature are the same widget at two widths, as they always
 * were: which layout an instance draws is decided from its *measured*
 * width, so an Artwork dragged out to four cells becomes the Signature
 * and a Signature squeezed back to two becomes the Artwork. Immersive and
 * Now Playing keep their layouts at any size; their covers are weighted
 * or fit-centred, so resizing grows the artwork, not the gaps.
 *
 * Everything visual that depends on the cover is a bitmap baked by
 * [MediaWidgetArt] — the full-bleed artwork with its blurred foot, the
 * obsidian panel tinted with the sleeve's colours, and the rounded cover
 * itself — because RemoteViews can neither blur nor extract a palette.
 * State comes from the persisted [MediaWidgetSnapshot], so the widgets
 * render truthfully after process death and reboot, and every button
 * drives the same media session as the notification and lock screen.
 */
abstract class MediaWidget : AppWidgetProvider() {

    /** Which member of the family this provider places. */
    protected abstract val kind: Kind

    /**
     * The size to assume when the host hasn't said. Launchers are supposed
     * to put a size in the options bundle before the first update and most
     * do, but not all, and a widget that guessed wrong renders its artwork
     * at the wrong aspect ratio until something moves it. This provider's
     * own target size is the best available guess.
     */
    protected abstract val fallbackWidthDp: Int
    protected abstract val fallbackHeightDp: Int

    enum class Kind { ARTWORK, SIGNATURE, IMMERSIVE, NOW_PLAYING }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        renderAsync(context, ids)
    }

    /** Fires on every resize, which is a re-render: the bitmaps are size-specific. */
    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        id: Int,
        newOptions: Bundle?,
    ) {
        renderAsync(context, intArrayOf(id))
    }

    /** A widget that has been dragged off the home screen has no last cover. */
    override fun onDeleted(context: Context, ids: IntArray) {
        for (id in ids) {
            lastArt.remove(id)
            lastCover.remove(id)
        }
    }

    override fun onDisabled(context: Context) {
        MediaWidgetArt.clear()
        lastArt.clear()
        lastCover.clear()
    }

    /**
     * Renders off the broadcast thread, holding the broadcast open while it
     * runs. [goAsync] is what makes that legal — artwork may have to come
     * off disk or out of the network, and returning from `onUpdate` first
     * would let the process be killed mid-render.
     */
    private fun renderAsync(context: Context, ids: IntArray) {
        val pending = goAsync()
        val app = context.applicationContext
        val providerKind = kind
        val fallbackWidth = fallbackWidthDp
        val fallbackHeight = fallbackHeightDp
        scope.launch {
            try {
                render(
                    app, ids, providerKind, fallbackWidth, fallbackHeight,
                    SystemClock.elapsedRealtime() + BROADCAST_BUDGET_MS,
                )
            } finally {
                runCatching { pending.finish() }
            }
        }
    }

    companion object {

        /**
         * The measured width at which Artwork becomes Signature. Set at the
         * midpoint between a three-cell span (180dp) and a four-cell one
         * (250dp): cells are not really 70dp on every launcher, and the
         * midpoint tolerates the most variance in both directions.
         */
        const val WIDE_LAYOUT_MIN_DP = 215

        /**
         * Redraws every placed widget of any kind, the Mini included.
         *
         * Called by
         * [PlaybackService][com.music.wavr.playback.PlaybackService]
         * whenever what the widget shows has changed — track, play, pause,
         * seek, like, shuffle, repeat — so it does nothing on the calling
         * thread beyond handing off.
         */
        fun refresh(context: Context) {
            val app = context.applicationContext
            MediaWidgetPill.refresh(app)
            scope.launch {
                val manager = runCatching { AppWidgetManager.getInstance(app) }.getOrNull() ?: return@launch
                var anyPlaced = false
                for ((provider, providerKind, fallbackWidthDp, fallbackHeightDp) in PROVIDERS) {
                    val ids = runCatching {
                        manager.getAppWidgetIds(ComponentName(app, provider))
                    }.getOrNull()
                    if (ids == null || ids.isEmpty()) continue
                    anyPlaced = true
                    render(app, ids, providerKind, fallbackWidthDp, fallbackHeightDp, deadline = null)
                }
                if (anyPlaced) scheduleProgressTick(app)
            }
        }

        /**
         * Keeps the progress line and times moving while a song plays.
         *
         * One tick every [PROGRESS_TICK_MS], only while the snapshot says
         * playing and only when a widget is actually placed; a pause, a
         * finished queue or the last widget being removed stops it. The
         * position itself is extrapolated from the snapshot's anchor, so
         * the tick only has to redraw — it never wakes the service.
         */
        private fun scheduleProgressTick(context: Context) {
            val app = context.applicationContext
            progressHandler.removeCallbacks(progressTick)
            if (!MediaWidgetSnapshot.load(app).isPlaying) return
            progressTick = Runnable { refresh(app) }
            progressHandler.postDelayed(progressTick, PROGRESS_TICK_MS)
        }

        private val progressHandler = Handler(Looper.getMainLooper())
        private var progressTick: Runnable = Runnable {}

        private suspend fun render(
            context: Context,
            ids: IntArray,
            kind: Kind,
            fallbackWidthDp: Int,
            fallbackHeightDp: Int,
            deadline: Long?,
        ) {
            val manager = runCatching { AppWidgetManager.getInstance(context) }.getOrNull() ?: return
            val snapshot = MediaWidgetSnapshot.load(context)
            // Keyed on the artwork rather than the track: two tracks off one
            // album are one picture, so moving through an album redraws nothing.
            val key = snapshot.artworkUrl ?: KEY_NO_ARTWORK
            for (id in ids) {
                val budget = when (deadline) {
                    null -> RENDER_TIMEOUT_MS
                    else -> minOf(RENDER_TIMEOUT_MS, deadline - SystemClock.elapsedRealtime())
                }
                if (budget <= 0L) return
                withTimeoutOrNull(budget) {
                    render(context, manager, id, snapshot, key, kind, fallbackWidthDp, fallbackHeightDp)
                }
            }
        }

        private suspend fun render(
            context: Context,
            manager: AppWidgetManager,
            id: Int,
            snapshot: MediaWidgetSnapshot,
            key: String,
            kind: Kind,
            fallbackWidthDp: Int,
            fallbackHeightDp: Int,
        ) {
            val size = measure(context, manager, id, kind, fallbackWidthDp, fallbackHeightDp)
            val cached = if (size.effective == Kind.ARTWORK) {
                MediaWidgetArt.peek(key, size.widthPx, size.heightPx, size.bandPx)
            } else {
                MediaWidgetArt.peekPanel(key, size.widthPx, size.heightPx)
            }
            val cachedCover = if (size.effective == Kind.ARTWORK) {
                null
            } else {
                MediaWidgetArt.peekCover(key, size.coverPx)
            }
            if (cached == null || (size.effective != Kind.ARTWORK && cachedCover == null && snapshot.artworkUrl != null)) {
                // The picture still has to be drawn, and that can mean a
                // network fetch. Push the controls now so a tap is answered
                // in a frame, with the cover this widget last drew rather
                // than nothing: a RemoteViews replaces the whole tree, so
                // leaving the art unset clears it.
                manager.push(id, views(context, snapshot, size, lastArt[id]))
            }
            val art = cached ?: if (size.effective == Kind.ARTWORK) {
                MediaWidgetArt.render(
                    context = context,
                    artworkUrl = snapshot.artworkUrl,
                    widthPx = size.widthPx,
                    heightPx = size.heightPx,
                    bandPx = size.bandPx,
                    key = key,
                    cornerRadiusPx = size.cornerRadiusPx,
                )
            } else {
                MediaWidgetArt.panel(
                    context = context,
                    artworkUrl = snapshot.artworkUrl,
                    widthPx = size.widthPx,
                    heightPx = size.heightPx,
                    key = key,
                    cornerRadiusPx = size.cornerRadiusPx,
                )
            }
            if (size.effective != Kind.ARTWORK) {
                val cover = cachedCover ?: MediaWidgetArt.cover(
                    context = context,
                    artworkUrl = snapshot.artworkUrl,
                    sizePx = size.coverPx,
                    key = key,
                    cornerRadiusPx = size.coverPx * COVER_RADIUS_FRACTION,
                )
                if (cover != null) lastCover[id] = cover else lastCover.remove(id)
            }
            lastArt[id] = art
            manager.push(id, views(context, snapshot, size, art))
        }

        // ---- views ----

        private fun views(
            context: Context,
            snapshot: MediaWidgetSnapshot,
            size: WidgetSize,
            art: Bitmap?,
        ): RemoteViews {
            val layout = when (size.effective) {
                Kind.ARTWORK -> R.layout.widget_media_compact
                Kind.SIGNATURE -> R.layout.widget_media_wide
                Kind.IMMERSIVE -> R.layout.widget_media_immersive
                Kind.NOW_PLAYING -> R.layout.widget_media_now_playing
            }
            val views = RemoteViews(context.packageName, layout)
            if (size.effective == Kind.ARTWORK) {
                art?.let { views.setImageViewBitmap(R.id.widget_art, it) }
            } else {
                art?.let { views.setImageViewBitmap(R.id.widget_bg, it) }
                // The cover this instance last drew; see render().
                viewsCover(size)?.let { views.setImageViewBitmap(R.id.widget_art, it) }
            }

            views.setTextViewText(
                R.id.widget_title,
                if (snapshot.hasTrack) {
                    snapshot.title
                } else {
                    context.getString(R.string.widget_nothing_playing)
                },
            )
            views.setTextViewText(
                R.id.widget_artist,
                when {
                    !snapshot.hasTrack -> context.getString(R.string.widget_tap_to_open)
                    else -> snapshot.artist
                },
            )
            views.setViewVisibility(
                R.id.widget_artist,
                if (snapshot.hasTrack && snapshot.artist.isBlank()) View.GONE else View.VISIBLE,
            )
            if (size.effective == Kind.IMMERSIVE || size.effective == Kind.NOW_PLAYING) {
                views.setTextViewText(R.id.widget_album, snapshot.album)
                views.setViewVisibility(
                    R.id.widget_album,
                    if (snapshot.album.isBlank()) View.GONE else View.VISIBLE,
                )
                val position = snapshot.positionNowMs(SystemClock.elapsedRealtime())
                views.setTextViewText(R.id.widget_time_current, formatTime(position))
                views.setTextViewText(
                    R.id.widget_time_total,
                    if (snapshot.durationMs > 0L) formatTime(snapshot.durationMs) else "",
                )
            }
            if (size.effective != Kind.ARTWORK) {
                val position = snapshot.positionNowMs(SystemClock.elapsedRealtime())
                val progress = if (snapshot.durationMs > 0L) {
                    (position * 1000L / snapshot.durationMs).toInt().coerceIn(0, 1000)
                } else {
                    0
                }
                views.setProgressBar(R.id.widget_progress, 1000, progress, false)
            }

            views.setImageViewResource(
                R.id.widget_toggle,
                if (snapshot.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play,
            )
            views.setContentDescription(
                R.id.widget_toggle,
                context.getString(
                    if (snapshot.isPlaying) R.string.widget_pause else R.string.widget_play,
                ),
            )

            // Tap the artwork, the words, or anywhere that isn't a button:
            // all of it opens wavr on the now-playing sheet.
            val open = openPlayer(context)
            views.setOnClickPendingIntent(R.id.widget_root, open)
            views.setOnClickPendingIntent(R.id.widget_art, open)
            views.setOnClickPendingIntent(R.id.widget_text, open)
            views.setOnClickPendingIntent(R.id.widget_logo, open)

            val buttons = buttonsFor(size.effective)
            if (snapshot.hasTrack) {
                views.setImageAlpha(R.id.widget_toggle, ALPHA_ENABLED)
                for ((button, action) in buttons) {
                    views.setOnClickPendingIntent(
                        button,
                        MediaWidgetActions.pendingIntent(context, action),
                    )
                }
                if (size.effective != Kind.ARTWORK) {
                    // Dimmed at the ends of the queue, matching the media
                    // notification with the same commands unavailable.
                    views.setImageAlpha(
                        R.id.widget_previous,
                        if (snapshot.hasPrevious) ALPHA_ENABLED else ALPHA_DISABLED,
                    )
                    views.setImageAlpha(
                        R.id.widget_next,
                        if (snapshot.hasNext) ALPHA_ENABLED else ALPHA_DISABLED,
                    )
                    // Hidden rather than greyed when Like is not offered,
                    // as it is in the player.
                    views.setViewVisibility(
                        R.id.widget_like,
                        if (snapshot.canLike) View.VISIBLE else View.GONE,
                    )
                    views.setImageViewResource(
                        R.id.widget_like,
                        if (snapshot.isLiked) {
                            R.drawable.ic_widget_star_filled
                        } else {
                            R.drawable.ic_widget_star
                        },
                    )
                    views.setContentDescription(
                        R.id.widget_like,
                        context.getString(
                            if (snapshot.isLiked) R.string.remove_from_liked else R.string.like,
                        ),
                    )
                }
                if (size.effective == Kind.IMMERSIVE || size.effective == Kind.NOW_PLAYING) {
                    views.setInt(
                        R.id.widget_shuffle,
                        "setBackgroundResource",
                        if (snapshot.shuffleEnabled) {
                            R.drawable.widget_toggle_on
                        } else {
                            R.drawable.widget_transport_button
                        },
                    )
                    views.setImageAlpha(
                        R.id.widget_shuffle,
                        if (snapshot.shuffleEnabled) ALPHA_ENABLED else ALPHA_TOGGLE_OFF,
                    )
                    views.setContentDescription(
                        R.id.widget_shuffle,
                        context.getString(
                            if (snapshot.shuffleEnabled) R.string.shuffle_on else R.string.shuffle_off,
                        ),
                    )
                    // Player.REPEAT_MODE_OFF / _ALL / _ONE are 0 / 2 / 1.
                    views.setImageViewResource(
                        R.id.widget_repeat,
                        if (snapshot.repeatMode == REPEAT_ONE) {
                            R.drawable.ic_widget_repeat_one
                        } else {
                            R.drawable.ic_widget_repeat
                        },
                    )
                    views.setInt(
                        R.id.widget_repeat,
                        "setBackgroundResource",
                        if (snapshot.repeatMode != REPEAT_OFF) {
                            R.drawable.widget_toggle_on
                        } else {
                            R.drawable.widget_transport_button
                        },
                    )
                    views.setImageAlpha(
                        R.id.widget_repeat,
                        if (snapshot.repeatMode != REPEAT_OFF) ALPHA_ENABLED else ALPHA_TOGGLE_OFF,
                    )
                    views.setContentDescription(
                        R.id.widget_repeat,
                        context.getString(
                            when (snapshot.repeatMode) {
                                REPEAT_ALL -> R.string.widget_repeat_all
                                REPEAT_ONE -> R.string.widget_repeat_one
                                else -> R.string.widget_repeat_off
                            },
                        ),
                    )
                }
            } else {
                // Nothing has ever played, so there is nothing to control.
                // Dim the transport and send every button to the app: a
                // control that opens the library is more use than one that
                // does nothing at all. The empty panel, signature and
                // "Nothing playing" are the whole design here.
                for ((button, _) in buttons) {
                    views.setImageAlpha(button, ALPHA_DISABLED)
                    views.setOnClickPendingIntent(button, open)
                }
                if (size.effective != Kind.ARTWORK) {
                    views.setViewVisibility(R.id.widget_like, View.GONE)
                }
            }
            return views
        }

        /** The cover bitmap for the instance being drawn, if it has one yet. */
        private fun viewsCover(size: WidgetSize): Bitmap? = lastCover[size.id]

        private fun buttonsFor(kind: Kind): List<Pair<Int, String>> = when (kind) {
            Kind.ARTWORK -> listOf(
                R.id.widget_toggle to MediaWidgetActions.ACTION_TOGGLE,
            )
            Kind.SIGNATURE -> listOf(
                R.id.widget_previous to MediaWidgetActions.ACTION_PREVIOUS,
                R.id.widget_toggle to MediaWidgetActions.ACTION_TOGGLE,
                R.id.widget_next to MediaWidgetActions.ACTION_NEXT,
                R.id.widget_like to MediaWidgetActions.ACTION_LIKE,
            )
            Kind.IMMERSIVE, Kind.NOW_PLAYING -> listOf(
                R.id.widget_shuffle to MediaWidgetActions.ACTION_SHUFFLE,
                R.id.widget_previous to MediaWidgetActions.ACTION_PREVIOUS,
                R.id.widget_toggle to MediaWidgetActions.ACTION_TOGGLE,
                R.id.widget_next to MediaWidgetActions.ACTION_NEXT,
                R.id.widget_repeat to MediaWidgetActions.ACTION_REPEAT,
                R.id.widget_like to MediaWidgetActions.ACTION_LIKE,
            )
        }

        private fun formatTime(ms: Long): String {
            val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
            val hours = totalSeconds / 3600L
            val minutes = (totalSeconds % 3600L) / 60L
            val seconds = totalSeconds % 60L
            return if (hours > 0L) {
                "%d:%02d:%02d".format(hours, minutes, seconds)
            } else {
                "%d:%02d".format(minutes, seconds)
            }
        }

        /**
         * `setImageAlpha` has no dedicated `RemoteViews` helper, but
         * `ImageView` marks it remotable, so it can be reached by name.
         */
        private fun RemoteViews.setImageAlpha(viewId: Int, alpha: Int) =
            setInt(viewId, "setImageAlpha", alpha)

        /**
         * Opens the app on the full player.
         *
         * No action and no launcher category on purpose. `MainActivity` is
         * `singleTask`, and an `ACTION_MAIN`/`CATEGORY_LAUNCHER` intent
         * aimed at the root of an existing task can be treated as a
         * launcher tap and satisfied by bringing the task forward —
         * without `onNewIntent`, which is the half of the relay that runs
         * whenever the app was already alive. An explicit component with
         * no action always delivers.
         */
        private fun openPlayer(context: Context): PendingIntent {
            val intent = Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(PlayerDeepLink.EXTRA_OPEN_PLAYER, true)
            return PendingIntent.getActivity(
                context,
                REQUEST_OPEN_PLAYER,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        /**
         * A host that has gone away, or one that rejects the bitmap, is not
         * worth taking the process down for — and this runs from a
         * broadcast, where an escaping exception is a crash.
         */
        private fun AppWidgetManager.push(id: Int, views: RemoteViews) {
            runCatching { updateAppWidget(id, views) }
        }

        // ---- measuring ----

        private class WidgetSize(
            val id: Int,
            val effective: Kind,
            val widthPx: Int,
            val heightPx: Int,
            val bandPx: Int,
            val coverPx: Int,
            val cornerRadiusPx: Float,
        )

        /**
         * The size to draw this instance at, in bitmap pixels.
         *
         * The options bundle reports a range, not a size: the smallest the
         * host will make the widget in one orientation and the largest in
         * the other. Portrait wants min-width and max-height, landscape
         * the reverse.
         */
        private fun measure(
            context: Context,
            manager: AppWidgetManager,
            id: Int,
            kind: Kind,
            fallbackWidthDp: Int,
            fallbackHeightDp: Int,
        ): WidgetSize {
            val options = runCatching { manager.getAppWidgetOptions(id) }.getOrNull()
            val landscape =
                context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            val widthDp = options?.getInt(
                if (landscape) {
                    AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH
                } else {
                    AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH
                },
            )?.takeIf { it > 0 } ?: fallbackWidthDp
            val heightDp = options?.getInt(
                if (landscape) {
                    AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT
                } else {
                    AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT
                },
            )?.takeIf { it > 0 } ?: fallbackHeightDp

            // Artwork and Signature are one widget at two widths.
            val effective = when (kind) {
                Kind.ARTWORK -> if (widthDp >= WIDE_LAYOUT_MIN_DP) Kind.SIGNATURE else Kind.ARTWORK
                Kind.SIGNATURE -> if (widthDp >= WIDE_LAYOUT_MIN_DP) Kind.SIGNATURE else Kind.ARTWORK
                else -> kind
            }

            val resources = context.resources
            val density = resources.displayMetrics.density
            val rawWidth = widthDp * density
            val rawHeight = heightDp * density
            // Every widget update parcels these bitmaps to the host, which
            // keeps them for as long as the widget is on screen. Bounded so
            // a tablet-sized instance can't hand over something absurd.
            val longest = maxOf(rawWidth, rawHeight)
            val scale = if (longest > MAX_BITMAP_PX) MAX_BITMAP_PX / longest else 1f
            val band = resources.getDimensionPixelSize(R.dimen.widget_band_compact)
            val coverDp = when (effective) {
                Kind.ARTWORK -> 0
                Kind.SIGNATURE -> 92
                Kind.IMMERSIVE -> 138
                Kind.NOW_PLAYING -> (minOf(widthDp, heightDp) * 0.62f).roundToInt()
            }
            return WidgetSize(
                id = id,
                effective = effective,
                widthPx = (rawWidth * scale).roundToInt().coerceAtLeast(1),
                heightPx = (rawHeight * scale).roundToInt().coerceAtLeast(1),
                bandPx = (band * scale).roundToInt().coerceAtLeast(1),
                coverPx = (coverDp * density).roundToInt().coerceIn(1, MAX_COVER_PX),
                cornerRadiusPx = resources.getDimension(R.dimen.widget_corner_radius) * scale,
            )
        }

        // ---- constants ----

        private data class ProviderSpec(
            val provider: Class<out MediaWidget>,
            val kind: Kind,
            val fallbackWidthDp: Int,
            val fallbackHeightDp: Int,
        )

        private val PROVIDERS = listOf(
            ProviderSpec(MediaWidgetSquare::class.java, Kind.ARTWORK, SQUARE_DP, SQUARE_DP),
            ProviderSpec(MediaWidgetWide::class.java, Kind.SIGNATURE, WIDE_WIDTH_DP, SQUARE_DP),
            ProviderSpec(MediaWidgetImmersive::class.java, Kind.IMMERSIVE, WIDE_WIDTH_DP, IMMERSIVE_HEIGHT_DP),
            ProviderSpec(MediaWidgetNowPlaying::class.java, Kind.NOW_PLAYING, WIDE_WIDTH_DP, NOW_PLAYING_DP),
        )

        /**
         * Renders run on a process-wide scope rather than one tied to a
         * receiver: a provider instance lives only for the duration of one
         * `onReceive`, and [refresh] is not called from a receiver at all.
         */
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        private const val RENDER_TIMEOUT_MS = 8_000L
        private const val BROADCAST_BUDGET_MS = 8_000L

        /** Progress redraw cadence while playing; see [scheduleProgressTick]. */
        private const val PROGRESS_TICK_MS = 10_000L

        private const val MAX_BITMAP_PX = 1_200f
        private const val MAX_COVER_PX = 512
        private const val COVER_RADIUS_FRACTION = 0.09f

        private const val ALPHA_ENABLED = 255
        private const val ALPHA_TOGGLE_OFF = 150
        private const val ALPHA_DISABLED = 90

        // Player.REPEAT_MODE_* values, spelled out so this file needs no
        // media3 import to draw a glyph.
        private const val REPEAT_OFF = 0
        private const val REPEAT_ONE = 1
        private const val REPEAT_ALL = 2

        /**
         * The panel or full-bleed artwork each widget is currently showing,
         * and the cover beside it. Kept so a render that fails has
         * something truthful to fall back on — see the push in [render].
         */
        private val lastArt = ConcurrentHashMap<Int, Bitmap>()
        private val lastCover = ConcurrentHashMap<Int, Bitmap>()

        private const val KEY_NO_ARTWORK = "no-artwork"
        private const val REQUEST_OPEN_PLAYER = 0
    }
}

/** Grid spans, by the launcher's own arithmetic: a span of n cells is 70n − 30 dp. */
private const val SQUARE_DP = 110
private const val WIDE_WIDTH_DP = 250
private const val IMMERSIVE_HEIGHT_DP = 180
private const val NOW_PLAYING_DP = 250

/** WAVR Artwork 2×2. See `res/xml/widget_media_square.xml`. */
class MediaWidgetSquare : MediaWidget() {
    override val kind = Kind.ARTWORK
    override val fallbackWidthDp = SQUARE_DP
    override val fallbackHeightDp = SQUARE_DP
}

/** WAVR Signature 4×2. See `res/xml/widget_media_wide.xml`. */
class MediaWidgetWide : MediaWidget() {
    override val kind = Kind.SIGNATURE
    override val fallbackWidthDp = WIDE_WIDTH_DP
    override val fallbackHeightDp = SQUARE_DP
}

/** WAVR Immersive 4×3. See `res/xml/widget_media_immersive.xml`. */
class MediaWidgetImmersive : MediaWidget() {
    override val kind = Kind.IMMERSIVE
    override val fallbackWidthDp = WIDE_WIDTH_DP
    override val fallbackHeightDp = IMMERSIVE_HEIGHT_DP
}

/** WAVR Now Playing 4×4. See `res/xml/widget_media_now_playing.xml`. */
class MediaWidgetNowPlaying : MediaWidget() {
    override val kind = Kind.NOW_PLAYING
    override val fallbackWidthDp = WIDE_WIDTH_DP
    override val fallbackHeightDp = NOW_PLAYING_DP
}
