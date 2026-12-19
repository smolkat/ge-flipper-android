package com.smolkat.geflipper

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.smolkat.geflipper.data.FlipController
import com.smolkat.geflipper.ui.MarketScreen
import com.smolkat.geflipper.ui.Palette
import com.smolkat.geflipper.ui.SettingsScreen
import com.smolkat.geflipper.ui.SimulatorScreen
import com.smolkat.geflipper.ui.SlotsScreen
import com.smolkat.geflipper.ui.UiTheme

class MainActivity : Activity() {
    private lateinit var controller: FlipController
    private lateinit var rootFrame: LinearLayout
    private lateinit var contentHost: FrameLayout
    private lateinit var bottomNav: LinearLayout

    private lateinit var marketScreen: MarketScreen
    private lateinit var simulatorScreen: SimulatorScreen
    private lateinit var slotsScreen: SlotsScreen
    private lateinit var settingsScreen: SettingsScreen

    private var currentTab = 0
    private var lastNavSig = ""
    private val navItems = ArrayList<Triple<LinearLayout, ImageView, TextView>>()

    private val uiHandler = Handler(Looper.getMainLooper())
    private var lastAutoSyncAtMs = 0L

    private val tickRunnable = object : Runnable {
        override fun run() {
            when (currentTab) {
                0 -> marketScreen.updateDynamicTexts()
                2 -> slotsScreen.updateCountdowns()
            }
            val intervalMin = controller.settings.autoSyncMinutes
            if (intervalMin > 0) {
                val now = System.currentTimeMillis()
                val intervalMs = intervalMin.toLong() * 60_000L
                if (now - lastAutoSyncAtMs >= intervalMs) {
                    lastAutoSyncAtMs = now
                    controller.syncMarket()
                }
            }
            uiHandler.postDelayed(this, 1000L)
        }
    }

    private val stateListener: () -> Unit = {
        renderAll()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        controller = FlipController(applicationContext)

        marketScreen = MarketScreen(this, controller) { itemId ->
            simulatorScreen.loadItemFresh(itemId)
            switchTab(1)
        }
        simulatorScreen = SimulatorScreen(this, controller) {
            switchTab(2)
        }
        slotsScreen = SlotsScreen(this, controller) {
            switchTab(0)
        }
        settingsScreen = SettingsScreen(
            context = this,
            controller = controller,
            onRequestNotifications = { requestNotificationsIfNeeded() },
            onOpenAddItem = {
                switchTab(0)
                marketScreen.showAddItemDialog()
            }
        )

        rootFrame = UiTheme.col(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        contentHost = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        contentHost.addView(marketScreen.view)
        contentHost.addView(simulatorScreen.view)
        contentHost.addView(slotsScreen.view)
        contentHost.addView(settingsScreen.view)

        bottomNav = UiTheme.row(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                UiTheme.dp(this@MainActivity, 62f)
            )
        }
        buildBottomNav()

        rootFrame.addView(contentHost)
        rootFrame.addView(UiTheme.divider(this, 0xFF283548.toInt()))
        rootFrame.addView(bottomNav)

        applyEdgeToEdgeInsets()
        setContentView(rootFrame)

        switchTab(0)
        controller.addListener(stateListener)
        renderAll()

        lastAutoSyncAtMs = System.currentTimeMillis()
        controller.syncMarket()
    }

    override fun onResume() {
        super.onResume()
        uiHandler.removeCallbacks(tickRunnable)
        uiHandler.postDelayed(tickRunnable, 1000L)
        renderAll()
    }

    override fun onPause() {
        super.onPause()
        uiHandler.removeCallbacks(tickRunnable)
    }

    override fun onDestroy() {
        controller.removeListener(stateListener)
        uiHandler.removeCallbacks(tickRunnable)
        super.onDestroy()
    }

    private fun applyEdgeToEdgeInsets() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility =
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }

        rootFrame.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            } else {
                @Suppress("DEPRECATION")
                v.setPadding(
                    insets.systemWindowInsetLeft,
                    insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight,
                    insets.systemWindowInsetBottom
                )
            }
            insets
        }
    }

    private fun updateSystemBars(p: Palette) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            val appearance = if (p.isLight) mask else 0
            window.insetsController?.setSystemBarsAppearance(appearance, mask)
        } else {
            @Suppress("DEPRECATION")
            var flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            if (p.isLight) {
                flags = flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    flags = flags or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                }
            }
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = flags
        }
    }

    private fun buildBottomNav() {
        bottomNav.removeAllViews()
        navItems.clear()
        val tabs = listOf(
            "Market" to R.drawable.ic_tab_market,
            "Simulate" to R.drawable.ic_tab_sim,
            "Slots" to R.drawable.ic_tab_slots,
            "Settings" to R.drawable.ic_tab_settings
        )
        tabs.forEachIndexed { idx, (label, iconRes) ->
            val col = UiTheme.col(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                UiTheme.attachPressScale(this)
                setOnClickListener { switchTab(idx) }
            }
            val icon = ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(UiTheme.dp(this@MainActivity, 22f), UiTheme.dp(this@MainActivity, 22f))
                setImageResource(iconRes)
            }
            val tv = UiTheme.label(this, label, 10.5f, 0xFF94A3B8.toInt(), bold = true, singleLine = true).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = UiTheme.dp(this@MainActivity, 3f) }
            }
            col.addView(icon)
            col.addView(tv)
            bottomNav.addView(col)
            navItems.add(Triple(col, icon, tv))
        }
    }

    private fun switchTab(index: Int) {
        currentTab = index.coerceIn(0, 3)
        marketScreen.view.visibility = if (currentTab == 0) View.VISIBLE else View.GONE
        simulatorScreen.view.visibility = if (currentTab == 1) View.VISIBLE else View.GONE
        slotsScreen.view.visibility = if (currentTab == 2) View.VISIBLE else View.GONE
        settingsScreen.view.visibility = if (currentTab == 3) View.VISIBLE else View.GONE
        renderAll()
    }

    private fun renderAll() {
        val p = UiTheme.resolve(this, controller.settings.themeMode, controller.settings.accent)
        rootFrame.setBackgroundColor(p.surface)
        updateSystemBars(p)

        // Update nav bar divider + colors
        val navDivider = rootFrame.getChildAt(1)
        navDivider?.setBackgroundColor(p.border)

        val navSig = "${p.surface}|${p.accent}|$currentTab"
        if (navSig != lastNavSig) {
            lastNavSig = navSig
            bottomNav.setBackgroundColor(p.surface)
            navItems.forEachIndexed { idx, (_, icon, tv) ->
                val active = idx == currentTab
                val col = if (active) p.accent else p.textMuted
                icon.imageTintList = ColorStateList.valueOf(col)
                tv.setTextColor(col)
            }
        }

        when (currentTab) {
            0 -> marketScreen.render(p)
            1 -> simulatorScreen.render(p)
            2 -> slotsScreen.render(p)
            3 -> settingsScreen.render(p)
        }
    }

    private fun requestNotificationsIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
            }
        }
    }

    companion object {
        private const val REQ_NOTIF = 101
    }
}
