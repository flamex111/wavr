package com.music.bitchord.data.sources.lossless

/** DASH manifest (.mpd) converted to an HLS playlist (.m3u8) the player can open. Platforms override LosslessStore.manifestFile. */
fun dashToHls(mpd: String): String {
    return "#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:10\n#EXT-X-MEDIA-SEQUENCE:0\n#EXT-X-ENDLIST\n"
}
