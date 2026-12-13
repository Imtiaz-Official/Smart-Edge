package com.imi.smartedge.sidebar.panel

import android.Manifest
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatDialog
import androidx.core.content.ContextCompat
import androidx.fragment.app.DialogFragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView

class SecureSettingsDialog : DialogFragment() {

    private var onPermissionGranted: (() -> Unit)? = null
    private lateinit var tvStatus: TextView
    private lateinit var tvAutoStatus: TextView

    private val shizukuListener = rikka.shizuku.Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == 1001 && grantResult == PackageManager.PERMISSION_GRANTED) {
            try {
                val packageName = requireContext().packageName
                val sh = "pm grant $packageName android.permission.WRITE_SECURE_SETTINGS"
                val process = rikka.shizuku.Shizuku.newProcess(arrayOf("sh", "-c", sh), null, null)
                process.waitFor()
            } catch (_: Exception) {}
            activity?.runOnUiThread { refreshUI() }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            rikka.shizuku.Shizuku.addRequestPermissionResultListener(shizukuListener)
        } catch (_: Exception) {}
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            rikka.shizuku.Shizuku.removeRequestPermissionResultListener(shizukuListener)
        } catch (_: Exception) {}
    }

    companion object {
        const val TAG = "SecureSettingsDialog"

        fun show(context: Context, onPermissionGranted: () -> Unit) {
            val dialog = SecureSettingsDialog()
            dialog.onPermissionGranted = onPermissionGranted
            (context as? androidx.fragment.app.FragmentActivity)?.let {
                dialog.show(it.supportFragmentManager, TAG)
            }
        }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = AppCompatDialog(requireContext(), R.style.SidePanel_CenteredModalWindow)
        dialog.configureCenteredWindow()
        dialog.setCanceledOnTouchOutside(true)
        return dialog
    }

    override fun onCreateView(
        inflater: android.view.LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val ctx = requireContext()
        val density = ctx.resources.displayMetrics.density
        val packageName = ctx.packageName
        val adbCommand = "adb shell pm grant $packageName android.permission.WRITE_SECURE_SETTINGS"

        val colorOnSurface = ctx.resolveM3Color(com.google.android.material.R.attr.colorOnSurface)
        val colorOnSurfaceVariant = ctx.resolveM3Color(com.google.android.material.R.attr.colorOnSurfaceVariant)
        val colorOutlineVariant = ctx.resolveM3Color(com.google.android.material.R.attr.colorOutlineVariant)
        val colorSurfaceContainer = ctx.resolveM3Color(com.google.android.material.R.attr.colorSurfaceContainer)
        val colorSurfaceContainerLowest = ctx.resolveM3Color(com.google.android.material.R.attr.colorSurfaceContainerLowest)
        val badgeBg = ContextCompat.getColor(ctx, R.color.badge_interaction_bg)
        val badgeFg = ContextCompat.getColor(ctx, R.color.badge_interaction_fg)
        val grantedColor = ContextCompat.getColor(ctx, R.color.badge_guide_fg)

        val (overlay, _, bodyHost) = ctx.createCenteredModalCard(
            title = getString(R.string.perm_automation_title),
            subtitle = "Root & Shizuku system automation",
            headerIconRes = R.drawable.ic_row_shizuku,
            iconBgColor = badgeBg,
            iconTintColor = badgeFg,
            onClose = { dismiss() }
        )

        val isGranted = ctx.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED
        val isAutoActive = AutomationManager.isAutomationPossible()

        val modalPalette = ctx.resolveModalPalette()
        val statusBox = MaterialCardView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (14 * density).toInt() }
            radius = 16 * density
            cardElevation = 0f
            setContentPadding(0, 0, 0, 0)
            setCardBackgroundColor(modalPalette.optionBg)
            strokeWidth = (1 * density).toInt()
            strokeColor = modalPalette.optionStroke
        }
        val statusCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((14 * density).toInt(), (12 * density).toInt(), (14 * density).toInt(), (12 * density).toInt())
        }
        tvStatus = TextView(ctx).apply {
            text = if (isGranted) "Permission: Granted" else "Permission: Missing"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(if (isGranted) grantedColor else colorOnSurfaceVariant)
            if (isGranted) typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }
        tvAutoStatus = TextView(ctx).apply {
            text = when {
                AutomationManager.isRootAvailable() -> "Engine: Root Active"
                AutomationManager.isShizukuAvailable() -> "Engine: Shizuku Active"
                else -> "Engine: Service Not Running"
            }
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(if (isAutoActive) grantedColor else colorOnSurfaceVariant)
            if (isAutoActive) typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(0, (3 * density).toInt(), 0, 0)
        }
        statusCol.addView(tvStatus)
        statusCol.addView(tvAutoStatus)
        statusBox.addView(statusCol)
        bodyHost.addView(statusBox)

        // Container Card for Shizuku + Root
        val rowsCard = MaterialCardView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (14 * density).toInt() }
            radius = 18 * density
            cardElevation = 0f
            setContentPadding(0, 0, 0, 0)
            setCardBackgroundColor(modalPalette.optionBg)
            strokeWidth = (1 * density).toInt()
            strokeColor = modalPalette.optionStroke
        }
        val rowsContainer = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((14 * density).toInt(), (4 * density).toInt(), (14 * density).toInt(), (4 * density).toInt())
        }

        rowsContainer.addView(createAutomationRow(ctx, density, "Shizuku", "Wireless ADB automation",
            onGrant = {
                try {
                    if (rikka.shizuku.Shizuku.pingBinder()) {
                        if (rikka.shizuku.Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                            val sh = "pm grant $packageName android.permission.WRITE_SECURE_SETTINGS"
                            val process = rikka.shizuku.Shizuku.newProcess(arrayOf("sh", "-c", sh), null, null)
                            process.waitFor()
                            refreshUI()
                        } else {
                            rikka.shizuku.Shizuku.requestPermission(1001)
                        }
                    }
                } catch (_: Exception) {}
            },
            onRevoke = {
                try {
                    if (rikka.shizuku.Shizuku.pingBinder()) {
                        if (rikka.shizuku.Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                            val sh = "pm revoke $packageName android.permission.WRITE_SECURE_SETTINGS"
                            val process = rikka.shizuku.Shizuku.newProcess(arrayOf("sh", "-c", sh), null, null)
                            process.waitFor()
                            refreshUI()
                        }
                    }
                } catch (_: Exception) {}
            }
        ))

        rowsContainer.addView(View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (1 * density).toInt())
            setBackgroundColor(colorOutlineVariant)
            alpha = 0.55f
        })

        rowsContainer.addView(createAutomationRow(ctx, density, "Root Access", "Direct system grant",
            onGrant = {
                AutomationManager.requestRootPermission { success ->
                    if (success) {
                        try {
                            val p = Runtime.getRuntime().exec(arrayOf("su", "-c", "pm grant $packageName android.permission.WRITE_SECURE_SETTINGS"))
                            p.waitFor()
                            activity?.runOnUiThread { refreshUI() }
                        } catch (_: Exception) {}
                    }
                }
            },
            onRevoke = {
                try {
                    val p = Runtime.getRuntime().exec(arrayOf("su", "-c", "pm revoke $packageName android.permission.WRITE_SECURE_SETTINGS"))
                    p.waitFor()
                    activity?.runOnUiThread { refreshUI() }
                } catch (_: Exception) {}
            }
        ))

        rowsCard.addView(rowsContainer)
        bodyHost.addView(rowsCard)

        // ADB Section
        val adbHeaderRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (4 * density).toInt() }
        }
        adbHeaderRow.addView(TextView(ctx).apply {
            text = "MANUAL SETUP (ADB)"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTextColor(colorOnSurfaceVariant)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            letterSpacing = 0.08f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        adbHeaderRow.addView(
            MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                setText(R.string.btn_copy)
                strokeWidth = 0
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setOnClickListener {
                    val clipboard = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("ADB Command", adbCommand))
                    bodyHost.showModernToast("Command copied to clipboard")
                }
            }
        )
        bodyHost.addView(adbHeaderRow)

        val adbCard = MaterialCardView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            radius = 14 * density
            cardElevation = 0f
            setContentPadding(0, 0, 0, 0)
            setCardBackgroundColor(modalPalette.wellBg)
            strokeWidth = (1 * density).toInt()
            strokeColor = modalPalette.optionStroke
            setOnClickListener {
                val clipboard = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("ADB Command", adbCommand))
                bodyHost.showModernToast("Command copied to clipboard")
            }
            addView(TextView(ctx).apply {
                text = adbCommand
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setTextColor(colorOnSurface)
                typeface = Typeface.MONOSPACE
                setPadding((12 * density).toInt(), (10 * density).toInt(), (12 * density).toInt(), (10 * density).toInt())
            })
        }
        bodyHost.addView(adbCard)

        bodyHost.addView(MaterialButton(ctx).apply {
            text = "Done"
            cornerRadius = (24 * density).toInt()
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (48 * density).toInt()
            ).apply { topMargin = (16 * density).toInt() }
            setOnClickListener { dismiss() }
        })

        return overlay
    }

    private fun createAutomationRow(
        ctx: Context,
        density: Float,
        title: String,
        subtitle: String,
        onGrant: () -> Unit,
        onRevoke: () -> Unit
    ): View {
        val colorOnSurface = ctx.resolveM3Color(com.google.android.material.R.attr.colorOnSurface)
        val colorOnSurfaceVariant = ctx.resolveM3Color(com.google.android.material.R.attr.colorOnSurfaceVariant)
        val colorError = ctx.resolveM3Color(com.google.android.material.R.attr.colorError)

        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, (10 * density).toInt(), 0, (10 * density).toInt())
        }

        val textCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = (8 * density).toInt()
            }
        }
        textCol.addView(TextView(ctx).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(colorOnSurface)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        })
        textCol.addView(TextView(ctx).apply {
            text = subtitle
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(colorOnSurfaceVariant)
        })
        row.addView(textCol)

        row.addView(
            MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                setText(R.string.btn_revoke)
                strokeWidth = 0
                setTextColor(colorError)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                minWidth = 0
                setPadding((8 * density).toInt(), 0, (8 * density).toInt(), 0)
                setOnClickListener { onRevoke() }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    (36 * density).toInt()
                ).apply { marginEnd = (4 * density).toInt() }
            }
        )

        row.addView(
            MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                setText(R.string.btn_grant)
                cornerRadius = (18 * density).toInt()
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                minWidth = 0
                setPadding((12 * density).toInt(), 0, (12 * density).toInt(), 0)
                setOnClickListener { onGrant() }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    (36 * density).toInt()
                )
            }
        )
        return row
    }

    private fun refreshUI() {
        if (!::tvStatus.isInitialized || !::tvAutoStatus.isInitialized) return

        val ctx = requireContext()
        val grantedColor = ContextCompat.getColor(ctx, R.color.badge_guide_fg)
        val mutedColor = ctx.resolveM3Color(com.google.android.material.R.attr.colorOnSurfaceVariant)

        val isGranted = ctx.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED
        tvStatus.text = if (isGranted) "Permission: Granted" else "Permission: Missing"
        tvStatus.setTextColor(if (isGranted) grantedColor else mutedColor)
        tvStatus.typeface = Typeface.create("sans-serif-medium", if (isGranted) Typeface.BOLD else Typeface.NORMAL)

        val isAutomationPossible = AutomationManager.isAutomationPossible()
        tvAutoStatus.text = if (isAutomationPossible) {
            when {
                AutomationManager.isRootAvailable() -> "Engine: Root Active"
                AutomationManager.isShizukuAvailable() -> "Engine: Shizuku Active"
                else -> "Engine: Active"
            }
        } else {
            "Engine: Service Not Running"
        }
        tvAutoStatus.setTextColor(if (isAutomationPossible) grantedColor else mutedColor)
        tvAutoStatus.typeface = Typeface.create("sans-serif-medium", if (isAutomationPossible) Typeface.BOLD else Typeface.NORMAL)

        if (isAutomationPossible) {
            onPermissionGranted?.invoke()
        }

        applyOnly()
    }

    private fun applyOnly() {
        try {
            val intent = Intent(requireContext(), FloatingPanelService::class.java).apply {
                action = FloatingPanelService.ACTION_REFRESH
            }
            requireContext().startService(intent)
        } catch (_: Exception) {}
    }
}
