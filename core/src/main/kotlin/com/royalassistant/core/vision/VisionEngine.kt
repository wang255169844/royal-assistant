package com.royalassistant.core.vision

import com.royalassistant.core.config.ColorCheckSpec
import com.royalassistant.core.config.OcrRegionSpec
import com.royalassistant.core.config.ScreenProfile
import com.royalassistant.core.config.TemplateSpec
import kotlinx.coroutines.delay
import kotlin.math.abs

interface ScreenCapturer {
    suspend fun capture(): RgbaFrame?
}

interface TemplateProvider {
    suspend fun loadTemplate(assetPath: String): RgbaFrame?
}

interface TemplateMatcher {
    fun match(frame: RgbaFrame, template: RgbaFrame, spec: TemplateSpec): MatchResult
}

interface ColorMatcher {
    fun check(frame: RgbaFrame, spec: ColorCheckSpec): MatchResult
}

interface OcrRecognizer {
    suspend fun recognize(frame: RgbaFrame, spec: OcrRegionSpec): OcrResult
}

/**
 * Pure-Kotlin multi-point RGB color checker with per-channel tolerance.
 */
class DefaultColorMatcher : ColorMatcher {
    override fun check(frame: RgbaFrame, spec: ColorCheckSpec): MatchResult {
        if (spec.anchors.isEmpty()) return MatchResult(found = false, confidence = 0f)
        var matched = 0
        var tapPoint: PointPx? = null

        spec.anchors.forEachIndexed { index, anchor ->
            val pt = CoordinateScaler.toPixel(anchor.x, anchor.y, frame.width, frame.height)
            if (index == spec.tapAnchorIndex) {
                tapPoint = pt
            }
            val actual = frame.pixelAt(pt.x, pt.y)
            val expected = parseHexRgb(anchor.expectedHexRgb)
            if (colorWithinTolerance(actual, expected, anchor.tolerance)) {
                matched++
            }
        }
        val confidence = matched.toFloat() / spec.anchors.size
        return MatchResult(
            found = matched == spec.anchors.size,
            confidence = confidence,
            center = if (matched == spec.anchors.size) tapPoint else null
        )
    }

    private fun parseHexRgb(hex: String): Int {
        val clean = hex.removePrefix("#")
        return clean.toInt(16) and 0xFFFFFF
    }

    private fun colorWithinTolerance(argb: Int, expectedRgb: Int, tolerance: Int): Boolean {
        val dr = abs(((argb shr 16) and 0xFF) - ((expectedRgb shr 16) and 0xFF))
        val dg = abs(((argb shr 8) and 0xFF) - ((expectedRgb shr 8) and 0xFF))
        val db = abs((argb and 0xFF) - (expectedRgb and 0xFF))
        return dr <= tolerance && dg <= tolerance && db <= tolerance
    }
}

/**
 * Pure-Kotlin baseline Sum-of-Absolute-Differences (SAD) template matcher with coarse step stride.
 * Can be swapped for OpenCV matchTemplate on Android without touching scheduler code.
 */
class SadTemplateMatcher(
    private val sampleStep: Int = 2
) : TemplateMatcher {
    override fun match(frame: RgbaFrame, template: RgbaFrame, spec: TemplateSpec): MatchResult {
        val roi = CoordinateScaler.toPixelRect(spec.searchRegion, frame.width, frame.height)
        if (template.width > roi.width || template.height > roi.height) {
            return MatchResult(found = false, confidence = 0f)
        }

        val maxX = roi.right - template.width
        val maxY = roi.bottom - template.height
        val stride = sampleStep.coerceAtLeast(1)

        var bestScore = -1f
        var bestX = 0
        var bestY = 0

        for (y in roi.top..maxY step stride) {
            for (x in roi.left..maxX step stride) {
                val score = computeSimilarity(frame, template, x, y, stride)
                if (score > bestScore) {
                    bestScore = score
                    bestX = x
                    bestY = y
                }
            }
        }

        val found = bestScore >= spec.threshold
        val center = if (found) {
            PointPx(
                x = (bestX + template.width / 2 + spec.tapOffsetX).coerceIn(0, frame.width - 1),
                y = (bestY + template.height / 2 + spec.tapOffsetY).coerceIn(0, frame.height - 1)
            )
        } else null

        return MatchResult(found = found, confidence = bestScore.coerceAtLeast(0f), center = center)
    }

    private fun computeSimilarity(
        frame: RgbaFrame,
        template: RgbaFrame,
        offsetX: Int,
        offsetY: Int,
        stride: Int
    ): Float {
        var totalDiff = 0L
        var samples = 0L
        for (ty in 0 until template.height step stride) {
            val fyOffset = (offsetY + ty) * frame.width
            val tyOffset = ty * template.width
            for (tx in 0 until template.width step stride) {
                val fp = frame.pixels[fyOffset + offsetX + tx]
                val tp = template.pixels[tyOffset + tx]
                totalDiff += abs(((fp shr 16) and 0xFF) - ((tp shr 16) and 0xFF))
                totalDiff += abs(((fp shr 8) and 0xFF) - ((tp shr 8) and 0xFF))
                totalDiff += abs((fp and 0xFF) - (tp and 0xFF))
                samples++
            }
        }
        if (samples == 0L) return 0f
        val maxPossibleDiff = samples * 3L * 255L
        return 1f - (totalDiff.toFloat() / maxPossibleDiff.toFloat())
    }
}

/**
 * Unified facade replacing legacy scattered `找图`/`多点比色`/`找字` script helpers.
 */
class VisionFacade(
    private val capturer: ScreenCapturer,
    private val templateProvider: TemplateProvider,
    private val templateMatcher: TemplateMatcher = SadTemplateMatcher(),
    private val colorMatcher: ColorMatcher = DefaultColorMatcher(),
    private val ocrRecognizer: OcrRecognizer
) {
    suspend fun captureFrame(): RgbaFrame? = capturer.capture()

    suspend fun findTemplate(
        frame: RgbaFrame,
        profile: ScreenProfile,
        templateKey: String
    ): MatchResult {
        val spec = profile.templates[templateKey] ?: return MatchResult(false, 0f)
        val tpl = templateProvider.loadTemplate(spec.assetPath) ?: return MatchResult(false, 0f)
        return templateMatcher.match(frame, tpl, spec)
    }

    fun checkColor(
        frame: RgbaFrame,
        profile: ScreenProfile,
        colorKey: String
    ): MatchResult {
        val spec = profile.colorChecks[colorKey] ?: return MatchResult(false, 0f)
        return colorMatcher.check(frame, spec)
    }

    suspend fun readText(
        frame: RgbaFrame,
        profile: ScreenProfile,
        ocrKey: String
    ): OcrResult {
        val spec = profile.ocrRegions[ocrKey] ?: return OcrResult("")
        return ocrRecognizer.recognize(frame, spec)
    }

    suspend fun waitForTemplate(
        profile: ScreenProfile,
        templateKey: String,
        timeoutMs: Long = 5_000L,
        pollIntervalMs: Long = 350L
    ): MatchResult {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() <= deadline) {
            val frame = captureFrame()
            if (frame != null) {
                val res = findTemplate(frame, profile, templateKey)
                if (res.found) return res
            }
            delay(pollIntervalMs)
        }
        return MatchResult(false, 0f)
    }
}
