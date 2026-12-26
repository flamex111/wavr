package com.music.wavr.data.discord

import android.content.Context
import com.music.wavr.R
import com.music.wavr.data.TrackLog
import com.music.wavr.data.settings.AppSettings
import com.music.wavr.data.model.Song
import com.music.wavr.data.model.artworkAt
import com.music.wavr.data.model.durationMillis
import com.music.wavr.data.model.spotifyShareUrl
import com.music.wavr.data.model.youTubeThumbnailFallback
import java.util.Locale
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * Publishes what's playing to Discord as a Rich Presence activity.
 *
 * It goes to the Discord app on this phone over Android IPC (see
 * [DiscordIpcPresence]), not to Discord's gateway with the account's own user
 * token. That is the whole change in 1.11.70 and it is not a preference: the
 * gateway route was refused with close code 4004 on this account for wavr and
 * on the same phone, while LastWave's card showed, and
 * LastWave never opens a gateway socket. The Discord app owns the session; we
 * hand it a card.
 *
 * The card Discord renders from one [updateSong] call:
 *
 * ```
 *   Listening to wavr          <- activityName, or the app's own name
 *   ┌────┐  Song title             <- details
 *   │art │  Artist                 <- state
 *   └────┘
 *           ▁▁▁▁▁▁ 1:04 / 3:47     <- from the timestamps
 *   [ Play on Spotify         ]    <- button 1
 *   [ Visit wavr           ]   <- button 2
 * ```
 */
class DiscordRPC(private val context: Context) {
    /** Which transports carried the last card, for the honest log line. */
    @Volatile private var lastTransport: String = "-"

    /**
     * Pushes [song] to Discord as the current activity.
     *
     * [currentPlaybackTimeMillis] and [durationMillis] become an absolute
     * start/end pair, because Discord counts the bar down on its own clock from
     * those two instants. So a presence set once stays correct for the rest of
     * the track, and the only reason to send another is that something about the
     * track changed — which is why [playbackSpeed] is divided out of both: at 1.5x
     * the wall-clock time left is not the media time left.
     */
    suspend fun updateSong(
        song: Song,
        currentPlaybackTimeMillis: Long,
        durationMillis: Long,
        playbackSpeed: Float = 1.0f,
        useDetails: Boolean = false,
        button1Text: String = "",
        button1Visible: Boolean = true,
        button2Text: String = "",
        button2Visible: Boolean = true,
        activityType: String = "listening",
        activityName: String = "",
        audioQuality: String? = null,
        animatedArtworkUrl: String? = null,
    ): Result<Unit> {
        // Animated art on Discord: external large_image URLs animate only
        // as GIF / animated WebP / AVIF (Discord Rich Presence docs;
        // uploaded app assets never animate). Apple motion art is HLS and
        // Spotify Canvas is an .mp4, so handing Discord either would blank
        // the sleeve, not animate it. A canvas URL that really is an
        // animated image is used; anything else keeps the still sleeve,
        // sent immediately rather than held back waiting on a canvas.
        val stillArtworkUrl = song.artworkAt(ART_PX)
            ?.let { youTubeThumbnailFallback(it) ?: it }
            ?.takeIf { it.startsWith("http") }
        val artworkUrl = animatedArtworkUrl
            ?.takeIf { isDiscordAnimatedImage(it) }
            ?: stillArtworkUrl
        // The decoder often has no duration on the first push of a track;
        // the row's own runtime keeps Discord's bar honest instead of
        // sending end == start.
        val effectiveDurationMillis =
            if (durationMillis > 0) durationMillis else song.durationMillis()
        val socketBefore = (DiscordIpcPresence.status() == "ipc-open")
        return runCatching {
            val currentTime = System.currentTimeMillis()

            val speed = if (playbackSpeed > 0f) playbackSpeed else 1.0f
            val adjustedPlaybackTime = (currentPlaybackTimeMillis.coerceAtLeast(0) / speed).toLong()
            val calculatedStartTime = currentTime - adjustedPlaybackTime

            val songTitleWithRate = if (speed != 1.0f) {
                "${song.title} [${String.format(Locale.ROOT, "%.2fx", speed)}]"
            } else {
                song.title
            }

            val remainingDuration = (effectiveDurationMillis - currentPlaybackTimeMillis).coerceAtLeast(0)
            val adjustedRemainingDuration = (remainingDuration / speed).toLong()

            // Spotify-card styling by default: "Listening to Spotify", the
            // Spotify logo on the art and only the Play on Spotify button.
            // This push is only the fallback before the mirror page lands
            // (or if it never does): once the real Spotify card is active,
            // PlaybackService suppresses this card so both never show.
            // The wavr card (badge, Visit wavr) is one setting away.
            val spotifyCard = AppSettings.discordSpotifyCard.value
            // The Spotify card always carries the Spotify mark; the wavr
            // card carries the badge unless the small-logo toggle asks
            // for Spotify's mark on it.
            val spotifyLogo = spotifyCard || AppSettings.discordSmallLogoSpotify.value
            val buttonsList = mutableListOf<Pair<String, String>>()
            if (button1Visible) {
                buttonsList.add(buttonLabel(button1Text, DEFAULT_BUTTON_1, song) to spotifyUrl(song))
            }
            if (button2Visible && !spotifyCard) {
                buttonsList.add(buttonLabel(button2Text, DEFAULT_BUTTON_2, song) to PROJECT_URL)
            }

            val type = when (activityType) {
                "playing" -> TYPE_PLAYING
                "watching" -> TYPE_WATCHING
                "competing" -> TYPE_COMPETING
                else -> TYPE_LISTENING
            }

            val name = activityName.ifEmpty { if (spotifyCard) "Spotify" else appName() }

            val activity = buildJsonObject {
                put("type", type)
                put("name", name.takeBytes(128))
                put("details", songTitleWithRate.takeBytes(128))
                put("state", song.artist.takeBytes(128))
                put("status_display_type", if (useDetails) 2 else 1)
                // Seconds, not milliseconds: that is what the IPC activity
                // takes, and a millisecond value here draws a bar that has
                // already run out.
                put(
                    "timestamps",
                    buildJsonObject {
                        put("start", calculatedStartTime / 1000L)
                        put("end", (currentTime + adjustedRemainingDuration) / 1000L)
                    },
                )
                put(
                    "assets",
                    buildJsonObject {
                        // Raw https URLs: the Discord client fetches them itself,
                        // so no token and no /external-assets round trip is
                        // needed to show a sleeve.
                        artworkUrl?.let { put("large_image", it) }
                        put("small_image", if (spotifyLogo) SPOTIFY_LOGO_URL else BADGE_URL)
                        put("small_text", if (spotifyLogo) "Spotify" else "wavr")
                    },
                )
                if (buttonsList.isNotEmpty()) {
                    putJsonArray("buttons") {
                        buttonsList.take(2).forEach { (label, url) ->
                            add(
                                buildJsonObject {
                                    put("label", label)
                                    put("url", url)
                                },
                            )
                        }
                    }
                }
                put("instance", true)
            }

            TrackLog.d(
                "wavr",
                "Discord presence push: socketBefore=$socketBefore app=${DiscordApplication.ID} " +
                    "type=$type artIn=${artworkUrl?.take(24) ?: "none"} " +
                    "button1=${buttonsList.firstOrNull()?.second ?: "-"}",
                about = song.videoId,
            )

            // Metrolist way first when the listener connected Discord in
            // wavr (OAuth + gateway, no Discord app needed); otherwise the
            // card goes to the Discord app on this phone over IPC, as before.
            val gatewayActivity = buildJsonObject {
                put("type", type)
                put("name", name.takeBytes(128))
                put("details", songTitleWithRate.takeBytes(128))
                put("state", song.artist.takeBytes(128))
                put("application_id", DiscordApplication.ID)
                // Same lead-line choice as the IPC card; without this the
                // gateway route ignored "Lead with the song".
                put("status_display_type", if (useDetails) 2 else 1)
                put("created_at", currentTime)
                put(
                    "timestamps",
                    buildJsonObject {
                        put("start", calculatedStartTime)
                        put("end", currentTime + adjustedRemainingDuration)
                    },
                )
                put(
                    "assets",
                    buildJsonObject {
                        artworkUrl?.let { put("large_image", it) }
                        put("small_image", if (spotifyLogo) SPOTIFY_LOGO_URL else BADGE_URL)
                        put("small_text", if (spotifyLogo) "Spotify" else "wavr")
                    },
                )
                if (buttonsList.isNotEmpty()) {
                    putJsonArray("buttons") {
                        buttonsList.take(2).forEach { (label, _) -> add(label) }
                    }
                    put(
                        "metadata",
                        buildJsonObject {
                            putJsonArray("button_urls") {
                                buttonsList.take(2).forEach { (_, url) -> add(url) }
                            }
                        },
                    )
                }
            }
            // Dual-send: the gateway publish only queues behind its send
            // gap, so letting it claim the card starved the IPC path that
            // actually showed it (1.11.89: sent, socket false, no card).
            // Both transports carrying the same presence is harmless.
            val gatewaySent = DiscordGatewayPresence.publish(context, gatewayActivity)
            val ipcSent = DiscordIpcPresence.publish(context, activity)
            val sent = gatewaySent || ipcSent
            lastTransport = (if (gatewaySent) "gateway" else "-") +
                (if (ipcSent) "+ipc" else "")
            if (!sent) {
                error("Discord unreachable: ${DiscordIpcPresence.status()}")
            }
        }.onSuccess {
            TrackLog.d(
                "wavr",
                "Discord presence sent: ${song.title} app=${DiscordApplication.ID} " +
                    "large=${artworkUrl?.take(48) ?: "none"} small=${if (AppSettings.discordSpotifyCard.value || AppSettings.discordSmallLogoSpotify.value) "spotify" else "wavr"} " +
                    "socketBefore=$socketBefore socketAfter=${(DiscordIpcPresence.status() == "ipc-open")} " +
                    "transport=$lastTransport ipc=${DiscordIpcPresence.status()}",
                about = song.videoId,
            )
        }.onFailure {
            // Cancellation is not a failure: the old line "Discord presence
            // failed: StandaloneCoroutine was cancelled" was the effect restarting
            // mid-send, not Discord refusing.
            if (it is kotlinx.coroutines.CancellationException) throw it
            TrackLog.w("wavr", "Discord presence failed: ${it.message}", about = song.videoId)
        }
    }

    /**
     * The name Discord puts after "Listening to". Taken from the app's own label
     * so it tracks a rename, with the dev flavor's suffix dropped.
     */
    private fun appName(): String =
        context.getString(R.string.app_name).removeSuffix(" Dev")

    companion object {
        const val PROJECT_URL = "https://github.com/flamex111/wavr"

        const val DEFAULT_BUTTON_1 = "Play on Spotify"
        const val DEFAULT_BUTTON_2 = "Visit wavr"

        /**
         * Discord draws the sleeve at roughly 96dp. 480px asked YouTube
         * thumbnails for maxresdefault, which many uploads do not have
         * (404, and the one-rung fallback could 404 again), so the sleeve
         * arrived late or never; under 240px artworkAt stays on
         * hqdefault, the rendition every video has, and Discord's own
         * fetch of a smaller file lands sooner.
         */
        private const val ART_PX = 232

        /** GIF / animated WebP / AVIF only — see updateSong. */
        fun isDiscordAnimatedImage(url: String): Boolean {
            val path = url.substringBefore('?').substringBefore('#').lowercase()
            return path.startsWith("https://") &&
                (path.endsWith(".gif") || path.endsWith(".webp") || path.endsWith(".avif"))
        }

        /** Activity types as Discord numbers them. */
        private const val TYPE_PLAYING = 0
        private const val TYPE_WATCHING = 3
        private const val TYPE_LISTENING = 2
        private const val TYPE_COMPETING = 5

        /**
         * The wavr badge as a square PNG the site already serves: 512x512, the
         * same mark the app icon and the site use.
         */
        // Neither GitHub host drew: Discord's fetcher left the small
        // circle empty for the github.io copy (1.11.71 screenshot) and
        // again for raw.githubusercontent (1.11.84, Spotify card off).
        // The file itself is fine (512x512 PNG on main); jsDelivr serves
        // the same repo file as image/png from a CDN Discord fetches.
        private const val BADGE_URL =
            "https://cdn.jsdelivr.net/gh/flamex111/wavr@main/docs/assets/1-wavr-badge.png"

        /** Spotify's green icon, only when the listener picks it in Discord settings.
         *  The old upload.wikimedia 512px thumb URL answered 400, so the
         *  circle stayed empty with the toggle on; this thumb host path
         *  is the one Wikipedia itself serves. */
        private const val SPOTIFY_LOGO_URL =
            "https://thumb.wikimedia.org/wikipedia/commons/thumb/8/84/Spotify_icon.svg/120px-Spotify_icon.svg.png"

        /** Button 1: the track on Spotify, never YouTube Music. */
        fun spotifyUrl(song: Song): String {
            song.spotifyShareUrl().takeIf { "/track/" in it }?.let { return it }
            // Same root as the mirror skip: a row with no Spotify id yet
            // fell back to a search link. The resolver's answer, when it
            // has landed, is the exact track; asking now means the next
            // presence push carries it instead of the search page.
            com.music.wavr.data.spotify.connect.SpotifyTrackResolver.cached(song)
                ?.let { return "https://open.spotify.com/track/$it" }
            com.music.wavr.data.spotify.connect.SpotifyTrackResolver.request(song) { }
            return song.spotifyShareUrl()
        }

        /** Kept for existing callers; now resolves to the Spotify link. */
        fun watchUrl(song: Song): String = spotifyUrl(song)

        /** Discord drops a whole activity whose button label isn't 1 to 32 characters. */
        const val BUTTON_LABEL_MAX = 32

        /**
         * A button's label with its variables filled in, kept to what Discord
         * accepts: cut to fit with an ellipsis, and [fallback] when it comes out
         * empty (an {album_name} for a single), so a long or blank song name never
         * takes the whole card down.
         */
        fun buttonLabel(text: String, fallback: String, song: Song): String {
            val label = resolveVariables(text.ifEmpty { fallback }, song).trim()
            if (label.isEmpty()) return fallback
            if (label.codePointCount(0, label.length) <= BUTTON_LABEL_MAX) return label
            val end = label.offsetByCodePoints(0, BUTTON_LABEL_MAX - 1)
            return label.substring(0, end).trimEnd() + "…"
        }

        /**
         * Resolves template variables in text.
         * Supported: {song_name}, {artist_name}, {album_name}
         */
        fun resolveVariables(text: String, song: Song): String {
            return text
                .replace("{song_name}", song.title)
                .replace("{artist_name}", song.artist)
                .replace("{album_name}", song.albumName ?: "")
        }
    }
}

/**
 * Discord activity text limits are in UTF-8 bytes, not characters: a
 * Hindi or emoji title cut at 128 characters can cross the byte limit
 * and Discord drops the whole activity. Cut on a code-point boundary.
 */
internal fun String.takeBytes(maxBytes: Int): String {
    if (toByteArray(Charsets.UTF_8).size <= maxBytes) return this
    var end = 0
    var bytes = 0
    while (end < length) {
        val cp = codePointAt(end)
        val cpBytes = String(Character.toChars(cp)).toByteArray(Charsets.UTF_8).size
        if (bytes + cpBytes > maxBytes) break
        bytes += cpBytes
        end += Character.charCount(cp)
    }
    return substring(0, end)
}
