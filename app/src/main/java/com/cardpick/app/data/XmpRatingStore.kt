package com.cardpick.app.data

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream

enum class PhotoFlag(val code: Int, val xmpValue: String) {
    NONE(0, "none"),
    PICKED(1, "pick"),
    REJECTED(-1, "reject");

    companion object {
        fun fromCode(code: Int): PhotoFlag = entries.firstOrNull { it.code == code } ?: NONE
        fun fromXmp(value: String?): PhotoFlag? {
            return when (value?.trim()?.lowercase()) {
                "pick", "picked", "true" -> PICKED
                "reject", "rejected" -> REJECTED
                "none", "false" -> NONE
                else -> null
            }
        }
    }
}

data class PhotoEvaluation(
    val rating: Int = 0, // 0..5
    val flag: PhotoFlag = PhotoFlag.NONE
)

data class XmpWriteResult(
    val success: Boolean,
    val xmpFile: RelatedFile? = null,
    val error: String? = null
)

private const val PENDING_SYNC_VOL_PREFIX = "vol:"
private const val PENDING_SYNC_VOL_SEP = "::"

/**
 * Extracts a volume identifier (e.g. `1234-5678`) from an Android SAF tree/document ID
 * such as `1234-5678:DCIM/100MSDCF` or `1234-5678:`.
 */
internal fun extractVolumeIdFromSafDocId(docId: String?): String? {
    val raw = docId?.trim().orEmpty()
    if (raw.isEmpty()) return null
    val vol = raw.substringBefore(':').trim()
    if (vol.isEmpty() || vol.equals("primary", ignoreCase = true) || vol.equals("home", ignoreCase = true)) {
        return null
    }
    return vol
}

/**
 * Extracts a stable volume identifier from a removable storage mount path
 * (e.g. `/storage/1234-5678/DCIM` -> `1234-5678`).
 */
internal fun extractVolumeIdFromMountPath(path: String?): String? {
    val norm = path?.replace('\\', '/')?.trim()?.trimEnd('/').orEmpty()
    if (norm.isEmpty()) return null
    val segments = norm.split('/').filter { it.isNotEmpty() }
    if (segments.size >= 2 && segments[0].equals("storage", ignoreCase = true)) {
        val vol = segments[1]
        if (!vol.equals("emulated", ignoreCase = true) &&
            !vol.equals("self", ignoreCase = true) &&
            !vol.equals("enc_emulated", ignoreCase = true)
        ) {
            return vol
        }
        return null
    }
    val last = segments.lastOrNull() ?: return null
    return if (last.equals("DCIM", ignoreCase = true) && segments.size >= 2) {
        segments[segments.size - 2]
    } else {
        last
    }
}

/**
 * Encodes a pending card-sync key scoped to a specific volume identifier (serial/UUID) when known,
 * preventing cross-card collisions when two SD cards contain files with the same name and size.
 */
fun formatScopedPendingSyncKey(photoKey: String, volumeId: String?): String {
    val cleanVol = volumeId?.trim()?.takeIf { it.isNotEmpty() } ?: return photoKey
    return "$PENDING_SYNC_VOL_PREFIX$cleanVol$PENDING_SYNC_VOL_SEP$photoKey"
}

/**
 * Pure helper to restore pending card-sync keys after a re-scan or process restart:
 * retains only keys that belong to [volumeId] (or legacy unscoped keys) and exist in [scannedKeys].
 */
fun restoreUnsyncedKeys(
    persisted: Set<String>,
    scannedKeys: Set<String>,
    volumeId: String? = null
): Set<String> {
    if (persisted.isEmpty() || scannedKeys.isEmpty()) return emptySet()
    val cleanVol = volumeId?.trim()?.takeIf { it.isNotEmpty() }
    val result = LinkedHashSet<String>()
    for (entry in persisted) {
        if (entry.startsWith(PENDING_SYNC_VOL_PREFIX)) {
            val sepIdx = entry.indexOf(PENDING_SYNC_VOL_SEP, startIndex = PENDING_SYNC_VOL_PREFIX.length)
            if (sepIdx <= PENDING_SYNC_VOL_PREFIX.length) continue
            val entryVol = entry.substring(PENDING_SYNC_VOL_PREFIX.length, sepIdx)
            val photoKey = entry.substring(sepIdx + PENDING_SYNC_VOL_SEP.length)
            if (cleanVol != null && entryVol == cleanVol && photoKey in scannedKeys) {
                result.add(photoKey)
            }
        } else if (entry in scannedKeys) {
            result.add(entry)
        }
    }
    return result
}

/**
 * Atomically writes `.xmp` sidecar bytes on `file://` storage via a sibling temp file + `fd.sync()`
 * + `renameTo` (with backup rollback if target already exists).
 */
internal fun writeXmpFileAtomically(targetFile: File, xmlBytes: ByteArray) {
    val parent = targetFile.parentFile ?: throw java.io.IOException("无效的 XMP 父目录")
    if (!parent.exists() && !parent.mkdirs()) {
        throw java.io.IOException("无法创建 XMP 父目录")
    }
    val tmpFile = File(parent, "${targetFile.name}${FatFsAtomicOperations.TMP_SUFFIX}")
    val bakFile = File(parent, "${targetFile.name}${FatFsAtomicOperations.BAK_SUFFIX}")
    if (tmpFile.exists()) tmpFile.delete()
    try {
        java.io.FileOutputStream(tmpFile, false).use { out ->
            out.write(xmlBytes)
            out.flush()
            out.fd.sync()
        }
        if (!tmpFile.exists() || tmpFile.length() != xmlBytes.size.toLong()) {
            throw java.io.IOException("写入 .xmp 临时文件校验失败")
        }
    } catch (t: Throwable) {
        runCatching { tmpFile.delete() }
        throw t
    }
    var backedUp = false
    if (targetFile.exists()) {
        if (bakFile.exists()) bakFile.delete()
        if (targetFile.renameTo(bakFile)) {
            backedUp = true
        }
    }
    if (!tmpFile.renameTo(targetFile)) {
        runCatching { tmpFile.delete() }
        if (backedUp && bakFile.exists() && !targetFile.exists()) {
            runCatching { bakFile.renameTo(targetFile) }
        }
        throw java.io.IOException("原子替换 .xmp 文件失败")
    }
    if (backedUp && bakFile.exists()) {
        runCatching { bakFile.delete() }
    }
}

/**
 * Reads and writes Adobe Lightroom / Bridge / Capture One compatible .xmp sidecar files
 * alongside SD card photos, with local SharedPreferences fallback.
 */
class XmpRatingStore(private val context: Context) {

    private val prefs = context.getSharedPreferences("cardpick_ratings", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_PENDING_CARD_SYNC = "xmp_pending_card_sync"
        private val RATING_ATTR_REGEX = Regex("""xmp:Rating\s*=\s*["'](-?\d+)["']""")
        private val RATING_ELEM_REGEX = Regex("""<xmp:Rating>\s*(-?\d+)\s*</xmp:Rating>""")
        private val LABEL_ATTR_REGEX = Regex("""xmp:Label\s*=\s*["']([^"']*)["']""")
        private val LABEL_ELEM_REGEX = Regex("""<xmp:Label>\s*([^<]*)\s*</xmp:Label>""")
        private val CARDPICK_FLAG_REGEX = Regex("""cardpick:Flag\s*=\s*["']([^"']*)["']""")
        private val XMPDM_GOOD_REGEX = Regex("""xmpDM:good\s*=\s*["']([^"']*)["']""")
        private const val MAX_XMP_READ_BYTES = 512 * 1024
        internal const val SAF_XMP_MIME_TYPE = "application/octet-stream"
        private val pendingSyncLock = Any()

        internal fun isValidSafXmpDisplayName(actualName: String?, expectedName: String): Boolean {
            return actualName == null || actualName.equals(expectedName, ignoreCase = true)
        }

        internal fun <T> createVerifiedSafXmpDocument(
            targetName: String,
            createDocument: (mimeType: String, displayName: String) -> T?,
            queryDisplayName: (T) -> String?,
            renameDocument: (T, String) -> T?,
            deleteDocument: (T) -> Unit
        ): Result<T> {
            val created = createDocument(SAF_XMP_MIME_TYPE, targetName)
                ?: return Result.failure(IllegalStateException("无法在 SD 卡创建 .xmp"))
            val actualName = queryDisplayName(created)
            if (isValidSafXmpDisplayName(actualName, targetName)) {
                return Result.success(created)
            }
            val renamed = renameDocument(created, targetName)
            val verifiedName = renamed?.let(queryDisplayName)
            if (renamed != null && isValidSafXmpDisplayName(verifiedName, targetName)) {
                return Result.success(renamed)
            }
            deleteDocument(renamed ?: created)
            return Result.failure(
                IllegalStateException("系统自动追加了异常后缀（${verifiedName ?: actualName}），已中止写入 .xmp")
            )
        }
    }

    fun getPendingCardSyncKeys(): Set<String> = synchronized(pendingSyncLock) {
        prefs.getStringSet(KEY_PENDING_CARD_SYNC, emptySet())?.toSet() ?: emptySet()
    }

    /**
     * Returns decoded plain `photoKey` entries pending card sync for [volumeId]
     * (matching `vol:<volumeId>::<photoKey>` plus legacy unscoped keys), isolating other SD cards.
     */
    fun getPendingCardSyncKeysForVolume(volumeId: String?): Set<String> {
        val persisted = getPendingCardSyncKeys()
        if (persisted.isEmpty()) return emptySet()
        val cleanVol = volumeId?.trim()?.takeIf { it.isNotEmpty() }
        val result = LinkedHashSet<String>()
        for (entry in persisted) {
            if (entry.startsWith(PENDING_SYNC_VOL_PREFIX)) {
                val sepIdx = entry.indexOf(PENDING_SYNC_VOL_SEP, startIndex = PENDING_SYNC_VOL_PREFIX.length)
                if (sepIdx <= PENDING_SYNC_VOL_PREFIX.length) continue
                val entryVol = entry.substring(PENDING_SYNC_VOL_PREFIX.length, sepIdx)
                val photoKey = entry.substring(sepIdx + PENDING_SYNC_VOL_SEP.length)
                if (cleanVol != null && entryVol == cleanVol) {
                    result.add(photoKey)
                }
            } else {
                result.add(entry)
            }
        }
        return result
    }

    fun markPendingCardSync(photoKey: String, volumeId: String? = null) = synchronized(pendingSyncLock) {
        val current = (prefs.getStringSet(KEY_PENDING_CARD_SYNC, emptySet()) ?: emptySet()).toMutableSet()
        val scoped = formatScopedPendingSyncKey(photoKey, volumeId)
        if (current.add(scoped)) {
            prefs.edit().putStringSet(KEY_PENDING_CARD_SYNC, current).apply()
        }
    }

    fun clearPendingCardSync(photoKeys: Collection<String>, volumeId: String? = null) {
        if (photoKeys.isEmpty()) return
        synchronized(pendingSyncLock) {
            val current = (prefs.getStringSet(KEY_PENDING_CARD_SYNC, emptySet()) ?: emptySet()).toMutableSet()
            val keySet = photoKeys.toHashSet()
            val cleanVol = volumeId?.trim()?.takeIf { it.isNotEmpty() }
            val removed = current.removeAll { entry ->
                if (entry in keySet) return@removeAll true
                if (!entry.startsWith(PENDING_SYNC_VOL_PREFIX)) return@removeAll false
                val sepIdx = entry.indexOf(PENDING_SYNC_VOL_SEP, startIndex = PENDING_SYNC_VOL_PREFIX.length)
                if (sepIdx <= PENDING_SYNC_VOL_PREFIX.length) return@removeAll false
                val entryVol = entry.substring(PENDING_SYNC_VOL_PREFIX.length, sepIdx)
                val entryKey = entry.substring(sepIdx + PENDING_SYNC_VOL_SEP.length)
                entryKey in keySet && (cleanVol == null || entryVol == cleanVol)
            }
            if (removed) {
                prefs.edit().putStringSet(KEY_PENDING_CARD_SYNC, current).apply()
            }
        }
    }

    fun getLocalEvaluation(photoKey: String): PhotoEvaluation? {
        val raw = prefs.getString(photoKey, null) ?: return null
        val parts = raw.split('|')
        if (parts.size != 2) return null
        val rating = parts[0].toIntOrNull()?.coerceIn(0, 5) ?: 0
        val flag = PhotoFlag.fromCode(parts[1].toIntOrNull() ?: 0)
        return PhotoEvaluation(rating = rating, flag = flag)
    }

    fun saveLocalEvaluation(photoKey: String, eval: PhotoEvaluation) {
        if (eval.rating == 0 && eval.flag == PhotoFlag.NONE) {
            prefs.edit().remove(photoKey).apply()
        } else {
            prefs.edit().putString(photoKey, "${eval.rating.coerceIn(0, 5)}|${eval.flag.code}").apply()
        }
    }

    fun removeLocalEvaluations(photoKeys: Collection<String>) {
        if (photoKeys.isEmpty()) return
        val editor = prefs.edit()
        photoKeys.forEach { editor.remove(it) }
        editor.apply()
    }

    fun readEvaluationFromXmp(xmpUri: Uri): PhotoEvaluation? {
        val text = readXmpText(xmpUri) ?: return null
        return parseXmpText(text)
    }

    private fun readXmpText(uri: Uri): String? {
        return try {
            val stream = when {
                UsbDirectDriveManager.isDirectUri(uri) -> UsbDirectDriveManager.openInputStream(uri) ?: return null
                uri.scheme == "file" -> {
                    val f = File(uri.path ?: return null)
                    if (!f.exists() || f.length() <= 0L || f.length() > MAX_XMP_READ_BYTES) return null
                    f.inputStream()
                }
                else -> context.contentResolver.openInputStream(uri) ?: return null
            }
            stream.use { input ->
                val bytes = A7cPluginUpdater.readBoundedBytes(input, MAX_XMP_READ_BYTES)
                String(bytes, Charsets.UTF_8)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun parseXmpText(xml: String): PhotoEvaluation? {
        val rawRating = RATING_ATTR_REGEX.find(xml)?.groupValues?.get(1)?.toIntOrNull()
            ?: RATING_ELEM_REGEX.find(xml)?.groupValues?.get(1)?.toIntOrNull()

        val cardPickFlag = CARDPICK_FLAG_REGEX.find(xml)?.groupValues?.get(1)
            ?.let { PhotoFlag.fromXmp(it) }

        val label = (LABEL_ATTR_REGEX.find(xml)?.groupValues?.get(1)
            ?: LABEL_ELEM_REGEX.find(xml)?.groupValues?.get(1))
            ?.trim()?.lowercase()

        val good = XMPDM_GOOD_REGEX.find(xml)?.groupValues?.get(1)?.trim()?.lowercase()

        if (rawRating == null && cardPickFlag == null && label == null && good == null) {
            return null
        }

        val flag = when {
            cardPickFlag != null -> cardPickFlag
            rawRating == -1 -> PhotoFlag.REJECTED
            label == "red" -> PhotoFlag.REJECTED
            good == "true" || label == "green" || label == "approved" -> PhotoFlag.PICKED
            else -> PhotoFlag.NONE
        }

        val rating = when {
            rawRating == null || rawRating < 0 -> 0
            else -> rawRating.coerceIn(0, 5)
        }

        return PhotoEvaluation(rating = rating, flag = flag)
    }

    fun writeEvaluationToXmpFile(jpgFile: File, existingXmpFile: File?, eval: PhotoEvaluation): XmpWriteResult {
        val stem = jpgFile.name.substringBeforeLast('.', jpgFile.name)
        val targetFile = existingXmpFile ?: File(jpgFile.parentFile, "$stem.xmp")
        val existingXml = if (targetFile.exists() && targetFile.length() in 1L..MAX_XMP_READ_BYTES.toLong()) {
            runCatching {
                targetFile.inputStream().use { input ->
                    String(A7cPluginUpdater.readBoundedBytes(input, MAX_XMP_READ_BYTES), Charsets.UTF_8)
                }
            }.getOrNull()
        } else {
            null
        }
        val newXml = buildUpdatedXmpXml(existingXml, eval)
        val xmlBytes = newXml.toByteArray(Charsets.UTF_8)
        return try {
            writeXmpFileAtomically(targetFile, xmlBytes)
            XmpWriteResult(
                success = true,
                xmpFile = RelatedFile(
                    uri = Uri.fromFile(targetFile),
                    name = targetFile.name,
                    sizeBytes = xmlBytes.size.toLong(),
                    isRaw = false
                )
            )
        } catch (e: Exception) {
            XmpWriteResult(false, error = e.message?.take(60) ?: "写入 .xmp 失败")
        }
    }

    fun writeEvaluationToXmp(photo: SdPhoto, eval: PhotoEvaluation): XmpWriteResult {
        if (UsbDirectDriveManager.isDirectUri(photo.uri)) {
            return XmpWriteResult(
                success = true,
                xmpFile = null,
                error = null
            )
        }
        val stem = photo.name.substringBeforeLast('.', photo.name)
        val targetName = "$stem.xmp"
        val existingXmp = photo.relatedFiles.firstOrNull {
            it.name.lowercase().endsWith(".xmp")
        }

        val existingXml = existingXmp?.let { readXmpText(it.uri) }
        val newXml = buildUpdatedXmpXml(existingXml, eval)
        val xmlBytes = newXml.toByteArray(Charsets.UTF_8)

        return try {
            if (photo.uri.scheme == "file") {
                val jpgFile = File(photo.uri.path ?: return XmpWriteResult(false, error = "无效路径"))
                val targetFile = if (existingXmp != null && existingXmp.uri.scheme == "file" && existingXmp.uri.path != null) {
                    File(existingXmp.uri.path!!)
                } else {
                    File(jpgFile.parentFile, targetName)
                }
                writeXmpFileAtomically(targetFile, xmlBytes)
                XmpWriteResult(
                    success = true,
                    xmpFile = RelatedFile(
                        uri = Uri.fromFile(targetFile),
                        name = targetFile.name,
                        sizeBytes = xmlBytes.size.toLong(),
                        isRaw = false
                    )
                )
            } else {
                val resolver = context.contentResolver
                val targetUri: Uri = existingXmp?.uri ?: run {
                    val parentUri = photo.parentDirUri
                        ?: return XmpWriteResult(false, error = "缺少目录写入权限")
                    val createdRes = createVerifiedSafXmpDocument(
                        targetName = targetName,
                        createDocument = { mime, name ->
                            DocumentsContract.createDocument(resolver, parentUri, mime, name)
                        },
                        queryDisplayName = { uri -> querySafDisplayName(resolver, uri) },
                        renameDocument = { uri, name ->
                            runCatching { DocumentsContract.renameDocument(resolver, uri, name) }.getOrNull()
                        },
                        deleteDocument = { uri ->
                            runCatching { DocumentsContract.deleteDocument(resolver, uri) }
                        }
                    )
                    createdRes.getOrElse { err ->
                        return XmpWriteResult(false, error = err.message ?: "无法在 SD 卡创建 .xmp")
                    }
                }

                val pfd = runCatching { resolver.openFileDescriptor(targetUri, "rwt") }.getOrNull()
                    ?: runCatching { resolver.openFileDescriptor(targetUri, "wt") }.getOrNull()
                if (pfd != null) {
                    pfd.use { descriptor ->
                        FileOutputStream(descriptor.fileDescriptor).use { out ->
                            out.write(xmlBytes)
                            out.flush()
                            runCatching { descriptor.fileDescriptor.sync() }
                        }
                    }
                } else {
                    val outStream = resolver.openOutputStream(targetUri, "wt")
                        ?: resolver.openOutputStream(targetUri, "w")
                        ?: return XmpWriteResult(false, error = "无法写入 .xmp 文件")

                    outStream.use { out ->
                        out.write(xmlBytes)
                        out.flush()
                    }
                }

                XmpWriteResult(
                    success = true,
                    xmpFile = RelatedFile(
                        uri = targetUri,
                        name = existingXmp?.name ?: targetName,
                        sizeBytes = xmlBytes.size.toLong(),
                        isRaw = false
                    )
                )
            }
        } catch (e: Exception) {
            XmpWriteResult(
                success = false,
                error = e.message?.take(60) ?: "写入 .xmp 失败"
            )
        }
    }

    /**
     * Generates or updates an Adobe-compliant XMP packet:
     * - xmp:Rating = 1..5 for stars, -1 for Rejected (standard Bridge/LR reject), 0 otherwise
     * - xmp:Label = "Green" for Picked, "Red" for Rejected (visible in LR/Bridge/Capture One)
     * - cardpick:Flag = exact pick/reject/none state for lossless round-trip in CardPick
     */
    internal fun buildUpdatedXmpXml(existingXml: String?, eval: PhotoEvaluation): String {
        val xmpRating = when {
            eval.flag == PhotoFlag.REJECTED && eval.rating == 0 -> -1
            else -> eval.rating.coerceIn(0, 5)
        }
        val xmpLabel = when (eval.flag) {
            PhotoFlag.PICKED -> "Green"
            PhotoFlag.REJECTED -> "Red"
            PhotoFlag.NONE -> ""
        }

        // Preserve existing non-rating XMP data if the file already has an rdf:Description block
        if (!existingXml.isNullOrBlank() && existingXml.contains("<rdf:Description")) {
            val updated = updateExistingXmpPacket(existingXml, xmpRating, xmpLabel, eval.flag)
            if (updated != null) return updated
        }

        val labelLine = if (xmpLabel.isNotEmpty()) "\n   xmp:Label=\"$xmpLabel\"" else ""
        val goodLine = if (eval.flag == PhotoFlag.PICKED) "\n   xmpDM:good=\"true\"" else ""
        val bom = '\uFEFF'
        return """<?xpacket begin="$bom" id="W5M0MpCehiHzreSzNTczkc9d"?>
<x:xmpmeta xmlns:x="adobe:ns:meta/" x:xmptk="CardPick 2.2">
 <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
  <rdf:Description rdf:about=""
   xmlns:xmp="http://ns.adobe.com/xap/1.0/"
   xmlns:xmpDM="http://ns.adobe.com/xmp/1.0/DynamicMedia/"
   xmlns:cardpick="http://cardpick.app/ns/1.0/"
   xmp:Rating="$xmpRating"$labelLine$goodLine
   cardpick:Flag="${eval.flag.xmpValue}"/>
 </rdf:RDF>
</x:xmpmeta>
<?xpacket end="w"?>
"""
    }

    private fun updateExistingXmpPacket(
        xml: String,
        xmpRating: Int,
        xmpLabel: String,
        flag: PhotoFlag
    ): String? {
        val startIdx = xml.indexOf("<rdf:Description")
        if (startIdx < 0) return null
        val endIdx = xml.indexOf('>', startIdx)
        if (endIdx < 0) return null

        val selfClosing = endIdx > startIdx && xml[endIdx - 1] == '/'
        val tagEndContent = if (selfClosing) endIdx - 1 else endIdx
        var header = xml.substring(startIdx, tagEndContent)

        if (!header.contains("xmlns:xmp=")) {
            header += "\n   xmlns:xmp=\"http://ns.adobe.com/xap/1.0/\""
        }
        if (!header.contains("xmlns:xmpDM=")) {
            header += "\n   xmlns:xmpDM=\"http://ns.adobe.com/xmp/1.0/DynamicMedia/\""
        }
        if (!header.contains("xmlns:cardpick=")) {
            header += "\n   xmlns:cardpick=\"http://cardpick.app/ns/1.0/\""
        }

        header = replaceOrAppendAttr(header, "xmp:Rating", xmpRating.toString())
        header = if (xmpLabel.isNotEmpty()) {
            replaceOrAppendAttr(header, "xmp:Label", xmpLabel)
        } else {
            removeAttr(header, "xmp:Label")
        }
        header = if (flag == PhotoFlag.PICKED) {
            replaceOrAppendAttr(header, "xmpDM:good", "true")
        } else {
            removeAttr(header, "xmpDM:good")
        }
        header = replaceOrAppendAttr(header, "cardpick:Flag", flag.xmpValue)

        val suffix = xml.substring(tagEndContent)
            .replace(RATING_ELEM_REGEX, "")
            .replace(LABEL_ELEM_REGEX, "")

        return xml.substring(0, startIdx) + header + suffix
    }

    private fun replaceOrAppendAttr(tagHeader: String, attrName: String, value: String): String {
        val regex = Regex("""${Regex.escape(attrName)}\s*=\s*["'][^"']*["']""")
        return if (regex.containsMatchIn(tagHeader)) {
            regex.replaceFirst(tagHeader, "$attrName=\"$value\"")
        } else {
            "$tagHeader\n   $attrName=\"$value\""
        }
    }

    private fun removeAttr(tagHeader: String, attrName: String): String {
        val regex = Regex("""\s*${Regex.escape(attrName)}\s*=\s*["'][^"']*["']""")
        return regex.replace(tagHeader, "")
    }

    private fun querySafDisplayName(resolver: ContentResolver, uri: Uri): String? {
        return runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }
}
