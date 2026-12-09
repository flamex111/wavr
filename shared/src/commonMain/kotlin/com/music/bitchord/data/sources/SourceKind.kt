package com.music.bitchord.data.sources

enum class SourceKind(
    val label: String,
    val detail: String,
    val labels: List<String>,
    val needsServer: Boolean,
    val canServeLossless: Boolean,
    val worthPrefetching: Boolean = false,
    val rank: Int,
) {
    ADDON(
        label = "Addon",
        detail = "An addon server you host or were given a link to.",
        labels = listOf("FLAC", "Lossless", "Hi-Res"),
        needsServer = true,
        canServeLossless = true,
        rank = 0,
    ),
    CUSTOM_MODULE(
        label = "Custom module",
        detail = "Your own compatible module index.",
        labels = listOf("FLAC", "Lossless", "Hi-Res", "Plugins"),
        needsServer = true,
        canServeLossless = true,
        rank = 0,
    ),
    MODULE(
        label = "Module source",
        detail = "A URL to a compatible module index.",
        labels = listOf("FLAC", "Lossless", "Hi-Res", "Plugins"),
        needsServer = true,
        canServeLossless = true,
        rank = 1,
    ),
    TIDAL(
        label = "Tidal",
        detail = "Lossless FLAC from Tidal. Verifies each time it is turned on.",
        labels = listOf("FLAC", "Lossless"),
        needsServer = false,
        canServeLossless = true,
        rank = 1,
    ),
    QOBUZ(
        label = "Qobuz",
        detail = "Lossless and Hi-Res FLAC from Qobuz. Verifies each time it is turned on.",
        labels = listOf("FLAC", "Lossless", "Hi-Res"),
        needsServer = false,
        canServeLossless = true,
        rank = 1,
    ),
    JIOSAAVN(
        label = "JioSaavn",
        detail = "Optional JioSaavn streams up to 320kbps AAC/MP4.",
        labels = listOf("High Quality", "320kbps"),
        needsServer = false,
        canServeLossless = false,
        worthPrefetching = true,
        rank = 2,
    ),
    YOUTUBE(
        label = "YouTube Music",
        detail = "The full catalogue, lossy Opus. No lossless rendition to ask for.",
        labels = listOf("Lossy", "Full catalogue", "Radio"),
        needsServer = false,
        canServeLossless = false,
        rank = 3,
    ),
    ;

    val isLossless: Boolean get() = this == TIDAL || this == QOBUZ
    val isUserAdded: Boolean get() = rank == USER_ADDED

    companion object {
        const val USER_ADDED = 0
    }
}
