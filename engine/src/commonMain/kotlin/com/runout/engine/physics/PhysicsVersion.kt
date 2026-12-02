package com.runout.engine.physics

/**
 * The version of the shot model: the ball, cloth, cushion and pocket physics and the make probability the planner
 * computes from them. A player's fitted aim error is worked out against that model, so a figure derived from recorded
 * shots (the Runout Rating) is only comparable between two moments that share a version.
 *
 * Raise it, by one, in the same change that alters what [com.runout.engine.planner.ExecutionErrorModel.makeProbability] or
 * the physics under it would answer for a recorded shot: a new friction law, a pocket geometry fix, a change to the
 * cue-line error model. Do not raise it for changes that leave those answers as they are (a refactor, a faster solver
 * that agrees to within the tolerances the tests hold it to, new screens). The app keeps the version a rating was last
 * shown under and tells the player when it was worked out again under a newer one.
 */
const val PHYSICS_VERSION: Int = 1
