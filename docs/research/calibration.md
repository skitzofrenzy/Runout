# Calibration

Two kinds of calibration: the **player** (how hard and how accurately they hit) and the **table** (how the cloth, cushions and slope behave). Both are stored as profiles, so one player can use several tables.

## Player profile

### Questionnaire (quick start)

- Experience level and how often they play.
- Their cue, and whether it has a low-deflection shaft (this affects squirt).
- Self-rated spin ability. Speed control is not asked: the speed scale is the same for every player (below).

The answers give starting values for the execution-error model (the aim error at the reference stroke speed), the highest speed the planners suggest, and how much draw is usable.

### Speed scale

Runout gives every screen one speed scale, 0 to 10 in quarter-unit steps, the same for every player and defined by how far a ball rolls rather than by a drill.

- Unit 5 is **lag speed**: the speed at which a rolling ball stops after two lengths of a 9 ft table (5.08 m) on the reference cloth (μr = 0.010), about 1.00 m/s. Unit 10 is 4.20 m/s, a firm break-range stroke.
- The scale is geometric: each unit multiplies the speed by about 1.333 and the rolling distance by about 1.777. Unit 4, for example, is 0.75 m/s and a roll of 2.86 m on the reference cloth.
- Skill level does not move the scale. It sets the highest unit the planners suggest (8 for a beginner, 9.5 for an intermediate and 10 for an advanced player); a stroke the player chooses above it is evaluated, not refused.
- Advice is given in this scale, with the word and the rolling distance on the table in use (Simple shows a word and table lengths, Pro the unit, the distance and m/s).
- The profile screen's drill (from behind the head string, hit speed 3, 5 and 8 and note where the cue ball stops) is practice only: it helps the player learn the scale and does not change the mapping.
- A setup stored before the scale was redefined (version 1, a per-player linear scale) is converted once, through the speed in m/s it stood for, and stored as version 2.

### Spin ability

- **Draw drill:** a straight-in shot from a fixed distance with as much draw as possible. How far the cue ball comes back gives the player's largest effective tip offset at that speed.
- **Side spin:** banks with running english from a marked spot, compared with the rebound without spin.

### Accuracy

- **Straight-in drill:** 20 shots at each of 2–3 distances. The success rate gives the aim error σφ.
- **Stop-shot drill:** where the cue ball stops relative to the contact point shows how consistent speed and tip offset are.
- Profiles keep updating from practice-mode results.
- **Accuracy depends on stroke speed.** The calibrated aim error is the spread at the reference speed of 2.0 m/s. The speed–accuracy slope (default 0.5) is estimated, not measured, until the player's own shots fit it ([Accuracy from play](#accuracy-from-play)).

## Table calibration from video

### Recording setup

- The phone above the table, on a tripod with a boom arm or on a ceiling mount, with the whole playing surface in frame.
- At least 1080p at 60 fps; 120–240 fps slow motion is better for collisions.
- At 1080p over a 9 ft table, one pixel covers about 1.4 mm and a ball is about 40 pixels wide, which is enough to track.
- LED and fluorescent lights flicker at twice the mains frequency (100 Hz or 120 Hz). At high frame rates this shows up as frames getting brighter and darker, so normalise frame brightness before tracking.
- Handheld video at an angle is only good for rough estimates.

### Tracking

- Find the table corners once, as for photos, then detect the balls in every frame.
- Link detections into tracks with a Kalman filter, which smooths positions and estimates velocity.
- Detect events: cushion contacts, ball–ball collisions, and the slide-to-roll transition (where the deceleration rate changes).

### Drills and what each one measures

| Drill | Measures |
|---|---|
| Lag: roll the cue ball up and down the table and let it stop | Rolling resistance μr (cloth speed), from the steady deceleration |
| Firm centre-ball stun shot | Sliding friction μs, from how long the ball slides before it rolls |
| Straight into the end cushion at several speeds | Cushion restitution, and how it changes with speed |
| Banks at several angles, with and without side spin | Cushion friction, and how spin changes the rebound angle |
| Half-ball cuts at slow and medium speed | Ball–ball throw (μb) |
| Slow rolls along the length and across the width | Roll-off from an uneven table |

Sliding friction μs is a cloth parameter of its own, from a preset or the stun drill. The surface control's roll and rail steps change only μr and the cushion restitution e_c; μs, and with it the spinning friction and the cushion's bed friction, stay as fitted.

Each drill needs 5–10 repeats. The engine then fits the parameters by minimising the difference between simulated and tracked paths (the implemented fitter inverts one physical relation per drill, below; a joint nonlinear fit is not implemented), starting from the defaults in [physics](physics.md#starting-parameters).

## Table level

### Tilt-sensor check (quick)

- Lay the phone on the cloth on a straightedge or a thin, flat book; otherwise the camera bump tilts it.
- Take a reading, rotate the phone 180° in place, and take another. The table's slope is half the difference between the two readings: the sensor's own bias and the camera bump cancel out.
- Repeat at a 3 × 3 grid of points and show a slope map.
- Phone sensors resolve roughly 0.1° (about 1.7 mm over a metre). That catches a clearly unlevel table, but not the very small slopes that still make a slow ball drift.

### Slow-roll test (fine)

- With the overhead video setup, roll a ball slowly along several lines and track how far it drifts sideways.
- Slopes too small for the tilt sensor show up clearly as drift on slow rolls.

### Using the result

The slope map is saved in the table profile, and the physics engine adds the slope to the equations of motion. This is an advanced option and off by default. See [physics](physics.md#uneven-tables).

## Profiles

| Profile | Holds |
|---|---|
| Player | Skill level, aim error and speed–accuracy slope, highest suggested speed, spin ability, cue |
| Table | Dimensions, pocket geometry, cloth and cushion parameters, hard-shot limit, slope map, date calibrated, what the player said about how it plays |
| Ball set | Colour-to-number mapping, ball size |

## Player profile from recorded shots

The questionnaire and the drills give a profile before the player has played a shot. Played shots can refine it. With **Record what I played** switched on (Defaults, Next button; it is off by default), each shot the player reports after playing a plan is stored on the device, and the `com.runout.engine.profile` package turns the records into statistics, a speed tendency, an estimate of the personal aim error and a training plan ([ADR-0011](../adr/0011-on-device-shot-records-and-player-model.md)). Nothing leaves the device, and the numbers are computed in memory from the 300 most recent records.

### Shot records

A record holds positions and numbers only: the balls before the shot, the planned target and pocket, speed, tip, cut angle and distances, the planned chance to make it, the planned chance to make it and then the next shot, the planned cue-ball rest; what happened (made, missed or skipped, an optional reason for a miss from a short list, where the cue ball stopped and the balls after the shot); how the table after the shot was entered (dragged, from a photo, or the outcome only); the saved table it was played on; and the aim error and slope the plan used at the time. No photo, name, location or free text is stored. The layout is kept so that the inferences can be run again when the physics or the player model improves.

### Shot types and statistics

A shot is sorted into a type by its planned geometry and stroke:

| Band | Edges |
|---|---|
| Cut (angle at contact) | straight below 7.5°, slight below 22.5°, half-ball below 40°, thin below 60°, very thin from 60° |
| Distance (cue ball to object ball plus object ball to pocket) | short below 1.0 m, medium below 2.0 m, long from 2.0 m |
| Speed (shared scale) | soft up to unit 3, medium up to 6, firm up to 8, power above |
| Spin (tip height as a share of the ball radius) | follow from +0.15, draw from −0.15, stun between; side spin when the side offset is 0.15 or more |
| Pocket | corner or side |
| Along the rail | the object ball's centre within 1.5 ball radii of a cushion nose line |

Statistics group first on (cut, distance), 15 groups, then break down by speed band, spin, side spin, pocket and along the rail. Only shots the player marked made or missed count. For each row the report holds the shots tried *n*, the shots made *k*, the number expected *e* (the sum of the planned make chances, which treats the shots as independent trials), the ratio *k / e* and the Wilson 90 % interval of *k / n* (Wilson 1927; it stays inside 0..1 and is not degenerate at *k* = 0 or *k* = *n*, which matters for small counts). A row is **weak** when *n* ≥ 8 and the top of the interval is below *e / n*, or *n* ≥ 15 and *k / e* < 0.8; **strong** when *n* ≥ 8 and the bottom of the interval is above *e / n*, or *n* ≥ 15 and *k / e* > 1.2. A weak row says the player is weaker than the model for that kind of shot; it does not say the model is wrong. The speed band the player is most accurate up to is the top of the highest band made at least 85 % of what was expected over at least 8 shots.

**Position held.** For a made shot whose table after the shot and cue-ball rest are known, the next ball's best make probability is computed from where the cue ball really stopped and from where the plan had put it. The shot held position when the first is at least 80 % of the second. The expected rate shown beside it is the mean, over those shots, of the planner's expected share of the next shot's chance that survives the cue ball's scatter (the planned position chance over the next ball's best make probability from the planned rest, at most 1). That is a reference, not an exact probability, since "keeps 80 %" is a different event; the advice built on it allows a 20 % margin and needs 15 shots.

### Accuracy from play

The personal aim error (σ, β) of the [speed–accuracy law](strategy-engine.md#speed-and-accuracy) is fitted to made and missed shots by maximum a posteriori on a grid: 31 log-spaced values of σ from 0.0006 to 0.012 rad and β in {0, 0.25, 0.5, 0.75, 1, 1.25}, with the priors ln σ ~ N(ln σ_questionnaire, 0.5²) and β ~ N(0.5, 0.25²). Each shot's chance is the planner's make probability for its recorded layout and stroke under the candidate values, clamped to [0.001, 0.999] so that no single shot can rule a value out. The cue-line angles that pot a ball do not depend on the player's error, so they are worked out once per shot and each candidate costs a few normal-distribution evaluations: a fit of 300 records takes about 30 ms on a laptop. The interval for σ is the profile-likelihood 90 % interval, the values whose profile (the best β for each) has a deviance of at most 2.706 below the maximum (Wilks 1938; Venzon and Moolgavkar 1988), ends found by interpolating in ln σ; an end that is the end of the grid is reported as such.

It needs 20 made or missed shots, and it assumes that the planned speed and tip were played (every other cause of a miss counts into the fitted spread), that shots were not left out because they missed (a player who skips the question after a miss would bias the fit toward steadiness), and that shots are independent. On synthetic data (σ = 0.003 rad, β = 0.5, 300 shots) the interval contained the true σ in 17 of 20 seeded runs, and β is only weakly identified (the fitted slope in those runs was 0.25, 0.5 or 0.75).

**Where it is used.** The fit is worked out when the Pro view of My Stats & Training asks for it, and always while "Use my stats in plans" is on. The Pro view shows the aim error in degrees with its interval ("Needs 20 shots" below that). With "Use my stats in plans" on, the planners use a profile whose aim error and slope are the fitted ones once 20 shots exist ([strategy engine](strategy-engine.md#training-advice-from-played-shots-trainingadvisorkt), [ADR-0011](../adr/0011-on-device-shot-records-and-player-model.md)); the questionnaire profile is kept and the speed scale and ceiling are unchanged.

### Speed tendency

Whether the player's strokes run faster or slower than planned is read from the cue ball's rest on made shots. For a made shot with a recorded rest, the planned stroke (the aim the planner computes from the layout before the shot, the planned tip) is simulated at *s* times its planned speed, *s* from 0.6 to 1.6, with the same simulation the planner uses: an 11-point scan, then a golden-section search for the *s* that leaves the cue ball where it stopped. The ratio is accepted only when the planned stroke pots the target in the planned pocket without a scratch at that speed, the best fit is within 0.15 m (a larger residual means the cue ball took another path), and the rest moves by at least 0.30 m over the scan (a centre-ball shot that leaves the cue ball close to the contact says little about speed). The **speed tendency** is the median of the last 30 accepted ratios, taken on ln *s*, per table and overall, with the notch interval median ± 1.58 · IQR / √*n* (McGill, Tukey and Larsen 1978). Advice needs 8 accepted shots and a median at least 8 % away from 1, and says "faster" or "slower" than planned (a speed ratio), not "further": "On this table your cue ball runs about 15 % faster than planned. Play a touch softer: about speed 4.5 where the plan says 5."

**Attribution.** On one table the player and the table are confounded: a fast cloth looks like a hard hitter, so the wording is per table. With two or more tables that each have at least 5 accepted shots, the model ln *s* = b_player + b_table + noise is solved by penalised least squares on the tables' medians, with the priors b_player ~ N(0, 0.15²), b_table ~ N(ln 1.15, 0.10²) when the player says the table rolls fast, N(ln 0.87, 0.10²) when slow and N(0, 0.10²) otherwise, and b_table ~ N(0, 0.03²) for a table with a calibrated profile, whose cloth is measured. With one table that is not calibrated, only its combined value is known, whatever the player said about it; with one calibrated table the player's share is reported. The priors are estimates: they decide how a table's total is split, and the split is only as good as what the player said.

### Training plan

The advisor turns weak rows, a notable speed tendency and a weak position rate into at most three drills from the catalogue, and names the last missed shot's type. Its rules are in the [strategy engine](strategy-engine.md#training-advice-from-played-shots-trainingadvisorkt).

### Table feedback as a prior

What the player says about how a table plays (speed, pockets, rails and hard shots, from the table feedback sheet) is a prior on that table's numbers, not a measurement, and measured values win over it. All factors are estimates, named constants in `TableFeedbackEffects`:

| Feedback | Effect |
|---|---|
| Speed: fast / slow | rolling resistance μr × 0.80 / × 1.25 (clamped to 0.004–0.025) |
| Rails: lively / dead | cushion restitution e_c + 0.05 / − 0.07 (clamped to 0.50–0.92) |
| Pockets: tight / generous | one pocket cut tighter or looser, the cuts ordered by their corner mouth (pro-cut, tournament, bar box); no change past either end or on a snooker table |
| Hard shots: sometimes jump | the table's hard-shot limit is the speed the player picks (unit 3 to 10, starting at 8) ([physics](physics.md#cushion)); "stay on" removes the limit |

Every effect is computed from the table as it was before any feedback, so a later feedback replaces the effect of the earlier one instead of adding to it. A table counts as measured when its profile has a level map from the calibration drills; it then keeps its measured speed and rails and takes only the pocket cut and the hard-shot limit. The speed answer also feeds the speed-tendency attribution above, as the prior for that table. The feedback and a short note are stored on the device, linked to the saved table; a table that was never saved is saved under a name the player types when the feedback is saved.

## Implemented in `:engine` and `:composeApp`

See [ADR-0003](../adr/0003-video-calibration-and-table-level-fitting.md) for the Milestone 4 architecture decisions implemented in `engine/src/commonMain/kotlin/com/runout/engine/calibration/` and `composeApp/src/commonMain/kotlin/com/runout/app/calibration/`:

### 1. Flicker Normalization & 2D Kalman Ball Tracker (`VideoBallTracker.kt`)

- **100/120 Hz luma normalization (`normalizeFrameBrightness`):**
  - Interior frames pass through the symmetric 5-tap FIR filter $\frac{1}{12}[1, 3, 4, 3, 1]$, which equals the convolution of $\frac{1}{4}[1, 2, 1]$ and $\frac{1}{3}[1, 1, 1]$ and therefore places exact spectral zeros at both 2-frame ($\omega = \pi$) and 3-frame ($\omega = 2\pi/3$) mains-flicker beats while preserving linear brightness trends.
  - Boundary frames (`0, 1` and `n-2, n-1`) project a detrended 6-frame window onto the orthogonal harmonic basis $\{1, (-1)^j, \cos(2\pi j/3), \sin(2\pi j/3)\}$ to subtract 2- and 3-frame oscillations before rescaling the sequence to `targetMeanLuma` (`128.0`).
- **2D kinematic Kalman state model (`trackBallTrajectory`):**
  - Runs independent constant-velocity filters on $x$ and $y$ with state vector $\mathbf{x}_k = [p_k, v_k]^\top$, $2 \times 2$ covariance $\mathbf{P}_k = \begin{bmatrix} p_{00} & p_{01} \\ p_{10} & p_{11} \end{bmatrix}$, transition matrix $\mathbf{F}(\Delta t) = \begin{bmatrix} 1 & \Delta t \\ 0 & 1 \end{bmatrix}$, and continuous white-noise acceleration process covariance:
    $$\mathbf{Q}(\Delta t) = q \begin{bmatrix} \Delta t^4 / 4 & \Delta t^3 / 2 \\ \Delta t^3 / 2 & \Delta t^2 \end{bmatrix}, \quad q = \sigma_a^2 \; (\text{default } \sigma_a = 0.85\,\text{m/s}^2), \quad r = \sigma_{\text{pos}}^2 \; (\text{default } \sigma_{\text{pos}} = 0.0018\,\text{m})$$
  - **Cushion maneuver gating & RTS smoothing:** When innovation exceeds $\nu^2 > 30\,(\mathbf{P}_{00,\text{pred}} + r)$, the filter marks a discontinuity and resets segment velocity so a backward Rauch–Tung–Striebel (RTS) pass smooths positions and velocities within each free-rolling segment without smearing across cushion impacts.
- **Event detection (`TrackedTrajectoryEvent`):**
  - `SLIDE_TO_ROLL_TRANSITION`: detects high sliding deceleration ($> 0.80\,\text{m/s}^2$) dropping to gentle rolling deceleration ($< 0.45\,\text{m/s}^2$) along the same heading ($\hat{\mathbf{v}}_{\text{pre}} \cdot \hat{\mathbf{v}}_{\text{post}} > 0.85$) away from bounces.
  - `CUSHION_BOUNCE`: detects sharp heading changes ($|\Delta\theta| > 0.35\,\text{rad}$) or normal velocity sign reversals within $2.5 R$ of any cushion rail, clustered with a $0.12\,\text{s}$ cooldown.
  - `BALL_STOP`: marks the first point after motion ($v > 0.08\,\text{m/s}$) where speed drops to $\le 0.025\,\text{m/s}$ (ignoring transient cushion reversals).

### 2. Bounded Drill Estimators & Held-Out Validation (`TableCalibrationFitter.kt`)

Every drill estimator applies a median absolute deviation (MAD) inlier fence $\max(3.5 \times 1.4826\,\text{MAD},\,\max(s_{\text{rel}}|\text{median}|, \epsilon_{\text{abs}}))$ before solving bounded physical parameters (with $g = 9.81\,\text{m/s}^2$ from `MotionPhysics.GRAVITY_M_S2`):

- **Lag drill ($\mu_r$, `fitRollingResistanceMuR`):** From $d = v_0^2 / (2\mu_r g)$, computes outlier-trimmed least-squares:
  $$\hat{\mu}_r = \operatorname{clamp}\!\left(\frac{\sum_i v_{0,i}^2\,d_i}{2\,g \sum_i d_i^2},\; 0.004,\; 0.025\right) \quad (\text{default } 0.010)$$
- **Stun drill ($\mu_s$, `fitSlidingFrictionMuS`):** Averages the per-trial time and distance estimators $\mu_{s,t} = \frac{2 v_0}{7 g t_{\text{slide}}}$ and $\mu_{s,d} = \frac{12 v_0^2}{49 g d_{\text{slide}}}$, trims outliers, and clamps to $[0.10, 0.35]$ (default $0.20$).
- **Head-on cushion drill ($e_c$, `fitCushionRestitutionEc`):** A ball rolled straight into a cushion, with its speed measured just before and just after the contact. The outlier-trimmed ratio $\rho = \sum_i v_{\text{in},i} v_{\text{out},i} / \sum_i v_{\text{in},i}^2$ is inverted through the cushion model of [physics](physics.md#cushion) (`predictHeadOnReboundRatio`, which does not depend on speed and rises with $e_c$) at the current cushion friction, nose height and sliding friction (the bed's friction acts during the impact), by bisection, and clamped to $[0.50, 0.92]$ (default $0.75$). The head-on ratio sits a little below $e_c$, because the contact normal tilts down into the bed and friction at the cushion and the bed acts during the impact.
- **Bank english drill ($f_c$, `fitCushionFrictionFc`):** A ball rolled into a cushion at an angle $\theta_{\text{in}}$ with english $a/R$ (side spin $R\omega_z = -\tfrac52 (a/R)\,v$), and the angle of the line it rolls along once the slide after the cushion is over. Each trial is predicted with the cushion impulse and the slide on the cloth that follows (`predictBankReboundAngleRad`); trials whose own best $f_c$ is an outlier are dropped, and $f_c$ minimises the squared angle error over the rest (a 100-step scan, then a golden-section search), clamped to $[0.05, 0.40]$ (default $0.20$). `fitAllDrills` alternates the two cushion fits three times, because the head-on ratio depends a little on $f_c$ and the bank angles on $e_c$.
- **Half-ball cut-throw drill ($\mu_b$, `fitBallBallFrictionMuB`):** $\mu_b$ is the ball–ball friction at 1 m/s of sliding speed between the surfaces (default $\approx 0.046$); it scales the whole speed-dependent friction curve $\mu(v_{\text{rel}}) = a + b\,e^{-c\,v_{\text{rel}}}$ of `SpinPhysics.computeThrowAnglesRadians`. Each trial (cut angle, cue-ball speed and spin factor at contact, measured throw) is one equation in $\mu_b$; it is inverted by bisection to reject outlier trials, and the rest are fitted by least squares on the throw angle over $\mu_b \in [0.02, 0.12]$ (a coarse scan to find the basin, because trials at the no-slip limit make the error flat, then a 60-step golden-section search).
- **Spinning friction ($\mu_{sp}$):** not fitted by a drill yet. It defaults to $0.0635\,\mu_s$, the friction disc of a uniform-pressure contact patch about 2.7 mm in radius, which spins a ball down at about 11 rad/s² on ordinary cloth.
- **Held-out generalization (`evaluateHeldOutPredictionAccuracy`):** Evaluates fitted vs. default `ClothParams()` on unseen `HeldOutShotSample` stopping distances, head-on cushion rebound speeds (through the cushion model) and cut-throw angles, computing `relativeStoppingErrorReductionFraction`.

### 3. Table Level Cancellation, Slow-Roll Inversion & Profiles (`TableLevelAndProfiles.kt`, `:composeApp`)

- **Paired $0^\circ / 180^\circ$ bias cancellation (`cancelSensorBias180`):** Under $\theta_0 = \theta_{\text{table}} + \theta_{\text{bias}}$ and $\theta_{180} = -\theta_{\text{table}} + \theta_{\text{bias}}$, rotating the phone $180^\circ$ in place cancels accelerometer zero-offset bias and camera-bump tilt identically:
  $$\theta_{\text{table}} = \frac{\theta_0 - \theta_{180}}{2}$$
  Aggregated across a $3 \times 3$ table grid into `TableSlopeMap` with `UNLEVEL_WARNING_THRESHOLD_RAD = 0.0017453292519943296` ($0.1^\circ \approx 1.75\,\text{mm/m}$).
- **Slow-roll lateral drift inversion (`estimateSlopeFromSlowRoll`):** Combining rolling stopping time $t_{\text{stop}} = \sqrt{\frac{2 L_{\text{roll}}}{\mu_r g}}$ with downslope rolling acceleration $a_{\text{slope}} = \frac{5}{7} g \sin\theta$ gives sideways drift $\Delta y = \frac{1}{2} a_{\text{slope}} t_{\text{stop}}^2 = \frac{5 L_{\text{roll}} \sin\theta}{7 \mu_r}$, which inverts cleanly to:
  $$\theta = \arcsin\!\left(\operatorname{clamp}\!\left(\frac{7\,\mu_r\,\Delta y}{5\,L_{\text{roll}}},\; -0.15,\; 0.15\right)\right)$$
  Companion `predictSlowRollWithSlope` adds $\frac{1}{2} \cdot \frac{5}{7} g \sin\theta_{x,y} \cdot t_{\text{stop}}^2$ to nominal rolling stopping coordinates and clamps to playable cushion bounds.
- **Platform sensor bridge & Calibration UI:** `TiltSensorContract.kt` defines `expect class PlatformTiltSensorController` (the Android and iOS actuals are named for `SensorManager` and `CMMotionManager` but currently return the paired readings of the bundled sample sessions; live sensor reads are not implemented), `SampleCalibrationSessions` (`fastTournamentNineFootSession`, `slowBarBoxSevenFootSession`, `unlevelHomeEightFootSession`), and `CalibrationScreen.kt` lets players switch or calibrate `SavedTableProfile` instances and apply one to the table in use. The screen is not a bottom tab: it is the full-screen route `ActiveRoute.Calibration` (`navigation/AppRoutes.kt`, shown in `App.kt`), opened from the side menu ("Table Calibration & Saved Tables"), from the Plan screen's overflow menu ("Saved Table Profiles") and from the Home screen. Applying a profile goes through `TableSession.applyProfile`, which uses `SavedTableProfile.toEffectiveTableSpec(currentTable)`: the profile's size, fitted cloth and ball friction on the table in use, keeping the table's pocket cut. A profile calibrated on the other kind of table (pool or snooker, `TableSpec.kind`) is refused with a message, so the table keeps its kind and ball size.
