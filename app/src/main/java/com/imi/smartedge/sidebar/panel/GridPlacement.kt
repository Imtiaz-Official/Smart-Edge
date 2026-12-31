package com.imi.smartedge.sidebar.panel

data class Cell(val x: Int, val y: Int, val w: Int = 1, val h: Int = 1) {
    fun intersects(b: Cell) = x < b.x + b.w && b.x < x + w && y < b.y + b.h && b.y < y + h
}

data class GridItem(val key: String, val home: Cell, val priority: Long = 0, val provider: String = "") {
    val widgetId get() = key.removePrefix("widget:").toIntOrNull()
}

class GridPlacement(val columns: Int, val rows: Int) {
    fun fits(c: Cell) = c.w in 1..columns && c.h in 1..rows && c.x in 0..columns-c.w && c.y in 0..rows-c.h

    fun free(home: Cell, taken: Collection<Cell>, nearest: Boolean = false): Cell? {
        var best: Cell? = null
        var distance = Double.POSITIVE_INFINITY
        for (y in 0..rows-home.h) for (x in 0..columns-home.w) {
            val c = home.copy(x = x, y = y)
            if (taken.any(c::intersects)) continue
            if (!nearest) return c
            val dx = x.toDouble()-home.x
            val dy = y.toDouble()-home.y
            val score = dx*dx + 1.1*dy*dy
            if (score < distance) { best = c; distance = score }
        }
        return best
    }

    // Missing entries are overflow after a resize. A gesture must place every visible entry.
    fun place(items: List<GridItem>, moving: String? = null, target: Cell? = null): Map<String, Cell> {
        val result = linkedMapOf<String, Cell>()
        if (moving != null && target != null) {
            if (!fits(target)) return emptyMap()
            result[moving] = target
        }
        val sorted = items.filter { it.key != moving }.sortedWith(
            compareByDescending<GridItem> { it.priority }.thenBy { it.home.y }.thenBy { it.home.x })
        val displaced = mutableListOf<GridItem>()
        for (item in sorted) {
            if (fits(item.home) && result.values.none(item.home::intersects)) result[item.key] = item.home
            else displaced.add(item)
        }
        for (item in displaced) free(item.home, result.values, true)?.let { result[item.key] = it }
        return result
    }

    // Freeze the displayed cells before changing width. Stale homes must not pull
    // displaced items back into a row when extra columns become available.
    fun resized(items: List<GridItem>, newColumns: Int): List<GridItem>? {
        val current = place(items)
        val visible = items.mapNotNull { item -> current[item.key]?.let { item.copy(home = it) } }
        val next = GridPlacement(newColumns, rows)
        val cells = next.place(visible).toMutableMap()
        if (cells.size != visible.size) return null
        // Recover previously hidden items only in space left by the visible ones.
        for (item in items) if (item.key !in current) {
            next.free(item.home, cells.values, nearest = true)?.let { cells[item.key] = it }
        }
        return items.map { item -> cells[item.key]?.let { item.copy(home = it) } ?: item }
    }

    fun solve(
        snapshot: List<GridItem>,
        moving: String,
        target: Cell,
        visibleKeys: Set<String> = snapshot.mapTo(mutableSetOf()) { it.key },
    ): Map<String, Cell>? =
        place(snapshot, moving, target).takeIf { it[moving] == target && it.keys.containsAll(visibleKeys) }
}
