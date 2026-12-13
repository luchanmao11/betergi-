package com.bettergi.pocket.feature.domain

/**
 * 自动副本的纯流程状态机（每拍一步）：
 *
 * NAVIGATE → ENTER → CONFIRM → START → BATTLE → CLAIM → RESIN → CLAIM_CONFIRM
 *     → AGAIN（剩余次数 > 0 时回到 START）→ EXIT → DONE
 *
 * 具体点击由 [Driver] 实现，战斗由外部实现（本版本只提供接口）。
 */
class DomainFlow(
    private val driver: Driver,
    private val rounds: Int = 3,
) {
    interface Driver {
        fun navigateToDomain(): Boolean
        fun enterDomain(): Boolean
        fun confirmEnter(): Boolean
        fun startBattle(): Boolean
        /** 战斗是否已结束（由外部战斗模块判定）。 */
        fun isBattleFinished(): Boolean
        fun claimReward(): Boolean
        fun chooseResin(): Boolean
        fun confirmClaim(): Boolean
        fun againChallenge(): Boolean
        fun exitDomain(): Boolean
        fun log(message: String)
    }

    enum class Phase { NAVIGATE, ENTER, CONFIRM, START, BATTLE, CLAIM, RESIN, CLAIM_CONFIRM, AGAIN, EXIT, DONE, FAILED }

    var phase: Phase = Phase.NAVIGATE
        private set

    private var finishedRounds = 0

    fun tick(): Phase {
        when (phase) {
            Phase.NAVIGATE -> phase = if (driver.navigateToDomain()) Phase.ENTER else Phase.FAILED
            Phase.ENTER -> phase = if (driver.enterDomain()) Phase.CONFIRM else Phase.FAILED
            Phase.CONFIRM -> phase = if (driver.confirmEnter()) Phase.START else Phase.FAILED
            Phase.START -> phase = if (driver.startBattle()) Phase.BATTLE else Phase.FAILED
            Phase.BATTLE -> if (driver.isBattleFinished()) phase = Phase.CLAIM
            Phase.CLAIM -> phase = if (driver.claimReward()) Phase.RESIN else Phase.FAILED
            Phase.RESIN -> phase = if (driver.chooseResin()) Phase.CLAIM_CONFIRM else Phase.FAILED
            Phase.CLAIM_CONFIRM -> phase = if (driver.confirmClaim()) Phase.AGAIN else Phase.FAILED
            Phase.AGAIN -> {
                finishedRounds++
                phase = if (finishedRounds < rounds) {
                    driver.log("副本第 $finishedRounds 轮完成，再次挑战")
                    if (driver.againChallenge()) Phase.START else Phase.EXIT
                } else {
                    Phase.EXIT
                }
            }
            Phase.EXIT -> phase = if (driver.exitDomain()) Phase.DONE else Phase.FAILED
            Phase.DONE, Phase.FAILED -> Unit
        }
        return phase
    }

    fun finishedRounds(): Int = finishedRounds
}
