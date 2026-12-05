package com.bettergi.pocket.feature.autoquest.plan

/** 委托完成提示识别（OCR 文本 → 是否完成）。 */
object CommissionCompletionProbe {
    private val completedWords = listOf("委托完成", "任务完成", "委托已完成", "已完成")

    fun isCompleted(text: String): Boolean {
        if (text.isBlank()) return false
        return completedWords.any { text.contains(it) }
    }

    /** 今日 4 个委托全部完成（任务面板/提示里常见的组合）。 */
    fun isAllDailyCompleted(text: String): Boolean {
        if (text.isBlank()) return false
        return text.contains("今日委托") && (text.contains("全部完成") || text.contains("已完成"))
    }
}