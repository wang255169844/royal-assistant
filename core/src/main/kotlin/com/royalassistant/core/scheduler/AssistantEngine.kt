package com.royalassistant.core.scheduler

import com.royalassistant.core.config.AssistantConfig
import com.royalassistant.core.config.GameMode
import com.royalassistant.core.config.NormPoint
import com.royalassistant.core.config.ProfileKeys
import com.royalassistant.core.config.ScreenProfile
import com.royalassistant.core.config.SkillLayout
import com.royalassistant.core.input.GestureController
import com.royalassistant.core.input.tapNormalized
import com.royalassistant.core.input.tapRandomized
import com.royalassistant.core.logging.LogBus
import com.royalassistant.core.vision.CoordinateScaler
import com.royalassistant.core.vision.RgbaFrame
import com.royalassistant.core.vision.VisionFacade
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Calendar

/**
 * Main state-machine scheduler replacing legacy monolithic script loops.
 */
class AssistantEngine(
    private val vision: VisionFacade,
    private val gesture: GestureController,
    private val logBus: LogBus,
    private val deployPlanner: CardDeployPlanner = CardDeployPlanner(),
    private val clockProvider: () -> Pair<Int, Int> = {
        val cal = Calendar.getInstance()
        cal.get(Calendar.HOUR_OF_DAY) to cal.get(Calendar.MINUTE)
    },
    private val tickIntervalMs: Long = 800L
) {
    private val _snapshot = MutableStateFlow(EngineSnapshot())
    val snapshot: StateFlow<EngineSnapshot> = _snapshot.asStateFlow()

    private var runJob: Job? = null
    private var lastPeriodicBattleHandled = -1

    fun start(
        scope: CoroutineScope,
        configProvider: () -> AssistantConfig,
        profileProvider: () -> ScreenProfile
    ) {
        if (runJob?.isActive == true) {
            logBus.warn(TAG, "调度器已在运行中")
            return
        }
        lastPeriodicBattleHandled = -1
        _snapshot.value = EngineSnapshot(
            running = true,
            state = AssistantState.CheckingEnvironment,
            battleCount = 0,
            currentAccountSlot = configProvider().accountRotation.startIndex.coerceIn(1, 8)
        )
        logBus.info(TAG, "启动调度引擎")

        runJob = scope.launch {
            try {
                while (isActive) {
                    val config = configProvider()
                    val profile = profileProvider()
                    val shouldContinue = stepOnce(config, profile)
                    if (!shouldContinue) break
                    delay(tickIntervalMs)
                }
            } catch (_: CancellationException) {
                logBus.info(TAG, "调度引擎已取消")
            } catch (t: Throwable) {
                logBus.error(TAG, "调度异常: ${t.message ?: t::class.simpleName}")
                updateState(AssistantState.Error(t.message ?: "未知异常"), running = false)
            }
        }
    }

    fun stop(reason: String = "用户手动停止") {
        runJob?.cancel()
        runJob = null
        updateState(AssistantState.Stopped(reason), running = false)
        logBus.info(TAG, "已停止: $reason")
    }

    internal suspend fun stepOnce(config: AssistantConfig, profile: ScreenProfile): Boolean {
        // 1. Check scheduled rest windows
        val (hour, minute) = clockProvider()
        val rest = RestPolicy.evaluate(config.restSchedule, hour, minute)
        if (rest.shouldRest && rest.activeWindow != null) {
            updateState(AssistantState.Resting(rest.activeWindow.id, rest.remainingMinutes))
            return true
        }

        // 2. Capture frame (and recover if game crashed / not foreground)
        val frame = vision.captureFrame()
        if (frame == null) {
            updateState(AssistantState.CheckingEnvironment)
            logBus.warn(TAG, "暂未获取到屏幕帧，等待下一次采集")
            return true
        }

        // 3. Guard checks: disconnect / relogin / popup dismissal
        if (handleGuardsIfNeeded(frame, config, profile)) {
            return true
        }

        // 4. Check if currently in battle
        val inBattle = vision.checkColor(frame, profile, ProfileKeys.COLOR_IN_BATTLE).found
        if (inBattle) {
            handleBattleTick(frame, config, profile)
            return true
        }

        // 5. Check battle-end confirmation button
        val endConfirm = vision.findTemplate(frame, profile, ProfileKeys.TEMPLATE_BATTLE_END_OK)
        if (endConfirm.found && endConfirm.center != null) {
            gesture.tapRandomized(endConfirm.center)
            val nextCount = _snapshot.value.battleCount + 1
            _snapshot.value = _snapshot.value.copy(battleCount = nextCount)
            logBus.info(TAG, "对局结束，累计对局数: $nextCount")
            return true
        }

        // 6. Periodic tasks & account rotation between battles
        val currentBattles = _snapshot.value.battleCount
        if (currentBattles != lastPeriodicBattleHandled) {
            lastPeriodicBattleHandled = currentBattles
            runPeriodicTasksIfDue(frame, config, profile, currentBattles)
            if (checkStopConditions(frame, config, profile)) {
                return false
            }
        }

        // 7. Lobby detection & start battle
        handleLobbyAndStart(frame, config, profile)
        return true
    }

    private suspend fun handleGuardsIfNeeded(
        frame: RgbaFrame,
        config: AssistantConfig,
        profile: ScreenProfile
    ): Boolean {
        if (config.guard.autoReconnectOnDisconnect) {
            val disconnected = vision.findTemplate(frame, profile, ProfileKeys.TEMPLATE_DISCONNECT)
            val relogin = vision.findTemplate(frame, profile, ProfileKeys.TEMPLATE_RELOGIN)
            val target = disconnected.center ?: relogin.center
            if (target != null) {
                updateState(AssistantState.HandlingDisconnect)
                logBus.warn(TAG, "检测到断线/重连提示，执行恢复点击")
                gesture.tapRandomized(target)
                return true
            }

            val ocrPopup = vision.readText(frame, profile, ProfileKeys.OCR_POPUP_TEXT)
            if (ocrPopup.fullText.contains("连接中断") || ocrPopup.fullText.contains("重新登录")) {
                updateState(AssistantState.HandlingDisconnect)
                val fallback = profile.points[ProfileKeys.POINT_RECONNECT]
                if (fallback != null) {
                    logBus.warn(TAG, "OCR 识别到断线提示，点击重连坐标")
                    gesture.tapNormalized(fallback, frame.width, frame.height)
                    return true
                }
            }
        }

        if (config.guard.autoDismissPopups) {
            val popupClose = vision.findTemplate(frame, profile, ProfileKeys.TEMPLATE_POPUP_CLOSE)
            if (popupClose.found && popupClose.center != null) {
                updateState(AssistantState.HandlingDisconnect)
                logBus.info(TAG, "自动关闭弹窗")
                gesture.tapRandomized(popupClose.center)
                return true
            }
        }
        return false
    }

    private suspend fun handleBattleTick(
        frame: RgbaFrame,
        config: AssistantConfig,
        profile: ScreenProfile
    ) {
        val elixir = estimateElixir(frame, profile)
        val battleNo = _snapshot.value.battleCount + 1
        updateState(AssistantState.InBattle(battleNo, elixir))

        val handCards = (0..3).map { HandCardObservation(slotIndex = it) }
        val action = deployPlanner.planNextMove(
            battleConfig = config.battle,
            cardStrategy = config.cardStrategy,
            currentElixir = elixir,
            handCards = handCards
        )
        if (action != null) {
            val handRegion = profile.regions[ProfileKeys.REGION_HAND_CARDS]
            val targetPoint = profile.points[action.targetPointKey]
            if (handRegion != null && targetPoint != null) {
                val slotNormX = handRegion.left +
                    (handRegion.right - handRegion.left) * ((action.handSlotIndex + 0.5f) / 4f)
                val slotNormY = (handRegion.top + handRegion.bottom) / 2f
                val cardPt = CoordinateScaler.toPixel(slotNormX, slotNormY, frame.width, frame.height)
                val dropPt = CoordinateScaler.toPixel(targetPoint, frame.width, frame.height)

                logBus.info(TAG, "${action.reason}：槽位${action.handSlotIndex + 1} -> ${action.targetPointKey}")
                gesture.tapRandomized(cardPt)
                delay(120L)
                gesture.tapRandomized(dropPt, targetPoint.jitterRadiusPx)
            }
        }

        triggerSkillsIfEnabled(frame, config, profile)
    }

    private suspend fun triggerSkillsIfEnabled(
        frame: RgbaFrame,
        config: AssistantConfig,
        profile: ScreenProfile
    ) {
        if (!config.battle.castHeroSkill && !config.battle.castChampionSkill) return
        val keys = when (config.battle.skillLayout) {
            SkillLayout.LEFT -> listOf(ProfileKeys.POINT_HERO_SKILL_LEFT)
            SkillLayout.RIGHT -> listOf(ProfileKeys.POINT_HERO_SKILL_RIGHT)
            SkillLayout.BOTH -> listOf(ProfileKeys.POINT_HERO_SKILL_LEFT, ProfileKeys.POINT_HERO_SKILL_RIGHT)
        }
        for (key in keys) {
            profile.points[key]?.let { pt ->
                gesture.tapNormalized(pt, frame.width, frame.height)
            }
        }
    }

    private suspend fun runPeriodicTasksIfDue(
        frame: RgbaFrame,
        config: AssistantConfig,
        profile: ScreenProfile,
        battles: Int
    ) {
        if (battles <= 0) return

        suspend fun runIfDue(enabled: Boolean, everyN: Int, taskTitle: String, templateKey: String) {
            if (!enabled || everyN <= 0 || battles % everyN != 0) return
            updateState(AssistantState.RunningPeriodicTask(taskTitle))
            val match = vision.findTemplate(frame, profile, templateKey)
            if (match.found && match.center != null) {
                logBus.info(TAG, "执行周期任务: $taskTitle")
                gesture.tapRandomized(match.center)
            } else {
                logBus.info(TAG, "周期任务[$taskTitle]入口未出现在当前屏幕，跳过")
            }
        }

        runIfDue(
            config.periodicTasks.claimMastery,
            config.periodicTasks.claimMasteryEveryNBattles,
            "领取卡牌大师奖励",
            ProfileKeys.TEMPLATE_MASTERY_REWARD
        )
        runIfDue(
            config.periodicTasks.claimPassRoyale,
            config.periodicTasks.claimPassRoyaleEveryNBattles,
            "领取皇室令牌奖励",
            ProfileKeys.TEMPLATE_PASS_REWARD
        )
        runIfDue(
            config.clan.autoDonate,
            config.clan.donateEveryNBattles,
            "自动捐赠部落卡牌",
            ProfileKeys.TEMPLATE_CLAN_DONATE
        )
        runIfDue(
            config.clan.autoClanWar,
            config.clan.clanWarEveryNBattles,
            "自动部落战",
            ProfileKeys.TEMPLATE_CLAN_WAR
        )

        if (config.accountRotation.enabled &&
            config.accountRotation.switchEveryNBattles > 0 &&
            battles % config.accountRotation.switchEveryNBattles == 0
        ) {
            val total = config.accountRotation.accountCount.coerceIn(1, 8)
            val nextSlot = (_snapshot.value.currentAccountSlot % total) + 1
            _snapshot.value = _snapshot.value.copy(currentAccountSlot = nextSlot)
            val label = config.accountRotation.accountLabels.getOrNull(nextSlot - 1).orEmpty()
            logBus.info(TAG, "到达切号周期，切换至账号槽位 #$nextSlot ${if (label.isNotBlank()) "($label)" else ""}")
        }
    }

    private suspend fun handleLobbyAndStart(
        frame: RgbaFrame,
        config: AssistantConfig,
        profile: ScreenProfile
    ) {
        updateState(AssistantState.DetectingLobby)
        val modeTemplateKey = when (config.mode) {
            GameMode.CLASSIC_1V1 -> ProfileKeys.TEMPLATE_MODE_CLASSIC
            GameMode.TROPHY_ROAD -> ProfileKeys.TEMPLATE_MODE_TROPHY
            GameMode.EVENT_1V1 -> ProfileKeys.TEMPLATE_MODE_EVENT
            GameMode.MERGE_TACTICS -> ProfileKeys.TEMPLATE_MODE_MERGE
            GameMode.DEFEND_KING -> ProfileKeys.TEMPLATE_MODE_DEFEND
            GameMode.CUSTOM -> null
        }

        if (modeTemplateKey != null) {
            val modeMatch = vision.findTemplate(frame, profile, modeTemplateKey)
            if (modeMatch.found && modeMatch.center != null) {
                logBus.info(TAG, "选择模式: ${config.mode.displayName}")
                gesture.tapRandomized(modeMatch.center)
                return
            }
        }

        val battleBtn = vision.findTemplate(frame, profile, ProfileKeys.TEMPLATE_LOBBY_BATTLE_BTN)
        if (battleBtn.found && battleBtn.center != null) {
            logBus.info(TAG, "点击对战按钮进入匹配")
            gesture.tapRandomized(battleBtn.center)
        } else {
            val fallbackStart: NormPoint? = profile.points[ProfileKeys.POINT_BATTLE_START]
            if (fallbackStart != null) {
                logBus.info(TAG, "模板未命中，使用配置基准点尝试开始对战")
                gesture.tapNormalized(fallbackStart, frame.width, frame.height)
            }
        }
    }

    private suspend fun checkStopConditions(
        frame: RgbaFrame,
        config: AssistantConfig,
        profile: ScreenProfile
    ): Boolean {
        if (!config.guard.stopWhenPassMaxed && !config.guard.stopWhenDailyChestsFull) return false
        val ocr = vision.readText(frame, profile, ProfileKeys.OCR_POPUP_TEXT)
        if (config.guard.stopWhenPassMaxed && ocr.fullText.contains("令牌已满")) {
            stop("皇室令牌已满级")
            return true
        }
        if (config.guard.stopWhenDailyChestsFull && ocr.fullText.contains("宝箱槽位已满")) {
            stop("日常宝箱已打满")
            return true
        }
        return false
    }

    private fun estimateElixir(frame: RgbaFrame, profile: ScreenProfile): Int {
        for (level in 10 downTo 1) {
            val key = "${ProfileKeys.COLOR_ELIXIR_PREFIX}$level"
            if (profile.colorChecks.containsKey(key) &&
                vision.checkColor(frame, profile, key).found
            ) {
                return level
            }
        }
        return 5 // Safe neutral fallback when elixir anchors are not yet calibrated
    }

    private fun updateState(state: AssistantState, running: Boolean = _snapshot.value.running) {
        _snapshot.value = _snapshot.value.copy(running = running, state = state)
    }

    companion object {
        private const val TAG = "Engine"
    }
}
