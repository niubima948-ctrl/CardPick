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

    @Test
    fun parseSha256Sums_v10_selectsLanguageCoreAndUnifiedOptionalMods() {
        val sample = """
            21d6ffcb6118bbb4b696b8468321f6e42e18684db6f0bb900c021c282f351b63  a7c-open-plugin-v1.0-sd-boot.zip
            f4727045713df28efee0f55a9ac65880902d4d85561c2e304b8884af7b4392c1  a7c-open-plugin-v1.0-sd-boot-en.zip
            94da477c25c670ab4a98957834cd9d21134c811caec76fb6bedd7b0ed63360c6  a7c-open-plugin-v1.0-all-mods-zh.zip
            bc9ec84effbd063b0243410db8d3706162fee7687e6b07352bcdd45fac742d21  a7c-open-plugin-v1.0-all-mods-en.zip
            fec8d059fed8f7e58d3fdebcff1957fb174e0710cd980aa0430098a10c1d3beb  a7c-open-plugin-v1.0-optional-mods.zip
        """.trimIndent()

        val map = A7cPluginUpdateParser.parseSha256Sums(sample)
        assertEquals(
            "a7c-open-plugin-v1.0-sd-boot.zip",
            A7cPluginUpdateParser.selectCoreModsAssetName(map.keys, preferEnglish = false)
        )
        assertEquals(
            "a7c-open-plugin-v1.0-sd-boot-en.zip",
            A7cPluginUpdateParser.selectCoreModsAssetName(map.keys, preferEnglish = true)
        )
        assertEquals(
            "a7c-open-plugin-v1.0-optional-mods.zip",
            A7cPluginUpdateParser.selectOptionalModsAssetName(map.keys)
        )
        assertEquals(
            "a7c-open-plugin-v0.5.0-optional-soft-skin.zip",
            A7cPluginUpdateParser.selectOptionalModsAssetName(listOf("a7c-open-plugin-v0.5.0-optional-soft-skin.zip"))
        )
    }

    @Test
    fun extractOptionalModsPackage_resolvesZhEnAndNeutralEntriesAndRejectsBadZips() {
        val openGateZh = A7cPluginRepositoryTest.buildValidSmodBytes(version = 2, hookCount = 1)
        val openGateEn = A7cPluginRepositoryTest.buildValidSmodBytes(version = 2, hookCount = 2)
        val softSkin = A7cPluginRepositoryTest.buildValidSmodBytes(version = 2, hookCount = 0)
        val zhSha = A7cPluginUpdateParser.sha256Hex(openGateZh)
        val enSha = A7cPluginUpdateParser.sha256Hex(openGateEn)
        val softSha = A7cPluginUpdateParser.sha256Hex(softSkin)

        val optionalZip = buildZip(
            "OpenGate32/README_OpenGate32.md" to "readme".toByteArray(),
            "OpenGate32/zh/mods/OpenGate32.mod" to openGateZh,
            "OpenGate32/en/mods/OpenGate32.mod" to openGateEn,
            "SoftSkinMenu/README_SoftSkinMenu.md" to "readme".toByteArray(),
            "SoftSkinMenu/mods/SoftSkinMenu.mod" to softSkin
        )

        val zhExtracted = A7cPluginUpdateParser.extractOptionalModsPackage(optionalZip, preferEnglish = false).getOrThrow()
        assertEquals(listOf("OpenGate32.mod", "SoftSkinMenu.mod"), zhExtracted.map { it.fileName })
        assertEquals(zhSha, zhExtracted.first { it.fileName == "OpenGate32.mod" }.sha256)
        assertEquals(softSha, zhExtracted.first { it.fileName == "SoftSkinMenu.mod" }.sha256)
        assertTrue(zhExtracted.first { it.fileName == "SoftSkinMenu.mod" }.isSoftSkin)

        val enExtracted = A7cPluginUpdateParser.extractOptionalModsPackage(optionalZip, preferEnglish = true).getOrThrow()
        assertEquals(listOf("OpenGate32.mod", "SoftSkinMenu.mod"), enExtracted.map { it.fileName })
        assertEquals(enSha, enExtracted.first { it.fileName == "OpenGate32.mod" }.sha256)
        assertEquals(softSha, enExtracted.first { it.fileName == "SoftSkinMenu.mod" }.sha256)

        // Zip-Slip rejected
        val traversalZip = buildZip("../OpenGate32/zh/mods/OpenGate32.mod" to openGateZh)
        assertTrue(A7cPluginUpdateParser.extractOptionalModsPackage(traversalZip).isFailure)

        // Invalid SMOD rejected
        val badSmodZip = buildZip("OpenGate32/zh/mods/OpenGate32.mod" to byteArrayOf(1, 2, 3, 4))
        assertTrue(A7cPluginUpdateParser.extractOptionalModsPackage(badSmodZip).isFailure)
    }

    @Test
    fun compareInstalledMods_handlesKnownOptionalModsWithoutObsoleteWarning() {
        val coreRemote = linkedMapOf(
            "MenuTouchFull.mod" to "a".repeat(64),
            "LookPicker.mod" to "b".repeat(64)
        )
        val optionalRemote = linkedMapOf(
            "OpenGate32.mod" to "c".repeat(64),
            "SoftSkinMenu.mod" to "d".repeat(64)
        )
        val cardWithOptionals = listOf(
            PluginFileEntry("MenuTouchFull.mod", 5104, 0, sha256 = "a".repeat(64), isProtectedCore = true),
            PluginFileEntry("LookPicker.mod", 63044, 0, sha256 = "b".repeat(64), isProtectedCore = true),
            PluginFileEntry("OpenGate32.mod", 7036, 0, sha256 = "c".repeat(64)),
            PluginFileEntry("SoftSkinMenu.mod", 288, 0, sha256 = "d".repeat(64), isSoftSkin = true)
        )

        // Unselected OpenGate32 must NOT be flagged as obsoleteExtraMods; unselected SoftSkinMenu keeps safety flag
        val compUnselected = A7cPluginUpdateParser.compareInstalledMods(
            cardMods = cardWithOptionals,
            remoteModSha256 = coreRemote,
            selectedOptionalModNames = emptySet(),
            remoteOptionalModSha256 = optionalRemote,
            knownOptionalModNames = optionalRemote.keys
        )
        assertTrue(compUnselected.isUpToDate)
        assertTrue(compUnselected.obsoleteExtraMods.isEmpty())
        assertTrue(compUnselected.optionalSoftSkinOnCard)

        // Selecting OpenGate32 when absent marks it for update
        val compSelectedMissing = A7cPluginUpdateParser.compareInstalledMods(
            cardMods = cardWithOptionals.filterNot { it.name == "OpenGate32.mod" },
            remoteModSha256 = coreRemote,
            selectedOptionalModNames = setOf("OpenGate32.mod"),
            remoteOptionalModSha256 = optionalRemote,
            knownOptionalModNames = optionalRemote.keys
        )
        assertFalse(compSelectedMissing.isUpToDate)
        assertEquals(listOf("OpenGate32.mod"), compSelectedMissing.modulesToUpdate)
    }

    @Test
    fun compareInstalledMods_v120_preservesExperimentalModsEvenWithoutOptionalZip() {
        val coreRemote = linkedMapOf(
            "MenuTouchFull.mod" to "a".repeat(64),
            "LookPicker.mod" to "b".repeat(64)
        )
        val cardWithV120Experimentals = listOf(
            PluginFileEntry("MenuTouchFull.mod", 5104, 0, sha256 = "a".repeat(64), isProtectedCore = true),
            PluginFileEntry("LookPicker.mod", 63044, 0, sha256 = "b".repeat(64), isProtectedCore = true),
            PluginFileEntry("OpenGate32.mod", 7036, 0, sha256 = "c".repeat(64)),
            PluginFileEntry("NativeT.mod", 16864, 0, sha256 = "e".repeat(64))
        )
        val comp = A7cPluginUpdateParser.compareInstalledMods(
            cardMods = cardWithV120Experimentals,
            remoteModSha256 = coreRemote,
            knownOptionalModNames = emptySet()
        )
        assertTrue(comp.isUpToDate)
        assertTrue(comp.obsoleteExtraMods.isEmpty())
        assertFalse(comp.optionalSoftSkinOnCard)
    }

    @Test
    fun parseExperimentalModReadme_selectsLanguageVariantAndExtractsDualStateHashes() {
        val openGateSpec = A7cPluginUpdateParser.KNOWN_EXPERIMENTAL_MODS.first { it.id == "open_gate_32" }
        val openGateMd = """
            # OpenGate 3:2
            **简体中文** | [English](#english-guide)
            ## 必读使用规则
            - 仅支持 4K 24p NTSC
            <a id="english-guide"></a>
            ## Mandatory Rules
            - Supports 4K 24p NTSC ONLY
            ---
            ## ⬇️ 我已阅读上述全部注意事项 · 直接下载 / I Have Read All Notices Above · Direct Download
            > [!WARNING]
            > 中文警告内容
            > English warning summary
            | 版本 / Variant | 直接下载链接 / Direct Download | 字节数 / Size | SHA-256 |
            | --- | --- | ---: | --- |
            | **中文状态提示 (ZH)** | [**下载 OpenGate32.mod**](https://github.com/waisiwei17/sony-a7c-open-plugin/raw/main/experimental/open_gate_fw200/zh/OpenGate32.mod) | `7,036 B` | `1111111111111111111111111111111111111111111111111111111111111111` |
            | **English Status (EN)** | [**Download OpenGate32.mod**](https://github.com/waisiwei17/sony-a7c-open-plugin/raw/main/experimental/open_gate_fw200/en/OpenGate32.mod) | `7,020 B` | `2222222222222222222222222222222222222222222222222222222222222222` |
        """.trimIndent()

        val zhNotice = A7cPluginUpdateParser.parseExperimentalModReadme(
            spec = openGateSpec,
            markdown = openGateMd,
            preferEnglish = false,
            isOfficialSource = true,
            sourceLabel = A7cPluginUpdateParser.OFFICIAL_GITHUB_SOURCE_LABEL
        )
        assertTrue(zhNotice.isFromOnlineReadme)
        assertTrue(zhNotice.isNoticeFromOfficialGitHub)
        assertEquals(
            "https://raw.githubusercontent.com/waisiwei17/sony-a7c-open-plugin/main/experimental/open_gate_fw200/zh/OpenGate32.mod",
            zhNotice.downloadUrl
        )
        assertEquals(7_036L, zhNotice.sizeBytes)
        assertEquals("1".repeat(64), zhNotice.expectedSha256)
        assertEquals("中文警告内容", zhNotice.warningSummary)
        assertTrue(zhNotice.noticeBody.contains("仅支持 4K 24p NTSC"))
        assertFalse(zhNotice.noticeBody.contains("Mandatory Rules"))

        val enNotice = A7cPluginUpdateParser.parseExperimentalModReadme(
            spec = openGateSpec,
            markdown = openGateMd,
            preferEnglish = true,
            isOfficialSource = true,
            sourceLabel = A7cPluginUpdateParser.OFFICIAL_GITHUB_SOURCE_LABEL
        )
        assertEquals(
            "https://raw.githubusercontent.com/waisiwei17/sony-a7c-open-plugin/main/experimental/open_gate_fw200/en/OpenGate32.mod",
            enNotice.downloadUrl
        )
        assertEquals(7_020L, enNotice.sizeBytes)
        assertEquals("2".repeat(64), enNotice.expectedSha256)
        assertEquals("English warning summary", enNotice.warningSummary)
        assertTrue(enNotice.noticeBody.contains("Supports 4K 24p NTSC ONLY"))
        assertFalse(enNotice.noticeBody.contains("必读使用规则"))

        // NativeT ON/OFF dual SHA-256 matching
        val nativeSpec = A7cPluginUpdateParser.KNOWN_EXPERIMENTAL_MODS.first { it.id == "native_t" }
        val nativeMd = """
            # Remote T (USB)
            | Selection | Byte 8 | SHA-256 |
            | --- | --- | --- |
            | OFF | `04` | `aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa` |
            | ON | `0C` | `bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb` |
            ## ⬇️ 我已阅读上述全部注意事项 · 直接下载 / Direct Download
            > [!WARNING]
            > 先备份 SD 卡
            > Back up SD card
            | 文件 / File | 直接下载链接 / Direct Download | 字节数 / Size | SHA-256 |
            | --- | --- | ---: | --- |
            | `NativeT.mod` | [**下载**](https://github.com/waisiwei17/sony-a7c-open-plugin/raw/main/experimental/remote_transfer_fw200/NativeT.mod) | `16,864 B` | `aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa` |
        """.trimIndent()
        val nativeNotice = A7cPluginUpdateParser.parseExperimentalModReadme(nativeSpec, nativeMd, preferEnglish = false)
        assertTrue(nativeNotice.matchesInstalledSha256("a".repeat(64)))
        assertTrue(nativeNotice.matchesInstalledSha256("b".repeat(64)))
        assertFalse(nativeNotice.matchesInstalledSha256("f".repeat(64)))
    }

    @Test
    fun fw203_selectCoreModsAsset_alwaysPicksHardwareVerifiedZhAllMods() {
        val v120Assets = listOf(
            "a7c-open-plugin-v1.2.0-all-mods-en-FW2.03.zip",
            "a7c-open-plugin-v1.2.0-all-mods-zh-FW2.03.zip",
            "a7c-open-plugin-v1.2.0-GalleryTouch-v1.1.1-FW2.03.zip",
            "a7c-open-plugin-v1.2.0-optional-mods-FW2.03.zip",
            "a7c-open-plugin-v1.2.0-sd-boot-en-FW2.03.zip",
            "a7c-open-plugin-v1.2.0-sd-boot-FW2.03.zip",
            "a7c-open-plugin-v1.2.0-update-only-zh-FW2.03.zip"
        )
        // Even when UI prefers English, FW 2.03 must ALWAYS pick hardware-verified zh all-mods zip
        assertEquals(
            "a7c-open-plugin-v1.2.0-all-mods-zh-FW2.03.zip",
            A7cPluginUpdateParser.selectCoreModsAssetName(
                assetNames = v120Assets,
                preferEnglish = true,
                channel = A7cFirmwareChannel.FW_203
            )
        )
        assertEquals(
            "a7c-open-plugin-v1.2.0-optional-mods-FW2.03.zip",
            A7cPluginUpdateParser.selectOptionalModsAssetName(v120Assets)
        )
    }

    @Test
    fun fw203_extractModsPackage_enforcesRootOnlyManifestAndIgnoresUpstream() {
        val menuMod = A7cPluginRepositoryTest.buildValidSmodBytes(version = 2, hookCount = 2)
        val lookMod = A7cPluginRepositoryTest.buildValidSmodBytes(version = 2, hookCount = 1)
        val menuSha = A7cPluginUpdateParser.sha256Hex(menuMod)
        val lookSha = A7cPluginUpdateParser.sha256Hex(lookMod)
        val rootSums = """
            $menuSha  mods/MenuTouchFull.mod
            $lookSha  mods/LookPicker.mod
        """.trimIndent()
        val upstreamFakeManifest = """
            ${"0".repeat(64)}  sd_card_files/mods/MenuTouchFull.mod
        """.trimIndent()

        // Valid FW 2.03 all-mods zip with root SHA256SUMS.txt + upstream/ reference (must ignore upstream/)
        val validZip = buildZip(
            "SHA256SUMS.txt" to rootSums.toByteArray(Charsets.UTF_8),
            "upstream/MANIFEST.sha256" to upstreamFakeManifest.toByteArray(Charsets.UTF_8),
            "upstream/mods/MenuTouchFull.mod" to lookMod,
            "mods/MenuTouchFull.mod" to menuMod,
            "mods/LookPicker.mod" to lookMod
        )
        val pkg = A7cPluginUpdateParser.extractFw203ModsPackage(validZip).getOrThrow()
        assertEquals(listOf("MenuTouchFull.mod", "LookPicker.mod"), pkg.modFiles.map { it.first })
        assertEquals(menuSha, pkg.manifestModSha256["MenuTouchFull.mod"])
        assertEquals(lookSha, pkg.manifestModSha256["LookPicker.mod"])

        // Missing root manifest (only upstream/MANIFEST.sha256 present) MUST fail
        val onlyUpstreamZip = buildZip(
            "upstream/MANIFEST.sha256" to "$menuSha  sd_card_files/mods/MenuTouchFull.mod".toByteArray(),
            "mods/MenuTouchFull.mod" to menuMod
        )
        assertTrue(A7cPluginUpdateParser.extractFw203ModsPackage(onlyUpstreamZip).isFailure)

        // Forbidden OpenGateCheck.mod inside zip MUST fail
        val badCheckZip = buildZip(
            "SHA256SUMS.txt" to "$menuSha  mods/OpenGateCheck.mod".toByteArray(),
            "mods/OpenGateCheck.mod" to menuMod
        )
        assertTrue(A7cPluginUpdateParser.extractFw203ModsPackage(badCheckZip).isFailure)
    }

    @Test
    fun fw203_evaluateReleaseWriteGate_verifiesKnownAndFutureReleases() {
        val goodAssets = listOf("a7c-open-plugin-v1.2.0-all-mods-zh-FW2.03.zip")
        assertEquals(
            A7cReleaseWriteGate.ALLOWED,
            A7cPluginUpdateParser.evaluateFw203ReleaseWriteGate("v1.2.0", goodAssets, "正常使用无需重装底座").first
        )

        val v130Assets = listOf("a7c-open-plugin-v1.3.0-all-mods-zh-FW2.03.zip")
        // Future release with benign "无需重装底座" note -> ALLOWED_WITH_BASE_REMINDER
        assertEquals(
            A7cReleaseWriteGate.ALLOWED_WITH_BASE_REMINDER,
            A7cPluginUpdateParser.evaluateFw203ReleaseWriteGate("v1.3.0", v130Assets, "本次仅更新插件，无需重装底座，保留原底座").first
        )

        // Future release mentioning mandatory base-loader upgrade -> BLOCKED
        assertEquals(
            A7cReleaseWriteGate.BLOCKED_BASE_UPGRADE_REQUIRED,
            A7cPluginUpdateParser.evaluateFw203ReleaseWriteGate("v1.4.0", v130Assets, "本版本改动了引导壳，必须更新底座后方可使用").first
        )

        // Future release missing all-mods-zh -> BLOCKED
        assertEquals(
            A7cReleaseWriteGate.BLOCKED_BASE_UPGRADE_REQUIRED,
            A7cPluginUpdateParser.evaluateFw203ReleaseWriteGate("v1.5.0", listOf("a7c-open-plugin-v1.5.0-sd-boot-FW2.03.zip"), "").first
        )
    }

    @Test
    fun optionalModRemovalWarning_coversSoftSkinOpenGateAndNativeT() {
        val (title, body) = A7cPluginUpdateParser.buildOptionalModRemovalWarning(
            affectedModNames = listOf("SoftSkinMenu.mod", "OpenGate32.mod"),
            channel = A7cFirmwareChannel.FW_203,
            isRollback = true,
            preferEnglish = false
        )
        assertTrue(title.contains("FW\u00A02.03"))
        assertTrue(body.contains("美肤效果"))
        assertTrue(body.contains("OFF(130)"))
        assertFalse(body.contains("NativeT.mod"))

        val (_, body200) = A7cPluginUpdateParser.buildOptionalModRemovalWarning(
            affectedModNames = listOf("NativeT.mod"),
            channel = A7cFirmwareChannel.FW_200,
            isRollback = false,
            preferEnglish = false
        )
        assertTrue(body200.contains("NativeT.mod"))
        assertTrue(body200.contains("USB"))
    }

    @Test
    fun fw203_optionalNotice_splitsV120OptionalSectionsAndUsesExactSizes() {
        val openGateSpec = A7cPluginUpdateParser.KNOWN_FW203_OPTIONAL_MODS.first { it.id == "open_gate_32" }
        val softSkinSpec = A7cPluginUpdateParser.KNOWN_FW203_OPTIONAL_MODS.first { it.id == "soft_skin_menu" }
        assertEquals(7_548L, openGateSpec.defaultSizeBytesZh)
        assertEquals(304L, softSkinSpec.defaultSizeBytesZh)

        val sampleV120OptionalMd = """
            # 选装人像柔肤与 OpenGate 3:2
            ## 人像柔肤
            仅用于静态照片 JPEG，停用前把美肤效果设回关。
            ## OpenGate 3:2
            仅限 NTSC 全画幅 4K 24p，关机前确认普通 OFF。
            ## 移出一项或两项
            拔电池至少 30 秒冷启动。
        """.trimIndent()

        val skinNotice = A7cPluginUpdateParser.buildFw203OptionalNotice(
            spec = softSkinSpec,
            preferEnglish = false,
            onlineMarkdown = sampleV120OptionalMd
        )
        assertTrue(skinNotice.noticeBody.contains("人像柔肤"))
        assertTrue(skinNotice.noticeBody.contains("移出一项或两项"))
        assertFalse(skinNotice.noticeBody.contains("NTSC 全画幅 4K 24p"))

        val gateNotice = A7cPluginUpdateParser.buildFw203OptionalNotice(
            spec = openGateSpec,
            preferEnglish = false,
            onlineMarkdown = sampleV120OptionalMd
        )
        assertTrue(gateNotice.noticeBody.contains("OpenGate 3:2"))
        assertTrue(gateNotice.noticeBody.contains("移出一项或两项"))
        assertFalse(gateNotice.noticeBody.contains("仅用于静态照片 JPEG"))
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
