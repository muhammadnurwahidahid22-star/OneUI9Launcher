package com.clean.oneui9launcher

import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

class IslandService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var pillContainer: LinearLayout
    private lateinit var compactRow: LinearLayout
    private lateinit var expandedRow: LinearLayout
    private lateinit var notifRow: LinearLayout

    private lateinit var compactLeftText: TextView
    private lateinit var compactRightText: TextView
    private lateinit var songTitleText: TextView
    private lateinit var songArtistText: TextView
    private lateinit var torchBtn: TextView

    private lateinit var notifIcon: ImageView
    private lateinit var notifTitleText: TextView
    private lateinit var notifBodyText: TextView

    private lateinit var params: WindowManager.LayoutParams

    private var mode = 0
    private var batteryPct = 100
    private var isCharging = false
    private var torchOn = false
    private var currentSong = ""
    private var currentArtist = ""
    private var isPlayingMusic = false

    private val handler = Handler(Looper.getMainLooper())
    private val autoCollapse = Runnable { if (mode != 0) switchMode(0) }

    private val mediaPoller = object : Runnable {
        override fun run() {
            pollActiveMedia()
            handler.postDelayed(this, 2000)
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_BATTERY_CHANGED -> {
                    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                    if (level >= 0 && scale > 0) batteryPct = (level * 100) / scale
                    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                    isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                            status == BatteryManager.BATTERY_STATUS_FULL
                    refreshCompactUI()
                }
                Intent.ACTION_POWER_CONNECTED -> {
                    showNotificationBanner(packageName, "Pengisian Daya Aktif", "Baterai HP saat ini $batteryPct%")
                }
                "com.clean.oneui9launcher.NEW_NOTIF" -> {
                    val pkg = intent.getStringExtra("pkg") ?: packageName
                    val title = intent.getStringExtra("title") ?: "Notifikasi"
                    val text = intent.getStringExtra("text") ?: ""
                    showNotificationBanner(pkg, title, text)
                }
                "com.clean.oneui9launcher.UPDATE_ISLAND" -> {
                    if (mode == 0) applyCompactLayout()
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
                setColor(Color.parseColor("#F5050507"))
                cornerRadius = dp(26).toFloat()
                setStroke(dp(1), Color.parseColor("#33FFFFFF"))
            }
        }

        compactRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), 0, dp(12), 0)
            setOnClickListener { switchMode(if (mode == 0) 1 else 0) }
        }

        compactLeftText = TextView(this).apply {
            text = "100%"
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            maxLines = 1
        }

        val spacer = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(14), 1, 1f)
        }

        compactRightText = TextView(this).apply {
            text = "●"
            textSize = 11f
            setTextColor(Color.parseColor("#38BDF8"))
            maxLines = 1
        }

        compactRow.addView(compactLeftText)
        compactRow.addView(spacer)
        compactRow.addView(compactRightText)
        pillContainer.addView(compactRow)

        expandedRow = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding(dp(18), dp(14), dp(18), dp(14))
            setOnClickListener { switchMode(0) }
        }

        songTitleText = TextView(this).apply {
            text = "HyperOS 4 Island"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
        }
        expandedRow.addView(songTitleText)

        songArtistText = TextView(this).apply {
            text = "Baterai $batteryPct% • Siaga"
            textSize = 11f
            setTextColor(Color.parseColor("#94A3B8"))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            setPadding(0, dp(2), 0, dp(10))
        }
        expandedRow.addView(songArtistText)

        val controlsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        controlsRow.addView(makeActionBtn("⏮") { controlMedia(KeyEvent.KEYCODE_MEDIA_PREVIOUS) })
        controlsRow.addView(makeActionBtn("⏯") { controlMedia(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) })
        controlsRow.addView(makeActionBtn("⏭") { controlMedia(KeyEvent.KEYCODE_MEDIA_NEXT) })
        torchBtn = makeActionBtn("🔦") { toggleTorch() }
        controlsRow.addView(torchBtn)

        expandedRow.addView(controlsRow)
        pillContainer.addView(expandedRow)

        notifRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(dp(14), dp(10), dp(16), dp(10))
        }

        var touchStartY = 0f
        var isSwiping = false
        notifRow.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    touchStartY = event.rawY
                    isSwiping = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (touchStartY - event.rawY > dp(16)) {
                        isSwiping = true
                        switchMode(0)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!isSwiping && Math.abs(touchStartY - event.rawY) < dp(12)) {
                        openLastNotification()
                        switchMode(0)
                    }
                    true
                }
                else -> false
            }
        }
        notifIcon = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply { rightMargin = dp(12) }
        }
        notifRow.addView(notifIcon)

        val notifTextCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        notifTitleText = TextView(this).apply {
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        notifBodyText = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.parseColor("#CBD5E1"))
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        notifTextCol.addView(notifTitleText)
        notifTextCol.addView(notifBodyText)
        notifRow.addView(notifTextCol)
        pillContainer.addView(notifRow)

        val prefs = getSharedPreferences("hyper_island", Context.MODE_PRIVATE)
        params = WindowManager.LayoutParams(
            dp(prefs.getInt("pill_w", 140)),
            dp(32),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = dp(prefs.getInt("offset_x", 50) - 50)
            y = dp(prefs.getInt("offset_y", 8))
        }

        windowManager.addView(pillContainer, params)

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction("com.clean.oneui9launcher.NEW_NOTIF")
            addAction("com.clean.oneui9launcher.UPDATE_ISLAND")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(receiver, filter)
        }
        handler.post(mediaPoller)
    }

    private fun showNotificationBanner(pkg: String, title: String, body: String) {
        try {
            notifIcon.setImageDrawable(packageManager.getApplicationIcon(pkg))
        } catch (_: Exception) {
            notifIcon.setImageResource(android.R.drawable.ic_dialog_info)
        }
        notifTitleText.text = title
        notifBodyText.text = if (body.isNotEmpty()) body else "Ketuk untuk membuka"
        switchMode(2)
    }

    private fun openLastNotification() {
        try {
            val pi = IslandNotificationListener.lastContentIntent
            if (pi != null) {
                pi.send()
                return
            }
        } catch (_: Exception) {
        }
        val pkg = IslandNotificationListener.lastPackageName ?: return
        val launch = packageManager.getLaunchIntentForPackage(pkg)
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(launch)
        }
    }

    private fun pollActiveMedia() {
        try {
            val msm = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            val comp = ComponentName(this, IslandNotificationListener::class.java)
            val controllers = msm.getActiveSessions(comp)
            val active = controllers.firstOrNull {
                it.playbackState?.state == PlaybackState.STATE_PLAYING
            } ?: controllers.firstOrNull()

            if (active != null) {
                val meta = active.metadata
                val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: ""
                val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: ""
                isPlayingMusic = active.playbackState?.state == PlaybackState.STATE_PLAYING
                if (title.isNotEmpty()) {
                    currentSong = title
                    currentArtist = artist
                }
            } else {
                isPlayingMusic = false
                currentSong = ""
                currentArtist = ""
            }
            refreshCompactUI()
        } catch (_: Exception) {
        }
    }

    private fun refreshCompactUI() {
        if (isPlayingMusic && currentSong.isNotEmpty()) {
            compactLeftText.text = "♪"
            compactLeftText.setTextColor(Color.parseColor("#38BDF8"))
            compactRightText.text = currentSong
            compactRightText.ellipsize = TextUtils.TruncateAt.MARQUEE
            compactRightText.isSingleLine = true
            compactRightText.isSelected = true
            compactRightText.setTextColor(Color.WHITE)
        } else {
            compactLeftText.text = if (isCharging) "⚡$batteryPct%" else "$batteryPct%"
            compactLeftText.setTextColor(Color.WHITE)
            compactRightText.text = "●"
            compactRightText.ellipsize = TextUtils.TruncateAt.END
            compactRightText.isSelected = false
            compactRightText.setTextColor(
                if (isCharging) Color.parseColor("#22C55E") else Color.parseColor("#38BDF8")
            )
        }

        if (currentSong.isNotEmpty()) {
            songTitleText.text = currentSong
            songArtistText.text = if (currentArtist.isNotEmpty()) "$currentArtist • Baterai $batteryPct%" else "Memutar Musik • $batteryPct%"
        } else {
            songTitleText.text = if (isCharging) "Mengisi Daya • $batteryPct%" else "HyperOS 4 Island"
            songArtistText.text = "Baterai $batteryPct% • Ketuk ikon untuk kontrol"
        }
    }

    private fun switchMode(newMode: Int) {
        mode = newMode
        handler.removeCallbacks(autoCollapse)

        val prefs = getSharedPreferences("hyper_island", Context.MODE_PRIVATE)
        val baseW = dp(prefs.getInt("pill_w", 140))
        val baseY = dp(prefs.getInt("offset_y", 8))

        val targetW = when (newMode) {
            1 -> dp(310)
            2 -> dp(320)
            else -> if (isPlayingMusic && currentSong.isNotEmpty()) baseW + dp(14) else baseW
        }
        val targetH = when (newMode) {
            1 -> dp(100)
            2 -> dp(68)
            else -> dp(32)
        }
        val targetY = when (newMode) {
            1 -> baseY + dp(14)
            2 -> baseY + dp(24)
            else -> baseY
        }

        compactRow.visibility = if (newMode == 0) View.VISIBLE else View.GONE
        expandedRow.visibility = if (newMode == 1) View.VISIBLE else View.GONE
        notifRow.visibility = if (newMode == 2) View.VISIBLE else View.GONE

        if (newMode == 1) handler.postDelayed(autoCollapse, 4500L)
        if (newMode == 2) handler.postDelayed(autoCollapse, 2600L)

        val startW = params.width
        val startH = params.height
        val startY = params.y
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 220
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                val f = anim.animatedValue as Float
                params.width = (startW + (targetW - startW) * f).toInt()
                params.height = (startH + (targetH - startH) * f).toInt()
                params.y = (startY + (targetY - startY) * f).toInt()
                try {
                    windowManager.updateViewLayout(pillContainer, params)
                } catch (_: Exception) {
                }
            }
            start()
        }
    }
    private fun applyCompactLayout() {
        val prefs = getSharedPreferences("hyper_island", Context.MODE_PRIVATE)
        params.width = dp(prefs.getInt("pill_w", 140))
        params.height = dp(32)
        params.y = dp(prefs.getInt("offset_y", 8))
        params.x = dp(prefs.getInt("offset_x", 50) - 50)
        windowManager.updateViewLayout(pillContainer, params)
    }

    private fun makeActionBtn(symbol: String, action: () -> Unit): TextView {
        return TextView(this).apply {
            text = symbol
            textSize = 18f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(6), dp(18), dp(6))
            setOnClickListener {
                action()
                handler.removeCallbacks(autoCollapse)
                handler.postDelayed(autoCollapse, 4500L)
            }
        }
    }

    private fun controlMedia(keyCode: Int) {
        try {
            val msm = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            val comp = ComponentName(this, IslandNotificationListener::class.java)
            val active = msm.getActiveSessions(comp).firstOrNull()
            if (active != null) {
                when (keyCode) {
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                        if (active.playbackState?.state == PlaybackState.STATE_PLAYING) {
                            active.transportControls.pause()
                        } else {
                            active.transportControls.play()
                        }
                    }
                    KeyEvent.KEYCODE_MEDIA_NEXT -> active.transportControls.skipToNext()
                    KeyEvent.KEYCODE_MEDIA_PREVIOUS -> active.transportControls.skipToPrevious()
                }
                handler.postDelayed({ pollActiveMedia() }, 350)
                return
            }
        } catch (_: Exception) {
        }
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }

    private fun toggleTorch() {
        try {
            val cm = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val camId = cm.cameraIdList.firstOrNull() ?: return
            torchOn = !torchOn
            cm.setTorchMode(camId, torchOn)
            torchBtn.setTextColor(if (torchOn) Color.parseColor("#FACC15") else Color.WHITE)
        } catch (_: Exception) {
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        pillContainer.visibility = if (newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            View.GONE
        } else {
            View.VISIBLE
        }
    }

    private fun startForegroundNotification() {
        val channelId = "hyper_island_v2"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "HyperIsland Active", NotificationManager.IMPORTANCE_MIN)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        startForeground(
            1,
            builder.setContentTitle("HyperIsland v2")
                .setContentText("Kapsul interaktif aktif")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .build()
        )
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        try {
            unregisterReceiver(receiver)
            windowManager.removeView(pillContainer)
        } catch (_: Exception) {
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
