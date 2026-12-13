package com.imi.smartedge.sidebar.panel

import android.content.Intent
import android.os.Bundle
import android.transition.ChangeBounds
import android.transition.Fade
import android.transition.TransitionManager
import android.transition.TransitionSet
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import androidx.lifecycle.lifecycleScope
import com.google.android.material.slider.Slider
import com.imi.smartedge.sidebar.panel.databinding.ActivitySettingsInteractionBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

class InteractionSettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsInteractionBinding
    private lateinit var panelPrefs: PanelPreferences

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsInteractionBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { onBackPressedDispatcher.onBackPressed() }

        panelPrefs = PanelPreferences(this)

        configureSliderFormatters()
        loadCurrentSettings()
        setupJumpChips()
        setupListeners()
        handleDeepLink()
    }

    override fun onResume() {
        super.onResume()
        updateSecureSettingsUI()
    }

    private fun configureSliderFormatters() {
        binding.layoutSwipeSensitivity.valueFormatter = { "${it.roundToInt()}%" }
        binding.layoutSlideSensitivity.valueFormatter = { "${it.roundToInt()}%" }
    }

    private fun handleDeepLink() {
        val targetId = intent.getStringExtra(SettingsMainActivity.EXTRA_SCROLL_TO) ?: return
        when (targetId) {
            "layout_swipe_sensitivity" -> binding.layoutSwipeSensitivity.visibility = View.VISIBLE
            "layoutSlideSensitivity" -> binding.layoutSlideSensitivity.visibility = View.VISIBLE
            "layout_haptic_intensity", "feature_haptic_intensity" -> binding.layoutHapticIntensity.visibility = View.VISIBLE
            "layoutNotchTapGestures" -> binding.layoutNotchTapGestures.visibility = View.VISIBLE
            "layout_freeform_size",
            "layout_custom_windowing_mode",
            "layout_freeform_use_shell" -> binding.layoutFreeformSuboptions.visibility = View.VISIBLE
        }
        val viewId = resources.getIdentifier(targetId, "id", packageName)
        if (viewId != 0) {
            val targetView = findViewById<View>(viewId)
            targetView?.let { binding.interactionScrollView.scrollToTargetView(it) }
        }
    }

    private fun setupJumpChips() {
        binding.chipGroupNav.setOnCheckedStateChangeListener { _, checkedIds ->
            when (checkedIds.firstOrNull()) {
                R.id.chipAll -> binding.interactionScrollView.smoothScrollTo(0, 0)
                R.id.chipTriggers -> scrollToSection(binding.headerTriggersGestures)
                R.id.chipGestures -> scrollToSection(binding.featureGestures)
                R.id.chipMultitasking -> scrollToSection(binding.headerMultitasking)
                R.id.chipBehavior -> scrollToSection(binding.headerBehavior)
            }
        }
    }

    private fun scrollToSection(target: View) {
        binding.interactionScrollView.post {
            val rect = android.graphics.Rect()
            target.getDrawingRect(rect)
            binding.interactionScrollView.offsetDescendantRectToMyCoords(target, rect)
            val topMargin = (12 * resources.displayMetrics.density).toInt()
            val targetY = (binding.interactionScrollView.scrollY + rect.top - topMargin).coerceAtLeast(0)
            binding.interactionScrollView.smoothScrollTo(0, targetY)
        }
    }

    private fun beginSmoothTransition() {
        val transition = TransitionSet().apply {
            ordering = TransitionSet.ORDERING_TOGETHER
            addTransition(ChangeBounds())
            addTransition(Fade())
            duration = 260L
            interpolator = FastOutSlowInInterpolator()
        }
        TransitionManager.beginDelayedTransition(binding.interactionContent, transition)
    }

    private fun loadCurrentSettings() {
        updateSecureSettingsUI()

        // 1. TRIGGERS & GESTURES
        val checkedSideId = when (panelPrefs.panelSide) {
            PanelPreferences.SIDE_LEFT -> R.id.btnSideLeft
            PanelPreferences.SIDE_BOTH -> R.id.btnSideBoth
            else -> R.id.btnSideRight
        }
        if (binding.togglePanelSide.checkedButtonId != checkedSideId) {
            binding.togglePanelSide.check(checkedSideId)
        }

        binding.featureGestures.setCheckedSilently(panelPrefs.gesturesEnabled)
        binding.featureOnlyOnHome.setCheckedSilently(panelPrefs.onlyOnHome)
        binding.layoutSwipeSensitivity.setValueSilently(panelPrefs.swipeSensitivity.toFloat())
        binding.layoutSwipeSensitivity.visibility = if (panelPrefs.gesturesEnabled) View.VISIBLE else View.GONE

        binding.layoutTapGestures.summary = getString(
            R.string.tap_gestures_summary,
            actionLabel(panelPrefs.tapAction),
            actionLabel(panelPrefs.doubleTapAction),
            actionLabel(panelPrefs.tripleTapAction),
            actionLabel(panelPrefs.longPressAction)
        )

        binding.featureHaptic.setCheckedSilently(panelPrefs.hapticEnabled)
        binding.layoutHapticIntensity.visibility = if (panelPrefs.hapticEnabled) View.VISIBLE else View.GONE
        binding.featureHapticIntensity.trailingText = when (panelPrefs.hapticIntensity) {
            PanelPreferences.HAPTIC_LIGHT -> "Light (Tick)"
            PanelPreferences.HAPTIC_STRONG -> "Strong (Heavy Click)"
            else -> "Medium (Click)"
        }

        binding.featureSlideBrightness.setCheckedSilently(panelPrefs.slideBrightnessEnabled)
        binding.featureSlideVolume.setCheckedSilently(panelPrefs.slideVolumeEnabled)
        binding.layoutSlideSensitivity.setValueSilently(panelPrefs.slideSensitivity.toFloat())
        updateSlideSeekUI()

        binding.featureNotchGestures.setCheckedSilently(panelPrefs.notchGesturesEnabled)
        binding.layoutNotchTapGestures.summary = getString(
            R.string.tap_gestures_summary,
            actionLabel(panelPrefs.notchTapAction),
            actionLabel(panelPrefs.notchDoubleTapAction),
            actionLabel(panelPrefs.notchTripleTapAction),
            actionLabel(panelPrefs.notchLongPressAction)
        )
        binding.layoutNotchTapGestures.visibility = if (panelPrefs.notchGesturesEnabled) View.VISIBLE else View.GONE

        // 2. MULTITASKING & WINDOWING
        binding.featureDragSplit.setCheckedSilently(panelPrefs.dragToSplit)
        binding.featureFreeform.setCheckedSilently(panelPrefs.freeformEnabled)
        binding.layoutFreeformSuboptions.visibility = if (panelPrefs.freeformEnabled) View.VISIBLE else View.GONE
        binding.layoutFreeformUseShell.setCheckedSilently(panelPrefs.useShellForFreeform)

        val sizeModeStr = when (panelPrefs.freeformWindowMode) {
            PanelPreferences.FREEFORM_MODE_STANDARD -> getString(R.string.freeform_size_standard)
            PanelPreferences.FREEFORM_MODE_PORTRAIT -> getString(R.string.freeform_size_portrait)
            PanelPreferences.FREEFORM_MODE_MAXIMIZED -> getString(R.string.freeform_size_maximized)
            PanelPreferences.FREEFORM_MODE_CUSTOM -> "Custom (${panelPrefs.freeformCustomWidth}x${panelPrefs.freeformCustomHeight})"
            else -> getString(R.string.freeform_size_standard)
        }
        binding.layoutFreeformSize.trailingText = sizeModeStr
        binding.layoutCustomWindowingMode.trailingText =
            "${panelPrefs.freeformWindowingModeInt} ${if (panelPrefs.freeformWindowingModeInt == 5) "(Standard)" else ""}"

        // 3. SHORTCUTS & AUTOMATION
        binding.featureAutomationGestures.setCheckedSilently(panelPrefs.useAutomationForGestures)

        // 4. SYSTEM BEHAVIOR
        binding.featureAutoClose.trailingText = autoCloseLabel(panelPrefs.autoCloseTimeout)
        binding.featureAutoStart.setCheckedSilently(panelPrefs.autoStart)
        binding.featureShowLandscape.setCheckedSilently(panelPrefs.showInLandscape)
        binding.featureNotificationApps.setCheckedSilently(panelPrefs.showNotificationApps)
        binding.featureRememberScroll.setCheckedSilently(panelPrefs.rememberScroll)
        binding.featureAutoShowKeyboard.setCheckedSilently(panelPrefs.autoShowKeyboard)
        binding.featureShowLogs.setCheckedSilently(panelPrefs.showLogs)

        val whitelistCount = panelPrefs.getFullscreenWhitelist().size
        binding.layoutFullscreenWhitelist.trailingText =
            if (whitelistCount == 1) getString(R.string.apps_selected_singular)
            else getString(R.string.apps_selected_plural, whitelistCount)

        val gameAppsCount = panelPrefs.getGameApps().size
        binding.layoutGameApps.trailingText =
            if (gameAppsCount == 1) getString(R.string.apps_selected_singular)
            else getString(R.string.apps_selected_plural, gameAppsCount)
        binding.featureGameMode.setCheckedSilently(panelPrefs.deliberateGestureInGames)

        binding.featureAnimFeel.trailingText = when (panelPrefs.animSpeed) {
            200 -> getString(R.string.anim_calm)
            400 -> getString(R.string.anim_balanced)
            700 -> getString(R.string.anim_feel_snappy)
            1000 -> getString(R.string.anim_instant)
            0 -> getString(R.string.anim_disabled)
            else -> getString(R.string.anim_balanced)
        }

        binding.sbPickerGap.value = panelPrefs.pickerGap.toFloat().coerceIn(0f, 36f)
        binding.tvPickerGapValue.text = "${panelPrefs.pickerGap}dp"
    }

    private fun autoCloseLabel(seconds: Int): String = when (seconds) {
        3 -> getString(R.string.auto_close_3s)
        5 -> getString(R.string.auto_close_5s)
        10 -> getString(R.string.auto_close_10s)
        else -> if (seconds <= 0) getString(R.string.auto_close_never) else "${seconds} Seconds"
    }

    private fun updateSlideSeekUI() {
        val anyOn = panelPrefs.slideBrightnessEnabled || panelPrefs.slideVolumeEnabled
        binding.layoutSlideSensitivity.visibility = if (anyOn) View.VISIBLE else View.GONE
    }

    private fun updateSecureSettingsUI() {
        if (AutomationManager.isShizukuAvailable()) {
            binding.btnAutomationSettings.trailingText = getString(R.string.tools_connected)
            return
        }
        binding.btnAutomationSettings.trailingText = getString(R.string.perm_btn_configure)
        lifecycleScope.launch {
            val rootAvailable = withContext(Dispatchers.IO) { AutomationManager.isRootAvailable() }
            if (!isDestroyed && !isFinishing && rootAvailable) {
                binding.btnAutomationSettings.trailingText = getString(R.string.perm_status_active)
            }
        }
    }

    private fun setupListeners() {
        // 1. TRIGGERS & GESTURES
        binding.togglePanelSide.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            val newSide = when (checkedId) {
                R.id.btnSideLeft -> PanelPreferences.SIDE_LEFT
                R.id.btnSideBoth -> PanelPreferences.SIDE_BOTH
                R.id.btnSideRight -> PanelPreferences.SIDE_RIGHT
                else -> return@addOnButtonCheckedListener
            }
            if (panelPrefs.panelSide != newSide) {
                panelPrefs.panelSide = newSide
                applyOnly()
            }
        }

        binding.featureGestures.setOnCheckedChangeListener { isChecked ->
            panelPrefs.gesturesEnabled = isChecked
            beginSmoothTransition()
            binding.layoutSwipeSensitivity.visibility = if (isChecked) View.VISIBLE else View.GONE
            applyOnly()
        }

        binding.layoutSwipeSensitivity.setOnSliderChangeListener { value, fromUser ->
            if (fromUser) {
                panelPrefs.swipeSensitivity = value.roundToInt()
            }
        }
        binding.layoutSwipeSensitivity.setOnResetClickListener {
            val def = PanelPreferences.DEFAULT_SWIPE_SENSITIVITY
            panelPrefs.swipeSensitivity = def
            binding.layoutSwipeSensitivity.setValueSilently(def.toFloat())
            applyOnly()
        }
        binding.layoutSwipeSensitivity.slider.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: Slider) {}
            override fun onStopTrackingTouch(slider: Slider) {
                applyOnly()
            }
        })

        binding.featureOnlyOnHome.setOnCheckedChangeListener { isChecked ->
            panelPrefs.onlyOnHome = isChecked
            applyOnly()
        }

        binding.layoutTapGestures.setOnClickListener {
            val mainOptions = arrayOf("Single Tap Action", "Double Tap Action", "Triple Tap Action", "Long Press Action")
            com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(R.string.tap_gestures)
                .setItems(mainOptions) { _, which ->
                    when (which) {
                        0 -> showActionPicker("Single Tap", panelPrefs.tapAction) { panelPrefs.tapAction = it }
                        1 -> showActionPicker("Double Tap", panelPrefs.doubleTapAction) { panelPrefs.doubleTapAction = it }
                        2 -> showActionPicker("Triple Tap", panelPrefs.tripleTapAction) { panelPrefs.tripleTapAction = it }
                        3 -> showActionPicker("Long Press", panelPrefs.longPressAction) { panelPrefs.longPressAction = it }
                    }
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }

        binding.featureHaptic.setOnCheckedChangeListener { isChecked ->
            panelPrefs.hapticEnabled = isChecked
            beginSmoothTransition()
            binding.layoutHapticIntensity.visibility = if (isChecked) View.VISIBLE else View.GONE
            if (isChecked) ActionDispatcher.vibrateHaptic(this, panelPrefs)
        }

        binding.featureHapticIntensity.setOnClickListener {
            val options = arrayOf("Light (Tick)", "Medium (Click)", "Strong (Heavy Click)")
            val values = intArrayOf(PanelPreferences.HAPTIC_LIGHT, PanelPreferences.HAPTIC_MEDIUM, PanelPreferences.HAPTIC_STRONG)
            val selectedIndex = values.indexOf(panelPrefs.hapticIntensity).coerceAtLeast(0)

            com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("Haptic Intensity")
                .setSingleChoiceItems(options, selectedIndex) { dialog, which ->
                    panelPrefs.hapticIntensity = values[which]
                    binding.featureHapticIntensity.trailingText = options[which]
                    ActionDispatcher.vibrateHaptic(this, panelPrefs)
                    dialog.dismiss()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }

        binding.featureSlideBrightness.setOnCheckedChangeListener { isChecked ->
            panelPrefs.slideBrightnessEnabled = isChecked
            beginSmoothTransition()
            updateSlideSeekUI()
            applyOnly()
        }

        binding.featureSlideVolume.setOnCheckedChangeListener { isChecked ->
            panelPrefs.slideVolumeEnabled = isChecked
            beginSmoothTransition()
            updateSlideSeekUI()
            applyOnly()
        }

        binding.layoutSlideSensitivity.setOnSliderChangeListener { value, fromUser ->
            if (fromUser) {
                panelPrefs.slideSensitivity = value.roundToInt()
            }
        }
        binding.layoutSlideSensitivity.setOnResetClickListener {
            val def = PanelPreferences.DEFAULT_SLIDE_SENSITIVITY
            panelPrefs.slideSensitivity = def
            binding.layoutSlideSensitivity.setValueSilently(def.toFloat())
            applyOnly()
        }
        binding.layoutSlideSensitivity.slider.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: Slider) {}
            override fun onStopTrackingTouch(slider: Slider) {
                applyOnly()
            }
        })

        binding.featureNotchGestures.setOnCheckedChangeListener { isChecked ->
            panelPrefs.notchGesturesEnabled = isChecked
            beginSmoothTransition()
            binding.layoutNotchTapGestures.visibility = if (isChecked) View.VISIBLE else View.GONE
            applyOnly()
        }

        binding.layoutNotchTapGestures.setOnClickListener {
            val mainOptions = arrayOf("Single Tap Action", "Double Tap Action", "Triple Tap Action", "Long Press Action")
            com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(R.string.notch_tap_gestures)
                .setItems(mainOptions) { _, which ->
                    when (which) {
                        0 -> showActionPicker("Notch Single Tap", panelPrefs.notchTapAction) { panelPrefs.notchTapAction = it }
                        1 -> showActionPicker("Notch Double Tap", panelPrefs.notchDoubleTapAction) { panelPrefs.notchDoubleTapAction = it }
                        2 -> showActionPicker("Notch Triple Tap", panelPrefs.notchTripleTapAction) { panelPrefs.notchTripleTapAction = it }
                        3 -> showActionPicker("Notch Long Press", panelPrefs.notchLongPressAction) { panelPrefs.notchLongPressAction = it }
                    }
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }

        // 2. MULTITASKING & WINDOWING
        binding.featureDragSplit.setOnCheckedChangeListener { isChecked ->
            panelPrefs.dragToSplit = isChecked
            applyOnly()
        }

        binding.featureFreeform.setOnCheckedChangeListener { isChecked ->
            panelPrefs.freeformEnabled = isChecked
            beginSmoothTransition()
            binding.layoutFreeformSuboptions.visibility = if (isChecked) View.VISIBLE else View.GONE
            applyOnly()
        }

        binding.layoutFreeformSize.setOnClickListener {
            val options = arrayOf(
                getString(R.string.freeform_size_standard),
                getString(R.string.freeform_size_portrait),
                getString(R.string.freeform_size_maximized)
            )
            val values = arrayOf(
                PanelPreferences.FREEFORM_MODE_STANDARD,
                PanelPreferences.FREEFORM_MODE_PORTRAIT,
                PanelPreferences.FREEFORM_MODE_MAXIMIZED
            )
            val currentIdx = values.indexOf(panelPrefs.freeformWindowMode).coerceAtLeast(0)

            com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(R.string.dialog_freeform_window_size)
                .setSingleChoiceItems(options, currentIdx) { dialog, which ->
                    panelPrefs.freeformWindowMode = values[which]
                    binding.layoutFreeformSize.trailingText = options[which]
                    dialog.dismiss()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }

        binding.layoutCustomWindowingMode.setOnClickListener {
            val input = com.google.android.material.textfield.TextInputEditText(this).apply {
                inputType = android.text.InputType.TYPE_CLASS_NUMBER
                setText(panelPrefs.freeformWindowingModeInt.toString())
                setSelection(text?.length ?: 0)
            }
            val inputLayout = com.google.android.material.textfield.TextInputLayout(this).apply {
                boxBackgroundMode = com.google.android.material.textfield.TextInputLayout.BOX_BACKGROUND_OUTLINE
                setBoxCornerRadii(12f, 12f, 12f, 12f)
                hint = "Enter Windowing Mode ID"
                addView(input)
            }

            val hintText = android.widget.TextView(this).apply {
                text = "Common OEM Windowing IDs:\n• Nothing OS: 102\n• Xiaomi / HyperOS: 12\n• iQOO / OriginOS / Vivo: 100\n• Realme / Oppo / OnePlus: 100\n• AOSP Default: 5"
                textSize = 12f
                alpha = 0.7f
                setPadding(0, (12 * resources.displayMetrics.density).toInt(), 0, 0)
            }

            val container = android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                val pad = (24 * resources.displayMetrics.density).toInt()
                setPadding(pad, pad / 2, pad, pad / 2)
                addView(inputLayout)
                addView(hintText)
            }

            com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(R.string.dialog_custom_windowing_mode)
                .setView(container)
                .setPositiveButton(R.string.btn_save) { _, _ ->
                    val newVal = input.text.toString().toIntOrNull() ?: 5
                    panelPrefs.freeformWindowingModeInt = newVal
                    binding.layoutCustomWindowingMode.trailingText =
                        "$newVal ${if (newVal == 5) "(Standard)" else ""}"
                    applyOnly()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }

        binding.layoutFreeformUseShell.setOnCheckedChangeListener { isChecked ->
            if (isChecked && !AutomationManager.isAutomationPossible()) {
                binding.layoutFreeformUseShell.setCheckedSilently(false)
                com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.dialog_permission_required)
                    .setMessage(R.string.dialog_native_shell_desc)
                    .setPositiveButton(android.R.string.ok, null)
                    .show()
                return@setOnCheckedChangeListener
            }
            panelPrefs.useShellForFreeform = isChecked
            applyOnly()
        }

        // 3. SHORTCUTS & AUTOMATION
        binding.featureAddShortcut.setOnClickListener {
            pinShortcut()
        }

        binding.featureAutomationGestures.setOnCheckedChangeListener { isChecked ->
            if (isChecked && !AutomationManager.isAutomationPossible()) {
                binding.featureAutomationGestures.setCheckedSilently(false)
                AutomationManager.checkRootAndRequestPermission(this) { success ->
                    runOnUiThread {
                        if (success) {
                            panelPrefs.useAutomationForGestures = true
                            binding.featureAutomationGestures.setCheckedSilently(true)
                            updateSecureSettingsUI()
                            applyOnly()
                        } else {
                            binding.featureAutomationGestures.setCheckedSilently(false)
                            showAutomationSetupDialog()
                        }
                    }
                }
                return@setOnCheckedChangeListener
            }
            panelPrefs.useAutomationForGestures = isChecked
            applyOnly()
        }

        binding.btnAutomationSettings.setOnClickListener {
            SecureSettingsDialog.show(this) {
                updateSecureSettingsUI()
                if (AutomationManager.isAutomationPossible()) {
                    panelPrefs.useAutomationForGestures = true
                    binding.featureAutomationGestures.setCheckedSilently(true)
                    applyOnly()
                }
            }
        }

        // 4. SYSTEM BEHAVIOR
        binding.featureAutoClose.setOnClickListener {
            val options = arrayOf(
                getString(R.string.auto_close_never),
                getString(R.string.auto_close_3s),
                getString(R.string.auto_close_5s),
                getString(R.string.auto_close_10s)
            )
            val values = arrayOf(0, 3, 5, 10)
            val currentIdx = values.indexOf(panelPrefs.autoCloseTimeout).coerceAtLeast(0)

            com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(R.string.appearance_auto_close)
                .setSingleChoiceItems(options, currentIdx) { dialog, which ->
                    panelPrefs.autoCloseTimeout = values[which]
                    binding.featureAutoClose.trailingText = options[which]
                    applyOnly()
                    dialog.dismiss()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }

        binding.featureAutoStart.setOnCheckedChangeListener { isChecked ->
            panelPrefs.autoStart = isChecked
        }

        binding.featureShowLandscape.setOnCheckedChangeListener { isChecked ->
            panelPrefs.showInLandscape = isChecked
            applyOnly()
        }

        binding.featureNotificationApps.setOnCheckedChangeListener { isChecked ->
            panelPrefs.showNotificationApps = isChecked
            applyOnly()
        }

        binding.featureRememberScroll.setOnCheckedChangeListener { isChecked ->
            panelPrefs.rememberScroll = isChecked
            applyOnly()
        }

        binding.featureAutoShowKeyboard.setOnCheckedChangeListener { isChecked ->
            panelPrefs.autoShowKeyboard = isChecked
            applyOnly()
        }

        binding.layoutFullscreenWhitelist.setOnClickListener {
            showAppMultiPicker(getString(R.string.picker_title_hide), panelPrefs.getFullscreenWhitelist()) { newWhitelist ->
                panelPrefs.setFullscreenWhitelist(newWhitelist)
                binding.layoutFullscreenWhitelist.trailingText =
                    if (newWhitelist.size == 1) getString(R.string.apps_selected_singular)
                    else getString(R.string.apps_selected_plural, newWhitelist.size)
                applyOnly()
            }
        }

        binding.featureGameMode.setOnCheckedChangeListener { isChecked ->
            panelPrefs.deliberateGestureInGames = isChecked
            applyOnly()
        }

        binding.layoutGameApps.setOnClickListener {
            showAppMultiPicker(getString(R.string.picker_title_game), panelPrefs.getGameApps()) { newGames ->
                panelPrefs.setGameApps(newGames)
                binding.layoutGameApps.trailingText =
                    if (newGames.size == 1) getString(R.string.apps_selected_singular)
                    else getString(R.string.apps_selected_plural, newGames.size)
                applyOnly()
            }
        }

        binding.featureAnimFeel.setOnClickListener {
            val options = arrayOf(
                getString(R.string.anim_calm),
                getString(R.string.anim_balanced),
                getString(R.string.anim_feel_snappy),
                getString(R.string.anim_instant),
                getString(R.string.anim_disabled)
            )
            val values = intArrayOf(200, 400, 700, 1000, 0)
            var selectedIndex = values.indexOf(panelPrefs.animSpeed)
            if (selectedIndex == -1) selectedIndex = 1

            com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(R.string.feature_anim_feel_label)
                .setSingleChoiceItems(options, selectedIndex) { dialog, which ->
                    panelPrefs.animSpeed = values[which]
                    binding.featureAnimFeel.trailingText = options[which]
                    applyOnly()
                    dialog.dismiss()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }

        binding.sbPickerGap.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                val gap = value.roundToInt()
                panelPrefs.pickerGap = gap
                binding.tvPickerGapValue.text = "${gap}dp"
            }
        }
        binding.sbPickerGap.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: Slider) {}
            override fun onStopTrackingTouch(slider: Slider) {
                applyOnly()
            }
        })

        binding.btnResetPickerGap.setOnClickListener {
            val defaultGap = PanelPreferences.DEFAULT_PICKER_GAP
            panelPrefs.pickerGap = defaultGap
            binding.sbPickerGap.value = defaultGap.toFloat()
            binding.tvPickerGapValue.text = "${defaultGap}dp"
            applyOnly()
        }

        binding.featureShowLogs.setOnCheckedChangeListener { isChecked ->
            panelPrefs.showLogs = isChecked
            applyOnly()
        }
    }

    private fun showAutomationSetupDialog() {
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_automation_title)
            .setMessage(R.string.dialog_automation_msg)
            .setPositiveButton(R.string.btn_setup) { _, _ ->
                SecureSettingsDialog.show(this) {
                    updateSecureSettingsUI()
                    if (AutomationManager.isAutomationPossible()) {
                        panelPrefs.useAutomationForGestures = true
                        binding.featureAutomationGestures.setCheckedSilently(true)
                        applyOnly()
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showAppMultiPicker(title: String, currentSelected: List<String>, onSave: (List<String>) -> Unit) {
        lifecycleScope.launch(Dispatchers.Main) {
            val loadingDialog = com.google.android.material.dialog.MaterialAlertDialogBuilder(this@InteractionSettingsActivity)
                .setTitle(R.string.loading_apps)
                .setMessage(R.string.please_wait_apps)
                .setCancelable(false)
                .show()

            val allApps = withContext(Dispatchers.IO) { AppRepository(this@InteractionSettingsActivity).getAllApps() }
            loadingDialog.dismiss()

            val sortedApps = allApps.sortedBy { it.appName.lowercase() }
            val selectedPkgs = currentSelected.toMutableSet()

            val density = resources.displayMetrics.density
            val container = android.widget.LinearLayout(this@InteractionSettingsActivity).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                setPadding((20 * density).toInt(), (10 * density).toInt(), (20 * density).toInt(), 0)
            }

            val searchBar = com.google.android.material.textfield.TextInputEditText(this@InteractionSettingsActivity).apply {
                hint = getString(R.string.hint_search_apps)
                setSingleLine()
            }
            container.addView(com.google.android.material.textfield.TextInputLayout(this@InteractionSettingsActivity).apply {
                boxBackgroundMode = com.google.android.material.textfield.TextInputLayout.BOX_BACKGROUND_OUTLINE
                setBoxCornerRadii(12 * density, 12 * density, 12 * density, 12 * density)
                addView(searchBar)
            })

            val listView = android.widget.ListView(this@InteractionSettingsActivity).apply {
                choiceMode = android.widget.ListView.CHOICE_MODE_MULTIPLE
                layoutParams = android.widget.LinearLayout.LayoutParams(
                    android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                    (400 * density).toInt()
                )
            }
            container.addView(listView)

            var displayApps = sortedApps
            fun updateList(query: String) {
                displayApps = if (query.isEmpty()) sortedApps
                else sortedApps.filter { it.appName.contains(query, ignoreCase = true) }

                listView.adapter = android.widget.ArrayAdapter(
                    this@InteractionSettingsActivity,
                    android.R.layout.simple_list_item_multiple_choice,
                    displayApps.map { it.appName }.toTypedArray()
                )

                displayApps.forEachIndexed { index, app ->
                    listView.setItemChecked(index, selectedPkgs.contains(app.packageName))
                }
            }

            updateList("")

            listView.setOnItemClickListener { _, _, position, _ ->
                val pkg = displayApps[position].packageName
                if (listView.isItemChecked(position)) selectedPkgs.add(pkg) else selectedPkgs.remove(pkg)
            }

            searchBar.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    updateList(s.toString())
                }
                override fun afterTextChanged(s: android.text.Editable?) {}
            })

            com.google.android.material.dialog.MaterialAlertDialogBuilder(this@InteractionSettingsActivity)
                .setTitle(title)
                .setView(container)
                .setPositiveButton(R.string.btn_save) { _, _ -> onSave(selectedPkgs.toList()) }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
    }

    private fun showAppSinglePicker(title: String, onSelect: (String) -> Unit) {
        lifecycleScope.launch(Dispatchers.Main) {
            val loadingDialog = com.google.android.material.dialog.MaterialAlertDialogBuilder(this@InteractionSettingsActivity)
                .setTitle(R.string.loading_apps)
                .setMessage(R.string.please_wait_apps)
                .setCancelable(false)
                .show()

            val allApps = withContext(Dispatchers.IO) { AppRepository(this@InteractionSettingsActivity).getAllApps() }
            loadingDialog.dismiss()

            val sortedApps = allApps.sortedBy { it.appName.lowercase() }
            val density = resources.displayMetrics.density
            val container = android.widget.LinearLayout(this@InteractionSettingsActivity).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                setPadding((20 * density).toInt(), (10 * density).toInt(), (20 * density).toInt(), 0)
            }

            val searchBar = com.google.android.material.textfield.TextInputEditText(this@InteractionSettingsActivity).apply {
                hint = getString(R.string.hint_search_apps)
                setSingleLine()
            }
            container.addView(com.google.android.material.textfield.TextInputLayout(this@InteractionSettingsActivity).apply {
                boxBackgroundMode = com.google.android.material.textfield.TextInputLayout.BOX_BACKGROUND_OUTLINE
                setBoxCornerRadii(12 * density, 12 * density, 12 * density, 12 * density)
                addView(searchBar)
            })

            val listView = android.widget.ListView(this@InteractionSettingsActivity).apply {
                layoutParams = android.widget.LinearLayout.LayoutParams(
                    android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                    (400 * density).toInt()
                )
            }
            container.addView(listView)

            var displayApps = sortedApps
            fun updateList(query: String) {
                displayApps = if (query.isEmpty()) sortedApps
                else sortedApps.filter { it.appName.contains(query, ignoreCase = true) }
                listView.adapter = android.widget.ArrayAdapter(
                    this@InteractionSettingsActivity,
                    android.R.layout.simple_list_item_1,
                    displayApps.map { it.appName }.toTypedArray()
                )
            }

            updateList("")

            val dialog = com.google.android.material.dialog.MaterialAlertDialogBuilder(this@InteractionSettingsActivity)
                .setTitle(title)
                .setView(container)
                .setNegativeButton(android.R.string.cancel, null)
                .show()

            listView.setOnItemClickListener { _, _, position, _ ->
                onSelect(displayApps[position].packageName)
                dialog.dismiss()
            }

            searchBar.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    updateList(s.toString())
                }
                override fun afterTextChanged(s: android.text.Editable?) {}
            })
        }
    }

    private fun applyOnly() {
        val intent = Intent(this, FloatingPanelService::class.java).apply {
            action = FloatingPanelService.ACTION_REFRESH
        }
        startService(intent)
    }

    private fun pinShortcut() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            val shortcutManager = getSystemService(android.content.pm.ShortcutManager::class.java)
            if (shortcutManager.isRequestPinShortcutSupported) {
                val pinIntent = Intent(this, ToggleActivity::class.java).apply {
                    action = ToggleActivity.ACTION_TOGGLE
                }
                val pinShortcutInfo = android.content.pm.ShortcutInfo.Builder(this, "toggle_sidebar_pinned")
                    .setShortLabel(getString(R.string.label_toggle_sidebar))
                    .setIcon(android.graphics.drawable.Icon.createWithResource(this, R.mipmap.ic_launcher))
                    .setIntent(pinIntent)
                    .build()

                shortcutManager.requestPinShortcut(pinShortcutInfo, null)
                Toast.makeText(this, R.string.toast_shortcut_sent, Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, R.string.toast_launcher_no_shortcut, Toast.LENGTH_SHORT).show()
            }
        } else {
            val shortcutIntent = Intent(this, ToggleActivity::class.java).apply {
                action = ToggleActivity.ACTION_TOGGLE
            }
            val addIntent = Intent().apply {
                putExtra(Intent.EXTRA_SHORTCUT_INTENT, shortcutIntent)
                putExtra(Intent.EXTRA_SHORTCUT_NAME, getString(R.string.label_toggle_sidebar))
                val iconResource = Intent.ShortcutIconResource.fromContext(
                    this@InteractionSettingsActivity,
                    R.mipmap.ic_launcher
                )
                putExtra(Intent.EXTRA_SHORTCUT_ICON_RESOURCE, iconResource)
                action = "com.android.launcher.action.INSTALL_SHORTCUT"
            }
            sendBroadcast(addIntent)
            Toast.makeText(this, R.string.toast_shortcut_added, Toast.LENGTH_SHORT).show()
        }
    }

    private fun showActionPicker(title: String, current: Int, onSelect: (Int) -> Unit) {
        val options = arrayOf(
            getString(R.string.action_none),
            getString(R.string.action_launcher),
            getString(R.string.action_screenshot),
            getString(R.string.action_last_app),
            getString(R.string.action_back),
            getString(R.string.action_home),
            getString(R.string.action_recents),
            getString(R.string.action_notifications),
            getString(R.string.action_quick_settings),
            getString(R.string.action_lock_screen),
            getString(R.string.action_power_menu),
            getString(R.string.action_flashlight),
            getString(R.string.action_camera),
            getString(R.string.action_rotation),
            getString(R.string.action_fav_app),
            getString(R.string.action_move_handle),
            "Media: Play / Pause",
            "Media: Next Track",
            "Media: Previous Track",
            "Do Not Disturb (DND) Toggle"
        )
        val values = intArrayOf(
            PanelPreferences.ACTION_NONE,
            PanelPreferences.ACTION_OPEN_LAUNCHER,
            PanelPreferences.ACTION_SCREENSHOT,
            PanelPreferences.ACTION_PREVIOUS_APP,
            PanelPreferences.ACTION_BACK,
            PanelPreferences.ACTION_HOME,
            PanelPreferences.ACTION_RECENTS,
            PanelPreferences.ACTION_NOTIFICATIONS,
            PanelPreferences.ACTION_QUICK_SETTINGS,
            PanelPreferences.ACTION_LOCK_SCREEN,
            PanelPreferences.ACTION_POWER_MENU,
            PanelPreferences.ACTION_FLASHLIGHT,
            PanelPreferences.ACTION_CAMERA,
            PanelPreferences.ACTION_AUTO_ROTATION,
            PanelPreferences.ACTION_OPEN_FAVORITE_APP,
            PanelPreferences.ACTION_MOVE_HANDLE,
            PanelPreferences.ACTION_MEDIA_PLAY_PAUSE,
            PanelPreferences.ACTION_MEDIA_NEXT,
            PanelPreferences.ACTION_MEDIA_PREV,
            PanelPreferences.ACTION_DND_TOGGLE
        )
        val selectedIndex = values.indexOf(current).coerceAtLeast(0)

        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setSingleChoiceItems(options, selectedIndex) { dialog, which ->
                val selectedAction = values[which]
                if (selectedAction == PanelPreferences.ACTION_OPEN_FAVORITE_APP) {
                    dialog.dismiss()
                    showAppSinglePicker(getString(R.string.picker_title_favorite)) { pkg ->
                        panelPrefs.favoriteAppPackage = pkg
                        onSelect(selectedAction)
                        loadCurrentSettings()
                        applyOnly()
                    }
                } else {
                    onSelect(selectedAction)
                    loadCurrentSettings()
                    applyOnly()
                    dialog.dismiss()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun actionLabel(action: Int): String = when (action) {
        PanelPreferences.ACTION_OPEN_LAUNCHER -> getString(R.string.action_launcher)
        PanelPreferences.ACTION_SCREENSHOT -> getString(R.string.action_screenshot)
        PanelPreferences.ACTION_PREVIOUS_APP -> getString(R.string.action_last_app)
        PanelPreferences.ACTION_BACK -> getString(R.string.action_back)
        PanelPreferences.ACTION_HOME -> getString(R.string.action_home)
        PanelPreferences.ACTION_RECENTS -> getString(R.string.action_recents)
        PanelPreferences.ACTION_NOTIFICATIONS -> getString(R.string.action_notifications)
        PanelPreferences.ACTION_QUICK_SETTINGS -> getString(R.string.action_quick_settings)
        PanelPreferences.ACTION_LOCK_SCREEN -> getString(R.string.action_lock_screen)
        PanelPreferences.ACTION_POWER_MENU -> getString(R.string.action_power_menu)
        PanelPreferences.ACTION_FLASHLIGHT -> getString(R.string.action_flashlight)
        PanelPreferences.ACTION_CAMERA -> getString(R.string.action_camera)
        PanelPreferences.ACTION_AUTO_ROTATION -> getString(R.string.action_rotation)
        PanelPreferences.ACTION_OPEN_FAVORITE_APP -> "Fav: ${panelPrefs.favoriteAppPackage.substringAfterLast(".").take(10)}"
        PanelPreferences.ACTION_MOVE_HANDLE -> getString(R.string.action_move_handle)
        PanelPreferences.ACTION_MEDIA_PLAY_PAUSE -> "Media: Play / Pause"
        PanelPreferences.ACTION_MEDIA_NEXT -> "Media: Next Track"
        PanelPreferences.ACTION_MEDIA_PREV -> "Media: Previous Track"
        PanelPreferences.ACTION_DND_TOGGLE -> "Do Not Disturb (DND)"
        else -> getString(R.string.action_none)
    }
}
