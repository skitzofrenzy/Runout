package com.runout.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.runout.app.calibration.SampleCalibrationSessions
import com.runout.app.camera.GALLERY_PHOTO_UNREADABLE_MESSAGE
import com.runout.app.camera.ImportedPhotoFrame
import com.runout.app.legal.AboutLegalScreen
import com.runout.app.legal.LegalConfig
import com.runout.app.legal.LegalDocument
import com.runout.app.legal.LegalDocumentScreen
import com.runout.app.legal.TermsAcknowledgementScreen
import com.runout.app.navigation.ActiveRoute
import com.runout.app.navigation.BackAction
import com.runout.app.navigation.BackContext
import com.runout.app.navigation.DrillGuideAim
import com.runout.app.navigation.DrillGuideSource
import com.runout.app.navigation.INCOMING_PHOTO_FIRST_ONLY_MESSAGE
import com.runout.app.navigation.IncomingPhoto
import com.runout.app.navigation.IncomingPhotoInbox
import com.runout.app.navigation.PlatformBackHandler
import com.runout.app.navigation.PrimaryTab
import com.runout.app.navigation.backActionFor
import com.runout.app.navigation.incomingPhotoMessage
import com.runout.app.navigation.readIncomingPhoto
import com.runout.app.planning.BallInHandPlacement
import com.runout.app.planning.BallInHandState
import com.runout.app.planning.ChooseAction
import com.runout.app.planning.ChoiceDemand
import com.runout.app.planning.FoulEvidence
import com.runout.app.planning.PlanCommand
import com.runout.app.planning.PlanFigures
import com.runout.app.planning.rememberPlanFigures
import com.runout.app.planning.rememberShotChoices
import com.runout.app.planning.RollingPlanSession
import com.runout.app.planning.RunoutSimulationSession
import com.runout.app.planning.ShotChoice
import com.runout.app.planning.ShotChoiceCalculator
import com.runout.app.planning.chooseActionFor
import com.runout.app.planning.RunoutSimulationState
import com.runout.app.planning.TableFeedbackChoice
import com.runout.app.planning.TableFeedbackEffects
import com.runout.app.planning.TableSession
import com.runout.app.planning.TableUpdateSession
import com.runout.app.planning.showsFocusEdit
import com.runout.app.profile.FitCounts
import com.runout.app.profile.PlayerStatsState
import com.runout.app.profile.PracticeProgressState
import com.runout.app.profile.RatingSnapshots
import com.runout.app.profile.StageMemory
import com.runout.app.profile.StoredStage
import com.runout.app.profile.SpeedAdvice
import com.runout.app.profile.StatsInputs
import com.runout.app.profile.effectivePlayerProfile
import com.runout.app.profile.rememberPlanProfile
import com.runout.app.storage.ActivityEntry
import com.runout.app.storage.ActivityKind
import com.runout.app.storage.LocalRunoutStorage
import com.runout.app.storage.DefaultPlanLength
import com.runout.app.storage.NextButtonMode
import com.runout.app.storage.RunoutStorage
import com.runout.app.storage.SetupPreferencesStore
import com.runout.app.storage.currentEpochMillis
import com.runout.app.storage.db.dto.ShotAttemptPayloads
import com.runout.app.storage.SavedSetupPreferences
import com.runout.app.storage.SavedWorkingTable
import com.runout.app.storage.TableFeedback
import com.runout.app.storage.TableSizePreset
import com.runout.app.storage.isTermsAcceptanceCurrent
import com.runout.app.storage.loadPathChipPosition
import com.runout.app.storage.loadWorkingTable
import com.runout.app.storage.rememberRunoutStorage
import com.runout.app.storage.rememberSetupPreferencesStore
import com.runout.app.storage.savePathChipPosition
import com.runout.app.storage.saveWorkingTable
import com.runout.app.tools.EightBallWalkthrough
import com.runout.app.tools.InteractiveTutorial
import com.runout.app.tools.TutorialsAndDrillsCatalog
import com.runout.app.ui.AppDisplayMode
import com.runout.app.ui.skillLevelName
import com.runout.app.ui.AssumedSurfaceControlCard
import com.runout.app.ui.BallNumberBadge
import com.runout.app.ui.CalibrationScreen
import com.runout.app.ui.ChooseStopControls
import com.runout.app.ui.ChooseStopOverlay
import com.runout.app.ui.ChosenStopUi
import com.runout.app.ui.CollapsibleSectionCard
import com.runout.app.ui.CueBallHitGuide
import com.runout.app.ui.CueBallSandboxPanel
import com.runout.app.ui.CueTipSelectorCanvas
import com.runout.app.ui.DefaultsScreen
import com.runout.app.ui.TABLE_FEEDBACK_TITLE
import com.runout.app.ui.TABLE_MARGIN
import com.runout.app.ui.TableFeedbackSheet
import com.runout.app.ui.BALL_IN_HAND_BANNER_TEXT
import com.runout.app.ui.BALL_IN_HAND_CUE_BALL_DESCRIPTION
import com.runout.app.ui.BALL_IN_HAND_HINT_TEXT
import com.runout.app.ui.BallInHandCard
import com.runout.app.ui.BallInHandUi
import com.runout.app.ui.FoulCheckSheet
import com.runout.app.ui.TableUpdateBanner
import com.runout.app.ui.TableUpdateSheet
import com.runout.app.ui.TableUpdateUi
import com.runout.app.ui.ballInHandText
import com.runout.app.ui.shotRecordedMessage
import com.runout.app.ui.tableUpdateTitle
import com.runout.app.ui.DrillGuidePickerDialog
import com.runout.app.ui.DrillGuideScreen
import com.runout.app.ui.DrillGuideState
import com.runout.app.ui.DrillGuideTarget
import com.runout.app.ui.EditBallsSheet
import com.runout.app.ui.ExtrasAndToolsScreen
import com.runout.app.ui.FullscreenTableScreen
import com.runout.app.ui.GameAndTableSetupSheet
import com.runout.app.ui.GlossaryInfoButton
import com.runout.app.ui.MissLine
import com.runout.app.ui.MissLineRow
import com.runout.app.ui.MissLineWording
import com.runout.app.ui.HomeLandingScreen
import com.runout.app.ui.LearnHubScreen
import com.runout.app.ui.LearnSubTab
import com.runout.app.ui.PathChipPosition
import com.runout.app.ui.PlayerStatsScreen
import com.runout.app.ui.PracticeStagesSheet
import com.runout.app.ui.PracticeStagesWording
import com.runout.app.ui.RatingPageState
import com.runout.app.ui.RunoutRatingScreen
import com.runout.app.ui.StagesSheetTarget
import com.runout.app.ui.LockLandscapeEffect
import com.runout.app.ui.OnboardingFlowScreen
import com.runout.app.ui.PhotoCaptureAndConfirmScreen
import com.runout.app.ui.PhotoScanMode
import com.runout.app.ui.PhotoReadStrip
import com.runout.app.ui.PlanBreakdownSheet
import com.runout.app.ui.PlanBreakdownState
import com.runout.app.ui.PlanBreakdownWording
import com.runout.app.ui.PlanChances
import com.runout.app.ui.PlanGlanceCard
import com.runout.app.ui.PlanGlanceState
import com.runout.app.ui.UnlockStatsSheet
import com.runout.app.ui.UnlockStatsWording
import com.runout.app.ui.LocalUnitSystem
import com.runout.app.ui.UnitSystem
import com.runout.app.ui.PlanLoading
import com.runout.app.ui.PlanWait
import com.runout.app.ui.rememberPlanLoading
import com.runout.app.ui.DeterminateLoader
import com.runout.app.ui.InlineLoader
import com.runout.app.ui.LoaderOrContent
import com.runout.app.ui.LoadingPhrases
import com.runout.app.ui.dimmedWhileUpdating
import com.runout.app.ui.fallbackChanceLine
import com.runout.app.ui.simulatedRunoutText
import com.runout.app.ui.ScanCorners
import com.runout.app.ui.PlayerProfileScreen
import com.runout.app.ui.PlanningHorizonOption
import com.runout.app.ui.HoldHint
import com.runout.app.ui.HoldHints
import com.runout.app.ui.PocketChooserHost
import com.runout.app.ui.PocketChooserOpen
import com.runout.app.ui.PocketSelectorStrip
import com.runout.app.ui.ShotChoiceUi
import com.runout.app.ui.ShotChoiceWording
import com.runout.app.ui.PoolTableCanvas
import com.runout.app.ui.QuickSpinSheet
import com.runout.app.ui.RulesAndFaqScreen
import com.runout.app.ui.resolveDrillGuideTarget
import com.runout.app.ui.RunoutColors
import com.runout.app.ui.RunoutDarkColorScheme
import com.runout.app.ui.RunoutIcon
import com.runout.app.ui.RunoutSectionHeader
import com.runout.app.ui.RunoutSpacing
import com.runout.app.ui.RunoutVectorIcon
import com.runout.app.ui.SampleLayouts
import com.runout.app.ui.SampleScenario
import com.runout.app.ui.ShotOptionsSheet
import com.runout.app.ui.ShotDifficultyPairRow
import com.runout.app.ui.SimpleProTogglePill
import com.runout.app.ui.StepPlaybackControlBar
import com.runout.app.ui.ToolFocusDestination
import com.runout.app.ui.TutorialDetailPlayerScreen
import com.runout.app.ui.YourStopBlock
import com.runout.app.ui.YourStopSheet
import com.runout.app.ui.chooseStopOverlayFor
import com.runout.app.ui.cueStopHandleSpot
import com.runout.app.ui.WalkthroughDetailPlayerScreen
import com.runout.app.ui.ballBaseColor
import com.runout.app.ui.computeShotTightness
import com.runout.app.ui.notPlayableAsSetWording
import com.runout.app.ui.rememberMissLineAnnouncement
import com.runout.app.ui.formatSpeedReadout
import com.runout.app.ui.shotTightnessLabel
import com.runout.app.ui.solvedTip
import com.runout.app.ui.spinColor
import com.runout.app.version.AppVersion
import com.runout.app.version.WhatsNewScreen
import com.runout.engine.math.Vec2
import com.runout.engine.profile.AimErrorEstimator
import com.runout.engine.profile.FoulKind
import com.runout.engine.profile.MissReason
import com.runout.engine.model.AssumedSurfacePreset
import com.runout.engine.model.Ball
import com.runout.engine.model.BallSetProfile
import com.runout.engine.model.ClothParams
import com.runout.engine.model.EightBallGroup
import com.runout.engine.model.ExperienceLevel
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.GameType
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.PocketId
import com.runout.engine.model.PocketPreset
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.CueBallSpinPreset
import com.runout.engine.physics.PHYSICS_VERSION
import com.runout.engine.physics.SpinPhysics
import com.runout.engine.physics.TipOffset
import com.runout.engine.planner.AdvanceRefusal
import com.runout.engine.planner.FallbackAdvice
import com.runout.engine.planner.FallbackKind
import com.runout.engine.planner.MultiShotPlanner
import com.runout.engine.planner.PlannedShotStep
import com.runout.engine.planner.PlanningPauseReason
import com.runout.engine.planner.PlanningReadinessResult
import com.runout.engine.planner.PlanningReadinessValidator
import com.runout.engine.planner.ProblemBallReason
import com.runout.engine.planner.RollingPlanState
import com.runout.engine.planner.RollingRunoutPlanner
import com.runout.engine.planner.RunoutPlan
import com.runout.engine.planner.ShotRecommendation
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.round
import kotlin.math.roundToInt
import com.runout.engine.calibration.SavedTableProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

private val PLANNER_SURFACE_PRESET_LABELS: Map<AssumedSurfacePreset, String> = mapOf(
    AssumedSurfacePreset.PRO_BROADCAST_FAST to "Pro Fast",
    AssumedSurfacePreset.STANDARD_POOL_HALL to "Standard",
    AssumedSurfacePreset.SLOW_BAR_BOX_HEAVY to "Slow Bar",
    AssumedSurfacePreset.SNOOKER_DIRECTIONAL to "Snooker",
)

internal const val MAKE_POSITION_RUNOUT_TERM: String = "Make, Position & Run-Out"

/** The glossary text for the three percentages. The last sentence says what Run-Out % and Next N shots % include. */
internal const val MAKE_POSITION_RUNOUT_EXPLANATION: String =
    "Make % is your chance to pot this ball. Position % is how easily the cue ball lands cleanly in shape for the " +
        "next shot. Run-Out % and Next N shots % are the chance of making every shot shown and holding position " +
        "between them."

private const val SAFER_OPTION_TITLE: String = "A Safer Option"

private data class TipQuickPreset(
    val label: String,
    val tip: TipOffset?,
)

private val TIP_QUICK_PRESETS = listOf(
    TipQuickPreset("Auto Spin", null),
    TipQuickPreset("Center", TipOffset(sideRatio = 0.0, verticalRatio = 0.0)),
    TipQuickPreset("Touch Low", TipOffset(sideRatio = 0.0, verticalRatio = -0.14)),
    TipQuickPreset("Ctrl Follow", TipOffset(sideRatio = 0.0, verticalRatio = 0.20)),
    TipQuickPreset("Firm Follow", TipOffset(sideRatio = 0.0, verticalRatio = 0.35)),
    TipQuickPreset("Ctrl Draw", TipOffset(sideRatio = 0.0, verticalRatio = -0.25)),
    TipQuickPreset("Max Draw", TipOffset(sideRatio = 0.0, verticalRatio = -0.44)),
    TipQuickPreset("1/2 Left", TipOffset(sideRatio = -0.18, verticalRatio = 0.0)),
    TipQuickPreset("1/2 Right", TipOffset(sideRatio = 0.18, verticalRatio = 0.0)),
    TipQuickPreset("Follow + Left", TipOffset(sideRatio = -0.18, verticalRatio = 0.22)),
    TipQuickPreset("Follow + Right", TipOffset(sideRatio = 0.18, verticalRatio = 0.22)),
    TipQuickPreset("Draw + Left", TipOffset(sideRatio = -0.18, verticalRatio = -0.24)),
    TipQuickPreset("Draw + Right", TipOffset(sideRatio = 0.18, verticalRatio = -0.24)),
)

/** What the Played sheet holds while it is open: the shot that was played and the player's answers so far. */
private data class PlayedSheetState(
    val step: PlannedShotStep,
    val layoutBefore: TableLayout,
    val rulesBefore: GameRulesState,
    val made: Boolean? = null,
    val missReason: MissReason? = null,
    val foul: FoulKind? = null,
)

/**
 * What the foul check holds while it is open: [update] is the finished update that waits to be recorded, with the foul the
 * check starts from already chosen in it (the player's, or the one the table points to); [evidence] is what the table
 * shows; [viaPhoto] says the update came from the photo scan, which the check returns to and which Record shot leaves.
 */
private data class FoulCheckState(
    val update: TableUpdateSession,
    val evidence: FoulEvidence,
    val viaPhoto: Boolean,
)

/**
 * What the table feedback sheet holds while it is open: the saved table the feedback is about (`null` when the table in
 * use has none yet, so the sheet asks for a name) and the last feedback saved for it.
 */
private data class FeedbackSheetState(
    val profile: SavedTableProfile?,
    val latest: TableFeedback?,
)

/** The question a photo shared to Runout raises while a shot is being recorded (the Played sheet or the table update). */
internal const val SHARED_PHOTO_DIALOG_TITLE: String = "Start a new table from this photo?"

internal const val SHARED_PHOTO_DIALOG_TEXT: String =
    "You are recording a shot. Starting a new table from this photo cancels that, and the shot is not recorded."

internal const val SHARED_PHOTO_START_LABEL: String = "Start"
internal const val SHARED_PHOTO_CANCEL_LABEL: String = "Cancel"

/** How long the working table waits after its last change before it is written. */
private const val WORKING_TABLE_WRITE_DELAY_MS: Long = 500L

/** The working table as last written to the device, so an unchanged one is not written again. */
private class WorkingTableWritten(var value: SavedWorkingTable?)

/** Runs [block] off the main thread and drops a failure: for a note kept on the device that nothing else depends on. */
private suspend fun storeQuietly(block: suspend () -> Unit) {
    try {
        withContext(Dispatchers.Default) { block() }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        // The note is lost; the player's own action went ahead.
    }
}

/**
 * @param incomingPhotos Where the platform leaves a photo another app shared with Runout, if it can receive them.
 */
/** The words of the side menu's link to What's New, at the end of its version line. */
internal const val WHATS_NEW_LINK: String = "What's New"

@Composable
fun App(incomingPhotos: IncomingPhotoInbox? = null) {
    AppContent(
        setupStore = rememberSetupPreferencesStore(),
        runoutStorage = rememberRunoutStorage(),
        incomingPhotos = incomingPhotos,
    )
}

/**
 * The app on the given preferences and storage: [App] with the device's own, and the tests with in-memory ones.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppContent(
    setupStore: SetupPreferencesStore,
    runoutStorage: RunoutStorage,
    incomingPhotos: IncomingPhotoInbox? = null,
    planSessionFactory: () -> RollingPlanSession = ::RollingPlanSession,
) {
    val scenarios = remember { SampleLayouts.all }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val initialSavedSetup = remember(setupStore) { setupStore.load() }
    // The stored preferences as last saved; each save changes the fields it owns and keeps the rest.
    var storedPrefs by remember { mutableStateOf(initialSavedSetup ?: SavedSetupPreferences()) }
    val initialRulesState = initialSavedSetup?.toRulesState() ?: scenarios[0].rulesState
    val initialPresetIdx = initialSavedSetup?.let { saved ->
        scenarios.indexOfFirst { it.rulesState.gameType == saved.gameType }.takeIf { it >= 0 }
    } ?: 0
    val initialBaseScenario = scenarios[initialPresetIdx]

    var termsAccepted by remember(setupStore) {
        mutableStateOf(isTermsAcceptanceCurrent(setupStore.loadAcceptedTermsVersion(), LegalConfig.TERMS_VERSION))
    }
    var showOnboarding by remember { mutableStateOf(initialSavedSetup?.hasCompletedSetup != true) }
    var lastPrimaryTab by remember { mutableStateOf(PrimaryTab.HOME) }
    var activeRoute by remember { mutableStateOf<ActiveRoute>(ActiveRoute.MainTab(PrimaryTab.HOME)) }
    var learnSubTab by remember { mutableStateOf(LearnSubTab.WALKTHROUGHS) }
    // A drill the training plan sent the player to; the Drills tab marks it and brings it into view.
    var focusedDrillId by remember { mutableStateOf<String?>(null) }
    var displayMode by remember { mutableStateOf(initialSavedSetup?.displayMode ?: AppDisplayMode.SIMPLE) }
    // The table the person was working on when the app last closed, if one was kept (see SavedWorkingTable). Home
    // offers to pick it up again, so a restored table counts as an active session.
    val restoredWorkingTable = remember(setupStore) { setupStore.loadWorkingTable() }
    // Where the person left the path-physics chip on the table; one place for the Plan screen and fullscreen.
    var pathChipPosition by remember(setupStore) {
        mutableStateOf(setupStore.loadPathChipPosition() ?: PathChipPosition.Default)
    }
    var hasActiveSession by remember { mutableStateOf(restoredWorkingTable != null) }

    // The balls, rules, table and active calibration profile live in one place; every change to them is one of the
    // named operations of TableSession. The values below are for drawing; handlers read and write `tableSession`.
    var tableSession by remember {
        mutableStateOf(
            restoredWorkingTable?.let(TableSession::restore)
                ?: TableSession.initial(
                    index = initialPresetIdx,
                    scenario = initialBaseScenario,
                    rules = initialRulesState,
                    spec = initialSavedSetup?.tableSizePreset?.toTableSpec(),
                ),
        )
    }
    val currentLayout = tableSession.layout
    val rulesState = tableSession.rules
    val activeTableProfileId = tableSession.activeProfileId
    val selectedPresetIndex = tableSession.presetIndex
    var playerProfile by remember {
        mutableStateOf(initialSavedSetup?.toPlayerProfile() ?: PlayerProfile())
    }
    var ballSetProfile by remember {
        mutableStateOf(initialSavedSetup?.toBallSetProfile() ?: BallSetProfile.standardPool())
    }
    val sampleTableProfiles = remember { SampleCalibrationSessions.defaultSavedProfiles() }
    // `null` until the saved tables have been read: the lists that show them say so instead of looking empty.
    val persistedTableProfilesRead by runoutStorage.tableProfiles.observeAll().collectAsState(initial = null)
    val tablesLoading = persistedTableProfilesRead == null
    val persistedTableProfiles = persistedTableProfilesRead.orEmpty()
    val sampleTableProfileIds = remember(sampleTableProfiles, persistedTableProfiles) {
        val persistedIds = persistedTableProfiles.map { it.id }.toSet()
        sampleTableProfiles.map { it.id }.filter { it !in persistedIds }.toSet()
    }
    val savedTableProfiles = remember(persistedTableProfiles, sampleTableProfiles) {
        val persistedIds = persistedTableProfiles.map { it.id }.toSet()
        persistedTableProfiles + sampleTableProfiles.filter { it.id !in persistedIds }
    }

    // The player's own numbers are worked out in memory from the recorded shots; nothing of them is stored.
    val playerStats = remember(runoutStorage, scope) {
        PlayerStatsState(
            history = runoutStorage.shotHistory,
            feedback = runoutStorage.tableFeedback,
            scope = scope,
            drills = TutorialsAndDrillsCatalog.allDrills().map { it.toTrainingDrill() },
            ratingState = runoutStorage.ratingState,
        )
    }
    DisposableEffect(playerStats) {
        playerStats.start()
        onDispose { playerStats.stop() }
    }
    LaunchedEffect(playerStats, persistedTableProfiles, playerProfile.aimErrorStdRad, playerProfile.shaftType) {
        playerStats.updateInputs(
            StatsInputs(
                tables = persistedTableProfiles,
                questionnaireAimErrorStdRad = playerProfile.aimErrorStdRad,
                shaftType = playerProfile.shaftType,
            ),
        )
    }
    val playerStatsUi by playerStats.state.collectAsState()

    // The practice stage and the XP behind it: worked out from what is stored and added to a running total that only grows
    // (see PracticeProgressState). The milestones read the statistics' own counts of shots the aim fit used.
    val fitCounts = remember(playerStats, scope) {
        playerStats.state
            .map { if (it.loaded) FitCounts(it.unlock.shots, it.unlock.halfBallOrThinnerShots) else null }
            .distinctUntilChanged()
            .stateIn(scope, SharingStarted.Eagerly, null)
    }
    val stageMemory = remember(setupStore) {
        object : StageMemory {
            override fun load(): StoredStage? = StoredStage.decode(setupStore.loadPracticeStageText())

            override fun save(stage: StoredStage) = setupStore.savePracticeStageText(stage.encode())
        }
    }
    val practiceProgress = remember(runoutStorage, stageMemory, fitCounts, scope) {
        PracticeProgressState(storage = runoutStorage, memory = stageMemory, scope = scope, fitCounts = fitCounts)
    }
    DisposableEffect(practiceProgress) {
        practiceProgress.start()
        onDispose { practiceProgress.stop() }
    }
    val progressUi by practiceProgress.state.collectAsState()

    // Plans use the player's own aim only when the setting is on and a fit of all recorded shots exists. The fit is asked
    // for from here, so it exists without the stats screen being open; the questions' profile stays what the stats start
    // from, so the fit never feeds on itself. Asking is not undone when the setting goes off: the fit is then only
    // ignored, and it is worked out once per change of the records either way.
    val useMyStats = storedPrefs.useMyStats
    // The player's own series on the plan card needs the same fit, once their stats are unlocked.
    val statsUnlock = playerStatsUi.unlock
    LaunchedEffect(playerStats, useMyStats, statsUnlock.unlocked) {
        if (useMyStats || statsUnlock.unlocked) playerStats.requestAimFit()
    }
    // The profile is a value, so the plan below starts again once per real change of it (a new fit, the setting
    // toggled, a new setup answer) and not on every recomposition.
    val planProfile = rememberPlanProfile(playerProfile, useMyStats, playerStatsUi.planFit)
    // Speed advice follows the saved table in use; a table that was never saved, or another table's tendency, gives none.
    val speedAdvice = SpeedAdvice.forActiveTable(
        enabled = storedPrefs.speedAdvice,
        activeTableId = activeTableProfileId,
        speedByTable = playerStatsUi.speedByTable,
    )

    var selectedHorizon by remember {
        mutableStateOf(
            restoredWorkingTable?.planLength
                ?: initialSavedSetup?.toPlanningHorizon()
                ?: PlanningHorizonOption.THREE_BALL,
        )
    }

    // Keeping the table in use. The table is written a moment after it last changed, and at once when the app goes to
    // the background, which is the last the app can count on before the system ends it. Without a session there is
    // nothing to keep, so Reset (which ends the session) also removes what was stored, and its Undo writes it again.
    // The function reads the state holders when it runs, so the stop callback never sees an older table.
    fun workingTableToKeep(): SavedWorkingTable? {
        if (!hasActiveSession) return null
        // Only a plan length that differs from the person's default is part of the table: the default can change later.
        val defaultLength = storedPrefs.toPlanningHorizon()
        return tableSession.toSavedWorkingTable(planLength = selectedHorizon.takeIf { it != defaultLength })
    }
    val workingTableWritten = remember(setupStore) { WorkingTableWritten(restoredWorkingTable) }
    fun writeWorkingTable() {
        val toKeep = workingTableToKeep()
        if (toKeep == workingTableWritten.value) return
        setupStore.saveWorkingTable(toKeep)
        workingTableWritten.value = toKeep
    }
    // Reading it here, in composition, is what restarts the wait below when the table, the session or the plan length
    // changes; a drag that moves a ball many times a second writes once, after it settles.
    val workingTableNow = workingTableToKeep()
    LaunchedEffect(setupStore, workingTableNow) {
        delay(WORKING_TABLE_WRITE_DELAY_MS)
        writeWorkingTable()
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, setupStore) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) writeWorkingTable()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // The saved table the working table was set from may have been deleted since; then it is not active any more.
    // Saved tables load after the first frame, so this waits for the stored list instead of reading the empty start value.
    LaunchedEffect(runoutStorage, restoredWorkingTable) {
        val restoredId = restoredWorkingTable?.activeProfileId ?: return@LaunchedEffect
        val stored = runoutStorage.tableProfiles.observeAll().first()
        val exists = stored.any { it.id == restoredId } || sampleTableProfiles.any { it.id == restoredId }
        if (!exists && tableSession.activeProfileId == restoredId) tableSession = tableSession.clearProfile()
    }
    var showHeatZone by remember { mutableStateOf(false) }
    var showLandingCloud by remember { mutableStateOf(true) }
    var visibleSpins by remember {
        mutableStateOf(
            setOf(
                CueBallSpinPreset.STUN,
                CueBallSpinPreset.FOLLOW,
                CueBallSpinPreset.DRAW,
            ),
        )
    }

    var showGameSetupSheet by remember { mutableStateOf(false) }
    var showEditBallsSheet by remember { mutableStateOf(false) }
    var showShotOptionsSheet by remember { mutableStateOf(false) }
    var showQuickSpinSheet by remember { mutableStateOf(false) }
    var showPlanOverflowMenu by remember { mutableStateOf(false) }
    // The plan breakdown, and the sheet that says how to unlock the player's own figures.
    var showPlanBreakdown by remember { mutableStateOf(false) }
    var showUnlockSheet by remember { mutableStateOf(false) }
    // The Practice stages sheet opened from My Stats, and whether a recorded shot's snackbar is still to come (a stage it
    // brings is said in that snackbar and not in one of its own).
    var stagesSheet by remember { mutableStateOf<StagesSheetTarget?>(null) }
    var shotSaving by remember { mutableStateOf(false) }
    // Choosing another shot: the pocket chooser that is open (and where its pocket is on the canvas), whether the breakdown's
    // Other shots block is showing, and what a screen reader says once after a choice.
    var pocketChooser by remember { mutableStateOf<PocketChooserOpen?>(null) }
    var otherShotsShown by remember { mutableStateOf(false) }
    var shotChoiceAnnouncement by remember { mutableStateOf<String?>(null) }
    var showResetConfirmDialog by remember { mutableStateOf(false) }
    // The drill guide's photo and corners live only in this holder; leaving the route drops them.
    val drillGuideState = remember { DrillGuideState() }
    var showDrillGuidePicker by remember { mutableStateOf(false) }
    val guideDrills = remember { TutorialsAndDrillsCatalog.allDrills() }
    var showPrivacyDialog by remember { mutableStateOf(false) }

    var selectedShotIndex by remember { mutableIntStateOf(0) }

    var isDraggingBall by remember { mutableStateOf(false) }
    var showCueSandboxPanel by remember { mutableStateOf(false) }
    var showAllStepsOverlay by remember { mutableStateOf(false) }
    var isFullscreenTable by remember { mutableStateOf(false) }
    var dismissAutoLandscape by remember { mutableStateOf(false) }

    // The rolling plan: accepted shots, the window from the focus and the edit on the focused shot. Changing the
    // token plans again from the current table even when nothing else changed (a preset or photo loaded twice).
    val planSession = remember { planSessionFactory() }
    var planRestartToken by remember { mutableIntStateOf(0) }
    // The simulated run-out rate (Pro, on demand): it belongs to the table it was started on.
    val runoutSimulation = remember { RunoutSimulationSession() }

    // Updating the table after a played shot: the sheet that asks what happened, then the working table the player
    // drags the balls on. The plan and the table session stay as they were until Done.
    var playedSheet by remember { mutableStateOf<PlayedSheetState?>(null) }
    var tableUpdate by remember { mutableStateOf<TableUpdateSession?>(null) }
    // The foul check: the sheet that opens again before a shot is recorded when the table shows a foul the player has not chosen.
    var foulCheck by remember { mutableStateOf<FoulCheckState?>(null) }
    // After a recorded foul the run is over and the opponent has ball in hand: the table the foul left, and while the cue ball
    // is being placed, the table with the cue ball the player is moving. The state only holds while the table in use is still
    // the table it describes, so a ball moved, a reset or a new table anywhere else ends it.
    var ballInHandState by remember { mutableStateOf<BallInHandState?>(null) }
    var ballPlacement by remember { mutableStateOf<BallInHandPlacement?>(null) }
    val ballInHand = ballInHandState?.takeIf { it.isFor(currentLayout, rulesState) }
    // The table feedback sheet ("How does this table play?"), open from the Plan menu, the Played sheet or a saved table.
    var feedbackSheet by remember { mutableStateOf<FeedbackSheetState?>(null) }
    // True while the photo scan is open to update the table (the working table above is what the photo is compared with).
    var photoUpdateActive by remember { mutableStateOf(false) }
    // The corners and photo size of the last accepted scan; memory only. A photo of the same size starts with them.
    var lastScanCorners by remember { mutableStateOf<ScanCorners?>(null) }
    // A photo shared to Runout, read into memory, for the scan to start with; it lasts while that scan is open. Each
    // photo opens the scan afresh (the key), so a scan that was already open does not keep what it showed before.
    var sharedScanPhoto by remember { mutableStateOf<ImportedPhotoFrame?>(null) }
    var sharedScanKey by remember { mutableIntStateOf(0) }
    // The shared photo that waits for the answer to "Start a new table from this photo?" while a table update is going.
    var sharedPhotoChoice by remember { mutableStateOf<IncomingPhoto.Image?>(null) }
    val latestIncomingPhotos by rememberUpdatedState(incomingPhotos)
    // A shared photo is read in the background, up to 15 seconds; the strip under the app bar says so and offers Cancel.
    var sharedPhotoRead by remember { mutableStateOf<Job?>(null) }
    var sharedPhotoReads by remember { mutableIntStateOf(0) }
    var sharedPhotoStopped by remember { mutableStateOf(false) }
    LaunchedEffect(sharedPhotoStopped) {
        if (sharedPhotoStopped) {
            delay(SHARED_PHOTO_STOPPED_SHOWN_MS)
            sharedPhotoStopped = false
        }
    }

    val planningReadiness = remember(currentLayout, rulesState, ballSetProfile) {
        PlanningReadinessValidator.evaluate(
            layout = currentLayout,
            rulesState = rulesState,
            ballSet = ballSetProfile,
        )
    }

    LaunchedEffect(planSession) { planSession.run() }

    // A new table, rules, player or restart token plans again from the table; the horizon is not a key here, so a
    // change of horizon (below) keeps the accepted shots.
    LaunchedEffect(
        currentLayout,
        rulesState,
        planProfile,
        planRestartToken,
        planningReadiness.isReady,
        isDraggingBall,
        ballInHand != null,
    ) {
        if (!planningReadiness.isReady) {
            planSession.clear()
            return@LaunchedEffect
        }
        if (ballInHand != null) {
            // The run is over after a foul: nothing is planned until the cue ball is placed.
            planSession.clear()
            return@LaunchedEffect
        }
        if (isDraggingBall) {
            // Keep finger dragging at 60 fps and defer heavy multi-shot tree search until release.
            return@LaunchedEffect
        }
        if (tableUpdate != null) {
            // The player is placing the balls after a shot: the plan waits for Done (or goes on as it was after Cancel).
            return@LaunchedEffect
        }
        planSession.submit(
            PlanCommand.Restart(
                layout = currentLayout,
                rules = rulesState,
                profile = planProfile,
                horizon = selectedHorizon.horizonShots,
                deepAnalysis = selectedHorizon.deepAnalysis,
                fullRack = selectedHorizon.fullRack,
            ),
        )
    }

    LaunchedEffect(selectedHorizon) {
        planSession.setHorizon(selectedHorizon.horizonShots, selectedHorizon.deepAnalysis, selectedHorizon.fullRack)
    }

    // The plan on screen. After the table or the rules change it is hidden until the planner has caught up, so
    // lines never sit on a table they were not planned for; accepted shots that a waiting restart drops are hidden too
    // (see RollingPlanSession.planFor), so the table on screen is always the one a dragged ball starts from.
    val activeRolling: RollingPlanState? =
        if (planningReadiness.isReady && ballInHand == null) planSession.planFor(currentLayout, rulesState) else null

    // The handlers below are handed to screens as references (`::handleNextStep`). A reference to a local function
    // compares equal to every later one, whatever it captured, so a screen that keeps the first it was given (in
    // `rememberUpdatedState`, or in a modifier that is only updated when it changes) never sees a newer one. The
    // handlers therefore never use values of the composition that made them: they read the state holders when they run,
    // and what is only worked out during composition through the holders here, which every composition refreshes.
    val latestPlanningReady by rememberUpdatedState(planningReadiness.isReady && ballInHand == null)
    val latestPlanProfile by rememberUpdatedState(planProfile)
    val latestSampleTableProfileIds by rememberUpdatedState(sampleTableProfileIds)

    /** The plan on screen as it is now (the rule of `activeRolling`), for a handler that runs later. */
    fun planOnScreen(): RollingPlanState? =
        if (latestPlanningReady) planSession.planFor(tableSession.layout, tableSession.rules) else null

    val isPlanning = planningReadiness.isReady && ballInHand == null && !isDraggingBall &&
        (planSession.isBusy || (activeRolling == null && !planSession.hasFailed))
    val planError = if (planningReadiness.isReady && planSession.hasFailed && !planSession.isBusy) {
        RollingPlanSession.PLAN_FAILED_MESSAGE
    } else {
        null
    }
    val displayedLayout = tableUpdate?.layout ?: ballPlacement?.layout ?: activeRolling?.focusLayout ?: currentLayout
    val rankedShots = if (activeRolling != null) planSession.rankedShots else emptyList()
    // Advice beside a weak pot, or for a table with no direct pot; hidden while the planner is catching up, like the plan.
    val fallbackAdvice = if (activeRolling != null && !planSession.isBusy) planSession.fallbackAdvice else null
    // The run-out chance of the plan on screen; the session drops it when the table changes.
    val planChances = PlanChances(
        runoutEstimate = if (activeRolling != null) planSession.runoutEstimate else null,
        showRunoutChance = storedPrefs.showRunoutChance,
        showSafetyChance = storedPrefs.showSafetyChance,
        displayMode = displayMode,
    )

    // The figures behind the plan-at-a-glance card and the breakdown: the plan played with the setup profile (the level) and,
    // once the stats are unlocked and their fit is in, with the player's own aim. Worked out in the background, one part
    // at a time; the plan's own figures stand in at once where the plan was planned with the same profile.
    val youProfile = remember(playerProfile, statsUnlock.unlocked, playerStatsUi.planFit) {
        playerStatsUi.planFit?.takeIf { statsUnlock.unlocked }?.let { effectivePlayerProfile(playerProfile, true, it) }
    }
    val planFigures = rememberPlanFigures(
        plan = activeRolling,
        estimate = planChances.runoutEstimate,
        levelProfile = playerProfile,
        youProfile = youProfile,
        wantsYou = statsUnlock.unlocked,
    )
    // The figures of the last plan stay on the card, dimmed, while the table is planned again.
    var lastFigures by remember { mutableStateOf<PlanFigures?>(null) }
    LaunchedEffect(planFigures) { if (planFigures != null) lastFigures = planFigures }
    val glanceVisible = planningReadiness.isReady && ballInHand == null && tableUpdate == null && planError == null &&
        !(fallbackAdvice != null && activeRolling?.window == null) && activeRolling?.isRackComplete != true &&
        (activeRolling?.window?.steps?.isNotEmpty() == true || isPlanning || isDraggingBall)
    // The breakdown goes with the card: it closes by itself when the card would be hidden.
    LaunchedEffect(glanceVisible) { if (!glanceVisible) showPlanBreakdown = false }

    // Any change of table, rules, player or mode ends a simulation that is running and forgets its result.
    LaunchedEffect(activeRolling?.focusLayout, activeRolling?.focusRules, activeRolling?.profile, displayMode) {
        runoutSimulation.cancel()
    }
    DisposableEffect(runoutSimulation) {
        onDispose { runoutSimulation.cancel() }
    }
    val simulateRunout: () -> Unit = {
        val focus = activeRolling
        if (focus != null && !planSession.isBusy && !focus.isRackComplete) {
            runoutSimulation.start(scope, focus.focusLayout, focus.focusRules, focus.profile)
        }
    }

    // What the user has chosen on the focused shot, as the controls show it. "Reset step" and the sandbox panel's reset both
    // follow the planner's own word on whether the focused step is an edit.
    val editedOverride = if (activeRolling != null) planSession.editedOverride else null
    val editedTip = editedOverride?.tip
    val editedSpeedUnits = editedOverride?.speedUnits
    val editedPocket = editedOverride?.pocketId
    val editedTargetBall = editedOverride?.targetBallNumber
    val hasSandboxOverrides = activeRolling?.showsFocusEdit == true
    // What the planner picks at the focus when nothing is forced, for the default markers.
    val plannerPick = activeRolling?.defaultFocusStep

    val isUpdatingTable = tableUpdate != null || ballInHand != null
    val playablePockets = remember(displayedLayout, activeRolling?.focusRules, rulesState, planningReadiness.isReady, isUpdatingTable) {
        if (!planningReadiness.isReady || isUpdatingTable) {
            emptyList()
        } else {
            val focusRules = activeRolling?.focusRules ?: rulesState
            val legalTargets = focusRules.legalTargetBalls(displayedLayout)
            val validSet = legalTargets
                .flatMap { ball -> MultiShotPlanner.playablePocketsForTarget(displayedLayout, ball) }
                .toSet()
            PocketId.entries.filter { it in validSet }
        }
    }

    // The shots on offer at the focus (another ball or pocket instead of the planner's pick). The list lights up the pockets
    // at once; the planner's figures for the ones a chooser or the breakdown shows are worked out in the background.
    val openChooserPocket = pocketChooser?.pocket
    val choiceDemand = when {
        otherShotsShown && showPlanBreakdown -> ChoiceDemand.All
        openChooserPocket != null -> ChoiceDemand.Pocket(openChooserPocket)
        else -> ChoiceDemand.None
    }
    val shotChoices = rememberShotChoices(
        plan = if (isUpdatingTable || activeRoute != ActiveRoute.MainTab(PrimaryTab.PLAN)) null else activeRolling,
        demand = choiceDemand,
        wantsRunout = displayMode == AppDisplayMode.PRO,
        planRunout = planChances.runoutEstimate,
    )
    // A chooser belongs to the table it was opened on: another table, the breakdown opening or a ball being moved closes it.
    val chooserTable = activeRolling?.let { Triple(it.focusLayout, it.focusRules, it.focusIndex) }
    LaunchedEffect(chooserTable, showPlanBreakdown, isUpdatingTable) { pocketChooser = null }

    val safeShotIndex = selectedShotIndex.coerceIn(0, (rankedShots.size - 1).coerceAtLeast(0))
    val selectedShot = rankedShots.getOrNull(safeShotIndex)

    // What the drill guide draws for "Set up on my table": the table of the focused step and its shot.
    val currentPlanGuideTarget = DrillGuideTarget(
        title = "Current table",
        layout = displayedLayout,
        aim = activeRolling?.focusStep?.let { DrillGuideAim(it.targetBall.number, it.pocketId) }
            ?: selectedShot?.let { DrillGuideAim(it.targetBall.number, it.pocket.id) },
        cueTarget = activeRolling?.focusStep?.resultingLayout?.cueBall()?.position,
    )

    // "Played" replaces Next on the step bar when the player has chosen to record what they played.
    val recordsPlayedShots = storedPrefs.nextButtonMode == NextButtonMode.RECORD
    val plannedRestMarker = tableUpdate?.plannedCueRest

    // Choosing where the cue ball stops on the focused shot. A drag on the table's handle asks for nothing until the
    // finger lifts; the result belongs to the plan session, which clears it with a Reset, Next or a restart. The lambdas
    // read the session when they run, so a handler a screen keeps from an earlier composition still reaches it.
    var isDraggingStop by remember { mutableStateOf(false) }
    var showStopDetails by remember { mutableStateOf(false) }
    val chosenStop = if (activeRolling != null) planSession.chosenStop else null
    val choosingStop = planSession.isChoosingStop
    // What the planner is doing, in the loaders' words. Working out a chosen stop has its own line, so it is no wait here.
    val planWait = if (isPlanning && !(choosingStop && activeRolling != null)) {
        PlanWait.of(busy = true, planOnScreen = activeRolling != null, stepping = planSession.isStepping)
    } else {
        null
    }
    val planLoading = rememberPlanLoading(planWait)
    val glanceState = PlanGlanceState(
        figures = planFigures ?: lastFigures,
        experience = playerProfile.experienceLevel,
        simple = displayMode == AppDisplayMode.SIMPLE,
        showRunoutChance = storedPrefs.showRunoutChance,
        unlock = statsUnlock,
        loading = planLoading,
        stale = planFigures == null,
        doesNotWorkAsSet = activeRolling?.focusStep?.legalAsPlanned == false,
    )
    val stopUi = ChosenStopUi(
        result = chosenStop,
        isWorking = choosingStop,
        displayMode = displayMode,
        units = storedPrefs.unitSystem,
        onPickWay = { index -> planSession.pickCandidate(index) },
        onShowDetails = { showStopDetails = true },
    )
    val chooseStopControls = ChooseStopControls(
        handle = cueStopHandleSpot(
            plan = activeRolling,
            showAllSteps = showAllStepsOverlay,
            updatingTable = isUpdatingTable,
            draggingBall = isDraggingBall,
            replanning = planSession.isBusy && !choosingStop,
            planFailed = planSession.hasFailed,
        ),
        overlay = chooseStopOverlayFor(activeRolling, chosenStop, storedPrefs.unitSystem),
        ui = stopUi,
        isDragging = isDraggingStop,
        onDrag = { isDraggingStop = true },
        onReleased = { spot ->
            isDraggingStop = false
            planSession.chooseStop(spot)
        },
        onCancelled = { isDraggingStop = false },
    )
    val hasStopResult = chosenStop != null || choosingStop
    LaunchedEffect(hasStopResult) {
        // The sheet goes with the result.
        if (!hasStopResult) showStopDetails = false
    }

    fun navigateToTab(tab: PrimaryTab) {
        lastPrimaryTab = tab
        if (tab != PrimaryTab.PLAN) {
            isFullscreenTable = false
        }
        activeRoute = ActiveRoute.MainTab(tab)
    }

    fun navigateToSubRoute(route: ActiveRoute) {
        val current = activeRoute
        if (current is ActiveRoute.MainTab) {
            lastPrimaryTab = current.tab
        }
        isFullscreenTable = false
        activeRoute = route
    }

    /** Back to [route]: a tab through the tab bar's own path, anything else as it is. */
    fun goToRoute(route: ActiveRoute) {
        if (route is ActiveRoute.MainTab) navigateToTab(route.tab) else activeRoute = route
    }

    /** Opens the drill guide for [source] on the photo step with no photo. */
    fun openDrillGuide(source: DrillGuideSource) {
        drillGuideState.reset()
        navigateToSubRoute(ActiveRoute.DrillGuide(source))
    }

    /** Opens the Drills tab of Learn with the drill [drillId] marked and in view. */
    fun openDrillInLearn(drillId: String) {
        focusedDrillId = drillId
        learnSubTab = LearnSubTab.DRILLS
        navigateToTab(PrimaryTab.LEARN)
    }

    /**
     * A ball dragged on the table on screen (see [TableSession.moveBallOnScreen]). Everything is read when the ball
     * moves, from state holders, never from values of the composition that made this function: the table canvas keeps
     * the first reference to it that it was given (references to one local function compare equal whatever they
     * captured), so a captured plan would be the plan of whatever table was on screen when the canvas appeared.
     */
    fun handleMoveBall(ballId: Int, newPosition: Vec2) {
        // With ball in hand only the cue ball moves, on the placement; the table is left alone until Done.
        ballPlacement?.let { placement ->
            if (ballId == 0) ballPlacement = placement.moveCueBall(newPosition)
            return
        }
        // While the balls are placed after a shot the move belongs to the working table; the plan is left alone.
        tableUpdate?.let { update ->
            tableUpdate = update.moveBall(ballId, newPosition)
            return
        }
        // Moving a ball while a later shot is shown makes that table the new start of the plan; the group an
        // accepted 8-ball shot assigned stays with it.
        tableSession = tableSession.moveBallOnScreen(ballId, newPosition, planOnScreen())
        hasActiveSession = true
    }

    fun resetSandboxToPlanDefaults() {
        planSession.resetFocusedStep()
        selectedShotIndex = 0
    }

    fun handleUpdateSandboxTip(nextTip: TipOffset?) {
        if (planOnScreen() == null) return
        planSession.edit { it.copy(tip = nextTip) }
    }

    fun handleUpdateSandboxSpeed(nextUnits: Double?) {
        if (planOnScreen() == null) return
        val snapped = nextUnits?.let(PlayerProfile::snapSpeedUnits)
        planSession.edit { it.copy(speedUnits = snapped) }
        selectedShotIndex = 0
    }

    fun handleSelectPocket(pocket: PocketId?) {
        if (planOnScreen() == null) return
        planSession.edit { it.copy(pocketId = pocket) }
        selectedShotIndex = 0
    }

    /** Plays [choice] on the focused step instead of the shot there, as [chooseActionFor] says. */
    fun chooseShot(choice: ShotChoice, toggleSamePocket: Boolean = false) {
        val plan = planOnScreen() ?: return
        pocketChooser = null
        val action = chooseActionFor(plan, choice.shot, toggleSamePocket, planSession.editedOverride?.pocketId)
        when (action) {
            ChooseAction.None -> return
            ChooseAction.Reset -> planSession.resetFocusedStep()
            is ChooseAction.Pocket -> handleSelectPocket(action.pocketId)
            is ChooseAction.Pin -> planSession.edit { action.override }
        }
        selectedShotIndex = 0
        if (action != ChooseAction.Pocket(null)) shotChoiceAnnouncement = ShotChoiceWording.announcement(choice)
    }

    /**
     * A tap on a pocket of the table: nothing where no makable legal ball goes into it, the choice itself where one does,
     * the pocket chooser where two or more do. Reads the plan when it runs, from the planner's own list for that pocket.
     */
    fun handleTapPocket(pocket: PocketId, anchor: Offset) {
        val plan = planOnScreen() ?: return
        val here = ShotChoiceCalculator.quick(plan, pocket)
        when (here.size) {
            0 -> pocketChooser = null
            1 -> chooseShot(ShotChoice(here.single()), toggleSamePocket = true)
            else -> pocketChooser = PocketChooserOpen(pocket, anchor)
        }
    }

    val shotChoiceUi = ShotChoiceUi(
        choices = shotChoices,
        open = pocketChooser,
        pro = displayMode == AppDisplayMode.PRO,
        choosesBall = rulesState.gameType == GameType.EIGHT_BALL,
        ballSet = ballSetProfile,
        onTapPocket = ::handleTapPocket,
        onDismiss = { pocketChooser = null },
        onChoose = { choice -> chooseShot(choice) },
        onOtherShotsShown = { otherShotsShown = it },
    )

    fun handleToggleCueSandbox() {
        showCueSandboxPanel = !showCueSandboxPanel
    }

    fun handlePrevStep() {
        if (planOnScreen()?.canGoBack == true && !planSession.isBusy) {
            planSession.submit(PlanCommand.Back)
        }
    }

    fun handleNextStep() {
        // Busy covers the moment between a tap and the planner returning, so a quick second tap cannot accept twice.
        if (planOnScreen()?.canAdvance == true && !planSession.isBusy) {
            planSession.submit(PlanCommand.Advance)
        }
    }

    fun handleToggleAllStepsOverlay() {
        showAllStepsOverlay = !showAllStepsOverlay
    }

    fun performResetWithUndo() {
        val previousSession = tableSession
        val previousHasSession = hasActiveSession

        tableSession = previousSession.reset(scenarios[0])
        selectedShotIndex = 0
        planRestartToken += 1
        hasActiveSession = false

        scope.launch {
            val result = snackbarHostState.showSnackbar(
                message = "Table layout reset",
                actionLabel = "Undo",
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) {
                tableSession = previousSession
                hasActiveSession = previousHasSession
                planRestartToken += 1
            }
        }
    }

    fun persistSetupPreferences(
        hasCompletedSetup: Boolean = !showOnboarding,
        profile: PlayerProfile = playerProfile,
        ballSet: BallSetProfile = ballSetProfile,
        rules: GameRulesState = tableSession.rules,
        tableSpec: TableSpec = tableSession.table,
        mode: AppDisplayMode = displayMode,
        planLength: DefaultPlanLength? = storedPrefs.defaultPlanLength,
        nextButtonMode: NextButtonMode = storedPrefs.nextButtonMode,
        playedTipSeen: Boolean = storedPrefs.playedTipSeen,
        tableHintSeen: Boolean = storedPrefs.tableHintSeen,
        showRunoutChance: Boolean = storedPrefs.showRunoutChance,
        showSafetyChance: Boolean = storedPrefs.showSafetyChance,
        useMyStats: Boolean = storedPrefs.useMyStats,
        speedAdvice: Boolean = storedPrefs.speedAdvice,
        unitSystem: UnitSystem = storedPrefs.unitSystem,
    ) {
        val next = storedPrefs.copy(
            hasCompletedSetup = hasCompletedSetup,
            experienceLevel = profile.experienceLevel,
            shaftType = profile.shaftType,
            gameType = rules.gameType,
            useUkBlackball = ballSet.isUkBlackball,
            tableSizePreset = TableSizePreset.fromTableSpec(tableSpec),
            displayMode = mode,
            defaultPlanLength = planLength,
            nextButtonMode = nextButtonMode,
            playedTipSeen = playedTipSeen,
            tableHintSeen = tableHintSeen,
            showRunoutChance = showRunoutChance,
            showSafetyChance = showSafetyChance,
            useMyStats = useMyStats,
            speedAdvice = speedAdvice,
            unitSystem = unitSystem,
        )
        storedPrefs = next
        setupStore.save(next)
    }

    /** Balls added or taken off through the Edit Balls tray: on the working table while it is being placed, else on the session. */
    fun editBalls(edit: (TableLayout) -> TableLayout) {
        val update = tableUpdate
        if (update != null) {
            tableUpdate = update.editBalls(edit)
        } else {
            tableSession = tableSession.editBalls(edit)
            hasActiveSession = true
        }
    }

    /** The player used the table (dragged a ball, tapped the cue ball or a pocket): the hint line under it goes for good. */
    fun handleTableHintUsed() {
        if (!storedPrefs.tableHintSeen) persistSetupPreferences(tableHintSeen = true)
    }

    /** "Turn on Played" in the unlock sheet: the step bar's Next records what was played from now on. */
    fun handleTurnOnPlayed() {
        persistSetupPreferences(nextButtonMode = NextButtonMode.RECORD)
        scope.launch { snackbarHostState.showSnackbar(UnlockStatsWording.PLAYED_ON_MESSAGE) }
    }

    fun handlePlayed() {
        val focus = planOnScreen() ?: return
        val step = focus.focusStep ?: return
        if (planSession.isBusy || focus.isRackComplete || tableUpdate != null) return
        playedSheet = PlayedSheetState(step = step, layoutBefore = focus.focusLayout, rulesBefore = focus.focusRules)
        if (!storedPrefs.playedTipSeen) persistSetupPreferences(playedTipSeen = true)
    }

    fun startTableUpdate() {
        val sheet = playedSheet ?: return
        val made = sheet.made ?: return
        tableUpdate = TableUpdateSession.start(sheet.step, sheet.layoutBefore, sheet.rulesBefore, made, sheet.missReason, sheet.foul)
        playedSheet = null
    }

    /** The balls as they stopped are to be photographed: the scan opens on the working table the photo is compared with. */
    fun startPhotoUpdate() {
        val sheet = playedSheet ?: return
        val made = sheet.made ?: return
        tableUpdate = TableUpdateSession.start(sheet.step, sheet.layoutBefore, sheet.rulesBefore, made, sheet.missReason, sheet.foul)
        playedSheet = null
        photoUpdateActive = true
        navigateToSubRoute(ActiveRoute.PhotoScan)
    }

    fun skipPlayedShot() {
        // Exactly what Next does; nothing about the shot is recorded, only that one was skipped.
        playedSheet = null
        scope.launch { storeQuietly { runoutStorage.ratingState.addSkippedShot() } }
        handleNextStep()
    }

    /**
     * Notes in the activity log that the player did something the practice stages count: [kind], now, and for a lesson or
     * a calibration which one ([subject]). A failed write is dropped: the log is a convenience, never a reason to stop.
     */
    fun recordActivity(kind: ActivityKind, subject: String? = null) {
        val entry = ActivityEntry(kind = kind, atEpochMs = currentEpochMillis(), subject = subject)
        scope.launch { storeQuietly { runoutStorage.activityLog.add(entry) } }
    }

    @OptIn(ExperimentalUuidApi::class)
    fun completeTableUpdate(update: TableUpdateSession) {
        // A sample table is not stored, so a shot played on one is not tied to it.
        val tableId = tableSession.activeProfileId?.takeIf { it !in latestSampleTableProfileIds }
        // The first shot recorded from a start on a table names the rack; the shots after it keep that name.
        val rackId = tableSession.rackId ?: Uuid.random().toString()
        val result = update.finish(
            profile = latestPlanProfile,
            tableProfileId = tableId,
            id = Uuid.random().toString(),
            nowEpochMs = currentEpochMillis(),
            rackId = rackId,
        )
        tableUpdate = null
        foulCheck = null
        val foul = result.record.outcome.foul
        val aftermath = result.aftermath
        if (foul != null && aftermath != null) {
            // A foul ends the run: the table is where the balls stopped (the game ball put back when the rules say so), the
            // opponent has ball in hand and nothing is planned until the cue ball is placed.
            // The foul also ends the rack: what is played after the cue ball is placed starts the next one.
            val left = tableSession.afterPlayedShot(aftermath.layout, result.rulesAfter).endRack()
            tableSession = left
            ballInHandState = BallInHandState(foul, aftermath.copy(layout = left.layout), result.rulesAfter)
            ballPlacement = null
        } else {
            // The real table is the new start of the plan: the accepted shots are dropped when the planner restarts from it.
            tableSession = tableSession.afterPlayedShot(result.layoutAfter, result.rulesAfter).withRack(rackId)
        }
        hasActiveSession = true
        selectedShotIndex = 0
        planRestartToken += 1
        val stored = ShotAttemptPayloads.toStored(result.record)
        shotSaving = true
        scope.launch {
            val message: String
            try {
                val saved = try {
                    withContext(Dispatchers.Default) { runoutStorage.shotHistory.add(stored) }
                    true
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    false
                }
                val base = if (saved) {
                    shotRecordedMessage(displayMode, result.cueRestComparison, storedPrefs.unitSystem, foul)
                } else {
                    "Couldn't save the shot on this device"
                }
                // The stage this shot brought, if any, joins the shot's own message: "Shot recorded · Stage 5 reached".
                val reached = if (saved) {
                    try {
                        practiceProgress.syncAndTakeChange()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        null
                    }
                } else {
                    null
                }
                message = reached?.let { PracticeStagesWording.shotAndStage(base, it.stage) } ?: base
            } finally {
                shotSaving = false
            }
            snackbarHostState.showSnackbar(message = message, duration = SnackbarDuration.Short)
        }
    }

    /**
     * Done (or Use this table): records the shot at once, or opens the foul check first when the table shows a foul the
     * player has not chosen. Nothing is recorded until the check is answered.
     */
    fun requestRecording(update: TableUpdateSession, viaPhoto: Boolean) {
        val evidence = update.foulEvidence()
        if (evidence != null && update.foul != evidence.kind) {
            foulCheck = FoulCheckState(update.withFoul(update.foul ?: evidence.kind), evidence, viaPhoto)
            return
        }
        if (viaPhoto) photoUpdateActive = false
        completeTableUpdate(update)
        if (viaPhoto) navigateToTab(PrimaryTab.PLAN)
    }

    fun finishTableUpdate() {
        requestRecording(tableUpdate ?: return, viaPhoto = false)
    }

    /** Record shot in the foul check: the shot is recorded with the foul chosen there, and the photo scan, if any, is left. */
    fun recordAfterFoulCheck() {
        val check = foulCheck ?: return
        foulCheck = null
        if (check.viaPhoto) photoUpdateActive = false
        completeTableUpdate(check.update)
        if (check.viaPhoto) navigateToTab(PrimaryTab.PLAN)
    }

    /** Back to the table in the foul check: nothing is recorded, and the update goes on where it was. */
    fun closeFoulCheck() {
        foulCheck = null
    }

    /** Place the cue ball on the Ball in Hand card: the placement starts where the cue ball stopped (or on the head spot). */
    fun startPlacingCueBall() {
        val state = ballInHandState?.takeIf { it.isFor(tableSession.layout, tableSession.rules) } ?: return
        if (state.aftermath.rackLost) return
        ballPlacement = BallInHandPlacement.start(state.layout, state.aftermath.ballInHand)
    }

    /** Done while placing: the table with the cue ball where it was put is a new start of the plan, with no accepted shots. */
    fun finishPlacingCueBall() {
        val placement = ballPlacement ?: return
        val state = ballInHandState ?: return
        ballPlacement = null
        ballInHandState = null
        tableSession = tableSession.afterPlayedShot(placement.layout, state.rules)
        hasActiveSession = true
        selectedShotIndex = 0
        planRestartToken += 1
    }

    /** Cancel (or Back) while placing: back to the Ball in Hand card, with the cue ball as it was. */
    fun cancelPlacingCueBall() {
        ballPlacement = null
    }

    /**
     * Opens the table feedback sheet for [target], or for the saved table in use (a sample table is never changed, so a
     * sample counts as none). Not while the balls are being placed after a shot: the working table is not the session's.
     */
    fun openTableFeedback(target: SavedTableProfile? = null) {
        if (tableUpdate != null) {
            scope.launch { snackbarHostState.showSnackbar("Finish moving the balls first") }
            return
        }
        val profile = target ?: TableFeedbackEffects.profileInUse(
            savedTableProfiles,
            tableSession.activeProfileId,
            sampleTableProfileIds,
        )
        scope.launch {
            val latest = if (profile == null) {
                null
            } else {
                try {
                    withContext(Dispatchers.Default) { runoutStorage.tableFeedback.latestFor(profile.id) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    null
                }
            }
            feedbackSheet = FeedbackSheetState(profile, latest)
        }
    }

    /**
     * Saves what the player said about the table in [sheet]: the saved table (made from the table in use when it had
     * none) and the feedback go to the device, then, when that table is the one in use, the table takes the new values
     * and the plan starts again from it.
     */
    @OptIn(ExperimentalUuidApi::class)
    fun saveTableFeedback(sheet: FeedbackSheetState, choice: TableFeedbackChoice, name: String) {
        val profile = sheet.profile
        val inUse = profile == null || profile.id == tableSession.activeProfileId
        val save = TableFeedbackEffects.prepareSave(
            profile = profile,
            previous = sheet.latest,
            choice = choice,
            sessionTable = if (inUse) tableSession.table else null,
            newTableName = name,
            newProfileId = Uuid.random().toString(),
            feedbackId = Uuid.random().toString(),
            nowEpochMs = currentEpochMillis(),
        )
        feedbackSheet = null
        scope.launch {
            val saved = try {
                withContext(Dispatchers.Default) {
                    runoutStorage.tableProfiles.upsert(save.profile)
                    runoutStorage.tableFeedback.add(save.feedback)
                }
                true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                false
            }
            if (saved && inUse) {
                tableSession = tableSession.applyFeedback(save.profile, save.result.pocketPreset, save.result.hardShotLimitMps)
                hasActiveSession = true
                selectedShotIndex = 0
                planRestartToken += 1
            }
            snackbarHostState.showSnackbar(
                message = if (saved) "Table notes saved" else "Couldn't save the table notes on this device",
                duration = SnackbarDuration.Short,
            )
        }
    }

    /**
     * The checked table of the photo update continues the update exactly as Done does after dragging the balls;
     * [offTable] are the balls the player answered "Off the table" for.
     */
    fun finishPhotoUpdate(photoLayout: TableLayout, offTable: Set<Int>) {
        val update = tableUpdate ?: return
        requestRecording(update.withPhotoLayout(photoLayout, offTable), viaPhoto = true)
    }

    fun cancelTableUpdate() {
        tableUpdate = null
        foulCheck = null
        photoUpdateActive = false
        // The plan on screen is as it was. Only when something else changed the table meanwhile (the effect above
        // skipped its restart while the balls were being placed) is the plan restarted.
        if (planOnScreen() == null) planRestartToken += 1
    }

    // Leaving the scan any way but Use this table (Back, the drawer, a tab) cancels the update; nothing is recorded.
    LaunchedEffect(activeRoute, photoUpdateActive) {
        if (photoUpdateActive && activeRoute != ActiveRoute.PhotoScan) cancelTableUpdate()
    }

    /** Closes the sheets and dialogs that were open, so a photo that arrives from another app opens on a clear screen. */
    fun closeOverlaysForSharedPhoto() {
        showGameSetupSheet = false
        showEditBallsSheet = false
        showShotOptionsSheet = false
        showQuickSpinSheet = false
        showDrillGuidePicker = false
        showResetConfirmDialog = false
        playedSheet = null
        foulCheck = null
        feedbackSheet = null
        if (drawerState.isOpen) scope.launch { drawerState.close() }
    }

    /**
     * True while the player is recording a shot: the Played sheet is open (before Move balls or Take a photo), or the
     * balls are being moved or photographed. A shared photo asks before it takes the player away from that.
     */
    fun isRecordingAShot(): Boolean = tableUpdate != null || playedSheet != null

    /** Gives up reading the shared photo: the player stays where they were and is told "Stopped", not given a message. */
    fun cancelSharedPhotoRead() {
        sharedPhotoRead?.cancel()
        sharedPhotoRead = null
        sharedPhotoStopped = true
    }

    /**
     * Reads the shared [photo] and opens the photo scan on it as a new table, at the check step, as a gallery import
     * does. The table in use changes only when the player confirms the scan. A photo that cannot be read, or not in
     * time, leaves the screen as it is and says so. A shot being recorded is asked about first, unless [cancelUpdate]
     * says the player has answered Start: then it ends without recording once the photo is read, never before.
     */
    fun openSharedPhoto(photo: IncomingPhoto.Image, cancelUpdate: Boolean) {
        val reader = latestIncomingPhotos?.reader ?: return
        // The newest photo replaces one that is still being read.
        sharedPhotoRead?.cancel()
        sharedPhotoStopped = false
        sharedPhotoReads += 1
        sharedPhotoRead = scope.launch {
            val frame = try {
                readIncomingPhoto(reader, photo.handle).getOrNull()
            } finally {
                sharedPhotoReads = (sharedPhotoReads - 1).coerceAtLeast(0)
            }
            if (frame == null) {
                snackbarHostState.showSnackbar(GALLERY_PHOTO_UNREADABLE_MESSAGE, duration = SnackbarDuration.Long)
                return@launch
            }
            if (isRecordingAShot()) {
                if (!cancelUpdate) {
                    sharedPhotoChoice = photo
                    return@launch
                }
                if (tableUpdate != null) cancelTableUpdate()
            }
            closeOverlaysForSharedPhoto()
            sharedScanPhoto = frame
            sharedScanKey += 1
            navigateToSubRoute(ActiveRoute.PhotoScan)
            if (photo.hadSeveral) {
                snackbarHostState.showSnackbar(INCOMING_PHOTO_FIRST_ONLY_MESSAGE, duration = SnackbarDuration.Long)
            }
        }
    }

    /** What a photo handed over by another app leads to; it runs only when the app is ready for it. */
    fun handleIncomingPhoto(photo: IncomingPhoto) {
        when (photo) {
            is IncomingPhoto.Refused -> scope.launch {
                snackbarHostState.showSnackbar(incomingPhotoMessage(photo.reason), duration = SnackbarDuration.Long)
            }
            is IncomingPhoto.Image ->
                if (isRecordingAShot()) sharedPhotoChoice = photo else openSharedPhoto(photo, cancelUpdate = false)
        }
    }

    // A photo shared to Runout waits while the "Before you start" notice or the first-run setup is on screen, and is
    // taken as soon as neither is: the keys run this again when they change.
    LaunchedEffect(incomingPhotos?.pending, termsAccepted, showOnboarding) {
        val inbox = latestIncomingPhotos ?: return@LaunchedEffect
        val photo = inbox.pending ?: return@LaunchedEffect
        if (!termsAccepted || showOnboarding) return@LaunchedEffect
        inbox.consume(photo)
        handleIncomingPhoto(photo)
    }

    // The scan opened with a shared photo is the only one that starts with it: leaving the scan lets it go.
    LaunchedEffect(activeRoute) {
        if (activeRoute != ActiveRoute.PhotoScan) sharedScanPhoto = null
    }

    // The banner that replaces the step bar: while the balls are moved after a shot, or while the cue ball is placed.
    val tableUpdateUi = when {
        tableUpdate != null && !photoUpdateActive ->
            TableUpdateUi(onCancel = { cancelTableUpdate() }, onDone = { finishTableUpdate() })
        ballPlacement != null -> TableUpdateUi(
            onCancel = { cancelPlacingCueBall() },
            onDone = { finishPlacingCueBall() },
            text = BALL_IN_HAND_BANNER_TEXT,
            hint = BALL_IN_HAND_HINT_TEXT,
        )
        else -> null
    }
    // The Ball in Hand card, in the shot card's place after a recorded foul (not while the cue ball is being placed).
    val ballInHandUi = if (ballInHand != null && ballPlacement == null) {
        val text = ballInHandText(ballInHand, displayMode)
        BallInHandUi(
            text = text,
            onAction = { if (text.resetsTable) showResetConfirmDialog = true else startPlacingCueBall() },
        )
    } else {
        null
    }
    // While the cue ball is placed only it can be picked up, and it is named for a screen reader.
    val placingCueBall = ballPlacement != null
    // A table that is no longer the one a foul left ends the foul: the plan starts again from the table in use.
    LaunchedEffect(currentLayout, rulesState) {
        val state = ballInHandState
        if (state != null && !state.isFor(currentLayout, rulesState)) {
            ballInHandState = null
            ballPlacement = null
        }
    }

    CompositionLocalProvider(
        LocalRunoutStorage provides runoutStorage,
        LocalUnitSystem provides storedPrefs.unitSystem,
    ) {
    MaterialTheme(colorScheme = RunoutDarkColorScheme) {
        if (!termsAccepted) {
            TermsAcknowledgementScreen(
                onAgree = {
                    setupStore.saveAcceptedTermsVersion(LegalConfig.TERMS_VERSION)
                    termsAccepted = true
                },
            )
            return@MaterialTheme
        }
        if (showOnboarding) {
            OnboardingFlowScreen(
                initialLevel = playerProfile.experienceLevel,
                initialGame = rulesState.gameType,
                initialUseUkBlackball = ballSetProfile.isUkBlackball,
                initialTableSpec = currentLayout.table,
                onComplete = { level, gameType, tableSpec, useUkBlackball, preferredMode ->
                    val nextProfile = PlayerProfile.fromQuestionnaire(
                        experience = level,
                        shaft = playerProfile.shaftType,
                        speedControlRating = SavedSetupPreferences.NEUTRAL_SPEED_CONTROL_RATING,
                        spinRating = if (level == ExperienceLevel.ADVANCED) 8 else 5,
                    )
                    val nextBallSet = if (useUkBlackball) {
                        BallSetProfile.ukBlackballPool()
                    } else {
                        BallSetProfile.standardPool()
                    }
                    val nextRules = if (gameType == GameType.EIGHT_BALL) {
                        GameRulesState(GameType.EIGHT_BALL, EightBallGroup.OPEN)
                    } else {
                        GameRulesState(gameType)
                    }
                    val matchingPresetIdx = scenarios.indexOfFirst { it.rulesState.gameType == gameType }
                        .let { if (it >= 0) it else 0 }

                    playerProfile = nextProfile
                    ballSetProfile = nextBallSet
                    displayMode = preferredMode
                    selectedHorizon = storedPrefs.copy(experienceLevel = level).toPlanningHorizon()
                    tableSession = tableSession.startSetup(
                        index = matchingPresetIdx,
                        scenario = scenarios[matchingPresetIdx],
                        spec = tableSpec,
                        rules = nextRules,
                    )
                    hasActiveSession = false
                    showOnboarding = false
                    persistSetupPreferences(
                        hasCompletedSetup = true,
                        profile = nextProfile,
                        ballSet = nextBallSet,
                        rules = nextRules,
                        tableSpec = tableSpec,
                        mode = preferredMode,
                    )
                    navigateToTab(PrimaryTab.HOME)
                },
                onSkip = {
                    showOnboarding = false
                    persistSetupPreferences(hasCompletedSetup = true)
                    navigateToTab(PrimaryTab.HOME)
                },
            )
            return@MaterialTheme
        }

        val isTopLevel = activeRoute is ActiveRoute.MainTab
        LockLandscapeEffect(
            lockLandscape = isFullscreenTable &&
                activeRoute == ActiveRoute.MainTab(PrimaryTab.PLAN) &&
                !showOnboarding,
        )

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isWideLandscape = maxWidth > maxHeight && maxWidth >= 560.dp
            LaunchedEffect(isWideLandscape) {
                if (!isWideLandscape) {
                    dismissAutoLandscape = false
                }
            }
            val showFullscreenLandscape = activeRoute == ActiveRoute.MainTab(PrimaryTab.PLAN) &&
                (isFullscreenTable || (isWideLandscape && !dismissAutoLandscape))

            // System Back. Registered before the screens below, so anything a screen handles itself (the path
            // inspector card on the table, a dialog) is dealt with first.
            val backAction = backActionFor(
                BackContext(
                    route = activeRoute,
                    lastPrimaryTab = lastPrimaryTab,
                    isFullscreenTableShowing = showFullscreenLandscape,
                    isDrawerOpen = drawerState.isOpen,
                    isSheetOpen = showGameSetupSheet || showEditBallsSheet || showShotOptionsSheet || showQuickSpinSheet ||
                        showPlanBreakdown || showUnlockSheet || stagesSheet != null || playedSheet != null || foulCheck != null,
                    drillGuideStep = drillGuideState.step,
                ),
            )
            PlatformBackHandler(enabled = backAction != BackAction.LeaveApp) {
                when (backAction) {
                    BackAction.CloseSheet -> {
                        playedSheet = null
                        foulCheck = null
                        showGameSetupSheet = false
                        showEditBallsSheet = false
                        showShotOptionsSheet = false
                        showQuickSpinSheet = false
                        stagesSheet = null
                        // The unlock sheet sits over the breakdown: Back closes it first.
                        if (showUnlockSheet) showUnlockSheet = false else showPlanBreakdown = false
                    }
                    BackAction.CloseDrawer -> scope.launch { drawerState.close() }
                    BackAction.ExitFullscreen -> {
                        if (isFullscreenTable) {
                            isFullscreenTable = false
                        } else {
                            dismissAutoLandscape = true
                        }
                    }
                    BackAction.DrillGuideStepBack -> drillGuideState.stepBack()
                    is BackAction.Navigate -> goToRoute(backAction.route)
                    BackAction.LeaveApp -> Unit
                }
            }
            // Back while the balls are being placed after a shot cancels the update; nothing is recorded.
            PlatformBackHandler(
                enabled = tableUpdate != null && playedSheet == null && foulCheck == null &&
                    activeRoute == ActiveRoute.MainTab(PrimaryTab.PLAN),
            ) {
                cancelTableUpdate()
            }
            // Back while the cue ball is being placed returns to the Ball in Hand card with the cue ball as it was.
            PlatformBackHandler(
                enabled = ballPlacement != null && playedSheet == null && foulCheck == null &&
                    activeRoute == ActiveRoute.MainTab(PrimaryTab.PLAN),
            ) {
                cancelPlacingCueBall()
            }

            if (showFullscreenLandscape) {
                FullscreenTableScreen(
                    displayMode = displayMode,
                    fallbackAdvice = fallbackAdvice,
                    planError = planError,
                    onDisplayModeChange = { nextMode ->
                        displayMode = nextMode
                        persistSetupPreferences(mode = nextMode)
                    },
                    displayedLayout = displayedLayout,
                    rulesState = rulesState,
                    ballSetProfile = ballSetProfile,
                    planningReadiness = planningReadiness,
                    rollingPlan = activeRolling,
                    selectedShot = selectedShot,
                    showAllStepsOverlay = showAllStepsOverlay,
                    isPlanning = isPlanning,
                    planLoading = planLoading,
                    isDraggingBall = isDraggingBall,
                    visibleSpins = visibleSpins,
                    showHeatZone = showHeatZone,
                    showLandingCloud = showLandingCloud,
                    playablePockets = playablePockets,
                    customPocketOverride = editedPocket,
                    onSelectPocketOverride = ::handleSelectPocket,
                    shotChoice = shotChoiceUi,
                    onMoveBall = ::handleMoveBall,
                    onDragStateChanged = { isDraggingBall = it },
                    onPrevStep = ::handlePrevStep,
                    onNextStep = ::handleNextStep,
                    onToggleAllStepsOverlay = ::handleToggleAllStepsOverlay,
                    onResetStep = ::resetSandboxToPlanDefaults,
                    onToggleFullscreen = {
                        if (isFullscreenTable) {
                            isFullscreenTable = false
                        } else {
                            dismissAutoLandscape = true
                        }
                    },
                    onOpenGameSetupSheet = { showGameSetupSheet = true },
                    onOpenEditBallsSheet = { showEditBallsSheet = true },
                    onOpenQuickSpinSheet = { showQuickSpinSheet = true },
                    onOpenShotOptionsSheet = { showShotOptionsSheet = true },
                    onOpenPhotoScan = { navigateToSubRoute(ActiveRoute.PhotoScan) },
                    customTipOffset = editedTip,
                    defaultTipForShot = plannerPick?.recommendedTip,
                    speedUnitsOverride = editedSpeedUnits,
                    defaultSpeedUnitsForShot = plannerPick?.recommendedSpeedUnits,
                    playerProfile = planProfile,
                    sandboxTargetBallNumber = editedTargetBall,
                    showCueSandboxPanel = showCueSandboxPanel,
                    hasSandboxOverrides = hasSandboxOverrides,
                    onToggleCueSandbox = ::handleToggleCueSandbox,
                    onCloseCueSandbox = { showCueSandboxPanel = false },
                    onUpdateCustomTip = ::handleUpdateSandboxTip,
                    onSelectSpeedUnits = ::handleUpdateSandboxSpeed,
                    onResetSandboxDefaults = ::resetSandboxToPlanDefaults,
                    onPlayed = if (recordsPlayedShots) ::handlePlayed else null,
                    showPlayedTip = !storedPrefs.playedTipSeen,
                    tableUpdateUi = tableUpdateUi,
                    plannedRestMarker = plannedRestMarker,
                    pathChipPosition = pathChipPosition,
                    onPathChipMoved = { moved ->
                        pathChipPosition = moved
                        setupStore.savePathChipPosition(moved)
                    },
                    chances = planChances,
                    chooseStop = chooseStopControls,
                    ballInHand = ballInHandUi,
                    draggableBalls = if (placingCueBall) setOf(0) else null,
                    cueBallDescription = BALL_IN_HAND_CUE_BALL_DESCRIPTION.takeIf { placingCueBall },
                    onOpenBreakdown = { showPlanBreakdown = true },
                )

                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .safeDrawingPadding(),
                )
            } else {
        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = isTopLevel,
            drawerContent = {
                ModalDrawerSheet(
                    drawerContainerColor = RunoutColors.SurfaceLow,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxHeight()
                            .widthIn(max = 300.dp)
                            .safeDrawingPadding()
                            .verticalScroll(rememberScrollState()),
                    ) {
                        // Drawer Header
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(RunoutColors.SurfaceMid)
                                .padding(RunoutSpacing.Margin),
                            verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
                        ) {
                            Text(
                                text = playerProfile.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "${playerProfile.experienceLevel.skillLevelName} • ${currentLayout.table.name}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            SimpleProTogglePill(
                                mode = displayMode,
                                onModeChange = { nextMode ->
                                    displayMode = nextMode
                                    persistSetupPreferences(mode = nextMode)
                                },
                            )
                        }

                        Spacer(modifier = Modifier.height(RunoutSpacing.Element))

                        DrawerSectionLabel("TABLE & CAPTURE")
                        DrawerNavItem(
                            label = "Scan or Import Photo",
                            icon = RunoutIcon.CAMERA,
                            selected = activeRoute == ActiveRoute.PhotoScan,
                            onClick = {
                                scope.launch { drawerState.close() }
                                navigateToSubRoute(ActiveRoute.PhotoScan)
                            },
                        )
                        DrawerNavItem(
                            label = "Drill guide",
                            icon = RunoutIcon.TABLE,
                            selected = activeRoute is ActiveRoute.DrillGuide,
                            onClick = {
                                scope.launch { drawerState.close() }
                                showDrillGuidePicker = true
                            },
                        )
                        DrawerNavItem(
                            label = "Table Calibration & Saved Tables",
                            icon = RunoutIcon.TUNE,
                            selected = activeRoute == ActiveRoute.Calibration,
                            onClick = {
                                scope.launch { drawerState.close() }
                                navigateToSubRoute(ActiveRoute.Calibration)
                            },
                        )

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = RunoutSpacing.Element),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.50f),
                        )

                        DrawerSectionLabel("MATCH & PRACTICE TOOLS")
                        DrawerNavItem(
                            label = "Snooker Break & Safety Coach",
                            icon = RunoutIcon.SNOOKER,
                            selected = activeRoute == ActiveRoute.SnookerCoach,
                            onClick = {
                                scope.launch { drawerState.close() }
                                navigateToSubRoute(ActiveRoute.SnookerCoach)
                            },
                        )
                        DrawerNavItem(
                            label = "Acoustic Break-Speed Meter",
                            icon = RunoutIcon.SPEED,
                            selected = activeRoute == ActiveRoute.BreakSpeedMeter,
                            onClick = {
                                scope.launch { drawerState.close() }
                                navigateToSubRoute(ActiveRoute.BreakSpeedMeter)
                            },
                        )
                        DrawerNavItem(
                            label = "Scorekeeper & Shot Clock",
                            icon = RunoutIcon.TIMER,
                            selected = activeRoute == ActiveRoute.ScorekeeperAndClock,
                            onClick = {
                                scope.launch { drawerState.close() }
                                navigateToSubRoute(ActiveRoute.ScorekeeperAndClock)
                            },
                        )
                        DrawerNavItem(
                            label = "My Stats & Training",
                            icon = RunoutIcon.PROFILE,
                            selected = activeRoute == ActiveRoute.PlayerStats,
                            onClick = {
                                scope.launch { drawerState.close() }
                                navigateToSubRoute(ActiveRoute.PlayerStats)
                            },
                        )
                        DrawerNavItem(
                            label = "Practice Drill Log",
                            icon = RunoutIcon.LEARN,
                            selected = false,
                            onClick = {
                                scope.launch { drawerState.close() }
                                learnSubTab = LearnSubTab.DRILLS
                                navigateToTab(PrimaryTab.LEARN)
                            },
                        )

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = RunoutSpacing.Element),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.50f),
                        )

                        DrawerSectionLabel("SETTINGS & HELP")
                        DrawerNavItem(
                            label = "Player Profile & Ball Set",
                            icon = RunoutIcon.PROFILE,
                            selected = activeRoute == ActiveRoute.PlayerProfileAndBallSet,
                            onClick = {
                                scope.launch { drawerState.close() }
                                navigateToSubRoute(ActiveRoute.PlayerProfileAndBallSet)
                            },
                        )
                        DrawerNavItem(
                            label = "Defaults",
                            icon = RunoutIcon.TUNE,
                            selected = activeRoute == ActiveRoute.Defaults,
                            onClick = {
                                scope.launch { drawerState.close() }
                                navigateToSubRoute(ActiveRoute.Defaults)
                            },
                        )
                        DrawerNavItem(
                            label = "Replay Welcome Tour",
                            icon = RunoutIcon.RESET,
                            selected = false,
                            onClick = {
                                scope.launch { drawerState.close() }
                                showOnboarding = true
                            },
                        )
                        DrawerNavItem(
                            label = "Offline & Photo Privacy",
                            icon = RunoutIcon.INFO,
                            selected = false,
                            onClick = {
                                scope.launch { drawerState.close() }
                                showPrivacyDialog = true
                            },
                        )
                        DrawerNavItem(
                            label = "About & Legal",
                            icon = RunoutIcon.INFO,
                            selected = activeRoute == ActiveRoute.AboutLegal,
                            onClick = {
                                scope.launch { drawerState.close() }
                                navigateToSubRoute(ActiveRoute.AboutLegal)
                            },
                        )

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = RunoutSpacing.Element),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.50f),
                        )
                        TextButton(
                            onClick = {
                                scope.launch { drawerState.close() }
                                navigateToSubRoute(ActiveRoute.WhatsNew(fromAbout = false))
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = RunoutSpacing.Element)
                                .defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
                        ) {
                            Text(
                                // The version line is the menu's way into What's New, so the link words are underlined.
                                text = buildAnnotatedString {
                                    append("Runout ${AppVersion.fullLabel} • ")
                                    withStyle(SpanStyle(textDecoration = TextDecoration.Underline)) { append(WHATS_NEW_LINK) }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            },
        ) {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                topBar = {
                    Column {
                        val topTitle = when (val r = activeRoute) {
                            is ActiveRoute.MainTab -> when (r.tab) {
                                PrimaryTab.HOME -> "Runout"
                                PrimaryTab.PLAN -> "Plan"
                                PrimaryTab.LEARN -> "Learn"
                                PrimaryTab.RULES -> "Rules & FAQ"
                            }
                            ActiveRoute.PhotoScan -> if (photoUpdateActive) "Update the Table" else "Scan Table Photo"
                            is ActiveRoute.LearnWalkthroughPlayer -> "8-Ball Walkthrough"
                            is ActiveRoute.LearnTutorialPlayer -> "Interactive Lesson"
                            ActiveRoute.Calibration -> "Table Calibration"
                            ActiveRoute.SnookerCoach -> "Snooker Coach"
                            ActiveRoute.BreakSpeedMeter -> "Break-Speed Meter"
                            ActiveRoute.ScorekeeperAndClock -> "Scorekeeper & Clock"
                            ActiveRoute.PlayerProfileAndBallSet -> "Profile & Ball Set"
                            ActiveRoute.AboutLegal -> "About & Legal"
                            ActiveRoute.Defaults -> "Defaults"
                            ActiveRoute.PlayerStats -> "My Stats & Training"
                            ActiveRoute.RunoutRating -> "Runout Rating"
                            is ActiveRoute.LegalDocumentView -> r.document.title
                            is ActiveRoute.WhatsNew -> "What's New"
                            is ActiveRoute.DrillGuide -> "Drill Guide"
                        }
                        TopAppBar(
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = RunoutColors.SurfaceLow,
                                titleContentColor = MaterialTheme.colorScheme.onSurface,
                            ),
                            navigationIcon = {
                                HoldHint(hint = if (isTopLevel) HoldHints.OPEN_MENU else HoldHints.GO_BACK, describe = false) {
                                    IconButton(
                                        onClick = {
                                            if (isTopLevel) {
                                                scope.launch { drawerState.open() }
                                            } else {
                                                // The same destination as the system Back button.
                                                val action = backActionFor(
                                                    BackContext(activeRoute, lastPrimaryTab, drillGuideStep = drillGuideState.step),
                                                )
                                                if (action is BackAction.Navigate) goToRoute(action.route)
                                                if (action == BackAction.DrillGuideStepBack) drillGuideState.stepBack()
                                            }
                                        },
                                        modifier = Modifier.defaultMinSize(
                                            minWidth = RunoutSpacing.MinTouchTarget,
                                            minHeight = RunoutSpacing.MinTouchTarget,
                                        ),
                                    ) {
                                        RunoutVectorIcon(
                                            icon = if (isTopLevel) RunoutIcon.MENU else RunoutIcon.BACK,
                                            tint = MaterialTheme.colorScheme.onSurface,
                                            contentDescription = if (isTopLevel) "Open menu" else "Back",
                                        )
                                    }
                                }
                            },
                            title = {
                                Text(
                                    text = topTitle,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            actions = {
                                when (activeRoute) {
                                    ActiveRoute.MainTab(PrimaryTab.HOME) -> {
                                        Surface(
                                            onClick = { navigateToSubRoute(ActiveRoute.PlayerProfileAndBallSet) },
                                            shape = RoundedCornerShape(999.dp),
                                            color = RunoutColors.SurfaceMid,
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
                                            modifier = Modifier
                                                .padding(end = RunoutSpacing.Element)
                                                .defaultMinSize(minHeight = 40.dp),
                                        ) {
                                            val badgeLabel = playerProfile.experienceLevel.skillLevelName
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                RunoutVectorIcon(
                                                    icon = RunoutIcon.PROFILE,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                                Text(
                                                    text = badgeLabel,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }

                                    ActiveRoute.MainTab(PrimaryTab.PLAN) -> {
                                        SimpleProTogglePill(
                                            mode = displayMode,
                                            onModeChange = { nextMode ->
                                                displayMode = nextMode
                                                persistSetupPreferences(mode = nextMode)
                                            },
                                        )
                                        HoldHint(hint = HoldHints.FULLSCREEN_TABLE, describe = false) {
                                            IconButton(
                                                onClick = {
                                                    dismissAutoLandscape = false
                                                    isFullscreenTable = true
                                                },
                                                modifier = Modifier.defaultMinSize(
                                                    minWidth = RunoutSpacing.MinTouchTarget,
                                                    minHeight = RunoutSpacing.MinTouchTarget,
                                                ),
                                            ) {
                                                RunoutVectorIcon(
                                                    icon = RunoutIcon.FULLSCREEN,
                                                    tint = MaterialTheme.colorScheme.onSurface,
                                                    contentDescription = "Enter fullscreen table",
                                                )
                                            }
                                        }
                                        HoldHint(hint = HoldHints.SCAN_PHOTO, describe = false) {
                                            IconButton(
                                                onClick = { navigateToSubRoute(ActiveRoute.PhotoScan) },
                                                modifier = Modifier.defaultMinSize(
                                                    minWidth = RunoutSpacing.MinTouchTarget,
                                                    minHeight = RunoutSpacing.MinTouchTarget,
                                                ),
                                            ) {
                                                RunoutVectorIcon(
                                                    icon = RunoutIcon.CAMERA,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    contentDescription = "Scan or import a table photo",
                                                )
                                            }
                                        }
                                        Box {
                                            HoldHint(hint = HoldHints.MORE_OPTIONS, describe = false) {
                                                IconButton(
                                                    onClick = { showPlanOverflowMenu = true },
                                                    modifier = Modifier.defaultMinSize(
                                                        minWidth = RunoutSpacing.MinTouchTarget,
                                                        minHeight = RunoutSpacing.MinTouchTarget,
                                                    ),
                                                ) {
                                                    RunoutVectorIcon(
                                                        icon = RunoutIcon.MORE,
                                                        tint = MaterialTheme.colorScheme.onSurface,
                                                        contentDescription = "More options",
                                                    )
                                                }
                                            }
                                            DropdownMenu(
                                                expanded = showPlanOverflowMenu,
                                                onDismissRequest = { showPlanOverflowMenu = false },
                                            ) {
                                                DropdownMenuItem(
                                                    text = { Text("Fullscreen Landscape Table") },
                                                    onClick = {
                                                        showPlanOverflowMenu = false
                                                        dismissAutoLandscape = false
                                                        isFullscreenTable = true
                                                    },
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("Scan or Import Photo") },
                                                    onClick = {
                                                        showPlanOverflowMenu = false
                                                        navigateToSubRoute(ActiveRoute.PhotoScan)
                                                    },
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("Set up on my table") },
                                                    onClick = {
                                                        showPlanOverflowMenu = false
                                                        openDrillGuide(DrillGuideSource.CurrentPlan)
                                                    },
                                                )
                                                DropdownMenuItem(
                                                    text = { Text(TABLE_FEEDBACK_TITLE) },
                                                    onClick = {
                                                        showPlanOverflowMenu = false
                                                        openTableFeedback()
                                                    },
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("Game, Table & Presets") },
                                                    onClick = {
                                                        showPlanOverflowMenu = false
                                                        showGameSetupSheet = true
                                                    },
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("Saved Table Profiles") },
                                                    onClick = {
                                                        showPlanOverflowMenu = false
                                                        navigateToSubRoute(ActiveRoute.Calibration)
                                                    },
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("Reset Table", color = RunoutColors.DangerCoral) },
                                                    onClick = {
                                                        showPlanOverflowMenu = false
                                                        showResetConfirmDialog = true
                                                    },
                                                )
                                            }
                                        }
                                    }

                                    else -> Unit
                                }
                            },
                        )
                        // A photo shared to Runout is being read: the wait shows over whatever screen is open, under the bar.
                        PhotoReadStrip(
                            reading = sharedPhotoReads > 0,
                            finding = false,
                            modifier = Modifier.padding(horizontal = RunoutSpacing.Margin, vertical = RunoutSpacing.Element),
                            onCancel = { cancelSharedPhotoRead() },
                            stopped = sharedPhotoStopped,
                        )
                    }
                },
                bottomBar = {
                    // The route is read again here: the bar is composed when the layout runs, and a route that
                    // changed after the composition began (a photo shared to the app) must not be taken for a tab.
                    val mainRoute = activeRoute as? ActiveRoute.MainTab
                    if (mainRoute != null) {
                        val activeTab = mainRoute.tab
                        NavigationBar(
                            containerColor = RunoutColors.SurfaceLow,
                        ) {
                            PrimaryTab.entries.forEach { tab ->
                                val selected = tab == activeTab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateToTab(tab) },
                                    icon = {
                                        RunoutVectorIcon(
                                            icon = tab.icon,
                                            tint = if (selected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = tab.label,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        )
                                    },
                                )
                            }
                        }
                    }
                },
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .consumeWindowInsets(innerPadding),
                ) {
                    when (val r = activeRoute) {
                        is ActiveRoute.MainTab -> when (r.tab) {
                            PrimaryTab.HOME -> HomeLandingScreen(
                                playerProfile = playerProfile,
                                ballSet = ballSetProfile,
                                currentLayout = currentLayout,
                                rulesState = rulesState,
                                hasActiveSession = hasActiveSession,
                                onContinueLastTable = { navigateToTab(PrimaryTab.PLAN) },
                                onRequestResetSession = { showResetConfirmDialog = true },
                                onOpenPhotoScan = { navigateToSubRoute(ActiveRoute.PhotoScan) },
                                onOpenNewTableSheet = {
                                    navigateToTab(PrimaryTab.PLAN)
                                    showGameSetupSheet = true
                                },
                                onOpenSavedTables = { navigateToSubRoute(ActiveRoute.Calibration) },
                                onOpenLearnWalkthroughs = {
                                    learnSubTab = LearnSubTab.WALKTHROUGHS
                                    navigateToTab(PrimaryTab.LEARN)
                                },
                                onOpenLearnDrills = {
                                    learnSubTab = LearnSubTab.DRILLS
                                    navigateToTab(PrimaryTab.LEARN)
                                },
                                onOpenRules = { navigateToTab(PrimaryTab.RULES) },
                                trainingPlan = playerStatsUi.homeTrainingPlan(),
                                onOpenPlayerStats = { navigateToSubRoute(ActiveRoute.PlayerStats) },
                            )

                            PrimaryTab.PLAN -> RunoutPracticeScreen(
                                displayMode = displayMode,
                                currentLayout = displayedLayout,
                                totalObjectBallsCount = (tableUpdate?.layout ?: currentLayout).objectBalls().size,
                                rulesState = rulesState,
                                onSelectRules = { nextRules ->
                                    tableSession = tableSession.withRules(nextRules)
                                    hasActiveSession = true
                                    selectedShotIndex = 0
                                    planRestartToken += 1
                                    persistSetupPreferences(rules = nextRules)
                                },
                                onOpenGameSetupSheet = { showGameSetupSheet = true },
                                onOpenEditBallsSheet = { showEditBallsSheet = true },
                                onOpenShotOptionsSheet = { showShotOptionsSheet = true },
                                onOpenQuickSpinSheet = { showQuickSpinSheet = true },
                                onEnterFullscreen = {
                                    dismissAutoLandscape = false
                                    isFullscreenTable = true
                                },
                                playerProfile = planProfile,
                                speedAdvice = speedAdvice,
                                ballSetProfile = ballSetProfile,
                                onAddMissingBall = { ballNumber ->
                                    editBalls { SampleLayouts.addMissingBall(it, ballNumber) }
                                },
                                onMoveBall = ::handleMoveBall,
                                isDraggingBall = isDraggingBall,
                                onDragStateChanged = { isDraggingBall = it },
                                isPlanning = isPlanning,
                                planLoading = planLoading,
                                planningReadiness = planningReadiness,
                                rankedShots = rankedShots,
                                selectedShotIndex = safeShotIndex,
                                fallbackAdvice = fallbackAdvice,
                                planError = planError,
                                onSelectShot = { selectedShotIndex = it },
                                selectedShot = selectedShot,
                                visibleSpins = visibleSpins,
                                onToggleSpin = { spin ->
                                    visibleSpins = if (spin in visibleSpins) visibleSpins - spin else visibleSpins + spin
                                },
                                showHeatZone = showHeatZone,
                                showLandingCloud = showLandingCloud,
                                customTipOffset = editedTip,
                                onUpdateCustomTip = ::handleUpdateSandboxTip,
                                rollingPlan = activeRolling,
                                onSelectAlternative = planSession::chooseAlternative,
                                showAllStepsOverlay = showAllStepsOverlay,
                                onPrevStep = ::handlePrevStep,
                                onNextStep = ::handleNextStep,
                                onToggleAllStepsOverlay = ::handleToggleAllStepsOverlay,
                                onResetStep = ::resetSandboxToPlanDefaults,
                                playablePockets = playablePockets,
                                customPocketOverride = editedPocket,
                                onSelectPocketOverride = ::handleSelectPocket,
                                shotChoice = shotChoiceUi,
                                defaultTipForShot = plannerPick?.recommendedTip,
                                defaultSpeedUnitsForShot = plannerPick?.recommendedSpeedUnits,
                                speedUnitsOverride = editedSpeedUnits,
                                sandboxTargetBallNumber = editedTargetBall,
                                showCueSandboxPanel = showCueSandboxPanel,
                                hasSandboxOverrides = hasSandboxOverrides,
                                onToggleCueSandbox = ::handleToggleCueSandbox,
                                onCloseCueSandbox = { showCueSandboxPanel = false },
                                onUpdateSandboxTip = ::handleUpdateSandboxTip,
                                onSelectSpeedUnits = ::handleUpdateSandboxSpeed,
                                onResetSandboxDefaults = ::resetSandboxToPlanDefaults,
                                onUpdateClothParams = { updatedCloth ->
                                    tableSession = tableSession.withCloth(updatedCloth)
                                    hasActiveSession = true
                                },
                                onPlayed = if (recordsPlayedShots) ::handlePlayed else null,
                                showPlayedTip = !storedPrefs.playedTipSeen,
                                tableUpdateUi = tableUpdateUi,
                                plannedRestMarker = plannedRestMarker,
                                pathChipPosition = pathChipPosition,
                                onPathChipMoved = { moved ->
                                    pathChipPosition = moved
                                    setupStore.savePathChipPosition(moved)
                                },
                                chances = planChances,
                                chooseStop = chooseStopControls,
                                ballInHand = ballInHandUi,
                                draggableBalls = if (placingCueBall) setOf(0) else null,
                                cueBallDescription = BALL_IN_HAND_CUE_BALL_DESCRIPTION.takeIf { placingCueBall },
                                simulationState = runoutSimulation.state,
                                onSimulateRunout = simulateRunout,
                                onCancelSimulation = runoutSimulation::cancel,
                                glance = glanceState.takeIf { glanceVisible },
                                onOpenBreakdown = { showPlanBreakdown = true },
                                onOpenUnlock = { showUnlockSheet = true },
                                showTableHint = !storedPrefs.tableHintSeen,
                                onTableHintUsed = ::handleTableHintUsed,
                            )

                            PrimaryTab.LEARN -> LearnHubScreen(
                                ballSet = ballSetProfile,
                                selectedSubTab = learnSubTab,
                                onSelectSubTab = { learnSubTab = it },
                                onOpenWalkthrough = { wt -> navigateToSubRoute(ActiveRoute.LearnWalkthroughPlayer(wt)) },
                                onOpenTutorial = { tut -> navigateToSubRoute(ActiveRoute.LearnTutorialPlayer(tut)) },
                                onLoadDrillIntoPlanner = { layout, rules ->
                                    tableSession = tableSession.loadLayout(layout, rules)
                                    hasActiveSession = true
                                    planRestartToken += 1
                                    selectedShotIndex = 0
                                    navigateToTab(PrimaryTab.PLAN)
                                },
                                onSetUpWithCamera = { drill -> openDrillGuide(DrillGuideSource.Drill(drill.id)) },
                                focusedDrillId = focusedDrillId,
                                onFocusedDrillShown = { focusedDrillId = null },
                            )

                            PrimaryTab.RULES -> RulesAndFaqScreen(
                                onOpenWalkthroughs = {
                                    learnSubTab = LearnSubTab.WALKTHROUGHS
                                    navigateToTab(PrimaryTab.LEARN)
                                },
                            )
                        }

                        ActiveRoute.PhotoScan -> key(sharedScanKey) {
                            PhotoCaptureAndConfirmScreen(
                                ballSet = ballSetProfile,
                                lastPlayedGameType = rulesState.gameType,
                                displayMode = displayMode,
                                defaultTableSpec = currentLayout.table,
                                mode = if (photoUpdateActive) PhotoScanMode.UPDATE else PhotoScanMode.NEW_TABLE,
                                expectedLayout = tableUpdate?.layout.takeIf { photoUpdateActive },
                                initialCorners = lastScanCorners.takeIf { photoUpdateActive },
                                initialPhoto = sharedScanPhoto.takeIf { !photoUpdateActive },
                                onUpdatedLayout = { photoLayout, offTable -> finishPhotoUpdate(photoLayout, offTable) },
                                onScanCornersUsed = { lastScanCorners = it },
                                onConfirmScannedLayout = { scannedLayout, scannedRules, scannedBallSet, chosenCloth ->
                                    // The scan replaces the balls; the table keeps its calibration, cloth and pockets
                                    // unless another cloth was set on the scan screen.
                                    tableSession = tableSession.confirmScan(scannedLayout, scannedRules, chosenCloth)
                                    recordActivity(ActivityKind.PHOTO_SCAN)
                                    ballSetProfile = scannedBallSet
                                    hasActiveSession = true
                                    planRestartToken += 1
                                    selectedShotIndex = 0
                                    navigateToTab(PrimaryTab.PLAN)
                                },
                            )
                        }

                        is ActiveRoute.LearnWalkthroughPlayer -> WalkthroughDetailPlayerScreen(
                            walkthrough = r.walkthrough,
                            ballSet = ballSetProfile,
                            onFinished = { lessonId -> recordActivity(ActivityKind.LESSON_FINISHED, lessonId) },
                            onTryOnTablePlanner = { layout, rules ->
                                tableSession = tableSession.loadLayout(layout, rules)
                                hasActiveSession = true
                                planRestartToken += 1
                                selectedShotIndex = 0
                                navigateToTab(PrimaryTab.PLAN)
                            },
                        )

                        is ActiveRoute.LearnTutorialPlayer -> TutorialDetailPlayerScreen(
                            tutorial = r.tutorial,
                            ballSet = ballSetProfile,
                            onFinished = { lessonId -> recordActivity(ActivityKind.LESSON_FINISHED, lessonId) },
                            onTryOnTablePlanner = { layout, rules ->
                                tableSession = tableSession.loadLayout(layout, rules)
                                hasActiveSession = true
                                planRestartToken += 1
                                selectedShotIndex = 0
                                navigateToTab(PrimaryTab.PLAN)
                            },
                        )

                        ActiveRoute.Calibration -> CalibrationScreen(
                            savedProfiles = savedTableProfiles,
                            tablesLoading = tablesLoading,
                            activeProfileId = activeTableProfileId,
                            sampleProfileIds = sampleTableProfileIds,
                            onTableFeedback = { profile -> openTableFeedback(profile) },
                            onSelectOrSaveProfile = { profile ->
                                if (tableSession.canApply(profile)) {
                                    tableSession = tableSession.applyProfile(profile)
                                    hasActiveSession = true
                                    planRestartToken += 1
                                    selectedShotIndex = 0
                                    navigateToTab(PrimaryTab.PLAN)
                                } else {
                                    val profileKind = profile.baseTableSpec.kind.name.lowercase()
                                    val tableKind = currentLayout.table.kind.name.lowercase()
                                    scope.launch {
                                        snackbarHostState.showSnackbar(
                                            "That profile is for a $profileKind table, so it can't be used on the " +
                                                "$tableKind table in use. Choose a matching table size first.",
                                        )
                                    }
                                }
                            },
                            onSaveProfile = { profile ->
                                scope.launch {
                                    runoutStorage.tableProfiles.upsert(profile)
                                }
                                recordActivity(ActivityKind.CALIBRATION, profile.id)
                                if (tableSession.canApply(profile)) {
                                    tableSession = tableSession.applyProfile(profile)
                                    hasActiveSession = true
                                    planRestartToken += 1
                                    selectedShotIndex = 0
                                    navigateToTab(PrimaryTab.PLAN)
                                } else {
                                    val profileKind = profile.baseTableSpec.kind.name.lowercase()
                                    val tableKind = currentLayout.table.kind.name.lowercase()
                                    scope.launch {
                                        snackbarHostState.showSnackbar(
                                            "Saved \"${profile.profileName}\". It is for a $profileKind table, so " +
                                                "switch from the $tableKind table to apply it.",
                                        )
                                    }
                                }
                            },
                        )

                        ActiveRoute.SnookerCoach -> ExtrasAndToolsScreen(
                            playerProfile = playerProfile,
                            focusedDestination = ToolFocusDestination.SNOOKER_COACH,
                            onLoadLayoutIntoPlanner = { layout, rules ->
                                tableSession = tableSession.loadLayout(layout, rules)
                                planRestartToken += 1
                                hasActiveSession = true
                                navigateToTab(PrimaryTab.PLAN)
                            },
                        )

                        ActiveRoute.BreakSpeedMeter -> ExtrasAndToolsScreen(
                            playerProfile = playerProfile,
                            focusedDestination = ToolFocusDestination.BREAK_METER,
                            onLoadLayoutIntoPlanner = { _, _ -> navigateToTab(PrimaryTab.PLAN) },
                        )

                        ActiveRoute.ScorekeeperAndClock -> ExtrasAndToolsScreen(
                            playerProfile = playerProfile,
                            focusedDestination = ToolFocusDestination.SCOREKEEPER_AND_CLOCK,
                            onLoadLayoutIntoPlanner = { _, _ -> navigateToTab(PrimaryTab.PLAN) },
                            displayMode = displayMode,
                            onActivity = ::recordActivity,
                        )

                        ActiveRoute.Defaults -> {
                            // The row can only be turned on once the fit exists, so opening Defaults asks for it when
                            // enough shots are recorded (not at every start, and not for a player who never looks).
                            val enoughShots = playerStatsUi.unlock.unlocked
                            LaunchedEffect(playerStats, enoughShots) {
                                if (enoughShots) playerStats.requestAimFit()
                            }
                            DefaultsScreen(
                                planLength = storedPrefs.defaultPlanLength
                                    ?: DefaultPlanLength.fromOption(storedPrefs.toPlanningHorizon())
                                    ?: DefaultPlanLength.THREE,
                                onPlanLengthChange = { choice ->
                                    // The new value starts the current plan too; Shot Options can still change it per session.
                                    selectedHorizon = choice.option
                                    persistSetupPreferences(planLength = choice)
                                },
                                nextButtonMode = storedPrefs.nextButtonMode,
                                onNextButtonModeChange = { mode ->
                                    playedSheet = null
                                    tableUpdate = null
                                    persistSetupPreferences(nextButtonMode = mode)
                                },
                                showRunoutChance = storedPrefs.showRunoutChance,
                                onShowRunoutChanceChange = { persistSetupPreferences(showRunoutChance = it) },
                                showSafetyChance = storedPrefs.showSafetyChance,
                                onShowSafetyChanceChange = { persistSetupPreferences(showSafetyChance = it) },
                                useMyStats = storedPrefs.useMyStats,
                                onUseMyStatsChange = { persistSetupPreferences(useMyStats = it) },
                                myStatsShots = playerStatsUi.planFit?.recordCount,
                                myStatsWorking = playerStatsUi.planFitPending,
                                speedAdvice = storedPrefs.speedAdvice,
                                onSpeedAdviceChange = { persistSetupPreferences(speedAdvice = it) },
                                unitSystem = storedPrefs.unitSystem,
                                onUnitSystemChange = { persistSetupPreferences(unitSystem = it) },
                                onDeleteShotHistory = {
                                    scope.launch {
                                        val deleted = try {
                                            withContext(Dispatchers.Default) { runoutStorage.deleteShotHistory() }
                                            true
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (failure: Exception) {
                                            false
                                        }
                                        snackbarHostState.showSnackbar(
                                            message = if (deleted) "Shot history deleted" else "Couldn't delete the shot history",
                                            duration = SnackbarDuration.Short,
                                        )
                                    }
                                },
                            )
                        }

                        ActiveRoute.PlayerStats -> {
                            // Pro shows the personal aim error, which is only worked out while it is wanted.
                            LaunchedEffect(displayMode) {
                                if (displayMode == AppDisplayMode.PRO) playerStats.requestAimFit()
                            }
                            // The table filter belongs to this screen; Home's training plan always reads all tables.
                            DisposableEffect(playerStats) {
                                onDispose { playerStats.selectTable(null) }
                            }
                            // The day may have changed since the last pass: the card's "today" is worked out when it opens.
                            LaunchedEffect(practiceProgress) { practiceProgress.sync() }
                            PlayerStatsScreen(
                                state = playerStatsUi,
                                displayMode = displayMode,
                                onSelectTable = playerStats::selectTable,
                                onPractiseShot = ::openDrillGuide,
                                onStartDrill = ::openDrillInLearn,
                                plansUseStats = useMyStats && playerStatsUi.planFit != null,
                                progress = progressUi,
                                onOpenStages = { stagesSheet = it },
                                onOpenRating = { navigateToSubRoute(ActiveRoute.RunoutRating) },
                            )
                        }

                        ActiveRoute.RunoutRating -> {
                            val ratingHistory by runoutStorage.ratingHistory.observeAll().collectAsState(initial = emptyList())
                            val skippedShots by runoutStorage.ratingState.observeSkippedShots().collectAsState(initial = 0)
                            RunoutRatingScreen(
                                state = RatingPageState(
                                    loaded = playerStatsUi.loaded,
                                    rating = playerStatsUi.rating,
                                    history = ratingHistory,
                                    skippedShots = skippedShots,
                                    placedMadeShots = progressUi.placedMadeShots,
                                    playedOn = recordsPlayedShots,
                                    nowEpochMs = remember { currentEpochMillis() },
                                ),
                                displayMode = displayMode,
                                // Showing the rating notes the physics version it was worked out under.
                                onShown = {
                                    scope.launch {
                                        storeQuietly { runoutStorage.ratingState.setLastShownPhysicsVersion(PHYSICS_VERSION) }
                                    }
                                },
                                onTurnOnPlayed = ::handleTurnOnPlayed,
                            )
                        }

                        ActiveRoute.AboutLegal -> AboutLegalScreen(
                            onOpenDocument = { activeRoute = ActiveRoute.LegalDocumentView(it) },
                            onOpenWhatsNew = { activeRoute = ActiveRoute.WhatsNew(fromAbout = true) },
                        )

                        is ActiveRoute.LegalDocumentView -> LegalDocumentScreen(
                            document = r.document,
                            onOpenDocument = { activeRoute = ActiveRoute.LegalDocumentView(it) },
                        )

                        is ActiveRoute.WhatsNew -> WhatsNewScreen()

                        is ActiveRoute.DrillGuide -> {
                            // The plan is read once when the route opens, so the table does not change under the photo.
                            val planAtOpening = remember(r) { currentPlanGuideTarget }
                            val guideTarget = remember(r, planAtOpening) {
                                resolveDrillGuideTarget(r.source, guideDrills, planAtOpening)
                            }
                            if (guideTarget != null) {
                                DrillGuideScreen(
                                    target = guideTarget,
                                    state = drillGuideState,
                                    ballSet = ballSetProfile,
                                    displayMode = displayMode,
                                )
                            } else {
                                Text(
                                    text = "This setup is no longer available.",
                                    modifier = Modifier.padding(RunoutSpacing.Margin),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        ActiveRoute.PlayerProfileAndBallSet -> PlayerProfileScreen(
                            profile = playerProfile,
                            ballSet = ballSetProfile,
                            table = currentLayout.table,
                            displayMode = displayMode,
                            onUpdateProfile = { updated ->
                                playerProfile = updated
                                val nextMode = when (updated.experienceLevel) {
                                    ExperienceLevel.BEGINNER -> AppDisplayMode.SIMPLE
                                    ExperienceLevel.ADVANCED -> AppDisplayMode.PRO
                                    ExperienceLevel.INTERMEDIATE -> displayMode
                                }
                                displayMode = nextMode
                                persistSetupPreferences(profile = updated, mode = nextMode)
                            },
                            onUpdateBallSet = { nextBallSet ->
                                ballSetProfile = nextBallSet
                                persistSetupPreferences(ballSet = nextBallSet)
                            },
                        )
                    }
                }
            }
        }
            }

        // What choosing another shot did, said once and politely to a screen reader; nothing to see.
        shotChoiceAnnouncement?.let { announcement ->
            Box(
                modifier = Modifier
                    .size(1.dp)
                    .semantics {
                        liveRegion = LiveRegionMode.Polite
                        contentDescription = announcement
                    },
            )
        }
        LaunchedEffect(shotChoiceAnnouncement) {
            if (shotChoiceAnnouncement != null) {
                delay(SHOT_CHOICE_ANNOUNCEMENT_MS)
                shotChoiceAnnouncement = null
            }
        }

        // A stage reached is said once, on whatever screen the player is on, with See to open My Stats. A stage a recorded shot
        // brought is in that shot's snackbar instead; this waits until that one is on its way.
        LaunchedEffect(progressUi.unannounced, shotSaving) {
            if (progressUi.unannounced == null || shotSaving) return@LaunchedEffect
            val change = practiceProgress.consumeUnannounced() ?: return@LaunchedEffect
            scope.launch {
                val result = snackbarHostState.showSnackbar(
                    message = PracticeStagesWording.stageReached(change.stage),
                    actionLabel = "See",
                    duration = SnackbarDuration.Short,
                )
                if (result == SnackbarResult.ActionPerformed) navigateToSubRoute(ActiveRoute.PlayerStats)
            }
        }
        // The stats unlocking is announced once, by the plan card's snackbar; it says nothing at the start of the app.
        var statsWereUnlocked by remember { mutableStateOf<Boolean?>(null) }
        LaunchedEffect(playerStatsUi.loaded, statsUnlock.unlocked) {
            if (!playerStatsUi.loaded) return@LaunchedEffect
            val before = statsWereUnlocked
            statsWereUnlocked = statsUnlock.unlocked
            if (before == false && statsUnlock.unlocked) {
                scope.launch {
                    snackbarHostState.showSnackbar(message = UnlockStatsWording.UNLOCKED_MESSAGE, duration = SnackbarDuration.Short)
                }
            }
        }
        // One rating snapshot per session: the rating as it stands is kept as the point for the latest session.
        LaunchedEffect(playerStatsUi.rating, playerStatsUi.ratingSessionStartEpochMs) {
            val rating = playerStatsUi.rating ?: return@LaunchedEffect
            if (rating.rating == null) return@LaunchedEffect
            val sessionStart = playerStatsUi.ratingSessionStartEpochMs
            storeQuietly { RatingSnapshots.record(runoutStorage.ratingHistory, rating, sessionStart, PHYSICS_VERSION) }
        }

        // Bottom Sheets
        val breakdownPlan = activeRolling
        val breakdownFigures = planFigures
        if (showPlanBreakdown && glanceVisible && breakdownPlan != null && breakdownFigures != null) {
            PlanBreakdownSheet(
                state = PlanBreakdownState(
                    plan = breakdownPlan,
                    figures = breakdownFigures,
                    experience = playerProfile.experienceLevel,
                    simple = displayMode == AppDisplayMode.SIMPLE,
                    unlock = statsUnlock,
                    levelProfile = playerProfile,
                    youProfile = youProfile,
                    ballSet = ballSetProfile,
                    shotChoice = shotChoiceUi,
                ),
                onDismiss = { showPlanBreakdown = false },
                onOpenUnlock = { showUnlockSheet = true },
            )
        }

        if (showUnlockSheet) {
            UnlockStatsSheet(
                unlock = statsUnlock,
                playedOn = recordsPlayedShots,
                onTurnOnPlayed = ::handleTurnOnPlayed,
                onDismiss = { showUnlockSheet = false },
            )
        }

        stagesSheet?.let { target ->
            LaunchedEffect(Unit) { practiceProgress.markSheetOpened() }
            PracticeStagesSheet(
                ui = progressUi,
                pro = displayMode == AppDisplayMode.PRO,
                target = target,
                onDismiss = { stagesSheet = null },
            )
        }

        if (showGameSetupSheet) {
            GameAndTableSetupSheet(
                scenarios = scenarios,
                selectedPresetIndex = selectedPresetIndex,
                currentLayout = currentLayout,
                rulesState = rulesState,
                ballSet = ballSetProfile,
                onSelectPreset = { index ->
                    tableSession = tableSession.loadPreset(index, scenarios[index])
                    hasActiveSession = true
                    planRestartToken += 1
                    selectedShotIndex = 0
                },
                onStartBlankTable = {
                    tableSession = tableSession.blankTable()
                    planRestartToken += 1
                    hasActiveSession = true
                },
                onSelectPocketPreset = { preset ->
                    // Session only: the pocket cut is not part of the saved setup.
                    tableSession = tableSession.choosePocketPreset(preset)
                    hasActiveSession = true
                    planRestartToken += 1
                    selectedShotIndex = 0
                },
                onResizeTable = { newSpec ->
                    val next = tableSession.resizeTable(newSpec)
                    tableSession = next
                    hasActiveSession = true
                    persistSetupPreferences(tableSpec = next.table)
                },
                onSelectRules = { nextRules ->
                    tableSession = tableSession.withRules(nextRules)
                    hasActiveSession = true
                    planRestartToken += 1
                    selectedShotIndex = 0
                    persistSetupPreferences(rules = nextRules)
                },
                onDismiss = { showGameSetupSheet = false },
            )
        }

        if (showEditBallsSheet) {
            EditBallsSheet(
                currentLayout = tableUpdate?.layout ?: currentLayout,
                ballSet = ballSetProfile,
                onToggleBall = { num ->
                    editBalls { SampleLayouts.toggleObjectBall(it, num) }
                },
                onAddMissingCueBall = {
                    editBalls { SampleLayouts.addMissingBall(it, 0) }
                },
                onRequestReset = { showResetConfirmDialog = true },
                onDismiss = { showEditBallsSheet = false },
            )
        }

        feedbackSheet?.let { sheet ->
            val profile = sheet.profile
            val inUse = profile == null || profile.id == tableSession.activeProfileId
            val base = TableFeedbackEffects.baseOf(
                profile = profile ?: TableFeedbackEffects.profileFromTable("", "", tableSession.table, ""),
                previous = sheet.latest,
                sessionTable = if (inUse) tableSession.table else null,
            )
            TableFeedbackSheet(
                initial = TableFeedbackEffects.choiceOf(sheet.latest),
                tableName = profile?.profileName,
                base = base,
                displayMode = displayMode,
                onSave = { choice, name -> saveTableFeedback(sheet, choice, name) },
                onDismiss = { feedbackSheet = null },
            )
        }

        if (showStopDetails && hasStopResult) {
            YourStopSheet(ui = stopUi, onDismiss = { showStopDetails = false })
        }

        playedSheet?.let { sheet ->
            TableUpdateSheet(
                title = tableUpdateTitle(sheet.step),
                made = sheet.made,
                missReason = sheet.missReason,
                onMadeChange = { made ->
                    playedSheet = sheet.copy(
                        made = made,
                        missReason = if (made) null else sheet.missReason,
                        // No cushion follows a miss only.
                        foul = sheet.foul.takeUnless { made && it == FoulKind.NO_CUSHION },
                    )
                },
                onMissReasonChange = { reason -> playedSheet = sheet.copy(missReason = reason) },
                foul = sheet.foul,
                onFoulChange = { chosen -> playedSheet = sheet.copy(foul = chosen) },
                onMoveBalls = ::startTableUpdate,
                onTakePhoto = ::startPhotoUpdate,
                onTableFeedback = { openTableFeedback() },
                onSkip = if (activeRolling?.canAdvance == true) ::skipPlayedShot else null,
                onDismiss = { playedSheet = null },
            )
        }

        foulCheck?.let { check ->
            FoulCheckSheet(
                title = tableUpdateTitle(check.update.step),
                made = check.update.made,
                evidence = check.evidence,
                foul = check.update.foul,
                onFoulChange = { chosen -> foulCheck = check.copy(update = check.update.withFoul(chosen)) },
                onRecord = { recordAfterFoulCheck() },
                onBack = { closeFoulCheck() },
            )
        }

        if (showShotOptionsSheet) {
            ShotOptionsSheet(
                displayMode = displayMode,
                playerProfile = playerProfile,
                selectedHorizon = selectedHorizon,
                onSelectHorizon = { selectedHorizon = it },
                speedUnitsOverride = editedSpeedUnits,
                onSelectSpeedUnits = ::handleUpdateSandboxSpeed,
                showHeatZone = showHeatZone,
                onToggleHeatZone = { showHeatZone = !showHeatZone },
                showLandingCloud = showLandingCloud,
                onToggleLandingCloud = { showLandingCloud = !showLandingCloud },
                visibleSpins = visibleSpins,
                onToggleSpin = { spin ->
                    visibleSpins = if (spin in visibleSpins) visibleSpins - spin else visibleSpins + spin
                },
                clothParams = currentLayout.table.cloth,
                onUpdateClothParams = { updatedCloth ->
                    tableSession = tableSession.withCloth(updatedCloth)
                    hasActiveSession = true
                },
                tableSpec = currentLayout.table,
                onDismiss = { showShotOptionsSheet = false },
            )
        }

        if (showQuickSpinSheet) {
            QuickSpinSheet(
                customTipOffset = editedTip,
                onSelectTipOffset = ::handleUpdateSandboxTip,
                onDismiss = { showQuickSpinSheet = false },
            )
        }

        if (showDrillGuidePicker) {
            DrillGuidePickerDialog(
                drills = guideDrills,
                onPick = { source ->
                    showDrillGuidePicker = false
                    openDrillGuide(source)
                },
                onDismiss = { showDrillGuidePicker = false },
            )
        }

        if (showResetConfirmDialog) {
            AlertDialog(
                onDismissRequest = { showResetConfirmDialog = false },
                title = { Text("Reset Table Layout?") },
                text = { Text("This returns the table to the starter rack and clears your current ball edits.") },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showResetConfirmDialog = false
                            performResetWithUndo()
                        },
                    ) {
                        Text("Reset", color = RunoutColors.DangerCoral, fontWeight = FontWeight.SemiBold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showResetConfirmDialog = false }) {
                        Text("Keep Table")
                    }
                },
            )
        }

        sharedPhotoChoice?.let { photo ->
            AlertDialog(
                onDismissRequest = { sharedPhotoChoice = null },
                title = { Text(SHARED_PHOTO_DIALOG_TITLE) },
                text = { Text(SHARED_PHOTO_DIALOG_TEXT) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            sharedPhotoChoice = null
                            openSharedPhoto(photo, cancelUpdate = true)
                        },
                    ) {
                        Text(SHARED_PHOTO_START_LABEL, fontWeight = FontWeight.SemiBold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { sharedPhotoChoice = null }) {
                        Text(SHARED_PHOTO_CANCEL_LABEL)
                    }
                },
            )
        }

        if (showPrivacyDialog) {
            AlertDialog(
                onDismissRequest = { showPrivacyDialog = false },
                title = { Text("Offline & Photo Privacy") },
                text = {
                    Text("Runout works 100% offline with zero accounts. Camera and gallery photos are decoded in memory with location tags stripped.")
                },
                confirmButton = {
                    TextButton(onClick = { showPrivacyDialog = false }) {
                        Text("OK")
                    }
                },
            )
        }
        }
    }
    }
}

@Composable
internal fun RunoutPracticeScreen(
    displayMode: AppDisplayMode,
    currentLayout: TableLayout,
    totalObjectBallsCount: Int,
    rulesState: GameRulesState,
    onSelectRules: (GameRulesState) -> Unit,
    onOpenGameSetupSheet: () -> Unit,
    onOpenEditBallsSheet: () -> Unit,
    onOpenShotOptionsSheet: () -> Unit,
    onOpenQuickSpinSheet: () -> Unit,
    onEnterFullscreen: () -> Unit,
    playerProfile: PlayerProfile,
    ballSetProfile: BallSetProfile,
    onAddMissingBall: (Int) -> Unit,
    onMoveBall: (ballId: Int, newPosition: Vec2) -> Unit,
    isDraggingBall: Boolean,
    onDragStateChanged: (Boolean) -> Unit,
    isPlanning: Boolean,
    planningReadiness: PlanningReadinessResult,
    rankedShots: List<ShotRecommendation>,
    fallbackAdvice: FallbackAdvice?,
    planError: String?,
    selectedShotIndex: Int,
    onSelectShot: (Int) -> Unit,
    selectedShot: ShotRecommendation?,
    visibleSpins: Set<CueBallSpinPreset>,
    onToggleSpin: (CueBallSpinPreset) -> Unit,
    showHeatZone: Boolean,
    showLandingCloud: Boolean,
    customTipOffset: TipOffset?,
    onUpdateCustomTip: (TipOffset?) -> Unit,
    rollingPlan: RollingPlanState?,
    onSelectAlternative: (RunoutPlan) -> Unit,
    showAllStepsOverlay: Boolean,
    onPrevStep: () -> Unit,
    onNextStep: () -> Unit,
    onToggleAllStepsOverlay: () -> Unit,
    onResetStep: () -> Unit,
    playablePockets: List<PocketId>,
    customPocketOverride: PocketId?,
    onSelectPocketOverride: (PocketId?) -> Unit,
    shotChoice: ShotChoiceUi,
    defaultTipForShot: TipOffset? = null,
    defaultSpeedUnitsForShot: Double? = null,
    speedUnitsOverride: Double? = null,
    sandboxTargetBallNumber: Int? = null,
    showCueSandboxPanel: Boolean = false,
    hasSandboxOverrides: Boolean = false,
    onToggleCueSandbox: () -> Unit = onOpenQuickSpinSheet,
    onCloseCueSandbox: () -> Unit = {},
    onUpdateSandboxTip: (TipOffset?) -> Unit = onUpdateCustomTip,
    onSelectSpeedUnits: (Double?) -> Unit = {},
    onResetSandboxDefaults: () -> Unit = {},
    onUpdateClothParams: (ClothParams) -> Unit,
    onPlayed: (() -> Unit)? = null,
    showPlayedTip: Boolean = false,
    tableUpdateUi: TableUpdateUi? = null,
    plannedRestMarker: Vec2? = null,
    pathChipPosition: PathChipPosition = PathChipPosition.Default,
    onPathChipMoved: ((PathChipPosition) -> Unit)? = null,
    chances: PlanChances = PlanChances(displayMode = displayMode),
    chooseStop: ChooseStopControls? = null,
    ballInHand: BallInHandUi? = null,
    draggableBalls: Set<Int>? = null,
    cueBallDescription: String? = null,
    simulationState: RunoutSimulationState = RunoutSimulationState.Idle,
    onSimulateRunout: () -> Unit = {},
    onCancelSimulation: () -> Unit = {},
    speedAdvice: SpeedAdvice? = null,
    planLoading: PlanLoading = PlanLoading.Idle,
    glance: PlanGlanceState? = null,
    onOpenBreakdown: () -> Unit = {},
    onOpenUnlock: () -> Unit = {},
    showTableHint: Boolean = true,
    onTableHintUsed: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val activePlan = rollingPlan?.window
    val activeStep = rollingPlan?.focusStep
    val activeTargetPocketId = activeStep?.pocketId ?: selectedShot?.pocket?.id
    // While the balls are being moved after a shot, or after a recorded foul, the table shows the player's balls only: no plan
    // lines, no pocket picks. After a foul nothing can be dragged until the cue ball is placed.
    val isUpdatingTable = tableUpdateUi != null || ballInHand != null
    // The plan from the focused shot, then the other routes the planner found for that shot.
    val routePlans = remember(rollingPlan) {
        listOfNotNull(rollingPlan?.window) + rollingPlan?.alternatives.orEmpty()
    }

    // Under 600 dp the step bar takes two rows, so neither its title nor its figures are cut off.
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
    val compactWidth = maxWidth < COMPACT_PLAN_WIDTH
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = RunoutSpacing.Margin, vertical = RunoutSpacing.Card),
        verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Section),
    ) {
        // 1. Action strip, the plan at a glance and the hero pool table (above the fold)
        Column(verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
            ) {
                val gameBadge = if (rulesState.gameType == GameType.EIGHT_BALL) {
                    "${rulesState.gameType.displayName} • ${rulesState.eightBallGroup.displayNameFor(ballSetProfile)}"
                } else {
                    rulesState.gameType.displayName
                }
                HoldHint(hint = HoldHints.GAME_AND_TABLE) {
                    FilterChip(
                        selected = false,
                        onClick = onOpenGameSetupSheet,
                        modifier = Modifier.defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
                        label = { Text("$gameBadge • ${currentLayout.table.name} ▾") },
                    )
                }
                HoldHint(hint = HoldHints.EDIT_BALLS) {
                    FilterChip(
                        selected = false,
                        onClick = onOpenEditBallsSheet,
                        modifier = Modifier.defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
                        label = { Text("Edit Balls ($totalObjectBallsCount)") },
                    )
                }
                HoldHint(hint = HoldHints.SHOT_OPTIONS) {
                    FilterChip(
                        selected = false,
                        onClick = onOpenShotOptionsSheet,
                        modifier = Modifier.defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
                        label = { Text("Shot Options") },
                    )
                }
            }

            // The plan at a glance: what the shots on the table add up to; one tap opens the breakdown.
            if (glance != null) {
                PlanGlanceCard(state = glance, onOpenBreakdown = onOpenBreakdown, onOpenUnlock = onOpenUnlock)
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(RunoutSpacing.Card),
                    verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
                ) {
                    if (tableUpdateUi != null) {
                        TableUpdateBanner(ui = tableUpdateUi)
                    }

                    PocketChooserHost(ui = shotChoice, modifier = Modifier.fillMaxWidth()) {
                        PoolTableCanvas(
                            layout = currentLayout,
                            selectedShot = if (isUpdatingTable) null else selectedShot,
                            modifier = Modifier.fillMaxWidth(),
                            ballSet = ballSetProfile,
                            onMoveBall = if (ballInHand != null) null else onMoveBall,
                            onDragStateChanged = { dragging ->
                                if (dragging && showTableHint) onTableHintUsed()
                                onDragStateChanged(dragging)
                            },
                            visibleSpins = visibleSpins,
                            activeRunoutPlan = if (isUpdatingTable) null else activePlan,
                            // The window starts at the focused shot: one line set in Step mode, all of it in All mode.
                            focusedStepIndex = if (showAllStepsOverlay) null else 0,
                            isDraggingBall = isDraggingBall,
                            availablePockets = if (planningReadiness.isReady && !isUpdatingTable) shotChoice.pockets else emptyList(),
                            onSelectPocket = if (planningReadiness.isReady && !isUpdatingTable) { pocketId, anchor ->
                                if (showTableHint) onTableHintUsed()
                                shotChoice.onTapPocket(pocketId, anchor)
                            } else null,
                            onTapCueBall = if (planningReadiness.isReady && !isUpdatingTable) {
                                {
                                    if (showTableHint) onTableHintUsed()
                                    onToggleCueSandbox()
                                }
                            } else null,
                            highlightCueBall = !isUpdatingTable && (showCueSandboxPanel || hasSandboxOverrides),
                            showHeatZone = displayMode == AppDisplayMode.PRO && showHeatZone,
                            showLandingCloud = if (displayMode == AppDisplayMode.SIMPLE) true else showLandingCloud,
                            displayMode = displayMode,
                            onToggleFullscreen = onEnterFullscreen,
                            fallbackAdvice = if (isUpdatingTable) null else fallbackAdvice,
                            plannedRestMarker = plannedRestMarker,
                            pathChipPosition = pathChipPosition,
                            onPathChipMoved = onPathChipMoved,
                            chooseStopHandle = chooseStop?.handle,
                            chooseStopOverlay = chooseStop?.overlay ?: ChooseStopOverlay(),
                            onChooseStopDrag = chooseStop?.onDrag,
                            onChooseStopReleased = chooseStop?.onReleased,
                            onChooseStopCancelled = chooseStop?.onCancelled,
                            draggableBallNumbers = draggableBalls,
                            cueBallDescription = cueBallDescription,
                            tableMargin = TABLE_MARGIN,
                        )
                    }

                    if (ballInHand != null) {
                        StepPlaybackControlBar(
                            rollingPlan = null,
                            selectedShot = null,
                            ballSetProfile = ballSetProfile,
                            tableSpec = currentLayout.table,
                            showAllStepsOverlay = false,
                            isPlanning = false,
                            onPrevStep = onPrevStep,
                            onNextStep = onNextStep,
                            onToggleAllSteps = onToggleAllStepsOverlay,
                            onResetStep = onResetStep,
                            onPlayed = onPlayed,
                            foulRunOver = true,
                        )
                    } else if (planningReadiness.isReady && !isUpdatingTable) {
                        StepPlaybackControlBar(
                            rollingPlan = rollingPlan,
                            selectedShot = selectedShot,
                            ballSetProfile = ballSetProfile,
                            tableSpec = currentLayout.table,
                            showAllStepsOverlay = showAllStepsOverlay,
                            isPlanning = isPlanning,
                            onPrevStep = onPrevStep,
                            onNextStep = onNextStep,
                            onToggleAllSteps = onToggleAllStepsOverlay,
                            onResetStep = onResetStep,
                            onTapCueHitGuide = onToggleCueSandbox,
                            fallbackAdvice = fallbackAdvice,
                            onPlayed = onPlayed,
                            showPlayedTip = showPlayedTip,
                            chances = chances,
                            stopLine = chooseStop?.ui?.barLine(),
                            controlsLocked = chooseStop?.isDragging == true,
                            planLoading = planLoading,
                            compactWidth = compactWidth,
                        )

                        // The chips are Pro's; Simple chooses a pocket by tapping it on the table.
                        if (displayMode == AppDisplayMode.PRO && rollingPlan != null &&
                            (playablePockets.size > 1 || customPocketOverride != null)
                        ) {
                            PocketSelectorStrip(
                                playablePockets = playablePockets,
                                activePocketId = activeTargetPocketId,
                                customPocketOverride = customPocketOverride,
                                onSelectPocketOverride = onSelectPocketOverride,
                            )
                        }

                        AnimatedVisibility(
                            visible = showCueSandboxPanel,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut(),
                        ) {
                            val resolvedTip = customTipOffset
                                ?: activeStep?.recommendedTip
                                ?: defaultTipForShot
                                ?: TipOffset()
                            val resolvedSpeed = speedUnitsOverride
                                ?: activeStep?.recommendedSpeedUnits
                                ?: defaultSpeedUnitsForShot
                                ?: 4.5
                            val cueToGhostMeters = activeStep?.compensatedAim?.geometricAim?.cueToGhostDistanceMeters
                                ?: selectedShot?.aim?.cueToGhostDistanceMeters
                            val resolvedAim = activeStep?.compensatedAim?.geometricAim
                                ?: selectedShot?.aim
                            val resolvedPocket = activeStep?.pocketId?.let { currentLayout.table.pocketById(it) }
                                ?: selectedShot?.pocket
                            val resolvedTargetNumber = sandboxTargetBallNumber
                                ?: activeStep?.targetBall?.number
                                ?: selectedShot?.targetBall?.number
                            CueBallSandboxPanel(
                                activeTip = resolvedTip,
                                defaultTip = defaultTipForShot ?: activeStep?.recommendedTip,
                                customTipOffset = customTipOffset,
                                activeSpeedUnits = resolvedSpeed,
                                speedUnitsOverride = speedUnitsOverride,
                                lockedTargetBallNumber = sandboxTargetBallNumber,
                                hasOverrides = hasSandboxOverrides,
                                onUpdateTip = onUpdateSandboxTip,
                                onUpdateSpeedUnits = onSelectSpeedUnits,
                                onResetDefaults = onResetSandboxDefaults,
                                onClose = onCloseCueSandbox,
                                compactVertical = false,
                                cueToObjectDistanceMeters = cueToGhostMeters,
                                activeAim = resolvedAim,
                                activePocket = resolvedPocket,
                                activeTargetBallNumber = resolvedTargetNumber,
                                playerProfile = playerProfile,
                                tableSpec = currentLayout.table,
                                displayMode = displayMode,
                            )
                        }
                    }

                    // The hint line shows until the player first drags a ball or taps the cue ball or a pocket; after that the row
                    // is only there while the table is being updated after a shot.
                    val rowMessage = when {
                        tableUpdateUi != null -> tableUpdateUi.hint
                        isUpdatingTable -> "Place the cue ball to keep practising"
                        !showTableHint -> null
                        isDraggingBall -> "Release ball to re-plan"
                        shotChoice.offersChoice && rollingPlan != null ->
                            "Drag balls • Tap white ball for spin & speed • ${ShotChoiceWording.pocketHint(shotChoice.choosesBall)}"
                        else -> "Drag balls • Tap white ball for spin & speed"
                    }
                    if (rowMessage != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(36.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            // The wait takes the hint's place once it has lasted past the show delay; until then the hint stays.
                            val waitShown = planLoading.wait != null && planLoading.inline.showing &&
                                tableUpdateUi == null && !isUpdatingTable && !isDraggingBall
                            if (waitShown) {
                                InlineLoader(
                                    state = planLoading.inline,
                                    phrase = planLoading.phrase,
                                    modifier = Modifier.weight(1f),
                                    announceKey = LoadingPhrases.PLAN_ANNOUNCE_KEY,
                                )
                            } else {
                                Text(
                                    text = rowMessage,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isDraggingBall) {
                                        RunoutColors.WarningAmber
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (displayMode == AppDisplayMode.PRO && showHeatZone && !isUpdatingTable) {
                                Text(
                                    text = "Heat Zone ON",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.secondary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }

        // After a recorded foul the Ball in Hand card takes the shot card's place.
        if (ballInHand != null) {
            BallInHandCard(ui = ballInHand)
            return@Column
        }

        // 2. Mandatory Readiness Pause Guardrail
        if (!planningReadiness.isReady) {
            PlanningPausedCard(
                readiness = planningReadiness,
                rulesState = rulesState,
                ballSet = ballSetProfile,
                onSelectRules = onSelectRules,
                onAddMissingBall = onAddMissingBall,
            )
            return@Column
        }

        if (planError != null) {
            Text(
                text = planError,
                style = MaterialTheme.typography.bodyMedium,
                color = RunoutColors.DangerCoral,
            )
        }

        // 3. Hero Recommended Shot Section (Simple vs. Pro). A table with no direct pot gets the fallback card instead;
        // a table whose only pot is a long shot gets the card beside the shot, after the hero card.
        if (fallbackAdvice != null && rollingPlan?.window == null) {
            FallbackAdviceCard(
                advice = fallbackAdvice,
                displayMode = displayMode,
                ballSet = ballSetProfile,
                tableSpec = currentLayout.table,
                title = "No Direct Pot",
                chances = chances,
            )
        } else if (displayMode == AppDisplayMode.SIMPLE) {
            SimpleModeShotSection(
                rollingPlan = rollingPlan,
                fallbackShot = selectedShot,
                allPlans = routePlans,
                onSelectRoute = { index -> if (index > 0) routePlans.getOrNull(index)?.let(onSelectAlternative) },
                ballSet = ballSetProfile,
                tableSpec = currentLayout.table,
                onOpenQuickSpinSheet = onOpenQuickSpinSheet,
                onToggleCueSandbox = onToggleCueSandbox,
                saferOption = fallbackAdvice,
                chances = chances,
                speedAdvice = speedAdvice,
                chosenStop = chooseStop?.ui,
                planLoading = planLoading,
            )
        } else {
            ProModeStrategySection(
                rollingPlan = rollingPlan,
                selectedShot = selectedShot,
                saferOption = fallbackAdvice,
                runoutPlans = routePlans,
                onSelectRoute = { index -> if (index > 0) routePlans.getOrNull(index)?.let(onSelectAlternative) },
                rankedShots = rankedShots,
                selectedShotIndex = selectedShotIndex,
                onSelectShot = onSelectShot,
                ballSetProfile = ballSetProfile,
                visibleSpins = visibleSpins,
                onToggleSpin = onToggleSpin,
                customTipOffset = customTipOffset,
                onUpdateCustomTip = onUpdateCustomTip,
                onOpenQuickSpinSheet = onOpenQuickSpinSheet,
                onToggleCueSandbox = onToggleCueSandbox,
                tableSpec = currentLayout.table,
                onUpdateClothParams = onUpdateClothParams,
                chances = chances,
                simulationState = simulationState,
                onSimulateRunout = onSimulateRunout,
                onCancelSimulation = onCancelSimulation,
                speedAdvice = speedAdvice,
                chosenStop = chooseStop?.ui,
                planLoading = planLoading,
            )
        }
    }
    }
}

/** The screen width under which the step bar takes two rows. */
private val COMPACT_PLAN_WIDTH: Dp = 600.dp

/** How long "Stopped" stays on screen after the read of a shared photo was cancelled. */
private const val SHARED_PHOTO_STOPPED_SHOWN_MS: Long = 1_200L

/** How long what a choice of another shot did stays in the live region a screen reader reads. */
private const val SHOT_CHOICE_ANNOUNCEMENT_MS: Long = 4_000L

/** Test tag of the shot card's line that advises a harder or softer stroke. */
internal const val SPEED_ADVICE_LINE_TAG = "speed-advice-line"

internal const val SIMULATE_RACKS_LABEL: String = "Simulate 100 racks"
private const val SIMULATION_ANNOUNCE_KEY: String = "simulation"
internal const val SIMULATION_CANCEL_LABEL: String = "Cancel"

/**
 * Pro only: plays the rest of the rack 100 times with the player's own accuracy and reports how often it was cleared.
 * It runs on demand (it can take up to a minute on a phone), shows its progress and can be cancelled; any change to the
 * table ends it.
 */
@Composable
internal fun RunoutSimulationCard(
    state: RunoutSimulationState,
    onSimulate: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CollapsibleSectionCard(
        title = "Simulate Run-Out Rate",
        summary = when (state) {
            RunoutSimulationState.Idle -> "Play the rest of this rack 100 times"
            is RunoutSimulationState.Running -> "${LoadingPhrases.PLAYING_RACKS}: ${state.done} of ${state.total}"
            is RunoutSimulationState.Finished -> simulatedRunoutText(state.result)
        },
        modifier = modifier,
        initiallyExpanded = false,
    ) {
        when (state) {
            RunoutSimulationState.Idle -> {
                Text(
                    text = "Plays the rest of this rack 100 times with your accuracy and counts how often it is " +
                        "cleared. It can take up to a minute on a phone.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = onSimulate,
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
                ) {
                    Text(SIMULATE_RACKS_LABEL)
                }
            }
            is RunoutSimulationState.Running -> {
                // The player pressed the button and knows it is long, so the count shows at once.
                DeterminateLoader(
                    title = LoadingPhrases.PLAYING_RACKS,
                    done = state.done,
                    total = state.total,
                    announceKey = SIMULATION_ANNOUNCE_KEY,
                )
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
                ) {
                    Text(SIMULATION_CANCEL_LABEL)
                }
            }
            is RunoutSimulationState.Finished -> {
                Text(
                    text = simulatedRunoutText(state.result),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Assumes you play every ball. Shot 1 is the shot on the table now.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = onSimulate,
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
                ) {
                    Text(SIMULATE_RACKS_LABEL)
                }
            }
        }
    }
}

/** Title of the fallback card: the kind of shot and the balls it involves. */
internal fun fallbackTitle(advice: FallbackAdvice): String {
    val balls = advice.targetBallNumbers
    return when (advice.kind) {
        FallbackKind.COMBINATION ->
            "Combination: #${balls.first()} into #${balls.getOrNull(1)} -> ${advice.pocketId?.displayName ?: "pocket"}"
        FallbackKind.KICK -> "Kick: one cushion to #${balls.first()}"
        FallbackKind.SAFETY -> "Safety: hit #${balls.first()}, leave no pot"
    }
}

/** What the fallback card's chance figure measures, in a few words. */
internal fun fallbackChanceLabel(kind: FallbackKind): String = when (kind) {
    FallbackKind.COMBINATION -> "Make"
    FallbackKind.KICK -> "Legal hit"
    FallbackKind.SAFETY -> "No pot left"
}

/**
 * Shown in place of the shot card for an edited shot that does not play as set (it misses, scratches or drops another
 * ball). The title and body say what the edit does ([notPlayableAsSetWording] reads it from [refusal], the planner's
 * answer for the step); the step bar says why Next is unavailable. The title is a polite live region, so a screen
 * reader announces the result of the edit once.
 */
@Composable
private fun NotPlayableAsSetCard(refusal: AdvanceRefusal?) {
    val wording = notPlayableAsSetWording(refusal)
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = RunoutColors.WarningAmber.copy(alpha = 0.12f)),
        border = BorderStroke(1.2.dp, RunoutColors.WarningAmber.copy(alpha = 0.70f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(RunoutSpacing.Margin),
            verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
        ) {
            Text(
                text = wording.title,
                modifier = Modifier
                    .testTag(NOT_PLAYABLE_TITLE_TAG)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = RunoutColors.WarningAmber,
            )
            Text(
                text = wording.body,
                modifier = Modifier.testTag(NOT_PLAYABLE_BODY_TAG),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/** Test tag of the title of the "doesn't work as set" card. */
internal const val NOT_PLAYABLE_TITLE_TAG: String = "not_playable_title"

/** Test tag of the body of the "doesn't work as set" card. */
internal const val NOT_PLAYABLE_BODY_TAG: String = "not_playable_body"

/**
 * The advice card: in place of the recommended shot when the legal ball has no direct pot ([title] "No Direct Pot"),
 * or beside a shot that is a long shot ("A Safer Option"). The kind of shot, one sentence of reasoning and three data
 * points (speed, spin, chance); Pro mode adds the numbers behind them.
 */
@Composable
internal fun FallbackAdviceCard(
    advice: FallbackAdvice,
    displayMode: AppDisplayMode,
    ballSet: BallSetProfile,
    tableSpec: TableSpec,
    title: String,
    chances: PlanChances = PlanChances(displayMode = displayMode),
) {
    val unitSystem = LocalUnitSystem.current
    val shownChances = chances.copy(displayMode = displayMode)
    Column(verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element)) {
        RunoutSectionHeader(title = title)
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(RunoutSpacing.Margin),
                verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Card),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    BallNumberBadge(
                        ballNumber = advice.targetBallNumbers.first(),
                        ballSet = ballSet,
                        sizeDp = 24.dp,
                    )
                    Text(
                        text = fallbackTitle(advice),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Text(
                    text = advice.reason,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = formatSpeedReadout(advice.speedUnits, tableSpec, displayMode, unitSystem),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.tertiary,
                )
                Text(
                    text = "Spin: ${plainTipLabel(advice.tip)}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                val chanceLine = fallbackChanceLine(
                    advice = advice,
                    chances = shownChances,
                    legacy = "${fallbackChanceLabel(advice.kind)}: ${formatPercentInt(advice.outcomeProbability)} %",
                )
                if (chanceLine != null) {
                    Text(
                        text = chanceLine,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (displayMode == AppDisplayMode.PRO) {
                    Text(
                        text = fallbackProDetails(advice, unitSystem, tableSpec, showSafetyChance = shownChances.showSafetyChance),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * The numbers behind the fallback card, for Pro mode. A safety's own figure ("No pot left") is left out when the card
 * words the chance as "Safety works" or, with [showSafetyChance] off, leaves it out.
 */
internal fun fallbackProDetails(
    advice: FallbackAdvice,
    units: UnitSystem,
    tableSpec: TableSpec = TableSpec.nineFootPool(),
    showSafetyChance: Boolean = true,
): String {
    val safetyFigureReplaced = advice.kind == FallbackKind.SAFETY &&
        (!showSafetyChance || (advice.safetySuccess?.samplesRun ?: 0) > 0)
    val parts = mutableListOf<String>()
    if (!safetyFigureReplaced) {
        parts += "${fallbackChanceLabel(advice.kind)} ${formatOneDecimal(advice.outcomeProbability * 100.0)} %"
    }
    parts += listOf(
        formatSpeedReadout(advice.speedUnits, tableSpec, AppDisplayMode.PRO, units),
        "tip side ${formatTwoDecimals(advice.tip.sideRatio)} R, height ${formatTwoDecimals(advice.tip.verticalRatio)} R",
    )
    advice.cushionPoint?.let { parts += "cushion point x ${units.coordinate(it.x)}, y ${units.coordinate(it.y)}" }
    advice.cueBallRest?.let { parts += "cue ball stops at x ${units.coordinate(it.x)}, y ${units.coordinate(it.y)}" }
    return parts.joinToString(" · ")
}

private fun formatTwoDecimals(value: Double): String {
    val hundredths = (value * 100.0).roundToInt()
    val sign = if (hundredths < 0) "-" else ""
    val magnitude = abs(hundredths)
    return "$sign${magnitude / 100}.${(magnitude % 100).toString().padStart(2, '0')}"
}

@Composable
internal fun SimpleModeShotSection(
    rollingPlan: RollingPlanState?,
    fallbackShot: ShotRecommendation?,
    allPlans: List<RunoutPlan>,
    onSelectRoute: (Int) -> Unit,
    ballSet: BallSetProfile,
    tableSpec: TableSpec,
    onOpenQuickSpinSheet: () -> Unit,
    onToggleCueSandbox: () -> Unit = onOpenQuickSpinSheet,
    saferOption: FallbackAdvice? = null,
    chances: PlanChances = PlanChances(),
    speedAdvice: SpeedAdvice? = null,
    chosenStop: ChosenStopUi? = null,
    planLoading: PlanLoading = PlanLoading.Idle,
) {
    val unitSystem = LocalUnitSystem.current
    Column(verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element)) {
        val activePlan = rollingPlan?.window
        val steps = activePlan?.steps.orEmpty()
        val activeStep = steps.firstOrNull()
        val nextStep = steps.getOrNull(1)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RunoutSectionHeader(
                title = if (activeStep != null) "Shot ${activeStep.stepNumber}" else "Recommended Shot",
                modifier = Modifier.weight(1f),
            )
            GlossaryInfoButton(
                term = MAKE_POSITION_RUNOUT_TERM,
                explanation = MAKE_POSITION_RUNOUT_EXPLANATION,
            )
        }

        // The shot card is a loader while the plan for a changed table is worked out; it never says there is nothing to
        // play before the planner has finished.
        LoaderOrContent(
            state = planLoading.card,
            phrase = planLoading.phrase,
            announceKey = LoadingPhrases.PLAN_ANNOUNCE_KEY,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element)) {
                if (activePlan != null && activeStep != null) {
                    val speedReadout = formatSpeedReadout(activeStep.recommendedSpeedUnits, tableSpec, AppDisplayMode.SIMPLE, unitSystem)
                    // Part of the Speed data point: it words the same speed against the table in use, so the card keeps its numbers.
                    val speedAdviceLine = speedAdvice?.simpleLine(activeStep.recommendedSpeedUnits)
                    val tipWord = plainTipLabel(activeStep.recommendedTip)
                    val tightness = computeShotTightness(activeStep, nextStep)

                    // What a miss costs: the line under the pair, and the one-time announcement when an edit flips it.
                    val edited = rollingPlan?.showsFocusEdit == true
                    val missLine = if (activeStep.legalAsPlanned) {
                        MissLineWording.line(activeStep.uncertainty, edited = edited, simple = true)
                    } else {
                        null
                    }
                    val missAnnouncement = rememberMissLineAnnouncement(
                        key = activeStep.stepNumber to activeStep.targetBall.number,
                        isFoul = if (activeStep.legalAsPlanned) MissLineWording.isFoul(activeStep.uncertainty) else null,
                        lineText = missLine?.text,
                        edited = edited,
                    )

                    if (!activeStep.legalAsPlanned) {
                        NotPlayableAsSetCard(rollingPlan?.let { RollingRunoutPlanner.advanceRefusalReason(it) })
                    } else Card(
                        modifier = Modifier.fillMaxWidth().dimmedWhileUpdating(planLoading.dimsFigures),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(RunoutSpacing.Margin),
                            verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Card),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                BallNumberBadge(
                                    ballNumber = activeStep.targetBall.number,
                                    ballSet = ballSet,
                                    sizeDp = 24.dp,
                                )
                                Text(
                                    text = "Ball #${activeStep.targetBall.number} -> ${activeStep.pocketId.displayName}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Micro)) {
                                ShotDifficultyPairRow(
                                    makeProbability = activeStep.uncertainty.makeProbability,
                                    positionProbability = activeStep.positionChance,
                                )
                                if (missLine != null) MissLineRow(line = missLine, announcement = missAnnouncement)
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Card),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CueBallHitGuide(
                                    tipOffset = activeStep.recommendedTip,
                                    tightness = tightness,
                                    showAxisLabels = true,
                                    onClick = onToggleCueSandbox,
                                    modifier = Modifier.size(68.dp),
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = speedReadout,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.tertiary,
                                    )
                                    if (speedAdviceLine != null) {
                                        Text(
                                            text = speedAdviceLine,
                                            modifier = Modifier.testTag(SPEED_ADVICE_LINE_TAG),
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.tertiary,
                                        )
                                    }
                                    Text(
                                        text = "Spin: $tipWord",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = "Zone: ${shotTightnessLabel(tightness)} sweet spot (pinch table to zoom • tap white ball for spin)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }

                            // The cue ball stop the player chose: a sub-row of this card, below the speed line.
                            if (chosenStop != null) YourStopBlock(ui = chosenStop)

                            if (activeStep.uncertainty.scratchProbability >= 0.25) {
                                val scratchPct = formatPercentInt(activeStep.uncertainty.scratchProbability)
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(8.dp),
                                    color = RunoutColors.DangerCoral.copy(alpha = 0.14f),
                                ) {
                                    Text(
                                        text = "Scratch risk ($scratchPct %) — adjust spin or speed",
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = RunoutColors.DangerCoral,
                                    )
                                }
                            }

                            if (activePlan.problemBalls.isNotEmpty()) {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(8.dp),
                                    color = RunoutColors.WarningAmber.copy(alpha = 0.12f),
                                ) {
                                    Text(
                                        text = "Tip: Ball #${activePlan.problemBalls.first().ballNumber} is tied up — look for an open breakout.",
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = RunoutColors.WarningAmber,
                                    )
                                }
                            }

                            OutlinedButton(
                                onClick = onToggleCueSandbox,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                            ) {
                                Text("Sandbox: Spin & Speed ($tipWord)")
                            }
                        }
                    }

                    if (saferOption != null) {
                        FallbackAdviceCard(
                            advice = saferOption,
                            displayMode = AppDisplayMode.SIMPLE,
                            ballSet = ballSet,
                            tableSpec = tableSpec,
                            title = SAFER_OPTION_TITLE,
                            chances = chances,
                        )
                    }

                    if (activeStep.legalAsPlanned) {
                        CollapsibleSectionCard(
                            title = "Why this shot?",
                            summary = if (activePlan.steps.size >= 2) {
                                "Sets up ${activePlan.steps.drop(1).joinToString(" -> ") { "#${it.targetBall.number}" }}"
                            } else {
                                "Highest make chance on the table"
                            },
                            initiallyExpanded = false,
                        ) {
                            if (activePlan.steps.size >= 2) {
                                Text(
                                    text = "Next balls in order: ${activePlan.steps.joinToString(" -> ") { "#${it.targetBall.number} (${it.pocketId.displayName})" }}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            activePlan.explanationReasons.forEach { reason ->
                                Text(
                                    text = "• $reason",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    if (allPlans.size > 1) {
                        CollapsibleSectionCard(
                            title = "Alternative Shot Routes (${allPlans.size - 1})",
                            summary = "Tap to compare other run-out sequences",
                            initiallyExpanded = false,
                        ) {
                            allPlans.forEachIndexed { index, plan ->
                                RunoutPlanCard(
                                    rank = index + 1,
                                    plan = plan,
                                    ballSet = ballSet,
                                    tableSpec = tableSpec,
                                    displayMode = AppDisplayMode.SIMPLE,
                                    isSelected = index == 0,
                                    onClick = { onSelectRoute(index) },
                                )
                            }
                        }
                    }
                } else if (fallbackShot != null) {
                    // The tip that gives the recommended spin state at the object ball for this distance and speed.
                    val solvedTip = fallbackShot.solvedTip(tableSpec)
                    val fallbackTip = solvedTip ?: TipOffset()
                    val fallbackTightness = computeShotTightness(fallbackShot)
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(RunoutSpacing.Margin),
                            horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Card),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CueBallHitGuide(
                                tipOffset = fallbackTip,
                                tightness = fallbackTightness,
                                showAxisLabels = true,
                                onClick = onToggleCueSandbox,
                                modifier = Modifier.size(68.dp),
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = "Best Direct Pot: Ball #${fallbackShot.targetBall.number} -> ${fallbackShot.pocket.id.displayName}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "${formatSpeedReadout(fallbackShot.recommendedSpeedUnits, tableSpec, AppDisplayMode.SIMPLE, unitSystem)} • Spin: " +
                                        if (solvedTip != null) {
                                            plainTipLabel(solvedTip)
                                        } else {
                                            "${impactStateWord(fallbackShot.recommendedSpin)} is out of reach at this speed"
                                        },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "Make ${formatPercentInt(fallbackShot.makeProbability)} % • " +
                                        "${shotTightnessLabel(fallbackTightness)} sweet spot",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                } else {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Text(
                            text = if (rollingPlan?.isRackComplete == true) {
                                "Rack complete. Every ball in the plan has been accepted. Press Prev to revisit a shot."
                            } else {
                                "No open legal pots found from this cue ball position. Try dragging balls or playing a safety."
                            },
                            modifier = Modifier.padding(RunoutSpacing.Margin),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ProModeStrategySection(
    rollingPlan: RollingPlanState?,
    selectedShot: ShotRecommendation?,
    saferOption: FallbackAdvice?,
    runoutPlans: List<RunoutPlan>,
    onSelectRoute: (Int) -> Unit,
    rankedShots: List<ShotRecommendation>,
    selectedShotIndex: Int,
    onSelectShot: (Int) -> Unit,
    ballSetProfile: BallSetProfile,
    visibleSpins: Set<CueBallSpinPreset>,
    onToggleSpin: (CueBallSpinPreset) -> Unit,
    customTipOffset: TipOffset?,
    onUpdateCustomTip: (TipOffset?) -> Unit,
    onOpenQuickSpinSheet: () -> Unit,
    onToggleCueSandbox: () -> Unit = onOpenQuickSpinSheet,
    tableSpec: TableSpec,
    onUpdateClothParams: (ClothParams) -> Unit,
    chances: PlanChances = PlanChances(displayMode = AppDisplayMode.PRO),
    simulationState: RunoutSimulationState = RunoutSimulationState.Idle,
    onSimulateRunout: () -> Unit = {},
    onCancelSimulation: () -> Unit = {},
    speedAdvice: SpeedAdvice? = null,
    chosenStop: ChosenStopUi? = null,
    planLoading: PlanLoading = PlanLoading.Idle,
) {
    val activePlan = rollingPlan?.window
    val clothParams = tableSpec.cloth
    Column(verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Section)) {
        // Hero Runout / Shot Card
        Column(verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RunoutSectionHeader(
                    title = activePlan?.steps?.firstOrNull()?.let { "Shot ${it.stepNumber}" } ?: "Shot Analysis",
                    modifier = Modifier.weight(1f),
                )
                GlossaryInfoButton(
                    term = MAKE_POSITION_RUNOUT_TERM,
                    explanation = MAKE_POSITION_RUNOUT_EXPLANATION,
                )
            }
            val proStep = activePlan?.steps?.firstOrNull()
            val proEdited = rollingPlan?.showsFocusEdit == true
            val proMissLine = if (proStep != null && proStep.legalAsPlanned) {
                MissLineWording.line(proStep.uncertainty, edited = proEdited, simple = false)
            } else {
                null
            }
            val proMissAnnouncement = rememberMissLineAnnouncement(
                key = proStep?.let { it.stepNumber to it.targetBall.number } ?: 0,
                isFoul = proStep?.takeIf { it.legalAsPlanned }?.let { MissLineWording.isFoul(it.uncertainty) },
                lineText = proMissLine?.text,
                edited = proEdited,
            )
            if (proStep?.legalAsPlanned == false) {
                NotPlayableAsSetCard(rollingPlan?.let { RollingRunoutPlanner.advanceRefusalReason(it) })
            } else Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(RunoutSpacing.Margin),
                    verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Card),
                ) {
                    // While the plan for a changed table is worked out the card says so; the figures of a plan that is only
                    // being redone stay, dimmed.
                    LoaderOrContent(
                        state = planLoading.card,
                        phrase = planLoading.phrase,
                        announceKey = LoadingPhrases.PLAN_ANNOUNCE_KEY,
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().dimmedWhileUpdating(planLoading.dimsFigures),
                            verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Card),
                        ) {
                            if (activePlan != null && activePlan.steps.isNotEmpty()) {
                                ActivePlanReadoutBar(
                                    plan = activePlan,
                                    tableSpec = tableSpec,
                                    onTapCueHitGuide = onToggleCueSandbox,
                                    speedAdvice = speedAdvice,
                                    missLine = proMissLine,
                                    missAnnouncement = proMissAnnouncement,
                                )
                                // The cue ball stop the player chose, under the focused step.
                                if (chosenStop != null) YourStopBlock(ui = chosenStop)
                            } else if (selectedShot != null) {
                                SelectedShotReadoutBar(
                                    shot = selectedShot,
                                    tableSpec = tableSpec,
                                    onTapCueHitGuide = onToggleCueSandbox,
                                )
                            } else {
                                Text(
                                    text = "No direct legal pots or multi-shot plan available for this layout.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    SpinPathToggleRow(
                        visibleSpins = visibleSpins,
                        recommendedSpin = selectedShot?.recommendedSpin,
                        onToggleSpin = onToggleSpin,
                    )
                }
            }
        }

        if (saferOption != null) {
            FallbackAdviceCard(
                advice = saferOption,
                displayMode = AppDisplayMode.PRO,
                ballSet = ballSetProfile,
                tableSpec = tableSpec,
                title = SAFER_OPTION_TITLE,
                chances = chances,
            )
        }

        if (activePlan != null && activePlan.steps.isNotEmpty()) {
            RunoutSimulationCard(
                state = simulationState,
                onSimulate = onSimulateRunout,
                onCancel = onCancelSimulation,
            )
        }

        if (activePlan != null && activePlan.problemBalls.isNotEmpty()) {
            ProblemBallsCard(
                plan = activePlan,
                ballSet = ballSetProfile,
            )
        }

        CollapsibleSectionCard(
            title = "2D Cue-Tip Spin & English",
            summary = if (customTipOffset == null) {
                "Auto Spin • Squirt & Throw compensation active"
            } else {
                "Manual: ${formatTipDescription(customTipOffset)}"
            },
            initiallyExpanded = false,
        ) {
            CueTipEnglishCard(
                customTipOffset = customTipOffset,
                recommendedStep = rollingPlan?.focusStep,
                tableSpec = tableSpec,
                onUpdateCustomTip = onUpdateCustomTip,
            )
        }

        CollapsibleSectionCard(
            title = "Table Surface (Cloth Roll & Rail Bounce)",
            summary = "μr=${formatOneDecimal(clothParams.rollingResistanceMuR * 1000.0)}×10⁻³ • ec=${formatSignedTwoDecimals(clothParams.cushionRestitutionEc).removePrefix("+")}",
            initiallyExpanded = false,
        ) {
            AssumedSurfaceControlCard(
                title = "Surface: Assumed Cloth Roll & Rail Density",
                clothParams = clothParams,
                presetLabels = PLANNER_SURFACE_PRESET_LABELS,
                rollStepperTitle = "Cloth Roll (μr)",
                railStepperTitle = "Rail Bounce (ec)",
                onUpdateClothParams = onUpdateClothParams,
            )
        }

        if (runoutPlans.size > 1) {
            CollapsibleSectionCard(
                title = "All Run-Out Plans (${runoutPlans.size})",
                summary = "Compare expected clear probabilities",
                initiallyExpanded = false,
            ) {
                runoutPlans.forEachIndexed { index, plan ->
                    RunoutPlanCard(
                        rank = index + 1,
                        plan = plan,
                        ballSet = ballSetProfile,
                        tableSpec = tableSpec,
                        displayMode = AppDisplayMode.PRO,
                        isSelected = index == 0,
                        onClick = { onSelectRoute(index) },
                    )
                }
            }
        }

        CollapsibleSectionCard(
            title = "Ranked Legal Pots (${rankedShots.size})",
            summary = "Geometric cut & 2-ball shape reference",
            initiallyExpanded = false,
        ) {
            if (rankedShots.isEmpty()) {
                Text(
                    text = "No direct legal pots available for this layout.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                rankedShots.forEachIndexed { index, shot ->
                    ShotRecommendationCard(
                        rank = index + 1,
                        shot = shot,
                        ballSet = ballSetProfile,
                        tableSpec = tableSpec,
                        isSelected = index == selectedShotIndex,
                        onClick = { onSelectShot(index) },
                    )
                }
            }
        }
    }
}

@Composable
private fun DrawerSectionLabel(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun DrawerNavItem(
    label: String,
    icon: RunoutIcon,
    selected: Boolean,
    onClick: () -> Unit,
) {
    NavigationDrawerItem(
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
        },
        icon = {
            RunoutVectorIcon(
                icon = icon,
                tint = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        },
        selected = selected,
        onClick = onClick,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
    )
}

@Composable
private fun PlanningPausedCard(
    readiness: PlanningReadinessResult,
    rulesState: GameRulesState,
    ballSet: BallSetProfile,
    onSelectRules: (GameRulesState) -> Unit,
    onAddMissingBall: (Int) -> Unit,
) {
    val amber = RunoutColors.WarningAmber
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = amber.copy(alpha = 0.12f)),
        border = BorderStroke(1.2.dp, amber.copy(alpha = 0.70f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(RunoutSpacing.Margin),
            verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
        ) {
            Text(
                text = "Planning Paused — ${readiness.headline}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = amber,
            )
            Text(
                text = readiness.guidance,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )

            if (readiness.needsEightBallGroupSelection) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
                ) {
                    listOf(
                        EightBallGroup.SOLIDS,
                        EightBallGroup.STRIPES,
                        EightBallGroup.OPEN,
                        EightBallGroup.EIGHT_BALL,
                    ).forEach { group ->
                        FilterChip(
                            selected = false,
                            onClick = { onSelectRules(rulesState.copy(eightBallGroup = group)) },
                            modifier = Modifier.defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
                            label = {
                                Text(
                                    text = group.displayNameFor(ballSet),
                                    fontWeight = FontWeight.SemiBold,
                                )
                            },
                        )
                    }
                }
            }

            if (readiness.missingBallNumbers.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
                ) {
                    readiness.missingBallNumbers.forEach { missingNum ->
                        val label = if (missingNum == 0) "Add Cue Ball (#0)" else "Add Ball #$missingNum"
                        FilterChip(
                            selected = false,
                            onClick = { onAddMissingBall(missingNum) },
                            modifier = Modifier.defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
                            label = {
                                Text(
                                    text = label,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            },
                        )
                    }
                    if (PlanningPauseReason.MISSING_END_BALL in readiness.pauseReasons) {
                        GameType.entries
                            .filter { it != rulesState.gameType }
                            .forEach { altGame ->
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        val nextGroup = if (altGame == GameType.EIGHT_BALL) {
                                            EightBallGroup.UNSET
                                        } else {
                                            EightBallGroup.OPEN
                                        }
                                        onSelectRules(GameRulesState(altGame, nextGroup))
                                    },
                                    modifier = Modifier.defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
                                    label = { Text("Switch to ${altGame.displayName}") },
                                )
                            }
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectedShotReadoutBar(
    shot: ShotRecommendation,
    tableSpec: TableSpec,
    onTapCueHitGuide: (() -> Unit)? = null,
) {
    val unitSystem = LocalUnitSystem.current
    val cutDeg = formatOneDecimal(abs(radiansToDegrees(shot.aim.cutAngleRadians)))
    val cueDistText = unitSystem.travel(shot.aim.cueToGhostDistanceMeters)
    val obDistText = unitSystem.travel(shot.aim.objectToPocketDistanceMeters)
    val scratchSpins = shot.cueBallPaths.values.filter { it.hitsScratchPocket != null }
    // The tip that gives the recommended spin state at the object ball for this distance and speed, if one does.
    val solvedTip = shot.solvedTip(tableSpec)
    val recommendedTip = solvedTip ?: TipOffset()
    val tightness = computeShotTightness(shot)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Card),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CueBallHitGuide(
            tipOffset = recommendedTip,
            tightness = tightness,
            showAxisLabels = true,
            onClick = onTapCueHitGuide,
            modifier = Modifier.size(68.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = formatShotSummary(shot),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "Cut $cutDeg° • ${formatSpeedReadout(shot.recommendedSpeedUnits, tableSpec, AppDisplayMode.PRO, unitSystem)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
            Text(
                text = "Cue → Ghost: $cueDistText • Object → Pocket: $obDistText",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = if (solvedTip != null) {
                    "Spin: ${plainTipLabel(solvedTip)} • ${shotTightnessLabel(tightness)} sweet spot"
                } else {
                    "Spin: ${impactStateWord(shot.recommendedSpin)} at the ball is out of reach at this speed"
                },
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = if (solvedTip != null) MaterialTheme.colorScheme.primary else RunoutColors.WarningAmber,
            )
            if (shot.nextTargetBallNumber != null) {
                Text(
                    text = "Next shape: Ball #${shot.nextTargetBallNumber}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
            if (scratchSpins.isNotEmpty()) {
                val warningText = scratchSpins.joinToString(", ") { path ->
                    "${path.spin.name} scratches (${path.hitsScratchPocket?.displayName})"
                }
                Text(
                    text = "Scratch risk: $warningText",
                    style = MaterialTheme.typography.labelSmall,
                    color = RunoutColors.DangerCoral,
                )
            }
        }
    }
}

@Composable
private fun SpinPathToggleRow(
    visibleSpins: Set<CueBallSpinPreset>,
    recommendedSpin: CueBallSpinPreset?,
    onToggleSpin: (CueBallSpinPreset) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "Cue-Ball Paths by Spin at the Object Ball",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
        ) {
            CueBallSpinPreset.entries.forEach { spin ->
                val isVisible = spin in visibleSpins
                val color = spinColor(spin)
                val label = when (spin) {
                    CueBallSpinPreset.STUN -> "STUN at ball (90°)"
                    CueBallSpinPreset.FOLLOW -> "ROLL at ball (30°)"
                    CueBallSpinPreset.DRAW -> "DRAW at ball"
                }
                val suffix = if (spin == recommendedSpin) " ★" else ""
                FilterChip(
                    selected = isVisible,
                    onClick = { onToggleSpin(spin) },
                    modifier = Modifier.defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
                    leadingIcon = {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(color),
                        )
                    },
                    label = {
                        Text(
                            text = "$label$suffix",
                            fontWeight = if (spin == recommendedSpin) FontWeight.Bold else FontWeight.Normal,
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun ShotRecommendationCard(
    rank: Int,
    shot: ShotRecommendation,
    ballSet: BallSetProfile,
    tableSpec: TableSpec,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val unitSystem = LocalUnitSystem.current
    val borderColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
    val containerColor = if (isSelected) RunoutColors.SurfaceMid else MaterialTheme.colorScheme.surface
    val cutAngleDeg = formatOneDecimal(abs(radiansToDegrees(shot.aim.cutAngleRadians)))
    // The list is ordered by the shot's score, which also weighs position; the figure shown is the chance to pot.
    val makeText = "Make ${formatPercentInt(shot.makeProbability)} %"
    val recSpinColor = spinColor(shot.recommendedSpin)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(if (isSelected) 1.8.dp else 1.dp, borderColor),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(RunoutSpacing.Card),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BallNumberBadge(
                        ballNumber = shot.targetBall.number,
                        ballSet = ballSet,
                        sizeDp = 22.dp,
                    )
                    Text(
                        text = "#$rank: Ball ${shot.targetBall.number} -> ${shot.pocket.id.displayName}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                }
                Text(
                    text = makeText,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                text = "Cut: $cutAngleDeg°  •  ${formatSpeedReadout(shot.recommendedSpeedUnits, tableSpec, AppDisplayMode.PRO, unitSystem)}  •  Spin: ${shot.recommendedSpin.name}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (shot.nextTargetBallNumber != null) {
                Text(
                    text = "Next shape: Ball #${shot.nextTargetBallNumber}",
                    style = MaterialTheme.typography.labelSmall,
                    color = recSpinColor,
                )
            }
        }
    }
}

@Composable
internal fun ActivePlanReadoutBar(
    plan: RunoutPlan,
    tableSpec: TableSpec,
    onTapCueHitGuide: (() -> Unit)? = null,
    speedAdvice: SpeedAdvice? = null,
    missLine: MissLine? = null,
    missAnnouncement: String? = null,
) {
    val unitSystem = LocalUnitSystem.current
    val steps = plan.steps
    if (steps.isEmpty()) return
    // The window starts at the focused shot.
    val activeStep = steps.first()
    val nextStep = steps.getOrNull(1)
    val spread = unitSystem.tolerance(activeStep.uncertainty.landingSpreadRadiusMeters)
    val cutDeg = formatOneDecimal(abs(radiansToDegrees(activeStep.compensatedAim.geometricAim.cutAngleRadians)))
    val tightness = computeShotTightness(activeStep, nextStep)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Card),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Step ${activeStep.stepNumber}: Ball #${activeStep.targetBall.number} -> ${activeStep.pocketId.displayName}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Micro)) {
            ShotDifficultyPairRow(
                makeProbability = activeStep.uncertainty.makeProbability,
                positionProbability = activeStep.positionChance,
            )
            if (missLine != null) MissLineRow(line = missLine, announcement = missAnnouncement)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Card),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CueBallHitGuide(
                tipOffset = activeStep.recommendedTip,
                tightness = tightness,
                showAxisLabels = true,
                onClick = onTapCueHitGuide,
                modifier = Modifier.size(68.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "Cut $cutDeg° • ${formatSpeedReadout(activeStep.recommendedSpeedUnits, tableSpec, AppDisplayMode.PRO, unitSystem)} • $spread",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                speedAdvice?.proLine(activeStep.recommendedSpeedUnits)?.let { adviceLine ->
                    Text(
                        text = adviceLine,
                        modifier = Modifier.testTag(SPEED_ADVICE_LINE_TAG),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
                Text(
                    text = "Spin: ${plainTipLabel(activeStep.recommendedTip)} • ${shotTightnessLabel(tightness)} sweet spot",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (plan.steps.size >= 2) {
                    val sequenceLabel = plan.steps.joinToString(" -> ") { "#${it.targetBall.number}" }
                    Text(
                        text = "Sequence: $sequenceLabel",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        if (activeStep.uncertainty.scratchProbability >= 0.25) {
            val scratchPct = formatPercentInt(activeStep.uncertainty.scratchProbability)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp),
                color = RunoutColors.DangerCoral.copy(alpha = 0.14f),
            ) {
                Text(
                    text = "Scratch risk ($scratchPct %) — adjust spin or speed",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = RunoutColors.DangerCoral,
                )
            }
        }
    }
}

@Composable
private fun CueTipEnglishCard(
    customTipOffset: TipOffset?,
    recommendedStep: PlannedShotStep?,
    tableSpec: TableSpec,
    onUpdateCustomTip: (TipOffset?) -> Unit,
) {
    val displayedTip = customTipOffset ?: recommendedStep?.recommendedTip ?: TipOffset()
    val compAim = recommendedStep?.compensatedAim

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 166.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CueTipSelectorCanvas(
                tipOffset = displayedTip,
                onUpdateTip = onUpdateCustomTip,
                modifier = Modifier.size(140.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(84.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = displayedTip.describeSpinLabel(short = false),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Offset: ${formatSignedTwoDecimals(displayedTip.clampedSideRatio)}R side, ${formatSignedTwoDecimals(displayedTip.clampedVerticalRatio)}R vert",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (recommendedStep != null) {
                        val pocketSpec = tableSpec.pocketById(recommendedStep.pocketId)
                        val transitionText = SpinPhysics.describeShotPowerAndSpin(
                            tip = displayedTip,
                            cueSpeedMps = recommendedStep.cueSpeedMps,
                            aim = recommendedStep.compensatedAim.geometricAim,
                            pocket = pocketSpec,
                            table = tableSpec,
                            targetBallNumber = recommendedStep.targetBall.number,
                        )
                        Text(
                            text = transitionText,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (transitionText.contains("stops short", ignoreCase = true)) {
                                RunoutColors.WarningAmber
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (compAim != null) {
                    CompensationMetricRow("Squirt", "${formatSignedDegrees(compAim.squirtAngleRadians)}°")
                    CompensationMetricRow("Swerve", "${formatSignedDegrees(compAim.swerveAngleRadians)}°")
                    CompensationMetricRow("Total Throw", "${formatSignedDegrees(compAim.totalThrowAngleRadians)}°")
                    CompensationMetricRow("Net Adjust", "${formatSignedDegrees(compAim.netCueAimAdjustmentRadians)}°", highlight = true)
                }
            }
        }
        if (recommendedStep != null) {
            // Tips that give the spin state at the object ball for this shot's distance and speed. A state that no
            // tip can give here (a stop shot that is too long or too soft) is shown but cannot be chosen.
            val cueToGhost = recommendedStep.compensatedAim.geometricAim.cueToGhostDistanceMeters
            val impactStates = listOf(
                CueBallSpinPreset.STUN to "Stun at ball",
                CueBallSpinPreset.FOLLOW to "Roll at ball",
                CueBallSpinPreset.DRAW to "Draw at ball",
            ).map { (state, label) ->
                label to SpinPhysics.tipForImpactState(state, recommendedStep.cueSpeedMps, cueToGhost, tableSpec)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                impactStates.forEach { (label, solved) ->
                    val isSelected = solved != null && customTipOffset != null &&
                        abs(customTipOffset.clampedSideRatio - solved.clampedSideRatio) < 0.02 &&
                        abs(customTipOffset.clampedVerticalRatio - solved.clampedVerticalRatio) < 0.02
                    FilterChip(
                        selected = isSelected,
                        enabled = solved != null,
                        onClick = { if (solved != null) onUpdateCustomTip(solved) },
                        modifier = Modifier.defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
                        label = { Text(if (solved != null) label else "$label (out of reach)") },
                    )
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TIP_QUICK_PRESETS.forEach { preset ->
                val isSelected = if (preset.tip == null) {
                    customTipOffset == null
                } else {
                    customTipOffset != null &&
                        abs(customTipOffset.clampedSideRatio - preset.tip.clampedSideRatio) < 0.04 &&
                        abs(customTipOffset.clampedVerticalRatio - preset.tip.clampedVerticalRatio) < 0.04
                }
                FilterChip(
                    selected = isSelected,
                    onClick = { onUpdateCustomTip(preset.tip) },
                    modifier = Modifier.defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
                    label = { Text(preset.label) },
                )
            }
        }
    }
}

@Composable
private fun CompensationMetricRow(
    label: String,
    valueText: String,
    highlight: Boolean = false,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = valueText,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (highlight) FontWeight.Bold else FontWeight.Medium,
            color = if (highlight) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun ProblemBallsCard(
    plan: RunoutPlan,
    ballSet: BallSetProfile,
) {
    val breakoutSteps = plan.steps.mapNotNull { step ->
        step.breakoutOpportunity?.let { step to it }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1F1618)),
        border = BorderStroke(1.dp, Color(0xFFFF6B4A).copy(alpha = 0.65f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(RunoutSpacing.Card),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Problem Balls & Breakouts (${plan.problemBalls.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFFFF8A65),
            )
            plan.problemBalls.forEach { report ->
                val reasonText = report.reasons.joinToString(", ") { formatProblemReason(it) }
                val insuranceText = if (report.recommendedInsuranceBallNumber != null) {
                    "Insurance ball: #${report.recommendedInsuranceBallNumber}"
                } else {
                    "No open insurance ball"
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(ballBaseColor(report.ballNumber, ballSet)),
                    )
                    Column {
                        Text(
                            text = "Ball #${report.ballNumber}: $reasonText",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = insuranceText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            breakoutSteps.forEach { (step, breakout) ->
                Text(
                    text = "Breakout on Step ${step.stepNumber}: pot #${step.targetBall.number} -> ${step.pocketId.displayName} to open #${breakout.problemBallNumber}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
        }
    }
}

@Composable
private fun RunoutPlanCard(
    rank: Int,
    plan: RunoutPlan,
    ballSet: BallSetProfile,
    tableSpec: TableSpec,
    displayMode: AppDisplayMode,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val unitSystem = LocalUnitSystem.current
    val borderColor = if (isSelected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surfaceVariant
    val containerColor = if (isSelected) RunoutColors.SurfaceMid else MaterialTheme.colorScheme.surface
    val clearProbText = formatPercentOneDecimal(plan.cumulativeRunoutProbability)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(if (isSelected) 1.8.dp else 1.dp, borderColor),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(RunoutSpacing.Card),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Plan #$rank (${plan.steps.size}-Ball)",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isSelected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Run-Out: $clearProbText %",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
            plan.steps.forEach { step ->
                val makeText = PlanBreakdownWording.makeText(step.uncertainty.makeProbability)
                val posText = PlanBreakdownWording.positionText(step.positionChance)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BallNumberBadge(
                        ballNumber = step.targetBall.number,
                        ballSet = ballSet,
                        sizeDp = 18.dp,
                    )
                    Text(
                        text = "${step.stepNumber}. #${step.targetBall.number} -> ${step.pocketId.displayName} • $makeText • $posText • ${formatSpeedReadout(step.recommendedSpeedUnits, tableSpec, displayMode, unitSystem)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

private fun plainTipLabel(tip: TipOffset): String = tip.describeSpinLabel(short = false)

private fun radiansToDegrees(rad: Double): Double = rad * 180.0 / PI

private fun formatShotSummary(shot: ShotRecommendation): String {
    val cutDegreesRounded = round(abs(radiansToDegrees(shot.aim.cutAngleRadians))).toInt()
    return "Ball ${shot.targetBall.number} -> ${shot.pocket.id.displayName} ($cutDegreesRounded° cut, ${shot.recommendedSpin.name.lowercase()})"
}

private fun formatOneDecimal(value: Double): String {
    val tenths = (value * 10.0).roundToInt()
    val sign = if (tenths < 0) "-" else ""
    val absTenths = abs(tenths)
    val whole = absTenths / 10
    val frac = absTenths % 10
    return "$sign$whole.$frac"
}

private fun formatSignedTwoDecimals(value: Double): String {
    val hundredths = (value * 100.0).roundToInt()
    val sign = if (hundredths >= 0) "+" else "-"
    val absVal = abs(hundredths)
    val whole = absVal / 100
    val frac = absVal % 100
    val fracStr = if (frac < 10) "0$frac" else "$frac"
    return "$sign$whole.$fracStr"
}

private fun formatSignedDegrees(rad: Double): String {
    val deg = radiansToDegrees(rad)
    val tenths = (deg * 10.0).roundToInt()
    val sign = if (tenths >= 0) "+" else "-"
    val absTenths = abs(tenths)
    val whole = absTenths / 10
    val frac = absTenths % 10
    return "$sign$whole.$frac"
}

private fun formatPercentOneDecimal(probability: Double): String {
    val clamped = (probability.coerceIn(0.0, 1.0)) * 100.0
    return formatOneDecimal(clamped)
}

private fun formatPercentInt(probability: Double): Int =
    (probability.coerceIn(0.0, 1.0) * 100.0).roundToInt()

private fun formatProblemReason(reason: ProblemBallReason): String = when (reason) {
    ProblemBallReason.NO_CLEAR_POCKET -> "No clear pocket"
    ProblemBallReason.CLUSTERED_NEIGHBOURS -> "Clustered neighbours"
    ProblemBallReason.FROZEN_TO_RAIL -> "Frozen to rail"
}

private fun formatTipDescription(tip: TipOffset): String = tip.describeSpinLabel(short = false)

private fun impactStateWord(spin: CueBallSpinPreset): String = when (spin) {
    CueBallSpinPreset.STUN -> "A stun hit"
    CueBallSpinPreset.FOLLOW -> "A rolling hit"
    CueBallSpinPreset.DRAW -> "A draw hit"
}
