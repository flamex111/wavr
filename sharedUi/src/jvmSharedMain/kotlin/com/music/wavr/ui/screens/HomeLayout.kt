package com.music.wavr.ui.screens

import com.music.wavr.data.model.HomeShelf
import com.music.wavr.data.model.LibraryPage
import com.music.wavr.data.model.ShelfItem
import com.music.wavr.data.model.ShelfLayout
import com.music.wavr.data.model.Song

internal data class HomeTrack(val item: ShelfItem, val source: String)
internal data class HomeLayout(val quick: List<HomeTrack>, val shelves: List<HomeShelf>)

/** Pure presentation pass. Never request a second catalogue or invent recommendations. */
internal fun homeLayout(feed: List<HomeShelf>, library: LibraryPage?): HomeLayout {
    val seen = hashSetOf<String>()
    val songs = mutableListOf<HomeShelf>()
    val collections = mutableListOf<HomeShelf>()
    fun Song.card() = ShelfItem(title, artist, thumbnailUrl, videoId, null,
        artistId = artistId, durationText = durationText, spotifyId = spotifyId)
    val sources = feed + listOf(
        HomeShelf("On repeat", library?.librarySongs.orEmpty().map { it.card() }),
        HomeShelf("From your likes", library?.likedSongs.orEmpty().map { it.card() }),
    )
    for (shelf in sources) {
        val (audio, other) = shelf.items.partition { !it.videoId.isNullOrBlank() && !it.isVideo && it.browseId == null }
        val unique = audio.filter { seen.add(it.spotifyId ?: it.videoId.orEmpty()) }
        if (unique.isNotEmpty()) songs += shelf.copy(items = unique, layout = ShelfLayout.LIST)
        if (other.isNotEmpty()) collections += shelf.copy(items = other)
    }
    // Interleave sources so a short play history never monopolises the first screen.
    val positions = IntArray(songs.size)
    val quick = mutableListOf<HomeTrack>()
    while (quick.size < 6) {
        val before = quick.size
        for ((index, shelf) in songs.withIndex()) {
            val item = shelf.items.getOrNull(positions[index]) ?: continue
            quick += HomeTrack(item, shelf.title)
            positions[index]++
            if (quick.size == 6) break
        }
        if (before == quick.size) break
    }
    val rows = songs.mapIndexedNotNull { index, shelf ->
        val rest = shelf.items.drop(positions[index])
        if (rest.isEmpty()) null else shelf.copy(items = rest)
    }
    val result = buildList {
        for (i in 0 until maxOf(rows.size, collections.size)) {
            rows.getOrNull(i)?.let { add(it) }
            collections.getOrNull(i)?.let { add(it) }
        }
    }
    return HomeLayout(quick, result)
}
