package com.cardpick.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipInputStream

data class A7cRemoteAsset(
    val name: String,
    val downloadUrl: String,
    val sha256: String,
    val sizeBytes: Long = 0L
)

data class A7cRemoteRelease(
    val tagName: String,
    val title: String,
    val coreModsAsset: A7cRemoteAsset,
    val optionalSoftSkinAsset: A7cRemoteAsset? = null,
    val sourceLabel: String = ""
)

data class DownloadedModBundle(
    val tagName: String,
    val modFiles: List<Pair<String, ByteArray>>,
    val sourceLabel: String
)

/**
 * Pure Kotlin parser & verification helpers for GitHub Releases of
 * `waisiwei17/sony-a7c-open-plugin`. Zero Android framework dependencies
 * so all URL routing, Atom/SHA256SUMS parsing, SHA-256 verification, and
 * zip extraction logic are directly verified by JVM unit tests.
 */
object A7cPluginUpdateParser {

    const val REPO_OWNER = "waisiwei17"
    const val REPO_NAME = "sony-a7c-open-plugin"
    const val RELEASES_ATOM_URL = "https://github.com/$REPO_OWNER/$REPO_NAME/releases.atom"
    const val RELEASES_API_LATEST_URL = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest"

    /**
     * Built-in domestic China GitHub proxy prefixes (tried in order before official github.com).
     * Users can also override/prepend their own mirror prefix in Settings.
     */
    val DEFAULT_MIRROR_PREFIXES: List<String> = listOf(
        "https://ghfast.top/",
        "https://gh-proxy.org/",
        "https://hk.gh-proxy.org/"
    )

    private const val MAX_SINGLE_MOD_BYTES = 16 * 1024 * 1024

    fun releaseDownloadUrl(tag: String, fileName: String): String {
        return "https://github.com/$REPO_OWNER/$REPO_NAME/releases/download/$tag/$fileName"
    }

    fun normalizeMirrorPrefix(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val withScheme = if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
        return if (withScheme.endsWith("/")) withScheme else "$withScheme/"
    }

    /**
     * Builds ordered candidate URLs with human-readable source labels:
     * 1. User-configured custom mirror prefix (if non-blank)
     * 2. Built-in domestic China mirrors
     * 3. Official GitHub direct URL
     */
    fun buildCandidateUrls(rawGithubUrl: String, customMirrorPrefix: String = ""): List<Pair<String, String>> {
        val result = LinkedHashMap<String, String>()
        normalizeMirrorPrefix(customMirrorPrefix)?.let { prefix ->
            result["$prefix$rawGithubUrl"] = "自定义加速源"
        }
        for (prefix in DEFAULT_MIRROR_PREFIXES) {
            val host = prefix.removePrefix("https://").removePrefix("http://").trimEnd('/')
            result.putIfAbsent("$prefix$rawGithubUrl", "国内加速 ($host)")
        }
        result.putIfAbsent(rawGithubUrl, "GitHub 官方直连")
        return result.entries.map { it.key to it.value }
    }

    /**
     * Parses standard `SHA256SUMS.txt` lines (`<64-hex>  <filename>` or `<64-hex> *<filename>`).
     */
    fun parseSha256Sums(content: String): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        val lineRegex = Regex("^([0-9a-fA-F]{64})\\s+\\*?(.+)$")
        for (rawLine in content.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val match = lineRegex.matchEntire(line) ?: continue
            val hash = match.groupValues[1].lowercase()
            val name = match.groupValues[2].trim().substringAfterLast('/')
            if (name.isNotEmpty()) {
                map[name] = hash
            }
        }
        return map
    }

    /**
     * Parses the latest release tag and title from GitHub's `releases.atom` feed.
     * Works seamlessly over domestic GitHub proxies with zero API rate-limit risk.
     */
    fun parseLatestTagFromReleasesAtom(atomXml: String): Pair<String, String>? {
        val entryMatch = Regex("<entry\\b[^>]*>([\\s\\S]*?)</entry>", RegexOption.IGNORE_CASE)
            .find(atomXml) ?: return null
        val entryBody = entryMatch.groupValues[1]

        val tagFromLink = Regex("/releases/tag/([^\"'<>\\s]+)")
            .find(entryBody)?.groupValues?.get(1)?.trim()
        val tagFromId = Regex("Repository/\\d+/([^<\\s]+)")
            .find(entryBody)?.groupValues?.get(1)?.trim()
        val tag = tagFromLink?.takeIf { it.isNotEmpty() }
            ?: tagFromId?.takeIf { it.isNotEmpty() }
            ?: return null

        val rawTitle = Regex("<title\\b[^>]*>([\\s\\S]*?)</title>", RegexOption.IGNORE_CASE)
            .find(entryBody)?.groupValues?.get(1)?.trim().orEmpty()
        val decodedTitle = decodeBasicXmlEntities(rawTitle).ifBlank { tag }
        return tag to decodedTitle
    }

    fun selectCoreModsAssetName(assetNames: Collection<String>): String? {
        return assetNames.firstOrNull { name ->
            val lower = name.lowercase()
            lower.endsWith(".zip") && lower.contains("new-mods-only")
        } ?: assetNames.firstOrNull { name ->
            val lower = name.lowercase()
            lower.endsWith(".zip") && lower.contains("mods") && !lower.contains("optional")
        }
    }

    fun selectOptionalSoftSkinAssetName(assetNames: Collection<String>): String? {
        return assetNames.firstOrNull { name ->
            val lower = name.lowercase()
            lower.endsWith(".zip") && lower.contains("soft-skin")
        }
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            sb.append(String.format("%02x", b))
        }
        return sb.toString()
    }

    fun verifySha256(bytes: ByteArray, expectedHex: String): Boolean {
        val normalized = expectedHex.trim().removePrefix("sha256:").lowercase()
        if (normalized.length != 64) return false
        return sha256Hex(bytes) == normalized
    }

    /**
     * Safely extracts `.mod` files from a release zip archive in memory.
     * - Strips leading `mods/` directory prefix so every file writes directly into `SD:/mods/`
     * - Rejects path traversal (`..`) and invalid FAT filenames
     * - Ignores non-`.mod` files (such as `README_*.md`)
     */
    fun extractModEntriesFromZip(zipBytes: ByteArray): Result<List<Pair<String, ByteArray>>> {
        return runCatching {
            val extracted = LinkedHashMap<String, ByteArray>()
            ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    try {
                        if (entry.isDirectory) continue
                        val rawEntryName = entry.name.replace('\\', '/')
                        if (rawEntryName.split('/').any { it == ".." }) {
                            throw IOException("检测到非法压缩包路径：$rawEntryName")
                        }
                        val baseName = rawEntryName.substringAfterLast('/')
                        if (baseName.isEmpty() || baseName.startsWith(".") || !baseName.lowercase().endsWith(".mod")) {
                            continue
                        }
                        val validName = A7cPluginProtocol.validateModFileName(baseName).getOrElse {
                            throw IOException("无效的插件文件名：$baseName")
                        }
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(16 * 1024)
                        var total = 0
                        while (true) {
                            val n = zis.read(buf)
                            if (n <= 0) break
                            total += n
                            if (total > MAX_SINGLE_MOD_BYTES) {
                                throw IOException("插件文件 $validName 体积异常超出限制")
                            }
                            out.write(buf, 0, n)
                        }
                        extracted[validName] = out.toByteArray()
                    } finally {
                        zis.closeEntry()
                    }
                }
            }
            if (extracted.isEmpty()) {
                throw IOException("升级包内未找到任何 .mod 插件文件")
            }
            extracted.entries.map { it.key to it.value }
        }
    }

    private fun decodeBasicXmlEntities(input: String): String {
        return input
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
    }
}

/**
 * Network client for checking and downloading `waisiwei17/sony-a7c-open-plugin` releases
 * with automatic domestic China mirror fallback and mandatory SHA-256 verification.
 */
object A7cPluginUpdater {

    private const val CONNECT_TIMEOUT_MS = 7_000
    private const val READ_TIMEOUT_MS = 12_000
    private const val USER_AGENT = "CardPick-Android/2.5.1"

    suspend fun fetchLatestRelease(customMirrorPrefix: String = ""): Result<A7cRemoteRelease> =
        withContext(Dispatchers.IO) {
            runCatching {
                // Fast domestic-friendly path: releases.atom + SHA256SUMS.txt over domestic mirrors -> direct fallback
                val atomCandidates = A7cPluginUpdateParser.buildCandidateUrls(
                    rawGithubUrl = A7cPluginUpdateParser.RELEASES_ATOM_URL,
                    customMirrorPrefix = customMirrorPrefix
                )
                val (atomBytes, atomSource) = fetchFirstAvailable(atomCandidates)
                    ?: throw IOException("无法连接 GitHub 及国内加速节点，请检查网络或在设置中自定义加速源")

                val (tag, title) = A7cPluginUpdateParser.parseLatestTagFromReleasesAtom(
                    atomBytes.toString(Charsets.UTF_8)
                ) ?: throw IOException("无法解析最新版本标签")

                val shaUrl = A7cPluginUpdateParser.releaseDownloadUrl(tag, "SHA256SUMS.txt")
                val shaCandidates = A7cPluginUpdateParser.buildCandidateUrls(
                    rawGithubUrl = shaUrl,
                    customMirrorPrefix = customMirrorPrefix
                )
                val (shaBytes, shaSource) = fetchFirstAvailable(shaCandidates)
                    ?: throw IOException("无法获取 $tag 的官方 SHA256SUMS.txt 校验清单")

                val sums = A7cPluginUpdateParser.parseSha256Sums(shaBytes.toString(Charsets.UTF_8))
                val coreName = A7cPluginUpdateParser.selectCoreModsAssetName(sums.keys)
                    ?: throw IOException("版本 $tag 中未找到 new-mods-only.zip 升级包")
                val coreSha = sums[coreName]
                    ?: throw IOException("缺少 $coreName 的 SHA-256 校验值")

                val optionalName = A7cPluginUpdateParser.selectOptionalSoftSkinAssetName(sums.keys)
                val optionalAsset = optionalName?.let { opt ->
                    sums[opt]?.let { optSha ->
                        A7cRemoteAsset(
                            name = opt,
                            downloadUrl = A7cPluginUpdateParser.releaseDownloadUrl(tag, opt),
                            sha256 = optSha
                        )
                    }
                }

                A7cRemoteRelease(
                    tagName = tag,
                    title = title,
                    coreModsAsset = A7cRemoteAsset(
                        name = coreName,
                        downloadUrl = A7cPluginUpdateParser.releaseDownloadUrl(tag, coreName),
                        sha256 = coreSha
                    ),
                    optionalSoftSkinAsset = optionalAsset,
                    sourceLabel = shaSource.ifBlank { atomSource }
                )
            }
        }

    suspend fun downloadAndVerifyModPackages(
        release: A7cRemoteRelease,
        includeOptionalSoftSkin: Boolean,
        customMirrorPrefix: String = "",
        onProgress: (String) -> Unit = {}
    ): Result<DownloadedModBundle> = withContext(Dispatchers.IO) {
        runCatching {
            val targets = buildList {
                add(release.coreModsAsset)
                if (includeOptionalSoftSkin && release.optionalSoftSkinAsset != null) {
                    add(release.optionalSoftSkinAsset)
                }
            }

            val allMods = LinkedHashMap<String, ByteArray>()
            var lastSource = ""

            for ((idx, asset) in targets.withIndex()) {
                onProgress("正在下载 ${asset.name} (${idx + 1}/${targets.size})…")
                val candidates = A7cPluginUpdateParser.buildCandidateUrls(
                    rawGithubUrl = asset.downloadUrl,
                    customMirrorPrefix = customMirrorPrefix
                )
                val (zipBytes, source) = fetchFirstVerified(candidates, asset.sha256)
                    ?: throw IOException("下载或校验 ${asset.name} 失败，所有加速节点均未通过 SHA-256 校验")
                lastSource = source

                onProgress("校验通过，正在解压 ${asset.name}…")
                val extracted = A7cPluginUpdateParser.extractModEntriesFromZip(zipBytes).getOrThrow()
                for ((modName, modBytes) in extracted) {
                    allMods[modName] = modBytes
                }
            }

            DownloadedModBundle(
                tagName = release.tagName,
                modFiles = allMods.entries.map { it.key to it.value },
                sourceLabel = lastSource
            )
        }
    }

    private fun fetchFirstAvailable(candidates: List<Pair<String, String>>): Pair<ByteArray, String>? {
        for ((url, label) in candidates) {
            val data = runCatching { httpGetBytes(url) }.getOrNull()
            if (data != null && data.isNotEmpty()) {
                return data to label
            }
        }
        return null
    }

    private fun fetchFirstVerified(
        candidates: List<Pair<String, String>>,
        expectedSha256: String
    ): Pair<ByteArray, String>? {
        for ((url, label) in candidates) {
            val data = runCatching { httpGetBytes(url) }.getOrNull() ?: continue
            if (A7cPluginUpdateParser.verifySha256(data, expectedSha256)) {
                return data to label
            }
        }
        return null
    }

    private fun httpGetBytes(urlStr: String): ByteArray {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = true
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "*/*")
        }
        return try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IOException("HTTP $code")
            }
            conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            }
        } finally {
            conn.disconnect()
        }
    }
}
