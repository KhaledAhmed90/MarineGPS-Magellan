package com.marinegps.app

import com.marinegps.app.AppPage.*
import org.junit.Assert.*
import org.junit.Test

class AppHistoryTest {
    private fun visit(vararg pages: AppPage) = pages.fold(AppHistory()) { history, page -> history.open(page) }

    @Test fun onlyHomeAsksToExitAndBackDismissesTheQuestion() {
        val home = AppHistory()
        val prompt = home.back()
        assertTrue(prompt.confirmingExit)
        assertEquals(HOME, prompt.current)
        assertEquals(prompt, prompt.open(SETTINGS))
        assertEquals(home, prompt.back())
        for (tab in AppPage.tabs.drop(1)) {
            val page = home.selectTab(tab.tab, navigating = false)
            assertEquals(tab, page.current)
            assertEquals(home, page.back())
            assertTrue(page.back().back().confirmingExit)
        }
    }

    @Test fun forecastReturnsToTheActualCaller() {
        val home = AppHistory()
        assertEquals(home, home.open(FORECAST).back())
        var history = visit(WAYPOINTS, TOOLS, FISHING, FORECAST)
        assertEquals(FISHING, history.content)
        for (expected in listOf(FISHING, TOOLS, WAYPOINTS, HOME)) {
            history = history.back()
            assertEquals(expected, history.current)
            assertFalse(history.confirmingExit)
        }
        assertTrue(history.back().confirmingExit)
    }

    @Test fun dataAndRoutesKeepTheirOwnParents() {
        assertEquals(SETTINGS, visit(SETTINGS, SETTINGS_DATA).back().current)
        assertEquals(WAYPOINTS, visit(WAYPOINTS, WAYPOINT_DATA).back().current)
        assertEquals(WAYPOINTS, visit(WAYPOINTS, ROUTES).back().current)
        assertEquals(ROUTES, visit(WAYPOINTS, ROUTES).selectTab(TRACKS.tab, false).back().current)
    }

    @Test fun tabsKeepVisitOrderWithoutConsecutiveDuplicates() {
        val pages = visit(WAYPOINTS, TOOLS, FISHING)
        val first = pages.selectTab(SKY.tab, false)
        assertEquals(first, first.selectTab(SKY.tab, false))
        val second = first.selectTab(SETTINGS.tab, false).selectTab(SKY.tab, false)
        assertEquals(SETTINGS, second.back().current)
        assertEquals(first, second.back().back())
        assertEquals(pages, second.back().back().back())
        assertEquals(AppHistory(), second.selectTab(HOME.tab, false))
    }

    @Test fun destinationPickerPopsBeforeNavigationAndWrecks() {
        val route = visit(WAYPOINTS, TOOLS, NAVIGATION, PICKER)
        assertEquals(NAVIGATION, route.back().current)
        assertEquals(TOOLS, route.back().back().current)
        assertEquals(WAYPOINTS, route.back().back().back().current)
        val resumed = route.back().selectTab(SETTINGS.tab, true).selectTab(WAYPOINTS.tab, true)
        assertEquals(NAVIGATION, resumed.current)
        assertEquals(SETTINGS, resumed.back().current)
        assertEquals(visit(WAYPOINTS, TOOLS, SETTINGS), resumed.withoutNavigation())
        assertEquals(visit(WAYPOINTS, TOOLS), route.withoutNavigation())
    }

    @Test fun returningFromCompassKeepsTheListAccessibleWithAnActiveTarget() {
        val list = visit(WAYPOINTS, NAVIGATION).back()
        val settings = list.selectTab(SETTINGS.tab, true)
        assertEquals(WAYPOINTS, settings.selectTab(WAYPOINTS.tab, true).current)
        val home = list.back()
        assertEquals(WAYPOINTS, home.selectTab(WAYPOINTS.tab, true).current)
    }

    @Test fun stoppingNavigationDoesNotLeaveGhostVisits() {
        val history = visit(SATELLITES, NAVIGATION, PICKER, SATELLITES)
        assertEquals(visit(SATELLITES), history.withoutNavigation())
        assertEquals(AppHistory(), history.withoutNavigation().back())
    }

    @Test fun restoredHistoryPreservesForecastParentAndExitState() {
        val path = visit(SATELLITES, WAYPOINTS, TOOLS, FISHING, FORECAST)
        val exit = AppHistory().back()
        assertEquals(path, AppHistory.restore(path.save()))
        assertEquals(FISHING, AppHistory.restore(path.save()).back().current)
        assertEquals(exit, AppHistory.restore(exit.save()))
        assertEquals(AppHistory(), AppHistory.restore(listOf("UNKNOWN")))
        assertEquals(AppHistory(), AppHistory.restore(listOf("FORECAST")))
    }
}
