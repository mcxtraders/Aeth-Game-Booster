package com.aeth.gamebooster

import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.PixelFormat
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import kotlin.math.roundToInt

/** Edge-triggered monitor using public Android APIs. Unsupported values are labelled. */
class OverlayService : Service() {
    private var windowManager: WindowManager? = null
    private var edgeHandle: View? = null
    private var panel: View? = null
    private var batteryLabel: TextView? = null
    private var ramLabel: TextView? = null
    private var thermalLabel: TextView? = null
    private var networkLabel: TextView? = null
    private val handler = Handler(Looper.getMainLooper())
    private val refreshTask = object : Runnable {
        override fun run() {
            refreshMetrics()
            if (panel != null) handler.postDelayed(this, REFRESH_INTERVAL_MS)
        }
    }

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
        if (windowManager == null) windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        if (edgeHandle == null && panel == null) attachEdgeHandle()
        refreshMetrics()
        return START_NOT_STICKY
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Xshift Game Panel", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun buildNotification(): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Xshift edge trigger active")
            .setContentText("Tap the screen-edge handle to open the live game monitor.")
            .setOngoing(true)
            .build()

    private fun overlayParams(width: Int, height: Int) = WindowManager.LayoutParams(
        width, height, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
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
            setBackgroundColor(RED)
            elevation = dp(10).toFloat()
            contentDescription = "Open Xshift floating game monitor"
            setOnClickListener { showPanel() }
        }
        val params = overlayParams(dp(34), dp(76)).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }
        handle.setOnTouchListener(EdgeDragTouchListener(params))
        try {
            windowManager?.addView(handle, params)
            edgeHandle = handle
        } catch (_: RuntimeException) { stopSelf() }
    }

    private fun showPanel() {
        if (panel != null) return
        edgeHandle?.let { try { windowManager?.removeView(it) } catch (_: RuntimeException) {} }
        edgeHandle = null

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
            text = "XSHIFT  /  GAME MONITOR"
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
        root.addView(View(this).apply { setBackgroundColor(RED) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(2)))

        val metrics = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, dp(4))
        }
        batteryLabel = metricCell("BATTERY", "Reading…")
        ramLabel = metricCell("RAM USED", "Reading…")
        thermalLabel = metricCell("THERMAL", "Reading…")
        networkLabel = metricCell("NETWORK", "Reading…")
        listOf(batteryLabel, ramLabel, thermalLabel, networkLabel).forEach { label ->
            metrics.addView(label, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        root.addView(metrics)
        root.addView(TextView(this).apply {
            text = "Live device readings • Android system APIs"
            textSize = 10f
            setTextColor(Color.rgb(140, 151, 168))
            setPadding(0, dp(7), 0, 0)
        })

        val params = overlayParams(dp(420), WindowManager.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(12)
            y = dp(90)
        }
        header.setOnTouchListener(PanelDragTouchListener(params))
        try {
            windowManager?.addView(root, params)
            panel = root
            refreshMetrics()
            handler.removeCallbacks(refreshTask)
            handler.post(refreshTask)
        } catch (_: RuntimeException) {
            panel = null
            attachEdgeHandle()
        }
    }

    private fun metricCell(title: String, initial: String) = TextView(this).apply {
        text = "$title\n$initial"
        textSize = 11f
        setTextColor(Color.WHITE)
        setPadding(dp(5), dp(5), dp(5), dp(5))
        setBackgroundColor(Color.rgb(34, 40, 51))
    }

    private fun collapseToEdge() {
        handler.removeCallbacks(refreshTask)
        panel?.let { try { windowManager?.removeView(it) } catch (_: RuntimeException) {} }
        panel = null
        batteryLabel = null; ramLabel = null; thermalLabel = null; networkLabel = null
        attachEdgeHandle()
    }

    private fun refreshMetrics() {
        val battery = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val percent = if (level >= 0 && scale > 0) (level * 100f / scale).roundToInt() else null
        batteryLabel?.text = "BATTERY\n" + (percent?.let { "$it%" } ?: "Unavailable")

        val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memory = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memory)
        val usedMb = (memory.totalMem - memory.availMem).coerceAtLeast(0L) / (1024L * 1024L)
        val totalMb = memory.totalMem / (1024L * 1024L)
        ramLabel?.text = "RAM USED\n${usedMb} / ${totalMb} MB"

        val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val power = getSystemService(Context.POWER_SERVICE) as PowerManager
            when (power.currentThermalStatus) {
                PowerManager.THERMAL_STATUS_NONE -> "Normal"
                PowerManager.THERMAL_STATUS_LIGHT -> "Light"
                PowerManager.THERMAL_STATUS_MODERATE -> "Moderate"
                PowerManager.THERMAL_STATUS_SEVERE -> "Severe"
                PowerManager.THERMAL_STATUS_CRITICAL -> "Critical"
                PowerManager.THERMAL_STATUS_EMERGENCY -> "Emergency"
                PowerManager.THERMAL_STATUS_SHUTDOWN -> "Shutdown"
                else -> "Unknown"
            }
        } else "Unsupported"
        thermalLabel?.text = "THERMAL\n$thermal"

        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val transport = when {
            caps == null -> "Offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH) -> "Bluetooth"
            else -> "Connected"
        }
        val validated = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        networkLabel?.text = "NETWORK\n" + if (caps == null) "Offline" else "$transport" + if (validated) " • Online" else " • Limited"
    }

    private inner class EdgeDragTouchListener(private val params: WindowManager.LayoutParams) : View.OnTouchListener {
        private var downX = 0f
        private var downY = 0f
        private var moved = false
        override fun onTouch(view: View, event: MotionEvent): Boolean {
            when (event.action) {
                MotionEvent.ACTION_DOWN -> { downX = event.rawX; downY = event.rawY; moved = false; return false }
                MotionEvent.ACTION_MOVE -> {
                    if (kotlin.math.abs(event.rawX - downX) > dp(8) || kotlin.math.abs(event.rawY - downY) > dp(8)) moved = true
                    if (moved) {
                        params.gravity = Gravity.TOP or Gravity.START
                        params.x = (event.rawX - view.width / 2f).toInt().coerceAtLeast(0)
                        params.y = (event.rawY - view.height / 2f).toInt().coerceAtLeast(0)
                        try { windowManager?.updateViewLayout(view, params) } catch (_: RuntimeException) {}
                        return true
                    }
                }
                MotionEvent.ACTION_UP -> if (moved) {
                    val centerX = params.x + view.width / 2
                    params.gravity = if (centerX < resources.displayMetrics.widthPixels / 2) Gravity.TOP or Gravity.START else Gravity.TOP or Gravity.END
                    params.x = 0
                    try { windowManager?.updateViewLayout(view, params) } catch (_: RuntimeException) {}
                    return true
                }
            }
            return false
        }
    }

    private inner class PanelDragTouchListener(private val params: WindowManager.LayoutParams) : View.OnTouchListener {
        private var startX = 0; private var startY = 0
        private var touchX = 0f; private var touchY = 0f
        override fun onTouch(view: View, event: MotionEvent): Boolean {
            when (event.action) {
                MotionEvent.ACTION_DOWN -> { startX = params.x; startY = params.y; touchX = event.rawX; touchY = event.rawY; return true }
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

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        listOfNotNull(panel, edgeHandle).forEach { try { windowManager?.removeView(it) } catch (_: RuntimeException) {} }
        panel = null; edgeHandle = null
        batteryLabel = null; ramLabel = null; thermalLabel = null; networkLabel = null
        windowManager = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "xshift_game_panel"
        private const val NOTIFICATION_ID = 4201
        private const val REFRESH_INTERVAL_MS = 2000L
        private const val RED = 0xFFE13B42.toInt()
    }
}
