package com.cardpick.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class A7cPluginUpdaterTest {

    @Test
    fun buildCandidateUrls_andOfficialFirstUrls_orderCorrectly() {
        val raw = "https://github.com/waisiwei17/sony-a7c-open-plugin/releases/download/v0.5.0/SHA256SUMS.txt"
        val mirrorFirst = A7cPluginUpdateParser.buildCandidateUrls(raw)
        assertTrue(mirrorFirst.size >= 4)
        assertTrue(mirrorFirst.first().first.startsWith("https://ghfast.top/https://github.com/"))
        assertEquals(raw, mirrorFirst.last().first)

        val officialFirst = A7cPluginUpdateParser.buildOfficialFirstUrls(raw, customMirrorPrefix = "my.proxy.cn")
        assertEquals(raw, officialFirst.first().first)
        assertEquals(A7cPluginUpdateParser.OFFICIAL_GITHUB_SOURCE_LABEL, officialFirst.first().second)
        assertTrue(A7cPluginUpdateParser.isOfficialGithubSource(officialFirst.first().second))
        assertEquals("https://my.proxy.cn/$raw", officialFirst[1].first)
        assertFalse(A7cPluginUpdateParser.isOfficialGithubSource(officialFirst[1].second))
    }

    @Test
    fun parseSha256Sums_selectsSdBootAndOptionalAndZvcPacks() {
        val sample = """
            b7db2661487cbbc8dd762c192546bdae7268bc690041a7d4fbdff1fa210db0f3  a7c-open-plugin-v0.5.0-sd-boot.zip
            c49099d28584478f9880580cb29d12135c2180a6b57e81f3614de043e0233588  a7c-open-plugin-v0.5.0-new-mods-only.zip
            b45307f2019095e0f786ef23021939febb20ae361a70110ebb1c6a0b78e27252 *a7c-open-plugin-v0.5.0-optional-soft-skin.zip
            1111111111111111111111111111111111111111111111111111111111111111  a7c-zvc-pack-film-v1.zip
            2222222222222222222222222222222222222222222222222222222222222222  a7c-zvc-pack-cinema-v1.zip
        """.trimIndent()

        val map = A7cPluginUpdateParser.parseSha256Sums(sample)
        assertEquals(5, map.size)
        // Must prefer full sd-boot.zip over incremental new-mods-only.zip
        assertEquals(
            "a7c-open-plugin-v0.5.0-sd-boot.zip",
            A7cPluginUpdateParser.selectCoreModsAssetName(map.keys)
        )
        assertEquals(
            "a7c-open-plugin-v0.5.0-optional-soft-skin.zip",
            A7cPluginUpdateParser.selectOptionalSoftSkinAssetName(map.keys)
        )
        assertEquals(
            listOf("a7c-zvc-pack-cinema-v1.zip", "a7c-zvc-pack-film-v1.zip"),
            A7cPluginUpdateParser.selectZvcPackAssetNames(map.keys)
        )
        // Fallback to new-mods-only when sd-boot absent
        assertEquals(
            "a7c-open-plugin-v0.5.0-new-mods-only.zip",
            A7cPluginUpdateParser.selectCoreModsAssetName(listOf("a7c-open-plugin-v0.5.0-new-mods-only.zip"))
        )
    }

    @Test
    fun parseLatestTagFromReleasesAtom_extractsTagAndTitle() {
        val atom = """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <entry>
                <id>tag:github.com,2008:Repository/123456/v0.5.0</id>
                <link rel="alternate" type="text/html" href="https://github.com/waisiwei17/sony-a7c-open-plugin/releases/tag/v0.5.0"/>
                <title>Sony α7C FW 2.00 SD-Boot v0.5.0 &amp; Look Pack</title>
              </entry>
            </feed>
        """.trimIndent()

        val parsed = A7cPluginUpdateParser.parseLatestTagFromReleasesAtom(atom)
        assertNotNull(parsed)
        assertEquals("v0.5.0", parsed!!.first)
        assertEquals("Sony α7C FW 2.00 SD-Boot v0.5.0 & Look Pack", parsed.second)
    }

    @Test
    fun verifySha256_validatesCorrectAndRejectsTampered() {
        val payload = "cardpick-a7c-plugin".toByteArray(Charsets.UTF_8)
        val digest = A7cPluginUpdateParser.sha256Hex(payload)
        assertTrue(A7cPluginUpdateParser.verifySha256(payload, digest))
        assertTrue(A7cPluginUpdateParser.verifySha256(payload, "sha256:${digest.uppercase()}"))
        assertFalse(A7cPluginUpdateParser.verifySha256(payload, "0".repeat(64)))
        assertFalse(A7cPluginUpdateParser.verifySha256(payload, "short"))
    }

    @Test
    fun extractSdBootPackage_strictlyExtractsModsManifestAndBuiltinZvcOnly() {
        val menuMod = A7cPluginRepositoryTest.buildValidSmodBytes(version = 2, hookCount = 2)
        val lookMod = A7cPluginRepositoryTest.buildValidSmodBytes(version = 2, hookCount = 1)
        val zvcBin = A7cPluginRepositoryTest.buildValidZvcBytes(2180)
        val menuSha = A7cPluginUpdateParser.sha256Hex(menuMod)
        val lookSha = A7cPluginUpdateParser.sha256Hex(lookMod)
        val manifest = """
            ${"a".repeat(64)}  payloads/boot_shell/a7c_bootd.elf
            $menuSha  sd_card_files/mods/MenuTouchFull.mod
            $lookSha  sd_card_files/mods/LookPicker.mod
        """.trimIndent()

        val sdBootZip = buildZip(
            "v0.3-sd-boot/MANIFEST.sha256" to manifest.toByteArray(Charsets.UTF_8),
            "v0.3-sd-boot/payloads/boot_shell/ignored.mod" to menuMod, // MUST be ignored (outside sd_card_files/mods/)
            "v0.3-sd-boot/sd_card_files/mods/MenuTouchFull.mod" to menuMod,
            "v0.3-sd-boot/sd_card_files/mods/LookPicker.mod" to lookMod,
            "v0.3-sd-boot/sd_card_files/ZVC/a7c_extra_11.bin" to zvcBin
        )

        val pkg = A7cPluginUpdateParser.extractSdBootPackage(sdBootZip).getOrThrow()
        assertEquals(listOf("MenuTouchFull.mod", "LookPicker.mod"), pkg.modFiles.map { it.first })
        assertEquals(menuSha, pkg.manifestModSha256["MenuTouchFull.mod"])
        assertEquals(lookSha, pkg.manifestModSha256["LookPicker.mod"])
        assertEquals(listOf("a7c_extra_11.bin"), pkg.builtinZvcFiles.map { it.first })

        // Tampered MANIFEST mismatch must fail
        val badManifestZip = buildZip(
            "v0.3-sd-boot/MANIFEST.sha256" to "${"0".repeat(64)}  sd_card_files/mods/MenuTouchFull.mod".toByteArray(),
            "v0.3-sd-boot/sd_card_files/mods/MenuTouchFull.mod" to menuMod
        )
        assertTrue(A7cPluginUpdateParser.extractSdBootPackage(badManifestZip).isFailure)

        // Zip-Slip must fail
        val traversalZip = buildZip(
            "../sd_card_files/mods/Evil.mod" to menuMod
        )
        assertTrue(A7cPluginUpdateParser.extractSdBootPackage(traversalZip).isFailure)
    }

    @Test
    fun extractModEntriesFromZip_validatesSmodAndBlocksTraversal() {
        val validMod = A7cPluginRepositoryTest.buildValidSmodBytes(version = 2, hookCount = 0)
        val goodZip = buildZip(
            "mods/SoftSkinMenu.mod" to validMod,
            "README_SoftSkinMenu.md" to "readme".toByteArray()
        )
        val extracted = A7cPluginUpdateParser.extractModEntriesFromZip(goodZip).getOrThrow()
        assertEquals(listOf("SoftSkinMenu.mod"), extracted.map { it.first })

        // Non-SMOD garbage bytes must be rejected
        val invalidSmodZip = buildZip("mods/Fake.mod" to byteArrayOf(1, 2, 3, 4))
        assertTrue(A7cPluginUpdateParser.extractModEntriesFromZip(invalidSmodZip).isFailure)

        val badZip = buildZip("../evil.mod" to validMod)
        assertTrue(A7cPluginUpdateParser.extractModEntriesFromZip(badZip).isFailure)
    }

    @Test
    fun extractZvcBinEntriesFromZip_supportsFlatAndSubdirAndChecksHeader() {
        val zvcA = A7cPluginRepositoryTest.buildValidZvcBytes(2180)
        val zvcB = A7cPluginRepositoryTest.buildValidZvcBytes(4336)
        val zvcZip = buildZip(
            "ZVC/cinema_01.bin" to zvcA,
            "film_02.bin" to zvcB,
            "CREDITS.txt" to "credits".toByteArray()
        )
        val extracted = A7cPluginUpdateParser.extractZvcBinEntriesFromZip(zvcZip).getOrThrow()
        assertEquals(listOf("cinema_01.bin", "film_02.bin"), extracted.map { it.first })

        // Invalid magic rejected
        val badHeaderZip = buildZip("ZVC/broken.bin" to ByteArray(2048))
        assertTrue(A7cPluginUpdateParser.extractZvcBinEntriesFromZip(badHeaderZip).isFailure)

        // Zip-Slip rejected
        val badPathZip = buildZip("../ZVC/evil.bin" to zvcA)
        assertTrue(A7cPluginUpdateParser.extractZvcBinEntriesFromZip(badPathZip).isFailure)
    }

    @Test
    fun compareInstalledMods_detectsUpToDateUpdatesObsoleteAndOptionalSoftSkin() {
        val remote = linkedMapOf(
            "MenuTouchFull.mod" to "a".repeat(64),
            "LookPicker.mod" to "b".repeat(64),
            "ScreenCal.mod" to "c".repeat(64)
        )

        // Case 1: exact match -> up to date
        val cardLatest = listOf(
            PluginFileEntry("MenuTouchFull.mod", 5104, 0, sha256 = "a".repeat(64), isProtectedCore = true),
            PluginFileEntry("LookPicker.mod", 63044, 0, sha256 = "b".repeat(64), isProtectedCore = true),
            PluginFileEntry("ScreenCal.mod", 14056, 0, sha256 = "c".repeat(64))
        )
        val compLatest = A7cPluginUpdateParser.compareInstalledMods(cardLatest, remote)
        assertTrue(compLatest.isUpToDate)
        assertTrue(compLatest.modulesToUpdate.isEmpty())
        assertTrue(compLatest.obsoleteExtraMods.isEmpty())
        assertFalse(compLatest.optionalSoftSkinOnCard)

        // Case 2: outdated ScreenCal + obsolete Legacy.mod + optional SoftSkinMenu.mod
        val cardMixed = listOf(
            PluginFileEntry("MenuTouchFull.mod", 5104, 0, sha256 = "a".repeat(64), isProtectedCore = true),
            PluginFileEntry("LookPicker.mod", 63044, 0, sha256 = "b".repeat(64), isProtectedCore = true),
            PluginFileEntry("ScreenCal.mod", 14000, 0, sha256 = "9".repeat(64)),
            PluginFileEntry("LegacyOld.mod", 8000, 0, sha256 = "8".repeat(64)),
            PluginFileEntry("SoftSkinMenu.mod", 288, 0, sha256 = "7".repeat(64), isSoftSkin = true)
        )
        val compMixed = A7cPluginUpdateParser.compareInstalledMods(cardMixed, remote, includeOptionalSoftSkin = false)
        assertFalse(compMixed.isUpToDate)
        assertEquals(listOf("ScreenCal.mod"), compMixed.modulesToUpdate)
        assertEquals(listOf("LegacyOld.mod"), compMixed.obsoleteExtraMods)
        assertTrue(compMixed.optionalSoftSkinOnCard)
    }

    private fun buildZip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            for ((name, bytes) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }
}
