package com.bettergi.pocket.feature.autoquest.plan

/**
 * 按 [CommissionPlan] 逐步执行一个委托。
 *
 * 具体动作交给 [Environment]（寻路、对话、交互、等待、读委托描述），
 * 这里只负责顺序、分支和完成判定，方便在真机上替换驱动、在单测里用假实现。
 */
class CommissionPlanRunner(private val env: Environment) {

    interface Environment {
        /** 跑一条路线；assetPath 形如 `commissions/委托名/地区/xxx.json` */
        fun runRoute(assetPath: String): Boolean
        fun runDialogue(step: CommissionStep.Dialogue): Boolean
        fun interact(step: CommissionStep.Interact): Boolean
        fun delay(millis: Long)
        /** 读当前屏幕上的委托描述（用于分支判断）；读不到返回空串。 */
        fun descriptionText(): String
        fun isCommissionCompleted(): Boolean
        /** 读取同目录下的分支流程文件。 */
        fun loadBranch(assetDir: String, file: String): CommissionPlan?
        fun log(message: String)
    }

    /** 返回 true 表示本委托完成。 */
    fun run(plan: CommissionPlan, depth: Int = 0): Boolean {
        if (depth > MAX_BRANCH_DEPTH) {
            env.log("分支嵌套过深，跳过: ${plan.name}")
            return false
        }
        val cursor = CommissionStepCursor(plan)
        while (true) {
            if (env.isCommissionCompleted()) return true
            val step = cursor.current()
            if (step == null) return env.isCommissionCompleted()
            val ok = when (step) {
                is CommissionStep.Path -> {
                    val asset = if (plan.assetDir.isBlank()) step.routeFile else "${plan.assetDir}/${step.routeFile}"
                    env.runRoute(asset)
                }

                is CommissionStep.Dialogue -> env.runDialogue(step)
                is CommissionStep.Interact -> env.interact(step)
                is CommissionStep.Wait -> {
                    env.delay(step.millisMs)
                    true
                }

                is CommissionStep.Branch -> runBranch(plan, step, depth)
                is CommissionStep.Unknown -> {
                    env.log("未知步骤 ${step.type}，跳过")
                    true
                }
            }
            if (!ok) return false
            if (!cursor.advance()) return env.isCommissionCompleted()
        }
    }

    private fun runBranch(plan: CommissionPlan, step: CommissionStep.Branch, depth: Int): Boolean {
        val text = env.descriptionText()
        if (text.isBlank() || !text.contains(step.description)) return true
        val branch = env.loadBranch(plan.assetDir, step.executeFile)
        if (branch == null) {
            env.log("分支文件缺失: ${step.executeFile}")
            return true
        }
        return run(branch, depth + 1)
    }

    companion object {
        private const val MAX_BRANCH_DEPTH = 2
    }
}
