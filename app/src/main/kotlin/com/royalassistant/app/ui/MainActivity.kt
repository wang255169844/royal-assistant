package com.royalassistant.app.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Style
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.royalassistant.app.ui.theme.RoyalAssistantTheme
import com.royalassistant.core.config.AssistantConfig
import com.royalassistant.core.config.CardStrategyConfig
import com.royalassistant.core.config.DeployMode
import com.royalassistant.core.config.DonationPolicy
import com.royalassistant.core.config.GameEdition
import com.royalassistant.core.config.GameMode
import com.royalassistant.core.config.LanePreference
import com.royalassistant.core.config.ScreenProfile
import com.royalassistant.core.config.SkillLayout
import com.royalassistant.core.logging.LogEntry
import com.royalassistant.core.scheduler.EngineSnapshot

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            RoyalAssistantTheme {
                AssistantRootScreen()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssistantRootScreen(vm: MainViewModel = viewModel()) {
    val config by vm.config.collectAsState()
    val logs by vm.logs.collectAsState()
    val snapshot by vm.engineSnapshot.collectAsState()
    val accessibilityOk by vm.accessibilityConnected.collectAsState()
    val activeProfile by vm.activeProfile.collectAsState()
    val availableProfiles by vm.availableProfiles.collectAsState()
    val banner by vm.statusBanner.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(banner) {
        if (banner != null) {
            snackbarHostState.showSnackbar(banner!!)
            vm.dismissBanner()
        }
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    val projectionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            vm.startProjectionService(result.resultCode, result.data!!)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("皇家助手 Next (纯净重构版)") }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar {
                val tabs = listOf(
                    "模式战斗" to Icons.Default.PlayArrow,
                    "卡牌策略" to Icons.Default.Style,
                    "日常部落" to Icons.Default.DateRange,
                    "休息守护" to Icons.Default.Shield,
                    "点位日志" to Icons.Default.Build
                )
                tabs.forEachIndexed { idx, (label, icon) ->
                    NavigationBarItem(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        icon = { Icon(icon, contentDescription = label) },
                        label = { Text(label) }
                    )
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 12.dp)
        ) {
            when (selectedTab) {
                0 -> ModeAndBattleTab(config, vm::updateConfig)
                1 -> CardStrategyTab(config, vm::updateConfig)
                2 -> PeriodicAndClanTab(config, vm::updateConfig)
                3 -> RestAndGuardTab(config, vm::updateConfig)
                4 -> ProfileAndLogsTab(
                    config = config,
                    snapshot = snapshot,
                    accessibilityOk = accessibilityOk,
                    canDrawOverlay = vm.canDrawOverlays(),
                    activeProfile = activeProfile,
                    availableProfiles = availableProfiles,
                    logs = logs,
                    onRequestAccessibility = {
                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    },
                    onRequestOverlay = {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}")
                        )
                        context.startActivity(intent)
                    },
                    onStartOrStop = {
                        if (snapshot.running) {
                            vm.stopService()
                        } else {
                            val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                            projectionLauncher.launch(mgr.createScreenCaptureIntent())
                        }
                    },
                    onSelectProfile = { id -> vm.updateConfig { it.copy(activeProfileId = id) } },
                    onImportProfile = vm::importProfileJson,
                    onExportProfile = vm::exportActiveProfileJson,
                    onClearLogs = vm::clearLogs
                )
            }
        }
    }
}

@Composable
private fun ModeAndBattleTab(
    config: AssistantConfig,
    onUpdate: ((AssistantConfig) -> AssistantConfig) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionCard("模式设置") {
            EnumDropdown(
                label = "游戏版本",
                selected = config.edition,
                values = GameEdition.entries,
                textOf = { it.displayName }
            ) { ed -> onUpdate { it.copy(edition = ed) } }

            EnumDropdown(
                label = "对战模式",
                selected = config.mode,
                values = GameMode.entries,
                textOf = { it.displayName }
            ) { mode -> onUpdate { it.copy(mode = mode) } }

            SwitchRow("限时活动：新年新烈焰", config.battle.eventNewYearFlame) { checked ->
                onUpdate { it.copy(battle = it.battle.copy(eventNewYearFlame = checked)) }
            }
        }

        SectionCard("战斗与下牌策略") {
            EnumDropdown(
                label = "技能按钮布局",
                selected = config.battle.skillLayout,
                values = SkillLayout.entries,
                textOf = { it.displayName }
            ) { layout -> onUpdate { it.copy(battle = it.battle.copy(skillLayout = layout)) } }

            EnumDropdown(
                label = "主攻分路",
                selected = config.battle.lane,
                values = LanePreference.entries,
                textOf = { it.displayName }
            ) { lane -> onUpdate { it.copy(battle = it.battle.copy(lane = lane)) } }

            EnumDropdown(
                label = "常规下牌模式",
                selected = config.battle.deployMode,
                values = DeployMode.entries,
                textOf = { it.displayName }
            ) { dm -> onUpdate { it.copy(battle = it.battle.copy(deployMode = dm)) } }

            Text("下牌圣水阈值: ${config.battle.deployElixirThreshold} 费")
            Slider(
                value = config.battle.deployElixirThreshold.toFloat(),
                onValueChange = { v ->
                    onUpdate { it.copy(battle = it.battle.copy(deployElixirThreshold = v.toInt())) }
                },
                valueRange = 0f..8f,
                steps = 7
            )

            SwitchRow("释放英雄技能", config.battle.castHeroSkill) { c ->
                onUpdate { it.copy(battle = it.battle.copy(castHeroSkill = c)) }
            }
            SwitchRow("释放精英技能", config.battle.castChampionSkill) { c ->
                onUpdate { it.copy(battle = it.battle.copy(castChampionSkill = c)) }
            }
            SwitchRow("智能法术锁塔", config.battle.smartSpellTower) { c ->
                onUpdate { it.copy(battle = it.battle.copy(smartSpellTower = c)) }
            }
            SwitchRow("智能桥头建筑", config.battle.smartBridgeBuilding) { c ->
                onUpdate { it.copy(battle = it.battle.copy(smartBridgeBuilding = c)) }
            }
            SwitchRow("智能中置建筑", config.battle.smartCenterBuilding) { c ->
                onUpdate { it.copy(battle = it.battle.copy(smartCenterBuilding = c)) }
            }
            SwitchRow("智能高费沉底", config.battle.smartHighCostBackline) { c ->
                onUpdate { it.copy(battle = it.battle.copy(smartHighCostBackline = c)) }
            }
            SwitchRow("优先高费下牌", config.battle.prioritizeHighCost) { c ->
                onUpdate { it.copy(battle = it.battle.copy(prioritizeHighCost = c)) }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CardStrategyTab(
    config: AssistantConfig,
    onUpdate: ((AssistantConfig) -> AssistantConfig) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionCard("法术锁塔卡牌") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CardStrategyConfig.ALL_SPELL_TOWER_CARDS.forEach { card ->
                    val selected = card in config.cardStrategy.spellTowerCards
                    FilterChip(
                        selected = selected,
                        onClick = {
                            onUpdate {
                                val next = it.cardStrategy.spellTowerCards.toMutableSet()
                                if (selected) next.remove(card) else next.add(card)
                                it.copy(cardStrategy = it.cardStrategy.copy(spellTowerCards = next))
                            }
                        },
                        label = { Text(card) }
                    )
                }
            }
        }

        SectionCard("中置建筑卡牌") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CardStrategyConfig.ALL_CENTER_BUILDING_CARDS.forEach { card ->
                    val selected = card in config.cardStrategy.centerBuildingCards
                    FilterChip(
                        selected = selected,
                        onClick = {
                            onUpdate {
                                val next = it.cardStrategy.centerBuildingCards.toMutableSet()
                                if (selected) next.remove(card) else next.add(card)
                                it.copy(cardStrategy = it.cardStrategy.copy(centerBuildingCards = next))
                            }
                        },
                        label = { Text(card) }
                    )
                }
            }
        }

        SectionCard("桥头建筑卡牌") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CardStrategyConfig.ALL_BRIDGE_BUILDING_CARDS.forEach { card ->
                    val selected = card in config.cardStrategy.bridgeBuildingCards
                    FilterChip(
                        selected = selected,
                        onClick = {
                            onUpdate {
                                val next = it.cardStrategy.bridgeBuildingCards.toMutableSet()
                                if (selected) next.remove(card) else next.add(card)
                                it.copy(cardStrategy = it.cardStrategy.copy(bridgeBuildingCards = next))
                            }
                        },
                        label = { Text(card) }
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun PeriodicAndClanTab(
    config: AssistantConfig,
    onUpdate: ((AssistantConfig) -> AssistantConfig) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionCard("周期奖励与商店") {
            PeriodicToggleRow(
                title = "领取卡牌大师奖励",
                enabled = config.periodicTasks.claimMastery,
                everyN = config.periodicTasks.claimMasteryEveryNBattles,
                onToggle = { c -> onUpdate { it.copy(periodicTasks = it.periodicTasks.copy(claimMastery = c)) } },
                onIntervalChange = { n -> onUpdate { it.copy(periodicTasks = it.periodicTasks.copy(claimMasteryEveryNBattles = n)) } }
            )
            PeriodicToggleRow(
                title = "领取皇室令牌奖励",
                enabled = config.periodicTasks.claimPassRoyale,
                everyN = config.periodicTasks.claimPassRoyaleEveryNBattles,
                onToggle = { c -> onUpdate { it.copy(periodicTasks = it.periodicTasks.copy(claimPassRoyale = c)) } },
                onIntervalChange = { n -> onUpdate { it.copy(periodicTasks = it.periodicTasks.copy(claimPassRoyaleEveryNBattles = n)) } }
            )
            PeriodicToggleRow(
                title = "购买每日商店卡牌",
                enabled = config.periodicTasks.buyDailyShop,
                everyN = config.periodicTasks.buyDailyShopEveryNBattles,
                onToggle = { c -> onUpdate { it.copy(periodicTasks = it.periodicTasks.copy(buyDailyShop = c)) } },
                onIntervalChange = { n -> onUpdate { it.copy(periodicTasks = it.periodicTasks.copy(buyDailyShopEveryNBattles = n)) } }
            )
            PeriodicToggleRow(
                title = "随机更换出战卡组",
                enabled = config.periodicTasks.randomizeDeck,
                everyN = config.periodicTasks.randomizeDeckEveryNBattles,
                onToggle = { c -> onUpdate { it.copy(periodicTasks = it.periodicTasks.copy(randomizeDeck = c)) } },
                onIntervalChange = { n -> onUpdate { it.copy(periodicTasks = it.periodicTasks.copy(randomizeDeckEveryNBattles = n)) } }
            )
        }

        SectionCard("部落设置") {
            EnumDropdown(
                label = "捐赠策略",
                selected = config.clan.donationPolicy,
                values = DonationPolicy.entries,
                textOf = { it.displayName }
            ) { policy -> onUpdate { it.copy(clan = it.clan.copy(donationPolicy = policy)) } }

            PeriodicToggleRow(
                title = "自动捐赠部落卡牌",
                enabled = config.clan.autoDonate,
                everyN = config.clan.donateEveryNBattles,
                onToggle = { c -> onUpdate { it.copy(clan = it.clan.copy(autoDonate = c)) } },
                onIntervalChange = { n -> onUpdate { it.copy(clan = it.clan.copy(donateEveryNBattles = n)) } }
            )
            PeriodicToggleRow(
                title = "自动打部落战",
                enabled = config.clan.autoClanWar,
                everyN = config.clan.clanWarEveryNBattles,
                onToggle = { c -> onUpdate { it.copy(clan = it.clan.copy(autoClanWar = c)) } },
                onIntervalChange = { n -> onUpdate { it.copy(clan = it.clan.copy(clanWarEveryNBattles = n)) } }
            )
            SwitchRow("自动请求部落卡牌", config.clan.autoRequestCard) { c ->
                onUpdate { it.copy(clan = it.clan.copy(autoRequestCard = c)) }
            }
            OutlinedTextField(
                value = config.clan.targetRequestCard,
                onValueChange = { txt -> onUpdate { it.copy(clan = it.clan.copy(targetRequestCard = txt)) } },
                label = { Text("目标请求卡牌名称") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun RestAndGuardTab(
    config: AssistantConfig,
    onUpdate: ((AssistantConfig) -> AssistantConfig) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionCard("定时碎片化休息") {
            SwitchRow("启用定时休息调度", config.restSchedule.enabled) { c ->
                onUpdate { it.copy(restSchedule = it.restSchedule.copy(enabled = c)) }
            }
            config.restSchedule.windows.forEachIndexed { idx, w ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Checkbox(
                        checked = w.enabled,
                        onCheckedChange = { c ->
                            onUpdate {
                                val next = it.restSchedule.windows.toMutableList()
                                next[idx] = w.copy(enabled = c)
                                it.copy(restSchedule = it.restSchedule.copy(windows = next))
                            }
                        }
                    )
                    Text("时段${w.id}", modifier = Modifier.weight(1f))
                    OutlinedTextField(
                        value = "%02d:%02d".format(w.startHour, w.startMinute),
                        onValueChange = { str ->
                            parseTime(str)?.let { (h, m) ->
                                onUpdate {
                                    val next = it.restSchedule.windows.toMutableList()
                                    next[idx] = w.copy(startHour = h, startMinute = m)
                                    it.copy(restSchedule = it.restSchedule.copy(windows = next))
                                }
                            }
                        },
                        label = { Text("开始") },
                        singleLine = true,
                        modifier = Modifier.weight(1.2f)
                    )
                    OutlinedTextField(
                        value = "%02d:%02d".format(w.endHour, w.endMinute),
                        onValueChange = { str ->
                            parseTime(str)?.let { (h, m) ->
                                onUpdate {
                                    val next = it.restSchedule.windows.toMutableList()
                                    next[idx] = w.copy(endHour = h, endMinute = m)
                                    it.copy(restSchedule = it.restSchedule.copy(windows = next))
                                }
                            }
                        },
                        label = { Text("结束") },
                        singleLine = true,
                        modifier = Modifier.weight(1.2f)
                    )
                }
            }
        }

        SectionCard("异常恢复、悬浮窗与停止条件") {
            SwitchRow("连接中断自动重连", config.guard.autoReconnectOnDisconnect) { c ->
                onUpdate { it.copy(guard = it.guard.copy(autoReconnectOnDisconnect = c)) }
            }
            SwitchRow("自动关闭游戏内弹窗", config.guard.autoDismissPopups) { c ->
                onUpdate { it.copy(guard = it.guard.copy(autoDismissPopups = c)) }
            }
            SwitchRow("开启日志悬浮窗", config.guard.showFloatingLog) { c ->
                onUpdate { it.copy(guard = it.guard.copy(showFloatingLog = c)) }
            }
            SwitchRow("悬浮窗显示对局计数", config.guard.showBattleCounter) { c ->
                onUpdate { it.copy(guard = it.guard.copy(showBattleCounter = c)) }
            }
            SwitchRow("令牌满级自动停止", config.guard.stopWhenPassMaxed) { c ->
                onUpdate { it.copy(guard = it.guard.copy(stopWhenPassMaxed = c)) }
            }
            SwitchRow("日常宝箱打满自动停止", config.guard.stopWhenDailyChestsFull) { c ->
                onUpdate { it.copy(guard = it.guard.copy(stopWhenDailyChestsFull = c)) }
            }
        }

        SectionCard("多账号槽位标签 (仅记录标识，不存密码)") {
            SwitchRow("启用多号轮换", config.accountRotation.enabled) { c ->
                onUpdate { it.copy(accountRotation = it.accountRotation.copy(enabled = c)) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = config.accountRotation.accountCount.toString(),
                    onValueChange = { v ->
                        v.toIntOrNull()?.let { n ->
                            onUpdate { it.copy(accountRotation = it.accountRotation.copy(accountCount = n.coerceIn(1, 8))) }
                        }
                    },
                    label = { Text("账号数(1-8)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = config.accountRotation.switchEveryNBattles.toString(),
                    onValueChange = { v ->
                        v.toIntOrNull()?.let { n ->
                            onUpdate { it.copy(accountRotation = it.accountRotation.copy(switchEveryNBattles = n.coerceAtLeast(1))) }
                        }
                    },
                    label = { Text("切号间隔局数") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun ProfileAndLogsTab(
    config: AssistantConfig,
    snapshot: EngineSnapshot,
    accessibilityOk: Boolean,
    canDrawOverlay: Boolean,
    activeProfile: ScreenProfile,
    availableProfiles: List<String>,
    logs: List<LogEntry>,
    onRequestAccessibility: () -> Unit,
    onRequestOverlay: () -> Unit,
    onStartOrStop: () -> Unit,
    onSelectProfile: (String) -> Unit,
    onImportProfile: (String) -> Unit,
    onExportProfile: () -> String,
    onClearLogs: () -> Unit
) {
    var profileJsonEditor by remember(activeProfile.id) { mutableStateOf(onExportProfile()) }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SectionCard("权限检查与引擎控制") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("无障碍操作: ${if (accessibilityOk) "已开启" else "未开启"}")
                OutlinedButton(onClick = onRequestAccessibility) { Text("去设置") }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("悬浮窗权限: ${if (canDrawOverlay) "已授权" else "未授权"}")
                OutlinedButton(onClick = onRequestOverlay) { Text("去授权") }
            }
            Text("当前状态: ${snapshot.state.label} | 累计对局: ${snapshot.battleCount}")
            Button(
                onClick = onStartOrStop,
                colors = if (snapshot.running) {
                    ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                } else {
                    ButtonDefaults.buttonColors()
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (snapshot.running) "停止运行" else "授权录屏并启动")
            }
        }

        SectionCard("点位 / 模板 JSON 配置 (${activeProfile.name})") {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                availableProfiles.forEach { id ->
                    FilterChip(
                        selected = id == config.activeProfileId,
                        onClick = { onSelectProfile(id) },
                        label = { Text(id) }
                    )
                }
            }
            OutlinedTextField(
                value = profileJsonEditor,
                onValueChange = { profileJsonEditor = it },
                label = { Text("JSON 点位模板 (可编辑后导入)") },
                maxLines = 5,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { profileJsonEditor = onExportProfile() }) {
                    Text("读取当前")
                }
                Button(onClick = { onImportProfile(profileJsonEditor) }) {
                    Text("保存/应用 JSON")
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("实时运行日志 (${logs.size})", style = MaterialTheme.typography.titleSmall)
            OutlinedButton(onClick = onClearLogs) { Text("清空") }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(logs.asReversed()) { entry ->
                Text(
                    text = "${entry.formattedTime} [${entry.tag}] ${entry.message}",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun SwitchRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun PeriodicToggleRow(
    title: String,
    enabled: Boolean,
    everyN: Int,
    onToggle: (Boolean) -> Unit,
    onIntervalChange: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Checkbox(checked = enabled, onCheckedChange = onToggle)
        Text(title, modifier = Modifier.weight(1f))
        OutlinedTextField(
            value = everyN.toString(),
            onValueChange = { v -> v.toIntOrNull()?.let { onIntervalChange(it.coerceIn(1, 99)) } },
            label = { Text("每N局") },
            singleLine = true,
            modifier = Modifier.weight(0.6f)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> EnumDropdown(
    label: String,
    selected: T,
    values: List<T>,
    textOf: (T) -> String,
    onSelect: (T) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded }
    ) {
        OutlinedTextField(
            value = textOf(selected),
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .menuAnchor()
                .fillMaxWidth()
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            values.forEach { item ->
                DropdownMenuItem(
                    text = { Text(textOf(item)) },
                    onClick = {
                        onSelect(item)
                        expanded = false
                    }
                )
            }
        }
    }
}

private fun parseTime(raw: String): Pair<Int, Int>? {
    val parts = raw.trim().split(":")
    if (parts.size != 2) return null
    val h = parts[0].toIntOrNull() ?: return null
    val m = parts[1].toIntOrNull() ?: return null
    if (h !in 0..23 || m !in 0..59) return null
    return h to m
}
