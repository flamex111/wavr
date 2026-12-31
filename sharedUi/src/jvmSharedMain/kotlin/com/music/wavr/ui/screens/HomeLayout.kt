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
    val seenCollections = hashSetOf<String>()
    val allRows = feed + library?.shelves.orEmpty()
    val (historyRows, otherRows) = allRows.partition {
        it.title.trim().equals("Recently played", true) || it.title.trim().equals("Recents", true)
    }
    val sources = listOf(HomeShelf("Recently played", historyRows.flatMap { it.items })) + otherRows + listOf(
        HomeShelf("On repeat", library?.librarySongs.orEmpty().map { it.card() }),
        HomeShelf("From your likes", library?.likedSongs.orEmpty().map { it.card() }),
    )
    for (shelf in sources) {
        val (audio, other) = shelf.items.partition { !it.videoId.isNullOrBlank() && !it.isVideo && it.browseId == null }
        val unique = audio.filter { seen.add(it.spotifyId ?: it.videoId.orEmpty()) }
        if (unique.isNotEmpty()) songs += shelf.copy(items = unique, layout = ShelfLayout.LIST)
        val distinct = other.filter { it.browseId == null || seenCollections.add(it.browseId.orEmpty()) }
        if (distinct.isNotEmpty()) collections += shelf.copy(items = distinct)
    }
    // Interleave sources so a short play history never monopolises the first screen.
    val positions = IntArray(songs.size)
    val quick = mutableListOf<HomeTrack>()
    val history = songs.indexOfFirst { it.title.equals("Recently played", true) }
    if (history >= 0) {
        val shelf = songs[history]
        shelf.items.take(16).forEach { quick += HomeTrack(it, shelf.title) }
        positions[history] = shelf.items.size
    }
    while (history < 0 && quick.size < 6) {
        val before = quick.size
        for ((index, shelf) in songs.withIndex()) {
            val item = shelf.items.getOrNull(positions[index]) ?: continue
            quick += HomeTrack(item, shelf.title)
            positions[index]++
            if (quick.size == 6) break
        }
        if (before == quick.size) break
    }
    // Keep actual radio playlists together even if a personalized row came first.
    val radio = collections.indexOfFirst { it.title.equals("Radio", true) }
    if (radio >= 0 && collections[radio].items.size == 1) {
        val extra = collections.filterIndexed { i, _ -> i != radio }.flatMap { it.items }
            .filter { it.title.contains("Radio", true) && it.browseId?.startsWith("spotify:playlist:") == true }
            .take(5)
        if (extra.isNotEmpty()) {
            collections[radio] = collections[radio].copy(items = collections[radio].items + extra)
            for (i in collections.indices) if (i != radio) {
                collections[i] = collections[i].copy(items = collections[i].items - extra.toSet())
            }
            collections.removeAll { it.items.isEmpty() }
        }
    }
    val rows = songs.mapIndexedNotNull { index, shelf ->
        val rest = shelf.items.drop(positions[index])
        if (rest.isEmpty()) null else shelf.copy(items = rest)
    }
    // Consolidate isolated album cards without mixing unrelated types.
    val singles = collections.filter { it.items.singleOrNull()?.browseId?.startsWith("spotify:album:") == true }
    if (singles.isNotEmpty()) {
        collections.removeAll(singles.toSet())
        val target = collections.indexOfFirst { row -> row.items.all { it.browseId?.startsWith("spotify:album:") == true } }
        val extra = singles.flatMap { it.items }
        if (target >= 0) {
            val albums = collections[target]
            collections[target] = HomeShelf("Albums & singles", albums.items + extra)
        } else if (extra.size > 1 || (collections.isEmpty() && rows.isEmpty() && quick.isEmpty())) {
            collections += HomeShelf("Albums & singles", extra)
        }
    }
    val result = buildList {
        for (i in 0 until maxOf(rows.size, collections.size)) {
            rows.getOrNull(i)?.let { add(it) }
            collections.getOrNull(i)?.let { add(it) }
        }
    }
    // Split long track rows vertically as well. Nothing gets buried 30 swipes away.
    val pages = result.map { shelf ->
        if (shelf.layout != ShelfLayout.LIST || shelf.items.size <= 16) listOf(shelf)
        else shelf.items.chunked(16).mapIndexed { i, items ->
            if (i == 0) shelf.copy(items = items) else shelf.copy(
                title = "${shelf.title} · ${i + 1}", items = items)
        }
    }
    return HomeLayout(quick, buildList {
        repeat(pages.maxOfOrNull { it.size } ?: 0) { index ->
            pages.forEach { it.getOrNull(index)?.let(::add) }
        }
    })
}
