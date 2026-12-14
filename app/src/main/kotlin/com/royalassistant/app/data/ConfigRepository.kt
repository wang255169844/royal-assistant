package com.royalassistant.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.royalassistant.core.config.AssistantConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.dataStore by preferencesDataStore(name = "royal_assistant_prefs")

class ConfigRepository(private val context: Context) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    private val configKey = stringPreferencesKey("assistant_config_json")

    val configFlow: Flow<AssistantConfig> = context.dataStore.data.map { prefs ->
        val raw = prefs[configKey]
        if (raw.isNullOrBlank()) {
            AssistantConfig()
        } else {
            runCatching { json.decodeFromString<AssistantConfig>(raw) }
                .getOrDefault(AssistantConfig())
        }
    }

    suspend fun getCurrent(): AssistantConfig = configFlow.first()

    suspend fun save(config: AssistantConfig) {
        val encoded = json.encodeToString(config)
        context.dataStore.edit { prefs ->
            prefs[configKey] = encoded
        }
    }

    fun exportJson(config: AssistantConfig): String = json.encodeToString(config)

    fun importJson(raw: String): Result<AssistantConfig> = runCatching {
        json.decodeFromString<AssistantConfig>(raw)
    }
}
