package com.bettergi.pocket.feature.domain

import com.bettergi.pocket.feature.daily.DailyStage
import com.bettergi.pocket.input.ActionEmitter
import com.bettergi.pocket.input.ClickAction
import com.bettergi.pocket.overlay.OverlayWindowController
import com.bettergi.pocket.settings.TriggerSettings
import com.bettergi.pocket.trigger.DialogueGate
import com.bettergi.pocket.trigger.FeatureTick
import com.bettergi.pocket.trigger.TriggerFeature

/**
 * M4 战斗自动化（基础版）：
 *  - 在副本战斗期间周期性点击普攻（连点）、元素战技（约 6s）、元素爆发（约 12s）；
 *  - 只做输出，不做索敌/走位，适合站桩型副本；
 *  - 战斗结束由 DomainFeature 检测「领取奖励」并清空 [DomainCombatGate]。
 *
 * 位置用屏幕比例计算，适配任意分辨率；后续可换成技能 CD 图标识别。
 */
class AutoFightFeature(
    private val overlay: OverlayWindowController,
) : TriggerFeature {

    override val key: String = "AutoFight"

    private var lastAttackAt = 0L
    private var lastSkillAt = 0L
    private var lastBurstAt = 0L
    private var logged = false

    override fun isEnabled(settings: TriggerSettings): Boolean =
        settings.screenShareEnabled && settings.autoQuestEnabled &&
            DailyStage.current == DailyStage.Stage.DOMAIN && DomainCombatGate.inBattle

    override fun onTick(tick: FeatureTick, settings: TriggerSettings, actions: ActionEmitter) {
        if (DialogueGate.autoQuestOwnsDialogue) return
        val now = System.currentTimeMillis()
        val w = tick.screenWidth
        val h = tick.screenHeight
        if (w <= 0 || h <= 0) return

        if (!logged) {
            logged = true
            overlay.log("[战斗] 开始自动战斗（普攻/战技/爆发）")
        }

        if (now - lastAttackAt >= ATTACK_INTERVAL_MS) {
            lastAttackAt = now
            actions.emit(ClickAction((w * ATTACK_X).toInt(), (h * ATTACK_Y).toInt()))
        }
        if (now - lastSkillAt >= SKILL_INTERVAL_MS) {
            lastSkillAt = now
            actions.emit(ClickAction((w * SKILL_X).toInt(), (h * SKILL_Y).toInt()))
        }
        if (now - lastBurstAt >= BURST_INTERVAL_MS) {
            lastBurstAt = now
            actions.emit(ClickAction((w * BURST_X).toInt(), (h * BURST_Y).toInt()))
        }
        if (!DomainCombatGate.inBattle) {
            logged = false
        }
    }

    companion object {
        private const val ATTACK_INTERVAL_MS = 320L
        private const val SKILL_INTERVAL_MS = 6000L
        private const val BURST_INTERVAL_MS = 12000L
        // 手机端按键位置（屏幕比例，横屏）
        private const val ATTACK_X = 0.855f
        private const val ATTACK_Y = 0.74f
        private const val SKILL_X = 0.715f
        private const val SKILL_Y = 0.80f
        private const val BURST_X = 0.775f
        private const val BURST_Y = 0.52f
    }
}
