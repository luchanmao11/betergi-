package com.bettergi.pocket.feature.resin

/**
 * 树脂数量扫描器：从当前画面读取原粹/浓缩数量。
 *
 * 具体实现依赖「树脂图标 + 数字」模板（后续提供），
 * 现在先定义接口，方便 UI/流程与识别解耦。
 */
interface ResinScanner {
    /** 读不到（界面没打开/模板不匹配）返回 null。 */
    fun scan(): ResinState?
}
