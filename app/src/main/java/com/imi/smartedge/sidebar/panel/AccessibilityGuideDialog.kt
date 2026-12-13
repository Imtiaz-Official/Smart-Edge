package com.imi.smartedge.sidebar.panel

import android.app.Dialog
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatDialog
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.fragment.app.DialogFragment
import com.google.android.material.button.MaterialButton

/**
 * A centered M3 modal dialog that shows OEM-specific step-by-step guidance
 * for enabling the SidePanel accessibility service.
 */
class AccessibilityGuideDialog : DialogFragment() {

    companion object {
        const val TAG = "AccessibilityGuideDialog"

        fun newInstance() = AccessibilityGuideDialog()

        // OEM detection helpers
        private fun manufacturer() = Build.MANUFACTURER.lowercase()
        private fun brand() = Build.BRAND.lowercase()

        private fun isMiui(): Boolean {
            return try {
                val clazz = Class.forName("android.os.SystemProperties")
                val getMethod = clazz.getMethod("get", String::class.java)
                val propValue = getMethod.invoke(null, "ro.miui.ui.version.name") as? String
                val isMiuiDevice = propValue != null && propValue.isNotBlank()
                isMiuiDevice
            } catch (e: Exception) {
                val m = manufacturer(); val b = brand()
                m.contains("xiaomi") || b.contains("xiaomi") ||
                        b.contains("redmi") || b.contains("poco")
            }
        }

        private fun isSamsung() = manufacturer().contains("samsung")
        private fun isOppoColorOS(): Boolean {
            val m = manufacturer(); val b = brand()
            return m.contains("oppo") || b.contains("oppo") ||
                    b.contains("realme") || b.contains("oneplus")
        }
        private fun isVivo(): Boolean {
            val m = manufacturer(); val b = brand()
            return m.contains("vivo") || b.contains("vivo")
        }
        private fun isHuawei(): Boolean {
            val m = manufacturer(); val b = brand()
            return m.contains("huawei") || b.contains("huawei") || b.contains("honor")
        }
    }

    // Data class for each step
    private data class OemGuide(
        val title: String,
        val subtitle: String,
        val icon: Int,            // drawable res (android system icon)
        val steps: List<String>
    )

    private fun detectGuide(): OemGuide {
        return when {
            isMiui() -> OemGuide(
                title = "MIUI / HyperOS",
                subtitle = "Xiaomi · POCO · Redmi",
                icon = android.R.drawable.ic_menu_manage,
                steps = listOf(
                    "Tap \"Open Settings\" below",
                    "Scroll down and tap \"Installed apps\"",
                    "Find \"Smart Edge\" and tap it",
                    "Toggle the switch to ON",
                    "Tap \"Allow\" on the confirmation dialog"
                )
            )
            isSamsung() -> OemGuide(
                title = "One UI",
                subtitle = "Samsung Galaxy",
                icon = android.R.drawable.ic_menu_manage,
                steps = listOf(
                    "Tap \"Open Settings\" below",
                    "Scroll down to \"Installed apps\"",
                    "Tap \"Smart Edge\"",
                    "Toggle the switch to ON",
                    "Tap \"Allow\" on the prompt"
                )
            )
            isOppoColorOS() -> OemGuide(
                title = "ColorOS / Realme UI",
                subtitle = "OPPO · Realme · OnePlus",
                icon = android.R.drawable.ic_menu_manage,
                steps = listOf(
                    "Tap \"Open Settings\" below",
                    "Tap \"Downloaded apps\" or \"Installed services\"",
                    "Find and tap \"Smart Edge\"",
                    "Toggle the switch to ON",
                    "Confirm with \"Allow\""
                )
            )
            isVivo() -> OemGuide(
                title = "FunTouch OS / OriginOS",
                subtitle = "Vivo",
                icon = android.R.drawable.ic_menu_manage,
                steps = listOf(
                    "Tap \"Open Settings\" below",
                    "Scroll to \"Installed apps\" section",
                    "Select \"Smart Edge\"",
                    "Turn the toggle ON",
                    "Tap \"OK\" to confirm"
                )
            )
            isHuawei() -> OemGuide(
                title = "EMUI / HarmonyOS",
                subtitle = "Huawei · Honor",
                icon = android.R.drawable.ic_menu_manage,
                steps = listOf(
                    "Tap \"Open Settings\" below",
                    "Go to \"Installed apps\"",
                    "Find \"Smart Edge\" in the list",
                    "Enable the toggle",
                    "Tap \"OK\" to confirm"
                )
            )
            else -> OemGuide(
                title = "Android",
                subtitle = "Stock / Pixel / Other",
                icon = android.R.drawable.ic_menu_manage,
                steps = listOf(
                    "Tap \"Open Settings\" below",
                    "Go to \"Downloaded apps\" or \"Installed services\"",
                    "Find \"Smart Edge\" and tap it",
                    "Toggle the switch to ON",
                    "Tap \"Allow\" on the confirmation"
                )
            )
        }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = AppCompatDialog(requireContext(), R.style.SidePanel_CenteredModalWindow)
        dialog.configureCenteredWindow()
        dialog.setCanceledOnTouchOutside(true)
        return dialog
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val ctx = requireContext()
        val density = ctx.resources.displayMetrics.density

        val guide = detectGuide()

        val colorPrimary = ctx.resolveM3Color(com.google.android.material.R.attr.colorPrimary)
        val colorPrimaryContainer = ctx.resolveM3Color(com.google.android.material.R.attr.colorPrimaryContainer)
        val colorOnSurface = ctx.resolveM3Color(com.google.android.material.R.attr.colorOnSurface)
        val colorOnSurfaceVariant = ctx.resolveM3Color(com.google.android.material.R.attr.colorOnSurfaceVariant)
        val bubbleBg = ColorUtils.setAlphaComponent(colorPrimaryContainer, 110)

        val (overlay, _, bodyHost) = ctx.createCenteredModalCard(
            title = "Enable Accessibility",
            subtitle = "Steps for ${guide.title}  •  ${guide.subtitle}",
            headerIconRes = R.drawable.ic_setup_accessibility,
            iconBgColor = ContextCompat.getColor(ctx, R.color.badge_handle_bg),
            iconTintColor = ContextCompat.getColor(ctx, R.color.badge_handle_fg),
            onClose = { dismiss() }
        )

        // Step list
        guide.steps.forEachIndexed { index, stepText ->
            val stepRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                lp.bottomMargin = (12 * density).toInt()
                layoutParams = lp
            }

            val numBubble = TextView(ctx).apply {
                text = "${index + 1}"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTextColor(colorPrimary)
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                val size = (28 * density).toInt()
                val lp = LinearLayout.LayoutParams(size, size)
                lp.marginEnd = (12 * density).toInt()
                layoutParams = lp
                background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setColor(bubbleBg)
                }
            }

            val tvStep = TextView(ctx).apply {
                text = stepText
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setTextColor(colorOnSurface)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            stepRow.addView(numBubble)
            stepRow.addView(tvStep)
            bodyHost.addView(stepRow)
        }

        // "Open Settings" button
        bodyHost.addView(MaterialButton(ctx).apply {
            text = "Open Accessibility Settings"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            cornerRadius = (24 * density).toInt()
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (50 * density).toInt()
            ).apply { topMargin = (8 * density).toInt() }
            setOnClickListener {
                context.openAccessibilitySettings()
                dismiss()
            }
        })

        // "Use System Automation instead" secondary button
        bodyHost.addView(MaterialButton(
            ctx,
            null,
            com.google.android.material.R.attr.materialButtonOutlinedStyle
        ).apply {
            text = "Use System Automation instead"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            cornerRadius = (24 * density).toInt()
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (48 * density).toInt()
            ).apply { topMargin = (8 * density).toInt() }
            setOnClickListener {
                SecureSettingsDialog.show(ctx) {
                    if (AutomationManager.isAutomationPossible()) {
                        PanelPreferences(ctx).useAutomationForGestures = true
                    }
                }
                dismiss()
            }
        })

        bodyHost.addView(TextView(ctx).apply {
            text = "Automation (Root/Shizuku) can handle gestures without using the Accessibility Service, saving RAM and CPU."
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTextColor(colorOnSurfaceVariant)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (10 * density).toInt() }
        })

        return overlay
    }
}
