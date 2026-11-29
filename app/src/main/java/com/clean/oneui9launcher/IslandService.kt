package com.clean.oneui9launcher

import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import android.widget.TextView

class IslandService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var pillContainer: LinearLayout
    private lateinit var compactRow: LinearLayout
    private lateinit var expandedRow: LinearLayout
    private lateinit var batteryText: TextView
    private lateinit var statusDot: TextView
    private lateinit var expandedStatus: TextView
    private lateinit var params: WindowManager.LayoutParams

    private var isExpanded = false
    private var batteryPct = 100
    private var isCharging = false
    private val handler = Handler(Looper.getMainLooper())
    private val autoCollapse = Runnable { if (isExpanded) toggleExpand(false) }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_BATTERY_CHANGED -> {
                    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                    if (level >= 0 && scale > 0) {
                        batteryPct = (level * 100) / scale
                    }
                    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                    isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                            status == BatteryManager.BATTERY_STATUS_FULL
                    updateUI()
                }
                "com.clean.oneui9launcher.UPDATE_ISLAND" -> {
                    if (!isExpanded) applyLayoutFromPrefs()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        startForegroundNotification()

        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        pillContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F2000000"))
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1), Color.parseColor("#2EFFFFFF"))
            }
            setOnClickListener { toggleExpand(!isExpanded) }
        }

        compactRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), 0, dp(12), 0)
        }

        batteryText = TextView(this).apply {
            text = "100%"
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
        }

        val spacer = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        }

        statusDot = TextView(this).apply {
            text = "●"
            textSize = 10f
            setTextColor(Color.parseColor("#38BDF8"))
        }

        compactRow.addView(batteryText)
        compactRow.addView(spacer)
        compactRow.addView(statusDot)
        pillContainer.addView(compactRow)

        expandedRow = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding(dp(18), dp(14), dp(18), dp(14))
        }

        expandedStatus = TextView(this).apply {
            text = "HyperOS Island • Siaga"
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(10))
        }
        expandedRow.addView(expandedStatus)

        val mediaRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        mediaRow.addView(makeMediaBtn("⏮") { sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS) })
        mediaRow.addView(makeMediaBtn("⏯") { sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) })
        mediaRow.addView(makeMediaBtn("⏭") { sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT) })
        expandedRow.addView(mediaRow)

        pillContainer.addView(expandedRow)

        val prefs = getSharedPreferences("hyper_island", Context.MODE_PRIVATE)
        val w = dp(prefs.getInt("pill_w", 136))
        val h = dp(32)
        val y = dp(prefs.getInt("offset_y", 8))
        val x = dp(prefs.getInt("offset_x", 50) - 50)

        params = WindowManager.LayoutParams(
            w,
            h,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            this.x = x
            this.y = y
        }

        windowManager.addView(pillContainer, params)

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction("com.clean.oneui9launcher.UPDATE_ISLAND")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(receiver, filter)
        }
    }

    private fun applyLayoutFromPrefs() {
        val prefs = getSharedPreferences("hyper_island", Context.MODE_PRIVATE)
        params.width = dp(prefs.getInt("pill_w", 136))
        params.height = dp(32)
        params.y = dp(prefs.getInt("offset_y", 8))
        params.x = dp(prefs.getInt("offset_x", 50) - 50)
        windowManager.updateViewLayout(pillContainer, params)
    }

    private fun toggleExpand(expand: Boolean) {
        isExpanded = expand
        handler.removeCallbacks(autoCollapse)

        val prefs = getSharedPreferences("hyper_island", Context.MODE_PRIVATE)
        val startW = params.width
        val startH = params.height
        val targetW = if (expand) dp(300) else dp(prefs.getInt("pill_w", 136))
        val targetH = if (expand) dp(92) else dp(32)

        if (expand) {
            compactRow.visibility = View.GONE
            expandedRow.visibility = View.VISIBLE
            handler.postDelayed(autoCollapse, 5000)
        } else {
            expandedRow.visibility = View.GONE
            compactRow.visibility = View.VISIBLE
        }

        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 240
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                val f = anim.animatedValue as Float
                params.width = (startW + (targetW - startW) * f).toInt()
                params.height = (startH + (targetH - startH) * f).toInt()
                try {
                    windowManager.updateViewLayout(pillContainer, params)
                } catch (_: Exception) {
                }
            }
            start()
        }
    }

    private fun updateUI() {
        batteryText.text = if (isCharging) "⚡$batteryPct%" else "$batteryPct%"
        statusDot.setTextColor(
            if (isCharging) Color.parseColor("#22C55E") else Color.parseColor("#38BDF8")
        )
        expandedStatus.text = if (isCharging) {
            "Mengisi Daya • $batteryPct%"
        } else {
            "HyperOS Island • Baterai $batteryPct%"
        }
    }

    private fun makeMediaBtn(symbol: String, action: () -> Unit): TextView {
        return TextView(this).apply {
            text = symbol
            textSize = 18f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(20), dp(6), dp(20), dp(6))
            setOnClickListener {
                action()
                handler.removeCallbacks(autoCollapse)
                handler.postDelayed(autoCollapse, 5000)
            }
        }
    }

    private fun sendMediaKey(keyCode: Int) {
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }

    private fun startForegroundNotification() {
        val channelId = "hyper_island_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "HyperIsland Active",
                NotificationManager.IMPORTANCE_MIN
            )
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val notif = builder
            .setContentTitle("HyperIsland")
            .setContentText("Kapsul kamera depan aktif")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .build()

        startForeground(1, notif)
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(autoCollapse)
        try {
            unregisterReceiver(receiver)
            windowManager.removeView(pillContainer)
        } catch (_: Exception) {
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
