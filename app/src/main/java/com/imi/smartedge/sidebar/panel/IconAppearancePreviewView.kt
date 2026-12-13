package com.imi.smartedge.sidebar.panel

import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.os.Process
import android.text.TextUtils
import android.util.AttributeSet
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Live appearance preview banner modeled after Smart Launcher 6's IconAppearancePreviewView.
 * Renders a mini floating sidebar card over a subtle gradient wallpaper swatch and updates
 * icons, shapes, shadows, monochrome tint, badges, glass sheen, colors, scale, and radius in real time.
 */
class IconAppearancePreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private data class SampleAppEntry(
        val packageName: String,
        val label: String,
        val rawSystemIcon: Drawable
    )

    private data class ThemedSampleEntry(
        val label: String,
        val drawable: Drawable,
        val isCustomIconPack: Boolean
    )

    private data class SlotViews(
        val itemRoot: LinearLayout,
        val iconContainer: FrameLayout,
        val iconView: ImageView,
        val badgeView: TextView,
        val labelView: TextView
    )

    private val panelPrefs = PanelPreferences(context)
    private val slots = ArrayList<SlotViews>(PREVIEW_SLOT_COUNT)
    private val panelCard: LinearLayout
    private val blurFrostView: View

    private var viewScope: CoroutineScope? = null
    private var renderJob: Job? = null

    @Volatile
    private var cachedSampleApps: List<SampleAppEntry>? = null

    @Volatile
    private var cachedThemedPack: String? = null

    @Volatile
    private var cachedThemedApps: List<ThemedSampleEntry>? = null

    private var lastMaskKey: String? = null

    init {
        val outerRadius = dpToPx(14).toFloat()
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, outerRadius)
            }
        }

        // Subtle atmospheric gradient backdrop layered over @drawable/preview_wallpaper
        val baseWallpaper = ContextCompat.getDrawable(context, R.drawable.preview_wallpaper)
        val atmosphericOverlay = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                Color.parseColor("#66141A2E"),
                Color.parseColor("#331F1638"),
                Color.parseColor("#550D1B2A")
            )
        )
        background = if (baseWallpaper != null) {
            LayerDrawable(arrayOf(baseWallpaper, atmosphericOverlay))
        } else {
            atmosphericOverlay
        }

        blurFrostView = View(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
            visibility = GONE
        }
        addView(blurFrostView)

        panelCard = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            clipChildren = false
            clipToPadding = false
            val padH = dpToPx(14)
            val padV = dpToPx(12)
            setPadding(padH, padV, padH, padV)
            layoutParams = LayoutParams(
                LayoutParams.WRAP_CONTENT,
                LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        }
        addView(panelCard)

        val badgeCounts = arrayOf("3", "", "1", "")
        for (i in 0 until PREVIEW_SLOT_COUNT) {
            val slot = createSlotView(badgeText = badgeCounts[i], isLast = i == PREVIEW_SLOT_COUNT - 1)
            slots.add(slot)
            panelCard.addView(slot.itemRoot)
        }
    }

    private fun createSlotView(badgeText: String, isLast: Boolean): SlotViews {
        val itemRoot = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            clipChildren = false
            clipToPadding = false
            setPadding(0, dpToPx(2), 0, 0)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                if (!isLast) marginEnd = dpToPx(12)
            }
        }

        val iconContainer = FrameLayout(context).apply {
            val size = dpToPx(46)
            layoutParams = LinearLayout.LayoutParams(size, size)
            clipChildren = false
            clipToPadding = false
        }

        val iconView = ImageView(context).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
                Gravity.CENTER
            )
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        iconContainer.addView(iconView)

        val badgeView = TextView(context).apply {
            text = badgeText
            textSize = 9f
            setTextColor(Color.WHITE)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
            includeFontPadding = false
            val badgeHeight = dpToPx(17)
            minWidth = badgeHeight
            minHeight = badgeHeight
            height = badgeHeight
            setPadding(dpToPx(4), 0, dpToPx(4), 0)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = badgeHeight / 2f
                setColor(Color.parseColor("#FFFF3B30"))
                setStroke(dpToPx(1), Color.parseColor("#CCFFFFFF"))
            }
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                badgeHeight,
                Gravity.TOP or Gravity.END
            ).apply {
                topMargin = -dpToPx(2)
                marginEnd = -dpToPx(2)
            }
            visibility = if (badgeText.isNotEmpty()) VISIBLE else GONE
            tag = badgeText.isNotEmpty()
        }
        iconContainer.addView(badgeView)

        val labelView = TextView(context).apply {
            textSize = 10f
            setTextColor(Color.WHITE)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            maxWidth = dpToPx(56)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dpToPx(5)
            }
        }

        itemRoot.addView(iconContainer)
        itemRoot.addView(labelView)
        return SlotViews(itemRoot, iconContainer, iconView, badgeView, labelView)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (viewScope == null) {
            viewScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        }
        refreshPreview()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        renderJob?.cancel()
        renderJob = null
        viewScope?.cancel()
        viewScope = null
    }

    /**
     * Immediately updates panel chrome, scale, labels, and badges, and asynchronously
     * re-masks preview app icons whenever icon appearance parameters change.
     */
    fun refreshPreview() {
        applyPanelChromeAndLayout()

        val scope = viewScope ?: return
        val shape = panelPrefs.iconShape
        val selectedPack = panelPrefs.selectedIconPack
        val shadowEnabled = panelPrefs.iconShadowEnabled
        val monochromeEnabled = panelPrefs.monochromeIconsEnabled
        val accentInt = if (panelPrefs.useCustomAccent) parseColorSafe(
            panelPrefs.accentColor,
            PanelPreferences.DEFAULT_ACCENT_COLOR
        ) else null

        val maskKey = "$shape|$selectedPack|$shadowEnabled|$monochromeEnabled|${accentInt ?: 0}"
        if (maskKey == lastMaskKey && cachedThemedApps != null) {
            return
        }

        renderJob?.cancel()
        renderJob = scope.launch {
            val samples = cachedSampleApps ?: withContext(Dispatchers.IO) {
                loadSampleAppsSync().also { cachedSampleApps = it }
            }
            if (!isActive || samples.isEmpty()) return@launch

            val themedSamples = if (cachedThemedPack == selectedPack && cachedThemedApps != null) {
                cachedThemedApps!!
            } else {
                withContext(Dispatchers.IO) {
                    applyIconPackSync(samples, selectedPack).also {
                        cachedThemedPack = selectedPack
                        cachedThemedApps = it
                    }
                }
            }
            if (!isActive || themedSamples.isEmpty()) return@launch

            val targetSizePx = dpToPx(54).coerceIn(96, 384)
            val maskedResults = withContext(Dispatchers.Default) {
                themedSamples.map { entry ->
                    val rawCopy = entry.drawable.constantState?.newDrawable()?.mutate()
                        ?: entry.drawable.mutate()
                    val masked = IconShapeHelper.createMaskedIcon(
                        context = context,
                        rawIcon = rawCopy,
                        shape = shape,
                        targetSizePx = targetSizePx,
                        isCustomIconPack = entry.isCustomIconPack,
                        shadowEnabled = shadowEnabled,
                        monochromeEnabled = monochromeEnabled,
                        accentColor = accentInt
                    )
                    entry.label to masked
                }
            }

            if (!isActive || !isAttachedToWindow) return@launch
            lastMaskKey = maskKey
            maskedResults.forEachIndexed { index, (label, drawable) ->
                if (index < slots.size) {
                    val slot = slots[index]
                    IconShapeHelper.applyShape(slot.iconView, shape)
                    slot.iconView.setImageDrawable(drawable)
                    slot.labelView.text = label
                }
            }
        }
    }

    private fun applyPanelChromeAndLayout() {
        val theme = panelPrefs.uiTheme
        val hideBg = panelPrefs.hideBackground
        val hasCustomBg = panelPrefs.useCustomPanelBg
        val hasCustomAccent = panelPrefs.useCustomAccent || theme == PanelPreferences.THEME_RICH
        val customAccent = parseColorSafe(panelPrefs.accentColor, PanelPreferences.DEFAULT_ACCENT_COLOR)
        val glassSheen = panelPrefs.wallpaperTintGlass
        val opacityFraction = 1f
        val blurEnabled = panelPrefs.blurEnabled
        val blurAmount = panelPrefs.blurAmount.coerceIn(5, 50)

        // Subtle frosted backdrop cue when blur is enabled
        if (blurEnabled) {
            val frostAlpha = ((blurAmount / 50f) * 46f).toInt().coerceIn(8, 52)
            blurFrostView.setBackgroundColor(Color.argb(frostAlpha, 255, 255, 255))
            blurFrostView.visibility = VISIBLE
        } else {
            blurFrostView.visibility = GONE
        }

        var isLightPanel = false

        if (hideBg) {
            panelCard.background = null
            panelCard.elevation = 0f
            panelCard.clipToOutline = false
        } else {
            val style = PanelThemeHelper.buildPanelStyle(context, panelPrefs)
            isLightPanel = style.isLightMode
            panelCard.background = style.background
            panelCard.elevation = dpToPx(6).toFloat()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                panelCard.clipToOutline = true
            }
        }

        // Update scale, badges, and app labels instantaneously
        val clampedScale = panelPrefs.scaleFactor.coerceIn(0.8f, 1.38f)
        val iconPx = dpToPx((40f * clampedScale).toInt())
        val showBadges = panelPrefs.showIconBadges
        val showNames = panelPrefs.showAppNames
        val labelColor = if (!hideBg && isLightPanel) Color.parseColor("#FF1A1C1E") else Color.WHITE

        slots.forEach { slot ->
            val lp = slot.iconContainer.layoutParams
            if (lp.width != iconPx || lp.height != iconPx) {
                lp.width = iconPx
                lp.height = iconPx
                slot.iconContainer.layoutParams = lp
            }
            val hasBadge = (slot.badgeView.tag as? Boolean) == true
            slot.badgeView.visibility = if (showBadges && hasBadge) VISIBLE else GONE
            slot.labelView.visibility = if (showNames) VISIBLE else GONE
            slot.labelView.setTextColor(labelColor)
            if (hideBg) {
                slot.labelView.setShadowLayer(3f, 0f, 1f, Color.parseColor("#88000000"))
            } else {
                slot.labelView.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
            }
        }
    }

    private fun loadSampleAppsSync(): List<SampleAppEntry> {
        val pm = context.packageManager
        val appRepo = AppRepository(context)
        val candidatePackages = LinkedHashSet<String>()

        // 1. Prioritize user's pinned panel apps
        panelPrefs.getPanelApps()
            .asSequence()
            .filter { !it.startsWith("smartedge.") && !it.startsWith("folder:") && !it.startsWith("intent:") }
            .forEach { candidatePackages.add(it) }

        // 2. Prioritize diverse well-known apps
        val diversePackages = listOf(
            "com.android.settings",
            "com.android.chrome",
            "com.google.android.GoogleCamera",
            "com.android.camera2",
            "com.sec.android.app.camera",
            "com.android.vending",
            "com.google.android.apps.photos",
            "com.google.android.youtube",
            "com.android.dialer"
        )
        candidatePackages.addAll(diversePackages)

        val results = ArrayList<SampleAppEntry>(PREVIEW_SLOT_COUNT)
        val addedPackages = HashSet<String>()

        for (pkg in candidatePackages) {
            if (results.size >= PREVIEW_SLOT_COUNT) break
            if (!addedPackages.add(pkg)) continue
            loadEntryForPackage(pm, appRepo, pkg)?.let { results.add(it) }
        }

        // 3. Fill any remaining slots with launchable installed apps
        if (results.size < PREVIEW_SLOT_COUNT) {
            val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = try {
                pm.queryIntentActivities(launcherIntent, 0)
            } catch (_: Exception) {
                emptyList()
            }
            for (info in resolved) {
                if (results.size >= PREVIEW_SLOT_COUNT) break
                val pkg = info.activityInfo?.packageName ?: continue
                if (!addedPackages.add(pkg)) continue
                val icon = loadRawSystemIcon(pm, pkg) ?: info.loadIcon(pm)
                val label = info.loadLabel(pm)?.toString().orEmpty().ifBlank { pkg }
                results.add(SampleAppEntry(pkg, label, icon))
            }
        }

        // 4. Last-resort fallback using current app icon
        while (results.size < PREVIEW_SLOT_COUNT) {
            val fallbackIcon = ContextCompat.getDrawable(context, R.mipmap.ic_launcher)
                ?: context.applicationInfo.loadIcon(pm)
            results.add(SampleAppEntry(context.packageName, "App ${results.size + 1}", fallbackIcon))
        }

        return results
    }

    private fun loadEntryForPackage(
        pm: PackageManager,
        appRepo: AppRepository,
        packageName: String
    ): SampleAppEntry? {
        return try {
            val launchIntent = pm.getLaunchIntentForPackage(packageName) ?: return null
            val appInfo = pm.getApplicationInfo(packageName, 0)
            val label = pm.getApplicationLabel(appInfo)?.toString().orEmpty()
                .ifBlank { launchIntent.`package` ?: packageName }
            val rawIcon = loadRawSystemIcon(pm, packageName) ?: appRepo.loadIconForAppSync(packageName) ?: return null
            SampleAppEntry(packageName, label, rawIcon)
        } catch (_: Exception) {
            null
        }
    }

    private fun loadRawSystemIcon(pm: PackageManager, packageName: String): Drawable? {
        return try {
            val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
            val activityList = launcherApps?.getActivityList(packageName, Process.myUserHandle())
            if (!activityList.isNullOrEmpty()) {
                val info = activityList[0]
                val iconRes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    info.activityInfo.iconResource.takeIf { it != 0 } ?: info.applicationInfo.icon
                } else {
                    info.applicationInfo.icon
                }
                val directResDrawable = if (iconRes != 0) {
                    try {
                        val appRes = pm.getResourcesForApplication(info.applicationInfo)
                        appRes.getDrawableForDensity(iconRes, DisplayMetrics.DENSITY_XXXHIGH, null)
                    } catch (_: Exception) {
                        null
                    }
                } else null
                directResDrawable ?: info.getIcon(0)
            } else {
                pm.getApplicationInfo(packageName, 0).loadIcon(pm)
            }
        } catch (_: Exception) {
            try {
                pm.getApplicationIcon(packageName)
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun applyIconPackSync(samples: List<SampleAppEntry>, selectedPack: String): List<ThemedSampleEntry> {
        val iconPackManager = IconPackManager(context)
        return samples.map { sample ->
            val rawCopy = sample.rawSystemIcon.constantState?.newDrawable()?.mutate() ?: sample.rawSystemIcon
            val themed = iconPackManager.getThemedIcon(sample.packageName, rawCopy, selectedPack)
            val isCustomPack = selectedPack != PanelPreferences.DEFAULT_ICON_PACK && themed !== rawCopy
            ThemedSampleEntry(sample.label, themed, isCustomPack)
        }
    }

    private fun parseColorSafe(hex: String, fallback: String): Int {
        return try {
            Color.parseColor(hex)
        } catch (_: Exception) {
            Color.parseColor(fallback)
        }
    }

    private fun applyOpacity(color: Int, opacityFraction: Float): Int {
        val alpha = (Color.alpha(color) * opacityFraction).toInt().coerceIn(0, 255)
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
    }

    private fun isColorLight(color: Int): Boolean {
        val luminance = (0.299 * Color.red(color) +
            0.587 * Color.green(color) +
            0.114 * Color.blue(color)) / 255.0
        return luminance > 0.62
    }

    private fun dpToPx(dp: Int): Int {
        return (dp * resources.displayMetrics.density).toInt()
    }

    companion object {
        private const val PREVIEW_SLOT_COUNT = 4
    }
}
