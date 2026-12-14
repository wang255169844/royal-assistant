package com.royalassistant.core.scheduler

sealed class AssistantState(val label: String) {
    data object Idle : AssistantState("待机中")
    data object CheckingEnvironment : AssistantState("环境检测")
    data class Resting(val windowId: Int, val remainingMinutes: Int) :
        AssistantState("定时休息(时段$windowId，剩${remainingMinutes}分)")
    data object DetectingLobby : AssistantState("大厅识别中")
    data class InBattle(val battleIndex: Int, val elixirEstimate: Int) :
        AssistantState("第${battleIndex}局战斗中(约${elixirEstimate}费)")
    data class RunningPeriodicTask(val taskName: String) :
        AssistantState("定时任务: $taskName")
    data object HandlingDisconnect : AssistantState("断线/弹窗恢复中")
    data class Stopped(val reason: String) : AssistantState("已停止: $reason")
    data class Error(val message: String) : AssistantState("异常: $message")
}

data class EngineSnapshot(
    val running: Boolean = false,
    val state: AssistantState = AssistantState.Idle,
    val battleCount: Int = 0,
    val currentAccountSlot: Int = 1
)
