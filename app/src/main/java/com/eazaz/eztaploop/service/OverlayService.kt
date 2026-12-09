package com.eazaz.eztaploop.service

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PixelFormat
import android.graphics.Rect
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.eazaz.eztaploop.R
import com.eazaz.eztaploop.data.Click
import com.eazaz.eztaploop.data.Script
import com.eazaz.eztaploop.data.ScriptStore
import com.eazaz.eztaploop.overlay.PickerView
import com.eazaz.eztaploop.overlay.Ui
import com.eazaz.eztaploop.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Runs while "click & capture mode" is on: owns the floating bubble, the panel,
 * the screenshot picker, the screen capture and the script runner.
 */
class OverlayService : Service() {

    private lateinit var wm: WindowManager
    private lateinit var store: ScriptStore
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private var grabber: ScreenGrabber? = null
    private var currentScriptId: String? = null

    private var bubble: FrameLayout? = null
    private var bubbleIcon: ImageView? = null
    private var bubbleText: TextView? = null
    private var bubbleBadge: TextView? = null
    private lateinit var bubbleParams: WindowManager.LayoutParams

    private var panel: View? = null
    private var panelStatus: TextView? = null
    private var picker: View? = null

    private var runJob: Job? = null
    private var runner: ScriptRunner? = null
    private var lastMessage: String? = null
    private var pickedRunScriptId: String? = null
    private var pickedRepeat = 1

    private fun dp(v: Float) = Ui.dp(this, v)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        store = ScriptStore(this)
        createChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) return START_NOT_STICKY
        when (intent.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val code = intent.getIntExtra(EXTRA_CODE, Activity.RESULT_CANCELED)
                val data: Intent? = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(EXTRA_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra<Intent>(EXTRA_DATA)
                }
                val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION else 0
                ServiceCompat.startForeground(this, NOTIF_ID, buildNotification(), type)
                if (data == null || code != Activity.RESULT_OK) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                if (grabber == null) {
                    try {
                        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                        val projection = mpm.getMediaProjection(code, data)
                        if (projection == null) {
                            stopSelf()
                            return START_NOT_STICKY
                        }
                        grabber = ScreenGrabber(this, projection) {
                            main.post { stopSelf() }
                        }
                    } catch (e: Exception) {
                        toast("Screen capture could not start: ${e.message}")
                        stopSelf()
                        return START_NOT_STICKY
                    }
                }
                isOn = true
                if (bubble == null) showBubble()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        isOn = false
        runJob?.cancel()
        scope.cancel()
        removeView(panel); panel = null
        removeView(picker); picker = null
        removeView(bubble); bubble = null
        grabber?.release()
        grabber = null
        super.onDestroy()
    }

    // ---------------------------------------------------------------- windows

    private fun overlayParams(w: Int, h: Int, extraFlags: Int = 0) = WindowManager.LayoutParams(
        w, h,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or extraFlags,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    private fun removeView(v: View?) {
        if (v == null) return
        try { wm.removeView(v) } catch (_: Exception) {}
    }

    // ---------------------------------------------------------------- bubble

    @SuppressLint("ClickableViewAccessibility")
    private fun showBubble() {
        val size = dp(56f)
        val root = FrameLayout(this).apply {
            background = Ui.rounded(this@OverlayService, Ui.ACCENT, 28f)
            elevation = dp(6f).toFloat()
        }
        val icon = ImageView(this).apply {
            setImageResource(R.drawable.ic_launcher_foreground)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        root.addView(icon, FrameLayout.LayoutParams(dp(84f), dp(84f), Gravity.CENTER))
        val text = Ui.text(this, "", 15f, Ui.ON_ACCENT, bold = true).apply {
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        root.addView(text, FrameLayout.LayoutParams(size, size, Gravity.CENTER))
        val badge = Ui.text(this, "", 10f, Ui.ACCENT, bold = true).apply {
            gravity = Gravity.CENTER
            background = Ui.rounded(this@OverlayService, Ui.ON_ACCENT, 10f, Ui.ACCENT)
            minWidth = dp(20f)
            setPadding(dp(4f), 0, dp(4f), 0)
        }
        root.addView(badge, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(20f), Gravity.TOP or Gravity.END))
        root.clipChildren = true

        bubbleParams = overlayParams(size, size).apply {
            x = dp(8f)
            y = dp(140f)
        }

        val slop = ViewConfiguration.get(this).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        root.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY
                    startX = bubbleParams.x; startY = bubbleParams.y
                    moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (abs(dx) > slop || abs(dy) > slop) moved = true
                    if (moved) {
                        bubbleParams.x = startX + dx.toInt()
                        bubbleParams.y = startY + dy.toInt()
                        try { wm.updateViewLayout(root, bubbleParams) } catch (_: Exception) {}
                    }
                }
                MotionEvent.ACTION_UP -> if (!moved) onBubbleTap()
            }
            true
        }

        bubble = root
        bubbleIcon = icon
        bubbleText = text
        bubbleBadge = badge
        wm.addView(root, bubbleParams)
        refreshBubble()
    }

    private fun refreshBubble() {
        val running = runJob?.isActive == true
        bubbleIcon?.visibility = if (running) View.GONE else View.VISIBLE
        bubbleText?.visibility = if (running) View.VISIBLE else View.GONE
        if (!running) {
            val n = currentScript()?.clicks?.size ?: 0
            bubbleBadge?.text = n.toString()
            bubbleBadge?.visibility = if (n > 0) View.VISIBLE else View.GONE
        } else {
            bubbleBadge?.visibility = View.GONE
        }
    }

    /** Hidden = invisible AND lets touches pass through to the app underneath. */
    private fun setBubbleVisible(visible: Boolean) {
        val b = bubble ?: return
        b.visibility = if (visible) View.VISIBLE else View.INVISIBLE
        val f = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        val newFlags = if (visible) bubbleParams.flags and f.inv() else bubbleParams.flags or f
        if (newFlags != bubbleParams.flags) {
            bubbleParams.flags = newFlags
            try { wm.updateViewLayout(b, bubbleParams) } catch (_: Exception) {}
        }
    }

    private fun onBubbleTap() {
        if (runJob?.isActive == true) {
            runner?.paused = true
            bubbleText?.text = "II"
            showPanel(PanelMode.RUN_CONTROL)
        } else {
            showPanel(PanelMode.MAIN)
        }
    }

    // ---------------------------------------------------------------- panel

    private enum class PanelMode { MAIN, RUN_PICK, RUN_CONTROL }

    private fun currentScript(): Script? = currentScriptId?.let { store.load(it) }

    private fun collapsePanel() {
        removeView(panel)
        panel = null
        panelStatus = null
        setBubbleVisible(true)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showPanel(mode: PanelMode) {
        removeView(panel)
        val ctx = this
        val content = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14f), dp(14f), dp(14f), dp(14f))
        }
        when (mode) {
            PanelMode.MAIN -> buildMain(content)
            PanelMode.RUN_PICK -> buildRunPick(content)
            PanelMode.RUN_CONTROL -> buildRunControl(content)
        }
        val scroll = ScrollView(ctx).apply {
            background = Ui.rounded(ctx, Ui.BG, 20f, Ui.BORDER)
            elevation = dp(8f).toFloat()
            isVerticalScrollBarEnabled = false
            addView(content)
        }
        scroll.setOnTouchListener { _, e ->
            if (e.actionMasked == MotionEvent.ACTION_OUTSIDE) {
                collapsePanel()
                true
            } else false
        }

        val screen = screenBounds()
        val panelW = dp(310f)
        val params = overlayParams(
            panelW, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
        ).apply {
            x = bubbleParams.x.coerceIn(0, maxOf(0, screen.width() - panelW))
            // Landscape (game) screens are short: put the panel at the top so it fits.
            y = if (screen.height() < dp(600f)) dp(8f)
            else bubbleParams.y.coerceIn(dp(8f), maxOf(dp(8f), screen.height() - dp(460f)))
        }
        panel = scroll
        setBubbleVisible(false)
        wm.addView(scroll, params)
    }

    private fun screenBounds(): Rect =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) wm.maximumWindowMetrics.bounds
        else {
            val m = android.util.DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(m)
            Rect(0, 0, m.widthPixels, m.heightPixels)
        }

    private fun gap(parent: LinearLayout, hDp: Float) {
        parent.addView(View(this), LinearLayout.LayoutParams(1, dp(hDp)))
    }

    private fun headerRow(parent: LinearLayout, title: String, sub: String, onBack: (() -> Unit)?) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        if (onBack != null) {
            row.addView(Ui.button(this, "‹", heightDp = 36f) { onBack() },
                LinearLayout.LayoutParams(dp(40f), dp(36f)).apply { marginEnd = dp(8f) })
        }
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(Ui.text(this, title, 15f, Ui.TEXT, bold = true))
        if (sub.isNotEmpty()) texts.addView(Ui.text(this, sub, 12f, Ui.MUTED))
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(Ui.button(this, "—", heightDp = 36f) { collapsePanel() },
            LinearLayout.LayoutParams(dp(40f), dp(36f)).apply { marginStart = dp(6f) })
        row.addView(Ui.button(this, "✕", heightDp = 36f) { stopSelf() },
            LinearLayout.LayoutParams(dp(40f), dp(36f)).apply { marginStart = dp(6f) })
        parent.addView(row)
    }

    private fun buildMain(p: LinearLayout) {
        val script = currentScript()
        val count = script?.clicks?.size ?: 0
        headerRow(
            p,
            script?.name ?: "New script",
            if (count == 0) "No clicks yet" else "$count click${if (count == 1) "" else "s"} · recording",
            null,
        )
        gap(p, 12f)

        // Numbered thumbnails of the clicks so far.
        val strip = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        if (script != null) {
            script.clicks.forEachIndexed { i, c ->
                strip.addView(thumb(script.id, c, i + 1), LinearLayout.LayoutParams(dp(66f), dp(46f)).apply { marginEnd = dp(6f) })
            }
        }
        val next = Ui.text(this, "${count + 1}", 12f, Ui.MUTED).apply {
            gravity = Gravity.CENTER
            background = Ui.rounded(this@OverlayService, 0, 8f, Ui.BORDER, dashed = true)
        }
        strip.addView(next, LinearLayout.LayoutParams(dp(66f), dp(46f)))
        val hs = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(strip)
        }
        p.addView(hs)
        hs.post { hs.fullScroll(View.FOCUS_RIGHT) }
        gap(p, 12f)

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(Ui.button(this, "＋  Add click", primary = true, heightDp = 56f) { startAddClick() },
            LinearLayout.LayoutParams(0, dp(56f), 1f))
        val undo = Ui.button(this, if (count > 0) "Undo\nremoves click $count" else "Undo", heightDp = 56f) { undoLastClick() }
        undo.textSize = 13f
        undo.alpha = if (count > 0) 1f else 0.4f
        row.addView(undo, LinearLayout.LayoutParams(dp(112f), dp(56f)).apply { marginStart = dp(8f) })
        p.addView(row)
        gap(p, 8f)
        p.addView(Ui.text(this, "Each ＋ adds the next click to this script. Saved automatically.", 12f, Ui.MUTED))

        lastMessage?.let {
            gap(p, 8f)
            p.addView(Ui.text(this, it, 13f, Ui.WARN, bold = true))
        }

        gap(p, 12f)
        p.addView(View(this).apply { setBackgroundColor(Ui.BORDER) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1))
        gap(p, 12f)
        p.addView(Ui.button(this, "New click script") {
            currentScriptId = null
            lastMessage = null
            refreshBubble()
            showPanel(PanelMode.MAIN)
        }.apply { gravity = Gravity.CENTER_VERTICAL or Gravity.START })
        gap(p, 6f)
        p.addView(Ui.button(this, "▶  Run a saved script") {
            lastMessage = null
            showPanel(PanelMode.RUN_PICK)
        }.apply {
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            setTextColor(Ui.ACCENT)
            background = Ui.rounded(this@OverlayService, Ui.ACCENT_DARK, 12f, Ui.ACCENT)
        })
    }

    private fun thumb(scriptId: String, c: Click, number: Int): View {
        val box = FrameLayout(this).apply {
            background = Ui.rounded(this@OverlayService, Ui.CARD, 8f, Ui.BORDER)
            clipToOutline = true
        }
        val img = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        val f = store.templateFile(scriptId, c.id)
        if (f.exists()) {
            val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
            img.setImageBitmap(BitmapFactory.decodeFile(f.absolutePath, opts))
        }
        box.addView(img, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val n = Ui.text(this, "$number", 11f, Ui.ON_ACCENT, bold = true).apply {
            gravity = Gravity.CENTER
            background = Ui.rounded(this@OverlayService, Ui.ACCENT, 8f)
        }
        box.addView(n, FrameLayout.LayoutParams(dp(16f), dp(16f), Gravity.TOP or Gravity.START).apply {
            leftMargin = dp(2f); topMargin = dp(2f)
        })
        return box
    }

    private fun buildRunPick(p: LinearLayout) {
        headerRow(p, "Run a saved script", "", onBack = { showPanel(PanelMode.MAIN) })
        gap(p, 10f)
        val scripts = store.list().filter { it.clicks.isNotEmpty() }
        if (scripts.isEmpty()) {
            p.addView(Ui.text(this, "No scripts with clicks yet. Add clicks first.", 13f, Ui.MUTED))
            return
        }
        if (pickedRunScriptId == null || scripts.none { it.id == pickedRunScriptId }) {
            val pre = scripts.firstOrNull { it.id == currentScriptId } ?: scripts.first()
            pickedRunScriptId = pre.id
            pickedRepeat = pre.repeat
        }
        scripts.forEach { s ->
            val selected = s.id == pickedRunScriptId
            val row = Ui.button(this, "${s.name}   ·   ${s.clicks.size} clicks · ${s.repeat}×") {
                pickedRunScriptId = s.id
                pickedRepeat = s.repeat
                showPanel(PanelMode.RUN_PICK)
            }.apply {
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                if (selected) {
                    background = Ui.rounded(this@OverlayService, Ui.ACCENT_DARK, 12f, Ui.ACCENT)
                    setTextColor(Ui.ACCENT)
                }
            }
            p.addView(row, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, topDp = 6f, ctx = this))
        }
        gap(p, 12f)
        val rep = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        rep.addView(Ui.text(this, "Repeat", 14f, Ui.MUTED), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val value = Ui.text(this, "$pickedRepeat×", 16f, Ui.TEXT, bold = true).apply { gravity = Gravity.CENTER }
        rep.addView(Ui.button(this, "−", heightDp = 40f) {
            pickedRepeat = maxOf(1, pickedRepeat - 1); value.text = "$pickedRepeat×"
        }, LinearLayout.LayoutParams(dp(44f), dp(40f)))
        rep.addView(value, LinearLayout.LayoutParams(dp(56f), ViewGroup.LayoutParams.WRAP_CONTENT))
        rep.addView(Ui.button(this, "+", heightDp = 40f) {
            pickedRepeat = minOf(999, pickedRepeat + 1); value.text = "$pickedRepeat×"
        }, LinearLayout.LayoutParams(dp(44f), dp(40f)))
        p.addView(rep)
        gap(p, 12f)
        p.addView(Ui.button(this, "Start", primary = true, heightDp = 52f) {
            val s = scripts.firstOrNull { it.id == pickedRunScriptId } ?: return@button
            startRun(s, pickedRepeat)
        })
    }

    private fun buildRunControl(p: LinearLayout) {
        val r = runner
        headerRow(p, "Paused", "Tap Resume to carry on", null)
        gap(p, 10f)
        panelStatus = Ui.text(this, lastStatusLine, 13f, Ui.TEXT)
        p.addView(panelStatus)
        gap(p, 12f)
        p.addView(Ui.button(this, "Resume", primary = true, heightDp = 52f) {
            r?.paused = false
            collapsePanel()
        })
        gap(p, 8f)
        p.addView(Ui.button(this, "Stop script", heightDp = 48f) {
            runJob?.cancel()
        }.apply {
            setTextColor(Ui.DANGER)
            background = Ui.rounded(this@OverlayService, Ui.DANGER_BG, 12f, Ui.DANGER)
        })
    }

    // ---------------------------------------------------------------- capture a click

    private fun startAddClick() {
        val g = grabber ?: return
        collapsePanel()
        setBubbleVisible(false)
        scope.launch {
            delay(250)
            val shot = withContext(Dispatchers.Default) {
                g.capture(notBefore = SystemClock.uptimeMillis() + 50, maxWaitMs = 700)
            }
            if (shot == null) {
                toast("Couldn't take a screenshot. Try again.")
                setBubbleVisible(true)
                return@launch
            }
            showPicker(shot)
        }
    }

    private fun showPicker(shot: Bitmap) {
        val ctx = this
        val root = FrameLayout(ctx)
        lateinit var done: TextView
        val view = PickerView(ctx, shot, searchMarginPx()) {
            done.alpha = 1f
        }
        root.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        val n = (currentScript()?.clicks?.size ?: 0) + 1
        val info = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.rounded(ctx, Ui.BG, 14f, Ui.BORDER)
            setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
            addView(Ui.text(ctx, "Click $n", 15f, Ui.TEXT, bold = true))
            addView(Ui.text(ctx, "Tap where to click. Drag the box corners to fit the picture. A bigger picture means fewer wrong matches.", 12f, Ui.MUTED))
        }
        root.addView(info, FrameLayout.LayoutParams(dp(250f), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START).apply {
            leftMargin = dp(16f); topMargin = dp(16f)
        })

        val bar = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        bar.addView(Ui.button(ctx, "Cancel", heightDp = 48f) { closePicker(shot, reopenPanel = true) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48f)))
        bar.addView(Ui.button(ctx, "Undo tap", heightDp = 48f) { view.undoTap(); done.alpha = 0.4f },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48f)).apply { marginStart = dp(8f) })
        done = Ui.button(ctx, "Done", primary = true, heightDp = 48f) {
            val tap = view.tap
            val crop = view.crop
            if (tap == null || crop == null) {
                toast("Tap the spot to click first.")
            } else {
                saveClick(shot, tap, crop)
                closePicker(shot, reopenPanel = true)
            }
        }
        done.alpha = 0.4f
        bar.addView(done, LinearLayout.LayoutParams(dp(96f), dp(48f)).apply { marginStart = dp(8f) })
        root.addView(bar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.START).apply {
            leftMargin = dp(16f); bottomMargin = dp(16f)
        })

        val params = overlayParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        )
        picker = root
        wm.addView(root, params)
    }

    private fun closePicker(shot: Bitmap, reopenPanel: Boolean) {
        removeView(picker)
        picker = null
        shot.recycle()
        setBubbleVisible(true)
        refreshBubble()
        if (reopenPanel) showPanel(PanelMode.MAIN)
    }

    private fun saveClick(shot: Bitmap, tap: Pair<Int, Int>, crop: Rect) {
        val script = currentScript() ?: store.newScript().also { currentScriptId = it.id }
        val clickId = ScriptStore.newId()
        val c = Rect(crop)
        c.intersect(0, 0, shot.width, shot.height)
        val template = Bitmap.createBitmap(shot, c.left, c.top, c.width(), c.height())
        store.saveClickImages(script.id, clickId, template, shot)
        template.recycle()
        val click = Click(
            id = clickId,
            tapX = tap.first,
            tapY = tap.second,
            cropLeft = c.left,
            cropTop = c.top,
            cropWidth = c.width(),
            cropHeight = c.height(),
            screenW = shot.width,
            screenH = shot.height,
        )
        store.save(script.copy(clicks = script.clicks + click))
        lastMessage = null
    }

    private fun undoLastClick() {
        val s = currentScript() ?: return
        val last = s.clicks.lastOrNull() ?: return
        store.deleteClickFiles(s.id, last.id)
        store.save(s.copy(clicks = s.clicks.dropLast(1)))
        refreshBubble()
        showPanel(PanelMode.MAIN)
    }

    private fun searchMarginPx() = dp(50f)

    // ---------------------------------------------------------------- running

    private var lastStatusLine = ""

    private fun startRun(script: Script, loops: Int) {
        val g = grabber ?: return
        if (TapService.instance == null) {
            lastMessage = "Turn on EZ TapLoop in Accessibility settings first."
            showPanel(PanelMode.MAIN)
            return
        }
        collapsePanel()
        val r = ScriptRunner(
            store, g, searchMarginPx(),
            tapper = { x, y, hold -> doTap(x, y, hold) },
            onStatus = { st ->
                main.post {
                    lastStatusLine = "${st.scriptName} · loop ${st.loop}/${st.loops}\n${st.line}"
                    bubbleText?.text = if (st.paused) "II" else "${st.loop}/${st.loops}"
                    panelStatus?.text = lastStatusLine
                    updateNotification("Loop ${st.loop}/${st.loops} · ${st.line}")
                }
            },
        )
        runner = r
        lastStatusLine = "Starting ${script.name}"
        runJob = scope.launch {
            refreshBubble()
            bubbleText?.text = "1/$loops"
            val result = try {
                withContext(Dispatchers.Default) { r.run(script, loops) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                null
            } catch (e: Exception) {
                RunResult.Failed(e.message ?: "Something went wrong.")
            }
            onRunEnded(script, loops, result)
        }
    }

    private fun onRunEnded(script: Script, loops: Int, result: RunResult?) {
        runner = null
        runJob = null
        main.post {
            lastMessage = when (result) {
                null -> "Stopped."
                RunResult.Finished -> "${script.name} finished: $loops/$loops loops."
                is RunResult.NotFound -> "Click ${result.clickNumber} not found in loop ${result.loop}. Script stopped."
                is RunResult.Failed -> result.message
            }
            if (result != null) alert(lastMessage!!)
            updateNotification("Bubble is on")
            refreshBubble()
            showPanel(PanelMode.MAIN)
        }
    }

    /** Taps (or holds) for the runner. Hides the bubble first if the touch would land on it. */
    private suspend fun doTap(x: Float, y: Float, holdMs: Long): Boolean {
        val tapper = TapService.instance ?: return false
        val onBubble = withContext(Dispatchers.Main) {
            val b = bubble
            if (b == null || b.visibility != View.VISIBLE) false else {
                val r = Rect(bubbleParams.x, bubbleParams.y, bubbleParams.x + b.width, bubbleParams.y + b.height)
                r.inset(-dp(8f), -dp(8f))
                if (r.contains(x.toInt(), y.toInt())) {
                    setBubbleVisible(false); true
                } else false
            }
        }
        if (onBubble) delay(120)
        val ok = withContext(Dispatchers.Main) { tapper.tap(x, y, holdMs) }
        if (onBubble) withContext(Dispatchers.Main) { setBubbleVisible(panel == null) }
        return ok
    }

    // ---------------------------------------------------------------- notifications

    private fun createChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CH_BUBBLE, "Bubble", NotificationManager.IMPORTANCE_LOW))
            nm.createNotificationChannel(NotificationChannel(CH_ALERT, "Script alerts", NotificationManager.IMPORTANCE_HIGH))
        }
    }

    private fun buildNotification(text: String = "Bubble is on"): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, OverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CH_BUBBLE)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("EZ TapLoop")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(0, "Turn off bubble", stop)
            .build()
    }

    private fun updateNotification(text: String) {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        try { nm.notify(NOTIF_ID, buildNotification(text)) } catch (_: SecurityException) {}
    }

    private fun alert(text: String) {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val n = NotificationCompat.Builder(this, CH_ALERT)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("EZ TapLoop")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        try { nm.notify(ALERT_ID, n) } catch (_: SecurityException) {}
    }

    private fun toast(s: String) = main.post { Toast.makeText(this, s, Toast.LENGTH_LONG).show() }

    companion object {
        const val ACTION_START = "com.eazaz.eztaploop.START"
        const val ACTION_STOP = "com.eazaz.eztaploop.STOP"
        const val EXTRA_CODE = "code"
        const val EXTRA_DATA = "data"
        private const val CH_BUBBLE = "bubble"
        private const val CH_ALERT = "alerts"
        private const val NOTIF_ID = 1
        private const val ALERT_ID = 2

        @Volatile
        var isOn = false
            private set

        fun start(context: Context, resultCode: Int, data: Intent) {
            val i = Intent(context, OverlayService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_CODE, resultCode)
                .putExtra(EXTRA_DATA, data)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(i)
            else context.startService(i)
        }

        fun stop(context: Context) {
            context.startService(Intent(context, OverlayService::class.java).setAction(ACTION_STOP))
        }
    }
}
