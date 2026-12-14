package com.royalassistant.core.scheduler

import com.royalassistant.core.config.BattleConfig
import com.royalassistant.core.config.CardStrategyConfig
import com.royalassistant.core.config.DeployMode
import com.royalassistant.core.config.LanePreference
import com.royalassistant.core.config.ProfileKeys
import kotlin.random.Random

data class HandCardObservation(
    val slotIndex: Int, // 0..3
    val recognizedName: String? = null,
    val elixirCost: Int? = null
)

data class DeployAction(
    val handSlotIndex: Int,
    val targetPointKey: String,
    val reason: String
)

/**
 * Pure decision planner for choosing which hand card slot to play and where to drop it,
 * decoupled from pixel/gesture execution.
 */
class CardDeployPlanner(
    private val random: Random = Random.Default
) {
    fun planNextMove(
        battleConfig: BattleConfig,
        cardStrategy: CardStrategyConfig,
        currentElixir: Int,
        handCards: List<HandCardObservation>
    ): DeployAction? {
        if (currentElixir < battleConfig.deployElixirThreshold || handCards.isEmpty()) {
            return null
        }

        val ordered = if (battleConfig.prioritizeHighCost) {
            handCards.sortedByDescending { it.elixirCost ?: 0 }
        } else {
            handCards
        }

        for (card in ordered) {
            val name = card.recognizedName
            if (name != null) {
                if (battleConfig.smartSpellTower && name in cardStrategy.spellTowerCards) {
                    return DeployAction(
                        handSlotIndex = card.slotIndex,
                        targetPointKey = towerTargetKey(battleConfig.lane),
                        reason = "智能法术锁塔($name)"
                    )
                }
                if (battleConfig.smartBridgeBuilding && name in cardStrategy.bridgeBuildingCards) {
                    return DeployAction(
                        handSlotIndex = card.slotIndex,
                        targetPointKey = bridgeTargetKey(battleConfig.lane),
                        reason = "智能桥头建筑($name)"
                    )
                }
                if (battleConfig.smartCenterBuilding && name in cardStrategy.centerBuildingCards) {
                    return DeployAction(
                        handSlotIndex = card.slotIndex,
                        targetPointKey = ProfileKeys.POINT_CENTER_BUILDING,
                        reason = "智能中置建筑($name)"
                    )
                }
                if (battleConfig.smartHighCostBackline && (card.elixirCost ?: 0) >= 6) {
                    return DeployAction(
                        handSlotIndex = card.slotIndex,
                        targetPointKey = backlineTargetKey(battleConfig.lane),
                        reason = "智能高费沉底($name)"
                    )
                }
            }
        }

        val chosen = ordered.first()
        val targetKey = resolveDefaultTargetKey(battleConfig.deployMode, battleConfig.lane)
        return DeployAction(
            handSlotIndex = chosen.slotIndex,
            targetPointKey = targetKey,
            reason = "常规下牌(${battleConfig.deployMode.displayName})"
        )
    }

    private fun resolveDefaultTargetKey(mode: DeployMode, lane: LanePreference): String {
        return when (mode) {
            DeployMode.BACKLINE -> backlineTargetKey(lane)
            DeployMode.BACKLINE_LEFT -> ProfileKeys.POINT_BACKLINE_LEFT
            DeployMode.BACKLINE_RIGHT -> ProfileKeys.POINT_BACKLINE_RIGHT
            DeployMode.BRIDGE -> bridgeTargetKey(lane)
            DeployMode.BRIDGE_LEFT -> ProfileKeys.POINT_BRIDGE_LEFT
            DeployMode.BRIDGE_RIGHT -> ProfileKeys.POINT_BRIDGE_RIGHT
            DeployMode.CENTER -> ProfileKeys.POINT_CENTER_BUILDING
            DeployMode.RANDOM -> listOf(
                ProfileKeys.POINT_BACKLINE_LEFT,
                ProfileKeys.POINT_BACKLINE_RIGHT,
                ProfileKeys.POINT_BRIDGE_LEFT,
                ProfileKeys.POINT_BRIDGE_RIGHT,
                ProfileKeys.POINT_CENTER_BUILDING
            )[random.nextInt(5)]
        }
    }

    private fun towerTargetKey(lane: LanePreference) =
        if (lane == LanePreference.LEFT) ProfileKeys.POINT_LEFT_TOWER_TARGET else ProfileKeys.POINT_RIGHT_TOWER_TARGET

    private fun bridgeTargetKey(lane: LanePreference) =
        if (lane == LanePreference.LEFT) ProfileKeys.POINT_BRIDGE_LEFT else ProfileKeys.POINT_BRIDGE_RIGHT

    private fun backlineTargetKey(lane: LanePreference) =
        if (lane == LanePreference.LEFT) ProfileKeys.POINT_BACKLINE_LEFT else ProfileKeys.POINT_BACKLINE_RIGHT
}
