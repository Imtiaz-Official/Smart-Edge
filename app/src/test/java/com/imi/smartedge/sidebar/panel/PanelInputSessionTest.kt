package com.imi.smartedge.sidebar.panel

import org.junit.Assert.*
import org.junit.Test

class PanelInputSessionTest {
    private val session = PanelInputSession()

    @Test fun staleWindowAndKeyboardTransitionsCannotDismissPanel() {
        session.open(1000, true)
        assertFalse(session.canDismissForWindow(990))
        assertFalse(session.canDismissForWindow(1100))
        assertFalse(session.canDismissForWindow(1450))
        assertTrue(session.canDismissForWindow(1700))
    }

    @Test fun nonHandleOpeningHasNoGracePeriod() {
        session.open(1000, false)
        assertFalse(session.canDismissForWindow(990))
        assertTrue(session.canDismissForWindow(1001))
    }

    @Test fun backMustStartWhileThePanelIsOpen() {
        session.open(1000, true)
        assertFalse(session.acceptsBack(990, false))
        assertFalse(session.acceptsBack(1010, true))
        assertTrue(session.acceptsBack(1010, false))
        session.open(1200, true)
        assertFalse(session.acceptsBack(1100, false))
        assertTrue(session.acceptsBack(1220, false))
    }
}
