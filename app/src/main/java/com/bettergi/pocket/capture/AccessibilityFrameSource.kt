package com.bettergi.pocket.capture

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import com.bettergi.pocket.input.InputAccessibilityService
import com.bettergi.pocket.util.PocketLog
import org.opencv.android.Utils
import org.opencv.core.Mat
import java.io.File
import java.util.concurrent.Executors

/**
 * 无 Root 全自动模式的取帧源。
 *
 * 无障碍服务运行在 `:a11y` 进程，takeScreenshot 只能在那个进程里调用，
 * 所以由 `:a11y` 进程定时截帧写缓存文件，本进程（主进程）按文件时间戳读最新帧。
 */
class AccessibilityFrameSource(
    private val cacheDir: File,
    private val onError: (String) -> Unit = {},
) {

    private val executor = Executors.newSingleThreadExecutor()
    private val lock = Any()

    private var running = false
    private var latest: CapturedBgrFrame? = null
    private var sequence = 0L
    private var lastModified = 0L
    private var lastErrorAt = 0L

    private val frameFile = File(cacheDir, "a11y_frame.jpg")

    fun start() {
        synchronized(lock) {
            if (running) return
            running = true
        }
        PocketLog.i(TAG, "无障碍取帧启动（文件转发）")
        InputAccessibilityService.setFrameCaptureEnabled(true)
        executor.execute { pollLoop() }
    }

    fun stop() {
        synchronized(lock) {
            running = false
            latest?.bgr?.release()
            latest = null
            sequence = 0L
            lastModified = 0L
        }
        InputAccessibilityService.setFrameCaptureEnabled(false)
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

    private fun pollLoop() {
        while (true) {
            synchronized(lock) { if (!running) return }
            try {
                readFrameIfNew()
            } catch (e: Exception) {
                reportError("读取无障碍帧失败：" + (e.message ?: e.javaClass.simpleName))
            }
            Thread.sleep(POLL_MS)
        }
    }

    private fun readFrameIfNew() {
        val modified = frameFile.lastModified()
        if (modified <= lastModified || modified <= 0L) return
        val bitmap = BitmapFactory.decodeFile(frameFile.absolutePath) ?: return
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
                lastModified = modified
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
        private const val POLL_MS = 250L
        private const val ERROR_LOG_MS = 5000L
    }
}
