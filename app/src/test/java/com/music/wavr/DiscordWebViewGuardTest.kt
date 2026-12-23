package com.music.wavr

import com.music.wavr.auth.isAllowedDiscordWebUrl
import com.music.wavr.auth.isDiscordTokenShape
import com.music.wavr.auth.normalizeDiscordToken
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscordWebViewGuardTest {

    @Test
    fun `only Discord hosts may navigate`() {
        assertTrue(isAllowedDiscordWebUrl("https://discord.com/login"))
        assertTrue(isAllowedDiscordWebUrl("https://canary.discord.com/channels/@me"))
        assertFalse(isAllowedDiscordWebUrl("https://discord.com.evil.example/"))
        assertFalse(isAllowedDiscordWebUrl("javascript:alert(1)"))
        assertFalse(isAllowedDiscordWebUrl(null))
    }

    @Test
    fun `arbitrary alert text is not a Discord token`() {
        assertFalse(isDiscordTokenShape("hello"))
        assertFalse(isDiscordTokenShape("<html>"))
        // A real token's first two segments are base64 of digits: the account
        // id and the issue time. This one decodes to digits, so it is accepted.
        assertTrue(isDiscordTokenShape(TOKEN))
        // The old length-and-dots test passed this, which is why a token
        // chopped at both ends by the capture was sent and answered 4004.
        assertFalse(isDiscordTokenShape(TOKEN.drop(1)))
        assertFalse(isDiscordTokenShape("MTA" + "x".repeat(40) + ".Gaaa." + "y".repeat(40)))
    }

    @Test
    fun `a quoted token is unquoted, a raw one is left alone`() {
        assertEquals(TOKEN, normalizeDiscordToken("\"" + TOKEN + "\""))
        assertEquals(TOKEN, normalizeDiscordToken(TOKEN))
        assertEquals(TOKEN, normalizeDiscordToken("  " + TOKEN + "  "))
    }

    private companion object {
        /** base64url("123456789012345678") + base64url("1700000000000") + a signature. */
        const val TOKEN =
            "MTIzNDU2Nzg5MDEyMzQ1Njc4.MTcwMDAwMDAwMDAwMA." + "yQ9uWc3xKp7Rb2Fv8Lm4Tn6Hs1Jd5Ga0Ze"
    }
}
