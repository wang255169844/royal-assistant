package com.royalassistant.app.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.royalassistant.app.RoyalAssistantApp
import com.royalassistant.app.ui.MainActivity
import com.royalassistant.app.vision.AssetTemplateProvider
import com.royalassistant.app.vision.MlKitOcrRecognizer
import com.royalassistant.core.config.AssistantConfig
import com.royalassistant.core.config.ScreenProfile
import com.royalassistant.core.scheduler.AssistantEngine
import com.royalassistant.core.scheduler.EngineSnapshot
import com.royalassistant.core.vision.VisionFacade
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class AssistantForegroundService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var captureManager: ScreenCaptureManager
    private lateinit var overlay: FloatingLogOverlay
    private lateinit var engine: AssistantEngine

    @Volatile
    private var latestConfig = AssistantConfig()

    @Volatile
    private var latestProfile = ScreenProfile("default_1080x2400", "Default", 1080, 2400)

    override fun onCreate() {
        super.onCreate()
        val app = RoyalAssistantApp.instance
        captureManager = ScreenCaptureManager(this)

        val gesture = AssistantAccessibilityService.currentInstance
            ?: FallbackNoOpGestureController(app.logBus)

        val vision = VisionFacade(
            capturer = captureManager,
            templateProvider = AssetTemplateProvider(this),
            ocrRecognizer = MlKitOcrRecognizer()
        )

        engine = AssistantEngine(
            vision = vision,
            gesture = gesture,
            logBus = app.logBus
        )

        overlay = FloatingLogOverlay(
            context = this,
            onToggleRun = {
                if (engine.snapshot.value.running) {
                    engine.stop("悬浮窗点击停止")
                } else {
                    startEngineLoop()
                }
            },
            onCloseOverlay = {
                stopSelf()
            }
        )

        observeStreams(app)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startAsForeground()

        when (intent?.action) {
            ACTION_START_PROJECTION -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
                @Suppress("DEPRECATION")
                val data: Intent? = intent.getParcelableExtra(EXTRA_RESULT_DATA)
                val metrics = resources.displayMetrics
                if (data != null) {
                    captureManager.start(
                        resultCode = resultCode,
                        data = data,
                        width = metrics.widthPixels,
                        height = metrics.heightPixels,
                        densityDpi = metrics.densityDpi
                    )
                    RoyalAssistantApp.instance.logBus.info("Capture", "录屏通道已就绪 (${metrics.widthPixels}x${metrics.heightPixels})")
                }
                if (latestConfig.guard.showFloatingLog) {
                    overlay.show()
                }
                startEngineLoop()
            }
            ACTION_SHOW_OVERLAY -> {
                overlay.show()
            }
            ACTION_STOP_ENGINE -> {
                engine.stop("用户停止")
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun startEngineLoop() {
        val accessibility = AssistantAccessibilityService.currentInstance
        if (accessibility == null) {
            RoyalAssistantApp.instance.logBus.warn("Service", "无障碍服务未开启，请先前往系统设置启用")
            return
        }
        if (!captureManager.isReady) {
            RoyalAssistantApp.instance.logBus.warn("Service", "截屏权限未授权，请从主界面点击“授权并启动”")
            return
        }

        engine.stop("重新初始化")
        val app = RoyalAssistantApp.instance
        val vision = VisionFacade(
            capturer = captureManager,
            templateProvider = AssetTemplateProvider(this),
            ocrRecognizer = MlKitOcrRecognizer()
        )
        engine = AssistantEngine(
            vision = vision,
            gesture = accessibility,
            logBus = app.logBus
        )
        serviceScope.launch {
            engine.snapshot.collectLatest { snap ->
                _serviceSnapshot.value = snap
                overlay.updateSnapshot(snap, latestConfig.guard.showBattleCounter)
            }
        }
        engine.start(
            scope = serviceScope,
            configProvider = { latestConfig },
            profileProvider = { latestProfile }
        )
    }

    private fun observeStreams(app: RoyalAssistantApp) {
        serviceScope.launch {
            app.configRepository.configFlow.collectLatest { cfg ->
                latestConfig = cfg
                latestProfile = app.profileLoader.loadProfile(cfg.activeProfileId)
                if (!cfg.guard.showFloatingLog) {
                    overlay.hide()
                }
            }
        }
        serviceScope.launch {
            app.logBus.entries.collectLatest { logs ->
                overlay.updateLogs(logs)
            }
        }
    }

    private fun startAsForeground() {
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification: Notification = NotificationCompat.Builder(this, RoyalAssistantApp.CHANNEL_RUNNING)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("皇家助手 Next 运行中")
            .setContentText("点击返回控制台或通过悬浮窗控制")
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    override fun onDestroy() {
        engine.stop("服务退出")
        overlay.hide()
        captureManager.stop()
        serviceScope.cancel()
        _serviceSnapshot.value = EngineSnapshot()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private class FallbackNoOpGestureController(
        private val logBus: com.royalassistant.core.logging.LogBus
    ) : com.royalassistant.core.input.GestureController {
        override suspend fun tap(x: Int, y: Int, durationMs: Long): Boolean {
            logBus.warn("Gesture", "无障碍未连接，跳过点击 ($x, $y)")
            return false
        }

        override suspend fun swipe(startX: Int, startY: Int, endX: Int, endY: Int, durationMs: Long) = false
        override suspend fun pressBack() = false
        override suspend fun launchPackage(packageName: String) = false
    }

    companion object {
        const val ACTION_START_PROJECTION = "com.royalassistant.action.START_PROJECTION"
        const val ACTION_SHOW_OVERLAY = "com.royalassistant.action.SHOW_OVERLAY"
        const val ACTION_STOP_ENGINE = "com.royalassistant.action.STOP_ENGINE"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        private const val NOTIFICATION_ID = 1001

        private val _serviceSnapshot = MutableStateFlow(EngineSnapshot())
        val serviceSnapshot: StateFlow<EngineSnapshot> = _serviceSnapshot.asStateFlow()

        fun stop(context: Context) {
            context.startService(Intent(context, AssistantForegroundService::class.java).apply {
                action = ACTION_STOP_ENGINE
            })
        }
    }
}
