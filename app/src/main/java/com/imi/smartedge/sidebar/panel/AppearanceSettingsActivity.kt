package com.imi.smartedge.sidebar.panel

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.ShapeDrawable
import android.graphics.drawable.shapes.OvalShape
import android.os.Build
import android.os.Bundle
import android.text.TextUtils
import android.transition.ChangeBounds
import android.transition.Fade
import android.transition.TransitionManager
import android.transition.TransitionSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.ColorUtils
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.snackbar.Snackbar
import com.imi.smartedge.sidebar.panel.databinding.ActivitySettingsAppearanceBinding

/**
 * Handles all UI styling settings:
 * - Theme & Glass (App theme, UI style, blur, glass sheen, corner radius)
 * - Icons & Colors (Custom accent/bg colors, icon pack, shape, scale, shadows, monochrome, badges, labels)
 * - Panel Layout (Columns, drawer columns, recommended apps, drawer arrow, max heights)
 */
class AppearanceSettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsAppearanceBinding
    private lateinit var panelPrefs: PanelPreferences
    private var isUpdatingToggle = false

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsAppearanceBinding.inflate(layoutInflater)
        setContentView(binding.root)

        panelPrefs = PanelPreferences(this)

        setupToolbar()
        configureSliders()
        loadCurrentSettings()
        setupJumpChips()
        setupListeners()
        handleDeepLink()
    }

    private fun setupToolbar() {
        binding.toolbar.setNavigationOnClickListener { finish() }
    }

    private fun configureSliders() {
        binding.featureIconScale.valueFormatter = { String.format("%.1fx", it) }

        listOf(
            binding.featureBlurIntensity,
            binding.featureRadius,
            binding.featureIconScale,
            binding.featureMaxHeight,
            binding.featurePickerMaxHeight
        ).forEach { it.slider.isTickVisible = false }
    }

    private fun setupJumpChips() {
        binding.chipGroupNav.setOnCheckedStateChangeListener { _, checkedIds ->
            val checkedId = checkedIds.firstOrNull() ?: return@setOnCheckedStateChangeListener
            when (checkedId) {
                R.id.chipAll -> binding.appearanceScrollView.smoothScrollTo(0, 0)
                R.id.chipTheme -> scrollToSection(binding.headerThemeGlass)
                R.id.chipIcons -> scrollToSection(binding.headerIconsColors)
                R.id.chipLayout -> scrollToSection(binding.headerPanelLayout)
            }
        }
    }

    private fun scrollToSection(headerView: View) {
        val rect = Rect()
        headerView.getDrawingRect(rect)
        binding.appearanceScrollView.offsetDescendantRectToMyCoords(headerView, rect)
        val absoluteY = binding.appearanceScrollView.scrollY + rect.top
        val topPadding = (8 * resources.displayMetrics.density).toInt()
        binding.appearanceScrollView.smoothScrollTo(0, (absoluteY - topPadding).coerceAtLeast(0))
    }

    private fun handleDeepLink() {
        val targetId = intent.getStringExtra(SettingsMainActivity.EXTRA_SCROLL_TO) ?: return
        if (targetId == "layout_show_app_names_sidebar" || targetId == "layout_show_app_names_drawer") {
            binding.layoutShowAppNamesSuboptions.visibility = View.VISIBLE
        }
        val resolvedTargetId = if (targetId == "feature_blur_intensity" && !panelPrefs.blurEnabled) {
            "feature_blur"
        } else {
            targetId
        }
        val viewId = resources.getIdentifier(resolvedTargetId, "id", packageName)
        if (viewId != 0) {
            val targetView = findViewById<View>(viewId)
            targetView?.let { binding.appearanceScrollView.scrollToTargetView(it) }
        }
    }

    private fun loadCurrentSettings() {
        // Card 1: Theme & Glass
        isUpdatingToggle = true
        binding.toggleThemeMode.check(
            when (panelPrefs.themeMode) {
                PanelPreferences.MODE_LIGHT -> R.id.btnThemeLight
                PanelPreferences.MODE_DARK -> R.id.btnThemeDark
                else -> R.id.btnThemeAuto
            }
        )
        isUpdatingToggle = false

        val supportsDynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        binding.layoutDynamicColor.visibility = if (supportsDynamic) View.VISIBLE else View.GONE
        binding.featureDynamicColor.setCheckedSilently(panelPrefs.dynamicColorEnabled)
        renderAppAccentPicker()

        binding.layoutUIStyle.trailingText = when (panelPrefs.uiTheme) {
            PanelPreferences.THEME_HYPEROS -> getString(R.string.theme_hyperos)
            PanelPreferences.THEME_REALME -> getString(R.string.theme_realme)
            PanelPreferences.THEME_RICH -> getString(R.string.theme_rich)
            else -> getString(R.string.theme_origin)
        }

        val blurOn = panelPrefs.blurEnabled
        binding.featureBlur.setCheckedSilently(blurOn)
        binding.layoutBlurIntensity.visibility = if (blurOn) View.VISIBLE else View.GONE
        binding.featureBlurIntensity.setValueSilently(panelPrefs.blurAmount.toFloat())
        binding.featureGlassSheen.setCheckedSilently(panelPrefs.wallpaperTintGlass)
        binding.featureHideBg.setCheckedSilently(panelPrefs.hideBackground)
        binding.featureRadius.setValueSilently(panelPrefs.panelCornerRadius.toFloat())

        // Card 2: Icons & Colors
        binding.featureCustomAccent.setCheckedSilently(panelPrefs.useCustomAccent)
        binding.featureCustomBg.setCheckedSilently(panelPrefs.useCustomPanelBg)

        binding.featureAccentColor.alpha = if (panelPrefs.useCustomAccent) 1.0f else 0.5f
        binding.btnResetAccent.isEnabled = panelPrefs.useCustomAccent

        binding.featureBgColor.alpha = if (panelPrefs.useCustomPanelBg) 1.0f else 0.5f
        binding.btnResetBg.isEnabled = panelPrefs.useCustomPanelBg

        val effectiveBgColor = if (!panelPrefs.useCustomPanelBg) {
            PanelThemeHelper.buildPanelStyle(this, panelPrefs).effectiveBgColor
        } else {
            try {
                Color.parseColor(panelPrefs.panelBackgroundColor)
            } catch (e: Exception) {
                Color.parseColor(PanelPreferences.DEFAULT_PANEL_BG)
            }
        }
        val accentColorInt = try {
            Color.parseColor(panelPrefs.accentColor)
        } catch (e: Exception) {
            Color.parseColor(PanelPreferences.DEFAULT_ACCENT_COLOR)
        }

        binding.btnPickAccent.setCardBackgroundColor(accentColorInt)
        binding.btnPickBg.setCardBackgroundColor(effectiveBgColor)

        binding.featureIconPack.trailingText = panelPrefs.iconPackLabel
        renderIconShapePicker()
        binding.featureIconScale.setValueSilently(panelPrefs.scaleFactor)
        binding.featureIconShadow.setCheckedSilently(panelPrefs.iconShadowEnabled)
        binding.featureMonochromeIcons.setCheckedSilently(panelPrefs.monochromeIconsEnabled)
        binding.featureIconBadges.setCheckedSilently(panelPrefs.showIconBadges)

        val masterNames = panelPrefs.showAppNamesMaster
        binding.layoutShowAppNamesMaster.setCheckedSilently(masterNames)
        binding.layoutShowAppNamesSuboptions.visibility = if (masterNames) View.VISIBLE else View.GONE
        binding.layoutShowAppNamesSidebar.setCheckedSilently(panelPrefs.showAppNamesSidebar)
        binding.layoutShowAppNamesDrawer.setCheckedSilently(panelPrefs.showAppNamesDrawerRaw)

        // Card 3: Panel Layout
        binding.featureColumns.trailingText =
            getString(R.string.panel_grid_columns) + ": ${panelPrefs.panelColumns}"
        binding.featurePickerColumns.trailingText =
            getString(R.string.panel_grid_columns) + ": ${panelPrefs.pickerColumns}"
        binding.featureShowRecommended.setCheckedSilently(panelPrefs.showRecommendedApps)
        binding.featureShowBottomArrow.setCheckedSilently(panelPrefs.showBottomArrow)
        binding.featureMaxHeight.setValueSilently(panelPrefs.panelMaxHeight.toFloat())
        binding.featurePickerMaxHeight.setValueSilently(panelPrefs.pickerMaxHeight.toFloat())

        binding.previewAppearance.refreshPreview()
    }

    private fun createExpandTransition(): TransitionSet = TransitionSet().apply {
        ordering = TransitionSet.ORDERING_TOGETHER
        addTransition(ChangeBounds())
        addTransition(Fade())
        duration = 280L
        interpolator = FastOutSlowInInterpolator()
    }

    private fun setupListeners() {
        // Card 1: Theme & Glass
        binding.toggleThemeMode.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked || isUpdatingToggle) return@addOnButtonCheckedListener
            val newMode = when (checkedId) {
                R.id.btnThemeLight -> PanelPreferences.MODE_LIGHT
                R.id.btnThemeDark -> PanelPreferences.MODE_DARK
                else -> PanelPreferences.MODE_SYSTEM
            }
            if (panelPrefs.themeMode != newMode) {
                panelPrefs.themeMode = newMode
                applyAppTheme(this)
            }
        }

        binding.featureDynamicColor.setOnCheckedChangeListener { isChecked ->
            if (panelPrefs.dynamicColorEnabled != isChecked) {
                panelPrefs.dynamicColorEnabled = isChecked
                recreate()
            }
        }

        binding.layoutUIStyle.setOnClickListener {
            showSelectionSheet(
                title = getString(R.string.ui_style_theme),
                headerIconRes = R.drawable.ic_row_palette,
                options = listOf(
                    SelectionOption(PanelPreferences.THEME_ORIGIN, getString(R.string.theme_origin), "Opaque sleek dark rounded card style"),
                    SelectionOption(PanelPreferences.THEME_HYPEROS, getString(R.string.theme_hyperos), "Frosted glass panel with crisp borders"),
                    SelectionOption(PanelPreferences.THEME_REALME, getString(R.string.theme_realme), "Compact floating dock with subtle surface tint"),
                    SelectionOption(PanelPreferences.THEME_RICH, getString(R.string.theme_rich), "Card-rich layout with quick media & system controls")
                ),
                selectedValue = panelPrefs.uiTheme
            ) { selected ->
                panelPrefs.uiTheme = selected.value
                if (panelPrefs.useCustomPanelBg) {
                    panelPrefs.useCustomPanelBg = false
                }
                loadCurrentSettings()
                applyAndRefreshPreview()
            }
        }

        binding.featureBlur.setOnCheckedChangeListener { isChecked ->
            panelPrefs.blurEnabled = isChecked
            TransitionManager.beginDelayedTransition(
                binding.appearanceContentContainer,
                createExpandTransition()
            )
            binding.layoutBlurIntensity.visibility = if (isChecked) View.VISIBLE else View.GONE
            applyAndRefreshPreview()
        }

        binding.featureBlurIntensity.setOnSliderChangeListener { value, fromUser ->
            if (!fromUser) return@setOnSliderChangeListener
            panelPrefs.blurAmount = kotlin.math.round(value).toInt()
            binding.previewAppearance.refreshPreview()
        }
        binding.featureBlurIntensity.setOnStopTrackingTouchListener { applyOnly() }
        binding.featureBlurIntensity.setOnResetClickListener {
            val defaultBlur = PanelPreferences.DEFAULT_BLUR_AMOUNT
            panelPrefs.blurAmount = defaultBlur
            binding.featureBlurIntensity.setValueSilently(defaultBlur.toFloat())
            applyAndRefreshPreview()
        }

        binding.featureGlassSheen.setOnCheckedChangeListener { isChecked ->
            panelPrefs.wallpaperTintGlass = isChecked
            applyAndRefreshPreview()
        }

        binding.featureHideBg.setOnCheckedChangeListener { isChecked ->
            panelPrefs.hideBackground = isChecked
            applyAndRefreshPreview()
        }

        binding.featureRadius.setOnSliderChangeListener { value, fromUser ->
            if (!fromUser) return@setOnSliderChangeListener
            panelPrefs.panelCornerRadius = kotlin.math.round(value).toInt()
            binding.previewAppearance.refreshPreview()
        }
        binding.featureRadius.setOnStopTrackingTouchListener { applyOnly() }
        binding.featureRadius.setOnResetClickListener {
            val defaultRadius = PanelPreferences.DEFAULT_PANEL_RADIUS
            panelPrefs.panelCornerRadius = defaultRadius
            binding.featureRadius.setValueSilently(defaultRadius.toFloat())
            applyAndRefreshPreview()
        }

        // Card 2: Icons & Colors
        binding.featureCustomAccent.setOnCheckedChangeListener { isChecked ->
            panelPrefs.useCustomAccent = isChecked
            val alpha = if (isChecked) 1.0f else 0.5f
            binding.featureAccentColor.animate().alpha(alpha).setDuration(200).start()
            binding.btnResetAccent.isEnabled = isChecked
            applyAndRefreshPreview()
        }

        binding.btnPickAccent.setOnClickListener {
            val currentAccent = try {
                Color.parseColor(panelPrefs.accentColor)
            } catch (e: Exception) {
                Color.parseColor(PanelPreferences.DEFAULT_ACCENT_COLOR)
            }
            openColorPicker(currentAccent) { newColor ->
                val hex = String.format("#%08X", newColor)
                panelPrefs.accentColor = hex
                panelPrefs.useCustomAccent = true
                loadCurrentSettings()
                applyOnly()
            }
        }

        binding.btnResetAccent.setOnClickListener {
            panelPrefs.accentColor = PanelPreferences.DEFAULT_ACCENT_COLOR
            panelPrefs.useCustomAccent = PanelPreferences.DEFAULT_USE_CUSTOM_ACCENT
            loadCurrentSettings()
            applyOnly()
        }

        binding.featureAccentColor.setOnClickListener {
            binding.btnPickAccent.performClick()
        }

        binding.featureCustomBg.setOnCheckedChangeListener { isChecked ->
            panelPrefs.useCustomPanelBg = isChecked
            val alpha = if (isChecked) 1.0f else 0.5f
            binding.featureBgColor.animate().alpha(alpha).setDuration(200).start()
            binding.btnResetBg.isEnabled = isChecked
            loadCurrentSettings()
            applyOnly()
        }

        binding.btnPickBg.setOnClickListener {
            val currentBg = try {
                Color.parseColor(panelPrefs.panelBackgroundColor)
            } catch (e: Exception) {
                Color.parseColor(PanelPreferences.DEFAULT_PANEL_BG)
            }
            openColorPicker(currentBg) { newColor ->
                val hex = String.format("#%08X", newColor)
                panelPrefs.panelBackgroundColor = hex
                panelPrefs.useCustomPanelBg = true
                loadCurrentSettings()
                applyOnly()
            }
        }

        binding.btnResetBg.setOnClickListener {
            panelPrefs.panelBackgroundColor = PanelPreferences.DEFAULT_PANEL_BG
            panelPrefs.useCustomPanelBg = PanelPreferences.DEFAULT_USE_CUSTOM_PANEL_BG
            loadCurrentSettings()
            applyOnly()
        }

        binding.featureBgColor.setOnClickListener {
            binding.btnPickBg.performClick()
        }

        binding.btnResetUIColors.setOnClickListener {
            panelPrefs.resetUIColors()
            loadCurrentSettings()
            applyOnly()
            binding.root.showModernToast(getString(R.string.toast_ui_colors_reset))
        }

        binding.featureIconPack.setOnClickListener {
            IconPackPickerDialog.show(this) {
                binding.featureIconPack.trailingText = panelPrefs.iconPackLabel
                applyAndRefreshPreview()
            }
        }

        binding.featureIconScale.setOnSliderChangeListener { value, fromUser ->
            if (!fromUser) return@setOnSliderChangeListener
            panelPrefs.scaleFactor = (kotlin.math.round(value * 20f) / 20f)
            binding.previewAppearance.refreshPreview()
        }
        binding.featureIconScale.setOnStopTrackingTouchListener { applyOnly() }
        binding.featureIconScale.setOnResetClickListener {
            panelPrefs.scaleFactor = 1.0f
            binding.featureIconScale.setValueSilently(1.0f)
            applyAndRefreshPreview()
        }

        binding.featureIconShadow.setOnCheckedChangeListener { isChecked ->
            panelPrefs.iconShadowEnabled = isChecked
            applyAndRefreshPreview()
        }

        binding.featureMonochromeIcons.setOnCheckedChangeListener { isChecked ->
            panelPrefs.monochromeIconsEnabled = isChecked
            applyAndRefreshPreview()
        }

        binding.featureIconBadges.setOnCheckedChangeListener { isChecked ->
            panelPrefs.showIconBadges = isChecked
            applyAndRefreshPreview()
        }

        binding.layoutShowAppNamesMaster.setOnCheckedChangeListener { isChecked ->
            panelPrefs.showAppNamesMaster = isChecked
            if (isChecked && !panelPrefs.showAppNamesSidebar && !panelPrefs.showAppNamesDrawerRaw) {
                panelPrefs.showAppNamesSidebar = true
                binding.layoutShowAppNamesSidebar.setCheckedSilently(true)
            }
            TransitionManager.beginDelayedTransition(
                binding.appearanceContentContainer,
                createExpandTransition()
            )
            binding.layoutShowAppNamesSuboptions.visibility = if (isChecked) View.VISIBLE else View.GONE
            applyAndRefreshPreview()
        }

        binding.layoutShowAppNamesSidebar.setOnCheckedChangeListener { isChecked ->
            panelPrefs.showAppNamesSidebar = isChecked
            applyAndRefreshPreview()
        }

        binding.layoutShowAppNamesDrawer.setOnCheckedChangeListener { isChecked ->
            panelPrefs.showAppNamesDrawerRaw = isChecked
            applyOnly()
        }

        // Card 3: Panel Layout
        binding.featureColumns.setOnClickListener {
            val store = PanelGridStore(this)
            showGridSettings(R.string.panel_grid_title, store.grid.columns, 1..GRID_MAX_COLUMNS) { columns, hostView ->
                if (!store.resize(columns)) {
                    hostView.showModernToast(getString(R.string.grid_too_narrow), Snackbar.LENGTH_LONG)
                    return@showGridSettings false
                }
                binding.featureColumns.trailingText = getString(R.string.panel_grid_columns) + ": $columns"
                applyAndRefreshPreview()
                true
            }
        }

        binding.featurePickerColumns.setOnClickListener {
            showGridSettings(R.string.picker_grid_title, panelPrefs.pickerColumns, 2..3) { columns, _ ->
                panelPrefs.pickerColumns = columns
                binding.featurePickerColumns.trailingText = getString(R.string.panel_grid_columns) + ": $columns"
                applyAndRefreshPreview()
                true
            }
        }

        binding.featureShowRecommended.setOnCheckedChangeListener { isChecked ->
            panelPrefs.showRecommendedApps = isChecked
            applyOnly()
        }

        binding.featureShowBottomArrow.setOnCheckedChangeListener { isChecked ->
            panelPrefs.showBottomArrow = isChecked
            applyOnly()
        }

        binding.featureMaxHeight.setOnSliderChangeListener { value, fromUser ->
            if (!fromUser) return@setOnSliderChangeListener
            panelPrefs.panelMaxHeight = kotlin.math.round(value).toInt()
        }
        binding.featureMaxHeight.setOnStopTrackingTouchListener { applyOnly() }
        binding.featureMaxHeight.setOnResetClickListener {
            panelPrefs.panelMaxHeight = 350
            binding.featureMaxHeight.setValueSilently(350f)
            applyOnly()
        }

        binding.featurePickerMaxHeight.setOnSliderChangeListener { value, fromUser ->
            if (!fromUser) return@setOnSliderChangeListener
            panelPrefs.pickerMaxHeight = kotlin.math.round(value).toInt()
        }
        binding.featurePickerMaxHeight.setOnStopTrackingTouchListener { applyOnly() }
        binding.featurePickerMaxHeight.setOnResetClickListener {
            panelPrefs.pickerMaxHeight = 450
            binding.featurePickerMaxHeight.setValueSilently(450f)
            applyOnly()
        }
    }

    private fun renderAppAccentPicker() {
        val density = resources.displayMetrics.density
        val isDynamic = panelPrefs.dynamicColorEnabled
        val currentPreset = panelPrefs.appAccentPreset
        val container = binding.containerAppAccentSwatches

        binding.tvAppAccentLabel.text = AppAccentHelper.resolveLabel(panelPrefs)
        container.alpha = if (isDynamic) 0.5f else 1.0f
        container.removeAllViews()

        val colorPrimary = MaterialColors.getColor(binding.root, com.google.android.material.R.attr.colorPrimary, Color.WHITE)
        val colorOutlineVariant = MaterialColors.getColor(binding.root, com.google.android.material.R.attr.colorOutlineVariant, Color.GRAY)

        val outerSize = (29 * density).toInt()
        val innerPad = (2.5f * density).toInt()
        val gap = (4.5f * density).toInt()

        fun addSwatchButton(
            isSelected: Boolean,
            fillDrawable: android.graphics.drawable.Drawable,
            iconRes: Int = 0,
            iconTint: Int = Color.WHITE,
            contentDesc: String,
            onClick: () -> Unit
        ) {
            val outer = FrameLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(outerSize, outerSize).apply {
                    marginEnd = gap
                }
                contentDescription = contentDesc
                isClickable = true
                isFocusable = true
                if (isSelected) {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.TRANSPARENT)
                        setStroke((2.2f * density).toInt(), colorPrimary)
                    }
                    setPadding(innerPad, innerPad, innerPad, innerPad)
                } else {
                    setPadding((1.5f * density).toInt(), (1.5f * density).toInt(), (1.5f * density).toInt(), (1.5f * density).toInt())
                }
            }

            val circle = FrameLayout(this).apply {
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
                background = fillDrawable
            }

            if (iconRes != 0) {
                circle.addView(ImageView(this).apply {
                    layoutParams = FrameLayout.LayoutParams((14 * density).toInt(), (14 * density).toInt(), Gravity.CENTER)
                    setImageResource(iconRes)
                    imageTintList = ColorStateList.valueOf(iconTint)
                })
            }

            outer.addView(circle)
            outer.setOnClickListener { onClick() }
            container.addView(outer)
        }

        AppAccentHelper.PRESETS.forEach { preset ->
            val selected = !isDynamic && currentPreset == preset.key
            val swatchFill = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(preset.swatchColor)
                if (!selected) {
                    setStroke((1 * density).toInt(), ColorUtils.setAlphaComponent(colorOutlineVariant, 160))
                }
            }
            val checkTint = if (ColorUtils.calculateLuminance(preset.swatchColor) > 0.55) Color.BLACK else Color.WHITE
            addSwatchButton(
                isSelected = selected,
                fillDrawable = swatchFill,
                iconRes = if (selected) R.drawable.ic_check else 0,
                iconTint = checkTint,
                contentDesc = preset.label
            ) {
                panelPrefs.dynamicColorEnabled = false
                panelPrefs.appAccentPreset = preset.key
                recreate()
            }
        }

        // Custom color swatch with rainbow wheel ring
        val customSelected = !isDynamic && currentPreset == PanelPreferences.ACCENT_CUSTOM
        val customColor = AppAccentHelper.parseCustomColor(panelPrefs.appAccentCustomHex)
        val rainbowDrawable = ShapeDrawable(OvalShape()).apply {
            paint.isAntiAlias = true
            paint.style = Paint.Style.FILL
            shaderFactory = object : ShapeDrawable.ShaderFactory() {
                override fun resize(width: Int, height: Int): Shader {
                    return SweepGradient(
                        width / 2f,
                        height / 2f,
                        intArrayOf(
                            0xFFFF3B30.toInt(),
                            0xFFFFCC00.toInt(),
                            0xFF34C759.toInt(),
                            0xFF00C7BE.toInt(),
                            0xFF007AFF.toInt(),
                            0xFFAF52DE.toInt(),
                            0xFFFF2D55.toInt(),
                            0xFFFF3B30.toInt()
                        ),
                        null
                    )
                }
            }
        }
        val customFill = if (customSelected) {
            GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(customColor)
            }
        } else {
            rainbowDrawable
        }
        val customIconTint = if (customSelected) {
            if (ColorUtils.calculateLuminance(customColor) > 0.55) Color.BLACK else Color.WHITE
        } else {
            Color.WHITE
        }
        addSwatchButton(
            isSelected = customSelected,
            fillDrawable = customFill,
            iconRes = if (customSelected) R.drawable.ic_check else R.drawable.ic_color_picker_custom,
            iconTint = customIconTint,
            contentDesc = getString(R.string.feature_app_accent_title)
        ) {
            openColorPicker(customColor) { pickedColor ->
                val hex = String.format("#%08X", pickedColor or 0xFF000000.toInt())
                panelPrefs.dynamicColorEnabled = false
                panelPrefs.appAccentCustomHex = hex
                panelPrefs.appAccentPreset = PanelPreferences.ACCENT_CUSTOM
                recreate()
            }
        }
    }

    private fun renderIconShapePicker() {
        val density = resources.displayMetrics.density
        val currentShape = panelPrefs.iconShape
        binding.tvIconShapeValue.text = when (currentShape) {
            PanelPreferences.SHAPE_CIRCLE -> getString(R.string.shape_circle)
            PanelPreferences.SHAPE_SQUARE -> getString(R.string.shape_square)
            PanelPreferences.SHAPE_ROUNDED -> getString(R.string.shape_rounded)
            PanelPreferences.SHAPE_SQUIRCLE -> getString(R.string.shape_squircle)
            else -> getString(R.string.icon_pack_default)
        }

        val colorPrimary = MaterialColors.getColor(binding.root, com.google.android.material.R.attr.colorPrimary, Color.WHITE)
        val colorPrimaryContainer = MaterialColors.getColor(binding.root, com.google.android.material.R.attr.colorPrimaryContainer, Color.DKGRAY)
        val colorSurfaceHigh = MaterialColors.getColor(binding.root, com.google.android.material.R.attr.colorSurfaceContainerHigh, Color.DKGRAY)
        val colorOutlineVariant = MaterialColors.getColor(binding.root, com.google.android.material.R.attr.colorOutlineVariant, Color.GRAY)
        val colorOnSurface = MaterialColors.getColor(binding.root, com.google.android.material.R.attr.colorOnSurface, Color.WHITE)
        val colorOnSurfaceVariant = MaterialColors.getColor(binding.root, com.google.android.material.R.attr.colorOnSurfaceVariant, Color.LTGRAY)

        data class ShapeSpec(val value: String, val shortLabel: String)
        val shapes = listOf(
            ShapeSpec(PanelPreferences.SHAPE_SYSTEM, "Auto"),
            ShapeSpec(PanelPreferences.SHAPE_CIRCLE, getString(R.string.shape_circle)),
            ShapeSpec(PanelPreferences.SHAPE_SQUARE, getString(R.string.shape_square)),
            ShapeSpec(PanelPreferences.SHAPE_ROUNDED, getString(R.string.shape_rounded)),
            ShapeSpec(PanelPreferences.SHAPE_SQUIRCLE, getString(R.string.shape_squircle))
        )

        val container = binding.containerIconShapePicker
        container.removeAllViews()

        val activeBg = ColorUtils.compositeColors(
            ColorUtils.setAlphaComponent(colorPrimaryContainer, 90),
            colorSurfaceHigh
        )
        val rippleAttr = TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackground, rippleAttr, true)

        shapes.forEachIndexed { index, item ->
            val isSelected = item.value == currentShape
            val card = MaterialCardView(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (index > 0) marginStart = (3 * density).toInt()
                    if (index < shapes.lastIndex) marginEnd = (3 * density).toInt()
                }
                radius = 12 * density
                cardElevation = 0f
                setContentPadding(0, 0, 0, 0)
                setCardBackgroundColor(if (isSelected) activeBg else colorSurfaceHigh)
                strokeWidth = ((if (isSelected) 1.5f else 1f) * density).toInt()
                strokeColor = if (isSelected) colorPrimary else ColorUtils.setAlphaComponent(colorOutlineVariant, 150)
                isClickable = true
                isFocusable = true
                if (rippleAttr.resourceId != 0) foreground = getDrawable(rippleAttr.resourceId)
            }

            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding((4 * density).toInt(), (10 * density).toInt(), (4 * density).toInt(), (8 * density).toInt())
            }

            val shapeView = View(this).apply {
                val size = (22 * density).toInt()
                layoutParams = LinearLayout.LayoutParams(size, size).apply {
                    bottomMargin = (6 * density).toInt()
                }
                val tint = if (isSelected) colorPrimary else colorOnSurfaceVariant
                background = GradientDrawable().apply {
                    when (item.value) {
                        PanelPreferences.SHAPE_CIRCLE -> {
                            shape = GradientDrawable.OVAL
                            setColor(ColorUtils.setAlphaComponent(tint, if (isSelected) 70 else 42))
                            setStroke((1.5f * density).toInt(), tint)
                        }
                        PanelPreferences.SHAPE_SQUARE -> {
                            shape = GradientDrawable.RECTANGLE
                            cornerRadius = 2.5f * density
                            setColor(ColorUtils.setAlphaComponent(tint, if (isSelected) 70 else 42))
                            setStroke((1.5f * density).toInt(), tint)
                        }
                        PanelPreferences.SHAPE_ROUNDED -> {
                            shape = GradientDrawable.RECTANGLE
                            cornerRadius = 6f * density
                            setColor(ColorUtils.setAlphaComponent(tint, if (isSelected) 70 else 42))
                            setStroke((1.5f * density).toInt(), tint)
                        }
                        PanelPreferences.SHAPE_SQUIRCLE -> {
                            shape = GradientDrawable.RECTANGLE
                            cornerRadius = 8.5f * density
                            setColor(ColorUtils.setAlphaComponent(tint, if (isSelected) 70 else 42))
                            setStroke((1.5f * density).toInt(), tint)
                        }
                        else -> {
                            shape = GradientDrawable.RECTANGLE
                            cornerRadius = 6f * density
                            setColor(Color.TRANSPARENT)
                            setStroke((1.5f * density).toInt(), tint, 4 * density, 2.5f * density)
                        }
                    }
                }
            }
            col.addView(shapeView)

            col.addView(TextView(this).apply {
                text = item.shortLabel
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                typeface = Typeface.create("sans-serif-medium", if (isSelected) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(if (isSelected) colorOnSurface else colorOnSurfaceVariant)
            })

            card.addView(col)
            card.setOnClickListener {
                if (panelPrefs.iconShape != item.value) {
                    panelPrefs.iconShape = item.value
                    renderIconShapePicker()
                    applyAndRefreshPreview()
                }
            }
            container.addView(card)
        }
    }

    private fun showGridSettings(
        title: Int,
        initial: Int,
        range: IntRange,
        onApply: (columns: Int, toastHost: View) -> Boolean
    ) {
        var columns = initial
        val scaffold = createBottomSheetScaffold(
            title = getString(title),
            headerIconRes = R.drawable.ic_row_grid
        )
        val palette = resolveModalPalette()
        val colorPrimary = resolveM3Color(com.google.android.material.R.attr.colorPrimary)
        val colorOnPrimary = resolveM3Color(com.google.android.material.R.attr.colorOnPrimary)
        val colorOnSurface = resolveM3Color(com.google.android.material.R.attr.colorOnSurface)

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpToPx(6), dpToPx(4), dpToPx(6), dpToPx(2))
        }

        val label = getString(R.string.panel_grid_columns)
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dpToPx(6) }
        }
        headerRow.addView(TextView(this).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(colorOnSurface)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        val valueBadge = TextView(this).apply {
            text = columns.toString()
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(colorPrimary)
            setPadding(dpToPx(10), dpToPx(3), dpToPx(10), dpToPx(3))
            background = GradientDrawable().apply {
                cornerRadius = dpToPx(10).toFloat()
                setColor(palette.selectedBg)
            }
        }
        headerRow.addView(valueBadge)
        body.addView(headerRow)

        val preview = object : View(this) {
            private val outlinePath = android.graphics.Path()
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = colorPrimary
            }
            override fun onDraw(canvas: android.graphics.Canvas) {
                // Width preview: rows are unbounded (the panel scrolls), so show three of them.
                val rows = 3
                val size = minOf(width / columns.toFloat(), height / rows.toFloat())
                val left = (width - columns * size) / 2
                val top = (height - rows * size) / 2
                val radius = size * 0.28f
                outlinePath.rewind()
                outlinePath.addRoundRect(
                    left + 1, top + 1, left + columns * size - 1, top + rows * size - 1,
                    radius, radius, android.graphics.Path.Direction.CW
                )
                canvas.save()
                canvas.clipPath(outlinePath)
                for (y in 0 until rows) for (x in 0 until columns) {
                    val l = left + x * size
                    val t = top + y * size
                    canvas.drawRoundRect(l + 1.5f, t + 1.5f, l + size - 1.5f, t + size - 1.5f, 3f, 3f, paint)
                }
                canvas.restore()
            }
        }

        body.addView(com.google.android.material.slider.Slider(this).apply {
            valueTo = range.last.toFloat()
            valueFrom = range.first.toFloat()
            stepSize = 1f
            value = initial.toFloat()
            contentDescription = label
            addOnChangeListener { _, value, _ ->
                columns = value.toInt()
                valueBadge.text = columns.toString()
                preview.invalidate()
            }
        })

        val previewWell = FrameLayout(this).apply {
            setPadding(dpToPx(12), dpToPx(10), dpToPx(12), dpToPx(10))
            background = GradientDrawable().apply {
                cornerRadius = dpToPx(16).toFloat()
                setColor(palette.wellBg)
                setStroke(dpToPx(1).coerceAtLeast(1), palette.optionStroke)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dpToPx(8)
                bottomMargin = dpToPx(16)
            }
            addView(preview, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, dpToPx(96)))
        }
        body.addView(previewWell)

        val buttonsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        buttonsRow.addView(
            createDialogSecondaryButton(getString(android.R.string.cancel), palette, colorOnSurface) {
                scaffold.dialog.dismiss()
            },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dpToPx(10) }
        )
        buttonsRow.addView(
            MaterialButton(this).apply {
                text = getString(R.string.btn_apply)
                cornerRadius = dpToPx(22)
                backgroundTintList = ColorStateList.valueOf(colorPrimary)
                setTextColor(colorOnPrimary)
                insetTop = 0
                insetBottom = 0
                minHeight = dpToPx(44)
                minWidth = dpToPx(96)
                setPadding(dpToPx(20), 0, dpToPx(20), 0)
                setOnClickListener {
                    if (onApply(columns, scaffold.root)) {
                        scaffold.dialog.dismiss()
                    }
                }
            }
        )
        body.addView(buttonsRow)

        scaffold.bodyHost.addView(body)
        scaffold.dialog.show()
    }

    private fun applyAndRefreshPreview() {
        binding.previewAppearance.refreshPreview()
        applyOnly()
    }

    private fun applyOnly() {
        notifyFloatingPanelRefresh()
    }
}
