package com.bettergi.pocket.feature.domain

import com.bettergi.pocket.feature.autoquest.plan.CommissionPanelScanner
import com.bettergi.pocket.recognition.CaptureContent
import com.bettergi.pocket.recognition.IntRect
import com.bettergi.pocket.recognition.RecognitionObject
import com.bettergi.pocket.recognition.RecognitionTypes
import com.bettergi.pocket.recognition.area.Region

/**
 * 通用「按文字找位置」：对指定 ROI 做 OCR，返回每行文本对应的 Region，
 * 点击区域中心即可。用于冒险之证导航、秘境列表、传送按钮这类没有模板的界面。
 */
object ScreenOcr {

    /** 冒险之证左侧导航栏（1920×1080 参考）。 */
    val BOOK_NAV_ROI = IntRect(x = 60, y = 180, width = 420, height = 640)

    /** 冒险之证右侧列表区域（含秘境名称左半部分）。 */
    val BOOK_LIST_ROI = IntRect(x = 600, y = 90, width = 1060, height = 780)

    /** 合成台旁的「合成」交互气泡区域（右中偏下）。 */
    val CRAFT_PROMPT_ROI = IntRect(x = 900, y = 280, width = 1000, height = 520)

    /** 地图界面顶部树脂/货币栏。 */
    val MAP_TOP_ROI = IntRect(x = 1000, y = 0, width = 900, height = 150)

    /** 合成界面内部（左下筛选栏/底部合成信息）。 */
    val CRAFT_UI_ROI = IntRect(x = 500, y = 600, width = 1400, height = 460)

    /** 屏幕右半部分（详情页/传送按钮）。 */
    val RIGHT_HALF_ROI = IntRect(x = 900, y = 100, width = 1000, height = 860)

    fun lines(content: CaptureContent, roi: IntRect): List<Region> {
        val width = content.captureRectArea.width
        if (width <= 0) return emptyList()
        val rect = CommissionPanelScanner.scaleRect(roi, width)
        val ro = RecognitionObject().apply {
            recognitionType = RecognitionTypes.Ocr
            regionOfInterest = rect
        }
        return runCatching { content.findMulti(ro) }.getOrDefault(emptyList()).filter { it.isExist() }
    }

    fun findText(content: CaptureContent, roi: IntRect, vararg keywords: String): Region? =
        lines(content, roi).firstOrNull { region ->
            val text = normalize(region.text)
            keywords.any { keyword -> text.contains(normalize(keyword)) }
        }

    fun findExact(content: CaptureContent, roi: IntRect, text: String): Region? {
        val target = normalize(text)
        return lines(content, roi).firstOrNull { normalize(it.text) == target }
    }

    /** OCR 结果里文字常被识别成带空格的「逆 悬 的 冰 河」，比较前先去掉空白。 */
    private fun normalize(text: String): String = text.replace(Regex("\\s+"), "")

    /** 调试用：把某个区域的 OCR 结果拼成一行，便于写日志。 */
    fun dumpLines(content: CaptureContent, roi: IntRect): String =
        lines(content, roi).joinToString(" | ") { it.text }.take(400)
}
