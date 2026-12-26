package com.hicham.screenassistant

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.max
import kotlin.math.min

data class VisualCandle(
    val bullish: Boolean,
    val bodyPercent: Int,
    val upperWickPercent: Int,
    val lowerWickPercent: Int
)
data class CandleImageResult(
    val candles: List<VisualCandle>,
    val direction: String,
    val notes: List<String>
)

/**
 * Experimental screenshot candle detector.
 * Detects red/green candle-shaped pixel clusters and estimates body/wick proportions.
 * It deliberately never emits a trade instruction.
 */
object CandleImageAnalyzer {
    private data class PixelCandle(
        val left: Int, val right: Int, val top: Int, val bottom: Int,
        val bodyTop: Int, val bodyBottom: Int, val bullish: Boolean
    )

    fun analyze(bitmap: Bitmap): CandleImageResult {
        require(bitmap.width >= 120 && bitmap.height >= 120) { "دقة الصورة صغيرة جداً" }
        val x0 = (bitmap.width * 0.30f).toInt()
        val x1 = (bitmap.width * 0.97f).toInt()
        val y0 = (bitmap.height * 0.12f).toInt()
        val y1 = (bitmap.height * 0.88f).toInt()
        val active = BooleanArray(x1 - x0)
        val greenCounts = IntArray(x1 - x0)
        val redCounts = IntArray(x1 - x0)

        fun kind(color: Int): Int {
            val r = Color.red(color); val g = Color.green(color); val b = Color.blue(color)
            val maxC = max(r, max(g, b)); val minC = min(r, min(g, b))
            if (maxC < 75 || maxC - minC < 38) return 0
            return when {
                g > r * 1.22 && g > b * 1.08 -> 1
                r > g * 1.22 && r > b * 1.12 -> 2
                else -> 0
            }
        }

        val step = max(1, min(bitmap.width, bitmap.height) / 700)
        for (x in x0 until x1 step step) {
            var gr = 0; var rd = 0
            for (y in y0 until y1 step step) {
                when (kind(bitmap.getPixel(x, y))) { 1 -> gr++; 2 -> rd++ }
            }
            val idx = x - x0
            greenCounts[idx] = gr; redCounts[idx] = rd
            active[idx] = gr + rd >= 2
        }

        val groups = mutableListOf<Pair<Int, Int>>()
        var begin = -1
        var lastX = -1
        val maxGap = max(2, bitmap.width / 220)
        for (i in active.indices) {
            if (active[i]) {
                if (begin < 0) begin = i
                else if (i - lastX > maxGap) {
                    if (lastX - begin >= 1) groups.add(Pair(begin + x0, lastX + x0))
                    begin = i
                }
                lastX = i
            }
        }
        if (begin >= 0 && lastX - begin >= 1) groups.add(Pair(begin + x0, lastX + x0))

        val detected = mutableListOf<PixelCandle>()
        for ((left, right) in groups) {
            val width = right - left + 1
            if (width > bitmap.width / 35) continue
            var green = 0; var red = 0
            val rowCounts = IntArray(y1 - y0)
            for (x in left..right step step) for (y in y0 until y1 step step) {
                val k = kind(bitmap.getPixel(x, y))
                if (k == 1) { green++; rowCounts[y - y0]++ }
                if (k == 2) { red++; rowCounts[y - y0]++ }
            }
            val total = green + red
            if (total < 5) continue
            val bullish = green >= red
            val bodyThreshold = max(2, (width / step * 0.28f).toInt())
            val bodyRows = rowCounts.indices.filter { rowCounts[it] >= bodyThreshold }
            if (bodyRows.isEmpty()) continue
            val topBody = bodyRows.first() * step + y0
            val bottomBody = min(y1 - 1, bodyRows.last() * step + y0)
            val allRows = rowCounts.indices.filter { rowCounts[it] > 0 }
            if (allRows.isEmpty()) continue
            val high = allRows.first() * step + y0
            val low = min(y1 - 1, allRows.last() * step + y0)
            if (bottomBody <= topBody || low <= high) continue
            detected.add(PixelCandle(left, right, high, low, topBody, bottomBody, bullish))
        }

        val selected = detected.takeLast(12)
        val visual = selected.map { c ->
            val range = max(1, c.bottom - c.top)
            val body = c.bodyBottom - c.bodyTop
            val upper = c.bodyTop - c.top
            val lower = c.bottom - c.bodyBottom
            VisualCandle(
                c.bullish,
                (body * 100 / range).coerceIn(0, 100),
                (upper * 100 / range).coerceIn(0, 100),
                (lower * 100 / range).coerceIn(0, 100)
            )
        }

        val notes = mutableListOf<String>()
        if (visual.size < 5) {
            notes.add("لم يتم التعرف بثقة على خمس شموع على الأقل؛ جرّب صورة أوضح ومقربة لمنطقة الشارت.")
            return CandleImageResult(visual, "UNKNOWN", notes)
        }
        val recent = selected.takeLast(5)
        val centers = recent.map { (it.bodyTop + it.bodyBottom) / 2.0 }
        val rising = centers.last() < centers.first()
        val falling = centers.last() > centers.first()
        val bullCount = recent.count { it.bullish }
        val bearCount = recent.size - bullCount
        val last = visual.last()
        val upperRejection = last.upperWickPercent >= 45
        val lowerRejection = last.lowerWickPercent >= 45
        val direction = when {
            rising && bullCount >= 3 -> "UP"
            falling && bearCount >= 3 -> "DOWN"
            else -> "UNKNOWN"
        }
        notes.add("اتجاه آخر خمس شموع: " + when(direction) { "UP" -> "صاعد مبدئياً"; "DOWN" -> "هابط مبدئياً"; else -> "متذبذب أو غير حاسم" })
        if (upperRejection) notes.add("الشمعة الأخيرة لها فتيل علوي طويل؛ احتمال رفض سعري يحتاج تأكيداً.")
        if (lowerRejection) notes.add("الشمعة الأخيرة لها فتيل سفلي طويل؛ احتمال رفض سعري يحتاج تأكيداً.")
        if (last.bodyPercent < 20) notes.add("جسم الشمعة الأخيرة صغير؛ قد تكون دوجي/تردد.")
        return CandleImageResult(visual, direction, notes)
    }
}
