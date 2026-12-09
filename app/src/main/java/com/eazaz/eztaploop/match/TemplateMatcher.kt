package com.eazaz.eztaploop.match

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** A grayscale image, values 0..255, row by row. */
class GrayImage(val w: Int, val h: Int, val px: IntArray) {
    operator fun get(x: Int, y: Int) = px[y * w + x]

    /** Average every s x s block into one pixel (s = 1 returns this image). */
    fun shrink(s: Int): GrayImage {
        if (s <= 1) return this
        val nw = w / s
        val nh = h / s
        val out = IntArray(nw * nh)
        val area = s * s
        for (y in 0 until nh) {
            for (x in 0 until nw) {
                var sum = 0
                val bx = x * s
                val by = y * s
                for (yy in 0 until s) {
                    val row = (by + yy) * w + bx
                    for (xx in 0 until s) sum += px[row + xx]
                }
                out[y * nw + x] = sum / area
            }
        }
        return GrayImage(nw, nh, out)
    }

    companion object {
        fun fromArgb(w: Int, h: Int, argb: IntArray): GrayImage {
            val out = IntArray(w * h)
            for (i in out.indices) {
                val c = argb[i]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                out[i] = (r * 299 + g * 587 + b * 114) / 1000
            }
            return GrayImage(w, h, out)
        }
    }
}

/**
 * Finds a small picture (the template) inside a search region of the screen.
 *
 * Uses normalised cross-correlation, so it copes with small brightness changes.
 * It first searches a shrunken copy (fast), then checks the best spot at full size.
 * When two spots score almost the same, the one nearest the original position wins,
 * so a repeated icon elsewhere in the region is not picked by mistake.
 */
object TemplateMatcher {

    data class Result(val x: Int, val y: Int, val score: Double)

    /**
     * @param region the part of the screen to search
     * @param template the saved picture
     * @param expectedX where the template's left edge was, in region coordinates
     * @param expectedY where the template's top edge was, in region coordinates
     * @return best position (template's top-left in region coordinates), or null if it can't fit
     */
    fun find(region: GrayImage, template: GrayImage, expectedX: Int, expectedY: Int): Result? {
        if (template.w > region.w || template.h > region.h || template.w < 4 || template.h < 4) return null

        val minSide = min(template.w, template.h)
        val s = when {
            minSide >= 240 -> 8
            minSide >= 80 -> 4
            minSide >= 40 -> 2
            else -> 1
        }

        // Coarse pass on shrunken images.
        val r = region.shrink(s)
        val t = template.shrink(s)
        val coarse = scoreAll(r, t)
        val cw = r.w - t.w + 1
        val ch = r.h - t.h + 1
        var best = -2.0
        for (v in coarse) if (v > best) best = v

        // Among near-best spots, pick the one closest to the expected position.
        var pick = -1
        var pickDist = Long.MAX_VALUE
        val ex = expectedX / s
        val ey = expectedY / s
        for (i in coarse.indices) {
            if (coarse[i] >= best - 0.02) {
                val dx = (i % cw - ex).toLong()
                val dy = (i / cw - ey).toLong()
                val d = dx * dx + dy * dy
                if (d < pickDist) {
                    pickDist = d
                    pick = i
                }
            }
        }
        if (pick < 0) return null
        val cx = (pick % cw) * s
        val cy = (pick / cw) * s
        if (ch <= 0) return null

        // Refine: half size first (for big pictures), then full size.
        var x0 = cx
        var y0 = cy
        var reach = s
        if (s > 2) {
            val r2 = region.shrink(2)
            val t2 = template.shrink(2)
            val mid = bestNear(r2, t2, x0 / 2, y0 / 2, s / 2 + 1)
            if (mid != null) {
                x0 = mid.x * 2
                y0 = mid.y * 2
                reach = 2
            }
        }
        return bestNear(region, template, x0, y0, reach)
    }

    /** Best score within [reach] pixels of (x0, y0). */
    private fun bestNear(img: GrayImage, t: GrayImage, x0: Int, y0: Int, reach: Int): Result? {
        val stats = TemplateStats(t)
        val maxX = img.w - t.w
        val maxY = img.h - t.h
        if (maxX < 0 || maxY < 0) return null
        var best: Result? = null
        for (y in max(0, y0 - reach)..min(maxY, y0 + reach)) {
            for (x in max(0, x0 - reach)..min(maxX, x0 + reach)) {
                val sc = score(img, x, y, t, stats)
                val cur = best
                if (cur == null || sc > cur.score) best = Result(x, y, sc)
            }
        }
        return best
    }

    private class TemplateStats(t: GrayImage) {
        val n = t.px.size
        val mean: Double
        val norm: Double // sqrt(sum((t - mean)^2))
        val centered: DoubleArray

        init {
            var sum = 0.0
            for (v in t.px) sum += v
            mean = sum / n
            centered = DoubleArray(n) { t.px[it] - mean }
            var sq = 0.0
            for (v in centered) sq += v * v
            norm = sqrt(sq)
        }

        /** A plain single-colour picture: correlation is meaningless, compare directly. */
        val flat get() = norm / sqrt(n.toDouble()) < 2.0
    }

    private fun scoreAll(r: GrayImage, t: GrayImage): DoubleArray {
        val cw = r.w - t.w + 1
        val ch = r.h - t.h + 1
        if (cw <= 0 || ch <= 0) return DoubleArray(0)
        val stats = TemplateStats(t)
        val out = DoubleArray(cw * ch)
        for (y in 0 until ch) for (x in 0 until cw) out[y * cw + x] = score(r, x, y, t, stats)
        return out
    }

    /** Score from -1 to 1 (1 = identical) for the template placed at (ox, oy). */
    private fun score(img: GrayImage, ox: Int, oy: Int, t: GrayImage, st: TemplateStats): Double {
        if (st.flat) {
            var diff = 0L
            for (y in 0 until t.h) {
                val ir = (oy + y) * img.w + ox
                val tr = y * t.w
                for (x in 0 until t.w) diff += abs(img.px[ir + x] - t.px[tr + x])
            }
            return 1.0 - diff.toDouble() / (st.n * 255.0) * 4.0
        }
        var sumR = 0.0
        var sumR2 = 0.0
        var sumTR = 0.0
        for (y in 0 until t.h) {
            val ir = (oy + y) * img.w + ox
            val tr = y * t.w
            for (x in 0 until t.w) {
                val v = img.px[ir + x].toDouble()
                sumR += v
                sumR2 += v * v
                sumTR += st.centered[tr + x] * v
            }
        }
        val varR = sumR2 - sumR * sumR / st.n
        if (varR <= 1e-6) return 0.0
        return sumTR / (st.norm * sqrt(varR))
    }
}
