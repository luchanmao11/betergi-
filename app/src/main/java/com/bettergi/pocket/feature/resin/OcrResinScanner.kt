package com.bettergi.pocket.feature.resin

import com.bettergi.pocket.recognition.CaptureContent
import com.bettergi.pocket.recognition.IntRect
import com.bettergi.pocket.recognition.RecognitionObject
import com.bettergi.pocket.recognition.RecognitionTypes

/**
 * 从合成界面顶部的树脂条读取数量（1920×1080 参考坐标，按捕获宽度等比缩放）。
 *
 * 布局（实机 2412×1080 换算）：
 *  - 左：浓缩树脂图标 + 单个数字；
 *  - 右：原粹树脂图标 + 「105/200」。
 */
class OcrResinScanner(private val content: CaptureContent) : ResinScanner {

    override fun scan(): ResinState? {
        val condensedText = ocr(CONDENSED_ROI_1920)
        val originalText = ocr(ORIGINAL_ROI_1920)
        return parseCounts(condensedText, originalText)
    }

    private fun ocr(rect1920: IntRect): String {
        val width = content.captureRectArea.width
        if (width <= 0) return ""
        val scale = width.toDouble() / 1920.0
        val rect = IntRect(
            (rect1920.x * scale).toInt(),
            (rect1920.y * scale).toInt(),
            (rect1920.width * scale).toInt().coerceAtLeast(1),
            (rect1920.height * scale).toInt().coerceAtLeast(1),
        )
        val ro = RecognitionObject().apply {
            recognitionType = RecognitionTypes.Ocr
            regionOfInterest = rect
        }
        return content.find(ro).text
    }

    companion object {
        /** 浓缩树脂数字区域（1920×1080）。 */
        val CONDENSED_ROI_1920 = IntRect(x = 1210, y = 16, width = 70, height = 48)

        /** 原粹树脂「当前/上限」区域。 */
        val ORIGINAL_ROI_1920 = IntRect(x = 1310, y = 16, width = 160, height = 48)

        /** 纯解析：OCR 文本 → 数量；读不到返回 null。 */
        fun parseCounts(condensedText: String, originalText: String): ResinState? {
            val condensed = condensedText.filter(Char::isDigit).toIntOrNull() ?: return null
            val numbers = Regex("\\d+").findAll(originalText).map { it.value }.toList()
            if (numbers.isEmpty()) return null
            val original = numbers[0].toIntOrNull() ?: return null
            return ResinState(original = original, condensed = condensed)
        }
    }
}
