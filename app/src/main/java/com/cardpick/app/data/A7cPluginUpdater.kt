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

enum class A7cReleaseWriteGate {
    ALLOWED,
    ALLOWED_WITH_BASE_REMINDER,
    BLOCKED_BASE_UPGRADE_REQUIRED
}

data class A7cOnlineZvcPack(
    val id: String,
    val displayName: String,
    val description: String,
    val isBuiltinFromSdBoot: Boolean,
    val remoteAsset: A7cRemoteAsset? = null,
    val knownFileNames: List<String> = emptyList(),
    val sizeBytes: Long = 0L,
    val isUniversalForFw203: Boolean = false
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

data class A7cExperimentalModSpec(
    val id: String,
    val fileName: String,
    val readmeRepoPath: String,
    val defaultModRepoPathZh: String,
    val defaultModRepoPathEn: String = defaultModRepoPathZh,
    val defaultSizeBytesZh: Long,
    val defaultSizeBytesEn: Long = defaultSizeBytesZh,
    val defaultSha256Zh: String,
    val defaultSha256En: String = defaultSha256Zh,
    val extraValidSha256s: Set<String> = emptySet(),
    val isSoftSkin: Boolean = A7cPluginProtocol.isSoftSkinMod(fileName)
) {
    fun defaultModRepoPath(preferEnglish: Boolean): String =
        if (preferEnglish) defaultModRepoPathEn else defaultModRepoPathZh

    fun defaultSizeBytes(preferEnglish: Boolean): Long =
        if (preferEnglish) defaultSizeBytesEn else defaultSizeBytesZh

    fun defaultSha256(preferEnglish: Boolean): String =
        if (preferEnglish) defaultSha256En else defaultSha256Zh
}

data class A7cExperimentalModNotice(
    val id: String,
    val fileName: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val expectedSha256: String,
    val validInstalledSha256s: Set<String>,
    val warningSummary: String,
    val noticeBody: String,
    val isFromOnlineReadme: Boolean,
    val isNoticeFromOfficialGitHub: Boolean,
    val noticeSourceLabel: String,
    val readmeWebUrl: String,
    val preferEnglish: Boolean = false,
    val isSoftSkin: Boolean = A7cPluginProtocol.isSoftSkinMod(fileName),
    val firmwareChannel: A7cFirmwareChannel = A7cFirmwareChannel.FW_200,
    val isFromOptionalZip: Boolean = false
) {
    fun matchesInstalledSha256(cardSha256: String): Boolean {
        if (cardSha256.isBlank()) return false
        val lower = cardSha256.trim().lowercase()
        return lower == expectedSha256.lowercase() ||
            validInstalledSha256s.any { it.equals(lower, ignoreCase = true) }
    }
}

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
    val sdBootDownloadSourceLabel: String = "",
    val firmwareChannel: A7cFirmwareChannel = A7cFirmwareChannel.FW_200,
    val writeGate: A7cReleaseWriteGate = A7cReleaseWriteGate.ALLOWED,
    val writeGateReason: String = "",
    val releaseWebUrl: String = "",
    val isChineseOnlyVerified: Boolean = false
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
     * FW 2.03 release tags verified for direct SD-card-only updates without base-loader changes.
     * Newer tags go through automatic 3-signal base-loader verification before allowing writes.
     */
    val VERIFIED_FW203_TAGS: Set<String> = setOf("v1.2.0")

    /**
     * Built-in registry of notice-first experimental mods hosted in `main/experimental/`
     * (FW 2.00 upstream).
     */
    val KNOWN_EXPERIMENTAL_MODS: List<A7cExperimentalModSpec> = listOf(
        A7cExperimentalModSpec(
            id = "open_gate_32",
            fileName = "OpenGate32.mod",
            readmeRepoPath = "experimental/open_gate_fw200/README.md",
            defaultModRepoPathZh = "experimental/open_gate_fw200/zh/OpenGate32.mod",
            defaultModRepoPathEn = "experimental/open_gate_fw200/en/OpenGate32.mod",
            defaultSizeBytesZh = 7_036L,
            defaultSizeBytesEn = 7_020L,
            defaultSha256Zh = "ece9dd1d58488da03de7d7191b29a6c252a349f0f43d0412cb7ebf5114674e0b",
            defaultSha256En = "0aabebf44edd8f039ca95a49df43d16df94758dd70c2f22247b1329bd8fe5fe4"
        ),
        A7cExperimentalModSpec(
            id = "soft_skin_menu",
            fileName = "SoftSkinMenu.mod",
            readmeRepoPath = "experimental/soft_skin_menu_fw200/README.md",
            defaultModRepoPathZh = "experimental/soft_skin_menu_fw200/SoftSkinMenu.mod",
            defaultSizeBytesZh = 288L,
            defaultSha256Zh = "cb01b0365fe550f776161b5c57c140f173916a4b2cb8d975db6436a92ca48931",
            isSoftSkin = true
        ),
        A7cExperimentalModSpec(
            id = "native_t",
            fileName = "NativeT.mod",
            readmeRepoPath = "experimental/remote_transfer_fw200/README.md",
            defaultModRepoPathZh = "experimental/remote_transfer_fw200/NativeT.mod",
            defaultSizeBytesZh = 16_864L,
            defaultSha256Zh = "907e526c0c12eec9da272fca86107d06523558754073e22a2a95ef2ecf8ce369",
            // NativeT writes 1 preference byte (0x04 OFF -> 0x0C ON) on camera; both hashes are valid installed states
            extraValidSha256s = setOf("2140cc6902c95170e5fa056caaf4a35e97ae58d219412c653ee927b4b393db5f")
        )
    )

    /**
     * Built-in registry of FW 2.03 optional mods (`optional-mods-FW2.03.zip`).
     * Note: `NativeT.mod` is NOT available on FW 2.03 and is intentionally excluded.
     */
    val KNOWN_FW203_OPTIONAL_MODS: List<A7cExperimentalModSpec> = listOf(
        A7cExperimentalModSpec(
            id = "open_gate_32",
            fileName = "OpenGate32.mod",
            readmeRepoPath = "docs/V120_OPTIONAL.md",
            defaultModRepoPathZh = "mods/OpenGate32.mod",
            defaultSizeBytesZh = 7_548L,
            defaultSha256Zh = "0699c64353e79cf67f9be107f3f6d8a78aded756b3435cd2abf613b619606c9e"
        ),
        A7cExperimentalModSpec(
            id = "soft_skin_menu",
            fileName = "SoftSkinMenu.mod",
            readmeRepoPath = "docs/V120_OPTIONAL.md",
            defaultModRepoPathZh = "mods/SoftSkinMenu.mod",
            defaultSizeBytesZh = 304L,
            defaultSha256Zh = "03a9983b75fee15fa342414f2a43e5e77ce7eaf27ec7b19f9dc632c22e56f181",
            isSoftSkin = true
        )
    )

    fun knownExperimentalModsFor(channel: A7cFirmwareChannel): List<A7cExperimentalModSpec> {
        return when (channel) {
            A7cFirmwareChannel.FW_200 -> KNOWN_EXPERIMENTAL_MODS
            A7cFirmwareChannel.FW_203 -> KNOWN_FW203_OPTIONAL_MODS
        }
    }

    fun rawMainFileUrl(repoPath: String, channel: A7cFirmwareChannel = A7cFirmwareChannel.FW_200): String {
        return channel.rawMainFileUrl(repoPath)
    }

    fun blobMainWebUrl(repoPath: String, channel: A7cFirmwareChannel = A7cFirmwareChannel.FW_200): String {
        return channel.blobMainWebUrl(repoPath)
    }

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

    private val SD_BOOT_MOD_PATH_REGEX = Regex("^(?:[^/]+/)?sd_card_files/mods/([^/]+\\.mod)$", RegexOption.IGNORE_CASE)
    private val SD_BOOT_ZVC_PATH_REGEX = Regex("^(?:[^/]+/)?sd_card_files/zvc/([^/]+\\.bin)$", RegexOption.IGNORE_CASE)
    // Root-only manifest patterns (allow at most one top-level folder, NEVER recursive into upstream/ or nested dirs)
    private val ROOT_MANIFEST_PATH_REGEX = Regex("^(?:([^/]+)/)?manifest\\.sha256$", RegexOption.IGNORE_CASE)
    private val ROOT_SHA256SUMS_PATH_REGEX = Regex("^(?:([^/]+)/)?sha256sums\\.txt$", RegexOption.IGNORE_CASE)
    private val FW203_MODS_PATH_REGEX = Regex("^(?:([^/]+)/)?mods/([^/]+\\.mod)$", RegexOption.IGNORE_CASE)
    private val ZVC_PACK_BIN_PATH_REGEX = Regex("^(?:(?:.+/)?zvc/)?([^/]+\\.bin)$", RegexOption.IGNORE_CASE)

    fun releaseDownloadUrl(
        tag: String,
        fileName: String,
        channel: A7cFirmwareChannel = A7cFirmwareChannel.FW_200
    ): String {
        return channel.releaseDownloadUrl(tag, fileName)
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
     * Parses root `SHA256SUMS.txt` inside FW 2.03 `all-mods` / `optional-mods` zip archives,
     * extracting ONLY `.mod` entries under `mods/<Name>.mod`.
     */
    fun parseFw203RootSha256SumsMods(content: String): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        val lineRegex = Regex("^([0-9a-fA-F]{64})\\s+\\*?(.+)$")
        for (rawLine in content.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val match = lineRegex.matchEntire(line) ?: continue
            val hash = match.groupValues[1].lowercase()
            val relPath = match.groupValues[2].trim().replace('\\', '/').removePrefix("./")
            val modMatch = FW203_MODS_PATH_REGEX.matchEntire(relPath) ?: continue
            val leadingDir = modMatch.groupValues[1]
            if (leadingDir.equals("upstream", ignoreCase = true)) continue
            val modName = modMatch.groupValues[2]
            if (A7cPluginProtocol.validateModFileName(modName).isSuccess) {
                map[modName] = hash
            }
        }
        return map
    }

    /**
     * Parses the latest release tag, title, and HTML/text content from GitHub's `releases.atom` feed.
     */
    fun parseLatestEntryFromReleasesAtom(atomXml: String): Triple<String, String, String>? {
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

        val rawContent = Regex("<content\\b[^>]*>([\\s\\S]*?)</content>", RegexOption.IGNORE_CASE)
            .find(entryBody)?.groupValues?.get(1)?.trim().orEmpty()
        val plainContent = decodeBasicXmlEntities(rawContent)
            .replace(Regex("<[^>]+>"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return Triple(tag, decodedTitle, plainContent)
    }

    /**
     * Parses the latest release tag and title from GitHub's `releases.atom` feed.
     */
    fun parseLatestTagFromReleasesAtom(atomXml: String): Pair<String, String>? {
        val triple = parseLatestEntryFromReleasesAtom(atomXml) ?: return null
        return triple.first to triple.second
    }

    /**
     * Evaluates whether a FW 2.03 release is safe for SD-card-only phone updates:
     * - Verified tags (e.g. `v1.2.0`) with `all-mods-zh-FW2.03.zip` -> [A7cReleaseWriteGate.ALLOWED]
     * - Newer tags missing `all-mods-zh-FW2.03.zip` or mentioning mandatory base-loader upgrade -> [A7cReleaseWriteGate.BLOCKED_BASE_UPGRADE_REQUIRED]
     * - Newer tags passing structural & release-note checks -> [A7cReleaseWriteGate.ALLOWED_WITH_BASE_REMINDER]
     */
    fun evaluateFw203ReleaseWriteGate(
        tagName: String,
        assetNames: Collection<String>,
        releaseNotesText: String = ""
    ): Pair<A7cReleaseWriteGate, String> {
        val hasAllModsZh = selectCoreModsAssetName(
            assetNames = assetNames,
            preferEnglish = false,
            channel = A7cFirmwareChannel.FW_203
        ) != null
        if (!hasAllModsZh) {
            return A7cReleaseWriteGate.BLOCKED_BASE_UPGRADE_REQUIRED to AppStrings.get(
                R.string.plugin_fw203_gate_missing_all_mods,
                "版本 %1\$s 未提供纯读卡器中文全量包（all-mods-zh-FW2.03.zip），可能涉及机身底座变动，已暂停写卡",
                tagName
            )
        }
        if (VERIFIED_FW203_TAGS.any { it.equals(tagName.trim(), ignoreCase = true) }) {
            return A7cReleaseWriteGate.ALLOWED to ""
        }

        // Strip known benign/negated phrases before scanning for mandatory base-loader upgrade signals
        val sanitizedNotes = releaseNotesText
            .replace("无需重装底座", "")
            .replace("无需更新底座", "")
            .replace("不改变机身底座", "")
            .replace("保留原底座", "")
            .replace("底座和插件未变", "")
            .replace("可按需更新底座", "")
            .replace("按需更新底座", "")
            .replace("no boot shell changes", "", ignoreCase = true)
            .replace("no reinstall needed", "", ignoreCase = true)
            .replace("without reinstalling base", "", ignoreCase = true)

        val highRiskSignals = listOf(
            "必须更新底座",
            "强制更新底座",
            "需重装底座",
            "需要重装底座",
            "需要更新底座",
            "重新安装底座",
            "底座不兼容",
            "仅限电脑安装",
            "仅支持电脑安装",
            "must update base",
            "requires base",
            "reinstall boot shell",
            "boot shell required",
            "incompatible boot shell"
        )
        val hitSignal = highRiskSignals.firstOrNull { sig ->
            sanitizedNotes.contains(sig, ignoreCase = true)
        }
        if (hitSignal != null) {
            return A7cReleaseWriteGate.BLOCKED_BASE_UPGRADE_REQUIRED to AppStrings.get(
                R.string.plugin_fw203_gate_base_required,
                "检测到 %1\$s 发布说明包含「%2\$s」，可能要求电脑升级机身底座，已暂停手机写卡",
                tagName,
                hitSignal
            )
        }

        return A7cReleaseWriteGate.ALLOWED_WITH_BASE_REMINDER to AppStrings.get(
            R.string.plugin_fw203_gate_unverified_reminder,
            "%1\$s 为新发布版本：已通过全量包结构与发布说明自动检验，写入前请再次确认无需电脑升级机身底座",
            tagName
        )
    }

    /**
     * Selects the core mods archive asset for the given [channel]:
     * - [A7cFirmwareChannel.FW_200]: prioritizes `sd-boot.zip` (or `sd-boot-en.zip` when [preferEnglish]),
     *   falling back to legacy `new-mods-only.zip` and non-optional `mods` archives.
     * - [A7cFirmwareChannel.FW_203]: ALWAYS selects hardware-verified Chinese `*-all-mods-zh-FW2.03.zip`
     *   (never selects `-en-` simulation builds or `update-only` incremental zips).
     */
    fun selectCoreModsAssetName(
        assetNames: Collection<String>,
        preferEnglish: Boolean = false,
        channel: A7cFirmwareChannel = A7cFirmwareChannel.FW_200
    ): String? {
        if (channel == A7cFirmwareChannel.FW_203) {
            return assetNames.firstOrNull { name ->
                val lower = name.lowercase()
                lower.endsWith(".zip") &&
                    lower.contains("all-mods") &&
                    lower.contains("-zh-") &&
                    lower.contains("fw2.03") &&
                    !lower.contains("-en-") &&
                    !lower.contains("optional") &&
                    !lower.contains("update-only")
            }
        }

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

                        val manifestMatch = ROOT_MANIFEST_PATH_REGEX.matchEntire(rawEntryName)
                        if (manifestText == null && manifestMatch != null) {
                            val leadingDir = manifestMatch.groupValues[1]
                            if (!leadingDir.equals("upstream", ignoreCase = true)) {
                                val manifestBytes = readZipEntryBounded(zis, MAX_MANIFEST_BYTES, "MANIFEST.sha256")
                                manifestText = manifestBytes.toString(Charsets.UTF_8)
                            }
                        }
                    } finally {
                        zis.closeEntry()
                    }
                }
            }

            if (extractedMods.isEmpty()) {
                throw IOException("sd-boot 升级包内未找到 sd_card_files/mods/*.mod 插件文件")
            }

            // Build SHA-256 map from root MANIFEST.sha256 (cross-checked against extracted bytes)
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
     * Strictly extracts a FW 2.03 mods archive (`all-mods-zh-FW2.03.zip` or `sd-boot-FW2.03.zip`).
     *
     * Security rules per `sony-a7c-fw203-adapter#7`:
     * - NEVER searches manifests recursively (`upstream/MANIFEST.sha256` is explicitly ignored).
     * - Accepts ONLY root-level `SHA256SUMS.txt` (mapping `mods/<Name>.mod`) or root-level
     *   `MANIFEST.sha256` (mapping `sd_card_files/mods/<Name>.mod`).
     * - Fails immediately if the root manifest is missing or ANY extracted `.mod` fails SHA-256
     *   or SMOD v1/v2 validation, or if `OpenGateCheck.mod` is present.
     */
    fun extractFw203ModsPackage(zipBytes: ByteArray): Result<ExtractedSdBootPackage> {
        return runCatching {
            val extractedMods = LinkedHashMap<String, ByteArray>()
            var rootSha256SumsText: String? = null
            var rootManifestText: String? = null

            ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    try {
                        if (entry.isDirectory) continue
                        val rawEntryName = entry.name.replace('\\', '/').removePrefix("./")
                        if (rawEntryName.split('/').any { it == ".." }) {
                            throw IOException("检测到非法压缩包路径：$rawEntryName")
                        }
                        // Never touch anything under upstream/ (FW 2.00 reference files)
                        val segments = rawEntryName.split('/').filter { it.isNotEmpty() }
                        if (segments.any { it.equals("upstream", ignoreCase = true) }) continue

                        val rootShaMatch = ROOT_SHA256SUMS_PATH_REGEX.matchEntire(rawEntryName)
                        if (rootSha256SumsText == null && rootShaMatch != null) {
                            rootSha256SumsText = readZipEntryBounded(zis, MAX_MANIFEST_BYTES, "SHA256SUMS.txt")
                                .toString(Charsets.UTF_8)
                            continue
                        }
                        val rootManifestMatch = ROOT_MANIFEST_PATH_REGEX.matchEntire(rawEntryName)
                        if (rootManifestText == null && rootManifestMatch != null) {
                            rootManifestText = readZipEntryBounded(zis, MAX_MANIFEST_BYTES, "MANIFEST.sha256")
                                .toString(Charsets.UTF_8)
                            continue
                        }

                        val modMatch = FW203_MODS_PATH_REGEX.matchEntire(rawEntryName)
                            ?: SD_BOOT_MOD_PATH_REGEX.matchEntire(rawEntryName)
                        if (modMatch != null) {
                            val baseName = modMatch.groupValues.last()
                            if (baseName.startsWith(".")) continue
                            val validName = A7cPluginProtocol.validateModFileName(baseName).getOrElse { err ->
                                throw IOException(err.message ?: "无效的插件文件名：$baseName")
                            }
                            val modBytes = readZipEntryBounded(zis, MAX_SINGLE_MOD_BYTES, validName)
                            A7cPluginProtocol.validateSmodContent(modBytes, validName).getOrThrow()
                            extractedMods[validName] = modBytes
                        }
                    } finally {
                        zis.closeEntry()
                    }
                }
            }

            if (extractedMods.isEmpty()) {
                throw IOException("FW 2.03 升级包内未找到有效的 mods/*.mod 插件文件")
            }

            val parsedManifest = when {
                rootSha256SumsText != null -> parseFw203RootSha256SumsMods(rootSha256SumsText!!)
                rootManifestText != null -> parseManifestModSha256(rootManifestText!!)
                else -> throw IOException("FW 2.03 升级包根目录缺少 SHA256SUMS.txt / MANIFEST.sha256 校验清单，已中止")
            }
            if (parsedManifest.isEmpty()) {
                throw IOException("FW 2.03 根目录校验清单中未解析到有效的 .mod 条目，已中止")
            }

            val finalShaMap = LinkedHashMap<String, String>()
            for ((modName, bytes) in extractedMods) {
                val actualSha = sha256Hex(bytes)
                val expectedSha = parsedManifest.entries.firstOrNull { it.key.equals(modName, ignoreCase = true) }?.value
                    ?: throw IOException("$modName 不在压缩包根目录校验清单中，已中止")
                if (expectedSha != actualSha) {
                    throw IOException("$modName 与根目录校验清单哈希不一致，已中止")
                }
                finalShaMap[modName] = actualSha
            }
            // Ensure no manifest-declared mod is missing from the zip
            for (expectedName in parsedManifest.keys) {
                if (finalShaMap.keys.none { it.equals(expectedName, ignoreCase = true) }) {
                    throw IOException("升级包缺少清单声明的模块：$expectedName")
                }
            }

            ExtractedSdBootPackage(
                modFiles = extractedMods.entries.map { it.key to it.value },
                manifestModSha256 = finalShaMap,
                builtinZvcFiles = emptyList()
            )
        }
    }

    /**
     * Strictly extracts optional `.mod` files from `a7c-open-plugin-v*-optional-mods-FW2.03.zip`,
     * verifying each module against the ZIP root `SHA256SUMS.txt` (`mods/<Name>.mod`).
     */
    fun extractFw203OptionalModsPackage(zipBytes: ByteArray): Result<List<ExtractedOptionalMod>> {
        return extractFw203ModsPackage(zipBytes).map { pkg ->
            pkg.modFiles.map { (name, bytes) ->
                ExtractedOptionalMod(
                    fileName = name,
                    bytes = bytes,
                    sha256 = pkg.manifestModSha256[name] ?: sha256Hex(bytes)
                )
            }.sortedBy { it.fileName.lowercase() }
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
        val knownOptionalLower = (knownOptionalModNames + remoteOptionalModSha256.keys + A7cPluginProtocol.EXPERIMENTAL_MOD_NAMES)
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

    fun buildFallbackExperimentalNotice(
        spec: A7cExperimentalModSpec,
        preferEnglish: Boolean = false
    ): A7cExperimentalModNotice {
        val defaultSha = spec.defaultSha256(preferEnglish).lowercase()
        val validHashes = linkedSetOf(defaultSha).apply {
            add(spec.defaultSha256Zh.lowercase())
            add(spec.defaultSha256En.lowercase())
            spec.extraValidSha256s.forEach { add(it.lowercase()) }
        }
        val (warning, body) = fallbackNoticeCopy(spec.id, preferEnglish)
        return A7cExperimentalModNotice(
            id = spec.id,
            fileName = spec.fileName,
            downloadUrl = rawMainFileUrl(spec.defaultModRepoPath(preferEnglish)),
            sizeBytes = spec.defaultSizeBytes(preferEnglish),
            expectedSha256 = defaultSha,
            validInstalledSha256s = validHashes,
            warningSummary = warning,
            noticeBody = body,
            isFromOnlineReadme = false,
            isNoticeFromOfficialGitHub = false,
            noticeSourceLabel = "",
            readmeWebUrl = blobMainWebUrl(spec.readmeRepoPath),
            preferEnglish = preferEnglish,
            isSoftSkin = spec.isSoftSkin
        )
    }

    /**
     * Parses an upstream `experimental/<dir>/README.md` into a structured [A7cExperimentalModNotice].
     * Extracts the bottom direct-download table (URL, size, SHA-256), any extra valid state hashes
     * (e.g. NativeT ON/OFF byte states), the bottom `[!WARNING]` summary, and a language-matched
     * readable body, falling back cleanly to [spec] defaults if any part is absent.
     */
    fun parseExperimentalModReadme(
        spec: A7cExperimentalModSpec,
        markdown: String,
        preferEnglish: Boolean = false,
        isOfficialSource: Boolean = false,
        sourceLabel: String = ""
    ): A7cExperimentalModNotice {
        val fallback = buildFallbackExperimentalNotice(spec, preferEnglish)
        val normalized = markdown.replace("\r\n", "\n").trim()
        if (normalized.isEmpty()) return fallback

        // Split off the bottom direct-download section
        val downloadHeadingRegex = Regex(
            "^##\\s+.*(?:直接下载|Direct Download).*$",
            setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE)
        )
        val downloadMatch = downloadHeadingRegex.find(normalized)
        val mainBodyMd = if (downloadMatch != null) {
            normalized.substring(0, downloadMatch.range.first).trim()
        } else {
            normalized
        }
        val downloadSectionMd = if (downloadMatch != null) {
            normalized.substring(downloadMatch.range.first).trim()
        } else {
            ""
        }

        // Parse download table rows: | label | [text](url) | `7,036 B` | `64-hex` |
        val downloadRowRegex = Regex(
            "\\|\\s*([^|]+?)\\s*\\|\\s*\\[[^\\]]*]\\((https?://[^)\\s]+\\.mod)\\)\\s*\\|\\s*`?([0-9,]+)\\s*B`?\\s*\\|\\s*`?([0-9a-fA-F]{64})`?\\s*\\|",
            RegexOption.IGNORE_CASE
        )
        data class ParsedDownloadRow(val label: String, val url: String, val sizeBytes: Long, val sha256: String)
        val parsedRows = downloadRowRegex.findAll(downloadSectionMd.ifEmpty { normalized }).mapNotNull { m ->
            val rawUrl = m.groupValues[2].trim()
            val normalizedUrl = normalizeGithubRawUrl(rawUrl)
            val size = m.groupValues[3].replace(",", "").toLongOrNull() ?: return@mapNotNull null
            val sha = m.groupValues[4].lowercase()
            ParsedDownloadRow(m.groupValues[1].trim(), normalizedUrl, size, sha)
        }.toList()

        val selectedRow = when {
            parsedRows.isEmpty() -> null
            parsedRows.size == 1 -> parsedRows.first()
            preferEnglish -> parsedRows.firstOrNull { row ->
                row.url.contains("/en/", ignoreCase = true) ||
                    row.label.contains("English", ignoreCase = true) ||
                    row.label.contains("(EN)", ignoreCase = true)
            } ?: parsedRows.first()
            else -> parsedRows.firstOrNull { row ->
                row.url.contains("/zh/", ignoreCase = true) ||
                    row.label.contains("中文") ||
                    row.label.contains("(ZH)", ignoreCase = true)
            } ?: parsedRows.first()
        }

        // Collect all valid hashes (all rows + ON/OFF state table hashes + spec defaults)
        val validHashes = LinkedHashSet<String>()
        validHashes.addAll(fallback.validInstalledSha256s)
        parsedRows.forEach { validHashes.add(it.sha256) }
        val stateHashRegex = Regex(
            "\\|\\s*(?:ON|OFF)\\s*\\|\\s*`?[0-9a-fA-F]{2}`?\\s*\\|\\s*`?([0-9a-fA-F]{64})`?\\s*\\|",
            RegexOption.IGNORE_CASE
        )
        stateHashRegex.findAll(normalized).forEach { m ->
            validHashes.add(m.groupValues[1].lowercase())
        }

        // Extract bottom [!WARNING] summary in target language
        val parsedWarning = extractLanguageWarning(downloadSectionMd, preferEnglish)
            .ifBlank { fallback.warningSummary }

        // Extract & clean language-appropriate readable body
        val parsedBody = extractReadableNoticeBody(mainBodyMd, preferEnglish)
            .ifBlank { fallback.noticeBody }

        val finalSha = selectedRow?.sha256 ?: fallback.expectedSha256
        validHashes.add(finalSha)

        return A7cExperimentalModNotice(
            id = spec.id,
            fileName = spec.fileName,
            downloadUrl = selectedRow?.url ?: fallback.downloadUrl,
            sizeBytes = selectedRow?.sizeBytes ?: fallback.sizeBytes,
            expectedSha256 = finalSha,
            validInstalledSha256s = validHashes,
            warningSummary = parsedWarning,
            noticeBody = parsedBody,
            isFromOnlineReadme = true,
            isNoticeFromOfficialGitHub = isOfficialSource,
            noticeSourceLabel = sourceLabel,
            readmeWebUrl = blobMainWebUrl(spec.readmeRepoPath),
            preferEnglish = preferEnglish,
            isSoftSkin = spec.isSoftSkin,
            firmwareChannel = A7cFirmwareChannel.FW_200,
            isFromOptionalZip = false
        )
    }

    /**
     * Builds the mandatory notice for FW 2.03 optional mods (`OpenGate32.mod`, `SoftSkinMenu.mod`)
     * aligned with `yyffqq261020-yu/sony-a7c-fw203-adapter` `docs/V120_OPTIONAL.md`.
     */
    fun buildFw203OptionalNotice(
        spec: A7cExperimentalModSpec,
        preferEnglish: Boolean = false,
        optionalEntry: A7cOptionalModEntry? = null,
        onlineMarkdown: String? = null,
        isOfficialSource: Boolean = false,
        sourceLabel: String = ""
    ): A7cExperimentalModNotice {
        val (warning, fallbackBody) = fw203OptionalNoticeCopy(spec.id, preferEnglish)
        val body = if (!onlineMarkdown.isNullOrBlank() && !preferEnglish) {
            val scopedMd = extractFw203OptionalSectionMarkdown(onlineMarkdown, spec.id)
            extractReadableNoticeBody(scopedMd, preferEnglish = false).ifBlank { fallbackBody }
        } else {
            fallbackBody
        }
        val sha = optionalEntry?.sha256?.lowercase() ?: spec.defaultSha256Zh.lowercase()
        val size = optionalEntry?.sizeBytes ?: spec.defaultSizeBytesZh
        val validHashes = linkedSetOf(sha, spec.defaultSha256Zh.lowercase())
        return A7cExperimentalModNotice(
            id = spec.id,
            fileName = spec.fileName,
            downloadUrl = "",
            sizeBytes = size,
            expectedSha256 = sha,
            validInstalledSha256s = validHashes,
            warningSummary = warning,
            noticeBody = body,
            isFromOnlineReadme = !onlineMarkdown.isNullOrBlank(),
            isNoticeFromOfficialGitHub = isOfficialSource,
            noticeSourceLabel = sourceLabel,
            readmeWebUrl = A7cFirmwareDetector.FW203_OPTIONAL_GUIDE_URL,
            preferEnglish = preferEnglish,
            isSoftSkin = spec.isSoftSkin,
            firmwareChannel = A7cFirmwareChannel.FW_203,
            isFromOptionalZip = true
        )
    }

    /**
     * Builds a safety confirmation message before REMOVING or ROLLING BACK a card that currently
     * has optional/experimental mods (`SoftSkinMenu.mod`, `OpenGate32.mod`, `NativeT.mod`).
     * Applies symmetrically to BOTH FW 2.00 and FW 2.03.
     */
    fun buildOptionalModRemovalWarning(
        affectedModNames: List<String>,
        channel: A7cFirmwareChannel,
        isRollback: Boolean,
        preferEnglish: Boolean = !AppStrings.isZh()
    ): Pair<String, String> {
        val hasSoftSkin = affectedModNames.any { A7cPluginProtocol.isSoftSkinMod(it) }
        val hasOpenGate = affectedModNames.any { A7cPluginProtocol.isOpenGateMod(it) }
        val hasNativeT = affectedModNames.any { A7cPluginProtocol.isNativeTMod(it) }

        val title = if (preferEnglish) {
            if (isRollback) "Before Restoring Backup (${channel.shortLabel})"
            else "Before Removing Optional Mod (${channel.shortLabel})"
        } else {
            if (isRollback) "恢复备份前必读（${channel.shortLabel}）"
            else "移除选装插件前必读（${channel.shortLabel}）"
        }

        val sections = mutableListOf<String>()
        if (hasSoftSkin) {
            sections.add(
                if (preferEnglish) {
                    "• SoftSkinMenu.mod (Soft Skin Effect): Intensity is saved inside the camera. Before removing this mod or restoring a backup without it, set Sony's 'Soft Skin Effect' to OFF in the camera menu, exit MENU, and re-enter to confirm. Deleting the file or using A7C_OFF will NOT reset it."
                } else {
                    "• SoftSkinMenu.mod（人像柔肤）：柔肤强度保存在机身内。停用、移除或恢复到不含该插件的备份前，务必先在相机原厂菜单将「美肤效果 / 柔肤效果」设为「关」，退出菜单再重进确认已保存。仅删文件或用 A7C_OFF 跳过加载不会清除机身设置。"
                }
            )
        }
        if (hasOpenGate) {
            sections.add(
                if (preferEnglish) {
                    "• OpenGate32.mod (OpenGate 3:2): Confirm plain 'OFF' in Full-Frame Photo P-mode live view before turning off the camera. If you saw 'OFF(130)', a rollback warning, or an unclear state, stop immediately — do NOT record, force power-off, or remove the card."
                } else {
                    "• OpenGate32.mod（OpenGate 3:2）：操作前请确认已在全画幅拍照 P 档实时取景下看到普通 OFF 后正常关机。若曾遇到 OFF(130)、写入回滚或状态不明，请立即停止，切勿直接录像、强行断电或拔卡。"
                }
            )
        }
        if (hasNativeT) {
            sections.add(
                if (preferEnglish) {
                    "• NativeT.mod (Remote T USB): Close any tethering app, unplug USB, turn OFF Remote T in MENU → Mods, wait for the card access LED to turn off, and power off normally before continuing."
                } else {
                    "• NativeT.mod（Remote T USB）：操作前请先退出联机软件、断开 USB、在 MENU → Mods 关闭开关，等待存卡指示灯熄灭后正常关机。"
                }
            )
        }
        val footer = if (preferEnglish) {
            "After reinserting the SD card, remove the battery for at least 30 seconds to cold-boot."
        } else {
            "完成并插回相机后，请拔电池静置至少 30 秒再开机生效。"
        }
        return title to (sections + footer).joinToString("\n\n")
    }

    /**
     * Extracts ONLY the section relevant to [specId] (`open_gate_32` or `soft_skin_menu`)
     * plus the shared removal checklist from `docs/V120_OPTIONAL.md`.
     */
    internal fun extractFw203OptionalSectionMarkdown(markdown: String, specId: String): String {
        val normalized = markdown.replace("\r\n", "\n").trim()
        if (normalized.isEmpty()) return ""

        val headingRegex = Regex("^##\\s+(.+)$", RegexOption.MULTILINE)
        val matches = headingRegex.findAll(normalized).toList()
        if (matches.isEmpty()) return normalized

        val sections = mutableListOf<Pair<String, String>>()
        for (i in matches.indices) {
            val start = matches[i].range.first
            val end = if (i + 1 < matches.size) matches[i + 1].range.first else normalized.length
            val heading = matches[i].groupValues[1].trim()
            val content = normalized.substring(start, end).trim()
            sections.add(heading to content)
        }

        val targetPrimary = when (specId) {
            "soft_skin_menu" -> sections.firstOrNull { (h, _) -> h.contains("柔肤") || h.contains("Soft Skin", ignoreCase = true) }
            "open_gate_32" -> sections.firstOrNull { (h, _) -> h.contains("OpenGate", ignoreCase = true) || h.contains("3:2") }
            else -> null
        } ?: return ""

        val removalSection = sections.firstOrNull { (h, _) -> h.contains("移出") || h.contains("移除") }
        return buildString {
            append(targetPrimary.second)
            if (removalSection != null) {
                append("\n\n")
                append(removalSection.second)
            }
        }.trim()
    }

    private fun fw203OptionalNoticeCopy(id: String, preferEnglish: Boolean): Pair<String, String> {
        return when (id) {
            "open_gate_32" -> if (preferEnglish) {
                "ILCE-7C FW\u00A02.03 + NTSC Full-Frame 4K 24p ONLY. Toggle only in Full-Frame Photo P-mode live view and confirm plain OFF before power off. Stop immediately on OFF(130), write-rollback, or unclear state. Never mix OpenGateCheck.mod." to
                    "【FW\u00A02.03 OpenGate 3:2 Safety Rules】\n1. Only for Sony ILCE-7C FW\u00A02.03 + NTSC Full-Frame 4K 24p (PAL 25p and APS-C crop are NOT supported).\n2. Toggle ON/OFF ONLY in Full-Frame Photo P-mode live view. Confirm '3:2 ON' before switching to Movie mode, and return to Full-Frame Photo P-mode to confirm plain 'OFF' before turning off the camera.\n3. If you see 'OFF(130)', a rollback message, or an unclear state, STOP immediately — do NOT record, force power-off, or remove the SD card.\n4. Never mix FW\u00A02.00 plugins or OpenGateCheck.mod. After card changes, pull the battery for at least 30 seconds to cold-boot."
            } else {
                "仅限 ILCE-7C FW\u00A02.03 + NTSC 全画幅 4K 24p。开关均在全画幅拍照 P 档实时取景操作，关机前确认普通 OFF。遇 OFF(130)、写入回滚或状态不明立即停止，切勿录像、强行断电或拔卡，禁止混入 OpenGateCheck.mod。" to
                    "【FW\u00A02.03 OpenGate 3:2 使用必读】\n1. 仅支持一代 ILCE-7C（Ver. 2.03）+ NTSC 全画幅 4K 24p，不支持 PAL 25p 或 APS-C 裁切，请勿为试用切换制式或格式化卡。\n2. 在全画幅拍照 P 档实时取景进入 MENU → Mods 开启，看到 3:2 ON 后再切视频档录制；停录等写卡完毕后，回全画幅拍照 P 档关闭，确认看到普通 OFF 再关机。\n3. 若上次未关闭就关机，开机后先回全画幅拍照 P 档，切勿直接录像。遇到 OFF(130)、「写入已回滚」或状态不明立即停止，切勿反复点按、强行断电或拔卡。\n4. 禁止混入 FW\u00A02.00 插件或 OpenGateCheck.mod。安装或移除后拔电池静置至少 30 秒再开机生效。"
            }
            "soft_skin_menu" -> if (preferEnglish) {
                "ILCE-7C FW\u00A02.03 still JPEG only. Intensity is saved inside the camera. Before disabling, removing, or restoring a backup without SoftSkinMenu.mod, set 'Soft Skin Effect' to OFF in the camera menu, exit and re-enter to confirm." to
                    "【FW\u00A02.03 Soft Skin Menu Safety Rules】\n1. Only for Sony ILCE-7C FW\u00A02.03 still JPEGs (no live-view or movie effect).\n2. Enable in Photo P-mode: MENU → Mods → Soft Skin Menu, press MENU to exit to live view, then press MENU again. Find 'Soft Skin Effect' under Camera Settings 1 → Shooting Assist (14/14), item 4.\n3. Saved in camera body: Deleting SoftSkinMenu.mod, using A7C_OFF, or restoring a backup will NOT clear it. Always set Soft Skin Effect back to OFF in the camera menu, exit and re-enter to confirm BEFORE removing or restoring.\n4. Pull the battery for at least 30 seconds to cold-boot after card changes."
            } else {
                "仅限 ILCE-7C FW\u00A02.03 静态照片 JPEG。柔肤强度保存在机身内：停用、移除或恢复到不含它的备份前，务必先在原厂菜单将「美肤效果」设回「关」，退出再进确认；仅删文件或用 A7C_OFF 跳过加载不会清除机身设置。" to
                    "【FW\u00A02.03 人像柔肤使用必读】\n1. 仅支持一代 ILCE-7C（Ver. 2.03）静态照片 JPEG，实时取景与录像预览无柔肤效果。\n2. 拍照 P 档打开 MENU → Mods → Soft Skin Menu，先按 MENU 退回取景，再按 MENU 重新进入完成初始化，在「相机设置 1 → 拍摄辅助（14/14）→ 第 4 项美肤效果」选择强度。\n3. 机身持久保存：关闭插件、删除 SoftSkinMenu.mod、用 A7C_OFF 跳过加载或恢复备份都不会清除原厂设置。停用、移除或恢复前，务必先在原厂菜单把「美肤效果」设回「关」，退出再进确认已保存。\n4. 安装或移除后拔电池静置至少 30 秒再开机生效。"
            }
            else -> "" to ""
        }
    }

    private fun normalizeGithubRawUrl(url: String): String {
        val rawPrefix = "https://github.com/$REPO_OWNER/$REPO_NAME/raw/main/"
        return if (url.startsWith(rawPrefix, ignoreCase = true)) {
            rawMainFileUrl(url.substring(rawPrefix.length))
        } else {
            url
        }
    }

    private fun extractLanguageWarning(downloadSectionMd: String, preferEnglish: Boolean): String {
        if (downloadSectionMd.isBlank()) return ""
        val lines = downloadSectionMd.lines()
        val warningLines = mutableListOf<String>()
        var inWarning = false
        for (rawLine in lines) {
            val trimmed = rawLine.trim()
            if (trimmed.startsWith("> [!WARNING]", ignoreCase = true)) {
                inWarning = true
                continue
            }
            if (inWarning) {
                if (trimmed.startsWith(">")) {
                    val content = trimmed.removePrefix(">").trim()
                    if (content.isNotEmpty()) warningLines.add(cleanInlineMarkdown(content))
                } else if (trimmed.isEmpty()) {
                    if (warningLines.isNotEmpty()) break
                } else {
                    break
                }
            }
        }
        if (warningLines.isEmpty()) return ""
        val zhLines = warningLines.filter { containsCjk(it) }
        val enLines = warningLines.filter { !containsCjk(it) }
        return if (preferEnglish) {
            enLines.joinToString("\n").ifBlank { warningLines.joinToString("\n") }
        } else {
            zhLines.joinToString("\n").ifBlank { warningLines.joinToString("\n") }
        }
    }

    private fun extractReadableNoticeBody(mainBodyMd: String, preferEnglish: Boolean): String {
        if (mainBodyMd.isBlank()) return ""

        // Check if README is explicitly split into Chinese + English sections (e.g. OpenGate32)
        val enAnchorRegex = Regex("<a\\s+id=[\"']english-guide[\"']\\s*>\\s*</a>", RegexOption.IGNORE_CASE)
        val enMatch = enAnchorRegex.find(mainBodyMd)
        val scopedMd = if (enMatch != null) {
            if (preferEnglish) {
                mainBodyMd.substring(enMatch.range.last + 1).trim()
            } else {
                mainBodyMd.substring(0, enMatch.range.first).trim()
            }
        } else {
            mainBodyMd
        }

        // Convert Markdown to crisp readable plain text paragraphs
        val out = mutableListOf<String>()
        var inCodeBlock = false
        for (rawLine in scopedMd.lines()) {
            val trimmed = rawLine.trim()
            if (trimmed.startsWith("```")) {
                inCodeBlock = !inCodeBlock
                continue
            }
            if (inCodeBlock) continue
            if (trimmed.startsWith("<") && trimmed.endsWith(">")) continue
            if (trimmed == "---" || trimmed == "***") continue
            // Skip language switcher line at very top
            if (trimmed.contains("(#english-guide)") || trimmed.contains("简体中文") && trimmed.contains("|") && trimmed.contains("English")) {
                continue
            }
            // Skip markdown table divider rows
            if (Regex("^\\|[\\s:\\-|]+\\|$").matches(trimmed)) continue

            if (trimmed.isEmpty()) {
                if (out.isNotEmpty() && out.last().isNotEmpty()) out.add("")
                continue
            }

            // Skip [!WARNING] tag line itself, keep content
            if (trimmed.equals("> [!WARNING]", ignoreCase = true) || trimmed.equals("> [!IMPORTANT]", ignoreCase = true)) {
                continue
            }

            val cleaned = when {
                trimmed.startsWith("### ") -> "▪ " + cleanInlineMarkdown(trimmed.removePrefix("### "))
                trimmed.startsWith("## ") -> "【" + cleanInlineMarkdown(trimmed.removePrefix("## ")) + "】"
                trimmed.startsWith("# ") -> cleanInlineMarkdown(trimmed.removePrefix("# "))
                trimmed.startsWith("> ") -> "⚠ " + cleanInlineMarkdown(trimmed.removePrefix("> "))
                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> "• " + cleanInlineMarkdown(trimmed.substring(2))
                trimmed.startsWith("|") && trimmed.endsWith("|") -> {
                    val cols = trimmed.trim('|').split('|').map { cleanInlineMarkdown(it.trim()) }.filter { it.isNotEmpty() }
                    if (cols.isNotEmpty()) "• " + cols.joinToString(" — ") else ""
                }
                else -> cleanInlineMarkdown(trimmed)
            }
            if (cleaned.isNotBlank()) {
                out.add(cleaned)
            }
        }
        return out.joinToString("\n").replace(Regex("\n{3,}"), "\n\n").trim()
    }

    private fun cleanInlineMarkdown(input: String): String {
        return input
            // [label](url) -> label
            .replace(Regex("\\[([^\\]]+)]\\([^)]+\\)"), "$1")
            // bold / italic / inline code markers
            .replace("**", "")
            .replace("__", "")
            .replace("`", "")
            .replace(Regex("\\s{2,}"), " ")
            .trim()
    }

    private fun containsCjk(text: String): Boolean {
        return text.any { ch ->
            val code = ch.code
            code in 0x4E00..0x9FFF || code in 0x3400..0x4DBF
        }
    }

    private fun fallbackNoticeCopy(id: String, preferEnglish: Boolean): Pair<String, String> {
        return when (id) {
            "open_gate_32" -> if (preferEnglish) {
                "ILCE-7C FW 2.00 + 4K 24p NTSC ONLY. Toggle only in Full-Frame Photo Live-View. If you warm power-cycle while active, do NOT hit REC immediately — switch to Full-Frame Photo Live-View and tap OpenGate 3:2 once (OFF(130)) first." to
                    "【Why Experimental】\nOpenGate32.mod reads the full 3:2 sensor height (4000 lines) in 4K 24p NTSC and packs it into 3840×2160 with 3:2 live preview and MP4 3840×2560 metadata.\n\n【Mandatory Rules】\n1. Only supports ILCE-7C FW 2.00 + 4K 24p NTSC (PAL 4K 25p is not supported). Do not switch NTSC/PAL while active.\n2. Only toggle ON/OFF in Full-Frame P/A/S/M Photo Live-View (APS-C OFF). Wait for '3:2 ON', then switch dial to Movie.\n3. Before power off, switch back to Full-Frame Photo Live-View and toggle OFF. If forgotten before warm power-cycle, switch to Photo Live-View and click once (OFF(130)) before recording.\n4. Runs purely in RAM; pull battery for >= 30s to fully unload."
            } else {
                "仅限 ILCE-7C FW 2.00 + 4K 24p NTSC，只能在全画幅拍照实时取景下点按开关；若忘记关闭就暖关机，下次开机切勿直接按录制，请先切回全画幅拍照实时取景点击一次显示 OFF(130) 还原。" to
                    "【为什么是可选进阶插件】\nOpenGate32.mod 在 4K 24p NTSC 下读出完整 3:2 传感器高度（4000 行）并压入 3840×2160 画面，支持背屏 3:2 预览与 MP4 3840×2560 显示比例标记。\n\n【必读使用规则】\n1. 仅支持 ILCE-7C FW 2.00 + NTSC 4K 24p，不支持 PAL 4K 25p；开启状态下切勿切换 NTSC/PAL 制式。\n2. 只能在「全画幅 P/A/S/M 拍照实时取景」（关闭 APS-C 裁切）下进入 MENU → Mods 点击开启，看到 3:2 ON 后再切到视频档录制。\n3. 关闭前须先切回全画幅拍照实时取景再点一次看到 OFF / OFF(130)；若忘记关闭直接暖关机，下次开机千万不要直接按录制键，先切全画幅拍照档点一次显示 OFF(130) 还原。\n4. 全程纯 RAM 运行，安装或移除后拔电池静置 ≥ 30 秒冷启动即可生效。"
            }
            "soft_skin_menu" -> if (preferEnglish) {
                "After enabling, exit MENU to Live View and reopen MENU to see Soft Skin Effect (Camera Settings 1 → Shooting Assist 14/14). Always set Soft Skin Effect back to Off in camera menu before disabling or removing this mod." to
                    "【Overview & Limits】\nSoftSkinMenu.mod exposes Sony's built-in Soft Skin Effect menu item on ILCE-7C FW 2.00 (still JPEGs only; no live-view or movie effect).\n\n【Mandatory Rules】\n1. After enabling in MENU → Mods → Soft Skin Menu, press MENU to exit back to Live View, then press MENU again to reopen, otherwise row 4 appears blank.\n2. Persistent camera setting warning: selecting Low/Mid/High writes into camera Backup.bin. Disabling or deleting SoftSkinMenu.mod only hides the menu item and does NOT reset Soft Skin to Off.\n3. Always set Soft Skin Effect back to Off in the camera menu before disabling or removing this mod.\n4. Pull battery for >= 30s after installing or removing."
            } else {
                "首次启用后须退出 MENU 回取景再重开 MENU 才能看到第 4 行「柔肤效果」；关闭或删除本插件前，务必先在相机菜单里将柔肤效果设回「关」，否则持久化设置会继续生效！" to
                    "【功能说明】\nSoftSkinMenu.mod 仅限 ILCE-7C FW 2.00，开启后在「相机设置 1 → 拍摄辅助 (14/14)」露出索尼原厂「柔肤效果」开关（仅影响静态 JPG，不影响取景预览与视频）。\n\n【必读注意事项】\n1. 在 MENU → Mods 开启 Soft Skin Menu 后，务必先按 MENU 退回实时取景，再重新按 MENU 进入，否则第 4 行为空白。\n2. 机身持久化设置提醒：选择低/中/高后会写入机身 Backup.bin。直接关闭或删除 SoftSkinMenu.mod 只会隐藏菜单项，不会自动把柔肤重置为关！\n3. 禁用或移除本插件前，务必先在相机菜单中将「柔肤效果」设回「关」。\n4. 安装或移除后拔电池静置 ≥ 30 秒冷启动生效。"
            }
            "native_t" -> if (preferEnglish) {
                "Back up your SD card and test with a spare card first. Toggling ON/OFF writes 1 byte to NativeT.mod on the card — wait for card access LED to stop before shutdown. After every cold boot, open and close MENU once before connecting USB, and always unplug USB before toggling." to
                    "【Overview】\nNativeT.mod (Remote T / USB) enables Sony Camera Remote SDK Remote Transfer (mode 2) over a single USB connection on ILCE-7C FW 2.00.\n\n【Mandatory Rules】\n1. Early prototypes froze a camera — back up your SD card and test on a spare card first.\n2. First load defaults to OFF. With USB disconnected, enable MENU → Mods → Remote T (USB), wait for card access light to turn off, then exit menu.\n3. After every cold start, open and close MENU once before connecting USB.\n4. Never toggle during a transfer or while USB is connected. To disable/remove: close host app, unplug USB, turn OFF, wait for card LED to stop, power off, then remove NativeT.mod and cold-start."
            } else {
                "请先备份 SD 卡并用备用卡测试！开关切换会向卡上 NativeT.mod 写入 1 字节，请等读写指示灯熄灭再关机；每次冷启动后须先打开并关闭一次 MENU 再连 USB；切换开关前务必断开 USB。" to
                    "【功能说明】\nNativeT.mod（Remote T USB）仅限 α7C 一代 FW 2.00，允许支持 Sony Camera Remote SDK 模式 2 的软件在单根 USB 下同时联机控制并读取卡内文件。\n\n【必读注意事项】\n1. 早期原型曾导致相机死机，请务必先备份数据并使用备用 SD 卡测试。\n2. 首次加载默认 OFF。未连接 USB 时在 MENU → Mods 中打开 Remote T (USB)，等待存卡指示灯熄灭后再退出菜单或关机（开关状态会写回插件文件 1 字节，中途断电可能损坏文件）。\n3. 每次冷启动后，须先打开并关闭一次 MENU，再连接 USB。\n4. 严禁在传输或 USB 连接状态下切换开关。移除前先退出电脑端软件、断开 USB、关闭开关并等读写结束关机后再删除，最后拔电池冷启动。"
            }
            else -> "" to ""
        }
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
    private const val USER_AGENT = "CardPick-Android/2.8.1"
    internal const val MAX_MANIFEST_BYTES = 1 * 1024 * 1024
    internal const val MAX_ZIP_BYTES = 16 * 1024 * 1024

    internal class PayloadTooLargeException(message: String) : IOException(message)

    private data class CachedSdBoot(
        val channel: A7cFirmwareChannel,
        val tagName: String,
        val assetSha256: String,
        val extracted: ExtractedSdBootPackage,
        val downloadSourceLabel: String
    )

    private data class CachedOptionalMods(
        val channel: A7cFirmwareChannel,
        val tagName: String,
        val assetSha256: String,
        val preferEnglish: Boolean,
        val mods: List<ExtractedOptionalMod>,
        val downloadSourceLabel: String
    )

    private data class CachedExperimentalNoticeKey(
        val channel: A7cFirmwareChannel,
        val specId: String,
        val preferEnglish: Boolean
    )

    @Volatile
    private var lastWorkingMirrorLabel: String? = null

    private val cachedSdBoots = java.util.concurrent.ConcurrentHashMap<A7cFirmwareChannel, CachedSdBoot>()

    private val cachedOptionalModsMap = java.util.concurrent.ConcurrentHashMap<A7cFirmwareChannel, CachedOptionalMods>()

    private val cachedExperimentalNotices = java.util.concurrent.ConcurrentHashMap<CachedExperimentalNoticeKey, A7cExperimentalModNotice>()

    @Volatile
    private var cachedUpstreamZvcRelease: A7cRemoteRelease? = null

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
        preferEnglish: Boolean = !AppStrings.isZh(),
        channel: A7cFirmwareChannel = A7cFirmwareChannel.FW_200
    ): Result<A7cRemoteRelease> =
        withContext(Dispatchers.IO) {
            runCatching {
                // Step 1: releases.atom (official first, fallback mirrors if blocked/timeout)
                val atomCandidates = A7cPluginUpdateParser.buildOfficialFirstUrls(
                    rawGithubUrl = channel.releasesAtomUrl,
                    customMirrorPrefix = customMirrorPrefix
                )
                val (atomBytes, atomSource, _) = fetchFirstInStrictOrder(atomCandidates)
                    ?: throw IOException(AppStrings.get(R.string.updater_err_network, "无法连接 GitHub 及加速节点，请检查网络或在设置中自定义加速源"))

                val (tag, title, atomNotes) = A7cPluginUpdateParser.parseLatestEntryFromReleasesAtom(
                    atomBytes.toString(Charsets.UTF_8)
                ) ?: throw IOException("无法解析最新版本标签")

                // Step 2: SHA256SUMS.txt — STRICTLY tries official github.com FIRST
                val shaUrl = channel.releaseDownloadUrl(tag, "SHA256SUMS.txt")
                val shaCandidates = A7cPluginUpdateParser.buildOfficialFirstUrls(
                    rawGithubUrl = shaUrl,
                    customMirrorPrefix = customMirrorPrefix
                )
                val (shaBytes, shaSource, shaMatchedUrl) = fetchFirstInStrictOrder(shaCandidates)
                    ?: throw IOException("无法获取 $tag 的 SHA256SUMS.txt 校验清单")

                val sums = A7cPluginUpdateParser.parseSha256Sums(shaBytes.toString(Charsets.UTF_8))

                // FW 2.03 always uses hardware-verified Chinese all-mods-zh package
                val effectivePreferEnglish = if (channel == A7cFirmwareChannel.FW_203) false else preferEnglish
                val (writeGate, writeGateReason) = if (channel == A7cFirmwareChannel.FW_203) {
                    A7cPluginUpdateParser.evaluateFw203ReleaseWriteGate(
                        tagName = tag,
                        assetNames = sums.keys,
                        releaseNotesText = "$title $atomNotes"
                    )
                } else {
                    A7cReleaseWriteGate.ALLOWED to ""
                }

                val coreName = A7cPluginUpdateParser.selectCoreModsAssetName(
                    assetNames = sums.keys,
                    preferEnglish = effectivePreferEnglish,
                    channel = channel
                )
                val coreAsset = if (coreName != null) {
                    val coreSha = sums[coreName]
                        ?: throw IOException("缺少 $coreName 的 SHA-256 校验值")
                    A7cRemoteAsset(
                        name = coreName,
                        downloadUrl = channel.releaseDownloadUrl(tag, coreName),
                        sha256 = coreSha
                    )
                } else if (channel == A7cFirmwareChannel.FW_203 &&
                    writeGate == A7cReleaseWriteGate.BLOCKED_BASE_UPGRADE_REQUIRED
                ) {
                    // Allow surfacing the blocked release info in UI so user can read release notes
                    A7cRemoteAsset(
                        name = "a7c-open-plugin-$tag-all-mods-zh-FW2.03.zip",
                        downloadUrl = channel.releaseWebUrl(tag),
                        sha256 = ""
                    )
                } else {
                    throw IOException(
                        if (channel == A7cFirmwareChannel.FW_203) {
                            "版本 $tag 中未找到 all-mods-zh-FW2.03.zip 升级包"
                        } else {
                            "版本 $tag 中未找到 sd-boot.zip 升级包"
                        }
                    )
                }

                val optionalName = A7cPluginUpdateParser.selectOptionalModsAssetName(sums.keys)
                val optionalAsset = optionalName?.let { opt ->
                    sums[opt]?.let { optSha ->
                        A7cRemoteAsset(
                            name = opt,
                            downloadUrl = channel.releaseDownloadUrl(tag, opt),
                            sha256 = optSha
                        )
                    }
                }

                val zvcPackAssets = if (channel == A7cFirmwareChannel.FW_200) {
                    A7cPluginUpdateParser.selectZvcPackAssetNames(sums.keys).mapNotNull { zvcName ->
                        sums[zvcName]?.let { zvcSha ->
                            A7cRemoteAsset(
                                name = zvcName,
                                downloadUrl = channel.releaseDownloadUrl(tag, zvcName),
                                sha256 = zvcSha
                            )
                        }
                    }
                } else {
                    emptyList()
                }

                val isOfficial = shaMatchedUrl == shaUrl
                val baseRelease = A7cRemoteRelease(
                    tagName = tag,
                    title = title,
                    coreModsAsset = coreAsset,
                    optionalModsAsset = optionalAsset,
                    preferEnglishPackage = effectivePreferEnglish,
                    zvcPackAssets = zvcPackAssets,
                    sourceLabel = shaSource.ifBlank { atomSource },
                    checksumSourceLabel = shaSource,
                    isChecksumFromOfficialGitHub = isOfficial,
                    firmwareChannel = channel,
                    writeGate = writeGate,
                    writeGateReason = writeGateReason,
                    releaseWebUrl = channel.releaseWebUrl(tag),
                    isChineseOnlyVerified = channel == A7cFirmwareChannel.FW_203
                )

                // Reuse in-memory preloaded caches if same channel, tag, sha256 & language preference
                val cached = cachedSdBoots[channel]
                val withCore = if (cached != null &&
                    cached.tagName == tag &&
                    coreAsset.sha256.isNotEmpty() &&
                    cached.assetSha256 == coreAsset.sha256
                ) {
                    applyPreloadedSdBoot(baseRelease, cached.extracted, cached.downloadSourceLabel)
                } else {
                    baseRelease
                }
                val optCached = cachedOptionalModsMap[channel]
                if (optionalAsset != null &&
                    optCached != null &&
                    optCached.tagName == tag &&
                    optCached.assetSha256 == optionalAsset.sha256 &&
                    optCached.preferEnglish == effectivePreferEnglish
                ) {
                    applyPreloadedOptionalMods(withCore, optCached.mods)
                } else {
                    withCore
                }
            }
        }

    /**
     * Fetches universal ZVC look packs from upstream `waisiwei17/sony-a7c-open-plugin` so FW 2.03
     * cards can browse and install firmware-independent ZVC `.bin` look packs.
     */
    suspend fun fetchUpstreamZvcPacks(
        customMirrorPrefix: String = "",
        allowMirrorPreload: Boolean = false
    ): Result<Pair<A7cRemoteRelease, List<A7cOnlineZvcPack>>> = withContext(Dispatchers.IO) {
        runCatching {
            val cached = cachedUpstreamZvcRelease?.takeIf { it.buildOnlineZvcPacks().isNotEmpty() }
            val base = cached ?: fetchLatestRelease(
                customMirrorPrefix = customMirrorPrefix,
                preferEnglish = !AppStrings.isZh(),
                channel = A7cFirmwareChannel.FW_200
            ).getOrThrow()
            val shouldPreload = !base.isSdBootPreloaded &&
                (base.isChecksumFromOfficialGitHub || allowMirrorPreload)
            val preloaded = if (shouldPreload) {
                preloadAndVerifySdBootPackage(base, customMirrorPrefix).getOrElse { base }
            } else {
                base
            }
            val packs = preloaded.buildOnlineZvcPacks().map { it.copy(isUniversalForFw203 = true) }
            if (packs.isNotEmpty()) {
                cachedUpstreamZvcRelease = preloaded
            }
            preloaded to packs
        }
    }

    /**
     * Downloads, verifies SHA-256, and extracts core mods zip (`sd-boot.zip` for FW 2.00 or
     * `all-mods-zh-FW2.03.zip` for FW 2.03) and best-effort optional-mods zip into memory cache.
     */
    suspend fun preloadAndVerifySdBootPackage(
        release: A7cRemoteRelease,
        customMirrorPrefix: String = "",
        onProgress: (String) -> Unit = {}
    ): Result<A7cRemoteRelease> = withContext(Dispatchers.IO) {
        runCatching {
            if (release.writeGate == A7cReleaseWriteGate.BLOCKED_BASE_UPGRADE_REQUIRED ||
                release.coreModsAsset.sha256.isBlank()
            ) {
                return@runCatching release
            }
            val channel = release.firmwareChannel
            val cached = cachedSdBoots[channel]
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

                val extracted = when {
                    channel == A7cFirmwareChannel.FW_203 ->
                        A7cPluginUpdateParser.extractFw203ModsPackage(zipBytes).getOrThrow()
                    asset.name.lowercase().contains("sd-boot") ->
                        A7cPluginUpdateParser.extractSdBootPackage(zipBytes).getOrThrow()
                    else -> {
                        val legacyMods = A7cPluginUpdateParser.extractModEntriesFromZip(zipBytes).getOrThrow()
                        val shaMap = legacyMods.associate { (name, bytes) -> name to A7cPluginUpdateParser.sha256Hex(bytes) }
                        ExtractedSdBootPackage(
                            modFiles = legacyMods,
                            manifestModSha256 = shaMap,
                            builtinZvcFiles = emptyList()
                        )
                    }
                }

                cachedSdBoots[channel] = CachedSdBoot(
                    channel = channel,
                    tagName = release.tagName,
                    assetSha256 = asset.sha256,
                    extracted = extracted,
                    downloadSourceLabel = source
                )
                applyPreloadedSdBoot(release, extracted, source)
            }

            // Best-effort preload unified optional-mods zip (~15-23 KiB)
            val optAsset = withCore.optionalModsAsset ?: return@runCatching withCore
            val optCached = cachedOptionalModsMap[channel]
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
                val optMods = if (channel == A7cFirmwareChannel.FW_203) {
                    A7cPluginUpdateParser.extractFw203OptionalModsPackage(optBytes).getOrNull()
                } else {
                    A7cPluginUpdateParser.extractOptionalModsPackage(
                        zipBytes = optBytes,
                        preferEnglish = withCore.preferEnglishPackage
                    ).getOrNull()
                } ?: return@runCatching null
                cachedOptionalModsMap[channel] = CachedOptionalMods(
                    channel = channel,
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
            if (release.writeGate == A7cReleaseWriteGate.BLOCKED_BASE_UPGRADE_REQUIRED) {
                throw IOException(release.writeGateReason.ifBlank { "该版本可能要求电脑升级机身底座，已暂停手机写卡" })
            }
            val channel = release.firmwareChannel
            // 1. Reuse cached core package or fetch & verify now
            val preloaded = preloadAndVerifySdBootPackage(
                release = release,
                customMirrorPrefix = customMirrorPrefix,
                onProgress = onProgress
            ).getOrThrow()
            val coreBundle = cachedSdBoots[channel]?.takeIf {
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
                val cachedOpt = cachedOptionalModsMap[channel]?.takeIf {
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
                    val extracted = if (channel == A7cFirmwareChannel.FW_203) {
                        A7cPluginUpdateParser.extractFw203OptionalModsPackage(zipBytes).getOrThrow()
                    } else {
                        A7cPluginUpdateParser.extractOptionalModsPackage(
                            zipBytes = zipBytes,
                            preferEnglish = release.preferEnglishPackage
                        ).getOrThrow()
                    }
                    cachedOptionalModsMap[channel] = CachedOptionalMods(
                        channel = channel,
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
     * Fetches the latest optional/experimental mod notice for either FW 2.00 (`main/experimental/`)
     * or FW 2.03 (`docs/V120_OPTIONAL.md`). Falls back cleanly to offline copy if unavailable.
     */
    suspend fun fetchExperimentalModNotice(
        spec: A7cExperimentalModSpec,
        customMirrorPrefix: String = "",
        preferEnglish: Boolean = !AppStrings.isZh(),
        forceRefresh: Boolean = false,
        channel: A7cFirmwareChannel = A7cFirmwareChannel.FW_200,
        remoteRelease: A7cRemoteRelease? = null
    ): A7cExperimentalModNotice = withContext(Dispatchers.IO) {
        val cacheKey = CachedExperimentalNoticeKey(channel, spec.id, preferEnglish)
        if (!forceRefresh) {
            cachedExperimentalNotices[cacheKey]?.let { return@withContext it }
        }

        if (channel == A7cFirmwareChannel.FW_203) {
            val optEntry = remoteRelease?.optionalModEntries?.firstOrNull {
                it.fileName.equals(spec.fileName, ignoreCase = true)
            }
            val readmeUrl = channel.rawMainFileUrl(spec.readmeRepoPath)
            val candidates = A7cPluginUpdateParser.buildOfficialFirstUrls(
                rawGithubUrl = readmeUrl,
                customMirrorPrefix = customMirrorPrefix
            )
            val fetched = fetchFirstInStrictOrder(candidates, maxBytes = MAX_MANIFEST_BYTES)
            val parsed = if (fetched != null) {
                val (bytes, sourceLabel, matchedUrl) = fetched
                A7cPluginUpdateParser.buildFw203OptionalNotice(
                    spec = spec,
                    preferEnglish = preferEnglish,
                    optionalEntry = optEntry,
                    onlineMarkdown = bytes.toString(Charsets.UTF_8),
                    isOfficialSource = matchedUrl == readmeUrl,
                    sourceLabel = sourceLabel
                )
            } else {
                A7cPluginUpdateParser.buildFw203OptionalNotice(
                    spec = spec,
                    preferEnglish = preferEnglish,
                    optionalEntry = optEntry
                )
            }
            cachedExperimentalNotices[cacheKey] = parsed
            return@withContext parsed
        }

        val readmeUrl = A7cPluginUpdateParser.rawMainFileUrl(spec.readmeRepoPath)
        val candidates = A7cPluginUpdateParser.buildOfficialFirstUrls(
            rawGithubUrl = readmeUrl,
            customMirrorPrefix = customMirrorPrefix
        )
        val fetched = fetchFirstInStrictOrder(candidates, maxBytes = MAX_MANIFEST_BYTES)
        if (fetched == null) {
            return@withContext A7cPluginUpdateParser.buildFallbackExperimentalNotice(spec, preferEnglish)
        }

        val (bytes, sourceLabel, matchedUrl) = fetched
        val isOfficial = matchedUrl == readmeUrl
        val parsed = A7cPluginUpdateParser.parseExperimentalModReadme(
            spec = spec,
            markdown = bytes.toString(Charsets.UTF_8),
            preferEnglish = preferEnglish,
            isOfficialSource = isOfficial,
            sourceLabel = sourceLabel
        )
        cachedExperimentalNotices[cacheKey] = parsed
        parsed
    }

    /**
     * Best-effort batch fetch of all known notice-first experimental/optional mod notices for [channel].
     */
    suspend fun fetchAllExperimentalModNotices(
        customMirrorPrefix: String = "",
        preferEnglish: Boolean = !AppStrings.isZh(),
        forceRefresh: Boolean = false,
        channel: A7cFirmwareChannel = A7cFirmwareChannel.FW_200,
        remoteRelease: A7cRemoteRelease? = null
    ): Map<String, A7cExperimentalModNotice> = withContext(Dispatchers.IO) {
        val result = LinkedHashMap<String, A7cExperimentalModNotice>()
        for (spec in A7cPluginUpdateParser.knownExperimentalModsFor(channel)) {
            result[spec.id] = fetchExperimentalModNotice(
                spec = spec,
                customMirrorPrefix = customMirrorPrefix,
                preferEnglish = preferEnglish,
                forceRefresh = forceRefresh,
                channel = channel,
                remoteRelease = remoteRelease
            )
        }
        result
    }

    /**
     * Downloads a single notice-first experimental/optional `.mod` file:
     * - FW 2.00: downloads the direct `.mod` file and verifies SHA-256 + SMOD header.
     * - FW 2.03: downloads & verifies `optional-mods-FW2.03.zip` (reusing cache), verifies root
     *   `SHA256SUMS.txt`, and extracts ONLY the requested single `.mod` file.
     */
    suspend fun downloadAndVerifyExperimentalMod(
        notice: A7cExperimentalModNotice,
        customMirrorPrefix: String = "",
        remoteRelease: A7cRemoteRelease? = null,
        onProgress: (String) -> Unit = {}
    ): Result<Pair<Pair<String, ByteArray>, String>> = withContext(Dispatchers.IO) {
        runCatching {
            val validName = A7cPluginProtocol.validateModFileName(notice.fileName).getOrThrow()
            if (notice.firmwareChannel == A7cFirmwareChannel.FW_203 || notice.isFromOptionalZip) {
                val release = remoteRelease?.takeIf { it.firmwareChannel == A7cFirmwareChannel.FW_203 }
                    ?: fetchLatestRelease(
                        customMirrorPrefix = customMirrorPrefix,
                        preferEnglish = false,
                        channel = A7cFirmwareChannel.FW_203
                    ).getOrThrow()
                if (release.writeGate == A7cReleaseWriteGate.BLOCKED_BASE_UPGRADE_REQUIRED) {
                    throw IOException(release.writeGateReason.ifBlank { "当前版本已暂停写卡，请先查看发布说明" })
                }
                val optAsset = release.optionalModsAsset
                    ?: throw IOException("FW 2.03 ${release.tagName} 未提供 optional-mods 选装包")
                val cachedOpt = cachedOptionalModsMap[A7cFirmwareChannel.FW_203]?.takeIf {
                    it.tagName == release.tagName && it.assetSha256 == optAsset.sha256
                }
                val (optMods, sourceLabel) = if (cachedOpt != null) {
                    cachedOpt.mods to cachedOpt.downloadSourceLabel
                } else {
                    onProgress(AppStrings.get(R.string.updater_prog_downloading, "正在下载 %1\$s…", optAsset.name))
                    val candidates = A7cPluginUpdateParser.buildCandidateUrls(
                        rawGithubUrl = optAsset.downloadUrl,
                        customMirrorPrefix = customMirrorPrefix
                    )
                    val (zipBytes, source) = fetchFirstVerified(candidates, optAsset.sha256)
                        ?: throw IOException(
                            AppStrings.get(R.string.updater_err_sha_failed, "下载或校验 %1\$s 失败，所有节点均未通过校验", optAsset.name)
                        )
                    onProgress(AppStrings.get(R.string.updater_prog_extracting, "校验通过，正在解压 %1\$s…", optAsset.name))
                    val extracted = A7cPluginUpdateParser.extractFw203OptionalModsPackage(zipBytes).getOrThrow()
                    cachedOptionalModsMap[A7cFirmwareChannel.FW_203] = CachedOptionalMods(
                        channel = A7cFirmwareChannel.FW_203,
                        tagName = release.tagName,
                        assetSha256 = optAsset.sha256,
                        preferEnglish = false,
                        mods = extracted,
                        downloadSourceLabel = source
                    )
                    extracted to source
                }
                val target = optMods.firstOrNull { it.fileName.equals(validName, ignoreCase = true) }
                    ?: throw IOException("选装包 ${optAsset.name} 中未找到 $validName")
                A7cPluginProtocol.validateSmodContent(target.bytes, validName).getOrThrow()
                return@runCatching (target.fileName to target.bytes) to sourceLabel
            }

            onProgress(AppStrings.get(R.string.updater_prog_downloading, "正在下载 %1\$s…", validName))
            val candidates = A7cPluginUpdateParser.buildCandidateUrls(
                rawGithubUrl = notice.downloadUrl,
                customMirrorPrefix = customMirrorPrefix
            )
            val (modBytes, sourceLabel) = fetchFirstVerified(
                candidates = candidates,
                expectedSha256 = notice.expectedSha256,
                maxBytes = A7cPluginProtocol.MAX_MOD_BYTES
            ) ?: throw IOException(
                AppStrings.get(R.string.updater_err_sha_failed, "下载或校验 %1\$s 失败，所有节点均未通过校验", validName)
            )
            A7cPluginProtocol.validateSmodContent(modBytes, validName).getOrThrow()
            (validName to modBytes) to sourceLabel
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
            val zvcRelease = if (pack.isUniversalForFw203 && release.firmwareChannel != A7cFirmwareChannel.FW_200) {
                cachedUpstreamZvcRelease ?: fetchUpstreamZvcPacks(customMirrorPrefix).getOrThrow().first
            } else {
                release
            }
            if (pack.isBuiltinFromSdBoot) {
                preloadAndVerifySdBootPackage(zvcRelease, customMirrorPrefix, onProgress).getOrThrow()
                val cached = cachedSdBoots[A7cFirmwareChannel.FW_200]?.takeIf {
                    it.tagName == zvcRelease.tagName && it.assetSha256 == zvcRelease.coreModsAsset.sha256
                } ?: throw IOException("内置滤镜包缓存异常，请重试")
                val wantedLower = pack.knownFileNames.map { it.lowercase() }.toSet()
                val matched = cached.extracted.builtinZvcFiles.filter { (name, _) ->
                    wantedLower.isEmpty() || name.lowercase() in wantedLower
                }
                if (matched.isEmpty()) {
                    throw IOException("在 ${zvcRelease.tagName} 中未找到对应内置滤镜文件")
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
