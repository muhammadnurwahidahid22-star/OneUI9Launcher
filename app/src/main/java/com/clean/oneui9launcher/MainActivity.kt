package com.clean.oneui9launcher

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var statusText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
            }
        }

        val prefs = getSharedPreferences("hyper_island", Context.MODE_PRIVATE)

        val root = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0D0F14"))
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(48), dp(20), dp(32))
        }
        root.addView(container)

        val title = TextView(this).apply {
            text = "HyperIsland"
            textSize = 28f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
        }
        container.addView(title)

        val subtitle = TextView(this).apply {
            text = "Kapsul dinamis kamera depan ala HyperOS 3/4 untuk Redmi Note 11 Pro"
            textSize = 13f
            setTextColor(Color.parseColor("#9AA3B2"))
            setPadding(0, dp(4), 0, dp(20))
        }
        container.addView(subtitle)

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#171B24"))
                cornerRadius = dp(20).toFloat()
            }
        }
        container.addView(card)

        statusText = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.parseColor("#E2E8F0"))
            setPadding(0, 0, 0, dp(14))
        }
        card.addView(statusText)

        val btnPerm = makeButton("1. Beri Izin Tampil di Atas Aplikasi", "#2563EB") {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        }
        card.addView(btnPerm)

        val btnStart = makeButton("2. Hidupkan HyperIsland", "#10B981") {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Aktifkan izin overlay dulu di tombol nomor 1", Toast.LENGTH_SHORT).show()
                return@makeButton
            }
            val svc = Intent(this, IslandService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(svc)
            } else {
                startService(svc)
            }
            Toast.makeText(this, "HyperIsland aktif! Ketuk kapsul di kamera depan", Toast.LENGTH_SHORT).show()
        }
        card.addView(btnStart)

        val btnStop = makeButton("Matikan Kapsul", "#334155") {
            stopService(Intent(this, IslandService::class.java))
            Toast.makeText(this, "HyperIsland dimatikan", Toast.LENGTH_SHORT).show()
        }
        card.addView(btnStop)

        val adjustCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(16) }
            layoutParams = lp
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#171B24"))
                cornerRadius = dp(20).toFloat()
            }
        }
        container.addView(adjustCard)

        val adjustTitle = TextView(this).apply {
            text = "Kalibrasi Posisi Kamera Depan"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, dp(12))
        }
        adjustCard.addView(adjustTitle)

        addSlider(adjustCard, "Posisi Atas-Bawah (Y)", prefs.getInt("offset_y", 8), 40) { v ->
            prefs.edit().putInt("offset_y", v).apply()
            sendBroadcast(Intent("com.clean.oneui9launcher.UPDATE_ISLAND"))
        }

        addSlider(adjustCard, "Posisi Kiri-Kanan (X)", prefs.getInt("offset_x", 50), 100) { v ->
            prefs.edit().putInt("offset_x", v).apply()
            sendBroadcast(Intent("com.clean.oneui9launcher.UPDATE_ISLAND"))
        }

        addSlider(adjustCard, "Lebar Kapsul", prefs.getInt("pill_w", 136), 220) { v ->
            val width = if (v < 90) 90 else v
            prefs.edit().putInt("pill_w", width).apply()
            sendBroadcast(Intent("com.clean.oneui9launcher.UPDATE_ISLAND"))
        }

        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        val granted = Settings.canDrawOverlays(this)
        statusText.text = if (granted) {
            "Status Izin Overlay: Aktif (Siap dijalankan)"
        } else {
            "Status Izin Overlay: Belum aktif — ketuk tombol 1 dulu"
        }
    }

    private fun makeButton(label: String, hexColor: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 14f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor(hexColor))
                cornerRadius = dp(14).toFloat()
            }
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(48)
            ).apply { bottomMargin = dp(10) }
            layoutParams = lp
            setOnClickListener { onClick() }
        }
    }

    private fun addSlider(parent: LinearLayout, label: String, current: Int, max: Int, onChange: (Int) -> Unit) {
        val tv = TextView(this).apply {
            text = "$label: $current"
            textSize = 12f
            setTextColor(Color.parseColor("#CBD5E1"))
        }
        parent.addView(tv)

        val sb = SeekBar(this).apply {
            this.max = max
            progress = current
            setPadding(0, dp(4), 0, dp(12))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    tv.text = "$label: $p"
                    if (fromUser) onChange(p)
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        parent.addView(sb)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
