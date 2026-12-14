package com.royalassistant.core.scheduler

import com.royalassistant.core.config.RestScheduleConfig
import com.royalassistant.core.config.RestWindow

data class RestDecision(
    val shouldRest: Boolean,
    val activeWindow: RestWindow? = null,
    val remainingMinutes: Int = 0
)

/**
 * Evaluates the 9 configurable daily rest windows with minute precision,
 * supporting both same-day (e.g., 12:00-13:30) and cross-midnight (e.g., 23:30-06:00) spans.
 */
object RestPolicy {
    private const val MINUTES_PER_DAY = 24 * 60

    fun evaluate(config: RestScheduleConfig, hourOfDay: Int, minuteOfHour: Int): RestDecision {
        if (!config.enabled) return RestDecision(shouldRest = false)

        val nowMin = hourOfDay.coerceIn(0, 23) * 60 + minuteOfHour.coerceIn(0, 59)
        for (window in config.windows) {
            if (!window.enabled) continue
            val startMin = window.startHour * 60 + window.startMinute
            val endMin = window.endHour * 60 + window.endMinute
            if (startMin == endMin) continue

            val remaining = remainingMinutesIfInside(nowMin, startMin, endMin)
            if (remaining != null) {
                return RestDecision(
                    shouldRest = true,
                    activeWindow = window,
                    remainingMinutes = remaining
                )
            }
        }
        return RestDecision(shouldRest = false)
    }

    private fun remainingMinutesIfInside(nowMin: Int, startMin: Int, endMin: Int): Int? {
        return if (startMin < endMin) {
            if (nowMin in startMin until endMin) endMin - nowMin else null
        } else {
            // Cross-midnight window, e.g. 23:00 (1380) -> 02:00 (120)
            when {
                nowMin >= startMin -> (MINUTES_PER_DAY - nowMin) + endMin
                nowMin < endMin -> endMin - nowMin
                else -> null
            }
        }
    }
}
