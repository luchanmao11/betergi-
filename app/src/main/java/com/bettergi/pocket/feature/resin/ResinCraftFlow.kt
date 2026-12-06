package com.bettergi.pocket.feature.resin

/** 合成操作驱动：每一步对应一个界面动作，真机实现走无障碍点击，测试用假实现。 */
interface ResinCraftDriver {
    /** 打开合成界面（炼金台/合成台）。 */
    fun openCraftPanel(): Boolean
    /** 选择「浓缩树脂」配方。 */
    fun selectCondensedRecipe(): Boolean
    /** 点击一次「合成」。 */
    fun craftOne(): Boolean
    /** 关闭合成界面。 */
    fun closePanel(): Boolean
    /** 读取当前树脂（步骤之间可能变化）。 */
    fun readResin(): ResinState?
}

/**
 * 浓缩树脂自动合成流程（每拍推进一步）：
 *
 * CHECK（读数量并打开合成台）→ RECIPE → CRAFT（循环到没得合/到上限）→ VERIFY → DONE
 *
 * 失败任一步进 FAILED，不做自动重试；由调用方决定是否下一轮再试。
 */
class ResinCraftFlow(
    private val driver: ResinCraftDriver,
    private val maxCraftsPerRun: Int = ResinPolicy.CONDENSED_CAP,
) {
    enum class Phase { CHECK, RECIPE, CRAFT, VERIFY, DONE, FAILED }

    var phase: Phase = Phase.CHECK
        private set

    private var crafts = 0

    fun tick(): Phase {
        when (phase) {
            Phase.CHECK -> {
                val state = driver.readResin()
                if (state == null) {
                    phase = Phase.FAILED
                } else if (!ResinPolicy.shouldCraft(state)) {
                    phase = Phase.DONE
                } else if (!driver.openCraftPanel()) {
                    phase = Phase.FAILED
                } else {
                    phase = Phase.RECIPE
                }
            }

            Phase.RECIPE -> {
                phase = if (driver.selectCondensedRecipe()) Phase.CRAFT else Phase.FAILED
            }

            Phase.CRAFT -> {
                val state = driver.readResin()
                if (state == null) {
                    phase = Phase.FAILED
                } else if (!ResinPolicy.shouldCraft(state) || crafts >= maxCraftsPerRun) {
                    phase = Phase.VERIFY
                } else if (!driver.craftOne()) {
                    phase = Phase.FAILED
                } else {
                    crafts++
                }
            }

            Phase.VERIFY -> {
                driver.closePanel()
                phase = Phase.DONE
            }

            Phase.DONE, Phase.FAILED -> Unit
        }
        return phase
    }

    fun craftCount(): Int = crafts
}
