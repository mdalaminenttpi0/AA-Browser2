package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.AudioDspMath
import com.example.audio.AudioEffectConfig
import com.example.audio.EqBandCount
import com.example.audio.EqPreset
import com.example.audio.MAX_EQ_DB
import com.example.audio.MIN_EQ_DB
import com.example.audio.clampEqDb
import kotlin.math.roundToInt

@Composable
internal fun EqualizerMainPanel(
    config: AudioEffectConfig,
    allPresets: List<EqPreset>,
    activePreset: EqPreset?,
    onSetEnabled: (Boolean) -> Unit,
    onSetBandCount: (EqBandCount) -> Unit,
    onUpdateBandGain: (bandIndex: Int, gainDb: Float) -> Unit,
    onSelectPreset: (EqPreset) -> Unit,
    onOpenAllPresets: () -> Unit,
    onOpen3DSpeakers: () -> Unit,
    onResetAll: () -> Unit
) {
    val gains = remember(config.bands20Db, config.bandCount) {
        config.displayedBandGains()
    }
    val freqLabels = config.bandCount.frequencyLabels

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Preset Selector Header + Horizontal Preset Bar (30+ built-in + saved)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Presets (${allPresets.size}) • ${activePreset?.name ?: "Custom"}",
                style = MaterialTheme.typography.labelLarge,
                color = StudioTextPrimary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = onOpenAllPresets,
                modifier = Modifier.testTag("eq_all_presets_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = null,
                    tint = StudioCyan,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text("Browse All (${allPresets.size})", color = StudioCyan, fontWeight = FontWeight.Bold)
            }
        }

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 2.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(allPresets, key = { it.id }) { preset ->
                val isSelected = config.presetId == preset.id
                FilterChip(
                    selected = isSelected,
                    onClick = { onSelectPreset(preset) },
                    label = {
                        Text(
                            text = preset.name,
                            maxLines = 1,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = StudioCardSurface,
                        labelColor = StudioTextMuted,
                        selectedContainerColor = StudioCyan.copy(alpha = 0.22f),
                        selectedLabelColor = StudioCyan
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = isSelected,
                        borderColor = Color.White.copy(alpha = 0.1f),
                        selectedBorderColor = StudioCyan
                    ),
                    modifier = Modifier.testTag("eq_preset_chip_${preset.id}")
                )
            }
        }

        // Main Spline Curve Graphic Equalizer Deck
        Surface(
            color = StudioCardSurface.copy(alpha = 0.85f),
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Gain (dB)",
                    style = MaterialTheme.typography.labelLarge,
                    color = StudioTextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(6.dp))

                SplineEqualizerCanvas(
                    gainsDb = gains,
                    freqLabels = freqLabels,
                    enabled = config.enabled,
                    onUpdateBandGain = onUpdateBandGain,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )

                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Drag band up/down • Double-tap band to 0 dB${if (config.bandCount != EqBandCount.EIGHT) " • Swipe sideways" else ""}",
                    style = MaterialTheme.typography.labelSmall,
                    color = StudioTextMuted,
                    textAlign = TextAlign.Center
                )
            }
        }

        // Quick 3D + Reset strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                onClick = onOpen3DSpeakers,
                color = StudioCardSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, StudioCyan.copy(alpha = 0.35f)),
                modifier = Modifier
                    .weight(1f)
                    .testTag("eq_quick_3d_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Headphones,
                        contentDescription = null,
                        tint = StudioCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "3D Stage (${config.activeSpeakerCount()}/8) • Bass ${(config.bassBoost * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = StudioTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Surface(
                onClick = onResetAll,
                color = StudioCardSurface,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.testTag("eq_reset_flat_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Reset Equalizer",
                        tint = StudioTextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "FLAT",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = StudioTextMuted
                    )
                }
            }
        }

        // Bottom Controls Bar (Power Toggle Left + 8 | 16 | 20 Band Pill Right)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    onClick = { onSetEnabled(!config.enabled) },
                    shape = CircleShape,
                    color = if (config.enabled) StudioCyan.copy(alpha = 0.2f) else StudioCardSurface,
                    border = BorderStroke(
                        width = 1.5.dp,
                        color = if (config.enabled) StudioCyan else StudioTextMuted.copy(alpha = 0.4f)
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("eq_power_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.PowerSettingsNew,
                            contentDescription = if (config.enabled) "Disable Equalizer" else "Enable Equalizer",
                            tint = if (config.enabled) StudioCyan else StudioTextMuted
                        )
                    }
                }
                Column {
                    Text(
                        text = if (config.enabled) "EQ Active" else "EQ Off",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (config.enabled) StudioTextPrimary else StudioTextMuted
                    )
                    Text(
                        text = "System-wide DSP",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioTextMuted
                    )
                }
            }

            // 8 | 16 | 20 Band Selector Pill
            Surface(
                color = StudioCardSurface,
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))
            ) {
                Row(
                    modifier = Modifier.padding(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Band",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioTextMuted,
                        modifier = Modifier.padding(start = 8.dp, end = 4.dp)
                    )
                    EqBandCount.entries.forEach { mode ->
                        val active = config.bandCount == mode
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .clickable { onSetBandCount(mode) }
                                .testTag("eq_band_mode_${mode.count}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(if (active) StudioCyan else Color.Transparent),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = mode.shortLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (active) StudioBgTop else StudioTextPrimary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SplineEqualizerCanvas(
    gainsDb: List<Float>,
    freqLabels: List<String>,
    enabled: Boolean,
    onUpdateBandGain: (Int, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val bandCount = gainsDb.size.coerceAtLeast(1)

    BoxWithConstraints(modifier = modifier) {
        val minColWidth = when {
            bandCount <= 8 -> maxWidth / bandCount
            else -> maxOf(maxWidth / bandCount, 48.dp)
        }
        val contentWidth = minColWidth * bandCount
        val scrollState = rememberScrollState()

        Box(
            modifier = Modifier
                .fillMaxSize()
                .horizontalScroll(scrollState)
        ) {
            Box(
                modifier = Modifier
                    .width(contentWidth)
                    .fillMaxHeight()
            ) {
                val trackTopDp = 28.dp
                val trackBottomDp = 28.dp

                // Smooth Spline Curve + Gradient Fill Layer
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = trackTopDp, bottom = trackBottomDp)
                ) {
                    val w = size.width
                    val h = size.height
                    if (w <= 0f || h <= 0f) return@Canvas
                    val zeroY = h * 0.5f
                    val colW = w / bandCount

                    fun gainToY(db: Float): Float {
                        val norm = (clampEqDb(db) - MIN_EQ_DB) / (MAX_EQ_DB - MIN_EQ_DB)
                        return h * (1f - norm)
                    }

                    // 0 dB center reference line
                    drawLine(
                        color = Color.White.copy(alpha = 0.14f),
                        start = Offset(0f, zeroY),
                        end = Offset(w, zeroY),
                        strokeWidth = 1.5f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
                    )

                    val pts = gainsDb.mapIndexed { i, db ->
                        Offset(colW * (i + 0.5f), gainToY(db))
                    }

                    // Vertical grid tracks per frequency
                    pts.forEach { p ->
                        drawLine(
                            color = Color.White.copy(alpha = 0.12f),
                            start = Offset(p.x, 0f),
                            end = Offset(p.x, h),
                            strokeWidth = 1.5f
                        )
                    }

                    if (pts.isNotEmpty()) {
                        val linePath = Path().apply {
                            moveTo(0f, pts.first().y)
                            lineTo(pts.first().x, pts.first().y)
                            for (i in 0 until pts.lastIndex) {
                                val p0 = pts[i]
                                val p1 = pts[i + 1]
                                val midX = (p0.x + p1.x) * 0.5f
                                cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
                            }
                            lineTo(w, pts.last().y)
                        }

                        val fillPath = Path().apply {
                            addPath(linePath)
                            lineTo(w, zeroY)
                            lineTo(0f, zeroY)
                            close()
                        }

                        val activeAccent = if (enabled) StudioCyan else StudioTextMuted
                        val activeFillEnd = if (enabled) StudioElectricBlue else StudioCardElevated

                        drawPath(
                            path = fillPath,
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    activeAccent.copy(alpha = 0.52f),
                                    activeFillEnd.copy(alpha = 0.24f),
                                    activeAccent.copy(alpha = 0.38f)
                                )
                            )
                        )

                        drawPath(
                            path = linePath,
                            color = if (enabled) Color.White.copy(alpha = 0.92f) else StudioTextMuted,
                            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                        )

                        // Glowing circular nodes on the curve
                        pts.forEach { p ->
                            if (enabled) {
                                drawCircle(
                                    color = StudioCyan.copy(alpha = 0.32f),
                                    radius = 11.dp.toPx(),
                                    center = p
                                )
                            }
                            drawCircle(
                                color = if (enabled) Color.White else StudioTextMuted,
                                radius = 5.5.dp.toPx(),
                                center = p
                            )
                        }
                    }
                }

                // Per-band draggable vertical touch columns + top dB / bottom Hz readouts
                val latestGainsDb by rememberUpdatedState(gainsDb)
                Row(modifier = Modifier.fillMaxSize()) {
                    gainsDb.forEachIndexed { idx, gainDb ->
                        val hzLabel = freqLabels.getOrElse(idx) { "" }
                        var dragAccumulatorDb by remember(idx, bandCount) { mutableStateOf(gainDb) }

                        BoxWithConstraints(
                            modifier = Modifier
                                .width(minColWidth)
                                .fillMaxHeight()
                                .testTag("eq_band_column_$idx")
                                .pointerInput(idx, bandCount) {
                                    detectTapGestures(
                                        onDoubleTap = {
                                            dragAccumulatorDb = 0f
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onUpdateBandGain(idx, 0f)
                                        }
                                    )
                                }
                                .pointerInput(idx, bandCount) {
                                    detectVerticalDragGestures(
                                        onDragStart = {
                                            dragAccumulatorDb = latestGainsDb.getOrElse(idx) { 0f }
                                        },
                                        onVerticalDrag = { change, dragAmount ->
                                            change.consume()
                                            val trackPx = (size.height - 56.dp.toPx()).coerceAtLeast(100f)
                                            val deltaDb = -(dragAmount / trackPx) * (MAX_EQ_DB - MIN_EQ_DB)
                                            val prevZeroSide = dragAccumulatorDb >= 0f
                                            dragAccumulatorDb = clampEqDb(dragAccumulatorDb + deltaDb)
                                            val nextZeroSide = dragAccumulatorDb >= 0f
                                            if (prevZeroSide != nextZeroSide) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                            onUpdateBandGain(idx, dragAccumulatorDb)
                                        }
                                    )
                                }
                        ) {
                            // Top dB readout
                            Text(
                                text = AudioDspMath.formatDb(gainDb),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (enabled) StudioTextPrimary else StudioTextMuted,
                                maxLines = 1,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = 4.dp)
                            )

                            // Bottom Frequency label
                            Text(
                                text = hzLabel,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = StudioTextMuted,
                                maxLines = 1,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
