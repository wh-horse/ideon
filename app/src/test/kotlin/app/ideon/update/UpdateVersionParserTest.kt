package app.ideon.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateVersionParserTest {

    @Test
    fun `parseUpdateSource handles owner-repo, github url, and https json manifest`() {
        val shortRepo = UpdateVersionParser.parseUpdateSource("whitehorse/ideon")
        assertTrue(shortRepo is UpdateSource.GitHubRepo)
        assertEquals("https://api.github.com/repos/whitehorse/ideon/releases/latest", shortRepo?.apiUrl)

        val fullUrl = UpdateVersionParser.parseUpdateSource("https://github.com/whitehorse/ideon.git/")
        assertTrue(fullUrl is UpdateSource.GitHubRepo)
        assertEquals("whitehorse/ideon", fullUrl?.displayValue)

        val manifestUrl = UpdateVersionParser.parseUpdateSource("https://example.com/ideon/version.json")
        assertTrue(manifestUrl is UpdateSource.DirectManifestUrl)
        assertEquals("https://example.com/ideon/version.json", manifestUrl?.apiUrl)

        assertNull(UpdateVersionParser.parseUpdateSource("http://insecure.example.com/version.json"))
        assertNull(UpdateVersionParser.parseUpdateSource("   "))
    }

    @Test
    fun `isNewerVersion compares semver and explicit versionCode accurately`() {
        assertTrue(
            UpdateVersionParser.isNewerVersion(
                remoteVersionName = "v0.2.1",
                remoteVersionCode = null,
                currentVersionName = "0.2.0",
                currentVersionCode = 2,
            ),
        )
        assertFalse(
            UpdateVersionParser.isNewerVersion(
                remoteVersionName = "v0.2.0",
                remoteVersionCode = null,
                currentVersionName = "0.2.0-debug",
                currentVersionCode = 2,
            ),
        )
        assertTrue(
            UpdateVersionParser.isNewerVersion(
                remoteVersionName = "v0.2.0+5",
                remoteVersionCode = null,
                currentVersionName = "0.2.0",
                currentVersionCode = 2,
            ),
        )
        assertFalse(
            UpdateVersionParser.isNewerVersion(
                remoteVersionName = "v0.1.9",
                remoteVersionCode = null,
                currentVersionName = "0.2.0",
                currentVersionCode = 2,
            ),
        )
        assertTrue(
            UpdateVersionParser.isNewerVersion(
                remoteVersionName = "v0.2.0",
                remoteVersionCode = 2000,
                currentVersionName = "0.2.0",
                currentVersionCode = 2,
            ),
        )
    }

    @Test
    fun `parseResponseIfNewer extracts release apk, sha256 digest, and strips metadata comment`() {
        val source = UpdateSource.GitHubRepo("whitehorse", "ideon")
        val payload = """
            {
              "tag_name": "v0.2.1",
              "name": "Ideon v0.2.1",
              "body": "Улучшения графов\n<!-- ideon-version-code:2010 -->",
              "draft": false,
              "prerelease": false,
              "assets": [
                {
                  "name": "ideon-0.2.1-debug.apk",
                  "size": 10400000,
                  "browser_download_url": "https://github.com/whitehorse/ideon/releases/download/v0.2.1/ideon-0.2.1-debug.apk"
                },
                {
                  "name": "ideon-0.2.1.apk",
                  "size": 1450000,
                  "digest": "sha256:0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
                  "browser_download_url": "https://github.com/whitehorse/ideon/releases/download/v0.2.1/ideon-0.2.1.apk"
                }
              ]
            }
        """.trimIndent()

        val update = UpdateVersionParser.parseResponseIfNewer(
            source = source,
            responseJson = payload,
            currentVersionName = "0.2.0",
            currentVersionCode = 2,
            isCurrentDebugBuild = false,
        )
        assertNotNull(update)
        assertEquals("v0.2.1", update?.tagName)
        assertEquals("0.2.1", update?.versionName)
        assertEquals(2010, update?.versionCode)
        assertEquals("ideon-0.2.1.apk", update?.assetName)
        assertEquals("Улучшения графов", update?.changelog)
        assertEquals(
            "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
            update?.sha256,
        )
    }

    @Test
    fun `parseResponseIfNewer skips draft releases and supports custom manifest url`() {
        val ghSource = UpdateSource.GitHubRepo("whitehorse", "ideon")
        val draftJson = """
            {
              "tag_name": "v0.3.0",
              "draft": true,
              "assets": [
                {
                  "name": "ideon-0.3.0.apk",
                  "size": 1450000,
                  "browser_download_url": "https://github.com/whitehorse/ideon/releases/download/v0.3.0/ideon-0.3.0.apk"
                }
              ]
            }
        """.trimIndent()
        assertNull(
            UpdateVersionParser.parseResponseIfNewer(ghSource, draftJson, "0.2.0", 2),
        )

        val customSource = UpdateSource.DirectManifestUrl("https://cdn.example.com/ideon/version.json")
        val customJson = """
            {
              "versionCode": 2020,
              "versionName": "0.2.2",
              "apkUrl": "https://cdn.example.com/ideon/ideon-0.2.2.apk",
              "sizeBytes": 1460000,
              "changelog": "Фикс камеры"
            }
        """.trimIndent()
        val parsed = UpdateVersionParser.parseResponseIfNewer(customSource, customJson, "0.2.0", 2)
        assertNotNull(parsed)
        assertEquals("0.2.2", parsed?.versionName)
        assertEquals(2020, parsed?.versionCode)
        assertEquals("Фикс камеры", parsed?.changelog)
    }
}
