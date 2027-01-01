package com.imi.smartedge.sidebar.panel

import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.AttributeSet
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.doOnNextLayout
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import com.imi.smartedge.sidebar.panel.databinding.SidePanelLayoutBinding

/**
 * High-performance Side Panel using RecyclerView.
 */
class SidePanelView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    var onClose: (() -> Unit)? = null
    var onAppsChanged: (() -> Unit)? = null
    var onAddClick: ((Boolean) -> Unit)? = null
    var onScreenshot: (() -> Unit)? = null
    var onFolderOpen: ((String) -> Unit)? = null
    var onBackNavigation: (() -> Unit)? = null
    var onToolClick: ((String) -> Unit)? = null

    private val binding: SidePanelLayoutBinding = SidePanelLayoutBinding.inflate(LayoutInflater.from(context), this, true)
    private val adapter: PanelAppsAdapter
    private val panelPrefs = PanelPreferences(context)
    private val store = PanelGridStore(context)
    val panelPixelWidth get() = binding.panelCard.layoutParams.width
    val panelPixelHeight get() = binding.panelCard.height
    var widgetHost: android.appwidget.AppWidgetHost?
        get() = binding.panelGrid.host
        set(value) { binding.panelGrid.host = value }
    var splitHost: PanelGridLayout.SplitDragHost?
        get() = binding.panelGrid.splitHost
        set(value) { binding.panelGrid.splitHost = value }
    /** True while All Apps is open: the panel is one column of apps with the edit tile at the end. */
    var pickerOpen = false
        private set

    fun refreshGrid() = binding.panelGrid.display(adapter, navigationStack.isNotEmpty(), pickerOpen)

    /** Width of the panel as one column, used to place All Apps beside it. */
    val columnPixelWidth get() = store.cellWidth + context.dpToPx(16)

    /**
     * Upstream behaviour: while All Apps is open the panel shrinks to one column, hides widgets,
     * shows the edit tile at the end and scrolls to it; it returns to the full grid afterwards.
     */
    fun setPickerOpen(open: Boolean) {
        if (pickerOpen == open) return
        // The grid comes back exactly where it was; the column always shows its end, as upstream.
        if (open) gridScrollBeforePicker = binding.rvPanelApps.scrollY
        pickerOpen = open
        if (open) setGridEditing(false)
        adapter.setShowAddButton(open)
        (parent as? android.view.ViewGroup)?.let {
            android.transition.TransitionManager.beginDelayedTransition(
                it,
                android.transition.ChangeBounds().setDuration(220)
            )
        }
        refreshGrid()
        updateSideLayout()
        val target = if (open) null else gridScrollBeforePicker
        binding.panelGrid.doOnNextLayout {
            if (pickerOpen != open) return@doOnNextLayout
            if (target == null) binding.rvPanelApps.scrollTo(0, binding.panelGrid.height)
            else binding.rvPanelApps.scrollTo(0, target)
        }
    }

    private var gridScrollBeforePicker = 0
    private var toolsExpanded = false

    fun collapseTools() {
        if (!toolsExpanded) return
        toolsExpanded = false
        applyTheme()
        updateSideLayout()
    }

    private fun toggleToolsDrawer() {
        toolsExpanded = !toolsExpanded
        val sceneRoot = (binding.panelCard.parent as? android.view.ViewGroup) ?: binding.panelCard
        android.transition.TransitionManager.beginDelayedTransition(
            sceneRoot,
            android.transition.TransitionSet().apply {
                ordering = android.transition.TransitionSet.ORDERING_TOGETHER
                addTransition(android.transition.ChangeBounds())
                addTransition(android.transition.Fade())
                duration = 220L
                interpolator = androidx.interpolator.view.animation.FastOutSlowInInterpolator()
            }
        )
        applyTheme()
        updateSideLayout()
    }

    /** The visible panel on screen, used to tell when a dragged icon leaves it. */
    fun panelBounds(): android.graphics.Rect {
        val location = IntArray(2)
        binding.panelCard.getLocationOnScreen(location)
        return android.graphics.Rect(
            location[0],
            location[1],
            location[0] + binding.panelCard.width,
            location[1] + binding.panelCard.height
        )
    }

    val isGridEditing get() = binding.panelGrid.editing

    fun setGridEditing(enabled: Boolean) {
        val editing = enabled && navigationStack.isEmpty() && !pickerOpen
        if (binding.panelGrid.editing == editing) return
        binding.panelGrid.editing = editing
        if (!editing && panelPrefs.rememberScroll) {
            val previous = panelPrefs.lastSidebarScroll
            binding.rvPanelApps.post {
                if (!binding.panelGrid.editing && navigationStack.isEmpty()) {
                    binding.rvPanelApps.scrollTo(0, previous)
                }
            }
        }
    }

    /** The side the panel was opened from this time; with "both sides" it differs per opening. */
    var openedFromRight = panelPrefs.panelSide != PanelPreferences.SIDE_LEFT
    
    // Track folder navigation
    private val navigationStack = java.util.ArrayDeque<String>()

    private val springRotation: SpringAnimation = SpringAnimation(binding.btnClose, SpringAnimation.ROTATION)

    // The icon scale the grid really uses, reduced when the columns don't fit the screen.
    private fun getFinalScaleFactor(): Float = store.scale

    private val updateHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val updateRunnable = object : Runnable {
        override fun run() {
            updateSystemInfo()
            updateHandler.postDelayed(this, 3000)
        }
    }

    private fun updateSystemInfo() {
        if (!panelPrefs.showSysInfo) return

        try {
            val mi = android.app.ActivityManager.MemoryInfo()
            val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            activityManager.getMemoryInfo(mi)
            val availableMegs = mi.availMem / 1048576L
            val totalMegs = mi.totalMem / 1048576L
            val usedMegs = totalMegs - availableMegs
            binding.tvRamUsage.text = "RAM: ${usedMegs}MB"

            val intent = context.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
            val temp = intent?.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
            binding.tvBatTemp.text = "BAT: ${temp / 10}°C"
        } catch (e: Exception) {}
    }

    private val gestureDetector = android.view.GestureDetector(context, object : android.view.GestureDetector.SimpleOnGestureListener() {
        override fun onFling(e1: android.view.MotionEvent?, e2: android.view.MotionEvent, velocityX: Float, velocityY: Float): Boolean {
            val isRight = openedFromRight
            if (Math.abs(velocityY) > Math.abs(velocityX)) return false
            if (isRight && velocityX > 1200f) {
                onClose?.invoke()
                return true
            } else if (!isRight && velocityX < -1200f) {
                onClose?.invoke()
                return true
            }
            return false
        }
    })

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (!binding.panelGrid.editing && !binding.panelGrid.isDragging) gestureDetector.onTouchEvent(ev)
        return super.dispatchTouchEvent(ev)
    }

    init {
        springRotation.spring = SpringForce().apply {
            dampingRatio = SpringForce.DAMPING_RATIO_NO_BOUNCY
            stiffness = SpringForce.STIFFNESS_MEDIUM
        }

        binding.panelCard.setOnClickListener { }

        adapter = PanelAppsAdapter(
            context,
            onRemove = { removedApp ->
                panelPrefs.removeApp(removedApp.identifier)
                onAppsChanged?.invoke()
            },
            onAddClick = { isEdit -> onAddClick?.invoke(isEdit) },
            onAppLaunched = { onClose?.invoke() },
            onFolderClick = { folderId ->
                navigationStack.push(folderId)
                updateNavigationUI()
                onFolderOpen?.invoke(folderId)
            },
            onToolClick = { toolId ->
                onToolClick?.invoke(toolId)
            }
        )

        binding.btnBack.setOnClickListener {
            if (panelPrefs.hapticEnabled) {
                it.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK)
            }
            SpringAnimator.scalePulse(it)
            navigateBack()
        }

        binding.panelGrid.onRemoved = { refreshGrid(); onAppsChanged?.invoke() }
        binding.panelGrid.onItemMenu = { key, anchor, x, y -> showItemMenu(key, anchor, x, y) }
        binding.panelGrid.onEditDone = { setGridEditing(false) }
        binding.panelGrid.onResizeAfterDrag = { key -> editWith(key) }
        binding.panelGrid.onWidgetTap = { onWidgetTap?.invoke() }
        binding.panelGrid.scroller = binding.rvPanelApps
        binding.rvPanelApps.setOnScrollChangeListener { _, _, y, _, _ ->
            // The one-column state while All Apps is open is not the panel's own scroll position.
            if (panelPrefs.rememberScroll && !binding.panelGrid.editing && !pickerOpen) panelPrefs.lastSidebarScroll = y
        }
        updateSideLayout()

        binding.btnClose.setOnClickListener {
            if (panelPrefs.hapticEnabled) {
                it.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK)
            }
            SpringAnimator.scalePulse(it)
            onAddClick?.invoke(false)
        }

        binding.btnScreenshot.setOnClickListener {
            if (panelPrefs.hapticEnabled) {
                it.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK)
            }
            SpringAnimator.scalePulse(it)
            onScreenshot?.invoke()
        }

        binding.btnToolsToggle.setOnClickListener {
            if (panelPrefs.hapticEnabled) {
                it.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK)
            }
            SpringAnimator.scalePulse(it)
            toggleToolsDrawer()
        }

        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        val actionRunnables = mutableMapOf<Int, Runnable>()
        
        var indicatorText: android.widget.TextView? = null
        var indicatorFadeRunnable: Runnable? = null

        val showIndicator = { text: String ->
            val root = parent as? android.widget.FrameLayout
            if (root != null) {
                if (indicatorText == null) {
                    val density = context.resources.displayMetrics.density

                    indicatorText = android.widget.TextView(context).apply {
                        setTextColor(0xFFECEEF4.toInt())
                        textSize = 13.5f
                        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
                        setPadding((16 * density).toInt(), (9 * density).toInt(), (16 * density).toInt(), (9 * density).toInt())
                        gravity = android.view.Gravity.CENTER

                        background = android.graphics.drawable.GradientDrawable().apply {
                            setColor(0xFF1F222C.toInt())
                            cornerRadius = 24f * density
                            setStroke((1f * density).toInt().coerceAtLeast(1), 0x26FFFFFF)
                        }

                        layoutParams = android.widget.FrameLayout.LayoutParams(
                            android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply {
                            gravity = android.view.Gravity.BOTTOM or android.view.Gravity.CENTER_HORIZONTAL
                            bottomMargin = (84 * density).toInt()
                        }
                        elevation = 8f * density
                    }
                    root.addView(indicatorText)
                }

                indicatorText?.text = text
                indicatorText?.visibility = View.VISIBLE
                indicatorText?.alpha = 1f
                indicatorText?.animate()?.cancel()
                
                indicatorFadeRunnable?.let { handler.removeCallbacks(it) }
                indicatorFadeRunnable = Runnable {
                    indicatorText?.animate()
                        ?.alpha(0f)
                        ?.setDuration(300)
                        ?.withEndAction { indicatorText?.visibility = View.GONE }
                        ?.start()
                }
                handler.postDelayed(indicatorFadeRunnable!!, 1500)
            }
        }

        val performVolumeChange = { direction: Int, view: View ->
            if (panelPrefs.hapticEnabled) view.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK)
            SpringAnimator.scalePulse(view)
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
            audioManager.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, direction, 0)
            
            val current = audioManager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
            val max = audioManager.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)
            val percent = if (max > 0) (current * 100) / max else 0
            showIndicator("Volume: $percent%")
        }

        // Click listeners for single taps
        binding.btnVolumeUp.setOnClickListener { performVolumeChange(android.media.AudioManager.ADJUST_RAISE, it) }
        binding.btnVolumeDown.setOnClickListener { performVolumeChange(android.media.AudioManager.ADJUST_LOWER, it) }

        // Long click for continuous repeat
        val setupVolumeRepeat = { btn: View, direction: Int ->
            btn.setOnLongClickListener { v ->
                val runnable = object : Runnable {
                    override fun run() {
                        performVolumeChange(direction, v)
                        handler.postDelayed(this, 100)
                    }
                }
                actionRunnables[v.id] = runnable
                handler.post(runnable)
                true
            }
        }
        setupVolumeRepeat(binding.btnVolumeUp, android.media.AudioManager.ADJUST_RAISE)
        setupVolumeRepeat(binding.btnVolumeDown, android.media.AudioManager.ADJUST_LOWER)

        val performBrightnessChange = { delta: Int, view: View ->
            if (panelPrefs.hapticEnabled) view.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK)
            SpringAnimator.scalePulse(view)
            try {
                if (!android.provider.Settings.System.canWrite(context)) {
                    showModernToast("Requires 'Write System Settings' permission")
                    val intent = Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                        data = android.net.Uri.parse("package:${context.packageName}")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                } else {
                    val cResolver = context.contentResolver
                    // 1. Ensure manual mode
                    android.provider.Settings.System.putInt(cResolver, 
                        android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE, 
                        android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)

                    // 2. Update standard int brightness
                    var brightness = android.provider.Settings.System.getInt(cResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS, 125)
                    brightness = (brightness + delta).coerceIn(0, 255)
                    android.provider.Settings.System.putInt(cResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS, brightness)
                    
                    // 3. Update modern float brightness for slider sync on Android 10+
                    try {
                        android.provider.Settings.System.putFloat(cResolver, "screen_brightness_float", brightness / 255f)
                    } catch (e: Exception) {}

                    val percent = (brightness * 100) / 255
                    showIndicator("Brightness: $percent%")
                }
            } catch (e: Exception) {
                actionRunnables[view.id]?.let { handler.removeCallbacks(it) }
            }
        }

        binding.btnBrightnessUp.setOnClickListener { performBrightnessChange(15, it) }
        binding.btnBrightnessDown.setOnClickListener { performBrightnessChange(-15, it) }

        val setupBrightnessRepeat = { btn: View, direction: Int ->
            btn.setOnLongClickListener { v ->
                val runnable = object : Runnable {
                    override fun run() {
                        performBrightnessChange(direction, v)
                        handler.postDelayed(this, 100)
                    }
                }
                actionRunnables[v.id] = runnable
                handler.post(runnable)
                true
            }
        }
        setupBrightnessRepeat(binding.btnBrightnessUp, 15)
        setupBrightnessRepeat(binding.btnBrightnessDown, -15)

        // Cancel repeat on release
        @android.annotation.SuppressLint("ClickableViewAccessibility")
        val stopRepeatListener = View.OnTouchListener { v, event ->
            if (event.action == android.view.MotionEvent.ACTION_UP || event.action == android.view.MotionEvent.ACTION_CANCEL) {
                actionRunnables[v.id]?.let { handler.removeCallbacks(it) }
                actionRunnables.remove(v.id)
            }
            false // Let click and long click propagate
        }
        
        binding.btnVolumeUp.setOnTouchListener(stopRepeatListener)
        binding.btnVolumeDown.setOnTouchListener(stopRepeatListener)
        binding.btnBrightnessUp.setOnTouchListener(stopRepeatListener)
        binding.btnBrightnessDown.setOnTouchListener(stopRepeatListener)

        binding.btnReboot.setOnClickListener {
            if (panelPrefs.hapticEnabled) {
                it.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK)
            }
            SpringAnimator.scalePulse(it)
            
            if (panelPrefs.useAutomationForGestures && AutomationManager.isAutomationPossible()) {
                AutomationManager.performPowerMenu()
            } else {
                // Trigger System Power Menu via Accessibility Service
                val intent = Intent(context, PanelAccessibilityService::class.java).apply {
                    action = PanelAccessibilityService.ACTION_SHOW_POWER_MENU
                }
                context.startService(intent)
            }
            onClose?.invoke()
        }

        applyTheme()
    }

    fun updateSideLayout() {
        val isRight = openedFromRight
        binding.btnClose.rotation = if (isRight) 180f else 0f

        val scale = getFinalScaleFactor()
        val lp = binding.panelCard.layoutParams
        
        val columns = if (pickerOpen) 1 else store.grid.columns
        lp.width = (store.cellWidth * columns + context.dpToPx(16))
            .coerceAtMost(resources.displayMetrics.widthPixels - context.dpToPx(24))
        binding.panelCard.layoutParams = lp

        updateBottomButtons()

        // Calculate maximum allowed height for the RecyclerView to ensure the panel fits on screen
        val displayMetrics = context.resources.displayMetrics
        val screenHeightPx = displayMetrics.heightPixels
        val screenHeightDp = screenHeightPx / displayMetrics.density
        
        // Subtract estimated height of other UI elements (paddings, tools, close button)
        // Top Padding (12) + Bottom Padding (8) + Tools Margin (4) + Close Btn (48) = 72dp
        var nonAppHeightDp = 72f
        
        val isGameMode = false // panelPrefs.getGameApps().contains(panelPrefs.currentForegroundPackage)
        val showSysInfoEffective = panelPrefs.showSysInfo || isGameMode
        
        if (panelPrefs.showTools && navigationStack.isEmpty()) {
            val showSysInfo = showSysInfoEffective
            val activeItems = buildList {
                if (panelPrefs.showPowerMenu) add(58f)
                if (panelPrefs.showVolumeKeys) add(84f)
                if (panelPrefs.showBrightnessKeys) add(84f)
                if (panelPrefs.showScreenshotTool) add(58f)
                if (showSysInfo) add(28f)
            }
            if (activeItems.isNotEmpty()) {
                val isCollapsible = activeItems.size >= 2
                if (isCollapsible && !toolsExpanded) {
                    nonAppHeightDp += 12f + 58f
                } else {
                    val toggleSpace = if (isCollapsible) 58f else 0f
                    val perRow = ((lp.width / resources.displayMetrics.density - 24f) / 48f).toInt().coerceAtLeast(1)
                    val rowsHeight = activeItems.chunked(perRow).sumOf { chunk -> (chunk.maxOrNull() ?: 58f).toDouble() }.toFloat()
                    nonAppHeightDp += 12f + toggleSpace + rowsHeight
                }
            }
        }
        
        // Maximum allowed height for RV to keep panel within screen (with 24dp safety margin)
        val maxAllowedRvHeightDp = (screenHeightDp - nonAppHeightDp - 24).coerceAtLeast(100f)
        val targetRvHeightDp = panelPrefs.panelMaxHeight.toFloat().coerceAtMost(maxAllowedRvHeightDp)

        // Apply dynamic height using ConstraintLayout's max-height constraint instead of brittle manual item height guessing
        val rvLp = binding.rvPanelApps.layoutParams
        // The max height setting scales with the icons, but never past the room on screen.
        val maxRvHeightPx = context.dpToPx(
            (panelPrefs.panelMaxHeight * scale).coerceAtMost(maxAllowedRvHeightDp).toInt()
        )
        val constraintSet = androidx.constraintlayout.widget.ConstraintSet()
        constraintSet.clone(binding.panelCard)
        constraintSet.constrainMaxHeight(binding.rvPanelApps.id, maxRvHeightPx)
        // Ensure height works correctly with constraints
        rvLp.height = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.WRAP_CONTENT
        (rvLp as? androidx.constraintlayout.widget.ConstraintLayout.LayoutParams)?.matchConstraintMaxHeight = maxRvHeightPx
        (rvLp as? androidx.constraintlayout.widget.ConstraintLayout.LayoutParams)?.constrainedHeight = true
        
        constraintSet.applyTo(binding.panelCard)
        binding.rvPanelApps.layoutParams = rvLp

        val containerLp = binding.panelContainer.layoutParams as? android.widget.RelativeLayout.LayoutParams    
        if (containerLp != null) {
            if (isRight) {
                containerLp.addRule(android.widget.RelativeLayout.ALIGN_PARENT_END)
                containerLp.removeRule(android.widget.RelativeLayout.ALIGN_PARENT_START)
                containerLp.marginEnd = context.dpToPx(12)
                containerLp.marginStart = 0
            } else {
                containerLp.addRule(android.widget.RelativeLayout.ALIGN_PARENT_START)
                containerLp.removeRule(android.widget.RelativeLayout.ALIGN_PARENT_END)
                containerLp.marginStart = context.dpToPx(12)
                containerLp.marginEnd = 0
            }
            binding.panelContainer.layoutParams = containerLp
        }
    }

    fun revealWidget(id: Int) = binding.panelGrid.revealWidget(id)

    /** Opens edit mode with one item selected, so its resize frame shows. */
    fun editWith(key: String) {
        setGridEditing(true)
        binding.panelGrid.select(key)
    }

    fun scrollToTop() = binding.rvPanelApps.smoothScrollTo(0, 0)

    fun scrollToBottom() = binding.rvPanelApps.smoothScrollTo(0, binding.panelGrid.height)

    fun scrollToApp(identifier: String) =
        binding.rvPanelApps.smoothScrollTo(0, binding.panelGrid.rowOf(identifier) * binding.panelGrid.effectiveCellHeight)

    fun animatePickerToggle(isOpen: Boolean) {
        val targetRotation = if (isOpen) 90f else (if (openedFromRight) 180f else 0f)
        springRotation.animateToFinalPosition(targetRotation)
    }

    /** As in upstream: the chevron follows its setting; inside a folder only Back is shown. */
    private fun updateBottomButtons() {
        val inFolder = navigationStack.isNotEmpty()
        binding.btnClose.visibility = if (!inFolder && panelPrefs.showBottomArrow) View.VISIBLE else View.GONE
    }

    var onAppInfo: ((String) -> Unit)? = null
    var onWidgetTap: (() -> Unit)? = null
    var onWidgetSettings: ((Int) -> Unit)? = null

    /**
     * The menu for an app or widget held and released in place, as on the home screen. Choosing
     * an action or touching outside closes it; nothing needs confirming afterwards.
     */
    private var itemMenu: android.widget.PopupWindow? = null

    /** The hold menu, drawn in the selected panel design rather than as a plain system menu. */
    private fun showItemMenu(key: String, anchor: View, rawX: Float, rawY: Float) {
        val widgetId = key.removePrefix("widget:").toIntOrNull()
        val entries = mutableListOf<Pair<Int, Int>>()
        if (widgetId != null) {
            val info = android.appwidget.AppWidgetManager.getInstance(context).getAppWidgetInfo(widgetId)
            if (!pickerOpen) entries += MENU_RESIZE to R.string.grid_menu_resize
            if (info?.configure != null) entries += MENU_SETTINGS to R.string.grid_menu_widget_settings
            entries += MENU_REMOVE to R.string.grid_menu_remove
        } else {
            val app = adapter.currentList.firstOrNull { "app:" + it.identifier == key }
            if (app?.type == AppInfo.Type.APP) entries += MENU_APP_INFO to R.string.grid_menu_app_info
            entries += MENU_REMOVE to R.string.grid_menu_remove_from_panel
        }
        val style = PanelThemeHelper.buildPanelStyle(context, panelPrefs)
        val textColor = if (style.isLightMode) Color.parseColor("#D9000000") else Color.WHITE
        val density = resources.displayMetrics.density
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (6 * density).toInt()
            setPadding(0, pad, 0, pad)
            // A fresh drawable with the panel's own radius and border. (A copy made through
            // constantState was rescaled for the screen density, which made the corners huge.)
            background = style.background
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                elevation = 8 * density
                clipToOutline = true
            }
            minimumWidth = (168 * density).toInt()
        }
        val ripple = android.util.TypedValue().also {
            context.theme.resolveAttribute(android.R.attr.selectableItemBackground, it, true)
        }
        val popup = android.widget.PopupWindow(
            list,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true
        )
        for ((id, label) in entries) {
            list.addView(TextView(context).apply {
                setText(label)
                setTextColor(textColor)
                textSize = 14f
                val h = (18 * density).toInt()
                setPadding(h, (12 * density).toInt(), h, (12 * density).toInt())
                if (ripple.resourceId != 0) setBackgroundResource(ripple.resourceId)
                setOnClickListener {
                    popup.dismiss()
                    when (id) {
                        MENU_RESIZE -> editWith(key)
                        MENU_SETTINGS -> widgetId?.let { onWidgetSettings?.invoke(it) }
                        MENU_APP_INFO ->
                            adapter.currentList.firstOrNull { "app:" + it.identifier == key }
                                ?.let { onAppInfo?.invoke(it.packageName) }
                        MENU_REMOVE -> binding.panelGrid.removeItem(key)
                    }
                }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        popup.isOutsideTouchable = true
        popup.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) popup.elevation = 8 * density
        popup.setOnDismissListener { if (itemMenu === popup) itemMenu = null }
        itemMenu?.dismiss()
        itemMenu = popup
        // Show it by the finger, inside the screen: below the touch point, or above it when there
        // is no room below. (Anchoring to the item put it under a widget's hidden lower part.)
        list.measure(
            View.MeasureSpec.makeMeasureSpec(resources.displayMetrics.widthPixels, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val root = IntArray(2).also { anchor.rootView.getLocationOnScreen(it) }
        val screenW = anchor.rootView.width
        val screenH = anchor.rootView.height
        val margin = (8 * density).toInt()
        val gap = (12 * density).toInt()
        val touchX = (rawX - root[0]).toInt()
        val touchY = (rawY - root[1]).toInt()
        val w = list.measuredWidth
        val h = list.measuredHeight
        val x = (if (openedFromRight) touchX - w else touchX).coerceIn(margin, (screenW - w - margin).coerceAtLeast(margin))
        val below = touchY + gap
        val y = if (below + h <= screenH - margin) below else (touchY - gap - h).coerceAtLeast(margin)
        try {
            popup.showAtLocation(anchor.rootView, android.view.Gravity.NO_GRAVITY, x, y)
        } catch (e: RuntimeException) {
            android.util.Log.w("SidePanelView", "Cannot show the item menu", e)
        }
    }

    private val panelLocation = IntArray(2)

    /**
     * Whether a screen point falls on the visible panel. The view itself spans the screen's
     * height, so its own bounds would also take touches above and below the panel.
     */
    fun containsPanelAt(rawX: Float, rawY: Float): Boolean = contains(binding.panelContainer, rawX, rawY)

    /** Whether a screen point falls on the pinned grid itself (not the tools or the arrow). */
    fun containsGridAt(rawX: Float, rawY: Float): Boolean = contains(binding.panelGrid, rawX, rawY)

    private val visibleRect = android.graphics.Rect()

    // Only the part that is really on screen counts: the grid scrolls, so parts of it are hidden.
    private fun contains(panel: View, rawX: Float, rawY: Float): Boolean {
        if (panel.visibility != View.VISIBLE || !panel.getGlobalVisibleRect(visibleRect)) return false
        panel.rootView.getLocationOnScreen(panelLocation)
        return visibleRect.contains((rawX - panelLocation[0]).toInt(), (rawY - panelLocation[1]).toInt())
    }

    fun navigateBack() {
        if (navigationStack.isNotEmpty()) {
            navigationStack.pop()
            updateNavigationUI()
            onBackNavigation?.invoke()
        }
    }

    private fun updateNavigationUI() {
        val inFolder = navigationStack.isNotEmpty()
        binding.btnBack.visibility = if (inFolder) View.VISIBLE else View.GONE
        updateBottomButtons()
        applyTheme()
        updateSideLayout()
    }

    fun resetNavigation() {
        navigationStack.clear()
        updateNavigationUI()
    }

    fun setApps(apps: List<AppInfo>, onComplete: (() -> Unit)? = null) {
        val previous = panelPrefs.lastSidebarScroll
        adapter.submitList(apps)
        refreshGrid()
        updateSideLayout()
        if (pickerOpen) {
            // A refresh while All Apps is open (an app added or removed) keeps the column at its end.
            binding.panelGrid.doOnNextLayout {
                if (pickerOpen) binding.rvPanelApps.scrollTo(0, binding.panelGrid.height)
            }
        } else if (panelPrefs.rememberScroll && navigationStack.isEmpty()) {
            binding.rvPanelApps.post {
                if (!binding.panelGrid.editing && navigationStack.isEmpty() && !pickerOpen) {
                    binding.rvPanelApps.scrollTo(0, previous)
                }
            }
        }
        onComplete?.invoke()
    }

    fun updateStyles() {
        applyTheme()
        updateSideLayout()
        refreshGrid()
    }
    fun refreshIcons() = refreshGrid()

    fun applyTheme() {
        val inFolder = navigationStack.isNotEmpty()
        val showTools = panelPrefs.showTools && !inFolder

        val showPower = panelPrefs.showPowerMenu
        binding.layoutPowerTools.visibility = if (showPower) View.VISIBLE else View.GONE

        val showVolume = panelPrefs.showVolumeKeys
        binding.cellVolumeGroup.visibility = if (showVolume) View.VISIBLE else View.GONE

        val showBrightness = panelPrefs.showBrightnessKeys
        binding.cellBrightnessGroup.visibility = if (showBrightness) View.VISIBLE else View.GONE

        val showNames = panelPrefs.showAppNames
        val showScreenshot = panelPrefs.showScreenshotTool
        binding.cellScreenshot.visibility = if (showScreenshot) View.VISIBLE else View.GONE

        val isGameMode = false // panelPrefs.getGameApps().contains(panelPrefs.currentForegroundPackage)
        val showSysInfoEffective = panelPrefs.showSysInfo || isGameMode
        binding.layoutSysInfo.visibility = if (showSysInfoEffective) View.VISIBLE else View.GONE

        val activeToolCount = listOf(showPower, showVolume, showBrightness, showScreenshot, showSysInfoEffective).count { it }
        val isCollapsible = activeToolCount >= 2
        if (!isCollapsible) toolsExpanded = false

        binding.layoutToolsToggle.visibility = if (isCollapsible) View.VISIBLE else View.GONE
        binding.toolsFlow.visibility = if (!isCollapsible || toolsExpanded) View.VISIBLE else View.GONE
        binding.tvToolsToggleLabel.text = if (toolsExpanded) "HIDE" else "TOOLS"

        // Each tool is a button with its label under it; labels follow "show app names".
        val cells = listOf(
            binding.layoutToolsToggle, binding.layoutPowerTools, binding.cellVolumeGroup,
            binding.cellBrightnessGroup, binding.cellScreenshot
        )
        for (cell in cells) {
            for (i in 0 until cell.childCount) {
                val child = cell.getChildAt(i)
                if (child is TextView) child.visibility = if (showNames) View.VISIBLE else View.GONE
            }
        }

        if (panelPrefs.hideBackground) {
            binding.panelCard.background = null
        } else {
            val style = PanelThemeHelper.buildPanelStyle(context, panelPrefs)
            binding.panelCard.background = style.background

            val onSurfaceColor = if (style.isLightMode) Color.parseColor("#D9000000") else Color.WHITE
            val subTextColor = if (style.isLightMode) Color.parseColor("#99000000") else Color.parseColor("#B3FFFFFF")
            val subtleBgColor = if (style.isLightMode) Color.parseColor("#14000000") else Color.parseColor("#1FFFFFFF")
            val dividerColor = if (style.isLightMode) Color.parseColor("#1F000000") else Color.parseColor("#26FFFFFF")
            val controlTint = if (style.hasCustomAccent) ColorStateList.valueOf(style.customAccent) else ColorStateList.valueOf(onSurfaceColor)
            val iconColorList = ColorStateList.valueOf(onSurfaceColor)
            binding.btnClose.imageTintList = controlTint
            binding.btnScreenshot.imageTintList = iconColorList
            binding.btnVolumeUp.imageTintList = iconColorList
            binding.btnVolumeDown.imageTintList = iconColorList
            binding.btnBrightnessUp.imageTintList = iconColorList
            binding.btnBrightnessDown.imageTintList = iconColorList
            binding.btnReboot.imageTintList = controlTint
            binding.btnBack.imageTintList = controlTint

            val activeBgColor = if (style.isLightMode) Color.parseColor("#29000000") else Color.parseColor("#38FFFFFF")
            binding.btnToolsToggle.imageTintList = if (toolsExpanded) controlTint else iconColorList
            val toggleBg = when {
                toolsExpanded && style.hasCustomAccent -> androidx.core.graphics.ColorUtils.setAlphaComponent(style.customAccent, 48)
                toolsExpanded -> activeBgColor
                else -> subtleBgColor
            }
            binding.btnToolsToggle.backgroundTintList = ColorStateList.valueOf(toggleBg)
            binding.btnScreenshot.backgroundTintList = ColorStateList.valueOf(subtleBgColor)
            binding.btnReboot.backgroundTintList = ColorStateList.valueOf(subtleBgColor)
            binding.pillVolumeRocker.backgroundTintList = ColorStateList.valueOf(subtleBgColor)
            binding.pillBrightnessRocker.backgroundTintList = ColorStateList.valueOf(subtleBgColor)
            binding.toolsDivider.setBackgroundColor(dividerColor)
            binding.volRockerDivider.setBackgroundColor(dividerColor)
            binding.briRockerDivider.setBackgroundColor(dividerColor)

            binding.tvToolsToggleLabel.setTextColor(subTextColor)
            binding.tvPowerLabel.setTextColor(subTextColor)
            binding.tvVolLabel.setTextColor(subTextColor)
            binding.tvBriLabel.setTextColor(subTextColor)
            binding.tvScLabel.setTextColor(subTextColor)

            binding.tvRamUsage.setTextColor(onSurfaceColor)
            binding.tvBatTemp.setTextColor(onSurfaceColor)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                binding.panelCard.clipToOutline = true
            }
        }

        // Final visibility check for tools container: hide if all sub-elements are gone
        binding.toolsContainer.visibility = if (showTools && activeToolCount > 0) View.VISIBLE else View.GONE

        if (showSysInfoEffective) {
            updateSystemInfo()
            updateHandler.removeCallbacks(updateRunnable)
            updateHandler.post(updateRunnable)
        } else {
            updateHandler.removeCallbacks(updateRunnable)
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        updateHandler.removeCallbacks(updateRunnable)
    }

    companion object {
        private const val MENU_RESIZE = 1
        private const val MENU_SETTINGS = 2
        private const val MENU_APP_INFO = 3
        private const val MENU_REMOVE = 4
    }
}

