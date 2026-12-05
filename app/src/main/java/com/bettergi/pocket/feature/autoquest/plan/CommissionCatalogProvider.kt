package com.bettergi.pocket.feature.autoquest.plan

import android.content.Context
import com.bettergi.pocket.util.PocketLog

/**
 * 内置委托目录的懒加载入口。
 *
 * assets 里有 53 个委托、约 1.8 MB 数据，启动时不读；第一次用到委托自动化时再加载。
 */
object CommissionCatalogProvider {

    @Volatile
    private var cached: CommissionCatalog? = null

    fun get(context: Context): CommissionCatalog {
        cached?.let { return it }
        synchronized(this) {
            cached?.let { return it }
            val loaded = CommissionCatalog.load(context.applicationContext.assets)
            cached = loaded
            PocketLog.i("BetterGI.Commission", "委托库加载完成：${loaded.plans.size} 条流程")
            return loaded
        }
    }

    fun clearForTest() {
        cached = null
    }
}
