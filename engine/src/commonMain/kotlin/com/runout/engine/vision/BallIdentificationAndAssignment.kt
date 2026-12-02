package com.runout.engine.vision

import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.BallPaletteColor
import com.runout.engine.model.BallSetProfile
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.PocketGeometry
import kotlin.math.exp
import kotlin.math.max

/**
 * A ball found by the detector, described by its image position and dominant colours.
 *
 * [whiteFraction] is the fraction (`0..1`) of the ball's pixels that are white; it separates
 * solids from stripes and finds the cue ball.
 */
data class DetectedBallCandidate(
    val id: Int,
    val imageCenterPx: Vec2,
    val dominantColor: BallPaletteColor,
    val secondaryColor: BallPaletteColor? = null,
    val whiteFraction: Double,
    val detectorConfidence: Double = 0.92,
)

/** Contact state of a ball: touching a cushion nose and/or other balls. */
data class FrozenBallStatus(
    val ballNumber: Int,
    val frozenToCushion: Boolean,
    val frozenToBallNumbers: List<Int>,
)

/** Result of identifying one detected candidate as a numbered ball on the table. */
data class IdentifiedBallResult(
    val candidateId: Int,
    val ball: Ball,
    val rawClothPositionMeters: Vec2,
    val identificationConfidence: Double,
    val needsUserReview: Boolean,
)

/**
 * Full output of rectifying and identifying the balls of one photo.
 *
 * [rejectedCandidateIds] lists detections whose table position lies outside the playing surface by
 * more than a small noise margin, or past a pocket's fall edge, over its hole: they are not balls on
 * the table (a hand on the rail, a cushion shadow, a pocket) and are left out of [layout] instead of
 * being pushed onto the rail. A ball in a pocket's mouth, on the shelf short of the fall edge, is on
 * the table and is kept where it lies.
 */
data class VisionRectificationResult(
    val layout: TableLayout,
    val identifiedBalls: List<IdentifiedBallResult>,
    val frozenBalls: List<FrozenBallStatus>,
    val cameraPositionMeters: Vec3,
    val rejectedCandidateIds: List<Int> = emptyList(),
)

/**
 * A detected [candidate] placed on the table: [positionMeters] is its centre in table metres (the ball-height-corrected
 * position, as [BallIdentificationAndAssignment.rectifyAndIdentifyBalls] reports it).
 */
data class LocatedCandidate(
    val candidate: DetectedBallCandidate,
    val positionMeters: Vec2,
)

/**
 * One detection matched to a ball of the expected table: [candidateId] is now ball [ballNumber], [distanceMeters] from where
 * that ball was expected. [colourCost] is the colour and white-fraction part of the match cost (`0` for a perfect colour fit),
 * [confidence] the detector's confidence reduced by it, and [needsUserReview] is set when the confidence is low.
 * [ballId] is the expected ball's [Ball.id], which tells two expected balls of one number apart.
 */
data class ExpectedBallMatch(
    val candidateId: Int,
    val ballNumber: Int,
    val distanceMeters: Double,
    val colourCost: Double,
    val confidence: Double,
    val needsUserReview: Boolean,
    val ballId: Int = ballNumber,
)

/**
 * The detections of a photo matched to the balls of an expected table.
 *
 * @property matches The detections that took the number of an expected ball, in the order of the candidates given.
 * @property missingBallNumbers Expected balls no detection matched, in ascending order.
 * @property extraCandidateIds Detections that matched no expected ball, in the order given.
 * @property missingBallIds The [Ball.id]s of the expected balls no detection matched, in the order of
 *   [missingBallNumbers].
 */
data class ExpectedAssignment(
    val matches: List<ExpectedBallMatch>,
    val missingBallNumbers: List<Int>,
    val extraCandidateIds: List<Int>,
    val missingBallIds: List<Int> = missingBallNumbers,
)

/**
 * Ball identification via globally optimal (Hungarian) assignment of detected candidates to ball
 * numbers, followed by table-coordinate placement, overlap resolution and frozen-ball detection.
 */
object BallIdentificationAndAssignment {
    const val LOW_CONFIDENCE_THRESHOLD: Double = 0.72
    const val FROZEN_TOLERANCE_METERS: Double = 0.002

    /** Share of a ball radius a corrected centre may lie outside the nose rectangle and still be a ball. */
    const val RAIL_NOISE_MARGIN_FRACTION: Double = 0.10

    private const val MISMATCH_COST = 2.5
    private const val SECONDARY_MATCH_COST = 0.35
    private const val CONFUSION_COST = 0.55
    private const val WHITE_FRACTION_SLOPE = 4.0

    /** Least gap between the white fractions of a photo's solids and stripes for [solidStripeSplit] to use it. */
    private const val MIN_SOLID_STRIPE_GAP = 0.08

    /**
     * Fewest detections on each side of a photo's solid/stripe split. With one or two balls on a side the gap may be a
     * solid showing its number disc (a 9-ball layout has a single stripe, and a solid's disc can read 0.25).
     */
    private const val MIN_SOLID_STRIPE_GROUP = 3

    /** Range a photo's solid/stripe split may take; outside it the gap is not between solids and stripes. */
    private val SOLID_STRIPE_SPLIT_RANGE = 0.10..0.45

    /** Half the band around the split in which neither a solid nor a stripe pays (as 0.35 to 0.40 around 0.375). */
    private const val SOLID_STRIPE_HALF_BAND = 0.025
    /**
     * Cost of one metre between a detection and the ball it is matched to, in the units of the colour cost (a full colour
     * mismatch is 2.5, the white-fraction term reaches 1.6). Ten per metre makes 25 cm as bad as a wrong colour and 1 cm
     * cost 0.1, so two balls of one colour family (the yellow 1 and the yellow-striped 9: the same dominant colour, told
     * apart only by the white fraction, at most 1.6) are decided by distance as soon as each detection is 16 cm nearer to
     * its own spot than to the other's.
     */
    const val DISTANCE_COST_PER_METER: Double = 10.0

    /**
     * Cost of one metre for the cue ball, which travels far on every shot: the planned rest is only a guess, so the cue ball
     * is matched by being the white ball, with only this weak pull towards the planned rest.
     */
    const val CUE_DISTANCE_COST_PER_METER: Double = 1.0

    /** Default reach of a match: an object ball found further than this from an expected spot is not the ball of that spot. */
    const val DEFAULT_MAX_MATCH_DISTANCE_METERS: Double = 0.35

    /** What a detection pays, above a match at the farthest reach, to be left unmatched; it never takes a worse fit. */
    private const val UNMATCHED_MARGIN = 0.25
    private const val FORBIDDEN_MATCH_COST = 1000.0
    private const val PUSH_APART_MAX_ITERATIONS = 200
    private const val PUSH_APART_EPSILON = 1e-9

    private val CONFUSION_PAIRS: Set<Set<BallPaletteColor>> = setOf(
        setOf(BallPaletteColor.RED, BallPaletteColor.MAROON),
        setOf(BallPaletteColor.RED, BallPaletteColor.ORANGE),
        setOf(BallPaletteColor.BLUE, BallPaletteColor.PURPLE),
        setOf(BallPaletteColor.PINK, BallPaletteColor.RED),
        setOf(BallPaletteColor.YELLOW, BallPaletteColor.ORANGE),
        setOf(BallPaletteColor.MAROON, BallPaletteColor.BROWN),
    )

    /**
     * Exact minimum-cost bipartite matching (Hungarian / Kuhn-Munkres, `O(N^2 M)`).
     *
     * Rows are assigned to distinct columns. If there are more rows than columns the matrix is padded
     * with zero-cost dummy columns and the rows that end up on a dummy column get `-1`.
     *
     * @return `result[row] = assignedCol`, or `-1` for a row left without a real column.
     */
    fun solveHungarianAssignment(costMatrix: Array<DoubleArray>): IntArray {
        val rows = costMatrix.size
        if (rows == 0) return IntArray(0)
        val realCols = costMatrix[0].size
        require(costMatrix.all { it.size == realCols }) { "Cost matrix must be rectangular." }
        require(costMatrix.all { row -> row.all { it.isFinite() } }) { "Costs must be finite." }
        if (realCols == 0) return IntArray(rows) { -1 }

        val cols = max(rows, realCols)
        fun cost(r: Int, c: Int): Double = if (c < realCols) costMatrix[r][c] else 0.0

        val inf = Double.MAX_VALUE / 4.0
        val u = DoubleArray(rows + 1)
        val v = DoubleArray(cols + 1)
        val p = IntArray(cols + 1)
        val way = IntArray(cols + 1)

        for (i in 1..rows) {
            p[0] = i
            var j0 = 0
            val minv = DoubleArray(cols + 1) { inf }
            val used = BooleanArray(cols + 1)
            do {
                used[j0] = true
                val i0 = p[j0]
                var delta = inf
                var j1 = 0
                for (j in 1..cols) {
                    if (used[j]) continue
                    val cur = cost(i0 - 1, j - 1) - u[i0] - v[j]
                    if (cur < minv[j]) {
                        minv[j] = cur
                        way[j] = j0
                    }
                    if (minv[j] < delta) {
                        delta = minv[j]
                        j1 = j
                    }
                }
                for (j in 0..cols) {
                    if (used[j]) {
                        u[p[j]] += delta
                        v[j] -= delta
                    } else {
                        minv[j] -= delta
                    }
                }
                j0 = j1
            } while (p[j0] != 0)
            do {
                val j1 = way[j0]
                p[j0] = p[j1]
                j0 = j1
            } while (j0 != 0)
        }

        val result = IntArray(rows) { -1 }
        for (j in 1..cols) {
            val row = p[j]
            if (row != 0 && j - 1 < realCols) {
                result[row - 1] = j - 1
            }
        }
        return result
    }

    /**
     * Identifies [candidates] as numbered balls, places them in table metres and resolves contacts.
     *
     * Each detection is first placed on the table with the ball-height correction. One that lands
     * more than [RAIL_NOISE_MARGIN_FRACTION] of a ball radius outside the nose rectangle, or past a
     * pocket's fall edge, is not a ball on the table: it is listed in
     * [VisionRectificationResult.rejectedCandidateIds] and takes no identity. One inside, or within
     * that margin outside, is placed on the table's playing surface ([TableSpec.playingSurface]):
     * a ball in a pocket's mouth stays where it lies, and one against a cushion is frozen to it.
     *
     * Candidates that cannot be given an identity of their own (more candidates than identities)
     * are kept: each takes the number it fits best by colour, so two balls can share a number, and is
     * marked for review. A ball the player added by hand is never dropped for lack of a free number.
     */
    fun rectifyAndIdentifyBalls(
        candidates: List<DetectedBallCandidate>,
        homography: PerspectiveHomography,
        table: TableSpec,
        ballSet: BallSetProfile = BallSetProfile.standardPool(),
        cameraPositionMeters: Vec3 = Vec3(-0.50, table.widthMeters * 0.5, 1.65),
        allowedObjectBallNumbers: Set<Int> = (1..15).toSet(),
    ): VisionRectificationResult {
        val radius = ballSet.ballRadiusMeters
        val pool = listOf(0) + allowedObjectBallNumbers.filter { it != 0 }.sorted()

        val onTable = ArrayList<DetectedBallCandidate>(candidates.size)
        val centres = ArrayList<Vec2>(candidates.size)
        val rejected = ArrayList<Int>()
        for (candidate in candidates) {
            val centre = homography.imageToBallCenterMeters(
                candidate.imageCenterPx,
                radius,
                cameraPositionMeters,
            )
            if (isOnPlayingSurface(centre, radius, table)) {
                onTable.add(candidate)
                centres.add(centre)
            } else {
                rejected.add(candidate.id)
            }
        }

        val split = if (ballSet.isUkBlackball) null else solidStripeSplit(onTable)
        val costMatrix = Array(onTable.size) { i ->
            DoubleArray(pool.size) { j -> assignmentCost(onTable[i], pool[j], ballSet, split) }
        }
        val assignment = solveHungarianAssignment(costMatrix)

        class Placed(
            val candidate: DetectedBallCandidate,
            val number: Int,
            val cost: Double,
            val rawCloth: Vec2,
            var position: Vec2,
            val sharesNumber: Boolean,
        )

        val placed = ArrayList<Placed>()
        for (i in onTable.indices) {
            val sharesNumber = assignment[i] < 0
            val col = if (sharesNumber) pool.indices.minByOrNull { costMatrix[i][it] } ?: continue else assignment[i]
            val candidate = onTable[i]
            placed.add(
                Placed(
                    candidate = candidate,
                    number = pool[col],
                    cost = costMatrix[i][col],
                    rawCloth = homography.imageToTableCloth(candidate.imageCenterPx),
                    position = clampToPlayable(centres[i], radius, table),
                    sharesNumber = sharesNumber,
                ),
            )
        }

        val positions = placed.map { it.position }.toTypedArray()
        resolveOverlaps(positions, radius, table)
        positions.forEachIndexed { index, pos -> placed[index].position = pos }

        val identified = placed.map { item ->
            val confidence = (item.candidate.detectorConfidence * exp(-0.45 * item.cost))
                .coerceIn(0.05, 0.99)
            IdentifiedBallResult(
                candidateId = item.candidate.id,
                ball = Ball(number = item.number, position = item.position, radiusMeters = radius),
                rawClothPositionMeters = item.rawCloth,
                identificationConfidence = confidence,
                needsUserReview = item.sharesNumber || confidence < LOW_CONFIDENCE_THRESHOLD,
            )
        }
        val layout = TableLayout(table = table, balls = identified.map { it.ball })
        return VisionRectificationResult(
            layout = layout,
            identifiedBalls = identified,
            frozenBalls = detectFrozenBalls(layout),
            cameraPositionMeters = cameraPositionMeters,
            rejectedCandidateIds = rejected,
        )
    }

    /**
     * Gives each detection the number of the ball it most likely is on the table [expected], so a photo taken after a shot
     * keeps every ball's number.
     *
     * The assignment is a Hungarian matching of detections to expected balls. A pair costs the colour cost of
     * [rectifyAndIdentifyBalls] (dominant and secondary colour, confusable pairs, white fraction) plus
     * [DISTANCE_COST_PER_METER] times the distance from the detection to the expected spot; the cue ball, which moves far,
     * pays only [CUE_DISTANCE_COST_PER_METER] and is matched at any distance. A detection can also stay unmatched at a fixed
     * cost just above that of a colour-perfect match at [maxMatchDistanceMeters], and an object ball further than that from
     * a spot is never matched to it. The result is the cheapest total, so a detection takes the near ball of its colour
     * before a far one, and two balls of one colour family each take the spot they sit on, however the colour evidence is
     * split between them.
     *
     * An expected ball nothing matched is in [ExpectedAssignment.missingBallNumbers] (hidden, potted, or moved far); a
     * detection that matched nothing is in [ExpectedAssignment.extraCandidateIds] (a ball that was not expected, or one that
     * moved further than the reach).
     *
     * @param candidates The detections with their table positions.
     * @param expected The table the photo is compared with; its ball numbers are the numbers handed out.
     * @param ballSet The ball colours of the game.
     * @param maxMatchDistanceMeters How far from its expected spot an object ball may be found.
     */
    fun assignToExpected(
        candidates: List<LocatedCandidate>,
        expected: TableLayout,
        ballSet: BallSetProfile = BallSetProfile.standardPool(),
        maxMatchDistanceMeters: Double = DEFAULT_MAX_MATCH_DISTANCE_METERS,
    ): ExpectedAssignment {
        require(maxMatchDistanceMeters > 0.0 && maxMatchDistanceMeters.isFinite()) { "The match reach must be positive." }
        val balls = expected.balls.sortedWith(compareBy({ it.number }, { it.id }))
        val unmatchedCost = DISTANCE_COST_PER_METER * maxMatchDistanceMeters + UNMATCHED_MARGIN

        // One row per detection; the real columns are the expected balls, then one "unmatched" column per detection.
        val costs = Array(candidates.size) { i ->
            val located = candidates[i]
            DoubleArray(balls.size + candidates.size) { j ->
                if (j >= balls.size) {
                    unmatchedCost
                } else {
                    val ball = balls[j]
                    val distance = located.positionMeters.distanceTo(ball.position)
                    val colour = assignmentCost(located.candidate, ball.number, ballSet)
                    when {
                        ball.isCueBall -> colour + CUE_DISTANCE_COST_PER_METER * distance
                        distance > maxMatchDistanceMeters -> FORBIDDEN_MATCH_COST
                        else -> colour + DISTANCE_COST_PER_METER * distance
                    }
                }
            }
        }
        val assignment = solveHungarianAssignment(costs)

        val matches = ArrayList<ExpectedBallMatch>()
        val extra = ArrayList<Int>()
        val matchedIds = HashSet<Int>()
        for (i in candidates.indices) {
            val column = assignment[i]
            val candidate = candidates[i].candidate
            if (column < 0 || column >= balls.size) {
                extra.add(candidate.id)
                continue
            }
            val ball = balls[column]
            val colour = assignmentCost(candidate, ball.number, ballSet)
            val confidence = (candidate.detectorConfidence * exp(-0.45 * colour)).coerceIn(0.05, 0.99)
            matchedIds.add(ball.id)
            matches.add(
                ExpectedBallMatch(
                    candidateId = candidate.id,
                    ballNumber = ball.number,
                    distanceMeters = candidates[i].positionMeters.distanceTo(ball.position),
                    colourCost = colour,
                    confidence = confidence,
                    needsUserReview = confidence < LOW_CONFIDENCE_THRESHOLD,
                    ballId = ball.id,
                ),
            )
        }
        val missing = balls.filter { it.id !in matchedIds }
        return ExpectedAssignment(
            matches = matches,
            missingBallNumbers = missing.map { it.number },
            extraCandidateIds = extra,
            missingBallIds = missing.map { it.id },
        )
    }

    /**
     * Finds balls resting on a cushion nose or touching other balls within [toleranceMeters].
     * Only balls with at least one contact are returned, sorted by ball number.
     */
    fun detectFrozenBalls(
        layout: TableLayout,
        toleranceMeters: Double = FROZEN_TOLERANCE_METERS,
    ): List<FrozenBallStatus> {
        val table = layout.table
        return layout.balls.mapNotNull { ball ->
            val r = ball.radiusMeters
            val x = ball.position.x
            val y = ball.position.y
            val onCushion = x - r <= toleranceMeters ||
                (table.lengthMeters - r) - x <= toleranceMeters ||
                y - r <= toleranceMeters ||
                (table.widthMeters - r) - y <= toleranceMeters
            val touching = layout.balls
                .filter { other ->
                    other !== ball &&
                        ball.position.distanceTo(other.position) <=
                        (r + other.radiusMeters) + toleranceMeters
                }
                .map { it.number }
                .sorted()
            if (onCushion || touching.isNotEmpty()) {
                FrozenBallStatus(ball.number, onCushion, touching)
            } else {
                null
            }
        }.sortedBy { it.ballNumber }
    }

    /**
     * Recommends the best-matching pool ball number (`0..15`) for [candidate] under [ballSet],
     * preferring numbers not present in [excludedNumbers].
     */
    fun suggestBallNumberForCandidate(
        candidate: DetectedBallCandidate,
        ballSet: BallSetProfile = BallSetProfile.standardPool(),
        excludedNumbers: Set<Int> = emptySet(),
    ): Int {
        val candidateNumbers = (0..15).filter { it !in excludedNumbers }
            .ifEmpty { (0..15).toList() }
        return candidateNumbers.minByOrNull { number ->
            assignmentCost(candidate, number, ballSet)
        } ?: 1
    }

    private fun assignmentCost(
        candidate: DetectedBallCandidate,
        number: Int,
        ballSet: BallSetProfile,
        solidStripeSplit: Double? = null,
    ): Double = colourCost(candidate, ballSet.colorForBall(number)) +
        whiteFractionCost(candidate.whiteFraction, number, ballSet.name == "UK Blackball", solidStripeSplit)

    /**
     * The white fraction that separates the solids from the stripes of one photo, or null to keep the fixed limits.
     *
     * The white fraction a stripe shows depends on the photo: on small balls (a radius of a dozen pixels) the white caps
     * near the rim are partly outside the sampled disc, so on the blue broadcast photo the stripes read 0.27 to 0.45 and
     * the solids 0.05 to 0.13, and the fixed limits (solids up to 0.35, stripes from 0.40) take a stripe for a solid.
     * Coloured detections (not white, not black) of one photo fall into two groups with a clear gap; the middle of the
     * widest gap between their sorted white fractions is the split when the gap is at least [MIN_SOLID_STRIPE_GAP], each
     * side holds at least [MIN_SOLID_STRIPE_GROUP] detections and the split lies within [SOLID_STRIPE_SPLIT_RANGE]. Otherwise (few balls,
     * only solids or only stripes, no clear gap) the fixed limits apply.
     */
    internal fun solidStripeSplit(candidates: List<DetectedBallCandidate>): Double? {
        val values = candidates
            .filter { it.dominantColor != BallPaletteColor.WHITE && it.dominantColor != BallPaletteColor.BLACK }
            .map { it.whiteFraction }
            .sorted()
        if (values.size < 2 * MIN_SOLID_STRIPE_GROUP) return null
        var bestGap = 0.0
        var split = Double.NaN
        for (i in MIN_SOLID_STRIPE_GROUP - 1 until values.size - MIN_SOLID_STRIPE_GROUP) {
            val gap = values[i + 1] - values[i]
            if (gap > bestGap) {
                bestGap = gap
                split = 0.5 * (values[i] + values[i + 1])
            }
        }
        return split.takeIf { bestGap >= MIN_SOLID_STRIPE_GAP && it in SOLID_STRIPE_SPLIT_RANGE }
    }

    private fun colourCost(
        candidate: DetectedBallCandidate,
        expected: BallPaletteColor,
    ): Double {
        val dominant = candidate.dominantColor
        return when {
            dominant == expected -> 0.0
            candidate.secondaryColor == expected -> SECONDARY_MATCH_COST
            setOf(dominant, expected) in CONFUSION_PAIRS -> CONFUSION_COST
            else -> MISMATCH_COST
        }
    }

    private fun whiteFractionCost(
        whiteFraction: Double,
        number: Int,
        isUkBlackball: Boolean = false,
        solidStripeSplit: Double? = null,
    ): Double = when (number) {
        0 -> max(0.0, 0.78 - whiteFraction) * WHITE_FRACTION_SLOPE
        8 -> max(0.0, whiteFraction - 0.30) * WHITE_FRACTION_SLOPE
        in 1..7 -> if (isUkBlackball) {
            max(0.0, whiteFraction - 0.65) * WHITE_FRACTION_SLOPE
        } else {
            val solidMax = solidStripeSplit?.let { it - SOLID_STRIPE_HALF_BAND } ?: 0.35
            max(0.0, whiteFraction - solidMax) * WHITE_FRACTION_SLOPE
        }
        in 9..15 -> if (isUkBlackball) {
            max(0.0, whiteFraction - 0.65) * WHITE_FRACTION_SLOPE
        } else {
            val stripeMin = solidStripeSplit?.let { it + SOLID_STRIPE_HALF_BAND } ?: 0.40
            max(0.0, stripeMin - whiteFraction) * WHITE_FRACTION_SLOPE
        }
        else -> 0.0
    }

    /**
     * True when the ball-height-corrected centre [p] can be a ball on [table]: inside the nose
     * rectangle or at most [RAIL_NOISE_MARGIN_FRACTION] of a radius outside it, and not past a
     * pocket's fall edge.
     *
     * A ball frozen to a cushion has its centre one radius inside the nose line once the correction
     * is applied, so a real ball is never outside the rectangle by more than the error of its image
     * position; a hand or cue on the rail, a shadow on the cushion or a pocket opening is. The
     * margin is a tenth of a radius (about 3 mm on a pool ball): on synthetic renders of balls
     * frozen to all four rails the recovered centres are within 13 mm of the true centre and always
     * inside the nose line, so the margin only allows for sub-pixel noise.
     *
     * A ball can rest anywhere on the slate in a pocket's mouth, up to the fall edge, so a ball
     * sitting at the jaws or on the shelf is kept ([TableSpec.playingSurface]). Only a centre past
     * the fall edge ([PocketGeometry.containsRestingBall]) is a pocket opening seen as a blob,
     * centred over the hole well beyond the edge, or a ball that would already have dropped, and is
     * rejected.
     */
    private fun isOnPlayingSurface(p: Vec2, r: Double, table: TableSpec): Boolean {
        if (!p.x.isFinite() || !p.y.isFinite()) return false
        val margin = RAIL_NOISE_MARGIN_FRACTION * r
        if (p.x < -margin || p.x > table.lengthMeters + margin) return false
        if (p.y < -margin || p.y > table.widthMeters + margin) return false
        return table.pockets.none { pocket -> PocketGeometry.containsRestingBall(p, pocket, r) }
    }

    /**
     * The centre nearest to [p] where a ball of radius [r] rests on [table]'s playing surface: [p] itself in a
     * pocket's mouth or on its shelf, otherwise moved off the cushions and facings.
     */
    private fun clampToPlayable(p: Vec2, r: Double, table: TableSpec): Vec2 = table.playingSurface.nearestOnSurface(p, r)

    /** Symmetrically pushes apart overlapping pairs in-place, re-clamping to the playing surface. */
    private fun resolveOverlaps(positions: Array<Vec2>, r: Double, table: TableSpec) {
        val minDistance = 2.0 * r
        repeat(PUSH_APART_MAX_ITERATIONS) {
            var moved = false
            for (i in positions.indices) {
                for (j in i + 1 until positions.size) {
                    val a = positions[i]
                    val b = positions[j]
                    val distance = a.distanceTo(b)
                    if (distance >= minDistance - PUSH_APART_EPSILON) continue
                    val direction = if (distance < PUSH_APART_EPSILON) Vec2.UNIT_X else (b - a) / distance
                    val push = (minDistance - distance) / 2.0 + PUSH_APART_EPSILON
                    positions[i] = clampToPlayable(a - direction * push, r, table)
                    positions[j] = clampToPlayable(b + direction * push, r, table)
                    moved = true
                }
            }
            if (!moved) return
        }
    }
}
