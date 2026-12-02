package com.runout.app.planning

import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.EightBallGroup
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.GameType
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.PocketId
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.planner.RollingPlanState
import com.runout.engine.planner.RollingRunoutPlanner
import kotlin.random.Random

/** 8-ball tables for choosing another shot, on a 9 ft table with the game and rules the tests ask for. */
internal object ShotChoiceFixtures {
    val table: TableSpec = TableSpec.nineFootPool()
    private val radius = table.ballRadiusMeters

    val solids = GameRulesState(GameType.EIGHT_BALL, EightBallGroup.SOLIDS)
    val openTable = GameRulesState(GameType.EIGHT_BALL, EightBallGroup.OPEN)
    val profile = PlayerProfile()

    fun ball(number: Int, x: Double, y: Double, id: Int = number): Ball = Ball(number, Vec2(x, y), radiusMeters = radius, id = id)

    /** Solids 2, 3, 4 and 5 with a clear pot each: the 2 and the 4 both go into Head Right (the planner picks the 4 into Side Right). */
    val sharedPocket: TableLayout = TableLayout(
        table,
        listOf(
            ball(0, 1.50, 0.70), ball(2, 0.50, 0.90), ball(3, 0.90, 0.30), ball(4, 1.30, 1.05), ball(5, 1.75, 0.45),
            ball(8, 2.10, 0.30), ball(9, 0.25, 0.45), ball(10, 2.30, 1.05), ball(11, 1.00, 0.65),
        ),
    )

    /** Two 3s (the second has id 103) that both go into Foot Left; the planner picks the one with id 3. */
    val twins: TableLayout = TableLayout(
        table,
        listOf(ball(0, 1.20, 0.70), ball(3, 2.00, 0.30), ball(3, 2.15, 0.60, id = 103), ball(8, 0.60, 0.20)),
    )

    /** An open table with all fifteen balls spread over it: far more makable shots than any list shows. */
    val crowded: TableLayout = run {
        val random = Random(77)
        val placed = ArrayList<Ball>()
        for (number in 0..15) {
            while (true) {
                val p = Vec2(
                    random.nextDouble(radius + 0.01, table.lengthMeters - radius - 0.01),
                    random.nextDouble(radius + 0.01, table.widthMeters - radius - 0.01),
                )
                if (placed.none { it.position.distanceTo(p) < 2.0 * radius + 0.005 }) {
                    placed += Ball(number = number, position = p, radiusMeters = radius)
                    break
                }
            }
        }
        TableLayout(table, placed)
    }

    fun plan(layout: TableLayout, rules: GameRulesState = solids, horizon: Int = 2): RollingPlanState =
        RollingRunoutPlanner.start(layout, rules, profile, horizon = horizon)

    /** The shots of [plan] with the planner's figures worked out for what [demand] asks for, as the app has them after a wait. */
    fun worked(plan: RollingPlanState, demand: ChoiceDemand, cache: ShotChoiceCache = ShotChoiceCache()): ShotChoices {
        val quick = ShotChoiceCalculator.quick(plan)
        cache.adopt(plan)
        for (choice in cache.merge(plan, quick, planRunout = null).wantedFor(demand)) {
            val result = checkNotNull(ShotChoiceCalculator.evaluate(plan, choice.shot) { false })
            cache.putWorked(plan, choice.shot, result)
        }
        return cache.merge(plan, quick, planRunout = null)
    }

    /** The pockets, for a test that names one. */
    val headRight: PocketId = PocketId.HEAD_RIGHT
    val footLeft: PocketId = PocketId.FOOT_LEFT
}
