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
 * User-started floating session panel.
 *
 * This panel intentionally reports only values available through public Android APIs.
 * It does not claim to read CPU/GPU clocks or game FPS, nor does it apply privileged tuning.
 */
class OverlayService : Service() {
    private var windowManager: WindowManager? = null
    private var panel: View? = null
    private var layoutParams: WindowManager.LayoutParams? = null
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
        if (panel == null) attachPanel()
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
            .setContentTitle("Xshift game panel active")
            .setContentText("Floating controls are running. Tap Stop to close.")
            .setOngoing(true)
            .build()

    private fun attachPanel() {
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
        val close = TextView(this).apply {
            text = "  ✕  "
            textSize = 16f
            setTextColor(Color.rgb(255, 105, 110))
            setPadding(dp(12), dp(4), 0, dp(4))
            setOnClickListener { stopSelf() }
        }
        header.addView(brand, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(close)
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
            text = "Session overlay active  |  Drag header to move"
            textSize = 10f
            setTextColor(Color.rgb(140, 151, 168))
            setPadding(0, dp(4), 0, 0)
        }
        root.addView(note)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(12)
            y = dp(90)
        }

        header.setOnTouchListener(DragTouchListener(params))
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        try {
            windowManager?.addView(root, params)
            layoutParams = params
            panel = root
        } catch (_: RuntimeException) {
            stopSelf()
        }
    }

    private fun refreshBattery() {
        val battery = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val percent = if (level >= 0 && scale > 0) (level * 100f / scale).roundToInt() else null
        batteryLabel?.text = percent?.let { "BATTERY  •  $it%" } ?: "BATTERY  •  Unavailable"
    }

    private inner class DragTouchListener(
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
        panel?.let { view ->
            try { windowManager?.removeView(view) } catch (_: RuntimeException) {}
        }
        panel = null
        batteryLabel = null
        layoutParams = null
        windowManager = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "xshift_game_panel"
        private const val NOTIFICATION_ID = 4201
    }
}
