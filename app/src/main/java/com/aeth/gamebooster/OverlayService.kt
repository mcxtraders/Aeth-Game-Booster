package com.aeth.gamebooster

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import kotlin.math.roundToInt

/**
 * Edge-triggered floating session panel.
 * The compact edge handle stays visible while the expanded panel is hidden.
 * Values shown are limited to public Android APIs.
 */
class OverlayService : Service() {
    private var windowManager: WindowManager? = null
    private var edgeHandle: View? = null
    private var panel: View? = null
    private var edgeParams: WindowManager.LayoutParams? = null
    private var panelParams: WindowManager.LayoutParams? = null
    private var batteryLabel: TextView? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(NOTIFICATION_ID, buildNotification())
        if (windowManager == null) {
            windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        }
        if (edgeHandle == null && panel == null) attachEdgeHandle()
        refreshBattery()
        return START_NOT_STICKY
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Xshift Game Panel", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun buildNotification(): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Xshift edge trigger active")
            .setContentText("Tap the screen-edge handle to open the game panel.")
            .setOngoing(true)
            .build()

    private fun overlayParams(width: Int, height: Int): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            width,
            height,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )

    private fun attachEdgeHandle() {
        val handle = TextView(this).apply {
            text = "‹"
            textSize = 25f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(dp(7), dp(12), dp(7), dp(12))
            setBackgroundColor(Color.rgb(225, 59, 66))
            elevation = dp(10).toFloat()
            contentDescription = "Open Xshift floating window"
            setOnClickListener { showPanel() }
        }
        val params = overlayParams(dp(34), dp(76)).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            x = 0
            y = 0
        }
        handle.setOnTouchListener(EdgeDragTouchListener(params))
        try {
            windowManager?.addView(handle, params)
            edgeHandle = handle
            edgeParams = params
        } catch (_: RuntimeException) {
            stopSelf()
        }
    }

    private fun showPanel() {
        if (panel != null) return
        edgeHandle?.let { view ->
            try { windowManager?.removeView(view) } catch (_: RuntimeException) {}
        }
        edgeHandle = null
        edgeParams = null

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(13), dp(16), dp(13))
            setBackgroundColor(Color.rgb(20, 24, 32))
            elevation = dp(12).toFloat()
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val brand = TextView(this).apply {
            text = "XSHIFT  /  GAME SPACE"
            textSize = 12f
            setTextColor(Color.WHITE)
            letterSpacing = .08f
        }
        val minimize = TextView(this).apply {
            text = "  −  "
            textSize = 22f
            setTextColor(Color.rgb(255, 105, 110))
            setPadding(dp(12), dp(2), 0, dp(2))
            contentDescription = "Minimize Xshift panel"
            setOnClickListener { collapseToEdge() }
        }
        header.addView(brand, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(minimize)
        root.addView(header)

        val divider = View(this).apply { setBackgroundColor(Color.rgb(225, 59, 66)) }
        root.addView(divider, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(2)))

        batteryLabel = TextView(this).apply {
            text = "BATTERY  •  Reading…"
            textSize = 12f
            setTextColor(Color.rgb(220, 225, 235))
            setPadding(0, dp(10), 0, dp(2))
        }
        root.addView(batteryLabel)

        val note = TextView(this).apply {
            text = "Xshift panel  |  Tap − to minimize"
            textSize = 10f
            setTextColor(Color.rgb(140, 151, 168))
            setPadding(0, dp(4), 0, 0)
        }
        root.addView(note)

        val params = overlayParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(12)
            y = dp(90)
        }
        header.setOnTouchListener(PanelDragTouchListener(params))
        try {
            windowManager?.addView(root, params)
            panelParams = params
            panel = root
            refreshBattery()
        } catch (_: RuntimeException) {
            panel = null
            panelParams = null
            attachEdgeHandle()
        }
    }

    private fun collapseToEdge() {
        panel?.let { view ->
            try { windowManager?.removeView(view) } catch (_: RuntimeException) {}
        }
        panel = null
        panelParams = null
        batteryLabel = null
        attachEdgeHandle()
    }

    private fun refreshBattery() {
        val battery = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val percent = if (level >= 0 && scale > 0) (level * 100f / scale).roundToInt() else null
        batteryLabel?.text = percent?.let { "BATTERY  •  $it%" } ?: "BATTERY  •  Unavailable"
    }

    private inner class EdgeDragTouchListener(
        private val params: WindowManager.LayoutParams
    ) : View.OnTouchListener {
        private var downX = 0f
        private var downY = 0f
        private var moved = false

        override fun onTouch(view: View, event: MotionEvent): Boolean {
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    moved = false
                    return false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (kotlin.math.abs(event.rawX - downX) > dp(8) ||
                        kotlin.math.abs(event.rawY - downY) > dp(8)) moved = true
                    if (moved) {
                        params.gravity = Gravity.TOP or Gravity.START
                        params.x = (event.rawX - view.width / 2f).toInt().coerceAtLeast(0)
                        params.y = (event.rawY - view.height / 2f).toInt().coerceAtLeast(0)
                        try { windowManager?.updateViewLayout(view, params) } catch (_: RuntimeException) {}
                        return true
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) {
                        val metrics = resources.displayMetrics
                        val screenWidth = metrics.widthPixels
                        val centerX = params.x + view.width / 2
                        params.gravity = if (centerX < screenWidth / 2) {
                            Gravity.TOP or Gravity.START
                        } else {
                            Gravity.TOP or Gravity.END
                        }
                        params.x = 0
                        try { windowManager?.updateViewLayout(view, params) } catch (_: RuntimeException) {}
                        return true
                    }
                }
            }
            return false
        }
    }

    private inner class PanelDragTouchListener(
        private val params: WindowManager.LayoutParams
    ) : View.OnTouchListener {
        private var startX = 0
        private var startY = 0
        private var touchX = 0f
        private var touchY = 0f

        override fun onTouch(view: View, event: MotionEvent): Boolean {
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = startX - (event.rawX - touchX).toInt()
                    params.y = startY + (event.rawY - touchY).toInt()
                    try { panel?.let { windowManager?.updateViewLayout(it, params) } } catch (_: RuntimeException) {}
                    return true
                }
            }
            return false
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        listOfNotNull(panel, edgeHandle).forEach { view ->
            try { windowManager?.removeView(view) } catch (_: RuntimeException) {}
        }
        panel = null
        edgeHandle = null
        batteryLabel = null
        panelParams = null
        edgeParams = null
        windowManager = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "xshift_game_panel"
        private const val NOTIFICATION_ID = 4201
    }
}
