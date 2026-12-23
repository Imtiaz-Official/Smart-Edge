package com.imi.smartedge.sidebar.panel

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ScrollView
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pinned-apps grid of the side panel. Rows are unbounded and scroll inside [scroller]; while an
 * item is dragged one fully empty row is shown below the content so the grid can grow.
 *
 * Long press picks an item up and dragging moves it to any free cell. With "Drag to
 * Split-Screen" on, dragging an app past the panel's edge hands it to [splitHost], which shows the
 * split, freeform and cancel targets and can hand the drag back. Holding and letting go without
 * moving asks for the item's menu.
 */
class PanelGridLayout(context: Context, attrs: AttributeSet? = null) : FrameLayout(context, attrs) {
    private val store = PanelGridStore(context)
    private val prefs = PanelPreferences(context)
    var onRemoved: (() -> Unit)? = null
    var splitHost: SplitDragHost? = null
    /** Vertical scroller hosting this grid, used for auto-scroll while dragging. */
    var scroller: ScrollView? = null
    private val views = linkedMapOf<String, View>()
    private val apps = mutableMapOf<String, AppInfo>()
    private var items = emptyList<GridItem>()
    private var positions: Map<String, Cell> = emptyMap()
    private var pressed: String? = null
    private var startX = 0f
    private var startY = 0f
    private var startCell: Cell? = null
    private var lastTarget: Cell? = null
    private var targetValid = false
    private var preview: Map<String, Cell>? = null
    private var moving = false
    private var dragArmed = false
    private var gestureRows = 0
    private var folder = false

    /** While All Apps is open the panel is one column of apps, as in upstream. */
    private var collapsed = false

    /** Folders and the collapsed column list their items in order instead of the saved grid. */
    private val listMode
        get() = folder || collapsed
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var outside = false

    /** False after the icon came back from the zones, until the finger is over the panel again. */
    private var handOffArmed = true

    /** Receives an app dragged out of the panel while drag-to-split is on. */
    interface SplitDragHost {
        fun isOutsidePanel(rawX: Float, rawY: Float): Boolean

        fun onSplitDragStart(app: AppInfo, icon: android.graphics.drawable.Drawable?, rawX: Float, rawY: Float)

        /** Returns true when the finger is back on the panel and the grid should continue. */
        fun onSplitDragMove(rawX: Float, rawY: Float): Boolean

        fun onSplitDragEnd(rawX: Float, rawY: Float, drop: Boolean)
    }

    val isDragging
        get() = dragArmed || moving

    /** An item held and released in place asks for its menu, as on the home screen. */
    var onItemMenu: ((key: String, anchor: View, rawX: Float, rawY: Float) -> Unit)? = null

    private val cols
        get() = if (collapsed) 1 else store.grid.columns

    private val cw
        get() = (width.toFloat() / cols).coerceAtLeast(1f)

    private val ch
        get() = store.cellHeight

    private fun dp(v: Int) = context.dpToPx(v).toFloat()

    private fun haptic() {
        if (prefs.hapticEnabled) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    private val longPress = Runnable {
        val key = pressed
        dragArmed = true
        gestureRows = displayRows()
        parent?.requestDisallowInterceptTouchEvent(true)
        if (prefs.hapticEnabled) performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        views[key]?.apply {
            scaleX = 1.06f
            scaleY = 1.06f
            translationZ = dp(6)
        }
        requestLayout()
        invalidate()
    }

    fun display(adapter: PanelAppsAdapter, inFolder: Boolean, collapse: Boolean = false) {
        resetGesture()
        folder = inFolder
        collapsed = collapse && !inFolder
        val list = adapter.currentList
        val appIndices = list.withIndex().associate { "app:" + it.value.identifier to it.index }
        apps.clear()
        list.forEach { apps["app:" + it.identifier] = it }
        val saved = if (folder) emptyList() else store.items()
        val available = saved.filter { it.key in appIndices }.toMutableList()
        val synthetic = list.filter { app -> available.none { it.key == "app:" + app.identifier } }
        val taken = store.grid.place(available).values.toMutableList()
        for (app in synthetic) {
            val next =
                if (folder) Cell(available.size % cols, available.size / cols)
                else store.grid.free(Cell(0, 0), taken) ?: continue
            available.add(GridItem("app:" + app.identifier, next))
            taken.add(next)
        }
        if (collapsed) {
            // Apps fill one column in the grid's reading order, with no gaps.
            val placed = store.grid.place(available)
            val order =
                available
                    .sortedWith(compareBy<GridItem>({ placed[it.key]?.y ?: Int.MAX_VALUE }, { placed[it.key]?.x ?: 0 }))
                    .mapIndexed { i, item -> GridItem(item.key, Cell(0, i)) }
                    .toMutableList()
            if (adapter.showAddButton) order.add(GridItem(ADD_KEY, Cell(0, order.size)))
            available.clear()
            available.addAll(order)
        }
        positions =
            if (listMode) available.associate { it.key to it.home } else store.grid.place(available)
        items = available
        views.clear()
        removeAllViews()
        for (item in items) {
            if (positions[item.key] == null) continue
            val view =
                if (item.key == ADD_KEY) {
                    // The upstream edit tile at the end of the column turns on All Apps editing.
                    adapter
                        .onCreateViewHolder(this, adapter.getItemViewType(list.size))
                        .also { adapter.onBindViewHolder(it, list.size) }
                        .itemView
                } else {
                    val index = appIndices[item.key] ?: continue
                    adapter
                        .onCreateViewHolder(this, adapter.getItemViewType(index))
                        .also { adapter.onBindViewHolder(it, index) }
                        .itemView
                        .apply {
                            // The grid owns long press; split-screen is reached by dragging out.
                            setOnLongClickListener(null)
                            isLongClickable = false
                        }
                }
            views[item.key] = view
            addView(view)
        }
        requestLayout()
        invalidate()
    }

    fun rowOf(identifier: String) = positions["app:" + identifier]?.y ?: 0

    private fun usedRows(map: Map<String, Cell>) = map.values.maxOfOrNull { it.y + it.h } ?: 0

    private fun displayRows(): Int {
        if (listMode) return (items.size + cols - 1) / cols
        val content = usedRows(preview ?: positions)
        val spare = if (isDragging) 1 else 0
        return maxOf(1, content + spare, if (isDragging) gestureRows else 0)
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        // The upstream edit tile is taller than an icon cell; it is last, so the grid grows by
        // the difference instead of cutting the tile off.
        var extra = 0
        for ((key, v) in views) {
            val c = (preview ?: positions)[key] ?: continue
            if (key == ADD_KEY) {
                v.measure(
                    MeasureSpec.makeMeasureSpec(c.w * w / cols, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
                )
                extra = (v.measuredHeight - ch).coerceAtLeast(0)
                continue
            }
            // Eight columns can be narrower than the icon plus its normal padding.
            val icon = v.findViewById<ImageView>(R.id.ivAppIcon)
            if (icon != null) {
                val rich = prefs.uiTheme == PanelPreferences.THEME_RICH
                val preferred = dp(if (rich) 44 else 40) * store.scale
                val room = w / cols - dp(if (rich) 16 else 4)
                val size = minOf(preferred, room).toInt().coerceAtLeast(1)
                icon.layoutParams.width = size
                icon.layoutParams.height = size
            }
            v.measure(
                MeasureSpec.makeMeasureSpec(c.w * w / cols, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(c.h * ch, MeasureSpec.EXACTLY),
            )
        }
        setMeasuredDimension(w, displayRows() * ch + extra)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for ((key, v) in views) {
            val c = (preview ?: positions)[key] ?: continue
            val x = (c.x * cw).roundToInt()
            val y = c.y * ch
            val oldX = v.x
            val oldY = v.y
            val animate = moving && key != pressed && v.isLaidOut && (x != v.left || y != v.top)
            v.layout(x, y, x + v.measuredWidth, y + v.measuredHeight)
            if (animate) {
                v.translationX = oldX - x
                v.translationY = oldY - y
                v.animate().translationX(0f).translationY(0f).setDuration(220).start()
            }
        }
    }

    private fun keyAt(x: Float, y: Float) =
        positions.entries
            .firstOrNull { (_, c) ->
                x >= c.x * cw && x < (c.x + c.w) * cw && y >= c.y * ch && y < (c.y + c.h) * ch
            }
            ?.key

    private var childCancelled = false

    private fun movedPastSlop(ev: MotionEvent) =
        maxOf(abs(ev.x - startX), abs(ev.y - startY)) > ViewConfiguration.get(context).scaledTouchSlop

    // Observe the whole stream, including empty cells.
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (folder) return super.dispatchTouchEvent(ev)
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            resetGesture()
            childCancelled = false
            startX = ev.x
            startY = ev.y
            pressed = keyAt(ev.x, ev.y)?.takeUnless { it == ADD_KEY }
            startCell = positions[pressed]
            if (pressed != null) postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
        } else if (dragArmed) {
            if (!childCancelled) {
                // Cancel the original click before taking over the gesture.
                val cancel = MotionEvent.obtain(ev)
                cancel.action = MotionEvent.ACTION_CANCEL
                super.dispatchTouchEvent(cancel)
                childCancelled = true
                cancel.recycle()
            }
            if (ev.actionMasked == MotionEvent.ACTION_UP && !moving && !outside && !movedPastSlop(ev)) {
                // Picked up and put back in place: the item's menu opens, as on the home screen.
                // A real drag, even back to the same cell, just ends.
                val key = pressed
                val anchor = key?.let { views[it] }
                resetGesture()
                if (key != null && anchor != null) onItemMenu?.invoke(key, anchor, ev.rawX, ev.rawY)
                return true
            }
            return onTouchEvent(ev)
        } else if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
            removeCallbacks(longPress)
        } else if (ev.actionMasked == MotionEvent.ACTION_MOVE && movedPastSlop(ev)) {
            removeCallbacks(longPress)
        }
        super.dispatchTouchEvent(ev)
        return true
    }

    override fun onDetachedFromWindow() {
        if (outside) endOutside(0f, 0f, drop = false)
        resetGesture()
        super.onDetachedFromWindow()
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (folder || !dragArmed || !childCancelled) return super.onTouchEvent(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                if (dragOutside(ev)) return true
                move(ev.x, ev.y)
            }
            MotionEvent.ACTION_UP -> {
                if (outside) endOutside(ev.rawX, ev.rawY, drop = true) else finish(ev)
            }
            MotionEvent.ACTION_CANCEL -> {
                if (outside) endOutside(ev.rawX, ev.rawY, drop = false) else resetGesture()
            }
        }
        return true
    }

    /**
     * Hands an app dragged past the panel's edge to [splitHost], and takes it back when the host
     * reports that the finger rested on "Back to panel". Returns true while the host owns the drag.
     */
    private fun dragOutside(ev: MotionEvent): Boolean {
        val host = splitHost ?: return false
        if (outside) {
            if (!host.onSplitDragMove(ev.rawX, ev.rawY)) return true
            outside = false
            handOffArmed = false
            views[pressed]?.alpha = 1f
            return false
        }
        val app = apps[pressed] ?: return false
        if (!prefs.dragToSplit || app.type != AppInfo.Type.APP) return false
        if (!host.isOutsidePanel(ev.rawX, ev.rawY)) {
            handOffArmed = true
            return false
        }
        if (!handOffArmed) return false
        outside = true
        preview = null
        lastTarget = null
        targetValid = false
        val view = views[pressed]
        val icon = view?.findViewById<ImageView>(R.id.ivAppIcon)?.drawable
        view?.alpha = 0f
        host.onSplitDragStart(app, icon, ev.rawX, ev.rawY)
        requestLayout()
        invalidate()
        return true
    }

    private fun endOutside(rawX: Float, rawY: Float, drop: Boolean) {
        outside = false
        splitHost?.onSplitDragEnd(rawX, rawY, drop)
        resetGesture()
    }

    private fun finish(ev: MotionEvent) {
        val key = pressed
        if (key == null) {
            resetGesture()
            return
        }
        move(ev.x, ev.y)
        var refresh = false
        if (moving) {
            val c = preview?.get(key)
            // A move preview exists only while the target cell is valid.
            if (c != null && c != startCell) {
                val all = store.items()
                val source = all.find { it.key == key } ?: items.firstOrNull { it.key == key }
                if (source != null)
                    store.save(
                        all.filterNot { it.key == key } +
                            source.copy(home = c, priority = System.currentTimeMillis())
                    )
                refresh = true
            }
            haptic()
        }
        resetGesture()
        if (refresh) onRemoved?.invoke()
        invalidate()
    }

    /** Removes an app, shortcut, folder or tool from the panel; it is easy to pin again. */
    fun removeItem(key: String) {
        if (items.none { it.key == key }) return
        if (key == "app:smartedge.tool.tools") prefs.showToolsPanelButton = false
        prefs.removeApp(key.removePrefix("app:"))
        store.save(store.items().filter { it.key != key })
        onRemoved?.invoke()
    }

    private fun autoScroll(y: Float) {
        val sv = scroller ?: return
        val top = sv.scrollY.toFloat()
        val bottom = top + sv.height
        val zone = dp(40)
        when {
            y < top + zone && sv.canScrollVertically(-1) -> sv.scrollBy(0, -dp(12).toInt())
            y > bottom - zone && sv.canScrollVertically(1) -> sv.scrollBy(0, dp(12).toInt())
        }
    }

    private fun move(x: Float, y: Float) {
        val key = pressed ?: return
        val c = startCell ?: return
        // The collapsed column only lists apps; they are moved on the full grid.
        if (collapsed) return
        val dx = x - startX
        val dy = y - startY
        if (!moving && maxOf(abs(dx), abs(dy)) <= ViewConfiguration.get(context).scaledTouchSlop)
            return
        if (!moving) {
            moving = true
            gestureRows = maxOf(gestureRows, displayRows())
            haptic()
        }
        autoScroll(y)
        val target = c.copy(x = c.x + (dx / cw).roundToInt(), y = c.y + (dy / ch).roundToInt())
        val inside = x >= 0 && x < width && y >= 0 && y < height
        // Items may go into the spare empty row; that row then becomes content and a new one appears.
        val withinRows = target.y >= 0 && target.y + target.h <= gestureRows
        val solution =
            if (withinRows && inside) store.grid.solve(items, key, target, positions.keys) else null
        targetValid = solution != null
        preview = solution
        if (lastTarget != target) haptic()
        lastTarget = target
        if (solution != null) {
            val grown = usedRows(solution) + 1
            if (grown > gestureRows) gestureRows = grown
        }
        views[key]?.let { v ->
            val base = preview?.get(key) ?: c
            v.translationX = dx + (c.x - base.x) * cw
            v.translationY = dy + (c.y - base.y) * ch
            v.scaleX = 1.06f
            v.scaleY = 1.06f
            v.translationZ = dp(6)
        }
        requestLayout()
        invalidate()
    }

    private fun resetGesture() {
        removeCallbacks(longPress)
        handOffArmed = true
        views.values.forEach { v ->
            v.animate().cancel()
            v.alpha = 1f
            v.translationX = 0f
            v.translationY = 0f
            v.translationZ = 0f
            v.scaleX = 1f
            v.scaleY = 1f
        }
        pressed = null
        moving = false
        dragArmed = false
        preview = null
        lastTarget = null
        targetValid = false
        startCell = null
        gestureRows = 0
        parent?.requestDisallowInterceptTouchEvent(false)
        requestLayout()
        invalidate()
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        // No visible cell grid, as in upstream; only the drop target is outlined while moving.
        if (!moving || listMode) return
        val target = lastTarget ?: return
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(2)
        paint.color = if (targetValid) 0xff2ecc71.toInt() else 0xffef4444.toInt()
        canvas.drawRoundRect(
            target.x * cw + 1,
            target.y * ch + 1f,
            (target.x + target.w) * cw - 1,
            (target.y + target.h) * ch - 1f,
            dp(12),
            dp(12),
            paint,
        )
    }

    companion object {
        private const val ADD_KEY = "add:edit"
    }
}
