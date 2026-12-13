package com.imi.smartedge.sidebar.panel

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.transition.ChangeBounds
import android.transition.Fade
import android.transition.TransitionManager
import android.transition.TransitionSet
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import com.imi.smartedge.sidebar.panel.databinding.ActivitySettingsToolsBinding

class ToolsSettingsActivity : AppCompatActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase))
    }

    private lateinit var binding: ActivitySettingsToolsBinding
    private lateinit var panelPrefs: PanelPreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsToolsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { onBackPressedDispatcher.onBackPressed() }

        panelPrefs = PanelPreferences(this)

        loadCurrentSettings()
        setupListeners()
        handleDeepLink()
    }

    private fun handleDeepLink() {
        val targetId = intent.getStringExtra(SettingsMainActivity.EXTRA_SCROLL_TO) ?: return
        if (targetId != "feature_tools_master" && !panelPrefs.showTools) {
            binding.layoutToolsSubOptions.visibility = View.VISIBLE
        }
        val viewId = resources.getIdentifier(targetId, "id", packageName)
        if (viewId != 0) {
            val targetView = findViewById<View>(viewId)
            targetView?.let { binding.toolsScrollView.scrollToTargetView(it) }
        }
    }

    private fun loadCurrentSettings() {
        val toolsEnabled = panelPrefs.showTools
        binding.featureToolsMaster.setCheckedSilently(toolsEnabled)
        binding.layoutToolsSubOptions.visibility = if (toolsEnabled) View.VISIBLE else View.GONE

        binding.featureSysInfo.setCheckedSilently(panelPrefs.showSysInfo)
        binding.featurePowerMenu.setCheckedSilently(panelPrefs.showPowerMenu)
        binding.featureVolumeKeys.setCheckedSilently(panelPrefs.showVolumeKeys)
        binding.featureBrightnessKeys.setCheckedSilently(panelPrefs.showBrightnessKeys)
        binding.featureScreenshot.setCheckedSilently(panelPrefs.showScreenshotTool)
        binding.featureToolsPanel.setCheckedSilently(panelPrefs.showToolsPanelButton)
    }

    private fun setupListeners() {
        binding.featureToolsMaster.setOnCheckedChangeListener { isChecked ->
            panelPrefs.showTools = isChecked
            val transition = TransitionSet().apply {
                ordering = TransitionSet.ORDERING_TOGETHER
                addTransition(ChangeBounds())
                addTransition(Fade())
                duration = 320L
                interpolator = FastOutSlowInInterpolator()
            }
            TransitionManager.beginDelayedTransition(
                binding.toolsScrollView as? ViewGroup ?: binding.layoutToolsSubOptions,
                transition
            )
            binding.layoutToolsSubOptions.visibility = if (isChecked) View.VISIBLE else View.GONE
            applyOnly()
        }

        binding.featureSysInfo.setOnCheckedChangeListener { isChecked ->
            panelPrefs.showSysInfo = isChecked
            applyOnly()
        }

        binding.featurePowerMenu.setOnCheckedChangeListener { isChecked ->
            panelPrefs.showPowerMenu = isChecked
            applyOnly()
        }

        binding.featureVolumeKeys.setOnCheckedChangeListener { isChecked ->
            panelPrefs.showVolumeKeys = isChecked
            applyOnly()
        }

        binding.featureBrightnessKeys.setOnCheckedChangeListener { isChecked ->
            panelPrefs.showBrightnessKeys = isChecked
            applyOnly()
        }

        binding.featureScreenshot.setOnCheckedChangeListener { isChecked ->
            panelPrefs.showScreenshotTool = isChecked
            applyOnly()
        }

        binding.featureToolsPanel.setOnCheckedChangeListener { isChecked ->
            panelPrefs.showToolsPanelButton = isChecked
            applyOnly()
        }
    }

    private fun applyOnly() {
        val intent = Intent(this, FloatingPanelService::class.java).apply {
            action = FloatingPanelService.ACTION_REFRESH
        }
        startService(intent)
    }
}
