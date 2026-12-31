package com.imi.smartedge.sidebar.panel

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.google.android.material.card.MaterialCardView
import com.google.android.material.materialswitch.MaterialSwitch
import com.imi.smartedge.sidebar.panel.databinding.ActivityAppPickerM3Binding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Full-screen Material 3 activity to pin/unpin apps in the side panel.
 * Opens from MainActivity -> Pinned Apps or Appearance/Settings.
 */
class AppPickerActivity : AppCompatActivity() {

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase))
    }

    private lateinit var binding: ActivityAppPickerM3Binding
    private lateinit var panelPrefs: PanelPreferences
    private lateinit var pickerAdapter: AppPickerAdapter

    private var allApps: List<AppInfo> = emptyList()
    private var showPinnedOnly: Boolean = false
    private var showWidgets: Boolean = false
    private var appsLoaded = false
    private val widgetAdapter by lazy { WidgetAdapter() }
    private val widgetHost by lazy { android.appwidget.AppWidgetHost(applicationContext, PANEL_HOST_ID) }
    private val widgetManager by lazy { android.appwidget.AppWidgetManager.getInstance(this) }
    private val gridStore by lazy { PanelGridStore(this) }
    private var currentQuery: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAppPickerM3Binding.inflate(layoutInflater)
        setContentView(binding.root)

        panelPrefs = PanelPreferences(this)

        binding.toolbar.setNavigationOnClickListener { finish() }

        pickerAdapter = AppPickerAdapter { app, isChecked ->
            if (isChecked) panelPrefs.addApp(app.identifier)
            else panelPrefs.removeApp(app.identifier)
            updateCounts()
            notifyPanelRefresh()
            if (showPinnedOnly && !isChecked) {
                applyFilters()
            }
        }

        binding.rvAllApps.apply {
            layoutManager = LinearLayoutManager(this@AppPickerActivity)
            adapter = pickerAdapter
            itemAnimator = null
        }

        setupSearch()
        setupFilters()

        binding.btnDone.setOnClickListener { finish() }

        loadApps()
    }

    private fun setupSearch() {
        binding.etAppSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                currentQuery = s?.toString().orEmpty()
                binding.btnClearSearch.visibility = if (currentQuery.isEmpty()) View.GONE else View.VISIBLE
                applyFilters()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        binding.btnClearSearch.setOnClickListener {
            binding.etAppSearch.setText("")
        }

        binding.etAppSearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                imm.hideSoftInputFromWindow(binding.etAppSearch.windowToken, 0)
                true
            } else {
                false
            }
        }
    }

    private fun setupFilters() {
        binding.chipGroupFilter.setOnCheckedStateChangeListener { _, checkedIds ->
            showPinnedOnly = checkedIds.firstOrNull() == R.id.chipFilterPinned
            showWidgets = checkedIds.firstOrNull() == R.id.chipFilterWidgets
            binding.rvAllApps.adapter = if (showWidgets) widgetAdapter else pickerAdapter
            // Switching tabs never waits: each tab shows its own loading state.
            if (!showWidgets) binding.progressLoading.visibility = if (appsLoaded) View.GONE else View.VISIBLE
            applyFilters()
        }
    }

    override fun onResume() {
        super.onResume()
        updateCounts()
        if (::pickerAdapter.isInitialized) {
            pickerAdapter.notifyDataSetChanged()
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressedDispatcher.onBackPressed()
        return true
    }

    private fun loadApps() {
        binding.progressLoading.visibility = View.VISIBLE
        lifecycleScope.launch {
            val apps = withContext(Dispatchers.IO) {
                AppRepository(this@AppPickerActivity).getAllApps()
            }
            // Sort pinned apps first initially so the user immediately sees current pins
            allApps = apps.sortedWith(
                compareByDescending<AppInfo> { panelPrefs.isInPanel(it.identifier) }
                    .thenBy { it.appName.lowercase() }
            )
            appsLoaded = true
            if (!showWidgets || widgetCatalog != null) binding.progressLoading.visibility = View.GONE
            updateCounts()
            applyFilters()
        }
    }

    private fun updateCounts() {
        val pinnedCount = panelPrefs.getPanelApps().size
        binding.tvPinnedCountBadge.text = getString(R.string.picker_pinned_badge, pinnedCount)
        binding.chipFilterAll.text = getString(R.string.picker_chip_all, allApps.size)
        binding.chipFilterPinned.text = getString(R.string.picker_chip_pinned, pinnedCount)
        binding.chipFilterWidgets.text =
            getString(R.string.picker_chip_widgets, gridStore.items().count { it.widgetId != null })
    }

    private fun applyFilters() {
        if (showWidgets) {
            applyWidgetFilter()
            return
        }
        val trimmed = currentQuery.trim()
        val filtered = allApps.filter { app ->
            val matchesPinned = !showPinnedOnly || panelPrefs.isInPanel(app.identifier)
            val matchesQuery = trimmed.isEmpty() ||
                app.appName.contains(trimmed, ignoreCase = true) ||
                app.packageName.contains(trimmed, ignoreCase = true)
            matchesPinned && matchesQuery
        }
        pickerAdapter.submitList(filtered)

        val isEmpty = filtered.isEmpty() && binding.progressLoading.visibility != View.VISIBLE
        binding.layoutEmpty.visibility = if (isEmpty) View.VISIBLE else View.GONE
        if (isEmpty) {
            binding.tvEmptyTitle.setText(
                if (showPinnedOnly && trimmed.isEmpty()) R.string.picker_empty_pinned
                else R.string.picker_empty_title
            )
        }
    }

    /** One row of the Widgets tab: a widget on the panel, or a provider that can be added. */
    private class WidgetRow(
        val info: android.appwidget.AppWidgetProviderInfo,
        val label: String,
        val app: String,
        val image: android.graphics.drawable.Drawable?,
        val widgetId: Int?
    )

    /** Every widget the apps offer, read off the main thread once; null until loaded. */
    private var widgetCatalog: List<WidgetRow>? = null
    private var widgetLoad: kotlinx.coroutines.Job? = null

    private fun loadWidgetCatalog(): List<WidgetRow> {
        val pm = packageManager
        return widgetManager.installedProviders.mapNotNull { info ->
            runCatching {
                val app = runCatching {
                    pm.getApplicationLabel(pm.getApplicationInfo(info.provider.packageName, 0)).toString()
                }.getOrDefault(info.provider.packageName)
                WidgetRow(
                    info,
                    info.loadLabel(pm),
                    app,
                    info.loadPreviewImage(this, 0) ?: info.loadIcon(this, 0),
                    null
                )
            }.getOrNull()
        }.sortedBy { it.label.lowercase() }
    }

    /** Widgets on the panel first, then every widget the apps offer, like the pinned apps list. */
    private fun applyWidgetFilter() {
        val catalog = widgetCatalog
        if (catalog == null) {
            // The tab shows at once with a spinner; the list fills in when loaded.
            widgetAdapter.submit(emptyList())
            binding.layoutEmpty.visibility = View.GONE
            binding.progressLoading.visibility = View.VISIBLE
            if (widgetLoad?.isActive != true) {
                widgetLoad = lifecycleScope.launch {
                    widgetCatalog = withContext(Dispatchers.IO) { loadWidgetCatalog() }
                    if (showWidgets) {
                        binding.progressLoading.visibility = View.GONE
                        applyWidgetFilter()
                    }
                }
            }
            return
        }
        val trimmed = currentQuery.trim()
        val byProvider = catalog.associateBy { it.info.provider }
        val added = gridStore.items().mapNotNull { item ->
            val id = item.widgetId ?: return@mapNotNull null
            val info = widgetManager.getAppWidgetInfo(id) ?: return@mapNotNull null
            val base = byProvider[info.provider]
            WidgetRow(
                info,
                base?.label ?: info.provider.className,
                base?.app ?: info.provider.packageName,
                base?.image,
                id
            )
        }
        val rows = (added + catalog).filter {
            trimmed.isEmpty() || it.label.contains(trimmed, true) || it.app.contains(trimmed, true)
        }
        widgetAdapter.submit(rows)
        binding.layoutEmpty.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
        if (rows.isEmpty()) binding.tvEmptyTitle.setText(R.string.picker_empty_title)
    }

    /** Adds a widget to the first free cell of the panel. No system widget picker is shown. */
    private fun addWidget(info: android.appwidget.AppWidgetProviderInfo) {
        val receiver = object : android.os.ResultReceiver(android.os.Handler(mainLooper)) {
            override fun onReceiveResult(resultCode: Int, data: Bundle?) {
                notifyPanelRefresh()
                updateCounts()
                if (showWidgets) applyWidgetFilter()
            }
        }
        if (!WidgetBindActivity.add(this, widgetHost, info, receiver)) {
            updateCounts()
            if (showWidgets) applyWidgetFilter()
        }
    }

    private fun removeWidget(id: Int) {
        widgetHost.deleteAppWidgetId(id)
        gridStore.save(gridStore.items().filter { it.widgetId != id })
        notifyPanelRefresh()
        updateCounts()
        applyWidgetFilter()
    }

    private inner class WidgetAdapter : RecyclerView.Adapter<WidgetAdapter.Holder>() {
        private var rows = emptyList<WidgetRow>()

        inner class Holder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            val card: MaterialCardView = itemView.findViewById(R.id.cardAppItem)
            val ivIcon: ImageView = itemView.findViewById(R.id.ivPickerIcon)
            val tvName: TextView = itemView.findViewById(R.id.tvPickerName)
            val tvPkg: TextView = itemView.findViewById(R.id.tvPickerPkg)
            val switchInPanel: MaterialSwitch = itemView.findViewById(R.id.switchInPanel)
            val btnAction: ImageView = itemView.findViewById(R.id.btnRowAction)
        }

        @android.annotation.SuppressLint("NotifyDataSetChanged")
        fun submit(list: List<WidgetRow>) {
            rows = list
            notifyDataSetChanged()
        }

        override fun getItemCount() = rows.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_app_picker_m3, parent, false))

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val row = rows[position]
            val size = gridStore.bounds(row.info).home
            holder.tvName.text = row.label
            holder.tvPkg.text = "${row.app} · ${size.w}×${size.h}"
            Glide.with(this@AppPickerActivity).clear(holder.ivIcon)
            holder.ivIcon.setImageDrawable(row.image)
            // A widget can be added more than once, so rows show plus (add a copy) or minus
            // (remove this copy) instead of an on/off switch.
            val id = row.widgetId
            pickerAdapter.styleCard(holder.card, id != null)
            holder.switchInPanel.setOnCheckedChangeListener(null)
            holder.switchInPanel.visibility = View.GONE
            holder.btnAction.visibility = View.VISIBLE
            holder.btnAction.setImageResource(if (id != null) R.drawable.ic_minus else R.drawable.ic_plus)
            holder.btnAction.contentDescription =
                getString(if (id != null) R.string.grid_menu_remove else R.string.grid_widget_add)
            val action = View.OnClickListener {
                if (id != null) removeWidget(id) else addWidget(row.info)
            }
            holder.btnAction.setOnClickListener(action)
            holder.card.setOnClickListener(action)
        }
    }

    private fun notifyPanelRefresh() {
        if (FloatingPanelService.isRunning) {
            val intent = Intent(this, FloatingPanelService::class.java).apply {
                action = FloatingPanelService.ACTION_REFRESH
            }
            startService(intent)
        }
    }

    private fun resolveAttrColor(attr: Int): Int {
        val tv = TypedValue()
        theme.resolveAttribute(attr, tv, true)
        return tv.data
    }

    // ── Inner Adapter ────────────────────────────────────────────────────────

    inner class AppPickerAdapter(
        private val onToggle: (AppInfo, Boolean) -> Unit
    ) : ListAdapter<AppInfo, AppPickerAdapter.PickerViewHolder>(Diff) {

        inner class PickerViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            val card: MaterialCardView = itemView.findViewById(R.id.cardAppItem)
            val ivIcon: ImageView = itemView.findViewById(R.id.ivPickerIcon)
            val tvName: TextView = itemView.findViewById(R.id.tvPickerName)
            val tvPkg: TextView = itemView.findViewById(R.id.tvPickerPkg)
            val switchInPanel: MaterialSwitch = itemView.findViewById(R.id.switchInPanel)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            PickerViewHolder(
                LayoutInflater.from(parent.context)
                    .inflate(R.layout.item_app_picker_m3, parent, false)
            )

        override fun onBindViewHolder(holder: PickerViewHolder, position: Int) {
            val app = getItem(position)
            val scale = panelPrefs.scaleFactor.coerceIn(0.85f, 1.25f)
            val baseIconSize = 44

            holder.ivIcon.layoutParams.let { lp ->
                lp.width = (resources.displayMetrics.density * baseIconSize * scale).toInt()
                lp.height = (resources.displayMetrics.density * baseIconSize * scale).toInt()
                holder.ivIcon.layoutParams = lp
            }

            Glide.with(this@AppPickerActivity).clear(holder.ivIcon)
            Glide.with(this@AppPickerActivity)
                .load(AppIconRequest(app.packageName, panelPrefs.appearanceKey))
                .diskCacheStrategy(DiskCacheStrategy.ALL)
                .placeholder(android.R.drawable.sym_def_app_icon)
                .error(android.R.drawable.sym_def_app_icon)
                .override((120 * scale).toInt(), (120 * scale).toInt())
                .into(holder.ivIcon)
            IconShapeHelper.applyShape(holder.ivIcon, panelPrefs.iconShape)

            holder.tvName.text = app.appName
            holder.tvPkg.text = app.packageName

            val isPinned = panelPrefs.isInPanel(app.identifier)
            applyCardStyle(holder.card, isPinned)

            holder.switchInPanel.visibility = View.VISIBLE
            holder.switchInPanel.setOnCheckedChangeListener(null)
            holder.switchInPanel.isChecked = isPinned
            holder.switchInPanel.setOnCheckedChangeListener { _, checked ->
                applyCardStyle(holder.card, checked)
                onToggle(app, checked)
            }

            holder.card.setOnClickListener {
                holder.switchInPanel.toggle()
            }
        }

        fun styleCard(card: MaterialCardView, isPinned: Boolean) = applyCardStyle(card, isPinned)

        private fun applyCardStyle(card: MaterialCardView, isPinned: Boolean) {
            val density = resources.displayMetrics.density
            if (isPinned) {
                card.setCardBackgroundColor(resolveAttrColor(com.google.android.material.R.attr.colorSurfaceContainerHigh))
                card.strokeColor = resolveAttrColor(com.google.android.material.R.attr.colorPrimary)
                card.strokeWidth = (1.5f * density).toInt().coerceAtLeast(1)
            } else {
                card.setCardBackgroundColor(resolveAttrColor(com.google.android.material.R.attr.colorSurfaceContainer))
                card.strokeColor = resolveAttrColor(com.google.android.material.R.attr.colorOutlineVariant)
                card.strokeWidth = (1f * density).toInt().coerceAtLeast(1)
            }
        }
    }

    companion object {
        private val Diff = object : DiffUtil.ItemCallback<AppInfo>() {
            override fun areItemsTheSame(oldItem: AppInfo, newItem: AppInfo) =
                oldItem.identifier == newItem.identifier

            override fun areContentsTheSame(oldItem: AppInfo, newItem: AppInfo) =
                oldItem == newItem
        }
    }
}
