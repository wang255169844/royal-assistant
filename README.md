# 皇家助手 Next（纯净重构版）

基于现代 Android 架构重写的自动化助手工程骨架：完全移除广告 SDK、Root/Inject 注入壳、虚拟化容器与商业化卡密/云控模块，全部采用系统官方公开 API 与纯 Kotlin 分层设计。

## 工程结构

- `:core`（纯 Kotlin/JVM 领域与调度核心，可独立运行单元测试）
  - `config/AssistantConfig.kt`：全量业务配置（模式、战斗/卡牌策略、周期任务、部落设置、9 时段休息、守护与多账号标签）。
  - `config/TemplateRegistry.kt`：归一化 `[0..1]` 点位、区域、模板图、多点比色与 OCR 区域 Schema（`ScreenProfile`）。
  - `vision/`：`ScreenCapturer`、`TemplateMatcher`（内置纯 Kotlin `SadTemplateMatcher`，可平滑替换为 OpenCV）、`ColorMatcher`、`OcrRecognizer` 与 `VisionFacade`。
  - `input/GestureController.kt`：手势与随机抖动封装。
  - `scheduler/`：`AssistantEngine` 状态机、`RestPolicy`（支持跨午夜 9 时段休息）、`CardDeployPlanner`。
  - `logging/LogBus.kt`：UI 与悬浮窗共享的有界实时日志流。

- `:app`（Android Jetpack Compose + 官方服务层）
  - `service/AssistantAccessibilityService.kt`：基于 `AccessibilityService.dispatchGesture` 的官方点击/滑动实现。
  - `service/ScreenCaptureManager.kt`：基于 `MediaProjection` + `ImageReader` 的屏幕采集实现。
  - `service/FloatingLogOverlay.kt`：可拖拽启停控制与实时滚动日志悬浮窗。
  - `service/AssistantForegroundService.kt`：前台服务编排调度循环。
  - `vision/AndroidVisionImpl.kt`：基于本地 ML Kit 中文识别的 `MlKitOcrRecognizer` 与 `AssetTemplateProvider`（支持 `filesDir/templates/` 热覆盖 PNG）。
  - `data/ConfigRepository.kt`、`JsonProfileLoader.kt`：DataStore 持久化与 JSON 点位模板导入/导出。
  - `ui/MainActivity.kt`：Material 3 Compose 五标签页配置与日志控制台。

## 如何适配具体游戏点位与模板

1. 在 `app/src/main/assets/profiles/` 中编辑或新增归一化 JSON（参考 `default_1080x2400.json`），也可在 App 的 **“点位日志”** 标签页直接粘贴 JSON 热导入。
2. 将对应截图模板放入 `app/src/main/assets/templates/`（或在设备 `filesDir/templates/` 覆盖同名 PNG），无需修改任何调度代码。

## 构建 APK 说明

### 方式一：GitHub Actions 云端一键出包（本机无需装 Android SDK）

1. 将 `royal-assistant` 目录推送到你的 GitHub 仓库（`main` 或 `master` 分支）。
2. 打开仓库的 **Actions → Build Debug APK**（也可手动点击 **Run workflow** 触发）。
3. 构建会自动执行 `:core:test` 与 `:app:assembleDebug`，完成后在页面底部的 **Artifacts** 下载 `royal-assistant-debug-apk` 解压得到 `app-debug.apk` 安装到手机。

### 方式二：Android Studio 本地出包

- 使用 **Android Studio**（内置 JDK 17+ 与 Android SDK `compileSdk 35`）打开 `royal-assistant` 根目录，等待 Gradle Sync 完成。
- 点击菜单 **Build → Build Bundle(s) / APK(s) → Build APK(s)**，或执行：
  - `:core:test`（运行核心单测）
  - `:app:assembleDebug`（产物位于 `app/build/outputs/apk/debug/app-debug.apk`）
