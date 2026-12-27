package com.music.wavr.ui.player

/**
 * Lightweight offline word-to-icon lookup for Visual lyric styles.
 * Covers common English and Hindi/Hinglish lyrical words with zero network calls.
 */
internal object WordIcons {
    private val map: Map<String, String> = mapOf(
        "love" to "❤️", "heart" to "💗", "hearts" to "💗", "kiss" to "💋",
        "baby" to "🫶", "darling" to "🤍", "pyaar" to "❤️", "pyar" to "❤️",
        "ishq" to "❤️", "mohabbat" to "❤️", "dil" to "💗", "jaan" to "❤️",
        "yaad" to "💭", "yaadein" to "💭", "cry" to "💧", "tears" to "💧",
        "aansu" to "💧", "smile" to "✨", "muskaan" to "✨", "feel" to "💫",
        "soul" to "✨", "night" to "🌙", "nights" to "🌙", "moon" to "🌙",
        "raat" to "🌙", "chaand" to "🌙", "chand" to "🌙", "star" to "⭐",
        "stars" to "✨", "taara" to "⭐", "sitara" to "⭐", "sitare" to "✨",
        "sky" to "🌌", "aasmaan" to "🌌", "cloud" to "☁️", "clouds" to "☁️",
        "baadal" to "☁️", "sun" to "☀️", "suraj" to "☀️", "dhoop" to "☀️",
        "morning" to "🌅", "subah" to "🌅", "rain" to "🌧️", "baarish" to "🌧️",
        "barish" to "🌧️", "storm" to "⚡", "fire" to "🔥", "flame" to "🔥",
        "burn" to "🔥", "aag" to "🔥", "ocean" to "🌊", "sea" to "🌊",
        "wave" to "🌊", "waves" to "🌊", "water" to "💧", "paani" to "💧",
        "wind" to "🌬️", "hawa" to "🌬️", "rose" to "🌹", "flower" to "🌹",
        "gulab" to "🌹", "phool" to "🌹", "music" to "🎵", "song" to "🎶",
        "sing" to "🎤", "gaana" to "🎶", "sangeet" to "🎵", "dance" to "💃",
        "naach" to "✨", "fly" to "🕊️", "wings" to "🪽", "dream" to "💭",
        "dreams" to "💭", "sapna" to "💭", "khwaab" to "💭", "time" to "⏳",
        "wait" to "⏳", "minute" to "⏱️", "forever" to "♾️", "waqt" to "⏳",
        "samay" to "⏳", "life" to "🌱", "zindagi" to "🌱", "world" to "🌍",
        "duniya" to "🌍", "home" to "🏠", "ghar" to "🏠", "city" to "🌆",
        "shehar" to "🌆", "money" to "💸", "gold" to "✨", "crown" to "👑",
        "diamond" to "💎", "eye" to "👁️", "eyes" to "👁️", "aankh" to "👁️",
        "nazar" to "👁️", "light" to "💡", "lights" to "💡", "roshni" to "✨",
        "dark" to "🖤", "andhera" to "🌑", "magic" to "✨", "jaadu" to "✨",
        // Devanagari direct matches
        "प्यार" to "❤️", "दिल" to "💗", "रात" to "🌙", "चाँद" to "🌙", "चांद" to "🌙",
        "तारे" to "✨", "सितारे" to "✨", "आग" to "🔥", "बारिश" to "🌧️", "सूरज" to "☀️",
        "हवा" to "🌬️", "फूल" to "🌹", "गुलाब" to "🌹", "सपना" to "💭", "सपने" to "💭",
        "ख्वाब" to "💭", "वक्त" to "⏳", "समय" to "⏳", "ज़िंदगी" to "🌱", "रोशनी" to "✨",
        "आँखें" to "👁️", "नज़र" to "👁️", "आसमान" to "🌌", "गाना" to "🎶", "संगीत" to "🎵",
    )

    fun forWord(raw: String): String? {
        val cleaned = raw.trim().trim { !it.isLetter() && Character.getType(it) != Character.NON_SPACING_MARK.toInt() }.lowercase()
        if (cleaned.isEmpty()) return null
        return map[cleaned]
    }

    fun forLine(text: String): String {
        for (part in text.trim().split(Regex("\\s+"))) {
            val found = forWord(part)
            if (found != null) return found
        }
        return "🎵"
    }
}
