package com.royalassistant.core

import com.royalassistant.core.config.AssistantConfig
import com.royalassistant.core.config.ColorAnchor
import com.royalassistant.core.config.ColorCheckSpec
import com.royalassistant.core.config.GuardConfig
import com.royalassistant.core.config.NormPoint
import com.royalassistant.core.config.OcrRegionSpec
import com.royalassistant.core.config.NormRect
import com.royalassistant.core.config.ProfileKeys
import com.royalassistant.core.config.RestScheduleConfig
import com.royalassistant.core.config.RestWindow
import com.royalassistant.core.config.ScreenProfile
import com.royalassistant.core.input.GestureController
import com.royalassistant.core.logging.LogBus
import com.royalassistant.core.scheduler.AssistantEngine
import com.royalassistant.core.scheduler.AssistantState
import com.royalassistant.core.vision.OcrRecognizer
import com.royalassistant.core.vision.OcrResult
import com.royalassistant.core.vision.RgbaFrame
import com.royalassistant.core.vision.ScreenCapturer
import com.royalassistant.core.vision.TemplateProvider
import com.royalassistant.core.vision.VisionFacade
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantEngineTest {
    private class FakeGesture : GestureController {
        val taps = mutableListOf<Pair<Int, Int>>()
        override suspend fun tap(x: Int, y: Int, durationMs: Long): Boolean {
            taps += x to y
            return true
        }
        override suspend fun swipe(startX: Int, startY: Int, endX: Int, endY: Int, durationMs: Long) = true
        override suspend fun pressBack() = true
        override suspend fun launchPackage(packageName: String) = true
    }

    private class FakeOcr(private val text: String = "") : OcrRecognizer {
        override suspend fun recognize(frame: RgbaFrame, spec: OcrRegionSpec) = OcrResult(text)
    }

    @Test
    fun `enters resting state during configured window`() = runTest {
        val gesture = FakeGesture()
        val vision = VisionFacade(
            capturer = object : ScreenCapturer { override suspend fun capture() = null },
            templateProvider = object : TemplateProvider { override suspend fun loadTemplate(assetPath: String) = null },
            ocrRecognizer = FakeOcr()
        )
        val engine = AssistantEngine(vision, gesture, LogBus(), clockProvider = { 12 to 15 })
        val cfg = AssistantConfig(
            restSchedule = RestScheduleConfig(
                enabled = true,
                windows = listOf(RestWindow(1, enabled = true, startHour = 12, startMinute = 0, endHour = 12, endMinute = 30))
            )
        )
        val profile = ScreenProfile("p", "p", 100, 100)
        assertTrue(engine.stepOnce(cfg, profile))
        val state = engine.snapshot.value.state as AssistantState.Resting
        assertEquals(15, state.remainingMinutes)
        assertTrue(gesture.taps.isEmpty())
    }

    @Test
    fun `recovers on OCR disconnect prompt and stops when pass maxed`() = runTest {
        val gesture = FakeGesture()
        val frame = RgbaFrame(100, 100, IntArray(100 * 100) { 0xFF000000.toInt() })
        val vision = VisionFacade(
            capturer = object : ScreenCapturer { override suspend fun capture() = frame },
            templateProvider = object : TemplateProvider { override suspend fun loadTemplate(assetPath: String) = null },
            ocrRecognizer = FakeOcr("连接中断，请重试")
        )
        val engine = AssistantEngine(vision, gesture, LogBus(), clockProvider = { 10 to 0 })
        val profile = ScreenProfile(
            id = "p",
            name = "p",
            referenceWidth = 100,
            referenceHeight = 100,
            points = mapOf(ProfileKeys.POINT_RECONNECT to NormPoint(0.5f, 0.5f, jitterRadiusPx = 0)),
            ocrRegions = mapOf(ProfileKeys.OCR_POPUP_TEXT to OcrRegionSpec(ProfileKeys.OCR_POPUP_TEXT, NormRect(0f, 0f, 1f, 1f)))
        )
        assertTrue(engine.stepOnce(AssistantConfig(), profile))
        assertEquals(AssistantState.HandlingDisconnect, engine.snapshot.value.state)
        assertEquals(1, gesture.taps.size)

        val maxVision = VisionFacade(
            capturer = object : ScreenCapturer { override suspend fun capture() = frame },
            templateProvider = object : TemplateProvider { override suspend fun loadTemplate(assetPath: String) = null },
            ocrRecognizer = FakeOcr("令牌已满")
        )
        val stopEngine = AssistantEngine(maxVision, gesture, LogBus(), clockProvider = { 10 to 0 })
        val shouldContinue = stopEngine.stepOnce(
            AssistantConfig(guard = GuardConfig(stopWhenPassMaxed = true, autoReconnectOnDisconnect = false)),
            profile
        )
        assertFalse(shouldContinue)
    }

    @Test
    fun `dispatches card deploy in battle state`() = runTest {
        val gesture = FakeGesture()
        val frame = RgbaFrame(100, 100, IntArray(100 * 100) { 0xFFFF00FF.toInt() })
        val vision = VisionFacade(
            capturer = object : ScreenCapturer { override suspend fun capture() = frame },
            templateProvider = object : TemplateProvider { override suspend fun loadTemplate(assetPath: String) = null },
            ocrRecognizer = FakeOcr()
        )
        val engine = AssistantEngine(vision, gesture, LogBus(), clockProvider = { 10 to 0 })
        val profile = ScreenProfile(
            id = "p",
            name = "p",
            referenceWidth = 100,
            referenceHeight = 100,
            points = mapOf(
                ProfileKeys.POINT_BACKLINE_LEFT to NormPoint(0.25f, 0.7f, 0),
                ProfileKeys.POINT_BACKLINE_RIGHT to NormPoint(0.75f, 0.7f, 0),
                ProfileKeys.POINT_BRIDGE_LEFT to NormPoint(0.25f, 0.5f, 0),
                ProfileKeys.POINT_BRIDGE_RIGHT to NormPoint(0.75f, 0.5f, 0),
                ProfileKeys.POINT_CENTER_BUILDING to NormPoint(0.5f, 0.55f, 0)
            ),
            regions = mapOf(ProfileKeys.REGION_HAND_CARDS to NormRect(0.2f, 0.8f, 0.9f, 0.95f)),
            colorChecks = mapOf(
                ProfileKeys.COLOR_IN_BATTLE to ColorCheckSpec(
                    ProfileKeys.COLOR_IN_BATTLE,
                    listOf(ColorAnchor(0.5f, 0.5f, "#FF00FF", tolerance = 10))
                )
            )
        )
        assertTrue(engine.stepOnce(AssistantConfig(), profile))
        assertTrue(engine.snapshot.value.state is AssistantState.InBattle)
        assertEquals(2, gesture.taps.size)
    }
}
