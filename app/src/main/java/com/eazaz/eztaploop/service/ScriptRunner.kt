package com.eazaz.eztaploop.service

import android.graphics.Bitmap
import android.graphics.Rect
import com.eazaz.eztaploop.data.Click
import com.eazaz.eztaploop.data.ClickMode
import com.eazaz.eztaploop.data.Script
import com.eazaz.eztaploop.data.ScriptStore
import com.eazaz.eztaploop.match.GrayImage
import com.eazaz.eztaploop.match.TemplateMatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class RunStatus(
    val scriptName: String,
    val loop: Int,
    val loops: Int,
    val click: Int,
    val clicks: Int,
    val line: String,
    val paused: Boolean,
)

sealed class RunResult {
    object Finished : RunResult()
    data class NotFound(val clickNumber: Int, val loop: Int) : RunResult()
    data class Failed(val message: String) : RunResult()
}

/** Plays a script: waits, looks for each picture, taps it, and loops. */
class ScriptRunner(
    private val store: ScriptStore,
    private val grabber: ScreenGrabber,
    private val searchMarginPx: Int,
    private val tapper: suspend (Float, Float, Long) -> Boolean,
    private val onStatus: (RunStatus) -> Unit,
) {
    @Volatile
    var paused = false

    private var status: RunStatus? = null

    private fun post(s: RunStatus) {
        status = s
        onStatus(s)
    }

    private fun postLine(line: String) {
        status?.let { post(it.copy(line = line, paused = paused)) }
    }

    /** Waits [ms], not counting time spent paused. Calls [tick] about once a second. */
    private suspend fun pausableWait(ms: Long, tick: ((Long) -> Unit)? = null) {
        var left = ms
        var sinceTick = 1000L
        while (left > 0) {
            coroutineContext.ensureActive()
            val step = min(200L, left)
            delay(step)
            if (!paused) {
                left -= step
                sinceTick += step
                if (sinceTick >= 1000L && tick != null) {
                    sinceTick = 0
                    tick(left)
                }
            } else {
                postLine("Paused")
            }
        }
    }

    private suspend fun whilePaused() {
        while (paused) {
            coroutineContext.ensureActive()
            delay(200)
        }
    }

    suspend fun run(script: Script, loops: Int): RunResult {
        if (script.clicks.isEmpty()) return RunResult.Failed("${script.name} has no clicks yet.")
        val templates = HashMap<String, GrayImage>()
        for (c in script.clicks) {
            if (c.mode == ClickMode.FIND_ICON) {
                val bmp = store.loadTemplate(script.id, c.id)
                    ?: return RunResult.Failed("Picture for a click is missing. Capture it again.")
                templates[c.id] = gray(bmp, Rect(0, 0, bmp.width, bmp.height))
                bmp.recycle()
            }
        }

        for (loop in 1..loops) {
            script.clicks.forEachIndexed { i, click ->
                val n = i + 1
                post(RunStatus(script.name, loop, loops, n, script.clicks.size, "Click $n", paused))

                if (click.waitMs > 0) {
                    pausableWait(click.waitMs) { left ->
                        postLine("Click $n · waiting ${fmt(left)}")
                    }
                }
                whilePaused()

                val ok = when (click.mode) {
                    ClickMode.TAP_AFTER_TIME -> {
                        postLine(if (click.holdMs > 0) "Click $n · holding" else "Click $n · tapping")
                        tapScaled(click)
                    }
                    ClickMode.FIND_ICON -> findAndTap(click, n, templates.getValue(click.id))
                }
                if (!ok) return RunResult.NotFound(n, loop)
                pausableWait(800)
            }
            if (loop < loops && script.loopWaitMs > 0) {
                pausableWait(script.loopWaitMs) { left ->
                    postLine("Next loop in ${fmt(left)}")
                }
            }
        }
        return RunResult.Finished
    }

    private suspend fun tapScaled(click: Click): Boolean {
        val shot = grabber.capture(maxWaitMs = 200)
        val sx = if (shot != null && click.screenW > 0) shot.width.toFloat() / click.screenW else 1f
        val sy = if (shot != null && click.screenH > 0) shot.height.toFloat() / click.screenH else 1f
        shot?.recycle()
        return tapper(click.tapX * sx, click.tapY * sy, click.holdMs)
    }

    private suspend fun findAndTap(click: Click, n: Int, template: GrayImage): Boolean {
        var left = click.giveUpMs
        while (true) {
            coroutineContext.ensureActive()
            whilePaused()
            val started = System.currentTimeMillis()
            postLine("Click $n · looking (${fmt(left)} left)")

            val shot = grabber.capture(maxWaitMs = 300)
            if (shot != null) {
                val hit = locate(shot, click, template)
                shot.recycle()
                if (hit != null) {
                    postLine(if (click.holdMs > 0) "Click $n · found, holding" else "Click $n · found, tapping")
                    return tapper(hit.first, hit.second, click.holdMs)
                }
            }

            left -= (System.currentTimeMillis() - started)
            if (left <= 0) return false
            val pause = min(SCAN_EVERY_MS, left)
            pausableWait(pause)
            left -= pause
            if (left <= 0) {
                // One last look before giving up.
                val last = grabber.capture(maxWaitMs = 300) ?: return false
                val hit = locate(last, click, template)
                last.recycle()
                return if (hit != null) tapper(hit.first, hit.second, click.holdMs) else false
            }
        }
    }

    /** Returns the screen point to tap, or null if the picture isn't there. */
    private fun locate(shot: Bitmap, click: Click, template: GrayImage): Pair<Float, Float>? {
        // Screen turned the other way from when the click was captured: can't match.
        if ((shot.width > shot.height) != (click.screenW > click.screenH)) return null

        val scale = if (click.screenW > 0) shot.width.toFloat() / click.screenW else 1f
        var t = template
        if (scale < 0.98f || scale > 1.02f) {
            t = scaleGray(template, scale)
        }
        val expL = (click.cropLeft * scale).roundToInt()
        val expT = (click.cropTop * scale).roundToInt()
        val margin = (searchMarginPx * scale).roundToInt()
        val region = Rect(
            max(0, expL - margin),
            max(0, expT - margin),
            min(shot.width, expL + t.w + margin),
            min(shot.height, expT + t.h + margin),
        )
        if (region.width() < t.w || region.height() < t.h) return null

        val g = gray(shot, region)
        val res = TemplateMatcher.find(g, t, expL - region.left, expT - region.top) ?: return null
        if (res.score < MATCH_THRESHOLD) return null

        val offX = (click.tapX - click.cropLeft) * scale
        val offY = (click.tapY - click.cropTop) * scale
        return (region.left + res.x + offX) to (region.top + res.y + offY)
    }

    private fun gray(bmp: Bitmap, r: Rect): GrayImage {
        val w = r.width()
        val h = r.height()
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, r.left, r.top, w, h)
        return GrayImage.fromArgb(w, h, px)
    }

    private fun scaleGray(g: GrayImage, s: Float): GrayImage {
        val nw = max(4, (g.w * s).roundToInt())
        val nh = max(4, (g.h * s).roundToInt())
        val out = IntArray(nw * nh)
        for (y in 0 until nh) for (x in 0 until nw) {
            val sx = min(g.w - 1, (x / s).toInt())
            val sy = min(g.h - 1, (y / s).toInt())
            out[y * nw + x] = g[sx, sy]
        }
        return GrayImage(nw, nh, out)
    }

    companion object {
        const val MATCH_THRESHOLD = 0.80
        const val SCAN_EVERY_MS = 1000L

        fun fmt(ms: Long): String {
            val s = (ms + 999) / 1000
            return if (s >= 60) "%d:%02d".format(s / 60, s % 60) else "${s}s"
        }
    }
}
