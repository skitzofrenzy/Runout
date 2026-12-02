package com.runout.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.runout.app.ActivePlanReadoutBar
import com.runout.app.SPEED_ADVICE_LINE_TAG
import com.runout.app.SimpleModeShotSection
import com.runout.app.profile.PlayerStatsUiState
import com.runout.app.profile.SpeedAdvice
import com.runout.app.profile.rememberPlanProfile
import com.runout.app.storage.DefaultPlanLength
import com.runout.engine.model.BallSetProfile
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.TableSpec
import com.runout.engine.planner.RollingRunoutPlanner
import com.runout.engine.profile.AimErrorFit
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Plans made with the player's own stats, the speed advice on the shot card, and their Defaults rows. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class PersonalPlansComposeUiTest {

    @get:Rule(order = 0)
    val settleBackgroundWork = SettleBackgroundWorkRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val scenario = SampleLayouts.all.first()
    private val table = TableSpec.nineFootPool()

    private fun fit(sigma: Double = 0.0031, slope: Double = 0.75, shots: Int = 46) = AimErrorFit(
        aimErrorStdRad = sigma,
        speedAccuracySlope = slope,
        aimErrorLowRad = sigma * 0.8,
        aimErrorHighRad = sigma * 1.25,
        lowAtGridEdge = false,
        highAtGridEdge = false,
        recordCount = shots,
        madeCount = shots / 2,
    )

    private val plan = RollingRunoutPlanner.start(scenario.layout, scenario.rulesState, PlayerProfile(), horizon = 2)

    private fun planUnits(): Double {
        val window = assertNotNull(plan.window, "the sample table has a plan")
        return window.steps.first().recommendedSpeedUnits
    }

    private fun allTexts(): List<String> = composeRule.onAllNodes(hasText("", substring = true)).fetchSemanticsNodes()
        .mapNotNull { node -> node.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text } }

    private fun percentFigures(texts: List<String>): Int = texts.sumOf { PERCENT.findAll(it).count() }

    private fun setSimpleCard(advice: () -> SpeedAdvice?) {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.width(384.dp)) {
                    SimpleModeShotSection(
                        rollingPlan = plan,
                        fallbackShot = null,
                        allPlans = emptyList(),
                        onSelectRoute = {},
                        ballSet = BallSetProfile.standardPool(),
                        tableSpec = table,
                        onOpenQuickSpinSheet = {},
                        speedAdvice = advice(),
                    )
                }
            }
        }
    }

    // ---- The plan starts again once per change of the profile ------------------------------------------------------

    @Test
    fun thePlanProfileChangesOnlyWhenTheNumbersTheSettingOrTheQuestionnaireChange() {
        val questionnaire = PlayerProfile()
        var useMyStats by mutableStateOf(false)
        var fitted by mutableStateOf<AimErrorFit?>(null)
        var restarts = 0
        composeRule.setContent {
            val profile = rememberPlanProfile(questionnaire, useMyStats, fitted)
            // What the plan does in the app: it starts again when this profile changes.
            LaunchedEffect(profile) { restarts += 1 }
        }
        composeRule.waitForIdle()
        assertEquals(1, restarts, "the plan starts once")

        fitted = fit()
        composeRule.waitForIdle()
        assertEquals(1, restarts, "a fit nobody uses (setting off) changes nothing")

        useMyStats = true
        composeRule.waitForIdle()
        assertEquals(2, restarts, "turning the setting on starts the plan again, once")

        fitted = fit(shots = 80)
        composeRule.waitForIdle()
        assertEquals(2, restarts, "a new fit with the same aim error and slope is the same profile")

        fitted = fit(sigma = 0.0042)
        composeRule.waitForIdle()
        assertEquals(3, restarts, "a different aim error starts the plan again, once")

        useMyStats = false
        composeRule.waitForIdle()
        assertEquals(4, restarts, "turning the setting off starts the plan again, once")
    }

    // ---- The shot card ---------------------------------------------------------------------------------------------

    @Test
    fun theSimpleCardWithTheAdviceShowsOneLineThatIsPartOfTheSpeedAndKeepsItsNumbers() {
        val advice = SpeedAdvice(ratio = 1.15, shots = 12)
        val line = assertNotNull(advice.simpleLine(planUnits()))
        var shown by mutableStateOf<SpeedAdvice?>(null)
        setSimpleCard { shown }

        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag(SPEED_ADVICE_LINE_TAG).fetchSemanticsNodes().size)
        val figuresWithout = percentFigures(allTexts())
        assertTrue(figuresWithout <= 3, "Simple card: at most three numbers: ${allTexts()}")

        shown = advice
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(SPEED_ADVICE_LINE_TAG).assertIsDisplayed().assertTextEquals(line)

        val texts = allTexts()
        assertEquals(1, texts.count { it == line }, "one advice line: $texts")
        assertEquals(0, percentFigures(listOf(line)), "the line carries no percentage")
        assertEquals(1, NUMBER.findAll(line).count(), "the line carries only the advised speed: $line")
        assertEquals(figuresWithout, percentFigures(texts), "the advice adds no number of its own: $texts")
    }

    @Test
    fun theProCardShowsTheAdviceLineWithThePlanSpeedAndTheShots() {
        val advice = SpeedAdvice(ratio = 1.15, shots = 12)
        val line = assertNotNull(advice.proLine(planUnits()))
        val window = assertNotNull(plan.window)
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.width(384.dp)) {
                    ActivePlanReadoutBar(plan = window, tableSpec = table, speedAdvice = advice)
                }
            }
        }

        composeRule.onNodeWithTag(SPEED_ADVICE_LINE_TAG).assertIsDisplayed().assertTextEquals(line)
        assertTrue(line.contains("plan ${PlayerProfile.formatSpeedUnits(planUnits())}"), line)
        assertTrue(line.contains("+15 %") && line.contains("12 shots"), line)
    }

    @Test
    fun noAdviceNoLine() {
        setSimpleCard { null }
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag(SPEED_ADVICE_LINE_TAG).fetchSemanticsNodes().size)
    }

    // ---- Defaults --------------------------------------------------------------------------------------------------

    private fun setDefaults(
        useMyStats: Boolean,
        fitShots: Int?,
        speedAdvice: Boolean = true,
        onUseMyStats: (Boolean) -> Unit = {},
        onSpeedAdvice: (Boolean) -> Unit = {},
    ) {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.width(384.dp).height(1200.dp)) {
                    DefaultsScreen(
                        planLength = DefaultPlanLength.THREE,
                        onPlanLengthChange = {},
                        useMyStats = useMyStats,
                        onUseMyStatsChange = onUseMyStats,
                        myStatsShots = fitShots,
                        speedAdvice = speedAdvice,
                        onSpeedAdviceChange = onSpeedAdvice,
                    )
                }
            }
        }
    }

    @Test
    fun useMyStatsIsDisabledWithTheReasonUntilAFitExists() {
        var changed = false
        setDefaults(useMyStats = false, fitShots = null, onUseMyStats = { changed = true })

        composeRule.onNodeWithText("Use my stats in plans").performScrollTo()
            .assertIsNotEnabled().assertIsOff().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText("Record 20 shots to use this").assertIsDisplayed()

        composeRule.onNodeWithText("Use my stats in plans").performClick()
        composeRule.waitForIdle()
        assertTrue(!changed, "a disabled row does not change anything")
    }

    @Test
    fun useMyStatsCanBeTurnedOnWithAFitAndSaysWhereTheAimComesFromWhenOn() {
        var value by mutableStateOf(false)
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.width(384.dp).height(1200.dp)) {
                    DefaultsScreen(
                        planLength = DefaultPlanLength.THREE,
                        onPlanLengthChange = {},
                        useMyStats = value,
                        onUseMyStatsChange = { value = it },
                        myStatsShots = 46,
                    )
                }
            }
        }

        composeRule.onNodeWithText("Use my stats in plans").performScrollTo()
            .assertIsEnabled().assertIsOff().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText("Use my stats in plans").performClick()
        composeRule.waitForIdle()

        assertEquals(true, value)
        composeRule.onNodeWithText("Use my stats in plans").assertIsOn()
        composeRule.onNodeWithText("Using your aim from 46 shots").assertIsDisplayed()
    }

    @Test
    fun useMyStatsStaysEnabledWhenOnSoItCanAlwaysBeTurnedOff() {
        setDefaults(useMyStats = true, fitShots = null)

        composeRule.onNodeWithText("Use my stats in plans").performScrollTo().assertIsEnabled().assertIsOn()
    }

    @Test
    fun speedAdviceIsAFullWidthSwitchOfAtLeast48dp() {
        var value by mutableStateOf(true)
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.width(384.dp).height(1200.dp)) {
                    DefaultsScreen(
                        planLength = DefaultPlanLength.THREE,
                        onPlanLengthChange = {},
                        speedAdvice = value,
                        onSpeedAdviceChange = { value = it },
                    )
                }
            }
        }

        composeRule.onNodeWithText("Speed advice").performScrollTo().assertIsOn().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText("Speed advice").performClick()
        composeRule.waitForIdle()
        assertEquals(false, value)
        composeRule.onNodeWithText("Speed advice").assertIsOff()
    }

    @Test
    fun theUnitsRowOffersImperialAndMetricWithImperialChosenByDefault() {
        var value by mutableStateOf(UnitSystem.DEFAULT)
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.width(384.dp).height(1400.dp)) {
                    DefaultsScreen(
                        planLength = DefaultPlanLength.THREE,
                        onPlanLengthChange = {},
                        unitSystem = value,
                        onUnitSystemChange = { value = it },
                    )
                }
            }
        }

        composeRule.onNodeWithText("Units").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Imperial").performScrollTo().assertIsSelected().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText("Metric").performScrollTo().assertIsNotSelected().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText("Metric").performClick()
        composeRule.waitForIdle()
        assertEquals(UnitSystem.METRIC, value)
        composeRule.onNodeWithText("Metric").assertIsSelected()
        composeRule.onNodeWithText("Imperial").assertIsNotSelected()
    }

    // ---- Units on the Pro card ---------------------------------------------------------------------------------------

    private fun showProReadoutBar(units: UnitSystem) {
        val window = assertNotNull(plan.window)
        composeRule.setContent {
            CompositionLocalProvider(LocalUnitSystem provides units) {
                MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                    Box(modifier = Modifier.width(384.dp)) {
                        ActivePlanReadoutBar(plan = window, tableSpec = table)
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private val metricUnit = Regex("""(\bm/s\b|\bcm\b|\bmm\b|\d m\b)""")

    @Test
    fun withImperialSetTheProReadoutBarNamesNoMetricUnit() {
        showProReadoutBar(UnitSystem.IMPERIAL)

        val texts = allTexts()
        assertTrue(texts.any { "ft/s" in it && "±" in it && " in" in it }, "the figures line is in feet and inches: $texts")
        assertTrue(texts.none { metricUnit.containsMatchIn(it) }, "no metric unit on the card: $texts")
    }

    @Test
    fun withMetricSetTheProReadoutBarShowsMetresPerSecondAndCentimetres() {
        showProReadoutBar(UnitSystem.METRIC)

        val texts = allTexts()
        assertTrue(texts.any { "m/s" in it && "±" in it && " cm" in it }, "the figures line is in metric: $texts")
        assertTrue(texts.none { "ft/s" in it }, "no feet per second on the card: $texts")
    }

    // ---- The stats screen ------------------------------------------------------------------------------------------

    @Test
    fun theStatsScreenSaysWhetherPlansUseTheStats() {
        var using by mutableStateOf(false)
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.width(384.dp).height(900.dp)) {
                    PlayerStatsScreen(
                        state = PlayerStatsUiState(loaded = true),
                        displayMode = AppDisplayMode.SIMPLE,
                        onSelectTable = {},
                        onPractiseShot = {},
                        onStartDrill = {},
                        plansUseStats = using,
                    )
                }
            }
        }
        composeRule.onNodeWithTag(PLANS_STATS_LINE_TAG).assertTextEquals(PLANS_USE_ANSWERS_TEXT)

        using = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(PLANS_STATS_LINE_TAG).assertTextEquals(PLANS_USE_STATS_TEXT)
    }

    private companion object {
        val PERCENT = Regex("""\d+(?:\.\d+)?\s?%""")
        val NUMBER = Regex("""\d+(?:\.\d+)?""")
    }
}
