package com.example.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.AudioEffectConfig
import com.example.audio.DEFAULT_SPEAKER_MASK
import com.example.audio.ReverbRoom
import com.example.audio.SurroundSpeaker
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
internal fun Surround3DSpeakersPanel(
    config: AudioEffectConfig,
    onToggleSpeaker: (SurroundSpeaker) -> Unit,
    onSetSpeakerMask: (Int) -> Unit,
    onSetBassBoost: (Float) -> Unit,
    onSetVirtualizer3D: (Float) -> Unit,
    onSetLoudnessGain: (Float) -> Unit,
    onSetReverbRoom: (ReverbRoom) -> Unit,
    onOpenEqualizer: () -> Unit,
    onResetAll: () -> Unit,
    onDone: () -> Unit
) {
    val scrollState = rememberScrollState()
    val haptic = LocalHapticFeedback.current
    val pulseTransition = rememberInfiniteTransition(label = "3d_speaker_pulse")
    val pulsePhase by pulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_ring"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Tap on the speaker to turn it On/Off",
            style = MaterialTheme.typography.bodyMedium,
            color = StudioTextMuted,
            textAlign = TextAlign.Center
        )

        // Interactive 8-Speaker 3D Spatial Arena
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(320.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color(0xFF13263C), StudioBgTop)
                    )
                )
        ) {
            val density = LocalDensity.current
            val widthPx = with(density) { maxWidth.toPx() }
            val heightPx = with(density) { maxHeight.toPx() }
            val centerX = widthPx * 0.5f
            val centerY = heightPx * 0.5f
            val maxRadiusPx = minOf(widthPx, heightPx) * 0.43f

            Canvas(modifier = Modifier.fillMaxSize()) {
                // Concentric 3D soundstage rings
                val waveRadius = maxRadiusPx * (0.25f + 0.72f * pulsePhase)
                if (config.enabled && config.activeSpeakerCount() > 0) {
                    drawCircle(
                        color = StudioCyan.copy(alpha = (1f - pulsePhase) * 0.28f),
                        radius = waveRadius,
                        center = Offset(centerX, centerY),
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
                drawCircle(
                    color = Color.White.copy(alpha = 0.06f),
                    radius = maxRadiusPx * 0.52f,
                    center = Offset(centerX, centerY),
                    style = Stroke(width = 1.dp.toPx())
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.06f),
                    radius = maxRadiusPx * 0.85f,
                    center = Offset(centerX, centerY),
                    style = Stroke(width = 1.dp.toPx())
                )

                // Dotted rays from listener head to each of the 8 speakers
                SurroundSpeaker.entries.forEach { sp ->
                    val rad = sp.angleDegrees * (PI / 180.0)
                    val r = maxRadiusPx * sp.ringRadiusRatio
                    val sx = centerX + (cos(rad) * r).toFloat()
                    val sy = centerY + (sin(rad) * r).toFloat()
                    val active = config.enabled && sp.isEnabledIn(config.speakerMask)
                    drawLine(
                        color = if (active) StudioCyan.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.14f),
                        start = Offset(centerX, centerY),
                        end = Offset(sx, sy),
                        strokeWidth = if (active) 2.2f else 1.2f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
                    )
                }

                // Central 3D Listener Head + Glowing Cyan Visor
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFF475569), Color(0xFF1E293B))
                    ),
                    radius = 22.dp.toPx(),
                    center = Offset(centerX, centerY)
                )
                drawArc(
                    color = if (config.enabled) StudioCyan else StudioTextMuted,
                    startAngle = 200f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(centerX - 18.dp.toPx(), centerY - 14.dp.toPx()),
                    size = Size(36.dp.toPx(), 24.dp.toPx()),
                    style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // 8 Interactive Speaker Nodes
            val nodeSizeDp = 56.dp
            val halfNodePx = with(density) { (nodeSizeDp / 2).toPx() }
            SurroundSpeaker.entries.forEach { speaker ->
                val rad = speaker.angleDegrees * (PI / 180.0)
                val r = maxRadiusPx * speaker.ringRadiusRatio
                val sx = centerX + (cos(rad) * r).toFloat() - halfNodePx
                val sy = centerY + (sin(rad) * r).toFloat() - halfNodePx
                val isSpeakerOn = speaker.isEnabledIn(config.speakerMask)

                SpeakerOrbNode(
                    speaker = speaker,
                    isOn = isSpeakerOn,
                    masterActive = config.enabled,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onToggleSpeaker(speaker)
                    },
                    modifier = Modifier
                        .offset { IntOffset(sx.roundToInt(), sy.roundToInt()) }
                        .size(nodeSizeDp)
                        .testTag("speaker_node_${speaker.index}")
                )
            }
        }

        // Quick 3D Stage Presets Row
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            val stageModes = listOf(
                Triple("All 8 Surround", DEFAULT_SPEAKER_MASK, "all8"),
                Triple("5.1 Cinema", 0b10101011, "cinema51"),
                Triple("Front Stereo", 0b10000010, "stereo"),
                Triple("Sub + Front", 0b10010011, "subfront")
            )
            items(stageModes, key = { it.third }) { (label, mask, tag) ->
                val selected = config.speakerMask == mask
                FilterChip(
                    selected = selected,
                    onClick = { onSetSpeakerMask(mask) },
                    label = { Text(label) },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = StudioCardSurface,
                        labelColor = StudioTextMuted,
                        selectedContainerColor = StudioCyan.copy(alpha = 0.22f),
                        selectedLabelColor = StudioCyan
                    ),
                    modifier = Modifier.testTag("stage_preset_$tag")
                )
            }
        }

        // DSP Sliders Card (Bass Boost, 3D Surround Depth, Immersion Loudness)
        Surface(
            color = StudioCardSurface,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                EffectSliderRow(
                    title = "Bass Boost",
                    value = config.bassBoost,
                    accent = StudioCyan,
                    onValueChange = onSetBassBoost,
                    testTag = "slider_bass_boost"
                )
                EffectSliderRow(
                    title = "3D Surround Immersion",
                    value = config.virtualizer3D,
                    accent = StudioMint,
                    onValueChange = onSetVirtualizer3D,
                    testTag = "slider_3d_virtualizer"
                )
                EffectSliderRow(
                    title = "System Loudness Boost",
                    value = config.loudnessGain,
                    accent = Color(0xFFA78BFA),
                    onValueChange = onSetLoudnessGain,
                    testTag = "slider_loudness_boost"
                )

                Text(
                    text = "3D Room Acoustics",
                    style = MaterialTheme.typography.labelLarge,
                    color = StudioTextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ReverbRoom.entries) { room ->
                        val selected = config.reverbRoom == room
                        FilterChip(
                            selected = selected,
                            onClick = { onSetReverbRoom(room) },
                            label = { Text(room.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = StudioCardElevated,
                                labelColor = StudioTextMuted,
                                selectedContainerColor = StudioCyan.copy(alpha = 0.25f),
                                selectedLabelColor = StudioCyan
                            ),
                            modifier = Modifier.testTag("reverb_room_${room.name.lowercase()}")
                        )
                    }
                }
            }
        }

        // Bottom Bar: Equalizer | RESET | DONE
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                onClick = onOpenEqualizer,
                modifier = Modifier.testTag("3d_to_equalizer_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = StudioTextPrimary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text("Equalizer", color = StudioTextPrimary, fontWeight = FontWeight.SemiBold)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = onResetAll,
                    modifier = Modifier.testTag("eq_reset_button")
                ) {
                    Text("RESET", color = StudioCyan, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = onDone,
                    colors = ButtonDefaults.buttonColors(containerColor = StudioCyan, contentColor = StudioBgTop),
                    modifier = Modifier.testTag("eq_done_button")
                ) {
                    Text("DONE", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun SpeakerOrbNode(
    speaker: SurroundSpeaker,
    isOn: Boolean,
    masterActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeGlow = isOn && masterActive
    Box(
        modifier = modifier
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = size.minDimension * 0.44f
            val c = center
            // Outer 3D speaker housing bezel
            drawCircle(
                brush = Brush.linearGradient(
                    colors = if (isOn) {
                        listOf(Color(0xFFE2E8F0), Color(0xFF64748B))
                    } else {
                        listOf(Color(0xFF475569), Color(0xFF1E293B))
                    }
                ),
                radius = r,
                center = c
            )
            // Inner dark acoustic cone
            drawCircle(
                brush = Brush.radialGradient(
                    colors = if (isOn) {
                        listOf(Color(0xFF0F172A), Color(0xFF1E293B))
                    } else {
                        listOf(Color(0xFF090D16), Color(0xFF111827))
                    },
                    center = c,
                    radius = r * 0.78f
                ),
                radius = r * 0.78f,
                center = c
            )
            // Glowing LED ring when active
            if (activeGlow) {
                drawCircle(
                    color = StudioCyan.copy(alpha = 0.85f),
                    radius = r * 0.84f,
                    center = c,
                    style = Stroke(width = 2.dp.toPx())
                )
            }
        }
        Text(
            text = speaker.shortLabel,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = if (activeGlow) StudioCyan else if (isOn) Color.White else StudioTextMuted
        )
    }
}

@Composable
private fun EffectSliderRow(
    title: String,
    value: Float,
    accent: Color,
    onValueChange: (Float) -> Unit,
    testTag: String
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = StudioTextPrimary,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "${(value * 100f).roundToInt()}%",
                style = MaterialTheme.typography.labelMedium,
                color = accent,
                fontWeight = FontWeight.Bold
            )
        }
        Slider(
            value = value.coerceIn(0f, 1f),
            onValueChange = onValueChange,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = Color.White.copy(alpha = 0.14f)
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}
