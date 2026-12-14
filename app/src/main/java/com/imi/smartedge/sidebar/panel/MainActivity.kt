package com.imi.smartedge.sidebar.panel

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.View.GONE
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.snackbar.Snackbar
import com.imi.smartedge.sidebar.panel.databinding.ActivityMainM3Binding

class MainActivity : AppCompatActivity(), android.content.SharedPreferences.OnSharedPreferenceChangeListener {

    private lateinit var binding: ActivityMainM3Binding
    private lateinit var panelPrefs: PanelPreferences

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase))
    }

    private val overlayPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        updatePermissionUI()
        updateServiceStatus()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        android.util.Log.d("MainActivity", "Current Locale: ${java.util.Locale.getDefault().language}")
        binding = com.imi.smartedge.sidebar.panel.databinding.ActivityMainM3Binding.inflate(layoutInflater)

        setContentView(binding.root)

        // Hide default action bar
        supportActionBar?.hide()



        panelPrefs = PanelPreferences(this)

        if (!panelPrefs.setupCompleted) {
            startActivity(Intent(this, SetupActivity::class.java))
            finish()
            return
        }

        setupListeners()
        registerPinnedShortcut()
    }

    private fun registerPinnedShortcut() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val shortcutManager = getSystemService(android.content.pm.ShortcutManager::class.java)
            
            val toggleIntent = Intent(this, ToggleActivity::class.java).apply {
                action = ToggleActivity.ACTION_TOGGLE
            }

            val shortcut = android.content.pm.ShortcutInfo.Builder(this, "toggle_sidebar")
                .setShortLabel("Toggle Sidebar")
                .setIcon(android.graphics.drawable.Icon.createWithResource(this, R.mipmap.ic_launcher))
                .setIntent(toggleIntent)
                .build()

            try {
                shortcutManager.dynamicShortcuts = listOf(shortcut)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun setupListeners() {
        binding.btnPermissionsStatus.setOnClickListener {
            startActivity(Intent(this, PermissionsActivity::class.java))
        }

        binding.btnGrantPermission.setOnClickListener { requestOverlayPermission() }
        binding.btnIgnoreBattery.setOnClickListener { requestIgnoreBatteryOptimization() }
        binding.btnFixFreeform.setOnClickListener {
            val intent = Intent(this, InteractionSettingsActivity::class.java).apply {
                putExtra(SettingsMainActivity.EXTRA_SCROLL_TO, "feature_freeform")
            }
            startActivity(intent)
        }
        
        val toggleListener = View.OnClickListener { togglePanel() }
        binding.btnStartStop.setOnClickListener(toggleListener)
        binding.btnStartStopClassic.setOnClickListener(toggleListener)

        binding.btnTogglePanel.setOnClickListener { triggerPanelToggle() }
        binding.btnQuickApps.setOnClickListener {
            startActivity(Intent(this, AppPickerActivity::class.java))
        }
        binding.btnQuickTheme.setOnClickListener {
            startActivity(Intent(this, AppearanceSettingsActivity::class.java))
        }
        binding.btnSettings.setOnClickListener {
            startActivity(Intent(this, SettingsMainActivity::class.java))
        }
        binding.btnHandleQuick.setOnClickListener {
            startActivity(Intent(this, HandleSettingsActivity::class.java))
        }
        binding.btnShowLogs.setOnClickListener {
            showLogsDialog()
        }

        binding.btnHowToUse.setOnClickListener {
            startActivity(Intent(this, HowToUseActivity::class.java))
        }
    }

    private var dotPulseAnimator: android.animation.ObjectAnimator? = null

    private val shizukuDeadListener = rikka.shizuku.Shizuku.OnBinderDeadListener {
        runOnUiThread {
            syncEngineAndService()
            updatePermissionUI()
            updateServiceStatus()
        }
    }

    private val shizukuReceivedListener = rikka.shizuku.Shizuku.OnBinderReceivedListener {
        runOnUiThread {
            syncEngineAndService()
            updatePermissionUI()
            updateServiceStatus()
        }
    }

    override fun onStart() {
        super.onStart()
        try {
            rikka.shizuku.Shizuku.addBinderDeadListener(shizukuDeadListener)
            rikka.shizuku.Shizuku.addBinderReceivedListener(shizukuReceivedListener)
        } catch (_: Exception) {}
    }

    override fun onStop() {
        super.onStop()
        try {
            rikka.shizuku.Shizuku.removeBinderDeadListener(shizukuDeadListener)
            rikka.shizuku.Shizuku.removeBinderReceivedListener(shizukuReceivedListener)
        } catch (_: Exception) {}
    }

    override fun onResume() {
        super.onResume()
        val prefs = getSharedPreferences("side_panel_prefs", android.content.Context.MODE_PRIVATE)
        prefs.registerOnSharedPreferenceChangeListener(this)

        syncEngineAndService()
        applyHomeButtonStyle()
        updatePermissionUI()
        updateServiceStatus()
        updateQuickMeta()
    }

    private fun syncEngineAndService() {
        val canRun = canRunFloatingService(panelPrefs)
        if ((panelPrefs.serviceEnabled || FloatingPanelService.isRunning) && !canRun) {
            stopFloatingPanelService(disablePref = true)
        }
    }

    override fun onPause() {
        super.onPause()
        dotPulseAnimator?.cancel()
        dotPulseAnimator = null
        val prefs = getSharedPreferences("side_panel_prefs", android.content.Context.MODE_PRIVATE)
        prefs.unregisterOnSharedPreferenceChangeListener(this)
    }

    override fun onSharedPreferenceChanged(sharedPreferences: android.content.SharedPreferences?, key: String?) {
        when (key) {
            "service_enabled", "use_automation_for_gestures" -> runOnUiThread {
                syncEngineAndService()
                updatePermissionUI()
                updateServiceStatus()
            }
            "panel_apps", "ui_theme", "panel_side" -> runOnUiThread { updateQuickMeta() }
        }
    }

    private fun updateQuickMeta() {
        val sideLabel = when (panelPrefs.panelSide) {
            PanelPreferences.SIDE_LEFT -> getString(R.string.side_left)
            PanelPreferences.SIDE_BOTH -> getString(R.string.side_both)
            else -> getString(R.string.side_right)
        }
        val themeLabel = when (panelPrefs.uiTheme) {
            PanelPreferences.THEME_HYPEROS -> "HyperOS"
            PanelPreferences.THEME_REALME -> "Realme UI"
            PanelPreferences.THEME_RICH -> "Rich UI"
            else -> "OriginOS"
        }
        val pinnedCount = panelPrefs.getPanelApps().size
        binding.tvQuickAppsCount.text = "$pinnedCount apps"
        binding.tvQuickThemeName.text = themeLabel
        binding.btnHandleQuick.trailingText = sideLabel
    }

    private fun applyHomeButtonStyle() {
        val isPowerStyle = panelPrefs.homeButtonStyle == PanelPreferences.STYLE_POWER
        binding.btnStartStop.visibility = if (isPowerStyle) View.VISIBLE else View.GONE
        binding.btnStartStopClassic.visibility = if (isPowerStyle) GONE else View.VISIBLE
    }

    private fun updateServiceStatus() {
        val isEnabled = panelPrefs.serviceEnabled
        val isAccessibilityEnabled = isAccessibilityServiceEnabled()
        val automationActive = panelPrefs.useAutomationForGestures && AutomationManager.isAutomationPossible()
        
        val typedValue = android.util.TypedValue()
        
        if (isEnabled && (isAccessibilityEnabled || automationActive)) {
            // Service is fully ACTIVE (Green)
            binding.btnStartStop.backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#22C55E"))
            binding.btnStartStop.setIconTintResource(android.R.color.white)
            
            binding.btnStartStopClassic.text = getString(R.string.action_stop)
            binding.btnStartStopClassic.backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#22C55E"))
            binding.btnStartStopClassic.setTextColor(Color.WHITE)

            val statusSuffix = when {
                automationActive && AutomationManager.isRootAvailable() -> " (Root)"
                automationActive && AutomationManager.isShizukuAvailable() -> " (Shizuku)"
                panelPrefs.useAutomationForGestures -> " (Service Stopped)"
                else -> ""
            }
            binding.tvStatus.text = if (automationActive) "Active$statusSuffix" else if (panelPrefs.useAutomationForGestures) getString(R.string.status_automation_stopped) else getString(R.string.status_service_active)
            theme.resolveAttribute(com.google.android.material.R.attr.colorOnSurface, typedValue, true)
            binding.tvStatus.setTextColor(typedValue.data)
            binding.statusDot.imageTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#22C55E"))
            startDotPulse()
        } else if (isEnabled && !isAccessibilityEnabled && !automationActive) {
            stopDotPulse()
            // Preference is ON, but active engine is MISSING
            binding.btnStartStop.backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#F59E0B"))
            binding.btnStartStop.setIconTintResource(android.R.color.white)
            
            binding.btnStartStopClassic.text = getString(R.string.action_fix)
            binding.btnStartStopClassic.backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#F59E0B"))
            binding.btnStartStopClassic.setTextColor(Color.WHITE)

            binding.tvStatus.text = if (panelPrefs.useAutomationForGestures) {
                getString(R.string.status_automation_stopped)
            } else {
                getString(R.string.status_accessibility_required)
            }
            binding.tvStatus.setTextColor(Color.parseColor("#F59E0B"))
            binding.statusDot.imageTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#F59E0B"))
        } else {
            stopDotPulse()
            // Service is STOPPED (Slate)
            binding.btnStartStop.backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#475569"))
            binding.btnStartStop.setIconTintResource(com.google.android.material.R.color.material_dynamic_neutral90)
            
            binding.btnStartStopClassic.text = getString(R.string.action_start)
            binding.btnStartStopClassic.backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#475569"))
            binding.btnStartStopClassic.setTextColor(Color.WHITE)

            binding.tvStatus.text = getString(R.string.main_service_stopped)
            theme.resolveAttribute(com.google.android.material.R.attr.colorOnSurfaceVariant, typedValue, true)
            binding.tvStatus.setTextColor(typedValue.data)
            binding.statusDot.imageTintList = android.content.res.ColorStateList.valueOf(typedValue.data)
        }
        
        binding.btnStartStop.text = "" 
    }

    private fun startDotPulse() {
        if (dotPulseAnimator?.isRunning == true) return
        dotPulseAnimator = android.animation.ObjectAnimator.ofFloat(binding.statusDot, View.ALPHA, 1f, 0.35f).apply {
            duration = 1100L
            repeatMode = android.animation.ValueAnimator.REVERSE
            repeatCount = android.animation.ValueAnimator.INFINITE
            start()
        }
    }

    private fun stopDotPulse() {
        dotPulseAnimator?.cancel()
        dotPulseAnimator = null
        binding.statusDot.alpha = 1f
    }

    // ── Permission ────────────────────────────────────────────────────────────

    private fun showLogsDialog() {
        val sdf = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault())
        val time = sdf.format(java.util.Date())
        
        val logBuilder = StringBuilder()
        logBuilder.append("[$time] Log Session Started\n")
        logBuilder.append("[$time] Device: ${android.os.Build.MODEL} (${android.os.Build.VERSION.RELEASE})\n")
        logBuilder.append("[$time] Overlay: ${if (hasOverlayPermission()) "GRANTED" else "MISSING"}\n")
        logBuilder.append("[$time] Accessibility: ${if (isAccessibilityServiceEnabled()) "ACTIVE" else "INACTIVE"}\n")
        logBuilder.append("[$time] Service: ${if (FloatingPanelService.isRunning) "RUNNING" else "STOPPED"}\n")
        logBuilder.append("[$time] Theme: ${panelPrefs.uiTheme.uppercase()}\n")
        logBuilder.append("[$time] Status: FULL VERSION (Open Source)\n")
        logBuilder.append("[$time] --- End of Summary ---")

        showLogViewerSheet(
            title = getString(R.string.main_logs_title),
            subtitle = "Runtime diagnostic summary",
            logText = logBuilder.toString(),
            headerIconRes = R.drawable.ic_row_bug
        )
    }

    private fun hasOverlayPermission(): Boolean =
        Settings.canDrawOverlays(this)

    private fun requestOverlayPermission() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        overlayPermissionLauncher.launch(intent)
    }

    private fun isIgnoringBatteryOptimizations(): Boolean {
        val powerManager = getSystemService(POWER_SERVICE) as android.os.PowerManager
        return powerManager.isIgnoringBatteryOptimizations(packageName)
    }

    private fun requestIgnoreBatteryOptimization() {
        // First, attempt the standard Android way
        try {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:$packageName")
            }
            startActivity(intent)
        } catch (e: Exception) {
            // Fallback to general settings
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (e2: Exception) {}
        }

        // For OriginOS / Vivo / iQOO devices, the standard way often isn't enough.
        // We provide a small delay and then attempt to open their specific "High Power Consumption" or "BgStartUp" manager.
        val manufacturer = Build.MANUFACTURER.lowercase()
        if (manufacturer.contains("vivo") || manufacturer.contains("iqoo")) {
            binding.root.postDelayed({
                openVivoSpecificSettings()
            }, 1000)
        }
    }

    private fun openVivoSpecificSettings() {
        val intents = arrayOf(
            Intent().apply { setClassName("com.vivo.abe", "com.vivo.abe.unifiedpower.HighPowerConsumptionActivity") },
            Intent().apply { setClassName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity") },
            Intent().apply { setClassName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager") },
            Intent().apply { setClassName("com.vivo.abe", "com.vivo.abe.unifiedpower.UnifiedPowerActivity") }
        )

        for (intent in intents) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(intent)
                return // Success
            } catch (e: Exception) {
                // Try next one
            }
        }
    }

    private fun updatePermissionUI() {
        val granted = hasOverlayPermission()
        val standardBatteryIgnored = isIgnoringBatteryOptimizations()
        val hasAccessibility = isAccessibilityServiceEnabled()
        val automationActive = panelPrefs.useAutomationForGestures && AutomationManager.isAutomationPossible()
        
        val allPermissionsGood = granted && (hasAccessibility || automationActive) && standardBatteryIgnored
        if (allPermissionsGood) {
            binding.btnPermissionsStatus.visibility = View.GONE
        } else {
            val isNightMode = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
            val pillBg = if (isNightMode) Color.parseColor("#291F0A") else Color.parseColor("#FEF3C7")
            val pillStroke = if (isNightMode) Color.parseColor("#5CF59E0B") else Color.parseColor("#FCD34D")
            val pillFg = if (isNightMode) Color.parseColor("#FBBF24") else Color.parseColor("#B45309")

            binding.btnPermissionsStatus.visibility = View.VISIBLE
            binding.btnPermissionsStatus.setCardBackgroundColor(pillBg)
            binding.btnPermissionsStatus.strokeColor = pillStroke
            binding.ivShieldIcon.setImageResource(R.drawable.ic_shield_alert)
            binding.ivShieldIcon.imageTintList = android.content.res.ColorStateList.valueOf(pillFg)
            binding.tvPermissionsBadge.setTextColor(pillFg)
        }

        // Show/Hide Activity Logs button based on user preference
        binding.btnShowLogs.visibility = if (panelPrefs.showLogs) View.VISIBLE else View.GONE
        binding.dividerLogs.visibility = if (panelPrefs.showLogs) View.VISIBLE else View.GONE

        // For Vivo/iQOO, we want to keep the card visible until standard optimization is ignored,
        // so the user can easily reach the deep-links. Once ignored, it disappears.
        val batteryCardVisible = !standardBatteryIgnored

        binding.cardPermission.visibility = if (granted) View.GONE else View.VISIBLE
        binding.cardBatteryOptimization.visibility = if (batteryCardVisible) View.VISIBLE else View.GONE

        val freeformMismatch = panelPrefs.freeformEnabled && !isFreeformEnabled()
        binding.cardFreeformOptimization.visibility = if (freeformMismatch) View.VISIBLE else View.GONE
        
        binding.btnStartStop.isEnabled = granted
        binding.btnStartStopClassic.isEnabled = granted

        // Show Android 13 sideload note for users who can't find the permission toggle
        if (!granted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            binding.tvSideloadNote.visibility = View.VISIBLE
        }
    }

    // ── Service Toggle ────────────────────────────────────────────────────────

    private fun togglePanel() {
        val activeBtn = if (panelPrefs.homeButtonStyle == PanelPreferences.STYLE_POWER) 
            binding.btnStartStop else binding.btnStartStopClassic
            
        // Haptic feedback for tactile feel
        activeBtn.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
        
        // Scale animation
        SpringAnimator.scalePulse(activeBtn)

        if (!hasOverlayPermission()) {
            requestOverlayPermission()
            return
        }

        if (!hasActiveControlEngine(panelPrefs)) {
            if (panelPrefs.useAutomationForGestures) {
                binding.root.showModernToast("Shizuku / Root automation is inactive. Start Shizuku or enable Accessibility.", Snackbar.LENGTH_LONG)
                startActivity(Intent(this, PermissionsActivity::class.java))
            } else {
                binding.root.showModernToast("Please enable 'SidePanel' in Accessibility Settings", Snackbar.LENGTH_LONG)
                openAccessibilitySettings()
            }
            return
        }

        // Use centralized logic
        panelPrefs.toggleService(this)
        
        // UI will be updated by the OnSharedPreferenceChangeListener
    }

    private fun triggerPanelToggle() {
        if (!hasOverlayPermission()) {
            requestOverlayPermission()
            return
        }

        if (!hasActiveControlEngine(panelPrefs)) {
            if (panelPrefs.useAutomationForGestures) {
                binding.root.showModernToast("Shizuku / Root automation is inactive. Start Shizuku or enable Accessibility.", Snackbar.LENGTH_LONG)
                startActivity(Intent(this, PermissionsActivity::class.java))
            } else {
                binding.root.showModernToast("Please enable 'SidePanel' in Accessibility Settings", Snackbar.LENGTH_LONG)
                openAccessibilitySettings()
            }
            return
        }

        // Ensure serviceEnabled stays accurate if testing while stopped, and only opens when active engine + overlay exist.
        if (!panelPrefs.serviceEnabled) {
            panelPrefs.setServiceEnabled(true, commit = true)
        }
        
        binding.root.showModernToast("Opening Sidebar...")
        val intent = Intent(this, FloatingPanelService::class.java).apply {
            action = FloatingPanelService.ACTION_OPEN
        }
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }
}
