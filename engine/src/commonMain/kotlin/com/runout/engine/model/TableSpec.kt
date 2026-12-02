package com.runout.engine.model

import com.runout.engine.math.Vec2
import com.runout.engine.physics.MotionPhysics
import com.runout.engine.physics.PlayingSurface
import com.runout.engine.physics.PostShotTableSimulation
import com.runout.engine.physics.SpinPhysics
import kotlin.math.PI
import kotlin.math.round
import kotlin.math.sqrt

/**
 * Standard 6-pocket identifiers following the table coordinate convention:
 * - Head end (`x = 0`) is the break end.
 * - Foot end (`x = lengthMeters`) is the rack end.
 * - Left rail is `y = 0`; right rail is `y = widthMeters`.
 */
enum class PocketId(val displayName: String) {
    HEAD_LEFT("Head Left"),
    HEAD_RIGHT("Head Right"),
    SIDE_LEFT("Side Left"),
    SIDE_RIGHT("Side Right"),
    FOOT_LEFT("Foot Left"),
    FOOT_RIGHT("Foot Right"),
}

/** Corner or side (middle) pocket. */
enum class PocketKind { CORNER, SIDE }

/**
 * Geometry of a single pocket in SI metres: an opening cut into the cushions, with the hole behind the nose line.
 *
 * - [jawTipA], [jawTipB]: the two points where the cushion noses end and turn into the pocket (the points of the
 *   pocket). The mouth is the segment between them; for a corner pocket it cuts across the corner of the nose
 *   rectangle, for a side pocket it lies on the nose line.
 * - [axisIntoPocket]: unit vector from the mouth into the pocket, away from the playing surface.
 * - [facingAngleRad]: angle at each jaw tip between the cushion nose (pointing away from the pocket) and the facing
 *   (pointing into the pocket), measured through the cushion. `135°` for a corner and `90°` for a side pocket would
 *   make the facings parallel to the pocket axis; larger angles make them close in toward the back of the pocket.
 * - [shelfDepthMeters]: the slate between the mouth and the fall edge, measured from the middle of the mouth along
 *   [axisIntoPocket] to the nearest point of the fall edge.
 * - [holeRadiusMeters]: radius of the fall edge. Seen from above the slate ends in an arc of this radius around
 *   [holeCenter], whose nearest point to the table lies on the pocket's axis at [shelfDepthMeters] behind the mouth.
 *   A ball drops when its centre passes that arc ([com.runout.engine.physics.PocketGeometry.isPastFallEdge]).
 */
data class PocketSpec(
    val id: PocketId,
    val jawTipA: Vec2,
    val jawTipB: Vec2,
    val axisIntoPocket: Vec2,
    val facingAngleRad: Double,
    val shelfDepthMeters: Double,
    val holeRadiusMeters: Double,
) {
    val kind: PocketKind
        get() = if (id == PocketId.SIDE_LEFT || id == PocketId.SIDE_RIGHT) PocketKind.SIDE else PocketKind.CORNER

    /** Tip-to-tip width of the mouth. */
    val mouthWidthMeters: Double get() = jawTipA.distanceTo(jawTipB)

    /** Middle of the mouth: inside the nose rectangle for a corner pocket, on the nose line for a side pocket. */
    val mouthCenter: Vec2 get() = (jawTipA + jawTipB) * 0.5

    /** Centre of the fall-edge arc, behind the nose line and outside the playing rectangle. */
    val holeCenter: Vec2 get() = mouthCenter + axisIntoPocket * (shelfDepthMeters + holeRadiusMeters)
}

/** [widths] snooker ball diameters, in metres rounded to a tenth of a millimetre. */
private fun snookerBallWidths(widths: Double): Double =
    round(widths * 2.0 * TableSpec.SNOOKER_BALL_RADIUS_METERS * 10_000.0) / 10_000.0

/**
 * Pocket cuts: mouth, facing angle, shelf and fall-edge radius of the corner and side pockets. The sources and the
 * reasoning behind every number are in `docs/research/physics.md` (Pockets: mouth, shelf and fall edge).
 *
 * - Mouths, facing angles and shelves follow the World Pool-Billiard Association equipment specification where it
 *   gives them (corner mouth 4.5-4.625 in, side mouth 5-5.125 in, facing angle 142° ± 1° corner and 104° ± 1° side,
 *   shelf 1-2.25 in corner and 0-0.375 in side). Values outside or not given by it are estimates, marked per preset.
 * - The fall-edge radii, 69.9 mm (2.75 in) for corners and 76.2 mm (3 in) for sides, are the model values of
 *   Alciatore's pocket proofs (technical proofs 3.6 and 3.5); the specification gives none. Snooker's are estimates.
 */
enum class PocketPreset(
    val cornerMouthMeters: Double,
    val sideMouthMeters: Double,
    val cornerFacingAngleDeg: Double,
    val sideFacingAngleDeg: Double,
    val cornerShelfMeters: Double,
    val sideShelfMeters: Double,
    val cornerHoleRadiusMeters: Double,
    val sideHoleRadiusMeters: Double,
) {
    /**
     * WPA tournament cut: 4.5 in corners, 5 in sides, 142° / 104° facings, 1.75 in / 0.1875 in shelves (the corner
     * shelf is a value inside the allowed range, an estimate).
     */
    TOURNAMENT(0.1143, 0.1270, 142.0, 104.0, 0.0445, 0.0048, 0.0699, 0.0762),

    /**
     * "Pro-cut": the WPA minimum mouths, as for [TOURNAMENT], with the deepest allowed shelves (2.25 in corner,
     * 0.375 in side) and facings 1° steeper (143° / 105°, the top of the allowed tolerance).
     */
    PRO_CUT(0.1143, 0.1270, 143.0, 105.0, 0.0572, 0.0095, 0.0699, 0.0762),

    /**
     * Looser bar-box cut: 4.875 in corners, 5.375 in sides, 141° / 103° facings, a 1 in corner shelf and none at the
     * side. Mouths and angles are estimates; the corner shelf is the WPA minimum.
     */
    BAR_BOX(0.1238, 0.1365, 141.0, 103.0, 0.0254, 0.0, 0.0699, 0.0762),

    /**
     * Snooker, every value an estimate: corners 1.65 ball widths and middles 2 ball widths across at the nose line
     * (86.6 mm and 105 mm for 52.5 mm balls), 140° / 100° facings, 30 mm / 10 mm shelves, fall-edge radii 64.2 mm and
     * 70.0 mm. Real snooker pockets have curved jaws; straight facings approximate them.
     */
    SNOOKER(snookerBallWidths(1.65), snookerBallWidths(2.0), 140.0, 100.0, 0.0300, 0.0100, 0.0642, 0.0700),
    ;

    companion object {
        /** Default cut for a table with balls of [ballRadiusMeters]: snooker for snooker balls, else tournament pool. */
        fun forBallRadius(ballRadiusMeters: Double): PocketPreset =
            if (ballRadiusMeters < 0.0275) SNOOKER else TOURNAMENT
    }
}

/**
 * Assumed cloth roll and rail density presets for uncalibrated tables or online photo/video scans. Every value is an
 * estimate for that kind of table, not a measurement.
 *
 * Spinning friction scales with sliding friction (the same cloth under the same contact patch, see
 * [ClothParams.spinningFrictionMuSp]); cushion friction and nose height are not known to differ between these table
 * types, so every preset uses the defaults.
 */
enum class AssumedSurfacePreset(
    val rollingResistanceMuR: Double,
    val slidingFrictionMuS: Double,
    val cushionRestitutionEc: Double,
    val cushionFrictionFc: Double = ClothParams.DEFAULT_CUSHION_FRICTION_FC,
    val cushionNoseHeightRatio: Double = ClothParams.DEFAULT_CUSHION_NOSE_HEIGHT_RATIO,
) {
    /** Fast tournament worsted cloth and lively tournament-grade cushion rubber (ideal assumed preset for online broadcast photos/videos). */
    PRO_BROADCAST_FAST(0.0068, 0.165, 0.82),

    /** Balanced commercial cloth & standard rails. */
    STANDARD_POOL_HALL(0.0100, 0.200, 0.75),

    /** Slow napped bar cloth & softer/dead rails. */
    SLOW_BAR_BOX_HEAVY(0.0145, 0.240, 0.66),

    /** Fine directional snooker cloth & steel-block rails. */
    SNOOKER_DIRECTIONAL(0.0082, 0.180, 0.78),
    ;

    /** Spinning friction for this preset's cloth, [ClothParams.spinningFrictionForSliding] of its sliding friction. */
    val spinningFrictionMuSp: Double get() = ClothParams.spinningFrictionForSliding(slidingFrictionMuS)
}

/**
 * Cloth and cushion physical parameters (dimensionless coefficients).
 *
 * - [rollingResistanceMuR], [slidingFrictionMuS]: ball on cloth, rolling and sliding.
 * - [cushionRestitutionEc]: restitution of the ball-cushion contact along its contact normal (the line from the
 *   contact point on the cushion nose to the ball's centre), in `0.50..0.92`. A head-on rebound leaves at a little
 *   less than this, because the contact normal is tilted (see [cushionNoseHeightRatio]) and friction acts too.
 * - [cushionFrictionFc]: ball-cushion sliding friction, in `0.05..0.40`.
 * - [cushionNoseHeightRatio]: height of the cushion nose above the bed as a fraction of the ball diameter, in
 *   `0.60..0.70`; the cushion meets the ball `(2 * ratio - 1) * R` above its centre.
 * - [spinningFrictionMuSp]: friction that brakes spin about the vertical axis, in `0.003..0.05`; that spin decays at
 *   `5 * muSp * g / (2 R)` whatever the ball is doing.
 *
 * Defaults and sources:
 *
 * - `muR = 0.010` and `muS = 0.20` are the middles of the literature ranges in `docs/research/physics.md`; starting
 *   values, not measurements of any one cloth.
 * - `e_c = 0.75` and `f_c = 0.20` are estimates: no measurement of a pool cushion stands behind them. They are
 *   within the ranges the physics note gives (0.6-0.9 and about 0.2) and are what the integrated cushion impact
 *   ([com.runout.engine.physics.CushionContact]) uses until a bank drill fits them.
 * - The nose height is the middle of the 62.5-64.5 % of ball diameter that the WPA equipment specifications allow.
 * - `muSp = 0.0635 * muS` (0.0127 by default) is the braking torque of a flat contact patch of radius `a` under
 *   uniform pressure, `(2/3) * muS * N * a`, which spins a ball down at about 11 rad/s^2. The law is plain mechanics;
 *   the patch radius `a = 2.7 mm` is an estimate, not a measurement.
 *
 * All of them are meant to be replaced by calibration.
 */
data class ClothParams(
    val rollingResistanceMuR: Double = 0.010,
    val slidingFrictionMuS: Double = 0.20,
    val cushionRestitutionEc: Double = 0.75,
    val cushionFrictionFc: Double = DEFAULT_CUSHION_FRICTION_FC,
    val cushionNoseHeightRatio: Double = DEFAULT_CUSHION_NOSE_HEIGHT_RATIO,
    val spinningFrictionMuSp: Double = spinningFrictionForSliding(slidingFrictionMuS),
) {
    /**
     * Returns an updated [ClothParams] with clamped cloth roll ([rollingResistanceMuR] in `0.004..0.025`)
     * and rail bounce ([cushionRestitutionEc] in `0.50..0.92`). Every other coefficient is kept as it is: sliding
     * friction ([slidingFrictionMuS]) and the spinning friction that goes with it are separate properties of the
     * cloth, set by a preset or fitted by the stun drill, and do not follow the rolling resistance.
     */
    fun withAdjustedRollAndRail(
        rollingResistanceMuR: Double = this.rollingResistanceMuR,
        cushionRestitutionEc: Double = this.cushionRestitutionEc,
    ): ClothParams {
        val safeMuR = if (rollingResistanceMuR.isNaN()) {
            if (this.rollingResistanceMuR.isNaN()) 0.010 else this.rollingResistanceMuR
        } else {
            rollingResistanceMuR
        }
        val safeEc = if (cushionRestitutionEc.isNaN()) {
            if (this.cushionRestitutionEc.isNaN()) 0.75 else this.cushionRestitutionEc
        } else {
            cushionRestitutionEc
        }
        return copy(
            rollingResistanceMuR = safeMuR.coerceIn(0.004, 0.025),
            cushionRestitutionEc = safeEc.coerceIn(MIN_CUSHION_RESTITUTION_EC, MAX_CUSHION_RESTITUTION_EC),
        )
    }

    companion object {
        const val DEFAULT_CUSHION_FRICTION_FC: Double = 0.20
        const val DEFAULT_CUSHION_NOSE_HEIGHT_RATIO: Double = 0.635

        const val MIN_CUSHION_RESTITUTION_EC: Double = 0.50
        const val MAX_CUSHION_RESTITUTION_EC: Double = 0.92
        const val MIN_CUSHION_FRICTION_FC: Double = 0.05
        const val MAX_CUSHION_FRICTION_FC: Double = 0.40
        const val MIN_CUSHION_NOSE_HEIGHT_RATIO: Double = 0.60
        const val MAX_CUSHION_NOSE_HEIGHT_RATIO: Double = 0.70
        const val MIN_SPINNING_FRICTION_MU_SP: Double = 0.003
        const val MAX_SPINNING_FRICTION_MU_SP: Double = 0.05

        /** `(2/3) * a / R` for a uniform-pressure contact patch of radius `a`, about 2.7 mm on a 57.15 mm ball. */
        private const val SPINNING_TO_SLIDING_FRICTION_RATIO: Double = 0.0635

        /** Spinning friction of a cloth with sliding friction [slidingFrictionMuS]: `0.0635 * muS`. */
        fun spinningFrictionForSliding(slidingFrictionMuS: Double): Double =
            (SPINNING_TO_SLIDING_FRICTION_RATIO * slidingFrictionMuS)
                .coerceIn(MIN_SPINNING_FRICTION_MU_SP, MAX_SPINNING_FRICTION_MU_SP)

        fun fromPreset(preset: AssumedSurfacePreset): ClothParams = ClothParams(
            rollingResistanceMuR = preset.rollingResistanceMuR,
            slidingFrictionMuS = preset.slidingFrictionMuS,
            cushionRestitutionEc = preset.cushionRestitutionEc,
            cushionFrictionFc = preset.cushionFrictionFc,
            cushionNoseHeightRatio = preset.cushionNoseHeightRatio,
            spinningFrictionMuSp = preset.spinningFrictionMuSp,
        )
    }
}

/**
 * The game a table is built for. It decides the ball size and the default pocket cut, so code that needs to know
 * whether a table is a snooker table asks its [TableSpec.kind] rather than its name or its pockets.
 */
enum class TableKind(
    val defaultBallRadiusMeters: Double,
    val defaultPocketPreset: PocketPreset,
) {
    POOL(TableSpec.POOL_BALL_RADIUS_METERS, PocketPreset.TOURNAMENT),
    SNOOKER(TableSpec.SNOOKER_BALL_RADIUS_METERS, PocketPreset.SNOOKER),
    ;

    companion object {
        /** Kind of a table played with balls of [ballRadiusMeters]: snooker for snooker balls, else pool. */
        fun forBallRadius(ballRadiusMeters: Double): TableKind =
            if (PocketPreset.forBallRadius(ballRadiusMeters) == PocketPreset.SNOOKER) SNOOKER else POOL
    }
}

/**
 * Contact parameters of the balls played on a table (dimensionless).
 *
 * - [frictionMu]: ball-ball friction at 1 m/s of relative sliding speed
 *   ([SpinPhysics.BALL_BALL_FRICTION_REFERENCE_SPEED_MPS]). The throw law scales its whole speed-dependent friction
 *   curve by `frictionMu / SpinPhysics.DEFAULT_BALL_BALL_FRICTION_MU`
 *   ([SpinPhysics.ballBallFrictionAtSlidingSpeed]), so this one number describes the balls. In
 *   [MIN_FRICTION_MU]`..`[MAX_FRICTION_MU], the range the calibration drill fits over.
 * - [restitution]: ball-ball restitution along the line of centres, in [MIN_RESTITUTION]`..`[MAX_RESTITUTION]
 *   (published measurements of phenolic pool balls lie in about `0.92..0.98`).
 *
 * The defaults are those of typical phenolic balls: friction about `0.046` at 1 m/s, restitution `0.93`. Calibration
 * replaces [frictionMu] ([com.runout.engine.calibration.SavedTableProfile.toEffectiveTableSpec]).
 */
data class BallContactParams(
    val frictionMu: Double = SpinPhysics.DEFAULT_BALL_BALL_FRICTION_MU,
    val restitution: Double = MotionPhysics.BALL_BALL_RESTITUTION,
) {
    companion object {
        const val MIN_FRICTION_MU: Double = 0.02
        const val MAX_FRICTION_MU: Double = 0.12
        const val MIN_RESTITUTION: Double = 0.85
        const val MAX_RESTITUTION: Double = 0.98
    }
}

/**
 * Table specification in SI metres.
 *
 * Coordinate convention:
 * - Origin `(0, 0)` is at the head-end left cushion nose.
 * - `x` runs along the long side towards the foot end (`0..lengthMeters`).
 * - `y` runs across the table (`0..widthMeters`).
 *
 * Identity:
 * - [kind] says whether this is a pool or a snooker table; it defaults from the ball size.
 * - [pocketPreset] is the cut the [pockets] were built from, or `null` for a custom set. When [pockets] is left to its
 *   default it is the default cut for the ball size, and [pocketPreset] then defaults to that cut. To change the cut
 *   or the size use [withPocketPreset] and [withSize], which rebuild the pockets with it; a `copy` that changes
 *   [pockets], [lengthMeters] or [widthMeters] alone leaves [pocketPreset] describing the old pockets.
 * - [name] is for display only; nothing should decide behaviour from it.
 *
 * [ballContact] holds the ball-ball friction and restitution used by every contact on this table.
 *
 * [hardShotLimitMps] is the speed above which a ball meeting a cushion is taken to jump off this table, or `null` when
 * the table has no such limit. A ball rolling on the cloth meets a standard cushion at a nose height of about 63.5 % of
 * the ball's diameter, above its centre, so the cushion presses it into the bed and it does not hop; balls leave the
 * table when they are already airborne (a hard, elevated stroke) or the cushions are low or worn, and neither is
 * simulated, which is why the limit comes from the player's report of how this table behaves. It is a property of the
 * physical table, like [cloth], so [withSize], [withPocketPreset], [withClothParams] and [withBallContact] keep it,
 * and it is in `0.3 m/s` and above ([MIN_HARD_SHOT_LIMIT_MPS]). Planners reject a stroke whose simulation has a ball
 * meet a cushion faster than it ([ballLeavesTable]).
 */
data class TableSpec(
    val lengthMeters: Double,
    val widthMeters: Double,
    val ballRadiusMeters: Double = POOL_BALL_RADIUS_METERS,
    val pockets: List<PocketSpec> = defaultPockets(lengthMeters, widthMeters, ballRadiusMeters),
    val cloth: ClothParams = ClothParams(),
    val name: String = "9 ft Pool",
    val kind: TableKind = TableKind.forBallRadius(ballRadiusMeters),
    val pocketPreset: PocketPreset? = PocketPreset.entries.firstOrNull { preset ->
        pockets == defaultPockets(lengthMeters, widthMeters, ballRadiusMeters, preset)
    },
    val ballContact: BallContactParams = BallContactParams(),
    val hardShotLimitMps: Double? = null,
) {
    init {
        require(hardShotLimitMps == null || hardShotLimitMps > MIN_HARD_SHOT_LIMIT_MPS) {
            "hardShotLimitMps must be null or above $MIN_HARD_SHOT_LIMIT_MPS m/s, was $hardShotLimitMps."
        }
    }

    /**
     * The slate a ball's centre can reach on this table, the pocket mouths and shelves included: see [PlayingSurface].
     * Worked out once per table, on first use.
     */
    val playingSurface: PlayingSurface by lazy(LazyThreadSafetyMode.PUBLICATION) { PlayingSurface(this) }

    /**
     * Returns true if a ball of [radius] centred at [pos] lies inside the cushion-nose rectangle without overlapping
     * the cushion noses. The mouths and shelves of the pockets are not part of it; [playingSurface] includes them.
     */
    fun isWithinPlayableBounds(pos: Vec2, radius: Double = ballRadiusMeters): Boolean {
        return pos.x >= radius &&
            pos.x <= lengthMeters - radius &&
            pos.y >= radius &&
            pos.y <= widthMeters - radius
    }

    /**
     * Head spot at 1/4 of table length, centred across the width.
     */
    fun headSpot(): Vec2 = Vec2(lengthMeters * 0.25, widthMeters * 0.5)

    /**
     * Foot spot at 3/4 of table length, centred across the width.
     */
    fun footSpot(): Vec2 = Vec2(lengthMeters * 0.75, widthMeters * 0.5)

    fun pocketById(id: PocketId): PocketSpec = pockets.first { it.id == id }

    /**
     * Returns a copy of this table specification with updated [ClothParams].
     */
    fun withClothParams(newCloth: ClothParams): TableSpec = copy(cloth = newCloth)

    /** This table with its six pockets rebuilt as [preset]. */
    fun withPocketPreset(preset: PocketPreset): TableSpec =
        copy(pockets = defaultPockets(lengthMeters, widthMeters, ballRadiusMeters, preset), pocketPreset = preset)

    /**
     * This table resized to [lengthMeters] x [widthMeters] with its pockets rebuilt for the new size in the same cut
     * ([pocketPreset], or the default cut of its [kind] when the pockets were custom).
     */
    fun withSize(lengthMeters: Double, widthMeters: Double): TableSpec {
        val preset = pocketPreset ?: kind.defaultPocketPreset
        return copy(
            lengthMeters = lengthMeters,
            widthMeters = widthMeters,
            pockets = defaultPockets(lengthMeters, widthMeters, ballRadiusMeters, preset),
            pocketPreset = preset,
        )
    }

    /** This table with ball-ball contact parameters [newContact]. */
    fun withBallContact(newContact: BallContactParams): TableSpec = copy(ballContact = newContact)

    /** This table with its hard-shot limit set to [limit] in m/s (above [MIN_HARD_SHOT_LIMIT_MPS]), or removed with `null`. */
    fun withHardShotLimit(limit: Double?): TableSpec = copy(hardShotLimitMps = limit)

    /**
     * True when [simulation], played on this table, has a ball meet a cushion faster than [hardShotLimitMps]: on a real
     * table such a ball can jump off it. Always false on a table with no limit. A pure function of the simulation's
     * [PostShotTableSimulation.maxCushionImpactSpeedMps], so a sampler of executed strokes can count the shots that fail.
     */
    fun ballLeavesTable(simulation: PostShotTableSimulation): Boolean =
        exceedsHardShotLimit(simulation.maxCushionImpactSpeedMps)

    /** True when a ball meeting a cushion at [speedMps] is faster than [hardShotLimitMps]; false with no limit. */
    fun exceedsHardShotLimit(speedMps: Double): Boolean {
        val limit = hardShotLimitMps ?: return false
        return speedMps > limit
    }

    companion object {
        /** A [hardShotLimitMps] must be above this, in m/s: a limit at or below it would reject almost every stroke. */
        const val MIN_HARD_SHOT_LIMIT_MPS: Double = 0.3

        const val POOL_BALL_RADIUS_METERS: Double = 0.028575
        const val SNOOKER_BALL_RADIUS_METERS: Double = 0.02625

        /**
         * The six pockets of an [lengthMeters] x [widthMeters] nose rectangle cut as [preset]. Corner jaw tips sit
         * `m / sqrt(2)` along each rail from the corner, side tips `m / 2` either side of the middle of the long rail.
         */
        fun defaultPockets(
            lengthMeters: Double,
            widthMeters: Double,
            ballRadiusMeters: Double = POOL_BALL_RADIUS_METERS,
            preset: PocketPreset = PocketPreset.forBallRadius(ballRadiusMeters),
        ): List<PocketSpec> {
            val l = lengthMeters
            val w = widthMeters
            val c = preset.cornerMouthMeters / sqrt(2.0)
            val s = preset.sideMouthMeters * 0.5
            fun corner(id: PocketId, cornerPoint: Vec2, alongX: Double, alongY: Double): PocketSpec = PocketSpec(
                id = id,
                jawTipA = Vec2(cornerPoint.x + alongX * c, cornerPoint.y),
                jawTipB = Vec2(cornerPoint.x, cornerPoint.y + alongY * c),
                axisIntoPocket = Vec2(-alongX, -alongY).normalized(),
                facingAngleRad = preset.cornerFacingAngleDeg * PI / 180.0,
                shelfDepthMeters = preset.cornerShelfMeters,
                holeRadiusMeters = preset.cornerHoleRadiusMeters,
            )
            fun side(id: PocketId, railY: Double, inwardY: Double): PocketSpec = PocketSpec(
                id = id,
                jawTipA = Vec2(l * 0.5 - s, railY),
                jawTipB = Vec2(l * 0.5 + s, railY),
                axisIntoPocket = Vec2(0.0, -inwardY),
                facingAngleRad = preset.sideFacingAngleDeg * PI / 180.0,
                shelfDepthMeters = preset.sideShelfMeters,
                holeRadiusMeters = preset.sideHoleRadiusMeters,
            )
            return listOf(
                corner(PocketId.HEAD_LEFT, Vec2(0.0, 0.0), 1.0, 1.0),
                corner(PocketId.HEAD_RIGHT, Vec2(0.0, w), 1.0, -1.0),
                side(PocketId.SIDE_LEFT, 0.0, 1.0),
                side(PocketId.SIDE_RIGHT, w, -1.0),
                corner(PocketId.FOOT_LEFT, Vec2(l, 0.0), -1.0, 1.0),
                corner(PocketId.FOOT_RIGHT, Vec2(l, w), -1.0, -1.0),
            )
        }

        /** 9 ft regulation pool table: `2.54 x 1.27 m`, 57.15 mm balls (`R = 0.028575 m`), cut as [pocketPreset]. */
        fun nineFootPool(
            cloth: ClothParams = ClothParams(),
            pocketPreset: PocketPreset = PocketPreset.TOURNAMENT,
        ): TableSpec = standard(2.54, 1.27, TableKind.POOL, pocketPreset, cloth, "9 ft Pool")

        /** 8 ft pool table: `2.24 x 1.12 m`, 57.15 mm balls (`R = 0.028575 m`), cut as [pocketPreset]. */
        fun eightFootPool(
            cloth: ClothParams = ClothParams(),
            pocketPreset: PocketPreset = PocketPreset.TOURNAMENT,
        ): TableSpec = standard(2.24, 1.12, TableKind.POOL, pocketPreset, cloth, "8 ft Pool")

        /** 7 ft bar-box pool table: `1.98 x 0.99 m`, 57.15 mm balls (`R = 0.028575 m`), cut as [pocketPreset]. */
        fun sevenFootPool(
            cloth: ClothParams = ClothParams(),
            pocketPreset: PocketPreset = PocketPreset.TOURNAMENT,
        ): TableSpec = standard(1.98, 0.99, TableKind.POOL, pocketPreset, cloth, "7 ft Pool")

        /** Full-size 12 ft snooker table: `3.569 x 1.778 m`, 52.5 mm balls (`R = 0.02625 m`), cut as [pocketPreset]. */
        fun fullSizeSnooker(
            cloth: ClothParams = ClothParams(),
            pocketPreset: PocketPreset = PocketPreset.SNOOKER,
        ): TableSpec = standard(3.569, 1.778, TableKind.SNOOKER, pocketPreset, cloth, "12 ft Snooker")

        private fun standard(
            lengthMeters: Double,
            widthMeters: Double,
            kind: TableKind,
            pocketPreset: PocketPreset,
            cloth: ClothParams,
            name: String,
        ): TableSpec = TableSpec(
            lengthMeters = lengthMeters,
            widthMeters = widthMeters,
            ballRadiusMeters = kind.defaultBallRadiusMeters,
            pockets = defaultPockets(lengthMeters, widthMeters, kind.defaultBallRadiusMeters, pocketPreset),
            cloth = cloth,
            name = name,
            kind = kind,
            pocketPreset = pocketPreset,
        )
    }
}
