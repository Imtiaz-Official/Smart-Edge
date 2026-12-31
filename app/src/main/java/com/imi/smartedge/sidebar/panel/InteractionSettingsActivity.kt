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

    private val shizukuDeadListener = rikka.shizuku.Shizuku.OnBinderDeadListener {
        runOnUiThread {
            if (!isDestroyed && !isFinishing) syncAutomationUIAndService()
        }
    }

    private val shizukuReceivedListener = rikka.shizuku.Shizuku.OnBinderReceivedListener {
        runOnUiThread {
            if (!isDestroyed && !isFinishing) syncAutomationUIAndService()
        }
    }

    override fun onStart() {
        super.onStart()
        try {
            rikka.shizuku.Shizuku.addBinderDeadListener(shizukuDeadListener)
            rikka.shizuku.Shizuku.addBinderReceivedListener(shizukuReceivedListener)
        } catch (_: Throwable) {}
    }

    override fun onStop() {
        super.onStop()
        try {
            rikka.shizuku.Shizuku.removeBinderDeadListener(shizukuDeadListener)
            rikka.shizuku.Shizuku.removeBinderReceivedListener(shizukuReceivedListener)
        } catch (_: Throwable) {}
    }

    override fun onResume() {
        super.onResume()
        syncAutomationUIAndService()
    }

    private fun syncAutomationUIAndService() {
        updateSecureSettingsUI()
        if (!canRunFloatingService(panelPrefs) && (panelPrefs.serviceEnabled || FloatingPanelService.isRunning)) {
            stopFloatingPanelService(disablePref = true)
        }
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
        val modeVal = panelPrefs.freeformWindowingModeInt
        binding.layoutCustomWindowingMode.trailingText = formatWindowingModeLabel(modeVal)

        // 3. SHORTCUTS & AUTOMATION (root detection completes asynchronously in updateSecureSettingsUI)
        binding.featureAutomationGestures.setCheckedSilently(
            panelPrefs.useAutomationForGestures && AutomationManager.hasFastAutomation()
        )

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
            binding.featureAutomationGestures.setCheckedSilently(panelPrefs.useAutomationForGestures)
            return
        }
        binding.btnAutomationSettings.trailingText = getString(R.string.perm_btn_configure)
        binding.featureAutomationGestures.setCheckedSilently(false)
        lifecycleScope.launch {
            val rootAvailable = withContext(Dispatchers.IO) { AutomationManager.isRootAvailable() }
            if (!isDestroyed && !isFinishing) {
                if (rootAvailable) {
                    binding.btnAutomationSettings.trailingText = getString(R.string.perm_status_active)
                    binding.featureAutomationGestures.setCheckedSilently(panelPrefs.useAutomationForGestures)
                } else {
                    binding.featureAutomationGestures.setCheckedSilently(false)
                }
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
            showSelectionSheet(
                title = getString(R.string.tap_gestures),
                subtitle = "Choose which pill gesture to customize",
                headerIconRes = R.drawable.ic_row_gesture,
                showSelectionCheck = false,
                options = listOf(
                    SelectionOption(0, "Single Tap Action", actionLabel(panelPrefs.tapAction)),
                    SelectionOption(1, "Double Tap Action", actionLabel(panelPrefs.doubleTapAction)),
                    SelectionOption(2, "Triple Tap Action", actionLabel(panelPrefs.tripleTapAction)),
                    SelectionOption(3, "Long Press Action", actionLabel(panelPrefs.longPressAction))
                )
            ) { selected ->
                when (selected.value) {
                    0 -> showActionPicker("Single Tap", panelPrefs.tapAction) { panelPrefs.tapAction = it }
                    1 -> showActionPicker("Double Tap", panelPrefs.doubleTapAction) { panelPrefs.doubleTapAction = it }
                    2 -> showActionPicker("Triple Tap", panelPrefs.tripleTapAction) { panelPrefs.tripleTapAction = it }
                    3 -> showActionPicker("Long Press", panelPrefs.longPressAction) { panelPrefs.longPressAction = it }
                }
            }
        }

        binding.featureHaptic.setOnCheckedChangeListener { isChecked ->
            panelPrefs.hapticEnabled = isChecked
            beginSmoothTransition()
            binding.layoutHapticIntensity.visibility = if (isChecked) View.VISIBLE else View.GONE
            if (isChecked) ActionDispatcher.vibrateHaptic(this, panelPrefs)
        }

        binding.featureHapticIntensity.setOnClickListener {
            showSelectionSheet(
                title = "Haptic Intensity",
                headerIconRes = R.drawable.ic_row_vibration,
                options = listOf(
                    SelectionOption(PanelPreferences.HAPTIC_LIGHT, "Light (Tick)", "Subtle tactile tick feedback"),
                    SelectionOption(PanelPreferences.HAPTIC_MEDIUM, "Medium (Click)", "Balanced crisp vibration pulse"),
                    SelectionOption(PanelPreferences.HAPTIC_STRONG, "Strong (Heavy Click)", "Firm mechanical click feedback")
                ),
                selectedValue = panelPrefs.hapticIntensity
            ) { selected ->
                panelPrefs.hapticIntensity = selected.value
                binding.featureHapticIntensity.trailingText = selected.title
                ActionDispatcher.vibrateHaptic(this, panelPrefs)
            }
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
            showSelectionSheet(
                title = getString(R.string.notch_tap_gestures),
                subtitle = "Assign actions to camera cutout taps",
                headerIconRes = R.drawable.ic_row_gesture,
                showSelectionCheck = false,
                options = listOf(
                    SelectionOption(0, "Single Tap Action", actionLabel(panelPrefs.notchTapAction)),
                    SelectionOption(1, "Double Tap Action", actionLabel(panelPrefs.notchDoubleTapAction)),
                    SelectionOption(2, "Triple Tap Action", actionLabel(panelPrefs.notchTripleTapAction)),
                    SelectionOption(3, "Long Press Action", actionLabel(panelPrefs.notchLongPressAction))
                )
            ) { selected ->
                when (selected.value) {
                    0 -> showActionPicker("Notch Single Tap", panelPrefs.notchTapAction) { panelPrefs.notchTapAction = it }
                    1 -> showActionPicker("Notch Double Tap", panelPrefs.notchDoubleTapAction) { panelPrefs.notchDoubleTapAction = it }
                    2 -> showActionPicker("Notch Triple Tap", panelPrefs.notchTripleTapAction) { panelPrefs.notchTripleTapAction = it }
                    3 -> showActionPicker("Notch Long Press", panelPrefs.notchLongPressAction) { panelPrefs.notchLongPressAction = it }
                }
            }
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
            showSelectionSheet(
                title = getString(R.string.dialog_freeform_window_size),
                headerIconRes = R.drawable.ic_row_split,
                options = listOf(
                    SelectionOption(PanelPreferences.FREEFORM_MODE_STANDARD, getString(R.string.freeform_size_standard), "Centered 80% floating window"),
                    SelectionOption(PanelPreferences.FREEFORM_MODE_PORTRAIT, getString(R.string.freeform_size_portrait), "Tall narrow phone-proportioned window"),
                    SelectionOption(PanelPreferences.FREEFORM_MODE_MAXIMIZED, getString(R.string.freeform_size_maximized), "Full available screen bounds")
                ),
                selectedValue = panelPrefs.freeformWindowMode
            ) { selected ->
                panelPrefs.freeformWindowMode = selected.value
                binding.layoutFreeformSize.trailingText = selected.title
            }
        }

        binding.layoutCustomWindowingMode.setOnClickListener {
            val defaultMode = if (VivoUtils.isVivo()) 106 else 5
            showNumberInputSheet(
                title = getString(R.string.dialog_custom_windowing_mode),
                subtitle = "Override OEM freeform launch flag",
                hint = "Enter Windowing Mode ID",
                initialValue = panelPrefs.freeformWindowingModeInt.toString(),
                helperNote = "Common OEM Windowing IDs:\n• OriginOS / Vivo / iQOO: 106\n• Nothing OS: 102\n• Xiaomi / HyperOS: 12\n• Realme / Oppo / OnePlus: 100\n• AOSP Default: 5"
            ) { parsed ->
                val newVal = parsed ?: defaultMode
                panelPrefs.freeformWindowingModeInt = newVal
                binding.layoutCustomWindowingMode.trailingText = formatWindowingModeLabel(newVal)
                applyOnly()
            }
        }

        binding.layoutFreeformUseShell.setOnCheckedChangeListener { isChecked ->
            if (isChecked && !AutomationManager.isAutomationPossible()) {
                binding.layoutFreeformUseShell.setCheckedSilently(false)
                showConfirmationSheet(
                    title = getString(R.string.dialog_permission_required),
                    message = getString(R.string.dialog_native_shell_desc),
                    headerIconRes = R.drawable.ic_row_shizuku
                )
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
            if (!isChecked && !canRunFloatingService(panelPrefs)) {
                stopFloatingPanelService(disablePref = true)
            } else {
                applyOnly()
            }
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
            showSelectionSheet(
                title = getString(R.string.appearance_auto_close),
                headerIconRes = R.drawable.ic_row_timer,
                options = listOf(
                    SelectionOption(0, getString(R.string.auto_close_never), "Keep sidebar open until you close it"),
                    SelectionOption(3, getString(R.string.auto_close_3s), "Dismiss after 3 seconds idle"),
                    SelectionOption(5, getString(R.string.auto_close_5s), "Dismiss after 5 seconds idle"),
                    SelectionOption(10, getString(R.string.auto_close_10s), "Dismiss after 10 seconds idle")
                ),
                selectedValue = panelPrefs.autoCloseTimeout
            ) { selected ->
                panelPrefs.autoCloseTimeout = selected.value
                binding.featureAutoClose.trailingText = selected.title
                applyOnly()
            }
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
            showSelectionSheet(
                title = getString(R.string.feature_anim_feel_label),
                headerIconRes = R.drawable.ic_row_speed,
                options = listOf(
                    SelectionOption(200, getString(R.string.anim_calm), "Gentle relaxed spring motion"),
                    SelectionOption(400, getString(R.string.anim_balanced), "Recommended natural physics"),
                    SelectionOption(700, getString(R.string.anim_feel_snappy), "Crisp responsive feel"),
                    SelectionOption(1000, getString(R.string.anim_instant), "Ultra-fast transitions"),
                    SelectionOption(0, getString(R.string.anim_disabled), "No spring motion")
                ),
                selectedValue = panelPrefs.animSpeed
            ) { selected ->
                panelPrefs.animSpeed = selected.value
                binding.featureAnimFeel.trailingText = selected.title
                applyOnly()
            }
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
        showConfirmationSheet(
            title = getString(R.string.dialog_automation_title),
            message = getString(R.string.dialog_automation_msg),
            headerIconRes = R.drawable.ic_row_shizuku,
            positiveText = getString(R.string.btn_setup),
            negativeText = getString(android.R.string.cancel)
        ) {
            SecureSettingsDialog.show(this) {
                updateSecureSettingsUI()
                if (AutomationManager.isAutomationPossible()) {
                    panelPrefs.useAutomationForGestures = true
                    binding.featureAutomationGestures.setCheckedSilently(true)
                    applyOnly()
                }
            }
        }
    }

    private fun showAppMultiPicker(title: String, currentSelected: List<String>, onSave: (List<String>) -> Unit) {
        showAppPickerSheet(
            lifecycleScope = lifecycleScope,
            title = title,
            subtitle = "Select apps to include",
            headerIconRes = R.drawable.ic_row_apps,
            multiSelect = true,
            initialSelectedPackages = currentSelected,
            onMultiSave = onSave
        )
    }

    private fun showAppSinglePicker(title: String, onSelect: (String) -> Unit) {
        showAppPickerSheet(
            lifecycleScope = lifecycleScope,
            title = title,
            subtitle = "Choose one app",
            headerIconRes = R.drawable.ic_row_apps,
            multiSelect = false,
            onSingleSelect = onSelect
        )
    }

    private fun applyOnly() {
        notifyFloatingPanelRefresh()
    }

    private fun formatWindowingModeLabel(mode: Int): String = when (mode) {
        106 -> "106 (OriginOS)"
        5 -> "5 (Standard)"
        else -> mode.toString()
    }

    private fun pinShortcut() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            val shortcutManager = getSystemService(android.content.pm.ShortcutManager::class.java) ?: return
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
                binding.root.showModernToast(getString(R.string.toast_shortcut_sent))
            } else {
                binding.root.showModernToast(getString(R.string.toast_launcher_no_shortcut))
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
            binding.root.showModernToast(getString(R.string.toast_shortcut_added))
        }
    }

    private fun showActionPicker(title: String, current: Int, onSelect: (Int) -> Unit) {
        val actionOptions = listOf(
            SelectionOption(PanelPreferences.ACTION_NONE, getString(R.string.action_none)),
            SelectionOption(PanelPreferences.ACTION_OPEN_LAUNCHER, getString(R.string.action_launcher)),
            SelectionOption(PanelPreferences.ACTION_SCREENSHOT, getString(R.string.action_screenshot)),
            SelectionOption(PanelPreferences.ACTION_PREVIOUS_APP, getString(R.string.action_last_app)),
            SelectionOption(PanelPreferences.ACTION_BACK, getString(R.string.action_back)),
            SelectionOption(PanelPreferences.ACTION_HOME, getString(R.string.action_home)),
            SelectionOption(PanelPreferences.ACTION_RECENTS, getString(R.string.action_recents)),
            SelectionOption(PanelPreferences.ACTION_NOTIFICATIONS, getString(R.string.action_notifications)),
            SelectionOption(PanelPreferences.ACTION_QUICK_SETTINGS, getString(R.string.action_quick_settings)),
            SelectionOption(PanelPreferences.ACTION_LOCK_SCREEN, getString(R.string.action_lock_screen)),
            SelectionOption(PanelPreferences.ACTION_POWER_MENU, getString(R.string.action_power_menu)),
            SelectionOption(PanelPreferences.ACTION_FLASHLIGHT, getString(R.string.action_flashlight)),
            SelectionOption(PanelPreferences.ACTION_CAMERA, getString(R.string.action_camera)),
            SelectionOption(PanelPreferences.ACTION_AUTO_ROTATION, getString(R.string.action_rotation)),
            SelectionOption(PanelPreferences.ACTION_OPEN_FAVORITE_APP, getString(R.string.action_fav_app), "Pick a dedicated app to open"),
            SelectionOption(PanelPreferences.ACTION_MOVE_HANDLE, getString(R.string.action_move_handle)),
            SelectionOption(PanelPreferences.ACTION_MEDIA_PLAY_PAUSE, "Media: Play / Pause"),
            SelectionOption(PanelPreferences.ACTION_MEDIA_NEXT, "Media: Next Track"),
            SelectionOption(PanelPreferences.ACTION_MEDIA_PREV, "Media: Previous Track"),
            SelectionOption(PanelPreferences.ACTION_DND_TOGGLE, "Do Not Disturb (DND) Toggle")
        )

        showSelectionSheet(
            title = title,
            headerIconRes = R.drawable.ic_row_gesture,
            options = actionOptions,
            selectedValue = current
        ) { selected ->
            val selectedAction = selected.value
            if (selectedAction == PanelPreferences.ACTION_OPEN_FAVORITE_APP) {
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
            }
        }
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
