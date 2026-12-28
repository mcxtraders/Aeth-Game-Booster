package com.aeth.gamebooster
import android.app.*
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat

class OverlayService : Service() {
    private var wm: WindowManager? = null
    private var panel: TextView? = null
    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, "Xshift Floating Panel", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return START_NOT_STICKY }
        startForeground(ID, NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Xshift floating panel active")
            .setContentText("Tap the panel to close it.")
            .setOngoing(true).build())
        if (panel == null) {
            val view = TextView(this).apply {
                text = "XSHIFT  •  GAME PANEL   ×"
                textSize = 13f; setTextColor(0xFFFFFFFF.toInt())
                setPadding(22, 18, 22, 18); setBackgroundColor(0xEE171B23.toInt())
                setOnClickListener { stopSelf() }
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL; x = 12 }
            wm = getSystemService(WINDOW_SERVICE) as WindowManager
            try { wm?.addView(view, params); panel = view } catch (_: RuntimeException) { stopSelf() }
        }
        return START_NOT_STICKY
    }
    override fun onDestroy() {
        panel?.let { try { wm?.removeView(it) } catch (_: RuntimeException) {} }
        panel = null; wm = null; super.onDestroy()
    }
    override fun onBind(intent: Intent?): IBinder? = null
    companion object { private const val CHANNEL = "xshift_overlay"; private const val ID = 4201 }
}