package com.imi.smartedge.sidebar.panel

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

internal const val GRID_ITEMS = "panel_grid_items"
/** Rows are unbounded on screen (the grid scrolls); this only bounds the placement search. */
internal const val GRID_ROW_LIMIT = 400
internal const val GRID_MAX_COLUMNS = 8

/** Positions of the pinned items on the panel's grid, saved next to the pinned apps list. */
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
     * Every pinned item with its cell. Items pinned without a saved cell (new pins, or the list
     * from before the grid) take the first free cell in reading order, so the existing order is
     * kept on the first start.
     */
    fun items(): List<GridItem> {
        val pinned = buildList {
            prefs.getPanelApps().forEach { add("app:" + it) }
            if (prefs.showTools && prefs.showToolsPanelButton) add("app:smartedge.tool.tools")
        }.distinct()
        val saved = read(storage.getString(GRID_ITEMS, null))
        val items = saved.filter { it.key in pinned }.toMutableList()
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
        val json = JSONArray()
        for (item in items) {
            json.put(JSONObject().apply {
                put("key", item.key)
                put("hc", item.home.x)
                put("hr", item.home.y)
                put("w", item.home.w)
                put("h", item.home.h)
                put("t", item.priority)
            })
        }
        val edit = storage.edit().putString(GRID_ITEMS, json.toString())
        if (columns != null) edit.putInt(PanelPreferences.KEY_PANEL_COLUMNS, columns)
        edit.apply()
    }

    companion object {
        fun read(raw: String?): List<GridItem> {
            val array = runCatching { JSONArray(raw ?: "[]") }.getOrNull() ?: return emptyList()
            return (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                val key = o.optString("key")
                if (!key.startsWith("app:")) return@mapNotNull null
                val cell = Cell(o.optInt("hc").coerceIn(0, 10000), o.optInt("hr").coerceIn(0, 10000))
                GridItem(key, cell, o.optLong("t"))
            }.distinctBy { it.key }
        }
    }
}

/** A pinned-panel cell before scaling, in dp. */
internal const val CELL_WIDTH_DP = 58
internal const val CELL_HEIGHT_DP = 64
