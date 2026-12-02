package com.runout.engine

import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.BallPaletteColor
import com.runout.engine.model.BallSetProfile
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.vision.ArgbImageFrame
import com.runout.engine.vision.BallIdentificationAndAssignment
import com.runout.engine.vision.DetectedBallCandidate
import com.runout.engine.vision.PerspectiveHomography
import com.runout.engine.vision.RawImageTableDetector
import com.runout.engine.vision.RawImageTableDetector.SyntheticBallShading
import com.runout.engine.vision.RawImageTableDetector.SyntheticCushionStyle
import com.runout.engine.vision.Vec3
import com.runout.engine.vision.VisionRectificationResult
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Balls that a broadcast photo on blue cloth makes hard to see or to name: blue balls on blue cloth, the black ball
 * mirroring the cloth, and red, orange, maroon and green balls under a warm, dim light. The renders are lit
 * ([SyntheticBallShading.LIT]): shaded balls with highlights and drop shadows on light cyan broadcast cloth, with a
 * set whose blue is close to the cloth and whose maroon reads brown, as on such broadcasts.
 */
class BallColourAndMissedBallTest {

    private val table = TableSpec.nineFootPool()

    /** End-on broadcast view, `[TL, TR, BR, BL]` in the image. */
    private val endOnRawQuad = listOf(
        Vec2(210.0, 40.0),
        Vec2(470.0, 40.0),
        Vec2(560.0, 330.0),
        Vec2(110.0, 330.0),
    )

    /** Light cyan broadcast cloth (hue about 197 degrees, saturation 0.7, value 0.92). */
    private val broadcastCloth = 0xFF43BCEB.toInt()

    /** Ball colours of a broadcast set: a blue 15 degrees from the cloth hue, a maroon that reads brown. */
    private val broadcastColours = mapOf(
        BallPaletteColor.BLUE to 0xFF1F69BE.toInt(),
        BallPaletteColor.MAROON to 0xFFB45F2D.toInt(),
        BallPaletteColor.ORANGE to 0xFFF58728.toInt(),
        BallPaletteColor.RED to 0xFFD72328.toInt(),
        BallPaletteColor.GREEN to 0xFF19784B.toInt(),
    )

    private fun ball(number: Int, x: Double, y: Double) = Ball(number, Vec2(x, y), table.ballRadiusMeters)

    private class Scene(val frame: ArgbImageFrame, val homography: PerspectiveHomography, val camera: Vec3)

    private fun render(layout: TableLayout, ballRadiusPx: Int = 9): Scene {
        val (oriented, camera) = RawImageTableDetector.orientQuadForHomography(endOnRawQuad, table)
        val frame = RawImageTableDetector.renderSyntheticTablePhotoArgb(
            layout = layout,
            quadCornersPx = oriented,
            cameraPoseMeters = camera,
            ballRadiusPx = ballRadiusPx,
            cushions = SyntheticCushionStyle.SHADED,
            clothArgb = broadcastCloth,
            ballColorsArgb = broadcastColours,
            ballShading = SyntheticBallShading.LIT,
        )
        return Scene(frame, PerspectiveHomography.fromTableQuad(oriented, table), camera)
    }

    private fun identify(frame: ArgbImageFrame): Pair<List<DetectedBallCandidate>, VisionRectificationResult> {
        val summary = RawImageTableDetector.analyzeArgbFrame(frame, table = table)
        val (oriented, camera) = RawImageTableDetector.orientQuadForHomography(
            summary.detectedQuadCornersPx,
            table,
            summary.endOnView,
        )
        val result = BallIdentificationAndAssignment.rectifyAndIdentifyBalls(
            candidates = summary.detectedCandidates,
            homography = PerspectiveHomography.fromTableQuad(oriented, table),
            table = table,
            ballSet = BallSetProfile.standardPool(),
            cameraPositionMeters = camera,
        )
        return summary.detectedCandidates to result
    }

    /**
     * Every ball of [layout] must come back with its own number within [toleranceMeters] of where it was put. The
     * tolerance is loose because a lit ball's drop shadow joins its blob and moves the centre a couple of pixels
     * down the image; position accuracy is checked by the flat renders of the other vision tests.
     */
    private fun assertEveryBallNamed(layout: TableLayout, result: VisionRectificationResult, toleranceMeters: Double) {
        val found = result.layout.balls.associateBy { it.number }
        for (truth in layout.balls) {
            val ball = assertNotNull(found[truth.number], "Ball ${truth.number} was not found; found ${found.keys.sorted()}")
            val error = ball.position.distanceTo(truth.position)
            assertTrue(error < toleranceMeters, "Ball ${truth.number} is ${error * 100} cm from where it was put")
        }
        assertEquals(layout.balls.size, result.layout.balls.size, "No extra ball may be found")
    }

    @Test
    fun blueSolidAndStripeOnBlueClothAreFoundAndNamed() {
        // The lit side of the blue balls passes the cloth test and their shaded side the drop-shadow test, so no blob
        // forms; the green 6 and 14 have the cloth-blue drop shadow below them, which must not make them blue.
        val layout = TableLayout(
            table,
            listOf(
                ball(0, 0.90, 0.45),
                ball(2, 1.30, 0.35),
                ball(10, 1.30, 0.85),
                ball(6, 1.80, 0.60),
                ball(1, 0.70, 0.90),
                ball(14, 2.00, 1.00),
            ),
        )
        val (candidates, result) = identify(render(layout).frame)
        assertEveryBallNamed(layout, result, toleranceMeters = 0.05)
        assertEquals(2, candidates.count { it.dominantColor == BallPaletteColor.BLUE }, "candidates $candidates")
        assertEquals(2, candidates.count { it.dominantColor == BallPaletteColor.GREEN }, "candidates $candidates")
    }

    @Test
    fun blackBallMirroringTheClothIsFoundFrozenToACushionNearACorner() {
        // The glossy black ball reflects the bright cloth, so its rim reads as dark cloth colour (taken for its own
        // drop shadow) and only its middle is black; frozen to the side cushion 0.40 m from the head corner pocket.
        val layout = TableLayout(
            table,
            listOf(
                ball(0, 1.20, 0.60),
                ball(8, 0.40, table.ballRadiusMeters + 0.0005),
                ball(3, 1.60, 0.40),
                ball(11, 1.90, 0.80),
            ),
        )
        val (candidates, result) = identify(render(layout).frame)
        assertEquals(1, candidates.count { it.dominantColor == BallPaletteColor.BLACK }, "candidates $candidates")
        val eight = assertNotNull(result.layout.balls.firstOrNull { it.number == 8 }, "The black ball must be found and named 8")
        val truth = layout.balls.first { it.number == 8 }.position
        // At the far end of this view one pixel is about 15 mm along the table.
        assertTrue(eight.position.distanceTo(truth) < 0.08, "The 8 is ${eight.position.distanceTo(truth)} m off")
        assertTrue(
            abs(eight.position.y - table.ballRadiusMeters) < 0.02,
            "The 8 must stay against its cushion: y = ${eight.position.y}",
        )
        assertEveryBallNamed(layout, result, toleranceMeters = 0.08)
    }

    @Test
    fun blackBallWithoutHighlightIsFoundBySecondSearchWhenNoBlackBallWasSeen() {
        // A black ball seen small with its number disc and highlight reading dark (as at the far end of a broadcast
        // view) shows nothing paler than the cloth, so only the search for a missing black ball finds it.
        val layout = TableLayout(
            table,
            listOf(
                ball(0, 1.20, 0.60),
                ball(8, 1.70, 0.30),
                ball(3, 1.60, 0.90),
                ball(11, 0.90, 0.30),
            ),
        )
        val radiusPx = 7
        val scene = render(layout, ballRadiusPx = radiusPx)
        val center = scene.homography.ballCenterMetersToImage(Vec2(1.70, 0.30), table.ballRadiusMeters, scene.camera)
        val dark = 0xFF081A22.toInt()
        for (y in (center.y - radiusPx).roundToInt()..(center.y + radiusPx).roundToInt()) {
            for (x in (center.x - radiusPx).roundToInt()..(center.x + radiusPx).roundToInt()) {
                if ((x - center.x) * (x - center.x) + (y - center.y) * (y - center.y) > radiusPx * radiusPx) continue
                val p = scene.frame.argbPixels[y * scene.frame.width + x]
                val lowest = minOf((p ushr 16) and 0xFF, (p ushr 8) and 0xFF, p and 0xFF)
                if (lowest > 120) scene.frame.argbPixels[y * scene.frame.width + x] = dark
            }
        }
        val (_, result) = identify(scene.frame)
        assertEveryBallNamed(layout, result, toleranceMeters = 0.05)
    }

    @Test
    fun withoutABlackBallNoShadowOrDarkPatchIsTakenForOne() {
        val layout = TableLayout(
            table,
            listOf(
                ball(0, 0.90, 0.45),
                ball(1, 1.30, 0.35),
                ball(9, 1.30, 0.85),
                ball(6, 1.80, 0.60),
                ball(3, 0.70, 0.90),
            ),
        )
        val (candidates, result) = identify(render(layout).frame)
        assertTrue(candidates.none { it.dominantColor == BallPaletteColor.BLACK }, "candidates $candidates")
        assertNull(result.layout.balls.firstOrNull { it.number == 8 })
        assertEveryBallNamed(layout, result, toleranceMeters = 0.05)
    }

    @Test
    fun redOrangeMaroonAndGreenKeepTheirNumbersUnderAWarmDimLight() {
        // A warm light (blue at two thirds of red) and one stop under: the orange balls are no brighter in absolute
        // value than the maroon ones of a bright photo, and the white caps of the stripes no longer reach value 0.75.
        val layout = TableLayout(
            table,
            listOf(
                ball(0, 0.70, 0.60),
                ball(3, 1.00, 0.30),
                ball(5, 1.00, 0.90),
                ball(7, 1.40, 0.30),
                ball(6, 1.40, 0.90),
                ball(11, 1.80, 0.30),
                ball(13, 1.80, 0.90),
                ball(15, 2.20, 0.40),
                ball(14, 2.20, 0.85),
            ),
        )
        val frame = render(layout).frame
        val gains = doubleArrayOf(0.82, 0.78, 0.67)
        for (i in frame.argbPixels.indices) {
            val p = frame.argbPixels[i]
            val r = (((p ushr 16) and 0xFF) * gains[0]).roundToInt()
            val g = (((p ushr 8) and 0xFF) * gains[1]).roundToInt()
            val b = ((p and 0xFF) * gains[2]).roundToInt()
            frame.argbPixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        val (_, result) = identify(frame)
        assertEveryBallNamed(layout, result, toleranceMeters = 0.05)
    }

    private fun candidate(id: Int, x: Double, y: Double, colour: BallPaletteColor, second: BallPaletteColor?, white: Double) =
        DetectedBallCandidate(id, Vec2(x, y), colour, second, white)

    @Test
    fun solidStripeSplitFollowsThePhotoOnlyWhenItsGapIsClear() {
        val c = BallPaletteColor.ORANGE
        // Solids at 0.05 to 0.16 and stripes at 0.22 to 0.45, as on small broadcast balls: split in the gap.
        val photo = listOf(0.05, 0.05, 0.06, 0.16, 0.22, 0.24, 0.30, 0.45).mapIndexed { i, wf ->
            candidate(i + 1, 0.0, 0.0, c, null, wf)
        }
        val split = assertNotNull(BallIdentificationAndAssignment.solidStripeSplit(photo))
        assertTrue(split in 0.06..0.22, "split $split")
        // A 9-ball layout: a single stripe, and a solid whose number disc reads 0.25.
        val nineBall = listOf(0.05, 0.06, 0.06, 0.11, 0.25, 0.56).mapIndexed { i, wf -> candidate(i + 1, 0.0, 0.0, c, null, wf) }
        assertNull(BallIdentificationAndAssignment.solidStripeSplit(nineBall))
        // White and black balls do not take part.
        val withCue = photo.take(3) + candidate(20, 0.0, 0.0, BallPaletteColor.WHITE, null, 0.9)
        assertNull(BallIdentificationAndAssignment.solidStripeSplit(withCue))
    }

    @Test
    fun stripeWithLittleWhiteTakesItsOwnNumberNotAnEmptySolidOfANearColour() {
        // The 3 is potted, which the identification does not know. The orange 13 reads white fraction 0.22 and red as
        // its second colour; under the fixed limits (solids up to 0.35) the empty red 3 cost it only the second-colour
        // step (0.35) while its own number cost the white-fraction step (0.72), so it took the 3.
        val quad = listOf(Vec2(100.0, 50.0), Vec2(540.0, 50.0), Vec2(540.0, 270.0), Vec2(100.0, 270.0))
        val homography = PerspectiveHomography.fromTableQuad(quad, table)
        val camera = Vec3(table.lengthMeters * 0.5, table.widthMeters * 0.5, 3.0)
        fun at(x: Double, y: Double) = homography.tableClothToImage(Vec2(x, y))
        val o = BallPaletteColor.ORANGE
        val candidates = listOf(
            DetectedBallCandidate(1, at(0.5, 0.3), BallPaletteColor.WHITE, null, 0.85),
            DetectedBallCandidate(2, at(0.8, 0.3), o, BallPaletteColor.RED, 0.05),
            DetectedBallCandidate(3, at(1.1, 0.3), BallPaletteColor.BROWN, o, 0.06),
            DetectedBallCandidate(4, at(1.4, 0.3), BallPaletteColor.YELLOW, o, 0.05),
            DetectedBallCandidate(5, at(1.7, 0.3), BallPaletteColor.PURPLE, BallPaletteColor.BLUE, 0.16),
            DetectedBallCandidate(6, at(0.8, 0.9), o, BallPaletteColor.RED, 0.22),
            DetectedBallCandidate(7, at(1.1, 0.9), BallPaletteColor.BROWN, o, 0.24),
            DetectedBallCandidate(8, at(1.4, 0.9), BallPaletteColor.PURPLE, BallPaletteColor.BLUE, 0.30),
            DetectedBallCandidate(9, at(1.7, 0.9), BallPaletteColor.RED, BallPaletteColor.PINK, 0.41),
        )
        val result = BallIdentificationAndAssignment.rectifyAndIdentifyBalls(
            candidates = candidates,
            homography = homography,
            table = table,
            ballSet = BallSetProfile.standardPool(),
            cameraPositionMeters = camera,
        )
        val numberOf = result.identifiedBalls.associate { it.candidateId to it.ball.number }
        assertEquals(mapOf(1 to 0, 2 to 5, 3 to 7, 4 to 1, 5 to 4, 6 to 13, 7 to 15, 8 to 12, 9 to 11), numberOf)
    }

    @Test
    fun brownWithPurpleAndOrangeButNoPinkIsTheStandardSet() {
        val standardUnderBrightLight = listOf(
            BallPaletteColor.WHITE,
            BallPaletteColor.ORANGE,
            BallPaletteColor.BROWN,
            BallPaletteColor.PURPLE,
            BallPaletteColor.BLUE,
            BallPaletteColor.GREEN,
        )
        assertEquals("Standard Pool", BallSetProfile.inferFromDetectedColors(standardUnderBrightLight).name)
        assertEquals(
            "TV Tournament",
            BallSetProfile.inferFromDetectedColors(listOf(BallPaletteColor.BROWN, BallPaletteColor.BLUE)).name,
        )
        assertEquals(
            "Broadcast Black Set",
            BallSetProfile.inferFromDetectedColors(listOf(BallPaletteColor.PINK, BallPaletteColor.PURPLE)).name,
        )
    }
}
