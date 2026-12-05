package com.bettergi.pocket.util

import android.content.Context
import android.util.Log
import com.bettergi.pocket.BuildConfig
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * 应用运行日志：写到 `<外部私有目录>/logs/pocket.log`，按大小轮转。
 *
 * 目的：出问题时不用连电脑抓 logcat，直接把日志文件发给开发者即可。
 * 目录：`/sdcard/Android/data/com.bettergi.pocket/files/logs/`
 *
 * 设计：
 *  - 单线程异步写，避免阻塞主线程 / 识别线程；
 *  - 单文件上限 [MAX_BYTES]，超过后轮转成 pocket.1.log、pocket.2.log，最多保留 [KEEP] 份；
 *  - 所有调用同时镜像到 logcat（tag 不变），方便开发时实时看；
 *  - 启动时写一条会话头（版本、机型、系统、PATHING_ENABLED），便于对照。
 */
object PocketLog {
    private const val FILE_NAME = "pocket.log"
    private const val MAX_BYTES = 2L * 1024 * 1024
    private const val KEEP = 3

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "PocketLog").apply { isDaemon = true }
    }
    private val timeFormat = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
    private val lock = Any()

    @Volatile
    private var logDir: File? = null

    @Volatile
    private var enabled = true

    fun init(context: Context) {
        if (logDir != null) return
        val dir = File(context.getExternalFilesDir(null), "logs")
        logDir = dir
        executor.execute {
            runCatching {
                dir.mkdirs()
                val f = File(dir, FILE_NAME)
                f.appendText(
                    "\n===== session ${timeFormat.format(Date())} =====\n" +
                        "version=${BuildConfig.VERSION_NAME}(${BuildConfig.VERSION_CODE}) " +
                        "sdk=${android.os.Build.VERSION.SDK_INT} " +
                        "device=${android.os.Build.MANUFACTURER}/${android.os.Build.MODEL} " +
                        "pathing=${BuildConfig.PATHING_ENABLED}\n",
                )
            }
        }
    }

    /** 日志目录；未初始化时返回 null。 */
    fun logDir(): File? = logDir

    fun i(tag: String, message: String) = write("I", tag, message, null)

    fun w(tag: String, message: String) = write("W", tag, message, null)

    fun e(tag: String, message: String, throwable: Throwable? = null) =
        write("E", tag, message, throwable)

    private fun write(level: String, tag: String, message: String, throwable: Throwable?) {
        if (!enabled) return
        when (level) {
            "E" -> if (throwable != null) Log.e(tag, message, throwable) else Log.e(tag, message)
            "W" -> Log.w(tag, message)
            else -> Log.i(tag, message)
        }
        val dir = logDir ?: return
        val line = buildString {
            append(timeFormat.format(Date())).append(' ').append(level).append('/').append(tag)
            append(": ").append(message)
            if (throwable != null) {
                append('\n').append(throwable.stackTraceToString())
            }
            append('\n')
        }
        executor.execute {
            runCatching {
                synchronized(lock) {
                    val file = File(dir, FILE_NAME)
                    if (file.length() + line.length > MAX_BYTES) rotate(dir)
                    file.appendText(line)
                }
            }
        }
    }

    private fun rotate(dir: File) {
        File(dir, "$FILE_NAME.$KEEP").delete()
        for (i in KEEP - 1 downTo 1) {
            val from = File(dir, "$FILE_NAME.$i")
            if (from.exists()) from.renameTo(File(dir, "$FILE_NAME.${i + 1}"))
        }
        File(dir, FILE_NAME).renameTo(File(dir, "$FILE_NAME.1"))
    }
}