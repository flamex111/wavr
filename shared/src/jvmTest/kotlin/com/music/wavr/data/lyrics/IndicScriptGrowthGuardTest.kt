package com.music.wavr.data.lyrics

import kotlin.test.Test
import kotlin.test.assertTrue

class IndicScriptGrowthGuardTest {

    @Test
    fun devanagariWordsDoNotSplitForLetterGrowth() {
        val word = LyricWord(
            startMs = 0L,
            endMs = 2_400L,
            text = "प्यार",
        )
        val line = LyricLine(
            timeMs = 0L,
            text = word.text,
            words = listOf(word),
            sungUntilMs = 2_400L,
        )
        assertTrue(line.growingWords.isEmpty(), "Devanagari word must not swell letter-by-letter")
    }
}
