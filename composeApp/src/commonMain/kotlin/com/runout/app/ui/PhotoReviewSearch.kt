package com.runout.app.ui

import androidx.compose.runtime.staticCompositionLocalOf
import com.runout.engine.math.Vec2
import com.runout.engine.model.TableSpec
import com.runout.engine.vision.ArgbImageFrame
import com.runout.engine.vision.DetectedBallCandidate
import com.runout.engine.vision.DetectedClothSurface
import com.runout.engine.vision.LocalTapRescanResult
import com.runout.engine.vision.RawFrameDetectionSummary
import com.runout.engine.vision.RawImageTableDetector
import com.runout.engine.vision.TableQuadDetection

/**
 * The two searches of the photo review that read pixels: looking for the balls again after the box moved, and looking
 * for a ball around a tap. Both are slow enough to run on a worker thread; the review calls them there. A screen gets the
 * real ones unless a test provides others through [LocalPhotoReviewSearch].
 */
internal interface PhotoReviewSearch {
    /** The balls in the photo's [frame] inside the box [quadCornersPx]. */
    fun detect(
        frame: ArgbImageFrame,
        quadCornersPx: List<Vec2>,
        table: TableSpec,
        previousQuads: TableQuadDetection?,
    ): RawFrameDetectionSummary

    /** A ball around [tapCenterPx], or the colour under it when there is no distinct ball. */
    fun rescan(
        frame: ArgbImageFrame,
        tapCenterPx: Vec2,
        quadCornersPx: List<Vec2>,
        existingCandidates: List<DetectedBallCandidate>,
        clothOverride: DetectedClothSurface?,
        endOnView: Boolean?,
    ): LocalTapRescanResult
}

/** The searches of the pixel detector. */
internal object PixelPhotoReviewSearch : PhotoReviewSearch {
    override fun detect(
        frame: ArgbImageFrame,
        quadCornersPx: List<Vec2>,
        table: TableSpec,
        previousQuads: TableQuadDetection?,
    ): RawFrameDetectionSummary = RawImageTableDetector.analyzeArgbFrame(
        frame = frame,
        quadOverridePx = quadCornersPx,
        table = table,
        previousQuads = previousQuads,
    )

    override fun rescan(
        frame: ArgbImageFrame,
        tapCenterPx: Vec2,
        quadCornersPx: List<Vec2>,
        existingCandidates: List<DetectedBallCandidate>,
        clothOverride: DetectedClothSurface?,
        endOnView: Boolean?,
    ): LocalTapRescanResult = RawImageTableDetector.rescanLocalRegion(
        frame = frame,
        tapCenterPx = tapCenterPx,
        quadCornersPx = quadCornersPx,
        existingCandidates = existingCandidates,
        clothOverride = clothOverride,
        endOnView = endOnView,
    )
}

/** The searches the photo review uses. */
internal val LocalPhotoReviewSearch = staticCompositionLocalOf<PhotoReviewSearch> { PixelPhotoReviewSearch }
