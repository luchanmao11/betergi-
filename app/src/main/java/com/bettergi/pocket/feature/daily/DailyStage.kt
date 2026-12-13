package com.bettergi.pocket.feature.daily

/**
 * 每日一条龙的阶段。流水线按顺序推进：
 * 月卡 → 树脂 → 副本 → 委托 → 退出。
 */
object DailyStage {
    enum class Stage { MONTHLY_CARD, RESIN, DOMAIN, COMMISSION, EXIT, DONE, FAILED }

    @Volatile
    var current: Stage = Stage.MONTHLY_CARD

    fun reset() {
        current = Stage.MONTHLY_CARD
    }
}
