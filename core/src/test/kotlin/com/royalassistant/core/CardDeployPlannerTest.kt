package com.royalassistant.core

import com.royalassistant.core.config.BattleConfig
import com.royalassistant.core.config.CardStrategyConfig
import com.royalassistant.core.config.DeployMode
import com.royalassistant.core.config.LanePreference
import com.royalassistant.core.config.ProfileKeys
import com.royalassistant.core.scheduler.CardDeployPlanner
import com.royalassistant.core.scheduler.HandCardObservation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.random.Random

class CardDeployPlannerTest {
    private val planner = CardDeployPlanner(Random(42))

    @Test
    fun `waits when elixir below threshold`() {
        val cfg = BattleConfig(deployElixirThreshold = 5)
        val move = planner.planNextMove(cfg, CardStrategyConfig(), currentElixir = 4, listOf(HandCardObservation(0)))
        assertNull(move)
    }

    @Test
    fun `smart spell tower takes priority when card recognized`() {
        val cfg = BattleConfig(
            deployElixirThreshold = 4,
            lane = LanePreference.RIGHT,
            smartSpellTower = true
        )
        val strategy = CardStrategyConfig(spellTowerCards = setOf("火球"))
        val move = planner.planNextMove(
            cfg,
            strategy,
            currentElixir = 5,
            handCards = listOf(
                HandCardObservation(0, "骑士", 3),
                HandCardObservation(1, "火球", 4)
            )
        )
        assertEquals(1, move?.handSlotIndex)
        assertEquals(ProfileKeys.POINT_RIGHT_TOWER_TARGET, move?.targetPointKey)
    }

    @Test
    fun `falls back to configured deploy mode when no smart rule matches`() {
        val cfg = BattleConfig(
            deployElixirThreshold = 3,
            lane = LanePreference.LEFT,
            deployMode = DeployMode.BACKLINE
        )
        val move = planner.planNextMove(
            cfg,
            CardStrategyConfig(),
            currentElixir = 6,
            handCards = listOf(HandCardObservation(2))
        )
        assertEquals(2, move?.handSlotIndex)
        assertEquals(ProfileKeys.POINT_BACKLINE_LEFT, move?.targetPointKey)
    }
}
