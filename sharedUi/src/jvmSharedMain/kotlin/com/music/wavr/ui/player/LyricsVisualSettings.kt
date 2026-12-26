package com.music.wavr.ui.player

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.music.wavr.ui.graphics.ColorUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class LyricStyleCategory(val label: String) {
    KINETIC("Kinetic Type"),
    SCENES("Motion Scenes"),
    MAGNETIC("Magnetic"),
    NATIVE("Native Design"),
}

enum class LyricVisualStyle(
    val id: String,
    val label: String,
    val category: LyricStyleCategory,
    val shortDesc: String,
) {
    CLASSIC("classic", "Classic", LyricStyleCategory.KINETIC, "Full-screen glowing flow"),
    BROADCAST("broadcast", "Broadcast", LyricStyleCategory.KINETIC, "Live pill highlight stage"),
    KINETIC_GLOW("kinetic-glow", "Kinetic Glow", LyricStyleCategory.KINETIC, "Spotlight word halo"),
    SHIP("ship", "Ship", LyricStyleCategory.KINETIC, "3D drifting word wall"),
    FISHEYE("fisheye", "Fisheye", LyricStyleCategory.KINETIC, "Lens-bulge 3-word stack"),
    VISUAL("visual", "Visual", LyricStyleCategory.KINETIC, "Icons beside keywords"),
    FISHEYE_VISUAL("fisheye-visual", "Fisheye Visual", LyricStyleCategory.KINETIC, "Lens stack with icons"),
    WALL("wall", "Wall", LyricStyleCategory.KINETIC, "Rising letter-pop wall"),
    CODESTYLE("codestyle", "Codestyle", LyricStyleCategory.SCENES, "Code typing with cursor"),
    CODESTYLE_VISUAL("codestyle-visual", "Codestyle Visual", LyricStyleCategory.SCENES, "Code tokens with icons"),
    BRANCHES("branches", "Branches", LyricStyleCategory.SCENES, "Stem & lit word nodes"),
    WEB("web", "Web", LyricStyleCategory.SCENES, "Radiating web strands"),
    CONSTELLATION("constellation", "Constellation", LyricStyleCategory.SCENES, "Star nodes & light lines"),
    MAGNETIC_RECORD("magnetic-record", "Magnetic Record", LyricStyleCategory.MAGNETIC, "Reactive dot vinyl field"),
    MAGNETIC_ROSE("magnetic-rose", "Magnetic Rose", LyricStyleCategory.MAGNETIC, "Swaying dot-petal rose"),
    MESSAGES("messages", "Messages", LyricStyleCategory.NATIVE, "Chat bubble thread"),
    MONEY("money", "Money", LyricStyleCategory.NATIVE, "Payment card stream"),
    MAP("map", "Map", LyricStyleCategory.NATIVE, "Route pins on grid map"),
    NOTIFICATIONS("notifications", "Notifications", LyricStyleCategory.NATIVE, "Lock-screen card stack");

    companion object {
        fun fromId(id: String?): LyricVisualStyle =
            entries.firstOrNull { it.id == id } ?: CLASSIC
    }
}

enum class LyricFontChoice(
    val id: String,
    val label: String,
    val letterSpacing: TextUnit,
    val weight: FontWeight,
) {
    SF_PRO("sf-pro", "SF Pro", (-0.5).sp, FontWeight.Bold),
    SF_ROUNDED("sf-rounded", "SF Rounded", (-0.2).sp, FontWeight.Bold),
    NEW_YORK("new-york", "New York", (-0.2).sp, FontWeight.SemiBold),
    HELVETICA_NEUE("helvetica-neue", "Helvetica Neue", (-0.6).sp, FontWeight.Bold),
    AVENIR_NEXT("avenir-next", "Avenir Next", 0.2.sp, FontWeight.Bold),
    FUTURA("futura", "Futura", 0.5.sp, FontWeight.Bold),
    DIDOT("didot", "Didot", 0.4.sp, FontWeight.Medium);

    fun resolveFamily(defaultFont: FontFamily = FontFamily.SansSerif): FontFamily = when (this) {
        SF_PRO -> defaultFont
        SF_ROUNDED -> FontFamily.SansSerif
        NEW_YORK -> FontFamily.Serif
        HELVETICA_NEUE -> FontFamily.SansSerif
        AVENIR_NEXT -> FontFamily.SansSerif
        FUTURA -> FontFamily.SansSerif
        DIDOT -> FontFamily.Serif
    }

    companion object {
        fun fromId(id: String?): LyricFontChoice =
            entries.firstOrNull { it.id == id } ?: SF_PRO
    }
}

enum class AmbientGradientMode(val id: String, val label: String) {
    DEFAULT("default", "Default"),
    MUSIC_SYNC("music-sync", "Music Sync");

    companion object {
        fun fromId(id: String?): AmbientGradientMode =
            entries.firstOrNull { it.id == id } ?: MUSIC_SYNC
    }
}

enum class AmbientAnimationMode(val id: String, val label: String) {
    IDLE("idle", "Idle"),
    NONE("none", "No Animation");

    companion object {
        fun fromId(id: String?): AmbientAnimationMode =
            entries.firstOrNull { it.id == id } ?: IDLE
    }
}

enum class LyricsStageLayout(val id: String, val label: String) {
    OVERLAY("overlay", "Full Overlay"),
    SPLIT("split", "Large Cover");

    companion object {
        fun fromId(id: String?): LyricsStageLayout =
            entries.firstOrNull { it.id == id } ?: OVERLAY
    }
}

@Immutable
data class LyricsVisualConfig(
    val style: LyricVisualStyle = LyricVisualStyle.CLASSIC,
    val font: LyricFontChoice = LyricFontChoice.SF_PRO,
    val textSizePercent: Int = 100,
    val keepScreenAwake: Boolean = true,
    val autoSync: Boolean = true,
    val matchAlbumColor: Boolean = true,
    val multiColorLyrics: Boolean = true,
    val lyricTextColorHex: Long = 0xFFFFFFFFL,
    val highlightColorHex: Long = 0xFFFF4F8BL,
    val secondaryColorHex: Long = 0xFFB9C0CCL,
    val stageLayout: LyricsStageLayout = LyricsStageLayout.OVERLAY,
    val albumArtSizePercent: Int = 115,
    val albumArtGlowPercent: Int = 78,
    val camera3d: Boolean = false,
    val ambientEnabled: Boolean = true,
    val ambientGradient: AmbientGradientMode = AmbientGradientMode.MUSIC_SYNC,
    val ambientAnimation: AmbientAnimationMode = AmbientAnimationMode.IDLE,
    val ambientThicknessDp: Int = 8,
    val ambientGlowPercent: Int = 78,
    val overrideAlbumColor: Boolean = false,
    val ambientPrimaryHex: Long = 0xFFFF4F8BL,
    val ambientSecondaryHex: Long = 0xFF6366F1L,
    val lockScreenPlayer: Boolean = false,
    val showInDock: Boolean = true,
) {
    val lyricTextColor: Color get() = Color(lyricTextColorHex.toInt())
    val highlightColor: Color get() = Color(highlightColorHex.toInt())
    val secondaryColor: Color get() = Color(secondaryColorHex.toInt())
    val ambientPrimary: Color get() = Color(ambientPrimaryHex.toInt())
    val ambientSecondary: Color get() = Color(ambientSecondaryHex.toInt())

    /** Compact key=value serialization safe across JVM/Android without extra JSON dependencies. */
    fun encode(): String = listOf(
        "style=${style.id}",
        "font=${font.id}",
        "size=$textSizePercent",
        "awake=$keepScreenAwake",
        "autosync=$autoSync",
        "match=$matchAlbumColor",
        "multi=$multiColorLyrics",
        "text=$lyricTextColorHex",
        "hl=$highlightColorHex",
        "sec=$secondaryColorHex",
        "layout=${stageLayout.id}",
        "artsize=$albumArtSizePercent",
        "artglow=$albumArtGlowPercent",
        "cam3d=$camera3d",
        "amb=$ambientEnabled",
        "ambgrad=${ambientGradient.id}",
        "ambanim=${ambientAnimation.id}",
        "ambth=$ambientThicknessDp",
        "ambglow=$ambientGlowPercent",
        "override=$overrideAlbumColor",
        "ambp=$ambientPrimaryHex",
        "ambs=$ambientSecondaryHex",
        "lock=$lockScreenPlayer",
        "dock=$showInDock",
    ).joinToString(";")

    companion object {
        fun decode(raw: String?): LyricsVisualConfig {
            if (raw.isNullOrBlank()) return LyricsVisualConfig()
            val map = buildMap {
                raw.split(';').forEach { part ->
                    val idx = part.indexOf('=')
                    if (idx > 0) put(part.substring(0, idx), part.substring(idx + 1))
                }
            }
            return LyricsVisualConfig(
                style = LyricVisualStyle.fromId(map["style"]),
                font = LyricFontChoice.fromId(map["font"]),
                textSizePercent = (map["size"]?.toIntOrNull() ?: 100).coerceIn(70, 150),
                keepScreenAwake = map["awake"]?.toBooleanStrictOrNull() ?: true,
                autoSync = map["autosync"]?.toBooleanStrictOrNull() ?: true,
                matchAlbumColor = map["match"]?.toBooleanStrictOrNull() ?: true,
                multiColorLyrics = map["multi"]?.toBooleanStrictOrNull() ?: true,
                lyricTextColorHex = map["text"]?.toLongOrNull() ?: 0xFFFFFFFFL,
                highlightColorHex = map["hl"]?.toLongOrNull() ?: 0xFFFF4F8BL,
                secondaryColorHex = map["sec"]?.toLongOrNull() ?: 0xFFB9C0CCL,
                stageLayout = LyricsStageLayout.fromId(map["layout"]),
                albumArtSizePercent = (map["artsize"]?.toIntOrNull() ?: 115).coerceIn(60, 160),
                albumArtGlowPercent = (map["artglow"]?.toIntOrNull() ?: 78).coerceIn(0, 100),
                camera3d = map["cam3d"]?.toBooleanStrictOrNull() ?: false,
                ambientEnabled = map["amb"]?.toBooleanStrictOrNull() ?: true,
                ambientGradient = AmbientGradientMode.fromId(map["ambgrad"]),
                ambientAnimation = AmbientAnimationMode.fromId(map["ambanim"]),
                ambientThicknessDp = (map["ambth"]?.toIntOrNull() ?: 8).coerceIn(2, 24),
                ambientGlowPercent = (map["ambglow"]?.toIntOrNull() ?: 78).coerceIn(0, 100),
                overrideAlbumColor = map["override"]?.toBooleanStrictOrNull() ?: false,
                ambientPrimaryHex = map["ambp"]?.toLongOrNull() ?: 0xFFFF4F8BL,
                ambientSecondaryHex = map["ambs"]?.toLongOrNull() ?: 0xFF6366F1L,
                lockScreenPlayer = map["lock"]?.toBooleanStrictOrNull() ?: false,
                showInDock = map["dock"]?.toBooleanStrictOrNull() ?: true,
            )
        }
    }
}

/** Shared live store read by NowPlayingScreen, LockScreenPlayer, and LyricsStudioSheet. */
object LyricsVisualPrefs {
    private val _state = MutableStateFlow(LyricsVisualConfig())
    val state: StateFlow<LyricsVisualConfig> = _state.asStateFlow()

    @Volatile
    var onPersist: ((LyricsVisualConfig) -> Unit)? = null

    fun hydrate(raw: String?) {
        _state.value = LyricsVisualConfig.decode(raw)
    }

    fun update(transform: (LyricsVisualConfig) -> LyricsVisualConfig) {
        val next = transform(_state.value)
        _state.value = next
        onPersist?.invoke(next)
    }

    fun resetColors() = update {
        it.copy(
            matchAlbumColor = true,
            multiColorLyrics = true,
            lyricTextColorHex = 0xFFFFFFFFL,
            highlightColorHex = 0xFFFF4F8BL,
            secondaryColorHex = 0xFFB9C0CCL,
            overrideAlbumColor = false,
            ambientPrimaryHex = 0xFFFF4F8BL,
            ambientSecondaryHex = 0xFF6366F1L,
        )
    }
}

@Immutable
data class LyricGlowPalette(
    val primary: Color,
    val secondary: Color,
    val accent: Color,
    val spark: Color,
) {
    val stops: List<Color> get() = listOf(primary, secondary, accent, spark)

    companion object {
        val Default = LyricGlowPalette(
            primary = Color(0xFFFF4F8B),
            secondary = Color(0xFF6B7CFF),
            accent = Color(0xFF28D8FF),
            spark = Color(0xFFFFD166),
        )
    }
}

private fun liftColorToGlow(color: Color, lightBoost: Float = 0f): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(color.toArgb(), hsl)
    val h = hsl[0]
    val s = hsl[1]
    val l = hsl[2]
    if (s < 0.11f) {
        return Color(ColorUtils.HSLToColor(floatArrayOf(220f, 0.08f, (l + 0.16f + lightBoost).coerceIn(0.76f, 0.92f))))
    }
    return Color(
        ColorUtils.HSLToColor(
            floatArrayOf(
                h,
                (s * 1.32f).coerceIn(0.72f, 0.98f),
                (l * 0.6f + 0.34f + lightBoost).coerceIn(0.56f, 0.78f),
            ),
        ),
    )
}

fun glowPaletteFrom(colors: List<Color>): LyricGlowPalette {
    if (colors.isEmpty()) return LyricGlowPalette.Default
    val lifted = colors.map { liftColorToGlow(it) }
    val p = lifted[0]
    val pHsl = FloatArray(3).also { ColorUtils.colorToHSL(p.toArgb(), it) }
    val s = lifted.getOrNull(1)?.takeIf {
        val hsl = FloatArray(3).also { arr -> ColorUtils.colorToHSL(it.toArgb(), arr) }
        abs(hsl[0] - pHsl[0]) > 22f
    } ?: Color(ColorUtils.HSLToColor(floatArrayOf((pHsl[0] + 46f) % 360f, max(0.75f, pHsl[1]), min(0.74f, pHsl[2] + 0.03f))))
    val a = lifted.getOrNull(2)
        ?: Color(ColorUtils.HSLToColor(floatArrayOf((pHsl[0] + 308f) % 360f, max(0.74f, pHsl[1]), min(0.75f, pHsl[2] + 0.02f))))
    val spark = lifted.getOrNull(3)?.let { liftColorToGlow(it, 0.08f) }
        ?: Color(ColorUtils.HSLToColor(floatArrayOf((pHsl[0] + 24f) % 360f, min(0.95f, max(0.35f, pHsl[1])), 0.82f)))
    return LyricGlowPalette(p, s, a, spark)
}

val STUDIO_COLOR_PRESETS: List<Long> = listOf(
    0xFFFF4F8BL, // Rose Pink
    0xFF6366F1L, // Indigo
    0xFF28D8FFL, // Electric Cyan
    0xFFFFB703L, // Amber Gold
    0xFFFF5A36L, // Coral Ember
    0xFF22C55EL, // Emerald
    0xFFA855F7L, // Violet
    0xFFFFFFFFL, // Pure White
    0xFFB9C0CCL, // Cool Silver
)

private val WORD_ICON_DICT: Map<String, String> = mapOf(
    "love" to "❤️", "loves" to "❤️", "loved" to "❤️", "heart" to "❤️", "hearts" to "💕",
    "baby" to "💓", "kiss" to "💋", "cry" to "💧", "tears" to "💧", "tear" to "💧",
    "smile" to "✨", "happy" to "😊", "sad" to "🥀", "broken" to "💔", "hurt" to "💔",
    "dream" to "💭", "dreams" to "🌙", "soul" to "✨", "feel" to "💫", "star" to "⭐",
    "stars" to "✨", "shooting" to "🌠", "moon" to "🌙", "night" to "🌙", "nights" to "🌃",
    "sky" to "🌌", "cloud" to "☁️", "sun" to "☀️", "light" to "✨", "lights" to "💡",
    "glow" to "✨", "shine" to "✨", "dark" to "🌑", "rain" to "🌧️", "thunder" to "⚡",
    "fire" to "🔥", "flame" to "🔥", "burn" to "🔥", "hot" to "🔥", "smoke" to "💨",
    "ice" to "❄️", "cold" to "❄️", "snow" to "❄️", "ocean" to "🌊", "sea" to "🌊",
    "wave" to "🌊", "water" to "💧", "rose" to "🌹", "flower" to "🌸", "tree" to "🌳",
    "world" to "🌍", "you" to "👤", "eye" to "👁️", "eyes" to "👀", "head" to "🧠",
    "mind" to "🧠", "angel" to "🪽", "king" to "👑", "queen" to "👑", "crown" to "👑",
    "music" to "🎵", "song" to "🎶", "sing" to "🎤", "dance" to "💃", "party" to "🪩",
    "car" to "🚘", "cars" to "🚘", "drive" to "🚗", "city" to "🏙️", "home" to "🏠",
    "house" to "🏠", "phone" to "📱", "money" to "💸", "gold" to "🏆", "diamond" to "💎",
    "diamonds" to "💎", "ring" to "💍", "earrings" to "💎", "shoe" to "👟", "shoes" to "👟",
    "clock" to "🕒", "time" to "⏳", "wait" to "⏳", "minute" to "🕒", "forever" to "♾️",
    "wine" to "🍷", "fly" to "🕊️", "camera" to "📷", "photo" to "📸", "key" to "🔑",
    // Hindi / Hinglish
    "dil" to "❤️", "pyaar" to "❤️", "pyar" to "❤️", "ishq" to "💕", "mohabbat" to "❤️",
    "jaan" to "💓", "raat" to "🌙", "chand" to "🌙", "chaand" to "🌙", "taare" to "✨",
    "sitare" to "✨", "aag" to "🔥", "baarish" to "🌧️", "barish" to "🌧️", "aansu" to "💧",
    "aankhein" to "👀", "aankhen" to "👀", "sapna" to "💭", "sapne" to "🌙", "duniya" to "🌍",
    "waqt" to "⏳", "khuda" to "🙏", "rab" to "🙏", "zindagi" to "✨", "gaadi" to "🚘",
    "hawa" to "🍃", "nasha" to "💫", "yaad" to "💭", "khwab" to "🌙", "phool" to "🌹",
)

fun iconForLyricWord(word: String): String? {
    val clean = word.lowercase().trim { !it.isLetterOrDigit() }
    return if (clean.isEmpty()) null else WORD_ICON_DICT[clean]
}
