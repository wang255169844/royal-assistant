package com.royalassistant.core

import com.royalassistant.core.config.ColorAnchor
import com.royalassistant.core.config.ColorCheckSpec
import com.royalassistant.core.config.NormRect
import com.royalassistant.core.config.TemplateSpec
import com.royalassistant.core.vision.CoordinateScaler
import com.royalassistant.core.vision.DefaultColorMatcher
import com.royalassistant.core.vision.RgbaFrame
import com.royalassistant.core.vision.SadTemplateMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoordinateScalerAndColorTest {
    @Test
    fun `normalized coordinates scale proportionally`() {
        val pt = CoordinateScaler.toPixel(0.5f, 0.25f, 1080, 2400)
        assertEquals(539, pt.x)
        assertEquals(599, pt.y)
    }

    @Test
    fun `color matcher checks RGB tolerance across anchors`() {
        val pixels = IntArray(100 * 100) { 0xFF102030.toInt() }
        val frame = RgbaFrame(100, 100, pixels)
        val matcher = DefaultColorMatcher()

        val passSpec = ColorCheckSpec(
            key = "test",
            anchors = listOf(ColorAnchor(0.5f, 0.5f, "#142434", tolerance = 10))
        )
        assertTrue(matcher.check(frame, passSpec).found)

        val failSpec = ColorCheckSpec(
            key = "test_fail",
            anchors = listOf(ColorAnchor(0.5f, 0.5f, "#FFFFFF", tolerance = 10))
        )
        assertFalse(matcher.check(frame, failSpec).found)
    }

    @Test
    fun `sad template matcher locates embedded patch`() {
        val frameW = 40
        val frameH = 40
        val framePixels = IntArray(frameW * frameH) { 0xFF000000.toInt() }
        val tplW = 6
        val tplH = 6
        val tplPixels = IntArray(tplW * tplH) { 0xFF33AA55.toInt() }

        for (y in 0 until tplH) {
            for (x in 0 until tplW) {
                framePixels[(12 + y) * frameW + (18 + x)] = tplPixels[y * tplW + x]
            }
        }

        val frame = RgbaFrame(frameW, frameH, framePixels)
        val tpl = RgbaFrame(tplW, tplH, tplPixels)
        val matcher = SadTemplateMatcher(sampleStep = 1)
        val res = matcher.match(
            frame,
            tpl,
            TemplateSpec(key = "patch", assetPath = "none.png", searchRegion = NormRect(0f, 0f, 1f, 1f), threshold = 0.95f)
        )

        assertTrue(res.found)
        assertEquals(21, res.center?.x)
        assertEquals(15, res.center?.y)
    }
}
