package com.imi.smartedge.sidebar.panel

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.slider.Slider
import com.imi.smartedge.sidebar.panel.databinding.ActivitySettingsHandleBinding

class HandleSettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsHandleBinding
    private lateinit var panelPrefs: PanelPreferences

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsHandleBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { onBackPressedDispatcher.onBackPressed() }

        panelPrefs = PanelPreferences(this)

        loadCurrentSettings()
        setupListeners()
        handleDeepLink()
    }

    override fun onResume() {
        super.onResume()
        loadCurrentSettings()
    }

    private fun handleDeepLink() {
        val targetId = intent.getStringExtra(SettingsMainActivity.EXTRA_SCROLL_TO) ?: return
        val viewId = resources.getIdentifier(targetId, "id", packageName)
        if (viewId != 0) {
            val targetView = findViewById<View>(viewId)
            targetView?.let { binding.handleScrollView.scrollToTargetView(it) }
        }
    }

    private fun loadCurrentSettings() {
        binding.featureShowPill.setCheckedSilently(panelPrefs.showPill)
        binding.featureAutoFade.setCheckedSilently(panelPrefs.handleAutoFade)
        updatePillStyleUI()
        updatePillColorUI()

        binding.featureOpacity.setValueSilently(panelPrefs.panelOpacity.toFloat())
        binding.featureThickness.setValueSilently(panelPrefs.pillWidth.toFloat())
        binding.featureTriggerWidth.setValueSilently(panelPrefs.handleWidth.toFloat())
        binding.featureHandleHeight.setValueSilently(panelPrefs.handleHeight.toFloat())

        val offset = panelPrefs.handleVerticalOffset.toFloat().coerceIn(-500f, 500f)
        binding.featureVpos.setValueSilently(offset)

        binding.previewHandle.refreshPreview()
    }

    private fun updatePillStyleUI() {
        binding.featurePillStyle.trailingText =
            if (panelPrefs.pillStyle == PanelPreferences.PILL_STYLE_ARC) "Curved Arc" else "Modern Rounded"
    }

    private fun updatePillColorUI() {
        val color = try {
            Color.parseColor(panelPrefs.pillColor)
        } catch (_: Exception) {
            Color.WHITE
        }
        binding.btnPickPillColor.setCardBackgroundColor(color)
        binding.tvPillColorHex.text = String.format("#%08X", color)
    }

    private fun setupListeners() {
        binding.featureShowPill.setOnCheckedChangeListener { isChecked ->
            panelPrefs.showPill = isChecked
            applyAndRefreshPreview()
        }

        binding.featureAutoFade.setOnCheckedChangeListener { isChecked ->
            panelPrefs.handleAutoFade = isChecked
            applyAndRefreshPreview()
        }

        binding.featurePillStyle.setOnClickListener {
            showSelectionSheet(
                title = "Pill Style",
                headerIconRes = R.drawable.ic_row_palette,
                options = listOf(
                    SelectionOption(
                        PanelPreferences.PILL_STYLE_ROUNDED,
                        "Modern Rounded (Default)",
                        "Clean floating vertical bar along the screen edge"
                    ),
                    SelectionOption(
                        PanelPreferences.PILL_STYLE_ARC,
                        "Curved Arc (QuickBall)",
                        "Curved edge silhouette with subtle ambient glow"
                    )
                ),
                selectedValue = panelPrefs.pillStyle
            ) { selected ->
                panelPrefs.pillStyle = selected.value
                updatePillStyleUI()
                applyAndRefreshPreview()
            }
        }

        val openPillColorPicker = {
            val currentColor = try {
                Color.parseColor(panelPrefs.pillColor)
            } catch (_: Exception) {
                Color.WHITE
            }
            openColorPicker(currentColor) { color ->
                panelPrefs.pillColor = String.format("#%08X", color)
                updatePillColorUI()
                applyAndRefreshPreview()
            }
        }
        binding.featurePillColor.setOnClickListener { openPillColorPicker() }
        binding.btnPickPillColor.setOnClickListener { openPillColorPicker() }

        binding.btnResetPillColor.setOnClickListener {
            panelPrefs.pillColor = PanelPreferences.DEFAULT_PILL_COLOR
            updatePillColorUI()
            applyAndRefreshPreview()
        }

        bindSliderRow(binding.featureOpacity, PanelPreferences.DEFAULT_OPACITY) { opacity ->
            panelPrefs.panelOpacity = opacity
        }
        bindSliderRow(binding.featureThickness, PanelPreferences.DEFAULT_PILL_WIDTH) { thickness ->
            panelPrefs.pillWidth = thickness
        }
        bindSliderRow(binding.featureTriggerWidth, PanelPreferences.DEFAULT_HANDLE_WIDTH) { triggerWidth ->
            panelPrefs.handleWidth = triggerWidth
        }
        bindSliderRow(binding.featureHandleHeight, PanelPreferences.DEFAULT_HANDLE_HEIGHT) { height ->
            panelPrefs.handleHeight = height
        }
        bindSliderRow(binding.featureVpos, PanelPreferences.DEFAULT_HANDLE_OFFSET) { offsetDp ->
            panelPrefs.handleVerticalOffset = offsetDp
            syncHandleFraction(offsetDp)
        }
    }

    private fun bindSliderRow(row: SettingsSliderRow, defaultVal: Int, onValueChanged: (Int) -> Unit) {
        row.setOnSliderChangeListener { value, fromUser ->
            if (fromUser) {
                onValueChanged(kotlin.math.round(value).toInt())
                binding.previewHandle.refreshPreview()
            }
        }
        row.setOnResetClickListener {
            onValueChanged(defaultVal)
            row.setValueSilently(defaultVal.toFloat())
            applyAndRefreshPreview()
        }
        row.slider.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: Slider) {}
            override fun onStopTrackingTouch(slider: Slider) {
                applyOnly()
            }
        })
    }

    private fun syncHandleFraction(offsetDp: Int) {
        val screenH = resources.displayMetrics.heightPixels
        if (screenH <= 0) return
        val offsetPx = offsetDp * resources.displayMetrics.density
        val fraction = (offsetPx / screenH + 0.5f).coerceIn(0.05f, 0.95f)
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        if (isLandscape) {
            panelPrefs.handleYFractionLandscape = fraction
        } else {
            panelPrefs.handleYFraction = fraction
        }
    }

    private fun applyAndRefreshPreview() {
        binding.previewHandle.refreshPreview()
        applyOnly()
    }

    private fun applyOnly() {
        val intent = Intent(this, FloatingPanelService::class.java).apply {
            action = FloatingPanelService.ACTION_REFRESH
        }
        startService(intent)
    }
}
