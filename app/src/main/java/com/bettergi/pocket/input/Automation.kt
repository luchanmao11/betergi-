package com.bettergi.pocket.input

sealed interface AutomationAction

data class ClickAction(
    val x: Int,
    val y: Int,
    val durationMs: Long = 50L,
) : AutomationAction

data class SwipeAction(
    val x1: Int,
    val y1: Int,
    val x2: Int,
    val y2: Int,
    val durationMs: Int = 300,
) : AutomationAction

/** 按住摇杆向前走一小段（副本传送/进本后需要小步前进）。 */
data class HoldAction(
    val x: Int,
    val y: Int,
    val durationMs: Long = 700L,
) : AutomationAction

interface AutomationController {
    fun execute(action: AutomationAction)
}

object NoOpAutomationController : AutomationController {
    override fun execute(action: AutomationAction) = Unit
}

interface ActionEmitter {
    fun emit(action: AutomationAction)
}
