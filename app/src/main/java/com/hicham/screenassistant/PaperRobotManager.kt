package com.hicham.screenassistant

import kotlin.math.abs
import kotlin.math.max

enum class RobotStatus { STOPPED, RUNNING, STOPPED_BY_RISK }

data class RobotSettings(
    val strategyName: String = "BrainCore Multi-Strategy",
    val stake: Double = 1.0,
    val dailyLossLimit: Double = 3.0,
    val profitTarget: Double = 3.0,
    val maxLossStreak: Int = 2,
    val trailingEnabled: Boolean = false,
    val trailingGiveback: Double = 1.0,
    val martingaleEnabled: Boolean = false
)

data class RobotSnapshot(
    val status: RobotStatus,
    val wins: Int,
    val losses: Int,
    val netPnl: Double,
    val lossStreak: Int,
    val peakPnl: Double,
    val trailingFloor: Double?,
    val message: String
) {
    fun display(): String = buildString {
        append("حالة الروبوت: ").append(
            when (status) {
                RobotStatus.STOPPED -> "متوقف"
                RobotStatus.RUNNING -> "يعمل في وضع المحاكاة"
                RobotStatus.STOPPED_BY_RISK -> "توقف بسبب حد المخاطر"
            }
        )
        append("\nالاستراتيجية: ").append(message)
        append("\nالنتائج التجريبية: ").append(wins).append(" ربح / ").append(losses).append(" خسارة")
        append("\nصافي المحاكاة: ").append("%.2f".format(netPnl))
        append("\nالخسائر المتتالية: ").append(lossStreak)
        append("\nأعلى صافي: ").append("%.2f".format(peakPnl))
        trailingFloor?.let { append("\nحد التراجع المتحرك الافتراضي: ").append("%.2f".format(it)) }
    }
}

/**
 * Elirox-inspired robot lifecycle and risk controls.
 * This class is paper-only: it never connects to a broker or places orders.
 */
class PaperRobotManager {
    private var settings = RobotSettings()
    private var status = RobotStatus.STOPPED
    private var wins = 0
    private var losses = 0
    private var netPnl = 0.0
    private var lossStreak = 0
    private var peakPnl = 0.0
    private var message = "لم يبدأ"

    @Synchronized
    fun start(newSettings: RobotSettings): RobotSnapshot {
        require(newSettings.stake > 0.0 && newSettings.stake.isFinite()) { "قيمة الصفقة يجب أن تكون أكبر من صفر." }
        require(newSettings.dailyLossLimit > 0.0 && newSettings.dailyLossLimit.isFinite()) { "حد الخسارة اليومي غير صحيح." }
        require(newSettings.profitTarget > 0.0 && newSettings.profitTarget.isFinite()) { "هدف الربح غير صحيح." }
        require(newSettings.maxLossStreak in 1..20) { "حد الخسائر المتتالية يجب أن يكون من 1 إلى 20." }
        require(!newSettings.martingaleEnabled) { "المارتينجال معطل في هذه النسخة." }
        require(!newSettings.trailingEnabled || (newSettings.trailingGiveback > 0.0 && newSettings.trailingGiveback.isFinite())) {
            "قيمة التراجع المتحرك غير صحيحة."
        }
        settings = newSettings
        status = RobotStatus.RUNNING
        wins = 0
        losses = 0
        netPnl = 0.0
        lossStreak = 0
        peakPnl = 0.0
        message = settings.strategyName
        return snapshot()
    }

    @Synchronized
    fun stop(): RobotSnapshot {
        status = RobotStatus.STOPPED
        message = settings.strategyName + " • إيقاف يدوي"
        return snapshot()
    }

    /** Records a manually entered paper outcome. Positive = win, negative = loss. */
    @Synchronized
    fun recordPaperOutcome(profitLoss: Double): RobotSnapshot {
        check(status == RobotStatus.RUNNING) { "ابدأ وضع المحاكاة أولاً." }
        require(profitLoss.isFinite() && profitLoss != 0.0) { "أدخل نتيجة موجبة أو سالبة." }
        netPnl += profitLoss
        if (profitLoss > 0) {
            wins++
            lossStreak = 0
        } else {
            losses++
            lossStreak++
        }
        peakPnl = max(peakPnl, netPnl)
        val trailingFloor = if (settings.trailingEnabled && peakPnl > 0.0) {
            peakPnl - settings.trailingGiveback
        } else null

        val stopReason = when {
            netPnl <= -abs(settings.dailyLossLimit) -> "تم بلوغ حد الخسارة المحدد."
            netPnl >= settings.profitTarget -> "تم بلوغ هدف الربح المحدد."
            lossStreak >= settings.maxLossStreak -> "تم بلوغ حد الخسائر المتتالية."
            trailingFloor != null && netPnl <= trailingFloor -> "تم تفعيل حد التراجع المتحرك الافتراضي."
            else -> null
        }
        if (stopReason != null) {
            status = RobotStatus.STOPPED_BY_RISK
            message = settings.strategyName + " • " + stopReason
        }
        return snapshot()
    }

    @Synchronized
    fun snapshot(): RobotSnapshot {
        val floor = if (settings.trailingEnabled && peakPnl > 0.0) {
            peakPnl - settings.trailingGiveback
        } else null
        return RobotSnapshot(status, wins, losses, netPnl, lossStreak, peakPnl, floor, message)
    }
}
