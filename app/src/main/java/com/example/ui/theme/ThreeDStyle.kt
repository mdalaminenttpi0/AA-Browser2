package com.example.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Applies a tactile 3D extruded slab look (ambient drop shadow, extruded bottom edge,
 * overhead key-light shading, and top-left specular bevel rim) to any card or panel
 * across all light, dark, OLED, and custom accent themes.
 */
@Composable
fun Modifier.threeDSurface(
    cornerRadius: Dp = 16.dp,
    baseColor: Color = androidx.compose.material3.MaterialTheme.colorScheme.surface,
    accentRim: Color = androidx.compose.material3.MaterialTheme.colorScheme.primary,
    isDark: Boolean = LocalBrowserColors.current.isDark,
    extrudeDp: Dp = 3.5.dp,
    shadowDp: Dp = 6.dp,
    isPressedOrSelected: Boolean = false
): Modifier = this
    .drawBehind {
        val radiusPx = cornerRadius.toPx()
        val cr = CornerRadius(radiusPx, radiusPx)
        val extrudePx = extrudeDp.toPx()
        val shadowPx = shadowDp.toPx()

        // 1. Soft 3D ambient + directional drop shadow
        val shadowLayers = 3
        for (i in shadowLayers downTo 1) {
            val fraction = i.toFloat() / shadowLayers
            val spread = shadowPx * fraction * 0.45f
            val dy = extrudePx + shadowPx * fraction * 0.75f
            drawRoundRect(
                color = Color.Black.copy(
                    alpha = (if (isDark) 0.24f else 0.08f) * (1.15f - fraction * 0.6f)
                ),
                topLeft = Offset(-spread * 0.35f, dy),
                size = Size(size.width + spread * 0.7f, size.height),
                cornerRadius = CornerRadius(radiusPx + spread * 0.35f, radiusPx + spread * 0.35f)
            )
        }

        // 2. Physical 3D bottom extrusion lip
        val lipColor = if (isDark) {
            lerp(baseColor.copy(alpha = 1f), Color.Black, 0.62f)
        } else {
            lerp(baseColor.copy(alpha = 1f), Color(0xFF64748B), 0.32f)
        }
        drawRoundRect(
            color = lipColor.copy(alpha = baseColor.alpha.coerceAtLeast(0.75f)),
            topLeft = Offset(0f, extrudePx),
            size = Size(size.width, size.height),
            cornerRadius = cr
        )

        // 3. Main 3D sculpted top face with overhead key-light gradient
        val topLit = if (isDark) {
            lerp(baseColor, Color.White, 0.08f)
        } else {
            lerp(baseColor, Color.White, 0.42f)
        }
        val bottomShaded = if (isDark) {
            lerp(baseColor, Color.Black, 0.16f)
        } else {
            lerp(baseColor, Color(0xFFCBD5E1), 0.14f)
        }
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(topLit, baseColor, bottomShaded),
                startY = 0f,
                endY = size.height
            ),
            topLeft = Offset.Zero,
            size = size,
            cornerRadius = cr
        )
    }
    .drawWithContent {
        drawContent()
        val radiusPx = cornerRadius.toPx()
        val cr = CornerRadius(radiusPx, radiusPx)
        val strokePx = if (isPressedOrSelected) 1.6.dp.toPx() else 1.1.dp.toPx()
        val topHighlight = if (isPressedOrSelected) {
            accentRim.copy(alpha = if (isDark) 0.72f else 0.65f)
        } else {
            Color.White.copy(alpha = if (isDark) 0.22f else 0.78f)
        }
        val bottomRim = if (isPressedOrSelected) {
            accentRim.copy(alpha = 0.28f)
        } else {
            Color.Black.copy(alpha = if (isDark) 0.45f else 0.14f)
        }
        // 4. Diagonal specular bevel highlight (top-left bright, bottom-right shaded)
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(topHighlight, Color.Transparent, bottomRim),
                start = Offset.Zero,
                end = Offset(size.width, size.height)
            ),
            topLeft = Offset(strokePx * 0.5f, strokePx * 0.5f),
            size = Size(
                (size.width - strokePx).coerceAtLeast(0f),
                (size.height - strokePx).coerceAtLeast(0f)
            ),
            cornerRadius = cr,
            style = Stroke(width = strokePx)
        )
    }

/**
 * Renders a glossy 3D spherical surface with directional radial lighting,
 * floating shadow beneath, and top-left specular highlight glint.
 */
fun Modifier.threeDSphere(
    baseColor: Color,
    isDark: Boolean = false,
    shadowOffsetFactor: Float = 0.12f
): Modifier = this
    .drawBehind {
        val radius = minOf(size.width, size.height) * 0.5f
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f

        // 1. Floating 3D drop shadow underneath the sphere
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.Black.copy(alpha = if (isDark) 0.48f else 0.26f),
                    Color.Transparent
                ),
                center = Offset(cx, cy + radius * shadowOffsetFactor * 1.4f),
                radius = radius * 1.15f
            ),
            radius = radius * 1.15f,
            center = Offset(cx, cy + radius * shadowOffsetFactor * 1.4f)
        )

        // 2. 3D spherical volume gradient (lit top-left -> core -> shaded bottom-right rim)
        val specTint = lerp(baseColor.copy(alpha = 1f), Color.White, 0.36f)
        val rimDark = lerp(baseColor.copy(alpha = 1f), Color.Black, 0.38f)
        val lightCenter = Offset(size.width * 0.32f, size.height * 0.26f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    specTint.copy(alpha = baseColor.alpha),
                    baseColor,
                    rimDark.copy(alpha = baseColor.alpha.coerceAtLeast(0.85f))
                ),
                center = lightCenter,
                radius = radius * 1.45f
            ),
            radius = radius,
            center = Offset(cx, cy)
        )
    }
    .drawWithContent {
        drawContent()
        val radius = minOf(size.width, size.height) * 0.5f
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f

        // 3. Soft glossy specular highlight sheen near top-left crown
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.42f),
                    Color.White.copy(alpha = 0.08f),
                    Color.Transparent
                ),
                center = Offset(size.width * 0.30f, size.height * 0.24f),
                radius = radius * 0.62f
            ),
            radius = radius * 0.62f,
            center = Offset(size.width * 0.30f, size.height * 0.24f)
        )

        // 4. Specular bevel rim around the sphere
        val rimStroke = (radius * 0.06f).coerceIn(1.dp.toPx(), 2.2.dp.toPx())
        drawCircle(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.62f),
                    Color.Transparent,
                    Color.Black.copy(alpha = 0.32f)
                ),
                start = Offset.Zero,
                end = Offset(size.width, size.height)
            ),
            radius = radius - rimStroke * 0.5f,
            center = Offset(cx, cy),
            style = Stroke(width = rimStroke)
        )
    }

/**
 * Adds subtle 3D specular edge lighting to top/bottom browser chrome toolbars.
 */
fun Modifier.threeDBarBevel(
    isDark: Boolean,
    highlightTop: Boolean = true
): Modifier = this.drawWithContent {
    drawContent()
    val strokePx = 1.dp.toPx()
    val highlightColor = Color.White.copy(alpha = if (isDark) 0.16f else 0.72f)
    val shadowColor = Color.Black.copy(alpha = if (isDark) 0.42f else 0.12f)
    if (highlightTop) {
        drawLine(
            color = highlightColor,
            start = Offset(0f, strokePx * 0.5f),
            end = Offset(size.width, strokePx * 0.5f),
            strokeWidth = strokePx
        )
        drawLine(
            color = shadowColor,
            start = Offset(0f, size.height - strokePx * 0.5f),
            end = Offset(size.width, size.height - strokePx * 0.5f),
            strokeWidth = strokePx
        )
    } else {
        drawLine(
            color = shadowColor,
            start = Offset(0f, strokePx * 0.5f),
            end = Offset(size.width, strokePx * 0.5f),
            strokeWidth = strokePx
        )
    }
}
