package com.bettergi.pocket.feature.daily

import android.content.SharedPreferences
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 每日流水线进度（按天重置）：
 * 记录月卡、树脂、副本、委托是否完成，以及当前阶段，App 被杀后重开能接着跑。
 */
class DailyStateStore(private val prefs: SharedPreferences) {

    private val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    data class State(
        val date: String,
        val monthlyCard: Boolean,
        val resin: Boolean,
        val domain: Boolean,
        val commission: Boolean,
        val stage: DailyStage.Stage,
    )

    fun today(now: Long = System.currentTimeMillis()): State {
        val date = dateFormat.format(Date(now))
        if (prefs.getString(KEY_DATE, null) != date) {
            prefs.edit()
                .putString(KEY_DATE, date)
                .putBoolean(KEY_MONTHLY, false)
                .putBoolean(KEY_RESIN, false)
                .putBoolean(KEY_DOMAIN, false)
                .putBoolean(KEY_COMMISSION, false)
                .putString(KEY_STAGE, DailyStage.Stage.MONTHLY_CARD.name)
                .apply()
        }
        return State(
            date = date,
            monthlyCard = prefs.getBoolean(KEY_MONTHLY, false),
            resin = prefs.getBoolean(KEY_RESIN, false),
            domain = prefs.getBoolean(KEY_DOMAIN, false),
            commission = prefs.getBoolean(KEY_COMMISSION, false),
            stage = runCatching {
                DailyStage.Stage.valueOf(prefs.getString(KEY_STAGE, null) ?: DailyStage.Stage.MONTHLY_CARD.name)
            }.getOrDefault(DailyStage.Stage.MONTHLY_CARD),
        )
    }

    /** 清空今日进度（用户重新开启总开关时调用）。 */
    fun resetToday() {
        prefs.edit()
            .remove(KEY_DATE)
            .remove(KEY_MONTHLY)
            .remove(KEY_RESIN)
            .remove(KEY_DOMAIN)
            .remove(KEY_COMMISSION)
            .remove(KEY_STAGE)
            .apply()
    }

    /** 只清掉某个阶段的完成状态（单独测试某个模块时用）。 */
    fun resetModule(stage: DailyStage.Stage) {
        prefs.edit().apply {
            when (stage) {
                DailyStage.Stage.MONTHLY_CARD -> putBoolean(KEY_MONTHLY, false)
                DailyStage.Stage.RESIN -> putBoolean(KEY_RESIN, false)
                DailyStage.Stage.DOMAIN -> putBoolean(KEY_DOMAIN, false)
                DailyStage.Stage.COMMISSION -> putBoolean(KEY_COMMISSION, false)
                else -> Unit
            }
        }.apply()
    }

    fun setStage(stage: DailyStage.Stage) {
        prefs.edit().putString(KEY_STAGE, stage.name).apply()
        DailyStage.current = stage
    }

    fun markMonthlyCard() = prefs.edit().putBoolean(KEY_MONTHLY, true).apply()

    fun markResin() = prefs.edit().putBoolean(KEY_RESIN, true).apply()

    fun markDomain() = prefs.edit().putBoolean(KEY_DOMAIN, true).apply()

    fun markCommission() = prefs.edit().putBoolean(KEY_COMMISSION, true).apply()

    /** 下一个未完成的阶段；全部完成返回 EXIT。 */
    fun nextStage(state: State = today()): DailyStage.Stage = when {
        !state.monthlyCard -> DailyStage.Stage.MONTHLY_CARD
        !state.resin -> DailyStage.Stage.RESIN
        !state.domain -> DailyStage.Stage.DOMAIN
        !state.commission -> DailyStage.Stage.COMMISSION
        else -> DailyStage.Stage.EXIT
    }

    companion object {
        private const val KEY_DATE = "daily_date"
        private const val KEY_MONTHLY = "daily_monthly_card"
        private const val KEY_RESIN = "daily_resin"
        private const val KEY_DOMAIN = "daily_domain"
        private const val KEY_COMMISSION = "daily_commission"
        private const val KEY_STAGE = "daily_stage"
    }
}
