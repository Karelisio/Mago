package com.karelisio.mago.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpdateCheckerTest {
    private fun release(tag: String?, assetName: String = "app-release.apk", body: String? = "## Notes") = """
        {
          "tag_name": ${tag?.let { "\"$it\"" } ?: "null"},
          "body": ${body?.let { "\"$it\"" } ?: "null"},
          "draft": false,
          "assets": [
            {"name": "notes.txt", "browser_download_url": "https://example.com/notes.txt", "size": 10},
            {"name": "$assetName", "browser_download_url": "https://example.com/$assetName", "size": 12345678}
          ]
        }
    """.trimIndent()

    @Test
    fun newerReleaseWithApk() {
        assertEquals(
            UpdateInfo("v1.1.0", "## Notes", "https://example.com/app-release.apk", 12345678),
            parseLatestRelease(release("v1.1.0"), "1.0.0")
        )
    }

    @Test
    fun missingBodyBecomesEmptyChangelog() {
        assertEquals("", parseLatestRelease(release("v1.1.0", body = null), "1.0.0")?.changelog)
    }

    @Test
    fun sameOrOlderOrNoApkIsNull() {
        assertNull(parseLatestRelease(release("v1.0.0"), "1.0.0"))
        assertNull(parseLatestRelease(release("v0.9.0"), "1.0.0"))
        assertNull(parseLatestRelease(release("v1.1.0", assetName = "app-debug.apk"), "1.0.0"))
        assertNull(parseLatestRelease(release(null), "1.0.0"))
    }
}
