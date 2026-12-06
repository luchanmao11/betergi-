package com.bettergi.pocket.feature.resin

/**
 * 浓缩树脂合成规则（与游戏一致）：
 *  - 60 原粹树脂 → 1 浓缩树脂；
 *  - 浓缩树脂上限 5 个；
 *  - 原粹够 60 且浓缩未满时才合成。
 */
object ResinPolicy {
    const val RESIN_PER_CONDENSED = 60
    const val CONDENSED_CAP = 5

    /** 当前还能合成几个（同时受原粹数量和浓缩上限限制）。 */
    fun craftableCount(state: ResinState): Int {
        val byOriginal = state.original / RESIN_PER_CONDENSED
        val byCap = (CONDENSED_CAP - state.condensed).coerceAtLeast(0)
        return minOf(byOriginal, byCap, CONDENSED_CAP).coerceAtLeast(0)
    }

    fun shouldCraft(state: ResinState): Boolean = craftableCount(state) > 0

    /** 合成后预期的浓缩数量（用于校验/日志）。 */
    fun expectedCondensedAfterCraft(state: ResinState): Int =
        (state.condensed + craftableCount(state)).coerceAtMost(CONDENSED_CAP)
}
