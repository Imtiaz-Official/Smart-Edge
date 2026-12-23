package com.imi.smartedge.sidebar.panel

import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.imi.smartedge.sidebar.panel.databinding.ActivitySettingsMiscBinding
import java.io.BufferedReader
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MiscellaneousSettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsMiscBinding
    private lateinit var panelPrefs: PanelPreferences
    private var isUpdatingToggle = false

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase))
    }

    private val importFilePicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        try {
            val stream = contentResolver.openInputStream(uri) ?: return@registerForActivityResult
            val json = BufferedReader(InputStreamReader(stream)).use { it.readText() }
            stream.close()
            val success = panelPrefs.importFromJson(json)
            if (success) {
                updateHomeButtonStyleLabel()
                applyGlobalRefresh()
                binding.root.showModernToast("Settings imported successfully!")
            } else {
                binding.root.showModernToast("Invalid backup file – import failed")
            }
        } catch (e: Exception) {
            binding.root.showModernToast("Could not read file: ${e.message}")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsMiscBinding.inflate(layoutInflater)
        setContentView(binding.root)

        panelPrefs = PanelPreferences(this)

        binding.toolbar.setNavigationOnClickListener { finish() }

        updateLanguageLabel()
        updateHomeButtonStyleLabel()

        binding.featureLanguage.setOnClickListener { showLanguagePicker() }
        binding.toggleHomeButtonStyle.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked || isUpdatingToggle) return@addOnButtonCheckedListener
            val newStyle = if (checkedId == R.id.btnHomeButtonPower) {
                PanelPreferences.STYLE_POWER
            } else {
                PanelPreferences.STYLE_CLASSIC
            }
            if (panelPrefs.homeButtonStyle != newStyle) {
                panelPrefs.homeButtonStyle = newStyle
                applyGlobalRefresh()
            }
        }

        binding.btnExportSettings.setOnClickListener {
            exportSettingsToDownloads()
        }

        binding.btnImportSettings.setOnClickListener {
            importFilePicker.launch("application/json")
        }

        binding.btnCrashLogs.setOnClickListener {
            showCrashLogDialog()
        }

        handleDeepLink()
    }

    private fun handleDeepLink() {
        val targetId = intent.getStringExtra(SettingsMainActivity.EXTRA_SCROLL_TO) ?: return
        val resolvedId = when (targetId) {
            "feature_export_settings" -> "btnExportSettings"
            "feature_import_settings" -> "btnImportSettings"
            "feature_crash_logs" -> "btnCrashLogs"
            else -> targetId
        }
        val viewId = resources.getIdentifier(resolvedId, "id", packageName)
        if (viewId != 0) {
            val targetView = findViewById<View>(viewId)
            targetView?.let { binding.miscScrollView.scrollToTargetView(it) }
        }
    }

    private fun updateLanguageLabel() {
        binding.featureLanguage.trailingText =
            LocaleHelper.getLanguageDisplayName(LocaleHelper.getPersistedLanguage(this))
    }

    private fun updateHomeButtonStyleLabel() {
        isUpdatingToggle = true
        binding.toggleHomeButtonStyle.check(
            if (panelPrefs.homeButtonStyle == PanelPreferences.STYLE_POWER) {
                R.id.btnHomeButtonPower
            } else {
                R.id.btnHomeButtonClassic
            }
        )
        isUpdatingToggle = false
    }

    private fun showLanguagePicker() {
        val currentLang = LocaleHelper.getPersistedLanguage(this)
        showSelectionSheet(
            title = getString(R.string.misc_app_language),
            headerIconRes = R.drawable.ic_row_language,
            options = listOf(
                SelectionOption("en", "English", "Default"),
                SelectionOption("ru", "Русский", "Russian"),
                SelectionOption("es", "Español", "Spanish"),
                SelectionOption("pt", "Português", "Portuguese"),
                SelectionOption("fr", "Français", "French"),
                SelectionOption("de", "Deutsch", "German"),
                SelectionOption("tr", "Türkçe", "Turkish"),
                SelectionOption("uk", "Українська", "Ukrainian"),
                SelectionOption("zh-CN", "简体中文", "Chinese (Simplified)"),
                SelectionOption("ja", "日本語", "Japanese"),
                SelectionOption("bn", "বাংলা", "Bengali"),
                SelectionOption("hi", "हिन्दी", "Hindi"),
                SelectionOption("id", "Bahasa Indonesia", "Indonesian"),
                SelectionOption("vi", "Tiếng Việt", "Vietnamese")
            ),
            selectedValue = currentLang
        ) { selected ->
            if (selected.value != currentLang) {
                panelPrefs.appLanguage = selected.value
                LocaleHelper.setLocale(this, selected.value)

                val intent = Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                }
                startActivity(intent)
                finish()
            }
        }
    }

    private fun showCrashLogDialog() {
        val log = CrashLogger.getCrashLog(this)
        if (log.isNullOrBlank()) {
            showConfirmationSheet(
                title = getString(R.string.misc_section_diagnostics),
                message = getString(R.string.misc_no_crash_logs),
                headerIconRes = R.drawable.ic_row_bug
            )
            return
        }

        showLogViewerSheet(
            title = getString(R.string.misc_crash_logs_title),
            subtitle = "Local crash & diagnostic report",
            logText = log,
            headerIconRes = R.drawable.ic_row_bug,
            onClear = {
                CrashLogger.clearCrashLog(this)
                binding.root.showModernToast("Logs cleared")
            }
        )
    }

    private fun exportSettingsToDownloads() {
        try {
            val json = panelPrefs.exportToJson()
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            val fileName = "smartedge_backup_$timestamp.json"
            val folderName = "SidePanel"

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                // Scoped storage — write via MediaStore to Downloads/SidePanel/
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/json")
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$folderName")
                }
                val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
                    binding.root.showModernToast("Saved to Downloads/$folderName/$fileName")
                } else {
                    binding.root.showModernToast("Export failed – could not create file")
                }
            } else {
                // Legacy — write directly to Downloads/SidePanel/
                val dir = java.io.File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    folderName
                )
                dir.mkdirs()
                java.io.File(dir, fileName).writeText(json)
                binding.root.showModernToast("Saved to Downloads/$folderName/$fileName")
            }
        } catch (e: Exception) {
            binding.root.showModernToast("Export failed: ${e.message}")
        }
    }

    private fun applyGlobalRefresh() {
        val intent = Intent(this, FloatingPanelService::class.java).apply {
            action = FloatingPanelService.ACTION_REFRESH
        }
        startService(intent)
    }
}
