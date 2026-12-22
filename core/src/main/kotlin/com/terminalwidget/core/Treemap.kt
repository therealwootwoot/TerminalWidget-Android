package com.terminalwidget.core

/** Rectangles whose areas follow given weights, as square as possible (squarified treemap). */
object Treemap {
    data class Cell<T>(val item: T, val x: Double, val y: Double, val w: Double, val h: Double)

    /** Places [items] (weight > 0, largest first) in a box of [width] by [height]; weightless ones are left out. */
    fun <T> layout(items: List<Pair<T, Double>>, width: Double, height: Double): List<Cell<T>> {
        val list = items.filter { it.second.isFinite() && it.second > 0 }.sortedByDescending { it.second }
        if (list.isEmpty() || width <= 0 || height <= 0) return emptyList()
        val scale = width * height / list.sumOf { it.second }
        val out = ArrayList<Cell<T>>()
        var x = 0.0; var y = 0.0; var w = width; var h = height
        var i = 0
        while (i < list.size) {
            val side = minOf(w, h)
            // take tiles into this strip for as long as the worst one gets squarer
            var n = 1
            while (i + n < list.size && worst(list, i, n + 1, scale, side) <= worst(list, i, n, scale, side)) n++
            val area = (i until i + n).sumOf { list[it].second } * scale
            val thick = area / side
            var at = 0.0
            for (k in i until i + n) {
                val len = list[k].second * scale / thick
                out += if (w >= h) Cell(list[k].first, x, y + at, thick, len) else Cell(list[k].first, x + at, y, len, thick)
                at += len
            }
            if (w >= h) { x += thick; w -= thick } else { y += thick; h -= thick }
            i += n
        }
        return out
    }

    /** The worst ratio of long to short side when [n] tiles from [from] share one strip along [side]. */
    private fun <T> worst(list: List<Pair<T, Double>>, from: Int, n: Int, scale: Double, side: Double): Double {
        val thick = (from until from + n).sumOf { list[it].second } * scale / side
        return (from until from + n).maxOf { val len = list[it].second * scale / thick; maxOf(len / thick, thick / len) }
    }
}
