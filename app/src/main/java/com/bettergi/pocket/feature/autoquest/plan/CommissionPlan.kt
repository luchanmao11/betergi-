package com.bettergi.pocket.feature.autoquest.plan

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** 委托类型：目前只区分对话类、战斗类、采集类与未知。 */
enum class CommissionKind { TALK, FIGHT, COLLECT, UNKNOWN }

/** 一个委托的完整流程（同一委托在不同地区可能有不同流程）。 */
data class CommissionPlan(
    val name: String,
    val region: String,
    val steps: List<CommissionStep>,
    /** 该委托资源在 assets 里的目录，例如 `commissions/冒险家安娜/蒙德城`。 */
    val assetDir: String = "",
) {
    /** 静态类型推断：优先看战斗/采集关键词，其次看是否只有对话步骤。 */
    val kind: CommissionKind = when {
        steps.any { it.isCombatish() } -> CommissionKind.FIGHT
        steps.any { it.isCollectish() } -> CommissionKind.COLLECT
        steps.any { it is CommissionStep.Dialogue } -> CommissionKind.TALK
        else -> CommissionKind.UNKNOWN
    }

    private fun CommissionStep.isCombatish(): Boolean {
        val stepText = when (this) {
            is CommissionStep.Unknown -> type + rawData
            else -> ""
        }
        val text = note.orEmpty() + stepText
        return text.contains("战斗") || text.contains("清理") || text.contains("击杀") ||
            text.contains("怪物") || text.contains("打怪")
    }

    private fun CommissionStep.isCollectish(): Boolean {
        val stepText = when (this) {
            is CommissionStep.Unknown -> type + rawData
            else -> ""
        }
        val text = note.orEmpty() + stepText
        return text.contains("采集") || text.contains("拾取") || text.contains("捡")
    }
}

object CommissionPlanParser {

    fun parse(name: String, region: String, json: String): CommissionPlan {
        val text = json.trimStart('\uFEFF').trimStart()
        // 上游有少量旧格式：一行一个动作（路线文件名 / 按键 / 等待），不是 JSON 数组。
        if (!text.startsWith("[")) {
            return CommissionPlan(name = name, region = region, steps = parseLegacyLines(text))
        }
        val array = JSONArray(text)
        val steps = ArrayList<CommissionStep>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            steps += parseStep(obj)
        }
        return CommissionPlan(name = name, region = region, steps = steps)
    }

    private fun parseLegacyLines(text: String): List<CommissionStep> =
        text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { line ->
                when {
                    line.endsWith(".json", ignoreCase = true) -> CommissionStep.Path(routeFile = line)
                    line.toLongOrNull() != null -> CommissionStep.Wait(millisMs = line.toLong())
                    line.length <= 3 -> CommissionStep.Interact(originalKey = line)
                    else -> CommissionStep.Unknown(type = "文本", rawData = line)
                }
            }
            .toList()

    fun parseFile(name: String, region: String, file: File): CommissionPlan =
        parse(name, region, file.readText())

    private fun parseStep(obj: JSONObject): CommissionStep {
        val type = obj.optString("type").trim()
        val note = obj.optString("note").takeIf { it.isNotBlank() }
        return when (type) {
            "地图追踪" -> CommissionStep.Path(
                routeFile = obj.optString("data"),
                note = note,
            )

            "对话" -> {
                val data = obj.optJSONObject("data")
                CommissionStep.Dialogue(
                    skipCount = data?.optInt("skipCount", 0) ?: 0,
                    priorityOptions = data.stringList("priorityOptions"),
                    npcWhiteList = data.stringList("npcWhiteList"),
                    note = note,
                )
            }

            "按键" -> CommissionStep.Interact(
                originalKey = obj.optString("data").takeIf { it.isNotBlank() },
                note = note,
            )

            "等待" -> CommissionStep.Wait(
                millisMs = obj.opt("data")?.toString()?.toLongOrNull() ?: 0L,
                note = note,
            )

            "委托描述检测" -> {
                val data = obj.optJSONObject("data")
                CommissionStep.Branch(
                    description = data?.optString("description").orEmpty(),
                    executeFile = data?.optString("executeFile").orEmpty(),
                    runType = data?.optString("runType").orEmpty(),
                    useKeyword = data?.optBoolean("useKeyword", true) ?: true,
                    note = note,
                )
            }

            else -> CommissionStep.Unknown(
                type = type,
                rawData = obj.opt("data")?.toString().orEmpty(),
                note = note,
            )
        }
    }

    private fun JSONObject?.stringList(key: String): List<String> {
        val array = this?.optJSONArray(key) ?: return emptyList()
        return (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotBlank) }
    }
}