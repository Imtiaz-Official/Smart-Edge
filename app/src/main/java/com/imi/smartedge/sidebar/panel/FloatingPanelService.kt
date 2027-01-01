package com.imi.smartedge.sidebar.panel

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.service.quicksettings.TileService
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class FloatingPanelService : Service() {

    private lateinit var windowManager: WindowManager
    private var edgeHandleView: EdgeHandleView? = null
    private var secondaryEdgeHandleView: EdgeHandleView? = null
    private var notchHandleView: NotchHandleView? = null
    private var sidePanelView: SidePanelView? = null
    private var pickerPanelView: AppPickerPanelView? = null
    private val gridStore by lazy { PanelGridStore(this) }
    private val widgetHost by lazy {
        object : android.appwidget.AppWidgetHost(this, PANEL_HOST_ID) {
            override fun onProvidersChanged() {
                super.onProvidersChanged()
                pruneMissingWidgets()
                if (isPanelOpen) sidePanelView?.refreshGrid()
            }
        }
    }
    private val gridListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == GRID_ITEMS && isPanelOpen) handler.post { if (isPanelOpen) sidePanelView?.refreshGrid() }
    }

    private fun pruneMissingWidgets() {
        val manager = android.appwidget.AppWidgetManager.getInstance(this)
        val items = gridStore.items()
        val missing = items.filter { item ->
            val id = item.widgetId ?: return@filter false
            manager.getAppWidgetInfo(id)?.provider?.flattenToString() != item.provider
        }
        if (missing.isEmpty()) return
        gridStore.save(items - missing.toSet())
        missing.forEach { widgetHost.deleteAppWidgetId(it.widgetId!!) }
    }

    private var isPanelOpenedFromRight: Boolean = true
    
    private var rootLayout: android.widget.FrameLayout? = null
    private var rootParams: WindowManager.LayoutParams? = null

    private val activeTorches = mutableSetOf<String>()
    private var isFlashlightOn = false
    private var lastManualToggleTime = 0L
    private var cameraManager: android.hardware.camera2.CameraManager? = null
    private val torchCallback = object : android.hardware.camera2.CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            super.onTorchModeChanged(cameraId, enabled)
            // Ignore system callbacks for a short period after a manual toggle
            if (System.currentTimeMillis() - lastManualToggleTime > 500) {
                if (enabled) activeTorches.add(cameraId) else activeTorches.remove(cameraId)
                isFlashlightOn = activeTorches.isNotEmpty()
                Log.d(TAG, "External torch change: $enabled for camera $cameraId. Master state: $isFlashlightOn")
            }
        }
    }
    
    private var dragOverlay: DragDropOverlayView? = null
    private var dragOverlayParams: WindowManager.LayoutParams? = null

    private val inputSession = PanelInputSession()
    private var isPanelOpen = false
    private var isPickerOpen = false
    private var isImmersiveMode = false
    private var currentFolderId: String? = null
    private lateinit var panelPrefs: PanelPreferences
    private var lastPickerToggleTime = 0L
    
    private val serviceScope = CoroutineScope(Dispatchers.Main + Job())
    private val handler = Handler(Looper.getMainLooper())

    private val packageReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action
            if (action == Intent.ACTION_PACKAGE_ADDED || 
                action == Intent.ACTION_PACKAGE_REMOVED || 
                action == Intent.ACTION_PACKAGE_REPLACED) {
                
                val packageName = intent.data?.schemeSpecificPart
                if (packageName != null) {
                    // Invalidate system icon cache for this app
                    AppRepository.clearSystemIconCache(packageName)
                    
                    // If it was removed, remove it from pinned apps too
                    if (action == Intent.ACTION_PACKAGE_REMOVED && !intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) {
                        panelPrefs.removeApp(packageName)
                    }

                    // Refresh lists if picker or panel is open
                    if (isPanelOpen) {
                        refreshApps()
                    }
                    if (isPickerOpen) {
                        pickerPanelView?.invalidateAppList()
                        pickerPanelView?.loadApps(forceRefresh = true)
                    }
                }
            }
        }
    }

    private val systemDialogsReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_CLOSE_SYSTEM_DIALOGS) {
                val reason = intent.getStringExtra("reason")
                if (reason == "homekey" || reason == "recentapps") {
                    closePanel()
                }
            }
        }
    }

    private val shizukuBinderDeadListener = rikka.shizuku.Shizuku.OnBinderDeadListener {
        handler.post { enforceEngineOrStop() }
    }

    companion object {
        const val TAG = "FloatingPanelService"
        /** How long the finger rests on "Back to panel" before the icon returns to the grid. */
        private const val BACK_TO_PANEL_DWELL_MS = 300L
        /** How long after a widget tap a new foreground app counts as opened by that widget. */
        private const val WIDGET_LAUNCH_WINDOW_MS = 2000L
        var isRunning = false
            private set
            
        const val CHANNEL_ID = "side_panel_channel"
        const val NOTIFICATION_ID = 1001
        const val ACTION_STOP = "com.imi.smartedge.sidebar.panel.STOP"
        const val ACTION_OPEN = "com.imi.smartedge.sidebar.panel.OPEN"
        const val ACTION_OPEN_HUB = "com.imi.smartedge.sidebar.panel.OPEN_HUB"
        const val ACTION_REFRESH = "com.imi.smartedge.sidebar.panel.REFRESH"
        const val EXTRA_WINDOW_EVENT_TIME = "window_event_time"
        const val ACTION_CLOSE_PANEL = "com.imi.smartedge.sidebar.panel.CLOSE_PANEL"
        const val ACTION_SHOW_TEMP = "com.imi.smartedge.sidebar.panel.SHOW_TEMP"
        const val ACTION_TOGGLE = "com.imi.smartedge.sidebar.panel.TOGGLE"
        const val ACTION_SCREENSHOT = "com.imi.smartedge.sidebar.panel.SCREENSHOT"
        const val ACTION_UPDATE_IMMERSIVE = "com.imi.smartedge.sidebar.panel.UPDATE_IMMERSIVE"
        const val ACTION_TOGGLE_FLASHLIGHT = "com.imi.smartedge.sidebar.panel.TOGGLE_FLASHLIGHT"
        const val ACTION_LAUNCH_CAMERA = "com.imi.smartedge.sidebar.panel.LAUNCH_CAMERA"
        const val ACTION_TOGGLE_ROTATION = "com.imi.smartedge.sidebar.panel.TOGGLE_ROTATION"
        const val ACTION_OPEN_FAV_APP = "com.imi.smartedge.sidebar.panel.OPEN_FAV_APP"
    }

    // The panel is drawn by this service, so it needs the app language like the activities do.
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase))
    }

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            TileService.requestListeningState(this, android.content.ComponentName(this, PanelTileService::class.java))
        }
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        panelPrefs = PanelPreferences(this)
        
        try {
            cameraManager = getSystemService(Context.CAMERA_SERVICE) as android.hardware.camera2.CameraManager
            cameraManager?.registerTorchCallback(torchCallback, handler)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to register torch callback", e)
        }

        // Mark default migration complete (only Screenshot Button is enabled by default)
        if (!panelPrefs.toolsFolderMigrated) {
            panelPrefs.toolsFolderMigrated = true
        }

        createNotificationChannel()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, buildNotification(), android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, buildNotification())
        }

        try {
            rikka.shizuku.Shizuku.addBinderDeadListener(shizukuBinderDeadListener)
        } catch (_: Exception) {}

        // Only stop if Overlay + Engine are missing; onStartCommand handles ACTION_TOGGLE enabling serviceEnabled.
        if (!canRunService()) {
            panelPrefs.setServiceEnabled(false, commit = true)
            stopSelf()
            return
        }

        panelPrefs.prefs.registerOnSharedPreferenceChangeListener(gridListener)
        initSidePanel()
        initPickerPanel()

        if (panelPrefs.serviceEnabled) {
            addEdgeHandle()
            addNotchHandle()
        }

        val filter = android.content.IntentFilter(Intent.ACTION_CLOSE_SYSTEM_DIALOGS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(systemDialogsReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(systemDialogsReceiver, filter)
        }

        val pkgFilter = android.content.IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        registerReceiver(packageReceiver, pkgFilter)

        serviceScope.launch {
            if (panelPrefs.getPanelApps().isEmpty()) {
                val topApps = AppRepository(this@FloatingPanelService).getTop5Apps()
                panelPrefs.setPanelApps(topApps)
                refreshApps()
            }
        }

        NotificationTrackingService.onNotificationsChanged = {
            if (isPanelOpen) {
                refreshApps()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action

        if (action == ACTION_STOP) {
            removeAllOverlayViews()
            stopSelf()
            return START_NOT_STICKY
        }

        if (action == ACTION_TOGGLE) {
            val newState = intent.getBooleanExtra("target_state", !panelPrefs.serviceEnabled)
            if (newState && !canRunService()) {
                panelPrefs.setServiceEnabled(false, commit = true)
                removeAllOverlayViews()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    TileService.requestListeningState(this, android.content.ComponentName(this, PanelTileService::class.java))
                }
                stopSelf()
                return START_NOT_STICKY
            }
            panelPrefs.setServiceEnabled(newState, commit = true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                TileService.requestListeningState(this, android.content.ComponentName(this, PanelTileService::class.java))
            }
            if (newState) {
                addEdgeHandle()
                addNotchHandle()
            } else {
                removeAllOverlayViews()
                stopSelf()
            }
            return if (panelPrefs.serviceEnabled) START_STICKY else START_NOT_STICKY
        }

        // Strict guard: never run or stay foreground without both enabled state and a live engine (Accessibility or active Shizuku/Root).
        if (!enforceEngineOrStop()) {
            return START_NOT_STICKY
        }

        if (intent == null || action == null) {
            addEdgeHandle()
            addNotchHandle()
        }

        when (action) {
            ACTION_OPEN -> {
                openPanel()
            }
            ACTION_OPEN_HUB -> {
                togglePicker(false)
            }
            PanelAccessibilityService.ACTION_TAKE_SCREENSHOT -> {
                handler.postDelayed({ triggerScreenshot() }, 200)
            }
            ACTION_REFRESH -> {
                serviceScope.launch {
                    if (!enforceEngineOrStop()) return@launch
                    if (panelPrefs.getPanelApps().isEmpty()) {
                        val topApps = AppRepository(this@FloatingPanelService).getTop5Apps()
                        panelPrefs.setPanelApps(topApps)
                    }
                    val isLandscape = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                    val shouldShowHandle = if (isLandscape && !panelPrefs.showInLandscape) false
                                          else if (panelPrefs.onlyOnHome && !isCurrentPackageLauncher()) false
                                          else true

                    if (!shouldShowHandle) {
                        edgeHandleView?.visibility = View.GONE
                        secondaryEdgeHandleView?.visibility = View.GONE
                        // Also remove it from WM to be sure it doesn't block touches
                        removeView(edgeHandleView)
                        edgeHandleView = null
                        removeView(secondaryEdgeHandleView)
                        secondaryEdgeHandleView = null
                        
                        // Also hide notch handle if onlyOnHome is active and not on home
                        notchHandleView?.visibility = View.GONE
                    } else {
                        addEdgeHandle(forceRecreate = false)
                        addNotchHandle()
                        edgeHandleView?.visibility = if (isPanelOpen) View.GONE else View.VISIBLE
                        secondaryEdgeHandleView?.visibility = if (isPanelOpen) View.GONE else View.VISIBLE
                        notchHandleView?.visibility = if (isPanelOpen) View.GONE else View.VISIBLE
                    }

                    // Update game mode state
                    val currentPkg = panelPrefs.currentForegroundPackage
                    val isGame = panelPrefs.getGameApps().contains(currentPkg)
                    edgeHandleView?.isGameActive = isGame
                    secondaryEdgeHandleView?.isGameActive = isGame
                    
                    sidePanelView?.updateStyles()
                    sidePanelView?.refreshIcons()
                    
                    // Update side/picker gravity in case it changed
                    val isRightSide = panelPrefs.panelSide == PanelPreferences.SIDE_RIGHT
                    sidePanelView?.let { panel ->
                        val lp = panel.layoutParams as? android.widget.FrameLayout.LayoutParams
                        if (lp != null) {
                            lp.gravity = if (isRightSide) Gravity.END or Gravity.CENTER_VERTICAL
                                         else Gravity.START or Gravity.CENTER_VERTICAL
                            panel.layoutParams = lp
                        }
                    }
                    if (isPickerOpen) pickerPanelView?.let { positionPicker(it, isPanelOpenedFromRight) }

                    pickerPanelView?.applyTheme()
                    pickerPanelView?.clearIcons()
                    pickerPanelView?.updateColumns()
                    updateBlur(isPanelOpen)
                    
                    if (!isPanelOpen) {
                        isPickerOpen = false
                        pickerPanelView?.visibility = View.GONE
                        sidePanelView?.setPickerOpen(false)
                        sidePanelView?.animatePickerToggle(false)
                    } else if (isPickerOpen) {
                        pickerPanelView?.loadApps() 
                    }
                    sidePanelView?.updateStyles()
                    refreshApps()
                }
            }
            ACTION_CLOSE_PANEL -> {
                val time = intent.getLongExtra(EXTRA_WINDOW_EVENT_TIME, 0L)
                if (isPanelOpen && inputSession.canDismissForWindow(time)) {
                    Log.d(TAG, "Closing panel on foreground app change")
                    // Android doesn't tell a panel in advance that a widget tap opens an app, so
                    // after a widget tap the panel goes at once instead of sliding out after the app.
                    val fromWidget = android.os.SystemClock.uptimeMillis() - lastWidgetTap < WIDGET_LAUNCH_WINDOW_MS
                    closePanel(immediate = fromWidget)
                }
            }
            ACTION_SCREENSHOT -> {
                handler.postDelayed({ triggerScreenshot() }, 200)
            }
            ACTION_UPDATE_IMMERSIVE -> {
                isImmersiveMode = intent?.getBooleanExtra("is_immersive", false) ?: false
                edgeHandleView?.isImmersiveMode = isImmersiveMode
                secondaryEdgeHandleView?.isImmersiveMode = isImmersiveMode
            }
            ACTION_SHOW_TEMP -> {
                addEdgeHandle(forceRecreate = false)
                addNotchHandle()
                edgeHandleView?.showTemporarily()
                secondaryEdgeHandleView?.showTemporarily()
            }
            ACTION_TOGGLE_FLASHLIGHT -> toggleFlashlight()
            ACTION_LAUNCH_CAMERA -> launchCamera()
            ACTION_TOGGLE_ROTATION -> toggleAutoRotation()
            ACTION_OPEN_FAV_APP -> openFavoriteApp()
        }
        return if (panelPrefs.serviceEnabled) START_STICKY else START_NOT_STICKY
    }

    fun triggerScreenshot() {
        closePanel()
        Handler(Looper.getMainLooper()).postDelayed({
            val intent = Intent(this, PanelAccessibilityService::class.java).apply {
                action = PanelAccessibilityService.ACTION_TAKE_SCREENSHOT
            }
            startService(intent)
        }, 300)
    }

    private fun toggleFlashlight() {
        try {
            val manager = cameraManager ?: getSystemService(Context.CAMERA_SERVICE) as android.hardware.camera2.CameraManager
            
            val cameraId = manager.cameraIdList.firstOrNull { id ->
                val chars = manager.getCameraCharacteristics(id)
                chars.get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
            
            if (cameraId == null) {
                Log.e(TAG, "No flashlight-capable camera found!")
                return
            }

            // Redundant check: if our master boolean says ON, or if we have ANY active torch IDs
            val currentState = isFlashlightOn || activeTorches.isNotEmpty()
            val newState = !currentState
            
            Log.d(TAG, "toggleFlashlight: Toggling to $newState (current state: $currentState, activeTorches: $activeTorches)")
            
            lastManualToggleTime = System.currentTimeMillis()
            isFlashlightOn = newState
            if (newState) activeTorches.add(cameraId) else activeTorches.clear()
            
            manager.setTorchMode(cameraId, newState)
            showIndicator(if (newState) getString(R.string.indicator_flashlight_on) else getString(R.string.indicator_flashlight_off))
            
        } catch (e: Exception) {
            Log.e(TAG, "Failed to toggle flashlight", e)
        }
    }

    private fun launchCamera() {
        try {
            val intent = Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
            closePanel(immediate = true)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch camera", e)
        }
    }

    private fun toggleAutoRotation() {
        try {
            if (!android.provider.Settings.System.canWrite(this)) {
                showIndicator("Requires Write Settings Permission")
                val intent = Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                    data = android.net.Uri.parse("package:$packageName")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(intent)
                return
            }
            
            val current = android.provider.Settings.System.getInt(contentResolver, android.provider.Settings.System.ACCELEROMETER_ROTATION, 0)
            val newState = if (current == 1) 0 else 1
            android.provider.Settings.System.putInt(contentResolver, android.provider.Settings.System.ACCELEROMETER_ROTATION, newState)
            showIndicator(if (newState == 1) getString(R.string.indicator_rotation_on) else getString(R.string.indicator_rotation_off))
        } catch (e: Exception) {
            Log.e(TAG, "Failed to toggle rotation", e)
        }
    }

    private fun openFavoriteApp() {
        val pkg = panelPrefs.favoriteAppPackage
        if (pkg.isEmpty()) {
            showIndicator("Favorite app not set")
            return
        }
        try {
            val intent = packageManager.getLaunchIntentForPackage(pkg)
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(intent)
                closePanel(immediate = true)
            } else {
                showIndicator("App not found")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open favorite app", e)
        }
    }

    override fun onDestroy() {
        panelPrefs.prefs.unregisterOnSharedPreferenceChangeListener(gridListener)
        widgetHost.stopListening()
        super.onDestroy()
        isRunning = false
        try {
            rikka.shizuku.Shizuku.removeBinderDeadListener(shizukuBinderDeadListener)
        } catch (_: Exception) {}
        try {
            cameraManager?.unregisterTorchCallback(torchCallback)
        } catch (e: Exception) {}
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            TileService.requestListeningState(this, android.content.ComponentName(this, PanelTileService::class.java))
        }
        NotificationTrackingService.onNotificationsChanged = null
        serviceScope.cancel()
        try {
            unregisterReceiver(systemDialogsReceiver)
            unregisterReceiver(packageReceiver)
        } catch (e: Exception) {}
        removeAllOverlayViews()
    }

    private fun canRunService(): Boolean = canRunFloatingService(panelPrefs)

    private fun removeAllOverlayViews() {
        cancelAutoCloseTimer()
        isPanelOpen = false
        isPickerOpen = false
        removeView(edgeHandleView)
        edgeHandleView = null
        removeView(secondaryEdgeHandleView)
        secondaryEdgeHandleView = null
        removeView(notchHandleView)
        notchHandleView = null
        removeView(rootLayout)
        removeIndicator()
    }

    private fun enforceEngineOrStop(): Boolean {
        if (panelPrefs.serviceEnabled && canRunService()) return true
        if (!canRunService()) {
            panelPrefs.setServiceEnabled(false, commit = true)
        }
        removeAllOverlayViews()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            TileService.requestListeningState(this, android.content.ComponentName(this, PanelTileService::class.java))
        }
        stopSelf()
        return false
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private var lastOrientation: Int = android.content.res.Configuration.ORIENTATION_UNDEFINED

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        
        val orientationChanged = lastOrientation != android.content.res.Configuration.ORIENTATION_UNDEFINED && 
                                 newConfig.orientation != lastOrientation
        lastOrientation = newConfig.orientation

        // Only close panel on actual orientation change (not on keyboard / IME appearance)
        if (orientationChanged && isPanelOpen) {
            closePanel(immediate = true)
        }

        if (enforceEngineOrStop()) {
            val isLandscape = newConfig.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
            if (isLandscape && !panelPrefs.showInLandscape) {
                edgeHandleView?.visibility = View.GONE
                secondaryEdgeHandleView?.visibility = View.GONE
            } else {
                // Re-add the handle to guarantee WindowManager bounds are perfectly mapped to the new orientation
                addEdgeHandle()
                edgeHandleView?.visibility = View.VISIBLE
                secondaryEdgeHandleView?.visibility = View.VISIBLE
            }
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_BACKGROUND || level >= TRIM_MEMORY_RUNNING_CRITICAL) {
            AppRepository.clearSystemIconCache()
            try {
                com.bumptech.glide.Glide.get(this).clearMemory()
            } catch (e: Exception) {}
        }
    }

    private fun removeView(view: View?) {
        if (view == null) return
        try {
            // More aggressive removal to ensure no 'permanent' ghosts remain
            if (view.isAttachedToWindow) {
                windowManager.removeViewImmediate(view)
            } else {
                // Try removing anyway to catch any edge cases
                windowManager.removeView(view)
            }
        } catch (e: Exception) {
            // View was likely already removed or never attached
        }
    }

    private fun isCurrentPackageLauncher(): Boolean {
        val currentPkg = panelPrefs.currentForegroundPackage
        if (currentPkg.isEmpty() || currentPkg == packageName) return true // Assume home if unknown or if in our own app

        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
        }
        val resolveInfo = packageManager.resolveActivity(intent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
        val homePkg = resolveInfo?.activityInfo?.packageName
        
        // Also check all installed launchers as some devices have multiple or third-party ones
        val allLaunchers = packageManager.queryIntentActivities(intent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
            .map { it.activityInfo.packageName }
        
        return currentPkg == homePkg || allLaunchers.contains(currentPkg) || currentPkg == "com.android.systemui"
    }

    private fun addNotchHandle() {
        Log.d(TAG, "addNotchHandle called. Enabled: ${panelPrefs.notchGesturesEnabled}")
        if (!panelPrefs.notchGesturesEnabled || !canRunService()) {
            removeView(notchHandleView)
            notchHandleView = null
            return
        }

        if (notchHandleView != null) {
            Log.d(TAG, "Notch handle already exists")
            return
        }

        notchHandleView = NotchHandleView(this)

        val params = WindowManager.LayoutParams(
            dpToPx(120), // Increased width for easier debugging
            dpToPx(60),  // Increased height for easier debugging
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        try {
            Log.d(TAG, "Adding notch handle to WindowManager")
            windowManager.addView(notchHandleView, params)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to add notch handle", e)
        }
    }

    private fun hasAnyActiveTriggers(): Boolean {
        val hasGestures = panelPrefs.gesturesEnabled
        val hasSeek = panelPrefs.slideBrightnessEnabled || panelPrefs.slideVolumeEnabled
        val hasTap = panelPrefs.tapAction != PanelPreferences.ACTION_NONE ||
                     panelPrefs.doubleTapAction != PanelPreferences.ACTION_NONE ||
                     panelPrefs.tripleTapAction != PanelPreferences.ACTION_NONE
        val hasLongPress = panelPrefs.longPressAction != PanelPreferences.ACTION_NONE
        return hasGestures || hasSeek || hasTap || hasLongPress
    }

    private fun createOrUpdateHandle(existing: EdgeHandleView?, isRight: Boolean): EdgeHandleView {
        val isPillVisible = panelPrefs.showPill
        val density = resources.displayMetrics.density
        val screenH = resources.displayMetrics.heightPixels
        val safeMargin = (10 * density).toInt()
        val h = if (isPillVisible) (panelPrefs.handleHeight * density).toInt()
                else (screenH * 0.60f).toInt()
        val maxOffset = ((screenH / 2) - (h / 2) - safeMargin).coerceAtLeast(0)
        val isLandscape = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val yFraction = if (isLandscape) panelPrefs.handleYFractionLandscape else panelPrefs.handleYFraction
        val requestedOffset = if (panelPrefs.handleVerticalOffset != PanelPreferences.DEFAULT_HANDLE_OFFSET) {
            // If user has a fraction saved or default
            val computedFromFraction = ((yFraction - 0.5f) * screenH).toInt()
            if (Math.abs(computedFromFraction) > 0 || yFraction != 0.5f) computedFromFraction
            else (panelPrefs.handleVerticalOffset * density).toInt()
        } else {
            ((yFraction - 0.5f) * screenH).toInt()
        }
        val handleWidth = (panelPrefs.handleWidth * density).toInt()
        val newGravity = if (isRight) Gravity.END or Gravity.CENTER_VERTICAL
                         else Gravity.START or Gravity.CENTER_VERTICAL

        val hasTriggers = hasAnyActiveTriggers()
        val baseFlags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
        val handleFlags = if (!hasTriggers) {
            baseFlags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        } else {
            baseFlags
        }

        if (existing != null && existing.isAttachedToWindow) {
            val params = existing.layoutParams as? WindowManager.LayoutParams
            if (params != null) {
                params.gravity = newGravity
                params.width = handleWidth
                params.height = h
                params.y = requestedOffset.coerceIn(-maxOffset, maxOffset)
                params.flags = handleFlags
                try {
                    windowManager.updateViewLayout(existing, params)
                } catch (e: Exception) {}
            }
            existing.updateState(isRight, isPillVisible, this.isImmersiveMode, panelPrefs.panelOpacity)
            return existing
        }

        removeView(existing)
        val newView = EdgeHandleView(this).apply {
            onTrigger = {
                refreshApps {
                    // A non-focusable handle may report hidden IME insets even with the keyboard open.
                    openPanel(fromRight = isRight, fromHandle = true)
                }
            }
            onAdjustBrightness = { delta -> adjustBrightness(delta) }
            onAdjustVolume = { delta -> adjustVolume(delta) }
            onSideChanged = {
                sidePanelView?.updateSideLayout()
            }
            isRightSide = isRight
            showPill = isPillVisible
            isImmersiveMode = this@FloatingPanelService.isImmersiveMode
            alpha = panelPrefs.panelOpacity / 100f
        }

        val params = WindowManager.LayoutParams(
            handleWidth,
            h,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            handleFlags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = newGravity
            y = requestedOffset.coerceIn(-maxOffset, maxOffset)
        }

        try {
            windowManager.addView(newView, params)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to add edge handle", e)
        }
        return newView
    }

    private fun addEdgeHandle(forceRecreate: Boolean = false) {
        val shouldShowHandle = panelPrefs.showPill || hasAnyActiveTriggers()

        // --- MANDATORY ENGINE CHECK ---
        val hasActiveEngine = isAccessibilityServiceEnabled() || (panelPrefs.useAutomationForGestures && AutomationManager.isAutomationPossible())

        if (!shouldShowHandle || (panelPrefs.onlyOnHome && !isCurrentPackageLauncher()) || !hasActiveEngine) {
            removeView(edgeHandleView)
            edgeHandleView = null
            removeView(secondaryEdgeHandleView)
            secondaryEdgeHandleView = null
            return
        }

        val side = panelPrefs.panelSide
        val needRight = side == PanelPreferences.SIDE_RIGHT || side == PanelPreferences.SIDE_BOTH
        val needLeft = side == PanelPreferences.SIDE_LEFT || side == PanelPreferences.SIDE_BOTH

        if (forceRecreate) {
            removeView(edgeHandleView)
            edgeHandleView = null
            removeView(secondaryEdgeHandleView)
            secondaryEdgeHandleView = null
        }

        if (needRight) {
            edgeHandleView = createOrUpdateHandle(edgeHandleView, isRight = true)
        } else {
            removeView(edgeHandleView)
            edgeHandleView = null
        }

        if (needLeft) {
            secondaryEdgeHandleView = createOrUpdateHandle(secondaryEdgeHandleView, isRight = false)
        } else {
            removeView(secondaryEdgeHandleView)
            secondaryEdgeHandleView = null
        }
    }

    private fun initSidePanel() {
        val themedContext = android.view.ContextThemeWrapper(this, R.style.Theme_SidePanel_M3)
        sidePanelView = SidePanelView(themedContext).apply {
            widgetHost = this@FloatingPanelService.widgetHost
            splitHost = this@FloatingPanelService.splitHost
            onClose = { closePanel() }
            onAppsChanged = {
                refreshApps()
                if (isPickerOpen) {
                    pickerPanelView?.loadApps()
                }
            }
            onAddClick = { isEdit -> togglePicker(isEdit) }
            onWidgetTap = { lastWidgetTap = android.os.SystemClock.uptimeMillis() }
            onAppInfo = { pkg ->
                closePanel()
                try {
                    startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                        .setData(android.net.Uri.fromParts("package", pkg, null))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (e: Exception) { Log.w(TAG, "Cannot open app info", e) }
            }
            onWidgetSettings = { id ->
                closePanel(immediate = true)
                WidgetBindActivity.reconfigure(this@FloatingPanelService, id)
            }
            onScreenshot = { 
                closePanel()
                Handler(Looper.getMainLooper()).postDelayed({
                    triggerScreenshot()
                }, 300)
            }
            onFolderOpen = { folderId ->
                currentFolderId = folderId
                refreshApps()
            }
            onBackNavigation = {
                currentFolderId = null // Simple logic for now: only 1-level folders
                refreshApps()
            }
            onToolClick = { toolId ->
                when (toolId) {
                    "smartedge.tool.screenshot" -> triggerScreenshot()
                    "smartedge.tool.volume_up" -> adjustVolume(android.media.AudioManager.ADJUST_RAISE)
                    "smartedge.tool.volume_down" -> adjustVolume(android.media.AudioManager.ADJUST_LOWER)
                    "smartedge.tool.brightness_up" -> adjustBrightness(15)
                    "smartedge.tool.brightness_down" -> adjustBrightness(-15)
                }
            }
            visibility = View.GONE 
        }
        refreshApps()
    }

    private fun initPickerPanel() {
        val themedContext = android.view.ContextThemeWrapper(this, R.style.Theme_SidePanel_M3)
        pickerPanelView = AppPickerPanelView(themedContext).apply {
            onClose = { closePicker() }
            onAppLaunched = { closePanel() }
            onAddWidget = { info ->
                val fromRight = isPanelOpenedFromRight
                val receiver = object : android.os.ResultReceiver(this@FloatingPanelService.handler) {
                    override fun onReceiveResult(resultCode: Int, data: android.os.Bundle?) {
                        serviceScope.launch {
                            if (!isPanelOpen) openPanel(fromRight)
                            if (!isPanelOpen) return@launch
                            if (resultCode == android.appwidget.AppWidgetManager.INVALID_APPWIDGET_ID) {
                                openPicker(enableEditMode = true)
                                pickerPanelView?.showWidgetTab(true)
                            } else {
                                // The new widget shows on the full panel with its resize frame.
                                closePicker(animate = isPickerOpen) {
                                    sidePanelView?.refreshGrid()
                                    sidePanelView?.editWith("widget:$resultCode")
                                    sidePanelView?.revealWidget(resultCode)
                                }
                            }
                        }
                    }
                }
                if (WidgetBindActivity.add(this@FloatingPanelService, widgetHost, info, receiver)) {
                    closePanel(immediate = true)
                }
            }
            onToggleApp = { app, isSelected ->
                if (isSelected) {
                    panelPrefs.addApp(app.identifier)
                    // All Apps stays open for more picks; the app shows in the panel's column at once.
                    lastAddedApp = app.identifier
                    refreshApps()
                } else {
                    panelPrefs.removeApp(app.identifier)
                    refreshApps()
                }
            }
            visibility = View.GONE 
        }
    }

    private val dragOrigin = IntArray(2)
    private var lastAddedApp: String? = null
    private var lastWidgetTap = 0L
    private val pickerRect = android.graphics.Rect()

    private fun initRootLayout() {
        if (rootLayout != null) return

        rootLayout = object : android.widget.FrameLayout(this) {
            private var outsideGesture = false
            private val pickerLocation = IntArray(2)

            private fun onPicker(ev: android.view.MotionEvent): Boolean {
                val picker = pickerPanelView ?: return false
                if (picker.visibility != View.VISIBLE) return false
                picker.getLocationOnScreen(pickerLocation)
                val x = ev.rawX - pickerLocation[0]
                val y = ev.rawY - pickerLocation[1]
                return x >= 0 && y >= 0 && x < picker.width && y < picker.height
            }

            /**
             * One touch outside the panels always has one effect, wherever it lands: it closes
             * All Apps when that is open, or closes a widget's resize frame. The pinned panel's
             * view spans the screen's height, so before this some spots above or below it took
             * the touch and nothing happened.
             */
            override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
                if (ev.actionMasked == android.view.MotionEvent.ACTION_DOWN) {
                    outsideGesture = false
                    val outside = !onPicker(ev) && sidePanelView?.containsPanelAt(ev.rawX, ev.rawY) != true
                    if (outside && isPickerOpen) {
                        outsideGesture = true
                    } else if (sidePanelView?.isGridEditing == true &&
                        sidePanelView?.containsGridAt(ev.rawX, ev.rawY) != true
                    ) {
                        // Outside the grid (beside the panel, on the tools or the arrow) a touch
                        // only closes the resize frame; inside it the grid decides.
                        outsideGesture = true
                        sidePanelView?.setGridEditing(false)
                    }
                }
                if (!outsideGesture) return super.dispatchTouchEvent(ev)
                resetAutoCloseTimer()
                when (ev.actionMasked) {
                    android.view.MotionEvent.ACTION_UP -> {
                        outsideGesture = false
                        if (isPickerOpen) {
                            val view = findFocus()
                            if (view is android.widget.EditText) {
                                view.clearFocus()
                                getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                                    ?.hideSoftInputFromWindow(view.windowToken, 0)
                            }
                            closePicker()
                        }
                    }
                    android.view.MotionEvent.ACTION_CANCEL -> outsideGesture = false
                }
                return true
            }

            override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
                super.onWindowFocusChanged(hasWindowFocus)
                if (hasWindowFocus && isPanelOpen && !isPickerOpen) {
                    requestFocus()
                    post {
                        if (isPanelOpen && !isPickerOpen && hasWindowFocus()) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                windowInsetsController?.hide(android.view.WindowInsets.Type.ime())
                            } else {
                                getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                                    ?.hideSoftInputFromWindow(windowToken, 0)
                            }
                        }
                    }
                }
            }

            /**
             * A hidden keyboard stays connected to the search field and gets Back before the
             * panel, using up one press per typed character. Once it is hidden, take Back first.
             */
            override fun dispatchKeyEventPreIme(event: android.view.KeyEvent): Boolean {
                if (event.keyCode == android.view.KeyEvent.KEYCODE_BACK && isPickerOpen &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                    rootWindowInsets?.isVisible(android.view.WindowInsets.Type.ime()) == false
                ) return dispatchKeyEvent(event)
                return super.dispatchKeyEventPreIme(event)
            }

            override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
                if (event.keyCode == android.view.KeyEvent.KEYCODE_BACK) {
                    if (event.action != android.view.KeyEvent.ACTION_UP ||
                        !inputSession.acceptsBack(event.downTime, event.isCanceled)) return true
                    if (isPickerOpen) {
                        // A shown keyboard takes Back itself, so a Back that reaches us means the
                        // search field only had focus: drop it and close All Apps in one step.
                        val view = findFocus()
                        if (view is android.widget.EditText && view.hasFocus()) {
                            view.clearFocus()
                            this.requestFocus()
                            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
                            imm.hideSoftInputFromWindow(view.windowToken, 0)
                        }
                        closePicker()
                        return true
                    } else {
                        if (sidePanelView?.isGridEditing == true) sidePanelView?.setGridEditing(false)
                        else closePanel()
                        return true
                    }
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            isFocusable = true
            isFocusableInTouchMode = true

            // This captures the actual click outside the panel/picker
            setOnClickListener {
                val view = findFocus()
                if (view is android.widget.EditText) {
                    view.clearFocus()
                    val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
                    imm.hideSoftInputFromWindow(view.windowToken, 0)
                }

                when {
                    isPickerOpen -> closePicker()
                    sidePanelView?.isGridEditing == true -> sidePanelView?.setGridEditing(false)
                    else -> closePanel()
                }
            }

            // This ensures we can detect if the touch was inside or outside our children
            setOnTouchListener { _, event ->
                resetAutoCloseTimer()
                if (event.action == android.view.MotionEvent.ACTION_DOWN) {
                    val x = event.x.toInt()
                    val y = event.y.toInt()

                    // Only the visible panel counts: the panel's view spans the screen's height, so
                    // a tap above or below the panel would otherwise do nothing at all.
                    val insideSide = sidePanelView?.containsPanelAt(event.rawX, event.rawY) ?: false

                    val insidePicker = if (isPickerOpen) {
                        pickerPanelView?.let { v ->
                            v.getHitRect(pickerRect)
                            pickerRect.contains(x, y)
                        } ?: false
                    } else false

                    if (insideSide || insidePicker) {
                        // Let the touch pass through to the panel/picker
                        return@setOnTouchListener false
                    }
                }
                // Return false to allow setOnClickListener to handle the tap
                false
            }

            setOnDragListener { v, event ->
                when (event.action) {
                    android.view.DragEvent.ACTION_DRAG_STARTED -> {
                        v.getLocationOnScreen(dragOrigin)
                        showDragOverlay(true)
                        true
                    }
                    android.view.DragEvent.ACTION_DRAG_LOCATION -> {
                        dragOverlay?.updateForDrag(
                            event.x + dragOrigin[0],
                            event.y + dragOrigin[1],
                            panelPrefs.hapticEnabled
                        )
                        true
                    }
                    android.view.DragEvent.ACTION_DROP -> {
                        val zone = dragOverlay?.zoneAt(event.x + dragOrigin[0], event.y + dragOrigin[1])
                        showDragOverlay(false) // Hide immediately on drop
                        val packageName = event.localState as? String
                        val mode = if (zone != null) {
                            splitModeFor(zone)
                        } else {
                            when {
                                event.y < v.height * 0.30 -> SplitScreenHelper.MODE_TOP
                                event.y > v.height * 0.70 -> SplitScreenHelper.MODE_BOTTOM
                                else -> SplitScreenHelper.MODE_FREEFORM
                            }
                        }
                        // Dropping on the cancel target ends the drag without launching anything.
                        if (packageName == null || mode == null) return@setOnDragListener false
                        launchDropped(packageName, mode)
                        true
                    }
                    android.view.DragEvent.ACTION_DRAG_ENDED -> {
                        showDragOverlay(false) // Safety cleanup
                        // Close the panel via the Service handler after drag completes so View.getHandler() isn't null.
                        if (event.result) {
                            this@FloatingPanelService.handler.postDelayed({
                                closePanel(immediate = true)
                            }, 80L)
                        }
                        true
                    }
                    else -> false
                }
            }
        }
        rootParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS or
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        )
        
        rootParams?.title = "SmartEdgePanel"
        rootParams?.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
        rootLayout?.addView(sidePanelView)
        rootLayout?.addView(pickerPanelView)
    }

    private fun openPanel(
        fromRight: Boolean = panelPrefs.panelSide != PanelPreferences.SIDE_LEFT,
        fromHandle: Boolean = false
    ) {
        if (isPanelOpen || !enforceEngineOrStop()) return
        inputSession.open(android.os.SystemClock.uptimeMillis(), fromHandle)
        Log.d(TAG, "Opening panel, from edge handle: $fromHandle")
        isPanelOpen = true
        widgetHost.startListening()
        pruneMissingWidgets()
        isPanelOpenedFromRight = fromRight
        resetAutoCloseTimer()
        refreshApps() // Load apps in background while panel opens
        initRootLayout()
        rootParams?.let { params ->
            params.flags = params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            applyBlurToParams(params, true)
        }
        if (rootLayout?.parent == null) {
            windowManager.addView(rootLayout, rootParams)
        } else {
            rootParams?.let { params ->
                try { windowManager.updateViewLayout(rootLayout, params) } catch (e: Exception) {}
            }
        }
        sidePanelView?.openedFromRight = fromRight
        sidePanelView?.updateStyles() // Evaluate Game Mode columns & update layout
        sidePanelView?.let { panel ->
            val lp = panel.layoutParams as android.widget.FrameLayout.LayoutParams
            lp.width = android.widget.FrameLayout.LayoutParams.WRAP_CONTENT
            lp.height = android.widget.FrameLayout.LayoutParams.MATCH_PARENT
            lp.gravity = if (fromRight) Gravity.END or Gravity.CENTER_VERTICAL
                         else Gravity.START or Gravity.CENTER_VERTICAL
            panel.layoutParams = lp
            panel.alpha = 0f
            panel.translationX = if (fromRight) 1000f else -1000f
            panel.visibility = View.VISIBLE
            panel.post {
                val panelWidth = panel.width.toFloat()
                val fallbackWidth = if (panelWidth > 0f) panelWidth else 600f
                val startX = if (fromRight) fallbackWidth else -fallbackWidth
                val stiffness = panelPrefs.animSpeed.toFloat()
                SpringAnimator.animateOpen(panel, startX, stiffness = stiffness)
            }
        }
        edgeHandleView?.visibility = View.GONE
        secondaryEdgeHandleView?.visibility = View.GONE
    }

    private fun applyBlurToParams(params: WindowManager.LayoutParams, enabled: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val shouldBlur = enabled && panelPrefs.blurEnabled
        val blurRadius = panelPrefs.blurAmount
        if (shouldBlur) {
            params.flags = params.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
            params.blurBehindRadius = blurRadius
        } else {
            params.flags = params.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND.inv()
            params.blurBehindRadius = 0
        }
    }

    private val autoCloseHandler = Handler(Looper.getMainLooper())
    private val autoCloseRunnable = Runnable {
        if (!isPanelOpen) return@Runnable
        // Never close under the user's hands: while editing or dragging, wait for another round.
        val busy = sidePanelView?.isGridEditing == true ||
            pickerPanelView?.isEditMode == true ||
            dragOverlay?.visibility == View.VISIBLE
        if (busy) resetAutoCloseTimer() else closePanel()
    }

    private fun resetAutoCloseTimer() {
        autoCloseHandler.removeCallbacks(autoCloseRunnable)
        val timeout = panelPrefs.autoCloseTimeout
        if (timeout > 0 && isPanelOpen) {
            autoCloseHandler.postDelayed(autoCloseRunnable, timeout * 1000L)
        }
    }

    private fun cancelAutoCloseTimer() {
        autoCloseHandler.removeCallbacks(autoCloseRunnable)
    }

    private fun updateBlur(enabled: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        rootParams?.let { params ->
            applyBlurToParams(params, enabled)
            if (rootLayout?.parent != null) {
                try {
                    windowManager.updateViewLayout(rootLayout, params)
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to update blur layout", e)
                }
            }
        }
    }

    fun closePanel(immediate: Boolean = false) {
        cancelAutoCloseTimer()
        // Safety: Don't close if user is still interacting with the trigger handle
        if (edgeHandleView?.isTouchDown == true || secondaryEdgeHandleView?.isTouchDown == true) return

        val wasOpen = isPanelOpen
        isPanelOpen = false
        sidePanelView?.setGridEditing(false)
        if (wasOpen) widgetHost.stopListening()
        
        if (immediate) {
            if (isPickerOpen) closePicker(animate = false)
            sidePanelView?.visibility = View.GONE
            updateBlur(false)
            if (rootLayout?.parent != null) {
                try { windowManager.removeViewImmediate(rootLayout) } catch (e: Exception) {}
            }
            edgeHandleView?.visibility = View.VISIBLE
            secondaryEdgeHandleView?.visibility = View.VISIBLE
            sidePanelView?.animatePickerToggle(false)
            sidePanelView?.collapseTools()
            
            if (!panelPrefs.serviceEnabled) {
                stopSelf()
            }
            return
        }

        if (!wasOpen) {
            // Safety: if panel is already marked closed but rootLayout is somehow still attached, kill it
            if (rootLayout?.parent != null) {
                try { windowManager.removeView(rootLayout) } catch (e: Exception) {}
            }
            edgeHandleView?.visibility = View.VISIBLE
            secondaryEdgeHandleView?.visibility = View.VISIBLE
            return
        }

        if (isPickerOpen) closePicker()
        sidePanelView?.let { panel ->
            // Pass touches through immediately before collapse animation starts
            rootParams?.let { params ->
                params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                if (rootLayout?.parent != null) {
                    try { windowManager.updateViewLayout(rootLayout, params) } catch (e: Exception) {}
                }
            }

            val isRight = isPanelOpenedFromRight
            val panelWidth = panel.width.toFloat()
            val fallbackWidth = if (panelWidth > 0f) panelWidth else 600f
            val targetX = if (isRight) fallbackWidth else -fallbackWidth
            val stiffness = panelPrefs.animSpeed.toFloat()
            SpringAnimator.animateClose(panel, targetX, stiffness = stiffness) {
                if (isPanelOpen) return@animateClose
                panel.visibility = View.GONE
                updateBlur(false)
                if (rootLayout?.parent != null) {
                    try { windowManager.removeView(rootLayout) } catch (e: Exception) {}
                }
                edgeHandleView?.visibility = View.VISIBLE
                secondaryEdgeHandleView?.visibility = View.VISIBLE
                panel.animatePickerToggle(false)
                panel.collapseTools() 
                if (!panelPrefs.rememberScroll) {
                    panel.scrollToTop()
                } 
                
                // If service is NOT enabled in prefs, stop it now (Test mode over)
                if (!panelPrefs.serviceEnabled) {
                    stopSelf()
                }
            }
        }
    }

    private fun togglePicker(enableEditMode: Boolean = true) {
        if (!enforceEngineOrStop()) return
        // Only a second event from the same tap is ignored; every real tap turns All Apps
        // around, also while it is still sliding in or out.
        val currentTime = System.currentTimeMillis()
        if (currentTime - lastPickerToggleTime < 100) return
        lastPickerToggleTime = currentTime
        if (isPickerOpen) {
            val currentModeIsEdit = pickerPanelView?.isEditMode ?: false
            if (enableEditMode && !currentModeIsEdit) {
                pickerPanelView?.setEditMode(true)
            } else {
                closePicker()
            }
        } else {
            openPicker(enableEditMode = enableEditMode)
        }
    }

    private fun openPicker(enableEditMode: Boolean = false) {
        if (isPickerOpen) return
        isPickerOpen = true
        // As in upstream: the pinned panel stays, shrunk to one column with the edit tile last.
        sidePanelView?.setPickerOpen(true)
        sidePanelView?.animatePickerToggle(true)
        pickerPanelView?.let { picker ->
            picker.setEditMode(enableEditMode)
            picker.resetSearch()
            picker.loadApps()
            picker.setOnClickListener { }
            val isRight = isPanelOpenedFromRight
            positionPicker(picker, isRight)
            if (picker.visibility != View.VISIBLE) picker.alpha = 0f
            picker.visibility = View.VISIBLE
            picker.handleKeyboard()
            picker.post {
                val pickerWidth = picker.width.toFloat()
                if (!isPickerOpen || pickerWidth <= 0) return@post // Closed again, or not laid out yet
                val startX = if (isRight) -pickerWidth else pickerWidth
                val stiffness = panelPrefs.animSpeed.toFloat()
                val useSlide = panelPrefs.pickerAnimType == PanelPreferences.ANIM_TYPE_SLIDE
                SpringAnimator.animateOpen(picker, startX, isPicker = true, stiffness = stiffness, slide = useSlide)
            }
        }
    }

    /** Upstream placement: All Apps beside the one-column panel, using the gap and max height settings. */
    private fun positionPicker(picker: AppPickerPanelView, right: Boolean) {
        val displayMetrics = resources.displayMetrics
        val density = displayMetrics.density
        val screenWidthDp = displayMetrics.widthPixels / density
        val panelWidthDp = (sidePanelView?.columnPixelWidth ?: dpToPx(72)) / density
        val baseSideOccupiedDp = panelWidthDp + 12f
        val safeMarginDp = 8f
        val desiredWidthDp = if (panelPrefs.pickerColumns == 3) 256f else 220f
        val totalAvailableSpaceDp = (screenWidthDp - baseSideOccupiedDp - safeMarginDp).coerceAtLeast(180f)
        val requestedGapDp = panelPrefs.pickerGap.coerceIn(0, 36)
        val maxPossibleGapDp = (totalAvailableSpaceDp - desiredWidthDp).coerceAtLeast(0f)
        val effectiveGapDp = requestedGapDp.toFloat().coerceAtMost(maxPossibleGapDp)
        val sideOccupiedDp = baseSideOccupiedDp + effectiveGapDp
        val maxAvailableWidthDp = (screenWidthDp - sideOccupiedDp - safeMarginDp).coerceAtLeast(180f)
        val pickerWidthDp = desiredWidthDp.coerceAtMost(maxAvailableWidthDp).toInt()
        val lp = android.widget.FrameLayout.LayoutParams(
            dpToPx(pickerWidthDp),
            android.widget.FrameLayout.LayoutParams.WRAP_CONTENT
        )
        lp.gravity = Gravity.CENTER_VERTICAL or (if (right) Gravity.END else Gravity.START)
        val gapPx = (sideOccupiedDp * density).toInt()
        if (right) lp.marginEnd = gapPx else lp.marginStart = gapPx
        picker.layoutParams = lp
        picker.updateColumns()
        val maxAllowedHeightDp = Math.max(300f, panelPrefs.pickerMaxHeight.toFloat())
        // Leave room for the header (about 80 dp), as upstream does.
        picker.setMaxRecyclerViewHeight((maxAllowedHeightDp * density).toInt() - dpToPx(80))
    }

    /**
     * Closes All Apps. The panel gets its full grid back once All Apps has slid away, as in
     * upstream; [then] runs after that, for example to select a widget that was just added.
     */
    private fun closePicker(animate: Boolean = true, then: (() -> Unit)? = null) {
        if (!isPickerOpen) {
            then?.invoke()
            return
        }
        isPickerOpen = false
        rootLayout?.let { root ->
            root.requestFocus()
            getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                ?.hideSoftInputFromWindow(root.windowToken, 0)
        }
        sidePanelView?.animatePickerToggle(false)
        val added = lastAddedApp
        lastAddedApp = null
        val expand = {
            if (!isPickerOpen) {
                sidePanelView?.setPickerOpen(false)
                added?.let { id -> sidePanelView?.post { sidePanelView?.scrollToApp(id) } }
                then?.invoke()
            }
        }
        // The panel grows back while All Apps slides out, with no wait in between.
        if (animate) handler.post(expand) else expand()
        pickerPanelView?.let { picker ->
            picker.setEditMode(false)
            picker.invalidateAppList()
            if (!animate) {
                picker.visibility = View.GONE
                return@let
            }
            val isRight = isPanelOpenedFromRight
            val pickerWidth = picker.width.toFloat()
            val fallbackWidth = if (pickerWidth > 0f) pickerWidth else 600f
            val targetCloseX = if (isRight) -fallbackWidth else fallbackWidth
            val stiffness = panelPrefs.animSpeed.toFloat()
            val useSlide = panelPrefs.pickerAnimType == PanelPreferences.ANIM_TYPE_SLIDE
            SpringAnimator.animateClose(picker, targetCloseX, isPicker = true, stiffness = stiffness, slide = useSlide) {
                if (!isPickerOpen) {
                    picker.visibility = View.GONE
                }
            }
        }
    }

    private fun refreshApps(onComplete: (() -> Unit)? = null) {
        serviceScope.launch {
            val repository = AppRepository(this@FloatingPanelService)
            
            val apps = if (currentFolderId != null) {
                when (currentFolderId) {
                    "smartedge.folder.tools" -> {
                        val tools = mutableListOf<AppInfo>()
                        
                        // Always include screenshot in the folder if the folder is active
                        tools.add(AppInfo("smartedge.tool.screenshot", "Screenshot", type = AppInfo.Type.TOOL))
                        
                        // Add Volume tools
                        tools.add(AppInfo("smartedge.tool.volume_up", "Volume +", type = AppInfo.Type.TOOL))
                        tools.add(AppInfo("smartedge.tool.volume_down", "Volume -", type = AppInfo.Type.TOOL))
                        
                        // Add Brightness tools
                        tools.add(AppInfo("smartedge.tool.brightness_up", "Brightness +", type = AppInfo.Type.TOOL))
                        tools.add(AppInfo("smartedge.tool.brightness_down", "Brightness -", type = AppInfo.Type.TOOL))
                        
                        // Always include power menu in the folder if the folder is active
                        tools.add(AppInfo("smartedge.shortcut.reboot", "Power Menu", type = AppInfo.Type.SHORTCUT))
                        
                        tools
                    }
                    else -> emptyList<AppInfo>()
                }
            } else {
                val baseApps = repository.getPanelApps().toMutableList()
                
                // Add "Tools" folder button at the top only if both master tools and dedicated tools folder are enabled
                if (panelPrefs.showTools && panelPrefs.showToolsPanelButton) {
                    val toolsBtn = AppInfo("smartedge.tool.tools", "Tools", type = AppInfo.Type.TOOL)
                    if (baseApps.none { it.identifier == toolsBtn.identifier }) {
                        baseApps.add(0, toolsBtn)
                    }
                } else {
                    baseApps.removeAll { it.identifier == "smartedge.tool.tools" }
                    if (panelPrefs.isInPanel("smartedge.tool.tools")) {
                        panelPrefs.removeApp("smartedge.tool.tools")
                    }
                }
                
                baseApps
            }
            
            sidePanelView?.setApps(apps, onComplete)
        }
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.panel_notification_channel),
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            description = getString(R.string.panel_notification_desc)
            setShowBadge(false)
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): android.app.Notification {
        val stopIntent = Intent(this, FloatingPanelService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this, 0, stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        // Use ToggleActivity to ensure the notification shade collapses automatically
        val openIntent = Intent(this, ToggleActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this, 1, openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val openMainIntent = Intent(this, MainActivity::class.java)
        val openMainPending = PendingIntent.getActivity(
            this, 0, openMainIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.panel_running))
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentIntent(openMainPending)
            .addAction(android.R.drawable.ic_menu_view,
                "Open Sidebar", openPending)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel,
                getString(R.string.stop_panel), stopPending)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setOngoing(true)
            .build()
    }

    private fun dpToPx(dp: Int): Int =
        (dp * resources.displayMetrics.density).toInt()

    private var indicatorText: android.widget.TextView? = null
    private var indicatorFadeRunnable: Runnable? = null

    private fun initDragOverlay() {
        if (dragOverlay != null) return

        dragOverlay = DragDropOverlayView(this)
        dragOverlayParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
    }

    private fun splitModeFor(zone: DragDropOverlayView.Zone): Int? =
        when (zone) {
            DragDropOverlayView.Zone.TOP -> SplitScreenHelper.MODE_TOP
            DragDropOverlayView.Zone.BOTTOM -> SplitScreenHelper.MODE_BOTTOM
            DragDropOverlayView.Zone.FREEFORM -> SplitScreenHelper.MODE_FREEFORM
            else -> null
        }

    private fun launchDropped(packageName: String, mode: Int) {
        if (mode == SplitScreenHelper.MODE_FREEFORM || !isAccessibilityServiceEnabled()) {
            handler.postDelayed({
                SplitScreenHelper.launchApp(this, packageName, mode)
            }, 180L)
        } else {
            val splitIntent = Intent(this, PanelAccessibilityService::class.java).apply {
                action = PanelAccessibilityService.ACTION_SPLIT_SCREEN
                putExtra(PanelAccessibilityService.EXTRA_PKG, packageName)
                putExtra(PanelAccessibilityService.EXTRA_MODE, mode)
            }
            startService(splitIntent)
        }
    }

    /**
     * Pinned-grid drags that leave the panel: the panel hides and the zones show, with "Back to
     * panel" and "Cancel" beside the Window zone. Resting on "Back to panel" for a moment returns
     * the icon to the grid so it can be moved on.
     */
    private val splitHost = object : PanelGridLayout.SplitDragHost {
        private var packageName: String? = null
        private var panelZoneSince = 0L

        override fun isOutsidePanel(rawX: Float, rawY: Float): Boolean {
            val bounds = sidePanelView?.panelBounds() ?: return false
            return !bounds.contains(rawX.toInt(), rawY.toInt())
        }

        override fun onSplitDragStart(app: AppInfo, icon: android.graphics.drawable.Drawable?, rawX: Float, rawY: Float) {
            packageName = app.packageName
            resetAutoCloseTimer()
            panelZoneSince = 0L
            showDragOverlay(true, pinned = true, icon = icon)
            dragOverlay?.updateForDrag(rawX, rawY, panelPrefs.hapticEnabled)
        }

        override fun onSplitDragMove(rawX: Float, rawY: Float): Boolean {
            resetAutoCloseTimer()
            val zone = dragOverlay?.updateForDrag(rawX, rawY, panelPrefs.hapticEnabled)
            if (zone != DragDropOverlayView.Zone.PANEL) {
                panelZoneSince = 0L
                return false
            }
            val now = android.os.SystemClock.uptimeMillis()
            if (panelZoneSince == 0L) panelZoneSince = now
            if (now - panelZoneSince < BACK_TO_PANEL_DWELL_MS) return false
            panelZoneSince = 0L
            packageName = null
            showDragOverlay(false)
            return true
        }

        override fun onSplitDragEnd(rawX: Float, rawY: Float, drop: Boolean) {
            val pkg = packageName
            packageName = null
            val zone = dragOverlay?.zoneAt(rawX, rawY)
            showDragOverlay(false)
            val mode = zone?.let { splitModeFor(it) }
            if (!drop || pkg == null || mode == null) return
            launchDropped(pkg, mode)
            handler.postDelayed({ closePanel(immediate = true) }, 80L)
        }
    }

    private fun showDragOverlay(show: Boolean, pinned: Boolean = false, icon: android.graphics.drawable.Drawable? = null) {
        if (show) {
            initDragOverlay()
            val overlay = dragOverlay ?: return
            overlay.refreshTheme(panelPrefs)
            overlay.configure(isPanelOpenedFromRight, pinned, icon)
            if (!overlay.isAttachedToWindow && dragOverlayParams != null) {
                try {
                    windowManager.addView(overlay, dragOverlayParams)
                } catch (e: Exception) { e.printStackTrace() }
            }
            overlay.visibility = View.VISIBLE
            overlay.animate().cancel()
            overlay.alpha = 0f
            overlay.animate().alpha(1f).setDuration(180).start()
            setDragPanelReceded(true, hidden = pinned)
        } else {
            setDragPanelReceded(false)
            val overlay = dragOverlay ?: return
            overlay.resetSelection()
            overlay.animate().cancel()
            overlay.animate().alpha(0f).setDuration(170).withEndAction {
                overlay.clearColumn()
                overlay.visibility = View.GONE
                if (overlay.isAttachedToWindow) {
                    try {
                        windowManager.removeView(overlay)
                    } catch (e: Exception) { e.printStackTrace() }
                }
            }.start()
        }
    }

    private fun setDragPanelReceded(receded: Boolean, hidden: Boolean = false) {
        // A pinned drag hides the panel; the overlay offers "Back to panel" instead.
        val targetAlpha = if (!receded) 1f else if (hidden) 0f else 0.16f
        val targetScale = if (receded) 0.96f else 1f
        listOfNotNull(sidePanelView, pickerPanelView).forEach { panel ->
            if (panel.visibility == View.VISIBLE) {
                panel.animate().cancel()
                panel.animate()
                    .alpha(targetAlpha)
                    .scaleX(targetScale)
                    .scaleY(targetScale)
                    .setDuration(160)
                    .start()
            } else if (!receded) {
                panel.alpha = 1f
                panel.scaleX = 1f
                panel.scaleY = 1f
            }
        }
    }

    fun adjustVolume(delta: Int) {
        if (delta == 0) return
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
        val direction = if (delta > 0) android.media.AudioManager.ADJUST_RAISE else android.media.AudioManager.ADJUST_LOWER
        
        // Repeat the adjustment for the magnitude of delta to maintain speed
        repeat(Math.abs(delta)) {
            audioManager.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, direction, 0)
        }
        
        val current = audioManager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
        val max = audioManager.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)
        val percent = if (max > 0) (current * 100) / max else 0
        showIndicator("Volume: $percent%")
    }

    fun adjustBrightness(delta: Int) {
        if (delta == 0) return
        try {
            if (!android.provider.Settings.System.canWrite(this)) {
                showModernToast("Requires 'Write System Settings' permission")
                val intent = Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                    data = android.net.Uri.parse("package:$packageName")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(intent)
                return
            }

            val cResolver = contentResolver
            // 1. Ensure manual mode to allow manual override
            android.provider.Settings.System.putInt(cResolver, 
                android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE, 
                android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)

            // 2. Update standard int brightness (0-255)
            var brightness = android.provider.Settings.System.getInt(cResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS, 125)
            brightness = (brightness + delta).coerceIn(0, 255)
            android.provider.Settings.System.putInt(cResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS, brightness)
            
            // 3. Update modern float brightness for slider sync on Android 10+
            val floatVal = brightness / 255f
            try {
                android.provider.Settings.System.putFloat(cResolver, "screen_brightness_float", floatVal)
            } catch (e: Exception) {
                try {
                    android.provider.Settings.System.putString(cResolver, "screen_brightness_float", floatVal.toString())
                } catch (e2: Exception) {}
            }

            // Force a notification change to refresh system UI slider
            try {
                cResolver.notifyChange(android.provider.Settings.System.getUriFor(android.provider.Settings.System.SCREEN_BRIGHTNESS), null)
                cResolver.notifyChange(android.provider.Settings.System.getUriFor("screen_brightness_float"), null)
            } catch (e: Exception) {}

            val percent = (brightness * 100) / 255
            showIndicator("Brightness: $percent%")
        } catch (e: Exception) {
            android.util.Log.e("FloatingPanelService", "Failed to adjust brightness", e)
        }
    }

    /**
     * Shows the level in its own small overlay window. rootLayout is only attached to the
     * WindowManager while the panel is open, so a child of it is invisible during edge slides.
     */
    private fun showIndicator(text: String) {
        val density = resources.displayMetrics.density
        val view = indicatorText ?: android.widget.TextView(this).apply {
            setTextColor(android.graphics.Color.WHITE)
            textSize = 14f
            setPadding((16 * density).toInt(), (10 * density).toInt(), (16 * density).toInt(), (10 * density).toInt())
            gravity = android.view.Gravity.CENTER
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(android.graphics.Color.parseColor("#E6303030"))
                cornerRadius = 24f * density
            }
        }.also { indicatorText = it }

        view.animate().cancel()
        view.text = text
        view.alpha = 1f

        if (view.parent == null) {
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                android.graphics.PixelFormat.TRANSLUCENT
            ).apply {
                gravity = android.view.Gravity.BOTTOM or android.view.Gravity.CENTER_HORIZONTAL
                y = (90 * density).toInt()
                // Android 12+ blocks touches passing through overlays more opaque than 0.8
                alpha = 0.8f
            }
            try {
                windowManager.addView(view, params)
            } catch (e: Exception) {
                android.util.Log.e("FloatingPanelService", "Failed to show level indicator", e)
                return
            }
        }

        indicatorFadeRunnable?.let { handler.removeCallbacks(it) }
        indicatorFadeRunnable = Runnable {
            view.animate()
                .alpha(0f)
                .setDuration(300)
                .withEndAction { removeIndicator() }
                .start()
        }
        handler.postDelayed(indicatorFadeRunnable!!, 1500)
    }

    private fun removeIndicator() {
        indicatorFadeRunnable?.let { handler.removeCallbacks(it) }
        indicatorFadeRunnable = null
        indicatorText?.let { view ->
            view.animate().cancel()
            if (view.parent != null) {
                try { windowManager.removeViewImmediate(view) } catch (e: Exception) {}
            }
        }
        indicatorText = null
    }
}
