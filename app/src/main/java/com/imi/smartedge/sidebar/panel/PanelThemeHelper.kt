package com.imi.smartedge.sidebar.panel

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import androidx.core.graphics.ColorUtils

/**
 * Single source of truth for rendering distinct panel & preview backgrounds across
 * SidePanelView, AppPickerPanelView, and IconAppearancePreviewView.
 */
object PanelThemeHelper {

    data class ThemeStyle(
        val background: Drawable,
        val isLightMode: Boolean,
        val customAccent: Int,
        val hasCustomAccent: Boolean,
        val cornerRadiusPx: Float,
        val effectiveBgColor: Int
    )

    fun buildPanelStyle(context: Context, prefs: PanelPreferences): ThemeStyle {
        val density = context.resources.displayMetrics.density
        val theme = prefs.uiTheme
        val hasCustomBg = prefs.useCustomPanelBg
        val customAccent = parseColorSafe(prefs.accentColor, PanelPreferences.DEFAULT_ACCENT_COLOR)
        val hasCustomAccent = prefs.useCustomAccent || theme == PanelPreferences.THEME_RICH
        val customBg = parseColorSafe(prefs.panelBackgroundColor, PanelPreferences.DEFAULT_PANEL_BG)

        val cornerDp = when (theme) {
            PanelPreferences.THEME_HYPEROS -> 16f
            PanelPreferences.THEME_REALME -> 12f
            else -> prefs.panelCornerRadius.toFloat()
        }
        val cornerRadiusPx = cornerDp * density

        val wallpaperPrimary = if (
            prefs.wallpaperTintGlass &&
            !hasCustomBg &&
            theme != PanelPreferences.THEME_REALME &&
            theme != PanelPreferences.THEME_ORIGIN &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1
        ) {
            try {
                WallpaperManager.getInstance(context)
                    .getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
                    ?.primaryColor
                    ?.toArgb()
            } catch (_: Throwable) {
                null
            }
        } else {
            null
        }

        val topColor: Int
        val bottomColor: Int
        val strokeColor: Int
        val strokeWidthPx: Int
        val effectiveBase: Int

        if (hasCustomBg) {
            effectiveBase = customBg
            val baseAlpha = Color.alpha(customBg)
            val baseOpaque = ColorUtils.setAlphaComponent(customBg, 255)
            val isLight = baseAlpha > 60 && ColorUtils.calculateLuminance(baseOpaque) >= 0.5
            if (prefs.wallpaperTintGlass && baseAlpha > 20) {
                topColor = ColorUtils.setAlphaComponent(
                    ColorUtils.blendARGB(baseOpaque, Color.WHITE, if (isLight) 0.14f else 0.06f),
                    baseAlpha
                )
                bottomColor = ColorUtils.setAlphaComponent(
                    ColorUtils.blendARGB(baseOpaque, Color.BLACK, if (isLight) 0.04f else 0.10f),
                    baseAlpha
                )
            } else {
                topColor = customBg
                bottomColor = customBg
            }
            val resolvedWidth = ((if (theme == PanelPreferences.THEME_RICH) 2f else 1.2f) * density).toInt().coerceAtLeast(1)
            strokeColor = if (hasCustomAccent) {
                customAccent
            } else if (theme == PanelPreferences.THEME_HYPEROS) {
                Color.parseColor("#66FFFFFF")
            } else if (isLight) {
                Color.parseColor("#24000000")
            } else {
                Color.parseColor("#33FFFFFF")
            }
            val bg = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(topColor, bottomColor)
            ).apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = cornerRadiusPx
                setStroke(resolvedWidth, strokeColor)
            }
            return ThemeStyle(bg, isLight, customAccent, hasCustomAccent, cornerRadiusPx, effectiveBase)
        }

        when (theme) {
            PanelPreferences.THEME_HYPEROS -> {
                // Airy frosted translucent slate-blue glass
                val raw = Color.parseColor("#9E252E3A")
                val baseAlpha = Color.alpha(raw)
                val baseOpaque = ColorUtils.setAlphaComponent(raw, 255)
                val mixed = blendWithWallpaper(baseOpaque, wallpaperPrimary, 0.18f)
                topColor = ColorUtils.setAlphaComponent(ColorUtils.blendARGB(mixed, Color.WHITE, 0.14f), baseAlpha)
                bottomColor = ColorUtils.setAlphaComponent(ColorUtils.blendARGB(mixed, Color.BLACK, 0.06f), baseAlpha)
                effectiveBase = ColorUtils.setAlphaComponent(mixed, baseAlpha)
                strokeColor = if (hasCustomAccent) customAccent else Color.parseColor("#75FFFFFF")
                strokeWidthPx = (1.5f * density).toInt().coerceAtLeast(1)
            }

            PanelPreferences.THEME_REALME -> {
                // Distinct cool charcoal metallic vertical gradient, sharper 12dp capsule
                topColor = Color.parseColor("#F53D424D")
                bottomColor = Color.parseColor("#F514161B")
                effectiveBase = topColor
                strokeColor = if (hasCustomAccent) customAccent else Color.parseColor("#4DFFFFFF")
                strokeWidthPx = (1f * density).toInt().coerceAtLeast(1)
            }

            PanelPreferences.THEME_RICH -> {
                // Deep obsidian glass infused with accent aura + bold 2dp glowing accent border
                val baseOpaque = Color.parseColor("#131620")
                val accentOpaque = ColorUtils.setAlphaComponent(customAccent, 255)
                val glowMix = ColorUtils.blendARGB(baseOpaque, accentOpaque, 0.22f)
                val alpha = 0xED
                topColor = ColorUtils.setAlphaComponent(glowMix, alpha)
                bottomColor = ColorUtils.setAlphaComponent(ColorUtils.blendARGB(baseOpaque, accentOpaque, 0.10f), alpha)
                effectiveBase = topColor
                strokeColor = customAccent
                strokeWidthPx = (2f * density).toInt().coerceAtLeast(2)
            }

            else -> {
                // THEME_ORIGIN: Classic solid opaque dark charcoal (#1F1F1F)
                val solidColor = Color.parseColor("#1F1F1F")
                topColor = solidColor
                bottomColor = solidColor
                effectiveBase = solidColor
                strokeColor = if (hasCustomAccent) customAccent else Color.TRANSPARENT
                strokeWidthPx = if (hasCustomAccent) (1f * density).toInt().coerceAtLeast(1) else 0
            }
        }

        val bg = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(topColor, bottomColor)
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerRadiusPx
            setStroke(strokeWidthPx, strokeColor)
        }
        return ThemeStyle(bg, false, customAccent, hasCustomAccent, cornerRadiusPx, effectiveBase)
    }

    private fun blendWithWallpaper(baseOpaque: Int, wallpaperPrimary: Int?, ratio: Float): Int {
        if (wallpaperPrimary == null) return baseOpaque
        return ColorUtils.blendARGB(baseOpaque, ColorUtils.setAlphaComponent(wallpaperPrimary, 255), ratio)
    }

    private fun parseColorSafe(hex: String?, fallbackHex: String): Int {
        return try {
            if (hex.isNullOrBlank()) Color.parseColor(fallbackHex) else Color.parseColor(hex)
        } catch (_: Exception) {
            Color.parseColor(fallbackHex)
        }
    }
}
