package com.bettergi.pocket.feature.resin

/**
 * 「合成委托」模块的阶段闸门：先跑树脂合成，合成结束（或跳过）后才允许委托自动化开始。
 *
 * 两段共用同一个开关（TriggerSettings.autoQuestEnabled）；
 * 关闭开关时由 AutoResinFeature 复位。
 */
object AutoModuleGate {
    @Volatile
    var resinFinished: Boolean = false
}
