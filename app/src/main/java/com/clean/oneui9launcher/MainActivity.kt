package com.clean.oneui9launcher

import android.Manifest
import android.app.Activity
import android.content.ComponentName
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
import android.text.TextUtils
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var overlayStatus: TextView
    private lateinit var notifStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
            }
        }

        val prefs = getSharedPreferences("hyper_island", Context.MODE_PRIVATE)
        val root = ScrollView(this).apply { setBackgroundColor(Color.parseColor("#0D0F14")) }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(44), dp(20), dp(32))
        }
        root.addView(container)

        container.addView(TextView(this).apply {
            text = "HyperIsland v2"
            textSize = 26f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
        })
        container.addView(TextView(this).apply {
            text = "Kapsul utama notifikasi, musik live & status charger"
            textSize = 13f
            setTextColor(Color.parseColor("#9AA3B2"))
            setPadding(0, dp(4), 0, dp(18))
        })

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#171B24"))
                cornerRadius = dp(20).toFloat()
            }
        }
        container.addView(card)

        overlayStatus = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.parseColor("#E2E8F0"))
            setPadding(0, 0, 0, dp(4))
        }
        card.addView(overlayStatus)

        notifStatus = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.parseColor("#E2E8F0"))
            setPadding(0, 0, 0, dp(12))
        }
        card.addView(notifStatus)

        val primarySwitch = Switch(this).apply {
            text = "Jadikan HyperIsland Notif Utama (Hapus Banner Ganda)"
            textSize = 13f
            setTextColor(Color.WHITE)
            isChecked = prefs.getBoolean("primary_notif_mode", true)
            setPadding(0, dp(4), 0, dp(14))
            setOnCheckedChangeListener { _, checked ->
                prefs.edit().putBoolean("primary_notif_mode", checked).apply()
            }
        }
        card.addView(primarySwitch)
        card.addView(makeButton("1. Izin Tampil di Atas Aplikasi", "#2563EB") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        })
        card.addView(makeButton("2. Izin Baca Notifikasi & Musik", "#7C3AED") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        })
        card.addView(makeButton("3. Hidupkan HyperIsland", "#10B981") {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Aktifkan izin nomor 1 dulu", Toast.LENGTH_SHORT).show()
                return@makeButton
            }
            val svc = Intent(this, IslandService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(svc) else startService(svc)
            Toast.makeText(this, "HyperIsland Aktif!", Toast.LENGTH_SHORT).show()
        })
        card.addView(makeButton("Tes Pop-up Notifikasi", "#1E293B") {
            sendBroadcast(Intent("com.clean.oneui9launcher.NEW_NOTIF").apply {
                setPackage(packageName)
                putExtra("pkg", packageName)
                putExtra("title", "HyperOS 4 Super Island")
                putExtra("text", "Sekarang HyperIsland jadi banner utama!")
            })
        })
        card.addView(makeButton("Matikan Kapsul", "#334155") {
            stopService(Intent(this, IslandService::class.java))
            Toast.makeText(this, "HyperIsland dimatikan", Toast.LENGTH_SHORT).show()
        })

        val adjustCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(16) }
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#171B24"))
                cornerRadius = dp(20).toFloat()
            }
        }
        container.addView(adjustCard)

        adjustCard.addView(TextView(this).apply {
            text = "Kalibrasi Posisi Kamera"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, dp(10))
        })

        addSlider(adjustCard, "Atas-Bawah (Y)", prefs.getInt("offset_y", 8), 40) { v ->
            prefs.edit().putInt("offset_y", v).apply()
            sendBroadcast(Intent("com.clean.oneui9launcher.UPDATE_ISLAND").apply { setPackage(packageName) })
        }
        addSlider(adjustCard, "Kiri-Kanan (X)", prefs.getInt("offset_x", 50), 100) { v ->
            prefs.edit().putInt("offset_x", v).apply()
            sendBroadcast(Intent("com.clean.oneui9launcher.UPDATE_ISLAND").apply { setPackage(packageName) })
        }
        addSlider(adjustCard, "Lebar Kapsul", prefs.getInt("pill_w", 140), 220) { v ->
            prefs.edit().putInt("pill_w", if (v < 95) 95 else v).apply()
            sendBroadcast(Intent("com.clean.oneui9launcher.UPDATE_ISLAND").apply { setPackage(packageName) })
        }
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        val hasOverlay = Settings.canDrawOverlays(this)
        val hasNotif = isNotificationServiceEnabled()
        overlayStatus.text = if (hasOverlay) "• Izin Overlay: Aktif" else "• Izin Overlay: Belum aktif"
        notifStatus.text = if (hasNotif) "• Akses Notifikasi & Lagu: Aktif" else "• Akses Notifikasi & Lagu: Belum aktif (ketuk tombol 2)"
    }

    private fun isNotificationServiceEnabled(): Boolean {
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: return false
        val target = ComponentName(this, IslandNotificationListener::class.java).flattenToString()
        return flat.split(":").any { TextUtils.equals(it, target) }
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
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(46)).apply {
                bottomMargin = dp(10)
            }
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
            setPadding(0, dp(4), 0, dp(10))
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
