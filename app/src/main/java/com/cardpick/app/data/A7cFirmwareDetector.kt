package com.cardpick.app.data

import java.security.MessageDigest

/**
 * Supported Sony α7C (ILCE-7C) firmware plugin channels.
 * - [FW_200]: Upstream `waisiwei17/sony-a7c-open-plugin` (FW 2.00)
 * - [FW_203]: Community adapter `yyffqq261020-yu/sony-a7c-fw203-adapter` (FW 2.03)
 */
enum class A7cFirmwareChannel(
    val shortLabel: String,
    val firmwareVersionText: String,
    val repoOwner: String,
    val repoName: String,
    val backupNamespacePrefix: String
) {
    FW_200(
        shortLabel = "FW\u00A02.00",
        firmwareVersionText = "ILCE-7C / Ver. 2.00",
        repoOwner = "waisiwei17",
        repoName = "sony-a7c-open-plugin",
        backupNamespacePrefix = "" // Preserves backward compatibility with existing FW 2.00 backups
    ),
    FW_203(
        shortLabel = "FW\u00A02.03",
        firmwareVersionText = "ILCE-7C / Ver. 2.03",
        repoOwner = "yyffqq261020-yu",
        repoName = "sony-a7c-fw203-adapter",
        backupNamespacePrefix = "fw203_"
    );

    val repoWebUrl: String
        get() = "https://github.com/$repoOwner/$repoName"

    val releasesAtomUrl: String
        get() = "https://github.com/$repoOwner/$repoName/releases.atom"

    val releasesApiLatestUrl: String
        get() = "https://api.github.com/repos/$repoOwner/$repoName/releases/latest"

    fun releaseDownloadUrl(tag: String, fileName: String): String {
        return "https://github.com/$repoOwner/$repoName/releases/download/$tag/$fileName"
    }

    fun releaseWebUrl(tag: String): String {
        return "https://github.com/$repoOwner/$repoName/releases/tag/$tag"
    }

    fun rawMainFileUrl(repoPath: String): String {
        val clean = repoPath.trimStart('/')
        return "https://raw.githubusercontent.com/$repoOwner/$repoName/main/$clean"
    }

    fun blobMainWebUrl(repoPath: String): String {
        val clean = repoPath.trimStart('/')
        return "https://github.com/$repoOwner/$repoName/blob/main/$clean"
    }

    companion object {
        fun fromStoredName(raw: String?): A7cFirmwareChannel? {
            return entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) }
        }
    }
}

enum class A7cFirmwareDetectionStatus {
    /** Card matches known FW 2.00 fingerprints with no cross-firmware conflict. */
    MATCHED_FW_200,

    /** Card matches known FW 2.03 v1.x fingerprints with no cross-firmware conflict. */
    MATCHED_FW_203,

    /** Card matches legacy FW 2.03 v0.4.0 / v0.5.0 / v0.5.1 base-loader mods (PC reinstall required). */
    LEGACY_V0X_NEEDS_PC,

    /** Card mixes FW 2.00 and FW 2.03 mods, or contains forbidden `OpenGateCheck.mod`. */
    MIXED_CONFLICT,

    /** Card `mods/` is empty or contains unknown/unrecognized `.mod` hashes with no cross-firmware conflict. */
    UNKNOWN_OR_EMPTY
}

enum class A7cModFingerprintClass {
    FW_200,
    FW_203_V1X,
    FW_203_LEGACY_V0X,
    FORBIDDEN_OPENGATE_CHECK,
    UNKNOWN
}

data class A7cModFingerprintMatch(
    val fileName: String,
    val sha256: String,
    val classification: A7cModFingerprintClass,
    val matchedReleaseTags: List<String> = emptyList(),
    val isKnownOfficialModName: Boolean = false
)

data class A7cFirmwareDetectionResult(
    val status: A7cFirmwareDetectionStatus,
    val recommendedChannel: A7cFirmwareChannel?,
    val detectedReleaseHint: String? = null,
    val fileMatches: List<A7cModFingerprintMatch> = emptyList(),
    val hasUnknownOfficialMod: Boolean = false,
    val hasForbiddenOpenGateCheck: Boolean = false,
    val signatureHash: String = ""
) {
    val isHardBlocked: Boolean
        get() = status == A7cFirmwareDetectionStatus.MIXED_CONFLICT ||
            status == A7cFirmwareDetectionStatus.LEGACY_V0X_NEEDS_PC

    val canManuallySelectChannel: Boolean
        get() = status == A7cFirmwareDetectionStatus.UNKNOWN_OR_EMPTY
}

/**
 * Pure Kotlin set-based SHA-256 fingerprint detector for Sony α7C SD card `mods/`.
 *
 * Built directly from official release profiles in `yyffqq261020-yu/sony-a7c-fw203-adapter`
 * (`profiles/v0.4.0-fw203.json` through `profiles/v1.2.0-fw203.json`) and upstream
 * `waisiwei17/sony-a7c-open-plugin` experimental mod hashes.
 *
 * Design rules aligned with `sony-a7c-fw203-adapter#7`:
 * - Matches as a SET of `(fileName, sha256)` — never trusts filenames, SMOD headers, or EXIF alone.
 * - Immediately blocks mixed 2.00/2.03 cards, `OpenGateCheck.mod`, and legacy v0.x base-loader cards.
 * - Surfaces per-file classification so the UI can clearly explain any anomaly or conflict.
 */
object A7cFirmwareDetector {

    const val FW203_INSTALL_GUIDE_URL =
        "https://github.com/yyffqq261020-yu/sony-a7c-fw203-adapter/blob/v1.2.0/docs/V120_INSTALL.md"
    const val FW203_OPTIONAL_GUIDE_URL =
        "https://github.com/yyffqq261020-yu/sony-a7c-fw203-adapter/blob/v1.2.0/docs/V120_OPTIONAL.md"
    const val FW203_NOTICE_URL =
        "https://github.com/yyffqq261020-yu/sony-a7c-fw203-adapter/blob/v1.2.0/NOTICE"

    private data class ReleaseProfile(
        val tag: String,
        val isLegacyV0x: Boolean,
        val mainMods: Map<String, String>
    )

    // --- FW 2.03 v1.x official profiles (main package, sha256_after) ---
    private val FW203_V10_MAIN: Map<String, String> = mapOf(
        "menutouchfull.mod" to "11167ce6e5e803d2ac975b159c03057b2811b81f6cf6fb908a38dfefd4740e3e",
        "lookpicker.mod" to "c87013d778b9cc0ef4ef211f7f5118681a1163cfaf73f539d5a7abcb05e57ca6",
        "aspectcrop.mod" to "a27706a75811ae1f0931baea62d85646eb5e26fdd7366c6fbee2796206c56557",
        "shuttersound.mod" to "0e464394358fb0b70873c398cfde5ab884be3dae04cb756f428d71c4aef3e78f",
        "screencal.mod" to "2f6407e00c40a749630e17305f8e2acd02cd54a0015f87c583b4d274605ec86b",
        "rearlcd60fps.mod" to "810f5ef6e73bbaf5802ceab7e6df82a9752f819ae131cddf71f6f9bfaad3a5b0"
    )

    private val FW203_V110_MAIN: Map<String, String> = mapOf(
        "aspectcrop.mod" to "e45a0e2c0a02b0c2e28c0c9abe0824edf0c82ab25dd6c4943e3cf7d485c27599",
        "focusbracket.mod" to "85f6c80f1e1d8fe9621f14b40b21d47784cc31f9eb99692bc0a99ecb43082ae6",
        "lookpicker.mod" to "c693db2868a2fc45854553e70065e702d2677f8d1fd85fe10d5074e16293f1a5",
        "menutouchfull.mod" to "11167ce6e5e803d2ac975b159c03057b2811b81f6cf6fb908a38dfefd4740e3e",
        "rearlcd60fps.mod" to "810f5ef6e73bbaf5802ceab7e6df82a9752f819ae131cddf71f6f9bfaad3a5b0",
        "screencal.mod" to "dc89167911d8f2a6d6b7a51605b1757edb37c43f230d35f3354f5520b9f254d2",
        "shuttersound.mod" to "5da57910462f6be50d5996679635b7524997b9bfb55ffeaf62b1dd11b3125149"
    )

    private val FW203_V120_MAIN: Map<String, String> = mapOf(
        "aspectcrop.mod" to "da331a6b992e4bd79d918da79fdf7f352480226dcf33e4ee57aef4440f300600",
        "focusbracket.mod" to "85f6c80f1e1d8fe9621f14b40b21d47784cc31f9eb99692bc0a99ecb43082ae6",
        "gallerytouch.mod" to "cb228ead22ce93faccdd42805191f0782fdaaaa4f1b98cc408869315c956d346",
        "histlevel.mod" to "714811110e74b3cdf76fbc3dfaf71a5bea8354d6f7d3a3ad1d8aca738bbd6c04",
        "lookpicker.mod" to "62e1179e43a23fc2617cd9810e961620e01426c051ca21e3c261d4665c90dfe1",
        "menutouchfull.mod" to "11167ce6e5e803d2ac975b159c03057b2811b81f6cf6fb908a38dfefd4740e3e",
        "rearlcd60fps.mod" to "810f5ef6e73bbaf5802ceab7e6df82a9752f819ae131cddf71f6f9bfaad3a5b0",
        "rectally.mod" to "7c5b56a1bab4ce3ad997d52650cb98ba50001ad232b59832209d61a264c745a1",
        "screencal.mod" to "dc89167911d8f2a6d6b7a51605b1757edb37c43f230d35f3354f5520b9f254d2",
        "shuttersound.mod" to "c5692a69c5b06b14e53cbad9adce6ffc6afc8ee65e544fc97697e9265e323dda"
    )

    // --- FW 2.03 optional mods (identical across v1.0 / v1.1.0 / v1.2.0) ---
    private val FW203_OPTIONAL_MODS: Map<String, Set<String>> = mapOf(
        "softskinmenu.mod" to setOf("03a9983b75fee15fa342414f2a43e5e77ce7eaf27ec7b19f9dc632c22e56f181"),
        "opengate32.mod" to setOf("0699c64353e79cf67f9be107f3f6d8a78aded756b3435cd2abf613b619606c9e")
    )

    // --- FW 2.03 legacy v0.x profiles (base-loader upgrade on PC required) ---
    private val FW203_V040_MAIN: Map<String, String> = mapOf(
        "aspectcrop.mod" to "86f51ed690548096df700a1e296ac82b3cac870056ccff7fc4700c87f04d11ba",
        "lookpicker.mod" to "50b5210f9f3d10c61a5c071681f0bf4c2013eb8969ac75672804d1a1d886efa3",
        "menutouchfull.mod" to "02dafd3f9c05d4cf32ea72f1261e6a5fc542fbbbcf1b9611cfca1642f23bff19",
        "shuttersound.mod" to "5d1c7eac295e466ef1579fff37f746b9f7e02496a1c033cd2805c94df11d270b"
    )

    private val FW203_V050_MAIN: Map<String, String> = FW203_V040_MAIN + mapOf(
        "screencal.mod" to "a0ba0775114c5fb183d748015bf546b7361d10b8ea8a3b1d4766e44e003534e6"
    )

    private val FW203_V051_MAIN: Map<String, String> = mapOf(
        "aspectcrop.mod" to "86f51ed690548096df700a1e296ac82b3cac870056ccff7fc4700c87f04d11ba",
        "lookpicker.mod" to "50b5210f9f3d10c61a5c071681f0bf4c2013eb8969ac75672804d1a1d886efa3",
        "menutouchfull.mod" to "11167ce6e5e803d2ac975b159c03057b2811b81f6cf6fb908a38dfefd4740e3e",
        "shuttersound.mod" to "5d1c7eac295e466ef1579fff37f746b9f7e02496a1c033cd2805c94df11d270b",
        "screencal.mod" to "10b4d215dedf90362465209c235ea340232414af098925ae5339d4c0e4b2c3a1"
    )

    private val FW203_PROFILES: List<ReleaseProfile> = listOf(
        ReleaseProfile("v1.2.0", isLegacyV0x = false, mainMods = FW203_V120_MAIN),
        ReleaseProfile("v1.1.0", isLegacyV0x = false, mainMods = FW203_V110_MAIN),
        ReleaseProfile("v1.0", isLegacyV0x = false, mainMods = FW203_V10_MAIN),
        ReleaseProfile("v0.5.1", isLegacyV0x = true, mainMods = FW203_V051_MAIN),
        ReleaseProfile("v0.5.0", isLegacyV0x = true, mainMods = FW203_V050_MAIN),
        ReleaseProfile("v0.4.0", isLegacyV0x = true, mainMods = FW203_V040_MAIN)
    )

    // --- FW 2.00 upstream known hashes (sha256_before from profiles + experimental mods) ---
    private val FW200_KNOWN_HASHES: Map<String, Set<String>> = mapOf(
        "aspectcrop.mod" to setOf(
            "a03b643dd2c9d3bfaf3ad611d2a969665fa7523f4fe9a0d15aa6097b9cb1c8e7", // v0.4.0..v0.5.1
            "d23d3fccc317f7200ec544270d0dfdd519e3cde41ca245fccaf0a69555f33312", // v1.0
            "d9bd69c027245e86271eb5cddf86129ca6fe200f8ca5715c6b4659ba6d9da15d", // v1.1.0
            "d9bcacdd3b9f1ae65b0165c9ef77523a28c2e30da6bd11905607ee56a546a891"  // v1.2.0
        ),
        "focusbracket.mod" to setOf(
            "54cfbcd0454eed68bb252d1d2b5fa781d76592aee4adbe2c7d9aa4c60e025132"  // v1.1.0..v1.2.0
        ),
        "gallerytouch.mod" to setOf(
            "0dcea95de1e43e95bf0585adeb9c93d5cebcb92bcfdb5e851129fd3c07a8f3d5"  // v1.2.0
        ),
        "histlevel.mod" to setOf(
            "aa558d1ade2028ee7292c68ac381ff175765406ef45529610f82bb8f8686426c"  // v1.2.0
        ),
        "lookpicker.mod" to setOf(
            "632d42c519ba745e2730820804dafed18484539eed554f9cce405d410b3256ff", // v0.4.0..v0.5.1
            "1d38e3eba8482c1379d016d93f45f0dc34e4f5e5e14e632f784b5f32b4b69864", // v1.0
            "b5b4f0937366a05806dc47c583c15227909a66882a858601d60dc1bfb62aa4fc"  // v1.1.0..v1.2.0
        ),
        "menutouchfull.mod" to setOf(
            "2737a87ff12e72cd8436384da0f1ed60081822b7fde71b9834fdf29b93c65e2e", // v0.4.0..v0.5.0
            "1962fdc381ca24bc5be502c3d715cf2b3fbdb7ab30c849845735e6eb04346959"  // v0.5.1..v1.2.0
        ),
        "rearlcd60fps.mod" to setOf(
            "b82f327d2fb9d47157b8051d23731695651d466d66c8abbf3e9cb9fe9babd07a"  // v1.0..v1.2.0
        ),
        "rectally.mod" to setOf(
            "2562aa1e2d24d64a1d79a9319852b019b66837614610fa9feca833a87383e9af"  // v1.2.0
        ),
        "screencal.mod" to setOf(
            "72f8e76f7c2dd22dd0010fc0dacf57a9e75255971ee1d2bad5a7629201fc4258", // v0.5.0
            "f31f2f1008ec1aad995863f9a439f06c7c9e02ce40b12233a93fd3de9e64129f", // v0.5.1
            "c933868c2ea39a805d7c4ded2470cb831f6c6e464e9fd056757f6b3a15525b5a", // v1.0
            "f21bdaacb9e7ddd360f515c5c115f4f30d8b439583efaafb21d60f7e25d5ba35"  // v1.1.0..v1.2.0
        ),
        "shuttersound.mod" to setOf(
            "80c356b1768e7ac004567eda609c6c894ac6f89983bdcedfd7159101bd02be6d", // v0.4.0..v0.5.1
            "661948dc2453097f3273e966979c284913540cabf2a2dc520298e53a936ffc0a", // v1.0
            "a7709e37949a24601f23915feae0f56afcdfbf9afbbde6a25deb0483db6c1ff0"  // v1.1.0..v1.2.0
        ),
        "softskinmenu.mod" to setOf(
            "cb01b0365fe550f776161b5c57c140f173916a4b2cb8d975db6436a92ca48931"
        ),
        "opengate32.mod" to setOf(
            "ece9dd1d58488da03de7d7191b29a6c252a349f0f43d0412cb7ebf5114674e0b", // zh
            "0aabebf44edd8f039ca95a49df43d16df94758dd70c2f22247b1329bd8fe5fe4"  // en
        ),
        "nativet.mod" to setOf(
            "907e526c0c12eec9da272fca86107d06523558754073e22a2a95ef2ecf8ce369", // OFF
            "2140cc6902c95170e5fa056caaf4a35e97ae58d219412c653ee927b4b393db5f"  // ON
        )
    )

    private val KNOWN_OFFICIAL_MOD_NAMES_LOWER: Set<String> = (
        FW200_KNOWN_HASHES.keys +
            FW203_V120_MAIN.keys +
            FW203_OPTIONAL_MODS.keys
        ).toSet()

    // Precomputed lookup maps for O(1) classification
    private val fw203V1xHashTags: Map<String, Map<String, List<String>>> by lazy {
        val map = LinkedHashMap<String, LinkedHashMap<String, MutableList<String>>>()
        for (profile in FW203_PROFILES.filter { !it.isLegacyV0x }) {
            for ((modLower, sha) in profile.mainMods) {
                map.getOrPut(modLower) { LinkedHashMap() }
                    .getOrPut(sha) { mutableListOf() }
                    .add(profile.tag)
            }
        }
        for ((modLower, hashes) in FW203_OPTIONAL_MODS) {
            for (sha in hashes) {
                map.getOrPut(modLower) { LinkedHashMap() }
                    .getOrPut(sha) { mutableListOf() }
                    .add("optional")
            }
        }
        map
    }

    private val fw203LegacyExclusiveHashTags: Map<String, Map<String, List<String>>> by lazy {
        val map = LinkedHashMap<String, LinkedHashMap<String, MutableList<String>>>()
        for (profile in FW203_PROFILES.filter { it.isLegacyV0x }) {
            for ((modLower, sha) in profile.mainMods) {
                // Skip hashes that are also valid in v1.x (e.g. MenuTouchFull.mod shared by v0.5.1 and v1.0..v1.2.0)
                if (fw203V1xHashTags[modLower]?.containsKey(sha) == true) continue
                map.getOrPut(modLower) { LinkedHashMap() }
                    .getOrPut(sha) { mutableListOf() }
                    .add(profile.tag)
            }
        }
        map
    }

    /**
     * Classifies an entire SD card `mods/` directory as a set.
     */
    fun detect(modFiles: List<PluginFileEntry>): A7cFirmwareDetectionResult {
        if (modFiles.isEmpty()) {
            return A7cFirmwareDetectionResult(
                status = A7cFirmwareDetectionStatus.UNKNOWN_OR_EMPTY,
                recommendedChannel = null,
                signatureHash = computeSignature(A7cFirmwareDetectionStatus.UNKNOWN_OR_EMPTY, null, emptyList())
            )
        }

        val matches = mutableListOf<A7cModFingerprintMatch>()
        var hasFw200 = false
        var hasFw203V1x = false
        var hasFw203Legacy = false
        var hasForbiddenOpenGateCheck = false
        var hasUnknownOfficialMod = false

        val sortedMods = modFiles.sortedBy { it.name.lowercase() }
        for (entry in sortedMods) {
            val lowerName = entry.name.trim().lowercase()
            val lowerSha = entry.sha256.trim().lowercase()
            val isOfficialName = lowerName in KNOWN_OFFICIAL_MOD_NAMES_LOWER

            if (A7cPluginProtocol.isForbiddenOpenGateCheckMod(entry.name)) {
                hasForbiddenOpenGateCheck = true
                matches.add(
                    A7cModFingerprintMatch(
                        fileName = entry.name,
                        sha256 = lowerSha,
                        classification = A7cModFingerprintClass.FORBIDDEN_OPENGATE_CHECK,
                        isKnownOfficialModName = false
                    )
                )
                continue
            }

            val fw203Tags = if (lowerSha.isNotEmpty()) fw203V1xHashTags[lowerName]?.get(lowerSha) else null
            val fw203LegacyTags = if (lowerSha.isNotEmpty()) fw203LegacyExclusiveHashTags[lowerName]?.get(lowerSha) else null
            val isFw200Match = lowerSha.isNotEmpty() && FW200_KNOWN_HASHES[lowerName]?.contains(lowerSha) == true

            when {
                fw203Tags != null -> {
                    hasFw203V1x = true
                    matches.add(
                        A7cModFingerprintMatch(
                            fileName = entry.name,
                            sha256 = lowerSha,
                            classification = A7cModFingerprintClass.FW_203_V1X,
                            matchedReleaseTags = fw203Tags,
                            isKnownOfficialModName = isOfficialName
                        )
                    )
                }
                fw203LegacyTags != null -> {
                    hasFw203Legacy = true
                    matches.add(
                        A7cModFingerprintMatch(
                            fileName = entry.name,
                            sha256 = lowerSha,
                            classification = A7cModFingerprintClass.FW_203_LEGACY_V0X,
                            matchedReleaseTags = fw203LegacyTags,
                            isKnownOfficialModName = isOfficialName
                        )
                    )
                }
                isFw200Match -> {
                    hasFw200 = true
                    matches.add(
                        A7cModFingerprintMatch(
                            fileName = entry.name,
                            sha256 = lowerSha,
                            classification = A7cModFingerprintClass.FW_200,
                            isKnownOfficialModName = isOfficialName
                        )
                    )
                }
                else -> {
                    if (isOfficialName) hasUnknownOfficialMod = true
                    matches.add(
                        A7cModFingerprintMatch(
                            fileName = entry.name,
                            sha256 = lowerSha,
                            classification = A7cModFingerprintClass.UNKNOWN,
                            isKnownOfficialModName = isOfficialName
                        )
                    )
                }
            }
        }

        // Set-based verdict
        val fw203Any = hasFw203V1x || hasFw203Legacy
        val status: A7cFirmwareDetectionStatus
        val recommendedChannel: A7cFirmwareChannel?
        val releaseHint: String?

        when {
            hasForbiddenOpenGateCheck -> {
                status = A7cFirmwareDetectionStatus.MIXED_CONFLICT
                recommendedChannel = null
                releaseHint = null
            }
            hasFw200 && fw203Any -> {
                status = A7cFirmwareDetectionStatus.MIXED_CONFLICT
                recommendedChannel = null
                releaseHint = null
            }
            hasFw203Legacy -> {
                status = A7cFirmwareDetectionStatus.LEGACY_V0X_NEEDS_PC
                recommendedChannel = null
                releaseHint = inferFw203ReleaseHint(sortedMods, includeLegacy = true)
            }
            hasFw203V1x && !hasUnknownOfficialMod -> {
                status = A7cFirmwareDetectionStatus.MATCHED_FW_203
                recommendedChannel = A7cFirmwareChannel.FW_203
                releaseHint = inferFw203ReleaseHint(sortedMods, includeLegacy = false)
            }
            hasFw200 && !hasUnknownOfficialMod -> {
                status = A7cFirmwareDetectionStatus.MATCHED_FW_200
                recommendedChannel = A7cFirmwareChannel.FW_200
                releaseHint = null
            }
            else -> {
                // Either completely unknown/custom mods, or an official mod name has an unrecognized hash
                // (e.g., newer release not yet in built-in table). Do NOT auto-write; allow manual confirmation.
                status = A7cFirmwareDetectionStatus.UNKNOWN_OR_EMPTY
                recommendedChannel = null
                releaseHint = null
            }
        }

        val sig = computeSignature(status, recommendedChannel, matches)
        return A7cFirmwareDetectionResult(
            status = status,
            recommendedChannel = recommendedChannel,
            detectedReleaseHint = releaseHint,
            fileMatches = matches,
            hasUnknownOfficialMod = hasUnknownOfficialMod,
            hasForbiddenOpenGateCheck = hasForbiddenOpenGateCheck,
            signatureHash = sig
        )
    }

    /**
     * Infers the closest FW 2.03 release tag (`v1.2.0`, `v1.1.0`, `v1.0`, or legacy `v0.x`)
     * by checking which profile's main mod set best matches the card.
     */
    private fun inferFw203ReleaseHint(
        modFiles: List<PluginFileEntry>,
        includeLegacy: Boolean
    ): String? {
        val cardByLower = modFiles.associate { it.name.trim().lowercase() to it.sha256.trim().lowercase() }
        val candidates = FW203_PROFILES.filter { it.isLegacyV0x == includeLegacy }

        // First look for an exact main-set match (all main mods in profile match card)
        for (profile in candidates) {
            if (profile.mainMods.all { (name, sha) -> cardByLower[name] == sha }) {
                return profile.tag
            }
        }
        // Otherwise pick the profile with the highest number of matching main mods (require >= 2 to avoid single-file guess)
        var bestTag: String? = null
        var bestCount = 0
        for (profile in candidates) {
            val count = profile.mainMods.count { (name, sha) -> cardByLower[name] == sha }
            if (count > bestCount) {
                bestCount = count
                bestTag = profile.tag
            }
        }
        return if (bestCount >= 2) bestTag else null
    }

    private fun computeSignature(
        status: A7cFirmwareDetectionStatus,
        channel: A7cFirmwareChannel?,
        matches: List<A7cModFingerprintMatch>
    ): String {
        val raw = buildString {
            append(status.name).append('|').append(channel?.name ?: "NONE").append('|')
            for (m in matches) {
                append(m.fileName.lowercase())
                    .append(':')
                    .append(m.classification.name)
                    .append(':')
                    .append(m.sha256.take(12))
                    .append(';')
            }
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { String.format("%02x", it) }
    }
}
