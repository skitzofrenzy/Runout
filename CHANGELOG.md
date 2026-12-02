# Changelog

All notable user-facing changes to Runout are documented here and bundled into the in-app **What's New** screen.

## [0.15.2] - 2026-12-02

### Fixed
- **Ball Lines Follow the Collisions:** When the object ball runs into another ball on its way, its drawn line now bends where the two meet and the ball it hits is drawn moving, in the step view, in *All* and on the single suggested shot. Before, some of these lines carried on straight as if nothing were in the way.
- **No More Pots Through a Kiss:** A pot whose object ball would graze another ball is now judged by how the balls really move: it is no longer offered when the kiss sends the ball off line, and when it still drops, its make chance comes from that motion.

## [0.15.1] - 2026-12-02

### Fixed
- **The Path Physics Chip Gives Way to the Table:** A tap on a pocket or a drag on a ball just beside the *Path physics* chip now reaches the table; before, the chip's touch area took it and opened the path details or moved the chip.
- **Other Shots Show the Shot You Will Get:** A row in *Other shots* or the pocket card now shows the make and position chances of the stroke the plan will play once you choose it, so the row and the step agree.
- **Corner Labels Keep Off the Balls:** On the photo review, a corner label in a crowded end of the table now finds a free spot beside the corner instead of sitting on a ball.

## [0.15.0] - 2026-12-02

### Added
- **Practice Stages:** My Stats now opens on your practice stage. You earn XP for recording shots, updating the table after a shot, finishing racks, saving drill sets, saving tables and notes, photo scans, the scorekeeper, lessons and calibrations, with daily limits so steady practice counts most. Twelve stages are open, each a little harder to reach, with a badge and a name; the *Practice stages* sheet shows them all and how XP is earned. A message tells you when you reach a new stage. Deleting your shot history never lowers your stage.
- **Runout Rating:** Once 20 recorded shots can be used, the Runout Rating (0.0–999.9) shows how tightly you aim, worked out on your phone from the shots you record, with how sure it is (Early, Provisional, Settled), a chart over time, and how it is worked out. It is Runout's own measure and is not compared with any other rating.

### Changed
- **Shots Remember Whether You Moved the Cue Ball:** A shot recorded with Played now notes whether you placed the cue ball where it stopped (or took a photo), so cue-ball control is measured from real positions.
- **One Count for Unlocking Your Stats:** My Stats and the plan card count the same shots.

### Fixed
- **Practice Drill Log:** A saved set now keeps its real date instead of "Today", and the made counter starts at 0, so saving without counting no longer records a pass.

## [0.14.4] - 2026-12-02

### Changed
- **What's New From the Menu's Version Line:** The side menu no longer has a separate What's New item. The version line at its foot now reads *Runout v… • What's New*, with **What's New** underlined, and opens the release notes as before.

## [0.14.3] - 2026-12-02

### Changed
- **One Name per Skill Level:** The three skill levels are called **New to Pool**, **Casual / League** and **Advanced / Competitive** everywhere: setup, Player Profile (now *Skill Level*), the side menu, Home's profile badge and the plan card. Player Profile no longer says Beginner or Intermediate, and the badge no longer says Pro, which is the display mode.

## [0.14.2] - 2026-12-02

### Added
- **Feet or Metres:** A new **Units** choice in Defaults. **Imperial** (the default) shows lengths in feet and inches, speeds in ft/s and break speed in mph; **Metric** shows metres and centimetres, m/s and km/h. Every distance, position and speed in the app follows it: the shot figures, choosing where the cue ball stops, the path inspector, the plan breakdown, the photo review's ball list, table feel, calibration and the break-speed meter. TalkBack reads them in full words.

## [0.14.1] - 2026-12-02

### Added
- **Tap, Then Drag in a Cluster:** Tap a ball and it is picked for a moment, with a ring around it; start a drag near it in that time and the picked ball moves, even when your finger lands on its neighbour. It works on the Plan table and on the photo review's table view. With TalkBack the ball stays picked for 10 seconds.

### Fixed
- **Balls Follow Your Finger in Fullscreen:** In the fullscreen table a dragged ball now stays under your finger; it used to trail behind it.
- **Upright Again After Fullscreen:** Leaving the fullscreen table turns the app back upright when you came from portrait, also with auto-rotate off.
- **Same-Numbered Balls on the Photo Review's Table:** The table view below the photo marks balls that share a number, rings the selected ball, and a tap on a ball there selects it in the list. While you drag one of two 3s, the magnifier says which (*Ball #3 · 2*).

## [0.14.0] - 2026-12-02

### Added
- **Choose Another Shot:** The plan is a sandbox. Tap a pocket that two or more balls can go into and a card beside it lists them, each with its make and position chances; pick one and the plan carries on from that shot. The plan breakdown's row for the shot on the table now ends with **Other shots**, up to six makable shots into any pocket. In Pro each choice also shows its run-out chance once it is worked out. **Reset step** goes back to the plan's own shot.

### Changed
- **Pocket Chips Are Pro's:** The pocket chips under the step bar now show in Pro only; in Simple, tap a pocket on the table or use Other shots.

## [0.13.1] - 2026-12-02

### Fixed
- **Labels Keep Off the Balls:** On the photo review, the corner labels (*HL*, *FR* …) and the *along the cushion's front edge* tag no longer cover a found ball; they move along their corner or step aside, and the number tags keep clear of them.
- **Told Where Balls Move When Zoomed In:** Dragging a found ball while zoomed into the photo pans the photo as before, and now also says once that balls move on the table view below.

### Changed
- **Photo and Table Side by Side:** On a wide screen (a tablet, or a phone in landscape) the photo and the table view sit side by side on the photo review, with Undo and Redo centred under both.
- **Two of a Number in Edit Balls:** When two balls share a number, its chip in Edit Balls reads *3 ×2*.

## [0.13.0] - 2026-12-01

### Added
- **Two Balls With One Number:** Public tables sometimes have a spare ball from another set. The photo review now lets you keep two balls with the same number: they are listed as *Ball #3 · 1* and *Ball #3 · 2*, a card at the top says which numbers repeat with a **Fix** for each, and Next asks *Keep duplicate numbers?* once. In 8-Ball and Blackball each ball is planned as the number it shows: two 3s are two solids, and the 8 is on only when both are down. 9-Ball and 10-Ball need each number once, and a second cue ball or a second game ball always has to be changed or removed first.

### Changed
- **Changing a Number Changes One Ball:** Picking a number another ball already has no longer swaps the two balls' numbers; both keep it. **Swap instead**, under the number grid, does the swap when that is what you meant, and Undo takes back either.

## [0.12.0] - 2026-12-01

### Changed
- **The Photo Is for Finding Balls:** On *Check Corners & Balls* the photo is now only for finding balls: tap the cloth to add a ball (only inside the cushions), tap a found ball to remove it or change its number. Balls no longer move on the photo; drag them on the table view below it.
- **Zoom In to Tap Precisely:** Pinch or use the zoom buttons to zoom into the photo and pan around it, so a tap lands on the ball you mean.
- **See the Photo Under the Marks:** The found balls are drawn smaller, with numbers as easy to read as before, and an **Outlines** switch leaves only a ring around each ball so you can see the photo beneath.

### Added
- **Undo, Redo and Reset to Detected:** Every add, removal, number change, move and corner drag on the photo review can be undone and redone, and **Reset to detected** brings back the balls exactly as they were found.

### Fixed
- **Reset IDs Is Gone:** The cramped Reset IDs button and the removal banner are replaced by Undo.
- **No Ball Lost in the Scan:** A ball the photo finds but cannot give a number of its own is now kept, marked for review, instead of being left out. While two balls share a number, the review says which and waits for you to change or remove one.

## [0.11.0] - 2026-12-01

### Added
- **Plan at a Glance:** A card at the top of Plan shows two rings for the plan's average make chance and average position chance per shot, the run-out chance, and the skill level likely to run it out. Tap it for the **Plan breakdown**: one row per shot with the same figures, opening into what makes the shot and the position hard.
- **Your Own Figures:** After 20 recorded shots, the rings and the breakdown also show the plan with your own measured accuracy, next to your chosen level. Until then the card shows how many shots are left.

### Changed
- **Position Means Cue-Ball Control:** Position now measures how likely the cue ball is to stop where the next shot stays easy, without counting the next shot's own difficulty again.
- **A Calmer Plan Screen:** The run-out chance moves into the card; the step bar fits on two rows on narrow phones and names the shot ("Shot 3 · #3 → Foot Right"); the Fullscreen and Reset Defaults chips are gone (fullscreen stays in the top bar, Reset step stays); the hint line shows until you first use the table; percentages read the same everywhere.

## [0.10.4] - 2026-12-01

### Improved
- **Room Around the Table:** The table now has a little space around its rails, so you can drag the Path physics chip off the cloth and out of the way.
- **Hold for a Hint:** Press and hold an icon, a chip or a short-labelled button (the zoom controls, Fullscreen, the pocket chips, the speed − and +) to see a one-line hint saying what it does.
- **Close as an X:** The path details now close with an X.

## [0.10.3] - 2026-12-01

### Improved
- **Loaders Everywhere:** Whenever something takes time, Runout now shows a small loader with a word or two saying what it is doing, such as *Planning…*, *Re-planning…*, *Reading the photo…* or *Starting the camera…*. Quick results show no loader at all; a long wait says *Still …*; figures that are being worked out again are dimmed until the new ones arrive. Screen readers hear each wait once.

### Fixed
- **No More False "No Pot" Message:** After you moved a ball, the shot card could say there was no legal pot while the plan was still being worked out. It now shows *Planning…* until the plan is ready.

## [0.10.2] - 2026-12-01

### Improved
- **Quicker Re-Planning:** After you edit a shot or move a ball, the new plan comes back sooner: Runout now keeps the pocket figures it has already worked out for the table instead of working them out again. Plans are exactly the same as before.

## [0.10.1] - 2026-12-01

### Fixed
- **A Ball Hanging in the Jaws:** A ball sitting on a pocket's shelf is now planned like any other: the plan aims it into that pocket instead of leaving it out. Shots whose cue ball would have to pass through a pocket's jaws are no longer offered, and heat zones, combinations and the snooker planner now count the pocket mouths as part of the table.

## [0.10.0] - 2026-12-01

### Added
- **If It Misses:** The shot card now says what a miss would cost. A miss is either legal (a ball still reaches a cushion, and the turn simply passes) or a foul that hands your opponent ball in hand. Simple shows it when a miss is likely to be a foul, and on every shot you edit; Pro always shows the share of misses that are fouls and names the likeliest one (no cushion, scratch, ball off the table or wrong ball first). The fullscreen table shows the same line in its step bar.

### Changed
- **Edits That Foul:** When an edit makes the shot a foul as played, such as a speed so soft that nothing reaches a cushion, the card and the message under the step bar now name the foul. A miss that is still legal is called a legal miss.

## [0.9.0] - 2026-12-01

### Changed
- **Plans Weigh What a Miss Costs:** When two shots are about as likely to go in, the plan now prefers the one whose miss is still legal over one whose miss would be a foul (no ball reaching a cushion, a scratch or a ball off the table), since a foul hands your opponent ball in hand.
- **No-Cushion Suggestion:** After a miss in Played, the no-cushion foul is suggested when the plan's likeliest miss leaves every ball short of a cushion, as well as when the stroke as set already does.

## [0.8.2] - 2026-12-01

### Fixed
- **Balls in a Pocket Mouth:** A ball you drag into a pocket's mouth, or one the photo finds there, now stays on the table where you put it, instead of jumping back to the cushion line. A ball dragged tight into a corner is no longer counted as potted; a ball dragged over a hole comes back to its edge.

## [0.8.1] - 2026-12-01

### Improved
- **Pockets Drawn Like a Real Table:** The cloth now runs into each pocket's mouth up to the edge where the ball drops, with the jaws in the cushion colour and the hole behind a thin edge line, instead of a black gap. The same in the 3D tutorial player.

## [0.8.0] - 2026-12-01

### Changed
- **Pockets With a Real Mouth:** The slate now runs on between the jaws to the edge of the pocket, as on a real table. A slow ball can stop in the jaws, a ball can bounce off the pocket's facings and rattle, and a ball drops only once it is over the edge. Every pocket type uses its real mouth, facing angle and shelf from the WPA equipment specifications (snooker pockets are sized from the ball), and the make chances use the same pocket as the shots on the table, including pots that go in off a facing.
- **Make Chances Re-Tuned:** The skill levels are re-tuned so their make chances still match real players with the stricter pockets.
- **Table Notes:** Pro-cut pockets now have the tournament mouth with a deeper shelf and steeper facings; the notes show the mouth and the throat.

### Known
- Planning takes a little longer than before, because more pots are possible; a speed-up follows.

## [0.7.2] - 2026-11-30

### Fixed
- **Battery:** A plan that is still being worked out stops as soon as you leave its screen, instead of running to the end in the background.
- **Scorekeeper Titles:** The snooker card's title no longer runs into the break count, and the pool card's title keeps its distance from the match status.

## [0.7.1] - 2026-11-30

### Fixed
- **Choosing Where the Cue Ball Stops:** Runout now picks the likeliest pot among the strokes that stop within 10 cm of your spot, instead of a much harder stroke that gets a few centimetres closer. When no stroke reaches the spot, it still shows the nearest.

## [0.7.0] - 2026-11-30

### Added
- **Record a Foul:** After Played, a "Was it a foul?" row lets you mark a scratch, no cushion, wrong ball first, a ball off the table or another foul. Runout fills in what the table shows (a scratch, a ball off the table) and asks before recording if the table shows a foul you did not mark. The photo update can now say a ball went off the table.
- **Ball in Hand:** After a foul your opponent has ball in hand. Place cue ball lets you put it anywhere and keep practising from there. In 9-Ball and 10-Ball a potted game ball goes back on the foot spot; in 8-Ball a foul with the 8 loses the rack.
- **Fouls in My Stats:** My Stats counts your recorded fouls and names the most common kind.

### Fixed
- **Scratch in the Table Update:** Recording a scratch no longer leaves the table without a cue ball.

### Privacy
- The privacy policy now lists the foul you can mark on a recorded shot. Like the rest of your shot history, it stays on your device.

## [0.6.0] - 2026-11-30

### Added
- **Fouls in the Scorekeeper:** In 8-Ball, 9-Ball and 10-Ball races, each player has a Foul and a Legal shot button and a count of fouls in a row. In 9-Ball and 10-Ball the scorekeeper warns a player who is on two fouls, and on a third asks before giving the rack to the opponent, as a referee would under WPA rules. A legal shot, a new rack or a reset clears the count.

### Fixed
- **Scorekeeper Labels:** Button labels in the scorekeeper and shot clock no longer get cut off; the rows wrap instead. The snooker title no longer runs into the break count.

## [0.5.0] - 2026-11-30

### Added
- **Choose Where the Cue Ball Stops:** Drag the white ball's stopping point on the table to where you would rather leave it, for more angle on the next ball or a set distance from it. Runout finds the stroke that stops the cue ball there with the same ball and pocket, and shows its speed, spin and the cushions on the way, how close it gets, and what it leaves on the next ball compared with the plan. The stroke is used only when it really gets there; otherwise Runout shows the closest stop it can reach. Pro shows up to three ways to get there. Reset step brings back the plan's own shot.

## [0.4.0] - 2026-11-30

### Added
- **Move the Path Physics Button:** Drag the "ⓘ Path physics" button anywhere on the table, so it never sits on a ball you want to move. A tap still opens the path details, and Runout remembers where you put it. With TalkBack, use the "Move to the other corner" action.

## [0.3.3] - 2026-11-30

### Fixed
- **Speed Words Agree Everywhere:** Touch, Soft, Medium, Firm and Power now mean the same speeds on the shot and in My Stats (Touch up to 2, Soft up to 4.5, Medium up to 7, Firm up to 8.5, Power above). A speed-7 shot that reads Medium now counts as Medium in My Stats, and My Stats has a Touch group of its own.

## [0.3.2] - 2026-11-30

### Fixed
- **Speed Shown Beside the Buttons:** On phones, the speed in the cue-ball panel was squeezed out by the new − and + buttons. It now has a line of its own above them.
- **Sliders at the Screen Edge:** Dragging a slider that starts near the edge of the screen, such as the replay timeline at its start, no longer triggers the phone's Back gesture.

## [0.3.1] - 2026-11-30

### Improved
- **Clearer Speed Buttons:** The − and + beside every speed are now proper buttons, big enough to tap easily, and screen readers announce them as "Softer" and "Harder".
- **Slider Values While You Drag:** Dragging any slider (speed, the replay timeline, the jump limit in table notes) shows its value in a bubble above your finger.

## [0.3.0] - 2026-11-30

### Changed
- **Finer Speed Steps:** Speeds now move in quarter steps (7, 7.25, 7.5, 7.75), so the plan can suggest the speed between two half marks and you can set it. The speed buttons now read just − and +.

## [0.2.29] - 2026-11-30

### Fixed
- **Reset Step Brings Back the Planned Shot:** After you change a shot's spin, speed or pocket, Reset step now returns exactly the shot the plan showed before, also after moving on and coming back with Prev. When two strokes were almost equally good, it could pick the other one.
- **Edited Mark:** A shot no longer stays marked "edited" while showing the plan's own numbers after the plan length changed.

## [0.2.28] - 2026-11-30

### Added
- **Share a Photo to Runout (Android):** Share a table photo from your gallery or another app to Runout, or open it with Runout, and the photo scan opens with it ready to check. If you share several, Runout opens the first. If you are recording a shot, Runout asks before starting a new table. The photo stays on your device and is not kept.

### Fixed
- **Opening a Screen From Outside:** Runout no longer crashes when it is opened straight onto the photo scan.

## [0.2.27] - 2026-11-30

### Improved
- **8-Ball Photos on Blue Cloth:** The photo scan now finds blue balls on blue cloth and the black 8 even when its gloss reflects the cloth, and looks again for the 8 before saying it is missing. It tells orange from maroon by brightness, judges solids and stripes against the photo itself, and no longer mistakes a green ball's shadow for blue.

## [0.2.26] - 2026-11-30

### Changed
- **Terms and Privacy Policy Finalised:** The documents now carry their effective date and the developer's name, so you'll be asked to agree to the Terms of Use once more. The privacy policy now covers Take photo asking for the camera, the table Runout keeps between sessions, and moving your data to a new Android phone.
- **Moving to a New Phone:** On Android 12 and later, setting up a new phone by transferring from your old one now brings your Runout settings, shot history, saved tables, notes and practice log with it. Nothing goes to your Google account backup.

### Fixed
- **Third-Party Notices:** The libyuv image library that the camera support uses is now credited with its licence.

## [0.2.25] - 2026-11-30

### Added
- **Fouls & Legal Shots in Rules:** A new section explains what makes a shot legal in 8-Ball, 9-Ball and 10-Ball, and every standard foul: scratches, wrong ball first, no cushion after contact, touching or moving a ball with your cue, hand, body or clothing, double hits and push shots, shooting while balls are still moving, no foot on the floor, illegal jumps, ball-in-hand placement and playing out of turn. Each entry cites the WPA rule and notes where league rules differ. Search finds them in everyday words, such as "touched ball" or "ball still moving".

### Fixed
- **Rules Corrections:** 10-Ball has no safety call; the three-foul warning in 9-Ball comes from the referee and counts within one rack; after an 8-Ball break foul the incoming player chooses how to continue.

## [0.2.24] - 2026-11-30

### Fixed
- **Your Table Is Kept When the App Closes:** Runout now remembers the table you were working on: the balls, the game and group, the table and the saved table in use. After closing the app, or when the phone closes it in the background, Plan shows the same table and Home offers Pick Up Where You Left Off. Reset on Home clears it.

## [0.2.23] - 2026-11-30

### Fixed
- **Dragging Balls Keeps Your Table:** After loading a starting layout, starting a blank table or using Edit Balls, dragging a ball no longer brings back the previous table. Every drag moves only that ball, on the table you see.
- **Controls Act on the Table on Screen:** Next, Prev, pocket choices, spin and speed always act on the plan on screen, and undoing a ball removal on the photo scan stays with that photo.

## [0.2.22] - 2026-11-30

### Fixed
- **Take Photo Without Camera Access:** On Android, Take photo (photo scan, Played and the drill guide) now explains why Runout needs the camera and asks for it first, instead of failing. If you say no, Runout offers to import a photo from your gallery, and Open settings when Android won't ask again.
- **Plain Error Messages:** When a photo or sample can't be read, Runout says so in plain words instead of showing a technical error.

## [0.2.21] - 2026-11-30

### Fixed
- **Use My Stats in Simple Mode:** With 20 or more recorded shots, opening Defaults now works out your accuracy, so "Use my stats in plans" can be turned on in Simple mode too. The row says "Working out your accuracy…" while it does.

## [0.2.20] - 2026-11-29

### Added
- **Use My Stats in Plans:** After 20 recorded shots, turn on "Use my stats in plans" in Defaults and Runout plans with how accurately you really play, worked out from your recorded shots, instead of the answers you gave at setup. Defaults shows how many shots it uses, and you can switch it off at any time.
- **Speed Advice:** On a saved table where your shots clearly run long or short, the shot card says to play a touch softer or harder and suggests the speed to use. Turn it off in Defaults.

## [0.2.19] - 2026-11-29

### Added
- **My Stats & Training:** A new screen in the side menu turns the shots you record with Played › into your numbers: how often you make your shots, how often the cue ball ends where planned, and whether your shots run long or short. It shows your last miss, with Practise this shot to set it up in the drill guide, and a training plan of up to three drills. Pro adds a breakdown by shot type, speed bands and your aim error. Everything is worked out on your device from your recorded shots.
- **Six New Drills:** Thin-Cut Ladder, Long Straight Pot, Follow-Through Finish, Draw-Back Control, Side-Spin Cut and Rail Hugger, so every training focus has a drill.
- **Your Training Plan on Home:** Once you've recorded 20 shots, Home suggests your next drill.

## [0.2.18] - 2026-11-28

### Added
- **How Does This Table Play?:** Tell Runout whether a table runs fast or slow, whether its pockets are tight or generous, whether its cushions are lively or dead, and whether hard shots sometimes jump off, plus an optional note. Plans then use those values for that table. Open it from the Plan menu, from Played ›, or with Feedback on a saved table. A table without a saved profile gets one when you name it. A table measured with the calibration drills keeps its measured speed and cushions. Your notes stay on this device.

## [0.2.17] - 2026-11-28

### Changed
- **Privacy Policy and Notices Updated:** The privacy policy now lists everything Runout keeps on your device (settings, recorded shots, saved tables, table notes and the practice log), says when the camera is used and that nothing from it is saved, and explains how to delete your data. The third-party notices list the new libraries.

## [0.2.16] - 2026-11-28

### Added
- **Run-Out Chance:** A line under the step bar shows your chance of potting every ball in the plan, allowing for where the cue ball really stops (Simple rounds it to 5 %). When the plan doesn't reach the end of the rack it reads "Next 5 shots". The Pro plan card shows the same figure, with an ⓘ that explains it.
- **Safety Success:** A suggested safety now says how often it works; Pro also shows how often the hit is legal.
- **Simulate 100 Racks (Pro):** Play the rest of the rack 100 times with your own accuracy to see how often you'd clear it and at which shot runs usually end. It shows its progress and can be cancelled; changing the table stops it.
- **Defaults:** "Show run-out chance" and "Show safety success" turn the new figures off.

## [0.2.15] - 2026-11-28

### Added
- **Update the Table from a Photo:** After a shot, Played › now offers Take a photo. Photograph the table as the balls stopped and every ball keeps its number, even balls of the same colour, because each one is matched to where it was. A ball the photo doesn't show asks whether it is still on the table or was potted, and Use this table continues the plan from the photographed table. A second photo taken from the same spot starts with the same corners. The photo stays on your device and is not kept.

## [0.2.14] - 2026-11-28

### Added
- **Record What You Played:** Turn on "Record what I played" in Defaults and Next becomes Played ›. After a shot, say whether it dropped (and, if you like, why it missed), drag the balls to where they stopped, and the plan continues from the real table. Each shot you record is kept only on your device, as ball positions and numbers.
- **Delete My Shot History:** A Defaults button deletes every recorded shot and table note after you confirm.

## [0.2.13] - 2026-11-28

### Improved
- **Harder Strokes Are Harder to Pot:** The make chance now falls as a stroke gets harder: by default a stroke at twice the reference speed is one and a half times less accurate. Plans therefore lean toward softer, more controllable strokes, and fallback advice follows the same rule.
- **Speeds Within Your Control:** Suggested strokes stay within the highest speed your skill level controls. A speed you choose yourself is still shown, with its lower make chance.

## [0.2.12] - 2026-11-28

### Improved
- **Tutorials Play the Real Shot:** The 3D tutorial and walkthrough player now replays the shot exactly as the physics computes it, in real time: true speeds, the slide turning into roll, cushion losses, and misses shown as misses. Play at 1×, 2× or 4×, scrub the timeline, or jump to the next contact with Next event. A line under the player says what happened to the shot.

## [0.2.11] - 2026-11-28

### Added
- **Live Camera in the Drill Guide (Android):** Choose Live camera to see the drill drawn over your phone's camera view. Tap or drag the corners, use Find table, Lock the corners, or Freeze the view to carry on with a still. The guide stays where you set it on the screen, so rest the phone on something steady. Runout asks for the camera only when you choose Live camera, and nothing from the camera is saved or sent.

## [0.2.10] - 2026-11-28

### Improved
- **Swerve with English:** With english, the cue ball now curves on the cloth the way it does off a slightly raised cue, so the aim allowance for squirt shrinks on slow, long shots and stays larger on fast, short ones.
- **Cloth Roll Setting:** Changing how fast the cloth rolls on the scan screen no longer changes how the ball slides; sliding comes from the table preset or the stun drill.

## [0.2.9] - 2026-11-28

### Added
- **Defaults Screen:** A new Defaults screen in the side menu sets the plan length you start with: 1, 2, 3 or 5 shots, or Full rack. The Shot Options sheet still changes it for the table in front of you.
- **Full Rack Plans:** Choose Full rack to plan to the end of the rack. The first five shots appear at once and the rest fill in one by one, with a small "Planning the rest of the rack…" line until it is done; moving a ball or pressing Next never waits for it.

### Fixed
- **Saved Settings:** Saving your setup no longer drops other stored choices.

## [0.2.8] - 2026-11-28

### Improved
- **Follow and Draw After Contact:** Friction between the balls now takes some follow or draw off the cue ball at contact and hands a little spin to the object ball, as on a real table. Follow and draw shots come back or run through a little less than before, most at soft speeds; a stun shot is unchanged.

## [0.2.7] - 2026-11-28

### Added
- **Drill Guide:** Take or choose a photo of your table, set its corners (auto-detected, tapped in one by one, or dragged), and see a drill or your current plan drawn on the photo: ball spots, the aim line, diamond lines and a 10 cm ruler, so you can place real balls exactly and replay the shot. Open it from a drill card ("Set up with camera"), from the Plan menu ("Set up on my table") or from the side menu. The photo stays in memory and is dropped when you leave.

## [0.2.6] - 2026-11-28

### Improved
- **Cushion Bounces:** Balls now come off a cushion through a fuller impact model that follows the whole contact, with friction at the cushion and on the cloth beneath. Running english now lengthens a kick off the rail, and stun, draw and follow each leave the cushion differently.

## [0.2.5] - 2026-11-28

### Improved
- **Photo Scan Near the Far Rail:** When all four sides of the table are clearly visible in a photo, the scan now works out the camera's height and angle from the table itself, so balls near the far rail land closer to where they really are. Photos where a side cannot be measured are read exactly as before.

## [0.2.4] - 2026-11-28

### Changed
- **One Speed Scale for Everyone:** Speeds now run on one 0–10 scale set by how far the ball rolls: Speed 5 is a lag, about two table lengths on a 9 ft table. Simple mode shows the distance in table lengths; Pro mode shows metres and m/s. Speed pickers move in half steps, and your skill level sets the highest suggested speed.
- **Tutorials and Walkthroughs:** Recommended speeds were converted to the new scale, so every lesson is played at the same pace as before.

### Improved
- **Practice Log and Saved Tables Kept:** Your practice log and saved table profiles now stay on your device after the app is closed.

## [0.2.3] - 2026-11-25

### Improved
- **Path Physics Speed Readout:** Every point on the cue ball's path now shows the total speed still remaining as a share of your starting stroke (100% at the strike). The first contact point also breaks down how much was lost in travel versus from the contact itself (for example, 90% left: 7% lost in travel, 3% from contact); later contacts show the remaining speed and the loss from that contact only.

## [0.2.2] - 2026-11-25

### Fixed
- **Path Physics Callout Crash:** Fixed a Compose layout crash when opening the **Path physics** inspector (`measure()` was called more than once on the same callout node); the callout now probes sizes via intrinsic height and measures once cleanly across both standard and compact table sizes.
- **Table Canvas Initial Sizing:** Moved canvas size tracking from draw phase to layout (`onSizeChanged`) so step-zoom controls and the Path physics callout are ready immediately on the first frame.

## [0.2.1] - 2026-11-25

### Added
- **Swipe-to-Remove & Timed Undo:** Swipe left on any row in the photo-review ball list to remove it cleanly with a red trash reveal and haptic feedback, plus a 5-second floating **Undo** bar (supporting sequential undos and **Clear Balls** recovery).
- **Clear Balls Button:** Quickly clear all detected balls on the photo review screen before adding balls manually.

### Fixed
- **Bright Cool-Grey Cloth & 4K Detection:** Widened bright grey cloth segmentation and removed the fixed ball-radius ceiling so silver-blue broadcast tables no longer produce ghost balls, and added pale-ivory cue-ball classification under tinted lighting.
- **Tap-to-Rescan Accuracy:** Local tap rescans now reuse the detected cloth model, pick only the ball closest to your tap (or split a touching cluster), and prune hidden overflow candidates so deleted balls cannot reappear or block taps.

## [0.2.0] - 2026-11-25

### Added
- **App Versioning & What's New:** View the installed version and build number in the side menu and About & Legal, and browse release notes directly inside the app.
- **Real Pocket Geometry & Presets:** Pockets sit recessed behind the cushion nose lines with selectable pocket cuts (**Tournament**, **Pro-Cut**, **Bar Box**, **Snooker**) and speed-dependent jaw acceptance.
- **Interactive Path Inspector:** Tap markers along the cue-ball path to inspect spin transitions, object-ball contact transfer, cushion speed/spin losses, and resting points, with **Back / Next** navigation and a leader line that keeps the inspected point clear.
- **Rolling Run-Out Planning:** Accept shots step-by-step with **Next**, step back with **Prev**, edit tip, speed, or pocket on any focused shot, and keep a full look-ahead window as you move through the rack.
- **Fallback Advice:** Suggests a two-ball combination, one-rail kick, or basic safety when no direct pot is available or make probability is low.
- **First-Run Notice & Bundled Legal Docs:** Built-in Terms of Use, Privacy Policy, and Third-Party Notices under **About & Legal**.

### Improved
- **Unified Ball & Cushion Physics:** Every ball tracks full velocity and spin under one sliding-then-rolling cloth law with Han cushion rebounds, contact throw compensation, and accurate soft-stroke power transfer.
- **Make Probability:** Computed as aim-error probability mass inside the pocket entry window with blocker shadows.
- **Table & Photo Polish:** Cushion-nose table detection, photo framing guide, magnifying loupes, transparent zoom bar with fullscreen shortcut, and a fixed-height Cue Ball Sandbox card that never shifts under your finger.

### Fixed
- **9-Ball & 10-Ball Extra Drops:** Edited shots that legally pot the target ball and drop an extra ball can now be accepted and continued (or complete the rack when the game ball drops).
- **Onboarding & Navigation:** Table preset selection matches by table kind and nearest size rather than name, system **Back** works consistently across the welcome tour and every screen, and Android lint passes with zero errors.

## [0.1.0] - 2026-11-17

### Added
- **Initial Offline Trainer:** Top-down interactive table editor and shot planner for 8-Ball, 9-Ball, 10-Ball, UK 8-Ball, and Snooker.
- **Multi-Shot Strategy & Spin:** Expectimax run-out planner, position heat zones, problem-ball breakout detection, and a 2D cue-tip spin selector.
- **Photo Import:** Camera and gallery import with automatic table/ball detection and manual ball correction.
- **Calibration, Learning & Tools:** Cloth/rail/throw calibration sessions, level check, 2D/3D tutorials and drills, offline rules search, break-speed meter, and scorekeeper with shot clock.
