package com.royalassistant.app.data

import android.content.Context
import com.royalassistant.core.config.ScreenProfile
import com.royalassistant.core.logging.LogBus
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Loads, validates, and persists configurable coordinate/template/OCR [ScreenProfile] JSON files.
 * Bundled profiles live in `assets/profiles/`; user-customized overrides live in `filesDir/profiles/`.
 */
class JsonProfileLoader(
    private val context: Context,
    private val logBus: LogBus
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    private val userProfilesDir: File
        get() = File(context.filesDir, "profiles").apply { mkdirs() }

    fun listAvailableProfileIds(): List<String> {
        val assetProfiles = context.assets.list("profiles")
            ?.filter { it.endsWith(".json") }
            ?.map { it.removeSuffix(".json") }
            .orEmpty()
        val userProfiles = userProfilesDir.listFiles()
            ?.filter { it.extension == "json" }
            ?.map { it.nameWithoutExtension }
            .orEmpty()
        return (assetProfiles + userProfiles).distinct().sorted()
    }

    fun loadProfile(profileId: String): ScreenProfile {
        val overrideFile = File(userProfilesDir, "$profileId.json")
        if (overrideFile.exists()) {
            runCatching {
                return json.decodeFromString<ScreenProfile>(overrideFile.readText())
            }.onFailure {
                logBus.warn("Profile", "自定义点位文件解析失败，回退默认配置: ${it.message}")
            }
        }

        val assetPath = "profiles/$profileId.json"
        return runCatching {
            context.assets.open(assetPath).bufferedReader().use { reader ->
                json.decodeFromString<ScreenProfile>(reader.readText())
            }
        }.getOrElse {
            logBus.warn("Profile", "未找到 $assetPath，使用内置空基准模板")
            ScreenProfile(
                id = profileId,
                name = "Fallback",
                referenceWidth = 1080,
                referenceHeight = 2400
            )
        }
    }

    fun saveCustomProfile(rawJson: String): Result<ScreenProfile> = runCatching {
        val profile = json.decodeFromString<ScreenProfile>(rawJson)
        File(userProfilesDir, "${profile.id}.json").writeText(json.encodeToString(profile))
        logBus.info("Profile", "已导入点位配置: ${profile.id} (${profile.name})")
        profile
    }

    fun exportProfileJson(profile: ScreenProfile): String = json.encodeToString(profile)
}
