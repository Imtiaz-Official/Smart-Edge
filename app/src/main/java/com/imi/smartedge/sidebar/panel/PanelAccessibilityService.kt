package com.imi.smartedge.sidebar.panel

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import android.util.Log

class PanelAccessibilityService : AccessibilityService() {

    private lateinit var panelPrefs: PanelPreferences
    private var lastImmersiveState = false
    private var lastPackageName: String? = null

    override fun onCreate() {
        super.onCreate()
        panelPrefs = PanelPreferences(this)
    }

    private fun checkImmersiveMode() {
        if (!panelPrefs.serviceEnabled) return
        val root = rootInActiveWindow ?: return
        
        // Strategy: Check if the main window covers the whole screen area
        // and doesn't have system bars visible. Since we can't directly check system bar visibility
        // easily from here, we look at the window bounds vs screen bounds.
        
        val displayMetrics = resources.displayMetrics
        val screenRect = android.graphics.Rect(0, 0, displayMetrics.widthPixels, displayMetrics.heightPixels)
        
        val windowRect = android.graphics.Rect()
        root.getBoundsInScreen(windowRect)
        
        // Many immersive apps (videos/games) have bounds that match screen closely.
        // We use a small tolerance (5%) to account for notches, display cutouts, 
        // or system-level padding that might report a slightly smaller root window.
        val isImmersive = windowRect.width() >= screenRect.width() * 0.95 && 
                         windowRect.height() >= screenRect.height() * 0.95
        
        if (isImmersive != lastImmersiveState) {
            lastImmersiveState = isImmersive
            val intent = Intent(this, FloatingPanelService::class.java).apply {
                action = FloatingPanelService.ACTION_UPDATE_IMMERSIVE
                putExtra("is_immersive", isImmersive)
            }
            startService(intent)
        }
    }

    companion object {
        private const val TAG = "PanelAccessibility"
        const val ACTION_TAKE_SCREENSHOT = "com.imi.smartedge.sidebar.panel.ACTION_TAKE_SCREENSHOT"
        const val ACTION_SHOW_POWER_MENU = "com.imi.smartedge.sidebar.panel.ACTION_SHOW_POWER_MENU"
        const val ACTION_SPLIT_SCREEN = "com.imi.smartedge.sidebar.panel.ACTION_SPLIT_SCREEN"
        const val ACTION_TRIGGER_SHORTCUT = "com.imi.smartedge.sidebar.panel.ACTION_TRIGGER_SHORTCUT"
        const val ACTION_ONE_HANDED = "com.imi.smartedge.sidebar.panel.ACTION_ONE_HANDED"
        const val ACTION_PREVIOUS_APP = "com.imi.smartedge.sidebar.panel.ACTION_PREVIOUS_APP"
        const val ACTION_BACK = "com.imi.smartedge.sidebar.panel.ACTION_BACK"
        const val ACTION_HOME = "com.imi.smartedge.sidebar.panel.ACTION_HOME"
        const val ACTION_RECENTS = "com.imi.smartedge.sidebar.panel.ACTION_RECENTS"
        const val ACTION_NOTIFICATIONS = "com.imi.smartedge.sidebar.panel.ACTION_NOTIFICATIONS"
        const val ACTION_QUICK_SETTINGS = "com.imi.smartedge.sidebar.panel.ACTION_QUICK_SETTINGS"
        const val ACTION_LOCK_SCREEN = "com.imi.smartedge.sidebar.panel.ACTION_LOCK_SCREEN"
        
        const val EXTRA_PKG = "pkg"
        const val EXTRA_MODE = "mode"
        
        @Volatile
        var instance: PanelAccessibilityService? = null
            private set

        @Volatile
        var isRunning = false
            private set

        fun dispatchTap(x: Float, y: Float): Boolean {
            val service = instance ?: return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                val path = Path().apply { moveTo(x, y) }
                val stroke = GestureDescription.StrokeDescription(path, 0, 40)
                val gesture = GestureDescription.Builder().addStroke(stroke).build()
                return service.dispatchGesture(gesture, null, null)
            }
            return false
        }

        fun dispatchLongPress(x: Float, y: Float): Boolean {
            val service = instance ?: return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                val path = Path().apply { moveTo(x, y) }
                val stroke = GestureDescription.StrokeDescription(path, 0, 500L)
                val gesture = GestureDescription.Builder().addStroke(stroke).build()
                return service.dispatchGesture(gesture, null, null)
            }
            return false
        }

        fun dispatchScroll(startX: Float, startY: Float, endX: Float, endY: Float, durationMs: Long): Boolean {
            val service = instance ?: return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                val path = Path().apply {
                    moveTo(startX, startY)
                    lineTo(endX, endY)
                }
                val stroke = GestureDescription.StrokeDescription(path, 0, durationMs.coerceIn(50L, 400L))
                val gesture = GestureDescription.Builder().addStroke(stroke).build()
                return service.dispatchGesture(gesture, null, null)
            }
            return false
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        isRunning = true
        if (android.provider.Settings.canDrawOverlays(this)) {
            panelPrefs.setServiceEnabled(true, commit = true)
            val serviceIntent = Intent(this, FloatingPanelService::class.java).apply {
                action = FloatingPanelService.ACTION_REFRESH
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(serviceIntent)
                } else {
                    startService(serviceIntent)
                }
            } catch (_: Exception) {}
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (instance == this) {
            instance = null
        }
        isRunning = false
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TAKE_SCREENSHOT -> {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                    performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)
                }
            }
            ACTION_SHOW_POWER_MENU -> {
                performGlobalAction(GLOBAL_ACTION_POWER_DIALOG)
            }
            ACTION_SPLIT_SCREEN -> {
                val pkg = intent.getStringExtra(EXTRA_PKG)
                val mode = intent.getIntExtra(EXTRA_MODE, 1)
                if (pkg != null) {
                    if (mode == SplitScreenHelper.MODE_TOP || mode == SplitScreenHelper.MODE_BOTTOM) {
                        triggerSplitScreen(pkg, mode)
                    } else {
                        // Freeform launch doesn't need the toggle action
                        SplitScreenHelper.launchApp(this, pkg, mode)
                    }
                }
            }
            ACTION_ONE_HANDED -> {
                val handler = android.os.Handler(android.os.Looper.getMainLooper())
                handler.post {
                    android.widget.Toast.makeText(this, "One-Handed Mode triggered", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
            ACTION_PREVIOUS_APP -> {
                performGlobalAction(GLOBAL_ACTION_RECENTS)
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                    performGlobalAction(GLOBAL_ACTION_RECENTS)
                }, 200)
            }
            ACTION_BACK -> performGlobalAction(GLOBAL_ACTION_BACK)
            ACTION_HOME -> performGlobalAction(GLOBAL_ACTION_HOME)
            ACTION_RECENTS -> performGlobalAction(GLOBAL_ACTION_RECENTS)
            ACTION_NOTIFICATIONS -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
            ACTION_QUICK_SETTINGS -> performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
            ACTION_LOCK_SCREEN -> {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                    performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
                }
            }
            ACTION_TRIGGER_SHORTCUT -> {
                val shortcut = intent.getStringExtra("shortcut")
                if (shortcut == "smartedge.shortcut.one_hand") {
                    val handler = android.os.Handler(android.os.Looper.getMainLooper())
                    handler.post {
                        android.widget.Toast.makeText(this, "One-Handed Mode triggered", android.widget.Toast.LENGTH_SHORT).show()
                    }
                    // Attempting standard fallback if the OEM supports it via AccessibilityService
                    // true specific one-handed mode intents are heavily fragmented
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                        // In Android 12+, there's no public GLOBAL_ACTION_ONE_HANDED.
                        // We rely on standard gesture dispatch or root if really necessary.
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    /**
     * Triggers split-screen for the given package and mode.
     *
     * Strategy 1 (AOSP): Use GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN to pin the foreground app,
     *   then launch the second app adjacent to it.
     * Strategy 2 (Origin OS / Vivo / OEMs that block the toggle): Skip the toggle and
     *   launch the second app directly with split-screen windowing mode flags. The OEM's
     *   own window manager handles placing it in split.
     */
    private fun triggerSplitScreen(pkg: String, mode: Int) {
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        // Wait briefly so FloatingPanelService's overlay fully dismisses before requesting split-screen.
        handler.postDelayed({
            if (VivoUtils.isVivo() && AutomationManager.isShizukuAvailable()) {
                // Native Vivo policy enters split itself via Shizuku; the AOSP toggle would only create an empty split.
                SplitScreenHelper.launchApp(this, pkg, mode)
                return@postDelayed
            }
            val toggled = performGlobalAction(GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN)
            val delay = if (toggled) 650L else 300L
            handler.postDelayed({
                SplitScreenHelper.launchApp(this, pkg, mode)
            }, delay)
        }, 180L)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val packageName = event.packageName?.toString() ?: return
            if (packageName == lastPackageName) return
            lastPackageName = packageName

            val className = event.className?.toString() ?: ""
            
            // Store current foreground package for Context/Game mode
            panelPrefs.currentForegroundPackage = packageName
            
            // Get the current active keyboard package
            val defaultIme = android.provider.Settings.Secure.getString(
                contentResolver,
                android.provider.Settings.Secure.DEFAULT_INPUT_METHOD
            )
            val imePackage = defaultIme?.substringBefore("/") ?: ""
            
            val isSystemPkg = packageName == "android" || packageName == "com.android.systemui"
            
            if (packageName != "com.imi.smartedge.sidebar.panel" && packageName != imePackage) {
                if (panelPrefs.serviceEnabled) {
                    if (!isSystemPkg) {
                        try {
                            if (packageManager.getLaunchIntentForPackage(packageName) != null) {
                                panelPrefs.recordAppLaunch(packageName)
                            }
                        } catch (e: Exception) {}

                        val closeIntent = Intent(this, FloatingPanelService::class.java).apply {
                            action = FloatingPanelService.ACTION_CLOSE_PANEL
                        }
                        startService(closeIntent)
                    }

                    // Notify service to update home visibility and game mode state based on new foreground package
                    val refreshIntent = Intent(this, FloatingPanelService::class.java).apply {
                        action = FloatingPanelService.ACTION_REFRESH
                    }
                    startService(refreshIntent)
                }
            }
        }
        
        // Check for immersive mode on window content changes too, as bounds might change
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || 
            event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            checkImmersiveMode()
        }
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        if (instance == this) {
            instance = null
        }
        isRunning = false
        if (!hasActiveControlEngine(panelPrefs)) {
            panelPrefs.setServiceEnabled(false, commit = true)
            val stopIntent = Intent(this, FloatingPanelService::class.java).apply {
                action = FloatingPanelService.ACTION_STOP
            }
            try {
                startService(stopIntent)
            } catch (_: Exception) {
                stopService(Intent(this, FloatingPanelService::class.java))
            }
        }
        return super.onUnbind(intent)
    }
}
