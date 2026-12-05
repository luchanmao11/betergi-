package com.bettergi.pocket.feature.autoquest

/** 委托自动化状态机的主干状态。 */
enum class QuestState {
    /** 还没看到可操作界面。 */
    IDLE,
    /** 正在寻路去凯瑟琳。 */
    NAVIGATING,
    /** 凯瑟琳对话中。 */
    IN_KATHERINE_TALK,
    /** 领取奖励。 */
    CLAIM_REWARDS,
    /** 打开了探索派遣。 */
    RE_DISPATCH,
    /** 派遣选人/确认。 */
    DISPATCH_SELECT,
    /** 战斗中，暂停操作。 */
    IN_COMBAT,
    /** 本轮完成。 */
    FINISHED,
}