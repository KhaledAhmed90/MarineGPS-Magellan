package com.marinegps.app

/** The tab index only controls the bottom bar. Back follows the actual visit order. */
internal enum class AppPage(val tab: Int) {
    HOME(0), SATELLITES(1), SKY(2), SETTINGS(3), WAYPOINTS(4), TRACKS(5),
    SETTINGS_DATA(3), WAYPOINT_DATA(4), TOOLS(4), FISHING(4), ROUTES(4),
    NAVIGATION(4), PICKER(4), FORECAST(-1);

    companion object {
        val tabs = listOf(HOME, SATELLITES, SKY, SETTINGS, WAYPOINTS, TRACKS)
    }
}

internal data class AppHistory(
    val pages: List<AppPage> = listOf(AppPage.HOME),
    val confirmingExit: Boolean = false
) {
    val current get() = pages.last()
    // Keep the caller composed behind the full-screen forecast, including any unfinished catch.
    val content get() = if (current == AppPage.FORECAST) pages[pages.lastIndex - 1] else current

    fun open(next: AppPage): AppHistory = when {
        confirmingExit || current == AppPage.FORECAST || current == next -> this
        next == AppPage.HOME -> AppHistory()
        else -> AppHistory(pages + next)
    }

    fun selectTab(index: Int, navigating: Boolean): AppHistory {
        if (index == content.tab) return this
        val next = AppPage.tabs[index]
        // Switching tabs can resume the active compass. Explicit Back from the compass
        // leaves the waypoint list accessible even while the destination is still set.
        val lastWaypointPage = pages.lastOrNull { it.tab == AppPage.WAYPOINTS.tab }
        val resume = next == AppPage.WAYPOINTS && navigating &&
            (lastWaypointPage == AppPage.NAVIGATION || lastWaypointPage == AppPage.PICKER)
        return open(if (resume) AppPage.NAVIGATION else next)
    }

    fun back(): AppHistory = when {
        confirmingExit -> copy(confirmingExit = false)
        current == AppPage.HOME -> copy(confirmingExit = true)
        else -> AppHistory(pages.dropLast(1))
    }

    // A stopped or deleted destination must not reappear after switching tabs.
    fun withoutNavigation(): AppHistory {
        val retained = mutableListOf<AppPage>()
        for (page in pages) {
            if (page != AppPage.NAVIGATION && page != AppPage.PICKER && retained.lastOrNull() != page) {
                retained.add(page)
            }
        }
        return copy(pages = retained)
    }

    fun save(): List<String> = pages.map { it.name } + if (confirmingExit) listOf("EXIT") else emptyList()

    companion object {
        fun restore(saved: List<String>): AppHistory {
            val exit = saved.lastOrNull() == "EXIT"
            val names = if (exit) saved.dropLast(1) else saved
            val pages = names.map { name -> AppPage.entries.firstOrNull { it.name == name } ?: return AppHistory() }
            if (pages.firstOrNull() != AppPage.HOME || AppPage.HOME in pages.drop(1) ||
                AppPage.FORECAST in pages.dropLast(1)) return AppHistory()
            return AppHistory(pages, exit && pages.size == 1)
        }
    }
}
