package com.imi.smartedge.sidebar.panel

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import androidx.annotation.StyleRes
import androidx.core.graphics.ColorUtils
import androidx.core.view.WindowCompat
import com.google.android.material.color.DynamicColors
import com.google.android.material.color.DynamicColorsOptions
import com.google.android.material.color.MaterialColors
import java.util.WeakHashMap

/**
 * Defines curated app-wide accent palettes and applies either a preset overlay,
 * an arbitrary custom color seed (Android 12+ dynamic generation + surface lock),
 * or wallpaper Material You colors before Activity views are inflated.
 */
object AppAccentHelper {

    private val appliedSignatures = WeakHashMap<Activity, String>()

    data class AccentPreset(
        val key: String,
        val label: String,
        val swatchColor: Int,
        @StyleRes val overlayRes: Int
    )

    val PRESETS: List<AccentPreset> = listOf(
        AccentPreset(PanelPreferences.ACCENT_VIOLET, "Electric Violet", 0xFF6366F1.toInt(), 0),
        AccentPreset(PanelPreferences.ACCENT_OCEAN, "Ocean Blue", 0xFF0EA5E9.toInt(), R.style.ThemeOverlay_SidePanel_Accent_Ocean),
        AccentPreset(PanelPreferences.ACCENT_COBALT, "Cobalt", 0xFF3B82F6.toInt(), R.style.ThemeOverlay_SidePanel_Accent_Cobalt),
        AccentPreset(PanelPreferences.ACCENT_TEAL, "Teal Mint", 0xFF14B8A6.toInt(), R.style.ThemeOverlay_SidePanel_Accent_Teal),
        AccentPreset(PanelPreferences.ACCENT_EMERALD, "Emerald", 0xFF10B981.toInt(), R.style.ThemeOverlay_SidePanel_Accent_Emerald),
        AccentPreset(PanelPreferences.ACCENT_ORCHID, "Orchid", 0xFFD946EF.toInt(), R.style.ThemeOverlay_SidePanel_Accent_Orchid),
        AccentPreset(PanelPreferences.ACCENT_ROSE, "Crimson Rose", 0xFFF43F5E.toInt(), R.style.ThemeOverlay_SidePanel_Accent_Rose),
        AccentPreset(PanelPreferences.ACCENT_AMBER, "Amber Gold", 0xFFF59E0B.toInt(), R.style.ThemeOverlay_SidePanel_Accent_Amber)
    )

    fun parseCustomColor(hex: String): Int {
        return try {
            val parsed = Color.parseColor(hex)
            // Seed colors must be opaque so DynamicColors extracts a valid chroma.
            parsed or 0xFF000000.toInt()
        } catch (_: Exception) {
            0xFF6366F1.toInt()
        }
    }

    fun resolveLabel(prefs: PanelPreferences): String {
        if (prefs.dynamicColorEnabled) return "Material You"
        if (prefs.appAccentPreset == PanelPreferences.ACCENT_CUSTOM) {
            return String.format("#%06X", parseCustomColor(prefs.appAccentCustomHex) and 0xFFFFFF)
        }
        return PRESETS.firstOrNull { it.key == prefs.appAccentPreset }?.label ?: "Electric Violet"
    }

    fun applyAccentToActivity(activity: Activity) {
        val prefs = PanelPreferences(activity)
        val signature = prefs.appAccentSignature
        if (appliedSignatures[activity] == signature) return
        appliedSignatures[activity] = signature

        if (prefs.dynamicColorEnabled) {
            DynamicColors.applyToActivityIfAvailable(activity)
            return
        }

        if (prefs.appAccentPreset == PanelPreferences.ACCENT_CUSTOM) {
            val seedColor = parseCustomColor(prefs.appAccentCustomHex)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val seedBitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply {
                    eraseColor(seedColor)
                }
                try {
                    DynamicColors.applyToActivityIfAvailable(
                        activity,
                        DynamicColorsOptions.Builder()
                            .setContentBasedSource(seedBitmap)
                            .build()
                    )
                    activity.theme.applyStyle(R.style.ThemeOverlay_SidePanel_PreserveSurfaces, true)
                } finally {
                    seedBitmap.recycle()
                }
            } else {
                val nearest = closestOverlayForColor(seedColor)
                if (nearest != 0) {
                    activity.theme.applyStyle(nearest, true)
                }
            }
            return
        }

        val overlayRes = PRESETS.firstOrNull { it.key == prefs.appAccentPreset }?.overlayRes ?: 0
        if (overlayRes != 0) {
            activity.theme.applyStyle(overlayRes, true)
        }
    }

    fun syncActivityAccentOnResume(activity: Activity) {
        val expected = appliedSignatures[activity] ?: return
        val current = PanelPreferences(activity).appAccentSignature
        if (expected != current && !activity.isFinishing && !activity.isDestroyed) {
            appliedSignatures.remove(activity)
            activity.recreate()
            return
        }
        applySystemBarAppearance(activity)
    }

    /**
     * Ensures status bar & navigation bar icons accurately contrast against Light vs Dark surface
     * regardless of system-wide night mode on OEM ROMs (OriginOS / MIUI / One UI).
     */
    fun applySystemBarAppearance(activity: Activity) {
        val ta = activity.theme.obtainStyledAttributes(intArrayOf(android.R.attr.windowIsTranslucent))
        val isTranslucent = try {
            ta.getBoolean(0, false)
        } finally {
            ta.recycle()
        }
        if (isTranslucent) return

        val surfaceColor = MaterialColors.getColor(
            activity,
            com.google.android.material.R.attr.colorSurface,
            0xFF0D0E12.toInt()
        )
        val isLight = ColorUtils.calculateLuminance(surfaceColor) > 0.5
        val window = activity.window ?: return
        window.statusBarColor = surfaceColor
        window.navigationBarColor = surfaceColor
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = isLight
            isAppearanceLightNavigationBars = isLight
        }
    }

    @StyleRes
    private fun closestOverlayForColor(color: Int): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(color, hsv)
        val hue = hsv[0]
        return when {
            hue < 45f || hue >= 345f -> if (hue < 45f && hue >= 22f) {
                R.style.ThemeOverlay_SidePanel_Accent_Amber
            } else {
                R.style.ThemeOverlay_SidePanel_Accent_Rose
            }
            hue < 165f -> R.style.ThemeOverlay_SidePanel_Accent_Emerald
            hue < 190f -> R.style.ThemeOverlay_SidePanel_Accent_Teal
            hue < 215f -> R.style.ThemeOverlay_SidePanel_Accent_Ocean
            hue < 245f -> R.style.ThemeOverlay_SidePanel_Accent_Cobalt
            hue < 285f -> 0
            else -> R.style.ThemeOverlay_SidePanel_Accent_Orchid
        }
    }
}
