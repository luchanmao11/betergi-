package com.bettergi.pocket.feature.domain

import com.bettergi.pocket.feature.daily.DailyStage
import com.bettergi.pocket.input.ActionEmitter
import com.bettergi.pocket.input.ClickAction
import com.bettergi.pocket.input.SwipeAction
import com.bettergi.pocket.overlay.OverlayWindowController
import com.bettergi.pocket.recognition.CaptureContent
import com.bettergi.pocket.recognition.IntRect
import com.bettergi.pocket.recognition.RecognitionAssets
import com.bettergi.pocket.recognition.area.Region
import com.bettergi.pocket.settings.TriggerSettings
import com.bettergi.pocket.trigger.FeatureTick
import com.bettergi.pocket.trigger.TriggerFeature
import com.bettergi.pocket.util.PocketLog

/**
 * 自动副本完整流程：
 *
 * 冒险之证 → 秘境页 → 第一行模板「逆悬的冰河」→ 点击
 *  → 右侧定位图钉（传送引导）→ 点击
 *  → 地图详情「传送」（真实传送）→ 点击 → 传送加载
 *  → 副本门口交互气泡 → 单人挑战 → 开始挑战 → 等加载
 *  → 「启动」→ 战斗（AutoFight）→ 领奖（浓缩树脂）→ 继续挑战 ×3 / 退出
 *
 * 任一模板缺失/超时都会打日志并跳过本阶段，不阻塞流水线。
 */
class DomainFeature(
    private val assets: RecognitionAssets,
    private val overlay: OverlayWindowController,
    private val rounds: Int = 3,
    private val onFinished: () -> Unit = {},
    private val holdForward: (Long) -> Boolean = { false },
) : TriggerFeature {

    override val key: String = "Domain"

    private enum class Phase {
        OPEN_BOOK, SHELF, LIST, PIN, TELEPORT_BTN, LOADING, WALK_GATE, GATE,
        SOLO, CONFIRM, WALK_BATTLE, BATTLE_LOAD, START, CLAIM, DONE, SKIP,
    }

    private var phase: Phase = Phase.OPEN_BOOK
    private var nextActAtMs = 0L
    private var tries = 0
    private var roundsDone = 0
    private var screenWidth = 0
    private var screenHeight = 0

    override fun isEnabled(settings: TriggerSettings): Boolean =
        settings.screenShareEnabled && settings.autoQuestEnabled && settings.autoDomainEnabled &&
            DailyStage.current == DailyStage.Stage.DOMAIN

    override fun onTick(tick: FeatureTick, settings: TriggerSettings, actions: ActionEmitter) {
        val content = tick.content ?: return
        screenWidth = tick.screenWidth
        screenHeight = tick.screenHeight
        val now = System.currentTimeMillis()
        if (now < nextActAtMs) return

        when (phase) {
            Phase.OPEN_BOOK -> openBook(content, actions, now)
            Phase.SHELF -> openDomainShelf(content, actions, now)
            Phase.LIST -> findDomainRow(content, actions, now)
            Phase.PIN -> clickPin(content, actions, now)
            Phase.TELEPORT_BTN -> clickRealTeleport(content, actions, now)
            Phase.LOADING -> waitPhase(now, Phase.WALK_GATE, TELEPORT_LOAD_MS, "传送加载")
            Phase.WALK_GATE -> walkForward(actions, now, Phase.GATE, "传送后向前走几步")
            Phase.GATE -> clickGate(content, actions, now)
            Phase.SOLO -> clickSolo(content, actions, now)
            Phase.CONFIRM -> clickConfirm(content, actions, now)
            Phase.WALK_BATTLE -> walkForward(actions, now, Phase.BATTLE_LOAD, "进本后向前走几步")
            Phase.BATTLE_LOAD -> waitPhase(now, Phase.START, BATTLE_LOAD_MS, "战斗加载")
            Phase.START -> clickStartBattle(content, actions, now)
            Phase.CLAIM -> handleClaim(content, actions, now)
            Phase.DONE, Phase.SKIP -> Unit
        }
    }

    private fun openBook(content: CaptureContent, actions: ActionEmitter, now: Long) {
        if (tapIfFoundTask(content, "AutoQuest", "BookEntry", actions)) {
            overlay.log("[副本] 打开冒险之证")
            nextActAtMs = now + UI_WAIT_MS
            phase = Phase.SHELF
            return
        }
        if (ScreenOcr.findExact(content, ScreenOcr.BOOK_NAV_ROI, "秘境") != null) {
            phase = Phase.SHELF
            return
        }
        bumpOrSkip(now, "找不到冒险之证入口")
    }

    private fun openDomainShelf(content: CaptureContent, actions: ActionEmitter, now: Long) {
        val nav = ScreenOcr.findExact(content, ScreenOcr.BOOK_NAV_ROI, "秘境")
            ?: ScreenOcr.findText(content, ScreenOcr.BOOK_NAV_ROI, "秘境")
        if (nav != null) {
            tapRegion(nav, actions)
            overlay.log("[副本] 打开秘境页")
            nextActAtMs = now + UI_WAIT_MS
            phase = Phase.LIST
            return
        }
        bumpOrSkip(now, "找不到秘境页签")
    }

    private fun findDomainRow(content: CaptureContent, actions: ActionEmitter, now: Long) {
        val row = ScreenOcr.findText(content, ScreenOcr.BOOK_LIST_ROI, DOMAIN_NAME, "影蚀", "遗伤")
        if (row == null && tries == 0) {
            PocketLog.i(TAG, "秘境列表 OCR：" + ScreenOcr.dumpLines(content, ScreenOcr.BOOK_LIST_ROI))
        }
        if (row != null) {
            tapRegion(row, actions)
            overlay.log("[副本] OCR 选中 $DOMAIN_NAME")
            nextActAtMs = now + UI_WAIT_MS
            phase = Phase.PIN
            return
        }
        // 识别不到名字时：只要列表已经加载，直接选第一个秘境（固定第一行位置）。
        val listReady = ScreenOcr.findText(
            content, ScreenOcr.BOOK_LIST_ROI, "概率掉落", "圣遗物", "至冬", "蒙德", "挪德卡莱",
        ) != null
        if (listReady) {
            actions.emit(
                ClickAction(
                    (screenWidth * FIRST_ROW_X).toInt(),
                    (screenHeight * FIRST_ROW_Y).toInt(),
                ),
            )
            overlay.log("[副本] 选择第一个秘境")
            nextActAtMs = now + UI_WAIT_MS
            phase = Phase.PIN
            return
        }
        if (tries < MAX_SCROLL) {
            tries++
            val x = (screenWidth * 0.5f).toInt()
            // 前两次向下滑回到列表顶部，之后向上滑继续往下找
            val down = tries <= 2
            actions.emit(
                SwipeAction(
                    x1 = x, y1 = if (down) (screenHeight * 0.32f).toInt() else (screenHeight * 0.72f).toInt(),
                    x2 = x, y2 = if (down) (screenHeight * 0.72f).toInt() else (screenHeight * 0.32f).toInt(),
                    durationMs = 400,
                ),
            )
            nextActAtMs = now + SCROLL_WAIT_MS
            return
        }
        skipStage("秘境列表里找不到 $DOMAIN_NAME")
    }

    /** 第一行右侧定位图钉 = 传送引导按钮。 */
    private fun clickPin(content: CaptureContent, actions: ActionEmitter, now: Long) {
        val pins = findMulti(content, "DomainTeleportPin")
        val top = pins.minByOrNull { it.y }
        if (top != null) {
            tapRegion(top, actions)
            overlay.log("[副本] 点击传送引导")
            nextActAtMs = now + UI_WAIT_MS
            phase = Phase.TELEPORT_BTN
            return
        }
        bumpOrSkip(now, "找不到传送引导图钉")
    }

    /** 地图详情页底部的真实「传送」按钮。 */
    private fun clickRealTeleport(content: CaptureContent, actions: ActionEmitter, now: Long) {
        if (tapIfFound(content, "DomainTeleportReal", actions)) {
            overlay.log("[副本] 点击真实传送")
            nextActAtMs = now + UI_WAIT_MS
            phase = Phase.LOADING
            return
        }
        val ocr = ScreenOcr.findText(content, FULL_ROI, "传送")
        if (ocr != null) {
            tapRegion(ocr, actions)
            overlay.log("[副本] 点击真实传送（OCR）")
            nextActAtMs = now + UI_WAIT_MS
            phase = Phase.LOADING
            return
        }
        bumpOrSkip(now, "找不到真实传送按钮")
    }

    /** 副本门口的交互气泡（「逆悬的冰河」）。 */
    private fun clickGate(content: CaptureContent, actions: ActionEmitter, now: Long) {
        if (find(content, "DomainEnter") != null) {
            phase = Phase.SOLO
            return
        }
        val gate = ScreenOcr.findText(content, FULL_ROI, DOMAIN_NAME, "影蚀", "遗伤")
        if (gate != null) {
            tapRegion(gate, actions)
            overlay.log("[副本] 点击副本入口")
            nextActAtMs = now + UI_WAIT_MS
            phase = Phase.SOLO
            return
        }
        bumpOrSkip(now, "找不到副本入口")
    }

    private fun clickSolo(content: CaptureContent, actions: ActionEmitter, now: Long) {
        if (tapIfFound(content, "DomainEnter", actions)) {
            overlay.log("[副本] 点击单人挑战")
            nextActAtMs = now + UI_WAIT_MS
            phase = Phase.CONFIRM
            return
        }
        bumpOrSkip(now, "找不到单人挑战")
    }

    private fun clickConfirm(content: CaptureContent, actions: ActionEmitter, now: Long) {
        if (tapIfFound(content, "DomainConfirm", actions)) {
            overlay.log("[副本] 点击开始挑战")
            nextActAtMs = now + UI_WAIT_MS
            phase = Phase.WALK_BATTLE
            return
        }
        bumpOrSkip(now, "找不到开始挑战")
    }

    private fun clickStartBattle(content: CaptureContent, actions: ActionEmitter, now: Long) {
        if (tapIfFound(content, "DomainBattleStart", actions)) {
            overlay.log("[副本] 点击启动")
            DomainCombatGate.inBattle = true
            nextActAtMs = now + UI_WAIT_MS
            phase = Phase.CLAIM
            return
        }
        bumpOrSkip(now, "找不到启动按钮")
    }

    /** 按住摇杆向前走一小段，再进入下一阶段。 */
    private fun walkForward(actions: ActionEmitter, now: Long, next: Phase, label: String) {
        overlay.log("[副本] $label")
        val ok = holdForward(WALK_MS)
        if (!ok) overlay.log("[副本] 前摇杆不可用（未标定或无障碍断开）")
        nextActAtMs = now + WALK_WAIT_MS
        phase = next
    }

    private fun waitPhase(now: Long, next: Phase, delay: Long, label: String) {
        overlay.log("[副本] 等待$label")
        nextActAtMs = now + delay
        phase = next
    }

    private fun handleClaim(content: CaptureContent, actions: ActionEmitter, now: Long) {
        if (tapIfFound(content, "ClaimPrompt", actions)) {
            DomainCombatGate.inBattle = false
            overlay.log("[副本] 领取奖励")
            nextActAtMs = now + UI_WAIT_MS
            return
        }
        val useButtons = findMulti(content, "UseButton")
        if (useButtons.size >= 2) {
            val condensed = useButtons.sortedBy { it.y }[1]
            tapRegion(condensed, actions)
            overlay.log("[副本] 使用浓缩树脂领取")
            nextActAtMs = now + UI_WAIT_MS
            return
        }
        if (roundsDone < rounds - 1) {
            if (tapIfFound(content, "AgainButton", actions)) {
                roundsDone++
                DomainCombatGate.inBattle = true
                overlay.log("[副本] 继续挑战（第 ${roundsDone + 1} 轮）")
                nextActAtMs = now + UI_WAIT_MS
                return
            }
        } else if (tapIfFound(content, "ExitDomain", actions)) {
            DomainCombatGate.inBattle = false
            finishStage("副本完成 $rounds 轮，退出")
        }
    }

    private fun bumpOrSkip(now: Long, message: String) {
        tries++
        if (tries > MAX_TRIES) {
            skipStage(message)
        } else {
            nextActAtMs = now + RETRY_WAIT_MS
        }
    }

    private fun skipStage(message: String) {
        overlay.log("[副本] $message，跳过副本阶段")
        phase = Phase.SKIP
        DomainCombatGate.inBattle = false
        onFinished()
    }

    private fun finishStage(message: String) {
        overlay.log("[副本] $message")
        phase = Phase.DONE
        DomainCombatGate.inBattle = false
        onFinished()
    }

    private fun tapIfFound(content: CaptureContent, name: String, actions: ActionEmitter): Boolean {
        val region = find(content, name) ?: return false
        tapRegion(region, actions)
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
        tapRegion(region, actions)
        return true
    }

    private fun tapRegion(region: Region, actions: ActionEmitter) {
        val (x, y) = region.centerOnNativeCapture()
        actions.emit(ClickAction(x, y))
    }

    private fun find(content: CaptureContent, name: String): Region? = try {
        content.find(assets.get(TASK_NAME, name, content.captureRectArea)).takeIf { it.isExist() }
    } catch (_: Exception) {
        null
    }

    private fun findMulti(content: CaptureContent, name: String): List<Region> = try {
        content.findMulti(assets.get(TASK_NAME, name, content.captureRectArea)).filter { it.isExist() }
    } catch (_: Exception) {
        emptyList()
    }

    companion object {
        const val TASK_NAME = "Domain"
        private const val TAG = "BetterGI.Domain"
        private const val DOMAIN_NAME = "影蚀的遗伤"
        private const val UI_WAIT_MS = 1200L
        private const val TELEPORT_LOAD_MS = 6000L
        private const val BATTLE_LOAD_MS = 5000L
        private const val RETRY_WAIT_MS = 1500L
        private const val SCROLL_WAIT_MS = 900L
        private const val MAX_TRIES = 6
        private const val WALK_MS = 650L
        private const val WALK_WAIT_MS = 1600L
        private const val MAX_SCROLL = 8
        // 秘境列表第一行的相对位置（固定第一个副本）
        private const val FIRST_ROW_X = 0.56f
        private const val FIRST_ROW_Y = 0.25f
        private val FULL_ROI = IntRect(0, 0, 1920, 1080)
    }
}