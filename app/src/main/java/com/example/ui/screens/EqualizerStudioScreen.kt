package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SpeakerGroup
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.AudioDspMath
import com.example.audio.AudioDspStatus
import com.example.audio.AudioEffectConfig
import com.example.audio.EqBandCount
import com.example.audio.EqPreset
import com.example.audio.ReverbRoom
import com.example.audio.SurroundSpeaker
import kotlin.math.roundToInt

internal val StudioBgTop = Color(0xFF091019)
internal val StudioBgBottom = Color(0xFF0F1B2B)
internal val StudioCardSurface = Color(0xFF152436)
internal val StudioCardElevated = Color(0xFF1C3047)
internal val StudioCyan = Color(0xFF38BDF8)
internal val StudioElectricBlue = Color(0xFF2563EB)
internal val StudioMint = Color(0xFF34D399)
internal val StudioTextPrimary = Color(0xFFF1F5F9)
internal val StudioTextMuted = Color(0xFF94A3B8)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EqualizerStudioScreen(
    config: AudioEffectConfig,
    status: AudioDspStatus,
    isSoundTestPlaying: Boolean = false,
    onToggleSoundTest: () -> Unit = {},
    onStopSoundTest: () -> Unit = {},
    onSetEnabled: (Boolean) -> Unit,
    onSetBandCount: (EqBandCount) -> Unit,
    onUpdateBandGain: (bandIndex: Int, gainDb: Float) -> Unit,
    onSelectPreset: (EqPreset) -> Unit,
    onSaveCustomPreset: (String) -> Unit,
    onDeleteCustomPreset: (String) -> Unit,
    onToggleSpeaker: (SurroundSpeaker) -> Unit,
    onSetSpeakerMask: (Int) -> Unit,
    onSetBassBoost: (Float) -> Unit,
    onSetVirtualizer3D: (Float) -> Unit,
    onSetLoudnessGain: (Float) -> Unit,
    onSetReverbRoom: (ReverbRoom) -> Unit,
    onResetAll: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    DisposableEffect(Unit) {
        onDispose {
            onStopSoundTest()
        }
    }

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Equalizer, 1 = 3D Speakers
    var showAllPresetsSheet by remember { mutableStateOf(false) }
    var showSavePresetDialog by remember { mutableStateOf(false) }

    val allPresets = remember(config.customPresets) {
        AudioDspMath.allPresets(config.customPresets)
    }
    val activePreset = remember(config.presetId, config.customPresets) {
        AudioDspMath.findPresetById(config.presetId, config.customPresets)
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = StudioBgTop
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(listOf(StudioBgTop, StudioBgBottom))
                )
                .padding(innerPadding)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Top Studio App Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("eq_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = StudioTextPrimary
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (selectedTab == 0) {
                            "${config.bandCount.title} Equalizer"
                        } else {
                            "3D Speakers Controls"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = StudioTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        !config.enabled -> StudioTextMuted.copy(alpha = 0.4f)
                                        status.isAttached -> StudioMint
                                        else -> StudioCyan
                                    }
                                )
                        )
                        val statusText = when {
                            !config.enabled -> "Bypassed (Tap power to activate)"
                            status.webAudioHookedCount > 0 && status.activeSessionsCount > 0 ->
                                "${status.backendLabel} • ${status.webAudioHookedCount} Web Audio & ${status.activeSessionsCount} Media"
                            status.webAudioHookedCount > 0 ->
                                "${status.backendLabel} • ${status.webAudioHookedCount} Web Audio"
                            status.activeSessionsCount > 0 ->
                                "${status.backendLabel} • System & Media (${status.activeSessionsCount})"
                            else -> "${status.backendLabel} • Global Mix Active"
                        }
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (config.enabled) StudioCyan else StudioTextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Surface(
                    onClick = onToggleSoundTest,
                    shape = RoundedCornerShape(20.dp),
                    color = if (isSoundTestPlaying) StudioMint.copy(alpha = 0.22f) else StudioCardElevated,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (isSoundTestPlaying) StudioMint else StudioCyan.copy(alpha = 0.4f)
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("eq_sound_test_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (isSoundTestPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = if (isSoundTestPlaying) "Stop studio sound test" else "Play studio sound test",
                            tint = if (isSoundTestPlaying) StudioMint else StudioCyan,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (isSoundTestPlaying) "STOP" else "TEST",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isSoundTestPlaying) StudioMint else StudioCyan
                        )
                    }
                }

                TextButton(
                    onClick = { showSavePresetDialog = true },
                    modifier = Modifier.testTag("eq_save_preset_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Save,
                        contentDescription = null,
                        tint = StudioCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "SAVE",
                        color = StudioCyan,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Segmented Studio Mode Switcher (Equalizer | 3D Surround Speakers)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(StudioCardSurface)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StudioTabButton(
                    selected = selectedTab == 0,
                    icon = Icons.Rounded.GraphicEq,
                    label = "${config.bandCount.count}-Band EQ",
                    onClick = { selectedTab = 0 },
                    testTag = "studio_tab_equalizer",
                    modifier = Modifier.weight(1f)
                )
                StudioTabButton(
                    selected = selectedTab == 1,
                    icon = Icons.Rounded.SpeakerGroup,
                    label = "3D Speakers (${config.activeSpeakerCount()}/8)",
                    onClick = { selectedTab = 1 },
                    testTag = "studio_tab_3d_speakers",
                    modifier = Modifier.weight(1f)
                )
            }

            AnimatedContent(
                targetState = selectedTab,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                label = "eq_studio_tab"
            ) { tab ->
                if (tab == 0) {
                    EqualizerMainPanel(
                        config = config,
                        allPresets = allPresets,
                        activePreset = activePreset,
                        onSetEnabled = onSetEnabled,
                        onSetBandCount = onSetBandCount,
                        onUpdateBandGain = onUpdateBandGain,
                        onSelectPreset = onSelectPreset,
                        onOpenAllPresets = { showAllPresetsSheet = true },
                        onOpen3DSpeakers = { selectedTab = 1 },
                        onResetAll = onResetAll
                    )
                } else {
                    Surround3DSpeakersPanel(
                        config = config,
                        onToggleSpeaker = onToggleSpeaker,
                        onSetSpeakerMask = onSetSpeakerMask,
                        onSetBassBoost = onSetBassBoost,
                        onSetVirtualizer3D = onSetVirtualizer3D,
                        onSetLoudnessGain = onSetLoudnessGain,
                        onSetReverbRoom = onSetReverbRoom,
                        onOpenEqualizer = { selectedTab = 0 },
                        onResetAll = onResetAll,
                        onDone = onBack
                    )
                }
            }
        }
    }

    if (showAllPresetsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAllPresetsSheet = false },
            containerColor = StudioBgBottom,
            contentColor = StudioTextPrimary
        ) {
            PresetsBrowserSheetContent(
                presets = allPresets,
                activePresetId = config.presetId,
                onSelectPreset = { preset ->
                    onSelectPreset(preset)
                    showAllPresetsSheet = false
                },
                onDeleteCustomPreset = onDeleteCustomPreset
            )
        }
    }

    if (showSavePresetDialog) {
        var presetName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSavePresetDialog = false },
            containerColor = StudioCardSurface,
            titleContentColor = StudioTextPrimary,
            textContentColor = StudioTextMuted,
            title = { Text("Save Equalizer Preset") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Saves your ${config.bandCount.title} curve, bass, 3D depth, and speaker stage.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = presetName,
                        onValueChange = { presetName = it },
                        singleLine = true,
                        label = { Text("Preset Name") },
                        placeholder = { Text("e.g. My Car Bass") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("eq_save_preset_name_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveCustomPreset(presetName.trim().ifBlank { "Custom Studio" })
                        showSavePresetDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StudioCyan, contentColor = StudioBgTop),
                    modifier = Modifier.testTag("eq_confirm_save_preset_button")
                ) {
                    Text("Save", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSavePresetDialog = false }) {
                    Text("Cancel", color = StudioTextMuted)
                }
            }
        )
    }
}

@Composable
private fun StudioTabButton(
    selected: Boolean,
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) StudioElectricBlue.copy(alpha = 0.85f) else Color.Transparent,
        modifier = modifier.testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) Color.White else StudioTextMuted,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) Color.White else StudioTextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PresetsBrowserSheetContent(
    presets: List<EqPreset>,
    activePresetId: String,
    onSelectPreset: (EqPreset) -> Unit,
    onDeleteCustomPreset: (String) -> Unit
) {
    val grouped = remember(presets) { presets.groupBy { it.category } }
    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "Equalizer & 3D Presets (${presets.size})",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = StudioTextPrimary
            )
            Text(
                text = "Tap any profile to tune 8 / 16 / 20 bands & 3D Sound",
                style = MaterialTheme.typography.bodySmall,
                color = StudioTextMuted
            )
        }

        grouped.forEach { (category, list) ->
            item(key = "header_$category") {
                Text(
                    text = category.uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = StudioCyan,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            items(list, key = { it.id }) { preset ->
                val selected = preset.id == activePresetId
                Surface(
                    onClick = { onSelectPreset(preset) },
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) StudioCyan.copy(alpha = 0.18f) else StudioCardSurface,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (selected) StudioCyan else Color.White.copy(alpha = 0.08f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("preset_sheet_item_${preset.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint = if (selected) StudioCyan else StudioTextMuted
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = preset.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) StudioCyan else StudioTextPrimary
                            )
                            Text(
                                text = "Bass ${(preset.bassBoost * 100).roundToInt()}% • 3D ${(preset.virtualizer3D * 100).roundToInt()}% • ${preset.reverbRoom.label}",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioTextMuted
                            )
                        }
                        if (preset.isUserSaved) {
                            IconButton(
                                onClick = { onDeleteCustomPreset(preset.id) },
                                modifier = Modifier.testTag("delete_preset_${preset.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete preset ${preset.name}",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
