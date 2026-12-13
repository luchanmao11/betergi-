package com.bettergi.pocket.feature.domain

/** 副本战斗闸门：DomainFeature 点「开始挑战」后置位，看到领取奖励/退出后复位。 */
object DomainCombatGate {
    @Volatile
    var inBattle: Boolean = false
}
