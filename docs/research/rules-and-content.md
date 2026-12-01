# Rules and content

Planned content for the rules and FAQ section, the tutorials and the extra tools, and where it comes from.

## Rule sets

| Game | Primary source | Variants to cover |
|---|---|---|
| 8-ball | WPA World Standardized Rules | League rules (such as APA and BCAPL), common bar rules, UK eight-ball (blackball) |
| 9-ball | WPA World Standardized Rules | Three-foul rule, push-out, winner breaks or alternate break |
| 10-ball | WPA World Standardized Rules | Call-shot details |
| Snooker | WPBSA Official Rules of the Games of Snooker and English Billiards | – |

Rules change. Every entry records its source document, the version or date of that document, and when it was last checked.

## Rule sets: WPA, APA and CSI

Runout follows the WPA rules everywhere today. This section records where the APA and CSI (BCA) rules differ in what Runout models or will model, so that a per-game choice of WPA, APA or CSI can be built from it. WPA stays the default and the frame of reference: each row gives the WPA rule first and the others as differences from it.

### Sources and how the rule numbers are cited

| Set | Document read (2026-11-30) | How rules are cited here |
|---|---|---|
| WPA | World Pool-Billiard Association, *Rules of Play* and *Playing Regulations*, effective 2026-10-21 (the current edition, linked from wpapool.com/rules). The 2025-09-15 edition, which the Rules entries cite, was read as well: every rule cited below reads the same in both, apart from wording ("athlete" for "player", and in 3.11 "below or on" the head string where 2025 said "in front of or on"). | `WPA 3.3` is Rules of Play rule 3.3; `WPA Reg 16` is Playing Regulation 16 |
| CSI | CueSports International, *Official Rules* "used by the BCAPL and the USAPL" (cover: effective June 1, 2023; file `official_rules_of_csi__08122025.pdf`). Runout's "BCA" means this rulebook. The Billiard Congress of America's own rulebook was not read. | `CSI 1-19-2` is General Rule 1-19, paragraph 2; `CSI 2-3` is 8-ball Rule 2-3 |
| APA | American Poolplayers Association, Game Rules (rules.poolplayers.com), checked against the *Game Rules Booklet* (English, copyright 2026). The site shows two league-year versions of some pages, 2023/24 to 2025/26 and 2026/27 to 2028/29; the 2026 booklet matches the second. APA has **no rule numbers**, so rows cite the page title and the item letter. | `APA Fouls (c)` is item c on the Fouls page (Team Manual pp. 53 to 55) |

Two facts about the sets shape everything below:

- **APA is a league format, not a rulebook for every game.** The pages read cover 8-ball and 9-ball only; APA has no 10-ball. Its 9-ball is a points race (balls 1 to 8 count one point each, the 9-ball two, with a points target set by skill level), not a race to a number of racks.
- **APA's foul list is closed.** The Fouls page says the fouls it lists (items a to k) are the only fouls that give ball in hand, and every other violation is a sportsmanship matter for league management. So several WPA and CSI fouls are not fouls under APA.

Not read: the Blackball and snooker rules (outside this comparison), 14.1 and One Pocket, APA's Masters format beyond what the pages above say, the APA handicap charts, and the APA Team Manual PDF (the web pages and the Game Rules Booklet were read instead).

### Legal shot, cushion rule and frozen balls

| Rule | WPA | APA | CSI | What Runout changes per set |
|---|---|---|---|---|
| Legal shot: first contact, then a pot or a cushion | 2.19, 3.2, 3.3: the first ball hit must be a legal target; then a ball is pocketed or a ball (cue ball included) is driven to a rail. A simultaneous hit on a legal and an illegal ball counts as legal | `APA Fouls (b)`, `(c)`, `(j)`: the same two tests. Close Hits: an unclear first contact is called for the shooter | 1-19-1: the same two tests. A simultaneous hit on a legal and an illegal ball is legal | Nothing: the test is the same in all three. What counts as a cushion differs (next row) |
| A ball frozen to a cushion counts as reaching it | 2.7: a ball touching a rail at the start counts only if it leaves the rail and returns, to the same rail or another. Assumed not frozen unless the referee, the shooter or the opponent declares it (also Reg 26) | Frozen Balls, `APA Fouls (d)`: after hitting a frozen ball, the cue ball to any rail, or the frozen ball to another rail or a pocket, or via another ball. On a simultaneous hit of the ball and its rail, the cue ball must go to another rail. The ball must be declared frozen and verified by shooter and opponent | 1-19-2, 1-19-4, 1-19-5: a frozen object ball must leave and then touch a different cushion, or touch another object ball before returning to its own. It must be declared before the shooter is down. Hitting a frozen ball is not hitting its cushion. The cue ball or any other ball reaching any cushion still satisfies 1-19-1 | The one place where the engine's pass or fail changes: under WPA a ball that leaves and returns to the same rail counts; under APA and CSI it must reach another rail. The engine needs "frozen to a cushion at the start" on a ball and a per-set test of which balls count. As read, `StrokeSampler.reachesCushion` counts any later path point at a cushion without knowing the ball started there, so for a frozen ball that slides along its rail it is looser than all three sets |
| Cue ball frozen to an object ball | 3.7: shooting toward or partly into a frozen legal target is legal and counts as contact; playing away is not contact. Assumed not frozen unless the referee or opponent declares it | Frozen Balls: the same for the shooter's own (8-ball) or lowest (9-ball) ball. Toward or into the opponent's or a non-lowest frozen ball is a foul. After shooting away, the cue ball must come back (9-ball) or may hit another ball of the shooter's group (8-ball) | 1-20: shooting toward a frozen legal ball with a legal stroke is legal; shooting away is not contact. Declared immediately before the shot | The same outcome in practice (a legal target is hit, a wrong ball is a foul). A change only if the planner models a frozen cue ball |

### Fouls and what each costs

| Rule | WPA | APA | CSI | What Runout changes per set |
|---|---|---|---|---|
| Standard foul penalty | 4.9, 5.7, 6.9: the turn passes and the incoming player has ball in hand anywhere on the playing surface (1.6). Several fouls on a shot: the most serious counts (section 3). Called before the next shot starts | Fouls: ball in hand for the opponent, except as shown for breaks. Only the player or Team Captain may call it, before the next shot | 1-21, 1-23, 1-24: inning ends, ball in hand; only a player or a referee calls it, before the next stroke; the most severe foul only | Nothing in the general case. The break cases are in their own table |
| Scratch, cue ball off the table | 3.1, 2.2, 2.6 | `APA Fouls (a)` | 1-27 | Nothing |
| Wrong ball first | 3.2 | `APA Fouls (b)`, `(j)` (the cue ball touching no object ball); Shooting The Wrong Balls: the foul happens at the hit, pot or not | 1-19-1 | Nothing |
| No cushion after contact | 3.3 | `APA Fouls (c)` | 1-19-1 | Frozen balls only (previous table) |
| Object ball driven off the table | 3.5: a foul. Only the game ball is put back (8-ball only on the break, 4.7; the 9-ball, 5.5 and 5.6; the 10-ball, 6.8); other balls stay off | Balls On The Floor: any object ball knocked off is spotted on the foot spot, in 9-ball at once and in 8-ball when the shooter's turn ends. The page names no foul and no ball in hand, and a jumped 8-ball loses the game | 1-28: a foul. Jumped balls other than the game ball are not returned; the 8-ball is spotted only on the break (2-3-5, 2-10-b) | A per-set rule for what is put back and whether ball in hand follows. Under APA the Played chip "Ball off the table" would respot the ball and give no ball in hand |
| Touching or moving a ball | 3.6: any accidental touch of any ball is a standard foul; deliberate is 3.16 | Accidentally Moved Balls, `APA Fouls (g)`, `(i)`: not a foul unless the moved ball touches the cue ball; the opponent replaces it. Touching the cue ball outside ball in hand is a foul | 1-33: moving a single stationary object ball is not a foul unless it affects the shot (the 7-inch circle rule); the opponent may restore it. Touching the cue ball, more than one ball or a moving ball is a foul (1-33-7) | The Played "Other" chip and its Rules text differ: under APA and CSI a nudged ball is usually no foul. Ball in hand follows only where the set says foul |
| Double hit | 3.7 | `APA Fouls (h)` | 1-30 | Nothing |
| Push shot | 3.8: a foul | Glossary (Push Shot): not a foul; repeated pushing can be a sportsmanship matter | 1-29: a foul; 1-18 (an illegal stroke) | A foul under WPA and CSI only. Under APA the Played "Other" description must not list it |
| Shooting while a ball moves or spins | 3.9 | Not among `APA Fouls (a)` to `(k)` | 1-26 (a spinning ball is in motion) | Not a foul under APA |
| No foot on the floor | 3.4 | One Foot On The Floor: not a foul, a sportsmanship matter | 1-25 (normal footwear too) | Not a foul under APA |
| Playing out of turn | 3.12 | Doubles only (`APA Fouls`) | Not in the singles rules; Scotch Doubles 9-2 | Rules text only |
| Placing the cue ball, touching a ball | 1.6, 3.6 | `APA Fouls (k)`: touching another ball while placing or adjusting the cue ball | 1-38-4: touching an object ball with the cue ball or the hand (to the wrist) while placing | Rules text; the same result in all three |
| Slow play, rack template, conduct | 3.14, 3.15, 3.16; Reg 18 | Sportsmanship, handled by league management | 1-15, 1-39, 1-40, 1-45 | See the shot clock row |
| Shot clock (the scorekeeper) | Reg 18: recommended 35 s, a warning at 10 s, one 25 s extension a rack, at most 60 s after the opening shot; running out is a standard foul | No shot clock on the pages read | 1-15: 45 s after a referee's warning, a 10 s warning, one 45 s extension a rack (two if both players are on the hill), not on the first shot after the break | `ShotClockConfig` per set. The app's extension is 30 s (`extensionBonusSeconds`); WPA Reg 18 says 25 s |
| Jump and massé shots | 2.9, 2.11, 3.16(c): a legal jump drives the cue ball down into the cloth. A scoop is treated as a miscue, and an unintentional miscue that lifts the ball counts as a legal jump. An intentional miscue is unsportsmanlike conduct. There is no separate jump-foul rule for 8-, 9- and 10-ball | `APA Fouls (e)`: intentionally scooping the cue ball over a ball is a foul. A regular shooting cue may be used for jump and massé shots; jump cues are for Masters only (General Rules, Equipment) | 1-34-1: jump and massé shots are legal; intentionally digging under or scooping is a foul, unintentional is a miscue. 1-34-2: a jumped-over illegal ball that moves is a foul, and 1-33 does not apply to it | Rules text. Nothing in the engine, because a plan cannot show intent. If the planner proposes a jump, the note differs: APA league play needs a regular cue |

### Ball in hand and where it is placed

| Rule | WPA | APA | CSI | What Runout changes per set |
|---|---|---|---|---|
| After a standard foul | 1.6: anywhere on the playing surface; hand or any part of the cue except a forward stroke | Fouls: anywhere; may adjust again with hand or cue; confirm the foul with the opponent before touching the cue ball | 1-21-2, 1-38 and the definition: anywhere; any motion that would be a legal stroke counts as the shot (1-38-1) | Nothing |
| Foul on the 8-ball break | 4.3(g), (h): the incoming player chooses to accept the table or take ball in hand above the head string | After The Break (8-ball a) and Fouls: ball in hand behind the head string, contact with an object ball outside the string. The 2026/27 to 2028/29 page covers any foul on a legal break; the 2023/24 to 2025/26 page says a scratch | 2-3-4: ball in hand anywhere. An illegal break, with or without a foul, gives the re-rack options instead (2-3-3) | `FoulRules.ballInHandArea` needs the situation, not only the set: break or not, game, and WPA's accept option |
| Foul on the 9-ball or 10-ball break | 5.3(b), 6.3(b), 5.7, 6.9: a foul, ball in hand anywhere | After The Break (9-ball a): anywhere | 3-3-1, 4-3-1 with 1-21: anywhere | Nothing |
| Shooting from behind the head string | 3.10: playing from on or below the string is a foul. 3.11 (listed in 4.9, so 8-ball only): the first ball touched above the string is a foul unless the cue ball crossed it first. 1.6: when every legal ball is above the string, the nearest may be spotted | Breaking, After The Break: the cue ball must be behind the string (dead centre counts as out); the shot must contact an object ball outside the string; an object ball dead centre on the string is playable | 1-36: the first ball hit behind the string is a foul unless the cue ball first passes the string and touches a cushion below it; the first cushion hit cannot be behind the string; placing outside the kitchen and shooting is a foul | The foul check on a head-string placement differs in detail (CSI also needs the cushion below the string). Only matters if the app checks a kitchen shot |
| Respot position | 1.5: on the long string at the foot spot, else as close as possible below it, touching a blocking ball where possible, never touching the cue ball | Balls On The Floor, After The Break: the foot spot, else directly behind it, spotted balls frozen to one another | 1-46: on the long string at the foot spot, else below, frozen to blocking balls; as close to the cue ball as possible without being frozen to it | Nothing: `FoulRules.gameBallRespot` already puts the ball on the foot spot or behind it |

### The break

| Rule | WPA | APA | CSI | What Runout changes per set |
|---|---|---|---|---|
| Legal 8-ball break | 4.3(a) to (d): cue ball in hand above the head string; no ball called; no first-contact rule; a ball pocketed without a foul, or at least four object balls to a rail, else an illegal break: the incoming player accepts the table, re-racks and breaks, or re-racks and has the offender break again | Breaking: behind the head string; four object balls to a rail or a ball pocketed; the cue ball may not touch a rail before the rack; missing the head or second-row ball is not a foul. An illegal break is re-racked and broken by the same player, or by the opponent if it scratches. Soft breaking is not allowed | 2-3: four balls to a cushion or a legal pot, else an illegal break: the opponent re-racks and breaks or makes you break again, with or without a foul. No accept option. A soft break must be announced | Rules text, and the break flow if the app ever models the break. The options after an illegal break differ in all three |
| Legal 9-ball break | 5.3(a) to (c) and Reg 16 (the three-ball rule): four object balls to a rail, else a foul; and at least three object balls pocketed or across the head string, else an illegal break, where the incoming player accepts or hands the shot back (no push-out after an accepted table) | Breaking, After The Break (9-ball): the 1-ball struck first (not a foul if missed); four object balls to a rail or a ball pocketed. No three-ball rule | 3-3-1: the cue ball must touch the 1-ball before any other ball or cushion, else a foul; a legal pot or four balls to a cushion, else a foul. No three-ball rule | The three-ball rule is WPA-only. CSI also makes a cushion before the 1-ball a foul |
| Legal 10-ball break | 6.3: four object balls to a rail, else a foul. No three-ball rule | Not an APA format | 4-3-1: as 9-ball | Rules text |
| 8-ball pocketed on the break | 4.3(e), (f): without a foul the breaker spots it and accepts the table, or re-breaks. With a foul the opponent re-spots it and takes ball in hand above the head string, or re-breaks. Not a loss | After The Break (8-ball b): a win, unless the shooter fouls the cue ball, which is a loss | 2-4: as WPA, except that after a foul the opponent takes ball in hand anywhere | Neither engine nor Played may lose the rack on a break 8 under WPA and CSI, and APA awards the win. `FoulRules.losesRack` has no break input |
| 9-ball or 10-ball pocketed on the break | 5.5, 5.6 (a 9-ball on a break that fails the three-ball rule is spotted, Reg 16(5)); 6.8 (the 10-ball is spotted) | After The Break (9-ball b): a win unless the shooter scratches, then it is spotted | 3-3-3: a win unless a foul, then spotted; 4-3-3: the 10-ball is spotted and the inning continues | Per-set respot rule: the same on a foul, different on a clean break pot |
| Group after the 8-ball break | 4.3(c), 4.4: the table stays open after the break, whatever drops | After The Break (8-ball c, d): balls of one category pocketed on the break become the shooter's group; both categories pocketed leaves the table open | 2-5, 2-6: the table is always open on the shot after the break | `GameRulesState.eightBallGroup` after a break: open under WPA and CSI, assigned under APA |

### Call shot and the uncalled pot

| Rule | WPA | APA | CSI | What Runout changes per set |
|---|---|---|---|---|
| Which shots are called | 1.7, 4.6 (8-ball) and 6.5 (10-ball): every shot but the break, ball and pocket, one ball, not needed when obvious. 9-ball: no call | Pocketed Balls, General Description: only the 8-ball's pocket is marked, with a marker. No other call, in 8-ball or 9-ball | 1-16: 8-ball and 10-ball, ball and pocket, not for obvious shots; a non-obvious shot must always be called. 9-ball: no call | A called pocket is a WPA and CSI idea for 8-ball and 10-ball. Under APA the plan's pot needs no call except on the 8 |
| Safety call | 1.7, 2.16, 4.6: 8-ball only; none in 10-ball (6.5) | Defensive Shots (General Rules): a defensive shot is marked for the handicap and changes no rule | 1-17, 2-8: 8-ball and 14.1 only | Rules text |
| An uncalled or wrong pot | 4.5, 4.6: in 8-ball, play passes with no foul and the ball stays down. 6.6, 6.8: in 10-ball the opponent chooses who shoots next, and the 10-ball is spotted | Combination Shots, General Description: an own-group ball pocketed counts and the turn continues; only an opponent's ball alone ends the turn | 1-16-7, 2-10-e, 4-7, 4-8: the inning ends and the opponent accepts the table (in 10-ball the opponent may make you shoot again); an uncalled 8-ball on a non-obvious shot loses | Played needs a "dropped, but not as called" outcome with a per-set result: the turn ends (WPA and CSI 8-ball), the opponent chooses (10-ball), or the turn continues (APA 8-ball) |
| Game-ball win in 10-ball | 6, 6.7, 6.8: the 10-ball wins only when it is the only object ball on the table; at any other time it is spotted | Not an APA format | 4-1, 4-5: the 10-ball is the game-winning ball and wins on any legal called shot after the break; the text has no "last ball" condition | A possible difference for a called combination onto the 10 while other balls remain. The CSI text was read as written and no applied ruling on it was found |

### 8-ball loss conditions

| Case | WPA | APA | CSI | What Runout changes per set |
|---|---|---|---|---|
| 8-ball pocketed before the group is cleared | 4.8(b) | How To Win A Game (8-ball b) | 2-10-a, 2-7-1 | Nothing |
| 8-ball in the wrong or an uncalled pocket | 4.8(c) | (c), and (d) if the pocket is not marked | 2-10-a with the definition of an illegally pocketed ball | Nothing |
| 8-ball pocketed on a foul (scratch, wrong first ball and so on) | 4.8(a) | (e), (g), and the 8-ball line of Fouls | 2-10-a with the definition that a ball pocketed on a foul is illegally pocketed; 2-10-f for a disturbed-ball foul | Nothing |
| 8-ball driven off the table | 4.8(d) | (b) | 2-10-b | Nothing, apart from the break |
| 8-ball on the same shot as the last group ball | Not stated in the rule text; it follows from 4.8(b) read with 1.7 (one called ball) | Note 2: a loss | 2-10-c: a loss | A double pot that ends on the 8 is a loss in all three |
| Missing the 8-ball altogether, or a foul without pocketing it | A standard foul only (4.9) | Note 1: a foul, not a win | 2-9-2: a foul, not a loss | Nothing |

### The three-foul rule

| Rule | WPA | APA | CSI | What Runout changes per set |
|---|---|---|---|---|
| Where it applies | 3.13, 5.8, 6.10: 9-ball and 10-ball, three fouls in one rack with no legal shot between; loss of the rack. 8-ball has no such rule | No consecutive-foul rule on any APA Game Rules or General Rules page read | 1-22, 3-6, 4-9: 9-ball, 10-ball, 14.1 and One Pocket; loss of the game | `PoolRuleSet.hasThreeFoulRule`: WPA and CSI for 9-ball and 10-ball, none for APA |
| The warning | The referee must warn a shooter coming to the table on two fouls; without it a third foul counts as the second | None | You or a referee must warn the opponent on two fouls, and the player must acknowledge it; without a warning the third foul counts as normal and the count stays at two | The warning dialog's wording: WPA says the referee, CSI says the opponent or a referee. The app acting as referee fits both |
| After the penalty | The rack is lost; fouls in an earlier rack do not carry over | n/a | The count resets to zero after the penalty and at the start of each game | No change |

### Push-out (9-ball and 10-ball)

| Rule | WPA | APA | CSI | What Runout changes per set |
|---|---|---|---|---|
| Push-out | 5.4, 6.4: if the break had no foul, the next shooter may announce a push-out; 3.2 and 3.3 are suspended; the other player chooses who shoots next. Reg 16(3), (4): none after an accepted three-ball break | After The Break, Glossary: not allowed in handicapped play, allowed in Masters. A ball pocketed on a push-out is spotted. The opponent may shoot or tell the shooter to shoot | 3-4, 4-4: as WPA, but every other foul still applies, and pocketed balls stay down except the 9-ball or 10-ball | A per-set "push-out available" flag in Rules and, if Played ever offers it, in the shot flow: hidden under APA handicap play |

### What the rule-set choice must cover

- **Engine.**
  - One `RuleSet` with WPA, APA and CSI, replacing the scorekeeper's `PoolRuleSet`. APA is offered for 8-ball and 9-ball only.
  - `FoulRules` per set and per situation: where ball in hand is placed (break or not, game, WPA's accept option), which balls are put back after a jump, whether a jumped ball is a foul, and which game-ball loss applies on the break.
  - The cushion test for a ball frozen at the start, which needs a frozen flag on a ball and a per-set rule.
  - The group after an 8-ball break (open, or assigned under APA).
  - Which fouls exist under the set (APA has no push-shot, moving-ball, foot-on-the-floor or singles out-of-turn foul).
- **Played.**
  - The foul chips follow the set: under APA there is no moving-ball, foot or push-shot foul, and a ball off the table is spotted without ball in hand.
  - An outcome for a ball that dropped but was not called, with a per-set result.
  - The ball-in-hand area prompt after a break foul.
- **Scorekeeper.**
  - The three-foul rule on or off by set and game.
  - The warning wording (the referee in WPA, the opponent or a referee in CSI).
  - The shot clock timings per set.
  - APA's 9-ball points race and its skill-level targets are a different scorekeeper, and are left out unless asked for.
- **Rules screen.**
  - The 39 entries each carry one WPA answer and a paragraph on the other sets. With a choice, the answer follows the chosen set, so each entry needs a text per set or a structured "differs under" field.
  - The sources, with edition and check date, for CSI and APA beside the WPA constants.
  - APA entries say which league year they were read for.

## Licensing

Official rulebooks are copyrighted. Runout will:

- write original, plain-language summaries rather than copying rule text;
- link to the official source for each rule;
- include full official text only with written permission.

## Format

- One Markdown file per rule topic in the repository (for example `content/rules/9-ball/push-out.md`), with front matter for the game, section, tags, source, source version and last-checked date.
- The files are bundled into the app at build time and indexed with SQLite full-text search (Room supports FTS4), so search works offline.
- Search covers rules, FAQ and tutorials, with synonyms (for example "scratch" and "cue ball in the pocket").

## FAQ ideas

- What counts as a foul in each game? Where can I place the cue ball with ball in hand?
- What is a push-out, and when can I use it?
- What happens if the 8 goes in on the break?
- Snooker: what is a free ball? What is a miss? How are fouls scored?
- What happens after three fouls in a row?

## Tutorials

- Aiming basics: ghost ball, contact point, fractional aiming.
- Stance, bridge and stroke.
- Speed control.
- Spin: follow, draw, stun and side spin, and how squirt, swerve and throw work.
- Cue ball paths: the 90° and 30° rules.
- Pattern play and position zones (linked to the heat zones).
- Safety play and kicking.
- The break in each game.

Each tutorial links into the shot-line view, so players can try the idea on a sample layout.

## Other tools

| Tool | Notes |
|---|---|
| Scorekeeper | Races for 8, 9 and 10-ball; snooker scoreboard with points remaining |
| Shot clock | With extensions, set per rule set |
| Practice log | Drills, success rates and progress charts |
| Drill library | Standard practice drills with scoring |
| Break speed | The microphone times the gap between the cue strike and the cue ball hitting the rack; with the known (or entered) distance, that gives the break speed |
| Equipment notes | Cue, tip, shaft and ball set, per profile |

## Fair play

The app states clearly that it is a practice tool, and that most leagues and tournaments ban electronic aids during matches.

## Implemented in `:engine` and `:composeApp`

See [ADR-0004](../adr/0004-snooker-break-safety-planner-and-acoustic-break-speed.md) for the Milestone 5 architecture decisions implemented across `engine/src/commonMain/kotlin/com/runout/engine/snooker/`, `engine/src/commonMain/kotlin/com/runout/engine/tools/`, and `composeApp/src/commonMain/kotlin/com/runout/app/{rules,tools,ui}/`:

### 1. 39-Entry Offline Rule Repository & Synonym Search (`RulesContent.kt`, `RulesSearchEngine.kt`)

- **Coverage across 5 `RulesGame` sets (`RulesRepository.allEntries`, 39 entries):**
  - `EIGHT_BALL` (`8-Ball`, 9 entries, two of them in the "Fouls & Legal Shots" category): WPA break, open table, legal shot/safety, ball-in-hand fouls, 8-ball call/loss rules, 8-on-the-break, plus `eight-ball-apa-vs-bcapl-variants` comparing WPA/BCAPL call-pocket and ball-in-hand rules against APA (only calling the 8-ball, clean 8-on-the-break wins) and informal bar rules.
  - `BLACKBALL` (`UK 8-Ball (Blackball)`, 3 entries): `blackball-groups-and-break` (reds vs. yellows, baulk break, open table until legal post-break nomination/pot), `blackball-free-shot-on-foul` (free shot + regular visit, baulk cue-ball placement after in-off), and `blackball-8ball-and-snookers` (non-call-pocket black pot, cushion/pot legality, touching-ball escape), attributing `WPA Blackball Rules` (`https://wpapool.com/rules/`, `lastCheckedDate = "2026-11-12"`).
  - `NINE_BALL` (`9-Ball`, 5 entries), `TEN_BALL` (`10-Ball`, 5 entries), and `SNOOKER` (`Snooker`, 3 entries) with original plain-language summaries and WPA / WPBSA links.
  - `ALL_POOL` (`8/9/10-Ball`, 14 entries): the "Fouls & Legal Shots" rules that read the same in 8-, 9- and 10-Ball (scratch, wrong ball first, no cushion, touched ball, double hit, push shot, ball still moving, foot on the floor, jump and scoop, ball-in-hand placement, playing out of turn, ball off the table, what follows a foul, slow play and conduct). `ALL_POOL` is not a filter chip; `RulesGame.isShownUnder` shows these entries under the 8-Ball, 9-Ball and 10-Ball filters and under All, and each ends with how BCA/CSI and APA differ and the WPA rule numbers it was written from. The same category holds a legal-shot checklist for each of the three games and the three-foul entries.
- **Concrete `"On-Table Example"` callouts (`RuleEntry.exampleScenario`):** Every one of the 39 `RuleEntry` items includes a vivid, table-concrete `exampleScenario` rendered inside a highlighted `"On-Table Example"` box in `RuleEntryCard` (covering cases such as dropping the #11 stripe on an open 8-ball break, uncalled pockets under WPA vs. APA, safeties failing to reach a cushion, and scratching while pocketing the 8-ball vs. missing it).
- **Offline bidirectional synonym search (`RulesSearchEngine.kt`):** Expands 15 normalized synonym groups alongside field-weighted scoring (`title` / `keywords` > `summary` > `plainAnswer`), including `{"blackball", "uk 8 ball", "free shot", "two visits"}` and `{"apa", "bcapl", "bar rules"}`.

### 2. Interactive 8-Ball Walkthroughs, Tutorials, Scored Drills, Match Tools & Practice Log (`PracticeToolsContract.kt`, `RulesAndProfileScreens.kt`, `ExtrasAndToolsScreen.kt`)

- **6 interactive 8-Ball walkthroughs (`EightBallWalkthrough`, `TutorialsAndDrillsCatalog.eightBallWalkthroughs()`):** Pairs rule application, numbered step-by-step tactical guidance, common pitfalls to avoid, and playable non-overlapping `TableLayout` + `GameRulesState` presets across six core 8-Ball situations:
  1. `walkthrough-8ball-open-table-choice` (`EightBallGroup.OPEN`): Post-break open table group choice when a stripe drops but solids `#1–#3` are wide open.
  2. `walkthrough-8ball-key-ball-planning` (`EightBallGroup.SOLIDS`): Working backward `#8 -> #6 (Key Ball) -> #4 -> #2` to leave a natural ~20° angle onto the 8-ball.
  3. `walkthrough-8ball-cluster-breakout-insurance` (`EightBallGroup.SOLIDS`): Breaking out tied-up `#3` along the 90° tangent off `#2` while keeping `#5` open as an insurance ball.
  4. `walkthrough-8ball-legal-safety-rail-rule` (`EightBallGroup.STRIPES`): Calling a legal safety on blocked stripe `#12`, hitting `#12` first, reaching a cushion, and tucking behind blockers `#2`/`#4`.
  5. `walkthrough-8ball-ball-in-hand-placement` (`EightBallGroup.SOLIDS`): Using ball-in-hand placement to manufacture a ~28° stun line on `#7` onto a straight-in `#8`.
  6. `walkthrough-8ball-final-eight-avoid-scratch` (`EightBallGroup.EIGHT_BALL`): Recognizing a 90° stun scratch on the `#8` into `FOOT_RIGHT` and switching to `DRAW` at controlled speed `4/10` to hold center-table safely.
  - Displayed via the shared `EightBallWalkthroughCard` inside both `RulesAndFaqScreen` (**"8-Ball Walkthroughs & Interactive Examples"** with `"Load Example on Table"` when viewing All, 8-Ball, or Blackball) and `ExtrasAndToolsScreen` (**"8-Ball Walkthroughs"** filter chip/card with `"Load Walkthrough on Table"`).
- **8 interactive tutorials (`TutorialsAndDrillsCatalog.allTutorials()`):** Covers *Aiming Basics & Ghost Ball*, *Stance, Bridge & Stroke Alignment*, *Cue-Ball Speed Control*, *Spin, Squirt, Swerve & Throw*, *The 90° and 30° Tangent Rules*, *Pattern Play & Position Heat Zones*, *Safety Play & Two-Way Shots*, and *High-Energy Break Technique*. Every tutorial carries a valid non-overlapping `TableLayout` and `GameRulesState` that loads directly into the `Table & Planner` workspace via **"Try on Table Planner"**.
- **5 scored drills & Practice Log (`TutorialsAndDrillsCatalog.allDrills()`, `PracticeLogEntry`):** *Lag Speed Control*, *Stop-Shot Precision*, *Half-Ball Cut Accuracy*, *9-Ball 4-Ball Ghost Runout*, and *Snooker Line-Up Break Builder*, paired with an interactive Practice Log computing `successRateFraction` and overall historical completion percentage across logged sessions.
- **Scorekeeper, Shot Clock & Transient Audio Bridge:** `PoolRaceScoreState` tracks races to 5/7/9 with leader and hill/double-hill detection; the Snooker frame & break counter tracks `+1 Red`..`+7 Black` and `+4 Foul`; `ShotClockLiveState` implements `35 s` standard / `60 s` break-or-push-out countdowns (`10 s` warning threshold) with once-per-rack `+30 s` P1/P2 extensions; and `expect class PlatformBreakAudioController` (`Android AudioRecord PCM (In-Memory)` / `iOS AVAudioEngine PCM (In-Memory)`) is designed to work strictly in memory (`processesTransientPcmInMemoryOnly = true`); both implementations currently return bundled sample presets and do not open a microphone.

### 3. Snooker Break-Building & Baulk-Return Safety Planner (`SnookerStrategyPlanner.kt`)

- **WPBSA Spots & Score Math (`SnookerSpots`, `SnookerScoreState`):** Places all 6 colours (`Yellow = 2`, `Green = 3`, `Brown = 4`, `Blue = 5`, `Pink = 6`, `Black = 7`) using WPBSA coordinates (`BAULK_LINE_X_METERS = 0.737 m`, `D_RADIUS_METERS = 0.292 m`, proportionally scaled to `TableSpec`), computes `pointsRemainingOnTable` (`147` maximum with 15 reds + 27 endgame colours), `needsSnookers`, `snookersRequiredCount = ((deficitPoints - pointsRemainingOnTable + 3) / 4)`, and `isFrameBallAvailable`.
- **Break-building beam search (`planBreakSequence`):** Searches `horizonShots = 1..5` (`BEAM_WIDTH = 8`), alternating `RED` (removed from layout) and nominated `COLOUR` (re-spotted to its WPBSA spot or nearest clear centre-line position via `findRespotPosition`) while reds remain, then clearing colours strictly in ascending order `2..7`, weighting expected points `pointValue * makeProbability` plus next-ball leave quality.
- **Baulk-return safety & tactical mode (`findBestSafety`, `SnookerTacticalMode`):** Evaluates candidate safety deflections and cushion-escape fallbacks across cut angles, speeds, and spin presets using `SpinPhysics.traceCueBallPathWithSpin`, scoring containment (`1 - opponentEstimatedPotProbability`), baulk proximity (`x <= BAULK_LINE_X_METERS`), target stay-back, and separation. Recommends `PLAY_FOR_SNOOKERS` when `needsSnookers` is true, `ATTACK_BREAK_BUILD` when a break shot has `makeProbability >= 0.52`, and `CONTAINMENT_SAFETY` otherwise.

### 4. Acoustic Break-Speed Estimator (`BreakSpeedEstimator.kt`)

- **Dual-peak envelope detection (`detectBreakImpactsFromEnvelope`):** Scans an amplitude envelope sampled at `envelopeSampleRateHz` (`2000 Hz` default) for the first prominent cue-strike transient above $\max(0.15,\; 0.25 \cdot A_{\max})$ and the strongest rack-impact peak separated by $[0.035\,\text{s}, 0.45\,\text{s}]$.
- **Acoustic delay & cloth sliding-friction compensation (`estimateBreakSpeed`):** Subtracts the microphone sound propagation differential at $c_{\text{sound}} = 343.0\,\text{m/s}$ to obtain true cue-ball flight time $\Delta t_{\text{flight}}$, then recovers launch speed $v_0$ and rack-impact speed $v_{\text{impact}}$ over break distance $D$ under sliding cloth deceleration $\mu_s g$:
  $$\Delta t_{\text{flight}} = \max\!\left(\Delta t_{\text{audio}} - \frac{d_{\text{mic,rack}} - d_{\text{mic,cue}}}{c_{\text{sound}}},\; 0.025\,\text{s}\right), \qquad v_{\text{avg}} = \frac{D}{\Delta t_{\text{flight}}}$$
  $$v_0 = v_{\text{avg}} + \frac{1}{2}\mu_s g\,\Delta t_{\text{flight}}, \qquad v_{\text{impact}} = \max\!\left(v_{\text{avg}} - \frac{1}{2}\mu_s g\,\Delta t_{\text{flight}},\; 0.1\,\text{m/s}\right)$$

### 5. Assumed Cloth Roll & Rail Density Presets (`TableSpec.kt`, `PhotoCaptureAndConfirmScreen.kt`, `App.kt`)

- **Four `AssumedSurfacePreset` profiles (`TableSpec.kt`):** Provides realistic assumed cloth-roll ($\mu_r$), sliding-friction ($\mu_s$), and rail-bounce ($e_c$) baselines when working from online photos/videos or uncalibrated tables:
  - `PRO_BROADCAST_FAST` ($\mu_r = 0.0068$, $\mu_s = 0.165$, $e_c = 0.82$): Fast tournament worsted cloth and lively tournament-grade cushion rubber.
  - `STANDARD_POOL_HALL` ($\mu_r = 0.0100$, $\mu_s = 0.200$, $e_c = 0.75$): Balanced commercial hall cloth and standard rails.
  - `SLOW_BAR_BOX_HEAVY` ($\mu_r = 0.0145$, $\mu_s = 0.240$, $e_c = 0.66$): Slow napped bar cloth and softer/dead rails.
  - `SNOOKER_DIRECTIONAL` ($\mu_r = 0.0082$, $\mu_s = 0.180$, $e_c = 0.78$): Fine directional snooker cloth and steel-block rails.
- **Bounded fine-tuning (`ClothParams.withAdjustedRollAndRail`, `TableSpec.withClothParams`):** Clamps user roll adjustments to $\mu_r \in [0.004, 0.025]$ and rail restitution to $e_c \in [0.50, 0.92]$, coherently deriving sliding friction $\mu_s = \text{clamp}(0.12 + 8\,\mu_r,\; 0.10, 0.35)$.
- **Live UI controls (`AssumedSurfaceControlCard`):** Exposed in both `PhotoCaptureAndConfirmScreen` (*"Assumed Cloth Roll & Rail Density (Online Photo / Video)"*, applied to the rectified `TableLayout` on confirm) and `App.kt` on the `Table & Planner` screen (*"Surface: Assumed Cloth Roll & Rail Density"*) with preset chips and steppers (`±0.001` on $\mu_r$ with `Fast`/`Medium`/`Slow` descriptors; `±0.02` on $e_c$ with `Soft/Dead`/`Standard`/`Lively` descriptors).

### 6. Two-Phase Interactive Tutorial & Walkthrough Architecture (`ShotTimelineAnimator.kt`, `PracticeToolsContract.kt`, `Interactive3DTutorialPlayer.kt`)

All 6 `eightBallWalkthroughs()` cards (in both `RulesAndFaqScreen` and `ExtrasAndToolsScreen`) and all 8 `allTutorials()` cards (in `ExtrasAndToolsScreen`) embed `PhasedInteractiveTutorialViewer`, providing a mode toggle between two complementary visual learning phases:

- **Engine timeline & 3D perspective projector (`ShotTimelineAnimator.kt`):**
  - `ShotTimelineAnimator.buildTimeline(...)` synthesizes a continuous `0.0..1.0` kinematic timeline (`ShotAnimationTimeline`) across five `ShotAnimationPhase` stages: `CUE_ADDRESS_AND_STRIKE` (cue pull-back and forward acceleration), `CUE_BALL_APPROACH` (cue-to-ghost flight), `CONTACT_AND_THROW` (ball-ball impact window), `POST_IMPACT_ROLL` (eased deceleration along `SpinPhysics.traceCueBallPathWithSpin` and object-ball pot segment), and `BALLS_AT_REST` (pocketed ball removal and zero velocities).
  - `ShotTimelineAnimator.projectTablePoint3D(...)` projects table-space SI coordinates $(x, y, z)$ through a 3D orbit camera (`Camera3DOrbitSpec` with presets `behindCueView`, `cornerIsometricView`, `sideBroadcastView`, and `overheadTopDownView`) to normalized perspective coordinates, depth (`depthMeters`), and apparent sphere radius (`apparentRadiusNormalized`).
- **Four annotated stages & shot defaults (`WalkthroughVisualStage` in `PracticeToolsContract.kt`):**
  - Every walkthrough and tutorial defines 4 `WalkthroughVisualStage` entries (`Stage 1: Table Setup & Assessment` at `0.0`, `Stage 2: Aim Line & Cue Strike` at `0.20`, `Stage 3: Ghost-Ball Impact & Throw` at `0.45`, and `Stage 4: Cushion Rebound & Next-Ball Shape` at `1.0`) paired with `primaryTargetBallNumber`, `primaryPocketId`, `recommendedTipOffset`, and `recommendedSpeedScale`.
- **Phase 1 — Multi-Stage Text & Visual Diagrams (`WalkthroughTextAndDiagramViewer`):**
  - Renders `Stage 1..Stage 4` selector chips, a highlighted `calloutBadge`, stage-specific explanation text, and a 2D illustrated table `Canvas` sampled via `timeline.sampleAtProgress(selectedStage.frameProgress)` displaying the cue stick (on Stage 1), ghost-ball contact ring, traveled cue-ball and object-ball paths, and impact marker.
- **Phase 2 — Interactive 3D Table & Frame Scrubber Slider (`Interactive3DTableWithFrameSlider`):**
  - Renders a draggable 3D perspective `Canvas` (`pointerInput` orbit of `yawRadians` and `pitchRadians`) with quick camera preset chips (`Behind Cue 3D`, `Corner 3D`, `Side Broadcast 3D`, `Overhead`), projected 3D wooden rail aprons (`z = 0.038 m`), cushion walls (`z = 0.036 m`), cloth bed (`z = 0.0 m`), 6 perspective pocket mouths, 3D ghost-ball contact ring (`z = R`), traveled 3D path ribbons (`z = R * 0.25`), tapered 3D cue stick (`z = R + 0.08` to `z = R`), and Painter's-algorithm depth-sorted shaded 3D spheres with cloth shadows.
  - Provides a continuous `0%..100%` Material3 `Slider`, quick-jump step buttons (`|< Strike (0%)`, `-5% Frame`, `Impact`, `+5% Frame`, `End (100%) >|`), live phase/time/speed telemetry, and interactive Spin (`Stun`, `Follow`, `Draw`, `Left English`, `Right English`) and Speed (`3/10`, `5/10`, `8/10`) chips that recompute the 3D timeline in real time.
