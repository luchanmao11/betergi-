package com.bettergi.pocket.feature.resin

import com.bettergi.pocket.feature.autoquest.plan.CommissionPanelScanner
import com.bettergi.pocket.recognition.CaptureContent
import com.bettergi.pocket.recognition.IntRect
import com.bettergi.pocket.recognition.RecognitionObject
import com.bettergi.pocket.recognition.RecognitionTypes
import com.bettergi.pocket.util.PocketLog

/**
 * 从合成界面顶部读树脂数量（1920×1080 参考坐标，按捕获宽度等比缩放）。
 *
 * 新版 UI 顶部顺序：浓缩图标+数量 ｜ 原粹 200/200 ｜ 摩拉。
 * 为了抗布局差异，先按「浓缩区 + 原粹区」分别 OCR，失败再用整条树脂栏兜底。
 */
class OcrResinScanner(private val content: CaptureContent) : ResinScanner {

    var lastRawText: String = ""
        private set

    override fun scan(): ResinState? {
        val condensedText = ocr(CONDENSED_ROI_1920)
        val originalText = ocr(ORIGINAL_ROI_1920)
        parseCounts(condensedText, originalText)?.let {
            lastRawText = "浓缩[$condensedText] 原粹[$originalText]"
            return it
        }
        val wide = ocr(WIDE_ROI_1920)
        lastRawText = "浓缩[$condensedText] 原粹[$originalText] 全栏[$wide]"
        PocketLog.i(TAG, "树脂数量 OCR 原始文本：$lastRawText")
        return parseWide(wide)
    }

    private fun ocr(rect1920: IntRect): String {
        val width = content.captureRectArea.width
        if (width <= 0) return ""
        val rect = CommissionPanelScanner.scaleRect(rect1920, width)
        val ro = RecognitionObject().apply {
            recognitionType = RecognitionTypes.Ocr
            regionOfInterest = rect
        }
        return runCatching { content.find(ro).text }.getOrDefault("")
    }

    companion object {
        private const val TAG = "BetterGI.Resin"

        /** 浓缩树脂图标+数字。 */
        val CONDENSED_ROI_1920 = IntRect(x = 1180, y = 10, width = 100, height = 60)

        /** 原粹树脂「当前/上限」。 */
        val ORIGINAL_ROI_1920 = IntRect(x = 1310, y = 10, width = 170, height = 60)

        /** 整条树脂栏兜底。 */
        val WIDE_ROI_1920 = IntRect(x = 1170, y = 8, width = 420, height = 64)

        /** 纯解析：OCR 文本 → 数量；读不到返回 null。 */
        fun parseCounts(condensedText: String, originalText: String): ResinState? {
            val condensed = condensedText.filter(Char::isDigit).toIntOrNull() ?: return null
            val pair = Regex("(\\d+)\\s*/\\s*(\\d+)").find(originalText)
            val original = (pair?.groupValues?.get(1) ?: Regex("\\d+").find(originalText)?.value)
                ?.toIntOrNull() ?: return null
            return ResinState(original = original, condensed = condensed)
        }

        /** 整栏文本兜底解析：找 x/y 作为原粹，之前最近一个数字作为浓缩。 */
        fun parseWide(text: String): ResinState? {
            val pair = Regex("(\\d+)\\s*/\\s*(\\d+)").find(text) ?: return null
            val original = pair.groupValues[1].toIntOrNull() ?: return null
            val before = text.substring(0, pair.range.first)
            val condensed = Regex("\\d+").findAll(before).lastOrNull()?.value?.toIntOrNull() ?: return null
            return ResinState(original = original, condensed = condensed)
        }
    }
}
