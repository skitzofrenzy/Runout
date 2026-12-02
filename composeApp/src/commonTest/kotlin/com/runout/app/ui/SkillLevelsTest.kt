package com.runout.app.ui

import com.runout.engine.model.ExperienceLevel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class SkillLevelsTest {

    @Test
    fun eachLevelHasTheNameTheGuideGivesIt() {
        assertEquals("New to Pool", ExperienceLevel.BEGINNER.skillLevelName)
        assertEquals("Casual / League", ExperienceLevel.INTERMEDIATE.skillLevelName)
        assertEquals("Advanced / Competitive", ExperienceLevel.ADVANCED.skillLevelName)
    }

    @Test
    fun thePlanCardUsesTheSameNames() {
        ExperienceLevel.entries.forEach { level ->
            assertEquals(level.skillLevelName, PlanGlanceWording.levelName(level))
        }
    }

    @Test
    fun noLevelIsCalledProOrByItsOldNames() {
        val old = listOf("Pro", "Beginner", "Intermediate", "Casual")
        ExperienceLevel.entries.forEach { level ->
            assertFalse(level.skillLevelName in old, "${level.name} is still called ${level.skillLevelName}")
        }
    }
}
