package com.music.wavr

import com.music.wavr.data.AppUpdateChecker
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpdateAssetSelectionTest {

    private val release = Json.parseToJsonElement(
        """
        {"assets":[
          {"name":"Wavr-v1.9.1.apk","browser_download_url":"https://x/universal","state":"uploaded","digest":"sha256:${"a".repeat(64)}","size":100},
          {"name":"Wavr-v1.9.1_arm64-v8a.apk","browser_download_url":"https://x/arm64","state":"uploaded","digest":"sha256:${"b".repeat(64)}","size":70},
          {"name":"Wavr-v1.9.1_armeabi-v7a.apk","browser_download_url":"https://x/arm","state":"uploaded","digest":"sha256:${"c".repeat(64)}","size":60},
          {"name":"WavrTV-v1.9.1.apk","browser_download_url":"https://x/tv","state":"uploaded","digest":"sha256:${"d".repeat(64)}","size":90}
        ]}
        """.trimIndent(),
    ).jsonObject

    @Test
    fun `the device ABI split wins over the universal APK`() {
        val asset = AppUpdateChecker.selectUpdateApk(release, listOf("arm64-v8a", "armeabi-v7a"), "Wavr-")
        assertEquals("Wavr-v1.9.1_arm64-v8a.apk", asset?.name)
        assertEquals("https://x/arm64", asset?.url)
        assertEquals("b".repeat(64), asset?.sha256)
        assertEquals(70L, asset?.size)
    }

    @Test
    fun `the real release naming with short ABI is selected`() {
        val real = Json.parseToJsonElement(
            """
            {"assets":[
              {"name":"wavr-mobile-v1.12.10.apk","browser_download_url":"https://x/universal","state":"uploaded","size":109},
              {"name":"wavr-mobile-v1.12.10-arm64.apk","browser_download_url":"https://x/arm64","state":"uploaded","size":68},
              {"name":"wavr-tv-v1.12.10.apk","browser_download_url":"https://x/tv","state":"uploaded","size":90}
            ]}
            """.trimIndent(),
        ).jsonObject
        val asset = AppUpdateChecker.selectUpdateApk(real, listOf("arm64-v8a", "armeabi-v7a"), "wavr-mobile-")
        assertEquals("wavr-mobile-v1.12.10-arm64.apk", asset?.name)
        // No matching ABI: universal, never the arm64 split.
        val fallback = AppUpdateChecker.selectUpdateApk(real, listOf("x86_64"), "wavr-mobile-")
        assertEquals("wavr-mobile-v1.12.10.apk", fallback?.name)
    }

    @Test
    fun `the universal APK is the fallback when no ABI matches`() {
        val asset = AppUpdateChecker.selectUpdateApk(release, listOf("x86_64"), "Wavr-")
        assertEquals("Wavr-v1.9.1.apk", asset?.name)
    }

    @Test
    fun `the TV APK is never selected by the phone prefix`() {
        val asset = AppUpdateChecker.selectUpdateApk(release, listOf("arm64-v8a"), "Wavr-")
        assertEquals("Wavr-v1.9.1_arm64-v8a.apk", asset?.name)
        assertNull(AppUpdateChecker.selectUpdateApk(release, emptyList(), "NoSuchPrefix-"))
    }

    @Test
    fun `a different or unreadable package is refused, never thrown`() {
        assertEquals(true, AppUpdateChecker.isExpectedPackage("com.music.wavr", "com.music.wavr"))
        // A dev build offered the release APK.
        assertEquals(false, AppUpdateChecker.isExpectedPackage("com.music.wavr", "com.dev.wavr"))
        assertEquals(false, AppUpdateChecker.isExpectedPackage(null, "com.music.wavr"))
    }
}
