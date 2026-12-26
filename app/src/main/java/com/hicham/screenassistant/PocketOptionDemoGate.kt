package com.hicham.screenassistant

enum class BrokerEnvironment { DEMO, REAL, UNKNOWN }

data class PocketOptionTradeIntent(
    val signalId: String,
    val asset: String,
    val direction: TradeSignal,
    val expiryMinutes: Int,
    val amount: Double,
    val environment: BrokerEnvironment,
    val createdAtMillis: Long = System.currentTimeMillis()
)

data class PocketOptionGateConfig(
    val maxAmount: Double = 1.0,
    val maxTradesPerUtcDay: Int = 10,
    val maxDailyLoss: Double = 3.0,
    val maxConsecutiveLosses: Int = 2,
    val minSignalAgeMillis: Long = 0L,
    val maxSignalAgeMillis: Long = 15_000L
)

data class PocketOptionGateResult(
    val approved: Boolean,
    val reason: String,
    val intent: PocketOptionTradeIntent? = null
)

/**
 * Demo-only validation gate. It never communicates with Pocket Option
 * and never places orders. A separately reviewed supported adapter is required.
 */
class PocketOptionDemoGate(
    private val config: PocketOptionGateConfig = PocketOptionGateConfig()
) {
    private var armed = false
    private var stoppedReason: String? = null
    private var utcDay = utcDayKey(System.currentTimeMillis())
    private var tradesToday = 0
    private var dailyNet = 0.0
    private var consecutiveLosses = 0
    private val seenSignalIds = mutableSetOf<String>()

    @Synchronized
    fun armDemoOnly(): Boolean {
        refreshDay()
        if (stoppedReason != null) return false
        armed = true
        return true
    }

    @Synchronized fun disarm() { armed = false }

    @Synchronized
    fun emergencyStop(reason: String = "أوقف المستخدم التنفيذ") {
        armed = false
        stoppedReason = reason
    }

    @Synchronized
    fun validate(intent: PocketOptionTradeIntent): PocketOptionGateResult {
        refreshDay()
        fun reject(message: String) = PocketOptionGateResult(false, message)
        if (!armed) return reject("التنفيذ غير مسلّح؛ فعّل وضع Demo يدوياً.")
        if (stoppedReason != null) return reject("تم الإيقاف: " + stoppedReason)
        if (intent.environment != BrokerEnvironment.DEMO)
            return reject("مرفوض: يسمح هذا المسار بحساب Demo فقط.")
        if (intent.signalId.isBlank() || intent.signalId.length > 128)
            return reject("معرّف الإشارة غير صالح.")
        if (intent.signalId in seenSignalIds) return reject("تم رفض إشارة مكررة.")
        if (intent.asset.isBlank() || intent.asset.length > 32)
            return reject("رمز الأصل غير صالح.")
        if (intent.direction == TradeSignal.WAIT) return reject("WAIT لا ينشئ صفقة.")
        if (intent.expiryMinutes !in setOf(1, 5))
            return reject("المدة المسموحة للاختبار: دقيقة أو 5 دقائق فقط.")
        if (!intent.amount.isFinite() || intent.amount <= 0.0 || intent.amount > config.maxAmount)
            return reject("قيمة الصفقة تتجاوز الحد التجريبي المسموح.")
        val age = System.currentTimeMillis() - intent.createdAtMillis
        if (age < config.minSignalAgeMillis || age > config.maxSignalAgeMillis)
            return reject("الإشارة قديمة أو توقيتها غير صالح.")
        if (tradesToday >= config.maxTradesPerUtcDay) return reject("تم بلوغ الحد اليومي للصفقات.")
        if (dailyNet <= -config.maxDailyLoss) return reject("تم بلوغ حد الخسارة اليومي.")
        if (consecutiveLosses >= config.maxConsecutiveLosses)
            return reject("تم بلوغ حد الخسائر المتتالية.")
        seenSignalIds.add(intent.signalId)
        tradesToday++
        return PocketOptionGateResult(
            true,
            "قُبلت نية الصفقة للاختبار التجريبي فقط؛ لم يُرسل أمر للمنصة.",
            intent
        )
    }

    @Synchronized
    fun recordDemoOutcome(netResult: Double) {
        require(netResult.isFinite()) { "نتيجة الصفقة غير صالحة." }
        refreshDay()
        dailyNet += netResult
        consecutiveLosses = if (netResult < 0.0) consecutiveLosses + 1 else 0
        if (dailyNet <= -config.maxDailyLoss || consecutiveLosses >= config.maxConsecutiveLosses) {
            armed = false
            stoppedReason = "تم تفعيل حد المخاطر تلقائياً."
        }
    }

    @Synchronized
    fun status(): String {
        refreshDay()
        return "Demo armed=" + armed +
            " | trades=" + tradesToday + "/" + config.maxTradesPerUtcDay +
            " | dailyNet=" + "%.2f".format(dailyNet) +
            " | lossStreak=" + consecutiveLosses +
            " | stopped=" + (stoppedReason ?: "no")
    }

    private fun refreshDay() {
        val today = utcDayKey(System.currentTimeMillis())
        if (today != utcDay) {
            utcDay = today
            tradesToday = 0
            dailyNet = 0.0
            consecutiveLosses = 0
            seenSignalIds.clear()
            stoppedReason = null
            armed = false
        }
    }

    private fun utcDayKey(now: Long): Long = now / 86_400_000L
}
