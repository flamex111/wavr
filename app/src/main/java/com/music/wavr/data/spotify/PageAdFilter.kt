package com.music.wavr.data.spotify

/**
 * Filters requests made by the hidden Spotify play-count Web Player page.
 * The rule list lives in `assets/playcount/page-filter.txt`.
 *
 * - Interface rules are always declined (the page is never rendered).
 * - Tracker rules are declined while "Leave out advertisements" is on.
 * - Ad-server rules are declined with the same setting, and only while no ad
 *   is queued or playing (plus [AD_WINDOW_MS] afterwards) so an already
 *   scheduled ad never stalls waiting on a refused request.
 * - If an ad holds the page longer than [STALL_MS], [passThrough] enables
 *   for the rest of the page's lifetime so play counting never deadlocks.
 *
 * Adapted from Spotishit (obeliskbots/spotishit, AGPL-3.0) and Revera's
 * `bridge/AdBlock.kt` (caruno-git/Revera, GPL-3.0). Thread-safe.
 */
class PageAdFilter(private val rules: Rules) {
    data class Rule(val host: String, val path: String?) {
        fun matches(urlHost: String, urlPath: String): Boolean =
            (urlHost == host || urlHost.endsWith(".$host")) && (path == null || urlPath.startsWith(path))
    }

    class Rules(val interfaceParts: List<Rule>, val trackers: List<Rule>, val adServers: List<Rule>)

    enum class Kind { NONE, INTERFACE, TRACKER, AD_SERVER }

    @Volatile private var adsQueued = false
    @Volatile private var adPlayingSince = 0L
    @Volatile private var adWindowUntil = 0L

    @Volatile
    var passThrough: Boolean = false
        private set

    fun noteQueue(queued: Boolean, now: Long) {
        adsQueued = queued
        if (queued) adWindowUntil = maxOf(adWindowUntil, now + AD_WINDOW_MS)
    }

    fun noteItem(playing: Boolean, now: Long): Boolean {
        if (playing) {
            if (adPlayingSince == 0L) adPlayingSince = now
            adWindowUntil = maxOf(adWindowUntil, now + AD_WINDOW_MS)
            if (!passThrough && now - adPlayingSince >= STALL_MS) {
                passThrough = true
                return true
            }
        } else if (adPlayingSince != 0L) {
            adPlayingSince = 0L
            adWindowUntil = maxOf(adWindowUntil, now + AD_WINDOW_MS)
        }
        return false
    }

    fun inAdWindow(now: Long): Boolean = adsQueued || adPlayingSince != 0L || now < adWindowUntil

    fun declines(url: String, now: Long, leaveOutAds: Boolean): Boolean = when (classify(url)) {
        Kind.INTERFACE -> true
        Kind.TRACKER -> leaveOutAds
        Kind.AD_SERVER -> leaveOutAds && !passThrough && !inAdWindow(now)
        Kind.NONE -> false
    }

    fun classify(url: String): Kind {
        val rest = url.substringAfter("://", "")
        if (rest.isEmpty()) return Kind.NONE
        val authority = rest.substringBefore('/').substringBefore('?').substringBefore('#')
        val host = authority.substringAfterLast('@').substringBefore(':').lowercase()
        val path = rest.drop(authority.length).substringBefore('?').substringBefore('#').ifEmpty { "/" }
        return when {
            rules.interfaceParts.any { it.matches(host, path) } -> Kind.INTERFACE
            rules.trackers.any { it.matches(host, path) } -> Kind.TRACKER
            rules.adServers.any { it.matches(host, path) } -> Kind.AD_SERVER
            else -> Kind.NONE
        }
    }

    companion object {
        const val AD_WINDOW_MS = 20_000L
        const val STALL_MS = 75_000L

        fun isStyle(url: String): Boolean = url.substringBefore('?').substringBefore('#').endsWith(".css")

        fun parse(text: String): Rules {
            val interfaceParts = ArrayList<Rule>()
            val trackers = ArrayList<Rule>()
            val adServers = ArrayList<Rule>()
            var into: MutableList<Rule>? = null
            for (raw in text.lineSequence()) {
                val line = raw.substringBefore('#').trim()
                if (line.isEmpty()) continue
                if (line.startsWith('[') && line.endsWith(']')) {
                    into = when (line) {
                        "[interface]" -> interfaceParts
                        "[trackers]" -> trackers
                        "[ad-servers]" -> adServers
                        else -> null
                    }
                    continue
                }
                val slash = line.indexOf('/')
                val rule = if (slash < 0) Rule(line.lowercase(), null) else Rule(line.substring(0, slash).lowercase(), line.substring(slash))
                into?.add(rule)
            }
            return Rules(interfaceParts, trackers, adServers)
        }
    }
}
