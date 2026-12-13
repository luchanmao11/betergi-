package com.bettergi.pocket.input

import android.os.Handler
import android.os.Looper
import android.util.Log
import com.bettergi.pocket.overlay.OverlayWindowController

class AccessibilityAutomationController(
    private val overlayController: OverlayWindowController,
) : AutomationController {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val restorePassthrough = Runnable { overlayController.restoreClickPassthrough() }

    override fun execute(action: AutomationAction) {
        when (action) {
            is ClickAction -> executeClick(action)
            is SwipeAction -> executeSwipe(action)
            is HoldAction -> executeHold(action)
        }
    }

    private fun executeHold(action: HoldAction) {
        if (!InputAccessibilityService.isConnected()) {
            Log.w(TAG, "skip hold, accessibility service is not connected")
            return
        }
        mainHandler.post {
            InputAccessibilityService.padHold(action.x, action.y)
            mainHandler.postDelayed({ InputAccessibilityService.padRelease() }, action.durationMs)
        }
    }

    private fun executeSwipe(action: SwipeAction) {
        if (!InputAccessibilityService.isConnected()) {
            Log.w(TAG, "skip swipe, accessibility service is not connected")
            return
        }
        mainHandler.post {
            InputAccessibilityService.swipe(action.x1, action.y1, action.x2, action.y2, action.durationMs.toLong())
        }
    }

    private fun executeClick(action: ClickAction) {
        if (!InputAccessibilityService.isConnected()) {
            Log.w(TAG, "skip click, accessibility service is not connected")
            return
        }
        mainHandler.post {
            val needPassthrough = overlayController.prepareClickPassthrough(action.x, action.y)
            val dispatched = InputAccessibilityService.click(action.x, action.y, action.durationMs)
            if (!dispatched) {
                if (needPassthrough) {
                    overlayController.restoreClickPassthrough()
                }
                Log.w(TAG, "dispatchGesture failed at ${action.x},${action.y}")
                return@post
            }
            if (needPassthrough) {
                mainHandler.removeCallbacks(restorePassthrough)
                mainHandler.postDelayed(restorePassthrough, action.durationMs + RESTORE_TOUCH_DELAY_MS)
            }
        }
    }

    private companion object {
        const val TAG = "BetterGI.Input"
        const val RESTORE_TOUCH_DELAY_MS = 40L
    }
}
