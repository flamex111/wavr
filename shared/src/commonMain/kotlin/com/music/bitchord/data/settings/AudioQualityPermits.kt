package com.music.bitchord.data.settings

object AudioQualityPermits {
    val wifi: AudioQuality by lazy { AudioQuality.LOSSLESS }
    val cellular: AudioQuality by lazy { AudioQuality.CAPPED }
    var meteredConnection: Boolean by lazy { false }
    var streamCeilingOverride: AudioQuality? by lazy { null }

    val effectiveAudioQuality: AudioQuality
        get() = streamCeilingOverride
            ?: if (meteredConnection) cellular
            else wifi
}
