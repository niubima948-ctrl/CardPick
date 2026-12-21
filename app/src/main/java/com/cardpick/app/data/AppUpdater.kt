package com.cardpick.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.cardpick.app.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

const val UPDATE_CHECK_COOLDOWN_MS: Long = 24L * 60L * 60L * 1000L

/**
 * Pure Kotlin semantic version representation supporting `v2.7.0`, `2.7.0`, `2.7`,
 * optional `-prerelease`, and ignored `+build` metadata.
 */
data class SemanticVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val preRelease: String? = null
) : Comparable<SemanticVersion> {

    override fun compareTo(other: SemanticVersion): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        if (patch != other.patch) return patch.compareTo(other.patch)

        val a = preRelease
        val b = other.preRelease
        if (a == b) return 0
        if (a == null) return 1 // stable > pre-release
        if (b == null) return -1

        val aParts = a.split('.')
        val bParts = b.split('.')
        val count = minOf(aParts.size, bParts.size)
        for (i in 0 until count) {
            val pa = aParts[i]
            val pb = bParts[i]
            if (pa == pb) continue
            val aNum = pa.toLongOrNull()
            val bNum = pb.toLongOrNull()
            return when {
                aNum != null && bNum != null -> aNum.compareTo(bNum)
                aNum != null -> -1 // numeric identifiers have lower precedence than non-numeric
                bNum != null -> 1
                else -> pa.compareTo(pb)
            }
        }
        return aParts.size.compareTo(bParts.size)
    }

    override fun toString(): String {
        val core = "$major.$minor.$patch"
        return if (preRelease.isNullOrEmpty()) core else "$core-$preRelease"
    }
}

data class AppReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long
)

data class AppReleaseInfo(
    val tagName: String,
    val version: SemanticVersion,
    val title: String,
    val body: String,
    val publishedAt: String,
    val htmlUrl: String,
    val apkAsset: AppReleaseAsset,
    val checksumAsset: AppReleaseAsset? = null,
    val bodySha256: String? = null,
    val resolvedSha256: String? = bodySha256,
    val metadataSourceLabel: String = "",
    val checksumSourceLabel: String = "",
    val isChecksumFromOfficialGitHub: Boolean = false
)

enum class ApkVerifyStatus {
    VALID,
    FILE_MISSING,
    MISSING_CHECKSUM,
    CHECKSUM_MISMATCH
}

sealed interface AppUpdateCheckResult {
    data class UpdateAvailable(val release: AppReleaseInfo) : AppUpdateCheckResult
    data class UpToDate(val latestTag: String? = null) : AppUpdateCheckResult
    data class RateLimited(val httpCode: Int) : AppUpdateCheckResult
    data class NetworkError(val detail: String) : AppUpdateCheckResult
}

sealed interface AppApkDownloadResult {
    data class Success(
        val apkFile: File,
        val sourceLabel: String,
        val reusedCache: Boolean
    ) : AppApkDownloadResult

    data object MissingChecksum : AppApkDownloadResult
    data class ChecksumMismatch(val detail: String) : AppApkDownloadResult
    data class Failed(val detail: String) : AppApkDownloadResult
}

/**
 * Compact pure Kotlin RFC-8259 JSON parser used by [AppUpdateParser] so unit tests
 * run on pure JVM without Android's mocked `org.json` dependency or extra libraries.
 */
internal object MiniJsonParser {

    fun parse(input: String): Any? {
        val cursor = Cursor(input)
        cursor.skipWhitespace()
        val value = cursor.parseValue()
        cursor.skipWhitespace()
        if (!cursor.isAtEnd()) {
            throw IllegalArgumentException("Unexpected trailing JSON content at index ${cursor.index}")
        }
        return value
    }

    private class Cursor(private val text: String) {
        var index: Int = 0
        private val length: Int = text.length

        fun isAtEnd(): Boolean = index >= length

        fun peek(): Char {
            if (index >= length) throw IllegalArgumentException("Unexpected end of JSON input")
            return text[index]
        }

        fun skipWhitespace() {
            while (index < length) {
                when (text[index]) {
                    ' ', '\t', '\r', '\n' -> index++
                    else -> return
                }
            }
        }

        fun parseValue(): Any? {
            skipWhitespace()
            return when (val ch = peek()) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                '-', in '0'..'9' -> parseNumber()
                else -> throw IllegalArgumentException("Unexpected character '$ch' at index $index")
            }
        }

        private fun parseObject(): Map<String, Any?> {
            expect('{')
            skipWhitespace()
            val map = LinkedHashMap<String, Any?>()
            if (!isAtEnd() && text[index] == '}') {
                index++
                return map
            }
            while (true) {
                skipWhitespace()
                val key = parseString()
                skipWhitespace()
                expect(':')
                val value = parseValue()
                map[key] = value
                skipWhitespace()
                when (val sep = peek()) {
                    ',' -> index++
                    '}' -> {
                        index++
                        return map
                    }
                    else -> throw IllegalArgumentException("Expected ',' or '}' at index $index, got '$sep'")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            expect('[')
            skipWhitespace()
            val list = ArrayList<Any?>()
            if (!isAtEnd() && text[index] == ']') {
                index++
                return list
            }
            while (true) {
                val value = parseValue()
                list.add(value)
                skipWhitespace()
                when (val sep = peek()) {
                    ',' -> index++
                    ']' -> {
                        index++
                        return list
                    }
                    else -> throw IllegalArgumentException("Expected ',' or ']' at index $index, got '$sep'")
                }
            }
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (!isAtEnd()) {
                val ch = text[index++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (isAtEnd()) throw IllegalArgumentException("Unterminated escape sequence")
                        when (val esc = text[index++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (index + 4 > length) {
                                    throw IllegalArgumentException("Incomplete unicode escape at index $index")
                                }
                                val hex = text.substring(index, index + 4)
                                val code = hex.toIntOrNull(16)
                                    ?: throw IllegalArgumentException("Invalid unicode escape '\\u$hex'")
                                sb.append(code.toChar())
                                index += 4
                            }
                            else -> throw IllegalArgumentException("Invalid escape '\\$esc' at index ${index - 1}")
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            throw IllegalArgumentException("Unterminated JSON string")
        }

        private fun parseNumber(): Number {
            val start = index
            if (!isAtEnd() && text[index] == '-') index++
            if (isAtEnd() || text[index] !in '0'..'9') {
                throw IllegalArgumentException("Invalid number at index $start")
            }
            if (text[index] == '0') {
                index++
            } else {
                while (!isAtEnd() && text[index] in '0'..'9') index++
            }
            var isFloating = false
            if (!isAtEnd() && text[index] == '.') {
                isFloating = true
                index++
                if (isAtEnd() || text[index] !in '0'..'9') {
                    throw IllegalArgumentException("Invalid decimal fraction at index $index")
                }
                while (!isAtEnd() && text[index] in '0'..'9') index++
            }
            if (!isAtEnd() && (text[index] == 'e' || text[index] == 'E')) {
                isFloating = true
                index++
                if (!isAtEnd() && (text[index] == '+' || text[index] == '-')) index++
                if (isAtEnd() || text[index] !in '0'..'9') {
                    throw IllegalArgumentException("Invalid exponent at index $index")
                }
                while (!isAtEnd() && text[index] in '0'..'9') index++
            }
            val token = text.substring(start, index)
            return if (isFloating) {
                token.toDouble()
            } else {
                token.toLongOrNull() ?: token.toDouble()
            }
        }

        private fun <T> parseLiteral(expected: String, result: T): T {
            if (!text.regionMatches(index, expected, 0, expected.length)) {
                throw IllegalArgumentException("Expected '$expected' at index $index")
            }
            index += expected.length
            return result
        }

        private fun expect(ch: Char) {
            if (isAtEnd() || text[index] != ch) {
                throw IllegalArgumentException("Expected '$ch' at index $index")
            }
            index++
        }
    }
}

/**
 * Pure Kotlin parser & URL router for CardPick's own GitHub Releases
 * (`niubima948-ctrl/CardPick`). Reuses [A7cPluginUpdateParser] for official-first
 * mirror routing and `SHA256SUMS.txt` parsing with zero duplication.
 */
object AppUpdateParser {

    const val REPO_OWNER = "niubima948-ctrl"
    const val REPO_NAME = "CardPick"
    const val RELEASES_API_URL =
        "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases?per_page=10"
    const val RELEASES_ATOM_URL =
        "https://github.com/$REPO_OWNER/$REPO_NAME/releases.atom"

    data class AtomReleaseCandidate(
        val tagName: String,
        val version: SemanticVersion,
        val title: String,
        val updatedAt: String,
        val bodySummary: String
    )

    private val ATOM_ENTRY_REGEX = Regex("<entry\\b[^>]*>([\\s\\S]*?)</entry>", RegexOption.IGNORE_CASE)
    private val ATOM_TAG_LINK_REGEX = Regex("/releases/tag/([^\"'<>\\s]+)")
    private val ATOM_TAG_ID_REGEX = Regex("Repository/\\d+/([^<\\s]+)")
    private val ATOM_TITLE_REGEX = Regex("<title\\b[^>]*>([\\s\\S]*?)</title>", RegexOption.IGNORE_CASE)
    private val ATOM_UPDATED_REGEX = Regex("<updated\\b[^>]*>([\\s\\S]*?)</updated>", RegexOption.IGNORE_CASE)
    private val ATOM_CONTENT_REGEX = Regex("<content\\b[^>]*>([\\s\\S]*?)</content>", RegexOption.IGNORE_CASE)
    private val HTML_TAG_REGEX = Regex("<[^>]+>")

    fun releaseDownloadUrl(tag: String, fileName: String): String {
        return "https://github.com/$REPO_OWNER/$REPO_NAME/releases/download/$tag/$fileName"
    }

    /**
     * Fallback parser for GitHub's `releases.atom` feed when `api.github.com` is blocked
     * or rate-limited (403/429). Skips pre-release tags and selects the highest stable version.
     */
    fun parseLatestStableFromReleasesAtom(atomXml: String): AtomReleaseCandidate? {
        var best: AtomReleaseCandidate? = null
        for (entryMatch in ATOM_ENTRY_REGEX.findAll(atomXml)) {
            val body = entryMatch.groupValues[1]
            val tag = ATOM_TAG_LINK_REGEX.find(body)?.groupValues?.get(1)?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: ATOM_TAG_ID_REGEX.find(body)?.groupValues?.get(1)?.trim()
                    ?.takeIf { it.isNotEmpty() }
                ?: continue
            val version = parseSemanticVersion(tag) ?: continue
            if (version.preRelease != null) continue
            if (best != null && version <= best.version) continue

            val rawTitle = ATOM_TITLE_REGEX.find(body)?.groupValues?.get(1)?.trim().orEmpty()
            val title = decodeXmlEntities(rawTitle).ifBlank { tag }
            val updated = ATOM_UPDATED_REGEX.find(body)?.groupValues?.get(1)?.trim().orEmpty()
            val rawContent = ATOM_CONTENT_REGEX.find(body)?.groupValues?.get(1)?.trim().orEmpty()
            val decodedContent = decodeXmlEntities(rawContent)
            val plainSummary = HTML_TAG_REGEX.replace(decodedContent, " ")
                .replace(Regex("[ \\t\\x0B\\f\\r]+"), " ")
                .replace(Regex("\\n\\s*\\n+"), "\n\n")
                .trim()

            best = AtomReleaseCandidate(
                tagName = tag,
                version = version,
                title = title,
                updatedAt = updated,
                bodySummary = plainSummary
            )
        }
        return best
    }

    private fun decodeXmlEntities(input: String): String {
        return input
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
    }

    private val SEMVER_REGEX = Regex(
        "^[vV]?([0-9]+)\\.([0-9]+)(?:\\.([0-9]+))?(?:-([0-9A-Za-z.-]+))?(?:\\+[0-9A-Za-z.-]+)?$"
    )
    private val HEX_64_REGEX = Regex("^[0-9a-fA-F]{64}$")
    private val BODY_SHA256_REGEX = Regex(
        "(?i)\\bSHA-?256\\b(?:\\s*\\([^)\\r\\n]{0,32}\\))?[\\s*_`|:：=\\-]{1,12}([0-9a-f]{64})\\b"
    )
    private val ISO_DATE_REGEX = Regex("^(\\d{4}-\\d{2}-\\d{2})")
    private val TAG_SANITIZE_REGEX = Regex("[^A-Za-z0-9._-]")

    fun parseSemanticVersion(raw: String): SemanticVersion? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val match = SEMVER_REGEX.matchEntire(trimmed) ?: return null
        val major = match.groupValues[1].toIntOrNull() ?: return null
        val minor = match.groupValues[2].toIntOrNull() ?: return null
        val patch = match.groupValues[3].takeIf { it.isNotEmpty() }?.toIntOrNull() ?: 0
        val pre = match.groupValues[4].takeIf { it.isNotEmpty() }
        return SemanticVersion(major, minor, patch, pre)
    }

    fun isNewerVersion(remoteTag: String, currentVersion: String): Boolean {
        val remote = parseSemanticVersion(remoteTag) ?: return false
        val current = parseSemanticVersion(currentVersion) ?: return false
        return remote > current
    }

    fun buildMetadataCandidateUrls(
        rawUrl: String = RELEASES_API_URL,
        customMirrorPrefix: String = ""
    ): List<Pair<String, String>> {
        return A7cPluginUpdateParser.buildOfficialFirstUrls(
            rawGithubUrl = rawUrl,
            customMirrorPrefix = customMirrorPrefix
        )
    }

    fun buildDownloadCandidateUrls(
        rawGithubUrl: String,
        customMirrorPrefix: String = ""
    ): List<Pair<String, String>> {
        return A7cPluginUpdateParser.buildOfficialFirstUrls(
            rawGithubUrl = rawGithubUrl,
            customMirrorPrefix = customMirrorPrefix
        )
    }

    fun normalizeSha256Hex(raw: String?): String? {
        val cleaned = raw?.trim()
            ?.removePrefix("sha256:")
            ?.removePrefix("SHA256:")
            ?.trim()
            ?: return null
        return if (HEX_64_REGEX.matches(cleaned)) cleaned.lowercase() else null
    }

    fun selectApkAsset(assets: List<AppReleaseAsset>): AppReleaseAsset? {
        val apkCandidates = assets.filter { asset ->
            val lower = asset.name.lowercase()
            asset.downloadUrl.isNotBlank() &&
                lower.endsWith(".apk") &&
                !lower.contains("androidtest")
        }
        if (apkCandidates.isEmpty()) return null

        fun isReleaseCandidate(asset: AppReleaseAsset): Boolean {
            val lower = asset.name.lowercase()
            return !lower.contains("debug") && !lower.contains("unsigned")
        }

        val releaseApks = apkCandidates.filter(::isReleaseCandidate)
        val pool = if (releaseApks.isNotEmpty()) releaseApks else return null

        return pool.firstOrNull { it.name.lowercase().startsWith("cardpick") }
            ?: pool.firstOrNull { it.name.lowercase().startsWith("app-release") }
            ?: pool.firstOrNull()
    }

    fun selectChecksumAsset(
        assets: List<AppReleaseAsset>,
        apkAssetName: String
    ): AppReleaseAsset? {
        val valid = assets.filter { it.downloadUrl.isNotBlank() }
        val apkLower = apkAssetName.lowercase()
        val apkBaseLower = apkLower.removeSuffix(".apk")

        // 1. Exact sidecar `<apk>.sha256` or `<apk>.sha256.txt`
        valid.firstOrNull { asset ->
            val lower = asset.name.lowercase()
            lower == "$apkLower.sha256" || lower == "$apkLower.sha256.txt"
        }?.let { return it }

        // 2. Standard checksum manifest (`SHA256SUMS.txt`, `SHA256SUMS`, `checksums.txt`)
        valid.firstOrNull { asset ->
            val lower = asset.name.lowercase()
            lower == "sha256sums.txt" || lower == "sha256sums" || lower == "checksums.txt"
        }?.let { return it }

        // 3. Matching base name `.sha256` or sole `.sha256` asset
        valid.firstOrNull { asset ->
            val lower = asset.name.lowercase()
            lower.endsWith(".sha256") && lower.contains(apkBaseLower)
        }?.let { return it }

        val shaAssets = valid.filter { asset ->
            val lower = asset.name.lowercase()
            lower.endsWith(".sha256") || lower.endsWith(".sha256.txt")
        }
        return shaAssets.singleOrNull()
    }

    fun extractSha256FromChecksumFile(content: String, apkFileName: String): String? {
        val sums = A7cPluginUpdateParser.parseSha256Sums(content)
        if (sums.isNotEmpty()) {
            val exact = sums[apkFileName]
            if (exact != null) return normalizeSha256Hex(exact)
            val ci = sums.entries.firstOrNull { it.key.equals(apkFileName, ignoreCase = true) }?.value
            // Never substitute another file's hash when a multi-entry manifest exists
            return normalizeSha256Hex(ci)
        }
        val bareLines = content.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .toList()
        if (bareLines.size == 1) {
            return normalizeSha256Hex(bareLines.first())
        }
        return null
    }

    fun extractSha256FromReleaseBody(body: String, apkFileName: String? = null): String? {
        if (body.isBlank()) return null
        if (!apkFileName.isNullOrBlank()) {
            val sums = A7cPluginUpdateParser.parseSha256Sums(body)
            val matched = sums[apkFileName]
                ?: sums.entries.firstOrNull { it.key.equals(apkFileName, ignoreCase = true) }?.value
            if (matched != null) {
                normalizeSha256Hex(matched)?.let { return it }
            }
        }
        val match = BODY_SHA256_REGEX.find(body) ?: return null
        return normalizeSha256Hex(match.groupValues[1])
    }

    fun parseLatestStableRelease(json: String): AppReleaseInfo? {
        val parsed = runCatching { MiniJsonParser.parse(json) }.getOrNull() ?: return null
        val releaseObjects: List<Map<String, Any?>> = when (parsed) {
            is List<*> -> parsed.mapNotNull { it as? Map<String, Any?> }
            is Map<*, *> -> listOf(
                @Suppress("UNCHECKED_CAST")
                (parsed as Map<String, Any?>)
            )
            else -> return null
        }

        val candidates = releaseObjects.mapNotNull(::parseSingleReleaseObject)
        return candidates.maxByOrNull { it.version }
    }

    private fun parseSingleReleaseObject(obj: Map<String, Any?>): AppReleaseInfo? {
        val isDraft = obj["draft"] as? Boolean ?: false
        val isPreRelease = obj["prerelease"] as? Boolean ?: false
        if (isDraft || isPreRelease) return null

        val tagName = (obj["tag_name"] as? String)?.trim().orEmpty()
        val version = parseSemanticVersion(tagName) ?: return null
        // Extra safety: ignore tags carrying pre-release suffixes even if GitHub flag wasn't checked
        if (version.preRelease != null) return null

        val rawAssets = obj["assets"] as? List<*> ?: return null
        val assets = rawAssets.mapNotNull { item ->
            val assetObj = item as? Map<*, *> ?: return@mapNotNull null
            val name = (assetObj["name"] as? String)?.trim().orEmpty()
            val url = (assetObj["browser_download_url"] as? String)?.trim().orEmpty()
            val size = (assetObj["size"] as? Number)?.toLong() ?: 0L
            if (name.isEmpty() || url.isEmpty()) null else AppReleaseAsset(name, url, size)
        }

        val apkAsset = selectApkAsset(assets) ?: return null
        val checksumAsset = selectChecksumAsset(assets, apkAsset.name)
        val body = (obj["body"] as? String).orEmpty()
        val bodySha = extractSha256FromReleaseBody(body, apkAsset.name)
        val title = (obj["name"] as? String)?.trim().orEmpty().ifBlank { tagName }
        val publishedAt = (obj["published_at"] as? String)?.trim().orEmpty()
        val htmlUrl = (obj["html_url"] as? String)?.trim().orEmpty()

        return AppReleaseInfo(
            tagName = tagName,
            version = version,
            title = title,
            body = body,
            publishedAt = publishedAt,
            htmlUrl = htmlUrl,
            apkAsset = apkAsset,
            checksumAsset = checksumAsset,
            bodySha256 = bodySha,
            resolvedSha256 = bodySha
        )
    }

    fun formatPublishedDate(isoString: String): String {
        val trimmed = isoString.trim()
        if (trimmed.isEmpty()) return ""
        return ISO_DATE_REGEX.find(trimmed)?.groupValues?.get(1) ?: trimmed
    }

    fun sanitizeTagForFileName(tagName: String): String {
        val cleaned = TAG_SANITIZE_REGEX.replace(tagName.trim(), "_")
        return cleaned.ifBlank { "latest" }
    }
}

/**
 * Pure Kotlin throttling & ignore policy for silent vs manual update checks.
 */
object AppUpdatePolicy {

    fun shouldPerformSilentCheck(
        autoCheckEnabled: Boolean,
        lastCheckTimeMs: Long,
        nowMs: Long,
        cooldownMs: Long = UPDATE_CHECK_COOLDOWN_MS
    ): Boolean {
        if (!autoCheckEnabled) return false
        if (lastCheckTimeMs <= 0L) return true
        return (nowMs - lastCheckTimeMs) >= cooldownMs
    }

    fun isVersionIgnored(remoteTag: String, ignoredVersionTag: String): Boolean {
        val remote = remoteTag.trim()
        val ignored = ignoredVersionTag.trim()
        if (remote.isEmpty() || ignored.isEmpty()) return false
        if (remote.equals(ignored, ignoreCase = true)) return true
        val remoteSemver = AppUpdateParser.parseSemanticVersion(remote)
        val ignoredSemver = AppUpdateParser.parseSemanticVersion(ignored)
        return remoteSemver != null && ignoredSemver != null && remoteSemver == ignoredSemver
    }

    fun shouldPromptUpdate(
        remoteTag: String,
        currentVersion: String,
        ignoredVersionTag: String,
        isManual: Boolean
    ): Boolean {
        if (!AppUpdateParser.isNewerVersion(remoteTag, currentVersion)) return false
        if (!isManual && isVersionIgnored(remoteTag, ignoredVersionTag)) return false
        return true
    }
}

/**
 * Pure JVM streaming SHA-256 verification and `cacheDir/updates/` cleanup helpers.
 */
object AppUpdateFileHelper {

    fun expectedApkFileName(tagName: String): String {
        val safeTag = AppUpdateParser.sanitizeTagForFileName(tagName)
        return "CardPick-$safeTag.apk"
    }

    fun extractTagFromCachedFileName(fileName: String): String? {
        if (!fileName.startsWith("CardPick-") || !fileName.endsWith(".apk")) return null
        return fileName.removePrefix("CardPick-").removeSuffix(".apk").takeIf { it.isNotBlank() }
    }

    fun computeFileSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(32 * 1024)
        FileInputStream(file).use { input ->
            while (true) {
                val n = input.read(buffer)
                if (n <= 0) break
                digest.update(buffer, 0, n)
            }
        }
        val bytes = digest.digest()
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            sb.append(String.format("%02x", b))
        }
        return sb.toString()
    }

    fun verifyFileSha256(file: File, expectedHex: String): Boolean {
        val normalized = AppUpdateParser.normalizeSha256Hex(expectedHex) ?: return false
        if (!file.exists() || !file.isFile || file.length() <= 0L) return false
        val actual = runCatching { computeFileSha256(file) }.getOrNull() ?: return false
        return actual == normalized
    }

    fun verifyOrDeleteApk(file: File, expectedHex: String?): ApkVerifyStatus {
        val normalized = AppUpdateParser.normalizeSha256Hex(expectedHex)
        if (normalized == null) {
            if (file.exists()) runCatching { file.delete() }
            return ApkVerifyStatus.MISSING_CHECKSUM
        }
        if (!file.exists() || !file.isFile || file.length() <= 0L) {
            if (file.exists()) runCatching { file.delete() }
            return ApkVerifyStatus.FILE_MISSING
        }
        val actual = runCatching { computeFileSha256(file) }.getOrNull()
        return if (actual == normalized) {
            ApkVerifyStatus.VALID
        } else {
            runCatching { file.delete() }
            ApkVerifyStatus.CHECKSUM_MISMATCH
        }
    }

    fun cleanupUpdatesDir(updatesDir: File, keepFileName: String? = null) {
        if (!updatesDir.exists() || !updatesDir.isDirectory) return
        val files = updatesDir.listFiles() ?: return
        for (f in files) {
            if (!f.isFile) continue
            val name = f.name
            if (keepFileName != null && name == keepFileName) continue
            if (name.endsWith(".apk", ignoreCase = true) || name.endsWith(".part", ignoreCase = true)) {
                runCatching { f.delete() }
            }
        }
    }

    fun cleanupStaleApks(updatesDir: File, currentVersion: String) {
        if (!updatesDir.exists() || !updatesDir.isDirectory) return
        val files = updatesDir.listFiles() ?: return
        for (f in files) {
            if (!f.isFile) continue
            val name = f.name
            if (name.endsWith(".part", ignoreCase = true)) {
                runCatching { f.delete() }
                continue
            }
            if (name.endsWith(".apk", ignoreCase = true)) {
                val tag = extractTagFromCachedFileName(name)
                if (tag == null || !AppUpdateParser.isNewerVersion(tag, currentVersion)) {
                    runCatching { f.delete() }
                }
            }
        }
    }
}

/**
 * Android network & installer coordinator for CardPick in-app updates via GitHub Releases.
 *
 * Security alignment with [A7cPluginUpdater]:
 * - Fetches trust-anchor metadata (Releases API + checksum asset) from official `github.com` FIRST,
 *   falling back to the same configured/built-in mirror list only when official access fails.
 * - Requires a valid 64-hex SHA-256 digest (from `.sha256` / `SHA256SUMS.txt`, or explicit release
 *   body fallback). Refuses installation if SHA-256 is completely missing or mismatches.
 * - Streams APK to a `.part` temp file, deletes it immediately on cancellation or hash mismatch,
 *   and atomically promotes verified APKs into `cacheDir/updates/`.
 */
object AppUpdater {

    const val UPDATES_SUBDIR = "updates"

    private const val CONNECT_TIMEOUT_MS = 5_000
    private const val METADATA_READ_TIMEOUT_MS = 9_000
    private const val APK_READ_TIMEOUT_MS = 15_000
    private const val MAX_API_BYTES = 2 * 1024 * 1024
    private const val MAX_CHECKSUM_BYTES = 256 * 1024
    private const val MAX_APK_BYTES = 256L * 1024L * 1024L
    private const val PROGRESS_INTERVAL_MS = 80L
    private const val PROGRESS_STEP_BYTES = 128L * 1024L

    fun updatesDir(context: Context): File = File(context.cacheDir, UPDATES_SUBDIR)

    fun cleanupStaleApksOnStartup(context: Context, currentVersion: String) {
        AppUpdateFileHelper.cleanupStaleApks(updatesDir(context), currentVersion)
    }

    fun cleanupAllCachedUpdates(context: Context) {
        AppUpdateFileHelper.cleanupUpdatesDir(updatesDir(context), keepFileName = null)
    }

    fun findVerifiedCachedApk(context: Context, release: AppReleaseInfo): File? {
        val expectedSha = AppUpdateParser.normalizeSha256Hex(release.resolvedSha256) ?: return null
        val file = File(updatesDir(context), AppUpdateFileHelper.expectedApkFileName(release.tagName))
        return if (AppUpdateFileHelper.verifyOrDeleteApk(file, expectedSha) == ApkVerifyStatus.VALID) {
            file
        } else {
            null
        }
    }

    fun canRequestPackageInstalls(context: Context): Boolean {
        return context.packageManager.canRequestPackageInstalls()
    }

    fun buildUnknownSourcesIntent(context: Context): Intent {
        return Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        )
    }

    fun buildInstallApkIntent(context: Context, apkFile: File): Intent {
        val authority = "${context.packageName}.fileprovider"
        val apkUri = FileProvider.getUriForFile(context, authority, apkFile)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    suspend fun checkForUpdate(
        currentVersion: String,
        customMirrorPrefix: String = ""
    ): AppUpdateCheckResult = withContext(Dispatchers.IO) {
        val candidates = AppUpdateParser.buildMetadataCandidateUrls(
            rawUrl = AppUpdateParser.RELEASES_API_URL,
            customMirrorPrefix = customMirrorPrefix
        )
        var rateLimitedCode: Int? = null
        var lastError: String? = null
        var matchedJson: String? = null
        var matchedSourceLabel = ""

        for ((url, label) in candidates) {
            currentCoroutineContext().ensureActive()
            val isOfficial = A7cPluginUpdateParser.isOfficialGithubSource(label)
            val result = fetchMetadataText(
                urlStr = url,
                maxBytes = MAX_API_BYTES,
                userAgent = "CardPick-Android/$currentVersion",
                accept = "application/vnd.github+json",
                isGitHubApi = isOfficial
            )
            when (result) {
                is FetchTextResult.Ok -> {
                    // Reject HTML error pages returned with HTTP 200 by broken mirrors
                    val trimmed = result.text.trimStart()
                    if (trimmed.startsWith("[") || trimmed.startsWith("{")) {
                        matchedJson = result.text
                        matchedSourceLabel = label
                        break
                    } else {
                        lastError = "Invalid JSON response from $label"
                    }
                }
                is FetchTextResult.HttpError -> {
                    if (result.code == 404 && isOfficial) {
                        return@withContext AppUpdateCheckResult.UpToDate(latestTag = null)
                    }
                    if (result.code == 403 || result.code == 429) {
                        rateLimitedCode = result.code
                    }
                    lastError = "HTTP ${result.code}"
                }
                is FetchTextResult.Failure -> {
                    lastError = result.message
                }
            }
        }

        val json = matchedJson ?: run {
            // Stage 2 fallback: `github.com/releases.atom` avoids `api.github.com` 403/429 rate limits
            // and works with mirrors that only proxy `github.com` release URLs.
            val atomFallback = checkViaReleasesAtomFallback(currentVersion, customMirrorPrefix)
            if (atomFallback != null) {
                return@withContext atomFallback
            }
            return@withContext if (rateLimitedCode != null) {
                AppUpdateCheckResult.RateLimited(rateLimitedCode)
            } else {
                AppUpdateCheckResult.NetworkError(
                    lastError ?: AppStrings.get(R.string.app_update_err_network, "Network request failed")
                )
            }
        }

        val baseRelease = AppUpdateParser.parseLatestStableRelease(json)
            ?: return@withContext AppUpdateCheckResult.UpToDate(latestTag = null)

        if (!AppUpdateParser.isNewerVersion(baseRelease.tagName, currentVersion)) {
            return@withContext AppUpdateCheckResult.UpToDate(latestTag = baseRelease.tagName)
        }

        // Resolve SHA-256: asset sidecar/manifest FIRST, release body fallback SECOND
        var resolvedSha: String? = null
        var checksumSourceLabel = ""
        var isChecksumOfficial = false

        val checksumAsset = baseRelease.checksumAsset
        if (checksumAsset != null) {
            val shaCandidates = AppUpdateParser.buildMetadataCandidateUrls(
                rawUrl = checksumAsset.downloadUrl,
                customMirrorPrefix = customMirrorPrefix
            )
            for ((url, label) in shaCandidates) {
                currentCoroutineContext().ensureActive()
                val res = fetchMetadataText(
                    urlStr = url,
                    maxBytes = MAX_CHECKSUM_BYTES,
                    userAgent = "CardPick-Android/$currentVersion",
                    accept = "*/*",
                    isGitHubApi = false
                )
                if (res is FetchTextResult.Ok) {
                    val extracted = AppUpdateParser.extractSha256FromChecksumFile(
                        content = res.text,
                        apkFileName = baseRelease.apkAsset.name
                    )
                    if (extracted != null) {
                        resolvedSha = extracted
                        checksumSourceLabel = label
                        isChecksumOfficial = url == checksumAsset.downloadUrl
                        break
                    }
                }
            }
        }

        if (resolvedSha == null && baseRelease.bodySha256 != null) {
            resolvedSha = baseRelease.bodySha256
            checksumSourceLabel = matchedSourceLabel
            isChecksumOfficial = A7cPluginUpdateParser.isOfficialGithubSource(matchedSourceLabel)
        }

        AppUpdateCheckResult.UpdateAvailable(
            baseRelease.copy(
                resolvedSha256 = resolvedSha,
                metadataSourceLabel = matchedSourceLabel,
                checksumSourceLabel = checksumSourceLabel,
                isChecksumFromOfficialGitHub = isChecksumOfficial
            )
        )
    }

    suspend fun downloadAndVerifyApk(
        context: Context,
        release: AppReleaseInfo,
        currentVersion: String,
        customMirrorPrefix: String = "",
        onProgress: (downloadedBytes: Long, totalBytes: Long, sourceLabel: String) -> Unit
    ): AppApkDownloadResult = withContext(Dispatchers.IO) {
        val expectedSha = AppUpdateParser.normalizeSha256Hex(release.resolvedSha256)
            ?: return@withContext AppApkDownloadResult.MissingChecksum

        val dir = updatesDir(context)
        if (!dir.exists()) dir.mkdirs()

        val targetName = AppUpdateFileHelper.expectedApkFileName(release.tagName)
        val targetFile = File(dir, targetName)
        if (AppUpdateFileHelper.verifyOrDeleteApk(targetFile, expectedSha) == ApkVerifyStatus.VALID) {
            return@withContext AppApkDownloadResult.Success(
                apkFile = targetFile,
                sourceLabel = release.metadataSourceLabel,
                reusedCache = true
            )
        }

        AppUpdateFileHelper.cleanupUpdatesDir(dir, keepFileName = null)
        val partFile = File(dir, "$targetName.part")

        val candidates = AppUpdateParser.buildDownloadCandidateUrls(
            rawGithubUrl = release.apkAsset.downloadUrl,
            customMirrorPrefix = customMirrorPrefix
        )
        var lastError: String? = null
        var sawChecksumMismatch = false

        for ((url, label) in candidates) {
            currentCoroutineContext().ensureActive()
            runCatching { if (partFile.exists()) partFile.delete() }
            try {
                val actualSha = streamDownloadWithSha256(
                    urlStr = url,
                    destFile = partFile,
                    expectedSizeBytes = release.apkAsset.sizeBytes,
                    userAgent = "CardPick-Android/$currentVersion",
                    sourceLabel = label,
                    onProgress = onProgress
                )
                if (actualSha == expectedSha) {
                    if (targetFile.exists()) runCatching { targetFile.delete() }
                    val promoted = partFile.renameTo(targetFile)
                    if (!promoted) {
                        partFile.copyTo(targetFile, overwrite = true)
                        runCatching { partFile.delete() }
                    }
                    if (AppUpdateFileHelper.verifyOrDeleteApk(targetFile, expectedSha) != ApkVerifyStatus.VALID) {
                        sawChecksumMismatch = true
                        lastError = "Post-rename SHA-256 verification failed"
                        continue
                    }
                    return@withContext AppApkDownloadResult.Success(
                        apkFile = targetFile,
                        sourceLabel = label,
                        reusedCache = false
                    )
                } else {
                    sawChecksumMismatch = true
                    runCatching { partFile.delete() }
                    lastError = "SHA-256 mismatch from $label"
                }
            } catch (ce: CancellationException) {
                runCatching { partFile.delete() }
                throw ce
            } catch (e: Exception) {
                runCatching { partFile.delete() }
                lastError = e.message ?: e.javaClass.simpleName
            }
        }

        if (sawChecksumMismatch) {
            AppApkDownloadResult.ChecksumMismatch(lastError ?: "SHA-256 verification failed")
        } else {
            AppApkDownloadResult.Failed(lastError ?: "Download failed across all sources")
        }
    }

    private suspend fun checkViaReleasesAtomFallback(
        currentVersion: String,
        customMirrorPrefix: String
    ): AppUpdateCheckResult? {
        val atomCandidates = AppUpdateParser.buildMetadataCandidateUrls(
            rawUrl = AppUpdateParser.RELEASES_ATOM_URL,
            customMirrorPrefix = customMirrorPrefix
        )
        var atomText: String? = null
        var atomSource = ""
        for ((url, label) in atomCandidates) {
            currentCoroutineContext().ensureActive()
            val res = fetchMetadataText(
                urlStr = url,
                maxBytes = MAX_API_BYTES,
                userAgent = "CardPick-Android/$currentVersion",
                accept = "application/atom+xml,application/xml,*/*",
                isGitHubApi = false
            )
            if (res is FetchTextResult.Ok && res.text.contains("<feed", ignoreCase = true)) {
                atomText = res.text
                atomSource = label
                break
            }
        }
        val feed = atomText ?: return null
        val candidate = AppUpdateParser.parseLatestStableFromReleasesAtom(feed)
            ?: return AppUpdateCheckResult.UpToDate(latestTag = null)
        if (!AppUpdateParser.isNewerVersion(candidate.tagName, currentVersion)) {
            return AppUpdateCheckResult.UpToDate(latestTag = candidate.tagName)
        }

        val tag = candidate.tagName
        var apkFileName = AppUpdateFileHelper.expectedApkFileName(tag)
        var resolvedSha: String? = null
        var checksumSourceLabel = ""
        var isChecksumOfficial = false

        // Prefer SHA256SUMS.txt to discover exact APK filename and hash
        val sumsUrl = AppUpdateParser.releaseDownloadUrl(tag, "SHA256SUMS.txt")
        for ((url, label) in AppUpdateParser.buildMetadataCandidateUrls(sumsUrl, customMirrorPrefix)) {
            currentCoroutineContext().ensureActive()
            val res = fetchMetadataText(
                urlStr = url,
                maxBytes = MAX_CHECKSUM_BYTES,
                userAgent = "CardPick-Android/$currentVersion",
                accept = "*/*",
                isGitHubApi = false
            )
            if (res is FetchTextResult.Ok) {
                val sums = A7cPluginUpdateParser.parseSha256Sums(res.text)
                val matchedApk = AppUpdateParser.selectApkAsset(
                    sums.keys.map { name ->
                        AppReleaseAsset(name, AppUpdateParser.releaseDownloadUrl(tag, name), 0L)
                    }
                )
                if (matchedApk != null) {
                    apkFileName = matchedApk.name
                    resolvedSha = AppUpdateParser.normalizeSha256Hex(sums[matchedApk.name])
                    checksumSourceLabel = label
                    isChecksumOfficial = url == sumsUrl
                    break
                }
            }
        }

        // Secondary probe: canonical sidecar `<apk>.sha256`
        if (resolvedSha == null) {
            val sidecarUrl = AppUpdateParser.releaseDownloadUrl(tag, "$apkFileName.sha256")
            for ((url, label) in AppUpdateParser.buildMetadataCandidateUrls(sidecarUrl, customMirrorPrefix)) {
                currentCoroutineContext().ensureActive()
                val res = fetchMetadataText(
                    urlStr = url,
                    maxBytes = MAX_CHECKSUM_BYTES,
                    userAgent = "CardPick-Android/$currentVersion",
                    accept = "*/*",
                    isGitHubApi = false
                )
                if (res is FetchTextResult.Ok) {
                    val extracted = AppUpdateParser.extractSha256FromChecksumFile(res.text, apkFileName)
                    if (extracted != null) {
                        resolvedSha = extracted
                        checksumSourceLabel = label
                        isChecksumOfficial = url == sidecarUrl
                        break
                    }
                }
            }
        }

        if (resolvedSha == null) {
            resolvedSha = AppUpdateParser.extractSha256FromReleaseBody(candidate.bodySummary, apkFileName)
            if (resolvedSha != null) {
                checksumSourceLabel = atomSource
                isChecksumOfficial = A7cPluginUpdateParser.isOfficialGithubSource(atomSource)
            }
        }

        val apkAsset = AppReleaseAsset(
            name = apkFileName,
            downloadUrl = AppUpdateParser.releaseDownloadUrl(tag, apkFileName),
            sizeBytes = 0L
        )
        return AppUpdateCheckResult.UpdateAvailable(
            AppReleaseInfo(
                tagName = tag,
                version = candidate.version,
                title = candidate.title,
                body = candidate.bodySummary,
                publishedAt = candidate.updatedAt,
                htmlUrl = "https://github.com/${AppUpdateParser.REPO_OWNER}/${AppUpdateParser.REPO_NAME}/releases/tag/$tag",
                apkAsset = apkAsset,
                checksumAsset = null,
                bodySha256 = resolvedSha,
                resolvedSha256 = resolvedSha,
                metadataSourceLabel = atomSource,
                checksumSourceLabel = checksumSourceLabel,
                isChecksumFromOfficialGitHub = isChecksumOfficial
            )
        )
    }

    private sealed interface FetchTextResult {
        data class Ok(val text: String) : FetchTextResult
        data class HttpError(val code: Int) : FetchTextResult
        data class Failure(val message: String) : FetchTextResult
    }

    private suspend fun fetchMetadataText(
        urlStr: String,
        maxBytes: Int,
        userAgent: String,
        accept: String,
        isGitHubApi: Boolean
    ): FetchTextResult {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = true
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = METADATA_READ_TIMEOUT_MS
            setRequestProperty("User-Agent", userAgent)
            setRequestProperty("Accept", accept)
            if (isGitHubApi) {
                setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            }
        }
        val cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
            if (cause != null) runCatching { conn.disconnect() }
        }
        return try {
            val code = conn.responseCode
            if (code !in 200..299) {
                return FetchTextResult.HttpError(code)
            }
            val declaredLen = conn.contentLengthLong
            if (declaredLen > maxBytes) {
                return FetchTextResult.Failure("Payload too large ($declaredLen bytes)")
            }
            val bytes = conn.inputStream.use { input ->
                A7cPluginUpdater.readBoundedBytes(input, maxBytes)
            }
            FetchTextResult.Ok(bytes.toString(Charsets.UTF_8))
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            FetchTextResult.Failure(e.message ?: e.javaClass.simpleName)
        } finally {
            cancelHandle?.dispose()
            runCatching { conn.disconnect() }
        }
    }

    private suspend fun streamDownloadWithSha256(
        urlStr: String,
        destFile: File,
        expectedSizeBytes: Long,
        userAgent: String,
        sourceLabel: String,
        onProgress: (downloadedBytes: Long, totalBytes: Long, sourceLabel: String) -> Unit
    ): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = true
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = APK_READ_TIMEOUT_MS
            setRequestProperty("User-Agent", userAgent)
            setRequestProperty("Accept", "application/vnd.android.package-archive,*/*")
        }
        val cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
            if (cause != null) runCatching { conn.disconnect() }
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IOException("HTTP $code")
            }
            val contentLen = conn.contentLengthLong
            if (contentLen > MAX_APK_BYTES) {
                throw IOException("APK exceeds size limit ($contentLen bytes)")
            }
            val totalBytes = when {
                contentLen > 0L -> contentLen
                expectedSizeBytes > 0L -> expectedSizeBytes
                else -> -1L
            }

            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(32 * 1024)
            var downloaded = 0L
            var lastNotifyMs = 0L
            var lastNotifyBytes = 0L

            onProgress(0L, totalBytes, sourceLabel)
            conn.inputStream.use { input ->
                FileOutputStream(destFile).use { output ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buffer)
                        if (n <= 0) break
                        downloaded += n
                        if (downloaded > MAX_APK_BYTES) {
                            throw IOException("APK exceeds size limit")
                        }
                        output.write(buffer, 0, n)
                        digest.update(buffer, 0, n)

                        val now = System.currentTimeMillis()
                        if (now - lastNotifyMs >= PROGRESS_INTERVAL_MS ||
                            downloaded - lastNotifyBytes >= PROGRESS_STEP_BYTES
                        ) {
                            lastNotifyMs = now
                            lastNotifyBytes = downloaded
                            onProgress(downloaded, totalBytes, sourceLabel)
                        }
                    }
                    output.fd.sync()
                }
            }
            onProgress(downloaded, if (totalBytes > 0L) totalBytes else downloaded, sourceLabel)

            val hashBytes = digest.digest()
            val sb = StringBuilder(hashBytes.size * 2)
            for (b in hashBytes) {
                sb.append(String.format("%02x", b))
            }
            return sb.toString()
        } finally {
            cancelHandle?.dispose()
            runCatching { conn.disconnect() }
        }
    }
}
