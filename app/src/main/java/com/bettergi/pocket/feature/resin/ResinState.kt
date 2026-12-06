package com.bettergi.pocket.feature.resin

/**
 * 当前树脂数量。
 *
 * @param original 原粹树脂（体力，自然恢复/脆弱树脂补充）
 * @param condensed 浓缩树脂（合成物，上限 [ResinPolicy.CONDENSED_CAP]）
 */
data class ResinState(
    val original: Int,
    val condensed: Int,
) {
    init {
        require(original >= 0) { "原粹树脂不能为负" }
        require(condensed >= 0) { "浓缩树脂不能为负" }
    }
}
