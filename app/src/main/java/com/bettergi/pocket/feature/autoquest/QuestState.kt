package com.bettergi.pocket.feature.autoquest

/** 委托自动化状态机的主干状态。 */
enum class QuestState {
    /** 还没看到任何可操作界面。 */
    IDLE,
    /** 正在打开派蒙菜单 / 冒险之证 / 委托页签。 */
    OPENING_PANEL,
    /** 委托面板已打开。 */
    IN_QUEST_PANEL,
    /** 正在寻路去凯瑟琳。 */
    NAVIGATING,
    /** 凯瑟琳对话中。 */
    IN_KATHERINE_TALK,
    /** 领取奖励界面。 */
    CLAIM_REWARDS,
    /** 重新派遣入口。 */
    RE_DISPATCH,
    /** 派遣选人/确认界面。 */
    DISPATCH_SELECT,
    /** 战斗中，暂停操作。 */
    IN_COMBAT,
    /** 本轮闭环已完成。 */
    FINISHED,
    /** 识别资源缺失，功能已自我保护。 */
    DISABLED,
}