package com.imi.smartedge.sidebar.panel

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import com.google.android.material.color.MaterialColors
import java.util.Locale

/**
 * Live visualizer for Handle & Pill settings.
 * Renders a mini Material 3 phone bezel showing the edge pill(s), touch trigger hitbox,
 * style, color, opacity, thickness, height, and vertical position in real time.
 */
class EdgeHandlePreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val panelPrefs = PanelPreferences(context)
    private val density = resources.displayMetrics.density

    private val screenColor = MaterialColors.getColor(
        this,
        com.google.android.material.R.attr.colorSurfaceContainerHigh,
        Color.parseColor("#FFE2E8F0")
    )
    private val bezelColor = MaterialColors.getColor(
        this,
        com.google.android.material.R.attr.colorOutlineVariant,
        Color.parseColor("#FFCBD5E1")
    )
    private val primaryColor = MaterialColors.getColor(
        this,
        com.google.android.material.R.attr.colorPrimary,
        Color.parseColor("#FF4F46E5")
    )
    private val onSurfaceVariantColor = MaterialColors.getColor(
        this,
        com.google.android.material.R.attr.colorOnSurfaceVariant,
        Color.parseColor("#FF64748B")
    )

    private val screenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = screenColor
    }

    private val bezelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * density
        color = bezelColor
    }

    private val detailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = withAlpha(onSurfaceVariantColor, 0.25f)
    }

    private val touchZoneFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = withAlpha(primaryColor, 0.16f)
    }

    private val touchZoneStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        color = withAlpha(primaryColor, 0.42f)
        pathEffect = DashPathEffect(floatArrayOf(3f * density, 3f * density), 0f)
    }

    private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val pillStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
    }

    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val glowStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val hiddenOutlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.25f * density
        pathEffect = DashPathEffect(floatArrayOf(3.5f * density, 3f * density), 0f)
    }

    private val phoneRect = RectF()
    private val innerScreenRect = RectF()
    private val touchZoneRect = RectF()
    private val pillRect = RectF()
    private val glowRect = RectF()
    private val arcRect = RectF()
    private val navBarRect = RectF()
    private val pillPath = Path()
    private val radii = FloatArray(8)

    fun refreshPreview() {
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val verticalPad = 10f * density
        val phoneHeight = (h - verticalPad * 2f).coerceAtLeast(48f * density)
        val phoneWidth = (phoneHeight * 0.56f).coerceAtMost(w - 24f * density)
        val phoneLeft = (w - phoneWidth) / 2f
        val phoneTop = (h - phoneHeight) / 2f
        phoneRect.set(phoneLeft, phoneTop, phoneLeft + phoneWidth, phoneTop + phoneHeight)

        val bezelHalfStroke = bezelPaint.strokeWidth / 2f
        innerScreenRect.set(
            phoneRect.left + bezelHalfStroke,
            phoneRect.top + bezelHalfStroke,
            phoneRect.right - bezelHalfStroke,
            phoneRect.bottom - bezelHalfStroke
        )
        val cornerRadius = 18f * density

        // Mini phone screen & bezel
        canvas.drawRoundRect(phoneRect, cornerRadius, cornerRadius, screenPaint)
        canvas.drawRoundRect(phoneRect, cornerRadius, cornerRadius, bezelPaint)

        // Subtle camera punch-hole & bottom gesture bar for phone context
        val cameraRadius = 2.6f * density
        canvas.drawCircle(
            phoneRect.centerX(),
            innerScreenRect.top + 9f * density,
            cameraRadius,
            detailPaint
        )
        val navWidth = phoneWidth * 0.34f
        val navHeight = 2.4f * density
        navBarRect.set(
            phoneRect.centerX() - navWidth / 2f,
            innerScreenRect.bottom - 8f * density - navHeight,
            phoneRect.centerX() + navWidth / 2f,
            innerScreenRect.bottom - 8f * density
        )
        canvas.drawRoundRect(navBarRect, navHeight / 2f, navHeight / 2f, detailPaint)

        // Clip edge handles cleanly inside the inner screen area
        val saveCount = canvas.save()
        pillPath.reset()
        val innerRadius = (cornerRadius - bezelHalfStroke).coerceAtLeast(4f * density)
        pillPath.addRoundRect(innerScreenRect, innerRadius, innerRadius, Path.Direction.CW)
        canvas.clipPath(pillPath)

        val side = panelPrefs.panelSide
        val drawLeft = side == PanelPreferences.SIDE_LEFT || side == PanelPreferences.SIDE_BOTH
        val drawRight = side == PanelPreferences.SIDE_RIGHT || side == PanelPreferences.SIDE_BOTH

        if (drawLeft) {
            drawEdgeHandle(canvas, isRightEdge = false)
        }
        if (drawRight) {
            drawEdgeHandle(canvas, isRightEdge = true)
        }

        canvas.restoreToCount(saveCount)
    }

    private fun drawEdgeHandle(canvas: Canvas, isRightEdge: Boolean) {
        val screenH = innerScreenRect.height()
        val screenW = innerScreenRect.width()
        val realScreenHeightDp = (resources.displayMetrics.heightPixels / density).coerceAtLeast(640f)

        val heightRatio = (panelPrefs.handleHeight / realScreenHeightDp).coerceIn(0.06f, 0.78f)
        val handleHeightPx = (screenH * heightRatio).coerceIn(12f * density, screenH * 0.82f)

        val yFraction = resolveYFraction()
        val safeEdgePad = 10f * density
        val minCenterY = innerScreenRect.top + safeEdgePad + handleHeightPx / 2f
        val maxCenterY = innerScreenRect.bottom - safeEdgePad - handleHeightPx / 2f
        val rawCenterY = innerScreenRect.top + screenH * yFraction
        val centerY = if (minCenterY <= maxCenterY) {
            rawCenterY.coerceIn(minCenterY, maxCenterY)
        } else {
            innerScreenRect.centerY()
        }

        val handleTop = centerY - handleHeightPx / 2f
        val handleBottom = centerY + handleHeightPx / 2f

        // Soft translucent touch-zone rectangle behind the pill
        val triggerFraction = (panelPrefs.handleWidth.coerceIn(5, 50) / 140f)
        val triggerWidthPx = (screenW * triggerFraction).coerceIn(6f * density, screenW * 0.36f)
        if (isRightEdge) {
            touchZoneRect.set(
                innerScreenRect.right - triggerWidthPx,
                handleTop,
                innerScreenRect.right,
                handleBottom
            )
        } else {
            touchZoneRect.set(
                innerScreenRect.left,
                handleTop,
                innerScreenRect.left + triggerWidthPx,
                handleBottom
            )
        }
        val touchRadius = 5f * density
        canvas.drawRoundRect(touchZoneRect, touchRadius, touchRadius, touchZoneFillPaint)
        canvas.drawRoundRect(touchZoneRect, touchRadius, touchRadius, touchZoneStrokePaint)

        // Pill dimensions & colors
        val pillThicknessPx = (1.5f + panelPrefs.pillWidth.coerceIn(1, 10) * 0.8f) * density
        val useGradient = panelPrefs.pillGradientEnabled
        val gradientColorsRaw = if (useGradient) panelPrefs.getPillGradientColorInts() else null
        val parsedColor = if (gradientColorsRaw != null) gradientColorsRaw.first()
                          else parseColorSafe(panelPrefs.pillColor, Color.WHITE)
        val opacityFraction = panelPrefs.panelOpacity.coerceIn(0, 100) / 100f
        val effectiveAlpha = (Color.alpha(parsedColor) * opacityFraction).toInt().coerceIn(0, 255)
        val effectivePillColor = Color.argb(
            effectiveAlpha,
            Color.red(parsedColor),
            Color.green(parsedColor),
            Color.blue(parsedColor)
        )
        val gradientColors = gradientColorsRaw?.map { c ->
            Color.argb(
                (Color.alpha(c) * opacityFraction).toInt().coerceIn(0, 255),
                Color.red(c),
                Color.green(c),
                Color.blue(c)
            )
        }?.toIntArray()
        val verticalShader = if (gradientColors != null && handleBottom > handleTop) {
            LinearGradient(0f, handleTop, 0f, handleBottom, gradientColors, null, Shader.TileMode.CLAMP)
        } else {
            null
        }
        val glowTintColor = if (gradientColorsRaw != null && gradientColorsRaw.size >= 2) {
            androidx.core.graphics.ColorUtils.blendARGB(gradientColorsRaw.first(), gradientColorsRaw.last(), 0.5f)
        } else {
            parsedColor
        }

        val style = panelPrefs.pillStyle.lowercase(Locale.US)

        if (!panelPrefs.showPill) {
            // Subtle dashed outline hint when pill visual is turned off
            arcPaint.shader = null
            pillPaint.shader = null
            hiddenOutlinePaint.color = withAlpha(
                if (effectiveAlpha > 40) parsedColor else onSurfaceVariantColor,
                0.55f
            )
            val hintWidth = pillThicknessPx.coerceAtLeast(3f * density)
            if (isRightEdge) {
                pillRect.set(innerScreenRect.right - hintWidth, handleTop, innerScreenRect.right, handleBottom)
            } else {
                pillRect.set(innerScreenRect.left, handleTop, innerScreenRect.left + hintWidth, handleBottom)
            }
            val r = (hintWidth / 2f).coerceAtLeast(2f * density)
            canvas.drawRoundRect(pillRect, r, r, hiddenOutlinePaint)
            return
        }

        when (style) {
            PanelPreferences.PILL_STYLE_ARC -> {
                val strokePx = (pillThicknessPx * 0.82f).coerceIn(2f * density, 7.5f * density)
                val arcIndent = 38f
                val sweepAngle = 180f - (2f * arcIndent)
                val visibleWidth = (pillThicknessPx * 2.0f).coerceAtLeast(8f * density)
                val halfStroke = strokePx / 2f
                val top = handleTop + halfStroke
                val bottom = handleBottom - halfStroke

                val startAngle = if (isRightEdge) {
                    val left = innerScreenRect.right - visibleWidth
                    val right = 2f * innerScreenRect.right - left
                    arcRect.set(left, top, right, bottom)
                    90f + arcIndent
                } else {
                    val right = innerScreenRect.left + visibleWidth
                    val left = 2f * innerScreenRect.left - right
                    arcRect.set(left, top, right, bottom)
                    270f + arcIndent
                }

                // Subtle soft halo behind the arc
                glowStrokePaint.color = withAlpha(glowTintColor, opacityFraction * 0.22f)
                glowStrokePaint.strokeWidth = strokePx + 4f * density
                canvas.drawArc(arcRect, startAngle, sweepAngle, false, glowStrokePaint)

                arcPaint.color = effectivePillColor
                arcPaint.shader = verticalShader
                arcPaint.strokeWidth = strokePx
                canvas.drawArc(arcRect, startAngle, sweepAngle, false, arcPaint)
            }

            "glow" -> {
                val r = (pillThicknessPx * 0.85f).coerceAtLeast(3f * density)
                if (isRightEdge) {
                    pillRect.set(
                        innerScreenRect.right - pillThicknessPx,
                        handleTop,
                        innerScreenRect.right,
                        handleBottom
                    )
                } else {
                    pillRect.set(
                        innerScreenRect.left,
                        handleTop,
                        innerScreenRect.left + pillThicknessPx,
                        handleBottom
                    )
                }
                for (step in 3 downTo 1) {
                    val spread = step * 2.2f * density
                    glowRect.set(
                        pillRect.left - if (isRightEdge) spread else 0f,
                        pillRect.top - spread * 0.5f,
                        pillRect.right + if (isRightEdge) 0f else spread,
                        pillRect.bottom + spread * 0.5f
                    )
                    glowPaint.color = withAlpha(glowTintColor, opacityFraction * (0.09f * (4 - step)))
                    canvas.drawRoundRect(glowRect, r + spread * 0.5f, r + spread * 0.5f, glowPaint)
                }
                pillPaint.color = effectivePillColor
                pillPaint.shader = verticalShader
                drawEdgeBar(canvas, pillRect, isRightEdge, r, pillPaint)
            }

            "minimal", "capsule" -> {
                val inset = 2.5f * density
                if (isRightEdge) {
                    pillRect.set(
                        innerScreenRect.right - inset - pillThicknessPx,
                        handleTop,
                        innerScreenRect.right - inset,
                        handleBottom
                    )
                } else {
                    pillRect.set(
                        innerScreenRect.left + inset,
                        handleTop,
                        innerScreenRect.left + inset + pillThicknessPx,
                        handleBottom
                    )
                }
                val capsuleRadius = pillThicknessPx / 2f
                pillPaint.color = effectivePillColor
                pillPaint.shader = verticalShader
                canvas.drawRoundRect(pillRect, capsuleRadius, capsuleRadius, pillPaint)
            }

            else -> {
                // PILL_STYLE_ROUNDED (Modern Rounded bar attached to screen edge)
                if (isRightEdge) {
                    pillRect.set(
                        innerScreenRect.right - pillThicknessPx,
                        handleTop,
                        innerScreenRect.right,
                        handleBottom
                    )
                } else {
                    pillRect.set(
                        innerScreenRect.left,
                        handleTop,
                        innerScreenRect.left + pillThicknessPx,
                        handleBottom
                    )
                }
                val innerCorner = (pillThicknessPx * 0.9f).coerceIn(3f * density, 8f * density)
                pillPaint.color = effectivePillColor
                pillPaint.shader = verticalShader
                drawEdgeBar(canvas, pillRect, isRightEdge, innerCorner, pillPaint)

                if (effectiveAlpha > 0) {
                    pillStrokePaint.color = Color.argb(
                        (77 * opacityFraction).toInt().coerceIn(0, 255),
                        255, 255, 255
                    )
                    drawEdgeBar(canvas, pillRect, isRightEdge, innerCorner, pillStrokePaint)
                }
            }
        }
    }

    private fun drawEdgeBar(
        canvas: Canvas,
        rect: RectF,
        isRightEdge: Boolean,
        innerCornerRadius: Float,
        paint: Paint
    ) {
        if (isRightEdge) {
            radii[0] = innerCornerRadius; radii[1] = innerCornerRadius
            radii[2] = 0f; radii[3] = 0f
            radii[4] = 0f; radii[5] = 0f
            radii[6] = innerCornerRadius; radii[7] = innerCornerRadius
        } else {
            radii[0] = 0f; radii[1] = 0f
            radii[2] = innerCornerRadius; radii[3] = innerCornerRadius
            radii[4] = innerCornerRadius; radii[5] = innerCornerRadius
            radii[6] = 0f; radii[7] = 0f
        }
        pillPath.reset()
        pillPath.addRoundRect(rect, radii, Path.Direction.CW)
        canvas.drawPath(pillPath, paint)
    }

    private fun resolveYFraction(): Float {
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val fraction = if (isLandscape) panelPrefs.handleYFractionLandscape else panelPrefs.handleYFraction
        return if (fraction == 0.5f && panelPrefs.handleVerticalOffset != 0) {
            val screenH = resources.displayMetrics.heightPixels.coerceAtLeast(1)
            ((panelPrefs.handleVerticalOffset * density) / screenH + 0.5f).coerceIn(0.05f, 0.95f)
        } else {
            fraction.coerceIn(0.05f, 0.95f)
        }
    }

    private fun parseColorSafe(hex: String, fallback: Int): Int {
        return try {
            Color.parseColor(hex)
        } catch (_: Exception) {
            fallback
        }
    }

    private fun withAlpha(color: Int, alphaFraction: Float): Int {
        val a = (255 * alphaFraction).toInt().coerceIn(0, 255)
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
    }
}
