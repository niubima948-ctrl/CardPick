package com.cardpick.app.ui

import androidx.compose.ui.res.stringResource
import com.cardpick.app.R
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.location.Address
import android.location.Geocoder
import android.net.Uri
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cardpick.app.data.A7cLookMatch
import com.cardpick.app.data.GpsLocationInfo
import com.cardpick.app.data.OtgThumbnailLoader
import com.cardpick.app.data.PhotoFlag
import com.cardpick.app.data.PhotoMetadata
import com.cardpick.app.data.SdPhoto
import com.cardpick.app.data.UsbDirectDriveManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.roundToInt

private const val HISTOGRAM_BINS = 64

internal data class RgbHistogramData(
    val r: FloatArray,
    val g: FloatArray,
    val b: FloatArray,
    val luma: FloatArray
)

@Composable
internal fun PhotoExifSheet(
    photo: SdPhoto,
    metadata: PhotoMetadata?,
    isLoadingMetadata: Boolean,
    onDragDelta: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onDismiss: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
    lookMatch: A7cLookMatch? = null
) {
    val context = LocalContext.current
    val isInspection = LocalInspectionMode.current
    val clipboard = LocalClipboard.current
    val coroutineScope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    var histogram by remember(photo.key) { mutableStateOf<RgbHistogramData?>(null) }
    var resolvedPlaceName by remember(photo.key, metadata?.gps) { mutableStateOf<String?>(null) }

    // Compute mini RGB/Luma histogram strictly from locally cached MPF preview (zero extra OTG I/O)
    LaunchedEffect(photo.key, isInspection) {
        if (isInspection) return@LaunchedEffect
        histogram = withContext(Dispatchers.Default) {
            val previewFile = OtgThumbnailLoader.getCachedPreviewFile(context, photo)
            previewFile?.let { computeHistogramFromFile(it) }
        }
    }

    // Reverse-geocode GPS coordinates when online; gracefully omitted when offline or no GPS
    val gps = metadata?.gps
    LaunchedEffect(gps) {
        if (isInspection || gps == null) {
            resolvedPlaceName = null
            return@LaunchedEffect
        }
        resolvedPlaceName = reverseGeocodeSafe(context, gps.latitude, gps.longitude)
    }

    Surface(
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 4.dp,
        shadowElevation = 16.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Drag handle + compact header (supports direct downward swipe to collapse)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                onDragDelta(dragAmount)
                            },
                            onDragEnd = { onDragEnd() },
                            onDragCancel = { onDragEnd() }
                        )
                    }
                    .padding(top = 10.dp, bottom = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .width(36.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.36f))
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = photo.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (photo.isStandaloneCrop) {
                                val aspectLabel = formatCropAspectLabel(metadata?.displayWidth ?: 0, metadata?.displayHeight ?: 0)
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                ) {
                                    Text(
                                        text = if (aspectLabel != null) "CROP · $aspectLabel" else "CROP",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        val headerSub = metadata?.formattedDateTime ?: formatExifFileSize(photo.sizeBytes)
                        Text(
                            text = headerSub,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (isLoadingMetadata && metadata == null) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .size(18.dp),
                            strokeWidth = 2.dp,
                            strokeCap = StrokeCap.Round
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.exif_collapse_cd),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp)
                    .padding(top = 6.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Card 1: Core Exposure, Camera & Lens, Resolution & File Size
                ExposureAndCameraCard(photo = photo, metadata = metadata)

                // Card 1.5: Sony a7C LookPicker Creative Look (hidden completely for Stock / >4h / unrecorded)
                if (lookMatch != null) {
                    LookPickerRecipeCard(lookMatch = lookMatch)
                }

                // Card 2: Sony Color, White Balance Shift & Focus Details (omitted if empty)
                if (metadata != null && metadata.hasSonyColorOrFocusDetails) {
                    SonyColorAndFocusCard(metadata = metadata)
                }

                // Card 3: Mini Luminance / RGB Histogram (true state-driven reveal, zero pop-in hard cut)
                AnimatedVisibility(
                    visible = histogram != null,
                    enter = expandVertically(tween(220)) + fadeIn(tween(220)),
                    exit = shrinkVertically(tween(160)) + fadeOut(tween(140))
                ) {
                    histogram?.let { MiniHistogramCard(histogram = it) }
                }

                // Card 4: SD Path, Companion .ARW/.XMP & Gallery Import Status
                FileAndCompanionCard(photo = photo)

                // Card 5: Photo GPS Location (bottom standalone card; completely hidden when no GPS)
                if (gps != null) {
                    GpsLocationCard(
                        gps = gps,
                        placeName = resolvedPlaceName,
                        onCopyCoords = {
                            val coords = gps.formatDecimalPair()
                            coroutineScope.launch {
                                clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("GPS", coords)))
                                onShowMessage(context.getString(R.string.exif_gps_copied))
                            }
                        },
                        onOpenMap = {
                            openInMapsApp(
                                context = context,
                                gps = gps,
                                label = resolvedPlaceName ?: photo.name,
                                onError = { onShowMessage(context.getString(R.string.exif_no_map_app)) }
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ExifSectionCard(
    icon: ImageVector,
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            content()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LookPickerRecipeCard(lookMatch: A7cLookMatch) {
    val entry = lookMatch.entry
    val sourceLabel = if (lookMatch.isBuiltin) {
        stringResource(R.string.exif_look_builtin_slot, entry.slot)
    } else {
        stringResource(R.string.exif_look_pack_slot, entry.pack, entry.slot)
    }
    fun fmtSigned(v: Int): String = if (v > 0) "+$v" else "$v"

    ExifSectionCard(icon = Icons.Rounded.Palette, title = stringResource(R.string.exif_section_look)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            BrandLogoMark(
                brand = lookMatch.brand,
                baseHeight = 14.dp,
                tint = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = lookMatch.lookName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer
            ) {
                Text(
                    text = sourceLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }

        val axes = listOf(
            stringResource(R.string.exif_look_strength) to "${entry.strength}%",
            stringResource(R.string.exif_look_contrast) to fmtSigned(entry.contrast),
            stringResource(R.string.exif_look_highlights) to fmtSigned(entry.highlights),
            stringResource(R.string.exif_look_shadows) to fmtSigned(entry.shadows),
            stringResource(R.string.exif_look_fade) to "${entry.fade}",
            stringResource(R.string.exif_look_saturation) to fmtSigned(entry.saturation)
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            axes.forEach { (label, value) ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = value,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExposureAndCameraCard(
    photo: SdPhoto,
    metadata: PhotoMetadata?
) {
    val lblFocal = stringResource(R.string.exif_focal_length)
    val lblAperture = stringResource(R.string.exif_aperture)
    val lblShutter = stringResource(R.string.exif_shutter)
    val lblEv = stringResource(R.string.exif_ev)
    val lblCamera = stringResource(R.string.exif_camera)
    val lblLens = stringResource(R.string.exif_lens)
    val lblRes = stringResource(R.string.exif_resolution)
    val lblSize = stringResource(R.string.exif_file_size)
    val telemetryItems = buildList {
        metadata?.formattedFocalLength?.let { add(lblFocal to it) }
        metadata?.formattedAperture?.let { add(lblAperture to it) }
        metadata?.exposureTimeFormatted?.let { add(lblShutter to it) }
        metadata?.iso?.let { add("ISO" to it.toString()) }
    }

    val detailRows = buildList {
        metadata?.formattedEv?.let { add(lblEv to it) }
        metadata?.formattedCameraName?.let { add(lblCamera to it) }
        metadata?.lensModel?.let { add(lblLens to it) }
        metadata?.formattedResolution?.let { add(lblRes to it) }
        add(lblSize to formatExifFileSize(photo.sizeBytes))
    }

    ExifSectionCard(
        icon = Icons.Rounded.CameraAlt,
        title = stringResource(R.string.exif_section_exposure)
    ) {
        if (telemetryItems.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                telemetryItems.forEach { (label, value) ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                            Text(
                                text = value,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        if (detailRows.isNotEmpty()) {
            if (telemetryItems.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                detailRows.forEach { (k, v) ->
                    ExifKeyValueRow(label = k, value = v)
                }
            }
        }
    }
}

@Composable
private fun SonyColorAndFocusCard(metadata: PhotoMetadata) {
    val lblCs = stringResource(R.string.exif_creative_style)
    val lblPp = stringResource(R.string.exif_picture_profile)
    val lblWb = stringResource(R.string.exif_white_balance)
    val lblCt = stringResource(R.string.exif_color_temp)
    val lblWbShift = stringResource(R.string.exif_wb_shift)
    val lblMeter = stringResource(R.string.exif_metering)
    val lblFocus = stringResource(R.string.exif_focus_mode)
    val lblAfArea = stringResource(R.string.exif_af_area)
    val rows = buildList {
        metadata.creativeStyle?.let { add(lblCs to it) }
        metadata.pictureProfile?.let { add(lblPp to it) }
        metadata.whiteBalanceMode?.let { add(lblWb to it) }
        metadata.colorTemperatureK?.let { add(lblCt to "${it}K") }
        metadata.formattedWbShift?.let { add(lblWbShift to it) }
        metadata.meteringMode?.let { add(lblMeter to it) }
        metadata.focusMode?.let { add(lblFocus to it) }
        val afArea = metadata.afAreaMode ?: metadata.focusPoint?.label
        afArea?.let { add(lblAfArea to it) }
    }
    if (rows.isEmpty()) return

    ExifSectionCard(
        icon = Icons.Rounded.Palette,
        title = stringResource(R.string.exif_section_color_focus)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            rows.forEach { (k, v) ->
                ExifKeyValueRow(label = k, value = v)
            }
        }
    }
}

@Composable
private fun MiniHistogramCard(histogram: RgbHistogramData) {
    ExifSectionCard(
        icon = Icons.Rounded.Equalizer,
        title = stringResource(R.string.exif_section_histogram)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(104.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF14171D))
                .padding(horizontal = 8.dp, vertical = 8.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                if (w <= 1f || h <= 1f) return@Canvas

                // Subtle 1/4, 1/2, 3/4 tonal zone vertical gridlines
                val gridColor = Color.White.copy(alpha = 0.10f)
                for (i in 1..3) {
                    val x = w * (i / 4f)
                    drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
                }

                fun drawChannel(bins: FloatArray, fillColor: Color, strokeColor: Color, strokeW: Float) {
                    if (bins.size < 2) return
                    val stepX = w / (bins.size - 1).toFloat()
                    val fillPath = Path().apply {
                        moveTo(0f, h)
                        for (i in bins.indices) {
                            val x = i * stepX
                            val y = h - (bins[i].coerceIn(0f, 1f) * (h * 0.92f))
                            lineTo(x, y)
                        }
                        lineTo(w, h)
                        close()
                    }
                    val strokePath = Path().apply {
                        for (i in bins.indices) {
                            val x = i * stepX
                            val y = h - (bins[i].coerceIn(0f, 1f) * (h * 0.92f))
                            if (i == 0) moveTo(x, y) else lineTo(x, y)
                        }
                    }
                    drawPath(path = fillPath, color = fillColor)
                    drawPath(
                        path = strokePath,
                        color = strokeColor,
                        style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }

                drawChannel(histogram.r, Color(0x38EF5350), Color(0xCCEF5350), 1.5.dp.toPx())
                drawChannel(histogram.g, Color(0x3866BB6A), Color(0xCC66BB6A), 1.5.dp.toPx())
                drawChannel(histogram.b, Color(0x3842A5F5), Color(0xCC42A5F5), 1.5.dp.toPx())
                drawChannel(histogram.luma, Color(0x28FFFFFF), Color(0xEEFFFFFF), 1.8.dp.toPx())
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FileAndCompanionCard(photo: SdPhoto) {
    val rawFiles = photo.relatedFiles.filter { it.isRaw }
    val xmpFiles = photo.relatedFiles.filter { it.name.endsWith(".xmp", ignoreCase = true) }
    val relPath = extractDisplayPath(photo.uri, photo.name)

    ExifSectionCard(
        icon = Icons.Rounded.FolderOpen,
        title = stringResource(R.string.exif_section_file)
    ) {
        ExifKeyValueRow(label = stringResource(R.string.exif_path), value = relPath, mono = true)

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            // RAW companion badge
            val rawLabel = if (rawFiles.isNotEmpty()) {
                val first = rawFiles.first()
                val ext = first.name.substringAfterLast('.', "RAW").uppercase(Locale.US)
                "$ext · ${formatExifFileSize(first.sizeBytes)}"
            } else {
                stringResource(R.string.exif_no_raw)
            }
            StatusPillChip(
                text = rawLabel,
                highlighted = rawFiles.isNotEmpty()
            )

            // XMP companion badge
            val xmpLabel = if (xmpFiles.isNotEmpty()) {
                stringResource(R.string.exif_has_xmp)
            } else {
                stringResource(R.string.exif_no_xmp)
            }
            StatusPillChip(
                text = xmpLabel,
                highlighted = xmpFiles.isNotEmpty()
            )

            // Gallery import status badge
            StatusPillChip(
                text = if (photo.imported) stringResource(R.string.filter_import_imported) else stringResource(R.string.filter_import_not_imported),
                highlighted = photo.imported,
                icon = if (photo.imported) Icons.Rounded.DownloadDone else null
            )
        }
    }
}

@Composable
private fun GpsLocationCard(
    gps: GpsLocationInfo,
    placeName: String?,
    onCopyCoords: () -> Unit,
    onOpenMap: () -> Unit
) {
    val altSuffix = gps.altitudeMeters?.let { alt ->
        stringResource(R.string.exif_altitude_suffix, alt.roundToInt())
    }.orEmpty()
    ExifSectionCard(
        icon = Icons.Rounded.LocationOn,
        title = stringResource(R.string.exif_section_location)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (!placeName.isNullOrBlank()) {
                Text(
                    text = placeName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            val coordLine = gps.formatCoordinates() + altSuffix
            Text(
                text = coordLine,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FilledTonalButton(
                onClick = onCopyCoords,
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.exif_copy_location), fontSize = 13.sp)
            }
            FilledTonalButton(
                onClick = onOpenMap,
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Map,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.exif_open_map), fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun StatusPillChip(
    text: String,
    highlighted: Boolean,
    icon: ImageVector? = null
) {
    val bg = if (highlighted) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val fg = if (highlighted) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        shape = CircleShape,
        color = bg
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (highlighted) FontWeight.Medium else FontWeight.Normal,
                color = fg
            )
        }
    }
}

@Composable
private fun ExifKeyValueRow(
    label: String,
    value: String,
    mono: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 12.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun extractDisplayPath(uri: Uri, fallbackName: String): String {
    if (UsbDirectDriveManager.isDirectUri(uri)) {
        val raw = uri.path?.trimStart('/') ?: return fallbackName
        return raw.ifBlank { fallbackName }
    }
    if (uri.scheme == "file") {
        val path = uri.path ?: return fallbackName
        val dcimIdx = path.indexOf("/DCIM/", ignoreCase = true)
        return if (dcimIdx >= 0) path.substring(dcimIdx + 1) else path.trimStart('/')
    }
    val decoded = Uri.decode(uri.toString())
    val colonIdx = decoded.lastIndexOf(':')
    if (colonIdx in 0 until decoded.lastIndex) {
        val tail = decoded.substring(colonIdx + 1).trimStart('/')
        if (tail.isNotBlank()) return tail
    }
    return fallbackName
}

private fun formatExifFileSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    return when {
        mb >= 1024.0 -> String.format(Locale.US, "%.2f GB", mb / 1024.0)
        mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
        else -> String.format(Locale.US, "%.0f KB", kb.coerceAtLeast(1.0))
    }
}

/**
 * Samples a locally cached MPF preview JPEG into 64-bin smoothed R/G/B/Luminance curves.
 * Runs strictly on local cache with zero OTG disk I/O.
 */
internal fun computeHistogramFromFile(file: File): RgbHistogramData? {
    if (!file.exists() || file.length() < 64L) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    var sample = 1
    while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 320) {
        sample *= 2
    }
    val opts = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val bmp = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
    return try {
        val w = bmp.width
        val h = bmp.height
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)

        val rCounts = IntArray(HISTOGRAM_BINS)
        val gCounts = IntArray(HISTOGRAM_BINS)
        val bCounts = IntArray(HISTOGRAM_BINS)
        val lCounts = IntArray(HISTOGRAM_BINS)

        val binShift = 2 // 256 / 64 = 4 -> >> 2
        for (px in pixels) {
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            val luma = ((r * 54 + g * 183 + b * 19) ushr 8).coerceIn(0, 255)
            rCounts[r ushr binShift]++
            gCounts[g ushr binShift]++
            bCounts[b ushr binShift]++
            lCounts[luma ushr binShift]++
        }

        val rSmooth = smoothAndNormalize(rCounts)
        val gSmooth = smoothAndNormalize(gCounts)
        val bSmooth = smoothAndNormalize(bCounts)
        val lSmooth = smoothAndNormalize(lCounts)
        RgbHistogramData(r = rSmooth, g = gSmooth, b = bSmooth, luma = lSmooth)
    } finally {
        bmp.recycle()
    }
}

private fun smoothAndNormalize(counts: IntArray): FloatArray {
    val n = counts.size
    val smoothed = FloatArray(n)
    for (i in 0 until n) {
        val prev = counts[(i - 1).coerceAtLeast(0)].toFloat()
        val cur = counts[i].toFloat()
        val next = counts[(i + 1).coerceAtMost(n - 1)].toFloat()
        smoothed[i] = (prev + cur * 2f + next) * 0.25f
    }
    // Use 98th-percentile-like cap (ignoring extreme black/white clipping bins 0 and n-1)
    // so shadow/highlight spikes don't flatten midtone detail.
    var peak = 1f
    for (i in 1 until (n - 1)) {
        if (smoothed[i] > peak) peak = smoothed[i]
    }
    if (peak <= 1f) {
        for (v in smoothed) if (v > peak) peak = v
    }
    val invPeak = 1f / peak.coerceAtLeast(1f)
    return FloatArray(n) { i -> (smoothed[i] * invPeak).coerceIn(0f, 1f) }
}

private suspend fun reverseGeocodeSafe(
    context: Context,
    lat: Double,
    lon: Double
): String? = withContext(Dispatchers.IO) {
    if (!Geocoder.isPresent()) return@withContext null
    withTimeoutOrNull(3500L) {
        runCatching {
            val geocoder = Geocoder(context, Locale.getDefault())
            val address: Address? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                suspendCancellableCoroutine { cont ->
                    geocoder.getFromLocation(lat, lon, 1) { list ->
                        if (cont.isActive) cont.resume(list.firstOrNull())
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                geocoder.getFromLocation(lat, lon, 1)?.firstOrNull()
            }
            address?.let { formatAddressReadable(it) }
        }.getOrNull()
    }
}

private fun formatAddressReadable(addr: Address): String? {
    val parts = linkedSetOf<String>()
    addr.adminArea?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
    addr.locality?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
    addr.subLocality?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
    addr.thoroughfare?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
    if (parts.isEmpty()) {
        addr.featureName?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
    }
    return parts.joinToString(" · ").takeIf { it.isNotBlank() }
}

private fun openInMapsApp(
    context: Context,
    gps: GpsLocationInfo,
    label: String,
    onError: () -> Unit
) {
    val encodedLabel = Uri.encode(label)
    val geoUri = Uri.parse("geo:${gps.latitude},${gps.longitude}?q=${gps.latitude},${gps.longitude}($encodedLabel)")
    val intent = Intent(Intent.ACTION_VIEW, geoUri).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val ok = runCatching {
        context.startActivity(intent)
        true
    }.getOrDefault(false)
    if (!ok) {
        onError()
    }
}

internal fun formatCropAspectLabel(width: Int, height: Int): String? {
    if (width <= 0 || height <= 0) return null
    val ratio = width.toDouble() / height.toDouble()
    val known = listOf(
        (17.0 / 6.0) to "17:6",
        (65.0 / 24.0) to "65:24 XPan",
        2.39 to "2.39:1",
        2.35 to "2.35:1",
        (21.0 / 9.0) to "21:9",
        (16.0 / 9.0) to "16:9",
        (3.0 / 2.0) to "3:2",
        (4.0 / 3.0) to "4:3",
        (5.0 / 4.0) to "5:4",
        (7.0 / 6.0) to "7:6",
        1.0 to "1:1",
        (4.0 / 5.0) to "4:5",
        (9.0 / 16.0) to "9:16"
    )
    val best = known.minByOrNull { kotlin.math.abs(it.first - ratio) }
    if (best != null && kotlin.math.abs(best.first - ratio) <= 0.035) {
        return best.second
    }
    return if (ratio >= 1.0) {
        String.format(Locale.US, "%.2f:1", ratio)
    } else {
        String.format(Locale.US, "1:%.2f", 1.0 / ratio)
    }
}
