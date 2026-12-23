package com.imi.smartedge.sidebar.panel

import android.app.SearchManager
import android.app.WallpaperManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.text.Editable
import android.text.SpannableString
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

class AppPickerPanelView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    companion object {
        const val VIEW_TYPE_APP = 0
        const val VIEW_TYPE_HEADER = 1
        const val VIEW_TYPE_DIVIDER = 2
    }

    private var widgetsVisible = false
    /** One widget the apps offer, read off the main thread. */
    private class WidgetEntry(
        val info: android.appwidget.AppWidgetProviderInfo,
        val label: String,
        val app: String,
        val image: android.graphics.drawable.Drawable?,
        val size: String
    )

    /** Loaded once per opening of All Apps; null until the background load finishes. */
    private var widgetEntries: List<WidgetEntry>? = null
    private var widgetJob: Job? = null
    private val gridStore = PanelGridStore(context)

    var onClose: (() -> Unit)? = null
    var onAddWidget: ((android.appwidget.AppWidgetProviderInfo) -> Unit)? = null
    var onAppLaunched: (() -> Unit)? = null
    var onToggleApp: ((AppInfo, Boolean) -> Unit)? = null

    private val pickerPanelCard: View
    private val rvPickerGrid: RecyclerView
    private val etSearch: EditText
    private val btnSearchClear: ImageView
    private val btnSettings: ImageButton
    private val btnEdit: TextView
    private val tvHeader: TextView
    private val layoutSearchActionCard: View
    private val ivSearchActionIcon: ImageView
    private val tvSearchActionTitle: TextView
    private val tvSearchActionSubtitle: TextView
    private val adapter = PickerAdapter()
    private val notificationAdapter = NotificationAdapter()
    
    private var recommendedApps = listOf<AppInfo>()
    private var currentIsLightMode: Boolean = false
    private var searchActionHandler: (() -> Unit)? = null
    
    private val repository = AppRepository(context)
    private val panelPrefs = PanelPreferences(context)
    private var allApps = listOf<AppInfo>()
    private var allAppsType = AppInfo.Type.APP
    private var appsStale = false
    var isEditMode = false
        private set
    
    private var currentType = AppInfo.Type.APP
    private lateinit var btnTypeApps: TextView
    private lateinit var btnTypeActivities: TextView
    
    private var _scope = CoroutineScope(Dispatchers.Main + Job())

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!_scope.coroutineContext[Job]!!.isActive) {
            _scope = CoroutineScope(Dispatchers.Main + Job())
        }
        
        // Setup notification listener
        NotificationTrackingService.onNotificationsChanged = {
            _scope.launch { updateNotifications() }
        }
        updateNotifications()
    }

    private fun updateNotifications() {
        adapter.notifyItemRangeChanged(0, adapter.itemCount, "NOTIF_BADGE")
        if (!panelPrefs.showNotificationApps) {
            findViewById<View>(R.id.layoutPickerNotifications).visibility = View.GONE
            return
        }

        val pkgs = NotificationTrackingService.getActiveNotificationPackages()
        
        if (pkgs.isEmpty()) {
            findViewById<View>(R.id.layoutPickerNotifications).visibility = View.GONE
        } else {
            val panelApps = panelPrefs.getPanelApps().toSet()
            val filteredPkgs = pkgs.filter { !panelApps.contains(it) }
            
            val appInfos = filteredPkgs.mapNotNull { pkg ->
                try {
                    val pm = context.packageManager
                    val ai = pm.getApplicationInfo(pkg, 0)
                    AppInfo(pkg, ai.loadLabel(pm).toString(), isInPanel = false, type = AppInfo.Type.APP)
                } catch (e: Exception) { null }
            }
            
            if (appInfos.isEmpty()) {
                findViewById<View>(R.id.layoutPickerNotifications).visibility = View.GONE
            } else {
                findViewById<View>(R.id.layoutPickerNotifications).visibility = View.VISIBLE
                notificationAdapter.setForceFreeform(true)
                notificationAdapter.setIsNotificationType(true)
                notificationAdapter.submitList(appInfos)
            }
        }
    }

    private lateinit var gestureDetector: android.view.GestureDetector

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (::gestureDetector.isInitialized) {
            gestureDetector.onTouchEvent(ev)
        }
        return super.dispatchTouchEvent(ev)
    }

    init {
        val view = LayoutInflater.from(context).inflate(R.layout.picker_panel_layout, this, true)
        pickerPanelCard = view.findViewById(R.id.pickerPanelCard)
        rvPickerGrid = view.findViewById(R.id.rvPickerGrid)
        etSearch = view.findViewById(R.id.etPickerSearch)
        btnSearchClear = view.findViewById(R.id.btnSearchClear)
        btnSearchClear.setOnClickListener {
            etSearch.setText("")
        }

        btnTypeApps = view.findViewById(R.id.btnTypeApps)
        btnTypeActivities = view.findViewById(R.id.btnTypeActivities)
        
        btnTypeActivities.setText(R.string.grid_widgets)
        btnTypeActivities.isAllCaps = true
        btnTypeApps.setOnClickListener { showWidgetTab(false) }
        btnTypeActivities.setOnClickListener {
            setEditMode(true)
            showWidgetTab(true)
        }

        // Attempt to force floating keyboard for overlay panels
        etSearch.privateImeOptions = "nm" // This sometimes hints keyboards to stay compact
        etSearch.imeOptions = etSearch.imeOptions or android.view.inputmethod.EditorInfo.IME_FLAG_NO_FULLSCREEN or android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI
        btnSettings = view.findViewById(R.id.btnPickerClose) 
        btnEdit = view.findViewById(R.id.btnPickerEdit)
        tvHeader = view.findViewById(R.id.tvPickerHeader)
        updateTypeToggleVisibility()
        layoutSearchActionCard = view.findViewById(R.id.layoutSearchActionCard)
        ivSearchActionIcon = view.findViewById(R.id.ivSearchActionIcon)
        tvSearchActionTitle = view.findViewById(R.id.tvSearchActionTitle)
        tvSearchActionSubtitle = view.findViewById(R.id.tvSearchActionSubtitle)
        layoutSearchActionCard.setOnClickListener {
            searchActionHandler?.invoke()
        }

        gestureDetector = android.view.GestureDetector(context, object : android.view.GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: android.view.MotionEvent?, e2: android.view.MotionEvent, velocityX: Float, velocityY: Float): Boolean {
                // The widget tab scrolls its own list; only close when that list is at the top.
                val list: View = if (widgetsVisible) findViewById(R.id.widgetScroll) else rvPickerGrid
                val canScrollUp = list.canScrollVertically(-1)
                if (!canScrollUp && velocityY > 800f) {
                    onClose?.invoke()
                    return true
                }
                return false
            }
        })

        if (panelPrefs.uiTheme == PanelPreferences.THEME_RICH) {
            rvPickerGrid.layoutManager = LinearLayoutManager(context)
        } else {
            val cols = panelPrefs.pickerColumns
            val lm = GridLayoutManager(context, cols)
            lm.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                override fun getSpanSize(position: Int): Int {
                    return when (adapter.getItemViewType(position)) {
                        VIEW_TYPE_HEADER, VIEW_TYPE_DIVIDER -> cols
                        else -> 1
                    }
                }
            }
            rvPickerGrid.layoutManager = lm
        }
        
        // --- PERFORMANCE OPTIMIZATIONS ---
        rvPickerGrid.setHasFixedSize(false)
        rvPickerGrid.setItemViewCacheSize(0)
        rvPickerGrid.setDrawingCacheEnabled(false)
        rvPickerGrid.recycledViewPool.setMaxRecycledViews(0, 0)
        
        rvPickerGrid.adapter = adapter

        rvPickerGrid.addOnScrollListener(object : androidx.recyclerview.widget.RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: androidx.recyclerview.widget.RecyclerView, dx: Int, dy: Int) {
                if (panelPrefs.rememberScroll) {
                    panelPrefs.lastPickerScroll = recyclerView.computeVerticalScrollOffset()
                }
            }
        })

        val rvNotifications = view.findViewById<RecyclerView>(R.id.rvPickerNotifications)
        rvNotifications.layoutManager = LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false)
        rvNotifications.adapter = notificationAdapter

        val btnToggleNotifs = view.findViewById<View>(R.id.btnToggleNotifications)
        val ivChevron = view.findViewById<ImageView>(R.id.ivNotificationsChevron)
        btnToggleNotifs.setOnClickListener {
            val isHidden = rvNotifications.visibility == View.GONE
            rvNotifications.visibility = if (isHidden) View.VISIBLE else View.GONE
            findViewById<View>(R.id.divNotifications).visibility = rvNotifications.visibility
            ivChevron.rotation = if (isHidden) 90f else 0f
        }

        // Hide keyboard when scrolling the app list
        rvPickerGrid.addOnScrollListener(object : androidx.recyclerview.widget.RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: androidx.recyclerview.widget.RecyclerView, newState: Int) {
                super.onScrollStateChanged(recyclerView, newState)
                if (newState == androidx.recyclerview.widget.RecyclerView.SCROLL_STATE_DRAGGING) {
                    if (etSearch.hasFocus()) {
                        etSearch.clearFocus()
                        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
                        imm.hideSoftInputFromWindow(etSearch.windowToken, 0)
                    }
                }
            }
        })

        btnSettings.setOnClickListener {
            val intent = android.content.Intent(context, SettingsMainActivity::class.java).apply {
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            onAppLaunched?.invoke() 
        }

        btnEdit.setOnClickListener {
            setEditMode(!isEditMode)
        }

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                btnSearchClear.visibility = if (s.isNullOrEmpty()) View.GONE else View.VISIBLE
                if (widgetsVisible) renderWidgets(s.toString()) else filter(s.toString())
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        // Pressing Enter or Search action launches the first result (or quick action if no app hits)
        etSearch.setOnEditorActionListener { _, actionId, event ->
            val isEnter = (event != null && event.keyCode == android.view.KeyEvent.KEYCODE_ENTER && event.action == android.view.KeyEvent.ACTION_DOWN)
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH ||
                actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE ||
                actionId == android.view.inputmethod.EditorInfo.IME_ACTION_GO ||
                isEnter) {
                val handled = adapter.launchFirstItem() ||
                    (layoutSearchActionCard.visibility == View.VISIBLE && searchActionHandler != null && run {
                        searchActionHandler?.invoke()
                        true
                    })
                if (handled) {
                    etSearch.clearFocus()
                    val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
                    imm.hideSoftInputFromWindow(etSearch.windowToken, 0)
                    true
                } else false
            } else false
        }

        // Hide keyboard when tapping outside the search bar
        pickerPanelCard.setOnTouchListener { _, event ->
            if (event.action == android.view.MotionEvent.ACTION_DOWN) {
                if (etSearch.hasFocus()) {
                    etSearch.clearFocus()
                    val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
                    imm.hideSoftInputFromWindow(etSearch.windowToken, 0)
                }
            }
            false // don't consume the event completely
        }

        applyTheme()
        loadApps()
    }

    private var lastMaxPx: Int = -1

    fun setMaxRecyclerViewHeight(maxPx: Int) {
        lastMaxPx = maxPx
        updatePickerHeight()
    }

    private fun updatePickerHeight() {
        if (lastMaxPx == -1) return
        
        val lp = rvPickerGrid.layoutParams
        
        // Use the total number of items to determine the "normal" height
        val itemsCount = if (etSearch.text.isEmpty()) adapter.itemCount else allApps.size
        
        if (itemsCount == 0) {
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
            rvPickerGrid.layoutParams = lp
            return
        }

        val density = context.resources.displayMetrics.density
        val theme = panelPrefs.uiTheme
        val isRich = theme == PanelPreferences.THEME_RICH
        val cols = if (isRich) 1 else panelPrefs.pickerColumns
        
        val itemHeightDp = if (isRich) 72 else 88
        val itemHeightPx = (itemHeightDp * density).toInt()
        val rows = Math.ceil(itemsCount.toDouble() / cols).toInt()
        val estimatedContentHeightPx = rows * itemHeightPx

        if (estimatedContentHeightPx < lastMaxPx) {
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
        } else {
            lp.height = lastMaxPx
        }
        rvPickerGrid.layoutParams = lp
    }

    fun applyTheme() {
        rvPickerGrid.recycledViewPool.clear()
        updateColumns()
        val density = context.resources.displayMetrics.density
        val style = PanelThemeHelper.buildPanelStyle(context, panelPrefs)

        val customAccent = style.customAccent
        val hasCustomAccent = style.hasCustomAccent
        val isLightMode = style.isLightMode
        currentIsLightMode = isLightMode

        pickerPanelCard.background = style.background
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) pickerPanelCard.clipToOutline = true

        val textColor = if (isLightMode) Color.parseColor("#1E293B") else Color.WHITE
        val subTextColor = if (isLightMode) Color.parseColor("#64748B") else Color.parseColor("#B3FFFFFF")
        val hintTextColor = if (isLightMode) Color.parseColor("#94A3B8") else Color.parseColor("#80FFFFFF")
        val effectiveAccent = if (hasCustomAccent) customAccent else if (isLightMode) Color.parseColor("#4F46E5") else Color.parseColor("#4A9EFF")

        tvHeader.setTextColor(textColor)
        btnEdit.setTextColor(if (isEditMode) effectiveAccent else if (hasCustomAccent) customAccent else subTextColor)
        btnEdit.backgroundTintList = android.content.res.ColorStateList.valueOf(
            if (isLightMode) Color.parseColor("#12000000") else Color.parseColor("#1AFFFFFF")
        )
        etSearch.setTextColor(textColor)
        etSearch.setHintTextColor(hintTextColor)

        findViewById<ImageView>(R.id.ivSearchIcon)?.imageTintList = android.content.res.ColorStateList.valueOf(subTextColor)
        btnSearchClear.imageTintList = android.content.res.ColorStateList.valueOf(subTextColor)
        btnSettings.imageTintList = android.content.res.ColorStateList.valueOf(subTextColor)

        val searchBg = findViewById<View>(R.id.layoutSearchCapsule)
        val pillBgProducer = {
            GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 21 * density
                if (isLightMode) {
                    setColor(Color.parseColor("#12000000"))
                    val strokeColor = if (hasCustomAccent) ColorUtils.setAlphaComponent(effectiveAccent, 110) else Color.parseColor("#1F000000")
                    setStroke((1 * density).toInt(), strokeColor)
                } else {
                    val baseOpaque = ColorUtils.setAlphaComponent(style.effectiveBgColor, 255)
                    val liftedPill = ColorUtils.blendARGB(baseOpaque, Color.WHITE, 0.10f)
                    val pillAlpha = (Color.alpha(style.effectiveBgColor) * 0.90f).toInt().coerceIn(90, 240)
                    setColor(ColorUtils.setAlphaComponent(liftedPill, pillAlpha))
                    val strokeColor = if (panelPrefs.uiTheme == PanelPreferences.THEME_RICH || panelPrefs.useCustomAccent) {
                        ColorUtils.setAlphaComponent(effectiveAccent, 110)
                    } else {
                        Color.parseColor("#26FFFFFF")
                    }
                    setStroke((1 * density).toInt(), strokeColor)
                }
            }
        }
        searchBg?.background = pillBgProducer()
        btnSettings.background = pillBgProducer()

        layoutSearchActionCard.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 14 * density
            setColor(if (isLightMode) Color.parseColor("#12000000") else Color.parseColor("#18FFFFFF"))
            setStroke((1 * density).toInt(), ColorUtils.setAlphaComponent(effectiveAccent, 90))
        }
        ivSearchActionIcon.imageTintList = android.content.res.ColorStateList.valueOf(effectiveAccent)
        tvSearchActionTitle.setTextColor(textColor)
        tvSearchActionSubtitle.setTextColor(subTextColor)

        adapter.setIsLightMode(isLightMode)
        notificationAdapter.setIsLightMode(isLightMode)
    }

    /** The Apps / Widgets tabs appear only while editing; plain All Apps stays as in upstream. */
    private fun updateTypeToggleVisibility() {
        findViewById<View>(R.id.layoutTypeToggle)?.visibility = if (isEditMode) View.VISIBLE else View.GONE
    }

    fun setEditMode(enabled: Boolean) {
        if (isEditMode == enabled) return
        isEditMode = enabled
        updateTypeToggleVisibility()
        showWidgetTab(false)
        tvHeader.text = if (isEditMode) context.getString(R.string.picker_manage_panel) else context.getString(R.string.picker_all_apps)
        btnEdit.text = if (isEditMode) context.getString(R.string.picker_btn_done) else context.getString(R.string.picker_btn_edit)
        
        val accentColor = try {
            if (panelPrefs.useCustomAccent || panelPrefs.uiTheme == PanelPreferences.THEME_RICH) Color.parseColor(panelPrefs.accentColor)
            else if (currentIsLightMode) Color.parseColor("#4F46E5")
            else Color.parseColor("#4A9EFF")
        } catch (e: Exception) { Color.parseColor("#4A9EFF") }

        val subTextColor = if (currentIsLightMode) Color.parseColor("#64748B") else Color.parseColor("#B3FFFFFF")
        btnEdit.setTextColor(if (isEditMode) accentColor else subTextColor)
        adapter.notifyItemRangeChanged(0, adapter.itemCount, "EDIT_MODE_CHANGE")
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        _scope.coroutineContext[Job]!!.cancel()
    }

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (event.action == android.view.KeyEvent.ACTION_UP && event.keyCode == android.view.KeyEvent.KEYCODE_BACK) {
            onClose?.invoke()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    fun showWidgetTab(show: Boolean) {
        widgetsVisible = show && isEditMode
        rvPickerGrid.visibility = if (widgetsVisible) View.GONE else View.VISIBLE
        findViewById<View>(R.id.widgetScroll).visibility = if (widgetsVisible) View.VISIBLE else View.GONE
        updateTypeToggleUI()
        if (!widgetsVisible) {
            filter(etSearch.text.toString())
            return
        }
        // The tab switches at once; the list fills in when the background load is done.
        findViewById<View>(R.id.widgetScroll).scrollTo(0, 0)
        if (widgetEntries != null) {
            renderWidgets(etSearch.text.toString())
            return
        }
        showWidgetLoading()
        if (widgetJob?.isActive == true) return
        widgetJob = _scope.launch {
            val loaded = withContext(Dispatchers.IO) { loadWidgetEntries() }
            widgetEntries = loaded
            if (widgetsVisible) renderWidgets(etSearch.text.toString())
        }
    }

    private fun loadWidgetEntries(): List<WidgetEntry> {
        val pm = context.packageManager
        return android.appwidget.AppWidgetManager.getInstance(context).installedProviders.mapNotNull { info ->
            runCatching {
                val app = runCatching {
                    pm.getApplicationLabel(pm.getApplicationInfo(info.provider.packageName, 0)).toString()
                }.getOrDefault(info.provider.packageName)
                val size = gridStore.bounds(info).home
                WidgetEntry(
                    info,
                    info.loadLabel(pm),
                    app,
                    info.loadPreviewImage(context, 0) ?: info.loadIcon(context, 0),
                    "${size.w}×${size.h}"
                )
            }.getOrNull()
        }.sortedBy { it.label.lowercase() }
    }

    private fun showWidgetLoading() {
        val list = findViewById<LinearLayout>(R.id.widgetList)
        list.removeAllViews()
        val pad = context.dpToPx(24)
        list.addView(android.widget.ProgressBar(context).apply {
            isIndeterminate = true
            setPadding(pad, pad, pad, pad)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val scroll = findViewById<View>(R.id.widgetScroll)
        scroll.layoutParams = scroll.layoutParams.apply { height = ViewGroup.LayoutParams.WRAP_CONTENT }
    }

    private fun renderWidgets(query: String) {
        val entries = widgetEntries ?: return
        val list = findViewById<LinearLayout>(R.id.widgetList)
        list.removeAllViews()
        for (entry in entries) {
            if (!entry.label.contains(query, true) && !entry.app.contains(query, true)) continue
            val row = LayoutInflater.from(context).inflate(R.layout.item_picker_app_rich, list, false)
            row.findViewById<TextView>(R.id.tvPickerAppName).text = entry.label
            row.findViewById<TextView>(R.id.tvPickerPackageName).text = "${entry.app} · ${entry.size}"
            row.findViewById<ImageView>(R.id.ivPickerAppIcon).setImageDrawable(entry.image)
            row.findViewById<View>(R.id.ivPickerCheck).visibility = View.VISIBLE
            row.setOnClickListener { onAddWidget?.invoke(entry.info) }
            list.addView(row)
        }
        val scroll = findViewById<View>(R.id.widgetScroll)
        scroll.layoutParams = scroll.layoutParams.apply {
            height = if (lastMaxPx > 0) {
                minOf(lastMaxPx, context.dpToPx(64) * list.childCount)
            } else {
                ViewGroup.LayoutParams.WRAP_CONTENT
            }
        }
    }

    private fun updateTypeToggleUI() {
        val accentColor = try {
            if (panelPrefs.useCustomAccent) Color.parseColor(panelPrefs.accentColor)
            else Color.parseColor("#4A9EFF")
        } catch (e: Exception) { Color.parseColor("#4A9EFF") }

        if (!widgetsVisible) {
            btnTypeApps.backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#1AFFFFFF"))
            btnTypeApps.setTextColor(Color.WHITE)
            btnTypeActivities.backgroundTintList = android.content.res.ColorStateList.valueOf(Color.TRANSPARENT)
            btnTypeActivities.setTextColor(Color.parseColor("#80FFFFFF"))
        } else {
            btnTypeActivities.backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#1AFFFFFF"))
            btnTypeActivities.setTextColor(Color.WHITE)
            btnTypeApps.backgroundTintList = android.content.res.ColorStateList.valueOf(Color.TRANSPARENT)
            btnTypeApps.setTextColor(Color.parseColor("#80FFFFFF"))
        }
    }

    private fun buildDisplayList(query: String = etSearch.text.toString()): List<PickerItem> {
        val list = mutableListOf<PickerItem>()
        val trimmedQuery = query.trim()

        if (trimmedQuery.isEmpty()) {
            updateSearchActionCard("", hasAppHits = true)
            if (panelPrefs.showRecommendedApps && recommendedApps.isNotEmpty()) {
                list.add(PickerItem.Header(
                    title = context.getString(R.string.picker_recommended_apps),
                    actionText = "Hide",
                    onAction = {
                        panelPrefs.showRecommendedApps = false
                        submitCurrentList()
                    }
                ))
                recommendedApps.forEach { list.add(PickerItem.App(it, isRecommended = true)) }
                list.add(PickerItem.Divider("rec_div"))
            }
            allApps.forEach { list.add(PickerItem.App(it, isRecommended = false)) }
        } else {
            val matches = allApps.mapNotNull { app ->
                val match = matchAppQuery(app.appName, trimmedQuery) ?: return@mapNotNull null
                Triple(app, match.score, match.ranges)
            }.sortedWith(compareBy<Triple<AppInfo, Int, List<IntRange>>> { it.second }.thenBy { it.first.appName.lowercase() })

            matches.forEach { (app, _, ranges) ->
                list.add(PickerItem.App(app, isRecommended = false, matchRanges = ranges))
            }
            updateSearchActionCard(trimmedQuery, hasAppHits = matches.isNotEmpty())
        }
        return list
    }

    private fun updateSearchActionCard(query: String, hasAppHits: Boolean) {
        if (query.isEmpty()) {
            layoutSearchActionCard.visibility = View.GONE
            searchActionHandler = null
            return
        }

        val mathResult = evaluateMathExpression(query)
        if (mathResult != null) {
            layoutSearchActionCard.visibility = View.VISIBLE
            tvSearchActionTitle.text = "= $mathResult"
            tvSearchActionSubtitle.text = context.getString(R.string.search_calc_label)
            tvSearchActionSubtitle.visibility = View.VISIBLE
            searchActionHandler = {
                if (panelPrefs.hapticEnabled) {
                    layoutSearchActionCard.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK)
                }
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.search_calc_label), mathResult))
                showModernToast("${context.getString(R.string.search_calc_label)}: $mathResult")
            }
            return
        }

        if (!hasAppHits) {
            layoutSearchActionCard.visibility = View.VISIBLE
            tvSearchActionTitle.text = context.getString(R.string.search_web_prompt, query)
            tvSearchActionSubtitle.visibility = View.GONE
            searchActionHandler = {
                if (panelPrefs.hapticEnabled) {
                    layoutSearchActionCard.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK)
                }
                val webIntent = Intent(Intent.ACTION_WEB_SEARCH).apply {
                    putExtra(SearchManager.QUERY, query)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                try {
                    context.startActivity(webIntent)
                } catch (_: Exception) {
                    val encoded = Uri.encode(query)
                    val fallbackIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$encoded")).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    try {
                        context.startActivity(fallbackIntent)
                    } catch (_: Exception) {
                        showModernToast(context.getString(R.string.toast_browser_error))
                    }
                }
                onAppLaunched?.invoke()
            }
            return
        }

        layoutSearchActionCard.visibility = View.GONE
        searchActionHandler = null
    }

    private data class AppMatchResult(val score: Int, val ranges: List<IntRange>)

    private fun matchAppQuery(appName: String, query: String): AppMatchResult? {
        if (query.isEmpty()) return null
        val subIdx = appName.indexOf(query, ignoreCase = true)
        if (subIdx >= 0) {
            val range = subIdx until (subIdx + query.length)
            val score = when {
                subIdx == 0 -> 0
                !appName[subIdx - 1].isLetterOrDigit() -> 2
                else -> 3
            }
            return AppMatchResult(score, listOf(range))
        }

        val compactQuery = query.filter { !it.isWhitespace() }
        if (compactQuery.length < 2) return null

        val anchorIndices = mutableListOf<Int>()
        for (i in appName.indices) {
            val ch = appName[i]
            if (!ch.isLetterOrDigit()) continue
            val isWordStart = i == 0 || !appName[i - 1].isLetterOrDigit()
            val isCamelCase = i > 0 && ch.isUpperCase() && appName[i - 1].isLowerCase()
            if (isWordStart || isCamelCase) {
                anchorIndices.add(i)
            }
        }
        if (anchorIndices.size < compactQuery.length) return null

        val anchorString = buildString(anchorIndices.size) {
            anchorIndices.forEach { append(appName[it]) }
        }

        val contiguousIdx = anchorString.indexOf(compactQuery, ignoreCase = true)
        if (contiguousIdx >= 0) {
            val matchedRanges = (contiguousIdx until contiguousIdx + compactQuery.length).map { pos ->
                val idx = anchorIndices[pos]
                idx..idx
            }
            val score = if (contiguousIdx == 0) 1 else 4
            return AppMatchResult(score, matchedRanges)
        }

        // Ordered subsequence of word/CamelCase initials
        var qPos = 0
        val matchedRanges = mutableListOf<IntRange>()
        for (idx in anchorIndices) {
            if (appName[idx].equals(compactQuery[qPos], ignoreCase = true)) {
                matchedRanges.add(idx..idx)
                qPos++
                if (qPos == compactQuery.length) break
            }
        }
        return if (qPos == compactQuery.length) {
            AppMatchResult(5, matchedRanges)
        } else {
            null
        }
    }

    private fun evaluateMathExpression(rawExpr: String): String? {
        val expr = rawExpr.replace('×', '*').replace('÷', '/').trim()
        if (expr.isEmpty()) return null
        if (!expr.any { it.isDigit() }) return null
        if (!expr.any { it == '+' || it == '-' || it == '*' || it == '/' }) return null
        if (!expr.all { it.isDigit() || it == '.' || it == '+' || it == '-' || it == '*' || it == '/' || it == '(' || it == ')' || it.isWhitespace() }) {
            return null
        }

        val parser = object {
            private var pos = 0

            fun parse(): Double? {
                val value = parseExpression() ?: return null
                skipSpaces()
                return if (pos == expr.length && value.isFinite()) value else null
            }

            private fun skipSpaces() {
                while (pos < expr.length && expr[pos].isWhitespace()) pos++
            }

            private fun parseExpression(): Double? {
                var left = parseTerm() ?: return null
                while (true) {
                    skipSpaces()
                    if (pos >= expr.length) break
                    val op = expr[pos]
                    if (op != '+' && op != '-') break
                    pos++
                    val right = parseTerm() ?: return null
                    left = if (op == '+') left + right else left - right
                }
                return left
            }

            private fun parseTerm(): Double? {
                var left = parseFactor() ?: return null
                while (true) {
                    skipSpaces()
                    if (pos >= expr.length) break
                    val op = expr[pos]
                    if (op != '*' && op != '/') break
                    pos++
                    val right = parseFactor() ?: return null
                    if (op == '/') {
                        if (abs(right) < 1e-12) return null
                        left /= right
                    } else {
                        left *= right
                    }
                }
                return left
            }

            private fun parseFactor(): Double? {
                skipSpaces()
                if (pos >= expr.length) return null
                val ch = expr[pos]
                if (ch == '+') {
                    pos++
                    return parseFactor()
                }
                if (ch == '-') {
                    pos++
                    return parseFactor()?.let { -it }
                }
                if (ch == '(') {
                    pos++
                    val inner = parseExpression() ?: return null
                    skipSpaces()
                    if (pos >= expr.length || expr[pos] != ')') return null
                    pos++
                    return inner
                }
                val start = pos
                var hasDot = false
                var hasDigit = false
                while (pos < expr.length) {
                    val c = expr[pos]
                    if (c.isDigit()) {
                        hasDigit = true
                        pos++
                    } else if (c == '.' && !hasDot) {
                        hasDot = true
                        pos++
                    } else {
                        break
                    }
                }
                if (!hasDigit) return null
                return expr.substring(start, pos).toDoubleOrNull()
            }
        }

        val value = try { parser.parse() } catch (_: Exception) { null } ?: return null
        return try {
            val rounded = BigDecimal.valueOf(value)
                .setScale(6, RoundingMode.HALF_UP)
                .stripTrailingZeros()
            if (rounded.compareTo(BigDecimal.ZERO) == 0) "0" else rounded.toPlainString()
        } catch (_: Exception) {
            null
        }
    }

    private fun submitCurrentList(onComplete: (() -> Unit)? = null) {
        val displayList = buildDisplayList()
        adapter.submitList(displayList) {
            updatePickerHeight()
            onComplete?.invoke()
        }
    }

    fun loadApps(forceRefresh: Boolean = false) {
        updateColumns()
        val job = _scope.launch {
            val type = currentType
            // The last scanned list shows at once and the system is asked again in the
            // background. Only a real change (an app installed or removed) replaces it.
            val cached = if (allAppsType == type) allApps else listOf()
            val rescan = forceRefresh || appsStale || cached.isEmpty()
            // A reload ends with the staggered entry animation. Keep the list hidden until it
            // starts, instead of flashing what the adapter still holds first.
            if (rescan) rvPickerGrid.alpha = 0f
            val recommended = withContext(Dispatchers.IO) {
                repository.getRecommendedApps(6)
            }
            recommendedApps = recommended
            val panelIdentifiers = panelPrefs.getPanelApps().toSet()
            recommendedApps.forEach { it.isInPanel = panelIdentifiers.contains(it.identifier) }

            if (cached.isNotEmpty()) {
                cached.forEach { it.isInPanel = panelIdentifiers.contains(it.identifier) }
                allApps = cached
                if (rescan) submitCurrentList { restoreScrollAndAnimate() } else submitCurrentList()
                if (!rescan) return@launch
            } else {
                tvHeader.text = if (type == AppInfo.Type.ACTIVITY) "Scanning Activities..." else "Loading Apps..."
            }

            val apps = withContext(Dispatchers.IO) {
                if (type == AppInfo.Type.ACTIVITY) repository.getAllActivities()
                else repository.getAllApps()
            }
            appsStale = false
            if (cached.isNotEmpty() && sameApps(cached, apps)) return@launch
            apps.forEach { it.isInPanel = panelIdentifiers.contains(it.identifier) }
            allApps = apps
            allAppsType = type

            tvHeader.text = if (isEditMode) context.getString(R.string.picker_manage_panel) else (if (type == AppInfo.Type.ACTIVITY) context.getString(R.string.picker_all_activities) else context.getString(R.string.picker_all_apps))
            if (cached.isNotEmpty()) submitCurrentList() else submitCurrentList { restoreScrollAndAnimate() }
        }
        // A reload that is cancelled (the panel closed) or fails must not leave the list hidden.
        job.invokeOnCompletion { cause ->
            if (cause != null) rvPickerGrid.post { rvPickerGrid.alpha = 1f }
        }
    }

    private fun sameApps(old: List<AppInfo>, new: List<AppInfo>): Boolean =
        old.size == new.size && old.indices.all { i ->
            old[i].identifier == new[i].identifier && old[i].appName == new[i].appName
        }

    private fun restoreScrollAndAnimate() {
        val query = etSearch.text.toString()
        if (panelPrefs.rememberScroll && query.isEmpty()) {
            rvPickerGrid.post {
                rvPickerGrid.scrollBy(0, panelPrefs.lastPickerScroll)
            }
        } else {
            rvPickerGrid.post {
                rvPickerGrid.scrollToPosition(0)
            }
        }

        // --- STAGGERED ENTRY ANIMATION ---
        rvPickerGrid.post {
            val layoutManager = rvPickerGrid.layoutManager
            val childCount = layoutManager?.childCount ?: 0
            for (i in 0 until childCount) layoutManager?.getChildAt(i)?.alpha = 0f
            rvPickerGrid.alpha = 1f
            if (layoutManager == null || childCount == 0) return@post

            for (i in 0 until childCount) {
                val v = layoutManager.getChildAt(i) ?: continue
                v.alpha = 0f
                v.translationY = 50f
                v.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(400)
                    .setStartDelay(i * 30L)
                    .setInterpolator(android.view.animation.DecelerateInterpolator())
                    .start()
            }
        }
    }

    fun updateColumns() {
        if (panelPrefs.uiTheme != PanelPreferences.THEME_RICH) {
            val cols = panelPrefs.pickerColumns
            val lm = rvPickerGrid.layoutManager as? GridLayoutManager
            if (lm == null || lm.spanCount != cols) {
                val newLm = GridLayoutManager(context, cols)
                newLm.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                    override fun getSpanSize(position: Int): Int {
                        return when (adapter.getItemViewType(position)) {
                            VIEW_TYPE_HEADER, VIEW_TYPE_DIVIDER -> cols
                            else -> 1
                        }
                    }
                }
                rvPickerGrid.layoutManager = newLm
            }
            adapter.notifyDataSetChanged()
        }
    }

    fun resetSearch() {
        btnSearchClear.visibility = View.GONE
        if (etSearch.text.isNotEmpty()) {
            etSearch.setText("")
            submitCurrentList {
                // --- STAGGERED ENTRY ANIMATION ---
                rvPickerGrid.post {
                    val layoutManager = rvPickerGrid.layoutManager ?: return@post
                    for (i in 0 until layoutManager.childCount) {
                        val v = layoutManager.getChildAt(i) ?: continue
                        v.alpha = 0f
                        v.translationY = 50f
                        v.animate()
                            .alpha(1f)
                            .translationY(0f)
                            .setDuration(400)
                            .setStartDelay(i * 30L)
                            .setInterpolator(android.view.animation.DecelerateInterpolator())
                            .start()
                    }
                }
            }
        }
    }

    fun handleKeyboard() {
        if (!panelPrefs.autoShowKeyboard) {
            etSearch.clearFocus()
            pickerPanelCard.requestFocus()
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            imm.hideSoftInputFromWindow(etSearch.windowToken, 0)
        } else {
            etSearch.requestFocus()
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            imm.showSoftInput(etSearch, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
        }
    }

    fun invalidateAppList() {
        widgetJob?.cancel()
        widgetEntries = null
        // Keep the last list to show at once on the next open; it is scanned again then.
        appsStale = true
        recommendedApps = listOf()
    }

    fun clearIcons() {
        adapter.refreshIcons()
        notificationAdapter.refreshIcons()
    }

    private fun filter(query: String) {
        submitCurrentList {
            // --- STAGGERED ENTRY ANIMATION FOR SEARCH RESULTS ---
            rvPickerGrid.post {
                val layoutManager = rvPickerGrid.layoutManager ?: return@post
                for (i in 0 until layoutManager.childCount) {
                    val v = layoutManager.getChildAt(i) ?: continue
                    v.alpha = 0f
                    v.translationY = 30f
                    v.animate()
                        .alpha(1f)
                        .translationY(0f)
                        .setDuration(300)
                        .setStartDelay(i * 20L)
                        .setInterpolator(android.view.animation.DecelerateInterpolator())
                        .start()
                }
            }
        }
    }

    fun getPickerCardRect(outRect: android.graphics.Rect) {
        pickerPanelCard.getGlobalVisibleRect(outRect)
    }

    inner class NotificationAdapter : androidx.recyclerview.widget.ListAdapter<AppInfo, PickerViewHolder>(AppDiffCallback()) {
        private var isLightMode: Boolean = false
        private var forceFreeform: Boolean = false
        private var isNotificationType: Boolean = true

        fun setIsLightMode(isLight: Boolean) {
            isLightMode = isLight
            notifyDataSetChanged()
        }

        fun setForceFreeform(force: Boolean) {
            forceFreeform = force
        }

        fun setIsNotificationType(value: Boolean) {
            isNotificationType = value
        }

        fun refreshIcons() {
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PickerViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_picker_notification, parent, false)
            return PickerViewHolder(view)
        }

        override fun onBindViewHolder(holder: PickerViewHolder, position: Int) {
            val app = getItem(position)
            val scale = gridStore.scale // the size the pinned grid really uses
            val baseIconSize = 44
            val baseTextSize = 10f

            holder.ivIcon.layoutParams.let { lp ->
                lp.width = (context.dpToPx(baseIconSize) * scale).toInt()
                lp.height = (context.dpToPx(baseIconSize) * scale).toInt()
                holder.ivIcon.layoutParams = lp
            }
            holder.tvName.textSize = baseTextSize * scale
            holder.tvName.visibility = if (panelPrefs.showAppNamesDrawer) View.VISIBLE else View.GONE
            holder.tvName.text = app.appName
            holder.tvPackage?.visibility = View.GONE

            val textColor = if (isLightMode) Color.parseColor("#1E293B") else Color.WHITE
            holder.tvName.setTextColor(textColor)

            Glide.with(holder.itemView.context).clear(holder.ivIcon)
            Glide.with(holder.itemView.context)
                .load(AppIconRequest(app.packageName, panelPrefs.appearanceKey))
                .diskCacheStrategy(DiskCacheStrategy.ALL)
                .placeholder(android.R.drawable.sym_def_app_icon)
                .error(android.R.drawable.sym_def_app_icon)
                .override((120 * scale).toInt(), (120 * scale).toInt())
                .into(holder.ivIcon)

            IconShapeHelper.applyShape(holder.ivIcon, panelPrefs.iconShape)
            holder.ivCheck.visibility = View.GONE

            holder.itemView.setOnClickListener {
                if (panelPrefs.hapticEnabled) {
                    it.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK)
                }
                adapter.launchApp(app)
            }
        }
    }

    inner class PickerAdapter : androidx.recyclerview.widget.ListAdapter<PickerItem, RecyclerView.ViewHolder>(PickerItemDiffCallback()) {

        private var accentColor: Int = Color.parseColor("#4DFFFFFF")
        private var accentColorStateList: android.content.res.ColorStateList = android.content.res.ColorStateList.valueOf(accentColor)
        private var forceFreeform: Boolean = false
        private var isLightMode: Boolean = false

        init {
            updateAccentColor()
        }

        fun setIsLightMode(isLight: Boolean) {
            isLightMode = isLight
            updateAccentColor()
            notifyDataSetChanged()
        }

        fun setForceFreeform(force: Boolean) {
            forceFreeform = force
        }

        fun updateAccentColor() {
            accentColor = try {
                if (panelPrefs.useCustomAccent) {
                    Color.parseColor(panelPrefs.accentColor)
                } else {
                    if (isLightMode) Color.parseColor("#4F46E5") else Color.parseColor("#4DFFFFFF")
                }
            } catch (e: Exception) {
                if (isLightMode) Color.parseColor("#4F46E5") else Color.parseColor("#4DFFFFFF")
            }
            accentColorStateList = android.content.res.ColorStateList.valueOf(accentColor)
        }

        fun refreshIcons() {
            notifyDataSetChanged()
        }

        override fun getItemViewType(position: Int): Int {
            return when (getItem(position)) {
                is PickerItem.App -> VIEW_TYPE_APP
                is PickerItem.Header -> VIEW_TYPE_HEADER
                is PickerItem.Divider -> VIEW_TYPE_DIVIDER
            }
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return when (viewType) {
                VIEW_TYPE_HEADER -> {
                    val view = inflater.inflate(R.layout.item_picker_section_header, parent, false)
                    HeaderViewHolder(view)
                }
                VIEW_TYPE_DIVIDER -> {
                    val view = inflater.inflate(R.layout.item_picker_divider, parent, false)
                    DividerViewHolder(view)
                }
                else -> {
                    val layoutId = if (panelPrefs.uiTheme == PanelPreferences.THEME_RICH) {
                        R.layout.item_picker_app_rich
                    } else {
                        R.layout.item_picker_app_modern
                    }
                    val view = inflater.inflate(layoutId, parent, false)
                    PickerViewHolder(view)
                }
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (holder) {
                is HeaderViewHolder -> {
                    val headerItem = getItem(position) as PickerItem.Header
                    holder.tvTitle.text = headerItem.title
                    holder.tvTitle.setTextColor(if (isLightMode) Color.parseColor("#475569") else Color.parseColor("#99FFFFFF"))
                    if (headerItem.actionText != null && headerItem.onAction != null) {
                        holder.btnAction.visibility = View.VISIBLE
                        holder.btnAction.text = headerItem.actionText
                        holder.btnAction.setTextColor(if (isLightMode) Color.parseColor("#64748B") else Color.parseColor("#66FFFFFF"))
                        holder.btnAction.backgroundTintList = android.content.res.ColorStateList.valueOf(
                            if (isLightMode) Color.parseColor("#12000000") else Color.parseColor("#1AFFFFFF")
                        )
                        holder.btnAction.setOnClickListener { headerItem.onAction.invoke() }
                    } else {
                        holder.btnAction.visibility = View.GONE
                    }
                }
                is DividerViewHolder -> {
                    // Divider line layout
                }
                is PickerViewHolder -> {
                    val appItem = getItem(position) as PickerItem.App
                    val app = appItem.app
                    val scale = gridStore.scale // the size the pinned grid really uses
                    val isRich = panelPrefs.uiTheme == PanelPreferences.THEME_RICH
                    val cols = panelPrefs.pickerColumns

                    val baseIconSize = if (isRich) 48 else (if (cols == 3) 38 else 44)
                    val baseTextSize = if (isRich) 11f else (if (cols == 3) 10f else 11f)
                    val basePkgTextSize = if (isRich) 10f else 9f

                    holder.ivIcon.layoutParams.let { lp ->
                        lp.width = (context.dpToPx(baseIconSize) * scale).toInt()
                        lp.height = (context.dpToPx(baseIconSize) * scale).toInt()
                        holder.ivIcon.layoutParams = lp
                    }
                    holder.tvName.textSize = baseTextSize * scale
                    holder.tvPackage?.textSize = basePkgTextSize * scale

                    val showNames = panelPrefs.showAppNamesDrawer
                    if (showNames) {
                        holder.tvName.visibility = View.VISIBLE
                        if (appItem.matchRanges.isNotEmpty()) {
                            val highlightColor = try {
                                if (panelPrefs.useCustomAccent || isRich) {
                                    Color.parseColor(panelPrefs.accentColor)
                                } else if (isLightMode) {
                                    Color.parseColor("#2563EB")
                                } else {
                                    Color.parseColor("#60A5FA")
                                }
                            } catch (_: Exception) {
                                Color.parseColor("#60A5FA")
                            }
                            val spannable = SpannableString(app.appName)
                            appItem.matchRanges.forEach { range ->
                                val start = range.first.coerceIn(0, app.appName.length)
                                val end = (range.last + 1).coerceIn(start, app.appName.length)
                                if (start < end) {
                                    spannable.setSpan(
                                        ForegroundColorSpan(highlightColor),
                                        start,
                                        end,
                                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                                    )
                                }
                            }
                            holder.tvName.text = spannable
                        } else {
                            holder.tvName.text = app.appName
                        }
                        if (isRich) {
                            holder.tvPackage?.visibility = View.VISIBLE
                            holder.tvPackage?.text = app.packageName
                        } else {
                            holder.tvPackage?.visibility = View.GONE
                        }
                    } else {
                        holder.tvName.visibility = View.GONE
                        holder.tvPackage?.visibility = View.GONE
                    }

                    val textColor = if (isLightMode) Color.parseColor("#1E293B") else Color.WHITE
                    val subTextColor = if (isLightMode) Color.parseColor("#64748B") else Color.parseColor("#B3FFFFFF")
                    holder.tvName.setTextColor(textColor)
                    holder.tvPackage?.setTextColor(subTextColor)

                    Glide.with(holder.itemView.context).clear(holder.ivIcon)
                    Glide.with(holder.itemView.context)
                        .load(AppIconRequest(app.packageName, panelPrefs.appearanceKey))
                        .diskCacheStrategy(DiskCacheStrategy.ALL)
                        .placeholder(android.R.drawable.sym_def_app_icon)
                        .error(android.R.drawable.sym_def_app_icon)
                        .override((120 * scale).toInt(), (120 * scale).toInt())
                        .into(holder.ivIcon)

                    IconShapeHelper.applyShape(holder.ivIcon, panelPrefs.iconShape)
                    bindNotificationBadge(holder, app)

                    holder.itemView.setOnClickListener {
                        val currentPos = holder.bindingAdapterPosition
                        if (currentPos == RecyclerView.NO_POSITION) return@setOnClickListener
                        val currentItem = getItem(currentPos) as? PickerItem.App ?: return@setOnClickListener
                        val currentApp = currentItem.app

                        if (isEditMode) {
                            if (panelPrefs.hapticEnabled) {
                                it.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                            }
                            toggleAppSelection(currentApp, holder.ivCheck)
                        } else {
                            if (panelPrefs.hapticEnabled) {
                                it.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK)
                            }
                            launchApp(currentApp)
                        }
                    }

                    // Same as the pinned panel: hold and drag an app out to split or float it.
                    holder.itemView.setOnLongClickListener {
                        if (isEditMode || !panelPrefs.dragToSplit) return@setOnLongClickListener false
                        val pos = holder.bindingAdapterPosition
                        if (pos == RecyclerView.NO_POSITION) return@setOnLongClickListener false
                        val entry = getItem(pos) as? PickerItem.App ?: return@setOnLongClickListener false
                        if (entry.app.type != AppInfo.Type.APP) return@setOnLongClickListener false
                        if (panelPrefs.hapticEnabled) {
                            it.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                        }
                        val clipData = android.content.ClipData.newPlainText("pkg", entry.app.packageName)
                        val shadow = View.DragShadowBuilder(holder.ivIcon)
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
                            it.startDragAndDrop(clipData, shadow, entry.app.packageName, 0)
                        } else {
                            @Suppress("DEPRECATION")
                            it.startDrag(clipData, shadow, entry.app.packageName, 0)
                        }
                        true
                    }

                    holder.ivCheck.setOnClickListener {
                        val currentPos = holder.bindingAdapterPosition
                        if (currentPos != RecyclerView.NO_POSITION && isEditMode) {
                            val currentItem = getItem(currentPos) as? PickerItem.App ?: return@setOnClickListener
                            if (panelPrefs.hapticEnabled) {
                                it.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                            }
                            toggleAppSelection(currentItem.app, holder.ivCheck)
                        }
                    }

                    val unselectedCheckColor = if (isLightMode) Color.parseColor("#64748B") else Color.parseColor("#B3FFFFFF")
                    val isSelected = panelPrefs.isInPanel(app.identifier)
                    if (isEditMode) {
                        holder.ivCheck.visibility = View.VISIBLE
                        val iconTint = if (isSelected) accentColorStateList else android.content.res.ColorStateList.valueOf(unselectedCheckColor)
                        if (holder.ivCheck is ImageView) {
                            holder.ivCheck.imageTintList = iconTint
                        }
                        holder.ivCheck.rotation = if (isSelected) 45f else 0f
                    } else {
                        holder.ivCheck.visibility = View.GONE
                    }
                }
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int, payloads: List<Any>) {
            if (payloads.isEmpty()) {
                super.onBindViewHolder(holder, position, payloads)
            } else if (holder is PickerViewHolder) {
                val item = getItem(position) as? PickerItem.App ?: return
                val app = item.app
                if (payloads.contains("NOTIF_BADGE")) {
                    bindNotificationBadge(holder, app)
                }
                if (payloads.contains("EDIT_MODE_CHANGE") || payloads.contains("TOGGLE_STATE")) {
                    val unselectedCheckColor = if (isLightMode) Color.parseColor("#64748B") else Color.parseColor("#B3FFFFFF")
                    if (isEditMode) {
                        holder.ivCheck.visibility = View.VISIBLE
                        val isSelected = if (payloads.contains("TOGGLE_STATE")) app.isInPanel else panelPrefs.isInPanel(app.identifier)
                        val iconTint = if (isSelected) accentColorStateList else android.content.res.ColorStateList.valueOf(unselectedCheckColor)
                        if (holder.ivCheck is ImageView) {
                            holder.ivCheck.imageTintList = iconTint
                        }
                        holder.ivCheck.rotation = if (isSelected) 45f else 0f
                    } else {
                        holder.ivCheck.visibility = View.GONE
                    }
                    holder.vHighlight.visibility = View.GONE
                }
            }
        }

        private fun bindNotificationBadge(holder: PickerViewHolder, app: AppInfo) {
            val badgeView = holder.tvNotifBadge ?: return
            if (!panelPrefs.showIconBadges || app.type != AppInfo.Type.APP) {
                badgeView.visibility = View.GONE
                return
            }
            val count = NotificationTrackingService.getNotificationCount(app.packageName)
            if (count <= 0) {
                badgeView.visibility = View.GONE
                return
            }
            badgeView.visibility = View.VISIBLE
            badgeView.text = if (count > 9) "9+" else count.toString()

            val density = context.resources.displayMetrics.density
            val badgeColor = try {
                if (panelPrefs.useCustomAccent) Color.parseColor(panelPrefs.accentColor)
                else Color.parseColor("#EF4444")
            } catch (_: Exception) {
                Color.parseColor("#EF4444")
            }
            val strokeColor = if (isLightMode) Color.WHITE else Color.parseColor("#FF1A1C1E")
            badgeView.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 8f * density
                setColor(badgeColor)
                setStroke((1.5f * density).toInt(), strokeColor)
            }
        }

        private fun toggleAppSelection(app: AppInfo, plusView: View) {
            val newState = !panelPrefs.isInPanel(app.identifier)
            val existing = gridStore.items()
            if (newState && gridStore.grid.free(Cell(0, 0), gridStore.grid.place(existing).values) == null) {
                android.widget.Toast.makeText(context, R.string.grid_no_space, android.widget.Toast.LENGTH_SHORT).show()
                return
            }
            app.isInPanel = newState
            onToggleApp?.invoke(app, newState)

            plusView.animate()
                .rotation(if (newState) 45f else 0f)
                .setDuration(320)
                .setInterpolator(androidx.interpolator.view.animation.FastOutSlowInInterpolator())
                .start()

            if (plusView is ImageView) {
                val tint = if (newState) accentColorStateList
                           else android.content.res.ColorStateList.valueOf(Color.parseColor("#B3FFFFFF"))
                plusView.imageTintList = tint
            }

            // The same shortcut may appear in both recommendations and the full list.
            currentList.forEachIndexed { index, entry ->
                if (entry is PickerItem.App && entry.app.identifier == app.identifier) {
                    entry.app.isInPanel = newState
                    notifyItemChanged(index, "TOGGLE_STATE")
                }
            }
        }

        fun launchFirstItem(): Boolean {
            if (widgetsVisible || isEditMode) return false
            val firstAppItem = currentList.filterIsInstance<PickerItem.App>().firstOrNull() ?: return false
            launchApp(firstAppItem.app)
            return true
        }

        fun launchApp(app: AppInfo) {
            panelPrefs.recordAppLaunch(app.packageName)
            val index = currentList.indexOfFirst { it is PickerItem.App && it.app.identifier == app.identifier }
            if (index != -1) {
                rvPickerGrid.findViewHolderForAdapterPosition(index)?.itemView?.let {
                    SpringAnimator.scalePulse(it)
                }
            }
            
            val intent = if (app.intentUri != null) {
                try {
                    android.content.Intent.parseUri(app.intentUri, android.content.Intent.URI_INTENT_SCHEME)
                } catch (e: Exception) {
                    context.packageManager.getLaunchIntentForPackage(app.packageName)
                }
            } else {
                context.packageManager.getLaunchIntentForPackage(app.packageName)
            }

            if (intent != null) {
                intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                
                val shouldFreeform = forceFreeform || (panelPrefs.freeformEnabled && context.isFreeformEnabled())
                
                if (shouldFreeform && context.isFreeformEnabled() && app.type != AppInfo.Type.SHORTCUT) {
                    launchFreeform(intent)
                } else {
                    context.startActivity(intent)
                }
            }
            onAppLaunched?.invoke()
        }

        private fun launchFreeform(intent: android.content.Intent) {
            SplitScreenHelper.launchFreeform(context, intent)
        }
    }

    sealed class PickerItem(open val id: String) {
        data class Header(
            val title: String,
            val actionText: String? = null,
            val onAction: (() -> Unit)? = null
        ) : PickerItem("header_$title")

        data class Divider(
            val dividerId: String
        ) : PickerItem("divider_$dividerId")

        data class App(
            val app: AppInfo,
            val isRecommended: Boolean = false,
            val matchRanges: List<IntRange> = emptyList()
        ) : PickerItem(if (isRecommended) "rec_${app.identifier}" else app.identifier)
    }

    private class PickerItemDiffCallback : androidx.recyclerview.widget.DiffUtil.ItemCallback<PickerItem>() {
        override fun areItemsTheSame(oldItem: PickerItem, newItem: PickerItem): Boolean {
            return oldItem.id == newItem.id
        }

        override fun areContentsTheSame(oldItem: PickerItem, newItem: PickerItem): Boolean {
            return when {
                oldItem is PickerItem.App && newItem is PickerItem.App -> {
                    oldItem.app.appName == newItem.app.appName &&
                    oldItem.app.isInPanel == newItem.app.isInPanel &&
                    oldItem.isRecommended == newItem.isRecommended &&
                    oldItem.matchRanges == newItem.matchRanges
                }
                oldItem is PickerItem.Header && newItem is PickerItem.Header -> {
                    oldItem.title == newItem.title && oldItem.actionText == newItem.actionText
                }
                oldItem is PickerItem.Divider && newItem is PickerItem.Divider -> true
                else -> false
            }
        }
    }

    private class AppDiffCallback : androidx.recyclerview.widget.DiffUtil.ItemCallback<AppInfo>() {
        override fun areItemsTheSame(oldItem: AppInfo, newItem: AppInfo): Boolean {
            return oldItem.identifier == newItem.identifier
        }

        override fun areContentsTheSame(oldItem: AppInfo, newItem: AppInfo): Boolean {
            return oldItem.appName == newItem.appName &&
                   oldItem.isInPanel == newItem.isInPanel
        }
    }

    inner class PickerViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val ivIcon: ImageView = view.findViewById(R.id.ivPickerAppIcon)
        val tvName: TextView = view.findViewById(R.id.tvPickerAppName)
        val ivCheck: View = view.findViewById(R.id.ivPickerCheck)
        val vHighlight: View = view.findViewById(R.id.vPickerBgHighlight)
        val tvPackage: TextView? = view.findViewById(R.id.tvPickerPackageName)
        val tvNotifBadge: TextView? = view.findViewById(R.id.tvNotifBadge)
    }

    inner class HeaderViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvTitle: TextView = view.findViewById(R.id.tvSectionTitle)
        val btnAction: TextView = view.findViewById(R.id.btnSectionAction)
    }

    inner class DividerViewHolder(view: View) : RecyclerView.ViewHolder(view)
}
