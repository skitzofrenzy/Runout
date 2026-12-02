package com.runout.app.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.runout.engine.planner.ShotUncertaintyResult
import com.runout.engine.rules.MissKind

/** Test tag of the miss line's text. */
internal const val MISS_LINE_TAG: String = "miss_line"

/** Title of the term behind the miss line's info button. */
internal const val FOUL_ON_MISS_TERM: String = "Foul on a miss"

/** The tap-for-more text behind the miss line's info button: one sentence. */
internal const val FOUL_ON_MISS_EXPLANATION: String =
    "A miss is a foul if the cue ball drops, a ball flies off, the wrong ball is hit first, or nothing reaches a " +
        "cushion: your opponent gets ball in hand."

/** What a screen reader says once when an edit turns a legal miss into a foul. */
internal const val MISS_LINE_NOW_FOUL: String = "If it misses: now a foul, ball in hand"

/** What a screen reader says once when an edit turns a foul miss into a legal one. */
internal const val MISS_LINE_NOW_LEGAL: String = "If it misses: now legal"

/**
 * The line "If it misses: ..." under the Make and Position pair: what a miss of the shot on screen costs.
 *
 * @property isFoul True when most misses are fouls, so the opponent would get ball in hand.
 * @property text What the line says on screen.
 * @property spoken What a screen reader reads in its place, with the percentage spelled out.
 */
internal data class MissLine(
    val isFoul: Boolean,
    val text: String,
    val spoken: String,
)

/** The wording and the rules of when the miss line shows. Pure, so the cards and the step bar say the same thing. */
internal object MissLineWording {
    /** A shot is foul if missed from this share of its misses being fouls up. */
    const val FOUL_SHARE: Double = 0.50

    /** Simple shows the line of a shot nobody edited only from this chance of a miss up. */
    const val SIMPLE_MIN_MISS_CHANCE: Double = 0.10

    private const val PREFIX = "If it misses: "
    private const val EPSILON = 1e-9

    /** True when most misses of the shot are fouls, `false` when most are legal, `null` when none is simulated. */
    fun isFoul(uncertainty: ShotUncertaintyResult): Boolean? =
        uncertainty.foulOnMissProbability?.let { it.coerceIn(0.0, 1.0) >= FOUL_SHARE }

    /**
     * The line for a shot with [uncertainty], or `null` when it is hidden: the shot has no simulated misses, or it is
     * Simple, not [edited], and either legal if missed or a miss no more likely than one in ten.
     */
    fun line(uncertainty: ShotUncertaintyResult, edited: Boolean, simple: Boolean): MissLine? {
        val share = uncertainty.foulOnMissProbability?.coerceIn(0.0, 1.0) ?: return null
        val foul = share >= FOUL_SHARE
        if (simple) {
            if (!edited) {
                val missChance = 1.0 - uncertainty.makeProbability.coerceIn(0.0, 1.0)
                if (!foul || missChance < SIMPLE_MIN_MISS_CHANCE - EPSILON) return null
            }
            val text = if (foul) PREFIX + "foul, ball in hand" else PREFIX + "legal"
            return MissLine(isFoul = foul, text = text, spoken = text)
        }
        val percent = wholePercent(share)
        return if (foul) {
            val reason = reasonWords(uncertainty.nominalMissKind)
            MissLine(
                isFoul = true,
                text = PREFIX + "foul $percent %" + (reason?.let { " · $it" } ?: ""),
                spoken = PREFIX + listOfNotNull("foul", "$percent percent", reason).joinToString(", "),
            )
        } else {
            when {
                share <= 0.0 -> MissLine(isFoul = false, text = PREFIX + "legal", spoken = PREFIX + "legal")
                percent == 0 -> MissLine(
                    isFoul = false,
                    text = PREFIX + "legal (foul under 1 %)",
                    spoken = PREFIX + "legal, foul under 1 percent",
                )
                else -> MissLine(
                    isFoul = false,
                    text = PREFIX + "legal (foul $percent %)",
                    spoken = PREFIX + "legal, foul $percent percent",
                )
            }
        }
    }

    /** Pro's reason for a foul: the nominal miss when that is a foul, `null` when it is legal or unknown. */
    private fun reasonWords(kind: MissKind?): String? = when (kind) {
        MissKind.NO_CUSHION -> "no cushion"
        MissKind.SCRATCH -> "scratch"
        MissKind.BALL_OFF_TABLE -> "ball off the table"
        MissKind.WRONG_BALL_FIRST -> "wrong ball first"
        MissKind.LEGAL, null -> null
    }
}

/**
 * Remembers whether the misses of the shot [key] were fouls and returns what a screen reader should say once when an
 * edit by the player ([edited]) turns legal misses into fouls or the other way round, or `null`. A change in the
 * percentage alone is not announced, and neither is a change that comes with a new shot, a reset or a new plan.
 *
 * [isFoul] is [MissLineWording.isFoul] of the shot, whether or not the line shows (a Simple shot nobody edited shows no
 * legal line, yet the first edit that makes it a foul must be heard); `null` while it is not worked out (for example
 * while the planner is busy), when it is not compared. [lineText] is what the line says on screen, `null` when hidden:
 * the announcement stands until that changes.
 */
@Composable
internal fun rememberMissLineAnnouncement(key: Any, isFoul: Boolean?, lineText: String?, edited: Boolean): String? {
    var lastFoul by remember(key) { mutableStateOf<Boolean?>(null) }
    var announcement by remember(key) { mutableStateOf<String?>(null) }
    var announcedText by remember(key) { mutableStateOf<String?>(null) }
    LaunchedEffect(isFoul, lineText, edited) {
        val foul = isFoul ?: return@LaunchedEffect
        val before = lastFoul
        if (before != null && before != foul && edited) {
            announcement = if (foul) MISS_LINE_NOW_FOUL else MISS_LINE_NOW_LEGAL
            announcedText = lineText
        } else if (announcement != null && (!edited || lineText != announcedText)) {
            announcement = null
        }
        lastFoul = foul
    }
    return announcement
}

/**
 * The miss line with its info button: `bodySmall`, SemiBold, wrapping to as many lines as it needs, in amber for a foul
 * and in the secondary text colour for a legal miss. A screen reader reads [MissLine.spoken], or [announcement] once
 * after an edit flipped the line (as a polite live region).
 */
@Composable
internal fun MissLineRow(line: MissLine, announcement: String? = null, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = line.text,
            modifier = Modifier
                .weight(1f)
                .padding(end = 4.dp)
                .testTag(MISS_LINE_TAG)
                .semantics {
                    contentDescription = announcement ?: line.spoken
                    if (announcement != null) liveRegion = LiveRegionMode.Polite
                },
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = if (line.isFoul) RunoutColors.WarningAmber else RunoutColors.TextSecondary,
        )
        GlossaryInfoButton(
            term = FOUL_ON_MISS_TERM,
            explanation = FOUL_ON_MISS_EXPLANATION,
            contentDescription = "More information: $FOUL_ON_MISS_TERM",
        )
    }
}
