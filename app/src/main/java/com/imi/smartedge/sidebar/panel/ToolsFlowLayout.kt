package com.imi.smartedge.sidebar.panel

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup

/**
 * Lays the panel's tool buttons out in rows across the panel's width, as many to a row as fit.
 * Each row spreads its items with equal gaps between them and to both edges, so one item sits in
 * the middle. On a one-column panel this is one item per row, as in upstream.
 */
class ToolsFlowLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : ViewGroup(context, attrs) {

    private val minGap = context.dpToPx(4)
    private val rowGap = context.dpToPx(2)
    private val rows = mutableListOf<List<View>>()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
        val childSpec = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        rows.clear()
        var row = mutableListOf<View>()
        var used = minGap
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child.visibility == View.GONE) continue
            child.measure(childSpec, childSpec)
            val need = child.measuredWidth + minGap
            if (row.isNotEmpty() && used + need > width) {
                rows.add(row)
                row = mutableListOf()
                used = minGap
            }
            row.add(child)
            used += need
        }
        if (row.isNotEmpty()) rows.add(row)
        val height = rows.sumOf { r -> r.maxOf { it.measuredHeight } } +
            rowGap * (rows.size - 1).coerceAtLeast(0) + paddingTop + paddingBottom
        setMeasuredDimension(
            MeasureSpec.getSize(widthMeasureSpec),
            resolveSize(height, heightMeasureSpec)
        )
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val width = r - l - paddingLeft - paddingRight
        var y = paddingTop
        for (row in rows) {
            val total = row.sumOf { it.measuredWidth }
            // Equal gaps between items and to both edges.
            val gap = ((width - total).coerceAtLeast(0)) / (row.size + 1)
            val rowHeight = row.maxOf { it.measuredHeight }
            var x = paddingLeft + gap
            for (child in row) {
                val top = y + (rowHeight - child.measuredHeight) / 2
                child.layout(x, top, x + child.measuredWidth, top + child.measuredHeight)
                x += child.measuredWidth + gap
            }
            y += rowHeight + rowGap
        }
    }
}
