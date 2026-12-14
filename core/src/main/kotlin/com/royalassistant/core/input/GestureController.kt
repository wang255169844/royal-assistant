package com.royalassistant.core.input

import com.royalassistant.core.config.NormPoint
import com.royalassistant.core.vision.CoordinateScaler
import com.royalassistant.core.vision.PointPx
import kotlin.random.Random

/**
 * Platform-neutral gesture and app-control interface.
 * On Android this is backed by official AccessibilityService.dispatchGesture (no root/inject).
 */
interface GestureController {
    suspend fun tap(x: Int, y: Int, durationMs: Long = 60L): Boolean
    suspend fun swipe(startX: Int, startY: Int, endX: Int, endY: Int, durationMs: Long = 280L): Boolean
    suspend fun pressBack(): Boolean
    suspend fun launchPackage(packageName: String): Boolean
}

/**
 * Adds human-like spatial jitter and duration variance when dispatching taps.
 */
suspend fun GestureController.tapRandomized(
    point: PointPx,
    jitterRadiusPx: Int = 8,
    minDurationMs: Long = 45L,
    maxDurationMs: Long = 110L,
    random: Random = Random.Default
): Boolean {
    val dx = if (jitterRadiusPx > 0) random.nextInt(-jitterRadiusPx, jitterRadiusPx + 1) else 0
    val dy = if (jitterRadiusPx > 0) random.nextInt(-jitterRadiusPx, jitterRadiusPx + 1) else 0
    val duration = random.nextLong(minDurationMs, maxDurationMs + 1)
    return tap((point.x + dx).coerceAtLeast(0), (point.y + dy).coerceAtLeast(0), duration)
}

suspend fun GestureController.tapNormalized(
    normPoint: NormPoint,
    screenWidth: Int,
    screenHeight: Int,
    random: Random = Random.Default
): Boolean {
    val px = CoordinateScaler.toPixel(normPoint, screenWidth, screenHeight)
    return tapRandomized(px, normPoint.jitterRadiusPx, random = random)
}
