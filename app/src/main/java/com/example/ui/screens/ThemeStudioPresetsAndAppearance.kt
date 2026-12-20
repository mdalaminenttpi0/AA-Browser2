package com.example.ui.screens

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.prefs.AnimationStyle
import com.example.data.prefs.BrowserSettings
import com.example.data.prefs.CornerStyle
import com.example.data.prefs.TextStyleOption
import com.example.data.prefs.ThemeAccent
import com.example.data.prefs.ThemeMode
import com.example.data.prefs.WallpaperStyle
import com.example.ui.theme.threeDSphere
import com.example.ui.theme.threeDSurface
import kotlin.math.roundToInt

@Composable
internal fun CuratedPresetsSection(
    settings: BrowserSettings,
    isDark: Boolean,
    onApplyPreset: (
        ThemeMode,
        Boolean,
        ThemeAccent,
        WallpaperStyle,
        Boolean,
        AnimationStyle,
        TextStyleOption,
        CornerStyle
    ) -> Unit
) {
    StudioSectionCard(
        title = "Curated Theme Presets",
        icon = Icons.Rounded.Palette
    ) {
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(CURATED_PRESETS) { preset ->
                val presetRadius = settings.cornerStyle.cardRadiusDp.dp
                Surface(
                    onClick = {
                        onApplyPreset(
                            preset.themeMode,
                            preset.oledBlackMode,
                            preset.themeAccent,
                            preset.wallpaperStyle,
                            preset.animatedWallpaper,
                            preset.animationStyle,
                            preset.textStyleOption,
                            preset.cornerStyle
                        )
                    },
                    shape = RoundedCornerShape(presetRadius),
                    color = Color.Transparent,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .threeDSurface(
                            cornerRadius = presetRadius,
                            baseColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.78f),
                            accentRim = preset.swatchColor,
                            extrudeDp = 3.5.dp
                        )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .threeDSphere(baseColor = preset.swatchColor, isDark = isDark)
                                .clip(CircleShape)
                        )
                        Column {
                            Text(
                                text = preset.title,
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = preset.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ModeAndAccentSection(
    settings: BrowserSettings,
    isDark: Boolean,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetOledBlackMode: (Boolean) -> Unit,
    onSetThemeAccent: (ThemeAccent) -> Unit,
    onSetCustomAccentArgb: (Long) -> Unit
) {
    StudioSectionCard(
        title = "Mode & Accent Color",
        icon = Icons.Rounded.ColorLens
    ) {
        Text(
            text = "Brightness Mode",
            style = MaterialTheme.typography.titleSmall
        )
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
        ) {
            ThemeMode.entries.forEachIndexed { idx, mode ->
                SegmentedButton(
                    selected = settings.themeMode == mode,
                    onClick = { onSetThemeMode(mode) },
                    shape = SegmentedButtonDefaults.itemShape(idx, ThemeMode.entries.size),
                    modifier = Modifier.testTag("studio_mode_${mode.name.lowercase()}")
                ) {
                    Text(mode.label)
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        StudioSwitchRow(
            title = "Pure OLED Black",
            subtitle = "True #000000 background in dark mode",
            checked = settings.oledBlackMode,
            onCheckedChange = onSetOledBlackMode,
            testTag = "studio_oled_switch"
        )

        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

        Text(
            text = "Accent Palette",
            style = MaterialTheme.typography.titleSmall
        )
        LazyRow(
            modifier = Modifier.padding(top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(ThemeAccent.entries) { accent ->
                val selected = settings.themeAccent == accent
                val swatch = if (accent == ThemeAccent.CUSTOM) {
                    Color((settings.customAccentArgb and 0x00FFFFFFL) or 0xFF000000L)
                } else {
                    Color(if (isDark) accent.darkHex else accent.lightHex)
                }
                val accentCardColor = if (selected) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.90f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.68f)
                }
                Surface(
                    onClick = { onSetThemeAccent(accent) },
                    shape = RoundedCornerShape(14.dp),
                    color = Color.Transparent,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .threeDSurface(
                            cornerRadius = 14.dp,
                            baseColor = accentCardColor,
                            accentRim = swatch,
                            isPressedOrSelected = selected,
                            extrudeDp = if (selected) 4.dp else 2.5.dp
                        )
                        .testTag("studio_accent_${accent.name.lowercase()}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .threeDSphere(baseColor = swatch, isDark = isDark)
                                .clip(CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                        Text(
                            text = accent.label,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }

        if (settings.themeAccent == ThemeAccent.CUSTOM) {
            Spacer(Modifier.height(14.dp))
            CustomRgbAccentEditor(
                currentArgb = settings.customAccentArgb,
                onArgbChanged = onSetCustomAccentArgb
            )
        }
    }
}

@Composable
internal fun WallpaperAndBackdropSection(
    settings: BrowserSettings,
    onSetWallpaperStyle: (WallpaperStyle) -> Unit,
    onLaunchGalleryPicker: () -> Unit,
    onSetAnimatedWallpaper: (Boolean) -> Unit,
    onSetWallpaperDim: (Float) -> Unit,
    onSetWallpaperBlur: (Float) -> Unit,
    onSetSurfaceOpacity: (Float) -> Unit
) {
    StudioSectionCard(
        title = "Wallpaper & Backdrop Effects",
        icon = Icons.Rounded.Wallpaper
    ) {
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(WallpaperStyle.entries) { style ->
                FilterChip(
                    selected = settings.wallpaperStyle == style,
                    onClick = {
                        if (style == WallpaperStyle.CUSTOM_PHOTO && settings.customWallpaperPath.isBlank()) {
                            onLaunchGalleryPicker()
                        } else {
                            onSetWallpaperStyle(style)
                        }
                    },
                    label = { Text(style.label) },
                    modifier = Modifier.testTag("studio_wallpaper_${style.name.lowercase()}")
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        FilledTonalButton(
            onClick = onLaunchGalleryPicker,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("studio_pick_photo_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.Image,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Text("  Pick Wallpaper Photo from Gallery")
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

        StudioSwitchRow(
            title = "Animated Aurora Motion",
            subtitle = "Smooth floating light waves over wallpaper",
            checked = settings.animatedWallpaper,
            onCheckedChange = onSetAnimatedWallpaper,
            testTag = "studio_animated_wallpaper_switch"
        )

        Spacer(Modifier.height(12.dp))
        StudioSliderRow(
            label = "Wallpaper Dim",
            valueText = "${(settings.wallpaperDim * 100).roundToInt()}%",
            value = settings.wallpaperDim,
            valueRange = 0f..0.75f,
            onValueChange = onSetWallpaperDim
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Spacer(Modifier.height(8.dp))
            StudioSliderRow(
                label = "Wallpaper Blur",
                valueText = "${settings.wallpaperBlur.roundToInt()} dp",
                value = settings.wallpaperBlur,
                valueRange = 0f..24f,
                onValueChange = onSetWallpaperBlur
            )
        }

        Spacer(Modifier.height(8.dp))
        StudioSliderRow(
            label = "Card & Toolbar Opacity",
            valueText = "${(settings.surfaceOpacity * 100).roundToInt()}%",
            value = settings.surfaceOpacity,
            valueRange = 0.70f..1.0f,
            onValueChange = onSetSurfaceOpacity
        )
    }
}
