package com.bettergi.pocket.feature.autoquest.plan

import com.bettergi.pocket.recognition.CaptureContent
import com.bettergi.pocket.recognition.IntRect
import com.bettergi.pocket.recognition.RecognitionObject
import com.bettergi.pocket.recognition.RecognitionTypes

/**
 * 对话选项区域 OCR：取屏幕右侧选项区域，清洗成从上到下的选项列表。
 */
object DialogueScanner {

    /** 右侧选项区域（1920×1080 参考）：大致 x 900~1800，y 120~960。 */
    val OPTIONS_ROI_1920 = IntRect(x = 900, y = 120, width = 900, height = 840)

    fun scan(content: CaptureContent): List<String> = DialogueOptionParser.parse(rawText(content))

    fun rawText(content: CaptureContent): String {
        val width = content.captureRectArea.width
        if (width <= 0) return ""
        val rect = CommissionPanelScanner.scaleRect(OPTIONS_ROI_1920, width)
        val ro = RecognitionObject().apply {
            recognitionType = RecognitionTypes.Ocr
            regionOfInterest = rect
        }
        return content.find(ro).text
    }
}
