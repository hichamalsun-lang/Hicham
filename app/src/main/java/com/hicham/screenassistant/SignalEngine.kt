package com.hicham.screenassistant

import java.util.Locale
import kotlin.math.sqrt

enum class TradeSignal { CALL, PUT, WAIT }

data class SignalResult(
    val signal: TradeSignal,
    val confidence: Int,
    val durationMinutes: Int?,
    val reasons: List<String>,
    val candleCount: Int
) {
    fun toDisplayText(): String = buildString {
        append("الإشارة: ").append(signal.name).append('\n')
        append("الثقة التقديرية: ").append(confidence).append("%\n")
        append("المدة المقترحة: ")
        append(durationMinutes?.let { it.toString() + " دقيقة" } ?: "لا دخول").append('\n')
        append("عدد الأسعار: ").append(candleCount).append('\n')
        append("الأسباب:")
        reasons.forEach { append("\n• ").append(it) }
    }
}

object SignalEngine {
    fun parsePrices(raw: String): List<Double> =
        Regex("-?\\d+(?:[.,]\\d+)?")
            .findAll(raw)
            .mapNotNull { it.value.replace(',', '.').toDoubleOrNull() }
            .filter { it.isFinite() && it > 0.0 }
            .toList()

    fun analyze(closes: List<Double>, telegramText: String = ""): SignalResult {
        val reasons = mutableListOf<String>()
        if (closes.size < 20) {
            return SignalResult(
                TradeSignal.WAIT, 0, null,
                listOf("يلزم إدخال 20 سعراً صحيحاً على الأقل؛ المتاح " + closes.size + "."),
                closes.size
            )
        }
        val ema7 = ema(closes, 7)
        val ema20 = ema(closes, 20)
        val last = closes.last()
        val previous = closes[closes.lastIndex - 1]
        val recent = closes.takeLast(5)
        val rising = recent.zipWithNext().count { it.second > it.first }
        val falling = recent.zipWithNext().count { it.second < it.first }
        val mean = closes.takeLast(20).average()
        val variance = closes.takeLast(20).map { (it - mean) * (it - mean) }.average()
        val upper = mean + 2.0 * sqrt(variance)
        val lower = mean - 2.0 * sqrt(variance)

        var bull = 0
        var bear = 0
        if (ema7 > ema20) { bull += 2; reasons.add("EMA 7 أعلى من EMA 20.") }
        else if (ema7 < ema20) { bear += 2; reasons.add("EMA 7 أسفل EMA 20.") }
        if (last > ema7) { bull++; reasons.add("السعر أعلى EMA 7.") }
        else if (last < ema7) { bear++; reasons.add("السعر أسفل EMA 7.") }
        if (rising >= 3) { bull++; reasons.add("حركة آخر الأسعار تميل للصعود.") }
        if (falling >= 3) { bear++; reasons.add("حركة آخر الأسعار تميل للهبوط.") }
        if (last >= upper) reasons.add("السعر قريب من/فوق الحد العلوي لبولينجر؛ احذر مطاردة الصعود.")
        if (last <= lower) reasons.add("السعر قريب من/تحت الحد السفلي لبولينجر؛ احذر مطاردة الهبوط.")
        if (previous == last) reasons.add("لا يوجد تغير في آخر سعر.")

        val telegram = parseTelegramDirection(telegramText)
        if (telegram == TradeSignal.CALL) {
            if (bull > bear) { bull++; reasons.add("نص التوصية يدعم الصعود.") }
            else reasons.add("توصية CALL لا تتوافق بوضوح مع حركة الأسعار.")
        } else if (telegram == TradeSignal.PUT) {
            if (bear > bull) { bear++; reasons.add("نص التوصية يدعم الهبوط.") }
            else reasons.add("توصية PUT لا تتوافق بوضوح مع حركة الأسعار.")
        } else if (telegramText.isNotBlank()) {
            reasons.add("لم أستطع استخراج اتجاه واضح من نص التوصية.")
        }

        val total = bull + bear
        val dominant = maxOf(bull, bear)
        val confidence = if (total == 0) 0 else ((dominant.toDouble() / total) * 100).toInt()
        val signal = when {
            bull >= 4 && bull > bear && confidence >= 68 -> TradeSignal.CALL
            bear >= 4 && bear > bull && confidence >= 68 -> TradeSignal.PUT
            else -> TradeSignal.WAIT
        }
        val duration = when {
            signal == TradeSignal.WAIT -> null
            confidence >= 82 && dominant >= 5 -> 5
            else -> 1
        }
        if (signal == TradeSignal.WAIT) reasons.add("الإشارات غير كافية أو متعارضة؛ الانتظار أفضل.")
        else reasons.add("هذه إشارة تحليلية وليست أمراً بتنفيذ صفقة.")
        return SignalResult(signal, confidence, duration, reasons, closes.size)
    }

    private fun ema(values: List<Double>, period: Int): Double {
        val alpha = 2.0 / (period + 1.0)
        var value = values.first()
        for (i in 1 until values.size) value = values[i] * alpha + value * (1.0 - alpha)
        return value
    }

    private fun parseTelegramDirection(text: String): TradeSignal {
        if (text.isBlank()) return TradeSignal.WAIT
        val t = text.lowercase(Locale.ROOT)
        val call = listOf("call", "buy", "شراء", "صعود", "up", "⬆").any { it in t }
        val put = listOf("put", "sell", "بيع", "هبوط", "down", "⬇").any { it in t }
        return when {
            call && !put -> TradeSignal.CALL
            put && !call -> TradeSignal.PUT
            else -> TradeSignal.WAIT
        }
    }
}
