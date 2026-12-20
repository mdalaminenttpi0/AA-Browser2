package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.prefs.AnimationStyle
import com.example.data.prefs.BrowserSettings
import com.example.data.prefs.CornerStyle
import com.example.data.prefs.TextStyleOption
import com.example.data.prefs.ThemeAccent
import com.example.data.prefs.ThemeMode
import com.example.data.prefs.WallpaperStyle
import com.example.ui.components.AABrowseBrandMark
import com.example.ui.components.WallpaperBackdrop
import com.example.ui.theme.LocalBrowserColors
import com.example.ui.theme.threeDSphere
import com.example.ui.theme.threeDSurface
import java.util.Locale
import kotlin.math.roundToInt

internal data class ThemePresetSpec(
    val title: String,
    val subtitle: String,
    val swatchColor: Color,
    val themeMode: ThemeMode,
    val oledBlackMode: Boolean,
    val themeAccent: ThemeAccent,
    val wallpaperStyle: WallpaperStyle,
    val animatedWallpaper: Boolean,
    val animationStyle: AnimationStyle,
    val textStyleOption: TextStyleOption,
    val cornerStyle: CornerStyle
)

internal val CURATED_PRESETS = listOf(
    ThemePresetSpec(
        title = "Obsidian Neon 3D",
        subtitle = "OLED 3D • Aurora",
        swatchColor = Color(0xFF38BDF8),
        themeMode = ThemeMode.DARK,
        oledBlackMode = true,
        themeAccent = ThemeAccent.COBALT,
        wallpaperStyle = WallpaperStyle.MIDNIGHT_NEBULA,
        animatedWallpaper = true,
        animationStyle = AnimationStyle.SPRING,
        textStyleOption = TextStyleOption.MODERN_SANS,
        cornerStyle = CornerStyle.BALANCED
    ),
    ThemePresetSpec(
        title = "Mint Aurora 3D",
        subtitle = "Light 3D • Geometric",
        swatchColor = Color(0xFF059669),
        themeMode = ThemeMode.LIGHT,
        oledBlackMode = false,
        themeAccent = ThemeAccent.EMERALD,
        wallpaperStyle = WallpaperStyle.AURORA_MINT,
        animatedWallpaper = true,
        animationStyle = AnimationStyle.SPRING,
        textStyleOption = TextStyleOption.GEOMETRIC,
        cornerStyle = CornerStyle.PILL
    ),
    ThemePresetSpec(
        title = "Editorial Paper 3D",
        subtitle = "Serif 3D • Tactile",
        swatchColor = Color(0xFFDC2626),
        themeMode = ThemeMode.LIGHT,
        oledBlackMode = false,
        themeAccent = ThemeAccent.CRIMSON,
        wallpaperStyle = WallpaperStyle.NONE,
        animatedWallpaper = false,
        animationStyle = AnimationStyle.SUBTLE,
        textStyleOption = TextStyleOption.EDITORIAL,
        cornerStyle = CornerStyle.SHARP
    ),
    ThemePresetSpec(
        title = "Sunset Glass 3D",
        subtitle = "Warm 3D • Expressive",
        swatchColor = Color(0xFFA78BFA),
        themeMode = ThemeMode.DARK,
        oledBlackMode = false,
        themeAccent = ThemeAccent.VIOLET,
        wallpaperStyle = WallpaperStyle.SUNSET_EMBER,
        animatedWallpaper = true,
        animationStyle = AnimationStyle.SPRING,
        textStyleOption = TextStyleOption.MODERN_SANS,
        cornerStyle = CornerStyle.PILL
    ),
    ThemePresetSpec(
        title = "Cyber Mono 3D",
        subtitle = "Amber 3D • Crisp",
        swatchColor = Color(0xFFFBBF24),
        themeMode = ThemeMode.DARK,
        oledBlackMode = true,
        themeAccent = ThemeAccent.AMBER,
        wallpaperStyle = WallpaperStyle.MIDNIGHT_NEBULA,
        animatedWallpaper = false,
        animationStyle = AnimationStyle.NONE,
        textStyleOption = TextStyleOption.MONO,
        cornerStyle = CornerStyle.SHARP
    )
)

@Composable
internal fun LiveThemePreviewCard(
    settings: BrowserSettings,
    isDark: Boolean
) {
    val corner = settings.cornerStyle.cardRadiusDp.dp
    val pillCorner = (settings.cornerStyle.cardRadiusDp * 0.75f).coerceAtLeast(4f).dp
    val badgeCorner = (settings.cornerStyle.cardRadiusDp * 0.65f).coerceAtLeast(4f).dp
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(182.dp)
            .threeDSurface(
                cornerRadius = corner,
                baseColor = MaterialTheme.colorScheme.surface,
                extrudeDp = 4.5.dp,
                shadowDp = 8.dp
            )
            .clip(RoundedCornerShape(corner))
    ) {
        WallpaperBackdrop(
            wallpaperStyle = settings.wallpaperStyle,
            customWallpaperPath = settings.customWallpaperPath,
            wallpaperDim = settings.wallpaperDim,
            wallpaperBlur = settings.wallpaperBlur,
            animatedWallpaper = settings.animatedWallpaper,
            animationStyle = settings.animationStyle,
            isDark = isDark,
            modifier = Modifier.fillMaxSize()
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Mini 3D Omnibox Preview
            Surface(
                shape = RoundedCornerShape(pillCorner),
                color = Color.Transparent,
                modifier = Modifier
                    .fillMaxWidth()
                    .threeDSurface(
                        cornerRadius = pillCorner,
                        baseColor = MaterialTheme.colorScheme.surface.copy(alpha = settings.surfaceOpacity),
                        isDark = isDark,
                        extrudeDp = 3.dp
                    )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "https://aabrowse.dev/3d-preview",
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = "${settings.webTextZoom}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            // Mini 3D Content Card Preview
            Surface(
                shape = RoundedCornerShape(corner),
                color = Color.Transparent,
                modifier = Modifier
                    .fillMaxWidth()
                    .threeDSurface(
                        cornerRadius = corner,
                        baseColor = MaterialTheme.colorScheme.surface.copy(alpha = settings.surfaceOpacity),
                        isDark = isDark,
                        extrudeDp = 4.dp
                    )
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AABrowseBrandMark(
                        effect = settings.iconEffect,
                        size = 36.dp
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "AA browse 3D Preview",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${settings.iconEffect.label} • ${settings.textStyleOption.label} • ${(settings.uiTextScale * 100).roundToInt()}%",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Surface(
                        color = Color.Transparent,
                        shape = RoundedCornerShape(badgeCorner),
                        modifier = Modifier.threeDSurface(
                            cornerRadius = badgeCorner,
                            baseColor = MaterialTheme.colorScheme.primary,
                            isDark = isDark,
                            extrudeDp = 2.5.dp,
                            isPressedOrSelected = true
                        )
                    ) {
                        Text(
                            text = "3D Active",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun CustomRgbAccentEditor(
    currentArgb: Long,
    onArgbChanged: (Long) -> Unit
) {
    val red = ((currentArgb shr 16) and 0xFF).toInt()
    val green = ((currentArgb shr 8) and 0xFF).toInt()
    val blue = (currentArgb and 0xFF).toInt()

    fun updateChannel(r: Int = red, g: Int = green, b: Int = blue) {
        val next = (0xFFL shl 24) or ((r and 0xFF).toLong() shl 16) or ((g and 0xFF).toLong() shl 8) or (b and 0xFF).toLong()
        onArgbChanged(next)
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Custom RGB Accent", style = MaterialTheme.typography.labelLarge)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .threeDSphere(baseColor = Color((currentArgb and 0x00FFFFFFL) or 0xFF000000L))
                            .clip(CircleShape)
                    )
                    Text(
                        text = String.format(Locale.US, "#%02X%02X%02X", red, green, blue),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }

            RgbSlider("R", red, Color(0xFFEF4444)) { updateChannel(r = it) }
            RgbSlider("G", green, Color(0xFF10B981)) { updateChannel(g = it) }
            RgbSlider("B", blue, Color(0xFF3B82F6)) { updateChannel(b = it) }
        }
    }
}

@Composable
private fun RgbSlider(
    channelLabel: String,
    value: Int,
    tint: Color,
    onValueChange: (Int) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = channelLabel,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = tint,
            modifier = Modifier.widthIn(min = 18.dp)
        )
        Slider(
            value = value.toFloat(),
            onValueChange = { onValueChange(it.roundToInt().coerceIn(0, 255)) },
            valueRange = 0f..255f,
            colors = SliderDefaults.colors(
                thumbColor = tint,
                activeTrackColor = tint
            ),
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value.toString(),
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.widthIn(min = 28.dp)
        )
    }
}

@Composable
internal fun StudioSectionCard(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit
) {
    val cornerDp = LocalBrowserColors.current.cardCornerDp.dp
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .threeDSurface(
                cornerRadius = cornerDp,
                baseColor = MaterialTheme.colorScheme.surface,
                extrudeDp = 4.dp,
                shadowDp = 6.dp
            )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 12.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = title.uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
            }
            content()
        }
    }
}

@Composable
internal fun StudioSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
internal fun StudioSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = label, style = MaterialTheme.typography.titleSmall)
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange
        )
    }
}
