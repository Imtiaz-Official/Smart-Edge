package com.imi.smartedge.sidebar.panel

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.ceil

internal const val PANEL_HOST_ID = 0x5E0E
internal const val GRID_ITEMS = "panel_grid_items"
/** Rows are unbounded on screen (the grid scrolls); this only bounds the placement search. */
internal const val GRID_ROW_LIMIT = 400
internal const val GRID_MAX_COLUMNS = 8
internal const val WIDGET_MAX_ROWS = 8 // in home-screen cells
internal const val PANEL_MAX_ROWS = 64 // a widget's height in panel cells

internal class PanelGridStore(val context: Context) {
    private val prefs = PanelPreferences(context)
    private val storage = prefs.prefs
    val grid get() = GridPlacement(prefs.panelColumns, GRID_ROW_LIMIT)
    /**
     * The icon scale the pinned grid really uses: the user's icon scale, reduced when that many
     * columns would not fit the screen. Cells keep their shape, and All Apps and the one-column
     * panel use the same scale, so an icon is the same size everywhere.
     */
    val scale: Float
        get() {
            val base = context.getAutoScalingFactor() * prefs.scaleFactor
            val metrics = context.resources.displayMetrics
            // 24 dp between panel and screen edges, 16 dp of panel padding.
            val room = metrics.widthPixels - 40 * metrics.density
            val fit = room / (CELL_WIDTH_DP * metrics.density * prefs.panelColumns.coerceAtLeast(1))
            return minOf(base, fit).coerceAtLeast(0.3f)
        }
    val cellWidth get() = (CELL_WIDTH_DP * context.resources.displayMetrics.density * scale).toInt().coerceAtLeast(1)
    val cellHeight get() = (CELL_HEIGHT_DP * context.resources.displayMetrics.density * scale).toInt().coerceAtLeast(1)

    /**
     * Widgets are measured in home-screen cells, as on a launcher; the panel's columns are a finer
     * grid for icons. These convert a number of home-screen cells to panel cells.
     */
    fun panelColumnsFor(homeCells: Int): Int {
        val cellDp = cellWidth / context.resources.displayMetrics.density
        return ceil(homeCells * WIDGET_CELL_WIDTH_DP / cellDp - 0.05).toInt().coerceIn(1, grid.columns)
    }

    private fun homeColumnsOf(panelCells: Int): Int {
        val cellDp = cellWidth / context.resources.displayMetrics.density
        return Math.round(panelCells * cellDp / WIDGET_CELL_WIDTH_DP).coerceAtLeast(1)
    }

    private fun homeRowsOf(panelCells: Int): Int {
        val cellDp = cellHeight / context.resources.displayMetrics.density
        return Math.round(panelCells * cellDp / WIDGET_CELL_HEIGHT_DP).coerceAtLeast(1)
    }

    private fun homeSizes(raw: String?): Map<String, Pair<Int, Int>> {
        val array = runCatching { JSONArray(raw ?: "[]") }.getOrNull() ?: return emptyMap()
        return (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            if (!o.optString("key").startsWith("widget:")) return@mapNotNull null
            val hw = if (o.has("hw")) o.optInt("hw", 1) else o.optInt("w", 1)
            val hh = if (o.has("hh")) o.optInt("hh", 1) else o.optInt("h", 1)
            o.optString("key") to (hw.coerceAtLeast(1) to hh.coerceAtLeast(1))
        }.toMap()
    }

    fun panelRowsFor(homeCells: Int): Int {
        val cellDp = cellHeight / context.resources.displayMetrics.density
        return ceil(homeCells * WIDGET_CELL_HEIGHT_DP / cellDp - 0.05).toInt().coerceAtLeast(1)
    }

    /**
     * Keeps a widget at least as big as it allows: a widget squeezed below its own minimum can
     * draw nothing at all. Sizes saved by older test builds could be that small.
     */
    private fun withinWidgetLimits(item: GridItem): GridItem {
        val id = item.widgetId ?: return item
        val info = runCatching { AppWidgetManager.getInstance(context).getAppWidgetInfo(id) }.getOrNull() ?: return item
        val b = bounds(info)
        val w = item.home.w.coerceIn(b.min.w, b.max.w.coerceAtLeast(b.min.w))
        val h = item.home.h.coerceIn(b.min.h, b.max.h.coerceAtLeast(b.min.h))
        return if (w == item.home.w && h == item.home.h) item else item.copy(home = item.home.copy(w = w, h = h))
    }

    fun items(): List<GridItem> {
        val pinned = buildList {
            prefs.getPanelApps().forEach { add("app:" + it) }
            if (prefs.showTools && prefs.showToolsPanelButton) add("app:smartedge.tool.tools")
        }.distinct()
        // Widgets keep their size in home-screen cells, so they span more panel columns when the
        // panel has more, smaller columns, and fewer when it has fewer.
        val saved = read(storage.getString(GRID_ITEMS, null)) { w, h -> Cell(0, 0, panelColumnsFor(w), panelRowsFor(h)) }
            .map(::withinWidgetLimits)
        val items = saved.filter { it.widgetId != null || it.key in pinned }.toMutableList()
        val layout = grid
        val taken = layout.place(items).values.toMutableList()
        for (key in pinned) {
            if (items.any { it.key == key }) continue
            val c = layout.free(Cell(0, 0), taken) ?: Cell(0, layout.rows + items.size)
            items.add(GridItem(key, c))
            taken.add(c)
        }
        if (items != saved) save(items)
        return items
    }

    fun resize(columns: Int): Boolean {
        if (columns !in 1..GRID_MAX_COLUMNS) return false
        val placed = grid.resized(items(), columns) ?: return false
        save(placed, columns)
        return true
    }

    fun save(items: List<GridItem>, columns: Int? = null) {
        val homeSizes = homeSizes(storage.getString(GRID_ITEMS, null))
        val json = JSONArray()
        for (item in items) {
            json.put(JSONObject().apply {
                put("key", item.key)
                put("hc", item.home.x)
                put("hr", item.home.y)
                put("w", item.home.w)
                put("h", item.home.h)
                put("t", item.priority)
                if (item.provider.isNotEmpty()) {
                    put("provider", item.provider)
                    put("appWidgetId", item.widgetId)
                }
                if (item.widgetId != null) {
                    // Keep the home-screen size it had when it still gives this panel size,
                    // so a column change that squeezes a widget doesn't shrink it for good.
                    val known = homeSizes[item.key]
                    val hw = known?.first?.takeIf { panelColumnsFor(it) == item.home.w } ?: homeColumnsOf(item.home.w)
                    val hh = known?.second?.takeIf { panelRowsFor(it) == item.home.h } ?: homeRowsOf(item.home.h)
                    put("hw", hw)
                    put("hh", hh)
                }
            })
        }
        val edit = storage.edit().putString(GRID_ITEMS, json.toString())
        if (columns != null) edit.putInt(PanelPreferences.KEY_PANEL_COLUMNS, columns)
        edit.apply()
    }

    fun addWidget(id: Int, info: AppWidgetProviderInfo): Boolean {
        val items = items()
        if (items.any { it.widgetId == id }) return true
        val bounds = bounds(info)
        val taken = grid.place(items).values
        val cell = grid.free(bounds.default, taken) ?: grid.free(bounds.min, taken) ?: return false
        save(items + GridItem("widget:$id", cell, System.currentTimeMillis(), info.provider.flattenToString()))
        return true
    }

    /** A widget's sizes in panel cells, converted from the home-screen cells the widget asks for. */
    fun bounds(info: AppWidgetProviderInfo): WidgetBounds {
        val density = context.resources.displayMetrics.density
        val homeWidth = (WIDGET_CELL_WIDTH_DP * density).toInt()
        val homeHeight = (WIDGET_CELL_HEIGHT_DP * density).toInt()
        fun cells(px: Int, cell: Int) = ceil(px.toDouble() / cell).toInt().coerceAtLeast(1)
        fun axis(default: Int, min: Int, max: Int, limit: Int, resizable: Boolean): Triple<Int, Int, Int> {
            if (!resizable) return Triple(default.coerceAtMost(limit), default.coerceAtMost(limit), default.coerceAtMost(limit))
            val upper = max.coerceAtMost(limit).coerceAtLeast(min.coerceAtMost(limit))
            val lower = min.coerceAtMost(upper)
            return Triple(default.coerceIn(lower, upper), lower, upper)
        }
        // How many home-screen cells fit across the panel.
        // A part of a cell counts, so a widget can still fill the whole panel width.
        val homeColumns = ceil((grid.columns * cellWidth / density) / WIDGET_CELL_WIDTH_DP - 0.05).toInt().coerceAtLeast(1)
        val modern = Build.VERSION.SDK_INT >= 31
        val w = if (modern && info.targetCellWidth > 0) info.targetCellWidth else cells(info.minWidth, homeWidth)
        val h = if (modern && info.targetCellHeight > 0) info.targetCellHeight else cells(info.minHeight, homeHeight)
        val minW = cells(if (info.minResizeWidth > 0) info.minResizeWidth else info.minWidth, homeWidth)
        val minH = cells(if (info.minResizeHeight > 0) info.minResizeHeight else info.minHeight, homeHeight)
        val maxW = if (modern && info.maxResizeWidth > 0) info.maxResizeWidth / homeWidth else homeColumns
        val maxH = if (modern && info.maxResizeHeight > 0) info.maxResizeHeight / homeHeight else WIDGET_MAX_ROWS
        val x = axis(w, minW, maxW, homeColumns, info.resizeMode and AppWidgetProviderInfo.RESIZE_HORIZONTAL != 0)
        val y = axis(h, minH, maxH, WIDGET_MAX_ROWS, info.resizeMode and AppWidgetProviderInfo.RESIZE_VERTICAL != 0)
        return WidgetBounds(
            Cell(0, 0, panelColumnsFor(x.first), panelRowsFor(y.first)),
            Cell(0, 0, panelColumnsFor(x.second), panelRowsFor(y.second)),
            Cell(0, 0, panelColumnsFor(x.third), panelRowsFor(y.third)),
            (x.second..x.third).map(::panelColumnsFor).distinct(),
            (y.second..y.third).map(::panelRowsFor).distinct(),
            Cell(0, 0, x.first, y.first)
        )
    }

    companion object {
        /** [homeSize] turns a widget's size in home-screen cells into panel cells. */
        fun read(raw: String?, homeSize: ((Int, Int) -> Cell)? = null): List<GridItem> {
            val array = runCatching { JSONArray(raw ?: "[]") }.getOrNull() ?: return emptyList()
            return (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                val key = o.optString("key")
                val widget = key.startsWith("widget:") && key.substringAfter(':').toIntOrNull()?.let { it > 0 } == true
                if (!widget && !key.startsWith("app:")) return@mapNotNull null
                // Builds before home-screen sizes kept a widget's size in home cells as w and h.
                val home = if (widget && homeSize != null) {
                    val hw = if (o.has("hw")) o.optInt("hw", 1) else o.optInt("w", 1)
                    val hh = if (o.has("hh")) o.optInt("hh", 1) else o.optInt("h", 1)
                    homeSize(hw.coerceIn(1, GRID_MAX_COLUMNS), hh.coerceIn(1, WIDGET_MAX_ROWS))
                } else null
                val cell = Cell(
                    o.optInt("hc").coerceIn(0, 10000),
                    o.optInt("hr").coerceIn(0, 10000),
                    if (widget) (home?.w ?: o.optInt("w", 1)).coerceIn(1, GRID_MAX_COLUMNS) else 1,
                    if (widget) (home?.h ?: o.optInt("h", 1)).coerceIn(1, PANEL_MAX_ROWS) else 1
                )
                GridItem(key, cell, o.optLong("t"), o.optString("provider"))
            }.distinctBy { it.key }
        }
    }
}

/**
 * Widget sizes in panel cells. [widths] and [heights] are the panel sizes that match whole
 * home-screen cells, which the resize frame steps through; [home] is the default in home cells.
 */
internal data class WidgetBounds(
    val default: Cell,
    val min: Cell,
    val max: Cell,
    val widths: List<Int>,
    val heights: List<Int>,
    val home: Cell
)

/** A pinned-panel cell before scaling, in dp. */
internal const val CELL_WIDTH_DP = 58
internal const val CELL_HEIGHT_DP = 64
