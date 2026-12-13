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
            binding.progressLoading.visibility = View.GONE
            updateCounts()
            applyFilters()
        }
    }

    private fun updateCounts() {
        val pinnedCount = panelPrefs.getPanelApps().size
        binding.tvPinnedCountBadge.text = getString(R.string.picker_pinned_badge, pinnedCount)
        binding.chipFilterAll.text = getString(R.string.picker_chip_all, allApps.size)
        binding.chipFilterPinned.text = getString(R.string.picker_chip_pinned, pinnedCount)
    }

    private fun applyFilters() {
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
