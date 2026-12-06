package com.bettergi.pocket.trigger

/**
 * 对话点击仲裁：自动委托在凯瑟琳对话里有明确目标选项（领取奖励/探索派遣），
 * 期间必须压过自动对话，否则自动对话会先点掉第一个选项。
 *
 * 约定：AutoQuestFeature 进入凯瑟琳流程时置 true，本轮结束/关闭开关时置 false；
 * AutoSkipFeature 在 onTick 开头检查并让出。
 */
object DialogueGate {
    @Volatile
    var autoQuestOwnsDialogue: Boolean = false
}
