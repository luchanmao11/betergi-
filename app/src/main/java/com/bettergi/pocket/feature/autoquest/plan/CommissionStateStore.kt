package com.bettergi.pocket.feature.autoquest.plan

import android.content.SharedPreferences
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 每日委托进度（按天重置，持久化到 SharedPreferences）。
 *
 * 目前记录：
 *  - 委托奖励是否已领取（凯瑟琳对话出现「今日奖励已领取」即认为领过）；
 *  - 派遣是否已完成（点过「确认」）；
 *  - 已完成委托数（由执行器逐条累加）。
 */
class CommissionStateStore(private val prefs: SharedPreferences) {

    data class Today(
        val date: String,
        val rewardClaimed: Boolean,
        val dispatched: Boolean,
        val completed: Int,
    )

    private val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    fun today(now: Long = System.currentTimeMillis()): Today {
        val date = dateFormat.format(Date(now))
        val storedDate = prefs.getString(KEY_DATE, null)
        if (storedDate != date) {
            prefs.edit()
                .putString(KEY_DATE, date)
                .putBoolean(KEY_REWARD_CLAIMED, false)
                .putBoolean(KEY_DISPATCHED, false)
                .putInt(KEY_COMPLETED, 0)
                .apply()
            return Today(date, rewardClaimed = false, dispatched = false, completed = 0)
        }
        return Today(
            date = date,
            rewardClaimed = prefs.getBoolean(KEY_REWARD_CLAIMED, false),
            dispatched = prefs.getBoolean(KEY_DISPATCHED, false),
            completed = prefs.getInt(KEY_COMPLETED, 0),
        )
    }

    fun markRewardClaimed() {
        ensureToday()
        prefs.edit().putBoolean(KEY_REWARD_CLAIMED, true).apply()
    }

    fun markDispatched() {
        ensureToday()
        prefs.edit().putBoolean(KEY_DISPATCHED, true).apply()
    }

    fun setCompleted(count: Int) {
        ensureToday()
        prefs.edit().putInt(KEY_COMPLETED, count.coerceAtLeast(0)).apply()
    }

    fun resetToday() {
        prefs.edit()
            .remove(KEY_DATE)
            .remove(KEY_REWARD_CLAIMED)
            .remove(KEY_DISPATCHED)
            .remove(KEY_COMPLETED)
            .apply()
    }

    private fun ensureToday() {
        today()
    }

    companion object {
        private const val KEY_DATE = "commission_date"
        private const val KEY_REWARD_CLAIMED = "commission_reward_claimed"
        private const val KEY_DISPATCHED = "commission_dispatched"
        private const val KEY_COMPLETED = "commission_completed"
    }
}
