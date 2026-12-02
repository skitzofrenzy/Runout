package com.runout.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.runout.app.fallbackChanceLabel
import com.runout.app.fallbackTitle
import com.runout.app.planning.showsFocusEdit
import com.runout.engine.math.Vec2
import com.runout.engine.model.BallSetProfile
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.GameType
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.PocketId
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.CueBallSpinPreset
import com.runout.engine.physics.TipOffset
import com.runout.engine.planner.FallbackAdvice
import com.runout.engine.planner.PlanningReadinessResult
import com.runout.engine.planner.PlannedShotStep
import com.runout.engine.planner.RollingPlanState
import com.runout.engine.planner.RollingRunoutPlanner
import com.runout.engine.planner.ShotDifficultyTier
import com.runout.engine.planner.ShotRecommendation
import kotlin.math.roundToInt

/**
 * Dedicated edge-to-edge landscape planner workspace showing the full pool table alongside
 * floating Prev/Next step playback controls and a right-hand quick action rail.
 */
@Composable
internal fun FullscreenTableScreen(
    displayMode: AppDisplayMode,
    onDisplayModeChange: (AppDisplayMode) -> Unit,
    displayedLayout: TableLayout,
    rulesState: GameRulesState,
    ballSetProfile: BallSetProfile,
    planningReadiness: PlanningReadinessResult,
    rollingPlan: RollingPlanState?,
    selectedShot: ShotRecommendation?,
    showAllStepsOverlay: Boolean,
    isPlanning: Boolean,
    isDraggingBall: Boolean,
    visibleSpins: Set<CueBallSpinPreset>,
    showHeatZone: Boolean,
    showLandingCloud: Boolean,
    playablePockets: List<PocketId>,
    customPocketOverride: PocketId?,
    onSelectPocketOverride: (PocketId?) -> Unit,
    shotChoice: ShotChoiceUi,
    onMoveBall: (ballId: Int, newPosition: Vec2) -> Unit,
    onDragStateChanged: (Boolean) -> Unit,
    onPrevStep: () -> Unit,
    onNextStep: () -> Unit,
    onToggleAllStepsOverlay: () -> Unit,
    onResetStep: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onOpenGameSetupSheet: () -> Unit,
    onOpenEditBallsSheet: () -> Unit,
    onOpenQuickSpinSheet: () -> Unit,
    onOpenShotOptionsSheet: () -> Unit,
    onOpenPhotoScan: () -> Unit,
    customTipOffset: TipOffset? = null,
    defaultTipForShot: TipOffset? = null,
    speedUnitsOverride: Double? = null,
    defaultSpeedUnitsForShot: Double? = null,
    playerProfile: PlayerProfile = PlayerProfile(),
    sandboxTargetBallNumber: Int? = null,
    showCueSandboxPanel: Boolean = false,
    hasSandboxOverrides: Boolean = false,
    onToggleCueSandbox: () -> Unit = onOpenQuickSpinSheet,
    onCloseCueSandbox: () -> Unit = {},
    onUpdateCustomTip: (TipOffset?) -> Unit = {},
    onSelectSpeedUnits: (Double?) -> Unit = {},
    onResetSandboxDefaults: () -> Unit = {},
    fallbackAdvice: FallbackAdvice? = null,
    planError: String? = null,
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
    planLoading: PlanLoading = PlanLoading.Idle,
    cueBallDescription: String? = null,
    onOpenBreakdown: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val activePlan = rollingPlan?.window
    val activeStep = rollingPlan?.focusStep
    val activeTargetPocketId = activeStep?.pocketId ?: selectedShot?.pocket?.id
    // While the balls are being moved after a shot, or after a recorded foul, the table shows the player's balls only: no
    // plan lines, no pocket picks. After a foul nothing can be dragged until the cue ball is placed.
    val isUpdatingTable = tableUpdateUi != null || ballInHand != null

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(RunoutColors.Background)
            .safeDrawingPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Main table + top status/pocket HUD + bottom Prev/Next playback bar
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // Compact Top HUD Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val gameBadge = if (rulesState.gameType == GameType.EIGHT_BALL) {
                        "${rulesState.gameType.displayName} • ${rulesState.eightBallGroup.displayNameFor(ballSetProfile)}"
                    } else {
                        rulesState.gameType.displayName
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = RunoutColors.SurfaceMid,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = gameBadge,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                            )
                            if (isPlanning) {
                                // The pill keeps its height while the show delay runs.
                                Box(Modifier.defaultMinSize(minHeight = 16.dp), contentAlignment = Alignment.CenterStart) {
                                    InlineLoader(
                                        state = planLoading.inline,
                                        phrase = planLoading.phrase,
                                        announceKey = LoadingPhrases.PLAN_ANNOUNCE_KEY,
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            } else if (!planningReadiness.isReady && ballInHand == null) {
                                Text(
                                    text = "• Paused: ${planningReadiness.headline}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = RunoutColors.DangerCoral,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    // The chips are Pro's; Simple chooses a pocket by tapping it on the table.
                    if (displayMode == AppDisplayMode.PRO && !isUpdatingTable && rollingPlan != null &&
                        (playablePockets.size > 1 || customPocketOverride != null)
                    ) {
                        PocketSelectorStrip(
                            playablePockets = playablePockets,
                            activePocketId = activeTargetPocketId,
                            customPocketOverride = customPocketOverride,
                            onSelectPocketOverride = onSelectPocketOverride,
                            compact = true,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }

                if (planError != null) {
                    Text(
                        text = planError,
                        style = MaterialTheme.typography.labelMedium,
                        color = RunoutColors.DangerCoral,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (tableUpdateUi != null) {
                    TableUpdateBanner(ui = tableUpdateUi)
                }

                // Expanded Pool Table Canvas
                PocketChooserHost(ui = shotChoice, modifier = Modifier.weight(1f).fillMaxWidth()) {
                    PoolTableCanvas(
                        layout = displayedLayout,
                        selectedShot = if (isUpdatingTable) null else selectedShot,
                        modifier = Modifier.fillMaxSize(),
                        ballSet = ballSetProfile,
                        onMoveBall = if (ballInHand != null) null else onMoveBall,
                        onDragStateChanged = onDragStateChanged,
                        visibleSpins = visibleSpins,
                        activeRunoutPlan = if (isUpdatingTable) null else activePlan,
                        // The window starts at the focused shot: one line set in Step mode, all of it in All mode.
                        focusedStepIndex = if (showAllStepsOverlay) null else 0,
                        isDraggingBall = isDraggingBall,
                        availablePockets = if (isUpdatingTable) emptyList() else shotChoice.pockets,
                        onSelectPocket = if (isUpdatingTable) null else { pocketId, anchor -> shotChoice.onTapPocket(pocketId, anchor) },
                        onTapCueBall = if (planningReadiness.isReady && !isUpdatingTable) onToggleCueSandbox else null,
                        highlightCueBall = showCueSandboxPanel || hasSandboxOverrides,
                        showHeatZone = displayMode == AppDisplayMode.PRO && showHeatZone,
                        showLandingCloud = if (displayMode == AppDisplayMode.SIMPLE) true else showLandingCloud,
                        displayMode = displayMode,
                        fitContainer = true,
                        isFullscreen = true,
                        onToggleFullscreen = onToggleFullscreen,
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

                // Floating Prev / Next Step Playback Bar; the banner above the table takes its place while balls are moved.
                // After a foul it reads "Foul · run over", with the Ball in Hand card (without its body) under it.
                if (ballInHand != null) {
                    StepPlaybackControlBar(
                        rollingPlan = null,
                        selectedShot = null,
                        ballSetProfile = ballSetProfile,
                        tableSpec = displayedLayout.table,
                        showAllStepsOverlay = false,
                        isPlanning = false,
                        onPrevStep = onPrevStep,
                        onNextStep = onNextStep,
                        onToggleAllSteps = onToggleAllStepsOverlay,
                        onResetStep = onResetStep,
                        compactLandscape = true,
                        onPlayed = onPlayed,
                        foulRunOver = true,
                    )
                    BallInHandCard(ui = ballInHand, compact = true)
                } else if (!isUpdatingTable) {
                    StepPlaybackControlBar(
                        rollingPlan = rollingPlan,
                        selectedShot = selectedShot,
                        ballSetProfile = ballSetProfile,
                        tableSpec = displayedLayout.table,
                        showAllStepsOverlay = showAllStepsOverlay,
                        isPlanning = isPlanning,
                        onPrevStep = onPrevStep,
                        onNextStep = onNextStep,
                        onToggleAllSteps = onToggleAllStepsOverlay,
                        onResetStep = onResetStep,
                        onTapCueHitGuide = onToggleCueSandbox,
                        fallbackAdvice = fallbackAdvice,
                        compactLandscape = true,
                        onPlayed = onPlayed,
                        showPlayedTip = showPlayedTip,
                        chances = chances,
                        stopLine = chooseStop?.ui?.barLine(),
                        controlsLocked = chooseStop?.isDragging == true,
                        showMissLine = true,
                        planLoading = planLoading,
                        onOpenBreakdown = onOpenBreakdown,
                    )
                }
            }

            // Collapsible Live Cue-Ball Sandbox Panel side-by-side with table
            AnimatedVisibility(
                visible = showCueSandboxPanel && planningReadiness.isReady,
                enter = expandHorizontally() + fadeIn(),
                exit = shrinkHorizontally() + fadeOut(),
            ) {
                Box(
                    modifier = Modifier
                        .width(228.dp)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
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
                    val resolvedPocket = activeStep?.pocketId?.let { displayedLayout.table.pocketById(it) }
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
                        onUpdateTip = onUpdateCustomTip,
                        onUpdateSpeedUnits = onSelectSpeedUnits,
                        onResetDefaults = onResetSandboxDefaults,
                        onClose = onCloseCueSandbox,
                        compactVertical = true,
                        cueToObjectDistanceMeters = cueToGhostMeters,
                        activeAim = resolvedAim,
                        activePocket = resolvedPocket,
                        activeTargetBallNumber = resolvedTargetNumber,
                        playerProfile = playerProfile,
                        tableSpec = displayedLayout.table,
                    )
                }
            }

            // Right Vertical Action Rail (Side Bar for Options & Buttons)
            Surface(
                modifier = Modifier
                    .width(92.dp)
                    .fillMaxHeight(),
                shape = RoundedCornerShape(14.dp),
                color = RunoutColors.SurfaceLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    FullscreenRailButton(
                        icon = RunoutIcon.EXIT_FULLSCREEN,
                        label = "Exit",
                        hint = HoldHints.EXIT_FULLSCREEN,
                        highlighted = true,
                        onClick = onToggleFullscreen,
                    )

                    HoldHint(hint = HoldHints.MODE_SWITCH) {
                        Surface(
                            onClick = {
                                onDisplayModeChange(
                                    if (displayMode == AppDisplayMode.SIMPLE) AppDisplayMode.PRO else AppDisplayMode.SIMPLE,
                                )
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = if (displayMode == AppDisplayMode.PRO) {
                                MaterialTheme.colorScheme.secondary.copy(alpha = 0.22f)
                            } else {
                                RunoutColors.SurfaceMid
                            },
                            border = BorderStroke(
                                1.dp,
                                if (displayMode == AppDisplayMode.PRO) {
                                    MaterialTheme.colorScheme.secondary
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp),
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Text(
                                    text = displayMode.label.uppercase(),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (displayMode == AppDisplayMode.PRO) {
                                        MaterialTheme.colorScheme.secondary
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    },
                                )
                                Text(
                                    text = "Mode",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    FullscreenRailButton(
                        icon = RunoutIcon.SNOOKER,
                        label = "Balls",
                        hint = HoldHints.EDIT_BALLS,
                        onClick = onOpenEditBallsSheet,
                    )
                    FullscreenRailButton(
                        icon = RunoutIcon.PLAN,
                        label = "Spin",
                        hint = HoldHints.SPIN_AND_SPEED,
                        highlighted = showCueSandboxPanel || hasSandboxOverrides,
                        onClick = onToggleCueSandbox,
                    )
                    FullscreenRailButton(
                        icon = RunoutIcon.TABLE,
                        label = "Game",
                        hint = HoldHints.GAME_AND_TABLE,
                        onClick = onOpenGameSetupSheet,
                    )
                    FullscreenRailButton(
                        icon = RunoutIcon.TUNE,
                        label = "Options",
                        hint = HoldHints.SHOT_OPTIONS,
                        onClick = onOpenShotOptionsSheet,
                    )
                    FullscreenRailButton(
                        icon = RunoutIcon.CAMERA,
                        label = "Scan",
                        hint = HoldHints.SCAN_PHOTO,
                        onClick = onOpenPhotoScan,
                    )
                }
            }
        }
    }
}

@Composable
private fun FullscreenRailButton(
    icon: RunoutIcon,
    label: String,
    hint: String,
    highlighted: Boolean = false,
    onClick: () -> Unit,
) {
    HoldHint(hint = hint) {
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(10.dp),
            color = if (highlighted) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
            } else {
                RunoutColors.SurfaceMid
            },
            border = BorderStroke(
                1.dp,
                if (highlighted) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f) else MaterialTheme.colorScheme.surfaceVariant,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp),
        ) {
            Column(
                modifier = Modifier.padding(vertical = 7.dp, horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                RunoutVectorIcon(
                    icon = icon,
                    tint = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Medium,
                    color = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/**
 * Shared `[< Prev] Shot k · balls a–b [Next >]` playback bar for the portrait and fullscreen planner views.
 *
 * Next accepts the focused shot and slides the plan forward; Prev reopens the previous one. Both stay disabled
 * while the planner is working, and Next also while the focused shot cannot be accepted (the reason is shown under
 * the bar). Below the controls a strip lists the accepted shots (locked), the focused shot and the ones planned after
 * it, marking the shots a re-plan changed.
 *
 * With [onPlayed] set the Next button reads "Played ›" and calls [onPlayed] instead of [onNextStep]: the player says what
 * really happened rather than accepting the planned outcome. It is on offer for any shot on screen, since the shot may
 * be played whether or not the plan could move on from it. [showPlayedTip] adds the one-line tip under the bar.
 *
 * [chances] words a safety's chance as "Safety works X %" and, on the fullscreen table (which has no plan-at-a-glance card),
 * the information line. With [onOpenBreakdown] set (the fullscreen table) one line under the controls carries the run-out
 * chance of the window ("Run-out chance 42 %", or "Next 5 shots: 61 %" while the window stops short of the end of the
 * rack), the miss line "If it misses: ..." (with [showMissLine]; see [MissLineWording] for when it shows) and a
 * "Breakdown ›" link that calls [onOpenBreakdown]; the run-out chance is left out when its default is off. Portrait
 * screens show the run-out chance in the card above the table instead.
 *
 * With [compactWidth] (a screen under 600 dp wide) the bar takes two rows: the controls and the shot's name, then the Make
 * and Position figures at full width; the small cue-ball hit guide, which the shot card has too, is left out.
 *
 * After a recorded foul ([foulRunOver]) the player's run is over: the bar reads "Foul · run over" in place of the shot, and
 * Prev, Next and Played stay disabled.
 */
@Composable
internal fun StepPlaybackControlBar(
    rollingPlan: RollingPlanState?,
    selectedShot: ShotRecommendation?,
    ballSetProfile: BallSetProfile,
    tableSpec: TableSpec,
    showAllStepsOverlay: Boolean,
    isPlanning: Boolean,
    onPrevStep: () -> Unit,
    onNextStep: () -> Unit,
    onToggleAllSteps: () -> Unit,
    onResetStep: () -> Unit,
    onTapCueHitGuide: (() -> Unit)? = null,
    compactLandscape: Boolean = false,
    fallbackAdvice: FallbackAdvice? = null,
    onPlayed: (() -> Unit)? = null,
    showPlayedTip: Boolean = false,
    chances: PlanChances = PlanChances(),
    stopLine: StopBarLine? = null,
    controlsLocked: Boolean = false,
    foulRunOver: Boolean = false,
    showMissLine: Boolean = false,
    planLoading: PlanLoading = PlanLoading.Idle,
    compactWidth: Boolean = false,
    onOpenBreakdown: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val steps = rollingPlan?.window?.steps.orEmpty()
    val currentStep = rollingPlan?.focusStep
    val nextStep = steps.getOrNull(1)
    val isRackComplete = rollingPlan?.isRackComplete == true
    // Prev, Next and Played also ignore taps while the cue ball stop is being dragged.
    val canGoBack = rollingPlan?.canGoBack == true && !isPlanning && !controlsLocked && !foulRunOver
    val canAdvance = rollingPlan?.canAdvance == true && !isPlanning && !controlsLocked && !foulRunOver
    val canPlay = currentStep != null && !isRackComplete && !isPlanning && !controlsLocked && !foulRunOver
    // Why Next is unavailable for a shot that is on screen (a miss, a scratch, a cue ball that stops short).
    val refusal = if (rollingPlan != null && currentStep != null && !isRackComplete && !isPlanning) {
        RollingRunoutPlanner.advanceRefusal(rollingPlan)
    } else {
        null
    }
    // The planner's own answer on whether the focused step is an edit; "Reset step" shows exactly then.
    val isEdited = rollingPlan?.showsFocusEdit == true
    val resetInMainRow = isEdited && compactLandscape
    // The two-row layout of a compact portrait screen; the figures leave the controls' row for a row of their own.
    val twoRows = compactWidth && !compactLandscape
    // What a miss costs, for a shot that plays as set. Left out while the planner is busy, so no stale shot is compared.
    val missStep = currentStep?.takeIf {
        showMissLine && it.legalAsPlanned && !isRackComplete && !isPlanning && !foulRunOver
    }
    val missLine = missStep?.let { MissLineWording.line(it.uncertainty, edited = isEdited, simple = chances.isSimple) }
    val missAnnouncement = rememberMissLineAnnouncement(
        key = currentStep?.let { it.stepNumber to it.targetBall.number } ?: 0,
        isFoul = missStep?.let { MissLineWording.isFoul(it.uncertainty) },
        lineText = missLine?.text,
        edited = isEdited,
    )

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = RunoutColors.SurfaceMid,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = if (compactLandscape) 4.dp else 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                HoldHint(hint = HoldHints.PREVIOUS_SHOT, describe = false) {
                    FilledTonalIconButton(
                        onClick = onPrevStep,
                        enabled = canGoBack,
                        modifier = Modifier
                            .defaultMinSize(
                                minWidth = RunoutSpacing.MinTouchTarget,
                                minHeight = RunoutSpacing.MinTouchTarget,
                            )
                            .semantics { contentDescription = "Previous shot" },
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = RunoutColors.SurfaceLow,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    ) {
                        RunoutVectorIcon(
                            icon = RunoutIcon.PREV,
                            tint = if (canGoBack) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                            },
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                if ((currentStep != null || selectedShot != null) && !twoRows) {
                    val guideTip = currentStep?.recommendedTip
                        ?: selectedShot?.solvedTip(tableSpec)
                        ?: TipOffset()
                    val guideTightness = if (currentStep != null) {
                        computeShotTightness(currentStep, nextStep)
                    } else {
                        computeShotTightness(selectedShot!!)
                    }
                    val hitGuide: @Composable () -> Unit = {
                        CueBallHitGuide(
                            tipOffset = guideTip,
                            tightness = guideTightness,
                            showAxisLabels = false,
                            onClick = onTapCueHitGuide,
                            modifier = Modifier.size(42.dp),
                        )
                    }
                    if (onTapCueHitGuide != null) {
                        HoldHint(hint = HoldHints.SPIN_AND_SPEED, content = hitGuide)
                    } else {
                        hitGuide()
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    if (foulRunOver) {
                        Text(
                            text = FOUL_RUN_OVER_TEXT,
                            style = if (compactLandscape) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = RunoutColors.WarningAmber,
                            maxLines = 1,
                        )
                    } else if (isRackComplete) {
                        Text(
                            text = "Rack complete",
                            style = if (compactLandscape) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = RunoutColors.SuccessGreen,
                            maxLines = 1,
                        )
                        Text(
                            text = "Press Prev to revisit a shot",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else if (currentStep != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(11.dp)
                                    .clip(CircleShape)
                                    .background(ballBaseColor(currentStep.targetBall.number, ballSetProfile)),
                            )
                            Text(
                                text = stepBarTitle(currentStep),
                                style = if (compactLandscape) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = if (twoRows) 2 else 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (!twoRows) {
                            StepFiguresRow(currentStep, isPlanning, planLoading)
                        }
                    } else if (selectedShot != null) {
                        val makePct = (selectedShot.makeProbability.coerceIn(0.0, 1.0) * 100.0).roundToInt()
                        Text(
                            text = "Single shot: #${selectedShot.targetBall.number} -> ${selectedShot.pocket.id.displayName} (Make $makePct %)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else if (fallbackAdvice != null && !isPlanning) {
                        Text(
                            text = fallbackTitle(fallbackAdvice),
                            style = if (compactLandscape) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val chanceLine = fallbackChanceLine(
                            advice = fallbackAdvice,
                            chances = chances,
                            legacy = "${fallbackChanceLabel(fallbackAdvice.kind)} ${(fallbackAdvice.outcomeProbability * 100.0).roundToInt()} %",
                        )
                        val speedLine = "speed ${PlayerProfile.formatSpeedUnits(fallbackAdvice.speedUnits)}/10"
                        Text(
                            text = if (chanceLine != null) "$chanceLine • $speedLine" else speedLine,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else if (isPlanning) {
                        // The line keeps its height while the show delay runs, so the bar does not jump.
                        Box(Modifier.defaultMinSize(minHeight = 16.dp), contentAlignment = Alignment.CenterStart) {
                            InlineLoader(
                                state = planLoading.inline,
                                phrase = planLoading.phrase,
                                announceKey = LoadingPhrases.PLAN_ANNOUNCE_KEY,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    } else {
                        Text(
                            text = "Move a ball or add targets to plan shots",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (resetInMainRow) {
                    ResetStepButton(onClick = onResetStep)
                }

                if (steps.size > 1) {
                    HoldHint(hint = HoldHints.stepOrAll(showAllStepsOverlay), describe = false) {
                        FilterChip(
                            selected = showAllStepsOverlay,
                            onClick = onToggleAllSteps,
                            modifier = Modifier.defaultMinSize(minHeight = 40.dp),
                            label = {
                                Text(
                                    text = if (showAllStepsOverlay) "All" else "Step",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            },
                        )
                    }
                }

                if (onPlayed != null) {
                    PlayedButton(onClick = onPlayed, enabled = canPlay)
                } else {
                    HoldHint(hint = HoldHints.NEXT_SHOT, describe = false) {
                        FilledTonalIconButton(
                            onClick = onNextStep,
                            enabled = canAdvance,
                            modifier = Modifier
                                .defaultMinSize(
                                    minWidth = RunoutSpacing.MinTouchTarget,
                                    minHeight = RunoutSpacing.MinTouchTarget,
                                )
                                .semantics { contentDescription = "Next shot" },
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = RunoutColors.SurfaceLow,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            ),
                        ) {
                            RunoutVectorIcon(
                                icon = RunoutIcon.NEXT,
                                tint = if (canAdvance) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                },
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            if (twoRows && currentStep != null && !isRackComplete && !foulRunOver) {
                StepFiguresRow(currentStep, isPlanning, planLoading, modifier = Modifier.padding(horizontal = 4.dp))
            }

            if (onOpenBreakdown != null) {
                // While a spot the player chose is worked out the line below takes the information line's place.
                val infoShown = currentStep != null && !isRackComplete && stopLine?.isWorking != true && !foulRunOver
                if (infoShown) {
                    FullscreenInfoLine(
                        runoutText = if (chances.showRunoutChance) chances.runoutLine() ?: RUNOUT_CHANCE_LABEL else null,
                        runoutWaiting = chances.showRunoutChance && planLoading.inline.showing,
                        planLoading = planLoading,
                        missLine = missLine,
                        missAnnouncement = missAnnouncement,
                        onOpenBreakdown = onOpenBreakdown,
                    )
                }
            }
            if (stopLine != null && currentStep != null && !isRackComplete) {
                StopBarLineRow(line = stopLine)
            }

            if (rollingPlan != null) {
                RollingStepStrip(rollingPlan = rollingPlan, ballSetProfile = ballSetProfile)
                if (rollingPlan.fullRack && !rollingPlan.windowComplete && !rollingPlan.isRackComplete) {
                    // Pro states the count it knows: the shots planned of the balls still to play.
                    PlanningRestOfRackLine(
                        count = if (chances.isSimple) null else restOfRackCount(rollingPlan),
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }

            if (refusal != null || (isEdited && !resetInMainRow)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (refusal != null) {
                        Text(
                            text = refusal,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = RunoutColors.WarningAmber,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 6.dp)
                                .testTag(STEP_BAR_REFUSAL_TAG),
                        )
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                    if (isEdited && !resetInMainRow) {
                        ResetStepButton(onClick = onResetStep)
                    }
                }
            }

            if (onPlayed != null && showPlayedTip) {
                Text(
                    text = PLAYED_TIP_TEXT,
                    modifier = Modifier.padding(horizontal = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** The label of the run-out chance line while its figure is being worked out. */
internal const val RUNOUT_CHANCE_LABEL: String = "Run-out chance"

/** Test tag of the refusal line under the step bar. */
internal const val STEP_BAR_REFUSAL_TAG: String = "step_bar_refusal"

/** What the step bar reads after a recorded foul, in place of the shot. */
internal const val FOUL_RUN_OVER_TEXT: String = "Foul · run over"

/** The step bar's "Played ›" button: at least 48 dp square, as wide as its label needs. */
@Composable
private fun PlayedButton(onClick: () -> Unit, enabled: Boolean) {
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .defaultMinSize(
                minWidth = RunoutSpacing.MinTouchTarget,
                minHeight = RunoutSpacing.MinTouchTarget,
            ),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        ),
    ) {
        Text(
            text = "Played ›",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun ResetStepButton(onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        modifier = Modifier.defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
    ) {
        Text(
            text = "Reset step",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
        )
    }
}

/**
 * The balls of the plan in order: accepted shots first (locked), then the focused shot and the shots planned after
 * it. A shot whose ball or pocket changed on the last re-plan is marked "updated"; one that kept its ball and pocket
 * but got a different stroke is marked "refined"; the focused shot reads "edited" when the player changed it.
 */
@Composable
private fun RollingStepStrip(
    rollingPlan: RollingPlanState,
    ballSetProfile: BallSetProfile,
) {
    val windowSteps = rollingPlan.window?.steps.orEmpty()
    if (rollingPlan.acceptedSteps.isEmpty() && windowSteps.isEmpty()) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        rollingPlan.acceptedSteps.forEach { step ->
            StepMarkChip(
                step = step,
                ballSetProfile = ballSetProfile,
                state = if (step.stepNumber in rollingPlan.userEditedStepNumbers) StepMark.LOCKED_EDITED else StepMark.LOCKED,
            )
        }
        windowSteps.forEachIndexed { index, step ->
            val mark = when {
                step.stepNumber in rollingPlan.updatedStepNumbers -> StepMark.UPDATED
                step.stepNumber in rollingPlan.refinedStepNumbers -> StepMark.REFINED
                index == 0 && rollingPlan.isFocusEdited -> StepMark.EDITED
                index == 0 -> StepMark.FOCUS
                else -> StepMark.PLANNED
            }
            StepMarkChip(
                step = step,
                ballSetProfile = ballSetProfile,
                state = mark,
                isFocus = index == 0,
            )
        }
        if (rollingPlan.isRackComplete) {
            Text(
                text = "✓ rack complete",
                modifier = Modifier.padding(horizontal = 4.dp),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = RunoutColors.SuccessGreen,
                maxLines = 1,
            )
        }
    }
}

private enum class StepMark(val suffix: String?) {
    LOCKED(null),
    LOCKED_EDITED("edited"),
    FOCUS(null),
    EDITED("edited"),
    UPDATED("updated"),
    REFINED("refined"),
    PLANNED(null),
}

@Composable
private fun StepMarkChip(
    step: PlannedShotStep,
    ballSetProfile: BallSetProfile,
    state: StepMark,
    isFocus: Boolean = false,
) {
    val isLocked = state == StepMark.LOCKED || state == StepMark.LOCKED_EDITED
    val accent = when {
        state == StepMark.UPDATED -> RunoutColors.WarningAmber
        isFocus -> RunoutColors.PrimaryCyan
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val description = buildString {
        append("Shot ${step.stepNumber}, ball ${step.targetBall.number}")
        if (isLocked) append(", accepted")
        if (state.suffix != null) append(", ${state.suffix}")
    }
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = when {
            state == StepMark.UPDATED -> RunoutColors.WarningAmber.copy(alpha = 0.22f)
            isFocus -> RunoutColors.PrimaryCyan.copy(alpha = 0.14f)
            else -> RunoutColors.SurfaceLow
        },
        border = BorderStroke(if (state == StepMark.UPDATED) 1.5.dp else 1.dp, accent),
        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = description },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(ballBaseColor(step.targetBall.number, ballSetProfile)),
            )
            Text(
                text = "#${step.targetBall.number}",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (isFocus) FontWeight.Bold else FontWeight.Medium,
                color = if (isLocked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            if (isLocked) {
                LockMark(tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            state.suffix?.let { suffix ->
                Text(
                    text = suffix,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (state == StepMark.UPDATED) FontWeight.Bold else FontWeight.Normal,
                    color = when (state) {
                        StepMark.UPDATED -> RunoutColors.WarningAmber
                        StepMark.EDITED, StepMark.LOCKED_EDITED -> RunoutColors.PrimaryCyan
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                )
            }
        }
    }
}

/** A small padlock: an accepted shot is frozen and the plan no longer changes it. */
@Composable
internal fun LockMark(tint: Color, modifier: Modifier = Modifier.size(10.dp)) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        drawArc(
            color = tint,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(w * 0.24f, h * 0.04f),
            size = Size(w * 0.52f, h * 0.52f),
            style = Stroke(width = w * 0.16f, cap = StrokeCap.Round),
        )
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.10f, h * 0.44f),
            size = Size(w * 0.80f, h * 0.52f),
            cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
        )
    }
}

/** The step bar's title for [step]: "Shot 3 · #3 → Foot Right". */
internal fun stepBarTitle(step: PlannedShotStep): String =
    "Shot ${step.stepNumber} · #${step.targetBall.number} → ${step.pocketId.displayName}"

/**
 * The step bar's figures for [step], the level's own: "Make 87 % Easy • Position 75 % Easy", the last ball reading
 * "Last ball", and the balls the shot moves. The figures of a plan that is being redone stay, dimmed; the loader says why.
 */
@Composable
private fun StepFiguresRow(
    step: PlannedShotStep,
    isPlanning: Boolean,
    planLoading: PlanLoading,
    modifier: Modifier = Modifier,
) {
    val make = step.uncertainty.makeProbability
    val makeTier = ShotDifficultyTier.fromProbability(make)
    val position = step.positionChance
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant
    val subtitle = buildAnnotatedString {
        withStyle(SpanStyle(color = shotDifficultyColor(makeTier), fontWeight = FontWeight.SemiBold)) {
            append(PlanBreakdownWording.makeText(make))
        }
        withStyle(SpanStyle(color = mutedColor)) {
            append(" • ")
        }
        if (position != null) {
            withStyle(SpanStyle(color = shotDifficultyColor(ShotDifficultyTier.fromProbability(position)), fontWeight = FontWeight.SemiBold)) {
                append(PlanBreakdownWording.positionText(position))
            }
        } else {
            withStyle(SpanStyle(color = RunoutColors.PrimaryCyan, fontWeight = FontWeight.SemiBold)) {
                append(PlanGlanceWording.LAST_BALL)
            }
        }
        if (!isPlanning && step.disturbedBalls.isNotEmpty()) {
            val bumped = step.disturbedBalls.joinToString(", ") { "#${it.ballNumber}" }
            withStyle(SpanStyle(color = RunoutColors.WarningAmber)) {
                append(" • Bumps $bumped")
            }
        }
    }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = subtitle,
            modifier = Modifier.weight(1f, fill = false).dimmedWhileUpdating(planLoading.dimsFigures),
            style = MaterialTheme.typography.labelSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        InlineLoader(
            state = planLoading.inline,
            phrase = planLoading.phrase,
            announceKey = LoadingPhrases.PLAN_ANNOUNCE_KEY,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

/** Test tag of the fullscreen table's information line. */
internal const val FULLSCREEN_INFO_LINE_TAG: String = "fullscreen-info-line"

/** Test tag of the "Breakdown ›" link of the fullscreen table's information line. */
internal const val FULLSCREEN_BREAKDOWN_LINK_TAG: String = "fullscreen-breakdown-link"

/** The link at the end of the fullscreen information line. */
internal const val BREAKDOWN_LINK_TEXT: String = "Breakdown ›"

/**
 * The one line under the fullscreen controls: "Run-out chance 78 % · If it misses: legal", the miss line's `ⓘ` and the link
 * "Breakdown ›" at the end. The text wraps on a narrow screen; the link stays at the end. The bar does not grow for it: the
 * `ⓘ` and the link are small, and the 48 dp target is the area Compose extends around each.
 */
@Composable
private fun FullscreenInfoLine(
    runoutText: String?,
    runoutWaiting: Boolean,
    planLoading: PlanLoading,
    missLine: MissLine?,
    missAnnouncement: String?,
    onOpenBreakdown: () -> Unit,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val text = buildAnnotatedString {
        if (runoutText != null) {
            withStyle(SpanStyle(color = muted, fontWeight = FontWeight.Medium)) { append(runoutText) }
        }
        if (runoutText != null && missLine != null) {
            withStyle(SpanStyle(color = muted)) { append(" · ") }
        }
        if (missLine != null) {
            withStyle(SpanStyle(color = if (missLine.isFoul) RunoutColors.WarningAmber else muted, fontWeight = FontWeight.SemiBold)) {
                append(missLine.text)
            }
        }
    }
    val spoken = listOfNotNull(runoutText, missLine?.let { missAnnouncement ?: it.spoken }).joinToString(". ")
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (text.isNotEmpty()) {
            Text(
                text = text,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .dimmedWhileUpdating(planLoading.dimsFigures)
                    .testTag(FULLSCREEN_INFO_LINE_TAG)
                    .semantics {
                        contentDescription = spoken
                        if (missAnnouncement != null) liveRegion = LiveRegionMode.Polite
                    },
                style = MaterialTheme.typography.labelSmall,
            )
        }
        if (runoutWaiting) {
            InlineLoader(
                state = planLoading.inline,
                phrase = planLoading.phrase,
                announceKey = LoadingPhrases.PLAN_ANNOUNCE_KEY,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (missLine != null) {
            GlossaryInfoButton(
                term = FOUL_ON_MISS_TERM,
                explanation = FOUL_ON_MISS_EXPLANATION,
                contentDescription = "More information: $FOUL_ON_MISS_TERM",
                compact = true,
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        Text(
            text = BREAKDOWN_LINK_TEXT,
            modifier = Modifier
                .testTag(FULLSCREEN_BREAKDOWN_LINK_TAG)
                .clickable(role = Role.Button, onClick = onOpenBreakdown)
                .padding(vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = RunoutColors.PrimaryCyan,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/**
 * Interactive pocket chooser strip allowing the player to switch the target pocket of the focused shot
 * (either automatically picking the highest-EV pocket or pinning any playable pocket).
 */
@Composable
fun PocketSelectorStrip(
    playablePockets: List<PocketId>,
    activePocketId: PocketId?,
    customPocketOverride: PocketId?,
    onSelectPocketOverride: (PocketId?) -> Unit,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HoldHint(hint = HoldHints.AUTO_POCKET, describe = false) {
            FilterChip(
                selected = customPocketOverride == null,
                onClick = { onSelectPocketOverride(null) },
                modifier = Modifier.defaultMinSize(minHeight = if (compact) 36.dp else 44.dp),
                label = {
                    Text(
                        text = "Auto Pocket",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                },
            )
        }
        for (pocketId in playablePockets) {
            val isSelected = customPocketOverride == pocketId ||
                (customPocketOverride == null && activePocketId == pocketId)
            HoldHint(hint = HoldHints.pocket(pocketId), describe = false) {
                FilterChip(
                    selected = isSelected,
                    onClick = {
                        onSelectPocketOverride(if (customPocketOverride == pocketId) null else pocketId)
                    },
                    modifier = Modifier.defaultMinSize(minHeight = if (compact) 36.dp else 44.dp),
                    label = {
                        Text(
                            text = pocketId.shortLabel(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (customPocketOverride == pocketId) FontWeight.Bold else FontWeight.Medium,
                        )
                    },
                )
            }
        }
    }
}

private fun PocketId.shortLabel(): String = when (this) {
    PocketId.HEAD_LEFT -> "Head L"
    PocketId.HEAD_RIGHT -> "Head R"
    PocketId.SIDE_LEFT -> "Side L"
    PocketId.SIDE_RIGHT -> "Side R"
    PocketId.FOOT_LEFT -> "Foot L"
    PocketId.FOOT_RIGHT -> "Foot R"
}
