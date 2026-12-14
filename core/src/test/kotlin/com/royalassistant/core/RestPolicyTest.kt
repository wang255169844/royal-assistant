package com.royalassistant.core

import com.royalassistant.core.config.RestScheduleConfig
import com.royalassistant.core.config.RestWindow
import com.royalassistant.core.scheduler.RestPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RestPolicyTest {
    @Test
    fun `disabled schedule never rests`() {
        val cfg = RestScheduleConfig(
            enabled = false,
            windows = listOf(RestWindow(1, enabled = true, startHour = 0, startMinute = 0, endHour = 23, endMinute = 59))
        )
        assertFalse(RestPolicy.evaluate(cfg, 12, 0).shouldRest)
    }

    @Test
    fun `same day window detects remaining minutes accurately`() {
        val cfg = RestScheduleConfig(
            enabled = true,
            windows = listOf(RestWindow(1, enabled = true, startHour = 13, startMinute = 0, endHour = 14, endMinute = 30))
        )
        val inside = RestPolicy.evaluate(cfg, 13, 45)
        assertTrue(inside.shouldRest)
        assertEquals(1, inside.activeWindow?.id)
        assertEquals(45, inside.remainingMinutes)

        assertFalse(RestPolicy.evaluate(cfg, 14, 30).shouldRest)
    }

    @Test
    fun `cross midnight window handles before and after midnight`() {
        val cfg = RestScheduleConfig(
            enabled = true,
            windows = listOf(RestWindow(2, enabled = true, startHour = 23, startMinute = 30, endHour = 1, endMinute = 0))
        )
        val beforeMidnight = RestPolicy.evaluate(cfg, 23, 45)
        assertTrue(beforeMidnight.shouldRest)
        assertEquals(75, beforeMidnight.remainingMinutes)

        val afterMidnight = RestPolicy.evaluate(cfg, 0, 20)
        assertTrue(afterMidnight.shouldRest)
        assertEquals(40, afterMidnight.remainingMinutes)

        assertFalse(RestPolicy.evaluate(cfg, 12, 0).shouldRest)
    }
}
