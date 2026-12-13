package com.imi.smartedge.sidebar.panel

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.appcompat.app.AppCompatActivity
import com.imi.smartedge.sidebar.panel.databinding.ActivityHowToUseBinding

class HowToUseActivity : AppCompatActivity() {

    private lateinit var binding: ActivityHowToUseBinding

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityHowToUseBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.toolbar.setNavigationOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }

        setupDemoTabs()
        setupLinks()
    }

    private fun setupDemoTabs() {
        binding.chipGroupDemo.setOnCheckedStateChangeListener { _, checkedIds ->
            when (checkedIds.firstOrNull()) {
                R.id.chipDemoDrawer -> {
                    binding.demoView.setMode(HowToUseDemoView.DemoMode.DRAWER)
                    binding.tvDemoCaption.setText(R.string.guide_caption_drawer)
                }
                R.id.chipDemoFreeform -> {
                    binding.demoView.setMode(HowToUseDemoView.DemoMode.FREEFORM)
                    binding.tvDemoCaption.setText(R.string.guide_caption_freeform)
                }
                R.id.chipDemoSlide -> {
                    binding.demoView.setMode(HowToUseDemoView.DemoMode.SLIDE)
                    binding.tvDemoCaption.setText(R.string.guide_caption_slide)
                }
                else -> {
                    binding.demoView.setMode(HowToUseDemoView.DemoMode.SWIPE)
                    binding.tvDemoCaption.setText(R.string.guide_caption_swipe)
                }
            }
        }
    }

    private fun setupLinks() {
        binding.rowTipHandle.setOnClickListener {
            startActivity(Intent(this, HandleSettingsActivity::class.java))
        }

        binding.rowTipWindow.setOnClickListener {
            startActivity(Intent(this, InteractionSettingsActivity::class.java).apply {
                putExtra(SettingsMainActivity.EXTRA_SCROLL_TO, "feature_freeform")
            })
        }

        binding.rowTipGestures.setOnClickListener {
            startActivity(Intent(this, InteractionSettingsActivity::class.java).apply {
                putExtra(SettingsMainActivity.EXTRA_SCROLL_TO, "feature_slide_brightness")
            })
        }

        binding.rowTipStyle.setOnClickListener {
            startActivity(Intent(this, AppearanceSettingsActivity::class.java))
        }

        binding.rowPermissionsHelp.setOnClickListener {
            startActivity(Intent(this, PermissionsActivity::class.java))
        }

        binding.btnTrySidebar.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                startActivity(Intent(this, PermissionsActivity::class.java))
                return@setOnClickListener
            }
            val intent = Intent(this, FloatingPanelService::class.java).apply {
                action = FloatingPanelService.ACTION_OPEN
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        }
    }
}
