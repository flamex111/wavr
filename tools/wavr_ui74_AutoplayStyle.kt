package com.music.bitchord.playback

import android.content.Context
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Which kind of songs AutoPlay / radio keeps adding. "Similar" is the stock behaviour
 * (YouTube Music's radio for the current song); the rest reshape that list or replace it
 * with a search for the chosen mood or genre.
 */
object AutoplayStyle {
    enum class Style(val label: String, val hint: String, val query: String? = null) {
        SIMILAR("Similar to current", "Songs like what is playing (default)"),
        SAME_ARTIST("Same artist", "More from the artist you are hearing"),
        DISCOVER("Discover", "New artists you have not queued yet"),
        CHILL("Chill", "Calm, easy listening", "chill songs"),
        ENERGY("Energetic", "Workout and high energy", "high energy workout songs"),
        ROMANTIC("Romantic", "Love songs", "romantic love songs"),
        SAD("Sad", "Slow and emotional", "sad emotional songs"),
        PARTY("Party", "Dance and party hits", "party dance hits"),
        FOCUS("Focus", "Instrumental, for work or study", "focus instrumental music"),
        POP("Pop", "Pop hits", "pop hits"),
        HIPHOP("Hip-hop", "Hip-hop and rap", "hip hop rap hits"),
        ROCK("Rock", "Rock classics and new", "rock hits"),
        LOFI("Lo-fi", "Lo-fi beats", "lofi chill beats"),
        BOLLYWOOD("Bollywood", "Hindi film songs", "bollywood hit songs"),
        INDIE("Indie", "Indie and alternative", "indie alternative songs"),
    }

    private val _style = MutableStateFlow(Style.SIMILAR)
    val style: StateFlow<Style> = _style

    private var appContext: Context? = null

    fun attach(context: Context) {
        if (appContext != null) return
        appContext = context.applicationContext
        val name = appContext!!.getSharedPreferences("wavr_fx", Context.MODE_PRIVATE).getString("autoplay_style", null)
        _style.value = runCatching { Style.valueOf(name ?: "SIMILAR") }.getOrDefault(Style.SIMILAR)
    }

    fun set(next: Style) {
        _style.value = next
        appContext?.getSharedPreferences("wavr_fx", Context.MODE_PRIVATE)
            ?.edit()?.putString("autoplay_style", next.name)?.apply()
    }

    /** Applies the chosen style to the station's own [radio] list for [seedSong]. */
    suspend fun shape(seedSong: Song, radio: List<Song>, existing: List<Song>): List<Song> {
        val picked: List<Song> = when (val s = _style.value) {
            Style.SIMILAR -> return radio
            Style.SAME_ARTIST -> {
                val artist = seedSong.artist
                searchSongs(artist).filter { it.artist.contains(artist, ignoreCase = true) }
            }
            Style.DISCOVER -> {
                val seen = (existing.map { it.artist.lowercase() } + seedSong.artist.lowercase()).toSet()
                radio.filter { it.artist.lowercase() !in seen }
            }
            else -> searchSongs(s.query ?: return radio)
        }
        return picked.shuffled().ifEmpty { radio }
    }

    private suspend fun searchSongs(query: String): List<Song> =
        YtMusicRepository.search(query, SearchFilter.SONGS)
            .getOrNull()
            ?.filterIsInstance<SearchResult.Track>()
            ?.map { it.song }
            .orEmpty()
}
