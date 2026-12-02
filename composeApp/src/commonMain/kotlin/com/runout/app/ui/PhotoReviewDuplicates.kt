package com.runout.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.runout.engine.model.Ball
import com.runout.engine.model.BallSetProfile
import com.runout.engine.model.GameType

/*
 * Balls that share a printed number in the photo review. Choosing a number never changes another ball, so a number can
 * end up on two balls; a public table can really have two (a spare from another set). Each reviewed ball gets a stable
 * id (Ball.id) that tells it from its twin, the duplicates are listed with a Fix for each, and going on asks once
 * whether to keep them. What a game can plan: in 8-Ball and Blackball each ball counts in its own group; a second cue
 * ball never; a second game ball (the 8 in 8-Ball and Blackball, the 9 in 9-Ball, the 10 in 10-Ball) not for that game;
 * and 9-Ball and 10-Ball need every number once.
 */

// ---------------------------------------------------------------------------------------------------------------------
// Numbers and ids
// ---------------------------------------------------------------------------------------------------------------------

/**
 * One ball of the review: its detection id, the number it carries now and the id it should keep if it can
 * ([preferredId]: the id of the expected ball it was matched to in an update, otherwise its number).
 */
internal data class ReviewedBall(val candidateId: Int, val number: Int, val preferredId: Int = number)

/**
 * A [Ball.id] for each reviewed ball, by detection id, all different. A ball keeps [ReviewedBall.preferredId] when that
 * id still fits it (it equals the ball's number, or it is a duplicate's id from [Ball.FIRST_DUPLICATE_ID] up) and no
 * earlier ball took it; then the first ball of each number (lowest detection id) gets the number itself; the others get
 * a free id of the expected table for that number ([expectedIdsByNumber], in an update) or the next free id from
 * [Ball.FIRST_DUPLICATE_ID]. A table where every number appears once therefore gets ids equal to numbers.
 */
internal fun assignReviewedBallIds(
    balls: List<ReviewedBall>,
    expectedIdsByNumber: Map<Int, List<Int>> = emptyMap(),
): Map<Int, Int> {
    val ordered = balls.sortedBy { it.candidateId }
    val ids = HashMap<Int, Int>()
    val used = HashSet<Int>()
    for (ball in ordered) {
        val preferred = ball.preferredId
        val fits = preferred == ball.number || preferred >= Ball.FIRST_DUPLICATE_ID
        if (fits && used.add(preferred)) ids[ball.candidateId] = preferred
    }
    for (ball in ordered) {
        if (ball.candidateId in ids) continue
        if (used.add(ball.number)) ids[ball.candidateId] = ball.number
    }
    var next = Ball.FIRST_DUPLICATE_ID
    for (ball in ordered) {
        if (ball.candidateId in ids) continue
        val expected = expectedIdsByNumber[ball.number].orEmpty()
            .firstOrNull { it >= Ball.FIRST_DUPLICATE_ID && it !in used }
        val id = expected ?: run {
            while (next in used) next++
            next
        }
        used += id
        ids[ball.candidateId] = id
    }
    return ids
}

/** The balls that share [number], as detection ids in ordinal order (by [Ball.id]): `· 1` first. */
internal data class DuplicateGroup(val number: Int, val candidateIds: List<Int>) {
    val count: Int get() = candidateIds.size
}

/** The numbers held by two or more balls, ascending (the cue ball first), each with its balls in id order. */
internal fun duplicateGroups(balls: List<ReviewedBall>, ids: Map<Int, Int>): List<DuplicateGroup> =
    balls.groupBy { it.number }
        .filterValues { it.size > 1 }
        .toSortedMap()
        .map { (number, group) ->
            DuplicateGroup(number, group.sortedBy { ids[it.candidateId] ?: Int.MAX_VALUE }.map { it.candidateId })
        }

/** The ordinal (`1`, `2`, ...) of each ball that shares its number, by detection id; balls with a unique number have none. */
internal fun duplicateOrdinals(groups: List<DuplicateGroup>): Map<Int, Int> = buildMap {
    for (group in groups) group.candidateIds.forEachIndexed { index, id -> put(id, index + 1) }
}

/**
 * What the table view of the review draws on the balls: the ring of the selected ball, a dashed amber ring on each ball
 * that shares a number (`DangerCoral` for a second cue ball) and each twin's ordinal for the magnifier. Balls are named by
 * [Ball.id] ([ids], by detection id; the number when a ball has none yet); [ordinals] are by detection id.
 */
internal fun photoTableBallMarks(
    balls: List<ReviewedBall>,
    ids: Map<Int, Int>,
    ordinals: Map<Int, Int>,
    selectedCandidateId: Int?,
): TableBallMarks {
    fun idOf(ball: ReviewedBall) = ids[ball.candidateId] ?: ball.number
    val twins = balls.filter { it.candidateId in ordinals }
    return TableBallMarks(
        selected = balls.filter { it.candidateId == selectedCandidateId }.map(::idOf).toSet(),
        duplicates = twins.filter { it.number != 0 }.map(::idOf).toSet(),
        blockingDuplicates = twins.filter { it.number == 0 }.map(::idOf).toSet(),
        ordinals = twins.associate { idOf(it) to ordinals.getValue(it.candidateId) },
    )
}

/** A ball as a title with its ordinal when it shares its number: "Ball #3 · 2", "Cue ball · 2", "Ball #3". */
internal fun photoBallTitle(number: Int, ordinal: Int?): String =
    if (ordinal == null) photoBallTitle(number) else "${photoBallTitle(number)} · $ordinal"

/**
 * The number overrides after giving the ball [candidateId] the number [number]. No other ball changes; an override equal
 * to the number the scan gave the ball ([detectedNumbers]) is dropped.
 */
internal fun numberOverridesWith(
    detectedNumbers: Map<Int, Int>,
    overrides: Map<Int, Int>,
    candidateId: Int,
    number: Int,
): Map<Int, Int> = if (detectedNumbers[candidateId] == number) overrides - candidateId else overrides + (candidateId to number)

/**
 * **Swap instead**, offered after the ball [candidateId] was given [newNumber], which [otherCandidateId] already had:
 * the other ball can take [oldNumber], the number this ball had.
 */
internal data class SwapOffer(
    val candidateId: Int,
    val otherCandidateId: Int,
    val oldNumber: Int,
    val newNumber: Int,
)

/**
 * What the ball panel and the list rows need about duplicates: each sharing ball's ordinal, every ball's number (by
 * detection id, for the dots of the number grid) and the pending **Swap instead**.
 */
internal class DuplicateReviewUi(
    val ordinals: Map<Int, Int>,
    val numbers: Map<Int, Int>,
    val swapOffer: SwapOffer?,
    val onSwapInstead: () -> Unit,
) {
    /** The numbers other balls than [candidateId] carry: the grid marks them with a dot. */
    fun takenNumbersFor(candidateId: Int): Set<Int> = numbers.filterKeys { it != candidateId }.values.toSet()

    /** The swap offer when it is for [candidateId]. */
    fun swapOfferFor(candidateId: Int): SwapOffer? = swapOffer?.takeIf { it.candidateId == candidateId }

    companion object {
        val NONE = DuplicateReviewUi(emptyMap(), emptyMap(), null) {}
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// What blocks going on
// ---------------------------------------------------------------------------------------------------------------------

/** The game as the player knows it: Blackball for 8-ball with the UK ball set. */
internal fun duplicateGameName(gameType: GameType, ballSet: BallSetProfile): String =
    if (gameType == GameType.EIGHT_BALL && ballSet.isUkBlackball) "Blackball" else gameType.displayName

private fun isRotation(gameType: GameType): Boolean = gameType == GameType.NINE_BALL || gameType == GameType.TEN_BALL

/** "Two", "Three", ... for a count of balls at the start of a sentence. */
internal fun countWord(count: Int): String = when (count) {
    2 -> "Two"
    3 -> "Three"
    4 -> "Four"
    5 -> "Five"
    else -> count.toString()
}

/** The words of the duplicate conflicts: the card on the table view, the dialog, the blocking lines and Step 3. */
internal object PhotoDuplicateWords {
    const val CARD_TITLE: String = "Duplicate numbers"
    const val FIX: String = "Fix"
    const val CARD_FOOTER: String =
        "Keep them if your table really has two. Runout plans each ball as the number it shows. " +
            "9-Ball and 10-Ball need each number once."
    const val DIALOG_TITLE: String = "Keep duplicate numbers?"
    const val KEEP_AND_CONTINUE: String = "Keep and continue"
    const val FIX_NUMBERS: String = "Fix numbers"
    const val GRID_HINT: String =
        "Choose its number. Numbers marked • are already on the table; choosing one keeps both."

    /**
     * One line of the conflict card: "2 balls are numbered 3", "2 cue balls: planning needs exactly one", and for the
     * 8, 9 and 10 the game it blocks ("…: 9-Ball can't be planned with two 9s"). With the game known (an update) a
     * repeated number in 9-Ball or 10-Ball names that game too.
     */
    fun conflictLine(group: DuplicateGroup, knownGame: GameType? = null, ballSet: BallSetProfile? = null): String {
        val n = group.number
        if (n == 0) return "${group.count} cue balls: planning needs exactly one"
        val base = "${group.count} balls are numbered $n"
        val many = "${countWord(group.count).lowercase()} ${n}s"
        val blocked = when {
            knownGame != null && isRotation(knownGame) ->
                "${duplicateGameName(knownGame, ballSet ?: BallSetProfile.standardPool())} can't be planned with $many"
            n == 8 -> "8-Ball and Blackball can't be planned with $many"
            n == 9 -> "9-Ball can't be planned with $many"
            n == 10 -> "10-Ball can't be planned with $many"
            else -> null
        }
        return if (blocked == null) base else "$base: $blocked"
    }

    /** The dialog's body for the repeated object-ball numbers [groups] (at least one). */
    fun dialogBody(groups: List<DuplicateGroup>): String {
        val first = groups.first()
        if (groups.size == 1) {
            return "${first.count} balls are numbered ${first.number}. If your table really has two, keep them and " +
                "Runout plans each one as a ${first.number}. Otherwise fix the number first."
        }
        val rest = groups.drop(1).map { "${it.count} are numbered ${it.number}" }
        val list = (listOf("${first.count} balls are numbered ${first.number}") + rest).let { parts ->
            parts.dropLast(1).joinToString(", ") + " and " + parts.last()
        }
        return "$list. If your table really has them, keep them and Runout plans each ball as the number it shows. " +
            "Otherwise fix the numbers first."
    }

    /** The line above the buttons while two or more cue balls block going on. */
    fun cueBallsLine(count: Int): String = "${countWord(count)} cue balls. Change one or remove it to go on."

    /**
     * The line above **Use this table** in an update while [number] (on [count] balls) cannot be planned in [gameType]:
     * "Two 9s. 9-Ball needs one; change one or remove it to go on.", or for another number in 9-Ball or 10-Ball "Two 3s.
     * 9-Ball needs each number once; change one or remove it to go on."
     */
    fun updateBlockedLine(number: Int, count: Int, gameType: GameType, ballSet: BallSetProfile): String {
        val game = duplicateGameName(gameType, ballSet)
        val need = if (number == gameType.requiredEndBallNumber) "needs one" else "needs each number once"
        return "${countWord(count)} ${number}s. $game $need; change one or remove it to go on."
    }

    /** Step 3's card title: "Two 9s on the table". */
    fun stepThreeTitle(number: Int, count: Int): String = "${countWord(count)} ${number}s on the table"

    /**
     * Step 3's card body: "9-Ball needs one 9. Go back to change or remove one, or choose another game.", or for another
     * number in 9-Ball or 10-Ball "9-Ball needs each number once. …".
     */
    fun stepThreeBody(number: Int, gameType: GameType, ballSet: BallSetProfile): String {
        val game = duplicateGameName(gameType, ballSet)
        val need = if (number == gameType.requiredEndBallNumber) "needs one $number" else "needs each number once"
        return "$game $need. Go back to change or remove one, or choose another game."
    }
}

/**
 * What stops [layout] from being planned as [gameType] because of a repeated number, other than a second cue ball (which
 * blocks before the game is chosen): the first such number and how many balls carry it, or `null`. The game ball is
 * named before any other number.
 */
internal fun gameBlockingDuplicate(groups: List<DuplicateGroup>, gameType: GameType): DuplicateGroup? {
    val objectGroups = groups.filter { it.number != 0 }
    return objectGroups.firstOrNull { it.number == gameType.requiredEndBallNumber }
        ?: objectGroups.firstOrNull { isRotation(gameType) }
}

// ---------------------------------------------------------------------------------------------------------------------
// Composables
// ---------------------------------------------------------------------------------------------------------------------

/** Test tag of the conflict card at the top of the table view's card. */
internal const val PHOTO_CONFLICT_CARD_TAG: String = "photo_conflict_card"

/** Test tag of the line above the buttons while a duplicate blocks going on. */
internal const val PHOTO_DUPLICATE_BLOCK_TAG: String = "photo_duplicate_block"

/** Test tag of Step 3's card while the chosen game cannot be planned with the table's duplicates. */
internal const val PHOTO_STEP_THREE_DUPLICATE_TAG: String = "photo_step3_duplicate"

/** The label of **Swap instead** after giving a ball another ball's number; [oldNumber] is the number it had. */
internal fun swapInsteadLabel(oldNumber: Int): String =
    "Swap instead (that ball becomes ${if (oldNumber == 0) "the cue ball" else "#$oldNumber"})"

/**
 * The conflict card: one line per repeated number with **Fix**, and a footer. Amber, or `DangerCoral` when [blocking].
 *
 * @param lines The text of each line and the number its **Fix** is for.
 */
@Composable
internal fun DuplicateConflictCard(
    lines: List<Pair<Int, String>>,
    blocking: Boolean,
    onFix: (number: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = if (blocking) RunoutColors.DangerCoral else RunoutColors.WarningAmber
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics { testTag = PHOTO_CONFLICT_CARD_TAG },
        shape = RoundedCornerShape(10.dp),
        color = accent.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, accent),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Micro),
        ) {
            Text(
                text = "⚠ ${PhotoDuplicateWords.CARD_TITLE}",
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = accent,
            )
            lines.forEach { (number, text) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics(mergeDescendants = true) { contentDescription = "$text. ${PhotoDuplicateWords.FIX}, button" },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = text,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (number == 0) RunoutColors.DangerCoral else MaterialTheme.colorScheme.onSurface,
                    )
                    TextButton(
                        onClick = { onFix(number) },
                        modifier = Modifier.defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
                    ) {
                        Text(PhotoDuplicateWords.FIX)
                    }
                }
            }
            Text(
                text = PhotoDuplicateWords.CARD_FOOTER,
                style = MaterialTheme.typography.bodySmall,
                color = RunoutColors.TextSecondary,
            )
        }
    }
}

/** The line under a number grid after choosing a number another ball has, with **Swap instead**. */
@Composable
internal fun SwapInsteadLine(offer: SwapOffer, onSwap: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Micro)) {
        Text(
            text = "⚠ Another ball is also ${if (offer.newNumber == 0) "the cue ball" else "#${offer.newNumber}"}.",
            style = MaterialTheme.typography.bodySmall,
            color = RunoutColors.WarningAmber,
        )
        TextButton(
            onClick = onSwap,
            modifier = Modifier.defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
        ) {
            Text(swapInsteadLabel(offer.oldNumber))
        }
    }
}

/** **Keep duplicate numbers?**: [onKeep] goes on, [onFix] (also a tap outside or Back) goes back to the numbers. */
@Composable
internal fun KeepDuplicateNumbersDialog(
    groups: List<DuplicateGroup>,
    onKeep: () -> Unit,
    onFix: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onFix,
        title = { Text(PhotoDuplicateWords.DIALOG_TITLE) },
        text = { Text(PhotoDuplicateWords.dialogBody(groups)) },
        confirmButton = { TextButton(onClick = onKeep) { Text(PhotoDuplicateWords.KEEP_AND_CONTINUE) } },
        dismissButton = { TextButton(onClick = onFix) { Text(PhotoDuplicateWords.FIX_NUMBERS) } },
    )
}

/** The `DangerCoral` line with ⚠ directly above the buttons while a duplicate blocks going on. */
@Composable
internal fun DuplicateBlockedLine(text: String, modifier: Modifier = Modifier) {
    Text(
        text = "⚠ $text",
        color = RunoutColors.DangerCoral,
        style = MaterialTheme.typography.bodySmall,
        modifier = modifier
            .fillMaxWidth()
            .semantics { testTag = PHOTO_DUPLICATE_BLOCK_TAG },
    )
}

/** Step 3's `DangerCoral` card in place of the Planning Paused card while the chosen game cannot be planned. */
@Composable
internal fun StepThreeDuplicateCard(title: String, body: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics { testTag = PHOTO_STEP_THREE_DUPLICATE_TAG },
        shape = RoundedCornerShape(10.dp),
        color = RunoutColors.DangerCoral.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, RunoutColors.DangerCoral),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = RunoutColors.DangerCoral,
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
