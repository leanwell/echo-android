package com.leanwell.echo.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateCheckerTest {

    @Test
    fun isNewerSemver_handlesPrefixesPrereleasesAndInvalidTags() {
        assertTrue(AppUpdateChecker.isNewerSemver("v0.2.0", "0.1.2"))
        assertTrue(AppUpdateChecker.isNewerSemver("0.1.3", "0.1.2"))
        assertTrue(AppUpdateChecker.isNewerSemver("v1.0.0", "0.9.9"))
        assertFalse(AppUpdateChecker.isNewerSemver("v0.1.2", "0.1.2"))
        assertFalse(AppUpdateChecker.isNewerSemver("v0.1.1", "0.1.2"))
        assertFalse(AppUpdateChecker.isNewerSemver("v0.1.2-beta.1", "0.1.2"))
        assertFalse(AppUpdateChecker.isNewerSemver("nightly", "0.1.2"))
    }

    @Test
    fun parseLatestReleaseJson_prefersArm64ApkAndTruncatesNotes() {
        val json = """
            {
              "tag_name": "v0.2.0",
              "name": "Echo Android 0.2.0",
              "html_url": "https://github.com/leanwell/echo-android/releases/tag/v0.2.0",
              "body": "Line 1: Interlude note fix\n\nLine 2: Update checker\nLine 3: Faster startup\nLine 4: Ignored",
              "assets": [
                {
                  "name": "Echo-v0.2.0-armeabi-v7a.apk",
                  "browser_download_url": "https://example.com/armeabi.apk"
                },
                {
                  "name": "Echo-v0.2.0-arm64-v8a.apk",
                  "browser_download_url": "https://example.com/arm64.apk"
                }
              ]
            }
        """.trimIndent()

        val state = AppUpdateChecker.parseLatestReleaseJson(json, currentVersion = "0.1.2")
        assertTrue(state is UpdateCheckState.Available)
        val avail = state as UpdateCheckState.Available
        assertEquals("0.2.0", avail.info.version)
        assertEquals("v0.2.0", avail.info.tag)
        assertEquals("https://example.com/arm64.apk", avail.info.downloadUrl)
        assertEquals(
            "Line 1: Interlude note fix · Line 2: Update checker · Line 3: Faster startup",
            avail.info.notes,
        )
    }

    @Test
    fun parseLatestReleaseJson_returnsUpToDateWhenVersionNotNewer() {
        val json = """
            {
              "tag_name": "v0.1.2",
              "html_url": "https://github.com/leanwell/echo-android/releases/tag/v0.1.2",
              "assets": []
            }
        """.trimIndent()

        val state = AppUpdateChecker.parseLatestReleaseJson(json, currentVersion = "0.1.2")
        assertEquals(UpdateCheckState.UpToDate("0.1.2"), state)
    }

    @Test
    fun selectApkDownloadUrl_fallsBackToReleasePageWhenNoApkAssets() {
        val url = AppUpdateChecker.selectApkDownloadUrl(
            assets = listOf("SHA256SUMS.txt" to "https://example.com/sha"),
            fallbackUrl = "https://github.com/leanwell/echo-android/releases/tag/v0.2.0",
        )
        assertEquals("https://github.com/leanwell/echo-android/releases/tag/v0.2.0", url)
    }
}
