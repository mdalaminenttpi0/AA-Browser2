package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.RoundedCorner
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.prefs.AnimationStyle
import com.example.data.prefs.BrowserIconEffect
import com.example.data.prefs.BrowserSettings
import com.example.data.prefs.CornerStyle
import com.example.data.prefs.TextStyleOption
import com.example.ui.components.BrowserIconEffectPickerRow
import com.example.ui.theme.fontFamiliesForOption
import com.example.ui.theme.threeDSurface
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AnimationsAndShapeSection(
    settings: BrowserSettings,
    onSetAnimationStyle: (AnimationStyle) -> Unit,
    onSetIconEffect: (BrowserIconEffect) -> Unit,
    onSetCornerStyle: (CornerStyle) -> Unit,
    onSetBottomAddressBar: (Boolean) -> Unit,
    onSetSingleLineToolbar: (Boolean) -> Unit,
    onSetShowNavBack: (Boolean) -> Unit,
    onSetShowNavForward: (Boolean) -> Unit,
    onSetShowNavHome: (Boolean) -> Unit,
    onSetShowNavDownload: (Boolean) -> Unit
) {
    StudioSectionCard(
        title = "Animations & Shape",
        icon = Icons.Rounded.Animation
    ) {
        Text(
            text = "UI Transition Animation",
            style = MaterialTheme.typography.titleSmall
        )
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
        ) {
            AnimationStyle.entries.forEachIndexed { idx, style ->
                SegmentedButton(
                    selected = settings.animationStyle == style,
                    onClick = { onSetAnimationStyle(style) },
                    shape = SegmentedButtonDefaults.itemShape(idx, AnimationStyle.entries.size),
                    modifier = Modifier.testTag("studio_anim_${style.name.lowercase()}")
                ) {
                    Text(style.label)
                }
            }
        }
        Text(
            text = settings.animationStyle.subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp)
        )

        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

        Text(
            text = "App Icon & Animation",
            style = MaterialTheme.typography.titleSmall
        )
        Text(
            text = "${settings.iconEffect.label} — ${settings.iconEffect.subtitle}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp, bottom = 8.dp)
        )
        BrowserIconEffectPickerRow(
            currentEffect = settings.iconEffect,
            onSelect = onSetIconEffect
        )

        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.RoundedCorner,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "Corner Roundness",
                style = MaterialTheme.typography.titleSmall
            )
        }
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
        ) {
            CornerStyle.entries.forEachIndexed { idx, style ->
                SegmentedButton(
                    selected = settings.cornerStyle == style,
                    onClick = { onSetCornerStyle(style) },
                    shape = SegmentedButtonDefaults.itemShape(idx, CornerStyle.entries.size),
                    modifier = Modifier.testTag("studio_corner_${style.name.lowercase()}")
                ) {
                    Text(style.label)
                }
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

        Text(
            text = "Address & Navigation Bar",
            style = MaterialTheme.typography.titleSmall
        )
        Text(
            text = "Place Home, Back, Forward & Download with the address bar at Top or Bottom",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp)
        )
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
        ) {
            listOf(false to "Top", true to "Bottom").forEachIndexed { idx, (isBottom, label) ->
                SegmentedButton(
                    selected = settings.bottomAddressBar == isBottom,
                    onClick = { onSetBottomAddressBar(isBottom) },
                    shape = SegmentedButtonDefaults.itemShape(idx, 2),
                    modifier = Modifier.testTag("studio_toolbar_${label.lowercase()}")
                ) {
                    Text(label)
                }
            }
        }
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
        ) {
            listOf(true to "One Line", false to "Two Rows").forEachIndexed { idx, (singleLine, label) ->
                SegmentedButton(
                    selected = settings.singleLineToolbar == singleLine,
                    onClick = { onSetSingleLineToolbar(singleLine) },
                    shape = SegmentedButtonDefaults.itemShape(idx, 2),
                    modifier = Modifier.testTag("studio_toolbar_layout_${if (singleLine) "single" else "two"}")
                ) {
                    Text(label)
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = settings.showNavBack,
                onClick = { onSetShowNavBack(!settings.showNavBack) },
                label = { Text("Back") },
                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null) },
                modifier = Modifier.weight(1f)
            )
            FilterChip(
                selected = settings.showNavForward,
                onClick = { onSetShowNavForward(!settings.showNavForward) },
                label = { Text("Forward") },
                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null) },
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = settings.showNavHome,
                onClick = { onSetShowNavHome(!settings.showNavHome) },
                label = { Text("Home") },
                leadingIcon = { Icon(Icons.Rounded.Home, contentDescription = null) },
                modifier = Modifier.weight(1f)
            )
            FilterChip(
                selected = settings.showNavDownload,
                onClick = { onSetShowNavDownload(!settings.showNavDownload) },
                label = { Text("Download") },
                leadingIcon = { Icon(Icons.Rounded.Download, contentDescription = null) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
internal fun TextStyleAndSizeSection(
    settings: BrowserSettings,
    onSetTextStyleOption: (TextStyleOption) -> Unit,
    onSetUiTextScale: (Float) -> Unit,
    onSetWebTextZoom: (Int) -> Unit
) {
    StudioSectionCard(
        title = "Text Style & Font Size",
        icon = Icons.Rounded.FormatSize
    ) {
        Text(
            text = "Font Style",
            style = MaterialTheme.typography.titleSmall
        )
        Column(
            modifier = Modifier.padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TextStyleOption.entries.forEach { option ->
                val selected = settings.textStyleOption == option
                val (displayFont, bodyFont, _) = fontFamiliesForOption(option)
                val fontCardColor = if (selected) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.62f)
                }
                Surface(
                    onClick = { onSetTextStyleOption(option) },
                    shape = RoundedCornerShape(12.dp),
                    color = Color.Transparent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .threeDSurface(
                            cornerRadius = 12.dp,
                            baseColor = fontCardColor,
                            isPressedOrSelected = selected,
                            extrudeDp = if (selected) 3.5.dp else 2.dp
                        )
                        .testTag("studio_font_${option.name.lowercase()}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = option.label,
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = displayFont),
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Aa Bb Cc • ${option.sampleTag}",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = bodyFont),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (selected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Selected",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

        StudioSliderRow(
            label = "Browser UI Text Size",
            valueText = "${(settings.uiTextScale * 100).roundToInt()}%",
            value = settings.uiTextScale,
            valueRange = 0.85f..1.35f,
            onValueChange = onSetUiTextScale
        )

        Spacer(Modifier.height(8.dp))
        StudioSliderRow(
            label = "Webpage Text Zoom",
            valueText = "${settings.webTextZoom}%",
            value = settings.webTextZoom.toFloat(),
            valueRange = 75f..175f,
            onValueChange = { onSetWebTextZoom(it.roundToInt()) }
        )
    }
}
