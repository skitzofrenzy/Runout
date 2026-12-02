package com.runout.engine.profile

import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.PocketId
import com.runout.engine.model.PocketKind
import com.runout.engine.model.PocketPreset
import com.runout.engine.model.TableSpec
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min

/** How much the cue ball has to cut the object ball: the angle between the cue line and the pot line at contact. */
enum class CutBand { FULL, THREE_QUARTER, HALF, QUARTER, THIN }

/** How far the shot is: the cue ball to the object ball plus the object ball to the pocket. */
enum class DistanceBand { SHORT, MEDIUM, LONG }

/**
 * How hard the shot is played, on the player's speed scale (units `0..10`, [PlayerProfile.unitsForSpeed]).
 *
 * This is the only definition of the five speed words and their edges: every screen that names a speed, the shot
 * read-outs as well as My Stats, takes the word from here. Each band runs up to and including [upToUnits] and starts
 * above the band before it.
 */
enum class SpeedBand(val word: String, val upToUnits: Double) {
    TOUCH("Touch", 2.0),
    SOFT("Soft", 4.5),
    MEDIUM("Medium", 7.0),
    FIRM("Firm", 8.5),
    POWER("Power", PlayerProfile.MAX_SPEED_UNITS),
}

/** The tip's vertical offset: none (stun), above centre (follow) or below it (draw). */
enum class SpinClass { STUN, FOLLOW, DRAW }

/** The cut and the distance of a shot: the 15 groups the statistics are first grouped on. */
data class ShotGroup(val cut: CutBand, val distance: DistanceBand)

/**
 * The kind of a shot, from its planned geometry and stroke (see [ShotClassifier.classify] for the band edges):
 * [cut], [distance], [speed], the vertical [spin] of the tip and whether it also carries [sideSpin], the [pocket] kind
 * and whether the object ball lies [alongRail].
 */
data class ShotType(
    val cut: CutBand,
    val distance: DistanceBand,
    val speed: SpeedBand,
    val spin: SpinClass,
    val sideSpin: Boolean,
    val pocket: PocketKind,
    val alongRail: Boolean,
) {
    /** The (cut, distance) group of this shot. */
    val group: ShotGroup get() = ShotGroup(cut, distance)
}

/**
 * Sorts a played shot into a [ShotType] and names types in plain English.
 *
 * | Band | Rule |
 * |---|---|
 * | Cut | angle at contact `< 7.5°` full, `< 22.5°` three-quarter, `< 40°` half, `< 60°` quarter, else thin |
 * | Distance | cue ball to object ball plus object ball to pocket `< 1.0 m` short, `< 2.0 m` medium, else long |
 * | Speed | the planned speed on the player's scale ([PlayerProfile.unitsForSpeed], quarter-unit steps): `<= 3` soft, `<= 6` medium, `<= 8` firm, else power |
 * | Spin | tip vertical offset (ratio of the ball radius) `>= 0.15` follow, `<= -0.15` draw, else stun; `sideSpin` when the side offset is `>= 0.15` in size |
 * | Pocket | side pockets are those of [PocketId.SIDE_LEFT] and [PocketId.SIDE_RIGHT], the rest are corners |
 * | Along rail | the object ball's centre is within 1.5 ball radii of a cushion nose line |
 *
 * The speed scale is the same for every player ([PlayerProfile.unitsForSpeed] does not read a profile), so a record's
 * speed band does not depend on the profile of its time. The ball radius used for the rail test is that of the record's
 * pocket preset (snooker or pool balls).
 */
object ShotClassifier {
    private const val DEG: Double = PI / 180.0

    private val THREE_QUARTER_FROM_RAD: Double = 7.5 * DEG
    private val HALF_FROM_RAD: Double = 22.5 * DEG
    private val QUARTER_FROM_RAD: Double = 40.0 * DEG
    private val THIN_FROM_RAD: Double = 60.0 * DEG

    private const val MEDIUM_DISTANCE_FROM_M: Double = 1.0
    private const val LONG_DISTANCE_FROM_M: Double = 2.0

    /** Tip offset (ratio of the ball radius) from which a vertical or side offset counts as spin. */
    const val SPIN_TIP_RATIO: Double = 0.15

    /** The object ball counts as along the rail when its centre is within this many ball radii of a nose line. */
    const val ALONG_RAIL_RADII: Double = 1.5

    /** Cut band of a cut of [cutAngleRad] (either sign). */
    fun cutBand(cutAngleRad: Double): CutBand {
        val cut = abs(cutAngleRad)
        return when {
            cut < THREE_QUARTER_FROM_RAD -> CutBand.FULL
            cut < HALF_FROM_RAD -> CutBand.THREE_QUARTER
            cut < QUARTER_FROM_RAD -> CutBand.HALF
            cut < THIN_FROM_RAD -> CutBand.QUARTER
            else -> CutBand.THIN
        }
    }

    /** Distance band of a shot [totalMeters] long (cue ball to object ball plus object ball to pocket). */
    fun distanceBand(totalMeters: Double): DistanceBand = when {
        totalMeters < MEDIUM_DISTANCE_FROM_M -> DistanceBand.SHORT
        totalMeters < LONG_DISTANCE_FROM_M -> DistanceBand.MEDIUM
        else -> DistanceBand.LONG
    }

    /** Speed band of a cue speed of [speedMps]. */
    fun speedBand(speedMps: Double): SpeedBand = speedBandOfUnits(PlayerProfile.unitsForSpeed(speedMps))

    /** Speed band of a speed of [units] on the player's scale. */
    fun speedBandOfUnits(units: Double): SpeedBand =
        SpeedBand.entries.firstOrNull { units <= it.upToUnits } ?: SpeedBand.POWER

    /** The highest speed, in units, of [band] on the player's scale. */
    fun speedBandTopUnits(band: SpeedBand): Double = band.upToUnits

    /** Spin class of a tip [verticalRatio] above (positive) or below (negative) the ball's centre. */
    fun spinClass(verticalRatio: Double): SpinClass = when {
        verticalRatio >= SPIN_TIP_RATIO -> SpinClass.FOLLOW
        verticalRatio <= -SPIN_TIP_RATIO -> SpinClass.DRAW
        else -> SpinClass.STUN
    }

    /** Kind of the pocket at [pocketIndex] in [PocketId] order; an index out of range counts as a corner. */
    fun pocketKind(pocketIndex: Int): PocketKind {
        val id = PocketId.entries.getOrNull(pocketIndex)
        return if (id == PocketId.SIDE_LEFT || id == PocketId.SIDE_RIGHT) PocketKind.SIDE else PocketKind.CORNER
    }

    /**
     * Whether a ball centred at ([x], [y]) on a [lengthMeters] x [widthMeters] table lies within [ALONG_RAIL_RADII] ball
     * radii ([ballRadiusMeters]) of a cushion nose line.
     */
    fun isAlongRail(x: Double, y: Double, lengthMeters: Double, widthMeters: Double, ballRadiusMeters: Double): Boolean {
        val toNose = min(min(x, lengthMeters - x), min(y, widthMeters - y))
        return toNose <= ALONG_RAIL_RADII * ballRadiusMeters
    }

    /** The [ShotType] of [record]'s planned shot. */
    fun classify(record: ShotAttemptRecord): ShotType {
        val planned = record.planned
        val radius = if (record.pocketPreset == PocketPreset.SNOOKER) {
            TableSpec.SNOOKER_BALL_RADIUS_METERS
        } else {
            TableSpec.POOL_BALL_RADIUS_METERS
        }
        val target = record.layoutBefore.spotById(planned.targetBallId)
        val alongRail = target != null &&
            isAlongRail(target.x, target.y, record.tableLengthMeters, record.tableWidthMeters, radius)
        return ShotType(
            cut = cutBand(planned.cutAngleRad),
            distance = distanceBand(planned.cueToObjectMeters + planned.objectToPocketMeters),
            speed = speedBand(planned.cueSpeedMps),
            spin = spinClass(planned.tipVertical),
            sideSpin = abs(planned.tipSide) >= SPIN_TIP_RATIO,
            pocket = pocketKind(planned.pocketIndex),
            alongRail = alongRail,
        )
    }

    /**
     * The name of a (cut, distance) [group]: "long straight pot", "short thin cut", "medium half-ball cut". Straight
     * (full), slight (three-quarter), half-ball, thin (quarter) and very thin (60 degrees and more) are the five cuts;
     * the distance comes first.
     */
    fun plainGroupName(group: ShotGroup): String {
        val distance = when (group.distance) {
            DistanceBand.SHORT -> "short"
            DistanceBand.MEDIUM -> "medium"
            DistanceBand.LONG -> "long"
        }
        val cut = when (group.cut) {
            CutBand.FULL -> "straight pot"
            CutBand.THREE_QUARTER -> "slight cut"
            CutBand.HALF -> "half-ball cut"
            CutBand.QUARTER -> "thin cut"
            CutBand.THIN -> "very thin cut"
        }
        return "$distance $cut"
    }

    /**
     * The name of [type] in plain English: its group name ([plainGroupName]), then what stands out about it, each after a
     * comma: a touch, soft, firm or power stroke (a medium one says nothing), follow, draw or side spin, a ball along the rail
     * and a side pocket. For example "long thin cut, firm speed" or "short straight pot, with draw, into the side pocket".
     */
    fun plainName(type: ShotType): String {
        val parts = ArrayList<String>(5)
        parts += plainGroupName(type.group)
        when (type.speed) {
            SpeedBand.TOUCH -> parts += "touch speed"
            SpeedBand.SOFT -> parts += "soft speed"
            SpeedBand.FIRM -> parts += "firm speed"
            SpeedBand.POWER -> parts += "power stroke"
            SpeedBand.MEDIUM -> Unit
        }
        val spin = buildList {
            when (type.spin) {
                SpinClass.FOLLOW -> add("follow")
                SpinClass.DRAW -> add("draw")
                SpinClass.STUN -> Unit
            }
            if (type.sideSpin) add("side spin")
        }
        if (spin.isNotEmpty()) parts += "with " + spin.joinToString(" and ")
        if (type.alongRail) parts += "along the rail"
        if (type.pocket == PocketKind.SIDE) parts += "into the side pocket"
        return parts.joinToString(", ")
    }
}
