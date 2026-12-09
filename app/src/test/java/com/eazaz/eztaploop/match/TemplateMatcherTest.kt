package com.eazaz.eztaploop.match

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class TemplateMatcherTest {

    private fun noise(w: Int, h: Int, seed: Int): GrayImage {
        val rnd = Random(seed)
        // Smooth-ish noise so shrinking keeps detail, like a real screen.
        val base = IntArray(w * h) { rnd.nextInt(256) }
        val out = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0; var c = 0
            for (dy in -2..2) for (dx in -2..2) {
                val xx = x + dx; val yy = y + dy
                if (xx in 0 until w && yy in 0 until h) { s += base[yy * w + xx]; c++ }
            }
            out[y * w + x] = s / c
        }
        return GrayImage(w, h, out)
    }

    private fun crop(img: GrayImage, x: Int, y: Int, w: Int, h: Int) =
        GrayImage(w, h, IntArray(w * h) { i -> img[x + i % w, y + i / w] })

    private fun paste(dst: GrayImage, src: GrayImage, x: Int, y: Int) {
        for (yy in 0 until src.h) for (xx in 0 until src.w) dst.px[(y + yy) * dst.w + x + xx] = src[xx, yy]
    }

    @Test
    fun findsTemplateWhereItWas() {
        val screen = noise(400, 300, 1)
        val t = crop(screen, 150, 120, 120, 60)
        val r = TemplateMatcher.find(screen, t, 150, 120)
        assertNotNull(r)
        assertEquals(150, r!!.x)
        assertEquals(120, r.y)
        assertTrue(r.score > 0.99)
    }

    @Test
    fun findsTemplateMovedAFewPixels() {
        val screen = noise(400, 300, 2)
        val t = crop(screen, 150, 120, 120, 60)
        val moved = noise(400, 300, 3)
        paste(moved, t, 157, 113)
        val r = TemplateMatcher.find(moved, t, 150, 120)!!
        assertEquals(157, r.x)
        assertEquals(113, r.y)
        assertTrue(r.score > 0.99)
    }

    @Test
    fun copesWithBrighterScreen() {
        val screen = noise(300, 200, 4)
        val t = crop(screen, 90, 70, 100, 50)
        val bright = GrayImage(300, 200, IntArray(300 * 200) { (screen.px[it] * 0.8 + 40).toInt() })
        val r = TemplateMatcher.find(bright, t, 90, 70)!!
        assertEquals(90, r.x)
        assertEquals(70, r.y)
        assertTrue(r.score > 0.95)
    }

    @Test
    fun picksTheCopyNearestTheOriginalSpot() {
        val icon = noise(60, 40, 5)
        val screen = noise(400, 200, 6)
        paste(screen, icon, 20, 80)   // far copy
        paste(screen, icon, 300, 82)  // near copy
        val r = TemplateMatcher.find(screen, icon, 295, 80)!!
        assertEquals(300, r.x)
        assertEquals(82, r.y)
    }

    @Test
    fun lowScoreWhenButtonIsMissing() {
        val screen = noise(300, 200, 7)
        val t = crop(screen, 100, 80, 90, 50)
        val other = noise(300, 200, 8)
        val r = TemplateMatcher.find(other, t, 100, 80)!!
        assertTrue("score was ${r.score}", r.score < 0.6)
    }
}
