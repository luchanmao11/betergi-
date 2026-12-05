package com.bettergi.pocket.feature.autoquest.plan

/**
 * 对话选项选择：优先匹配 process.json 里的 priorityOptions，否则选第一个。
 *
 * 输入是 OCR 出来的选项文本（按屏幕从上到下排序），输出要点击的下标。
 */
object DialogueOptionSelector {

    data class Choice(val index: Int, val text: String)

    fun choose(options: List<String>, priorityOptions: List<String>): Choice? {
        if (options.isEmpty()) return null
        for (priority in priorityOptions) {
            val keyword = priority.trim()
            if (keyword.isEmpty()) continue
            val index = options.indexOfFirst { it.contains(keyword) }
            if (index >= 0) return Choice(index, options[index])
        }
        return Choice(0, options[0])
    }

    /** 校验当前对话 NPC 是否在白名单里；白名单为空视为通过。 */
    fun matchesNpc(speaker: String?, whitelist: List<String>): Boolean {
        if (whitelist.isEmpty()) return true
        val name = speaker?.trim().orEmpty()
        if (name.isEmpty()) return false
        return whitelist.any { name.contains(it) }
    }
}