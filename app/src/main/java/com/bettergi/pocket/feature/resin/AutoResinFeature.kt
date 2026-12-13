package com.bettergi.pocket.feature.resin

import com.bettergi.pocket.input.ActionEmitter
import com.bettergi.pocket.input.ClickAction
import com.bettergi.pocket.overlay.OverlayWindowController
import com.bettergi.pocket.recognition.CaptureContent
import com.bettergi.pocket.recognition.RecognitionAssets
import com.bettergi.pocket.recognition.area.Region
import com.bettergi.pocket.settings.TriggerSettings
import com.bettergi.pocket.feature.daily.DailyStage
import com.bettergi.pocket.feature.domain.ScreenOcr
import com.bettergi.pocket.trigger.DialogueGate
import com.bettergi.pocket.trigger.FeatureTick
import com.bettergi.pocket.trigger.TriggerFeature

/**
 * 自动合成浓缩树脂。
 *
 * 规则：60 原粹 → 1 浓缩，浓缩上限 5；原粹够且浓缩没满才合成。
 * 流程（每拍一步，1.2s 冷却）：
 *  1. 看到「合成」交互提示 → 点开合成台；
 *  2. 合成界面里读顶部树脂数量；
 *  3. 选中「浓缩树脂」配方 → 点「合成」→ 点「确认」→ 回到 2；
 *  4. 不需要合成时点右上角关闭。
 *
 * 寻路到合成台暂未接入（需要一条合成台路线）；当前要求玩家已在合成台旁。
 */
class AutoResinFeature(
    private val assets: RecognitionAssets,
    private val overlay: OverlayWindowController,
    private val navigateToCraftBench: () -> Unit = {},
    private val isNavigating: () -> Boolean = { false },
    private val stopNavigate: () -> Unit = {},
    private val onFinished: () -> Unit = {},
) : TriggerFeature {

    override val key: String = "AutoResin"

    @Volatile
    private var nextActAtMs = 0L
    private var recipeSelected = false
    private var craftsThisRun = 0

    private var loggedState = false
    private var navigationStarted = false
    private var arrived = false
    private var navAttempts = 0
    private var lastNavAtMs = 0L
    private var preChecked = false
    private var mapOpenedAt = 0L
    private var screenWidth = 0
    private var screenHeight = 0
    private var craftPromptClicks = 0

    override fun isEnabled(settings: TriggerSettings): Boolean {
        val enabled = settings.screenShareEnabled && settings.autoQuestEnabled && settings.autoResinEnabled &&
            DailyStage.current == DailyStage.Stage.RESIN
        if (!enabled) {
            navigationStarted = false
            arrived = false
            navAttempts = 0
            craftsThisRun = 0
            recipeSelected = false
            loggedState = false
            preChecked = false
            mapOpenedAt = 0L
            craftPromptClicks = 0
            return false
        }
        return true
    }

    override fun onTick(tick: FeatureTick, settings: TriggerSettings, actions: ActionEmitter) {
        val content = tick.content ?: return
        if (DialogueGate.autoQuestOwnsDialogue) return
        screenWidth = tick.screenWidth
        screenHeight = tick.screenHeight
        val now = System.currentTimeMillis()
        if (now < nextActAtMs) return

        // 合成前置检查：开地图看原粹数量，不够 60 直接跳过本阶段。
        if (!preChecked) {
            performPreCheck(content, actions, now)
            return
        }

        // 正在寻路：等它结束；结束后认为已到合成台附近。
        if (isNavigating()) {
            navigationStarted = true
            return
        }
        if (navigationStarted) {
            navigationStarted = false
            arrived = true
            overlay.log("[树脂] 导航结束，寻找合成台")
        }

        if (!arrived) {
            val atBench = found(content, "CraftEntry") || found(content, "CraftButton") ||
                ScreenOcr.findText(content, ScreenOcr.CRAFT_PROMPT_ROI, "合成") != null
            if (atBench) {
                arrived = true
            } else if (navAttempts >= MAX_NAV_ATTEMPTS) {
                overlay.log("[树脂] 多次导航未到合成台，跳过合成")
                onFinished()
                return
            } else if (now - lastNavAtMs >= NAV_RETRY_MS) {
                lastNavAtMs = now
                navAttempts++
                navigationStarted = true
                overlay.log("[树脂] 前往合成台（第 $navAttempts 次）")
                navigateToCraftBench()
                nextActAtMs = now + COOLDOWN_MS
                return
            } else {
                return
            }
        }

        if (step(content, actions)) nextActAtMs = now + COOLDOWN_MS
    }

    /** 开地图读原粹树脂；不足 60 直接跳过合成阶段，够了就关地图去合成台。 */
    private fun performPreCheck(content: CaptureContent, actions: ActionEmitter, now: Long) {
        val inCraftUi = ScreenOcr.findText(content, ScreenOcr.CRAFT_UI_ROI, "合成次数", "按角色筛选") != null
        if (inCraftUi) {
            preChecked = true
            arrived = true
            loggedState = false
            return
        }
        if (mapOpenedAt == 0L) {
            if (screenWidth <= 0 || screenHeight <= 0) return
            val x = (screenWidth * 0.10f).toInt()
            val y = (screenHeight * 0.12f).toInt()
            actions.emit(ClickAction(x, y))
            mapOpenedAt = now
            overlay.log("[树脂] 打开地图检查树脂")
            nextActAtMs = now + MAP_WAIT_MS
            return
        }
        if (now - mapOpenedAt < MAP_WAIT_MS) return

        val text = ScreenOcr.lines(content, ScreenOcr.MAP_TOP_ROI).joinToString(" ") { it.text }
        val original = Regex("(\\d+)\\s*/\\s*200").find(text)?.groupValues?.get(1)?.toIntOrNull()
        closeMap(content, actions)
        preChecked = true
        mapOpenedAt = 0L
        if (original != null && original < ResinPolicy.RESIN_PER_CONDENSED) {
            overlay.log("[树脂] 地图读到原粹=$original，不足 60，跳过合成阶段")
            onFinished()
            return
        }
        if (original != null) {
            overlay.log("[树脂] 地图读到原粹=$original，满足条件，前往合成台")
        } else {
            overlay.log("[树脂] 地图未读到原粹数量，继续按原流程检查")
        }
        nextActAtMs = now + COOLDOWN_MS
    }

    private fun closeMap(content: CaptureContent, actions: ActionEmitter) {
        if (tapIfFoundTask(content, "AutoQuest", "MapClose", actions)) return
        // 没有关闭模板时按返回键区域点一下右上角
        if (screenWidth > 0 && screenHeight > 0) {
            actions.emit(ClickAction((screenWidth * 0.96f).toInt(), (screenHeight * 0.06f).toInt()))
        }
    }

    private fun step(content: CaptureContent, actions: ActionEmitter): Boolean {
        // 合成结果确认框
        if (tapIfFound(content, "ConfirmButton", actions)) {
            craftsThisRun++
            overlay.log("[树脂] 已合成 1 个（本轮 $craftsThisRun）")
            return true
        }

        // 合成界面：读数量 → 决定继续合成或关闭
        if (found(content, "CraftButton") ||
            ScreenOcr.findText(content, ScreenOcr.CRAFT_UI_ROI, "合成次数", "按角色筛选") != null
        ) {
            val scanner = OcrResinScanner(content)
            val state = scanner.scan()
            if (state == null) {
                if (!loggedState) {
                    loggedState = true
                    overlay.log("[树脂] 读不到树脂数量：${scanner.lastRawText}")
                }
                nextActAtMs = System.currentTimeMillis() + RETRY_MS
                return false
            }
            if (!loggedState) {
                loggedState = true
                overlay.log("[树脂] 当前：浓缩=${state.condensed} 原粹=${state.original}")
            }
            if (!ResinPolicy.shouldCraft(state)) {
                overlay.log("[树脂] 无需合成（浓缩=${state.condensed}，原粹=${state.original}）")
                tapIfFound(content, "CloseButton", actions)
                onFinished()
                overlay.log("[树脂] 合成阶段结束，进入下一阶段")
                return true
            }
            if (!recipeSelected) {
                if (tapIfFound(content, "CondensedRecipe", actions)) {
                    recipeSelected = true
                    overlay.log("[树脂] 选择浓缩树脂配方")
                    return true
                }
            }
            if (tapIfFound(content, "CraftButton", actions)) {
                overlay.log("[树脂] 点击合成")
                return true
            }
            return false
        }

        // 站在合成台旁：优先用 OCR 找「合成」气泡（模板受背景影响容易失配）
        val prompt = if (craftPromptClicks < MAX_CRAFT_PROMPT_CLICKS) {
            ScreenOcr.findText(content, ScreenOcr.CRAFT_PROMPT_ROI, "合成")
        } else {
            null
        }
        if (prompt != null) {
            val (px, py) = prompt.centerOnNativeCapture()
            actions.emit(ClickAction(px, py))
            craftPromptClicks++
            overlay.log("[树脂] 打开合成台（OCR，第 $craftPromptClicks 次）")
            recipeSelected = false
            loggedState = false
            return true
        }
        if (tapIfFound(content, "CraftEntry", actions)) {
            overlay.log("[树脂] 打开合成台")
            recipeSelected = false
            loggedState = false
            return true
        }
        return false
    }

    private fun tapIfFound(content: CaptureContent, name: String, actions: ActionEmitter): Boolean {
        val region = find(content, name) ?: return false
        val (x, y) = region.centerOnNativeCapture()
        actions.emit(ClickAction(x, y))
        return true
    }

    private fun tapIfFoundTask(
        content: CaptureContent,
        task: String,
        name: String,
        actions: ActionEmitter,
    ): Boolean {
        val region = try {
            content.find(assets.get(task, name, content.captureRectArea)).takeIf { it.isExist() }
        } catch (_: Exception) {
            null
        } ?: return false
        val (x, y) = region.centerOnNativeCapture()
        actions.emit(ClickAction(x, y))
        return true
    }

    private fun find(content: CaptureContent, name: String): Region? =
        runCatching {
            content.find(assets.get(TASK_NAME, name, content.captureRectArea)).takeIf { it.isExist() }
        }.getOrNull()

    private fun found(content: CaptureContent, name: String): Boolean = find(content, name) != null

    companion object {
        const val TASK_NAME = "Resin"
        const val COOLDOWN_MS = 1200L
        private const val MAP_WAIT_MS = 2200L
        private const val MAX_CRAFT_PROMPT_CLICKS = 2
        private const val RETRY_MS = 1500L
        private const val MAX_NAV_ATTEMPTS = 3
        private const val NAV_RETRY_MS = 8000L
    }
}
