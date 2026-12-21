package com.cardpick.app.data

import com.cardpick.app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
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

data class A7cOnlineZvcEntry(
    val fileName: String,
    val sizeBytes: Long,
    val sha256: String
)

data class A7cOnlineZvcPack(
    val id: String,
    val displayName: String,
    val description: String,
    val isBuiltinFromSdBoot: Boolean,
    val remoteAsset: A7cRemoteAsset? = null,
    val knownFileNames: List<String> = emptyList(),
    val sizeBytes: Long = 0L
)

data class ExtractedSdBootPackage(
    val modFiles: List<Pair<String, ByteArray>>,
    val manifestModSha256: Map<String, String>,
    val builtinZvcFiles: List<Pair<String, ByteArray>>
)

data class A7cModVersionComparison(
    val targetModNames: List<String>,
    val modulesToUpdate: List<String>,
    val upToDateModules: List<String>,
    val obsoleteExtraMods: List<String>,
    val optionalSoftSkinOnCard: Boolean,
    val isUpToDate: Boolean
)

data class A7cOptionalModEntry(
    val fileName: String,
    val sizeBytes: Long,
    val sha256: String,
    val isSoftSkin: Boolean = A7cPluginProtocol.isSoftSkinMod(fileName)
)

data class ExtractedOptionalMod(
    val fileName: String,
    val bytes: ByteArray,
    val sha256: String,
    val isSoftSkin: Boolean = A7cPluginProtocol.isSoftSkinMod(fileName)
)

data class A7cRemoteRelease(
    val tagName: String,
    val title: String,
    val coreModsAsset: A7cRemoteAsset,
    val optionalModsAsset: A7cRemoteAsset? = null,
    val optionalModEntries: List<A7cOptionalModEntry> = emptyList(),
    val preferEnglishPackage: Boolean = false,
    val zvcPackAssets: List<A7cRemoteAsset> = emptyList(),
    val sourceLabel: String = "",
    val checksumSourceLabel: String = "",
    val isChecksumFromOfficialGitHub: Boolean = false,
    val manifestModSha256: Map<String, String> = emptyMap(),
    val builtinZvcEntries: List<A7cOnlineZvcEntry> = emptyList(),
    val isSdBootPreloaded: Boolean = false,
    val sdBootDownloadSourceLabel: String = ""
) {
    val optionalSoftSkinAsset: A7cRemoteAsset?
        get() = optionalModsAsset
    /**
     * Combined list of online ZVC look packs:
     * 1. Official built-in ZVC packs inside `sd-boot.zip` (e.g. `a7c_extra_11.bin`), when preloaded
     * 2. Standalone upstream `a7c-zvc-pack-*.zip` assets discovered dynamically from `SHA256SUMS.txt`
     */
    fun buildOnlineZvcPacks(): List<A7cOnlineZvcPack> {
        val list = mutableListOf<A7cOnlineZvcPack>()
        for (entry in builtinZvcEntries) {
            list.add(
                A7cOnlineZvcPack(
                    id = "builtin:${entry.fileName}",
                    displayName = entry.fileName.removeSuffix(".bin"),
                    description = AppStrings.get(R.string.updater_builtin_pack_desc, "官方随包扩展滤镜（%1\$s 内置）", tagName),
                    isBuiltinFromSdBoot = true,
                    remoteAsset = coreModsAsset,
                    knownFileNames = listOf(entry.fileName),
                    sizeBytes = entry.sizeBytes
                )
            )
        }
        for (asset in zvcPackAssets) {
            val cleanTitle = asset.name
                .removePrefix("a7c-zvc-pack-")
                .removeSuffix(".zip")
                .ifBlank { asset.name }
            list.add(
                A7cOnlineZvcPack(
                    id = "asset:${asset.name}",
                    displayName = cleanTitle,
                    description = AppStrings.get(R.string.updater_online_pack_desc, "官方在线滤镜包（%1\$s）", asset.name),
                    isBuiltinFromSdBoot = false,
                    remoteAsset = asset,
                    knownFileNames = emptyList(),
                    sizeBytes = asset.sizeBytes
                )
            )
        }
        return list
    }
}

data class DownloadedModBundle(
    val tagName: String,
    val modFiles: List<Pair<String, ByteArray>>,
    val sourceLabel: String
)

/**
 * Pure Kotlin parser & verification helpers for GitHub Releases of
 * `waisiwei17/sony-a7c-open-plugin`. Zero Android framework dependencies
 * so all URL routing, Atom/SHA256SUMS/MANIFEST parsing, SHA-256 verification,
 * zip extraction, and mod version comparison are directly verified by JVM unit tests.
 */
object A7cPluginUpdateParser {

    const val REPO_OWNER = "waisiwei17"
    const val REPO_NAME = "sony-a7c-open-plugin"
    const val RELEASES_ATOM_URL = "https://github.com/$REPO_OWNER/$REPO_NAME/releases.atom"
    const val RELEASES_API_LATEST_URL = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest"
    const val OFFICIAL_GITHUB_SOURCE_LABEL = "GitHub 官方直连"

    /**
     * Built-in domestic China GitHub proxy prefixes for large zip acceleration and fallback.
     */
    val DEFAULT_MIRROR_PREFIXES: List<String> = listOf(
        "https://ghfast.top/",
        "https://gh-proxy.org/",
        "https://hk.gh-proxy.org/"
    )

    private const val MAX_SINGLE_MOD_BYTES = A7cPluginProtocol.MAX_MOD_BYTES // 600 KiB
    private const val MAX_SINGLE_ZVC_BYTES = A7cPluginProtocol.MAX_ZVC_BYTES // 512 KiB
    private const val MAX_MANIFEST_BYTES = 128 * 1024

    private val SD_BOOT_MOD_PATH_REGEX = Regex("^(?:.+/)?sd_card_files/mods/([^/]+\\.mod)$", RegexOption.IGNORE_CASE)
    private val SD_BOOT_ZVC_PATH_REGEX = Regex("^(?:.+/)?sd_card_files/zvc/([^/]+\\.bin)$", RegexOption.IGNORE_CASE)
    private val SD_BOOT_MANIFEST_PATH_REGEX = Regex("^(?:.+/)?manifest\\.sha256$", RegexOption.IGNORE_CASE)
    private val ZVC_PACK_BIN_PATH_REGEX = Regex("^(?:(?:.+/)?zvc/)?([^/]+\\.bin)$", RegexOption.IGNORE_CASE)

    fun releaseDownloadUrl(tag: String, fileName: String): String {
        return "https://github.com/$REPO_OWNER/$REPO_NAME/releases/download/$tag/$fileName"
    }

    fun officialGithubSourceLabel(): String {
        return AppStrings.get(R.string.updater_source_official, OFFICIAL_GITHUB_SOURCE_LABEL)
    }

    fun isOfficialGithubSource(sourceLabel: String): Boolean {
        return sourceLabel == OFFICIAL_GITHUB_SOURCE_LABEL || sourceLabel == officialGithubSourceLabel()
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
     * Builds ordered candidate URLs for large verified `.zip` downloads:
     * 1. User-configured custom mirror prefix (if non-blank)
     * 2. Built-in domestic China mirrors
     * 3. Official GitHub direct URL
     */
    fun buildCandidateUrls(rawGithubUrl: String, customMirrorPrefix: String = ""): List<Pair<String, String>> {
        val result = LinkedHashMap<String, String>()
        normalizeMirrorPrefix(customMirrorPrefix)?.let { prefix ->
            result["$prefix$rawGithubUrl"] = AppStrings.get(R.string.updater_source_custom, "自定义加速源")
        }
        for (prefix in DEFAULT_MIRROR_PREFIXES) {
            val host = prefix.removePrefix("https://").removePrefix("http://").trimEnd('/')
            result.putIfAbsent("$prefix$rawGithubUrl", AppStrings.get(R.string.updater_source_mirror, "国内加速 (%1\$s)", host))
        }
        result.putIfAbsent(rawGithubUrl, officialGithubSourceLabel())
        return result.entries.map { it.key to it.value }
    }

    /**
     * Builds ordered candidate URLs for trust-anchor metadata (`SHA256SUMS.txt` and `releases.atom`):
     * 1. Official GitHub direct URL FIRST (eliminates third-party mirror trust gap whenever direct works)
     * 2. User-configured custom mirror prefix (fallback only)
     * 3. Built-in domestic China mirrors (fallback only, explicitly surfaced in UI for user confirmation)
     */
    fun buildOfficialFirstUrls(rawGithubUrl: String, customMirrorPrefix: String = ""): List<Pair<String, String>> {
        val result = LinkedHashMap<String, String>()
        result[rawGithubUrl] = officialGithubSourceLabel()
        normalizeMirrorPrefix(customMirrorPrefix)?.let { prefix ->
            result.putIfAbsent("$prefix$rawGithubUrl", AppStrings.get(R.string.updater_source_custom, "自定义加速源"))
        }
        for (prefix in DEFAULT_MIRROR_PREFIXES) {
            val host = prefix.removePrefix("https://").removePrefix("http://").trimEnd('/')
            result.putIfAbsent("$prefix$rawGithubUrl", AppStrings.get(R.string.updater_source_mirror, "国内加速 (%1\$s)", host))
        }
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
     * Parses `MANIFEST.sha256` inside `sd-boot.zip`, extracting ONLY `.mod` entries under
     * `sd_card_files/mods/` mapped by their base `.mod` file name.
     */
    fun parseManifestModSha256(content: String): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        val lineRegex = Regex("^([0-9a-fA-F]{64})\\s+\\*?(.+)$")
        for (rawLine in content.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val match = lineRegex.matchEntire(line) ?: continue
            val hash = match.groupValues[1].lowercase()
            val relPath = match.groupValues[2].trim().replace('\\', '/')
            val modMatch = SD_BOOT_MOD_PATH_REGEX.matchEntire(relPath) ?: continue
            val modName = modMatch.groupValues[1]
            if (A7cPluginProtocol.validateModFileName(modName).isSuccess) {
                map[modName] = hash
            }
        }
        return map
    }

    /**
     * Parses the latest release tag and title from GitHub's `releases.atom` feed.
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

    /**
     * Prioritizes full `sd-boot.zip` (or `sd-boot-en.zip` when [preferEnglish] is true),
     * falling back to legacy `new-mods-only.zip` and non-optional `mods` archives.
     */
    fun selectCoreModsAssetName(
        assetNames: Collection<String>,
        preferEnglish: Boolean = false
    ): String? {
        fun isEnglishAsset(name: String): Boolean {
            val lower = name.lowercase()
            return lower.endsWith("-en.zip") || lower.endsWith("_en.zip") || lower.contains("-en.")
        }

        fun pickByLanguage(candidates: List<String>): String? {
            if (candidates.isEmpty()) return null
            val preferred = candidates.firstOrNull {
                if (preferEnglish) isEnglishAsset(it) else !isEnglishAsset(it)
            }
            return preferred ?: candidates.first()
        }

        val sdBootCandidates = assetNames.filter { name ->
            val lower = name.lowercase()
            lower.endsWith(".zip") && lower.contains("sd-boot")
        }
        pickByLanguage(sdBootCandidates)?.let { return it }

        val newModsCandidates = assetNames.filter { name ->
            val lower = name.lowercase()
            lower.endsWith(".zip") && lower.contains("new-mods-only")
        }
        pickByLanguage(newModsCandidates)?.let { return it }

        val genericModsCandidates = assetNames.filter { name ->
            val lower = name.lowercase()
            lower.endsWith(".zip") && lower.contains("mods") && !lower.contains("optional")
        }
        return pickByLanguage(genericModsCandidates)
    }

    /**
     * Discovers unified optional mod packs (`*-optional-mods.zip` introduced in v1.0+),
     * with fallback to legacy `*-optional-soft-skin.zip`.
     */
    fun selectOptionalModsAssetName(assetNames: Collection<String>): String? {
        return assetNames.firstOrNull { name ->
            val lower = name.lowercase()
            lower.endsWith(".zip") && lower.contains("optional-mods")
        } ?: assetNames.firstOrNull { name ->
            val lower = name.lowercase()
            lower.endsWith(".zip") && lower.contains("optional") && !lower.contains("zvc")
        } ?: assetNames.firstOrNull { name ->
            val lower = name.lowercase()
            lower.endsWith(".zip") && lower.contains("soft-skin")
        }
    }

    fun selectOptionalSoftSkinAssetName(assetNames: Collection<String>): String? {
        return selectOptionalModsAssetName(assetNames)
    }

    /**
     * Dynamically discovers all standalone ZVC look pack release assets (`a7c-zvc-pack-*.zip`).
     */
    fun selectZvcPackAssetNames(assetNames: Collection<String>): List<String> {
        return assetNames.filter { name ->
            val lower = name.lowercase()
            lower.startsWith("a7c-zvc-pack-") && lower.endsWith(".zip")
        }.sortedBy { it.lowercase() }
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
     * Safely extracts ONLY `.mod` files under `sd_card_files/mods/`, `MANIFEST.sha256`, and
     * `.bin` files under `sd_card_files/ZVC/` from an upstream `sd-boot.zip` archive in memory.
     *
     * Strictly ignores `payloads/`, `vendor_usb/`, scripts, and all other paths.
     * Enforces Zip-Slip blocking, SMOD v1/v2 content validation, and ZVLOOK01 header validation.
     */
    fun extractSdBootPackage(zipBytes: ByteArray): Result<ExtractedSdBootPackage> {
        return runCatching {
            val extractedMods = LinkedHashMap<String, ByteArray>()
            val extractedZvc = LinkedHashMap<String, ByteArray>()
            var manifestText: String? = null

            ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    try {
                        if (entry.isDirectory) continue
                        val rawEntryName = entry.name.replace('\\', '/')
                        if (rawEntryName.split('/').any { it == ".." }) {
                            throw IOException("检测到非法压缩包路径：$rawEntryName")
                        }

                        val modMatch = SD_BOOT_MOD_PATH_REGEX.matchEntire(rawEntryName)
                        if (modMatch != null) {
                            val baseName = modMatch.groupValues[1]
                            if (baseName.startsWith(".")) continue
                            val validName = A7cPluginProtocol.validateModFileName(baseName).getOrElse {
                                throw IOException("无效的插件文件名：$baseName")
                            }
                            val modBytes = readZipEntryBounded(zis, MAX_SINGLE_MOD_BYTES, validName)
                            A7cPluginProtocol.validateSmodContent(modBytes, validName).getOrThrow()
                            extractedMods[validName] = modBytes
                            continue
                        }

                        val zvcMatch = SD_BOOT_ZVC_PATH_REGEX.matchEntire(rawEntryName)
                        if (zvcMatch != null) {
                            val baseName = zvcMatch.groupValues[1]
                            if (baseName.startsWith(".")) continue
                            val validName = A7cPluginProtocol.validateBinImportFileName(baseName).getOrElse {
                                throw IOException("无效的滤镜包文件名：$baseName")
                            }
                            val binBytes = readZipEntryBounded(zis, MAX_SINGLE_ZVC_BYTES, validName)
                            A7cPluginProtocol.validateZvcBinContent(binBytes, validName).getOrThrow()
                            extractedZvc[validName] = binBytes
                            continue
                        }

                        if (manifestText == null && SD_BOOT_MANIFEST_PATH_REGEX.matches(rawEntryName)) {
                            val manifestBytes = readZipEntryBounded(zis, MAX_MANIFEST_BYTES, "MANIFEST.sha256")
                            manifestText = manifestBytes.toString(Charsets.UTF_8)
                        }
                    } finally {
                        zis.closeEntry()
                    }
                }
            }

            if (extractedMods.isEmpty()) {
                throw IOException("sd-boot 升级包内未找到 sd_card_files/mods/*.mod 插件文件")
            }

            // Build SHA-256 map from MANIFEST.sha256 (cross-checked against extracted bytes)
            val parsedManifest = manifestText?.let { parseManifestModSha256(it) }.orEmpty()
            val finalShaMap = LinkedHashMap<String, String>()
            for ((modName, bytes) in extractedMods) {
                val actualSha = sha256Hex(bytes)
                val manifestSha = parsedManifest.entries.firstOrNull { it.key.equals(modName, ignoreCase = true) }?.value
                if (manifestSha != null && manifestSha != actualSha) {
                    throw IOException("$modName 与包内 MANIFEST.sha256 哈希不一致")
                }
                finalShaMap[modName] = actualSha
            }

            ExtractedSdBootPackage(
                modFiles = extractedMods.entries.map { it.key to it.value },
                manifestModSha256 = finalShaMap,
                builtinZvcFiles = extractedZvc.entries.map { it.key to it.value }
            )
        }
    }

    /**
     * Safely extracts `.mod` files from a unified optional-mods zip archive (e.g.
     * `a7c-open-plugin-v1.0-optional-mods.zip` or legacy `optional-soft-skin.zip`) in memory.
     *
     * Resolves duplicate filenames across language directories (`zh/` vs `en/` vs neutral)
     * according to [preferEnglish], while enforcing Zip-Slip blocking and SMOD v1/v2 validation.
     */
    fun extractOptionalModsPackage(
        zipBytes: ByteArray,
        preferEnglish: Boolean = false
    ): Result<List<ExtractedOptionalMod>> {
        return runCatching {
            val bestByLower = LinkedHashMap<String, Pair<Int, ExtractedOptionalMod>>()
            ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    try {
                        if (entry.isDirectory) continue
                        val rawEntryName = entry.name.replace('\\', '/')
                        val segments = rawEntryName.split('/').filter { it.isNotEmpty() }
                        if (segments.any { it == ".." }) {
                            throw IOException("检测到非法压缩包路径：$rawEntryName")
                        }
                        val baseName = segments.lastOrNull().orEmpty()
                        if (baseName.isEmpty() || baseName.startsWith(".") || !baseName.lowercase().endsWith(".mod")) {
                            continue
                        }
                        val validName = A7cPluginProtocol.validateModFileName(baseName).getOrElse {
                            throw IOException("无效的插件文件名：$baseName")
                        }
                        val modBytes = readZipEntryBounded(zis, MAX_SINGLE_MOD_BYTES, validName)
                        A7cPluginProtocol.validateSmodContent(modBytes, validName).getOrThrow()

                        val dirSegments = segments.dropLast(1).map { it.lowercase() }
                        val langBucket = when {
                            dirSegments.any { it == "zh" || it == "zh-cn" || it == "zh_cn" || it == "cn" } -> "zh"
                            dirSegments.any { it == "en" || it == "en-us" || it == "en_us" } -> "en"
                            else -> null
                        }
                        val priority = if (preferEnglish) {
                            when (langBucket) {
                                "en" -> 3
                                null -> 2
                                else -> 1
                            }
                        } else {
                            when (langBucket) {
                                "zh" -> 3
                                null -> 2
                                else -> 1
                            }
                        }
                        val key = validName.lowercase()
                        val existing = bestByLower[key]
                        if (existing == null || priority > existing.first) {
                            bestByLower[key] = priority to ExtractedOptionalMod(
                                fileName = validName,
                                bytes = modBytes,
                                sha256 = sha256Hex(modBytes)
                            )
                        }
                    } finally {
                        zis.closeEntry()
                    }
                }
            }
            if (bestByLower.isEmpty()) {
                throw IOException("可选插件包内未找到任何有效的 .mod 插件文件")
            }
            bestByLower.values
                .map { it.second }
                .sortedBy { it.fileName.lowercase() }
        }
    }

    /**
     * Safely extracts `.mod` files from a standalone/optional mod zip archive (e.g. `optional-soft-skin.zip`
     * or legacy `new-mods-only.zip`) in memory, enforcing Zip-Slip and SMOD v1/v2 validation.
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
                        val modBytes = readZipEntryBounded(zis, MAX_SINGLE_MOD_BYTES, validName)
                        A7cPluginProtocol.validateSmodContent(modBytes, validName).getOrThrow()
                        extracted[validName] = modBytes
                    } finally {
                        zis.closeEntry()
                    }
                }
            }
            if (extracted.isEmpty()) {
                throw IOException("升级包内未找到任何有效的 .mod 插件文件")
            }
            extracted.entries.map { it.key to it.value }
        }
    }

    /**
     * Safely extracts `.bin` ZVC look packs from an `a7c-zvc-pack` zip archive in memory.
     * Supports both flat `.bin` and `ZVC/` subdirectory layouts, rejecting Zip-Slip and invalid `ZVLOOK01` files.
     */
    fun extractZvcBinEntriesFromZip(zipBytes: ByteArray): Result<List<Pair<String, ByteArray>>> {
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
                        val match = ZVC_PACK_BIN_PATH_REGEX.matchEntire(rawEntryName) ?: continue
                        val baseName = match.groupValues[1]
                        if (baseName.isEmpty() || baseName.startsWith(".")) continue
                        val validName = A7cPluginProtocol.validateBinImportFileName(baseName).getOrElse {
                            throw IOException("无效的滤镜包文件名：$baseName")
                        }
                        val binBytes = readZipEntryBounded(zis, MAX_SINGLE_ZVC_BYTES, validName)
                        A7cPluginProtocol.validateZvcBinContent(binBytes, validName).getOrThrow()
                        extracted[validName] = binBytes
                    } finally {
                        zis.closeEntry()
                    }
                }
            }
            if (extracted.isEmpty()) {
                throw IOException("滤镜压缩包内未找到任何有效的 ZVLOOK01 .bin 文件")
            }
            extracted.entries.map { it.key to it.value }
        }
    }

    /**
     * Compares installed SD card `mods/` `.mod` SHA-256 digests against the latest release manifest.
     * Separately identifies optional `SoftSkinMenu.mod` when present on card but not selected in this update,
     * and avoids flagging known optional modules (such as `OpenGate32.mod`) as obsolete legacy files.
     */
    fun compareInstalledMods(
        cardMods: List<PluginFileEntry>,
        remoteModSha256: Map<String, String>,
        includeOptionalSoftSkin: Boolean = false,
        optionalSoftSkinSha256: String? = null,
        selectedOptionalModNames: Set<String> = emptySet(),
        remoteOptionalModSha256: Map<String, String> = emptyMap(),
        knownOptionalModNames: Set<String> = emptySet()
    ): A7cModVersionComparison {
        val cardByLower = cardMods.associateBy { it.name.lowercase() }
        val targetMap = LinkedHashMap<String, String?>()
        for ((name, sha) in remoteModSha256) {
            targetMap[name] = sha.lowercase()
        }

        val optionalShaByLower = LinkedHashMap<String, Pair<String, String>>()
        for ((name, sha) in remoteOptionalModSha256) {
            optionalShaByLower[name.lowercase()] = name to sha.lowercase()
        }

        val effectiveSelectedLower = LinkedHashSet<String>()
        selectedOptionalModNames.forEach { effectiveSelectedLower.add(it.trim().lowercase()) }
        if (includeOptionalSoftSkin) {
            effectiveSelectedLower.add(A7cPluginProtocol.SOFT_SKIN_MOD_NAME.lowercase())
        }

        for (selLower in effectiveSelectedLower) {
            val alreadyTargeted = targetMap.keys.any { it.lowercase() == selLower }
            if (alreadyTargeted) continue
            val optEntry = optionalShaByLower[selLower]
            val targetName = optEntry?.first
                ?: selectedOptionalModNames.firstOrNull { it.trim().lowercase() == selLower }
                ?: if (selLower == A7cPluginProtocol.SOFT_SKIN_MOD_NAME.lowercase()) {
                    A7cPluginProtocol.SOFT_SKIN_MOD_NAME
                } else {
                    selLower
                }
            val expectedSha = optEntry?.second
                ?: if (selLower == A7cPluginProtocol.SOFT_SKIN_MOD_NAME.lowercase()) {
                    optionalSoftSkinSha256?.lowercase()
                } else {
                    null
                }
            targetMap[targetName] = expectedSha
        }

        val targetLowerSet = targetMap.keys.map { it.lowercase() }.toSet()
        val knownOptionalLower = (knownOptionalModNames + remoteOptionalModSha256.keys)
            .map { it.trim().lowercase() }
            .toSet()

        val updatesNeeded = mutableListOf<String>()
        val upToDate = mutableListOf<String>()

        for ((targetName, expectedSha) in targetMap) {
            val installed = cardByLower[targetName.lowercase()]
            if (installed == null) {
                updatesNeeded.add(targetName)
            } else if (expectedSha != null && installed.sha256.isNotEmpty() && installed.sha256.equals(expectedSha, ignoreCase = true)) {
                upToDate.add(targetName)
            } else {
                updatesNeeded.add(targetName)
            }
        }

        val obsoleteExtra = mutableListOf<String>()
        var optionalSoftSkinOnCard = false
        for (cardMod in cardMods) {
            val lower = cardMod.name.lowercase()
            if (lower in targetLowerSet) continue
            if (A7cPluginProtocol.isProtectedCoreMod(cardMod.name)) continue
            if (A7cPluginProtocol.isSoftSkinMod(cardMod.name)) {
                optionalSoftSkinOnCard = true
            } else if (lower in knownOptionalLower) {
                // Keep known optional add-on modules (e.g. OpenGate32.mod) out of obsolete cleanup list
                continue
            } else {
                obsoleteExtra.add(cardMod.name)
            }
        }

        val allLatest = remoteModSha256.isNotEmpty() && updatesNeeded.isEmpty()
        return A7cModVersionComparison(
            targetModNames = targetMap.keys.toList(),
            modulesToUpdate = updatesNeeded,
            upToDateModules = upToDate,
            obsoleteExtraMods = obsoleteExtra,
            optionalSoftSkinOnCard = optionalSoftSkinOnCard,
            isUpToDate = allLatest
        )
    }

    private fun readZipEntryBounded(zis: ZipInputStream, maxBytes: Int, fileName: String): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val n = zis.read(buf)
            if (n <= 0) break
            total += n
            if (total > maxBytes) {
                throw IOException("文件 $fileName 体积异常超出限制（上限 ${maxBytes / 1024} KiB）")
            }
            out.write(buf, 0, n)
        }
        return out.toByteArray()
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
 * Network client for checking and downloading `waisiwei17/sony-a7c-open-plugin` releases.
 *
 * Security model:
 * - `SHA256SUMS.txt` is fetched from official `github.com` FIRST; domestic mirrors are only used as
 *   a fallback and are explicitly surfaced to the user for confirmation before downloading binaries.
 * - All `.zip` downloads are strictly verified against SHA-256 and extracted in memory with Zip-Slip
 *   blocking and SMOD/ZVLOOK01 content validation.
 */
object A7cPluginUpdater {

    private const val CONNECT_TIMEOUT_MS = 4_000
    private const val READ_TIMEOUT_MS = 9_000
    private const val USER_AGENT = "CardPick-Android/2.6.1"
    internal const val MAX_MANIFEST_BYTES = 1 * 1024 * 1024
    internal const val MAX_ZIP_BYTES = 16 * 1024 * 1024

    internal class PayloadTooLargeException(message: String) : IOException(message)

    private data class CachedSdBoot(
        val tagName: String,
        val assetSha256: String,
        val extracted: ExtractedSdBootPackage,
        val downloadSourceLabel: String
    )

    private data class CachedOptionalMods(
        val tagName: String,
        val assetSha256: String,
        val preferEnglish: Boolean,
        val mods: List<ExtractedOptionalMod>,
        val downloadSourceLabel: String
    )

    @Volatile
    private var lastWorkingMirrorLabel: String? = null

    @Volatile
    private var cachedSdBoot: CachedSdBoot? = null

    @Volatile
    private var cachedOptionalMods: CachedOptionalMods? = null

    private fun prioritizeWorkingCandidate(candidates: List<Pair<String, String>>): List<Pair<String, String>> {
        val preferred = lastWorkingMirrorLabel ?: return candidates
        val idx = candidates.indexOfFirst { it.second == preferred }
        if (idx <= 0) return candidates
        return buildList(candidates.size) {
            add(candidates[idx])
            candidates.forEachIndexed { i, item -> if (i != idx) add(item) }
        }
    }

    suspend fun fetchLatestRelease(
        customMirrorPrefix: String = "",
        preferEnglish: Boolean = !AppStrings.isZh()
    ): Result<A7cRemoteRelease> =
        withContext(Dispatchers.IO) {
            runCatching {
                // Step 1: releases.atom (official first, fallback mirrors if blocked/timeout)
                val atomCandidates = A7cPluginUpdateParser.buildOfficialFirstUrls(
                    rawGithubUrl = A7cPluginUpdateParser.RELEASES_ATOM_URL,
                    customMirrorPrefix = customMirrorPrefix
                )
                val (atomBytes, atomSource, _) = fetchFirstInStrictOrder(atomCandidates)
                    ?: throw IOException(AppStrings.get(R.string.updater_err_network, "无法连接 GitHub 及加速节点，请检查网络或在设置中自定义加速源"))

                val (tag, title) = A7cPluginUpdateParser.parseLatestTagFromReleasesAtom(
                    atomBytes.toString(Charsets.UTF_8)
                ) ?: throw IOException("无法解析最新版本标签")

                // Step 2: SHA256SUMS.txt — STRICTLY tries official github.com FIRST
                val shaUrl = A7cPluginUpdateParser.releaseDownloadUrl(tag, "SHA256SUMS.txt")
                val shaCandidates = A7cPluginUpdateParser.buildOfficialFirstUrls(
                    rawGithubUrl = shaUrl,
                    customMirrorPrefix = customMirrorPrefix
                )
                val (shaBytes, shaSource, shaMatchedUrl) = fetchFirstInStrictOrder(shaCandidates)
                    ?: throw IOException("无法获取 $tag 的 SHA256SUMS.txt 校验清单")

                val sums = A7cPluginUpdateParser.parseSha256Sums(shaBytes.toString(Charsets.UTF_8))
                val coreName = A7cPluginUpdateParser.selectCoreModsAssetName(sums.keys, preferEnglish = preferEnglish)
                    ?: throw IOException("版本 $tag 中未找到 sd-boot.zip 升级包")
                val coreSha = sums[coreName]
                    ?: throw IOException("缺少 $coreName 的 SHA-256 校验值")

                val optionalName = A7cPluginUpdateParser.selectOptionalModsAssetName(sums.keys)
                val optionalAsset = optionalName?.let { opt ->
                    sums[opt]?.let { optSha ->
                        A7cRemoteAsset(
                            name = opt,
                            downloadUrl = A7cPluginUpdateParser.releaseDownloadUrl(tag, opt),
                            sha256 = optSha
                        )
                    }
                }

                val zvcPackAssets = A7cPluginUpdateParser.selectZvcPackAssetNames(sums.keys).mapNotNull { zvcName ->
                    sums[zvcName]?.let { zvcSha ->
                        A7cRemoteAsset(
                            name = zvcName,
                            downloadUrl = A7cPluginUpdateParser.releaseDownloadUrl(tag, zvcName),
                            sha256 = zvcSha
                        )
                    }
                }

                val isOfficial = shaMatchedUrl == shaUrl
                val baseRelease = A7cRemoteRelease(
                    tagName = tag,
                    title = title,
                    coreModsAsset = A7cRemoteAsset(
                        name = coreName,
                        downloadUrl = A7cPluginUpdateParser.releaseDownloadUrl(tag, coreName),
                        sha256 = coreSha
                    ),
                    optionalModsAsset = optionalAsset,
                    preferEnglishPackage = preferEnglish,
                    zvcPackAssets = zvcPackAssets,
                    sourceLabel = shaSource.ifBlank { atomSource },
                    checksumSourceLabel = shaSource,
                    isChecksumFromOfficialGitHub = isOfficial
                )

                // Reuse in-memory preloaded caches if same tag, sha256 & language preference
                val cached = cachedSdBoot
                val withCore = if (cached != null && cached.tagName == tag && cached.assetSha256 == coreSha) {
                    applyPreloadedSdBoot(baseRelease, cached.extracted, cached.downloadSourceLabel)
                } else {
                    baseRelease
                }
                val optCached = cachedOptionalMods
                if (optionalAsset != null &&
                    optCached != null &&
                    optCached.tagName == tag &&
                    optCached.assetSha256 == optionalAsset.sha256 &&
                    optCached.preferEnglish == preferEnglish
                ) {
                    applyPreloadedOptionalMods(withCore, optCached.mods)
                } else {
                    withCore
                }
            }
        }

    /**
     * Downloads, verifies SHA-256, and extracts `*-sd-boot.zip` (and best-effort `*-optional-mods.zip`,
     * ~15 KiB) into memory cache so CardPick can immediately compare per-file SHA-256 against SD card
     * `mods/`, list optional add-ons, and surface built-in ZVC packs without re-downloading.
     */
    suspend fun preloadAndVerifySdBootPackage(
        release: A7cRemoteRelease,
        customMirrorPrefix: String = "",
        onProgress: (String) -> Unit = {}
    ): Result<A7cRemoteRelease> = withContext(Dispatchers.IO) {
        runCatching {
            val cached = cachedSdBoot
            val withCore = if (cached != null &&
                cached.tagName == release.tagName &&
                cached.assetSha256 == release.coreModsAsset.sha256
            ) {
                applyPreloadedSdBoot(
                    release,
                    cached.extracted,
                    cached.downloadSourceLabel
                )
            } else {
                val asset = release.coreModsAsset
                onProgress(AppStrings.get(R.string.updater_prog_fetching, "正在拉取并校验 %1\$s…", asset.name))
                val candidates = A7cPluginUpdateParser.buildCandidateUrls(
                    rawGithubUrl = asset.downloadUrl,
                    customMirrorPrefix = customMirrorPrefix
                )
                val (zipBytes, source) = fetchFirstVerified(candidates, asset.sha256)
                    ?: throw IOException(AppStrings.get(R.string.updater_err_sha_failed, "下载或校验 %1\$s 失败，所有节点均未通过校验", asset.name))

                val extracted = if (asset.name.lowercase().contains("sd-boot")) {
                    A7cPluginUpdateParser.extractSdBootPackage(zipBytes).getOrThrow()
                } else {
                    val legacyMods = A7cPluginUpdateParser.extractModEntriesFromZip(zipBytes).getOrThrow()
                    val shaMap = legacyMods.associate { (name, bytes) -> name to A7cPluginUpdateParser.sha256Hex(bytes) }
                    ExtractedSdBootPackage(
                        modFiles = legacyMods,
                        manifestModSha256 = shaMap,
                        builtinZvcFiles = emptyList()
                    )
                }

                cachedSdBoot = CachedSdBoot(
                    tagName = release.tagName,
                    assetSha256 = asset.sha256,
                    extracted = extracted,
                    downloadSourceLabel = source
                )
                applyPreloadedSdBoot(release, extracted, source)
            }

            // Best-effort preload unified optional-mods.zip (~15 KiB) so checkboxes show every available add-on
            val optAsset = withCore.optionalModsAsset ?: return@runCatching withCore
            val optCached = cachedOptionalMods
            if (optCached != null &&
                optCached.tagName == withCore.tagName &&
                optCached.assetSha256 == optAsset.sha256 &&
                optCached.preferEnglish == withCore.preferEnglishPackage
            ) {
                return@runCatching applyPreloadedOptionalMods(withCore, optCached.mods)
            }

            val loadedOpt = runCatching {
                val optCandidates = A7cPluginUpdateParser.buildCandidateUrls(
                    rawGithubUrl = optAsset.downloadUrl,
                    customMirrorPrefix = customMirrorPrefix
                )
                val (optBytes, optSource) = fetchFirstVerified(optCandidates, optAsset.sha256) ?: return@runCatching null
                val optMods = A7cPluginUpdateParser.extractOptionalModsPackage(
                    zipBytes = optBytes,
                    preferEnglish = withCore.preferEnglishPackage
                ).getOrNull() ?: return@runCatching null
                cachedOptionalMods = CachedOptionalMods(
                    tagName = withCore.tagName,
                    assetSha256 = optAsset.sha256,
                    preferEnglish = withCore.preferEnglishPackage,
                    mods = optMods,
                    downloadSourceLabel = optSource
                )
                optMods
            }.getOrNull()

            if (loadedOpt != null) {
                applyPreloadedOptionalMods(withCore, loadedOpt)
            } else {
                withCore
            }
        }
    }

    suspend fun downloadAndVerifyModPackages(
        release: A7cRemoteRelease,
        selectedOptionalModNames: Set<String> = emptySet(),
        customMirrorPrefix: String = "",
        onProgress: (String) -> Unit = {}
    ): Result<DownloadedModBundle> = withContext(Dispatchers.IO) {
        runCatching {
            // 1. Reuse cached sd-boot package or fetch & verify now
            val preloaded = preloadAndVerifySdBootPackage(
                release = release,
                customMirrorPrefix = customMirrorPrefix,
                onProgress = onProgress
            ).getOrThrow()
            val coreBundle = cachedSdBoot?.takeIf {
                it.tagName == preloaded.tagName && it.assetSha256 == preloaded.coreModsAsset.sha256
            } ?: throw IOException("核心插件包缓存异常，请重试")

            val allMods = LinkedHashMap<String, ByteArray>()
            for ((modName, modBytes) in coreBundle.extracted.modFiles) {
                allMods[modName] = modBytes
            }
            var lastSource = coreBundle.downloadSourceLabel

            // 2. Optionally fetch, verify, and merge ONLY the user-selected optional modules
            val wantedLower = selectedOptionalModNames
                .map { it.trim().lowercase() }
                .filter { it.isNotEmpty() }
                .toSet()
            val optAsset = release.optionalModsAsset
            if (wantedLower.isNotEmpty() && optAsset != null) {
                val cachedOpt = cachedOptionalMods?.takeIf {
                    it.tagName == release.tagName &&
                        it.assetSha256 == optAsset.sha256 &&
                        it.preferEnglish == release.preferEnglishPackage
                }
                val optMods = if (cachedOpt != null) {
                    lastSource = cachedOpt.downloadSourceLabel
                    cachedOpt.mods
                } else {
                    onProgress(AppStrings.get(R.string.updater_prog_downloading, "正在下载 %1\$s…", optAsset.name))
                    val candidates = A7cPluginUpdateParser.buildCandidateUrls(
                        rawGithubUrl = optAsset.downloadUrl,
                        customMirrorPrefix = customMirrorPrefix
                    )
                    val (zipBytes, source) = fetchFirstVerified(candidates, optAsset.sha256)
                        ?: throw IOException(AppStrings.get(R.string.updater_err_sha_failed, "下载或校验 %1\$s 失败，所有节点均未通过校验", optAsset.name))
                    lastSource = source
                    onProgress(AppStrings.get(R.string.updater_prog_extracting, "校验通过，正在解压 %1\$s…", optAsset.name))
                    val extracted = A7cPluginUpdateParser.extractOptionalModsPackage(
                        zipBytes = zipBytes,
                        preferEnglish = release.preferEnglishPackage
                    ).getOrThrow()
                    cachedOptionalMods = CachedOptionalMods(
                        tagName = release.tagName,
                        assetSha256 = optAsset.sha256,
                        preferEnglish = release.preferEnglishPackage,
                        mods = extracted,
                        downloadSourceLabel = source
                    )
                    extracted
                }

                val matched = optMods.filter { it.fileName.lowercase() in wantedLower }
                val matchedLower = matched.map { it.fileName.lowercase() }.toSet()
                val missing = selectedOptionalModNames.filter { it.trim().lowercase() !in matchedLower }
                if (missing.isNotEmpty()) {
                    throw IOException("可选插件包中未找到：${missing.joinToString("、")}")
                }
                for (optMod in matched) {
                    allMods[optMod.fileName] = optMod.bytes
                }
            }

            DownloadedModBundle(
                tagName = release.tagName,
                modFiles = allMods.entries.map { it.key to it.value },
                sourceLabel = lastSource
            )
        }
    }

    /**
     * Resolves `.bin` files for an online ZVC look pack (either from cached `sd-boot.zip` or by
     * downloading & SHA-256 verifying an upstream `a7c-zvc-pack-*.zip`).
     */
    suspend fun downloadAndVerifyZvcPack(
        release: A7cRemoteRelease,
        pack: A7cOnlineZvcPack,
        customMirrorPrefix: String = "",
        onProgress: (String) -> Unit = {}
    ): Result<Pair<List<Pair<String, ByteArray>>, String>> = withContext(Dispatchers.IO) {
        runCatching {
            if (pack.isBuiltinFromSdBoot) {
                preloadAndVerifySdBootPackage(release, customMirrorPrefix, onProgress).getOrThrow()
                val cached = cachedSdBoot?.takeIf {
                    it.tagName == release.tagName && it.assetSha256 == release.coreModsAsset.sha256
                } ?: throw IOException("内置滤镜包缓存异常，请重试")
                val wantedLower = pack.knownFileNames.map { it.lowercase() }.toSet()
                val matched = cached.extracted.builtinZvcFiles.filter { (name, _) ->
                    wantedLower.isEmpty() || name.lowercase() in wantedLower
                }
                if (matched.isEmpty()) {
                    throw IOException("在 ${release.tagName} 中未找到对应内置滤镜文件")
                }
                return@runCatching matched to cached.downloadSourceLabel
            }

            val asset = pack.remoteAsset ?: throw IOException("缺少在线滤镜包资产信息")
            onProgress(AppStrings.get(R.string.updater_prog_downloading, "正在下载 %1\$s…", asset.name))
            val candidates = A7cPluginUpdateParser.buildCandidateUrls(
                rawGithubUrl = asset.downloadUrl,
                customMirrorPrefix = customMirrorPrefix
            )
            val (zipBytes, source) = fetchFirstVerified(candidates, asset.sha256)
                ?: throw IOException(AppStrings.get(R.string.updater_err_sha_failed, "下载或校验 %1\$s 失败，所有节点均未通过校验", asset.name))
            onProgress(AppStrings.get(R.string.updater_prog_extracting, "校验通过，正在解压 %1\$s…", asset.name))
            val bins = A7cPluginUpdateParser.extractZvcBinEntriesFromZip(zipBytes).getOrThrow()
            bins to source
        }
    }

    private fun applyPreloadedSdBoot(
        release: A7cRemoteRelease,
        extracted: ExtractedSdBootPackage,
        downloadSource: String
    ): A7cRemoteRelease {
        val zvcEntries = extracted.builtinZvcFiles.map { (name, bytes) ->
            A7cOnlineZvcEntry(
                fileName = name,
                sizeBytes = bytes.size.toLong(),
                sha256 = A7cPluginUpdateParser.sha256Hex(bytes)
            )
        }
        return release.copy(
            manifestModSha256 = extracted.manifestModSha256,
            builtinZvcEntries = zvcEntries,
            isSdBootPreloaded = true,
            sdBootDownloadSourceLabel = downloadSource
        )
    }

    private fun applyPreloadedOptionalMods(
        release: A7cRemoteRelease,
        mods: List<ExtractedOptionalMod>
    ): A7cRemoteRelease {
        return release.copy(
            optionalModEntries = mods.map {
                A7cOptionalModEntry(
                    fileName = it.fileName,
                    sizeBytes = it.bytes.size.toLong(),
                    sha256 = it.sha256,
                    isSoftSkin = it.isSoftSkin
                )
            }
        )
    }

    private fun fetchFirstInStrictOrder(
        candidates: List<Pair<String, String>>,
        maxBytes: Int = MAX_MANIFEST_BYTES
    ): Triple<ByteArray, String, String>? {
        for ((url, label) in candidates) {
            val data = runCatching { httpGetBytes(url, maxBytes) }.getOrNull()
            if (data != null && data.isNotEmpty()) {
                return Triple(data, label, url)
            }
        }
        return null
    }

    private fun fetchFirstVerified(
        candidates: List<Pair<String, String>>,
        expectedSha256: String,
        maxBytes: Int = MAX_ZIP_BYTES
    ): Pair<ByteArray, String>? {
        for ((url, label) in prioritizeWorkingCandidate(candidates)) {
            val data = runCatching { httpGetBytes(url, maxBytes) }.getOrNull() ?: continue
            if (A7cPluginUpdateParser.verifySha256(data, expectedSha256)) {
                lastWorkingMirrorLabel = label
                return data to label
            }
        }
        return null
    }

    internal fun readBoundedBytes(input: InputStream, maxBytes: Int): ByteArray {
        require(maxBytes > 0) { "maxBytes must be positive" }
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            total += n
            if (total > maxBytes) {
                throw PayloadTooLargeException("响应体超过允许上限 ($maxBytes bytes)")
            }
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun httpGetBytes(urlStr: String, maxBytes: Int): ByteArray {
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
            val declaredLen = conn.contentLengthLong
            if (declaredLen > maxBytes) {
                throw PayloadTooLargeException("响应体超过允许上限 ($maxBytes bytes)")
            }
            conn.inputStream.use { input ->
                readBoundedBytes(input, maxBytes)
            }
        } finally {
            conn.disconnect()
        }
    }
}
