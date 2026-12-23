package com.music.wavr.data.sources

/**
 * The kinds of source this build knows how to talk to.
 *
 * Fixed and small on purpose. **[rank] is the order sources are tried** — see
 * `SourceRegistry.active()`, which sorts on it — so the sources a user added
 * come first, then the legacy built-in module kind, then JioSaavn, then
 * YouTube Music. Adding a source means adding a [MusicSource]
 * implementation and an entry here, which is the point — every protocol the
 * app speaks is one someone can read in this repo, and a source can't teach
 * the app a new way to behave after it ships.
 *
 * What varies per *instance* — which index, whose module — is [SourceConfig].
 */
enum class SourceKind(
    val label: String,
    val detail: String,
    /** The chips under the name on the sources screen. */
    val labels: List<String>,
    /** Whether an instance needs a URL before it can do anything — and so needs an editor. */
    val needsServer: Boolean,
    /** Whether this kind can serve bit-exact audio when asked. */
    val canServeLossless: Boolean,
    /**
     * Whether this kind answers quickly enough to be worth asking *before* a
     * track is played, so its copy can be pinned and cached ahead of time.
     *
     * Measured on this device, the gap is not close: JioSaavn answers a search
     * and hands back a stream URL in about 0.4s, while a module index takes
     * 7-13s to walk its backends — and read-ahead runs on the track *after* the
     * one playing, so a lookup that slow is usually still going when the
     * listener arrives. A wasted JioSaavn resolve costs one HTTP round trip; a
     * wasted module resolve costs a QuickJS engine, an index fetch and several
     * backend searches. The first is worth spending speculatively and the
     * second is not.
     *
     * False for [YOUTUBE] as well, though it *is* warmed ahead of time — that
     * happens through its own read-ahead in
     * [AudioCache][com.music.wavr.playback.AudioCache], which speaks video
     * ids directly and needs no cross-source match to find the track.
     */
    val worthPrefetching: Boolean = false,
    /**
     * Where this kind sits in the walk, low first.
     *
     * Separate from [ordinal] because two kinds share a position: an addon and
     * a module index are both sources the user added on purpose, and which of
     * *those* is asked first is theirs to set by dragging — see
     * [SourceRegistry.reorderAddons][com.music.wavr.data.sources.SourceRegistry.reorderAddons].
     * Sorting on `ordinal` made that impossible to express: a stable sort would
     * always put every addon ahead of every module index whatever order the
     * list was in, so the drag would have moved a row on screen and changed
     * nothing about what was actually asked first.
     */
    val rank: Int,
) {
    /**
     * An addon server the user pointed at themselves.
     *
     * The one kind that can be added on the sources screen, and the answer to
     * "who supplies the catalogue" now that it is nobody this app ships with.
     * An addon is a plain HTTP server — `/manifest.json`, `/search`, `/stream`,
     * JSON both ways — so unlike [MODULE] there is no code to download and
     * nothing to sandbox: the app asks questions and reads answers.
     *
     * Any number may be configured, tried in the order they were added, which
     * is why this carries no single-instance rule of the sort [CUSTOM_MODULE]
     * had. Declared first so a source the user chose on purpose is asked before
     * anything the app fell back to.
     */
    ADDON(
        label = "Addon",
        detail = "An addon server you host or were given a link to. Searched and streamed over " +
            "plain HTTP — no code is downloaded or run.",
        labels = listOf("FLAC", "Lossless", "Hi-Res"),
        needsServer = true,
        canServeLossless = true,
        // Literal, not [USER_ADDED]: an enum entry is constructed before
        // its own companion exists.
        rank = 0,
    ),

    /**
     * A module index the user pointed at themselves.
     *
     * Legacy, and no longer offered: the sources screen has no way to add one
     * and [ADDON] is what that entry point creates now. Kept as a kind so an
     * index configured by an earlier build keeps working for whoever still has
     * one — same protocol as [MODULE], served by the same [ModuleSource].
     */
    CUSTOM_MODULE(
        label = "Custom module",
        detail = "Your own compatible module index. Tried before the built-in one.",
        labels = listOf("FLAC", "Lossless", "Hi-Res", "Plugins"),
        needsServer = true,
        canServeLossless = true,
        // Literal, not [USER_ADDED]: an enum entry is constructed before
        // its own companion exists.
        rank = 0,
    ),

    /**
     * A URL to a compatible module-index JSON.
     *
     * The index lists JS plugin descriptors; each plugin ships a JS file
     * that exports `searchTracks()` and `getTrackStreamUrl()`. The app
     * fetches the index, loads each plugin's JS into a QuickJS sandbox,
     * and calls those functions.
     *
     * The JS runs in a sandboxed QuickJS VM with no access to the Android
     * runtime, only to a wired-in `fetch()` implementation.
     *
     * Legacy, and no longer created by anything: this kind was only ever
     * seeded from a build-time index URL, which this build no longer carries.
     * [SourceRegistry.init] drops any left over from an install that did. Kept
     * so the enum a stored config names still exists — see the decode there,
     * which loses an entry whose kind it cannot resolve.
     */
    MODULE(
        label = "Module source",
        detail = "A URL to a compatible module index. Modules are JS plugins that " +
            "can search and stream from services like Tidal, Qobuz, Apple Music and more.",
        labels = listOf("FLAC", "Lossless", "Hi-Res", "Plugins"),
        needsServer = true,
        canServeLossless = true,
        rank = 1,
    ),

    /**
     * Built-in Tidal, streamed through the broker the SpotiFLAC extensions use — see
     * [LosslessSource][com.music.wavr.data.sources.lossless.LosslessSource]. Off until
     * enabled and verified on the sources screen.
     */
    TIDAL(
        label = "Tidal",
        detail = "Lossless Hi-Res FLAC from Tidal. The session starts and renews by itself.",
        labels = listOf("FLAC", "Lossless", "Hi-Res"),
        needsServer = false,
        canServeLossless = true,
        // A catalogue search plus the broker's ticket/download pair: a few
        // round trips, not a module's index walk. Worth asking about the
        // next track while this one plays, so lossless is pinned before
        // the track starts instead of swapped in under it.
        worthPrefetching = true,
        rank = 1,
    ),

    /** Built-in Qobuz; same broker and verification as [TIDAL]. */
    QOBUZ(
        label = "Qobuz",
        detail = "Lossless Hi-Res FLAC from Qobuz. The session starts and renews by itself.",
        labels = listOf("FLAC", "Lossless", "Hi-Res"),
        needsServer = false,
        canServeLossless = true,
        worthPrefetching = true,
        rank = 1,
    ),

    /**
     * Built-in Monochrome: lossless FLAC from the Monochrome track servers,
     * no account and no verification — independent of the Tidal/Qobuz broker
     * sessions, so it keeps working when either of those is off or expired.
     * Off until enabled on the sources screen. See MonochromeProvider.
     */
    MONOCHROME(
        label = "Monochrome",
        detail = "Lossless Hi-Res FLAC from Monochrome. No account; its quick check runs by itself.",
        labels = listOf("FLAC", "Lossless", "Hi-Res"),
        needsServer = false,
        canServeLossless = true,
        worthPrefetching = true,
        rank = 1,
    ),

    /**
     * NoteBurner, as in Spotishit's source list: an AAC 256 kbps option in
     * the lossless order — after the FLAC trio by default, before the
     * YouTube fallback. AAC 256 is NOT lossless and is never labelled so.
     * No NoteBurner backend is bundled in wavr: this row is wired to the
     * existing addon protocol (see SourceRegistry.build), so it serves
     * audio only once the listener points it at a compatible NoteBurner /
     * addon server URL. Until then it is incomplete, off, and skipped by
     * the resolver — present in the list, honest about needing setup.
     */
    NOTEBURNER(
        label = "NoteBurner",
        detail = "AAC 256 kbps (not lossless). Its backend is a separate signed " +
            "extension that is not in wavr, so it plays only after its server " +
            "link is added once.",
        labels = listOf("AAC", "256 kbps", "Not lossless"),
        needsServer = true,
        canServeLossless = false,
        worthPrefetching = true,
        // Same rank as the FLAC trio so its place in the drag order on the
        // Sources screen is the order the resolver actually walks.
        rank = 1,
    ),

    JIOSAAVN(
        label = "JioSaavn",
        detail = "JioSaavn streams up to 320kbps AAC/MP4, fallback after lossless. Catalogue matching can occasionally select a different version.",
        labels = listOf("High Quality", "320kbps"),
        needsServer = false,
        canServeLossless = false,
        worthPrefetching = true,
        rank = 2,
    ),

    /**
     * The source the app was built on, listed here so it always has a fixed
     * place: second, behind the module source. It cannot be removed — see
     * [SourceRegistry]. Nothing else in the app can supply a home feed, a
     * radio station or a related-tracks queue.
     */
    YOUTUBE(
        label = "Official video",
        detail = "Audio fallback at Opus up to about 171 kbps, and the official " +
            "music/lyrics video on convert. The catalogue is Spotify when connected.",
        labels = listOf("Lossy", "Official video", "Fallback"),
        needsServer = false,
        canServeLossless = false,
        rank = 3,
    ),

    /**
     * Built-in SoundCloud, through the extractor already in the APK — no
     * account, no server link. Ranked *below* the official-video fallback
     * on purpose: at 128 kbps MP3 it must never win a substitution race
     * for a Spotify track and quietly downgrade it. It serves what the
     * listener picks from SoundCloud search rows (Search tab, Sources),
     * which is the catalogue Spotify does not have — remixes, unreleased
     * and SoundCloud-only artists. Off until switched on in Extensions.
     */
    SOUNDCLOUD(
        label = "SoundCloud",
        detail = "SoundCloud tracks up to 128 kbps MP3, from Search, Sources. " +
            "Never replaces a Spotify track.",
        labels = listOf("128 kbps", "MP3", "Search"),
        needsServer = false,
        canServeLossless = false,
        worthPrefetching = false,
        rank = 4,
    ),
    ;

    /** The built-in lossless (FLAC) sources. NoteBurner is deliberately not one. */
    val isLossless: Boolean get() = this == TIDAL || this == QOBUZ || this == MONOCHROME

    /** Rows shown/dragged in the lossless order: the FLAC trio plus NoteBurner AAC256. */
    val isInLosslessOrder: Boolean get() = isLossless || this == NOTEBURNER

    /** The broker-backed pair, which verify through the one-time captcha. Monochrome does not. */
    val isBrokerLossless: Boolean get() = this == TIDAL || this == QOBUZ

    /** Whether this is a source the user configured, rather than one that ships. */
    val isUserAdded: Boolean get() = rank == USER_ADDED

    companion object {
        /**
         * The shared rank of every source the user added. Their order among
         * themselves is the stored list order, which is what a drag rewrites.
         */
        const val USER_ADDED = 0
    }
}
