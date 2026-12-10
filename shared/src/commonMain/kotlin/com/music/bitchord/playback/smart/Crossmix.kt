package com.music.bitchord.playback.smart

/**
 * Smart Crossmix listener choices, shown in Player Settings on phone and
 * desktop. The idea (a named transition style, a length preset and a DJ
 * stunts switch) follows Echo Music's Smart Crossmix settings; the styles
 * themselves are rendered by Wavr's own Automix planner/renderer, which is
 * far more capable than a fixed gain envelope — a style here biases that
 * renderer rather than replacing it. AUTO leaves the planner untouched, so
 * the default behaviour is exactly what shipped before these settings.
 */
enum class CrossmixStyle(val label: String, val subtitle: String) {
    AUTO("Auto (Smart)", "Automix decides from tempo, key and structure"),
    SMOOTH_BLEND("Smooth Blend", "Equal-power, vocal-safe, no DJ moves"),
    BASS_SWAP("Bass Swap", "Low end changes hands cleanly on the beat"),
    ECHO_FADE("Echo Fade", "Outgoing track trails away through echo"),
    FILTER_SWEEP("Filter Sweep", "High-pass sweep into the incoming track"),
    ENERGY_LIFT("Energy Lift", "Builds tension into a higher-energy track"),
    CHILL_DROP("Chill Drop", "Gentle roll-off for calmer tracks"),
    TAPE_STOP("Tape Stop", "Outgoing track falls away fast, then the next lands"),
    ;

    /** Styles that are a stunt rather than a plain blend; gated by the stunts switch. */
    val isStunt: Boolean get() = this == ENERGY_LIFT || this == TAPE_STOP

    fun next(): CrossmixStyle = entries[(ordinal + 1) % entries.size]
}

/** Transition length preset: scales the overlap Automix would otherwise pick. */
enum class CrossmixLength(val label: String, val multiplier: Double) {
    SHORT("Short", 0.65),
    MEDIUM("Medium", 1.0),
    LONG("Long", 1.45),
    ;

    fun next(): CrossmixLength = entries[(ordinal + 1) % entries.size]
}

/**
 * The style actually rendered: a stunt style with stunts off degrades to the
 * nearest plain blend instead of silently doing the stunt anyway.
 */
fun CrossmixStyle.effective(stunts: Boolean): CrossmixStyle = when {
    stunts || !isStunt -> this
    this == CrossmixStyle.ENERGY_LIFT -> CrossmixStyle.FILTER_SWEEP
    else -> CrossmixStyle.SMOOTH_BLEND
}
