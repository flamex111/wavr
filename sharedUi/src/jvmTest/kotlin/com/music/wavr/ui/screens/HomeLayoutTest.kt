package com.music.wavr.ui.screens

import com.music.wavr.data.model.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HomeLayoutTest {
    private fun track(id: Int) = ShelfItem("Track $id", "Singer", "image-$id", "p$id", null, spotifyId = "$id")
    private fun song(id: Int) = Song("m$id", "Track $id", "Singer", "image-$id", spotifyId = "$id")
    private fun HomeLayout.visible() = quick.map { it.item } + shelves.flatMap { it.items }

    @Test fun preservesEveryDistinctSongBeyondFirstScreen() {
        val recent = HomeShelf("Recent", (1..50).map(::track))
        val top = HomeShelf("Top", (45..94).map(::track))
        val library = LibraryPage((95..194).map(::song), (45..94).map(::song), emptyList())
        val layout = homeLayout(listOf(recent, top), library)
        assertEquals(6, layout.quick.size)
        assertEquals(listOf("Recent", "Top", "From your likes"), layout.quick.take(3).map { it.source })
        assertEquals(194, layout.visible().size)
        assertEquals((1..194).map { it.toString() }.toSet(), layout.visible().map { it.spotifyId }.toSet())
        assertTrue(layout.shelves.all { it.layout == ShelfLayout.LIST })
    }

    @Test fun releasesAndVideosNeverReplaceQuickTracks() {
        val album = ShelfItem("Release", "Singer", "cover", null, "album")
        val clip = track(1).copy(isVideo = true)
        val layout = homeLayout(listOf(HomeShelf("New releases", listOf(album, clip, track(2)))), null)
        assertEquals(listOf(track(2)), layout.quick.map { it.item })
        assertEquals(listOf(album, clip), layout.shelves.single().items)
    }

    @Test fun switchesAccountWithoutRetainingOldPicks() {
        val feed = listOf(HomeShelf("Chart", listOf(ShelfItem("Chart", "", "art", null, "chart"))))
        fun account(id: Int) = homeLayout(feed, LibraryPage(listOf(song(id)), emptyList(), emptyList()))
        assertEquals("1", account(1).quick.single().item.spotifyId)
        assertEquals("2", account(2).quick.single().item.spotifyId)
        assertTrue(homeLayout(feed, null).quick.isEmpty())
    }

    @Test fun handlesEmptySmallAndRepeatedFeeds() {
        assertTrue(homeLayout(emptyList(), null).visible().isEmpty())
        val feed = HomeShelf("Recents", listOf(track(1), track(1), track(2), track(3)))
        val layout = homeLayout(listOf(feed, feed), null)
        assertEquals((1..3).map(::track), layout.visible())
        assertTrue(layout.shelves.isEmpty())
    }

    @Test fun retainsCollectionsAndAvoidsLibraryDuplicates() {
        val album = ShelfItem("Release", "Artist", "a", null, "album/1")
        val artist = ShelfItem("Artist", "Artist", "b", null, "artist/1")
        val mix = ShelfItem("Mix", "", "c", null, "list/2")
        val lib = LibraryPage(emptyList(), emptyList(), listOf(HomeShelf("Library", listOf(album, artist, mix))))
        val layout = homeLayout(listOf(HomeShelf("Recent", listOf(album))), lib)
        assertEquals(listOf(album, artist, mix), layout.visible())
    }

    @Test fun limitsSidewaysScrollingWithoutDroppingSongs() {
        val items = (1..80).map(::track)
        val layout = homeLayout(listOf(HomeShelf("Tracks", items)), null)
        assertEquals(items, layout.visible())
        assertTrue(layout.shelves.size > 1 && layout.shelves.all { it.items.size <= 16 })
    }
}
