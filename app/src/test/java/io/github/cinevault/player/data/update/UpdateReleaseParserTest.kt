package io.github.cinevault.player.data.update

import io.github.cinevault.player.data.model.UpdateDownloadRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateReleaseParserTest {

    @Test
    fun `parseManifestJson selects exact ABI and falls back to universal`() {
        val manifestJson = """
            {
              "schemaVersion": 1,
              "channel": "stable",
              "versionCode": 7,
              "versionName": "2.4.1",
              "tagName": "v2.4.1",
              "publishedAt": "2026-12-01T10:00:00Z",
              "minSdk": 28,
              "releaseUrl": "https://github.com/acme/Lumo/releases/tag/v2.4.1",
              "changelog": "- 修复外挂字幕编码检测\n- 优化国内镜像回退速度",
              "signingCertSha256": "0e852f5d26fb3d5c03a4c52edd257b08c7f01cb98b9f62cbeed7f5e7bac00941",
              "recalledVersionCodes": [5],
              "mirrorPrefixes": ["https://mirror-a.example.com"],
              "assets": [
                {
                  "abi": "arm64-v8a",
                  "fileName": "Lumo-v2.4.1-arm64-v8a.apk",
                  "sizeBytes": 42000000,
                  "sha256": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                  "downloadUrl": "https://github.com/acme/Lumo/releases/download/v2.4.1/Lumo-v2.4.1-arm64-v8a.apk"
                },
                {
                  "abi": "universal",
                  "fileName": "Lumo-v2.4.1-universal.apk",
                  "sizeBytes": 115000000,
                  "sha256": "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
                  "downloadUrl": "https://github.com/acme/Lumo/releases/download/v2.4.1/Lumo-v2.4.1-universal.apk"
                }
              ]
            }
        """.trimIndent()

        val arm64 = UpdateReleaseParser.parseManifestJson(
            rawJson = manifestJson,
            supportedAbis = listOf("arm64-v8a", "armeabi-v7a"),
            currentVersionCode = 5,
            metadataSource = "jsDelivr Fastly CDN"
        )
        assertNotNull(arm64)
        assertEquals("Lumo-v2.4.1-arm64-v8a.apk", arm64!!.selectedAsset.fileName)
        assertEquals("arm64-v8a", arm64.selectedAsset.abi)
        assertTrue(arm64.isCurrentVersionRecalled)
        assertEquals(listOf("https://mirror-a.example.com/"), arm64.mirrorPrefixes)

        val fallbackUniversal = UpdateReleaseParser.parseManifestJson(
            rawJson = manifestJson,
            supportedAbis = listOf("x86"),
            currentVersionCode = 6,
            metadataSource = "GitHub Pages"
        )
        assertNotNull(fallbackUniversal)
        assertEquals("Lumo-v2.4.1-universal.apk", fallbackUniversal!!.selectedAsset.fileName)
        assertFalse(fallbackUniversal.isCurrentVersionRecalled)
    }

    @Test
    fun `parseGitHubReleaseJson extracts versionCode cert and per-asset sha256 while skipping prerelease`() {
        val stableJson = """
            {
              "tag_name": "v2.5.0",
              "name": "Lumo v2.5.0",
              "draft": false,
              "prerelease": false,
              "published_at": "2026-12-10T08:00:00Z",
              "html_url": "https://github.com/acme/Lumo/releases/tag/v2.5.0",
              "body": "<!-- lumo:versionCode=8 -->\n<!-- lumo:signingCertSha256=0e852f5d26fb3d5c03a4c52edd257b08c7f01cb98b9f62cbeed7f5e7bac00941 -->\n## 更新内容\n- 新增 SMB 断线重连\n\n### SHA-256 校验值\n```text\n1111111111111111111111111111111111111111111111111111111111111111  Lumo-v2.5.0-arm64-v8a.apk\n2222222222222222222222222222222222222222222222222222222222222222  Lumo-v2.5.0-universal.apk\n```",
              "assets": [
                {
                  "name": "SHA256SUMS.txt",
                  "size": 256,
                  "browser_download_url": "https://github.com/acme/Lumo/releases/download/v2.5.0/SHA256SUMS.txt"
                },
                {
                  "name": "Lumo-v2.5.0-arm64-v8a.apk",
                  "size": 41000000,
                  "browser_download_url": "https://github.com/acme/Lumo/releases/download/v2.5.0/Lumo-v2.5.0-arm64-v8a.apk"
                }
              ]
            }
        """.trimIndent()

        val parsed = UpdateReleaseParser.parseGitHubReleaseJson(stableJson, listOf("arm64-v8a"))
        assertNotNull(parsed)
        assertEquals(8, parsed!!.versionCode)
        assertEquals("2.5.0", parsed.versionName)
        assertEquals(
            "1111111111111111111111111111111111111111111111111111111111111111",
            parsed.selectedAsset.sha256
        )
        assertEquals(
            "0e852f5d26fb3d5c03a4c52edd257b08c7f01cb98b9f62cbeed7f5e7bac00941",
            parsed.signingCertSha256
        )
        assertFalse(parsed.changelog.contains("lumo:versionCode"))

        val preReleaseJson = stableJson.replace("\"prerelease\": false", "\"prerelease\": true")
        assertNull(UpdateReleaseParser.parseGitHubReleaseJson(preReleaseJson, listOf("arm64-v8a")))
    }

    @Test
    fun `isUpdateAvailable compares versionCode first and SemVer fallback cleanly`() {
        val sampleAsset = UpdateApkAsset(abi = "arm64-v8a", fileName = "a.apk", downloadUrl = "https://x/a.apk")
        val remoteNewerCode = ResolvedUpdateRelease(
            versionCode = 7, versionName = "2.4.1", tagName = "v2.4.1", publishedAt = "",
            releaseUrl = "", changelog = "", signingCertSha256 = "", isCurrentVersionRecalled = false,
            selectedAsset = sampleAsset, mirrorPrefixes = emptyList(), metadataSource = "test"
        )
        assertTrue(UpdateReleaseParser.isUpdateAvailable(remoteNewerCode, 6, "2.4.0"))
        assertFalse(UpdateReleaseParser.isUpdateAvailable(remoteNewerCode, 7, "2.4.1"))
        assertFalse(UpdateReleaseParser.isUpdateAvailable(remoteNewerCode, 8, "2.5.0"))

        val remoteNoCode = remoteNewerCode.copy(versionCode = 0, versionName = "2.4.1")
        assertTrue(UpdateReleaseParser.isUpdateAvailable(remoteNoCode, 6, "2.4.0-debug"))
        assertFalse(UpdateReleaseParser.isUpdateAvailable(remoteNoCode, 6, "2.4.1"))
        assertTrue(UpdateReleaseParser.compareSemVer("2.4.0", "2.4.0-rc.1") > 0)
    }

    @Test
    fun `buildCandidateDownloadRoutes respects AUTO DIRECT and CUSTOM modes with direct fallback`() {
        val direct = "https://github.com/acme/Lumo/releases/download/v2.4.0/Lumo-v2.4.0-arm64-v8a.apk"

        val autoRoutes = UpdateReleaseParser.buildCandidateDownloadRoutes(
            directUrl = direct,
            routePreference = UpdateDownloadRoute.AUTO,
            customMirrorPrefix = "",
            manifestMirrorPrefixes = listOf("https://custom-cdn.example.com")
        )
        assertTrue(autoRoutes.first().url.startsWith("https://custom-cdn.example.com/https://github.com/"))
        assertTrue(autoRoutes.last().isDirect)
        assertEquals(direct, autoRoutes.last().url)

        val directRoutes = UpdateReleaseParser.buildCandidateDownloadRoutes(
            directUrl = direct,
            routePreference = UpdateDownloadRoute.DIRECT,
            customMirrorPrefix = "https://ignored.example.com",
            manifestMirrorPrefixes = listOf("https://ignored2.example.com")
        )
        assertEquals(1, directRoutes.size)
        assertEquals(direct, directRoutes.single().url)

        val customRoutes = UpdateReleaseParser.buildCandidateDownloadRoutes(
            directUrl = direct,
            routePreference = UpdateDownloadRoute.CUSTOM,
            customMirrorPrefix = "my-proxy.workers.dev",
            manifestMirrorPrefixes = emptyList()
        )
        assertEquals(2, customRoutes.size)
        assertEquals("https://my-proxy.workers.dev/$direct", customRoutes[0].url)
        assertEquals(direct, customRoutes[1].url)
    }

    @Test
    fun `buildCandidateMetadataUrls prioritizes zero-rate-limit CDNs before GitHub API`() {
        val urls = UpdateReleaseParser.buildCandidateMetadataUrls("acme/Lumo")
        assertEquals(4, urls.size)
        assertEquals("https://fastly.jsdelivr.net/gh/acme/Lumo@gh-pages/update.json", urls[0].second)
        assertEquals("https://cdn.jsdelivr.net/gh/acme/Lumo@gh-pages/update.json", urls[1].second)
        assertEquals("https://acme.github.io/Lumo/update.json", urls[2].second)
        assertEquals("https://api.github.com/repos/acme/Lumo/releases/latest", urls[3].second)
    }
}
