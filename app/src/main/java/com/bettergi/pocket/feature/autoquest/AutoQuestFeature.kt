package com.bettergi.pocket.feature.autoquest

import android.util.Log
import com.bettergi.pocket.feature.autoquest.plan.CommissionCatalog
import com.bettergi.pocket.feature.autoquest.plan.CommissionPanelScanner
import com.bettergi.pocket.feature.autoquest.plan.CommissionStateStore
import com.bettergi.pocket.feature.daily.DailyStage
import com.bettergi.pocket.trigger.DialogueGate
import com.bettergi.pocket.trigger.screenBottomCenter
import com.bettergi.pocket.input.ActionEmitter
import com.bettergi.pocket.input.ClickAction
import com.bettergi.pocket.overlay.OverlayWindowController
import com.bettergi.pocket.overlay.OverlayWindowController.LogLevel
import com.bettergi.pocket.recognition.CaptureContent
import com.bettergi.pocket.recognition.RecognitionAssets
import com.bettergi.pocket.recognition.area.Region
import com.bettergi.pocket.settings.TriggerSettings
import com.bettergi.pocket.trigger.FeatureTick
import com.bettergi.pocket.trigger.TriggerFeature

/**
 * 原神每日委托（含派遣）自动化。
 *
 * 移动端实机结论：每日委托登录后就是「已接取」状态，任务面板里只有追踪，
 * 没有桌面版 F1 冒险之证里的「全部接取」；真正的领奖/派遣都在凯瑟琳对话里。
 * 因此流程简化为：
 *
 * 1. 主界面 → 寻路到凯瑟琳；
 * 2. 对话里点「领取奖励」图标（DailyReward）→ 直到出现「今日奖励已领取」（CannotReceive）；
 * 3. 点「探索派遣」图标（Explore）→ 选人（DispatchChar）→ 确认（DispatchConfirm）；
 * 4. 本轮完成，停止取帧。
 *
 * 三个对话图标模板取自 BetterGI 的 AutoSkip Assets（1920×1080 基准），
 * 领取/派遣的可选文字模板取自 bettergi-scripts-list。
 */
class AutoQuestFeature(
    private val assets: RecognitionAssets,
    private val overlay: OverlayWindowController,
    private val navigateToKatherine: () -> Unit,
    private val isNavigating: () -> Boolean,
    private val stopNavigate: () -> Unit,
    /** 内置委托库；为空时只记日志、不做匹配。 */
    private val catalog: CommissionCatalog? = null,
    private val stateStore: CommissionStateStore? = null,
    private val onFinished: () -> Unit = {},
) : TriggerFeature {

    override val key: String = "AutoQuest"

    @Volatile
    private var state: QuestState = QuestState.IDLE
    @Volatile
    private var nextActAtMs: Long = 0L
    @Volatile
    private var nextScanAtMs: Long = 0L

    private var navigationStarted = false
    private var arrived = false
    private var navAttempts = 0
    private var lastNavAtMs = 0L

    /** 派遣阶段：0 未开始；>0 正在选人/确认。 */
    private var dispatchPhase = 0
    private var lastDispatchActionAt = 0L
    private var lastDispatchSeenAt = 0L

    private var doneThisRound = false

    @Volatile
    private var lastBookScanAtMs = 0L
    private var katherineDialogueOpen = false
    private var lastPromptClickAtMs = 0L
    private var lastScreenWidth = 0
    private var lastScreenHeight = 0

    /** 缺失的模板名：只跳过对应步骤，不拖垮整个流程。 */
    private val missingTemplates = HashSet<String>()

    override fun isEnabled(settings: TriggerSettings): Boolean {
        val on = settings.screenShareEnabled && settings.autoQuestEnabled && settings.autoCommissionEnabled &&
            DailyStage.current == DailyStage.Stage.COMMISSION
        if (!on) {
            if (navigationStarted) {
                runCatching { stopNavigate() }
                overlay.log("[委托] 开关已关闭，停止本轮")
            }
            missingTemplates.clear()
            DialogueGate.autoQuestOwnsDialogue = false
            resetRound()
            state = QuestState.IDLE
            return false
        }
        return true
    }

    override fun needsFrame(settings: TriggerSettings): Boolean =
        isEnabled(settings) && !doneThisRound

    override fun onTick(tick: FeatureTick, settings: TriggerSettings, actions: ActionEmitter) {
        val content = tick.content ?: return
        lastScreenWidth = tick.screenWidth
        lastScreenHeight = tick.screenHeight
        val now = System.currentTimeMillis()
        if (now < nextScanAtMs) return
        nextScanAtMs = now + SCAN_INTERVAL_MS
        if (now < nextActAtMs) return
        if (step(content, actions, now)) nextActAtMs = now + COOLDOWN_MS
    }

    private fun step(content: CaptureContent, actions: ActionEmitter, now: Long): Boolean {
        // 冒险之证「委托」页打开时，先做一次列表识别，验证 OCR 与委托库匹配。
        if (found(content, "CommissionPanel")) {
            if (now - lastBookScanAtMs >= BOOK_SCAN_INTERVAL_MS) {
                lastBookScanAtMs = now
                val entries = CommissionPanelScanner.scanBook(content)
                val supported = entries.count { catalog?.planFor(it.name) != null }
                overlay.log(
                    "[委托] 识别到 ${entries.size} 个委托，可自动 $supported 个：" +
                        entries.joinToString("、") { it.name },
                )
            }
            return false
        }

        if (found(content, "HpBar")) {
            state = QuestState.IN_COMBAT
            return false
        }

        if (isNavigating()) {
            navigationStarted = true
            state = QuestState.NAVIGATING
            return false
        }
        if (navigationStarted) {
            navigationStarted = false
            arrived = true
            DialogueGate.autoQuestOwnsDialogue = true
            logTodayState()
            overlay.log("[委托] 已到凯瑟琳附近")
        }

        if (arrived) return handleKatherineSide(content, actions, now)

        if (found(content, "DailyReward") || found(content, "Explore") || found(content, "ClaimReward") ||
            found(content, "CannotReceive") || found(content, "DispatchPanel") ||
            found(content, "KatherinePrompt")
        ) {
            arrived = true
            DialogueGate.autoQuestOwnsDialogue = true
            state = QuestState.IN_KATHERINE_TALK
            return handleKatherineSide(content, actions, now)
        }

        if (found(content, "MainUi") && navAttempts < MAX_NAV_ATTEMPTS) {
            if (now - lastNavAtMs < NAV_RETRY_MS) return false
            lastNavAtMs = now
            navAttempts++
            state = QuestState.NAVIGATING
            overlay.log("[委托] 前往凯瑟琳（第 $navAttempts 次）")
            navigateToKatherine()
            return true
        }
        return false
    }

    private fun handleKatherineSide(content: CaptureContent, actions: ActionEmitter, now: Long): Boolean {
        // 通过历练点兑换委托奖励会弹确认框：确认领取。
        if (tapIfFound(content, "ClaimConfirm", actions)) {
            stateStore?.markRewardClaimed()
            logTodayState()
            overlay.log("[委托] 确认领取委托奖励")
            return true
        }

        // 探索派遣：领奖 → 再次派遣（沿用上次队伍）→ 确认。
        if (dispatchPhase > 0) {
            val panelVisible = found(content, "DispatchPanel")
            val confirmVisible = found(content, "DispatchConfirm")
            val againVisible = found(content, "DispatchAgain")
            val claimAllVisible = found(content, "ClaimAll")
            if (panelVisible || confirmVisible || againVisible || claimAllVisible) {
                lastDispatchSeenAt = now
                state = QuestState.DISPATCH_SELECT
            }
            if (now - lastDispatchActionAt >= DISPATCH_ACTION_MS) {
                if (tapIfFound(content, "DispatchAgain", actions)) {
                    lastDispatchActionAt = now
                    overlay.log("[委托] 再次派遣")
                    return true
                }
                if (tapIfFound(content, "ClaimAll", actions)) {
                    lastDispatchActionAt = now
                    overlay.log("[委托] 领取全部派遣奖励")
                    return true
                }
                if (tapIfFound(content, "DispatchConfirm", actions)) {
                    lastDispatchActionAt = now
                    stateStore?.markDispatched()
                    overlay.log("[委托] 确认派遣（已记录）")
                    return true
                }
            }
            if (now - lastDispatchSeenAt >= DISPATCH_SETTLE_MS) {
                dispatchPhase = 0
                doneThisRound = true
                katherineDialogueOpen = false
                state = QuestState.FINISHED
                DialogueGate.autoQuestOwnsDialogue = false
                logTodayState()
                overlay.log("[委托] 今日委托与派遣已完成")
                onFinished()
            }
            return false
        }

        // 领奖：先点对话里的「领取奖励」图标；出现「今日奖励已领取」后不再点。
        if (!found(content, "CannotReceive")) {
            if (tapIfFound(content, "DailyReward", actions)) {
                state = QuestState.CLAIM_REWARDS
                return true
            }
            if (tapIfFound(content, "ClaimReward", actions)) {
                state = QuestState.CLAIM_REWARDS
                return true
            }
        }

        // 探索派遣：点对话里的「探索派遣」图标。
        if (tapIfFound(content, "Explore", actions)) {
            state = QuestState.RE_DISPATCH
            dispatchPhase = 1
                lastDispatchSeenAt = now
            lastDispatchActionAt = 0L
            overlay.log("[委托] 打开探索派遣")
            return true
        }

        // 还没进对话：点凯瑟琳头顶的交互气泡（只点一次）。
        if (!katherineDialogueOpen && tapIfFound(content, "KatherinePrompt", actions)) {
            state = QuestState.IN_KATHERINE_TALK
            katherineDialogueOpen = true
            lastPromptClickAtMs = now
            overlay.log("[委托] 点击凯瑟琳")
            return true
        }

        // 对话里没有目标选项时，点屏幕下方推进旁白（与自动对话的快速跳过一致）。
        if (katherineDialogueOpen && now - lastPromptClickAtMs > PROMPT_GRACE_MS &&
            lastScreenWidth > 0 && lastScreenHeight > 0
        ) {
            val (x, y) = screenBottomCenter(lastScreenWidth, lastScreenHeight)
            actions.emit(ClickAction(x, y))
            overlay.log("[委托] 对话继续 ($x, $y)")
            return true
        }

        // 部分界面用「重新派遣」按钮。
        if (tapIfFound(content, "ReDispatch", actions)) {
            state = QuestState.RE_DISPATCH
            dispatchPhase = 1
                lastDispatchSeenAt = now
            lastDispatchActionAt = 0L
            overlay.log("[委托] 重新派遣")
            return true
        }

        return false
    }

    private fun tapIfFound(content: CaptureContent, name: String, actions: ActionEmitter): Boolean {
        val r = find(content, name) ?: return false
        val (x, y) = r.centerOnNativeCapture()
        actions.emit(ClickAction(x, y))
        overlay.log("[委托] 点击 $name ($x, $y)")
        return true
    }

    /** 两段式匹配：先取 RecognitionObject，再 find 出 Region，最后用 isExist() 判命中。 */
    private fun find(content: CaptureContent, name: String): Region? {
        if (name in missingTemplates) return null
        return try {
            content.find(assets.get(TASK_NAME, name, content.captureRectArea)).takeIf { it.isExist() }
        } catch (e: Exception) {
            missingTemplates.add(name)
            Log.e(TAG, "AutoQuest template unavailable: $name", e)
            overlay.log(
                "[委托] 模板缺失或配置有误（$name），已跳过该步骤；补齐 assets/recognition/AutoQuest 后重开开关",
                LogLevel.Warning,
            )
            null
        }
    }

    private fun found(content: CaptureContent, name: String): Boolean = find(content, name) != null

    private fun logTodayState() {
        val today = stateStore?.today() ?: return
        overlay.log(
            "[委托] 状态：日期=${today.date} 奖励已领=${today.rewardClaimed} " +
                "派遣已做=${today.dispatched} 完成数=${today.completed}",
        )
    }

    private fun resetRound() {
        navigationStarted = false
        arrived = false
        navAttempts = 0
        lastNavAtMs = 0L
        dispatchPhase = 0
        lastDispatchActionAt = 0L
        lastDispatchSeenAt = 0L
        doneThisRound = false
        katherineDialogueOpen = false
        DialogueGate.autoQuestOwnsDialogue = false
        nextActAtMs = 0L
        nextScanAtMs = 0L
    }

    companion object {
        private const val PROMPT_GRACE_MS = 2500L
        const val TASK_NAME = "AutoQuest"
        const val COOLDOWN_MS = 1200L
        const val SCAN_INTERVAL_MS = 400L
        const val MAX_NAV_ATTEMPTS = 3
        private const val NAV_RETRY_MS = 8000L
        private const val DISPATCH_ACTION_MS = 900L
        private const val DISPATCH_SETTLE_MS = 4000L
        private const val BOOK_SCAN_INTERVAL_MS = 5000L
        private const val TAG = "BetterGI.AutoQuest"
    }
}