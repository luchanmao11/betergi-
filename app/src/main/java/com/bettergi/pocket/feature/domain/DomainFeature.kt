package com.bettergi.pocket.feature.domain

import com.bettergi.pocket.feature.daily.DailyStage
import com.bettergi.pocket.input.ActionEmitter
import com.bettergi.pocket.input.ClickAction
import com.bettergi.pocket.input.SwipeAction
import com.bettergi.pocket.overlay.OverlayWindowController
import com.bettergi.pocket.recognition.CaptureContent
import com.bettergi.pocket.recognition.RecognitionAssets
import com.bettergi.pocket.recognition.area.Region
import com.bettergi.pocket.settings.TriggerSettings
import com.bettergi.pocket.trigger.FeatureTick
import com.bettergi.pocket.trigger.TriggerFeature
import com.bettergi.pocket.util.PocketLog

/**
 * 自动副本（M3 进入/领奖 + M4 战斗联动）。
 *
 * 进本走「冒险之证 → 秘境 → 逆悬的冰河 → 传送」，全部用 OCR 点文字，
 * 不依赖固定坐标；到副本后点「单人挑战 → 开始挑战」，置起战斗闸门让
 * AutoFightFeature 输出；战斗结束检测「领取奖励」，之后走浓缩树脂/继续挑战/退出。
 */
class DomainFeature(
    private val assets: RecognitionAssets,
    private val overlay: OverlayWindowController,
    private val rounds: Int = 3,
    private val onFinished: () -> Unit = {},
) : TriggerFeature {

    override val key: String = "Domain"

    private enum class Phase { OPEN_BOOK, SHELF, LIST, DETAIL, TELEPORT, ENTER, CLAIM, DONE, SKIP }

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
            Phase.DETAIL -> tapTeleport(content, actions, now)
            Phase.TELEPORT -> {
                // 等传送加载
                nextActAtMs = now + TELEPORT_WAIT_MS
                overlay.log("[副本] 传送中")
                phase = Phase.ENTER
            }
            Phase.ENTER -> enterAndStart(content, actions, now)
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
        // 已经打开冒险之证（左侧能看到“秘境”导航）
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
        // 秘境列表里「逆悬的冰河」固定是第一个：先按第一行模板点，命中率最高。
        val firstRow = find(content, "FirstDomainRow")
        if (firstRow != null) {
            tapRegion(firstRow, actions)
            overlay.log("[副本] 模板命中第一行：$DOMAIN_NAME")
            nextActAtMs = now + UI_WAIT_MS
            phase = Phase.DETAIL
            return
        }
        val row = ScreenOcr.findText(content, ScreenOcr.BOOK_LIST_ROI, DOMAIN_NAME, "冰河", "逆悬")
        if (row == null && tries == 0) {
            PocketLog.i(TAG, "秘境列表 OCR：" + ScreenOcr.dumpLines(content, ScreenOcr.BOOK_LIST_ROI))
        }
        if (row != null) {
            tapRegion(row, actions)
            overlay.log("[副本] 选中 $DOMAIN_NAME")
            nextActAtMs = now + UI_WAIT_MS
            phase = Phase.DETAIL
            return
        }
        if (tries < MAX_SCROLL) {
            tries++
            // 向上滑，把列表滚回顶部（逆悬的冰河在秘境列表第一位）
            val x = (screenWidth * 0.5f).toInt()
            actions.emit(
                SwipeAction(
                    x1 = x, y1 = (screenHeight * 0.32f).toInt(),
                    x2 = x, y2 = (screenHeight * 0.72f).toInt(),
                    durationMs = 350,
                ),
            )
            nextActAtMs = now + SCROLL_WAIT_MS
            return
        }
        skipStage("秘境列表里找不到 $DOMAIN_NAME")
    }

    private fun tapTeleport(content: CaptureContent, actions: ActionEmitter, now: Long) {
        // 副本右侧的定位图钉就是「传送」按钮；每行都有，取最上面的（第一行）那个。
        val pins = findMulti(content, "DomainTeleportPin")
        if (pins.isNotEmpty()) {
            val top = pins.minByOrNull { it.y }
            if (top != null) {
                tapRegion(top, actions)
                overlay.log("[副本] 点击传送（图钉）")
                nextActAtMs = now + UI_WAIT_MS
                phase = Phase.TELEPORT
                return
            }
        }
        val teleport = ScreenOcr.findText(content, ScreenOcr.RIGHT_HALF_ROI, "传送")
            ?: ScreenOcr.findText(content, FULL_ROI, "传送")
        if (teleport != null) {
            tapRegion(teleport, actions)
            overlay.log("[副本] 点击传送")
            nextActAtMs = now + UI_WAIT_MS
            phase = Phase.TELEPORT
            return
        }
        bumpOrSkip(now, "找不到传送按钮")
    }

    private fun enterAndStart(content: CaptureContent, actions: ActionEmitter, now: Long) {
        if (tapIfFound(content, "DomainEnter", actions)) {
            overlay.log("[副本] 点击单人挑战")
            nextActAtMs = now + UI_WAIT_MS
            return
        }
        if (tapIfFound(content, "DomainConfirm", actions)) {
            overlay.log("[副本] 点击开始挑战")
            DomainCombatGate.inBattle = true
            nextActAtMs = now + UI_WAIT_MS
            phase = Phase.CLAIM
            return
        }
        if (tapIfFound(content, "ClaimPrompt", actions)) {
            DomainCombatGate.inBattle = false
            overlay.log("[副本] 领取奖励")
            nextActAtMs = now + UI_WAIT_MS
            phase = Phase.CLAIM
        }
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
        private const val DOMAIN_NAME = "逆悬的冰河"
        private const val UI_WAIT_MS = 1200L
        private const val TELEPORT_WAIT_MS = 6000L
        private const val RETRY_WAIT_MS = 1500L
        private const val SCROLL_WAIT_MS = 900L
        private const val MAX_TRIES = 6
        private const val MAX_SCROLL = 4
        private val FULL_ROI = com.bettergi.pocket.recognition.IntRect(0, 0, 1920, 1080)
    }
}