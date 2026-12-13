package com.imi.smartedge.sidebar.panel

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Rect
import android.os.Bundle
import android.transition.ChangeBounds
import android.transition.Fade
import android.transition.TransitionManager
import android.transition.TransitionSet
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.ColorUtils
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import com.google.android.material.dialog.MaterialAlertDialogBuilder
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
        binding.featureThemeMode.trailingText = when (panelPrefs.themeMode) {
            PanelPreferences.MODE_LIGHT -> "Light"
            PanelPreferences.MODE_DARK -> "Dark"
            else -> getString(R.string.theme_follow_system)
        }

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

        binding.btnPickAccent.backgroundTintList = ColorStateList.valueOf(accentColorInt)
        binding.btnPickAccent.iconTint = ColorStateList.valueOf(
            if (ColorUtils.calculateLuminance(accentColorInt) > 0.5) Color.BLACK else Color.WHITE
        )

        binding.btnPickBg.backgroundTintList = ColorStateList.valueOf(effectiveBgColor)
        binding.btnPickBg.iconTint = ColorStateList.valueOf(
            if (ColorUtils.calculateLuminance(effectiveBgColor) > 0.5) Color.BLACK else Color.WHITE
        )

        binding.featureIconPack.trailingText = panelPrefs.iconPackLabel
        binding.featureIconShape.trailingText = when (panelPrefs.iconShape) {
            PanelPreferences.SHAPE_CIRCLE -> getString(R.string.shape_circle)
            PanelPreferences.SHAPE_SQUARE -> getString(R.string.shape_square)
            PanelPreferences.SHAPE_ROUNDED -> getString(R.string.shape_rounded)
            PanelPreferences.SHAPE_SQUIRCLE -> getString(R.string.shape_squircle)
            else -> getString(R.string.icon_pack_default)
        }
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
            if (panelPrefs.panelColumns == 1) getString(R.string.columns_1) else getString(R.string.columns_2)
        binding.featurePickerColumns.trailingText =
            if (panelPrefs.pickerColumns == 3) "3 Columns (Default)" else "2 Columns"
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
        binding.featureThemeMode.setOnClickListener {
            val options = arrayOf(getString(R.string.theme_follow_system), "Light", "Dark")
            val values = arrayOf(
                PanelPreferences.MODE_SYSTEM,
                PanelPreferences.MODE_LIGHT,
                PanelPreferences.MODE_DARK
            )
            val selectedIndex = values.indexOf(panelPrefs.themeMode).let { if (it == -1) 0 else it }

            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.app_theme)
                .setSingleChoiceItems(options, selectedIndex) { dialog, which ->
                    panelPrefs.themeMode = values[which]
                    binding.featureThemeMode.trailingText = options[which]
                    applyAppTheme(this)
                    dialog.dismiss()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }

        binding.layoutUIStyle.setOnClickListener {
            val options = arrayOf(
                getString(R.string.theme_origin),
                getString(R.string.theme_hyperos),
                getString(R.string.theme_realme),
                getString(R.string.theme_rich)
            )
            val values = arrayOf(
                PanelPreferences.THEME_ORIGIN,
                PanelPreferences.THEME_HYPEROS,
                PanelPreferences.THEME_REALME,
                PanelPreferences.THEME_RICH
            )
            val selectedIndex = values.indexOf(panelPrefs.uiTheme).let { if (it == -1) 0 else it }

            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.ui_style_theme)
                .setSingleChoiceItems(options, selectedIndex) { dialog, which ->
                    panelPrefs.uiTheme = values[which]
                    if (panelPrefs.useCustomPanelBg) {
                        panelPrefs.useCustomPanelBg = false
                    }
                    loadCurrentSettings()
                    applyAndRefreshPreview()
                    dialog.dismiss()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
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

        binding.featureIconShape.setOnClickListener {
            val options = arrayOf(
                getString(R.string.icon_pack_default),
                getString(R.string.shape_circle),
                getString(R.string.shape_square),
                getString(R.string.shape_rounded),
                getString(R.string.shape_squircle)
            )
            val values = arrayOf(
                PanelPreferences.SHAPE_SYSTEM,
                PanelPreferences.SHAPE_CIRCLE,
                PanelPreferences.SHAPE_SQUARE,
                PanelPreferences.SHAPE_ROUNDED,
                PanelPreferences.SHAPE_SQUIRCLE
            )
            val selectedIndex = values.indexOf(panelPrefs.iconShape).let { if (it == -1) 0 else it }

            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.icon_shape)
                .setSingleChoiceItems(options, selectedIndex) { dialog, which ->
                    panelPrefs.iconShape = values[which]
                    binding.featureIconShape.trailingText = options[which]
                    applyAndRefreshPreview()
                    dialog.dismiss()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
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
            val options = arrayOf(getString(R.string.columns_1), getString(R.string.columns_2))
            val currentSelectedIndex = (panelPrefs.panelColumns - 1).coerceIn(0, 1)
            var newlySelectedIndex = currentSelectedIndex

            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.panel_columns)
                .setSingleChoiceItems(options, currentSelectedIndex) { _, which ->
                    newlySelectedIndex = which
                }
                .setPositiveButton(R.string.btn_apply) { _, _ ->
                    val columns = newlySelectedIndex + 1
                    panelPrefs.panelColumns = columns
                    binding.featureColumns.trailingText = options[newlySelectedIndex]
                    applyOnly()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }

        binding.featurePickerColumns.setOnClickListener {
            val options = arrayOf("2 Columns", "3 Columns (Default)")
            val values = arrayOf(2, 3)
            val currentIdx = values.indexOf(panelPrefs.pickerColumns).coerceAtLeast(0)

            MaterialAlertDialogBuilder(this)
                .setTitle("All Apps Drawer Columns")
                .setSingleChoiceItems(options, currentIdx) { dialog, which ->
                    panelPrefs.pickerColumns = values[which]
                    binding.featurePickerColumns.trailingText = options[which]
                    applyOnly()
                    dialog.dismiss()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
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

    private fun applyAndRefreshPreview() {
        binding.previewAppearance.refreshPreview()
        applyOnly()
    }

    private fun applyOnly() {
        val intent = Intent(this, FloatingPanelService::class.java).apply {
            action = FloatingPanelService.ACTION_REFRESH
        }
        startService(intent)
    }
}
