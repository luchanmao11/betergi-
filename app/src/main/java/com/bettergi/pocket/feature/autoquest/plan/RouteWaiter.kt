package com.bettergi.pocket.feature.autoquest.plan

/**
 * 等待一条异步寻路结束。
 *
 * 触发线程不能阻塞在 `startRoute()` 上，所以路线步骤必须拆成「启动 → 每拍检查」：
 * 这里维护起始时间、是否观测到路线真正在跑，并给出 RUNNING / FINISHED / TIMEOUT。
 */
class RouteWaiter(
    private val timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    private val startGraceMs: Long = DEFAULT_START_GRACE_MS,
) {
    enum class State { RUNNING, FINISHED, TIMEOUT }

    private var started = false
    private var startedAtMs = 0L
    private var sawRunning = false

    fun start(nowMs: Long) {
        started = true
        startedAtMs = nowMs
        sawRunning = false
    }

    fun isStarted(): Boolean = started

    fun tick(nowMs: Long, isRouteRunning: Boolean): State {
        if (!started) return State.FINISHED
        if (isRouteRunning) sawRunning = true
        if (nowMs - startedAtMs >= timeoutMs) return State.TIMEOUT
        if (!isRouteRunning && (sawRunning || nowMs - startedAtMs >= startGraceMs)) {
            started = false
            return State.FINISHED
        }
        return State.RUNNING
    }

    fun reset() {
        started = false
        startedAtMs = 0L
        sawRunning = false
    }

    companion object {
        const val DEFAULT_TIMEOUT_MS = 3 * 60 * 1000L
        const val DEFAULT_START_GRACE_MS = 3_000L
    }
}
