package com.imi.smartedge.sidebar.panel

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.imi.smartedge.sidebar.panel.databinding.ActivitySetupBinding

class SetupActivity : AppCompatActivity() {

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase))
    }

    private lateinit var binding: ActivitySetupBinding
    private lateinit var panelPrefs: PanelPreferences
    private var hasInteractedWithAutoStart = false

    companion object {
        const val EXTRA_MANAGE_MODE = "extra_manage_mode"
    }

    private var isManageMode = false

    private val overlayPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        updateUI()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySetupBinding.inflate(layoutInflater)
        setContentView(binding.root)
        panelPrefs = PanelPreferences(this)

        supportActionBar?.hide()
        applyFooterInsets()

        isManageMode = intent.getBooleanExtra(EXTRA_MANAGE_MODE, false)
        if (isManageMode) {
            binding.btnBack.visibility = android.view.View.VISIBLE
            binding.btnBack.setOnClickListener { finish() }
            binding.tvWelcomeTitle.text = getString(R.string.setup_manage_title)
            binding.tvWelcomeSubtitle.text = getString(R.string.setup_manage_subtitle)
            binding.btnContinue.text = getString(R.string.setup_done)
            binding.btnContinue.setOnClickListener { finish() }
        } else {
            binding.btnContinue.setOnClickListener {
                panelPrefs.setupCompleted = true
                startActivity(Intent(this, MainActivity::class.java))
                finish()
            }
        }

        binding.cardOverlay.setOnClickListener { requestOverlayPermission() }
        binding.cardAccessibility.setOnClickListener { requestAccessibilityPermission() }
        binding.cardBattery.setOnClickListener { requestIgnoreBatteryOptimization() }
        binding.cardAutoStart.setOnClickListener { 
            hasInteractedWithAutoStart = true
            requestAutoStartPermission() 
        }
        binding.cardNotifications.setOnClickListener { requestNotificationAccess() }
        
        binding.cardAutomation.setOnClickListener {
            AutomationManager.checkRootAndRequestPermission(this) { success ->
                runOnUiThread {
                    if (success) {
                        panelPrefs.useAutomationForGestures = true
                        updateUI()
                    } else {
                        SecureSettingsDialog.show(this) {
                            updateUI()
                        }
                    }
                }
            }
        }
        
        binding.btnGrantAll.setOnClickListener {
            if (!hasOverlayPermission()) {
                requestOverlayPermission()
            } else if (!isAccessibilityServiceEnabled()) {
                requestAccessibilityPermission()
            } else if (!isNotificationAccessEnabled()) {
                requestNotificationAccess()
            } else if (!isIgnoringBatteryOptimizations()) {
                requestIgnoreBatteryOptimization()
            } else if (!hasInteractedWithAutoStart) {
                hasInteractedWithAutoStart = true
                requestAutoStartPermission()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updateUI()
    }

    private fun updateUI() {
        val hasOverlay = hasOverlayPermission()
        val hasAccessibility = isAccessibilityServiceEnabled()
        val hasBattery = isIgnoringBatteryOptimizations()
        val hasAutoStart = hasAutoStartPermission()
        val hasNotifications = isNotificationAccessEnabled()
        val hasAutomation = panelPrefs.useAutomationForGestures && AutomationManager.isAutomationPossible()

        updateRowState(
            row = binding.cardOverlay,
            badge = binding.badgeOverlay,
            chevron = binding.actionOverlay,
            isGranted = hasOverlay,
            grantedText = getString(R.string.perm_status_active),
            missingText = getString(R.string.perm_btn_grant),
            isRequired = true
        )
        updateRowState(
            row = binding.cardAccessibility,
            badge = binding.badgeAccessibility,
            chevron = binding.actionAccessibility,
            isGranted = hasAccessibility,
            grantedText = getString(R.string.perm_status_active),
            missingText = getString(R.string.perm_btn_grant),
            isRequired = true
        )
        updateRowState(
            row = binding.cardBattery,
            badge = binding.badgeBattery,
            chevron = binding.actionBattery,
            isGranted = hasBattery,
            grantedText = getString(R.string.perm_status_unrestricted),
            missingText = getString(R.string.perm_status_optimized),
            isRequired = false
        )
        updateRowState(
            row = binding.cardNotifications,
            badge = binding.badgeNotifications,
            chevron = binding.actionNotifications,
            isGranted = hasNotifications,
            grantedText = getString(R.string.perm_status_active),
            missingText = getString(R.string.perm_status_optional),
            isRequired = false
        )

        val autoStatusText = when {
            AutomationManager.isRootAvailable() && panelPrefs.useAutomationForGestures -> "Root Active"
            AutomationManager.isShizukuAvailable() && panelPrefs.useAutomationForGestures -> "Shizuku Active"
            else -> getString(R.string.perm_btn_configure)
        }
        val statusSuffix = when {
            AutomationManager.isRootAvailable() -> " (Root)"
            AutomationManager.isShizukuAvailable() -> " (Shizuku)"
            else -> ""
        }
        binding.titleAutomation.text = "${getString(R.string.setup_automation_title)}$statusSuffix"
        updateRowState(
            row = binding.cardAutomation,
            badge = binding.badgeAutomation,
            chevron = binding.actionAutomation,
            isGranted = hasAutomation,
            grantedText = autoStatusText,
            missingText = autoStatusText,
            isRequired = false
        )

        updateRowState(
            row = binding.cardAutoStart,
            badge = binding.badgeAutoStart,
            chevron = binding.actionAutoStart,
            isGranted = hasAutoStart,
            grantedText = getString(R.string.perm_status_configured),
            missingText = getString(R.string.perm_btn_manage),
            isRequired = false
        )

        val requiredCount = (if (hasOverlay) 1 else 0) + (if (hasAccessibility || hasAutomation) 1 else 0)
        val requiredGranted = requiredCount == 2

        val isNightMode = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val tv = TypedValue()
        binding.progressSetup.setProgressCompat(requiredCount, true)
        if (requiredGranted) {
            val okColor = Color.parseColor(if (isNightMode) "#6EE7B7" else "#15803D")
            binding.ivProgressShield.setImageResource(R.drawable.ic_shield_check)
            binding.ivProgressShield.imageTintList = ColorStateList.valueOf(okColor)
            binding.progressSetup.setIndicatorColor(okColor)
            binding.tvSetupProgress.text = getString(R.string.setup_ready_to_continue)
        } else {
            theme.resolveAttribute(com.google.android.material.R.attr.colorPrimary, tv, true)
            binding.ivProgressShield.setImageResource(R.drawable.ic_shield_alert)
            binding.ivProgressShield.imageTintList = ColorStateList.valueOf(tv.data)
            binding.progressSetup.setIndicatorColor(tv.data)
            binding.tvSetupProgress.text = getString(R.string.setup_progress_required, requiredCount)
        }

        binding.btnContinue.isEnabled = if (isManageMode) true else requiredGranted

        val allGranted = requiredGranted && hasBattery && hasAutoStart && hasNotifications
        binding.btnGrantAll.visibility = if (allGranted) View.GONE else View.VISIBLE
        binding.btnGrantAll.isEnabled = !allGranted
    }

    private fun applyFooterInsets() {
        val footer = binding.layoutSetupFooter
        val baseBottom = footer.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(footer) { v, insets ->
            val navBars = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, baseBottom + navBars.bottom)
            insets
        }
    }

    private fun isNotificationAccessEnabled(): Boolean {
        val pkgName = packageName
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
        if (!flat.isNullOrEmpty()) {
            val names = flat.split(":").toTypedArray()
            for (name in names) {
                val cn = android.content.ComponentName.unflattenFromString(name)
                if (cn != null) {
                    if (android.text.TextUtils.equals(pkgName, cn.packageName)) {
                        return true
                    }
                }
            }
        }
        return false
    }

    private fun requestNotificationAccess() {
        try {
            val intent = Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")
            startActivity(intent)
        } catch (e: Exception) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun hasAutoStartPermission(): Boolean {
        return when {
            MIUIUtils.isMIUI() -> MIUIUtils.isAutoStartEnabled(this)
            VivoUtils.isVivo() -> VivoUtils.isAutoStartEnabled(this)
            else -> hasInteractedWithAutoStart
        }
    }

    private fun updateRowState(
        row: android.widget.LinearLayout,
        badge: android.widget.TextView,
        chevron: android.widget.ImageView,
        isGranted: Boolean,
        grantedText: String,
        missingText: String,
        isRequired: Boolean
    ) {
        applyPermissionBadge(badge, isGranted, grantedText, missingText, isRequired)
        val allowReconfigure = row.id == binding.cardAutoStart.id || row.id == binding.cardAutomation.id
        row.isClickable = !isGranted || allowReconfigure
        chevron.visibility = if (!isGranted || allowReconfigure) View.VISIBLE else View.GONE
    }

    private fun hasOverlayPermission(): Boolean = Settings.canDrawOverlays(this)

    private fun isIgnoringBatteryOptimizations(): Boolean {
        val powerManager = getSystemService(POWER_SERVICE) as android.os.PowerManager
        return powerManager.isIgnoringBatteryOptimizations(packageName)
    }

    private fun requestOverlayPermission() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        overlayPermissionLauncher.launch(intent)
    }

    private fun requestAccessibilityPermission() {
        AccessibilityGuideDialog.newInstance()
            .show(supportFragmentManager, AccessibilityGuideDialog.TAG)
    }

    private fun requestIgnoreBatteryOptimization() {
        try {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:$packageName")
            }
            startActivity(intent)
        } catch (e: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (e2: Exception) {}
        }
    }

    private fun requestAutoStartPermission() {
        val manufacturer = Build.MANUFACTURER.lowercase()
        val intent = Intent()
        var found = false

        when {
            manufacturer.contains("xiaomi") -> {
                intent.setClassName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")
                found = true
            }
            manufacturer.contains("oppo") -> {
                intent.setClassName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity")
                found = true
            }
            manufacturer.contains("vivo") -> {
                intent.setClassName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity")
                found = true
            }
            manufacturer.contains("samsung") -> {
                intent.setClassName("com.samsung.android.lool", "com.samsung.android.sm.ui.battery.BatteryActivity")
                found = true
            }
        }

        val appName = getString(R.string.app_name)
        val uri = Uri.parse("package:$packageName")
        intent.data = uri
        intent.putExtra("package_name", packageName)
        intent.putExtra("packageName", packageName)
        intent.putExtra("package", packageName)
        intent.putExtra("pkg", packageName)
        intent.putExtra("app_package", packageName)
        intent.putExtra("android.provider.extra.APP_PACKAGE", packageName)
        intent.putExtra("app_label", appName)
        intent.putExtra("app_name", appName)
        intent.putExtra("title", appName)
        intent.putExtra(":settings:fragment_args_key", packageName)
        val argsBundle = Bundle().apply {
            putString(":settings:fragment_args_key", packageName)
        }
        intent.putExtra(":settings:show_fragment_args", argsBundle)
        intent.putExtra("EXTRA_FRAGMENT_ARG_KEY", packageName)
        intent.putExtra("EXTRA_SHOW_FRAGMENT_ARGUMENTS", argsBundle)
        intent.putExtra("highlight_key", packageName)
        intent.putExtra("highlight_item", packageName)

        if (found) {
            try {
                startActivity(intent)
            } catch (e: Exception) {
                try {
                    startActivity(Intent(Settings.ACTION_SETTINGS))
                } catch (e2: Exception) {}
            }
        } else {
            // Fallback for other OEMs
            try {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            } catch (e: Exception) {}
        }
    }
}
