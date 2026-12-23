package com.imi.smartedge.sidebar.panel

import org.junit.Assert.*
import org.junit.Test

class GridPlacementTest {
    private val grid = GridPlacement(3, 2)
    private val app = GridItem("app:a", Cell(0, 0))
    private val widget = GridItem("widget:1", Cell(1, 0, 2, 1))
    private val snapshot = listOf(app, widget)

    @Test fun previewAndReturnPreserveOriginalHomes() {
        val preview = grid.solve(snapshot, app.key, Cell(1, 0))!!
        assertNotEquals(widget.home, preview[widget.key])
        assertEquals(grid.place(snapshot), grid.solve(snapshot, app.key, app.home))
        val committed = listOf(app.copy(home = Cell(1, 0), priority = 1), widget)
        assertEquals(preview, grid.place(committed))
        assertEquals(widget.home, grid.solve(committed, app.key, app.home)!![widget.key])
        assertEquals(widget.home, grid.place(listOf(widget))[widget.key])
    }

    @Test fun rejectsOutOfBoundsAndImpossibleResize() {
        assertNull(grid.solve(snapshot, widget.key, Cell(2, 0, 2, 1)))
        assertNull(grid.solve(snapshot, widget.key, Cell(0, 0, 3, 2)))
        assertEquals(widget.home, grid.place(snapshot)[widget.key])
    }

    @Test fun rejectsMoveThatWouldReplaceVisibleWidgetWithOverflowWidget() {
        val moved = GridItem("app:move", Cell(0, 1), priority = 4)
        val visible = GridItem("widget:1", Cell(2, 1, 2, 1), priority = 3)
        val upper = GridItem("widget:2", Cell(1, 0, 2, 1), priority = 3)
        val overflow = GridItem("widget:3", Cell(0, 1, 2, 1), priority = 2)
        val items = listOf(moved, visible, upper, overflow)
        val before = grid.place(items)

        assertEquals(setOf(moved.key, visible.key, upper.key), before.keys)
        assertNull(grid.solve(items, moved.key, Cell(2, 1), before.keys))
    }

    @Test fun shrinkingWidgetCanBringOverflowItemBack() {
        val fullWidth = GridItem("widget:1", Cell(0, 0, 2, 1), priority = 1)
        val overflow = GridItem("app:overflow", Cell(0, 0))
        val small = GridPlacement(2, 1)
        val items = listOf(fullWidth, overflow)
        val before = small.place(items)

        assertEquals(setOf(fullWidth.key), before.keys)
        val preview = small.solve(items, fullWidth.key, Cell(0, 0), before.keys)
        assertEquals(mapOf(fullWidth.key to Cell(0, 0), overflow.key to Cell(1, 0)), preview)
        assertEquals(preview, small.place(listOf(fullWidth.copy(home = Cell(0, 0)), overflow)))
    }

    @Test fun narrowingReflowsWithoutHidingWidgets() {
        assertNotNull(grid.resized(snapshot, 2))
        assertNull(grid.resized(snapshot, 1))
        assertEquals(widget.home, grid.place(snapshot)[widget.key])
    }

    @Test fun wideningRecoversPreviouslyHiddenWidgets() {
        val narrow = GridPlacement(1, 2)
        assertNotNull(narrow.resized(snapshot, 2))
        assertEquals(snapshot.size, GridPlacement(2, 2).place(snapshot).size)
    }

    @Test fun overflowReturnsWhenSpaceIsRestored() {
        val small = GridPlacement(1, 1)
        assertEquals(setOf(app.key), small.place(snapshot).keys)
        assertEquals(snapshot.size, grid.place(snapshot).size)
    }

    @Test fun expansionKeepsDisplacedWidgetsAndShortcutOnTheirVisibleRows() {
        val old = GridPlacement(4, 20)
        val items = listOf(
            GridItem("widget:1", Cell(0, 0, 2, 1)),
            GridItem("widget:2", Cell(2, 0, 3, 1)),
            GridItem("app:a", Cell(4, 0))
        )
        val expanded = old.resized(items, 8)!!
        assertEquals(old.place(items), GridPlacement(8, 20).place(expanded))
    }

    @Test fun narrowingOnlyMovesOutOfBoundsItemsAndWideningKeepsTheResult() {
        val wide = GridPlacement(8, 20)
        val narrow = GridPlacement(4, 20)
        val items = listOf(app, widget, GridItem("app:right", Cell(6, 0)))
        val shrunk = wide.resized(items, 4)!!
        assertEquals(listOf(app.home, widget.home, Cell(3, 0)), shrunk.map { it.home })
        assertEquals(shrunk, narrow.resized(shrunk, 8))
    }
}
