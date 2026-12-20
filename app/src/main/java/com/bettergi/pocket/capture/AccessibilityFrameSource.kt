package com.bettergi.pocket.capture

import android.graphics.Bitmap
import android.os.SystemClock
import com.bettergi.pocket.input.InputAccessibilityService
import com.bettergi.pocket.util.PocketLog
import org.opencv.android.Utils
import org.opencv.core.Mat
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * 无 Root 全自动模式的取帧源：用无障碍的 takeScreenshot（Android 11+），
 * 不需要「共享屏幕」授权弹窗，直接拿 HardwareBuffer 转 BGR 帧。
 *
 * 系统对 takeScreenshot 有限流，这里按固定间隔轮询并只保留最新一帧。
 */
class AccessibilityFrameSource(
    private val onError: (String) -> Unit = {},
) {

    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private val lock = Any()

    private var running = false
    private var latest: CapturedBgrFrame? = null
    private var sequence = 0L
    private var lastRequestAt = 0L
    private var lastErrorAt = 0L

    fun start() {
        synchronized(lock) {
            if (running) return
            running = true
        }
        PocketLog.i(TAG, "无障碍取帧启动")
        schedule()
    }

    fun stop() {
        synchronized(lock) {
            running = false
            latest?.bgr?.release()
            latest = null
            sequence = 0L
        }
        PocketLog.i(TAG, "无障碍取帧停止")
    }

    fun isRunning(): Boolean = synchronized(lock) { running }

    fun hasFrame(): Boolean = synchronized(lock) { latest != null }

    fun capturedSize(): Pair<Int, Int>? = synchronized(lock) {
        latest?.let { it.width to it.height }
    }

    fun acquireLatest(): CapturedBgrFrame? = synchronized(lock) { latest }

    fun discardLatest() {
        synchronized(lock) {
            latest?.bgr?.release()
            latest = null
        }
    }

    private fun schedule() {
        if (!isRunning()) return
        val now = SystemClock.elapsedRealtime()
        val wait = (INTERVAL_MS - (now - lastRequestAt)).coerceAtLeast(0L)
        executor.execute {
            if (wait > 0) Thread.sleep(wait)
            if (!isRunning()) return@execute
            request()
            if (isRunning()) {
                schedule()
            }
        }
    }

    private fun request() {
        lastRequestAt = SystemClock.elapsedRealtime()
        if (!InputAccessibilityService.isConnected()) {
            reportError("无障碍未连接，无法取帧")
            return
        }
        val accepted = InputAccessibilityService.requestScreenshot { bitmap ->
            if (bitmap == null) {
                reportError("takeScreenshot 返回空")
                return@requestScreenshot
            }
            executor.execute { publish(bitmap) }
        }
        if (!accepted) reportError("takeScreenshot 请求失败")
    }

    private fun publish(bitmap: Bitmap) {
        try {
            val mat = Mat()
            Utils.bitmapToMat(bitmap, mat)
            synchronized(lock) {
                if (!running) {
                    mat.release()
                    return
                }
                latest?.bgr?.release()
                sequence++
                latest = CapturedBgrFrame(bitmap.width, bitmap.height, mat, sequence)
                if (sequence == 1L) {
                    PocketLog.i(TAG, "无障碍首帧=${bitmap.width}x${bitmap.height}")
                }
            }
        } finally {
            bitmap.recycle()
        }
    }

    private fun reportError(message: String) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastErrorAt < ERROR_LOG_MS) return
        lastErrorAt = now
        PocketLog.w(TAG, message)
        onError(message)
    }

    companion object {
        private const val TAG = "BetterGI.A11yCapture"
        private const val INTERVAL_MS = 400L
        private const val ERROR_LOG_MS = 5000L
    }
}
