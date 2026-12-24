package com.cardpick.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class AppUpdaterTest {

    @Test
    fun parseSemanticVersion_handlesValidAndRejectsInvalid() {
        assertEquals(SemanticVersion(2, 7, 0), AppUpdateParser.parseSemanticVersion("v2.7.0"))
        assertEquals(SemanticVersion(2, 7, 0), AppUpdateParser.parseSemanticVersion("V2.7.0"))
        assertEquals(SemanticVersion(2, 7, 0), AppUpdateParser.parseSemanticVersion("2.7.0"))
        assertEquals(SemanticVersion(2, 7, 0), AppUpdateParser.parseSemanticVersion("v2.7"))
        assertEquals(SemanticVersion(2, 7, 0), AppUpdateParser.parseSemanticVersion("2.7.0+37"))
        assertEquals(SemanticVersion(2, 7, 0, "rc.1"), AppUpdateParser.parseSemanticVersion("v2.7.0-rc.1"))
        assertEquals(SemanticVersion(2, 10, 0), AppUpdateParser.parseSemanticVersion("  v2.10.0  "))

        assertNull(AppUpdateParser.parseSemanticVersion(""))
        assertNull(AppUpdateParser.parseSemanticVersion("v"))
        assertNull(AppUpdateParser.parseSemanticVersion("invalid"))
        assertNull(AppUpdateParser.parseSemanticVersion("1"))
        assertNull(AppUpdateParser.parseSemanticVersion("1.2.3.4"))
        assertNull(AppUpdateParser.parseSemanticVersion("v2.-1.0"))
    }

    @Test
    fun isNewerVersion_usesNumericSemverComparisonNotLexicographic() {
        // 2.10.0 MUST be greater than 2.7.0 (catches string comparison bug)
        assertTrue(AppUpdateParser.isNewerVersion("v2.10.0", "2.7.0"))
        assertTrue(AppUpdateParser.isNewerVersion("v2.7.0", "2.6.1"))
        assertTrue(AppUpdateParser.isNewerVersion("3.0.0", "2.99.99"))
        assertFalse(AppUpdateParser.isNewerVersion("v2.7.0", "2.7.0"))
        assertFalse(AppUpdateParser.isNewerVersion("v2.6.1", "2.7.0"))
        assertFalse(AppUpdateParser.isNewerVersion("v2.7.0", "2.10.0"))
        assertFalse(AppUpdateParser.isNewerVersion("invalid", "2.6.1"))

        // Stable > pre-release with same core version; beta.2 > beta.1
        assertTrue(AppUpdateParser.isNewerVersion("v2.7.0", "2.7.0-rc.1"))
        assertTrue(AppUpdateParser.isNewerVersion("v2.7.0-rc.1", "2.7.0-beta.2"))
        assertTrue(AppUpdateParser.isNewerVersion("v2.7.0-beta.2", "2.7.0-beta.1"))
    }

    @Test
    fun parseLatestStableRelease_skipsDraftAndPrereleaseAndMatchesAssets() {
        val sampleSha = "a1b2c3d4e5f60718293a4b5c6d7e8f90123456789abcdef0123456789abcdef0"
        val json = """
            [
              {
                "tag_name": "v2.9.0",
                "name": "Draft Release",
                "draft": true,
                "prerelease": false,
                "published_at": "2026-12-25T10:00:00Z",
                "body": "Draft notes",
                "assets": [
                  {
                    "name": "CardPick-v2.9.0.apk",
                    "size": 12345678,
                    "browser_download_url": "https://github.com/niubima948-ctrl/CardPick/releases/download/v2.9.0/CardPick-v2.9.0.apk"
                  }
                ]
              },
              {
                "tag_name": "v2.8.0-beta.1",
                "name": "Beta Release",
                "draft": false,
                "prerelease": true,
                "published_at": "2026-12-24T10:00:00Z",
                "body": "Beta notes",
                "assets": [
                  {
                    "name": "CardPick-v2.8.0-beta.1.apk",
                    "size": 12345678,
                    "browser_download_url": "https://github.com/niubima948-ctrl/CardPick/releases/download/v2.8.0-beta.1/CardPick-v2.8.0-beta.1.apk"
                  }
                ]
              },
              {
                "tag_name": "v2.7.0",
                "name": "CardPick v2.7.0",
                "draft": false,
                "prerelease": false,
                "published_at": "2026-12-22T08:30:00Z",
                "html_url": "https://github.com/niubima948-ctrl/CardPick/releases/tag/v2.7.0",
                "body": "Line 1: \"Hello\" \u4e2d\u6587\nSHA-256: $sampleSha",
                "assets": [
                  {
                    "name": "source-notes.txt",
                    "size": 100,
                    "browser_download_url": "https://github.com/niubima948-ctrl/CardPick/releases/download/v2.7.0/source-notes.txt"
                  },
                  {
                    "name": "app-release.apk",
                    "size": 20000000,
                    "browser_download_url": "https://github.com/niubima948-ctrl/CardPick/releases/download/v2.7.0/app-release.apk"
                  },
                  {
                    "name": "CardPick-v2.7.0.apk",
                    "size": 21000000,
                    "browser_download_url": "https://github.com/niubima948-ctrl/CardPick/releases/download/v2.7.0/CardPick-v2.7.0.apk"
                  },
                  {
                    "name": "CardPick-v2.7.0.apk.sha256",
                    "size": 86,
                    "browser_download_url": "https://github.com/niubima948-ctrl/CardPick/releases/download/v2.7.0/CardPick-v2.7.0.apk.sha256"
                  }
                ]
              },
              {
                "tag_name": "v2.6.1",
                "name": "CardPick v2.6.1",
                "draft": false,
                "prerelease": false,
                "published_at": "2026-12-20T08:00:00Z",
                "body": "Old release",
                "assets": [
                  {
                    "name": "CardPick-v2.6.1.apk",
                    "size": 19000000,
                    "browser_download_url": "https://github.com/niubima948-ctrl/CardPick/releases/download/v2.6.1/CardPick-v2.6.1.apk"
                  }
                ]
              }
            ]
        """.trimIndent()

        val release = AppUpdateParser.parseLatestStableRelease(json)
        assertNotNull(release)
        release!!
        assertEquals("v2.7.0", release.tagName)
        assertEquals("2026-12-22", AppUpdateParser.formatPublishedDate(release.publishedAt))
        assertEquals("CardPick-v2.7.0.apk", release.apkAsset.name)
        assertEquals(21000000L, release.apkAsset.sizeBytes)
        assertEquals("CardPick-v2.7.0.apk.sha256", release.checksumAsset?.name)
        assertEquals(sampleSha, release.bodySha256)
        assertTrue(release.body.contains("\"Hello\" 中文"))
    }

    @Test
    fun parseLatestStableRelease_supportsSingleObjectAndRejectsHtml() {
        val singleObj = """
            {
              "tag_name": "v2.10.0",
              "name": "CardPick v2.10.0",
              "draft": false,
              "prerelease": false,
              "published_at": "2027-01-02T00:00:00Z",
              "body": "No hash here",
              "assets": [
                {
                  "name": "app-release.apk",
                  "size": 18500000,
                  "browser_download_url": "https://github.com/niubima948-ctrl/CardPick/releases/download/v2.10.0/app-release.apk"
                }
              ]
            }
        """.trimIndent()

        val parsed = AppUpdateParser.parseLatestStableRelease(singleObj)
        assertNotNull(parsed)
        assertEquals("v2.10.0", parsed!!.tagName)
        assertEquals("app-release.apk", parsed.apkAsset.name)
        assertNull(parsed.checksumAsset)
        assertNull(parsed.bodySha256)
        assertNull(parsed.resolvedSha256)

        assertNull(AppUpdateParser.parseLatestStableRelease("<html>502 Bad Gateway</html>"))
        assertNull(AppUpdateParser.parseLatestStableRelease("[]"))
    }

    @Test
    fun selectApkAsset_excludesDebugUnsignedAndAndroidTest() {
        val assets = listOf(
            AppReleaseAsset("CardPick-v2.7.0-debug.apk", "https://example.com/debug.apk", 1),
            AppReleaseAsset("CardPick-v2.7.0-unsigned.apk", "https://example.com/unsigned.apk", 1),
            AppReleaseAsset("CardPick-v2.7.0-androidTest.apk", "https://example.com/test.apk", 1),
            AppReleaseAsset("notes.zip", "https://example.com/notes.zip", 1)
        )
        assertNull(AppUpdateParser.selectApkAsset(assets))

        val withRelease = assets + AppReleaseAsset("app-release.apk", "https://example.com/app-release.apk", 10)
        assertEquals("app-release.apk", AppUpdateParser.selectApkAsset(withRelease)?.name)
    }

    @Test
    fun extractSha256_handlesManifestSidecarAndBodyFormats() {
        val hashA = "1".repeat(64)
        val hashB = "2".repeat(64)

        val sums = """
            $hashA  CardPick-v2.7.0.apk
            $hashB *other-file.zip
        """.trimIndent()
        assertEquals(hashA, AppUpdateParser.extractSha256FromChecksumFile(sums, "CardPick-v2.7.0.apk"))
        assertEquals(hashA, AppUpdateParser.extractSha256FromChecksumFile(sums, "cardpick-v2.7.0.apk"))
        // Must NOT return hashB when target APK is missing from multi-entry manifest
        assertNull(AppUpdateParser.extractSha256FromChecksumFile(sums, "missing.apk"))

        // Bare single-file .sha256 sidecar
        assertEquals(hashA, AppUpdateParser.extractSha256FromChecksumFile("$hashA\n", "CardPick-v2.7.0.apk"))
        assertEquals(hashA, AppUpdateParser.extractSha256FromChecksumFile("sha256:${hashA.uppercase()}", "CardPick-v2.7.0.apk"))

        // Release body variations
        assertEquals(hashA, AppUpdateParser.extractSha256FromReleaseBody("SHA-256: $hashA"))
        assertEquals(hashA, AppUpdateParser.extractSha256FromReleaseBody("**SHA-256 (APK)**: `$hashA`"))
        assertEquals(hashA, AppUpdateParser.extractSha256FromReleaseBody("SHA256 = ${hashA.uppercase()}"))
        assertEquals(hashA, AppUpdateParser.extractSha256FromReleaseBody("| SHA-256 | `$hashA` |"))
        assertEquals(hashA, AppUpdateParser.extractSha256FromReleaseBody("校验值\n$hashA  CardPick-v2.7.0.apk", "CardPick-v2.7.0.apk"))
        assertNull(AppUpdateParser.extractSha256FromReleaseBody("Release notes with no checksum"))
    }

    @Test
    fun buildCandidateUrls_reusesOfficialFirstAndCustomMirrorOrder() {
        val raw = "https://github.com/niubima948-ctrl/CardPick/releases/download/v2.7.0/CardPick-v2.7.0.apk"
        val metaUrls = AppUpdateParser.buildMetadataCandidateUrls(raw, customMirrorPrefix = "my.proxy.cn")
        assertEquals(raw, metaUrls.first().first)
        assertTrue(A7cPluginUpdateParser.isOfficialGithubSource(metaUrls.first().second))
        assertEquals("https://my.proxy.cn/$raw", metaUrls[1].first)
        assertTrue(metaUrls[2].first.startsWith("https://ghfast.top/"))
        assertTrue(metaUrls[3].first.startsWith("https://gh-proxy.org/"))
        assertTrue(metaUrls[4].first.startsWith("https://hk.gh-proxy.org/"))

        val dlUrls = AppUpdateParser.buildDownloadCandidateUrls(raw, customMirrorPrefix = "")
        assertEquals(raw, dlUrls.first().first)
        assertEquals(4, dlUrls.size)
    }

    @Test
    fun verifyOrDeleteApk_validatesDeletesTamperedAndBlocksMissingChecksum() {
        val tempDir = Files.createTempDirectory("cardpick-updater-test").toFile()
        try {
            val payload = "CardPick test APK binary payload".toByteArray(Charsets.UTF_8)
            val validSha = A7cPluginUpdateParser.sha256Hex(payload)

            val validFile = File(tempDir, "CardPick-v2.7.0.apk")
            validFile.writeBytes(payload)
            assertEquals(ApkVerifyStatus.VALID, AppUpdateFileHelper.verifyOrDeleteApk(validFile, validSha))
            assertTrue(validFile.exists())

            val tamperedFile = File(tempDir, "CardPick-v2.7.0-bad.apk")
            tamperedFile.writeBytes(payload)
            assertEquals(
                ApkVerifyStatus.CHECKSUM_MISMATCH,
                AppUpdateFileHelper.verifyOrDeleteApk(tamperedFile, "0".repeat(64))
            )
            assertFalse("Tampered APK must be deleted immediately", tamperedFile.exists())

            val missingShaFile = File(tempDir, "CardPick-v2.7.0-nosha.apk")
            missingShaFile.writeBytes(payload)
            assertEquals(
                ApkVerifyStatus.MISSING_CHECKSUM,
                AppUpdateFileHelper.verifyOrDeleteApk(missingShaFile, null)
            )
            assertFalse("APK without expected SHA-256 must be rejected and removed", missingShaFile.exists())

            val staleApk = File(tempDir, "CardPick-v2.6.1.apk").apply { writeBytes(payload) }
            val newerApk = File(tempDir, "CardPick-v2.8.0.apk").apply { writeBytes(payload) }
            val newestApk = File(tempDir, "CardPick-v2.9.0.apk").apply { writeBytes(payload) }
            val partFile = File(tempDir, "CardPick-v2.8.0.apk.part").apply { writeBytes(payload) }
            AppUpdateFileHelper.cleanupStaleApks(tempDir, currentVersion = "2.7.0")
            assertFalse("Same-version APK (v2.7.0) should be cleaned once on v2.7.0", validFile.exists())
            assertFalse(staleApk.exists())
            assertFalse(partFile.exists())
            assertTrue(newerApk.exists())
            assertTrue(newestApk.exists())

            AppUpdateFileHelper.cleanupUpdatesDir(tempDir, keepFileName = "CardPick-v2.9.0.apk")
            assertTrue(newestApk.exists())
            assertFalse(newerApk.exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun updatePolicy_enforces24hCooldownAndIgnoredVersionLogic() {
        val now = 10_000_000_000L
        assertFalse(AppUpdatePolicy.shouldPerformSilentCheck(autoCheckEnabled = false, lastCheckTimeMs = 0L, nowMs = now))
        assertTrue(AppUpdatePolicy.shouldPerformSilentCheck(autoCheckEnabled = true, lastCheckTimeMs = 0L, nowMs = now))
        assertFalse(
            AppUpdatePolicy.shouldPerformSilentCheck(
                autoCheckEnabled = true,
                lastCheckTimeMs = now - UPDATE_CHECK_COOLDOWN_MS + 1_000L,
                nowMs = now
            )
        )
        assertTrue(
            AppUpdatePolicy.shouldPerformSilentCheck(
                autoCheckEnabled = true,
                lastCheckTimeMs = now - UPDATE_CHECK_COOLDOWN_MS,
                nowMs = now
            )
        )

        // Ignored version blocks silent prompt (matching with or without leading 'v'), allows newer & manual
        assertFalse(
            AppUpdatePolicy.shouldPromptUpdate(
                remoteTag = "v2.7.0",
                currentVersion = "2.6.1",
                ignoredVersionTag = "v2.7.0",
                isManual = false
            )
        )
        assertFalse(
            AppUpdatePolicy.shouldPromptUpdate(
                remoteTag = "2.7.0",
                currentVersion = "2.6.1",
                ignoredVersionTag = "v2.7.0",
                isManual = false
            )
        )
        assertTrue(
            AppUpdatePolicy.shouldPromptUpdate(
                remoteTag = "v2.8.0",
                currentVersion = "2.6.1",
                ignoredVersionTag = "v2.7.0",
                isManual = false
            )
        )
        assertTrue(
            AppUpdatePolicy.shouldPromptUpdate(
                remoteTag = "v2.7.0",
                currentVersion = "2.6.1",
                ignoredVersionTag = "v2.7.0",
                isManual = true
            )
        )
        assertFalse(
            AppUpdatePolicy.shouldPromptUpdate(
                remoteTag = "v2.6.1",
                currentVersion = "2.6.1",
                ignoredVersionTag = "",
                isManual = true
            )
        )
    }

    @Test
    fun miniJsonParser_handlesEmojiSurrogatesCrlfAndBackslashesInReleaseBody() {
        val sampleSha = "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789"
        val json = """
            {
              "tag_name": "v2.7.0",
              "name": "CardPick \uD83D\uDE80 v2.7.0",
              "draft": false,
              "prerelease": false,
              "published_at": "2026-12-22T09:00:00Z",
              "body": "Updates: 🚀📸✨ & \uD83C\uDF89\r\nPath: C:\\demo\\CardPick\\literal\\nkeep\r\nQuote: \"OK\" \/ \u4E2D\u6587\r\nSHA-256: $sampleSha",
              "assets": [
                {
                  "name": "CardPick-v2.7.0.apk",
                  "size": 22000000,
                  "browser_download_url": "https:\/\/github.com\/niubima948-ctrl\/CardPick\/releases\/download\/v2.7.0\/CardPick-v2.7.0.apk"
                }
              ]
            }
        """.trimIndent()

        val release = AppUpdateParser.parseLatestStableRelease(json)
        assertNotNull(release)
        release!!
        assertEquals("CardPick 🚀 v2.7.0", release.title)
        assertTrue(release.body.contains("🚀📸✨ & 🎉"))
        assertTrue(release.body.contains("\r\n"))
        assertTrue(release.body.contains("C:\\demo\\CardPick\\literal\\nkeep"))
        assertTrue(release.body.contains("Quote: \"OK\" / 中文"))
        assertEquals(sampleSha, release.bodySha256)
        assertEquals(
            "https://github.com/niubima948-ctrl/CardPick/releases/download/v2.7.0/CardPick-v2.7.0.apk",
            release.apkAsset.downloadUrl
        )
    }

    @Test
    fun parseLatestStableFromReleasesAtom_skipsPrereleaseAndExtractsMetadata() {
        val atom = """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <entry>
                <id>tag:github.com,2008:Repository/123456/v2.8.0-beta.1</id>
                <updated>2026-12-23T08:00:00Z</updated>
                <link rel="alternate" type="text/html" href="https://github.com/niubima948-ctrl/CardPick/releases/tag/v2.8.0-beta.1"/>
                <title>Beta v2.8.0-beta.1</title>
                <content type="html">&lt;p&gt;Beta notes&lt;/p&gt;</content>
              </entry>
              <entry>
                <id>tag:github.com,2008:Repository/123456/v2.7.0</id>
                <updated>2026-12-22T08:00:00Z</updated>
                <link rel="alternate" type="text/html" href="https://github.com/niubima948-ctrl/CardPick/releases/tag/v2.7.0"/>
                <title>CardPick v2.7.0 &amp; In-App Updater</title>
                <content type="html">&lt;p&gt;Added in-app updater&lt;/p&gt;&lt;p&gt;SHA-256: ${"a".repeat(64)}&lt;/p&gt;</content>
              </entry>
              <entry>
                <id>tag:github.com,2008:Repository/123456/v2.6.1</id>
                <updated>2026-12-18T08:00:00Z</updated>
                <link rel="alternate" type="text/html" href="https://github.com/niubima948-ctrl/CardPick/releases/tag/v2.6.1"/>
                <title>CardPick v2.6.1</title>
              </entry>
            </feed>
        """.trimIndent()

        val candidate = AppUpdateParser.parseLatestStableFromReleasesAtom(atom)
        assertNotNull(candidate)
        candidate!!
        assertEquals("v2.7.0", candidate.tagName)
        assertEquals("CardPick v2.7.0 & In-App Updater", candidate.title)
        assertEquals("2026-12-22", AppUpdateParser.formatPublishedDate(candidate.updatedAt))
        assertTrue(candidate.bodySummary.contains("Added in-app updater"))
        assertEquals(
            "a".repeat(64),
            AppUpdateParser.extractSha256FromReleaseBody(candidate.bodySummary, "CardPick-v2.7.0.apk")
        )
        assertEquals(
            "https://github.com/niubima948-ctrl/CardPick/releases/download/v2.7.0/SHA256SUMS.txt",
            AppUpdateParser.releaseDownloadUrl("v2.7.0", "SHA256SUMS.txt")
        )
    }
}
