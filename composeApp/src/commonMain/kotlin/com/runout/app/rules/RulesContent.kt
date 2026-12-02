package com.runout.app.rules

/**
 * Cue-sports rule sets covered by the offline Rules & FAQ repository.
 *
 * [ALL_POOL] marks an entry whose rule is the same in 8-Ball, 9-Ball and 10-Ball. It is not a filter
 * choice of its own ([isFilterOption] is false): such an entry is shown under each of those three games
 * and under "All".
 */
enum class RulesGame(val displayName: String, val isFilterOption: Boolean = true) {
    EIGHT_BALL("8-Ball"),
    BLACKBALL("UK 8-Ball (Blackball)"),
    NINE_BALL("9-Ball"),
    TEN_BALL("10-Ball"),
    SNOOKER("Snooker"),
    ALL_POOL("8/9/10-Ball", isFilterOption = false),
    ;

    /** True when an entry of this game belongs under the game filter [filter]. */
    fun isShownUnder(filter: RulesGame): Boolean =
        this == filter || (this == ALL_POOL && filter in POOL_GAMES)

    companion object {
        /** The games that share the entries marked [ALL_POOL]. */
        val POOL_GAMES: Set<RulesGame> = setOf(EIGHT_BALL, NINE_BALL, TEN_BALL)

        /** The games a player can pick in the Rules screen's game filter, in display order. */
        val filterOptions: List<RulesGame> = entries.filter { it.isFilterOption }
    }
}

/**
 * An original plain-language rule summary or FAQ entry with official source attribution.
 */
data class RuleEntry(
    val id: String,
    val game: RulesGame,
    val category: String,
    val title: String,
    val summary: String,
    val plainAnswer: String,
    val keywords: List<String>,
    val officialSourceTitle: String,
    val officialSourceUrl: String,
    val lastCheckedDate: String,
    val exampleScenario: String = "",
)

/**
 * Offline repository of original plain-language summaries and FAQs for 8-Ball, UK 8-Ball
 * (Blackball), 9-Ball, 10-Ball, and Snooker, linking to official WPA and WPBSA rulebooks
 * without copying copyrighted text. Fouls and legal-shot rules that read the same in 8-Ball, 9-Ball
 * and 10-Ball are written once, under [RulesGame.ALL_POOL].
 */
object RulesRepository {
    private const val WPA_SOURCE_TITLE = "WPA World Standardized Rules"
    private const val WPA_BLACKBALL_SOURCE_TITLE = "WPA Blackball Rules"
    private const val WPA_SOURCE_URL = "https://wpapool.com/rules/"
    private const val WPBSA_SOURCE_TITLE = "WPBSA Official Rules of Snooker and English Billiards"
    private const val WPBSA_SOURCE_URL = "https://wpbsa.com/rules/"
    private const val LAST_CHECKED = "2026-11-12"
    private const val FOULS_CHECKED = "2026-11-30"
    private const val FOULS_CATEGORY = "Fouls & Legal Shots"

    /** Joins a plain answer with how other rule sets differ and the WPA rule numbers it was written from. */
    private fun foulAnswer(answer: String, otherRuleSets: String, wpaRules: String): String =
        "$answer\n\nOther rule sets: $otherRuleSets\n\nWPA rules: $wpaRules"

    val allEntries: List<RuleEntry> = listOf(
        // ── 8-Ball ──────────────────────────────────────────────────────────────────────────────
        RuleEntry(
            id = "8ball-break-requirements",
            game = RulesGame.EIGHT_BALL,
            category = "Break",
            title = "8-Ball legal break requirements",
            summary = "Break from behind the head string and either pocket a ball or send at least four object balls to a rail.",
            plainAnswer = "Place the cue ball anywhere behind the head string (the kitchen). To make a legal opening break, you must either pocket an object ball or drive at least four numbered balls to one or more cushions. If you fail to meet that requirement without pocketing a ball, it is an illegal break and the incoming player may ask for a re-rack or continue from the table as it lies. See also: What happens after a foul.",
            keywords = listOf("break", "legal break", "head string", "kitchen", "four rails", "4 rails", "cushion"),
            officialSourceTitle = WPA_SOURCE_TITLE,
            officialSourceUrl = WPA_SOURCE_URL,
            lastCheckedDate = LAST_CHECKED,
            exampleScenario = "You break softly from behind the head string: no ball drops and only the #1, #9, and #12 reach cushions while the cue ball stops center-table. That is an illegal break (fewer than four object balls reached a rail), so your opponent may demand a full re-rack or accept the layout and shoot.",
        ),
        RuleEntry(
            id = "8ball-open-table-groups",
            game = RulesGame.EIGHT_BALL,
            category = "Groups",
            title = "Open table and choosing solids or stripes",
            summary = "The table stays open after the break until a player legally pockets a called solid or stripe.",
            plainAnswer = "Immediately after the break shot, the table is always open—even if one or more solids or stripes dropped on the break. While the table is open, you may hit any solid or stripe first (except the 8-ball) and may even use one group to combination into the other. Your group (solids 1–7 or stripes 9–15) is only locked in once you call a ball and pocket and legally make that shot.",
            keywords = listOf("open table", "solids", "stripes", "choosing groups", "combination", "combo", "after break"),
            officialSourceTitle = WPA_SOURCE_TITLE,
            officialSourceUrl = WPA_SOURCE_URL,
            lastCheckedDate = LAST_CHECKED,
            exampleScenario = "The #11 stripe drops on your break, leaving solids #1, #2, and #3 wide open while the remaining stripes are clustered near the side rail. Because the table is still open after the break, you are not locked onto stripes—you may call solid #1 into Foot Right (or even combo off a stripe into #1) to claim Solids.",
        ),
        RuleEntry(
            id = "8ball-legal-shot",
            game = RulesGame.EIGHT_BALL,
            category = "Shot Legality",
            title = "Legal shot and safety requirement in 8-Ball",
            summary = "Contact a legal ball first, then pocket a ball or drive any ball to a cushion.",
            plainAnswer = "On every post-break shot, the cue ball must strike one of your assigned group balls first (or any solid/stripe while the table is open, or the 8-ball once your group is cleared). After that first contact, at least one object ball must drop into a pocket or any ball—including the cue ball—must touch a cushion. You may also declare a safety before shooting to end your inning even if your called or uncalled group ball falls. See also: What makes a shot legal in 8-Ball.",
            keywords = listOf("legal shot", "safety", "rail", "cushion", "first contact", "defensive shot"),
            officialSourceTitle = WPA_SOURCE_TITLE,
            officialSourceUrl = WPA_SOURCE_URL,
            lastCheckedDate = LAST_CHECKED,
            exampleScenario = "You are on Stripes and #12 is snookered from every easy pocket. If you call \"safety\", hit #12 first, and gently tuck the cue ball behind solid #4 without either #12 or the cue ball reaching a cushion (and no ball drops), that safety is a foul awarding ball in hand—at least one ball must touch a rail after contact.",
        ),
        RuleEntry(
            id = "8ball-foul-ball-in-hand",
            game = RulesGame.EIGHT_BALL,
            category = "Fouls",
            title = "Scratch and ball-in-hand fouls",
            summary = "A cue ball in pocket scratch or any standard foul awards the opponent ball in hand anywhere on the table.",
            plainAnswer = "If the cue ball goes into a pocket (a scratch), misses your group first, fails to drive a ball to a cushion after contact, or leaves the playing surface, it is a foul. After any post-break foul, the incoming player receives ball in hand anywhere on the table. A scratch or other foul on the opening break works differently under WPA rules: the incoming player may either accept the table as it lies or take ball in hand behind the head string (the kitchen). See also: Cue ball scratch or off the table and What happens after a foul.",
            keywords = listOf("scratch", "cue ball in pocket", "foul", "ball in hand", "bih", "kitchen", "head string"),
            officialSourceTitle = WPA_SOURCE_TITLE,
            officialSourceUrl = WPA_SOURCE_URL,
            lastCheckedDate = FOULS_CHECKED,
            exampleScenario = "On a post-break shot you pocket solid #7 into Foot Left, then the cue ball glides along the tangent line and scratches into Foot Right. #7 stays down, your turn ends, and your opponent takes ball in hand anywhere on the playing surface (whereas after a scratch on the opening break the incoming player may instead accept the table or take ball in hand only behind the head string).",
        ),
        RuleEntry(
            id = "8ball-pocketing-the-eight",
            game = RulesGame.EIGHT_BALL,
            category = "Winning & Losing",
            title = "Pocketing the 8-ball and early 8-ball loss",
            summary = "Clear all seven group balls first, then call and legally pocket the 8-ball on a separate shot.",
            plainAnswer = "You may shoot the 8-ball only after all seven balls of your group are off the table, and it must be taken on a separate shot rather than in the same stroke as your last group ball. Clearly indicate the pocket for the 8-ball. You lose the rack immediately if you pocket the 8-ball early, make it into an uncalled pocket, or scratch while pocketing the 8-ball. Scratching when the 8-ball stays on the table is only a normal foul. See also: Cue ball scratch or off the table.",
            keywords = listOf("8-ball", "eight ball", "called pocket", "early 8-ball", "loss of game", "separate shot", "scratch"),
            officialSourceTitle = WPA_SOURCE_TITLE,
            officialSourceUrl = WPA_SOURCE_URL,
            lastCheckedDate = LAST_CHECKED,
            exampleScenario = "With only the 8-ball remaining, you call Foot Left, sink the #8 cleanly, and watch the cue ball follow the tangent line into Foot Right—that scratch while pocketing the 8-ball loses the rack immediately. By contrast, if you miss the 8-ball (it stays on the table) and the cue ball scratches into Foot Right, it is only a standard foul awarding ball in hand.",
        ),
        RuleEntry(
            id = "8ball-on-the-break",
            game = RulesGame.EIGHT_BALL,
            category = "Break",
            title = "Pocketing the 8-ball on the break",
            summary = "Under WPA rules, making the 8-ball on the break is neither an automatic win nor an automatic loss.",
            plainAnswer = "If the 8-ball falls on a legal break with no foul, the breaker chooses either to spot the 8-ball on the foot spot and continue shooting or to re-rack and break again. If the breaker scratches or commits another foul while pocketing the 8-ball on the break, the opponent chooses between spotting the 8-ball with ball in hand behind the head string or re-racking and breaking. See also: What happens after a foul.",
            keywords = listOf("8-ball on the break", "break", "re-rack", "spot", "head string", "kitchen"),
            officialSourceTitle = WPA_SOURCE_TITLE,
            officialSourceUrl = WPA_SOURCE_URL,
            lastCheckedDate = LAST_CHECKED,
            exampleScenario = "You hit a square 8-ball break and the #8 caroms into Side Right with no scratch. Under WPA rules it is not an instant win: you either have the #8 spotted on the foot spot and keep shooting on an open table, or re-rack and break again (if you scratched on that break, your opponent gets that same choice with kitchen ball in hand).",
        ),
        RuleEntry(
            id = "eight-ball-apa-vs-bcapl-variants",
            game = RulesGame.EIGHT_BALL,
            category = "Rule Variants",
            title = "8-Ball variants: WPA/BCAPL vs. APA and bar rules",
            summary = "WPA and BCAPL enforce call-pocket and ball in hand, while APA allows uncalled object balls and awards an 8-on-the-break win.",
            plainAnswer = "Across American 8-Ball leagues and bar tables, three areas differ most: (1) Call-pocket vs. slop: WPA and BCAPL require calling both the ball and pocket on every shot, whereas APA only requires calling the 8-ball and allows unintended object-ball pots to continue your turn; informal bar rules often require calling kisses, banks, or caroms explicitly. (2) Ball in hand: WPA, BCAPL, and APA all grant ball in hand anywhere on the table after a post-break foul (a foul on the opening break itself differs: WPA gives the incoming player the option to accept the table or take ball in hand behind the head string, BCAPL gives ball in hand anywhere, APA puts a break scratch behind the head string, and many bar rules force every scratch into the kitchen). (3) 8-ball on the break: WPA/BCAPL spot the 8-ball or allow a re-rack, whereas APA and typical bar rules count a clean 8-on-the-break as an immediate win.",
            keywords = listOf("apa", "bcapl", "bar rules", "wpa", "call pocket", "slop", "ball in hand", "kitchen", "8-ball on break"),
            officialSourceTitle = "WPA World Standardized Rules (compared with BCAPL & APA)",
            officialSourceUrl = WPA_SOURCE_URL,
            lastCheckedDate = FOULS_CHECKED,
            exampleScenario = "You aim solid #4 at Side Left without calling Foot Right; #4 rattles the side points, kisses #10, and drops into Foot Right cleanly. Under WPA/BCAPL call-pocket rules, your turn ends (no foul, opponent plays from where the cue ball stopped); under APA rules, because you hit your solid first and it wasn't the 8-ball, the pot counts and you keep shooting!",
        ),

        RuleEntry(
            id = "8ball-legal-shot-checklist",
            game = RulesGame.EIGHT_BALL,
            category = FOULS_CATEGORY,
            title = "What makes a shot legal in 8-Ball",
            summary = "A legal shot touches one of your balls first and then pockets a ball or sends any ball to a cushion, with no foul on the way.",
            plainAnswer = foulAnswer(
                answer = "Before each shot after the break, name your ball and pocket unless both are obvious, and name only one ball. The cue ball must touch a ball of your group first: any solid or stripe except the 8-ball while the table is open, and the 8-ball only once your group is gone. After that first contact, a ball must be pocketed or some ball, the cue ball included, must be driven to a cushion. Your turn continues only if you legally pocket your called ball; if you do not, play simply passes, while a foul gives your opponent ball in hand. A called safety uses the same test but ends your turn even if a ball drops.",
                otherRuleSets = "BCA/CSI uses the same two-step test (Rule 1-19-1) and also needs ball and pocket called except obvious shots (1-16) and a spoken safety (1-17, 2-8). APA states the same first-ball and cushion tests on its Fouls page (items b and c); the only pocket-calling rule on its General Description page concerns the 8-ball.",
                wpaRules = "1.7 (standard call shot), 2.16 (safety), 2.19 (a shot is legal if no foul), 3.2, 3.3, 4.4 (open table, called ball), 4.5 (continuing play), 4.6 (shots required to be called, safety), 4.9 (standard fouls).",
            ),
            keywords = listOf(
                "legal shot", "what is a legal shot", "first contact", "hit first", "called shot", "call pocket",
                "safety", "no rail", "no cushion", "wrong ball", "open table", "legal miss", "foul or miss",
            ),
            officialSourceTitle = WPA_SOURCE_TITLE,
            officialSourceUrl = WPA_SOURCE_URL,
            lastCheckedDate = FOULS_CHECKED,
            exampleScenario = "You are on stripes and call the 12 in the corner, hit it first and miss, but the cue ball then reaches a cushion: a legal miss, so your turn passes without ball in hand. Had the cue ball touched the solid 4 first, it would have been a foul.",
        ),
        RuleEntry(
            id = "8ball-no-three-foul-rule",
            game = RulesGame.EIGHT_BALL,
            category = FOULS_CATEGORY,
            title = "8-Ball has no three-foul rule",
            summary = "WPA's three-consecutive-fouls rule does not apply to 8-Ball.",
            plainAnswer = foulAnswer(
                answer = "The WPA three-consecutive-fouls rule is used in 9-Ball and 10-Ball but not in 8-Ball: it is missing from the 8-Ball list of standard fouls, and the rule itself says that games such as 8-Ball do not include it. In 8-Ball, repeated fouls simply keep giving your opponent ball in hand. You lose the rack on a foul only in the cases listed for the 8-ball itself. See also: Three consecutive fouls in 10-Ball and Three consecutive fouls loss of game (9-Ball).",
                otherRuleSets = "BCA/CSI Rule 1-22 applies the successive-foul rule to 9-ball, 10-ball, 14.1 and One Pocket, so not to 8-ball. No such rule was found in the APA pages read.",
                wpaRules = "3.13 (last sentences of the first paragraph), 4.9 (the list has no 3.13), 4.8 and 4.10 (the 8-ball loss-of-rack fouls).",
            ),
            keywords = listOf(
                "three fouls 8-ball", "3 fouls", "three consecutive fouls", "foul count", "loss of rack", "8-ball fouls",
            ),
            officialSourceTitle = WPA_SOURCE_TITLE,
            officialSourceUrl = WPA_SOURCE_URL,
            lastCheckedDate = FOULS_CHECKED,
            exampleScenario = "You scratch twice and then hit the wrong group: your opponent gets ball in hand each time, but you do not lose the rack for that.",
        ),

        // ── UK 8-Ball (Blackball) ───────────────────────────────────────────────────────────────
        RuleEntry(
            id = "blackball-groups-and-break",
            game = RulesGame.BLACKBALL,
            category = "Groups & Break",
            title = "UK 8-Ball (Blackball): break requirements and reds vs. yellows",
            summary = "Played with reds and yellows from behind the baulk line; groups lock only after a legal post-break pot.",
            plainAnswer = "UK 8-Ball (Blackball) uses seven red balls, seven yellow balls, and the black 8-ball. On the opening break from inside the baulk area, the breaker must either pot a ball or drive at least two object balls across the centre string (or meet the league's break-cushion threshold). Regardless of what drops on the break, the table stays open until a player legally nominates or pots a red or yellow on a normal post-break visit, locking in that colour group for the rest of the frame.",
            keywords = listOf("blackball", "uk 8-ball", "reds", "yellows", "groups", "break", "baulk", "open table"),
            officialSourceTitle = WPA_BLACKBALL_SOURCE_TITLE,
            officialSourceUrl = WPA_SOURCE_URL,
            lastCheckedDate = LAST_CHECKED,
            exampleScenario = "You break from inside baulk and pot a Red into Foot Left, leaving two other Reds awkwardly tied up near the black while Yellows sit in the open. Because the table stays open after the break, you can immediately play and pot an open Yellow into Side Right to claim Yellows for the frame.",
        ),
        RuleEntry(
            id = "blackball-free-shot-on-foul",
            game = RulesGame.BLACKBALL,
            category = "Fouls",
            title = "Free shot and two visits after a foul in Blackball",
            summary = "Fouls award the incoming player a free shot followed by their regular visit, with cue-ball placement in baulk after an in-off.",
            plainAnswer = "Under WPA Blackball rules, any foul grants the incoming player a free shot followed by one normal visit (often compared to traditional UK league two-visit rules). On the free shot, you may strike any ball first—including your opponent's colour or the black—and even pot an opponent's ball without penalty, though potting the black before your own group is cleared still loses the frame. If you pot none of your own group on the free shot, you still retain your regular visit; if the cue ball went in off or left the table, place it anywhere in baulk and play in any direction.",
            keywords = listOf("free shot", "two visits", "blackball", "uk 8-ball", "foul", "baulk", "in off", "scratch"),
            officialSourceTitle = WPA_BLACKBALL_SOURCE_TITLE,
            officialSourceUrl = WPA_SOURCE_URL,
            lastCheckedDate = LAST_CHECKED,
            exampleScenario = "Your opponent plays Yellows and scratches in-off into Foot Left. You place the cue ball anywhere behind the baulk line, use your free shot to hit and pot an opponent's Yellow blocking your Red near Foot Right (not a foul on a free shot!), and then take your normal visit straight onto the opened Red.",
        ),
        RuleEntry(
            id = "blackball-8ball-and-snookers",
            game = RulesGame.BLACKBALL,
            category = "Winning & Snookers",
            title = "Blackball 8-ball pots, cushions, and snookered escapes",
            summary = "Blackball is non-call-pocket for the black after clearing your group, requires cushion or pot on every hit, and penalizes premature black pots.",
            plainAnswer = "Once all seven balls of your colour group are potted, shoot for the black 8-ball; under standard WPA Blackball rules you do not need to call the pocket, though you must strike the black legally and either pocket it or drive a ball to a cushion. Potting the black before clearing your group, potting it on the same stroke as a foul or in-off scratch, or knocking the black off the table loses the frame immediately. When snookered behind an opponent's ball, you must still hit your own colour (or the black if on it) first and reach a cushion or pocket—if frozen to an object ball, play away from the touching ball without pushing through it.",
            keywords = listOf("blackball", "uk 8-ball", "8-ball", "snooker", "snookered", "touching ball", "cushion", "loss of frame"),
            officialSourceTitle = WPA_BLACKBALL_SOURCE_TITLE,
            officialSourceUrl = WPA_SOURCE_URL,
            lastCheckedDate = LAST_CHECKED,
            exampleScenario = "After clearing all seven Reds, your path to the black 8-ball is blocked by two Yellows. You kick off the side rail to clip the black first and roll it onto the foot cushion—a legal escape under Blackball rules; however, if you accidentally pot the black while the cue ball falls in-off, the frame is lost immediately.",
        ),

        // ── 9-Ball ──────────────────────────────────────────────────────────────────────────────
        RuleEntry(
            id = "9ball-legal-break",
            game = RulesGame.NINE_BALL,
            category = "Break",
            title = "9-Ball legal break requirements",
            summary = "Break from behind the head string, hit the 1-ball first, and pocket a ball or drive four object balls to rails.",
            plainAnswer = "Place the cue ball behind the head string (kitchen) and strike the 1-ball first. For the break to count as legal, either an object ball must be pocketed or at least four object balls must reach one or more cushions. If the cue ball scratches or fails the four-rail minimum without potting a ball, the incoming player receives ball in hand anywhere on the table. See also: What happens after a foul.",
            keywords = listOf("break", "legal break", "1-ball", "head string", "kitchen", "four rails", "ball in hand"),
            officialSourceTitle = WPA_SOURCE_TITLE,
            officialSourceUrl = WPA_SOURCE_URL,
            lastCheckedDate = LAST_CHECKED,
            exampleScenario = "You strike the 1-ball squarely from behind the head string, no ball drops, and only three balls reach cushions while the cue ball squats mid-table. That is an illegal break foul—your opponent steps up with ball in hand anywhere on the table.",
        ),
        RuleEntry(
            id = "9ball-lowest-ball-and-combo",
            game = RulesGame.NINE_BALL,
            category = "Shot Legality",
            title = "Lowest-numbered ball first and 9-ball combinations",
            summary = "Always hit the lowest-numbered ball first; legally pocketing the 9-ball via a combination or carom wins.",
            plainAnswer = "On every shot in 9-Ball, the cue ball's first contact must be with the lowest-numbered object ball still on the table, and a ball must then be pocketed or reach a cushion. You do not have to call pockets, and you do not have to pocket the lowest ball itself—if a legal hit on the lowest ball sends the 9-ball into any pocket via a combination or carom without fouling, you win the rack immediately. See also: What makes a shot legal in 9-Ball.",
            keywords = listOf("lowest ball", "combo", "combination", "carom", "9-ball", "early 9", "legal shot"),
            officialSourceTitle = WPA_SOURCE_TITLE,
            officialSourceUrl = WPA_SOURCE_URL,
            lastCheckedDate = LAST_CHECKED,
            exampleScenario = "With the #2 as the lowest ball on the table, you aim at #2 cleanly, #2 banks off #9 and sends the #9 into Foot Right while #2 stays up. Because your first contact was the lowest ball (#2) and the cue ball stayed on the table, you win the 9-Ball rack immediately.",
        ),
        RuleEntry(
            id = "9ball-push-out",
            game = RulesGame.NINE_BALL,
            category = "Push Out",
            title = "Push out after the break in 9-Ball",
            summary = "Immediately after a legal break, the shooter may announce a push out without needing ball or cushion contact.",
            plainAnswer = "On the single shot immediately following a legal break (whether the breaker pocketed a ball or the opponent stepped up after a dry break), the player at the table may call a push out. During a push out, the cue ball does not have to contact any ball or rail, though scratching or jumping a ball off the table is still a foul. After the push out, the opponent chooses either to play from the new layout or pass the shot back. A push out is not the push shot foul; see Push shot.",
            keywords = listOf("push out", "push", "after break", "pass back", "safety"),
            officialSourceTitle = WPA_SOURCE_TITLE,
            officialSourceUrl = WPA_SOURCE_URL,
            lastCheckedDate = LAST_CHECKED,
            exampleScenario = "After a dry legal break, the 1-ball is completely hidden behind the #5. You call \"push out\" and roll the cue ball cleanly into center table without hitting any ball or cushion; your opponent now inspects the open layout and decides whether to shoot the 1-ball or pass the shot back to you.",
        ),
        RuleEntry(
            id = "9ball-three-foul-loss",
            game = RulesGame.NINE_BALL,
            category = "Fouls",
            title = "Three consecutive fouls loss of game",
            summary = "Committing three fouls in a row without an intervening legal shot loses the rack.",
            plainAnswer = "If a player commits fouls on three successive turns at the table in a single rack without executing a legal shot in between, they lose the rack immediately. Under WPA rules the referee must warn the player when they come to the table on two fouls; without that warning a third foul counts only as the second. League rules such as CSI let the opponent give the warning instead. Any legal shot resets the consecutive foul count to zero, and fouls from an earlier rack do not carry over. See also: Three consecutive fouls in 10-Ball and 8-Ball has no three-foul rule.",
            keywords = listOf("three fouls", "3 fouls", "three consecutive fouls", "foul", "loss of game", "warning"),
            officialSourceTitle = WPA_SOURCE_TITLE,
            officialSourceUrl = WPA_SOURCE_URL,
            lastCheckedDate = FOULS_CHECKED,
            exampleScenario = "After scratching on turn 1 and missing the #3 on turn 2, the referee warns you that you are on two fouls. On turn 3 you try a thin two-rail kick at #3 and miss it completely—three consecutive fouls without a legal shot loses the rack on the spot.",
        ),

        RuleEntry(
            id = "9ball-legal-shot-checklist",
            game = RulesGame.NINE_BALL,
            category = FOULS_CATEGORY,
            title = "What makes a shot legal in 9-Ball",
            summary = "A legal shot touches the lowest-numbered ball first and then pockets any ball or sends any ball to a cushion.",
            plainAnswer = foulAnswer(
                answer = "Hit the lowest-numbered ball on the table first. After that contact, a ball must be pocketed or some ball, the cue ball included, must be driven to a cushion; otherwise it is a foul. You do not have to pocket the lowest ball and nothing has to be called, so a combination that drops any ball keeps your turn, and pocketing the 9-ball that way wins the rack. On the second shot of the rack, a declared push out suspends the first-contact and cushion rules (see Push out after the break in 9-Ball).",
                otherRuleSets = "BCA/CSI Rule 3-5-1 is the same, and its push-out rule (3-4) keeps all other fouls in force. APA is also lowest-ball-first, and its After The Break page says push-outs are not allowed in APA handicapped play.",
                wpaRules = "3.2 and 5.7 (lowest-numbered ball first), 3.3, 5.4 (push out suspends 3.2 and 3.3), 5.5 (continuing play, 9-ball wins), 5.6 (9-ball spotted on a foul), 2.19.",
            ),
            keywords = listOf(
                "legal shot", "what is a legal shot", "lowest ball", "first contact", "hit first", "combination",
                "combo", "no rail", "no cushion", "wrong ball", "legal miss", "foul or miss",
            ),
            officialSourceTitle = WPA_SOURCE_TITLE,
            officialSourceUrl = WPA_SOURCE_URL,
            lastCheckedDate = FOULS_CHECKED,
            exampleScenario = "The 3 is the lowest ball. You hit it first, it misses its pocket, and the cue ball ends on a cushion: a legal miss, turn passes without ball in hand. If you had hit the 5 first, even a dropped 9-ball would be spotted and your opponent would take ball in hand.",
        ),

        // ── 10-Ball ─────────────────────────────────────────────────────────────────────────────
        RuleEntry(
            id = "10ball-call-shot-and-early-ten",
            game = RulesGame.TEN_BALL,
            category = "Call Shot",
            title = "10-Ball call shot vs 9-Ball and unintended pockets",
            summary = "Every post-break pot must be called; an uncalled 10-ball is spotted and other unintended pots give the opponent an option.",
            plainAnswer = "Unlike 9-Ball, 10-Ball is a strict call-shot game after the break: you must designate both the object ball and the intended pocket (obvious shots need not be spoken aloud, while banks and combinations should be stated; there is no safety call in 10-Ball). If you legally hit the lowest ball and pocket the 10-ball early or into an uncalled pocket, the 10-ball is spotted on the foot spot and does not win the game. For any other uncalled pot or missed call without a foul, the opponent may choose to shoot or pass the table back. See also: What makes a shot legal in 10-Ball and No safety call in 10-Ball.",
            keywords = listOf("call shot", "slop", "unintended pocket", "uncalled pocket", "spot", "10-ball", "combo", "combination"),
            officialSourceTitle = WPA_SOURCE_TITLE,
            officialSourceUrl = WPA_SOURCE_URL,
            lastCheckedDate = FOULS_CHECKED,
            exampleScenario = "You call #3 into Side Left, hit #3 first cleanly, miss the side pocket, and #3 kisses the #10 into Foot Right. Unlike 9-Ball, you do not win: the #10 spots on the foot spot and your opponent chooses either to shoot from the new layout or hand the shot back to you.",
        ),
        RuleEntry(
            id = "10ball-break-and-push-out",
            game = RulesGame.TEN_BALL,
            category = "Break & Push Out",
            title = "10-Ball legal break and push out",
            summary = "Hit the 1-ball first from behind the head string; push out is available on the first shot after a legal break.",
            plainAnswer = "On the 10-Ball break, shoot from behind the head string (kitchen), contact the 1-ball first, and either pocket a ball or drive four object balls to cushions. If the 10-ball drops on a legal break, it is spotted and the breaker continues. Immediately after a legal break, the incoming or continuing shooter may call a push out to reposition the cue ball without needing a ball or rail hit, giving the opponent the choice to shoot or hand the shot back. See also: What happens after a foul. A push out is not the push shot foul; see Push shot.",
            keywords = listOf("break", "push out", "push", "head string", "kitchen", "10-ball", "spot"),
            officialSourceTitle = WPA_SOURCE_TITLE,
            officialSourceUrl = WPA_SOURCE_URL,
            lastCheckedDate = LAST_CHECKED,
            exampleScenario = "On a legal 10-Ball break, the #4 drops in Foot Left and the #10 falls into Side Right. The #10 is placed back on the foot spot while #4 stays down, and you continue shooting—with the option to call a push out if the #1 is hooked.",
        ),
        RuleEntry(
            id = "10ball-no-safety-call",
            game = RulesGame.TEN_BALL,
            category = "Safety Play",
            title = "No safety call in 10-Ball",
            summary = "10-Ball has no safety call: a defensive shot is an ordinary legal shot, and only a called pot keeps your turn.",
            plainAnswer = "Unlike 8-Ball, 10-Ball has no safety call, so you cannot declare a safety to end your turn in case a ball drops. To play defensively, simply play a legal shot, hitting the lowest-numbered ball first and then pocketing a ball or driving a ball to a cushion, and leave your opponent a hard position; there is nothing to announce. If a ball drops that you did not call and you did not foul, it is not a foul, but your opponent chooses who shoots next, and an uncalled 10-ball is spotted. A foul still gives your opponent ball in hand. See also: What makes a shot legal in 10-Ball.",
            keywords = listOf("safety", "no safety", "safety play", "defensive shot", "pass back", "10-ball", "legal shot"),
            officialSourceTitle = WPA_SOURCE_TITLE,
            officialSourceUrl = WPA_SOURCE_URL,
            lastCheckedDate = FOULS_CHECKED,
            exampleScenario = "With the lowest ball (#4) tucked near the side rail, you want to play safe. There is no safety to declare in 10-Ball: you hit #4 first, tuck the cue ball behind #9, and #4 happens to drop in Side Left even though you did not call it. It is not a foul; #4 stays down and your opponent chooses whether to shoot or hand the table back to you.",
        ),

        RuleEntry(
            id = "10ball-legal-shot-checklist",
            game = RulesGame.TEN_BALL,
            category = FOULS_CATEGORY,
            title = "What makes a shot legal in 10-Ball",
            summary = "A legal 10-Ball shot touches the lowest-numbered ball first, then pockets a ball or sends any ball to a cushion, and only a called pot keeps your turn.",
            plainAnswer = foulAnswer(
                answer = "Name the ball and pocket before every shot after the break unless both are obvious; there is no safety call in 10-Ball. The cue ball must touch the lowest-numbered ball first, and then a ball must be pocketed or some ball must be driven to a cushion. If your called ball drops legally you keep shooting, and other balls that drop with it stay down. If a ball drops without being the called shot and you did not foul, it is not a foul: your opponent chooses who shoots next. The 10-ball wins only when you legally pocket it as a called shot while it is the last object ball, and at any other time it is spotted.",
                otherRuleSets = "BCA/CSI is the same (4-5 lowest ball, 4-7 and 4-8 illegally pocketed balls with the opponent's option to accept the table or make you shoot again, 1-16 calling, and 1-17 limits the safety call to 8-ball and 14.1). The APA rules pages read cover 8-ball and 9-ball only.",
                wpaRules = "1.7, 6.5 (no safety call at 10-Ball), 6.6 (wrongfully pocketed balls), 6.7 (continuing play, game ends on a called 10-ball), 6.8 (10-ball spotted), 6.9 (standard fouls, 3.2 lowest ball), 3.3.",
            ),
            keywords = listOf(
                "legal shot", "what is a legal shot", "lowest ball", "first contact", "hit first", "call shot",
                "called pocket", "no safety", "uncalled ball", "slop", "no rail", "no cushion", "wrong ball",
                "legal miss",
            ),
            officialSourceTitle = WPA_SOURCE_TITLE,
            officialSourceUrl = WPA_SOURCE_URL,
            lastCheckedDate = FOULS_CHECKED,
            exampleScenario = "The 2 is the lowest ball and you call it in the side pocket. You hit it first, but it kisses the 7 into a corner and misses the side: no foul, and your opponent chooses whether to shoot or hand the table back.",
        ),
        RuleEntry(
            id = "10ball-three-foul-loss",
            game = RulesGame.TEN_BALL,
            category = FOULS_CATEGORY,
            title = "Three consecutive fouls in 10-Ball",
            summary = "Three fouls in a row in one rack, with no legal shot between them, lose the rack.",
            plainAnswer = foulAnswer(
                answer = "If you foul three times in a row in the same rack without a legal shot in between, you lose the rack. A referee must warn you when you come to the table on two fouls; without that warning a third foul counts only as your second. A legal shot resets the count, and fouls from an earlier rack do not carry over. See also: Three consecutive fouls loss of game (9-Ball) and 8-Ball has no three-foul rule.",
                otherRuleSets = "BCA/CSI Rules 1-22 and 4-9 lose the game on three successive fouls; the warning may come from the opponent or a referee and must be acknowledged, and the count resets to zero after the penalty. The APA Fouls page does not mention consecutive fouls.",
                wpaRules = "3.13, 6.10 (the penalty is loss of the current rack).",
            ),
            keywords = listOf(
                "three fouls", "3 fouls", "three consecutive fouls", "three in a row", "foul count", "loss of rack",
                "warning", "on two fouls",
            ),
            officialSourceTitle = WPA_SOURCE_TITLE,
            officialSourceUrl = WPA_SOURCE_URL,
            lastCheckedDate = FOULS_CHECKED,
            exampleScenario = "You have fouled twice in this rack and the referee tells you you are on two fouls. If you foul again before making a legal shot, the rack is lost.",
        ),

        // ── Fouls & Legal Shots: rules identical in 8-Ball, 9-Ball and 10-Ball ────────────────────
        RuleEntry(
            id = "pool-foul-scratch",
            game = RulesGame.ALL_POOL,
            category = FOULS_CATEGORY,
            title = "Cue ball scratch or off the table",
            summary = "Pocketing the cue ball or driving it off the table is a foul and gives your opponent ball in hand.",
            plainAnswer = foulAnswer(
                answer = "If the cue ball is pocketed (a scratch) or comes to rest off the playing surface, the shot is a foul, even if you also pocketed your called ball. A cue ball that touches the top of a rail and drops back onto the cloth is not off the table, but a cue ball that touches a ball already sitting in a full pocket counts as pocketed. Your opponent takes ball in hand anywhere on the table. In 8-Ball, if the 8-ball drops on the same shot, you lose the rack. In 9-Ball and 10-Ball, if the 9-ball or 10-ball drops on the same shot, it is spotted and does not win.",
                otherRuleSets = "BCA/CSI Rule 1-27 (a scratch is a foul) and 2-10 (loss of game with the 8-ball). APA Fouls item a is the same foul, but if the 8-ball is pocketed on the foul shot and the foul is called the shooter loses the game with no ball in hand, and a 9-ball pocketed on a foul is spotted with ball in hand.",
                wpaRules = "3.1, 2.2 (ball pocketed), 2.6 (driven off the table), 2.17 (scratch); per game 4.8(a) (8-ball pocketed on a foul loses the rack), 5.6 (9-ball spotted), 6.8 (10-ball spotted).",
            ),
            keywords = listOf(
                "scratch", "scratched", "cue ball in pocket", "cue ball off the table", "cue ball on the floor",
                "jumped off the table", "foul", "ball in hand",
            ),
            officialSourceTitle = WPA_SOURCE_TITLE,
            officialSourceUrl = WPA_SOURCE_URL,
            lastCheckedDate = FOULS_CHECKED,
            exampleScenario = "You pot the 6 and the cue ball follows it into the same corner. The 6 stays down, your turn ends and your opponent places the cue ball anywhere.",
        ),
        RuleEntry(
            id = "pool-foul-wrong-ball-first",
            game = RulesGame.ALL_POOL,
            category = FOULS_CATEGORY,
            title = "Wrong ball first",
            summary = "It is a foul if the cue ball's first contact is with anything other than a legal target ball.",
            plainAnswer = foulAnswer(
                answer = "If the cue ball first touches any ball that is not a legal target, the shot is a foul, whether or not a ball is pocketed afterwards. If it touches a legal and an illegal ball at about the same instant and nobody can tell which came first, the legal ball is assumed to have been hit first. Playing the cue ball away from a frozen ball does not count as hitting that ball. In 8-Ball your legal targets are your own group, or any ball except the 8-ball while the table is open (the 8-ball first on an open table is a foul unless a group has already been completely pocketed). In 9-Ball and 10-Ball the legal target is always the lowest-numbered ball still on the table.",
                otherRuleSets = "BCA/CSI Rule 1-19-1 also treats a simultaneous hit on a legal and an illegal ball as legal. APA Shooting The Wrong Balls: the foul happens as soon as the wrong ball is struck whether or not it drops, and it must be called before the next shot; APA Close Hits gives unclear first contacts to the shooter.",
                wpaRules = "3.2; per game 4.9 and 4.4 (8-ball), 5.7 (9-ball), 6.9 (10-ball); 3.7 last paragraph (playing away from a frozen ball); 5.4 and 6.4 (push out suspends 3.2).",
            ),
            keywords = listOf(
                "wrong ball first", "hit the wrong ball", "hit my opponent's ball", "hit the 8-ball first",
                "not the lowest ball", "wrong group", "wrong colour", "out of rotation", "first contact",
            ),
            officialSourceTitle = WPA_SOURCE_TITLE,
            officialSourceUrl = WPA_SOURCE_URL,
            lastCheckedDate = FOULS_CHECKED,
            exampleScenario = "You are on solids and the 5 is blocked, so you clip the 11 first; even if your 5 then drops, it is a wrong-ball-first foul. (9-Ball version: the 2 is the lowest ball and you hit the 4 first.)",
        ),
        RuleEntry(
            id = "pool-foul-no-cushion",
            game = RulesGame.ALL_POOL,
            category = FOULS_CATEGORY,
            title = "No cushion after contact",
            summary = "If nothing is pocketed, some ball must reach a cushion after the cue ball touches an object ball, or it is a foul.",
            plainAnswer = foulAnswer(
                answer = "On a shot where no ball is pocketed, the cue ball must touch an object ball, and after that contact at least one ball (the cue ball or any object ball) must be driven to a cushion, or it is a foul. A ball counts as driven to a cushion only if it was not touching that cushion and then touches it, so a ball frozen to a cushion at the start does not count unless it leaves the cushion and comes back. A ball is assumed not to be frozen unless the referee, you or your opponent declares it frozen, so say so before you shoot. Pocketing any ball, or driving one off the table, also satisfies the rule, and if the cue ball touches the legal ball and a cushion at about the same instant, the legal ball is assumed to be first.",
                otherRuleSets = "This is a real difference: WPA lets a ball that starts frozen to a cushion count once it leaves that cushion and returns to it, but BCA/CSI is stricter. A frozen object ball must leave and then touch a different cushion, or touch another object ball before returning to its own (Rule 1-19-2), it must be declared before the shooter is down (1-19-4), and hitting a frozen ball is not hitting its cushion (1-19-5). APA Frozen Balls and Fouls items c and d are likewise stricter: the frozen ball must go to another rail or a pocket (or the cue ball to any rail).",
                wpaRules = "3.3, 2.7 (driven to a rail; frozen balls; assumed not frozen unless declared), Regulation 26 (calling frozen balls), 5.4 and 6.4 (push out suspends 3.3), 4.9 / 5.7 / 6.9.",
            ),
            keywords = listOf(
                "no rail", "no cushion", "no ball hit a rail", "did not hit a rail", "soft shot", "too soft",
                "ball did not reach the cushion", "frozen to the rail", "ball on the rail", "same rail",
                "no ball to a rail", "foul",
            ),
            officialSourceTitle = WPA_SOURCE_TITLE,
            officialSourceUrl = WPA_SOURCE_URL,
            lastCheckedDate = FOULS_CHECKED,
            exampleScenario = "You roll the 5 toward the side pocket so softly that it stops short, and the cue ball stops mid-table; no ball reached a cushion, so it is a foul and your opponent has ball in hand.",
        ),
        RuleEntry(
            id = "pool-foul-touched-ball",
            game = RulesGame.ALL_POOL,
            category = FOULS_CATEGORY,
            title = "Touching or moving a ball (cue, hand, body, clothing)",
            summary = "Touching, moving or changing the path of any ball other than by the normal stroke and ball-to-ball contact is a foul.",
            plainAnswer = foulAnswer(
                answer = "Apart from the cue tip striking the cue ball and the balls hitting each other during the shot, you may not touch, move or change the path of any ball. You are responsible for everything you control at the table: your cue, hand, body, clothing, hair, chalk and bridge. The cue ball may be handled only while it is in hand. An accidental touch is a standard foul (ball in hand for your opponent); doing it on purpose is unsportsmanlike conduct, which can be penalised much harder.",
                otherRuleSets = "This is a real difference. Under BCA/CSI Rule 1-33, accidentally moving a single stationary object ball is not a foul unless it affects the shot (a ball set in motion touches it or passes through a circle about seven inches wide where it lay), and the opponent may restore it; touching the cue ball, more than one object ball, or a moving ball is a foul (1-33-7). APA Accidentally Moved Balls: not a foul, the opponent replaces the ball after the shot, and it is a ball-in-hand foul only if the moved ball touches the cue ball (see also Fouls items g, h and i).",
                wpaRules = "3.6, 3.16(b) (intentionally changing ball positions), Regulation 17 (never touch a ball in play except with a forward cue-tip stroke); 4.9 / 5.7 / 6.9.",
            ),
            keywords = listOf(
                "touched ball", "touched a ball", "hit with my hand", "hit with my cue", "moved a ball", "sleeve",
                "shirt", "hair", "bridge", "chalk", "body", "brushed a ball", "bumped a ball", "touched the cue ball",
                "foul",
            ),
            officialSourceTitle = WPA_SOURCE_TITLE,
            officialSourceUrl = WPA_SOURCE_URL,
            lastCheckedDate = FOULS_CHECKED,
            exampleScenario = "As you lean in, your sleeve nudges the 9 a fraction of an inch. Under WPA rules it is a foul even though you did not mean it, and your opponent takes ball in hand.",
        ),
        RuleEntry(
            id = "pool-foul-double-hit",
            game = RulesGame.ALL_POOL,
            category = FOULS_CATEGORY,
            title = "Double hit and shooting a frozen or nearly frozen cue ball",
            summary = "Hitting the cue ball twice, or keeping the tip on it until it strikes a ball it started close to, is a foul.",
            plainAnswer = foulAnswer(
                answer = "It is a foul if the cue stick touches the cue ball more than once in a shot, or if the cue ball started close to (but not touching) an object ball and your tip is still on the cue ball when it hits that ball. If you barely graze a very close ball, the shot is assumed not to be a double hit. If the cue ball starts touching (\"frozen to\") an object ball, you may shoot toward or partly into that ball as long as it is a legal target, and any movement it makes counts as contact by the cue ball. The cue ball is assumed not to be frozen unless the referee or your opponent declares it, so get that declared before you shoot.",
                otherRuleSets = "BCA/CSI 1-30 covers the double hit (with the very-fine-angle exception) and 1-20 the frozen cue ball: shoot toward a legal ball with a legal stroke, and declare the frozen status immediately before the shot. APA Frozen Balls: shooting away from your frozen ball is not legal contact on its own (in 9-ball the cue ball must come back and hit the lowest ball first), and shooting toward or into a frozen opponent's or non-lowest ball is a foul; see also APA Fouls item h.",
                wpaRules = "3.7 (double hit / frozen balls), 3.2 (a legal target is required), Regulation 26 (referee calls frozen balls); 4.9 / 5.7 / 6.9.",
            ),
            keywords = listOf(
                "double hit", "hit twice", "double touch", "tip still on the ball", "frozen cue ball",
                "cue ball frozen", "touching ball", "close to the ball", "freeze", "shooting into a frozen ball",
                "foul",
            ),
            officialSourceTitle = WPA_SOURCE_TITLE,
            officialSourceUrl = WPA_SOURCE_URL,
            lastCheckedDate = FOULS_CHECKED,
            exampleScenario = "The cue ball sits a hair from the 4 with the 4 as your legal target, and your stroke follows through so the tip is still on the cue ball when it meets the 4: a double hit foul. If the cue ball were declared touching the 4, shooting into the 4 would be legal.",
        ),
        RuleEntry(
            id = "pool-foul-push-shot",
            game = RulesGame.ALL_POOL,
            category = FOULS_CATEGORY,
            title = "Push shot",
            summary = "Keeping the cue tip on the cue ball longer than a normal stroke is a foul.",
            plainAnswer = foulAnswer(
                answer = "A push shot is one where the tip stays in contact with the cue ball longer than in a normal stroke, so the ball is shoved instead of struck. It is a standard foul, and it can happen when the cue ball is touching or very close to another ball, where it may also be a double hit. Do not confuse it with the \"push out\" option on the second shot of a 9-Ball or 10-Ball rack, which is legal. See also: Push out after the break in 9-Ball and 10-Ball legal break and push out.",
                otherRuleSets = "BCA/CSI 1-29 and its definition of a push shot, plus 1-18 (a lifting, sideways or brushing motion is an illegal stroke); its applied ruling for 1-20 says a push can still occur with a frozen cue ball. The APA Fouls page lists no push-shot foul (only the double hit, item h).",
                wpaRules = "3.8; 1.6 (moving the cue ball in hand with the tip is allowed but not with a forward stroke); 5.4 / 6.4 (the push out, a different thing); 4.9 / 5.7 / 6.9.",
            ),
            keywords = listOf(
                "push", "push shot", "pushing the cue ball", "tip stays on the ball", "shove", "double hit",
                "push out",
            ),
            officialSourceTitle = WPA_SOURCE_TITLE,
            officialSourceUrl = WPA_SOURCE_URL,
            lastCheckedDate = FOULS_CHECKED,
            exampleScenario = "With the cue ball frozen to the 7, you drag the cue through slowly and the tip rides along the cue ball into the 7 instead of a crisp strike: a push shot foul.",
        ),
        RuleEntry(
            id = "pool-foul-balls-moving",
            game = RulesGame.ALL_POOL,
            category = FOULS_CATEGORY,
            title = "Shooting while a ball is still moving or spinning",
            summary = "It is a foul to start a shot while any ball in play is moving or spinning.",
            plainAnswer = foulAnswer(
                answer = "You may not strike the cue ball while any ball in play is still rolling or spinning, including the cue ball spinning in place or an object ball creeping to a stop. A shot only ends when every ball has stopped moving and spinning, so wait for that before you play. A ball that merely settles slightly after it stopped is a normal hazard and you are not penalised for it. A ball resting at a pocket edge that stays still for five seconds after the shot is not counted as pocketed if it falls later, and play is suspended during those five seconds.",
                otherRuleSets = "BCA/CSI 1-26 (any ball in motion; a spinning ball is in motion) and 1-49 (settling). No shooting-while-moving foul was found among the APA fouls listed on its Fouls page (items a to k), which also says that only the listed fouls give ball in hand.",
                wpaRules = "3.9, 2.19 (a shot ends when all balls have stopped moving and spinning), 1.8 (balls settling), 2.2 (five-second rule at a pocket edge); 4.9 / 5.7 / 6.9.",
            ),
            keywords = listOf(
                "ball still moving", "ball still rolling", "ball spinning", "moving ball", "shot too early",
                "shooting early", "balls not stopped", "ball still moving foul", "hit while moving", "settling",
            ),
            officialSourceTitle = WPA_SOURCE_TITLE,
            officialSourceUrl = WPA_SOURCE_URL,
            lastCheckedDate = FOULS_CHECKED,
            exampleScenario = "Your opponent's shot leaves the 8 spinning slowly at the pocket mouth; you step in and shoot before it stops, which is a foul even if the cue ball does not go near it.",
        ),
        RuleEntry(
            id = "pool-foul-no-foot-on-floor",
            game = RulesGame.ALL_POOL,
            category = FOULS_CATEGORY,
            title = "No foot on the floor",
            summary = "At the instant the tip hits the cue ball, at least one of your feet must be touching the floor.",
            plainAnswer = foulAnswer(
                answer = "If neither foot is touching the floor at the moment the tip contacts the cue ball, the shot is a foul. Only that instant matters, and one foot on the floor is enough. This is the rule that decides long-reach shots played with a bridge or while leaning across the table.",
                otherRuleSets = "BCA/CSI 1-25 is the same and adds that normal footwear must be worn. APA One Foot On The Floor asks for a foot on the floor only when a bridge is available and calls a breach a sportsmanship matter, not a ball-in-hand foul.",
                wpaRules = "3.4; 4.9 / 5.7 / 6.9.",
            ),
            keywords = listOf(
                "feet", "foot", "foot on the floor", "both feet off the floor", "feet off the ground",
                "lifting a foot", "leaning on the table", "reaching", "stretch shot",
            ),
            officialSourceTitle = WPA_SOURCE_TITLE,
            officialSourceUrl = WPA_SOURCE_URL,
            lastCheckedDate = FOULS_CHECKED,
            exampleScenario = "On a long reach you hop onto the rail with both feet off the floor as you stroke: a foul. Keeping one toe on the floor makes the shot legal.",
        ),
        RuleEntry(
            id = "pool-foul-jump-scoop",
            game = RulesGame.ALL_POOL,
            category = FOULS_CATEGORY,
            title = "Jump shots and scooping under the cue ball",
            summary = "A jump shot must drive the cue ball down into the cloth; scooping under it is treated as a miscue, and a deliberate miscue is unsportsmanlike.",
            plainAnswer = foulAnswer(
                answer = "WPA rules allow a jump shot, but a legal one is played by raising the cue stick and driving the cue ball down into the playing surface so that it rebounds. A scoop, where the tip hits the cloth and the cue ball at the same time and lifts the ball, is treated like a miscue, and an unintentional miscue that makes the cue ball leave the cloth is treated like a legal jump. Deliberately miscuing to get over a ball is unsportsmanlike conduct, and a cue ball that jumps off the table is a scratch foul. Whether a jump is legal depends on how it is made and what the shooter intended, so the referee decides.",
                otherRuleSets = "This is a real difference. BCA/CSI 1-34-1: jump shots are legal, but intentionally digging under or scooping the cue ball is a foul, and an unintentional one is a miscue and not a foul. APA Fouls item e: intentionally scooping the cue ball over another ball is a ball-in-hand foul.",
                wpaRules = "2.9 (jump shot), 2.11 (miscue; scoop shot), 3.16(c) (intentional miscue), 3.1 (cue ball off the table), 3.6 (touching an object ball while jumping). WPA has no separate illegal-jump foul number for 8-, 9- or 10-ball, so this answer is assembled from these rules.",
            ),
            keywords = listOf(
                "jump", "jump shot", "scoop", "scooping", "scoop under the ball", "digging under", "miscue",
                "jumped the cue ball", "illegal jump", "jumping over a ball", "massé",
            ),
            officialSourceTitle = WPA_SOURCE_TITLE,
            officialSourceUrl = WPA_SOURCE_URL,
            lastCheckedDate = FOULS_CHECKED,
            exampleScenario = "The cue ball is snookered behind the 9. Stabbing down and having it hop over is a legal jump; sliding the tip under the ball to scoop it over on purpose is not.",
        ),
        RuleEntry(
            id = "pool-foul-bih-placement",
            game = RulesGame.ALL_POOL,
            category = FOULS_CATEGORY,
            title = "Ball-in-hand placement fouls",
            summary = "With ball in hand you may place and adjust the cue ball freely, but you must not stroke it, disturb other balls, or break the head-string limits where they apply.",
            plainAnswer = foulAnswer(
                answer = "With ball in hand you may place the cue ball anywhere on the playing surface and keep adjusting it until you shoot, by hand or with any part of the cue including the tip, but not with a forward stroke motion. Touching or moving any other ball while you place the cue ball is a touched-ball foul. Where placement is limited to the area above the head string, as on the break, it is a foul to play the cue ball from on or below the string. In 8-Ball it is also a foul if, with the cue ball in hand above the head string, the first ball it touches is above the string and it has not first crossed the string (this also applies after a break foul when the incoming player takes ball in hand above the head string). In 9-Ball and 10-Ball, WPA lists only the play-from-on-or-below-the-head-string rule (3.10), not the crossing rule (3.11).",
                otherRuleSets = "BCA/CSI 1-38: you may place with hand or cue tip, but any motion that would be a legal stroke is a shot and must be legal (1-38-1); it is a foul to touch or disturb an object ball with the cue ball or with your hand (up to the wrist) while placing it (1-38-4); 1-36 covers kitchen ball in hand. APA Fouls item k: touching another ball while placing or adjusting the cue ball is a ball-in-hand foul; APA also asks you to confirm the foul with your opponent before touching the cue ball, and after an 8-ball break foul the ball in hand is behind the head string.",
                wpaRules = "1.6 (cue-ball in hand), 3.10 (bad cue-ball placement), 3.11 (bad play from above the head string; listed for 8-ball only), 3.6 (touched ball), 4.3(g)(h) (8-ball break fouls give ball in hand above the head string as an option). The statement about touching an object ball while placing is read from 3.6; WPA has no sentence that says it in those words.",
            ),
            keywords = listOf(
                "ball in hand", "placing the cue ball", "touched a ball while placing",
                "cue ball hit another ball while placing", "kitchen", "head string", "behind the head string",
                "tip to move the cue ball", "foul",
            ),
            officialSourceTitle = WPA_SOURCE_TITLE,
            officialSourceUrl = WPA_SOURCE_URL,
            lastCheckedDate = FOULS_CHECKED,
            exampleScenario = "Placing the cue ball by hand after your opponent's foul, your wrist knocks the 3: that is a touched-ball foul. After a break foul in 8-Ball with kitchen ball in hand, you must not shoot from on the string.",
        ),
        RuleEntry(
            id = "pool-foul-out-of-turn",
            game = RulesGame.ALL_POOL,
            category = FOULS_CATEGORY,
            title = "Playing out of turn",
            summary = "Shooting when it is not your turn is a standard foul if it was a mistake.",
            plainAnswer = foulAnswer(
                answer = "Playing out of turn by mistake is a standard foul, and the balls are normally played from the position the mistaken shot left. If a player does it on purpose, it is unsportsmanlike conduct. Like every foul, it has to be called before the next shot begins, or it is treated as never having happened.",
                otherRuleSets = "BCA/CSI has no general out-of-turn foul in the singles rules read; it appears for Scotch Doubles (Rule 9-2-1). APA Fouls lists shooting out of rotation only for doubles.",
                wpaRules = "3.12; the introduction to section 3 (fouls must be called before the next shot); 4.9 / 5.7 / 6.9; 3.16.",
            ),
            keywords = listOf(
                "out of turn", "shot out of turn", "wrong player", "wrong turn", "my turn", "played twice",
                "took the shot by mistake", "foul",
            ),
            officialSourceTitle = WPA_SOURCE_TITLE,
            officialSourceUrl = WPA_SOURCE_URL,
            lastCheckedDate = FOULS_CHECKED,
            exampleScenario = "Your opponent missed and you both lost track; you pick up the cue and shoot at the 1-ball anyway when it was their turn. It is a foul, and the table is played from where your shot left it.",
        ),
        RuleEntry(
            id = "pool-foul-ball-off-table",
            game = RulesGame.ALL_POOL,
            category = FOULS_CATEGORY,
            title = "Driving an object ball off the table",
            summary = "Driving any object ball off the table is a foul; in WPA rules only the game-winning ball is put back.",
            plainAnswer = foulAnswer(
                answer = "A ball is off the table if it comes to rest anywhere except the playing surface or a pocket, or if it would have left but was stopped by something like a light, a piece of chalk or a person. A ball that touches the top of the rail and then returns to the cloth or drops into a pocket is not off the table. Driving an object ball off the table is a standard foul, so your opponent gets ball in hand. In 8-Ball a ball that leaves the table stays off, and driving the 8-ball off loses the rack (except on the break, where it is spotted). In 9-Ball only the 9-ball is spotted, and in 10-Ball only the 10-ball; any other jumped ball stays off.",
                otherRuleSets = "BCA/CSI 1-28 (jumping any ball is a foul), 2-10(b), 3-5-1(c) and 4-5-1(b)(c) match WPA on what is spotted. APA Balls On The Floor spots object balls knocked off the table (on the foot spot) instead of leaving them off, loses the game for jumping the 8-ball, and mentions no ball in hand there.",
                wpaRules = "3.5, 2.6, 4.7 and 4.8(d) and 4.3(g) (8-ball), 5.6 and 5.7 (9-ball), 6.8 and 6.9 (10-ball).",
            ),
            keywords = listOf(
                "ball off the table", "jumped ball", "ball on the floor", "ball flew off", "ball left the table",
                "jumped off the table", "foul",
            ),
            officialSourceTitle = WPA_SOURCE_TITLE,
            officialSourceUrl = WPA_SOURCE_URL,
            lastCheckedDate = FOULS_CHECKED,
            exampleScenario = "On a hard shot the 4 jumps over the rail and lands on the floor: foul, the 4 stays off the table, and your opponent has ball in hand.",
        ),
        RuleEntry(
            id = "pool-foul-penalty",
            game = RulesGame.ALL_POOL,
            category = FOULS_CATEGORY,
            title = "What happens after a foul",
            summary = "After a standard foul play passes to your opponent with the cue ball in hand anywhere on the table.",
            plainAnswer = foulAnswer(
                answer = "After a standard foul play passes to the opponent, who may place the cue ball anywhere on the playing surface. If several fouls happen on one shot, only the most serious one counts. A foul has to be called before the next shot begins, otherwise it is treated as if it never happened. If the referee cannot tell whether you fouled, the shot is treated as legal. A few fouls are serious and cost the whole rack instead (for example pocketing the 8-ball on a foul in 8-Ball, or three fouls in a row in 9-Ball and 10-Ball). A foul on the 8-Ball break lets the incoming player either accept the table or take ball in hand above the head string. A foul on the 9-Ball or 10-Ball break, such as no ball pocketed and fewer than four balls reaching a cushion, also gives ball in hand anywhere.",
                otherRuleSets = "BCA/CSI 1-21 (the inning ends and the opponent gets ball in hand), 1-23 (only a player or referee may call a foul; uncalled before the next stroke means it did not occur) and 1-24 (most severe only); on a legal break a foul gives ball in hand anywhere in 8-ball (2-3-4). APA Fouls: ball in hand anywhere, except a scratch on the 8-ball break (behind the head string); only a player or Team Captain may call it, and it must be called before the next shot.",
                wpaRules = "4.9, 5.7, 6.9 (standard fouls: ball in hand anywhere), 1.6, the introduction to section 3 (most serious foul only; call before next shot), Regulation 25 (referee uncertainty), 4.8 / 4.10 (8-ball serious fouls), 5.8 / 6.10 (three fouls), 4.3(g)(h) (8-ball break fouls), 5.3(b) and 6.3(b) (break needs four balls to a cushion, else a foul).",
            ),
            keywords = listOf(
                "foul", "what happens after a foul", "ball in hand", "bih", "penalty", "serious foul",
                "loss of rack", "foul not called", "ref cannot tell",
            ),
            officialSourceTitle = WPA_SOURCE_TITLE,
            officialSourceUrl = WPA_SOURCE_URL,
            lastCheckedDate = FOULS_CHECKED,
            exampleScenario = "You hit the wrong ball first and no one says anything; the next shot starts, and the foul can no longer be called. If it is called straight away, your opponent takes ball in hand.",
        ),
        RuleEntry(
            id = "pool-foul-other",
            game = RulesGame.ALL_POOL,
            category = FOULS_CATEGORY,
            title = "Slow play, rack template and unsportsmanlike conduct",
            summary = "Three further WPA fouls matter mostly in refereed matches: slow play, a ball touching a rack template left on the rail, and unsportsmanlike conduct.",
            plainAnswer = foulAnswer(
                answer = "A referee who thinks you are playing too slowly may put both players on a shot clock, and running out of time is a standard foul. If a ball rack template is lying on a rail and a ball touches it, that is a foul too. Unsportsmanlike conduct means intentional behaviour that disrupts fair play, for example distracting your opponent, moving balls other than by a shot, intentionally miscuing, carrying on after a foul is called, marking the table or delaying the game, and the referee chooses the penalty, up to loss of the rack or the match.",
                otherRuleSets = "BCA/CSI 1-15 (shot clock procedure, 45 seconds after a warning), 1-39 (marking the table is a foul) and 1-40 (deliberate fouls). Not read in APA.",
                wpaRules = "3.14, 3.15, 3.16 (a) to (h), Regulation 18 (recommended 35 seconds per shot when a clock is used).",
            ),
            keywords = listOf(
                "slow play", "shot clock", "rack template", "unsportsmanlike", "unsportsmanlike conduct",
                "distracting", "marking the table", "delay of game", "deliberate foul",
            ),
            officialSourceTitle = WPA_SOURCE_TITLE,
            officialSourceUrl = WPA_SOURCE_URL,
            lastCheckedDate = FOULS_CHECKED,
            exampleScenario = "In a refereed match, the shot clock runs out before you shoot: a standard foul and ball in hand for your opponent.",
        ),

        // ── Snooker ─────────────────────────────────────────────────────────────────────────────
        RuleEntry(
            id = "snooker-ball-values-and-order",
            game = RulesGame.SNOOKER,
            category = "Scoring & Order",
            title = "Snooker ball values and red-then-colour potting order",
            summary = "Reds score 1; colours score Yellow 2, Green 3, Brown 4, Blue 5, Pink 6, Black 7 and are potted in order after reds.",
            plainAnswer = "Each red ball is worth 1 point, and the six colours follow ascending point values: Yellow = 2, Green = 3, Brown = 4, Blue = 5, Pink = 6, and Black = 7. While any red remains on the table, the striker alternates potting a red and then any nominated colour (which is respotted onto its designated spot after being potted). Once the final red and its accompanying colour are completed, the remaining colours must be potted strictly in ascending order from Yellow (2) through Black (7) without being respotted.",
            keywords = listOf("snooker", "ball values", "colour order", "color order", "red", "yellow", "green", "brown", "blue", "pink", "black", "respot"),
            officialSourceTitle = WPBSA_SOURCE_TITLE,
            officialSourceUrl = WPBSA_SOURCE_URL,
            lastCheckedDate = LAST_CHECKED,
            exampleScenario = "With two Reds remaining, you pot a Red (1 pt), nominate and pot the Black (7 pts, re-spotted), pot the last Red (1 pt), and pot the Pink (6 pts, re-spotted). Now all 6 colours stay off the table as you clear them in exact order: Yellow (2) -> Green (3) -> Brown (4) -> Blue (5) -> Pink (6) -> Black (7).",
        ),
        RuleEntry(
            id = "snooker-foul-penalties",
            game = RulesGame.SNOOKER,
            category = "Fouls",
            title = "Snooker foul penalty points (4 to 7)",
            summary = "Fouls award the opponent at least 4 points, or up to 7 points if a higher-value colour is involved.",
            plainAnswer = "When a striker commits a foul—such as potting the cue ball (in-off scratch), hitting a ball that is not on first, missing all balls, or potting a ball not on—their break ends immediately and penalty points go to the opponent. The penalty is 4 points minimum, or the point value of the ball on, the ball struck first, or any ball illegally potted, whichever is highest (5 for Blue, 6 for Pink, 7 for Black).",
            keywords = listOf("snooker", "foul", "penalty points", "in-off", "scratch", "cue ball in pocket", "miss"),
            officialSourceTitle = WPBSA_SOURCE_TITLE,
            officialSourceUrl = WPBSA_SOURCE_URL,
            lastCheckedDate = LAST_CHECKED,
            exampleScenario = "You are on a Red (1 pt) and play a thin safety that clips the Blue (5 pts) first instead of the Red: your turn ends and your opponent scores 5 penalty points (exceeding the 4-point minimum). If you had clipped the Black (7 pts) first or potted it illegally, the penalty would be 7 points.",
        ),
        RuleEntry(
            id = "snooker-free-ball",
            game = RulesGame.SNOOKER,
            category = "Fouls",
            title = "Free ball after a snooker foul",
            summary = "If a foul leaves the incoming player snookered on all balls on, they may nominate any other ball as a free ball.",
            plainAnswer = "When a player commits a foul and the cue ball comes to rest snookered—meaning a non-on ball prevents the striker from seeing both extreme outer edges of every legal ball on along a straight line—the referee announces a free ball. The incoming player may then nominate any other ball to play as the ball on for that single stroke. If potted, it scores the point value of the actual ball on and is returned to its spot on the table.",
            keywords = listOf("free ball", "freeball", "nominated ball", "snookered", "snooker", "foul", "respot"),
            officialSourceTitle = WPBSA_SOURCE_TITLE,
            officialSourceUrl = WPBSA_SOURCE_URL,
            lastCheckedDate = LAST_CHECKED,
            exampleScenario = "After your opponent fouls on a Red, the cue ball stops tucked behind the Brown so neither outer edge of any Red is visible on a straight line. The referee calls a free ball: you nominate the Blue, pot it for 1 point (Red's value), Blue is re-spotted, and you stay at the table on a colour.",
        ),
    )
}
