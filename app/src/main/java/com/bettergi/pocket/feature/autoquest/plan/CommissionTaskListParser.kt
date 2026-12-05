package com.bettergi.pocket.feature.autoquest.plan

/**
 * 「任务」面板委托列表的 OCR 文本解析。
 *
 * 实机列表每项形如：
 * ```
 * 委托任务
 * 愿风带走思念
 * 4528m
 * 冰凉凉的大团危机!
 * 3808m
 * ```
 * OCR 可能把名称与距离拼成一行，也可能分行；这里用正则统一抽取。
 */
object CommissionTaskListParser {

    data class Entry(
        val name: String,
        val distanceMeters: Int?,
    )

    // 中文名称（允许字母数字、中文标点），后面跟距离（米）。
    private val entryRegex = Regex(
        """([\u4e00-\u9fa5][\u4e00-\u9fa5A-Za-z0-9·！!？?、+＋\\-]{1,20})\s*(\d{1,5}(?:\.\d+)?)\s*m""",
        RegexOption.IGNORE_CASE,
    )

    private val ignoredHeadings = setOf(
        "委托任务", "每日委托", "进行中", "已完成", "任务", "委托",
    )

    fun parse(text: String): List<Entry> {
        if (text.isBlank()) return emptyList()
        val result = LinkedHashMap<String, Entry>()
        for (match in entryRegex.findAll(text)) {
            val name = match.groupValues[1].trim()
            if (name.length < 2 || name in ignoredHeadings) continue
            val distance = match.groupValues[2].toDoubleOrNull()?.toInt()
            result.putIfAbsent(name, Entry(name, distance))
        }
        return result.values.toList()
    }

    /** 只有名称、没有距离时的兜底（例如 OCR 距离失败）。 */
    fun parseNames(text: String): List<String> =
        text.lineSequence()
            .map { it.trim() }
            .filter { it.length in 2..24 }
            .filter { line -> line.any { it in '\u4e00'..'\u9fa5' } }
            .filterNot { it in ignoredHeadings }
            .filterNot { line -> line.any(Char::isDigit) }
            .distinct()
            .toList()
}