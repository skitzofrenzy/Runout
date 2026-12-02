package com.runout.app.ui

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The hold-hint copy table: short lines, and the same lines in the design guide. */
class HoldHintsCopyTest {
    private val everyLine: List<String> = HoldHints.fixed + HoldHints.perPocket

    private fun guide(): String {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            val candidate = File(dir, "docs/design_guide.md")
            if (candidate.isFile) return candidate.readText(Charsets.UTF_8).replace("\r\n", "\n")
            dir = dir.parentFile
        }
        error("docs/design_guide.md not found above ${File("").absolutePath}")
    }

    @Test
    fun everyLineIsShortAndNothingIsBlankOrRepeatedWithinTheTable() {
        for (line in everyLine) {
            assertTrue(line.isNotBlank(), "a blank line")
            assertTrue(line.length <= HoldHints.MAX_LENGTH, "\"$line\" has ${line.length} characters, at most ${HoldHints.MAX_LENGTH}")
            assertEquals(line.trim(), line, "\"$line\" has stray spaces")
            assertTrue(!line.endsWith("."), "\"$line\" ends with a full stop")
        }
        assertEquals(everyLine.size, everyLine.toSet().size, "a line is listed twice: ${everyLine.groupingBy { it }.eachCount().filter { it.value > 1 }.keys}")
    }

    @Test
    fun theStepAndAllLinesFollowTheModeTheChipShows() {
        assertEquals(HoldHints.STEP_MODE, HoldHints.stepOrAll(showingAll = false))
        assertEquals(HoldHints.ALL_MODE, HoldHints.stepOrAll(showingAll = true))
        assertEquals(HoldHints.FULLSCREEN_TABLE, HoldHints.fullscreenToggle(isFullscreen = false))
        assertEquals(HoldHints.EXIT_FULLSCREEN, HoldHints.fullscreenToggle(isFullscreen = true))
    }

    @Test
    fun theDesignGuideListsEveryLine() {
        val text = guide()
        val section = text.substringAfter("### Hold for Details (Plain Tooltips)").substringBefore("### Typography")
        assertTrue(section.isNotBlank(), "the guide has a Hold for Details section")
        val missing = everyLine.filter { !section.contains("*$it*") }
        assertTrue(missing.isEmpty(), "the guide's copy tables lack: $missing")
    }
}
