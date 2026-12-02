package com.runout.app.rules

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RulesFoulsContentTest {
    private val category = "Fouls & Legal Shots"
    private val foulEntries = RulesRepository.allEntries.filter { it.category == category }

    private fun entry(id: String): RuleEntry =
        RulesRepository.allEntries.single { it.id == id }

    @Test
    fun foulsCategoryHoldsEveryDraftedEntryWithSourceDateAndExample() {
        assertEquals(19, foulEntries.size, "3 legal-shot checklists, 14 shared foul texts, 2 three-foul entries")
        assertEquals(14, foulEntries.count { it.game == RulesGame.ALL_POOL })
        for (entry in foulEntries) {
            assertEquals("https://wpapool.com/rules/", entry.officialSourceUrl, "${entry.id} source URL")
            assertEquals("WPA World Standardized Rules", entry.officialSourceTitle, "${entry.id} source title")
            assertEquals("2026-11-30", entry.lastCheckedDate, "${entry.id} checked date")
            assertTrue(entry.exampleScenario.isNotBlank(), "${entry.id} needs an example")
            assertTrue(entry.keywords.isNotEmpty(), "${entry.id} needs keywords")
            assertTrue("\n\nWPA rules: " in entry.plainAnswer, "${entry.id} must name the WPA rule numbers")
            assertTrue("\n\nOther rule sets: " in entry.plainAnswer, "${entry.id} must name how other rule sets differ")
        }
    }

    @Test
    fun everydayWordsFindTheirFoulEntryNearTheTop() {
        val expectations = mapOf(
            "touched ball" to "pool-foul-touched-ball",
            "hit with my hand" to "pool-foul-touched-ball",
            "double hit" to "pool-foul-double-hit",
            "push" to "pool-foul-push-shot",
            "ball still moving" to "pool-foul-balls-moving",
            "feet" to "pool-foul-no-foot-on-floor",
            "jump" to "pool-foul-jump-scoop",
            "no rail" to "pool-foul-no-cushion",
            "no cushion" to "pool-foul-no-cushion",
            "wrong ball" to "pool-foul-wrong-ball-first",
        )
        for ((query, id) in expectations) {
            val ranked = RulesSearchEngine.search(query).map { it.id }
            val position = ranked.indexOf(id)
            assertTrue(position in 0..2, "\"$query\" should list $id in its top 3, got position $position of $ranked")
        }
    }

    @Test
    fun everyKeywordOfEveryFoulEntryFindsThatEntry() {
        for (entry in foulEntries) {
            for (keyword in entry.keywords) {
                val found = RulesSearchEngine.search(keyword).map { it.id }
                assertTrue(entry.id in found, "\"$keyword\" should find ${entry.id}")
            }
        }
    }

    @Test
    fun sharedFoulEntriesAreShownUnderEachPoolGameButNotUnderTheOthers() {
        val shared = RulesRepository.allEntries.filter { it.game == RulesGame.ALL_POOL }
        for (game in RulesGame.POOL_GAMES) {
            val shown = RulesSearchEngine.search(query = "", gameFilter = game)
            assertTrue(shown.containsAll(shared), "$game filter must include every shared foul entry")
            val searched = RulesSearchEngine.search(query = "touched ball", gameFilter = game)
            assertEquals("pool-foul-touched-ball", searched.first().id, "$game search must reach the shared entry")
        }
        for (game in listOf(RulesGame.BLACKBALL, RulesGame.SNOOKER)) {
            val shown = RulesSearchEngine.search(query = "", gameFilter = game)
            assertTrue(shown.none { it.game == RulesGame.ALL_POOL }, "$game filter must not include pool-only fouls")
        }
        assertEquals(
            RulesRepository.allEntries,
            RulesSearchEngine.search(query = "", gameFilter = null),
            "All shows every entry once",
        )
    }

    @Test
    fun theSharedGameIsNotOfferedAsAFilterChip() {
        assertFalse(RulesGame.ALL_POOL in RulesGame.filterOptions)
        assertEquals(RulesGame.entries.filter { it != RulesGame.ALL_POOL }, RulesGame.filterOptions)
    }

    @Test
    fun pushReachesBothThePushShotFoulAndThePushOutEntries() {
        val ids = RulesSearchEngine.search("push").map { it.id }
        assertTrue("pool-foul-push-shot" in ids)
        assertTrue("9ball-push-out" in ids)
        assertTrue("10ball-break-and-push-out" in ids)
        assertTrue("Push shot" in entry("9ball-push-out").plainAnswer)
        assertTrue("Push shot" in entry("10ball-break-and-push-out").plainAnswer)
        assertTrue("Push out after the break in 9-Ball" in entry("pool-foul-push-shot").plainAnswer)
        assertTrue("10-Ball legal break and push out" in entry("pool-foul-push-shot").plainAnswer)
    }

    @Test
    fun correctedEntriesNoLongerMakeTheWrongClaims() {
        // 10-Ball has no safety call.
        assertTrue(RulesRepository.allEntries.none { it.id == "10ball-safety-play" })
        val noSafety = entry("10ball-no-safety-call")
        assertEquals("No safety call in 10-Ball", noSafety.title)
        assertFalse("Calling a safety" in noSafety.title)
        assertFalse("you may call" in noSafety.plainAnswer.lowercase())
        assertTrue("no safety call" in noSafety.plainAnswer.lowercase())

        val callShot = entry("10ball-call-shot-and-early-ten").plainAnswer
        assertFalse("safeties should be stated" in callShot)
        assertTrue("there is no safety call in 10-Ball" in callShot)

        // The referee warns under WPA rules; the count is per rack.
        val threeFouls = entry("9ball-three-foul-loss")
        assertFalse("referee or opponent" in threeFouls.plainAnswer)
        assertTrue("the referee must warn" in threeFouls.plainAnswer)
        assertTrue("in a single rack" in threeFouls.plainAnswer)
        assertTrue("let the opponent give the warning" in threeFouls.plainAnswer)
        assertFalse("the opponent warns you" in threeFouls.exampleScenario)

        // A break scratch is an option for the incoming player, not a fixed rule.
        val ballInHand = entry("8ball-foul-ball-in-hand")
        assertFalse("standard WPA rules place ball in hand behind the head string" in ballInHand.plainAnswer)
        assertTrue("either accept the table" in ballInHand.plainAnswer)
        assertTrue("take ball in hand behind the head string" in ballInHand.plainAnswer)

        // The variants entry states the break-foul differences instead of grouping the rule sets.
        val variants = entry("eight-ball-apa-vs-bcapl-variants").plainAnswer
        assertFalse("break scratches stay behind the head string in WPA/APA" in variants)
        assertTrue("BCAPL gives ball in hand anywhere" in variants)

        for (id in listOf(
            "10ball-no-safety-call",
            "10ball-call-shot-and-early-ten",
            "9ball-three-foul-loss",
            "8ball-foul-ball-in-hand",
            "eight-ball-apa-vs-bcapl-variants",
        )) {
            assertEquals("2026-11-30", entry(id).lastCheckedDate, "$id was re-checked against the WPA rules")
        }
    }

    @Test
    fun overlappingEntriesPointToTheNewOnesByTitle() {
        val pointers = mapOf(
            "8ball-legal-shot" to "What makes a shot legal in 8-Ball",
            "9ball-lowest-ball-and-combo" to "What makes a shot legal in 9-Ball",
            "8ball-foul-ball-in-hand" to "Cue ball scratch or off the table",
            "8ball-pocketing-the-eight" to "Cue ball scratch or off the table",
            "8ball-break-requirements" to "What happens after a foul",
            "8ball-on-the-break" to "What happens after a foul",
            "9ball-legal-break" to "What happens after a foul",
            "10ball-break-and-push-out" to "What happens after a foul",
            "9ball-three-foul-loss" to "Three consecutive fouls in 10-Ball",
        )
        for ((id, title) in pointers) {
            assertTrue(title in entry(id).plainAnswer, "$id should refer to \"$title\"")
            assertTrue(
                RulesRepository.allEntries.any { it.title == title },
                "\"$title\" must be the title of an existing entry",
            )
        }
    }
}
