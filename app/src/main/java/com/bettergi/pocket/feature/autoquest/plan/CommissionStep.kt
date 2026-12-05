package com.bettergi.pocket.feature.autoquest.plan

/**
 * 一个委托流程里的单个步骤。
 *
 * 数据来源是 BetterGI 脚本仓库里 AutoCommission 的 `process.json`，字段含义：
 *  - 地图追踪：跑一条 pathing 路线（route 文件名，相对同一目录）；
 *  - 对话：skipCount 先跳过几句，priorityOptions 优先选择的对话选项，
 *    npcWhiteList 校验当前对话 NPC；
 *  - 按键：BGI 会按 F 与 NPC/机关交互，Android 上转换成「点击交互提示」；
 *  - 等待：毫秒；
 *  - 委托描述检测：按 OCR 到的委托描述走不同分支（分支文件是另一份 process）。
 */
sealed interface CommissionStep {
    val note: String?

    data class Path(
        val routeFile: String,
        override val note: String? = null,
    ) : CommissionStep

    data class Dialogue(
        val skipCount: Int,
        val priorityOptions: List<String>,
        val npcWhiteList: List<String>,
        override val note: String? = null,
    ) : CommissionStep

    /** 原「按键 F」，Android 上改为点击屏幕上的交互提示。 */
    data class Interact(
        val originalKey: String?,
        override val note: String? = null,
    ) : CommissionStep

    data class Wait(
        val millisMs: Long,
        override val note: String? = null,
    ) : CommissionStep

    data class Branch(
        val description: String,
        val executeFile: String,
        val runType: String,
        val useKeyword: Boolean,
        override val note: String? = null,
    ) : CommissionStep

    data class Unknown(
        val type: String,
        val rawData: String,
        override val note: String? = null,
    ) : CommissionStep
}