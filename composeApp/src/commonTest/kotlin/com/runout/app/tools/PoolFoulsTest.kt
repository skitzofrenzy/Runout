package com.runout.app.tools

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The scorekeeper's foul count, the warning after a second foul in a row, and the loss of the rack on the third. */
class PoolFoulsTest {

    private val nineBall = PoolRaceScoreState(gameLabel = "9-Ball")

    @Test
    fun theDefaultRuleSetIsWpa() {
        assertEquals(PoolRuleSet.WPA, PoolRaceScoreState().ruleSet)
    }

    @Test
    fun wpaHasTheThreeFoulRuleInNineAndTenBallOnly() {
        assertTrue(PoolRuleSet.WPA.hasThreeFoulRule("9-Ball"))
        assertTrue(PoolRuleSet.WPA.hasThreeFoulRule("10-Ball"))
        assertFalse(PoolRuleSet.WPA.hasThreeFoulRule("8-Ball"))
    }

    @Test
    fun aFoulAddsOneToThatPlayersCountOnly() {
        val afterOne = nineBall.recordFoul(1)
        assertEquals(1, afterOne.playerOneFouls)
        assertEquals(0, afterOne.playerTwoFouls)
        assertNull(afterOne.foulPrompt)

        val afterTwoPlayers = afterOne.recordFoul(2)
        assertEquals(1, afterTwoPlayers.playerOneFouls)
        assertEquals(1, afterTwoPlayers.playerTwoFouls)
    }

    @Test
    fun theOtherPlayersFoulDoesNotBreakTheRun() {
        val state = nineBall.recordFoul(1).recordFoul(2).recordFoul(1)
        assertEquals(2, state.playerOneFouls)
        assertEquals(PoolFoulPrompt.Warning(player = 1), state.foulPrompt)
    }

    @Test
    fun theSecondFoulInARowOpensTheWarningAndKeepsTheCount() {
        val state = nineBall.recordFoul(1).recordFoul(1)
        assertEquals(2, state.playerOneFouls)
        assertEquals(PoolFoulPrompt.Warning(player = 1), state.foulPrompt)
    }

    @Test
    fun theWarningAppliesInTenBallToo() {
        val state = nineBall.copy(gameLabel = "10-Ball").recordFoul(2).recordFoul(2)
        assertEquals(PoolFoulPrompt.Warning(player = 2), state.foulPrompt)
    }

    @Test
    fun acknowledgingTheWarningKeepsTheFoulAndClosesThePrompt() {
        val state = nineBall.recordFoul(1).recordFoul(1).acknowledgeWarning()
        assertEquals(2, state.playerOneFouls)
        assertNull(state.foulPrompt)
    }

    @Test
    fun undoingTheWarningGoesBackToOneFoul() {
        val state = nineBall.recordFoul(1).recordFoul(1).undoPendingFoul()
        assertEquals(1, state.playerOneFouls)
        assertNull(state.foulPrompt)
    }

    @Test
    fun aFoulFromAWarnedPlayerOpensTheThirdFoulPromptAndKeepsTheCountAtTwo() {
        val state = nineBall.recordFoul(1).recordFoul(1).acknowledgeWarning().recordFoul(1)
        assertEquals(PoolFoulPrompt.ThirdFoul(player = 1), state.foulPrompt)
        assertEquals(2, state.playerOneFouls)
        assertEquals(0, state.playerOneRacks)
        assertEquals(0, state.playerTwoRacks)
    }

    @Test
    fun noRackIsAwardedUntilTheRackIsGiven() {
        val prompted = nineBall.recordFoul(1).recordFoul(1).acknowledgeWarning().recordFoul(1)
        val undone = prompted.undoPendingFoul()
        assertNull(undone.foulPrompt)
        assertEquals(2, undone.playerOneFouls)
        assertEquals(0, undone.playerTwoRacks)
    }

    @Test
    fun givingTheRackAwardsTheOpponentAndClearsBothCounts() {
        val state = nineBall
            .recordFoul(2)
            .recordFoul(1).recordFoul(1).acknowledgeWarning()
            .recordFoul(1)
            .giveRackAfterThirdFoul()
        assertEquals(0, state.playerOneRacks)
        assertEquals(1, state.playerTwoRacks)
        assertEquals(0, state.playerOneFouls)
        assertEquals(0, state.playerTwoFouls)
        assertNull(state.foulPrompt)
    }

    @Test
    fun givingTheRackToPlayerOneWorksToo() {
        val state = nineBall.recordFoul(2).recordFoul(2).acknowledgeWarning().recordFoul(2).giveRackAfterThirdFoul()
        assertEquals(1, state.playerOneRacks)
        assertEquals(0, state.playerTwoRacks)
    }

    @Test
    fun theRackCanWinTheMatch() {
        val state = nineBall.copy(raceTargetRacks = 3, playerTwoRacks = 2)
            .recordFoul(1).recordFoul(1).acknowledgeWarning().recordFoul(1)
            .giveRackAfterThirdFoul()
        assertTrue(state.isMatchComplete)
        assertEquals("Match Complete", state.hillStatusText)
    }

    @Test
    fun givingTheRackWithoutAThirdFoulPromptChangesNothing() {
        assertSame(nineBall, nineBall.giveRackAfterThirdFoul())
        val warned = nineBall.recordFoul(1).recordFoul(1)
        assertSame(warned, warned.giveRackAfterThirdFoul())
    }

    @Test
    fun undoFoulTakesOffOneCountAndNeverGoesBelowZero() {
        val state = nineBall.recordFoul(1)
        assertEquals(0, state.undoFoul(1).playerOneFouls)
        assertEquals(0, state.undoFoul(2).playerTwoFouls)
        assertEquals(0, state.undoFoul(1).undoFoul(1).playerOneFouls)
    }

    @Test
    fun aLegalShotResetsOnlyThatPlayersCount() {
        val state = nineBall.recordFoul(1).recordFoul(2).recordLegalShot(1)
        assertEquals(0, state.playerOneFouls)
        assertEquals(1, state.playerTwoFouls)
    }

    @Test
    fun aLegalShotMeansTheNextFoulIsTheFirstAgain() {
        val state = nineBall.recordFoul(1).recordFoul(1).acknowledgeWarning().recordLegalShot(1).recordFoul(1)
        assertEquals(1, state.playerOneFouls)
        assertNull(state.foulPrompt)
    }

    @Test
    fun anAddedRackResetsBothCountsForEitherPlayer() {
        val fouled = nineBall.recordFoul(1).recordFoul(1).acknowledgeWarning().recordFoul(2)
        for (scorer in 1..2) {
            val state = fouled.awardRack(toPlayer = scorer)
            assertEquals(0, state.playerOneFouls)
            assertEquals(0, state.playerTwoFouls)
            assertEquals(1, if (scorer == 1) state.playerOneRacks else state.playerTwoRacks)
        }
    }

    @Test
    fun resetClearsRacksAndFoulsButKeepsGameAndRace() {
        val state = PoolRaceScoreState(gameLabel = "10-Ball", raceTargetRacks = 9, playerOneRacks = 4)
            .recordFoul(1).recordFoul(1).reset()
        assertEquals(0, state.playerOneRacks)
        assertEquals(0, state.playerOneFouls)
        assertNull(state.foulPrompt)
        assertEquals("10-Ball", state.gameLabel)
        assertEquals(9, state.raceTargetRacks)
    }

    @Test
    fun changingGameClearsBothCountsAndAnyPrompt() {
        val state = nineBall.recordFoul(2).recordFoul(1).recordFoul(1).withGame("10-Ball")
        assertEquals("10-Ball", state.gameLabel)
        assertEquals(0, state.playerOneFouls)
        assertEquals(0, state.playerTwoFouls)
        assertNull(state.foulPrompt)
    }

    @Test
    fun takingARackOffLeavesTheCountsAlone() {
        val state = nineBall.copy(playerOneRacks = 2, playerTwoRacks = 2)
            .recordFoul(1).recordFoul(2).removeRack(fromPlayer = 1).removeRack(fromPlayer = 2)
        assertEquals(1, state.playerOneRacks)
        assertEquals(1, state.playerTwoRacks)
        assertEquals(1, state.playerOneFouls)
        assertEquals(1, state.playerTwoFouls)
    }

    @Test
    fun noFoulIsCountedOnceTheMatchIsComplete() {
        val done = nineBall.copy(raceTargetRacks = 2, playerOneRacks = 2)
        assertSame(done, done.recordFoul(1))
        assertSame(done, done.recordFoul(2))
    }

    @Test
    fun aFoulWhileAPromptIsWaitingChangesNothing() {
        val prompted = nineBall.recordFoul(1).recordFoul(1)
        assertSame(prompted, prompted.recordFoul(2))
    }

    @Test
    fun eightBallCountsFoulsWithoutAnyPrompt() {
        var state = nineBall.withGame("8-Ball")
        repeat(5) {
            state = state.recordFoul(1)
            assertNull(state.foulPrompt)
        }
        assertEquals(5, state.playerOneFouls)
        assertFalse(state.hasThreeFoulRule)
        assertEquals(0, state.playerTwoRacks)
    }

    @Test
    fun eightBallCountsResetLikeTheOthers() {
        val state = nineBall.withGame("8-Ball").recordFoul(1).recordFoul(1).recordFoul(2)
        assertEquals(0, state.recordLegalShot(1).playerOneFouls)
        assertEquals(0, state.awardRack(toPlayer = 2).playerTwoFouls)
        assertEquals(0, state.reset().playerOneFouls)
    }
}
