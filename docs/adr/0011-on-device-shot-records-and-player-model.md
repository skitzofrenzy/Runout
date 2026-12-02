# ADR 0011: On-device shot records and the player model (Room KMP, JSON payloads, engine-side inference, opt-in personal planning)

- **Status:** Accepted
- **Date:** 2026-11-29

## Context

Runout plans for a profile built from a questionnaire. After a real shot the player can report whether it dropped and where the balls stopped (by dragging them or from a photo), which gives data to refine the profile: make rates by shot type, a speed tendency, a personal aim error and a training plan. Until then only setup choices were stored. The data is personal, so it has to stay on the device, hold no images or free text, and be deletable. The inference has to stay testable on the JVM.

## Options Considered

- **Option A — Keep everything in memory or in the key-value setup store:** No new dependency, but nothing survives a restart and there is no way to query or re-run inference over history.
- **Option B — A relational store with typed columns for every field of a record:** Queryable, but every change to the domain model needs a migration, and the model is still moving.
- **Option C — Room KMP (SQLite) with a few indexed columns and a versioned JSON `payload` column, inference in the engine (Selected):** The domain record can evolve inside the payload; the engine stays free of storage and serialisation libraries.

## Decision

- **Storage.** `runout.db` (Room 2.7.1 with KSP, bundled SQLite driver 2.5.1, kotlinx.serialization 1.8.0; all Apache-2.0, SQLite is public domain) has four tables: `shot_attempt`, `table_profile`, `table_feedback` and `practice_log`. Each has a few indexed columns (ids, time, table, made) and a `payload` of versioned JSON (`"v":1`) written by DTOs in `composeApp`. The schema is exported under `composeApp/schemas/` and destructive migration is not allowed. Enums travel by name so an older build can read a newer record. Android keeps the file in the app's database directory with backups off; iOS in Documents.
- **What a record holds.** Positions in metres, ball numbers, probabilities, enum names and the aim error and slope in force at the time: no photo, name, location or free text (a table note is a separate, length-capped field of the feedback). The layout before the shot is kept so inference can be re-run when the physics or the model improves.
- **Recording is opt-in.** "Record what I played" in Defaults (off by default) turns the step bar's Next into Played; "Delete my shot history" removes shots and notes.
- **Inference lives in the engine** (`com.runout.engine.profile`): shot types and statistics with Wilson intervals, the speed tendency and its attribution to player and table, a maximum-a-posteriori fit of the aim error and speed–accuracy slope, and the training advisor ([calibration](../research/calibration.md#player-profile-from-recorded-shots), [strategy engine](../research/strategy-engine.md#training-advice-from-played-shots-trainingadvisorkt)). The app reads the 300 most recent records and computes everything in memory; nothing derived is stored.
- **Personal planning is opt-in.** "Use my stats in plans" (off by default, disabled until 20 shots give a fit) replaces the aim error and slope of the planning profile by the fitted ones; the speed scale and ceiling never change. "Speed advice" adds one line on the shot card for a table whose shots run clearly long or short. Both settings are stored as setup keys.

## Consequences

- **Positive:** history survives restarts and can be re-analysed; the engine and its inference are plain JVM tests; the player decides whether anything is recorded or used.
- **Trade-offs and limits:** a fit needs 20 shots and assumes the planned stroke was played and misses were not skipped; the slope is only weakly identified; on one table the player and the table are confounded (feedback and calibration help). Table photos for updates are read in memory only. The privacy policy and store declarations describe this storage.

## Code References

- `composeApp/src/commonMain/kotlin/com/runout/app/storage/` (`RunoutStorage.kt`, `db/RunoutDatabase.kt`, `db/RunoutEntities.kt`, `db/RoomRepositories.kt`, `db/dto/ShotAttemptDto.kt`, `SetupPreferencesStore.kt`)
- `engine/src/commonMain/kotlin/com/runout/engine/profile/` (`ShotAttemptRecord.kt`, `ShotClassifier.kt`, `PlayerStats.kt`, `SpeedTendency.kt`, `AimErrorEstimator.kt`, `TrainingAdvisor.kt`)
- `composeApp/src/commonMain/kotlin/com/runout/app/profile/` (`PlayerStatsState.kt`, `EffectivePlayerProfile.kt`)
