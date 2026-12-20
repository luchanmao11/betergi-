package com.bettergi.pocket.settings

data class TriggerSettings(
    val screenShareEnabled: Boolean,
    val autoPickEnabled: Boolean,
    val autoSkipEnabled: Boolean,
    val quickSkipDialogueEnabled: Boolean,
    val autoLaunchGenshinEnabled: Boolean = false,
    val fullAutoEnabled: Boolean = false, // 全自动模式（无障碍截图，免共享屏幕）
    val autoQuestEnabled: Boolean = false, // 合成委托总开关
    val autoMonthlyCardEnabled: Boolean = true, // 月卡阶段
    val autoResinEnabled: Boolean = true, // 树脂阶段
    val autoDomainEnabled: Boolean = true, // 副本阶段
    val autoFightEnabled: Boolean = true, // 副本内自动战斗
    val autoCommissionEnabled: Boolean = true, // 委托领奖阶段
)
