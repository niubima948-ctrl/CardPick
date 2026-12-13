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
    fun buildCandidateUrls_prioritizesCustomMirrorThenDomesticThenDirect() {
        val raw = "https://github.com/waisiwei17/sony-a7c-open-plugin/releases/download/v0.5.0/a.zip"
        val defaultList = A7cPluginUpdateParser.buildCandidateUrls(raw)
        assertTrue(defaultList.size >= 4)
        assertTrue(defaultList.first().first.startsWith("https://ghfast.top/https://github.com/"))
        assertEquals(raw, defaultList.last().first)

        val customList = A7cPluginUpdateParser.buildCandidateUrls(raw, customMirrorPrefix = "my.proxy.cn")
        assertEquals("https://my.proxy.cn/$raw", customList.first().first)
        assertEquals("自定义加速源", customList.first().second)
        assertEquals(raw, customList.last().first)
    }

    @Test
    fun parseSha256Sums_andSelectAssets() {
        val sample = """
            b7db2661487cbbc8dd762c192546bdae7268bc690041a7d4fbdff1fa210db0f3  a7c-open-plugin-v0.5.0-sd-boot.zip
            c49099d28584478f9880580cb29d12135c2180a6b57e81f3614de043e0233588  a7c-open-plugin-v0.5.0-new-mods-only.zip
            b45307f2019095e0f786ef23021939febb20ae361a70110ebb1c6a0b78e27252 *a7c-open-plugin-v0.5.0-optional-soft-skin.zip
        """.trimIndent()

        val map = A7cPluginUpdateParser.parseSha256Sums(sample)
        assertEquals(3, map.size)
        assertEquals(
            "a7c-open-plugin-v0.5.0-new-mods-only.zip",
            A7cPluginUpdateParser.selectCoreModsAssetName(map.keys)
        )
        assertEquals(
            "a7c-open-plugin-v0.5.0-optional-soft-skin.zip",
            A7cPluginUpdateParser.selectOptionalSoftSkinAssetName(map.keys)
        )
        assertEquals(
            "c49099d28584478f9880580cb29d12135c2180a6b57e81f3614de043e0233588",
            map["a7c-open-plugin-v0.5.0-new-mods-only.zip"]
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
              <entry>
                <id>tag:github.com,2008:Repository/123456/v0.4.0</id>
                <link rel="alternate" type="text/html" href="https://github.com/waisiwei17/sony-a7c-open-plugin/releases/tag/v0.4.0"/>
                <title>v0.4.0</title>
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
    fun extractModEntriesFromZip_extractsModsIgnoresReadmeAndBlocksTraversal() {
        val goodZip = buildZip(
            "mods/AspectCrop.mod" to byteArrayOf(1, 2, 3, 4),
            "mods/ScreenCal.mod" to byteArrayOf(5, 6),
            "README_SoftSkinMenu.md" to "readme".toByteArray()
        )
        val extracted = A7cPluginUpdateParser.extractModEntriesFromZip(goodZip).getOrThrow()
        assertEquals(listOf("AspectCrop.mod", "ScreenCal.mod"), extracted.map { it.first })
        assertEquals(4, extracted[0].second.size)

        val badZip = buildZip(
            "../evil.mod" to byteArrayOf(9, 9)
        )
        assertTrue(A7cPluginUpdateParser.extractModEntriesFromZip(badZip).isFailure)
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
