package com.music.wavr.data.spotify

import android.content.Context
import android.content.SharedPreferences
import com.music.wavr.data.model.HomeShelf
import com.music.wavr.data.model.ShelfItem
import org.json.JSONArray
import org.json.JSONObject

/**
 * The last home feed this device drew, kept across process life.
 *
 * The point is first paint. Home used to start at Loading and stay there until
 * the network answered, so a warm start with a perfectly good feed from ten
 * minutes ago looked like a broken screen. Seeding the state from here means the
 * shelves are on screen before the first request goes out, and the refresh
 * replaces them in place.
 */
object HomeFeedStore {
    private const val PREF = "wavr_home_feed"
    private const val KEY = "shelves_json"

    /** Enough for a full page of twelve shelves; the feed is bounded by that. */
    private const val MAX_ITEMS = 60

    private lateinit var prefs: SharedPreferences

    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    }

    // Never persist a credential. A changed session must miss the previous snapshot.
    internal fun scope(session: String): String =
        java.security.MessageDigest.getInstance("SHA-256").digest(session.toByteArray())
            .joinToString("") { "%02x".format(it) }

    // ListeningStats is device-wide. Keep its fallback limited to plays made
    // since this listener took over the phone.
    fun sessionStart(session: String): Long {
        if (!this::prefs.isInitialized) return Long.MAX_VALUE
        val owner = scope(session)
        if (prefs.getString("listener", null) == owner) return prefs.getLong("since", 0L)
        val now = System.currentTimeMillis()
        prefs.edit().putString("listener", owner).putLong("since", now).apply()
        return now
    }

    fun load(session: String, slot: String = ""): List<HomeShelf> {
        if (!this::prefs.isInitialized) return emptyList()
        if (prefs.getString(slot + "scope", null) != scope(session)) return emptyList()
        val raw = prefs.getString(slot + KEY, null) ?: return emptyList()
        return runCatching {
            val shelves = JSONArray(raw)
            (0 until shelves.length()).mapNotNull { i ->
                val shelf = shelves.optJSONObject(i) ?: return@mapNotNull null
                val items = shelf.optJSONArray("items") ?: JSONArray()
                val parsed = (0 until items.length()).mapNotNull { j ->
                    val item = items.optJSONObject(j) ?: return@mapNotNull null
                    ShelfItem(
                        title = item.optString("t"),
                        subtitle = item.optString("s"),
                        thumbnailUrl = item.text("th"),
                        videoId = item.text("v"),
                        browseId = item.text("b"),
                        isVideo = item.optBoolean("video", false),
                        artistId = item.text("a"),
                        durationText = item.text("d"),
                        spotifyId = item.text("sp"),
                    )
                }
                if (parsed.isEmpty()) return@mapNotNull null
                HomeShelf(
                    title = shelf.optString("t"),
                    items = parsed,
                    subtitle = shelf.optString("s"),
                )
            }
        }.getOrDefault(emptyList())
    }

    fun save(shelves: List<HomeShelf>, session: String, slot: String = "") {
        if (!this::prefs.isInitialized || shelves.isEmpty()) return
        runCatching {
            val out = JSONArray()
            shelves.forEach { shelf ->
                val items = JSONArray()
                shelf.items.take(MAX_ITEMS).forEach { item ->
                    items.put(JSONObject().apply {
                        put("t", item.title)
                        put("s", item.subtitle)
                        put("th", item.thumbnailUrl.orEmpty())
                        put("v", item.videoId.orEmpty())
                        put("b", item.browseId.orEmpty())
                        put("video", item.isVideo)
                        put("a", item.artistId.orEmpty())
                        put("d", item.durationText.orEmpty())
                        put("sp", item.spotifyId.orEmpty())
                    })
                }
                out.put(JSONObject().apply {
                    put("t", shelf.title)
                    put("s", shelf.subtitle)
                    put("items", items)
                })
            }
            prefs.edit().putString(slot + "scope", scope(session)).putString(slot + KEY, out.toString()).apply()
        }
    }

    private fun JSONObject.text(key: String): String? =
        optString(key).takeIf { it.isNotBlank() && it != "null" }
}
