# ADR 0014: Pocket mouth, jaw facings as walls and a fall edge on the playing surface

- **Status:** Accepted *(supersedes in part [ADR-0006](0006-pocket-geometry-and-typed-table-identity.md), which described a capture line and a speed-dependent jaw tolerance, and the pocket-entry inputs of [ADR-0008](0008-aim-error-make-probability-and-blocker-shadows.md); the typed table identity of ADR-0006 and the make-probability method of ADR-0008 stand)*
- **Date:** 2026-12-01

## Context

[ADR-0006](0006-pocket-geometry-and-typed-table-identity.md) gave each pocket two jaw tips and a facing angle, but the simulation never used the rest of the pocket. A ball was captured when its centre crossed a *capture line*: the line between the tips for a corner pocket, and a line one ball radius in front of the mouth for a side pocket, so it dropped 44.5 mm early at a Tournament corner. Whether it dropped or came off the jaw was decided by a *jaw tolerance*, a clearance from each tip that rose with the arrival speed (corners 0.60 to 1.05 of a ball radius, sides 0.85 to 1.10, between 1 and 4 m/s). A ball that failed it rebounded at once from the capture line. Every ball centre was clamped to the cushion-nose rectangle, so nothing could rest in a mouth, and the shelf depth only positioned the hole.

That was a stand-in, and it had three costs. The speed dependence was a fitted ramp with no source, where on a real table it comes from the facings and the shelf: a soft ball carries its roll over the edge after a facing, a firm one comes back out, and a ball that arrives too slowly stops on the shelf. A ball could not hang in the jaws, which real play produces and the planner then could not aim at. And the hole radii (58 and 62 mm) were smaller than the only published model values, 69.9 and 76.2 mm (Alciatore's technical proofs 3.6 and 3.5).

The numbers needed for a real pocket are mostly published: the WPA equipment specifications give mouth, facing angle and shelf ranges, and Alciatore's pocket proofs give the facing length, the throat and the fall-edge arc ([physics note](../research/physics.md#pockets-mouth-shelf-and-fall-edge)).

## Options Considered

- **Option A — Keep the capture line and the jaw-tolerance ramp:** No cost, and it was already fitted to make-rate anchors. But it cannot rest a ball on a shelf, cannot rattle a ball between the facings, and its speed dependence is invented rather than derived. Rejected.
- **Option B — Real facings and a fall edge, but a speed test at the edge (a fast ball skims over the lip):** Easy to add to the old structure. Rejected on the physics: once a ball's centre is over the edge there is no slate under its centre of mass, and gravity's torque about the edge only turns it farther out, so speed decides how a ball goes over (pivoting or flying), not whether. The published pocket proofs likewise end every pocketed path at the rim.
- **Option C — The playing surface includes each mouth up to a fall edge, facings and tips are walls with the cushion model, and a ball drops when its centre passes the edge at any speed (Selected):** One rule for the simulation, the entry window, the make probability and the drawing. The speed dependence follows from the geometry.

## Decision

### 1. Geometry (`PocketSpec`, `PocketPreset`, `PocketGeometry`)

- A pocket is its two jaw tips, the mouth between them, a facing at each tip, a shelf and a fall edge. A facing runs from its tip at the facing angle to where it meets the fall edge, at most *c / sin α* long with *c* the cloth-covered cushion width (2 in). The fall edge is an arc of radius `holeRadiusMeters` around `holeCenter`, whose nearest point lies on the pocket's axis `shelfDepthMeters` behind the mouth.
- Presets use the WPA specification figures where it gives one: corner mouth 4.5 in and side 5 in, facings 142° and 104°, shelves within 1 to 2.25 in (corner) and 0 to 0.375 in (side). Tournament's corner shelf is a value inside the range. Pro-cut is the WPA minimum mouth with the deepest shelves and facings 1° steeper. Fall-edge radii are 69.9 mm (corner) and 76.2 mm (side) from Alciatore's proofs. Snooker, for which no source gives a mouth, sizes it from the ball: corners 1.65 ball widths, middles 2, with radii scaled by the ball. Every figure that is an estimate is marked as one in the table of the physics note.
- Facings take the cushion's friction and, as `FACING_RESTITUTION_RATIO`, its restitution times 1.0: no source measures facings, so it starts equal and is its own constant.

### 2. Playing surface (`PlayingSurface`)

- A ball's centre lives on the cushion-nose rectangle inset by the ball radius plus, at each pocket, the mouth up to the fall edge. `contains`, `constrain`, `nearestOnSurface` and `isPathClear` are its queries; `TableSpec.playingSurface` holds one per table. The nose rectangle remains the frame in which table coordinates, lines and the heat-zone grid are measured.
- A ball can therefore rest on a shelf. Placing a ball by hand, reading one from a photo and the planner's rest estimates all use `nearestOnSurface`, which moves a centre off a cushion or a facing and pulls one over a hole back to its edge.

### 3. Simulation (`TableCollisionSimulator`)

- On the shelf a ball meets each facing (a cushion line along it) and each jaw tip (a point) as an exact event of its closed-form motion, with `CushionContact` and the facing's cloth. The cushion noses beside a pocket stay cushions; a cushion line is a contact only where a mouth does not cut the nose away.
- A ball drops when its centre passes the fall edge, `PocketGeometry.isPastFallEdge`, at any speed. If the edge and a facing are reached together the edge wins. A ball that is slow enough stops on the shelf, still on the table.

### 4. Entry window and make probability (`PocketEntry`, `ExecutionErrorModel`)

- `PocketEntry.window` gives the set of directions that pot a ball for an arrival speed, as arcs. Each line between the two tips is decided by the simulation's own contact rule (`traceIntoPocket` follows a line that meets a jaw), so a line that goes in off a facing counts and one on which the ball dies on the shelf does not. Windows are worked out at six arrival speeds from 0.1 to 3.2 m/s and shared between the two nearest in the logarithm of the speed.
- The make probability stays the normal mass of the cue-line error inside the window ([ADR-0008](0008-aim-error-make-probability-and-blocker-shadows.md)), now through the window of the speed the ball arrives at, with the object ball's path measured to the fall edge. The aim point is the middle of the lines that clear both tips by a ball radius, or of the soft window for a ball close to a rail, or the fall edge along the middle of the window for a ball already on the shelf.
- The pruning bounds use the mouth span, which contains every window, or the windows themselves.

### 5. Planning on the surface

- Ghost balls, the cue ball's rests, heat-zone cells and the snooker planner's checks use `PlayingSurface.contains` rather than the nose rectangle, so a ghost ball or a rest in a mouth is legal. `isPathClear` rejects a cue line to a ghost ball that would pass through a facing, a tip or a nearby cushion nose.

## Consequences

- **Positive:** A slow ball stops on the shelf, a ball rattles between the facings, a soft ball goes in off a facing where a firm one comes out, and a ball hanging in the jaws is planned like any other, all from one rule shared by the simulation, the windows, the make probability and the drawing. The speed dependence of a pocket comes from its geometry instead of a fitted ramp. Presets rest on the WPA figures and Alciatore's proofs.
- **Make figures moved.** The windows of real pockets are narrower than the ramp's for the same ball and pace, so the skill levels' aim errors were re-fitted (about 15 % smaller) to keep the drill anchors that `MakeProbabilityTest` checks.
- **Planning is slower.** A window is a sweep of at least a dozen lines, each followed through the jaws with the contact model, at up to six speeds, and more pots are now possible to evaluate. `PocketEntry.Cache` keeps windows by ball position, pocket, ball radius and speed, and `SharedEntryWindows` keeps them per table across searches, within a size limit, so a plan made again after an edit reuses them. That won back 8–18 % on such a plan and up to 10 % on a first one; working out windows was only about a seventh of planning time, and most of the rest is the table simulation, so planning is still 1.2–2.0 times its time before these pockets ([strategy note](../research/strategy-engine.md#back-of-envelope-cost)).
- **Estimates.** Facing restitution, every shelf and facing angle but Tournament's, and every snooker figure are estimates with no measurement behind them. The windows assume a ball that arrives rolling with no side spin.
- **Known limits.** A ball whose centre has passed the fall edge is out of play, even if it would still touch a facing, so no bounce back out of a pocket is simulated. The back draft and the liner geometry are not modelled, and snooker jaws are straight where real ones are curved. A line that meets a cushion before the jaws is not part of a window, though the simulation can still drop a ball that comes off a cushion right beside a jaw.

## Code References

- `engine/src/commonMain/kotlin/com/runout/engine/model/TableSpec.kt` (`PocketSpec`, `PocketPreset`, `TableSpec.playingSurface`)
- `engine/src/commonMain/kotlin/com/runout/engine/physics/PlayingSurface.kt` (`PlayingSurface`, `contains`, `constrain`, `nearestOnSurface`, `isPathClear`)
- `engine/src/commonMain/kotlin/com/runout/engine/physics/PocketGeometry.kt` (`facing`, `isPastFallEdge`, `entryWindow`, `aimPoint`, `FACING_RESTITUTION_RATIO`)
- `engine/src/commonMain/kotlin/com/runout/engine/physics/PocketEntry.kt` (`window`, `mouthSpan`, `canPot`, `Cache`)
- `engine/src/commonMain/kotlin/com/runout/engine/physics/TableCollisionSimulator.kt` (facing, tip and fall-edge events, `traceIntoPocket`)
- `engine/src/commonMain/kotlin/com/runout/engine/planner/ExecutionErrorModel.kt` (`directionalMakeProbability`, `makeProbability`, `makeProbabilityUpperBound`)
- `engine/src/commonTest/kotlin/com/runout/engine/` (`PlayingSurfaceTest`, `PocketGeometryTest`, `PocketEntryTest`, `PocketMouthTest`, `PocketMouthPlanningTest`, `MakeProbabilityTest`)
