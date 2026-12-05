package com.bettergi.pocket.feature.autoquest.plan

/**
 * 委托执行队列：每天 4 个委托逐个执行，单个失败最多重试 [maxRetries] 次，
 * 单个委托超过 [timeoutMs] 视为超时失败，失败后继续下一个。
 *
 * 纯 Kotlin（时间由调用方传入），方便单测。
 */
class CommissionQueue(
    items: List<Item>,
    private val timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    val maxRetries: Int = DEFAULT_MAX_RETRIES,
) {
    data class Item(
        val name: String,
        val kind: CommissionKind = CommissionKind.UNKNOWN,
    ) {
        var state: State = State.PENDING
        var attempts: Int = 0
        var startedAtMs: Long = 0L
        var lastError: String? = null

        enum class State { PENDING, RUNNING, DONE, FAILED, SKIPPED }
    }

    private val queue: MutableList<Item> = items.toMutableList()
    private var current: Item? = null

    fun current(): Item? = current

    fun snapshot(): List<Item> = queue.toList()

    /** 开始下一个待执行委托；已有正在执行或全部结束时返回 null。 */
    fun startNext(nowMs: Long): Item? {
        if (current != null) return null
        val next = queue.firstOrNull { it.state == Item.State.PENDING } ?: return null
        next.state = Item.State.RUNNING
        next.attempts++
        next.startedAtMs = nowMs
        current = next
        return next
    }

    fun markDone() {
        val item = current ?: return
        item.state = Item.State.DONE
        current = null
    }

    /** 失败：还能重试就回到 PENDING，否则标记 SKIPPED（不计入完成）。 */
    fun markFailed(reason: String?) {
        val item = current ?: return
        item.lastError = reason
        item.state = if (item.attempts <= maxRetries) Item.State.PENDING else Item.State.SKIPPED
        current = null
    }

    /** 直接放弃当前委托（例如委托库没有对应流程），不计重试。 */
    fun skipCurrent(reason: String?) {
        val item = current ?: return
        item.lastError = reason
        item.state = Item.State.SKIPPED
        current = null
    }

    /** 检查当前委托是否超时；超时按失败处理并返回 true。 */
    fun checkTimeout(nowMs: Long): Boolean {
        val item = current ?: return false
        if (nowMs - item.startedAtMs < timeoutMs) return false
        item.lastError = "timeout"
        item.state = if (item.attempts <= maxRetries) Item.State.PENDING else Item.State.SKIPPED
        current = null
        return true
    }

    fun isFinished(): Boolean =
        current == null && queue.none { it.state == Item.State.PENDING || it.state == Item.State.RUNNING }

    fun doneCount(): Int = queue.count { it.state == Item.State.DONE }

    fun skippedCount(): Int = queue.count { it.state == Item.State.SKIPPED }

    companion object {
        const val DEFAULT_TIMEOUT_MS = 5 * 60 * 1000L
        const val DEFAULT_MAX_RETRIES = 1
    }
}