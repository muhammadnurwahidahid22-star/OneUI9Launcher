package com.clean.oneui9launcher

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.GestureDetector
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.inputmethod.InputMethodManager
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors

data class AppItem(
    val label: String,
    val packageName: String,
    val icon: Drawable
)

class MainActivity : Activity() {

    private lateinit var homeScreen: View
    private lateinit var appDrawer: View
    private lateinit var appsGrid: GridView
    private lateinit var searchBar: EditText
    private lateinit var floatingDock: LinearLayout

    private val allApps = mutableListOf<AppItem>()
    private val filteredApps = mutableListOf<AppItem>()
    private lateinit var adapter: AppAdapter
    private lateinit var gestureDetector: GestureDetector

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        homeScreen = findViewById(R.id.homeScreen)
        appDrawer = findViewById(R.id.appDrawer)
        appsGrid = findViewById(R.id.appsGrid)
        searchBar = findViewById(R.id.searchBar)
        floatingDock = findViewById(R.id.floatingDock)

        styleOneUiComponents()
        setupGestures()
        setupSearch()

        adapter = AppAdapter(this, filteredApps)
        appsGrid.adapter = adapter

        appsGrid.setOnItemClickListener { _, _, position, _ ->
            launchApp(filteredApps[position].packageName)
        }

        appsGrid.setOnItemLongClickListener { _, _, position, _ ->
            val app = filteredApps[position]
            toggleDockApp(app.packageName)
            true
        }

        loadInstalledApps()
    }

    private fun styleOneUiComponents() {
        floatingDock.background = GradientDrawable().apply {
            setColor(Color.parseColor("#4D252528"))
            cornerRadius = dpToPx(28).toFloat()
            setStroke(dpToPx(1), Color.parseColor("#33FFFFFF"))
        }

        searchBar.background = GradientDrawable().apply {
            setColor(Color.parseColor("#2C2C30"))
            cornerRadius = dpToPx(25).toFloat()
            setStroke(dpToPx(1), Color.parseColor("#26FFFFFF"))
        }
    }

    private fun setupGestures() {
        gestureDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(
                e1: MotionEvent?,
                e2: MotionEvent,
                velocityX: Float,
                velocityY: Float
            ): Boolean {
                if (e1 == null) return false
                val diffY = e2.y - e1.y
                if (diffY < -120 && Math.abs(velocityY) > 300) {
                    openDrawer()
                    return true
                }
                return false
            }
        })

        homeScreen.setOnTouchListener { _, event ->
            gestureDetector.onTouchEvent(event)
            true
        }
    }

    private fun setupSearch() {
        searchBar.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                val query = s?.toString()?.trim()?.lowercase() ?: ""
                filteredApps.clear()
                if (query.isEmpty()) {
                    filteredApps.addAll(allApps)
                } else {
                    filteredApps.addAll(allApps.filter { it.label.lowercase().contains(query) })
                }
                adapter.notifyDataSetChanged()
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })
    }

    private fun loadInstalledApps() {
        Executors.newSingleThreadExecutor().execute {
            val pm = packageManager
            val intent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolveInfos = pm.queryIntentActivities(intent, 0)
            val loaded = resolveInfos
                .filter { it.activityInfo.packageName != packageName }
                .map {
                    AppItem(
                        label = it.loadLabel(pm).toString(),
                        packageName = it.activityInfo.packageName,
                        icon = it.loadIcon(pm)
                    )
                }
                .sortedBy { it.label.lowercase() }

            runOnUiThread {
                allApps.clear()
                allApps.addAll(loaded)
                filteredApps.clear()
                filteredApps.addAll(loaded)
                adapter.notifyDataSetChanged()
                renderDock()
            }
        }
    }

    private fun renderDock() {
        floatingDock.removeAllViews()
        val prefs = getSharedPreferences("oneui_prefs", Context.MODE_PRIVATE)
        val saved = prefs.getString("dock_packages", null)

        val dockPackages = if (saved != null) {
            saved.split(",").filter { it.isNotEmpty() }
        } else {
            allApps.take(4).map { it.packageName }
        }

        for (pkg in dockPackages) {
            val app = allApps.find { it.packageName == pkg } ?: continue
            val itemView = LayoutInflater.from(this).inflate(R.layout.item_app, floatingDock, false)
            val params = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            itemView.layoutParams = params

            val iconContainer = itemView.findViewById<FrameLayout>(R.id.iconSquircleContainer)
            val iconView = itemView.findViewById<ImageView>(R.id.appIcon)
            val labelView = itemView.findViewById<TextView>(R.id.appLabel)

            applySquircleClip(iconContainer, 18)
            iconView.setImageDrawable(app.icon)
            labelView.visibility = View.GONE

            itemView.setOnClickListener { launchApp(app.packageName) }
            itemView.setOnLongClickListener {
                openAppInfo(app.packageName)
                true
            }
            floatingDock.addView(itemView)
        }
    }

    private fun toggleDockApp(pkg: String) {
        val prefs = getSharedPreferences("oneui_prefs", Context.MODE_PRIVATE)
        val current = prefs.getString("dock_packages", "")
            ?.split(",")
            ?.filter { it.isNotEmpty() }
            ?.toMutableList() ?: mutableListOf()

        if (current.contains(pkg)) {
            current.remove(pkg)
            Toast.makeText(this, "Dihapus dari Dock", Toast.LENGTH_SHORT).show()
        } else {
            if (current.size >= 5) current.removeAt(0)
            current.add(pkg)
            Toast.makeText(this, "Disematkan ke Dock (maks 5)", Toast.LENGTH_SHORT).show()
        }

        prefs.edit().putString("dock_packages", current.joinToString(",")).apply()
        renderDock()
    }

    private fun launchApp(pkg: String) {
        val launchIntent = packageManager.getLaunchIntentForPackage(pkg)
        if (launchIntent != null) {
            startActivity(launchIntent)
            closeDrawer()
        }
    }

    private fun openAppInfo(pkg: String) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:$pkg")
        }
        startActivity(intent)
    }

    private fun openDrawer() {
        appDrawer.visibility = View.VISIBLE
        homeScreen.visibility = View.GONE
    }

    private fun closeDrawer() {
        searchBar.text.clear()
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(searchBar.windowToken, 0)
        appDrawer.visibility = View.GONE
        homeScreen.visibility = View.VISIBLE
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (appDrawer.visibility == View.VISIBLE) {
            closeDrawer()
        }
    }

    fun applySquircleClip(view: View, radiusDp: Int) {
        val radiusPx = dpToPx(radiusDp).toFloat()
        view.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                outline.setRoundRect(0, 0, v.width, v.height, radiusPx)
            }
        }
        view.clipToOutline = true
    }

    private fun dpToPx(dp: Int): Int = (dp * resources.displayMetrics.density).toInt()

    inner class AppAdapter(
        private val context: Context,
        private val items: List<AppItem>
    ) : BaseAdapter() {
        override fun getCount(): Int = items.size
        override fun getItem(position: Int): Any = items[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val view = convertView ?: LayoutInflater.from(context)
                .inflate(R.layout.item_app, parent, false)
            val item = items[position]

            val container = view.findViewById<FrameLayout>(R.id.iconSquircleContainer)
            val icon = view.findViewById<ImageView>(R.id.appIcon)
            val label = view.findViewById<TextView>(R.id.appLabel)

            applySquircleClip(container, 18)
            icon.setImageDrawable(item.icon)
            label.text = item.label
            return view
        }
    }
}
