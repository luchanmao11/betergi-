package com.bettergi.pocket.feature.autoquest.plan

import java.io.File
import java.io.InputStream

/**
 * 把 assets 里的委托路线复制到可读文件，交给 PathingController 使用。
 *
 * 地图追踪只接受 File（`PathingRouteStore.useFile`），而委托路线随 assets 分发；
 * 复制到 cacheDir 后复用同一套寻路逻辑，文件名保持可读以便排查。
 */
class CommissionRouteMaterializer(
    private val cacheDir: File,
    private val openAsset: (String) -> InputStream?,
) {
    /** 返回可用的本地文件；资源不存在或复制失败返回 null。 */
    fun materialize(assetPath: String): File? {
        if (assetPath.isBlank()) return null
        val target = File(cacheDir, assetPath.replace('/', '_'))
        if (target.isFile && target.length() > 0) return target
        val input = openAsset(assetPath) ?: return null
        return runCatching {
            cacheDir.mkdirs()
            input.use { source -> target.outputStream().use { sink -> source.copyTo(sink) } }
            target.takeIf { it.isFile && it.length() > 0 }
        }.getOrNull()
    }

    fun clear() {
        cacheDir.listFiles()?.forEach { it.delete() }
    }
}
