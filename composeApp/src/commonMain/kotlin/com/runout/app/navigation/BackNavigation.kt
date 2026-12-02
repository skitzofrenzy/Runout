package com.runout.app.navigation

/** What the system Back gesture or button does. */
internal sealed interface BackAction {
    /** Close the open bottom sheet. */
    data object CloseSheet : BackAction

    /** Close the navigation drawer. */
    data object CloseDrawer : BackAction

    /** Leave the fullscreen table. */
    data object ExitFullscreen : BackAction

    /** Go back one step inside the drill guide. */
    data object DrillGuideStepBack : BackAction

    /** Go to [route]. */
    data class Navigate(val route: ActiveRoute) : BackAction

    /** Nothing in the app is left to go back to: let the system leave the app. */
    data object LeaveApp : BackAction
}

/**
 * Everything [backActionFor] looks at.
 *
 * @property route Where the person is.
 * @property lastPrimaryTab The tab a pushed route was opened from.
 * @property isFullscreenTableShowing True while the fullscreen table covers the Plan tab.
 * @property isDrawerOpen True while the navigation drawer is open.
 * @property isSheetOpen True while a bottom sheet is open.
 * @property drillGuideStep The step the drill guide is on (only read on the drill guide route).
 */
internal data class BackContext(
    val route: ActiveRoute,
    val lastPrimaryTab: PrimaryTab,
    val isFullscreenTableShowing: Boolean = false,
    val isDrawerOpen: Boolean = false,
    val isSheetOpen: Boolean = false,
    val drillGuideStep: DrillGuideStep = DrillGuideStep.PHOTO,
)

/**
 * The one place that decides what Back does, from the most local thing to the least:
 *
 * 1. an open bottom sheet closes;
 * 2. an open navigation drawer closes;
 * 3. the fullscreen table is left;
 * 4. a legal document goes back to About & Legal;
 * 5. the drill guide goes back a step (guide, corners, photo) and from the photo step to the tab it was opened from;
 * 6. the Runout Rating page goes back to My Stats, and any other pushed route to the tab it was opened from;
 * 7. a tab other than Home goes to Home;
 * 8. Home leaves the app.
 *
 * The path-inspector card on the table is not listed: it sits in the table canvas, which closes it itself before
 * this decision is reached. The first-run notice is shown instead of all of this and is never left by Back.
 */
internal fun backActionFor(context: BackContext): BackAction {
    if (context.isSheetOpen) return BackAction.CloseSheet
    if (context.isDrawerOpen) return BackAction.CloseDrawer
    if (context.isFullscreenTableShowing) return BackAction.ExitFullscreen
    return when (val route = context.route) {
        is ActiveRoute.MainTab ->
            if (route.tab == PrimaryTab.HOME) {
                BackAction.LeaveApp
            } else {
                BackAction.Navigate(ActiveRoute.MainTab(PrimaryTab.HOME))
            }
        is ActiveRoute.LegalDocumentView -> BackAction.Navigate(ActiveRoute.AboutLegal)
        is ActiveRoute.WhatsNew ->
            if (route.fromAbout) {
                BackAction.Navigate(ActiveRoute.AboutLegal)
            } else {
                BackAction.Navigate(ActiveRoute.MainTab(context.lastPrimaryTab))
            }
        is ActiveRoute.DrillGuide ->
            if (context.drillGuideStep == DrillGuideStep.PHOTO) {
                BackAction.Navigate(ActiveRoute.MainTab(context.lastPrimaryTab))
            } else {
                BackAction.DrillGuideStepBack
            }
        ActiveRoute.RunoutRating -> BackAction.Navigate(ActiveRoute.PlayerStats)
        ActiveRoute.PhotoScan,
        is ActiveRoute.LearnWalkthroughPlayer,
        is ActiveRoute.LearnTutorialPlayer,
        ActiveRoute.Calibration,
        ActiveRoute.SnookerCoach,
        ActiveRoute.BreakSpeedMeter,
        ActiveRoute.ScorekeeperAndClock,
        ActiveRoute.PlayerProfileAndBallSet,
        ActiveRoute.AboutLegal,
        ActiveRoute.Defaults,
        ActiveRoute.PlayerStats,
        -> BackAction.Navigate(ActiveRoute.MainTab(context.lastPrimaryTab))
    }
}
