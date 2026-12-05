package com.bettergi.pocket.feature.autoquest.plan

/**
 * 对话选项区域 OCR 文本 → 按屏幕顺序排列的选项列表。
 *
 * OCR 结果通常一行一个选项，可能带前置图标/编号/标点；这里做最小清洗，
 * 顺序保持不变（与屏幕从上到下一致），供 [DialogueOptionSelector] 选择。
 */
object DialogueOptionParser {

    private val leadingNoise = Regex("""^[\s\d\.、\)）\-·•◆◇■□【】\[\]]+""")
    private val trailingNoise = Regex("""[\s。，,；;：:]+$""")
    private val ignored = setOf("自动", "跳过", "历史记录", "隐藏界面", "点击继续")

    fun parse(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        return text.lineSequence()
            .map { it.replace(leadingNoise, "").replace(trailingNoise, "").trim() }
            .filter { it.isNotEmpty() }
            .filter { it !in ignored }
            .filter { it.length in 1..60 }
            .filter { line -> line.any { it in '\u4e00'..'\u9fa5' || it.isLetter() } }
            .distinct()
            .toList()
    }

    /** 对话里说话人名字一般单独一行；取最靠前、较短且不含标点的一行。 */
    fun speaker(text: String): String? =
        text.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.length in 2..12 && it.none { c -> c in "，。！？,.!?" } }
}
