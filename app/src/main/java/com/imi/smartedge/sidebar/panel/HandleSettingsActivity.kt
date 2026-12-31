package com.imi.smartedge.sidebar.panel

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.transition.ChangeBounds
import android.transition.Fade
import android.transition.TransitionManager
import android.transition.TransitionSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.slider.Slider
import com.imi.smartedge.sidebar.panel.databinding.ActivitySettingsHandleBinding

class HandleSettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsHandleBinding
    private lateinit var panelPrefs: PanelPreferences
    private var isUpdatingToggle = false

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
        binding.featurePillGradient.setCheckedSilently(panelPrefs.pillGradientEnabled)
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
        isUpdatingToggle = true
        binding.togglePillStyle.check(
            if (panelPrefs.pillStyle == PanelPreferences.PILL_STYLE_ARC) R.id.btnPillArc else R.id.btnPillRounded
        )
        isUpdatingToggle = false
    }

    private fun beginSmoothTransition() {
        val transition = TransitionSet().apply {
            ordering = TransitionSet.ORDERING_TOGETHER
            addTransition(ChangeBounds())
            addTransition(Fade())
            duration = 240L
            interpolator = FastOutSlowInInterpolator()
        }
        TransitionManager.beginDelayedTransition(binding.handleContent, transition)
    }

    private fun updatePillColorUI() {
        val useGradient = panelPrefs.pillGradientEnabled
        binding.featurePillColor.visibility = if (useGradient) View.GONE else View.VISIBLE
        binding.layoutPillGradientStops.visibility = if (useGradient) View.VISIBLE else View.GONE

        val color = try {
            Color.parseColor(panelPrefs.pillColor)
        } catch (_: Exception) {
            Color.WHITE
        }
        binding.btnPickPillColor.setCardBackgroundColor(color)
        binding.tvPillColorHex.text = String.format("#%08X", color)

        if (useGradient) {
            renderGradientStopsUI()
        }
    }

    private fun renderGradientStopsUI() {
        val stops = panelPrefs.getPillGradientColorInts().toMutableList()
        val density = resources.displayMetrics.density
        val outlineColor = MaterialColors.getColor(
            binding.root,
            com.google.android.material.R.attr.colorOutlineVariant,
            Color.GRAY
        )
        val primaryColor = MaterialColors.getColor(
            binding.root,
            com.google.android.material.R.attr.colorPrimary,
            Color.BLUE
        )
        val onSurfaceColor = MaterialColors.getColor(
            binding.root,
            com.google.android.material.R.attr.colorOnSurface,
            Color.WHITE
        )

        binding.viewPillGradientBar.background = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            stops.toIntArray()
        ).apply {
            cornerRadius = 6f * density
            setStroke((1f * density).toInt().coerceAtLeast(1), outlineColor)
        }

        val container = binding.rowPillGradientStops
        container.removeAllViews()
        val swatchSize = (36f * density).toInt()
        val gapPx = (10f * density).toInt()

        stops.forEachIndexed { index, stopColor ->
            val wrapper = FrameLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginEnd = gapPx
                }
            }

            val card = MaterialCardView(this).apply {
                layoutParams = FrameLayout.LayoutParams(swatchSize, swatchSize).apply {
                    topMargin = (4f * density).toInt()
                    marginEnd = (4f * density).toInt()
                }
                radius = swatchSize / 2f
                cardElevation = 0f
                strokeWidth = (1.5f * density).toInt().coerceAtLeast(1)
                strokeColor = outlineColor
                setCardBackgroundColor(stopColor)
                setOnClickListener {
                    openColorPicker(stopColor) { picked ->
                        val updated = panelPrefs.getPillGradientColorInts().toMutableList()
                        if (index in updated.indices) {
                            updated[index] = picked
                            panelPrefs.setPillGradientColorInts(updated)
                            renderGradientStopsUI()
                            applyAndRefreshPreview()
                        }
                    }
                }
            }
            wrapper.addView(card)

            if (stops.size > 2) {
                val badgeSize = (16f * density).toInt()
                val removeBadge = TextView(this).apply {
                    text = "×"
                    gravity = Gravity.CENTER
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                    setTextColor(Color.WHITE)
                    includeFontPadding = false
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.parseColor("#DD1F2937"))
                        setStroke((1f * density).toInt().coerceAtLeast(1), Color.WHITE)
                    }
                    layoutParams = FrameLayout.LayoutParams(badgeSize, badgeSize, Gravity.TOP or Gravity.END)
                    setOnClickListener {
                        val updated = panelPrefs.getPillGradientColorInts().toMutableList()
                        if (updated.size > 2 && index in updated.indices) {
                            updated.removeAt(index)
                            panelPrefs.setPillGradientColorInts(updated)
                            renderGradientStopsUI()
                            applyAndRefreshPreview()
                        }
                    }
                }
                wrapper.addView(removeBadge)
            }

            container.addView(wrapper)
        }

        if (stops.size < 5) {
            val addBtn = MaterialCardView(this).apply {
                layoutParams = LinearLayout.LayoutParams(swatchSize, swatchSize).apply {
                    topMargin = (4f * density).toInt()
                }
                radius = swatchSize / 2f
                cardElevation = 0f
                strokeWidth = (1.5f * density).toInt().coerceAtLeast(1)
                strokeColor = primaryColor
                setCardBackgroundColor(Color.TRANSPARENT)
                contentDescription = getString(R.string.pill_gradient_add_stop)
                addView(TextView(this@HandleSettingsActivity).apply {
                    text = "+"
                    gravity = Gravity.CENTER
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                    setTextColor(onSurfaceColor)
                    layoutParams = FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    )
                })
                setOnClickListener {
                    val defaultNext = stops.lastOrNull() ?: Color.parseColor("#FF1E3A8A")
                    openColorPicker(defaultNext) { picked ->
                        val updated = panelPrefs.getPillGradientColorInts().toMutableList()
                        if (updated.size < 5) {
                            updated.add(picked)
                            panelPrefs.setPillGradientColorInts(updated)
                            renderGradientStopsUI()
                            applyAndRefreshPreview()
                        }
                    }
                }
            }
            container.addView(addBtn)
        }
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

        binding.togglePillStyle.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked || isUpdatingToggle) return@addOnButtonCheckedListener
            val newStyle = if (checkedId == R.id.btnPillArc) {
                PanelPreferences.PILL_STYLE_ARC
            } else {
                PanelPreferences.PILL_STYLE_ROUNDED
            }
            if (panelPrefs.pillStyle != newStyle) {
                panelPrefs.pillStyle = newStyle
                applyAndRefreshPreview()
            }
        }

        binding.featurePillGradient.setOnCheckedChangeListener { isChecked ->
            panelPrefs.pillGradientEnabled = isChecked
            beginSmoothTransition()
            updatePillColorUI()
            applyAndRefreshPreview()
        }

        binding.btnResetPillGradient.setOnClickListener {
            panelPrefs.pillGradientColors = PanelPreferences.DEFAULT_PILL_GRADIENT_COLORS
            renderGradientStopsUI()
            applyAndRefreshPreview()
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
        notifyFloatingPanelRefresh()
    }
}
