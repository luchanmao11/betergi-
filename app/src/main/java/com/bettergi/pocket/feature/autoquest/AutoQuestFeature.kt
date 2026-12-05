package com.bettergi.pocket.feature.autoquest

import android.util.Log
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
 * 原神委托自动化（含每日派遣）。
 *
 * 完整流程：
 * 1. 主界面 → 派蒙菜单（MainPaimon）→ 冒险之证（Handbook）→ 委托页签（CommissionTab）
 *    → 全部接取（AcceptAll）→ 关闭面板（PanelClose）；
 * 2. 导航到凯瑟琳（复用地图追踪路线）；
 * 3. 对话（KatherineTalk/TalkContinue）→ 领取奖励（ClaimReward）；
 * 4. 重新派遣（ReDispatch）→ 选人（DispatchSelect/DispatchChar）→ 确认（DispatchConfirm）；
 * 5. 本轮结束，停止取帧，等待用户重新开关。
 *
 * 契约（对照仓库真实源码）：
 *  - [TriggerFeature]：key / isEnabled / needsFrame / onTick；
 *  - 模板匹配两段式：[RecognitionAssets.get] → [CaptureContent.find] → [Region.isExist]；
 *  - 坐标 [Region.centerOnNativeCapture]，点击 [ClickAction]。
 */
class AutoQuestFeature(
    private val assets: RecognitionAssets,
    private val overlay: OverlayWindowController,
    private val navigateToKatherine: () -> Unit,
    private val isNavigating: () -> Boolean,
    private val stopNavigate: () -> Unit,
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

    /** 本轮是否已经接取过委托（点过 AcceptAll 或面板里已经没有按钮）。 */
    private var acceptedThisRound = false
    private var panelAttempts = 0
    private var lastPanelAttemptAt = 0L
    private var needClosePanel = false

    /** 派遣阶段：0 未开始；>0 正在选人/确认。 */
    private var dispatchPhase = 0
    private var dispatchClicks = 0
    private var lastDispatchActionAt = 0L
    private var lastDispatchSeenAt = 0L

    /** 本轮闭环已完成。 */
    private var doneThisRound = false

    /** 缺失的模板名：只跳过对应步骤，不拖垮整个流程。 */
    private val missingTemplates = HashSet<String>()

    override fun isEnabled(settings: TriggerSettings): Boolean {
        val on = settings.screenShareEnabled && settings.autoQuestEnabled
        if (!on) {
            if (navigationStarted) {
                runCatching { stopNavigate() }
                overlay.log("[委托] 开关已关闭，停止本轮")
            }
            missingTemplates.clear()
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
        if (state == QuestState.DISABLED) return
        val now = System.currentTimeMillis()
        if (now < nextScanAtMs) return
        nextScanAtMs = now + SCAN_INTERVAL_MS
        if (now < nextActAtMs) return
        if (step(content, actions, now)) nextActAtMs = now + COOLDOWN_MS
    }

    private fun step(content: CaptureContent, actions: ActionEmitter, now: Long): Boolean {
        // 战斗/受击时不操作。
        if (found(content, "HpBar")) {
            state = QuestState.IN_COMBAT
            return false
        }

        // 1) 路线正在跑：等它结束。
        if (isNavigating()) {
            navigationStarted = true
            state = QuestState.NAVIGATING
            return false
        }
        if (navigationStarted) {
            navigationStarted = false
            arrived = true
            state = QuestState.IN_KATHERINE_TALK
            overlay.log("[委托] 导航结束，处理凯瑟琳对话与奖励")
        }

        // 2) 凯瑟琳侧：对话 → 领奖 → 派遣。
        if (arrived) return handleKatherineSide(content, actions, now)
        if (found(content, "KatherineTalk") || found(content, "ClaimReward") || found(content, "ReDispatch")) {
            arrived = true
            return handleKatherineSide(content, actions, now)
        }

        // 3) 打开委托面板：派蒙菜单 → 冒险之证 → 委托页签 → 全部接取。
        if (!acceptedThisRound) {
            if (found(content, "QuestPanel")) {
                state = QuestState.IN_QUEST_PANEL
                if (tapIfFound(content, "AcceptAll", actions)) {
                    acceptedThisRound = true
                    needClosePanel = true
                    overlay.log("[委托] 已接取全部委托")
                    return true
                }
                // 面板在但按钮不在：视为已经接过。
                acceptedThisRound = true
                needClosePanel = true
                return false
            }
            if (tapIfFound(content, "Handbook", actions)) {
                state = QuestState.OPENING_PANEL
                overlay.log("[委托] 打开冒险之证")
                return true
            }
            if (tapIfFound(content, "CommissionTab", actions)) {
                state = QuestState.OPENING_PANEL
                overlay.log("[委托] 切到委托页签")
                return true
            }
            if (panelAttempts < MAX_PANEL_ATTEMPTS && now - lastPanelAttemptAt >= PANEL_RETRY_MS &&
                tapIfFound(content, "MainPaimon", actions)
            ) {
                lastPanelAttemptAt = now
                panelAttempts++
                state = QuestState.OPENING_PANEL
                overlay.log("[委托] 打开派蒙菜单（第 $panelAttempts 次）")
                return true
            }
        }

        // 4) 接取完成后把面板关掉，回到主界面。
        if (needClosePanel && tapIfFound(content, "PanelClose", actions)) {
            needClosePanel = false
            overlay.log("[委托] 关闭委托面板")
            return true
        }

        // 5) 主界面：发起去凯瑟琳的导航。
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
        // 派遣选人阶段。模板可能不全：哪个识别到就连哪个，都没有才收尾。
        if (dispatchPhase > 0) {
            val selectVisible = found(content, "DispatchSelect")
            val confirmVisible = found(content, "DispatchConfirm")
            if (selectVisible || confirmVisible) lastDispatchSeenAt = now
            if (now - lastDispatchActionAt >= DISPATCH_ACTION_MS) {
                if (selectVisible) state = QuestState.DISPATCH_SELECT
                if (selectVisible && dispatchClicks < DISPATCH_SLOTS &&
                    tapIfFound(content, "DispatchChar", actions)
                ) {
                    dispatchClicks++
                    lastDispatchActionAt = now
                    overlay.log("[委托] 选择派遣角色 $dispatchClicks/$DISPATCH_SLOTS")
                    return true
                }
                if (tapIfFound(content, "DispatchConfirm", actions)) {
                    dispatchClicks = 0
                    lastDispatchActionAt = now
                    overlay.log("[委托] 确认派遣")
                    return true
                }
            }
            if (now - lastDispatchSeenAt >= DISPATCH_SETTLE_MS) {
                dispatchPhase = 0
                doneThisRound = true
                state = QuestState.FINISHED
                overlay.log("[委托] 今日委托与派遣已完成")
            }
            return false
        }

        if (found(content, "KatherineTalk")) {
            state = QuestState.IN_KATHERINE_TALK
            return tapIfFound(content, "TalkContinue", actions)
        }
        // “今日奖励已领取”出现时不再重复点领取。
        if (!found(content, "CannotReceive") && found(content, "ClaimReward")) {
            state = QuestState.CLAIM_REWARDS
            return tapIfFound(content, "ClaimReward", actions)
        }
        if (found(content, "ReDispatch")) {
            state = QuestState.RE_DISPATCH
            if (!tapIfFound(content, "ReDispatch", actions)) return false
            dispatchPhase = 1
            dispatchClicks = 0
            lastDispatchSeenAt = now
            lastDispatchActionAt = 0L
            overlay.log("[委托] 打开重新派遣")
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

    private fun resetRound() {
        navigationStarted = false
        arrived = false
        navAttempts = 0
        lastNavAtMs = 0L
        acceptedThisRound = false
        panelAttempts = 0
        lastPanelAttemptAt = 0L
        needClosePanel = false
        dispatchPhase = 0
        dispatchClicks = 0
        lastDispatchActionAt = 0L
        lastDispatchSeenAt = 0L
        doneThisRound = false
        nextActAtMs = 0L
        nextScanAtMs = 0L
    }

    companion object {
        const val TASK_NAME = "AutoQuest"
        const val COOLDOWN_MS = 1200L
        const val SCAN_INTERVAL_MS = 400L
        const val MAX_NAV_ATTEMPTS = 3
        const val MAX_PANEL_ATTEMPTS = 3
        const val DISPATCH_SLOTS = 4
        private const val NAV_RETRY_MS = 8000L
        private const val PANEL_RETRY_MS = 4000L
        private const val DISPATCH_ACTION_MS = 900L
        private const val DISPATCH_SETTLE_MS = 4000L
        private const val TAG = "BetterGI.AutoQuest"
    }
}