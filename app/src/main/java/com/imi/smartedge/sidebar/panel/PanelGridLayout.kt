package com.imi.smartedge.sidebar.panel

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Build
import android.util.AttributeSet
import android.view.ContextThemeWrapper
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ScrollView
import androidx.core.view.doOnNextLayout
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pinned-apps grid of the side panel. Rows are unbounded and scroll inside [scroller]; in edit
 * mode one fully empty row is always shown below the content so it can grow.
 *
 * Long press always picks an item up and dragging moves it on the grid. With "Drag to
 * Split-Screen" on, dragging an app past the panel's edge hands it to [splitHost], which shows the
 * split, freeform and cancel targets and can hand the drag back. Edit mode (remove, resize) is
 * entered from the pencil button below the grid.
 */
class PanelGridLayout(context: Context, attrs: AttributeSet? = null) : FrameLayout(context, attrs) {
    private val store = PanelGridStore(context)
    private val prefs = PanelPreferences(context)
    private val manager = AppWidgetManager.getInstance(context)
    var host: AppWidgetHost? = null
    var onRemoved: (() -> Unit)? = null
    var splitHost: SplitDragHost? = null
    /** Vertical scroller hosting this grid, used for auto-scroll while dragging. */
    var scroller: ScrollView? = null
    private val views = linkedMapOf<String, View>()
    private val apps = mutableMapOf<String, AppInfo>()
    private var items = emptyList<GridItem>()
    private var positions: Map<String, Cell> = emptyMap()
    private var selected: String? = null
    private var pressed: String? = null
    private var edge = Edge.MOVE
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

    /** While All Apps is open the panel is one column of apps, as in upstream; widgets hide. */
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

    private enum class Edge {
        MOVE,
        LEFT,
        TOP,
        RIGHT,
        BOTTOM,
    }

    val isDragging
        get() = dragArmed || moving

    /** An app or widget held and released in place asks for its menu, as on the home screen. */
    var onItemMenu: ((key: String, anchor: View, rawX: Float, rawY: Float) -> Unit)? = null

    /** A plain tap inside a widget; it may open an app through the widget itself. */
    var onWidgetTap: (() -> Unit)? = null

    /** A resizable widget was dragged and dropped: its resize frame opens, as on the home screen. */
    var onResizeAfterDrag: ((String) -> Unit)? = null

    /** Editing (the resize frame) ended by a tap outside the selected widget. */
    var onEditDone: (() -> Unit)? = null

    var editing = false
        set(value) {
            field = value
            resetGesture()
            selected = null
            requestLayout()
            invalidate()
        }

    private val cols
        get() = if (collapsed) 1 else store.grid.columns

    private val cw
        get() = (width.toFloat() / cols).coerceAtLeast(1f)

    private var measuredRowHeight = 0

    private val ch
        get() = if (measuredRowHeight > 0) measuredRowHeight else store.cellHeight

    val effectiveCellHeight
        get() = ch

    private fun dp(v: Int) = context.dpToPx(v).toFloat()

    private val cellWidthDp
        get() = store.cellWidth / resources.displayMetrics.density

    private val cellHeightDp
        get() = ch / resources.displayMetrics.density

    private fun haptic() {
        if (prefs.hapticEnabled) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    private val longPress = Runnable {
        val key = pressed
        dragArmed = true
        edge = Edge.MOVE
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
        if (collapsed && editing) editing = false
        val list = adapter.currentList
        val appIndices = list.withIndex().associate { "app:" + it.value.identifier to it.index }
        apps.clear()
        list.forEach { apps["app:" + it.identifier] = it }
        val saved = if (folder) emptyList() else store.items()
        val available = saved.filter { it.widgetId != null || it.key in appIndices }.toMutableList()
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
            // Apps fill one column in the grid's reading order, with no gaps; widgets hide.
            val placed = store.grid.place(available)
            val order =
                available
                    .filter { it.widgetId == null }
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
        val previous = views.toMap()
        views.clear()
        removeAllViews()
        for (item in items) {
            val cell = positions[item.key] ?: continue
            val id = item.widgetId
            val view =
                if (item.key == ADD_KEY) {
                    // The upstream edit tile at the end of the column turns on All Apps editing.
                    adapter
                        .onCreateViewHolder(this, adapter.getItemViewType(list.size))
                        .also { adapter.onBindViewHolder(it, list.size) }
                        .itemView
                } else if (id == null) {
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
                } else {
                    val info = manager.getAppWidgetInfo(id) ?: continue
                    if (info.provider.flattenToString() != item.provider) continue
                    previous[item.key]
                        ?: host?.createView(context, id, info)?.let(::WidgetTile)
                        ?: continue
                }
            views[item.key] = view
            addView(view)
            if (view is WidgetTile) view.setSpan(cell, committed = true, cellWidthDp, cellHeightDp)
        }
        requestLayout()
        invalidate()
    }

    fun revealWidget(id: Int) {
        doOnNextLayout {
            val cell = positions["widget:$id"] ?: return@doOnNextLayout
            requestRectangleOnScreen(android.graphics.Rect(
                (cell.x * cw).toInt(), cell.y * ch,
                ((cell.x + cell.w) * cw).toInt(), (cell.y + 1) * ch
            ))
        }
    }

    /** Selects an item in edit mode, showing its resize frame. */
    fun select(key: String) {
        if (!editing || collapsed) return
        selected = key
        doOnNextLayout { if (editing && positions.containsKey(key)) invalidate() }
        invalidate()
    }

    fun rowOf(identifier: String) = positions["app:" + identifier]?.y ?: 0

    private fun usedRows(map: Map<String, Cell>) = map.values.maxOfOrNull { it.y + it.h } ?: 0

    private fun displayRows(): Int {
        if (listMode) return (items.size + cols - 1) / cols
        val content = usedRows(preview ?: positions)
        val spare = if (editing || isDragging) 1 else 0
        return maxOf(1, content + spare, if (isDragging) gestureRows else 0)
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        val unspecifiedH = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        var maxAppHeight = 0
        for ((key, v) in views) {
            if (key == ADD_KEY || v is WidgetTile) continue
            val c = (preview ?: positions)[key] ?: continue
            // Eight columns can be narrower than the icon plus its normal padding.
            // The edit tile has no app icon of its own size to fit.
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
                unspecifiedH,
            )
            maxAppHeight = maxOf(maxAppHeight, v.measuredHeight)
        }
        measuredRowHeight = maxOf(store.cellHeight, maxAppHeight)

        // The upstream edit tile is taller than an icon cell; it is last, so the grid grows by
        // the difference instead of cutting the tile off.
        var extra = 0
        for ((key, v) in views) {
            val c = (preview ?: positions)[key] ?: continue
            if (key == ADD_KEY) {
                v.measure(
                    MeasureSpec.makeMeasureSpec(c.w * w / cols, MeasureSpec.EXACTLY),
                    unspecifiedH,
                )
                extra = (v.measuredHeight - ch).coerceAtLeast(0)
                continue
            }
            if (v is WidgetTile) {
                v.setSpan(c, committed = false, cellWidthDp, cellHeightDp)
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

    /** A widget gets twice the slop while being held, since its own views may shift the finger. */
    private fun movedPastLongPressSlop(ev: MotionEvent): Boolean {
        val slop = ViewConfiguration.get(context).scaledTouchSlop *
            (if (pressed?.startsWith("widget:") == true) 2 else 1)
        return maxOf(abs(ev.x - startX), abs(ev.y - startY)) > slop
    }

    private fun movedPastSlop(ev: MotionEvent) =
        maxOf(abs(ev.x - startX), abs(ev.y - startY)) > ViewConfiguration.get(context).scaledTouchSlop

    // Observe the whole stream, including empty cells and widgets that consume touch events.
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (folder || editing) return super.dispatchTouchEvent(ev)
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            resetGesture()
            childCancelled = false
            startX = ev.x
            startY = ev.y
            pressed = keyAt(ev.x, ev.y)?.takeUnless { it == ADD_KEY }
            startCell = positions[pressed]
            if (pressed != null) postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
            if (pressed?.startsWith("widget:") == true) parent?.requestDisallowInterceptTouchEvent(true)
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
            if (ev.actionMasked == MotionEvent.ACTION_UP && pressed?.startsWith("widget:") == true &&
                !movedPastLongPressSlop(ev)
            ) onWidgetTap?.invoke()
        } else if (ev.actionMasked == MotionEvent.ACTION_MOVE && movedPastLongPressSlop(ev)) {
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

    override fun onInterceptTouchEvent(ev: MotionEvent) = editing && !listMode

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (folder || (!editing && (!dragArmed || !childCancelled))) return super.onTouchEvent(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startX = ev.x
                startY = ev.y
                gestureRows = displayRows()
                val active = selected
                val resize = active?.let { handleAt(it, ev.x, ev.y) }
                pressed = if (resize != null) active else keyAt(ev.x, ev.y)
                // While the frame is shown, only the framed widget moves or resizes.
                if (editing && pressed != active) pressed = null
                // A tap or hold anywhere but the framed widget closes the frame at once.
                if (editing && pressed == null) {
                    resetGesture()
                    post { if (editing) onEditDone?.invoke() }
                    return true
                }
                startCell = positions[pressed]
                edge = resize ?: Edge.MOVE
                // Swiping scrolls the list. A selected item or resize handle moves immediately.
                if (resize != null || (pressed != null && pressed == selected && edge == Edge.MOVE)) {
                    parent.requestDisallowInterceptTouchEvent(true)
                    dragArmed = true
                } else if (pressed != null && edge == Edge.MOVE) {
                    postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragArmed && movedPastSlop(ev)) {
                    resetGesture()
                    return true
                }
                if (!dragArmed) return true
                if (!editing && dragOutside(ev)) return true
                move(ev.x, ev.y)
            }
            MotionEvent.ACTION_UP -> {
                when {
                    outside -> endOutside(ev.rawX, ev.rawY, drop = true)
                    !dragArmed && movedPastSlop(ev) -> resetGesture()
                    else -> finish(ev)
                }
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
            selected = null
            resetGesture()
            // A tap outside the frame closes it, with no Done button.
            if (editing && !movedPastSlop(ev)) onEditDone?.invoke()
            return
        }
        move(ev.x, ev.y)
        var refresh = false
        var frameAfter = false
        if (moving) {
            val c = preview?.get(key)
            // A move preview exists only while valid; a resize keeps its last size that fit.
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
            if (editing) selected = key
            haptic()
            val b = if (!editing && edge == Edge.MOVE) bounds(key) else null
            frameAfter = b != null && (b.widths.size > 1 || b.heights.size > 1)
        }
        resetGesture()
        if (refresh) onRemoved?.invoke()
        if (frameAfter) onResizeAfterDrag?.invoke(key)
        invalidate()
    }

    /** Removes an app or widget from the panel; a widget asks first, since it may lose its setup. */
    fun removeItem(key: String) {
        val item = items.firstOrNull { it.key == key } ?: return
        val title =
            item.widgetId?.let { id ->
                manager.getAppWidgetInfo(id)?.loadLabel(context.packageManager)
            } ?: apps[key]?.appName ?: ""
        val remove = {
            if (key == "app:smartedge.tool.tools") prefs.showToolsPanelButton = false
            item.widgetId?.let { host?.deleteAppWidgetId(it) }
            if (item.widgetId == null) prefs.removeApp(key.removePrefix("app:"))
            store.save(store.items().filter { it.key != key })
            if (selected == key) selected = null
            onRemoved?.invoke()
        }
        // Shortcuts are easy to pin again. Widgets may lose their configuration.
        if (item.widgetId == null) {
            remove()
            return
        }
        try {
            val dialog =
                MaterialAlertDialogBuilder(ContextThemeWrapper(context, R.style.Theme_SidePanel_M3))
                    .setTitle(title)
                    .setMessage(R.string.dialog_remove_app_msg)
                    .setPositiveButton(R.string.btn_remove) { _, _ -> remove() }
                    .setNegativeButton(android.R.string.cancel, null)
                    .create()
            @Suppress("DEPRECATION")
            dialog.window?.setType(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                else WindowManager.LayoutParams.TYPE_SYSTEM_ALERT
            )
            dialog.show()
        } catch (e: WindowManager.BadTokenException) {
            android.util.Log.w("PanelGrid", "Cannot show widget removal dialog", e)
        }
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
        if (edge != Edge.LEFT && edge != Edge.RIGHT) autoScroll(y)
        val ix = (dx / cw).roundToInt()
        val iy = (dy / ch).roundToInt()
        val raw =
            when (edge) {
                Edge.LEFT -> Cell(c.x + ix, c.y, c.w - ix, c.h)
                Edge.RIGHT -> c.copy(w = c.w + ix)
                Edge.TOP -> Cell(c.x, c.y + iy, c.w, c.h - iy)
                Edge.BOTTOM -> c.copy(h = c.h + iy)
                else -> c.copy(x = c.x + ix, y = c.y + iy)
            }
        val resize = edge != Edge.MOVE
        val target = if (resize) snapToHomeCells(key, c, raw) else raw
        val inside = x >= 0 && x < width && y >= 0 && y < height
        // Items may go into the spare empty row; that row then becomes content and a new one appears.
        val withinRows = target.y >= 0 && target.y + target.h <= gestureRows
        val limits = if (resize) bounds(key) else null
        val valid =
            withinRows &&
                if (resize) {
                    limits != null &&
                        target.w in limits.min.w..limits.max.w &&
                        target.h in limits.min.h..limits.max.h
                } else inside
        val solution = if (valid) store.grid.solve(items, key, target, positions.keys) else null
        targetValid = solution != null
        // Keep the last size that fit while the handle moves past a limit or hits an obstacle.
        if (!resize || solution != null) preview = solution
        if (lastTarget != target) haptic()
        lastTarget = target
        if (solution != null) {
            val grown = usedRows(solution) + 1
            if (grown > gestureRows) gestureRows = grown
        }
        if (!resize)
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

    /**
     * The resize frame steps in whole home-screen cells: the size snaps to the nearest panel size
     * that matches one, keeping the opposite edge in place.
     */
    private fun snapToHomeCells(key: String, start: Cell, c: Cell): Cell {
        val b = bounds(key) ?: return c
        val w = b.widths.minByOrNull { abs(it - c.w) } ?: c.w
        val h = b.heights.minByOrNull { abs(it - c.h) } ?: c.h
        return when (edge) {
            Edge.LEFT -> Cell(start.x + start.w - w, c.y, w, c.h)
            Edge.RIGHT -> c.copy(w = w)
            Edge.TOP -> Cell(c.x, start.y + start.h - h, c.w, h)
            Edge.BOTTOM -> c.copy(h = h)
            else -> c
        }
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

    private fun bounds(key: String) =
        items
            .find { it.key == key }
            ?.widgetId
            ?.let { manager.getAppWidgetInfo(it) }
            ?.let(store::bounds)

    private fun handles(key: String, c: Cell): Map<Edge, Pair<Float, Float>> {
        val b = bounds(key) ?: return emptyMap()
        val x = c.x * cw
        val y = c.y * ch.toFloat()
        val w = c.w * cw
        val h = c.h * ch.toFloat()
        // Handles sit inside the widget so the panel edge never clips them.
        val ix = minOf(dp(14), w / 4)
        val iy = minOf(dp(14), h / 4)
        val result = mutableMapOf<Edge, Pair<Float, Float>>()
        if (b.min.w != b.max.w) {
            result[Edge.LEFT] = x + ix to y + h / 2
            result[Edge.RIGHT] = x + w - ix to y + h / 2
        }
        if (b.min.h != b.max.h) {
            result[Edge.TOP] = x + w / 2 to y + iy
            result[Edge.BOTTOM] = x + w / 2 to y + h - iy
        }
        return result
    }

    private fun handleAt(key: String, x: Float, y: Float): Edge? =
        positions[key]?.let { c ->
            handles(key, c)
                .entries
                .minByOrNull { (_, p) -> abs(p.first - x) + abs(p.second - y) }
                ?.takeIf { (_, p) -> abs(p.first - x) <= dp(HANDLE_TOUCH_DP) && abs(p.second - y) <= dp(HANDLE_TOUCH_DP) }
                ?.key
        }

    override fun dispatchDraw(canvas: Canvas) {
        updateGestureExclusion()
        val showCells = (editing || isDragging) && !listMode
        // No visible cell grid, as in upstream; only the drop target and the frame are drawn.
        super.dispatchDraw(canvas)
        if (!showCells) return
        val target = (if (moving) lastTarget else null) ?: (preview ?: positions)[selected] ?: return
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(2)
        paint.color =
            if (moving) {
                if (targetValid) 0xff2ecc71.toInt() else 0xffef4444.toInt()
            } else if (prefs.useCustomAccent)
                runCatching { Color.parseColor(prefs.accentColor) }.getOrDefault(0xff4a9eff.toInt())
            else 0xff4a9eff.toInt()
        canvas.drawRoundRect(
            target.x * cw + 1,
            target.y * ch + 1f,
            (target.x + target.w) * cw - 1,
            (target.y + target.h) * ch - 1f,
            dp(12),
            dp(12),
            paint,
        )
        if (!moving && editing)
            selected?.let { key ->
                val color = paint.color
                handles(key, target).values.forEach { (x, y) ->
                    // A soft ring shows the larger touch area around each handle.
                    paint.style = Paint.Style.FILL
                    paint.color = Color.argb(46, Color.red(color), Color.green(color), Color.blue(color))
                    canvas.drawCircle(x, y, dp(20), paint)
                    paint.color = color
                    canvas.drawCircle(x, y, dp(9), paint)
                }
            }
    }

    /** Keeps the system back gesture off the resize handles near the screen edge. */
    private fun updateGestureExclusion() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val key = selected
        val c = key?.let { (preview ?: positions)[it] }
        val rects =
            if (!editing || key == null || c == null) emptyList()
            else handles(key, c).values.map { (x, y) ->
                val r = dp(HANDLE_TOUCH_DP)
                android.graphics.Rect((x - r).toInt(), (y - r).toInt(), (x + r).toInt(), (y + r).toInt())
            }
        if (rects != systemGestureExclusionRects) systemGestureExclusionRects = rects
    }

    companion object {
        private const val ADD_KEY = "add:edit"
        private const val HANDLE_TOUCH_DP = 24
    }
}
