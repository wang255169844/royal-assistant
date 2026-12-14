package com.royalassistant.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.royalassistant.app.data.ConfigRepository
import com.royalassistant.app.data.JsonProfileLoader
import com.royalassistant.core.logging.LogBus

class RoyalAssistantApp : Application() {
    lateinit var logBus: LogBus
        private set
    lateinit var configRepository: ConfigRepository
        private set
    lateinit var profileLoader: JsonProfileLoader
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        logBus = LogBus(maxEntries = 300)
        configRepository = ConfigRepository(this)
        profileLoader = JsonProfileLoader(this, logBus)
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_RUNNING,
                "助手运行状态",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "保持截屏采集与调度引擎稳定运行"
            }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_RUNNING = "assistant_running"
        lateinit var instance: RoyalAssistantApp
            private set
    }
}
