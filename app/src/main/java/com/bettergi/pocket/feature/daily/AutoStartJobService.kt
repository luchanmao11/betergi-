package com.bettergi.pocket.feature.daily

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.ContextCompat
import com.bettergi.pocket.service.TriggerForegroundService
import com.bettergi.pocket.util.PocketLog

/**
 * 开机兜底：ColorOS 等厂商可能不投递 BOOT_COMPLETED。
 * 用 setPersisted(true) 的 JobScheduler 任务，由系统在重启后自动重新调度，
 * 再拉起前台服务走全自动链路。
 */
class AutoStartJobService : JobService() {

    override fun onStartJob(params: JobParameters?): Boolean {
        PocketLog.i(TAG, "持久任务触发，启动前台服务")
        runCatching {
            val intent = Intent(this, TriggerForegroundService::class.java).apply {
                action = TriggerForegroundService.ACTION_START
                putExtra("boot_start", true)
            }
            ContextCompat.startForegroundService(this, intent)
        }.onFailure { PocketLog.w(TAG, "拉起服务失败：" + (it.message ?: it.javaClass.simpleName)) }
        schedule(this)
        jobFinished(params, false)
        return false
    }

    override fun onStopJob(params: JobParameters?): Boolean = false

    companion object {
        private const val TAG = "BetterGI.AutoStartJob"
        private const val JOB_ID = 20251220

        /** 安排一个持久任务：开机后系统会重新调度。 */
        fun schedule(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
            runCatching {
                val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
                val component = ComponentName(context, AutoStartJobService::class.java)
                val job = JobInfo.Builder(JOB_ID, component)
                    .setPersisted(true)
                    .setMinimumLatency(5_000L)
                    .setOverrideDeadline(30_000L)
                    .build()
                scheduler.schedule(job)
            }.onFailure { PocketLog.w(TAG, "安排持久任务失败：" + (it.message ?: it.javaClass.simpleName)) }
        }
    }
}
