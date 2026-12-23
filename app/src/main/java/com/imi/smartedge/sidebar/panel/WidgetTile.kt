package com.imi.smartedge.sidebar.panel

import android.appwidget.AppWidgetHostView
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.ViewGroup
import kotlin.math.roundToInt

// A home-screen cell in dp. Widgets are measured in these, as on a launcher.
internal const val WIDGET_CELL_WIDTH_DP = 87
internal const val WIDGET_CELL_HEIGHT_DP = 96

/**
 * Hosts a widget at the real size of its cells, as a launcher does: the widget is told that size
 * and lays itself out for it, so text keeps its normal size at any column count or icon scale.
 */
internal class WidgetTile(private val widget: AppWidgetHostView) : ViewGroup(widget.context) {
    private var reportedWidth = 0
    private var reportedHeight = 0

    init {
        addView(widget)
    }

    /** [cellWidthDp] and [cellHeightDp] are one panel cell; the widget is told its full span. */
    @Suppress("DEPRECATION")
    fun setSpan(cell: Cell, committed: Boolean, cellWidthDp: Float, cellHeightDp: Float) {
        // Avoid asking providers to rebuild RemoteViews during drag previews.
        if (!committed) return
        val width = (cell.w * cellWidthDp).roundToInt()
        val height = (cell.h * cellHeightDp).roundToInt()
        if (width == reportedWidth && height == reportedHeight) return
        reportedWidth = width
        reportedHeight = height
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            widget.updateAppWidgetSize(Bundle(), listOf(SizeF(width.toFloat(), height.toFloat())))
        } else {
            widget.updateAppWidgetSize(Bundle(), width, height, width, height)
        }
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val width = MeasureSpec.getSize(widthSpec)
        val height = MeasureSpec.getSize(heightSpec)
        widget.measure(
            MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
        )
        setMeasuredDimension(width, height)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        widget.layout(0, 0, widget.measuredWidth, widget.measuredHeight)
    }
}
