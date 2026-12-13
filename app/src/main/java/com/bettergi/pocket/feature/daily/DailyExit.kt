package com.bettergi.pocket.feature.daily

import com.bettergi.pocket.input.InputAccessibilityService
import com.bettergi.pocket.util.PocketLog

/** 流水线收尾：落日志并回到桌面（Android 普通应用不能直接杀别的进程）。 */
object DailyExit {
    private const val TAG = "BetterGI.DailyExit"

    fun finish(): Boolean {
        val home = runCatching { InputAccessibilityService.pressHome() }.getOrDefault(false)
        if (home) {
            PocketLog.i(TAG, "每日流水线完成：已回到桌面")
        } else {
            PocketLog.w(TAG, "每日流水线完成：无障碍未连接，未能回桌面")
        }
        return home
    }
}
