package com.bettergi.pocket.settings

data class TriggerSettings(
    val screenShareEnabled: Boolean,
    val autoPickEnabled: Boolean,
    val autoSkipEnabled: Boolean,
    val quickSkipDialogueEnabled: Boolean,
    val autoLaunchGenshinEnabled: Boolean = false,
    val autoQuestEnabled: Boolean = false, // 委托自动化开关
    val autoResinEnabled: Boolean = false, // 自动合成浓缩树脂
)
