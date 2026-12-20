package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.prefs.BrowserIconEffect
import com.example.ui.theme.LocalBrowserColors
import com.example.ui.theme.threeDSphere
import com.example.ui.theme.threeDSurface
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

val LocalIconEffectPhase = compositionLocalOf { 0f }

@Composable
fun rememberSharedIconEffectPhase(effect: BrowserIconEffect): Float {
    if (effect == BrowserIconEffect.NORMAL) return 0f
    val transition = rememberInfiniteTransition(label = "browser_icon_effect_clock")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "browser_icon_effect_phase"
    )
    return phase
}

@Composable
fun BrowserIconEffectWrapper(
    effect: BrowserIconEffect,
    modifier: Modifier = Modifier,
    seed: Int = 0,
    phaseOverride: Float? = null,
    cornerRadiusDp: Dp? = null,
    content: @Composable BoxScope.() -> Unit
) {
    if (effect == BrowserIconEffect.NORMAL) {
        Box(modifier = modifier, contentAlignment = Alignment.Center, content = content)
        return
    }
    val phase = phaseOverride ?: LocalIconEffectPhase.current
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.matchParentSize()) {
            drawIconBackdropEffect(
                effect = effect,
                phase = phase,
                seed = seed,
                cornerRadiusPx = cornerRadiusDp?.toPx()
            )
        }
        content()
        Canvas(modifier = Modifier.matchParentSize()) {
            drawIconForegroundEffect(
                effect = effect,
                phase = phase,
                seed = seed,
                cornerRadiusPx = cornerRadiusDp?.toPx()
            )
        }
    }
}

@Composable
fun AABrowseBrandMark(
    effect: BrowserIconEffect,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    phaseOverride: Float? = null,
    seed: Int = 7
) {
    BrowserIconEffectWrapper(
        effect = effect,
        seed = seed,
        phaseOverride = phaseOverride,
        modifier = modifier.size(size)
    ) {
        val coreColor = when (effect) {
            BrowserIconEffect.NORMAL -> Color(0xFF1E293B)
            BrowserIconEffect.FIRE -> Color(0xFF9A3412)
            BrowserIconEffect.RAIN -> Color(0xFF0369A1)
            BrowserIconEffect.SNOW -> Color(0xFF1E3A5F)
            BrowserIconEffect.LIGHTNING -> Color(0xFF312E81)
            BrowserIconEffect.SPARKLE -> Color(0xFF581C87)
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .threeDSphere(baseColor = coreColor, isDark = true, shadowOffsetFactor = 0.14f)
                .clip(CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_aa_shield_emblem),
                contentDescription = "AA browse app icon",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding((size.value * 0.08f).dp)
            )
        }
    }
}

@Composable
fun BrowserIconEffectPickerRow(
    currentEffect: BrowserIconEffect,
    onSelect: (BrowserIconEffect) -> Unit,
    modifier: Modifier = Modifier
) {
    // Dedicated live preview clock so every option card animates smoothly in Settings / Theme Studio
    val previewTransition = rememberInfiniteTransition(label = "icon_effect_preview_clock")
    val previewPhase by previewTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "icon_effect_preview_phase"
    )

    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(vertical = 2.dp)
    ) {
        items(BrowserIconEffect.entries) { effect ->
            val selected = currentEffect == effect
            val cardColor = if (selected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.88f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
            }
            Surface(
                onClick = { onSelect(effect) },
                shape = RoundedCornerShape(14.dp),
                color = Color.Transparent,
                modifier = Modifier
                    .width(106.dp)
                    .minimumInteractiveComponentSize()
                    .threeDSurface(
                        cornerRadius = 14.dp,
                        baseColor = cardColor,
                        isPressedOrSelected = selected,
                        extrudeDp = if (selected) 4.dp else 2.5.dp
                    )
                    .testTag("icon_effect_option_${effect.name.lowercase()}")
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(contentAlignment = Alignment.TopEnd) {
                        AABrowseBrandMark(
                            effect = effect,
                            size = 40.dp,
                            phaseOverride = if (effect == BrowserIconEffect.NORMAL) 0f else previewPhase,
                            seed = effect.ordinal + 3
                        )
                        if (selected) {
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(11.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = effect.label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserIconEffectSelectorSheet(
    currentEffect: BrowserIconEffect,
    onSelect: (BrowserIconEffect) -> Unit,
    onDismiss: () -> Unit
) {
    val previewTransition = rememberInfiniteTransition(label = "sheet_icon_effect_clock")
    val previewPhase by previewTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sheet_icon_effect_phase"
    )

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column {
                    Text(
                        text = "App Icon & Animation",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Switch your home screen app icon style and live in-app icon animation",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(2.dp))

            BrowserIconEffect.entries.forEach { effect ->
                val selected = currentEffect == effect
                val itemColor = if (selected) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.88f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.62f)
                }
                Surface(
                    onClick = {
                        onSelect(effect)
                        onDismiss()
                    },
                    shape = RoundedCornerShape(16.dp),
                    color = Color.Transparent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .threeDSurface(
                            cornerRadius = 16.dp,
                            baseColor = itemColor,
                            isPressedOrSelected = selected,
                            extrudeDp = if (selected) 4.dp else 2.5.dp
                        )
                        .testTag("sheet_icon_effect_${effect.name.lowercase()}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        AABrowseBrandMark(
                            effect = effect,
                            size = 42.dp,
                            phaseOverride = if (effect == BrowserIconEffect.NORMAL) 0f else previewPhase,
                            seed = effect.ordinal + 5
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = effect.label,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = effect.subtitle,
                                style = MaterialTheme.typography.bodySmall,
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
    }
}

private fun DrawScope.drawIconBackdropEffect(
    effect: BrowserIconEffect,
    phase: Float,
    seed: Int,
    cornerRadiusPx: Float?
) {
    val w = size.width
    val h = size.height
    val cx = w * 0.5f
    val cy = h * 0.5f
    val minDim = minOf(w, h)
    val twoPi = (2.0 * PI).toFloat()
    val sOffset = ((seed * 37) % 100) / 100f

    when (effect) {
        BrowserIconEffect.NORMAL -> Unit

        BrowserIconEffect.FIRE -> {
            val pulse = 0.85f + 0.15f * sin(twoPi * (phase * 2f + sOffset))
            val glowRadius = minDim * 0.72f * pulse
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xBBFF6D00),
                        Color(0x66FF3D00),
                        Color.Transparent
                    ),
                    center = Offset(cx, cy - minDim * 0.05f),
                    radius = glowRadius
                ),
                radius = glowRadius,
                center = Offset(cx, cy - minDim * 0.05f)
            )
            // Flickering flame tongues rising around the upper rim
            for (i in 0 until 4) {
                val baseAngle = -PI.toFloat() * 0.82f + i * (PI.toFloat() * 0.22f)
                val sway = sin(twoPi * (phase * 2f + sOffset + i * 0.27f)) * (minDim * 0.08f)
                val flameHeight = minDim * (0.34f + 0.11f * sin(twoPi * (phase * 3f + i * 0.33f + sOffset)))
                val baseX = cx + cos(baseAngle) * (minDim * 0.36f)
                val baseY = cy + sin(baseAngle) * (minDim * 0.24f)
                val tipX = baseX + sway
                val tipY = baseY - flameHeight
                val halfBase = minDim * 0.16f

                val path = Path().apply {
                    moveTo(baseX - halfBase, baseY + minDim * 0.06f)
                    quadraticTo(baseX - halfBase * 0.55f, baseY - flameHeight * 0.55f, tipX, tipY)
                    quadraticTo(baseX + halfBase * 0.55f, baseY - flameHeight * 0.55f, baseX + halfBase, baseY + minDim * 0.06f)
                    close()
                }
                drawPath(
                    path = path,
                    brush = Brush.verticalGradient(
                        colors = listOf(Color(0xFFFFEA00), Color(0xFFFF6D00), Color(0xCCDD2C00)),
                        startY = tipY,
                        endY = baseY + minDim * 0.06f
                    )
                )
            }
        }

        BrowserIconEffect.RAIN -> {
            val haloRadius = minDim * 0.66f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x550EA5E9), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = haloRadius
                ),
                radius = haloRadius,
                center = Offset(cx, cy)
            )
            // Expanding water ripple near bottom of icon
            val rippleProgress = (phase * 2f + sOffset) % 1f
            val rippleRadius = minDim * (0.34f + 0.26f * rippleProgress)
            drawCircle(
                color = Color(0xFF38BDF8).copy(alpha = (1f - rippleProgress) * 0.65f),
                radius = rippleRadius,
                center = Offset(cx, cy),
                style = Stroke(width = (minDim * 0.045f).coerceAtLeast(1.4f))
            )
        }

        BrowserIconEffect.SNOW -> {
            val haloRadius = minDim * 0.68f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x55BAE6FD), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = haloRadius
                ),
                radius = haloRadius,
                center = Offset(cx, cy)
            )
        }

        BrowserIconEffect.LIGHTNING -> {
            val flashWave = sin(twoPi * (phase * 3f + sOffset))
            val intensity = if (flashWave > 0.3f) ((flashWave - 0.3f) / 0.7f) else 0.15f
            val haloRadius = minDim * (0.62f + 0.12f * intensity)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF60A5FA).copy(alpha = 0.55f * intensity + 0.12f),
                        Color(0xFFA855F7).copy(alpha = 0.35f * intensity),
                        Color.Transparent
                    ),
                    center = Offset(cx, cy),
                    radius = haloRadius
                ),
                radius = haloRadius,
                center = Offset(cx, cy)
            )
        }

        BrowserIconEffect.SPARKLE -> {
            val haloRadius = minDim * 0.68f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0x44FBBF24),
                        Color(0x33A855F7),
                        Color.Transparent
                    ),
                    center = Offset(cx, cy),
                    radius = haloRadius
                ),
                radius = haloRadius,
                center = Offset(cx, cy)
            )
        }
    }

    // Subtle animated perimeter ring accent
    val borderColor = when (effect) {
        BrowserIconEffect.NORMAL -> Color.Transparent
        BrowserIconEffect.FIRE -> Color(0xFFFF9100).copy(alpha = 0.72f + 0.22f * sin(twoPi * (phase * 2f + sOffset)))
        BrowserIconEffect.RAIN -> Color(0xFF38BDF8).copy(alpha = 0.70f)
        BrowserIconEffect.SNOW -> Color(0xFFE0F2FE).copy(alpha = 0.80f)
        BrowserIconEffect.LIGHTNING -> Color(0xFF93C5FD).copy(alpha = 0.75f)
        BrowserIconEffect.SPARKLE -> Color(0xFFFDE68A).copy(alpha = 0.75f)
    }
    if (borderColor != Color.Transparent) {
        val strokeW = (minDim * 0.055f).coerceIn(1.5f, 3.5f)
        if (cornerRadiusPx != null) {
            drawRoundRect(
                color = borderColor,
                cornerRadius = CornerRadius(cornerRadiusPx, cornerRadiusPx),
                style = Stroke(width = strokeW)
            )
        } else {
            drawCircle(
                color = borderColor,
                radius = minDim * 0.5f,
                center = Offset(cx, cy),
                style = Stroke(width = strokeW)
            )
        }
    }
}

private fun DrawScope.drawIconForegroundEffect(
    effect: BrowserIconEffect,
    phase: Float,
    seed: Int,
    @Suppress("UNUSED_PARAMETER") cornerRadiusPx: Float?
) {
    val w = size.width
    val h = size.height
    val minDim = minOf(w, h)
    val twoPi = (2.0 * PI).toFloat()
    val sOffset = ((seed * 37) % 100) / 100f

    when (effect) {
        BrowserIconEffect.NORMAL -> Unit

        BrowserIconEffect.FIRE -> {
            // Rising glowing embers floating up from the bottom & sides
            for (i in 0 until 5) {
                val t = (phase * 2f + sOffset + i * 0.21f) % 1f
                val laneX = w * (0.20f + 0.15f * i) + sin(twoPi * (t + i * 0.3f)) * (w * 0.07f)
                val y = h * (0.95f - t * 1.15f)
                val alpha = ((1f - t) * 0.95f).coerceIn(0f, 1f) * (if (t < 0.12f) t / 0.12f else 1f)
                val r = (minDim * (0.055f - 0.025f * t)).coerceAtLeast(1.2f)
                drawCircle(
                    color = if (i % 2 == 0) Color(0xFFFFEA00).copy(alpha = alpha) else Color(0xFFFF6D00).copy(alpha = alpha),
                    radius = r,
                    center = Offset(laneX, y)
                )
            }
        }

        BrowserIconEffect.RAIN -> {
            // Slanted falling rain streaks over & around the icon
            val strokeW = (minDim * 0.042f).coerceIn(1.2f, 2.6f)
            for (i in 0 until 6) {
                val t = (phase * 2f + sOffset + i * 0.17f) % 1f
                val startX = w * (0.14f + 0.145f * i) - t * (w * 0.16f)
                val startY = -h * 0.12f + t * (h * 1.16f)
                val dx = -minDim * 0.09f
                val dy = minDim * 0.24f
                val alpha = (sin(t * PI.toFloat()) * 0.92f).coerceIn(0f, 0.95f)
                drawLine(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color(0xFF7DD3FC).copy(alpha = alpha),
                            Color.White.copy(alpha = alpha)
                        ),
                        start = Offset(startX, startY),
                        end = Offset(startX + dx, startY + dy)
                    ),
                    start = Offset(startX, startY),
                    end = Offset(startX + dx, startY + dy),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round
                )
            }
        }

        BrowserIconEffect.SNOW -> {
            for (i in 0 until 6) {
                val t = (phase + sOffset + i * 0.165f) % 1f
                val sway = sin(twoPi * (t * 2f + i * 0.25f)) * (w * 0.08f)
                val cx = w * (0.14f + 0.145f * i) + sway
                val cy = -h * 0.08f + t * (h * 1.15f)
                val alpha = (sin(t * PI.toFloat()) * 0.95f).coerceIn(0f, 1f)
                val r = (minDim * 0.055f).coerceAtLeast(1.4f)
                drawCircle(
                    color = Color.White.copy(alpha = alpha),
                    radius = r,
                    center = Offset(cx, cy)
                )
                drawCircle(
                    color = Color(0xFFBAE6FD).copy(alpha = alpha * 0.7f),
                    radius = r * 1.55f,
                    center = Offset(cx, cy)
                )
            }
        }

        BrowserIconEffect.LIGHTNING -> {
            val cycle = (phase * 3f + sOffset) % 1f
            val boltAlpha = when {
                cycle in 0.05f..0.24f -> 0.95f
                cycle in 0.45f..0.60f -> 0.85f
                else -> 0.22f
            }
            val boltPath = Path().apply {
                if (cycle < 0.5f) {
                    moveTo(w * 0.68f, h * 0.02f)
                    lineTo(w * 0.44f, h * 0.44f)
                    lineTo(w * 0.62f, h * 0.48f)
                    lineTo(w * 0.34f, h * 0.96f)
                } else {
                    moveTo(w * 0.32f, h * 0.04f)
                    lineTo(w * 0.56f, h * 0.42f)
                    lineTo(w * 0.38f, h * 0.48f)
                    lineTo(w * 0.66f, h * 0.95f)
                }
            }
            drawPath(
                path = boltPath,
                color = Color(0xFF38BDF8).copy(alpha = boltAlpha * 0.55f),
                style = Stroke(
                    width = (minDim * 0.13f).coerceAtLeast(2.8f),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
            drawPath(
                path = boltPath,
                color = Color.White.copy(alpha = boltAlpha),
                style = Stroke(
                    width = (minDim * 0.055f).coerceAtLeast(1.4f),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }

        BrowserIconEffect.SPARKLE -> {
            for (i in 0 until 4) {
                val t = (phase * 2f + sOffset + i * 0.25f) % 1f
                val twinkle = sin(t * PI.toFloat()).coerceIn(0f, 1f)
                val angle = twoPi * (i / 4f + phase * 0.25f)
                val dist = minDim * 0.42f
                val sx = w * 0.5f + cos(angle) * dist
                val sy = h * 0.5f + sin(angle) * dist
                val starR = minDim * 0.14f * twinkle
                if (starR > 0.8f) {
                    val starPath = Path().apply {
                        moveTo(sx, sy - starR)
                        quadraticTo(sx, sy, sx + starR, sy)
                        quadraticTo(sx, sy, sx, sy + starR)
                        quadraticTo(sx, sy, sx - starR, sy)
                        quadraticTo(sx, sy, sx, sy - starR)
                        close()
                    }
                    drawPath(
                        path = starPath,
                        color = if (i % 2 == 0) {
                            Color(0xFFFEF08A).copy(alpha = twinkle)
                        } else {
                            Color(0xFFE9D5FF).copy(alpha = twinkle)
                        }
                    )
                }
            }
        }
    }
}
