package com.bettergi.pocket.feature.autoquest.plan

import android.content.res.AssetManager

/**
 * 内置委托流程目录。
 *
 * 数据来自 BetterGI 脚本仓库 `repo/js/AutoCommission/assets/process/`：
 * `commission/<委托名>/<地区>/process.json`，同目录下还有该委托的路线 JSON。
 * 这里只做读取，不修改原始数据。
 */
class CommissionCatalog private constructor(
    val plans: List<CommissionPlan>,
) {
    private val byName: Map<String, List<CommissionPlan>> = plans.groupBy { it.name }

    fun variantsOf(name: String): List<CommissionPlan> = byName[name].orEmpty()

    /** 优先取指定地区；没有则取第一个。 */
    fun planFor(name: String, region: String? = null): CommissionPlan? {
        val variants = variantsOf(name)
        if (variants.isEmpty()) return null
        if (region != null) variants.firstOrNull { it.region == region }?.let { return it }
        return variants.first()
    }

    fun names(): List<String> = byName.keys.sorted()

    /** 供日志/诊断使用的一行摘要。 */
    fun summary(): String {
        val byKind = plans.groupingBy { it.kind }.eachCount()
        return "委托=${byName.size} 流程=${plans.size} " +
            "对话=${byKind[CommissionKind.TALK] ?: 0} " +
            "战斗=${byKind[CommissionKind.FIGHT] ?: 0} " +
            "采集=${byKind[CommissionKind.COLLECT] ?: 0} " +
            "未知=${byKind[CommissionKind.UNKNOWN] ?: 0}"
    }

    companion object {
        private const val ROOT = "commissions"
        private const val PROCESS_FILE = "process.json"

        fun load(assets: AssetManager): CommissionCatalog {
            val plans = ArrayList<CommissionPlan>()
            val names = assets.list(ROOT) ?: return CommissionCatalog(emptyList())
            for (name in names.sorted()) {
                val regions = runCatching { assets.list("$ROOT/$name") }.getOrNull() ?: continue
                for (region in regions.sorted()) {
                    val files = runCatching { assets.list("$ROOT/$name/$region") }.getOrNull() ?: continue
                    if (PROCESS_FILE !in files) continue
                    val json = runCatching {
                        assets.open("$ROOT/$name/$region/$PROCESS_FILE")
                            .use { it.readBytes().toString(Charsets.UTF_8) }
                    }.getOrNull() ?: continue
                    val plan = runCatching { CommissionPlanParser.parse(name, region, json) }.getOrNull()
                        ?: continue
                    plans += plan.copy(assetDir = "$ROOT/$name/$region")
                }
            }
            return CommissionCatalog(plans)
        }

        fun fromPlans(plans: List<CommissionPlan>): CommissionCatalog = CommissionCatalog(plans)
    }
}