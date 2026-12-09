package com.eazaz.eztaploop.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.WindowManager
import kotlinx.coroutines.delay

/**
 * Takes screenshots using the screen-capture permission the user allowed.
 * Keeps one virtual display alive for the whole session (Android 14 allows only one).
 */
class ScreenGrabber(
    private val context: Context,
    private val projection: MediaProjection,
    private val onStopped: () -> Unit,
) {
    private val thread = HandlerThread("screen-grabber").apply { start() }
    private val handler = Handler(thread.looper)
    private val lock = Any()

    private var reader: ImageReader? = null
    private var display: VirtualDisplay? = null
    private var latest: Image? = null
    private var latestAt = 0L
    private var width = 0
    private var height = 0
    @Volatile private var released = false

    private val callback = object : MediaProjection.Callback() {
        override fun onStop() {
            release()
            onStopped()
        }
    }

    init {
        projection.registerCallback(callback, handler)
        val (w, h, dpi) = screenSize()
        width = w
        height = h
        val r = newReader(w, h)
        reader = r
        display = projection.createVirtualDisplay(
            "ez-taploop", w, h, dpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            r.surface, null, handler,
        )
    }

    @SuppressLint("WrongConstant")
    private fun newReader(w: Int, h: Int): ImageReader {
        val r = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 3)
        r.setOnImageAvailableListener({ rd ->
            synchronized(lock) {
                if (released || rd !== reader) return@setOnImageAvailableListener
                val img = try { rd.acquireLatestImage() } catch (e: Exception) { null }
                if (img != null) {
                    latest?.close()
                    latest = img
                    latestAt = SystemClock.uptimeMillis()
                }
            }
        }, handler)
        return r
    }

    private fun screenSize(): Triple<Int, Int, Int> {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val dpi = context.resources.displayMetrics.densityDpi
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = wm.maximumWindowMetrics.bounds
            Triple(b.width(), b.height(), dpi)
        } else {
            val m = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(m)
            Triple(m.widthPixels, m.heightPixels, dpi)
        }
    }

    /** If the phone turned (portrait <-> landscape), resize the capture to match. */
    private fun followRotation() {
        val (w, h, dpi) = screenSize()
        synchronized(lock) {
            if (released || (w == width && h == height)) return
            val old = reader
            latest?.close()
            latest = null
            latestAt = 0L
            val r = newReader(w, h)
            reader = r
            width = w
            height = h
            display?.resize(w, h, dpi)
            display?.surface = r.surface
            old?.close()
        }
    }

    /**
     * Returns a screenshot taken after [notBefore] (uptime ms) when possible.
     * If the screen doesn't change, Android sends no new frame, so after [maxWaitMs]
     * the most recent frame is used.
     */
    suspend fun capture(notBefore: Long = 0L, maxWaitMs: Long = 1500): Bitmap? {
        followRotation()
        val start = SystemClock.uptimeMillis()
        while (true) {
            val ready = synchronized(lock) { latest != null && latestAt >= notBefore }
            if (ready || SystemClock.uptimeMillis() - start > maxWaitMs) break
            delay(30)
        }
        synchronized(lock) {
            val img = latest ?: return null
            return toBitmap(img)
        }
    }

    private fun toBitmap(img: Image): Bitmap {
        val plane = img.planes[0]
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * img.width
        val buffer = plane.buffer
        buffer.rewind()
        val full = Bitmap.createBitmap(img.width + rowPadding / pixelStride, img.height, Bitmap.Config.ARGB_8888)
        full.copyPixelsFromBuffer(buffer)
        if (full.width == img.width) return full
        val cropped = Bitmap.createBitmap(full, 0, 0, img.width, img.height)
        full.recycle()
        return cropped
    }

    fun release() {
        synchronized(lock) {
            if (released) return
            released = true
            latest?.close()
            latest = null
            display?.release()
            display = null
            reader?.close()
            reader = null
        }
        try { projection.unregisterCallback(callback) } catch (_: Exception) {}
        try { projection.stop() } catch (_: Exception) {}
        thread.quitSafely()
    }
}
