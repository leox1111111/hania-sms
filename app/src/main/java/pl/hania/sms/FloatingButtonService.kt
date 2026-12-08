package pl.hania.sms

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import kotlin.math.abs

/**
 * Żółty przycisk z mikrofonem przy prawej krawędzi ekranu, widoczny nad wszystkimi aplikacjami.
 * Dotknięcie = Hania słucha. Przytrzymanie i przesunięcie = zmiana wysokości.
 * Przy okazji pilnuje pełnej jasności ekranu, jeśli jest włączona.
 */
class FloatingButtonService : Service() {

    private lateinit var wm: WindowManager
    private var button: View? = null
    private val handler = Handler(Looper.getMainLooper())

    private val brightnessTick = object : Runnable {
        override fun run() {
            ScreenBrightness.apply(this@FloatingButtonService)
            handler.postDelayed(this, 15_000)
        }
    }

    private val screenOn = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { ScreenBrightness.apply(c) }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        goForeground()
        if (Settings.canDrawOverlays(this)) addButton()
        registerReceiver(screenOn, IntentFilter(Intent.ACTION_SCREEN_ON))
        handler.post(brightnessTick)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (button == null && Settings.canDrawOverlays(this)) addButton()
        return START_STICKY
    }

    private fun goForeground() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Przycisk Hani", NotificationManager.IMPORTANCE_MIN))
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, ListenActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_hania)
            .setContentTitle("Hania jest gotowa")
            .setContentText("Dotknij żółtego przycisku na boku ekranu")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, n)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun addButton() {
        val size = (84 * resources.displayMetrics.density).toInt()
        val prefs = getSharedPreferences("hania", MODE_PRIVATE)
        val lp = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 0
            y = prefs.getInt("buttonY", (resources.displayMetrics.heightPixels * 0.45f).toInt())
        }
        val v = FloatButtonView(this)
        v.contentDescription = "Hania, mów"
        var downY = 0f
        var startY = 0
        var moved = false
        v.setOnTouchListener { view, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { downY = e.rawY; startY = lp.y; moved = false; true }
                MotionEvent.ACTION_MOVE -> {
                    val dy = e.rawY - downY
                    if (abs(dy) > 20) moved = true
                    if (moved) {
                        lp.y = (startY + dy).toInt().coerceAtLeast(0)
                        wm.updateViewLayout(view, lp)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) prefs.edit().putInt("buttonY", lp.y).apply()
                    else {
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        startActivity(Intent(this, ListenActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                    }
                    true
                }
                else -> false
            }
        }
        try {
            wm.addView(v, lp)
            button = v
        } catch (_: Exception) { }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        try { unregisterReceiver(screenOn) } catch (_: Exception) { }
        button?.let { try { wm.removeView(it) } catch (_: Exception) { } }
        button = null
        super.onDestroy()
    }

    /** Żółte koło z czarną obwódką i mikrofonem – dobrze widoczne przy słabym wzroku. */
    private class FloatButtonView(ctx: Context) : View(ctx) {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 214, 0) }
        private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; style = Paint.Style.STROKE; strokeWidth = 8f }
        private val mic = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; style = Paint.Style.STROKE; strokeWidth = 7f; strokeCap = Paint.Cap.ROUND }

        override fun onDraw(c: Canvas) {
            val cx = width / 2f; val cy = height / 2f; val r = minOf(width, height) / 2f - 6f
            c.drawCircle(cx, cy, r, fill)
            c.drawCircle(cx, cy, r, edge)
            val w = r * 0.32f; val h = r * 0.62f
            c.drawRoundRect(RectF(cx - w / 2, cy - h * 0.75f, cx + w / 2, cy + h * 0.15f), w / 2, w / 2, mic)
            c.drawArc(RectF(cx - w, cy - h * 0.45f, cx + w, cy + h * 0.35f), 0f, 180f, false, line)
            c.drawLine(cx, cy + h * 0.35f, cx, cy + h * 0.6f, line)
        }
    }

    companion object {
        private const val CHANNEL = "hania_button"
        private const val ACTION_STOP = "pl.hania.sms.STOP_BUTTON"

        fun start(ctx: Context) {
            if (!Settings.canDrawOverlays(ctx)) return
            try { ctx.startForegroundService(Intent(ctx, FloatingButtonService::class.java)) } catch (_: Exception) { }
        }

        fun stop(ctx: Context) {
            try { ctx.startService(Intent(ctx, FloatingButtonService::class.java).setAction(ACTION_STOP)) } catch (_: Exception) { }
        }
    }
}
