package com.music.wavr.data.settings

/**
 * Stream bitrate ceiling on the YouTube fallback path — MEDIUM, HIGH and
 * LOSSLESS all mean "whatever the best available Opus format is" there; what
 * actually tells them apart is which other sources are allowed to answer
 * *before* YouTube gets asked. That part is [permits], and the rungs read:
 *
 * - [LOSSLESS] — the user's own addons and JioSaavn both asked.
 * - [HIGH] — the addons skipped, JioSaavn asked.
 * - [MEDIUM] and [LOW] — both skipped; YouTube's own Opus ladder is all there
 *   is, capped at [maxKbps].
 *
 * [hourly] is what the ceiling costs in data over an hour of listening, which
 * is the only part of this a user actually cares about on a metered plan.
 */
enum class AudioQuality(
    val maxKbps: Int,
    val label: String,
    val detail: String,
    val hourly: String,
) {
    LOW(64, "Low", "~64 kbps · smallest download", "29 MB/hr"),
    MEDIUM(Int.MAX_VALUE, "Medium", "Best available · ~171 kbps Opus", "77 MB/hr"),
    HIGH(Int.MAX_VALUE, "High", "JioSaavn up to 320kbps, streaming fallback", "144 MB/hr"),
    LOSSLESS(Int.MAX_VALUE, "Lossless", "Your addons + JioSaavn, bit-exact where available", "300+ MB/hr"),
    ;
}

/** What the phone's main player stands on, below the artwork. */
enum class PlayerTheme {
    /** The artwork's own colours hung off its bottom edge, as a mesh. */
    DEFAULT,

    /**
     * Poster style: full-bleed artwork with a curved bottom edge, an arc of
     * progress ticks, one big lyric line and a vertical control rail.
     * Adapted from ReChord's Poster style (GPL-3.0), itself based on the
     * Poster concept from Mochy Music by @realidkroo — see NOTICE.md.
     * Portrait phones only; landscape, tablet, video and the lyrics/queue
     * panels keep the existing player.
     */
    POSTER,

    /**
     * Dot Matrix style: circular dot-rendered cover with one red dot, dot
     * typography, dotted progress and big rounded transport blocks; lyrics
     * render as dot text too. Portrait phones; landscape, tablet, video and
     * the queue panel keep the existing player.
     */
    DOT_MATRIX,

    /** v1.5's four quantised blobs, drifting behind the whole screen. */
    LEGACY,

    /** The cover blurred across the whole screen, as the lyrics and queue are. */
    SIMPLE,
}

/** The surface that was last open inside the expanded player. */
enum class LastPlayerScreen {
    MAIN,
    LYRICS,
    QUEUE,
}

/**
 * Animated lyrics rendering style.
 *
 * [CLASSIC] keeps wavr's original word-synced scrolling lyrics panel unchanged.
 * The other modes are original kinetic styles inspired by live stage typography
 * and modern lock-screen lyric views.
 */
enum class LyricStyle(val label: String, val family: String, val detail: String) {
    CLASSIC("Classic", "Default", "Standard word-synced scrolling lyrics"),
    // Kinetic Type
    BROADCAST("Broadcast", "Kinetic Type", "Boxed active word highlight with monochrome inline icons"),
    KINETIC_GLOW("Kinetic Glow", "Kinetic Type", "Big bold words with spring motion and glowing active word"),
    SHIP("Ship", "Kinetic Type", "Words land one by one on a wall drifting in 3D"),
    FISHEYE("Fisheye", "Kinetic Type", "Tight centered stack bulging through a lens"),
    VISUAL("Visual", "Kinetic Type", "Centered stack with an icon beside words that have one"),
    FISHEYE_VISUAL("Fisheye Visual", "Kinetic Type", "Lens-bulged word stack paired with expressive icons"),
    WALL("Wall", "Kinetic Type", "Rising bold wall popping word by word"),
    BUTTER("Butter", "Kinetic Type", "Smooth gliding phrases with passing light sweep"),
    SLOT("Slot", "Kinetic Type", "Three-word vertical reel beside a changing icon"),
    SILK("Silk", "Kinetic Type", "Words sharpening into focus where they stand"),
    // Motion Scenes
    CODESTYLE("Codestyle", "Motion Scenes", "Lyric typed out as code under a blinking red cursor"),
    CODESTYLE_VISUAL("Codestyle Visual", "Motion Scenes", "Typed code lyric with inline icons"),
    BRANCHES("Branches", "Motion Scenes", "A line draws itself and each word lights a node"),
    WEB("Web", "Motion Scenes", "Each line spun into a web, one strand per word"),
    CONSTELLATION("Constellation", "Motion Scenes", "Each line traced star by star across the night sky"),
    // Magnetic
    RECORD("Record", "Magnetic", "Spinning dotted vinyl record that parts around your finger"),
    MAGNETIC_ROSE("Magnetic Rose", "Magnetic", "Swaying dotted rose whose petals part around your finger"),
    // Native Design
    BUBBLE("Messages", "Native Design", "Chat-style bubbles, one bubble for every line"),
    MONEY("Money", "Native Design", "Song as a stream of sleek transaction cards"),
    MAP("Map", "Native Design", "Stylized dark city map with a glowing pin per line"),
    NOTIFICATIONS("Notifications", "Native Design", "Lines arrive as frosted lock-screen notification stacks"),
}

/** Vertical anchor for kinetic lyrics views. */
enum class LyricPosition(val label: String) {
    TOP("Top"),
    CENTER("Center"),
    BOTTOM("Bottom"),
}

/** Active word highlight color source for kinetic lyrics. */
enum class LyricColorMode(val label: String) {
    SILVER("Silver Ice"),
    ALBUM("Match Album"),
    CUSTOM("Custom"),
}

/** Motion behavior for ambient edge lighting. */
enum class AmbientLightMode(val label: String, val detail: String) {
    BEAT_SYNC("Beat Sync", "Pulses gently with the audio energy and beat"),
    BREATHING("Breathing", "Slow calm glow while playing"),
    STATIC("Static", "Steady edge glow without pulsing"),
}

/** Color mode for ambient edge lighting. */
enum class AmbientColorMode(val label: String) {
    DUAL("Dual Gradient"),
    SINGLE("Single Color"),
    ALBUM_ACCENT("Album Accent"),
}

