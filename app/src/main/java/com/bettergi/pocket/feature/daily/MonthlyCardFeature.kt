package com.bettergi.pocket.feature.daily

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
 * 月卡阶段：登录后「空月祝福」奖励会自动发放；如果出现确认弹窗就点掉。
 * 没有对应模板时，检测到主界面即认为本阶段完成。
 */
class MonthlyCardFeature(
    private val assets: RecognitionAssets,
    private val overlay: OverlayWindowController,
    private val onFinished: () -> Unit,
) : TriggerFeature {

    override val key: String = "MonthlyCard"

    @Volatile
    private var nextActAtMs = 0L
    private var mainUiSeenAtMs = 0L

    override fun isEnabled(settings: TriggerSettings): Boolean =
        settings.screenShareEnabled && settings.autoQuestEnabled &&
            DailyStage.current == DailyStage.Stage.MONTHLY_CARD

    override fun onTick(tick: FeatureTick, settings: TriggerSettings, actions: ActionEmitter) {
        val content = tick.content ?: return
        val now = System.currentTimeMillis()
        if (now < nextActAtMs) return

        if (tapIfFound(content, "MonthlyCardConfirm", actions)) {
            overlay.log("[月卡] 已确认月卡奖励")
            finish()
            return
        }
        if (find(content, "MainUi") != null) {
            if (mainUiSeenAtMs == 0L) mainUiSeenAtMs = now
            if (now - mainUiSeenAtMs > MAIN_UI_GRACE_MS) {
                overlay.log("[月卡] 已进入世界，月卡自动发放，继续下一步")
                finish()
            }
        }
    }

    private fun finish() {
        nextActAtMs = System.currentTimeMillis() + COOLDOWN_MS
        onFinished()
    }

    private fun tapIfFound(content: CaptureContent, name: String, actions: ActionEmitter): Boolean {
        val region = find(content, name) ?: return false
        val (x, y) = region.centerOnNativeCapture()
        actions.emit(ClickAction(x, y))
        return true
    }

    private fun find(content: CaptureContent, name: String): Region? = try {
        content.find(assets.get(TASK_NAME, name, content.captureRectArea)).takeIf { it.isExist() }
    } catch (_: Exception) {
        null
    }

    companion object {
        const val TASK_NAME = "AutoQuest"
        const val COOLDOWN_MS = 1200L
        const val MAIN_UI_GRACE_MS = 3000L
    }
}
