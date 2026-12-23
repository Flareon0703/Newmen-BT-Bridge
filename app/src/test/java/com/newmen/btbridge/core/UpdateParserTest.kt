package com.newmen.btbridge.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateParserTest {

    private val releaseJson = """
        {
          "url": "https://api.github.com/repos/Flareon0703/Newmen-BT-Bridge/releases/1",
          "html_url": "https://github.com/Flareon0703/Newmen-BT-Bridge/releases/tag/v1.0.1",
          "tag_name": "v1.0.1",
          "name": "Newmen BT Bridge v1.0.1",
          "body": "Bug fixes.\n\n- Win key and Alt+Tab forwarding\n- Auto updates",
          "assets": [
            {
              "name": "NewmenBTBridge-v1.0.1.apk",
              "browser_download_url": "https://github.com/Flareon0703/Newmen-BT-Bridge/releases/download/v1.0.1/NewmenBTBridge-v1.0.1.apk"
            },
            {
              "name": "SHA256SUMS.txt",
              "browser_download_url": "https://github.com/Flareon0703/Newmen-BT-Bridge/releases/download/v1.0.1/SHA256SUMS.txt"
            }
          ]
        }
    """.trimIndent()

    @Test
    fun parsesTagUrlNotesAndApkAsset() {
        val release = UpdateParser.parse(releaseJson)
        assertNotNull(release)
        release!!
        assertEquals("1.0.1", release.versionName)
        assertEquals("v1.0.1", release.tagName)
        assertEquals("https://github.com/Flareon0703/Newmen-BT-Bridge/releases/tag/v1.0.1", release.htmlUrl)
        assertEquals(
            "https://github.com/Flareon0703/Newmen-BT-Bridge/releases/download/v1.0.1/NewmenBTBridge-v1.0.1.apk",
            release.apkUrl
        )
        assertTrue(release.notes.contains("Alt+Tab forwarding"))
        assertTrue(release.notes.contains("\n"))
    }

    @Test
    fun releaseWithoutApkAssetStillParses() {
        val json = """{"tag_name":"v2.0.0","html_url":"https://example.test/r","assets":[{"browser_download_url":"https://example.test/file.txt"}]}"""
        val release = UpdateParser.parse(json)!!
        assertEquals("2.0.0", release.versionName)
        assertNull(release.apkUrl)
    }

    @Test
    fun missingTagReturnsNull() {
        assertNull(UpdateParser.parse("""{"message":"Not Found"}"""))
        assertNull(UpdateParser.parse("""{"tag_name":""}"""))
        assertNull(UpdateParser.parse(""))
    }

    @Test
    fun comparesVersionsNumerically() {
        assertTrue(UpdateParser.isNewer("1.0.0", "1.0.1"))
        assertTrue(UpdateParser.isNewer("1.0.9", "1.0.10"))
        assertTrue(UpdateParser.isNewer("1.9.0", "2.0.0"))
        assertTrue(UpdateParser.isNewer("1.0.0", "v1.0.1"))
        assertFalse(UpdateParser.isNewer("1.0.1", "1.0.1"))
        assertFalse(UpdateParser.isNewer("1.0.1", "1.0.0"))
        assertFalse(UpdateParser.isNewer("2.0.0", "1.9.9"))
        assertEquals(0, UpdateParser.compareVersions("v1.0.0", "1.0"))
        assertEquals("1.2.3", UpdateParser.normalizeVersion(" v1.2.3 "))
    }
}
