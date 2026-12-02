package com.runout.app.navigation

import com.runout.app.legal.LegalDocument
import com.runout.app.tools.EightBallWalkthrough
import com.runout.app.tools.InteractiveTutorial
import com.runout.app.ui.RunoutIcon
import com.runout.engine.model.PocketId
import com.runout.engine.model.TableLayout

/** The four tabs of the bottom bar. */
internal enum class PrimaryTab(val label: String, val icon: RunoutIcon) {
    HOME("Home", RunoutIcon.HOME),
    PLAN("Plan", RunoutIcon.PLAN),
    LEARN("Learn", RunoutIcon.LEARN),
    RULES("Rules", RunoutIcon.RULES),
}

/** Where the person is: one of the tabs, or a pushed full-screen route opened from one of them. */
internal sealed interface ActiveRoute {
    data class MainTab(val tab: PrimaryTab) : ActiveRoute
    data object PhotoScan : ActiveRoute
    data class LearnWalkthroughPlayer(val walkthrough: EightBallWalkthrough) : ActiveRoute
    data class LearnTutorialPlayer(val tutorial: InteractiveTutorial) : ActiveRoute
    data object Calibration : ActiveRoute
    data object SnookerCoach : ActiveRoute
    data object BreakSpeedMeter : ActiveRoute
    data object ScorekeeperAndClock : ActiveRoute
    data object PlayerProfileAndBallSet : ActiveRoute
    data object AboutLegal : ActiveRoute
    data object Defaults : ActiveRoute
    data object PlayerStats : ActiveRoute

    /** The Runout Rating page, opened from the rating card on My Stats and from nowhere else. */
    data object RunoutRating : ActiveRoute
    data class LegalDocumentView(val document: LegalDocument) : ActiveRoute
    data class WhatsNew(val fromAbout: Boolean = false) : ActiveRoute
    data class DrillGuide(val source: DrillGuideSource) : ActiveRoute
}

/** The three steps of the drill guide, in the order Back walks them in reverse. */
internal enum class DrillGuideStep(val stepNumber: Int) {
    PHOTO(1),
    CORNERS(2),
    GUIDE(3),
}

/** The shot a drill guide draws an aim line for: the object ball and the pocket it is meant to go into. */
internal data class DrillGuideAim(val targetBallNumber: Int, val pocketId: PocketId)

/** What the drill guide sets up on the photographed table. */
internal sealed interface DrillGuideSource {
    /** A drill of the catalogue, with the aim the guide works out for it. */
    data class Drill(val drillId: String) : DrillGuideSource

    /** The table and the aim of the focused step on the Plan tab. */
    data object CurrentPlan : DrillGuideSource

    /** Any table, with an optional aim, under a title of its own. */
    data class Layout(val layout: TableLayout, val aim: DrillGuideAim?, val title: String) : DrillGuideSource
}
