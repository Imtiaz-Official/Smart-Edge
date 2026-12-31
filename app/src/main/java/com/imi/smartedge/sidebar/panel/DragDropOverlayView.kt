package com.imi.smartedge.sidebar.panel

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowInsets
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils

/**
 * Modern drag-and-drop overlay displayed when long-pressing and dragging an app out of the panel:
 * Top split and Bottom split take the full width; the middle row holds the Window zone and, on the
 * panel's side, a column with "Back to panel" (pinned grid only) and "Cancel". Adapts live to
 * AppAccentHelper and theme.
 */
class DragDropOverlayView(context: Context) : FrameLayout(context) {

    enum class Zone { NONE, TOP, FREEFORM, BOTTOM, PANEL, CANCEL }

    private val density = resources.displayMetrics.density
    private val overshoot = OvershootInterpolator(1.25f)

    private val stack = LinearLayout(context)
    private val middleRow = LinearLayout(context)
    private val column = LinearLayout(context)
    private val topCard: ZoneCard
    private val freeformCard: ZoneCard
    private val bottomCard: ZoneCard
    private val panelCard: ZoneCard
    private val cancelCard: ZoneCard

    private val dragIcon = ImageView(context)

    private var activeZone: Zone = Zone.NONE
    private var accentColor: Int = 0xFF818CF8.toInt()
    private var isDarkSurface: Boolean = true

    init {
        isClickable = false
        isFocusable = false

        stack.orientation = LinearLayout.VERTICAL
        stack.clipChildren = false
        stack.clipToPadding = false
        addView(stack, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        val gap = dp(14)
        topCard = ZoneCard(
            Zone.TOP,
            context.getString(R.string.drag_zone_top_title),
            context.getString(R.string.drag_zone_top_sub)
        )
        freeformCard = ZoneCard(
            Zone.FREEFORM,
            context.getString(R.string.drag_zone_freeform_title),
            context.getString(R.string.drag_zone_freeform_sub)
        )
        bottomCard = ZoneCard(
            Zone.BOTTOM,
            context.getString(R.string.drag_zone_bottom_title),
            context.getString(R.string.drag_zone_bottom_sub)
        )
        panelCard = ZoneCard(Zone.PANEL, context.getString(R.string.drag_zone_panel_title), null)
        cancelCard = ZoneCard(Zone.CANCEL, context.getString(android.R.string.cancel), null)

        // Top and bottom splits keep their thirds; the middle row splits into Window and the column.
        stack.addView(topCard, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 0.30f).apply {
            bottomMargin = gap / 2
        })
        middleRow.orientation = LinearLayout.HORIZONTAL
        middleRow.clipChildren = false
        stack.addView(middleRow, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 0.40f).apply {
            topMargin = gap / 2
            bottomMargin = gap / 2
        })
        stack.addView(bottomCard, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 0.30f).apply {
            topMargin = gap / 2
        })

        middleRow.addView(freeformCard, LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 0.62f))
        column.orientation = LinearLayout.VERTICAL
        column.clipChildren = false
        middleRow.addView(column, LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 0.38f).apply {
            marginStart = gap
        })
        column.addView(panelCard, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f).apply {
            bottomMargin = gap / 2
        })
        column.addView(cancelCard, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f).apply {
            topMargin = gap / 2
        })

        dragIcon.visibility = View.GONE
        addView(dragIcon, LayoutParams(dp(48), dp(48)))

        applySafeInsets(0, 0)
        refreshTheme(PanelPreferences(context))
    }

    /**
     * Puts the column on the panel's side ([right]). [showPanel] shows "Back to panel" for a drag
     * from the pinned grid; from All Apps only "Cancel" is shown. [icon] follows the finger when
     * the drag is not a system drag with its own shadow.
     */
    fun configure(right: Boolean, showPanel: Boolean, icon: Drawable?) {
        middleRow.layoutDirection = if (right) View.LAYOUT_DIRECTION_LTR else View.LAYOUT_DIRECTION_RTL
        panelCard.visibility = if (showPanel) View.VISIBLE else View.GONE
        (cancelCard.layoutParams as LinearLayout.LayoutParams).topMargin = if (showPanel) dp(7) else 0
        dragIcon.setImageDrawable(icon)
        dragIcon.visibility = if (icon != null) View.VISIBLE else View.GONE
        applySelection(Zone.NONE, animate = false, withHaptic = false)
    }

    /** A view's untransformed rectangle on screen, so card scaling doesn't move the targets. */
    private fun screenRect(view: View): Rect {
        val parent = view.parent as View
        val origin = IntArray(2).also(parent::getLocationOnScreen)
        return Rect(origin[0] + view.left, origin[1] + view.top, origin[0] + view.right, origin[1] + view.bottom)
    }

    /** The zone under a point in screen coordinates. */
    fun zoneAt(rawX: Float, rawY: Float): Zone {
        val x = rawX.toInt()
        val y = rawY.toInt()
        if (!isLaidOut) {
            val height = resources.displayMetrics.heightPixels
            return when {
                rawY < height * 0.30f -> Zone.TOP
                rawY > height * 0.70f -> Zone.BOTTOM
                else -> Zone.FREEFORM
            }
        }
        val middle = screenRect(middleRow)
        val topEdge = (screenRect(topCard).bottom + middle.top) / 2
        val bottomEdge = (middle.bottom + screenRect(bottomCard).top) / 2
        if (y < topEdge) return Zone.TOP
        if (y > bottomEdge) return Zone.BOTTOM
        val colRect = screenRect(column)
        // Halfway into the gap between Window and the column counts for the column.
        val freeRect = screenRect(freeformCard)
        val boundary = if (colRect.left >= freeRect.right) (freeRect.right + colRect.left) / 2
        else (colRect.right + freeRect.left) / 2
        val inColumn = if (colRect.left >= freeRect.right) x >= boundary else x <= boundary
        if (!inColumn) return Zone.FREEFORM
        if (panelCard.visibility != View.VISIBLE) return Zone.CANCEL
        val split = (screenRect(panelCard).bottom + screenRect(cancelCard).top) / 2
        return if (y < split) Zone.PANEL else Zone.CANCEL
    }

    /** Highlights the zone under the finger and moves the dragged icon there. */
    fun updateForDrag(rawX: Float, rawY: Float, hapticEnabled: Boolean): Zone {
        if (dragIcon.visibility == View.VISIBLE) {
            val origin = IntArray(2).also(::getLocationOnScreen)
            dragIcon.translationX = rawX - origin[0] - dragIcon.width / 2f
            dragIcon.translationY = rawY - origin[1] - dragIcon.height / 2f
        }
        val zone = zoneAt(rawX, rawY)
        if (zone != activeZone) applySelection(zone, animate = true, withHaptic = hapticEnabled)
        return zone
    }

    /** Clears the dragged icon once the overlay is hidden. */
    fun clearColumn() {
        dragIcon.visibility = View.GONE
        dragIcon.setImageDrawable(null)
    }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        val topInset: Int
        val bottomInset: Int
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val sys = insets.getInsetsIgnoringVisibility(
                WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout()
            )
            val nav = insets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars())
            topInset = sys.top
            bottomInset = nav.bottom
        } else {
            @Suppress("DEPRECATION")
            topInset = insets.systemWindowInsetTop
            @Suppress("DEPRECATION")
            bottomInset = insets.systemWindowInsetBottom
        }
        applySafeInsets(topInset, bottomInset)
        return insets
    }

    private fun applySafeInsets(topInset: Int, bottomInset: Int) {
        val hPad = dp(20)
        val fallbackTop = dp(36)
        val fallbackBottom = dp(28)
        stack.setPadding(
            hPad,
            maxOf(topInset + dp(12), fallbackTop),
            hPad,
            maxOf(bottomInset + dp(14), fallbackBottom)
        )
    }

    fun refreshTheme(prefs: PanelPreferences) {
        isDarkSurface = when (prefs.themeMode) {
            PanelPreferences.MODE_LIGHT -> false
            PanelPreferences.MODE_DARK -> true
            else -> (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        }

        val rawAccent = resolveLiveAccent(prefs)
        accentColor = ensureReadableAccent(rawAccent, isDarkSurface)

        setBackgroundColor(if (isDarkSurface) 0x8F07090E.toInt() else 0x6B0F172A.toInt())
        applySelection(Zone.NONE, animate = false, withHaptic = false)
    }

    fun resetSelection() {
        applySelection(Zone.NONE, animate = false, withHaptic = false)
    }

    private fun applySelection(zone: Zone, animate: Boolean, withHaptic: Boolean) {
        activeZone = zone
        if (withHaptic && zone != Zone.NONE) {
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                HapticFeedbackConstants.TEXT_HANDLE_MOVE
            } else {
                HapticFeedbackConstants.CLOCK_TICK
            }
            performHapticFeedback(code)
        }
        for (card in listOf(topCard, freeformCard, bottomCard, panelCard, cancelCard)) {
            card.setZoneState(
                active = zone == card.zone,
                dimmed = zone != Zone.NONE && zone != card.zone,
                animate = animate
            )
        }
    }

    private fun resolveLiveAccent(prefs: PanelPreferences): Int {
        if (prefs.dynamicColorEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return try {
                ContextCompat.getColor(
                    context,
                    if (isDarkSurface) android.R.color.system_accent1_300 else android.R.color.system_accent1_600
                )
            } catch (_: Throwable) {
                0xFF818CF8.toInt()
            }
        }
        if (prefs.appAccentPreset == PanelPreferences.ACCENT_CUSTOM) {
            return AppAccentHelper.parseCustomColor(prefs.appAccentCustomHex)
        }
        return AppAccentHelper.PRESETS.firstOrNull { it.key == prefs.appAccentPreset }?.swatchColor
            ?: 0xFF6366F1.toInt()
    }

    private fun ensureReadableAccent(color: Int, dark: Boolean): Int {
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(color, hsl)
        hsl[1] = hsl[1].coerceIn(0.45f, 0.92f)
        hsl[2] = if (dark) hsl[2].coerceIn(0.62f, 0.78f) else hsl[2].coerceIn(0.42f, 0.56f)
        return ColorUtils.HSLToColor(hsl)
    }

    private fun dp(value: Int): Int = (value * density).toInt()

    private inner class ZoneCard(
        val zone: Zone,
        title: String,
        subtitle: String?
    ) : LinearLayout(context) {

        private val bgDrawable = GradientDrawable().apply { cornerRadius = dp(26).toFloat() }
        private val iconBadgeBg = GradientDrawable().apply { cornerRadius = dp(16).toFloat() }
        private val iconView = ZoneWireframeIcon(context, zone)
        private val titleView = TextView(context)
        private val subtitleView = TextView(context)

        init {
            orientation = VERTICAL
            gravity = Gravity.CENTER
            background = bgDrawable
            val pad = dp(18)
            setPadding(pad, pad, pad, pad)

            val iconBadge = FrameLayout(context).apply {
                background = iconBadgeBg
                val s = dp(52)
                layoutParams = LayoutParams(s, s).apply {
                    bottomMargin = dp(10)
                }
                addView(iconView, FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER))
            }
            addView(iconBadge)

            titleView.apply {
                text = title
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (zone == Zone.FREEFORM) 18f else 16.5f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                gravity = Gravity.CENTER
                layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
            }
            addView(titleView)

            subtitleView.apply {
                text = subtitle
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                gravity = Gravity.CENTER
                layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(3)
                }
            }
            if (subtitle != null) addView(subtitleView)
        }

        fun setZoneState(active: Boolean, dimmed: Boolean, animate: Boolean) {
            val baseSurface = if (isDarkSurface) 0xD6151822.toInt() else 0xEBF6F7FB.toInt()
            val fillColor = if (active) {
                val tint = ColorUtils.setAlphaComponent(accentColor, if (isDarkSurface) 68 else 46)
                ColorUtils.compositeColors(tint, baseSurface)
            } else {
                baseSurface
            }
            val strokeColor = if (active) {
                accentColor
            } else if (isDarkSurface) {
                0x3DFFFFFF
            } else {
                0x2B0F172A
            }
            bgDrawable.setColor(fillColor)
            bgDrawable.setStroke(dp(if (active) 2 else 1).coerceAtLeast(1), strokeColor)

            val badgeColor = if (active) {
                ColorUtils.setAlphaComponent(accentColor, if (isDarkSurface) 72 else 44)
            } else if (isDarkSurface) {
                0x1FFFFFFF
            } else {
                0x120F172A
            }
            iconBadgeBg.setColor(badgeColor)

            val primaryText = if (isDarkSurface) Color.WHITE else 0xFF0F172A.toInt()
            val secondaryText = if (isDarkSurface) 0xB8E2E8F0.toInt() else 0xB3475569.toInt()
            titleView.setTextColor(if (active) (if (isDarkSurface) Color.WHITE else accentColor) else primaryText)
            subtitleView.setTextColor(secondaryText)

            iconView.updateStyle(
                primary = if (active) accentColor else primaryText,
                muted = if (isDarkSurface) 0x55FFFFFF else 0x440F172A,
                active = active
            )

            val targetScale = when {
                active -> 1.028f
                dimmed -> 0.972f
                else -> 1f
            }
            val targetAlpha = when {
                active -> 1f
                dimmed -> 0.64f
                else -> 0.94f
            }

            if (animate) {
                animate().cancel()
                animate()
                    .scaleX(targetScale)
                    .scaleY(targetScale)
                    .alpha(targetAlpha)
                    .setDuration(190)
                    .setInterpolator(if (active) overshoot else null)
                    .start()
            } else {
                animate().cancel()
                scaleX = targetScale
                scaleY = targetScale
                alpha = targetAlpha
            }
        }
    }

    /** Crisp custom wireframe icon matching each window placement (Top split, Freeform, Bottom split). */
    private class ZoneWireframeIcon(context: Context, private val zone: Zone) : View(context) {
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val frameRect = RectF()
        private val highlightRect = RectF()

        private var primaryColor: Int = Color.WHITE
        private var mutedColor: Int = 0x55FFFFFF
        private var isActive: Boolean = false

        fun updateStyle(primary: Int, muted: Int, active: Boolean) {
            primaryColor = primary
            mutedColor = muted
            isActive = active
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return

            val strokeW = w * 0.082f
            strokePaint.strokeWidth = strokeW

            // Portrait phone silhouette centered inside the square icon box.
            val insetX = w * 0.16f
            val insetY = h * 0.06f
            frameRect.set(insetX, insetY, w - insetX, h - insetY)
            val rOuter = w * 0.16f

            strokePaint.color = if (isActive) primaryColor else mutedColor
            canvas.drawRoundRect(frameRect, rOuter, rOuter, strokePaint)

            val pad = w * 0.09f
            val innerL = frameRect.left + pad
            val innerR = frameRect.right - pad
            val innerT = frameRect.top + pad
            val innerB = frameRect.bottom - pad
            val innerMidY = (innerT + innerB) / 2f
            val gap = h * 0.045f
            val rInner = w * 0.09f

            fillPaint.color = primaryColor
            when (zone) {
                Zone.TOP -> {
                    highlightRect.set(innerL, innerT, innerR, innerMidY - gap)
                    canvas.drawRoundRect(highlightRect, rInner, rInner, fillPaint)
                    fillPaint.color = mutedColor
                    highlightRect.set(innerL, innerMidY + gap, innerR, innerB)
                    canvas.drawRoundRect(highlightRect, rInner, rInner, fillPaint)
                }
                Zone.BOTTOM -> {
                    fillPaint.color = mutedColor
                    highlightRect.set(innerL, innerT, innerR, innerMidY - gap)
                    canvas.drawRoundRect(highlightRect, rInner, rInner, fillPaint)
                    fillPaint.color = primaryColor
                    highlightRect.set(innerL, innerMidY + gap, innerR, innerB)
                    canvas.drawRoundRect(highlightRect, rInner, rInner, fillPaint)
                }
                Zone.FREEFORM -> {
                    val fw = (innerR - innerL) * 0.86f
                    val fh = (innerB - innerT) * 0.64f
                    val cx = frameRect.centerX()
                    val cy = frameRect.centerY()
                    highlightRect.set(cx - fw / 2f, cy - fh / 2f, cx + fw / 2f, cy + fh / 2f)
                    canvas.drawRoundRect(highlightRect, rInner * 1.15f, rInner * 1.15f, fillPaint)
                    // Small top handle pill contrast inside floating card
                    fillPaint.color = if (isActive) Color.WHITE else 0x88000000.toInt()
                    val pillW = fw * 0.36f
                    val pillH = strokeW * 0.72f
                    val pillTop = highlightRect.top + pad * 0.7f
                    canvas.drawRoundRect(
                        cx - pillW / 2f,
                        pillTop,
                        cx + pillW / 2f,
                        pillTop + pillH,
                        pillH / 2f,
                        pillH / 2f,
                        fillPaint
                    )
                }
                Zone.PANEL -> {
                    // The panel as a narrow bar along the screen edge, on the panel's side.
                    val w2 = innerR - innerL
                    val rtl = layoutDirection == View.LAYOUT_DIRECTION_RTL
                    fillPaint.color = mutedColor
                    if (rtl) highlightRect.set(innerL + w2 * 0.42f, innerT, innerR, innerB)
                    else highlightRect.set(innerL, innerT, innerR - w2 * 0.42f, innerB)
                    canvas.drawRoundRect(highlightRect, rInner, rInner, fillPaint)
                    fillPaint.color = primaryColor
                    if (rtl) highlightRect.set(innerL, innerT, innerL + w2 * 0.32f, innerB)
                    else highlightRect.set(innerR - w2 * 0.32f, innerT, innerR, innerB)
                    canvas.drawRoundRect(highlightRect, rInner, rInner, fillPaint)
                }
                Zone.CANCEL -> {
                    strokePaint.color = primaryColor
                    val cx = frameRect.centerX()
                    val cy = frameRect.centerY()
                    val arm = (innerR - innerL) * 0.32f
                    canvas.drawLine(cx - arm, cy - arm, cx + arm, cy + arm, strokePaint)
                    canvas.drawLine(cx - arm, cy + arm, cx + arm, cy - arm, strokePaint)
                }
                Zone.NONE -> Unit
            }
        }
    }

}

