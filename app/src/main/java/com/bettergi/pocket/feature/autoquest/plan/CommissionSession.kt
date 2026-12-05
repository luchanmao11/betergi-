package com.bettergi.pocket.feature.autoquest.plan

/** 单个委托计划的执行器；真实实现是 [CommissionPlanRunner]，测试里可替换。 */
fun interface PlanExecutor {
    fun run(plan: CommissionPlan): Boolean
}

/**
 * 一场委托会话：把「队列 + 目录 + 执行器 + 时钟」串起来。
 *
 * 每次 [step] 只处理一个委托（执行完/失败/超时各返回一次状态），
 * 由外部循环驱动（触发线程每拍调用一次），便于插入取帧、日志和中断。
 */
class CommissionSession(
    private val queue: CommissionQueue,
    private val catalog: CommissionCatalog,
    private val executor: PlanExecutor,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    sealed interface Outcome {
        /** 没有在跑、也还没有队列项。 */
        data object Idle : Outcome

        /** 刚跑完一个委托。 */
        data class Ran(val name: String, val success: Boolean, val reason: String? = null) : Outcome

        /** 当前委托超时被放弃。 */
        data class TimedOut(val name: String) : Outcome

        /** 全部结束。 */
        data class Finished(val done: Int, val skipped: Int) : Outcome
    }

    fun currentName(): String? = queue.current()?.name

    fun isFinished(): Boolean = queue.isFinished()

    fun step(): Outcome {
        val now = clock()
        val runningItem = queue.current()
        if (runningItem != null && queue.checkTimeout(now)) {
            return Outcome.TimedOut(runningItem.name)
        }
        val running = queue.current()
        if (running == null) {
            val next = queue.startNext(clock())
                ?: return if (queue.isFinished()) Outcome.Finished(queue.doneCount(), queue.skippedCount())
                else Outcome.Idle
            return runOne(next)
        }
        return runOne(running)
    }

    private fun runOne(item: CommissionQueue.Item): Outcome {
        val plan = catalog.planFor(item.name)
        if (plan == null) {
            queue.skipCurrent("委托库缺少流程")
            return Outcome.Ran(item.name, success = false, reason = "unsupported")
        }
        val success = runCatching { executor.run(plan) }
            .getOrElse { error ->
                queue.markFailed(error.message)
                return Outcome.Ran(item.name, success = false, reason = error.message)
            }
        if (success) queue.markDone() else queue.markFailed("执行失败")
        return Outcome.Ran(item.name, success = success)
    }
}
