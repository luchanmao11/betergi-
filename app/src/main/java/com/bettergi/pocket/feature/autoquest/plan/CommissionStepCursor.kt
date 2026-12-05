package com.bettergi.pocket.feature.autoquest.plan

/**
 * 单个委托的步骤游标：按顺序取步骤，支持跳过「等待」「按键」等瞬时步骤后的推进。
 * 由调度器持有；不涉及游戏交互，方便单测。
 */
class CommissionStepCursor(private val plan: CommissionPlan) {
    private var index: Int = 0

    fun position(): Int = index

    fun current(): CommissionStep? = plan.steps.getOrNull(index)

    fun advance(): Boolean {
        if (index < plan.steps.size) index++
        return !isFinished()
    }

    fun isFinished(): Boolean = index >= plan.steps.size

    fun reset() {
        index = 0
    }

    fun remaining(): Int = (plan.steps.size - index).coerceAtLeast(0)
}
