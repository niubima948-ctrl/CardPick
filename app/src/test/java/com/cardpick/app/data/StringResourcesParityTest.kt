package com.cardpick.app.data

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class StringResourcesParityTest {

    private val placeholderRegex = Regex("""%(?:\d+\$)?[-#+ 0,(]*\d*(?:\.\d+)?[a-zA-Z%]""")

    private fun resolveResFile(relativePath: String): File {
        val candidates = listOf(
            File(relativePath),
            File("app/$relativePath"),
            File("../app/$relativePath")
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("Could not locate $relativePath from cwd=${File(".").absolutePath}")
    }

    private fun loadStrings(file: File): Pair<Map<String, String>, List<String>> {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
        }
        val doc = factory.newDocumentBuilder().parse(file)
        doc.documentElement.normalize()

        val nodes = doc.getElementsByTagName("string")
        val map = LinkedHashMap<String, String>()
        val duplicates = mutableListOf<String>()

        for (i in 0 until nodes.length) {
            val elem = nodes.item(i) as? Element ?: continue
            val name = elem.getAttribute("name").trim()
            val value = elem.textContent ?: ""
            if (map.containsKey(name)) {
                duplicates.add(name)
            }
            map[name] = value
        }
        return map to duplicates
    }

    private fun extractPlaceholders(value: String): List<String> {
        return placeholderRegex.findAll(value)
            .map { it.value }
            .filter { it != "%%" }
            .sorted()
            .toList()
    }

    @Test
    fun `bilingual strings xml have identical keys and no duplicates`() {
        val enFile = resolveResFile("src/main/res/values/strings.xml")
        val zhFile = resolveResFile("src/main/res/values-zh-rCN/strings.xml")

        val (enStrings, enDuplicates) = loadStrings(enFile)
        val (zhStrings, zhDuplicates) = loadStrings(zhFile)

        assertTrue("Duplicate keys in values/strings.xml: $enDuplicates", enDuplicates.isEmpty())
        assertTrue("Duplicate keys in values-zh-rCN/strings.xml: $zhDuplicates", zhDuplicates.isEmpty())

        val onlyInEn = (enStrings.keys - zhStrings.keys).sorted()
        val onlyInZh = (zhStrings.keys - enStrings.keys).sorted()

        assertTrue("Keys missing in values-zh-rCN/strings.xml: $onlyInEn", onlyInEn.isEmpty())
        assertTrue("Keys missing in values/strings.xml: $onlyInZh", onlyInZh.isEmpty())
        assertEquals(enStrings.size, zhStrings.size)
    }

    @Test
    fun `bilingual strings xml have matching format placeholders`() {
        val enStrings = loadStrings(resolveResFile("src/main/res/values/strings.xml")).first
        val zhStrings = loadStrings(resolveResFile("src/main/res/values-zh-rCN/strings.xml")).first

        val mismatches = mutableListOf<String>()
        for (key in enStrings.keys.intersect(zhStrings.keys).sorted()) {
            val enPh = extractPlaceholders(enStrings.getValue(key))
            val zhPh = extractPlaceholders(zhStrings.getValue(key))
            if (enPh != zhPh) {
                mismatches.add("$key: EN=$enPh vs ZH=$zhPh")
            }
        }
        assertTrue("Placeholder mismatches found:\n${mismatches.joinToString("\n")}", mismatches.isEmpty())
    }

    @Test
    fun `bilingual strings xml contain no blank values`() {
        val enStrings = loadStrings(resolveResFile("src/main/res/values/strings.xml")).first
        val zhStrings = loadStrings(resolveResFile("src/main/res/values-zh-rCN/strings.xml")).first

        val emptyEn = enStrings.filterValues { it.isBlank() }.keys.sorted()
        val emptyZh = zhStrings.filterValues { it.isBlank() }.keys.sorted()

        assertTrue("Blank string values in values/strings.xml: $emptyEn", emptyEn.isEmpty())
        assertTrue("Blank string values in values-zh-rCN/strings.xml: $emptyZh", emptyZh.isEmpty())
    }
}
