package com.example.browser

import kotlin.math.roundToInt

const val MIN_DOCUMENT_ZOOM = 0.75f
const val DEFAULT_DOCUMENT_ZOOM = 1.0f
const val DOUBLE_TAP_DOCUMENT_ZOOM = 2.5f
const val MAX_DOCUMENT_ZOOM = 6.0f

val DOCUMENT_ZOOM_PRESETS: List<Float> = listOf(1.0f, 1.5f, 2.5f, 4.0f, 5.0f, 6.0f)

data class ZoomTransformState(
    val scale: Float = DEFAULT_DOCUMENT_ZOOM,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f
)

data class PanOverflowResult(
    val state: ZoomTransformState,
    val overflowX: Float,
    val overflowY: Float
)

object DocumentZoomHelper {

    fun clampDocumentZoom(scale: Float): Float {
        if (scale.isNaN() || scale.isInfinite()) return DEFAULT_DOCUMENT_ZOOM
        return scale.coerceIn(MIN_DOCUMENT_ZOOM, MAX_DOCUMENT_ZOOM)
    }

    fun stepDocumentZoom(currentScale: Float, zoomIn: Boolean): Float {
        val current = clampDocumentZoom(currentScale)
        val step = when {
            zoomIn && current >= 2.0f -> 0.50f
            !zoomIn && current > 2.0f -> 0.50f
            else -> 0.25f
        }
        val raw = if (zoomIn) current + step else current - step
        val snapped = (raw * 20f).roundToInt() / 20f
        return clampDocumentZoom(snapped)
    }

    fun computeMaxPan(scale: Float, viewportSize: Float): Float {
        if (viewportSize <= 0f) return 0f
        return ((scale - 1f).coerceAtLeast(0f) * viewportSize) / 2f
    }

    fun clampPanOffset(
        offsetX: Float,
        offsetY: Float,
        scale: Float,
        viewportWidth: Float,
        viewportHeight: Float
    ): Pair<Float, Float> {
        val maxX = computeMaxPan(scale, viewportWidth)
        val maxY = computeMaxPan(scale, viewportHeight)
        return offsetX.coerceIn(-maxX, maxX) to offsetY.coerceIn(-maxY, maxY)
    }

    fun applyPinchZoomUpdate(
        current: ZoomTransformState,
        zoomChange: Float,
        panChangeX: Float,
        panChangeY: Float,
        centroidX: Float,
        centroidY: Float,
        viewportWidth: Float,
        viewportHeight: Float
    ): ZoomTransformState {
        val oldScale = clampDocumentZoom(current.scale)
        val safeZoom = if (zoomChange.isNaN() || zoomChange.isInfinite() || zoomChange <= 0f) 1f else zoomChange
        val newScale = clampDocumentZoom(oldScale * safeZoom)
        if (viewportWidth <= 0f || viewportHeight <= 0f || newScale <= 1.0f) {
            return ZoomTransformState(scale = newScale, offsetX = 0f, offsetY = 0f)
        }
        val relCentroidX = centroidX - viewportWidth / 2f
        val relCentroidY = centroidY - viewportHeight / 2f
        val ratio = newScale / oldScale
        val rawOffsetX = (relCentroidX + panChangeX) - (relCentroidX - current.offsetX) * ratio
        val rawOffsetY = (relCentroidY + panChangeY) - (relCentroidY - current.offsetY) * ratio
        val (clampedX, clampedY) = clampPanOffset(rawOffsetX, rawOffsetY, newScale, viewportWidth, viewportHeight)
        return ZoomTransformState(scale = newScale, offsetX = clampedX, offsetY = clampedY)
    }

    fun applyPanWithOverflow(
        current: ZoomTransformState,
        deltaX: Float,
        deltaY: Float,
        viewportWidth: Float,
        viewportHeight: Float
    ): PanOverflowResult {
        val maxX = computeMaxPan(current.scale, viewportWidth)
        val maxY = computeMaxPan(current.scale, viewportHeight)
        val desiredX = current.offsetX + deltaX
        val desiredY = current.offsetY + deltaY
        val clampedX = desiredX.coerceIn(-maxX, maxX)
        val clampedY = desiredY.coerceIn(-maxY, maxY)
        return PanOverflowResult(
            state = current.copy(offsetX = clampedX, offsetY = clampedY),
            overflowX = desiredX - clampedX,
            overflowY = desiredY - clampedY
        )
    }

    fun applyScaleTarget(
        current: ZoomTransformState,
        targetScale: Float,
        focusX: Float,
        focusY: Float,
        viewportWidth: Float,
        viewportHeight: Float
    ): ZoomTransformState {
        val safeTarget = clampDocumentZoom(targetScale)
        if (safeTarget <= 1.0f) {
            return ZoomTransformState(scale = safeTarget, offsetX = 0f, offsetY = 0f)
        }
        val oldScale = clampDocumentZoom(current.scale)
        return applyPinchZoomUpdate(
            current = current,
            zoomChange = safeTarget / oldScale,
            panChangeX = 0f,
            panChangeY = 0f,
            centroidX = focusX,
            centroidY = focusY,
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight
        )
    }

    fun computeDoubleTapTargetZoom(currentScale: Float): Float {
        return if (currentScale > 1.05f) DEFAULT_DOCUMENT_ZOOM else DOUBLE_TAP_DOCUMENT_ZOOM
    }
}
