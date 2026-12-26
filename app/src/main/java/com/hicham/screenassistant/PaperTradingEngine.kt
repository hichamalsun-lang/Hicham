package com.hicham.screenassistant

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

data class PaperTrade(
    val asset: String,
    val direction: TradeSignal,
    val entryPrice: Double,
    val stake: Double,
    val durationMinutes: Int,
    val openedAt: Long,
    val exitPrice: Double? = null,
    val pnl: Double? = null
) {
    val settled: Boolean get() = exitPrice != null && pnl != null
}

data class BacktestReport(
    val trades: Int,
    val wins: Int,
    val losses: Int,
    val skipped: Int,
    val netPnl: Double,
    val winRate: Double,
    val note: String
) {
    fun display(): String = buildString {
        append("نتيجة الاختبار الرجعي على البيانات المدخلة\n")
        append("الصفقات: ").append(trades).append(" | ربح: ").append(wins)
            .append(" | خسارة: ").append(losses).append(" | WAIT/مستبعد: ").append(skipped).append('\n')
        append("نسبة الفوز التاريخية داخل العينة: ").append("%.1f".format(winRate)).append("%\n")
        append("صافي المحاكاة: ").append("%.2f".format(netPnl)).append('\n')
        append(note)
    }
}

/**
 * Persistent paper-only ledger plus a simple chronological replay.
 * No broker API, order placement, or martingale is used.
 */
class PaperTradingEngine(context: Context) {
    private val prefs = context.getSharedPreferences("hicham_paper_trades", Context.MODE_PRIVATE)
    private val key = "trades_v1"

    @Synchronized
    fun openFromSignal(result: BrainResult, asset: String, candles: List<OhlcCandle>, stake: Double): PaperTrade? {
        if (result.signal == TradeSignal.WAIT || candles.isEmpty()) return null
        require(stake > 0.0 && stake.isFinite()) { "قيمة الصفقة غير صحيحة." }
        val existing = pendingTrade()
        if (existing != null) return null
        val trade = PaperTrade(
            asset = asset.trim(),
            direction = result.signal,
            entryPrice = candles.last().close,
            stake = stake,
            durationMinutes = result.minutes ?: 1,
            openedAt = System.currentTimeMillis()
        )
        val all = readTrades()
        all.put(toJson(trade))
        prefs.edit().putString(key, all.toString()).apply()
        return trade
    }

    @Synchronized
    fun pendingTrade(): PaperTrade? = readTrades().let { array ->
        for (i in array.length() - 1 downTo 0) {
            val trade = fromJson(array.optJSONObject(i) ?: continue)
            if (!trade.settled) return@let trade
        }
        null
    }

    @Synchronized
    fun settle(exitPrice: Double): PaperTrade {
        require(exitPrice > 0.0 && exitPrice.isFinite()) { "سعر الإغلاق غير صحيح." }
        val all = readTrades()
        var pendingIndex = -1
        var pending: PaperTrade? = null
        for (i in all.length() - 1 downTo 0) {
            val item = all.optJSONObject(i) ?: continue
            val parsed = fromJson(item)
            if (!parsed.settled) {
                pendingIndex = i
                pending = parsed
                break
            }
        }
        val trade = pending ?: error("لا توجد صفقة تجريبية معلقة.")
        val won = if (trade.direction == TradeSignal.CALL) exitPrice > trade.entryPrice else exitPrice < trade.entryPrice
        val pnl = if (won) trade.stake * 0.8 else -trade.stake
        val closed = trade.copy(exitPrice = exitPrice, pnl = pnl)
        all.put(pendingIndex, toJson(closed))
        prefs.edit().putString(key, all.toString()).apply()
        return closed
    }

    @Synchronized
    fun history(): List<PaperTrade> {
        val all = readTrades()
        return (0 until all.length()).mapNotNull { i ->
            all.optJSONObject(i)?.let(::fromJson)
        }
    }

    @Synchronized
    fun summary(): String {
        val all = history()
        val settled = all.filter { it.settled }
        val wins = settled.count { (it.pnl ?: 0.0) > 0.0 }
        val losses = settled.size - wins
        val pnl = settled.sumOf { it.pnl ?: 0.0 }
        return "سجل الصفقات التجريبية: ${all.size}\nمغلقة: ${settled.size} | ربح: $wins | خسارة: $losses\nصافي النتائج: ${"%.2f".format(pnl)}"
    }

    fun backtest(candles: List<OhlcCandle>, asset: String, stake: Double, payout: Double = 0.8): BacktestReport {
        require(stake > 0.0 && stake.isFinite()) { "قيمة الصفقة غير صحيحة." }
        require(payout in 0.0..1.0) { "نسبة العائد غير صحيحة." }
        if (candles.size < 62) {
            return BacktestReport(0, 0, 0, candles.size, 0.0, 0.0, "يلزم 62 شمعة M1 على الأقل لتجربة انتهاء دقيقة واحدة.")
        }
        var trades = 0
        var wins = 0
        var losses = 0
        var skipped = 0
        var net = 0.0
        // Each input candle is assumed to be one minute. Signal uses only candles up to index i;
        // outcome uses a later close, avoiding use of future data in the signal itself.
        for (i in 59 until candles.lastIndex) {
            val window = candles.subList(0, i + 1)
            val result = BrainCore.analyze(window, asset, "")
            val signal = result.signal
            if (signal == TradeSignal.WAIT) {
                skipped++
                continue
            }
            val horizon = (result.minutes ?: 1).coerceIn(1, 5)
            val exitIndex = i + horizon
            if (exitIndex >= candles.size) {
                skipped++
                continue
            }
            val entry = candles[i].close
            val exit = candles[exitIndex].close
            val won = if (signal == TradeSignal.CALL) exit > entry else exit < entry
            trades++
            if (won) {
                wins++
                net += stake * payout
            } else {
                losses++
                net -= stake
            }
        }
        val rate = if (trades == 0) 0.0 else wins * 100.0 / trades
        return BacktestReport(
            trades, wins, losses, skipped, net, rate,
            "افتراضات الاختبار: كل شمعة = دقيقة، الدخول عند إغلاق شمعة الإشارة، والانتهاء بعد 1–5 شموع وفق قرار المحرك، عائد الفوز المفترض 80%، دون سبريد أو انزلاق. هذه نتيجة تاريخية داخل العينة وليست ضماناً للمستقبل."
        )
    }

    private fun readTrades(): JSONArray = try {
        JSONArray(prefs.getString(key, "[]") ?: "[]")
    } catch (_: Exception) {
        JSONArray()
    }

    private fun toJson(t: PaperTrade) = JSONObject().apply {
        put("asset", t.asset)
        put("direction", t.direction.name)
        put("entry", t.entryPrice)
        put("stake", t.stake)
        put("duration", t.durationMinutes)
        put("openedAt", t.openedAt)
        if (t.exitPrice != null) put("exit", t.exitPrice)
        if (t.pnl != null) put("pnl", t.pnl)
    }

    private fun fromJson(o: JSONObject) = PaperTrade(
        asset = o.optString("asset", ""),
        direction = runCatching { TradeSignal.valueOf(o.optString("direction", "WAIT")) }.getOrDefault(TradeSignal.WAIT),
        entryPrice = o.optDouble("entry", 0.0),
        stake = o.optDouble("stake", 0.0),
        durationMinutes = o.optInt("duration", 1),
        openedAt = o.optLong("openedAt", 0L),
        exitPrice = if (o.has("exit")) o.optDouble("exit") else null,
        pnl = if (o.has("pnl")) o.optDouble("pnl") else null
    )
}
