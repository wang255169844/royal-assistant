package com.royalassistant.app.ui

import android.app.Application
import android.content.Intent
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.royalassistant.app.RoyalAssistantApp
import com.royalassistant.app.service.AssistantAccessibilityService
import com.royalassistant.app.service.AssistantForegroundService
import com.royalassistant.core.config.AssistantConfig
import com.royalassistant.core.config.ScreenProfile
import com.royalassistant.core.logging.LogEntry
import com.royalassistant.core.scheduler.EngineSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as RoyalAssistantApp

    val config: StateFlow<AssistantConfig> = app.configRepository.configFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AssistantConfig())

    val logs: StateFlow<List<LogEntry>> = app.logBus.entries
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val engineSnapshot: StateFlow<EngineSnapshot> = AssistantForegroundService.serviceSnapshot
        .stateIn(viewModelScope, SharingStarted.Eagerly, EngineSnapshot())

    val accessibilityConnected: StateFlow<Boolean> = AssistantAccessibilityService.connected
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _availableProfiles = MutableStateFlow(app.profileLoader.listAvailableProfileIds())
    val availableProfiles: StateFlow<List<String>> = _availableProfiles.asStateFlow()

    private val _activeProfile = MutableStateFlow(app.profileLoader.loadProfile(config.value.activeProfileId))
    val activeProfile: StateFlow<ScreenProfile> = _activeProfile.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    fun updateConfig(transform: (AssistantConfig) -> AssistantConfig) {
        viewModelScope.launch {
            val next = transform(config.value)
            app.configRepository.save(next)
            if (next.activeProfileId != _activeProfile.value.id) {
                _activeProfile.value = app.profileLoader.loadProfile(next.activeProfileId)
            }
        }
    }

    fun importProfileJson(rawJson: String) {
        val result = app.profileLoader.saveCustomProfile(rawJson)
        result.onSuccess { profile ->
            _availableProfiles.value = app.profileLoader.listAvailableProfileIds()
            _activeProfile.value = profile
            updateConfig { it.copy(activeProfileId = profile.id) }
            _statusBanner.value = "已导入并启用模板: ${profile.name}"
        }.onFailure { err ->
            _statusBanner.value = "模板 JSON 无效: ${err.message}"
        }
    }

    fun exportActiveProfileJson(): String = app.profileLoader.exportProfileJson(_activeProfile.value)

    fun exportConfigJson(): String = app.configRepository.exportJson(config.value)

    fun importConfigJson(raw: String) {
        app.configRepository.importJson(raw).onSuccess { cfg ->
            viewModelScope.launch {
                app.configRepository.save(cfg)
                _statusBanner.value = "配置已导入"
            }
        }.onFailure { err ->
            _statusBanner.value = "配置 JSON 无效: ${err.message}"
        }
    }

    fun clearLogs() = app.logBus.clear()

    fun dismissBanner() {
        _statusBanner.value = null
    }

    fun canDrawOverlays(): Boolean = Settings.canDrawOverlays(app)

    fun startProjectionService(resultCode: Int, data: Intent) {
        val intent = Intent(app, AssistantForegroundService::class.java).apply {
            action = AssistantForegroundService.ACTION_START_PROJECTION
            putExtra(AssistantForegroundService.EXTRA_RESULT_CODE, resultCode)
            putExtra(AssistantForegroundService.EXTRA_RESULT_DATA, data)
        }
        app.startForegroundService(intent)
    }

    fun stopService() {
        AssistantForegroundService.stop(app)
    }
}
