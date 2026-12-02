package com.runout.app.ui

import com.runout.engine.model.ExperienceLevel

/**
 * The one name each skill level goes by, on every screen that names it: setup, Player Profile, the side menu, Home's
 * profile badge, the plan card and the breakdown. "Pro" is never a level: it names the display mode.
 */
val ExperienceLevel.skillLevelName: String
    get() = when (this) {
        ExperienceLevel.BEGINNER -> "New to Pool"
        ExperienceLevel.INTERMEDIATE -> "Casual / League"
        ExperienceLevel.ADVANCED -> "Advanced / Competitive"
    }
