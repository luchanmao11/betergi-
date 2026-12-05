package com.bettergi.pocket.feature.autoquest.plan

import com.bettergi.pocket.recognition.CaptureContent
import com.bettergi.pocket.recognition.IntRect
import com.bettergi.pocket.recognition.RecognitionObject
import com.bettergi.pocket.recognition.RecognitionTypes

/**
 * 「任务」面板里委托列表的 OCR 扫描。
 *
 * 区域按 1920×1080 参考坐标定义，运行时按 captureRectArea 宽度等比缩放，
 * 适配不同分辨率。识别不出来时返回空列表（调用方按"没有委托"处理）。
 */
object CommissionPanelScanner {

    /** 「任务」面板左侧列表区域（1920×1080 参考）。 */
    val LIST_ROI_1920 = IntRect(x = 80, y = 100, width = 560, height = 900)

    /** 冒险之证 →「委托」页的列表区域（1920×1080 参考，实机 2412×1080 截图换算）。 */
    val BOOK_LIST_ROI_1920 = IntRect(x = 770, y = 150, width = 470, height = 560)

    fun scan(content: CaptureContent): List<CommissionTaskListParser.Entry> {
        val text = ocrText(content, LIST_ROI_1920)
        return CommissionTaskListParser.parse(text)
    }

    fun scanNames(content: CaptureContent): List<String> =
        CommissionTaskListParser.parseNames(ocrText(content, LIST_ROI_1920))

    /** 冒险之证「委托」页：OCR 委托名称列表。 */
    fun scanBook(content: CaptureContent): List<CommissionTaskListParser.Entry> =
        CommissionTaskListParser.parse(ocrText(content, BOOK_LIST_ROI_1920))

    private fun ocrText(content: CaptureContent, rect1920: IntRect): String {
        val width = content.captureRectArea.width
        if (width <= 0) return ""
        val rect = scaleRect(rect1920, width)
        val ro = RecognitionObject().apply {
            recognitionType = RecognitionTypes.Ocr
            regionOfInterest = rect
        }
        return content.find(ro).text
    }

    /** 参考坐标 → 当前捕获坐标（宽度等比，且限制在捕获区域内）。 */
    fun scaleRect(rect1920: IntRect, captureWidth: Int, captureHeight: Int = 1080): IntRect {
        if (captureWidth <= 0) return IntRect.EMPTY
        val scale = captureWidth.toDouble() / 1920.0
        val x = (rect1920.x * scale).toInt().coerceAtLeast(0)
        val y = (rect1920.y * scale).toInt().coerceAtLeast(0)
        val w = (rect1920.width * scale).toInt().coerceAtLeast(1)
        val h = (rect1920.height * scale).toInt().coerceAtLeast(1)
        val maxW = (captureWidth - x).coerceAtLeast(1)
        val maxH = (captureHeight - y).coerceAtLeast(1)
        return IntRect(x, y, minOf(w, maxW), minOf(h, maxH))
    }
}
