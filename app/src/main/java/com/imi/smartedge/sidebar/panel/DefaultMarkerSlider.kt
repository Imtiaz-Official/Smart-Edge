package com.imi.smartedge.sidebar.panel

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import com.google.android.material.slider.LabelFormatter
import com.google.android.material.slider.Slider
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Smooth Material 3 Slider with crisp section tick markers along the track,
 * continuous smooth tracking (stepSize = 0f), and NestedScrollView touch-conflict protection.
 */
class DefaultMarkerSlider @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = com.google.android.material.R.attr.sliderStyle
) : Slider(context, attrs, defStyleAttr) {

    var sectionStep: Float = 0f
        set(value) {
            field = value
            invalidate()
        }

    private val density = resources.displayMetrics.density
    private val dotRadius = 1.5f * density
    private val markerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    init {
        isTickVisible = false
        labelBehavior = LabelFormatter.LABEL_GONE
        trackHeight = (7f * density).roundToInt()
        thumbWidth = (4f * density).roundToInt()
        thumbHeight = (28f * density).roundToInt()
        thumbTrackGapSize = (5f * density).roundToInt()
        trackStopIndicatorSize = 0
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val span = valueTo - valueFrom
        val trackW = trackWidth.toFloat()
        if (span <= 0f || trackW <= 0f) return

        val sections = resolveSectionCount(span)
        if (sections < 2) return

        val trackStart = trackSidePadding.toFloat()
        val centerY = height / 2f
        val isRtl = layoutDirection == LAYOUT_DIRECTION_RTL

        val norm = ((value - valueFrom) / span).coerceIn(0f, 1f)
        val thumbX = trackStart + (if (isRtl) 1f - norm else norm) * trackW
        val exclusionHalf = (thumbWidth / 2f) + thumbTrackGapSize + dotRadius + density

        val activeTint = tickActiveTintList
        val inactiveTint = tickInactiveTintList
        val activeColor = activeTint?.getColorForState(drawableState, activeTint.defaultColor) ?: 0x66FFFFFF
        val inactiveColor = inactiveTint?.getColorForState(drawableState, inactiveTint.defaultColor) ?: 0x44888888

        for (i in 0..sections) {
            val t = i.toFloat() / sections.toFloat()
            val x = trackStart + (if (isRtl) 1f - t else t) * trackW
            if (abs(x - thumbX) <= exclusionHalf) continue

            val isActiveSide = if (isRtl) x > thumbX else x < thumbX
            markerPaint.color = if (isActiveSide) activeColor else inactiveColor
            canvas.drawCircle(x, centerY, dotRadius, markerPaint)
        }
    }

    private fun resolveSectionCount(span: Float): Int {
        var count = if (sectionStep > 0f) (span / sectionStep).roundToInt() else 10
        if (count < 2) return 10
        while (count > 20) {
            count = when {
                count % 2 == 0 && count / 2 <= 20 -> count / 2
                count % 5 == 0 -> count / 5
                count % 2 == 0 -> count / 2
                else -> 12
            }
        }
        return count.coerceIn(2, 20)
    }
}
