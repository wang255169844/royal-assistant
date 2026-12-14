package com.royalassistant.core.config

import kotlinx.serialization.Serializable

/**
 * Top-level persisted configuration for the assistant.
 * Contains zero monetization, ad, or telemetry fields.
 */
@Serializable
data class AssistantConfig(
    val edition: GameEdition = GameEdition.CN,
    val mode: GameMode = GameMode.CLASSIC_1V1,
    val battle: BattleConfig = BattleConfig(),
    val cardStrategy: CardStrategyConfig = CardStrategyConfig(),
    val periodicTasks: PeriodicTasksConfig = PeriodicTasksConfig(),
    val clan: ClanConfig = ClanConfig(),
    val restSchedule: RestScheduleConfig = RestScheduleConfig(),
    val guard: GuardConfig = GuardConfig(),
    val accountRotation: AccountRotationConfig = AccountRotationConfig(),
    val activeProfileId: String = "default_1080x2400"
)

@Serializable
enum class GameEdition(val displayName: String, val defaultPackage: String) {
    CN("国服", "com.tencent.tmgp.supercell.clashroyale"),
    GLOBAL("国际服", "com.supercell.clashroyale")
}

@Serializable
enum class GameMode(val displayName: String) {
    CLASSIC_1V1("经典1v1"),
    TROPHY_ROAD("皇室征程"),
    EVENT_1V1("活动1对1"),
    MERGE_TACTICS("合合奇兵"),
    DEFEND_KING("保卫国王"),
    CUSTOM("自选择")
}

@Serializable
enum class LanePreference(val displayName: String) {
    LEFT("左路"),
    RIGHT("右路")
}

@Serializable
enum class SkillLayout(val displayName: String) {
    LEFT("左侧"),
    RIGHT("右侧"),
    BOTH("两侧")
}

@Serializable
enum class DeployMode(val displayName: String) {
    RANDOM("随机下牌"),
    BACKLINE("沉底下牌"),
    BACKLINE_LEFT("左路沉底"),
    BACKLINE_RIGHT("右路沉底"),
    BRIDGE("桥头下牌"),
    BRIDGE_LEFT("左路桥头"),
    BRIDGE_RIGHT("右路桥头"),
    CENTER("中置下牌")
}

@Serializable
data class BattleConfig(
    val skillLayout: SkillLayout = SkillLayout.LEFT,
    val lane: LanePreference = LanePreference.LEFT,
    val deployMode: DeployMode = DeployMode.RANDOM,
    val deployElixirThreshold: Int = 5,
    val castHeroSkill: Boolean = false,
    val castChampionSkill: Boolean = false,
    val smartSpellTower: Boolean = false,
    val smartBridgeBuilding: Boolean = false,
    val smartCenterBuilding: Boolean = false,
    val smartHighCostBackline: Boolean = false,
    val prioritizeHighCost: Boolean = false,
    val eventNewYearFlame: Boolean = false
)

@Serializable
data class CardStrategyConfig(
    val spellTowerCards: Set<String> = emptySet(),
    val centerBuildingCards: Set<String> = emptySet(),
    val bridgeBuildingCards: Set<String> = emptySet()
) {
    companion object {
        val ALL_SPELL_TOWER_CARDS = listOf(
            "电击法术", "大雪球", "野蛮人滚筒", "滚木", "狂暴法术", "哥布林魔咒",
            "万箭齐发", "哥布林飞桶", "地震法术", "皇家速递", "飓风法术", "克隆法术",
            "虚空法术", "火球", "冰冻法术", "伤害药水", "骷髅召唤", "火箭",
            "雷电法术", "哥布林钻机", "掘地矿工", "藤蔓法术"
        )

        val ALL_CENTER_BUILDING_CARDS = listOf(
            "铁皮墓碑", "加农炮", "哥布林小屋", "哥布林牢笼", "炸弹塔", "迫击炮",
            "特斯拉电塔", "哥布林钻机", "地狱之塔", "野蛮人小屋", "十字连弩", "圣水收集器"
        )

        val ALL_BRIDGE_BUILDING_CARDS = listOf(
            "迫击炮", "十字连弩"
        )
    }
}

@Serializable
data class PeriodicTasksConfig(
    val claimMastery: Boolean = false,
    val claimMasteryEveryNBattles: Int = 1,
    val claimPassRoyale: Boolean = false,
    val claimPassRoyaleEveryNBattles: Int = 1,
    val buyDailyShop: Boolean = false,
    val buyDailyShopEveryNBattles: Int = 20,
    val randomizeDeck: Boolean = false,
    val randomizeDeckEveryNBattles: Int = 20
)

@Serializable
enum class DonationPolicy(val displayName: String) {
    ALL_CARDS("捐赠所有卡牌"),
    FREE_ONLY("仅捐赠免费的")
}

@Serializable
data class ClanConfig(
    val autoDonate: Boolean = false,
    val donateEveryNBattles: Int = 1,
    val donationPolicy: DonationPolicy = DonationPolicy.ALL_CARDS,
    val autoClanWar: Boolean = false,
    val clanWarEveryNBattles: Int = 20,
    val autoRequestCard: Boolean = false,
    val targetRequestCard: String = "铁皮兵"
)

@Serializable
data class RestWindow(
    val id: Int,
    val enabled: Boolean = false,
    val startHour: Int = 0,
    val startMinute: Int = 0,
    val endHour: Int = 0,
    val endMinute: Int = 0
)

@Serializable
data class RestScheduleConfig(
    val enabled: Boolean = false,
    val windows: List<RestWindow> = (1..9).map { RestWindow(id = it) }
)

@Serializable
data class GuardConfig(
    val autoClaimBadges: Boolean = true,
    val autoDismissPopups: Boolean = true,
    val autoRestartOnCrash: Boolean = true,
    val autoReconnectOnDisconnect: Boolean = true,
    val showFloatingLog: Boolean = true,
    val showBattleCounter: Boolean = true,
    val stopWhenPassMaxed: Boolean = false,
    val claimTrophyRoadRewards: Boolean = false,
    val stopWhenDailyChestsFull: Boolean = false
)

@Serializable
data class AccountRotationConfig(
    val enabled: Boolean = false,
    val accountCount: Int = 1,
    val startIndex: Int = 1,
    val switchEveryNBattles: Int = 10,
    val accountLabels: List<String> = List(8) { "" }
)
