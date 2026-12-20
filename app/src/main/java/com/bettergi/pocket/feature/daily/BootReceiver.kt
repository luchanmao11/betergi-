package com.bettergi.pocket.feature.daily

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.util.Log
import com.bettergi.pocket.service.TriggerForegroundService
import com.bettergi.pocket.util.PocketLog

/**
 * 开机自启：系统启动后拉起前台服务并把屏幕点亮一小段时间。
 *
 * 注意：MediaProjection 的共享屏幕授权无法在开机时自动完成，
 * 这里只负责把服务与悬浮窗拉起来，用户点一次「共享屏幕」后流水线才会真正跑。
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        Log.i(TAG, "boot completed, starting service")
        runCatching { PocketLog.init(context.applicationContext) }
        runCatching { PocketLog.i(TAG, "开机自启：启动服务，等待用户授权共享屏幕") }
        runCatching { wakeScreen(context) }
        runCatching { AutoStartJobService.schedule(context) }
        runCatching {
            val service = Intent(context, TriggerForegroundService::class.java).apply {
                action = TriggerForegroundService.ACTION_START
                putExtra(EXTRA_BOOT_START, true)
            }
            context.startForegroundService(service)
        }.onFailure { Log.e(TAG, "start service from boot failed", it) }
    }

    private fun wakeScreen(context: Context) {
        val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
        val wakeLock = power.newWakeLock(
            PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
            "BetterGI:BootWake",
        )
        wakeLock.acquire(15_000L)
    }

    companion object {
        private const val TAG = "BetterGI.Boot"
        const val EXTRA_BOOT_START = "boot_start"
    }
}
