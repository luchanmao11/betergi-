package com.bettergi.pocket.feature.autoquest.plan

/**
 * 把「任务面板 OCR 到的委托列表」转换成执行队列。
 *
 * - 委托库里找不到的委托记为 unsupported，不进入队列；
 * - 队列顺序按 OCR 顺序（任务面板从上到下）；
 * - 类型来自委托流程推断（对话/战斗/采集/未知）。
 */
object CommissionSelector {

    data class Result(
        val queue: CommissionQueue,
        val unsupported: List<String>,
    )

    fun build(
        entries: List<CommissionTaskListParser.Entry>,
        catalog: CommissionCatalog,
        timeoutMs: Long = CommissionQueue.DEFAULT_TIMEOUT_MS,
        maxRetries: Int = CommissionQueue.DEFAULT_MAX_RETRIES,
    ): Result {
        val items = ArrayList<CommissionQueue.Item>(entries.size)
        val unsupported = ArrayList<String>()
        for (entry in entries) {
            val plan = catalog.planFor(entry.name) ?: run {
                unsupported += entry.name
                continue
            }
            items += CommissionQueue.Item(name = entry.name, kind = plan.kind)
        }
        return Result(
            queue = CommissionQueue(items, timeoutMs = timeoutMs, maxRetries = maxRetries),
            unsupported = unsupported,
        )
    }
}