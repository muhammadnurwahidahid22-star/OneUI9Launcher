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
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors

class IslandService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var pillContainer: LinearLayout
    private lateinit var compactRow: LinearLayout
    private lateinit var expandedCard: LinearLayout

    private lateinit var compactLeftText: TextView
    private lateinit var compactRightText: TextView

    private lateinit var albumArtView: ImageView
    private lateinit var songTitleText: TextView
    private lateinit var songArtistText: TextView
    private lateinit var lyricCurrentText: TextView
    private lateinit var lyricNextText: TextView
    private lateinit var playPauseBtn: TextView
    private lateinit var torchBtn: TextView

    private lateinit var params: WindowManager.LayoutParams

    private var isExpanded = false
    private var isLandscape = false
    private var batteryPct = 100
    private var isCharging = false
    private var torchOn = false

    private var currentSong = ""
    private var currentArtist = ""
    private var isPlayingMusic = false
    private var lastFetchedKey = ""
    private var syncedLyrics: List<Pair<Long, String>> = emptyList()
    private var plainLyricPreview = ""

    private val netExecutor = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())

    private val mediaPoller = object : Runnable {
        override fun run() {
            pollActiveMedia()
            handler.postDelayed(this, 600L)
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
                    if (!isPlayingMusic) refreshUI(0L)
                }
                "com.clean.oneui9launcher.UPDATE_ISLAND" -> {
                    if (!isExpanded) applyCompactLayout()
                }
            }
        }
    }
    override fun onCreate() {
        super.onCreate()
        startForegroundNotification()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

        pillContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F507080C"))
                cornerRadius = dp(26).toFloat()
                setStroke(dp(1), Color.parseColor("#33FFFFFF"))
            }
        }

        // COMPACT PILL
        compactRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), 0, dp(12), 0)
            setOnClickListener { toggleExpand(true) }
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

        // EXPANDED MUSIC & LYRICS CARD
        expandedCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(16), dp(14), dp(16), dp(12))
        }

        var touchStartY = 0f
        expandedCard.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> { touchStartY = event.rawY; true }
                MotionEvent.ACTION_MOVE -> {
                    if (touchStartY - event.rawY > dp(20)) toggleExpand(false)
                    true
                }
                else -> false
            }
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        albumArtView = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44)).apply { rightMargin = dp(12) }
            scaleType = ImageView.ScaleType.CENTER_CROP
            setImageResource(android.R.drawable.ic_media_play)
            setBackgroundColor(Color.parseColor("#1E293B"))
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, dp(12).toFloat())
                }
            }
            clipToOutline = true
            setOnClickListener { openActiveMusicApp() }
        }
        headerRow.addView(albumArtView)

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { openActiveMusicApp() }
        }
        songTitleText = TextView(this).apply {
            text = "Tidak ada lagu diputar"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        songArtistText = TextView(this).apply {
            text = "Putar lagu di Spotify / YouTube"
            textSize = 11f
            setTextColor(Color.parseColor("#94A3B8"))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        titleCol.addView(songTitleText)
        titleCol.addView(songArtistText)
        headerRow.addView(titleCol)

        val closeBtn = TextView(this).apply {
            text = "✕"
            textSize = 15f
            setTextColor(Color.parseColor("#94A3B8"))
            setPadding(dp(10), dp(4), dp(4), dp(4))
            setOnClickListener { toggleExpand(false) }
        }
        headerRow.addView(closeBtn)
        expandedCard.addView(headerRow)

        val lyricBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(8), dp(10), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8); bottomMargin = dp(6) }
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#141821"))
                cornerRadius = dp(14).toFloat()
            }
        }
        lyricCurrentText = TextView(this).apply {
            text = "♪ Menunggu pemutaran musik..."
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#38BDF8"))
            gravity = Gravity.CENTER
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        lyricNextText = TextView(this).apply {
            text = ""
            textSize = 11f
            setTextColor(Color.parseColor("#64748B"))
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        lyricBox.addView(lyricCurrentText)
        lyricBox.addView(lyricNextText)
        expandedCard.addView(lyricBox)

        val controlsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        controlsRow.addView(makeActionBtn("⏮") { controlMedia(KeyEvent.KEYCODE_MEDIA_PREVIOUS) })
        playPauseBtn = makeActionBtn("⏯") { controlMedia(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) }
        controlsRow.addView(playPauseBtn)
        controlsRow.addView(makeActionBtn("⏭") { controlMedia(KeyEvent.KEYCODE_MEDIA_NEXT) })
        torchBtn = makeActionBtn("🔦") { toggleTorch() }
        controlsRow.addView(torchBtn)
        expandedCard.addView(controlsRow)

        pillContainer.addView(expandedCard)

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
            x = if (isLandscape) 0 else dp(prefs.getInt("offset_x", 50) - 50)
            y = if (isLandscape) dp(6) else dp(prefs.getInt("offset_y", 8))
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
        handler.post(mediaPoller)
    }
    private fun getActiveController(): MediaController? {
        return try {
            val msm = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            val comp = ComponentName(this, IslandNotificationListener::class.java)
            val list = msm.getActiveSessions(comp)
            list.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: list.firstOrNull()
        } catch (_: Exception) {
            null
        }
    }

    private fun pollActiveMedia() {
        val active = getActiveController()
        var currentPos = 0L
        if (active != null) {
            val meta = active.metadata
            val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)?.trim() ?: ""
            val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)?.trim() ?: ""
            val art: Bitmap? = meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART)

            val state = active.playbackState
            isPlayingMusic = state?.state == PlaybackState.STATE_PLAYING
            currentPos = state?.position ?: 0L
            if (isPlayingMusic && state != null) {
                val delta = SystemClock.elapsedRealtime() - state.lastPositionUpdateTime
                currentPos += (delta * state.playbackSpeed).toLong()
            }

            if (title.isNotEmpty()) {
                currentSong = title
                currentArtist = artist
                if (art != null) {
                    albumArtView.setImageBitmap(art)
                } else {
                    albumArtView.setImageResource(android.R.drawable.ic_media_play)
                }
                val key = "$title|$artist"
                if (key != lastFetchedKey) {
                    lastFetchedKey = key
                    syncedLyrics = emptyList()
                    plainLyricPreview = ""
                    fetchLyricsAsync(title, artist)
                }
            }
        } else {
            isPlayingMusic = false
            currentSong = ""
            currentArtist = ""
            syncedLyrics = emptyList()
            plainLyricPreview = ""
            lastFetchedKey = ""
            albumArtView.setImageResource(android.R.drawable.ic_media_play)
        }
        refreshUI(currentPos)
    }

    private fun fetchLyricsAsync(title: String, artist: String) {
        lyricCurrentText.text = "Mencari lirik lagu..."
        lyricNextText.text = ""
        netExecutor.execute {
            try {
                val cleanTitle = title.replace(Regex("""\(.*?\)|\[.*?]"""), "").trim()
                val encTitle = URLEncoder.encode(cleanTitle, "UTF-8")
                val encArtist = URLEncoder.encode(artist, "UTF-8")

                var jsonStr = httpGet("https://lrclib.net/api/get?track_name=$encTitle&artist_name=$encArtist")
                var obj: JSONObject? = if (jsonStr != null) JSONObject(jsonStr) else null

                if (obj == null || !obj.has("id")) {
                    val searchStr = httpGet("https://lrclib.net/api/search?q=$encTitle%20$encArtist")
                    if (searchStr != null) {
                        val arr = JSONArray(searchStr)
                        if (arr.length() > 0) obj = arr.getJSONObject(0)
                    }
                }

                val synced = obj?.optString("syncedLyrics", "") ?: ""
                val plain = obj?.optString("plainLyrics", "") ?: ""

                val parsed = if (synced.isNotEmpty() && synced != "null") parseLrc(synced) else emptyList()
                val cleanPlain = if (plain.isNotEmpty() && plain != "null") {
                    plain.lines().filter { it.isNotBlank() }.take(2).joinToString(" • ")
                } else ""

                handler.post {
                    syncedLyrics = parsed
                    plainLyricPreview = cleanPlain
                }
            } catch (_: Exception) {
                handler.post {
                    plainLyricPreview = "Lirik tidak tersedia untuk lagu ini"
                }
            }
        }
    }

    private fun httpGet(urlStr: String): String? {
        return try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 5000
                setRequestProperty("User-Agent", "HyperIslandAndroid/1.0")
            }
            if (conn.responseCode == 200) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else null
        } catch (_: Exception) {
            null
        }
    }

    private fun parseLrc(lrc: String): List<Pair<Long, String>> {
        val result = mutableListOf<Pair<Long, String>>()
        val regex = Regex("""\[(\d{2}):(\d{2})\.(\d{2,3})](.*)""")
        for (line in lrc.lines()) {
            val m = regex.find(line.trim()) ?: continue
            val min = m.groupValues[1].toLongOrNull() ?: 0L
            val sec = m.groupValues[2].toLongOrNull() ?: 0L
            val msRaw = m.groupValues[3]
            val ms = if (msRaw.length == 2) (msRaw.toLongOrNull() ?: 0L) * 10L else (msRaw.toLongOrNull() ?: 0L)
            val lyric = m.groupValues[4].trim()
            if (lyric.isNotEmpty()) {
                result.add((min * 60_000L + sec * 1_000L + ms) to lyric)
            }
        }
        return result.sortedBy { it.first }
    }

    private fun refreshUI(posMs: Long) {
        playPauseBtn.text = if (isPlayingMusic) "⏸" else "▶"

        if (currentSong.isNotEmpty()) {
            compactLeftText.text = if (isPlayingMusic) "♪" else "❚❚"
            compactLeftText.setTextColor(Color.parseColor("#38BDF8"))
            compactRightText.text = currentSong
            compactRightText.ellipsize = TextUtils.TruncateAt.MARQUEE
            compactRightText.isSingleLine = true
            compactRightText.isSelected = true
            compactRightText.setTextColor(Color.WHITE)

            songTitleText.text = currentSong
            songArtistText.text = if (currentArtist.isNotEmpty()) currentArtist else "Pemutar Musik Aktif"

            if (syncedLyrics.isNotEmpty()) {
                var idx = syncedLyrics.indexOfLast { it.first <= posMs }
                if (idx < 0) idx = 0
                lyricCurrentText.text = syncedLyrics[idx].second
                lyricNextText.text = if (idx + 1 < syncedLyrics.size) syncedLyrics[idx + 1].second else ""
            } else if (plainLyricPreview.isNotEmpty()) {
                lyricCurrentText.text = plainLyricPreview
                lyricNextText.text = ""
            }
        } else {
            compactLeftText.text = if (isCharging) "⚡$batteryPct%" else "$batteryPct%"
            compactLeftText.setTextColor(Color.WHITE)
            compactRightText.text = "●"
            compactRightText.ellipsize = TextUtils.TruncateAt.END
            compactRightText.isSelected = false
            compactRightText.setTextColor(if (isCharging) Color.parseColor("#22C55E") else Color.parseColor("#38BDF8"))

            songTitleText.text = if (isCharging) "Mengisi Daya • $batteryPct%" else "HyperOS 4 Island"
            songArtistText.text = "Baterai $batteryPct% • Tidak ada musik aktif"
            lyricCurrentText.text = "♪ Putar lagu untuk menampilkan lirik"
            lyricNextText.text = ""
        }
    }

    private fun toggleExpand(expand: Boolean) {
        isExpanded = expand
        val prefs = getSharedPreferences("hyper_island", Context.MODE_PRIVATE)
        val baseW = dp(prefs.getInt("pill_w", 140))
        val targetW = if (expand) dp(330) else if (currentSong.isNotEmpty()) baseW + dp(14) else baseW
        val targetH = if (expand) dp(164) else dp(32)
        val targetX = if (isLandscape) 0 else dp(prefs.getInt("offset_x", 50) - 50)
        val targetY = if (isLandscape) {
            if (expand) dp(12) else dp(6)
        } else {
            val baseY = dp(prefs.getInt("offset_y", 8))
            if (expand) baseY + dp(14) else baseY
        }

        compactRow.visibility = if (expand) View.GONE else View.VISIBLE
        expandedCard.visibility = if (expand) View.VISIBLE else View.GONE

        val startW = params.width
        val startH = params.height
        val startX = params.x
        val startY = params.y
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 220
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                val f = anim.animatedValue as Float
                params.width = (startW + (targetW - startW) * f).toInt()
                params.height = (startH + (targetH - startH) * f).toInt()
                params.x = (startX + (targetX - startX) * f).toInt()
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
        params.x = if (isLandscape) 0 else dp(prefs.getInt("offset_x", 50) - 50)
        params.y = if (isLandscape) dp(6) else dp(prefs.getInt("offset_y", 8))
        windowManager.updateViewLayout(pillContainer, params)
    }

    private fun openActiveMusicApp() {
        try {
            getActiveController()?.sessionActivity?.send()
            toggleExpand(false)
        } catch (_: Exception) {
        }
    }

    private fun makeActionBtn(symbol: String, action: () -> Unit): TextView {
        return TextView(this).apply {
            text = symbol
            textSize = 18f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(20), dp(4), dp(20), dp(4))
            setOnClickListener { action() }
        }
    }

    private fun controlMedia(keyCode: Int) {
        val active = getActiveController()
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
            handler.postDelayed({ pollActiveMedia() }, 250)
            return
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
        isLandscape = newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE
        pillContainer.visibility = View.VISIBLE
        toggleExpand(isExpanded)
    }

    private fun startForegroundNotification() {
        val channelId = "hyper_island_music"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "HyperIsland Music", NotificationManager.IMPORTANCE_MIN)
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
            builder.setContentTitle("HyperIsland Music")
                .setContentText("Kapsul musik & lirik aktif")
                .setSmallIcon(android.R.drawable.ic_media_play)
                .build()
        )
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        netExecutor.shutdownNow()
        try {
            unregisterReceiver(receiver)
            windowManager.removeView(pillContainer)
        } catch (_: Exception) {
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
