package com.bettergi.pocket.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.PowerManager
import android.os.Looper
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import android.widget.Toast
import com.bettergi.pocket.BuildConfig
import com.bettergi.pocket.MainActivity
import com.bettergi.pocket.R
import com.bettergi.pocket.capture.CapturePermissionActivity
import com.bettergi.pocket.capture.AccessibilityFrameSource
import com.bettergi.pocket.capture.ScreenCaptureController
import com.bettergi.pocket.feature.autopick.AutoPickFeature
import com.bettergi.pocket.feature.autoskip.AutoSkipFeature
import com.bettergi.pocket.feature.autoquest.AutoQuestFeature
import com.bettergi.pocket.feature.daily.DailyExit
import com.bettergi.pocket.feature.daily.DailyStage
import com.bettergi.pocket.feature.daily.DailyStateStore
import com.bettergi.pocket.feature.daily.MonthlyCardFeature
import com.bettergi.pocket.feature.domain.AutoFightFeature
import com.bettergi.pocket.feature.domain.DomainFeature
import com.bettergi.pocket.feature.resin.AutoResinFeature
import com.bettergi.pocket.genshin.GenshinLaunchMonitor
import com.bettergi.pocket.genshin.GenshinLauncher
import com.bettergi.pocket.input.AccessibilityAutomationController
import com.bettergi.pocket.input.InputAccessibilityService
import com.bettergi.pocket.overlay.OverlayWindowController
import com.bettergi.pocket.pathing.PathingController
import com.bettergi.pocket.pathing.PathingLayout
import com.bettergi.pocket.pathing.ui.PathingWindow
import com.bettergi.pocket.pathing.PathingPreflight
import com.bettergi.pocket.pathing.executor.ScreenCaptureFrameSource
import com.bettergi.pocket.pathing.input.PassthroughTouchClient
import com.bettergi.pocket.pathing.map.MapManager
import com.bettergi.pocket.pathing.settings.PathingRouteStore
import java.io.File
import com.bettergi.pocket.pathing.tp.UnavailableBigMapUi
import com.bettergi.pocket.pathing.vision.PhoneHud
import com.bettergi.pocket.pathing.vision.UnavailablePathingVision
import com.bettergi.pocket.pathing.settings.PathingSettingsRepository
import com.bettergi.pocket.recognition.RecognitionAssets
import com.bettergi.pocket.settings.TriggerSettings
import com.bettergi.pocket.settings.TriggerSettingsRepository
import com.bettergi.pocket.feature.autoquest.plan.CommissionCatalogProvider
import com.bettergi.pocket.feature.autoquest.plan.CommissionStateStore
import com.bettergi.pocket.util.PocketLog
import com.bettergi.pocket.trigger.TriggerEngine

class TriggerForegroundService : Service() {
    private lateinit var settingsRepository: TriggerSettingsRepository
    private lateinit var captureController: ScreenCaptureController
    private lateinit var overlayController: OverlayWindowController
    private lateinit var genshinLauncher: GenshinLauncher
    private lateinit var genshinLaunchMonitor: GenshinLaunchMonitor
    private lateinit var recognitionAssets: RecognitionAssets
    private lateinit var dailyStateStore: DailyStateStore
    private val mainHandler = Handler(Looper.getMainLooper())
    private var phoneHud: PhoneHud? = null
    private lateinit var engine: TriggerEngine
    private lateinit var pathingController: PathingController
    private lateinit var pathingSettingsRepository: PathingSettingsRepository
    private lateinit var pathingRouteStore: PathingRouteStore
    private lateinit var pathingWindow: PathingWindow
    private val debugRecoveryRequested = java.util.concurrent.atomic.AtomicBoolean(false)
    private var autoQuestWasEnabled = false
    private var lastObservedSettings: TriggerSettings? = null
    private var accessibilityFrames: AccessibilityFrameSource? = null

    /** 无障碍可能晚于开机就绪：定时重试启动取帧。 */
    private val fullAutoRetry = object : Runnable {
        override fun run() {
            if (settingsRepository.get().fullAutoEnabled && accessibilityFrames?.isRunning() != true) {
                startFullAutoCapture()
            }
            mainHandler.postDelayed(this, FULL_AUTO_RETRY_MS)
        }
    }

    @Volatile
    private var requestingCapturePermission = false

    @Volatile
    private var shutDown = false

    private val settingsListener: (TriggerSettings) -> Unit = { settings ->
        if (settings.autoQuestEnabled && !autoQuestWasEnabled) {
            val state = dailyStateStore.today()
            if (state.stage == DailyStage.Stage.DONE || state.stage == DailyStage.Stage.EXIT) {
                dailyStateStore.resetToday()
                dailyStateStore.setStage(dailyStateStore.nextStage())
                PocketLog.i(TAG, "合成委托重新开启：重置今日流水线，从 " + DailyStage.current.name + " 开始")
            }
        }
        autoQuestWasEnabled = settings.autoQuestEnabled
        handleModuleToggle(settings)
        if (settings.screenShareEnabled || settings.fullAutoEnabled) {
            if (settings.fullAutoEnabled) {
                startFullAutoCapture()
            } else {
                stopFullAutoCapture()
                if (!captureController.isRunning()) requestCapturePermission()
            }
            engine.start()
        } else {
            stopScreenShare()
            if (!settings.fullAutoEnabled) stopFullAutoCapture()
        }
    }

    override fun onCreate() {
        super.onCreate()
        settingsRepository = TriggerSettingsRepository(applicationContext)
        dailyStateStore = DailyStateStore(getSharedPreferences("daily_state", MODE_PRIVATE))
        runCatching { dailyStateStore.setStage(dailyStateStore.nextStage()) }
        autoQuestWasEnabled = settingsRepository.get().autoQuestEnabled
        captureController = ScreenCaptureController(applicationContext) {
            if (settingsRepository.get().screenShareEnabled) {
                settingsRepository.setScreenShareEnabled(false)
                Toast.makeText(
                    applicationContext,
                    "屏幕共享已停止，可能被其他录制应用占用",
                    Toast.LENGTH_SHORT,
                ).show()
                if (::overlayController.isInitialized) overlayController.showCaptureInterrupted()
            }
        }
        genshinLauncher = GenshinLauncher(applicationContext)
        overlayController = OverlayWindowController(
            applicationContext,
            settingsRepository,
            genshinLauncher = genshinLauncher,
            onExit = {
                val stop = Intent(this, TriggerForegroundService::class.java).apply {
                    action = ACTION_STOP
                }
                startService(stop)
            },
        )
        genshinLaunchMonitor = GenshinLaunchMonitor(
            settingsRepository = settingsRepository,
            launcher = genshinLauncher,
            isGenshinInForeground = { InputAccessibilityService.isGenshinInForeground() },
            canAutoLaunch = { !requestingCapturePermission && !shutDown },
        )
        recognitionAssets = RecognitionAssets(applicationContext.assets)
        // 首次使用委托自动化前把内置委托库读出来（约 53 条，1.8MB），失败不影响其他功能。
        runCatching { CommissionCatalogProvider.get(applicationContext) }
        engine = TriggerEngine(
            settingsRepository = settingsRepository,
            captureController = captureController,
            features = listOf(
                AutoPickFeature(),
                MonthlyCardFeature(recognitionAssets, overlayController) { advanceMonthlyCard() },
                AutoResinFeature(
                    assets = recognitionAssets,
                    overlay = overlayController,
                    navigateToCraftBench = { goToResinRoute() },
                    isNavigating = { ::pathingController.isInitialized && pathingController.isRouteRunning() },
                    stopNavigate = { if (::pathingController.isInitialized) pathingController.stop() },
                    onFinished = { advanceResin() },
                ),
                DomainFeature(
                    assets = recognitionAssets,
                    overlay = overlayController,
                    onFinished = { advanceDomain() },
                    holdForward = { ms ->
                        if (::pathingController.isInitialized) pathingController.holdForwardFor(ms) else false
                    },
                ),
                AutoFightFeature(overlayController),
                AutoQuestFeature(
                    assets = recognitionAssets,
                    overlay = overlayController,
                    navigateToKatherine = { goToKatherineRoute() },
                    isNavigating = { ::pathingController.isInitialized && pathingController.isRouteRunning() },
                    stopNavigate = { if (::pathingController.isInitialized) pathingController.stop() },
                    catalog = runCatching { CommissionCatalogProvider.get(applicationContext) }.getOrNull(),
                    stateStore = CommissionStateStore(getSharedPreferences("commission_state", MODE_PRIVATE)),
                    onFinished = { advanceCommission() },
                ),
                AutoSkipFeature(recognitionAssets, overlayController),
            ),
            actionController = AccessibilityAutomationController(overlayController),
        )
        if (BuildConfig.PATHING_ENABLED) initializePathing()
        mainHandler.postDelayed(dailyExitWatch, DAILY_EXIT_POLL_MS)
        accessibilityFrames = AccessibilityFrameSource(applicationContext.cacheDir) { message ->
            if (::overlayController.isInitialized) overlayController.log("[全自动] $message")
        }
        captureController.attachAccessibilitySource(accessibilityFrames)
        settingsRepository.addListener(settingsListener)
        val initial = settingsRepository.get()
        PocketLog.i(TAG, "全自动检查：enabled=" + initial.fullAutoEnabled + " share=" + initial.screenShareEnabled)
        if (initial.fullAutoEnabled) {
            if (!initial.screenShareEnabled) {
                runCatching { settingsRepository.setScreenShareEnabled(true) }
            }
            mainHandler.postDelayed({ bootAutoStart() }, 1500L)
        }
        if (initial.fullAutoEnabled) {
            mainHandler.postDelayed(fullAutoRetry, FULL_AUTO_RETRY_MS)
        }
        runCatching { genshinLaunchMonitor.start() }.onFailure {
            PocketLog.w(TAG, "原神启动监视器启动失败：" + (it.message ?: it.javaClass.simpleName))
        }
    }

    private fun initializePathing() {
        pathingSettingsRepository = PathingSettingsRepository(applicationContext)
        pathingRouteStore = PathingRouteStore(applicationContext)
        phoneHud = loadPhoneHud(recognitionAssets)
        pathingController = PathingController(
            frames = ScreenCaptureFrameSource(captureController),
            partyAssets = applicationContext.assets,
            loadLayout = {
                val assets = MapManager.assets ?: error("地图资源未初始化")
                PathingLayout.load(assets)
            },
            genshinInForeground = { InputAccessibilityService.isGenshinInForeground() },
            log = { message -> overlayController.log(message) },
            onReadoutChanged = { running -> overlayController.setPathingRunning(running) },
            onStatus = { text -> overlayController.setPathingStatus(text) },
            onRouteChanged = { running ->
                overlayController.setRouteRunning(running)
                if (!running) debugRecoveryRequested.set(false)
            },
            captureSize = { captureController.capturedSize() },
            pathingSettings = { pathingSettingsRepository.get() },
            loadRoutes = { pathingRouteStore.readRoutes() },
            vision = phoneHud ?: UnavailablePathingVision,
            bigMap = phoneHud ?: UnavailableBigMapUi,
            touch = PassthroughTouchClient(overlayController),
            onProgress = { overlayController.updateProgress(it) },
            requestRecovery = { BuildConfig.DEBUG && debugRecoveryRequested.compareAndSet(true, false) },
        )
        pathingWindow = PathingWindow(
            base = this,
            store = pathingRouteStore,
            settings = pathingSettingsRepository,
            onExecute = { pathingController.startRoute() },
            onToggleReadout = { pathingController.toggleReadout() },
            isReadoutRunning = { pathingController.isReadoutRunning() },
            log = { overlayController.log(it) },
            preflight = { pathingController.preflight() },
            fix = { check -> when (check.action) {
                PathingPreflight.Action.Accessibility -> InputAccessibilityService.ensureEnabled(this)
                PathingPreflight.Action.ScreenShare -> settingsRepository.setScreenShareEnabled(true)
                null -> Unit
            } },
            isRouteRunning = { pathingController.isRouteRunning() },
            onSelectionChanged = { refreshPathingPanel() },
            onShowRunning = { overlayController.expandStatusBar() },
        )
        overlayController.onPathingStart = {
            if (!pathingRouteStore.hasSelection()) { pathingWindow.show(); true } else {
                val check = pathingController.preflight()
                if (check.ready) { pathingController.startRoute(); true }
                else { overlayController.setPathingStatus(check.reason!!); false }
            }
        }
        overlayController.onPathingOpen = { pathingWindow.show() }
        overlayController.onPathingStop = { pathingController.stop() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                startInForeground(sharing = captureController.isRunning())
                overlayController.show()
                refreshPathingPanel()
                InputAccessibilityService.promptIfDisconnected(applicationContext)
                if (intent.getBooleanExtra("boot_start", false)) {
                    PocketLog.i(TAG, "开机自启：服务已启动，等待用户授权共享屏幕")
                }
            }
            ACTION_PATHING_ROUTE -> refreshPathingPanel()
            ACTION_DEBUG_READOUT -> if (BuildConfig.DEBUG && BuildConfig.PATHING_ENABLED) {
                Log.d(TAG, "debug: start readout")
                if (!captureController.isRunning()) {
                    Log.w(TAG, "debug: screen capture is not running")
                }
                startInForeground(sharing = captureController.isRunning())
                overlayController.show()
                pathingController.startReadout()
            }
            ACTION_DEBUG_ROUTE -> if (BuildConfig.DEBUG && BuildConfig.PATHING_ENABLED) {
                val path = intent.getStringExtra(EXTRA_ROUTE_PATH)
                val file = path?.let(::File)
                Log.i(TAG, "debug route path=$path exists=${file?.isFile == true}")
                if (file == null || !file.isFile) {
                    overlayController.log("找不到路线文件：${path ?: "未指定"}")
                } else {
                    debugRecoveryRequested.set(intent.getBooleanExtra(EXTRA_DEBUG_RECOVERY, false) && !pathingController.isRouteRunning())
                    pathingRouteStore.useFile(file)
                    overlayController.log("调试路线 ${file.name}")
                    pathingController.startRoute()
                }
            }
            ACTION_DEBUG_PATHING_STOP -> if (BuildConfig.DEBUG && BuildConfig.PATHING_ENABLED) {
                Log.d(TAG, "debug: stop pathing")
                pathingController.stop()
            }
            ACTION_DEBUG_HUD -> if (BuildConfig.DEBUG && BuildConfig.PATHING_ENABLED) {
                Thread({ debugHudSnapshot() }, "HudDiagnostic").start()
            }
            ACTION_DEBUG_CAPTURE -> if (BuildConfig.DEBUG) {
                Log.d(TAG, "debug: request capture permission")
                startInForeground(sharing = captureController.isRunning())
                overlayController.show()
                requestCapturePermission()
            }
            ACTION_STOP -> {
                shutdown()
                stopSelf()
            }
            ACTION_CAPTURE_RESULT -> {
                requestingCapturePermission = false
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
                val resultData =
                    if (Build.VERSION.SDK_INT >= 33) {
                        intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(EXTRA_RESULT_DATA)
                    }
                Log.d(
                    TAG,
                    "capture result code=$resultCode data=${resultData != null} enabled=${settingsRepository.get().screenShareEnabled}",
                )
                val enabled = settingsRepository.get().screenShareEnabled
                if (!enabled && !BuildConfig.DEBUG) {
                    captureController.stop()
                    startInForeground(sharing = false)
                    return START_STICKY
                }
                if (resultData != null) {
                    startInForeground(sharing = true)
                    captureController.start(resultCode, resultData)
                    if (!enabled) {
                        // 调试入口可能绕过开关；开始捕获后补写开关，监听器此时只会启动引擎。
                        settingsRepository.setScreenShareEnabled(true)
                    }
                    engine.start()
                    InputAccessibilityService.ensureEnabled(applicationContext)
                    Log.d(TAG, "capture started running=${captureController.isRunning()}")
                } else {
                    settingsRepository.setScreenShareEnabled(false)
                }
            }
            ACTION_CAPTURE_DENIED -> {
                Log.d(TAG, "capture denied")
                requestingCapturePermission = false
                settingsRepository.setScreenShareEnabled(false)
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(dailyExitWatch)
        settingsRepository.removeListener(settingsListener)
        shutdown()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun shutdown() {
        if (shutDown) return
        shutDown = true
        InputAccessibilityService.cancelRecoverCheck()
        genshinLaunchMonitor.stop()
        if (::pathingController.isInitialized) {
            pathingController.stop()
        }
        if (::pathingWindow.isInitialized) pathingWindow.release()
        engine.release()
        captureController.stop()
        overlayController.hide()
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    private fun startFullAutoCapture() {
        val source = accessibilityFrames ?: return
        if (!InputAccessibilityService.isConnected()) {
            runCatching { overlayController.log("[全自动] 无障碍未连接，无法自动取帧") }
            InputAccessibilityService.ensureEnabled(applicationContext, "全自动模式需要无障碍权限")
            return
        }
        if (!source.isRunning()) {
            source.start()
            runCatching { overlayController.log("[全自动] 无障碍取帧已启动，无需共享屏幕") }
        }
    }

    private fun stopFullAutoCapture() {
        accessibilityFrames?.let { if (it.isRunning()) it.stop() }
    }

    /** 开机/重启后的全自动链路：亮屏 → 启动原神 → 开始取帧。 */
    private fun bootAutoStart() {
        val settings = settingsRepository.get()
        if (!settings.fullAutoEnabled) return
        if (!settings.screenShareEnabled) {
            runCatching { settingsRepository.setScreenShareEnabled(true) }
        }
        PocketLog.i(TAG, "全自动模式：开机自启，准备取帧")
        wakeScreen()
        startFullAutoCapture()
        if (InputAccessibilityService.isGenshinInForeground() != true) {
            runCatching {
                genshinLauncher.launch()
                if (::overlayController.isInitialized) overlayController.log("[全自动] 已尝试启动原神")
            }
        }
    }

    private fun wakeScreen() {
        runCatching {
            val power = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return@runCatching
            val lock = power.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                "BetterGI:AutoWake",
            )
            lock.acquire(15_000L)
        }
    }

    private fun stopScreenShare() {
        requestingCapturePermission = false
        if (::pathingController.isInitialized) {
            pathingController.stop()
        }
        engine.stop()
        captureController.stop()
        if (!shutDown) {
            startInForeground(sharing = false)
        }
    }

    /** 选到"凯瑟琳传送"路线并启动地图追踪；路线文件不存在只打日志。
     *  路线文件放 <getExternalFilesDir>/pathing-routes/katherine.route，
     *  或把下面 katherineFile 改成你那条固定路线的绝对路径即可。 */
    private fun goToKatherineRoute() {
        if (!BuildConfig.PATHING_ENABLED) {
            overlayController.log("地图追踪未启用，无法导航到凯瑟琳")
            return
        }
        PocketLog.i(TAG, "凯瑟琳导航：开始")
        if (!::pathingController.isInitialized) {
            overlayController.log("路径控制器未初始化")
            return
        }
        val routeDir = File(getExternalFilesDir(null), "pathing-routes")
        val katherineFile = File(routeDir, "katherine.route")
        val routePrefs = getSharedPreferences("autoquest_route", MODE_PRIVATE)
        val routeSource = routePrefs.getString("katherine_asset", null)
        // 内置默认地区变化时（例如从须弥改成璃月）覆盖旧的自动释放文件。
        if (!katherineFile.isFile || routeSource != KATHERINE_ROUTE_ASSET) {
            // 首次使用时从内置资源释放一条冒险家协会路线（默认须弥；换地区改常量即可）。
            try {
                routeDir.mkdirs()
                assets.open(KATHERINE_ROUTE_ASSET).use { input ->
                    katherineFile.outputStream().use { output -> input.copyTo(output) }
                }
                routePrefs.edit().putString("katherine_asset", KATHERINE_ROUTE_ASSET).apply()
                overlayController.log("已释放内置凯瑟琳路线：" + katherineFile.name)
            } catch (e: Exception) {
                overlayController.log("未找到凯瑟琳路线文件：" + katherineFile.absolutePath)
                return
            }
        }
        val check = pathingController.preflight()
        if (!check.ready) {
            PocketLog.w(TAG, "凯瑟琳导航：前置未满足 " + (check.reason ?: ""))
            overlayController.setPathingStatus(check.reason ?: "前置未满足")
            return
        }
        PocketLog.i(TAG, "凯瑟琳导航：路线 " + katherineFile.name + "，启动")
        pathingRouteStore.useFile(katherineFile)
        pathingController.startRoute()
    }

    /** 选到「合成台_璃月」路线并启动；首次自动从内置资源释放。 */
    private fun goToResinRoute() {
        if (!BuildConfig.PATHING_ENABLED) {
            overlayController.log("地图追踪未启用，无法导航到合成台")
            return
        }
        if (!::pathingController.isInitialized) {
            overlayController.log("路径控制器未初始化")
            return
        }
        val routeDir = File(getExternalFilesDir(null), "pathing-routes")
        val resinFile = File(routeDir, "resin.route")
        val prefs = getSharedPreferences("autoquest_route", MODE_PRIVATE)
        val expectedSource = RESIN_ROUTE_ASSET + "|" + RESIN_ROUTE_VERSION
        val source = prefs.getString("resin_asset", null)
        if (!resinFile.isFile || source != expectedSource) {
            try {
                routeDir.mkdirs()
                assets.open(RESIN_ROUTE_ASSET).use { input ->
                    resinFile.outputStream().use { output -> input.copyTo(output) }
                }
                prefs.edit().putString("resin_asset", expectedSource).apply()
                overlayController.log("已释放内置合成台路线：" + resinFile.name)
            } catch (e: Exception) {
                overlayController.log("未找到合成台路线：" + resinFile.absolutePath)
                return
            }
        }
        val check = pathingController.preflight()
        if (!check.ready) {
            overlayController.log("合成台导航前置未满足：" + (check.reason ?: ""))
            overlayController.setPathingStatus(check.reason ?: "前置未满足")
            return
        }
        PocketLog.i(TAG, "合成台导航：路线 " + resinFile.name + "，启动")
        pathingRouteStore.useFile(resinFile)
        pathingController.startRoute()
    }

    /** 某个模块开关关掉时，跳过对应阶段，避免流水线卡住。 */
    /** 单独打开某个模块开关时，让它立即从该阶段开始跑一遍。 */
    private fun handleModuleToggle(settings: TriggerSettings) {
        val previous = lastObservedSettings ?: run { lastObservedSettings = settings; return }
        if (settings.autoQuestEnabled && settings.screenShareEnabled) {
            val toggles = listOf(
                Triple(DailyStage.Stage.MONTHLY_CARD, "月卡", previous.autoMonthlyCardEnabled to settings.autoMonthlyCardEnabled),
                Triple(DailyStage.Stage.RESIN, "树脂", previous.autoResinEnabled to settings.autoResinEnabled),
                Triple(DailyStage.Stage.DOMAIN, "副本", previous.autoDomainEnabled to settings.autoDomainEnabled),
                Triple(DailyStage.Stage.COMMISSION, "委托", previous.autoCommissionEnabled to settings.autoCommissionEnabled),
            )
            for ((stage, label, change) in toggles) {
                val (before, after) = change
                if (!before && after) {
                    dailyStateStore.resetModule(stage)
                    dailyStateStore.setStage(stage)
                    overlayController.log("[模块] 已开启「$label」，立即执行（阶段 ${stage.name}）")
                    PocketLog.i(TAG, "模块开关：立即执行 $label")
                }
            }
        }
        lastObservedSettings = settings
    }

    private fun skipDisabledStageIfNeeded() {
        val settings = settingsRepository.get()
        if (!settings.autoQuestEnabled) return
        val stage = dailyStateStore.today().stage
        val disabled = when (stage) {
            DailyStage.Stage.MONTHLY_CARD -> !settings.autoMonthlyCardEnabled
            DailyStage.Stage.RESIN -> !settings.autoResinEnabled
            DailyStage.Stage.DOMAIN -> !settings.autoDomainEnabled
            DailyStage.Stage.COMMISSION -> !settings.autoCommissionEnabled
            else -> false
        }
        if (!disabled) return
        when (stage) {
            DailyStage.Stage.MONTHLY_CARD -> dailyStateStore.markMonthlyCard()
            DailyStage.Stage.RESIN -> dailyStateStore.markResin()
            DailyStage.Stage.DOMAIN -> dailyStateStore.markDomain()
            DailyStage.Stage.COMMISSION -> dailyStateStore.markCommission()
            else -> {}
        }
        dailyStateStore.setStage(dailyStateStore.nextStage())
        PocketLog.i(TAG, "每日流水线：模块开关关闭，跳过 " + stage.name + "，下一阶段 " + DailyStage.current.name)
    }

    private fun advanceMonthlyCard() {
        dailyStateStore.markMonthlyCard()
        dailyStateStore.setStage(dailyStateStore.nextStage())
        PocketLog.i(TAG, "每日流水线：月卡完成，下一阶段 " + DailyStage.current.name)
    }

    private fun advanceResin() {
        dailyStateStore.markResin()
        dailyStateStore.setStage(dailyStateStore.nextStage())
        PocketLog.i(TAG, "每日流水线：树脂完成，下一阶段 " + DailyStage.current.name)
    }

    private fun advanceDomain() {
        dailyStateStore.markDomain()
        dailyStateStore.setStage(dailyStateStore.nextStage())
        PocketLog.i(TAG, "每日流水线：副本完成/跳过，下一阶段 " + DailyStage.current.name)
    }

    private fun advanceCommission() {
        dailyStateStore.markCommission()
        dailyStateStore.setStage(DailyStage.Stage.EXIT)
        PocketLog.i(TAG, "每日流水线：委托完成，准备退出")
    }

    private val dailyExitWatch = object : Runnable {
        override fun run() {
            if (!settingsRepository.get().autoQuestEnabled) return
            skipDisabledStageIfNeeded()
            if (dailyStateStore.today().stage == DailyStage.Stage.EXIT) {
                DailyExit.finish()
                dailyStateStore.setStage(DailyStage.Stage.DONE)
                PocketLog.i(TAG, "每日流水线：全部完成")
            }
            mainHandler.postDelayed(this, DAILY_EXIT_POLL_MS)
        }
    }

    private fun refreshPathingPanel() {
        if (!::pathingRouteStore.isInitialized || !::pathingSettingsRepository.isInitialized) return
        overlayController.showPathing(pathingRouteStore.label(), pathingRouteStore.hasSelection())
    }

    private fun requestCapturePermission() {
        if (requestingCapturePermission) return
        requestingCapturePermission = true
        val intent = Intent(this, CapturePermissionActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
    }

    private fun startInForeground(sharing: Boolean) {
        createNotificationChannelIfNeeded()
        val notification = buildNotification(sharing)
        if (Build.VERSION.SDK_INT >= 29) {
            val serviceType =
                if (sharing) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                } else {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                }
            startForeground(NOTIFICATION_ID, notification, serviceType)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(sharing: Boolean): Notification {
        val openIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val text = if (sharing) "正在共享屏幕" else "点悬浮球可开启共享屏幕"
        return if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, NOTIFICATION_CHANNEL_ID)
                .setContentTitle("更好的原神")
                .setContentText(text)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentIntent(pendingIntent)
                .setOngoing(true)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("更好的原神")
                .setContentText(text)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentIntent(pendingIntent)
                .setOngoing(true)
                .build()
        }
    }

    /** Debug 广播仅供真机复核：不点击游戏、不改变功能开关。 */
    private fun debugHudSnapshot() {
        if (com.bettergi.pocket.pathing.TaskGate.exclusiveRunning) return
        val frame = captureController.acquireLatestBgr() ?: run {
            Log.w(TAG, "HUD diagnostic: no captured frame")
            return
        }
        try {
            val assets = recognitionAssets
            val source = com.bettergi.pocket.pathing.map.AndroidMapAssetSource(applicationContext.assets)
            val layout = PathingLayout.load(source)
            val hud = phoneHud ?: error("HUD 模板未加载")
            val geometry = com.bettergi.pocket.recognition.area.GameUiCalibration.current
            val report = org.json.JSONObject()
                .put("geometry", geometry.toString())
                .put("mainUi", hud.isInMainUi(frame.bgr))
                .put("bigMap", hud.isInBigMap(frame.bgr))
                .put("closeButton", hud.closeButton(frame.bgr).toString())
                .put("zoom", hud.zoomLevel(frame.bgr))
                .put("miniMap", layout.miniMap?.let {
                    com.bettergi.pocket.pathing.minimap.MiniMapLocator(it).nativeRect(frame.width, frame.height)
                }.toString())
            com.bettergi.pocket.recognition.CaptureContent.fromBgr(frame.bgr.clone(), frame.width, frame.height).use { content ->
                report.put("dialogue", com.bettergi.pocket.feature.autoskip.isDialogueScene(content, assets))
                val icon = assets.get("AutoSkip", "ChatIcon", content.captureRectArea)
                report.put("chatIcons", content.findMulti(icon).map { it.centerOnNativeCapture().toString() }.toString())
            }
            if (report.optBoolean("mainUi")) {
                val catalog = com.bettergi.pocket.pathing.party.AvatarCatalog.load(applicationContext.assets)
                com.bettergi.pocket.pathing.party.NcnnAvatarClassifier(applicationContext.assets, catalog).use { classifier ->
                    report.put("party", com.bettergi.pocket.pathing.party.PartyRecognition(layout, classifier)
                        .recognize(frame.bgr)?.visible?.map { "${it.avatar.name}:${it.bounds}" }.toString())
                }
            }
            val dir = File(getExternalFilesDir(null), "hud-diagnostic").apply { mkdirs() }
            org.opencv.imgcodecs.Imgcodecs.imwrite(File(dir, "screen.png").absolutePath, frame.bgr)
            File(dir, "report.json").writeText(report.toString(2), Charsets.UTF_8)
            Log.i(TAG, "HUD diagnostic: $report")
        } catch (e: Exception) {
            Log.e(TAG, "HUD diagnostic failed", e)
        } finally { frame.bgr.release() }
    }

    private fun loadPhoneHud(recognitionAssets: RecognitionAssets): PhoneHud? {
        return try {
            val source = MapManager.assets ?: return null
            PhoneHud.load(applicationContext.assets, PathingLayout.load(source), recognitionAssets)
        } catch (e: Exception) {
            Log.w(TAG, "地图追踪界面模板没有加载", e)
            null
        }
    }

    private fun createNotificationChannelIfNeeded() {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = getSystemService(NotificationManager::class.java)
        val existing = manager.getNotificationChannel(NOTIFICATION_CHANNEL_ID)
        if (existing != null) return
        val channel = NotificationChannel(
            NOTIFICATION_CHANNEL_ID,
            "BetterGIPocket",
            NotificationManager.IMPORTANCE_LOW,
        )
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val ACTION_START = "com.bettergi.pocket.action.START"
        const val ACTION_STOP = "com.bettergi.pocket.action.STOP"
        const val ACTION_CAPTURE_RESULT = "com.bettergi.pocket.action.CAPTURE_RESULT"
        const val ACTION_CAPTURE_DENIED = "com.bettergi.pocket.action.CAPTURE_DENIED"
        const val ACTION_PATHING_ROUTE = "com.bettergi.pocket.action.PATHING_ROUTE"

        /** 内置凯瑟琳路线：assets/pathing/autoquest/ 下的冒险家协会路线。 */
        private const val DAILY_EXIT_POLL_MS = 2000L
        private const val FULL_AUTO_RETRY_MS = 3000L
        private const val KATHERINE_ROUTE_ASSET = "pathing/autoquest/冒险家协会_璃月.json"
        private const val RESIN_ROUTE_ASSET = "pathing/autoquest/合成台_璃月.json"
        /** 修改内置路线后递增，强制覆盖旧的自动释放文件。 */
        private const val RESIN_ROUTE_VERSION = "approx"

        /** 仅 Debug：ADB 广播直接启动坐标显示/停止，便于真机回归。 */
        const val ACTION_DEBUG_READOUT = "com.bettergi.pocket.debug.PATHING_READOUT"
        const val ACTION_DEBUG_PATHING_STOP = "com.bettergi.pocket.debug.PATHING_STOP"
        const val ACTION_DEBUG_HUD = "com.bettergi.pocket.action.DEBUG_HUD"
        const val ACTION_DEBUG_CAPTURE = "com.bettergi.pocket.debug.CAPTURE"
        const val ACTION_DEBUG_ROUTE = "com.bettergi.pocket.debug.PATHING_ROUTE"
        const val EXTRA_DEBUG_RECOVERY = "force_recovery"
        const val EXTRA_ROUTE_PATH = "extra_route_path"

        private const val TAG = "BetterGIPocket"

        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"

        private const val NOTIFICATION_CHANNEL_ID = "bettergi_pocket_trigger"
        private const val NOTIFICATION_ID = 1001
    }
}
