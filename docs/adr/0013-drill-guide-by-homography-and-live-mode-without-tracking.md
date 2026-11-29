# ADR 0013: Drill guide by homography over photos, and a live camera mode without tracking

- **Status:** Accepted
- **Date:** 2026-11-29

## Context

Players want to set up a drill or a missed shot on their real table: ruler-like lines, the ghost ball and the aim line drawn over the table. The engine already maps table metres to image pixels (`PerspectiveHomography`, including ball-centre height). A live overlay that follows the table as the phone moves would need tracking, and plain cloth gives AR tracking too little texture to lock onto.

## Options Considered

- **Option A — Live AR overlay with tracking:** Drifts and fails on plain cloth; out of scope.
- **Option B — Photo only:** Simple and private, but the player has to take and load a photo first.
- **Option C — Overlay over a photo by homography, plus a live camera mode on Android pinned to the screen and set by hand (Selected).**

## Decision

- **Photo mode.** The corners of the playing surface come from the table detector, by tapping the four corners, or by dragging; "Flip ends" turns the box half a turn. `TableOverlayProjector` projects layers (balls, aim line with ghost ball and object-ball path, diamond lines with head string and foot spot, a ruler tick every 10 cm) into pixels through the homography of the corners: features on the cloth at z = 0, ball spots, ghost ball, aim line and ruler at ball-centre height. The guide moves with the corners the player moves and keeps the camera fitted at detection while they are as detected. The photo is held in memory and dropped on leaving the route.
- **Live mode (Android).** `LiveCameraPreview` is an expect/actual (CameraX preview use case only; iOS reports it unavailable). The guide is drawn in view coordinates and is **not tracked**: corners are set by tap or drag, Find table reads one frame (brought down to 960 px on its long side, in memory) through the same detector, Lock stops drags, and Freeze turns the view into a still and carries on as a photo. A hint says the guide does not follow the phone. The `CAMERA` permission is asked for just in time after a rationale; denial leaves photo mode intact; no frame is stored, copied or sent.
- **Dependencies.** CameraX 1.5.3 (Apache-2.0), added to the notices; the privacy policy and store declarations describe the permission.

## Consequences

- **Positive:** drill and missed-shot layouts can be replicated on a real table with no new geometry code beyond the projector; no photo or frame leaves memory.
- **Known limits:** the overlay drifts if the phone moves in live mode; accuracy is bounded by the corner placement and the camera pose (on low, end-on photos one pixel near the far rail spans 7–14 mm); live Find table and alignment on a real table, rotation, a real table photo and iOS have not been checked.

## Code References

- `engine/src/commonMain/kotlin/com/runout/engine/vision/TableOverlayProjector.kt`, `PerspectiveHomography.kt`
- `composeApp/src/commonMain/kotlin/com/runout/app/ui/DrillGuideScreen.kt`
- `composeApp/src/commonMain/kotlin/com/runout/app/camera/LiveCameraPreview.kt`, `composeApp/src/androidMain/kotlin/com/runout/app/camera/LiveCameraPreview.android.kt`, `composeApp/src/iosMain/kotlin/com/runout/app/camera/LiveCameraPreview.ios.kt`
