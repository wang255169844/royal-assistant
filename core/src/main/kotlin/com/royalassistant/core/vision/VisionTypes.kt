package com.royalassistant.core.vision

import com.royalassistant.core.config.NormPoint
import com.royalassistant.core.config.NormRect

data class PointPx(val x: Int, val y: Int)

data class RectPx(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

/**
 * Pure-Kotlin RGBA pixel frame (0xAARRGGBB packed Int per pixel) decoupled from Android Bitmap.
 */
class RgbaFrame(
    val width: Int,
    val height: Int,
    val pixels: IntArray
) {
    init {
        require(width > 0 && height > 0) { "Frame dimensions must be positive" }
        require(pixels.size == width * height) {
            "Expected ${width * height} pixels, got ${pixels.size}"
        }
    }

    fun pixelAt(x: Int, y: Int): Int {
        require(x in 0 until width && y in 0 until height) {
            "Coordinates ($x, $y) out of bounds (${width}x$height)"
        }
        return pixels[y * width + x]
    }
}

data class MatchResult(
    val found: Boolean,
    val confidence: Float,
    val center: PointPx? = null
)

data class OcrBlock(
    val text: String,
    val bounds: RectPx? = null
)

data class OcrResult(
    val fullText: String,
    val blocks: List<OcrBlock> = emptyList()
)

/**
 * Converts normalized [0f..1f] coordinates/regions into device pixel coordinates.
 */
object CoordinateScaler {
    fun toPixel(point: NormPoint, screenWidth: Int, screenHeight: Int): PointPx {
        val px = (point.x.coerceIn(0f, 1f) * (screenWidth - 1)).toInt()
        val py = (point.y.coerceIn(0f, 1f) * (screenHeight - 1)).toInt()
        return PointPx(px, py)
    }

    fun toPixel(xNorm: Float, yNorm: Float, screenWidth: Int, screenHeight: Int): PointPx {
        val px = (xNorm.coerceIn(0f, 1f) * (screenWidth - 1)).toInt()
        val py = (yNorm.coerceIn(0f, 1f) * (screenHeight - 1)).toInt()
        return PointPx(px, py)
    }

    fun toPixelRect(rect: NormRect, screenWidth: Int, screenHeight: Int): RectPx {
        val left = (rect.left.coerceIn(0f, 1f) * screenWidth).toInt().coerceIn(0, screenWidth - 1)
        val top = (rect.top.coerceIn(0f, 1f) * screenHeight).toInt().coerceIn(0, screenHeight - 1)
        val right = (rect.right.coerceIn(0f, 1f) * screenWidth).toInt().coerceIn(left + 1, screenWidth)
        val bottom = (rect.bottom.coerceIn(0f, 1f) * screenHeight).toInt().coerceIn(top + 1, screenHeight)
        return RectPx(left, top, right, bottom)
    }
}
