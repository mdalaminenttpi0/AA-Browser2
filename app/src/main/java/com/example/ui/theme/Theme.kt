package com.example.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.data.prefs.AnimationStyle
import com.example.data.prefs.BrowserSettings
import com.example.data.prefs.CornerStyle
import com.example.data.prefs.ThemeAccent
import com.example.data.prefs.ThemeMode
import com.example.data.prefs.WallpaperStyle

private fun resolvePrimaryAccent(
    accent: ThemeAccent,
    customAccentArgb: Long,
    darkTheme: Boolean
): Color {
    return if (accent == ThemeAccent.CUSTOM) {
        val raw = Color((customAccentArgb and 0x00FFFFFFL) or 0xFF000000L)
        if (darkTheme && raw.luminance() < 0.25f) {
            lerp(raw, Color.White, 0.35f)
        } else if (!darkTheme && raw.luminance() > 0.72f) {
            lerp(raw, Color.Black, 0.35f)
        } else {
            raw
        }
    } else {
        Color(if (darkTheme) accent.darkHex else accent.lightHex)
    }
}

private fun contrastInkFor(background: Color): Color {
    return if (background.luminance() > 0.45f) Color(0xFF08121E) else Color.White
}

private fun buildDynamicColorScheme(
    darkTheme: Boolean,
    oledBlackMode: Boolean,
    themeAccent: ThemeAccent,
    customAccentArgb: Long
): ColorScheme {
    val primary = resolvePrimaryAccent(themeAccent, customAccentArgb, darkTheme)
    val onPrimary = contrastInkFor(primary)

    return if (darkTheme) {
        val bg = if (oledBlackMode) Color(0xFF000000) else DarkBackground
        val surf = if (oledBlackMode) Color(0xFF080A0E) else DarkSurface
        val surfVar = if (oledBlackMode) Color(0xFF141821) else DarkSurfaceVariant
        val primaryContainer = lerp(surf, primary, 0.28f)
        val onPrimaryContainer = lerp(primary, Color.White, 0.75f)
        val secondary = when (themeAccent) {
            ThemeAccent.EMERALD -> Color(0xFF38BDF8)
            ThemeAccent.CRIMSON -> Color(0xFFFBBF24)
            else -> DarkSecondary
        }
        darkColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = secondary,
            onSecondary = DarkOnSecondary,
            secondaryContainer = lerp(surf, secondary, 0.24f),
            onSecondaryContainer = lerp(secondary, Color.White, 0.78f),
            tertiary = DarkTertiary,
            onTertiary = DarkOnTertiary,
            tertiaryContainer = DarkTertiaryContainer,
            onTertiaryContainer = DarkOnTertiaryContainer,
            background = bg,
            onBackground = DarkOnBackground,
            surface = surf,
            onSurface = DarkOnSurface,
            surfaceVariant = surfVar,
            onSurfaceVariant = DarkOnSurfaceVariant,
            outline = if (oledBlackMode) Color(0xFF28303E) else DarkOutline,
            outlineVariant = if (oledBlackMode) Color(0xFF1A202B) else DarkOutlineVariant,
            error = DarkError,
            onError = DarkOnError,
            errorContainer = DarkErrorContainer,
            onErrorContainer = DarkOnErrorContainer
        )
    } else {
        val primaryContainer = lerp(Color.White, primary, 0.16f)
        val onPrimaryContainer = lerp(primary, Color.Black, 0.65f)
        val secondary = when (themeAccent) {
            ThemeAccent.EMERALD -> Color(0xFF0F62FE)
            ThemeAccent.CRIMSON -> Color(0xFFD97706)
            else -> LightSecondary
        }
        lightColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = secondary,
            onSecondary = LightOnSecondary,
            secondaryContainer = lerp(Color.White, secondary, 0.16f),
            onSecondaryContainer = lerp(secondary, Color.Black, 0.65f),
            tertiary = LightTertiary,
            onTertiary = LightOnTertiary,
            tertiaryContainer = LightTertiaryContainer,
            onTertiaryContainer = LightOnTertiaryContainer,
            background = LightBackground,
            onBackground = LightOnBackground,
            surface = LightSurface,
            onSurface = LightOnSurface,
            surfaceVariant = LightSurfaceVariant,
            onSurfaceVariant = LightOnSurfaceVariant,
            outline = LightOutline,
            outlineVariant = LightOutlineVariant,
            error = LightError,
            onError = LightOnError,
            errorContainer = LightErrorContainer,
            onErrorContainer = LightOnErrorContainer
        )
    }
}

fun buildShapes(cornerStyle: CornerStyle): Shapes {
    return when (cornerStyle) {
        CornerStyle.SHARP -> Shapes(
            extraSmall = RoundedCornerShape(4.dp),
            small = RoundedCornerShape(6.dp),
            medium = RoundedCornerShape(8.dp),
            large = RoundedCornerShape(12.dp),
            extraLarge = RoundedCornerShape(16.dp)
        )
        CornerStyle.BALANCED -> Shapes(
            extraSmall = RoundedCornerShape(8.dp),
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(16.dp),
            large = RoundedCornerShape(22.dp),
            extraLarge = RoundedCornerShape(28.dp)
        )
        CornerStyle.PILL -> Shapes(
            extraSmall = RoundedCornerShape(14.dp),
            small = RoundedCornerShape(18.dp),
            medium = RoundedCornerShape(24.dp),
            large = RoundedCornerShape(30.dp),
            extraLarge = RoundedCornerShape(34.dp)
        )
    }
}

val AABrowseShapes = buildShapes(CornerStyle.BALANCED)

data class BrowserSemanticColors(
    val shieldGreen: Color,
    val privateAccent: Color,
    val warningAmber: Color,
    val isDark: Boolean,
    val animationStyle: AnimationStyle = AnimationStyle.SPRING,
    val surfaceOpacity: Float = 0.94f,
    val cardCornerDp: Int = 16,
    val wallpaperStyle: WallpaperStyle = WallpaperStyle.DEFAULT_HERO,
    val isThreeDEnabled: Boolean = true
)

val LocalBrowserColors = staticCompositionLocalOf {
    BrowserSemanticColors(
        shieldGreen = ShieldEmeraldLight,
        privateAccent = PrivateVioletLight,
        warningAmber = WarningAmberLight,
        isDark = false
    )
}

@Composable
fun AABrowseTheme(
    settings: BrowserSettings = BrowserSettings(),
    dynamicColor: Boolean = false,
    forceDarkSystemBars: Boolean = false,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (settings.themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        else -> buildDynamicColorScheme(
            darkTheme = darkTheme,
            oledBlackMode = settings.oledBlackMode,
            themeAccent = settings.themeAccent,
            customAccentArgb = settings.customAccentArgb
        )
    }

    val semanticColors = BrowserSemanticColors(
        shieldGreen = if (darkTheme) ShieldEmeraldDark else ShieldEmeraldLight,
        privateAccent = if (darkTheme) PrivateVioletDark else PrivateVioletLight,
        warningAmber = if (darkTheme) WarningAmberDark else WarningAmberLight,
        isDark = darkTheme,
        animationStyle = settings.animationStyle,
        surfaceOpacity = settings.surfaceOpacity,
        cardCornerDp = settings.cornerStyle.cardRadiusDp,
        wallpaperStyle = settings.wallpaperStyle,
        isThreeDEnabled = true
    )

    val view = LocalView.current
    if (!view.isInEditMode) {
        val useLightSystemBarIcons = !darkTheme && !forceDarkSystemBars
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = useLightSystemBarIcons
                controller.isAppearanceLightNavigationBars = useLightSystemBarIcons
            }
        }
    }

    val typography = buildTypography(
        textStyleOption = settings.textStyleOption,
        textScale = settings.uiTextScale
    )
    val shapes = buildShapes(settings.cornerStyle)

    CompositionLocalProvider(LocalBrowserColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = shapes,
            content = content
        )
    }
}
