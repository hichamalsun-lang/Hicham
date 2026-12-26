package com.hicham.screenassistant

import android.graphics.Bitmap
import android.graphics.Color
import com.google.mlkit.vision.text.Text
import kotlin.math.abs
import kotlin.math.max

data class PriceZone(val kind: String, val y: Int, val touches: Int, val priceText: String?)

object SupportResistanceAnalyzer {
    private data class AxisLabel(val y: Int, val value: Double, val raw: String)

    fun analyze(bitmap: Bitmap, ocr: Text): List<PriceZone> {
        val w = bitmap.width; val h = bitmap.height
        val xStart = (w * 0.22f).toInt(); val xEnd = (w * 0.82f).toInt()
        val yStart = (h * 0.12f).toInt(); val yEnd = (h * 0.88f).toInt()
        val step = max(1, minOf(w, h) / 700)
        fun candleColor(c: Int): Boolean {
            val r = Color.red(c); val g = Color.green(c); val b = Color.blue(c)
            return (g > r * 1.22 && g > b * 1.08 && g > 75) ||
                (r > g * 1.22 && r > b * 1.12 && r > 75)
        }
        val spans = mutableListOf<Pair<Int, Int>>()
        var active = false; var first = 0; var last = 0
        for (x in xStart until xEnd step step) {
            var count = 0
            for (y in yStart until yEnd step step) if (candleColor(bitmap.getPixel(x, y))) count++
            val on = count >= 2
            if (on) { if (!active) first = x; last = x; active = true }
            else if (active) { if (last - first >= step) spans.add(Pair(first, last)); active = false }
        }
        if (active && last - first >= step) spans.add(Pair(first, last))
        val extrema = mutableListOf<Int>()
        for ((left, right) in spans.takeLast(45)) {
            var high = h; var low = -1
            for (x in left..right step step) for (y in yStart until yEnd step step) {
                if (candleColor(bitmap.getPixel(x, y))) { high = minOf(high, y); low = max(low, y) }
            }
            if (low > high && high < h) { extrema.add(high); extrema.add(low) }
        }
        val tolerance = max(4, (h * 0.012f).toInt())
        val clusters = mutableListOf<MutableList<Int>>()
        extrema.sorted().forEach { y ->
            val cluster = clusters.lastOrNull()
            if (cluster != null && abs(cluster.average().toInt() - y) <= tolerance) cluster.add(y)
            else clusters.add(mutableListOf(y))
        }
        val levels = clusters.filter { it.size >= 2 }.map { it.average().toInt() }.distinct().takeLast(8)
        val labels = mutableListOf<AxisLabel>()
        val regex = Regex("""\d{1,7}(?:[.,]\d{1,8})?""")
        for (block in ocr.textBlocks) for (line in block.lines) {
            val box = line.boundingBox ?: continue
            if (box.centerX() < w * 0.78f) continue
            val raw = regex.find(line.text.replace(" ", ""))?.value ?: continue
            val value = raw.replace(",", ".").toDoubleOrNull() ?: continue
            labels.add(AxisLabel(box.centerY(), value, raw))
        }
        val axis = labels.sortedBy { it.y }
        fun priceAt(y: Int): String? {
            if (axis.size < 2) return null
            val upper = axis.lastOrNull { it.y <= y }
            val lower = axis.firstOrNull { it.y >= y }
            if (upper != null && lower != null && upper.y != lower.y) {
                val fraction = (y - upper.y).toDouble() / (lower.y - upper.y)
                val value = upper.value + (lower.value - upper.value) * fraction
                val decimals = maxOf(2, upper.raw.substringAfter('.', "").length, lower.raw.substringAfter('.', "").length).coerceAtMost(6)
                return String.format(java.util.Locale.US, "%." + decimals + "f", value)
            }
            val nearest = axis.minByOrNull { abs(it.y - y) } ?: return null
            return if (abs(nearest.y - y) <= h * 0.10f) nearest.raw else null
        }
        val medianY = if (extrema.isEmpty()) h / 2 else extrema.sorted()[extrema.size / 2]
        return levels.map { y ->
            PriceZone(
                if (y < medianY) "RESISTANCE" else "SUPPORT",
                y,
                clusters.firstOrNull { abs(it.average().toInt() - y) <= tolerance }?.size ?: 2,
                priceAt(y)
            )
        }.sortedBy { it.y }
    }
}
