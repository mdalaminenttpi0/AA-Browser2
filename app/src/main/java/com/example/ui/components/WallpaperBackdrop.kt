package com.example.ui.components

import android.graphics.BitmapFactory
import android.os.Build
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.prefs.AnimationStyle
import com.example.data.prefs.WallpaperStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun WallpaperBackdrop(
    wallpaperStyle: WallpaperStyle,
    customWallpaperPath: String,
    wallpaperDim: Float,
    wallpaperBlur: Float,
    animatedWallpaper: Boolean,
    animationStyle: AnimationStyle,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    var customBitmap by remember(customWallpaperPath) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(wallpaperStyle, customWallpaperPath) {
        if (wallpaperStyle == WallpaperStyle.CUSTOM_PHOTO && customWallpaperPath.isNotBlank()) {
            customBitmap = withContext(Dispatchers.IO) {
                loadSampledBitmap(customWallpaperPath, maxDim = 1600)
            }
        } else {
            customBitmap = null
        }
    }

    val blurModifier = if (wallpaperBlur > 0.5f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Modifier.blur(wallpaperBlur.dp)
    } else {
        Modifier
    }

    Box(modifier = modifier.background(MaterialTheme.colorScheme.background)) {
        when (wallpaperStyle) {
            WallpaperStyle.NONE -> {
                val bg = MaterialTheme.colorScheme.background
                val spotColor = if (isDark) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                } else {
                    Color.White.copy(alpha = 0.65f)
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(bg)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(spotColor, Color.Transparent),
                                center = Offset(320f, 240f),
                                radius = 1200f
                            )
                        )
                )
            }

            WallpaperStyle.DEFAULT_HERO -> {
                Image(
                    painter = painterResource(id = R.drawable.img_new_tab_hero),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(blurModifier)
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = if (isDark) {
                                    listOf(
                                        Color(0x280B0F17),
                                        Color(0x550B0F17)
                                    )
                                } else {
                                    listOf(
                                        Color(0x14000000),
                                        Color(0x38000000)
                                    )
                                }
                            )
                        )
                )
            }

            WallpaperStyle.AURORA_MINT,
            WallpaperStyle.SUNSET_EMBER,
            WallpaperStyle.MIDNIGHT_NEBULA -> {
                val gradientColors = wallpaperGradientColors(wallpaperStyle, isDark)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(blurModifier)
                        .background(Brush.linearGradient(colors = gradientColors))
                )
            }

            WallpaperStyle.CUSTOM_PHOTO -> {
                val bmp = customBitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .then(blurModifier)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(blurModifier)
                            .background(Brush.linearGradient(wallpaperGradientColors(WallpaperStyle.AURORA_MINT, isDark)))
                    )
                }
            }
        }

        // Animated floating aurora orbs when enabled
        if (animatedWallpaper &&
            animationStyle != AnimationStyle.NONE &&
            wallpaperStyle != WallpaperStyle.NONE
        ) {
            val transition = rememberInfiniteTransition(label = "wallpaper_aurora")
            val phase by transition.animateFloat(
                initialValue = 0f,
                targetValue = (2.0 * PI).toFloat(),
                animationSpec = infiniteRepeatable(
                    animation = tween(
                        durationMillis = if (animationStyle == AnimationStyle.SPRING) 11000 else 16000,
                        easing = LinearEasing
                    ),
                    repeatMode = RepeatMode.Restart
                ),
                label = "aurora_phase"
            )

            val primaryOrb = MaterialTheme.colorScheme.primary
            val secondaryOrb = MaterialTheme.colorScheme.secondary
            val tertiaryOrb = MaterialTheme.colorScheme.tertiary
            val orb1Colors = remember(primaryOrb) { listOf(primaryOrb.copy(alpha = 0.28f), Color.Transparent) }
            val orb2Colors = remember(secondaryOrb) { listOf(secondaryOrb.copy(alpha = 0.22f), Color.Transparent) }
            val orb3Colors = remember(tertiaryOrb) { listOf(tertiaryOrb.copy(alpha = 0.20f), Color.Transparent) }

            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                fun draw3DDepthOrb(center: Offset, radius: Float, coreColor: Color) {
                    // Ambient outer glow
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(coreColor.copy(alpha = 0.28f), Color.Transparent),
                            center = center,
                            radius = radius * 1.45f
                        ),
                        radius = radius * 1.45f,
                        center = center
                    )
                    // 3D sphere shading (top-left lit -> core -> deep bottom-right shadow)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (isDark) 0.20f else 0.34f),
                                coreColor.copy(alpha = if (isDark) 0.26f else 0.20f),
                                Color.Black.copy(alpha = if (isDark) 0.24f else 0.08f),
                                Color.Transparent
                            ),
                            center = Offset(center.x - radius * 0.22f, center.y - radius * 0.24f),
                            radius = radius
                        ),
                        radius = radius * 0.72f,
                        center = center
                    )
                }

                val orb1Center = Offset(
                    x = w * (0.28f + 0.16f * cos(phase)),
                    y = h * (0.22f + 0.10f * sin(phase))
                )
                draw3DDepthOrb(orb1Center, w * 0.42f, primaryOrb)

                val orb2Center = Offset(
                    x = w * (0.76f + 0.14f * sin(phase * 1.1f)),
                    y = h * (0.48f + 0.14f * cos(phase * 0.9f))
                )
                draw3DDepthOrb(orb2Center, w * 0.38f, secondaryOrb)

                val orb3Center = Offset(
                    x = w * (0.45f + 0.18f * cos(phase + 2.1f)),
                    y = h * (0.82f + 0.08f * sin(phase + 1.3f))
                )
                draw3DDepthOrb(orb3Center, w * 0.34f, tertiaryOrb)

                // Soft radial depth vignette
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.Black.copy(alpha = if (isDark) 0.28f else 0.10f)
                        ),
                        center = Offset(w * 0.5f, h * 0.42f),
                        radius = maxOf(w, h) * 0.85f
                    )
                )
            }
        }

        // Dim scrim for readability
        if (wallpaperStyle != WallpaperStyle.NONE && wallpaperDim > 0.01f) {
            val scrimBase = if (isDark) Color.Black else MaterialTheme.colorScheme.background
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(scrimBase.copy(alpha = wallpaperDim))
            )
        }
    }
}

private fun wallpaperGradientColors(style: WallpaperStyle, isDark: Boolean): List<Color> {
    return when (style) {
        WallpaperStyle.AURORA_MINT -> if (isDark) {
            listOf(Color(0xFF041C24), Color(0xFF064E3B), Color(0xFF0F172A))
        } else {
            listOf(Color(0xFFCCFBF1), Color(0xFFE0F2FE), Color(0xFFF0FDF4))
        }
        WallpaperStyle.SUNSET_EMBER -> if (isDark) {
            listOf(Color(0xFF2E1025), Color(0xFF7C2D12), Color(0xFF1E1B4B))
        } else {
            listOf(Color(0xFFFFEDD5), Color(0xFFFCE7F3), Color(0xFFFEF3C7))
        }
        WallpaperStyle.MIDNIGHT_NEBULA -> if (isDark) {
            listOf(Color(0xFF090B1A), Color(0xFF312E81), Color(0xFF4C1D95))
        } else {
            listOf(Color(0xFFE0E7FF), Color(0xFFF3E8FF), Color(0xFFDBEAFE))
        }
        else -> if (isDark) {
            listOf(Color(0xFF0B0F17), Color(0xFF111827))
        } else {
            listOf(Color(0xFFF4F7FB), Color(0xFFE2E8F0))
        }
    }
}

private fun loadSampledBitmap(path: String, maxDim: Int): ImageBitmap? {
    val file = File(path)
    if (!file.exists()) return null
    return runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val longest = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
        var sample = 1
        while (longest / sample > maxDim) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeFile(file.absolutePath, opts)?.asImageBitmap()
    }.getOrNull()
}
