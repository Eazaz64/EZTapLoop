package com.eazaz.eztaploop.ui

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.eazaz.eztaploop.data.ScriptStore
import com.eazaz.eztaploop.service.OverlayService
import com.eazaz.eztaploop.service.TapService

class MainActivity : ComponentActivity() {

    private lateinit var store: ScriptStore
    private var refresh by mutableIntStateOf(0)
    private var editingId by mutableStateOf<String?>(null)

    private val captureLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
            val data = res.data
            if (res.resultCode == RESULT_OK && data != null) {
                OverlayService.start(this, res.resultCode, data)
                Toast.makeText(this, "Bubble is on. Switch to your game and tap it.", Toast.LENGTH_LONG).show()
                window.decorView.postDelayed({ refresh++ }, 600)
            } else {
                Toast.makeText(this, "Screen capture was not allowed.", Toast.LENGTH_SHORT).show()
            }
        }

    private val notifLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = ScriptStore(this)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            AppTheme {
                val id = editingId
                if (id == null) {
                    HomeScreen(
                        refreshKey = refresh,
                        store = store,
                        setup = setupState(),
                        bubbleOn = OverlayService.isOn,
                        onStartBubble = { startBubble() },
                        onStopBubble = {
                            OverlayService.stop(this)
                            window.decorView.postDelayed({ refresh++ }, 400)
                        },
                        onFix = { fix(it) },
                        onOpenScript = { editingId = it },
                    )
                } else {
                    BackHandler { editingId = null; refresh++ }
                    EditorScreen(
                        store = store,
                        scriptId = id,
                        onBack = { editingId = null; refresh++ },
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refresh++
    }

    private fun setupState() = SetupState(
        accessibility = isAccessibilityOn(this),
        overlay = Settings.canDrawOverlays(this),
        battery = (getSystemService(POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(packageName),
        notifications = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED,
    )

    private fun startBubble() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Allow \"Display over other apps\" first.", Toast.LENGTH_LONG).show()
            fix(SetupItem.OVERLAY)
            return
        }
        if (!isAccessibilityOn(this)) {
            Toast.makeText(this, "Tip: turn on Accessibility too, or scripts can't tap.", Toast.LENGTH_LONG).show()
        }
        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        captureLauncher.launch(mpm.createScreenCaptureIntent())
    }

    private fun fix(item: SetupItem) {
        val pkg = Uri.parse("package:$packageName")
        val intent = when (item) {
            SetupItem.ACCESSIBILITY -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            SetupItem.OVERLAY -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkg)
            SetupItem.BATTERY -> Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg)
            SetupItem.NOTIFICATIONS ->
                if (Build.VERSION.SDK_INT >= 33) {
                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    return
                } else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)
            SetupItem.APP_INFO -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)
        }
        try {
            startActivity(intent)
        } catch (e: Exception) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg))
        }
    }

    companion object {
        fun isAccessibilityOn(ctx: Context): Boolean {
            if (TapService.isOn) return true
            val enabled = Settings.Secure.getString(
                ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ) ?: return false
            val me = ComponentName(ctx, TapService::class.java)
            return enabled.split(':').any {
                it.equals(me.flattenToString(), true) || it.equals(me.flattenToShortString(), true)
            }
        }
    }
}
