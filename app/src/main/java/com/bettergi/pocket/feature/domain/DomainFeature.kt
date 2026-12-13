package com.bettergi.pocket.feature.domain

import com.bettergi.pocket.feature.daily.DailyStage
import com.bettergi.pocket.input.ActionEmitter
import com.bettergi.pocket.input.ClickAction
import com.bettergi.pocket.overlay.OverlayWindowController
import com.bettergi.pocket.recognition.CaptureContent
import com.bettergi.pocket.recognition.RecognitionAssets
import com.bettergi.pocket.recognition.area.Region
import com.bettergi.pocket.settings.TriggerSettings
import com.bettergi.pocket.trigger.FeatureTick
import com.bettergi.pocket.trigger.TriggerFeature

/**
 * 自动副本（M3：进入 + 领奖 + 再次挑战，战斗由后续 M4 提供）。
 *
 * 依赖模板（assets/recognition/Domain）：
 *  DomainEnter / DomainConfirm / DomainStart / ClaimReward /
 *  ResinChoice / ClaimConfirm / AgainButton / ExitDomain
 *
 * 模板或副本路线缺失时不会卡死：打一条日志后跳过本阶段，流水线继续到委托。
 */
class DomainFeature(
    private val assets: RecognitionAssets,
    private val overlay: OverlayWindowController,
    private val navigateToDomain: () -> Boolean,
    private val isNavigating: () -> Boolean,
    private val rounds: Int = 3,
    private val onFinished: () -> Unit = {},
) : TriggerFeature {

    override val key: String = "Domain"

    @Volatile
    private var nextActAtMs = 0L
    private var navigationTried = false
    private var navigationStarted = false
    private var arrived = false
    private var roundsDone = 0
    private var missingTemplates = false
    private var loggedMissing = false

    override fun isEnabled(settings: TriggerSettings): Boolean =
        settings.screenShareEnabled && settings.autoQuestEnabled && DailyStage.current == DailyStage.Stage.DOMAIN

    override fun onTick(tick: FeatureTick, settings: TriggerSettings, actions: ActionEmitter) {
        val content = tick.content ?: return
        val now = System.currentTimeMillis()
        if (now < nextActAtMs) return

        if (missingTemplates) {
            finishStage("副本模板缺失，跳过副本阶段")
            return
        }

        if (!navigationTried) {
            navigationTried = true
            if (!navigateToDomain()) {
                finishStage("没有可用的副本路线，跳过副本阶段")
                return
            }
            navigationStarted = true
            overlay.log("[副本] 前往副本")
            nextActAtMs = now + COOLDOWN_MS
            return
        }

        if (isNavigating()) {
            navigationStarted = true
            return
        }
        if (navigationStarted) {
            navigationStarted = false
            arrived = true
            overlay.log("[副本] 已到副本入口")
        }

        // 已经站在副本界面（地脉异常标记可见）
        if (!arrived && found(content, "DomainLeyline")) {
            arrived = true
            overlay.log("[副本] 已到副本界面")
        }

        // 进入 → 确认 → 开始战斗
        if (tapIfFound(content, "DomainEnter", actions)) {
            overlay.log("[副本] 点击进入")
            after(now); return
        }
        if (tapIfFound(content, "DomainConfirm", actions)) {
            overlay.log("[副本] 确认进入")
            after(now); return
        }
        if (tapIfFound(content, "DomainStart", actions)) {
            overlay.log("[副本] 开始挑战（战斗模块未接入，等待手动完成）")
            after(now); return
        }

        // 战斗结束后的领奖链
        if (tapIfFound(content, "ClaimReward", actions)) {
            overlay.log("[副本] 领取奖励")
            after(now); return
        }
        if (tapIfFound(content, "ResinChoice", actions)) {
            overlay.log("[副本] 选择浓缩树脂")
            after(now); return
        }
        if (tapIfFound(content, "ClaimConfirm", actions)) {
            overlay.log("[副本] 确认领取")
            after(now); return
        }

        // 再次挑战 / 退出
        if (roundsDone < rounds - 1 && tapIfFound(content, "AgainButton", actions)) {
            roundsDone++
            overlay.log("[副本] 再次挑战（第 ${roundsDone + 1} 轮）")
            after(now); return
        }
        if (roundsDone >= rounds - 1 && tapIfFound(content, "ExitDomain", actions)) {
            finishStage("副本完成 $rounds 轮，退出")
            after(now); return
        }
    }

    private fun after(now: Long) {
        nextActAtMs = now + COOLDOWN_MS
    }

    private fun finishStage(message: String) {
        overlay.log("[副本] $message")
        missingTemplates = true
        onFinished()
    }

    private fun found(content: CaptureContent, name: String): Boolean =
        find(content, name) != null

    private fun tapIfFound(content: CaptureContent, name: String, actions: ActionEmitter): Boolean {
        val region = find(content, name) ?: return false
        val (x, y) = region.centerOnNativeCapture()
        actions.emit(ClickAction(x, y))
        return true
    }

    private fun find(content: CaptureContent, name: String): Region? {
        if (missingTemplates) return null
        return try {
            content.find(assets.get(TASK_NAME, name, content.captureRectArea)).takeIf { it.isExist() }
        } catch (e: Exception) {
            if (!loggedMissing) {
                loggedMissing = true
                overlay.log("[副本] 缺少模板（$name），本阶段跳过")
            }
            missingTemplates = true
            null
        }
    }

    companion object {
        const val TASK_NAME = "Domain"
        const val COOLDOWN_MS = 1200L
    }
}
