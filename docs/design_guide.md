# Runout UX/UI Design Guide

Binding visual, structural, and interaction guide for `composeApp/` (`commonMain`, `androidMain`, `iosMain`). Built for Compose Multiplatform `1.7.3` + Material Design 3 across Android (API 26–35) and iOS.

> **Guiding Principle:** Keep **100%** of the physics, computer vision, and multi-shot strategy power under the hood; surface only the **20%** a player needs for the exact decision in front of them.

---

## 1. Purpose, Research Foundation & Baseline Audit

### Research Principles Used
1. **Material Design 3 Navigation & Ergonomics:** Bottom `NavigationBar` for **3–5 primary thumb-zone destinations**; `ModalNavigationDrawer` (Side Menu) for infrequent settings and secondary tools; `TabRow` strictly for sibling filters *within* a screen; `ModalBottomSheet` for temporary contextual choices (30%–70% height); explicit `WindowInsets.safeDrawing` inside `Scaffold`; minimum **48×48 dp** touch targets with `>= 8 dp` separation.
2. **Nielsen Norman Group Progressive Disclosure (2-Level Cap):** Always protect the default view for 80%–90% of routine actions, expose transparent paths to **Pro / Advanced** controls, use **tap-to-reveal** tooltips (never hover on touchscreens), and keep disclosure to **two levels maximum** (`Simple` -> `Pro` / sheet / accordion) so players never get lost.
3. **Hick's Law & Gestalt Perception:** Cut visible decision choices at any moment so scan time stays low; apply **Gestalt Proximity (3:1 ratio)** (`24 dp` between distinct sections vs. `8 dp` from a section header to its own controls) and **Figure-Ground** (hero table vs. dimmed modal sheets) instead of cluttering screens with divider lines.
4. **Sports-Coach & Camera-Analysis Continuity:** Minimize time-to-first-analysis (< 30 s onboarding), tie skill calibration directly to visible value (terminology & overlay density adapt immediately), and surface a smart **"Continue Last Table"** card rather than dropping returning players into an unexplained state.

### Baseline Audit of the First Prototype

The problems found in the first prototype, kept as the reason for the design below. The shell was rebuilt on the four bottom tabs and the side menu (`navigation/AppRoutes.kt`), so `AppTab` no longer exists.

| Current Issue | Observed Where | Player Impact | Design Guide Fix |
|---|---|---|---|
| System status bar overlaps top tabs | `MainActivity.kt` (`enableEdgeToEdge()`) + `App.kt` (raw `ScrollableTabRow` without insets) | Clock and battery collide with tab text on modern phones. | Wrap app shell in `Scaffold(contentWindowInsets = WindowInsets.safeDrawing)` + `TopAppBar`. |
| 6 crowded top tabs mix core play with utilities | `App.kt` (`AppTab`: `Table & Planner`, `Photo Scan`, `Calibration`, `Tools & Coach`, `Player & Ball Set`, `Rules & FAQ`) | First-time user has no idea where to start or what the app does. | **4 bottom nav tabs** (`Home`, `Plan`, `Learn`, `Rules`) + **Side Menu Drawer** (`☰`) for tools, calibration & profile. |
| No obvious way to take or pick a real photo | `PlatformCameraController.android.kt` only returns `SampleCapturedPhotos`; `PhotoCaptureAndConfirmScreen.kt` opens directly on preset chips | User taps Photo Scan expecting a camera/gallery picker and only sees synthetic presets. | Dedicated 3-step **Photo Wizard** with large **Take Photo** + **Import from Gallery** actions first (`Try a Sample` moved to a bottom helper link). |
| Pool table buried below 6 stacked control rows | `App.kt` (`RunoutPracticeScreen` stacks Presets, Table Size, Game & Group, Horizon, Overlays, Speed Scale, Object Balls `+ / -` above `PoolTableCanvas`) | User sees 20+ filter chips before even seeing the pool table or #1 shot. | Put **Table Canvas + #1 Shot Card above the fold**; move Game/Table, Object Ball Tray, and Overlays into **Modal Bottom Sheets** + **`Simple \| Pro`** toggle. |
| Raw physics jargon & metrics exposed by default | `App.kt`, `PhotoCaptureAndConfirmScreen.kt` (`μr`, `ec`, `EV`, `HSV H=196.2°`, `squirt`, `sigma`) | Everyday or beginner pool players feel intimidated and close the app. | **Skill-aware Simple Mode** translates physics into plain English + **tap `ⓘ` tooltips**; full telemetry moves to **Pro Mode** & **Collapsed Accordions**. |
| Flat 10–12 dp spacing everywhere | `App.kt`, `ExtrasAndToolsScreen.kt`, `CalibrationScreen.kt` (`Arrangement.spacedBy(10.dp)` / `12.dp`) | Section headers sit equidistant from the card above and controls below; hard to scan. | Enforce **8 dp spatial grid**: `24 dp` between sections, `8 dp` header-to-content, `12 dp` between cards, `16 dp` card padding. |
| Multiple stacked scroll containers & inline diagnostics | `PhotoCaptureAndConfirmScreen.kt`, `ExtrasAndToolsScreen.kt`, `RulesAndProfileScreens.kt` | Endless scrolling makes locating rules, drills, or 3D tutorials exhausting. | Collapsed accordion cards for Rules & diagnostics; dedicated full-screen viewer for 2D/3D walkthroughs & drills. |

---

## 2. User Personas & Skill-Aware Adaptation

> **"If I'm new to pool, should the app know?"**
> **Yes.** Asking skill level once at onboarding lets Runout automatically match wording, shot lookahead, visual overlays, and recommended starting guides to the player — and players can switch tiers anytime in **Side Menu -> Player Profile**.

Mapped directly to `ExperienceLevel` (`BEGINNER`, `INTERMEDIATE`, `ADVANCED`) in `:engine`. **These three names are the only names the levels have**, on every screen that names one: setup, *Skill Level* in Player Profile, the side menu (*"Casual / League • 9 ft Pool"*), Home's profile badge, the plan card and the breakdown. *Pro* names only the display mode, never a level:

| Dimension | **New to Pool** (`BEGINNER`) | **Casual / League** (`INTERMEDIATE`) | **Advanced / Competitive** (`ADVANCED`) |
|---|---|---|---|
| **Default UI Complexity** | **Simple Mode** (locked-clean unless user manually switches to `Pro`) | **Simple Mode** (1-tap `Simple \| Pro` switch in Top Bar) | **Pro Mode** unlocked immediately |
| **Shot Label Language** | Plain English only: *"Aim here • Medium speed • Soft follow"* | Plain English + `Speed 5 · Medium · about 2 table lengths` + key `Make %` | Full readout: `Speed 5/10 · 5.08 m roll · 1.00 m/s`, `Cut 28°`, `Tip (-0.2R, +0.3R)`, `Squirt/Throw` |
| **Table Overlays & Default Horizon** | Primary aim line + ghost ball + cue-ball path; defaults to `2-Ball` lookahead | Primary shot + next-ball position zone; defaults to `3-Ball` lookahead | Full aim chain + **Heat Zone**, **Landing Cloud (95% ring)**, problem-ball halos; defaults to `3-Ball` lookahead (`1-Shot`–`5-Ball`, `Full rack` & `Deep Run-Out` in `Shot Options` for all levels; the `Defaults` screen sets the starting length) |
| **Cue Spin Controls** | Hidden behind *"Add Basic Spin (Optional)"* pill (`Stun`, `Follow`, `Draw`) | Quick 4-preset spin chips (`Auto`, `Stun`, `Follow`, `Draw`) | Full interactive **2D `CueTipSelectorCanvas`** + squirt/swerve/throw breakdown |
| **Home Quick-Start Card** | **"Start Here: 8-Ball Basics"** (2D/3D walkthrough) + **"Rules Lookup"** | **"Resume Last Table"** / **"Scan Photo"** + **"Weekly Practice Drill"** | **"Scan Photo"** + **"Saved Tables"** + **"Table Calibration & Drills"** |
| **Learning Helpers** | `ⓘ` tap glossary chips visible on terms (`Ball in Hand`, `90° Stun`, `Kitchen`) | Contextual `ⓘ` tooltips on physics terms (`Heat Zone`, `Breakout`) | Quiet metrics; tooltips available on `ⓘ` icons when tapped |

**One speed scale.** Every screen uses the same `0`–`10` speed scale in quarter units (`7`, `7.25`, `7.5`, `7.75`; written without trailing zeros, never `7.50`), defined by how far a ball rolls: unit 5 is a lag (two lengths of a 9 ft table, 5.08 m) and unit 10 is 4.20 m/s. Five words name the effort, and they mean the same range on every screen, My Stats included: **Touch** up to 2, **Soft** above 2 up to 4.5, **Medium** above 4.5 up to 7, **Firm** above 7 up to 8.5 and **Power** above 8.5. Simple mode names the effort and the distance in table lengths (`Speed 4 · Soft · about one table length`), never `m/s` or `/10`; Pro mode shows the unit, the roll in metres and the speed (`Speed 4/10 · 2.86 m roll · 0.75 m/s`). The speed pickers move in quarter steps, and their step buttons are labelled only `−` and `+`. Skill level only sets the highest speed the planners suggest (8, 9.5 or 10).

---

## 3. First-Run Onboarding Flow ("What Does This App Do?")

**Before the tour: "Before you start" acknowledgement.** A full-screen notice (not a dialog) comes first, once per version of the Terms of Use. It states that shot lines and plans are estimates used at the person's own risk, with **I agree** (primary) and **Not now** (secondary, 48 dp). Nothing is pre-ticked, and tapping outside cannot dismiss it. **Not now** keeps the person on the screen with a short note that Runout cannot be used without agreeing. The names *Terms of Use* and *Privacy Policy* are links that open the documents in the app, and **Back** returns to this screen. The accepted version is stored with the setup preferences; people who finished setup before this screen existed see it once, and it returns whenever the terms version changes.

**About & Legal.** A Side Menu entry under *Settings & Help* opens a pushed full-screen route (`← Back` returns to the previous screen) with the plain-language summary and one row per bundled document: Terms of Use, Privacy Policy, Third-party notices and the Apache-2.0 and BSD 3-Clause licence texts. Everything is bundled and readable offline; the texts are generated from `docs/legal/` at build time, so the files there are the only source.

Shown **once** on fresh install (persisted flag) and replayable anytime via **Side Menu -> Replay Welcome Tour**. Strictly **3 screens**, under **30 seconds**, with a `Skip` action always visible in the top-right.

```
[Step 1: What Runout Does]  -->  [Step 2: Your Experience]  -->  [Step 3: Default Game & Table]  -->  [Home]
   (3 visual cards)                (3 skill cards)                (Game + Table size chips)
   [Get Started] / Skip            [Continue] / Back              [Start Practicing]
```

### Step 1 — Welcome & Capabilities
- **Headline:** *"Your offline pool coach & shot planner."*
- **3 compact cards answering "What can I do here?":**
  1. **Snap or Build a Table** — Take a table photo, import from gallery, or drag balls manually.
  2. **See Your Best Shot** — Get clear aim lines, speed guidance, and multi-shot position plans (1–5 shots ahead, the full rack or Deep Run-Out).
  3. **Learn Rules & Drills** — Search offline rules and scrub interactive 2D/3D shot breakdowns.
- **Footer:** Filled CTA **`Get Started`**, Text CTA **`Skip & Explore`** (defaults to `Casual / League`, `8-Ball`, `9-ft Pool`).

### Step 2 — Skill Level Selection
- **Headline:** *"How familiar are you with pool?"*
- **Subtext (explains why we ask):** *"This adjusts how much physics detail and coaching appears on your table."*
- **3 tappable radio cards (48 dp+ height, clear 1-line summary):**
  - **`New to Pool`** — *"Clear aim lines, plain language, and step-by-step 8-Ball guides."*
  - **`Casual / League`** — *"3-ball shape plans, speed scale (1–10), and quick spin tips."* *(Recommended default)*
  - **`Advanced / Competitive`** — *"Full 2D English, heat zones, landing clouds, and cloth/rail tuning."*

### Step 3 — Default Game & Table Size
- **Headline:** *"What do you usually play?"*
- **Group 1 — Favorite Game (single-select chips):** `8-Ball`, `UK 8-Ball (Blackball)`, `9-Ball`, `10-Ball`, `Snooker`
- **Group 2 — Typical Table Size (single-select chips):** `7-ft Bar Box`, `8-ft Home`, `9-ft Pro`, `12-ft Snooker`
- **Footer:** Filled CTA **`Enter Runout`** -> lands directly on **Home**.

---

## 4. Landing Screen (`Home`) & Session Continuity

> **"Should the user continue last saved or reset?"**
> **Auto-save the active rack silently, show a clear `"Continue Last Table"` card on `Home`, and never force a silent overwrite.** Launching directly into an old or random preset rack without context confuses both beginners and returning players.

### Continuity Rules
1. **Returning with an active/modified rack:** Top of `Home` displays the **Continue Last Table Card** showing game, 8-Ball group (or *"Group needed"*), ball count, and timestamp (e.g., *"8-Ball • Solids • 7 balls left • Today, 12:10"*).
   - **Primary CTA:** **`Continue`** -> jumps straight to `Plan` with exact ball positions, cloth settings, and shot selection intact.
   - **Secondary action:** **`Discard / Reset`** -> triggers a lightweight confirmation dialog (*"Clear your unsaved table layout?"* `[Keep]` / `[Reset]`).
2. **Fresh install or after explicit Reset:** No Resume card is shown; `Home` centers on **Scan or Import Table Photo** and **New Table**.
3. **Reset inside `Plan`:** Never place a raw `Reset` button right next to primary shot controls where an accidental thumb tap wipes dragged balls. Put **`Reset Rack`** inside the Top App Bar `⋮` overflow menu with a confirmation dialog if balls were moved, plus a brief snackbar **`Table reset` `[Undo]`**.

### `Home` Screen Card Order (Top to Bottom)
1. **Top App Bar:** `☰` Side Menu button | **`Runout`** title | Mode pill (`Simple` or `Pro`)
2. **Continue Last Table Card** *(conditional — only when a modified/saved session exists)*
3. **Primary Capture Card (Hero CTA):** **`Scan or Import Table Photo`** (*"Take a photo or choose one from your phone"* -> opens Photo Wizard Step 1)
4. **Build Manually Row (2 equal cards side-by-side):**
   - **`New Table`** (*Opens `Game & Table Setup` bottom sheet with presets + blank rack*)
   - **`Saved Tables`** (*Quick-pick a calibrated venue/home table profile*)
5. **Tailored For You Section** *(changes by skill level)*:
   - `BEGINNER`: **`Start Here: 8-Ball Basics Walkthrough`** + **`Quick Rules & Pool Terms`**
   - `INTERMEDIATE` / `ADVANCED`: **`Scored Drills & 2D/3D Walkthroughs`** + **`Rules & UK/League Variations`**
   - **`Your training plan`:** from 20 recorded shots, when the advisor has a drill for the player, this card takes the place of the second card (the drill title and the reason) and opens `My Stats & Training`.

---

## 5. Navigation Architecture: Bottom Bar, Side Menu & Dedicated Views

Replace the 6-tab top `ScrollableTabRow` with a **2-tier Material 3 navigation architecture**:

### Tier 1 — Primary Bottom `NavigationBar` (4 Destinations, Always Thumb-Reachable)

| Tab | Icon (Outlined / Filled) | Owns | Top Bar Right Actions |
|---|---|---|---|
| **Home** | Home | Session resume, Scan Photo hero CTA, New/Saved Table, skill-based quick starts | Profile / Skill badge pill |
| **Plan** | Sports / GridView | Interactive pool table hero, active shot / run-out card, quick action bar | **`Simple \| Pro`** toggle pill + **`⋮`** menu (`Fullscreen Landscape Table`, `Scan or Import Photo`, `Set up on my table`, `How does this table play?`, `Game, Table & Presets`, `Saved Table Profiles`, `Reset Table`) |
| **Learn** | School / PlayCircle | 3 internal sub-tabs (`Walkthroughs`, `Tutorials`, `Drills`) + Practice Log summary | Filter by Game (`All / 8-Ball / 9-Ball / Snooker`) |
| **Rules** | MenuBook / Search | Instant offline search bar, game filter chips, collapsible rule cards | Clear query button inside search field |

*Bottom Bar Rules:* Always visible on the 4 top-level tabs; **hidden** inside full-screen wizards and players (`Onboarding`, `Photo Scan Wizard`, `Drill Guide`, `2D/3D Interactive Player`, `Calibration`, `Tools`, `Defaults`, `My Stats & Training`) so horizontal sliders and edge drags never collide with tab switches.

### Tier 2 — Side Menu (`ModalNavigationDrawer`, `☰` on Top-Level Screens)

```
+----------------------------------------------+
|  [Header - 16dp padding, SurfaceMid]         |
|  Alex • Casual / League                      |
|  Table: Standard 9-ft Pool                   |
|  Mode:  [ Simple | Pro ]                     |
+----------------------------------------------+
|  TABLE & CAPTURE                             |  <- 12dp labelSmall, muted
|   [Camera]  Scan or Import Photo             |
|   [Table]   Drill guide                      |
|   [Tune]    Table Calibration & Saved Tables |
+----------------------------------------------+  <- 1dp subtle HorizontalDivider
|  MATCH & PRACTICE TOOLS                      |
|   [Snooker] Snooker Break & Safety Coach     |
|   [Speed]   Acoustic Break-Speed Meter       |
|   [Timer]   Scorekeeper & Shot Clock         |
|   [Person]  My Stats & Training              |
|   [History] Practice Drill Log               |
+----------------------------------------------+  <- 1dp subtle HorizontalDivider
|  SETTINGS & HELP                             |
|   [Person]  Player Profile & Ball Set        |
|   [Tune]    Defaults                         |
|   [Tour]    Replay Welcome Tour              |
|   [Shield]  Offline & Photo Privacy          |
|   [Info]    About & Legal                    |
+----------------------------------------------+
|  Runout v0.14.4 (Build 59) • What's New      |  <- labelMedium, muted; "What's New" underlined
+----------------------------------------------+
```

The version line at the foot of the menu is the menu's only way into **What's New** (the release notes): the words *What's New* are underlined as its link, and the whole line is the touch target (at least `48 dp`). There is no separate *What's New* item. *About & Legal* also links to it.

`Drill guide` opens a dialog (*"What do you want to set up on your table?"*) listing `Current table` and the drills of the catalogue. `Defaults`, `My Stats & Training` and the `Drill guide` are pushed routes: Back returns to the tab they were opened from.

### Top App Bar Rules (`Scaffold` + `TopAppBar`)
- Always pass `contentWindowInsets = WindowInsets.safeDrawing` to `Scaffold` so content **never collides with the phone status bar, camera cutout, or gesture pill**.
- Top-level screens show **`☰`** on the left; dedicated sub-screens show **`← Back`** on the left and omit the Bottom Bar.
- **System Back (Android).** One rule, most local first: an open bottom sheet closes; then the navigation drawer; then the fullscreen table is left (a drag of the cue-ball stop is cancelled, and a path-inspector card on the table closes, before any of these); a legal document (or **What's New** opened from About & Legal) returns to About & Legal; the Drill Guide steps back from step 3 to 2 to 1 first; any other pushed route (Photo Scan, Calibration, Defaults, My Stats & Training, What's New from the drawer, a tool, a player) returns to the tab it was opened from; a tab other than Home goes to Home; on Home Back leaves the app. On the first-run "Before you start" notice Back never skips it: from a document it returns to the notice, and on the notice it leaves the app. On the welcome tour, Back on step 2 or 3 returns to the previous step, and on step 1 it leaves the app. The `← Back` button goes to the same place as the system button.
- **Table state.** The balls, rules, table and active calibration profile are changed through one set of operations, so the same rules hold everywhere: the pocket size chosen for the session survives a calibration profile, a table-size change, a starting layout and a photo scan; a photo scan replaces only the balls and, when the surface setting on the scan screen was left alone, keeps the table's cloth, ball friction and calibration profile (another table size of the same kind is taken, which ends the profile); a cloth set on the scan screen is applied to the table and ends the active profile, like any cloth edit; applying a profile never changes the table's kind or ball size, and a profile for the other kind of table is refused with a message; a blank table and every starting layout use the table's own ball size (snooker balls on a snooker table); table kind and size, not the table's name, decide what is selected. What the player says about how the table plays (speed, pockets, rails and hard shots, from the table feedback sheet) goes into the saved table itself, so it does not end the active profile the way a cloth edit does; with no saved table in use, saving the feedback creates one from the table in use. A table calibrated with the drills keeps its measured speed and rails and takes only the pocket cut and the hard-shot limit. A later feedback replaces the effect of the earlier one. The ball positions after a played shot replace only the balls: the table, its profile and the pocket size stay. The saved tables, their cloth and the feedback are stored on the device. So is the table in use (the balls, the rules, the table's size, pockets and cloth, which saved table is in use and the plan length set for it): it is written a moment after it last changes and when the app goes to the background, and read back at the next start, which also brings back the Continue Last Table card; a saved table that no longer exists is dropped from it. The rolling plan is not stored; it is worked out again from the table. `Reset` on Home clears the stored table (Undo writes it again), and deleting the shot history leaves it alone.
- Maximum **2 actions** on the right of `TopAppBar`.

---

## 6. Photo Capture & Import Flow ("How Do I Take or Add a Photo?")

Photo entry must be **unmistakable** and reachable in **1 tap** from `Home` and **1 tap** from `Plan` (`Camera` button / `⋮` -> `Scan Photo`), opening a focused **3-Step Dedicated Screen**:

```
Step 1: Choose Photo Source        Step 2: Frame & Fix Balls         Step 3: Confirm Game & Group
+-----------------------------+    +----------------------------+    +----------------------------+
| <-  Scan or Import Photo    |    | <-  Step 2 of 3: Check     |    | <-  Step 3 of 3: Confirm   |
|     Step 1 of 3             |    |     [Quality: Good (Green)]|    |                            |
|                             |    +----------------------------+    | Suggested: 8-Ball (94%)    |
|  [ Camera Icon ]            |    |  [Photo w/ 4 Corner Handles|    | (•) 8-Ball   ( ) 9-Ball    |
|  ( Take Table Photo )       |    |   + Ball #Badges Overlay]  |    |                            |
|  Uses camera in memory;     |    +----------------------------+    | Choose Your Group (Req.):  |
|  no location saved.         |    | Tap cloth: add; ball: fix  |    | [Solids] [Stripes] [Open]  |
|                             |    | [Undo] [Redo] [Reset]      |    |                            |
|  ( Import From Gallery )    |    | Your table: drag to move   |    | [! Planning Paused Card    |
|  Pick PNG/JPG from phone.   |    | v Table Speed & Rails      |    |  if #8/#9/#10/#0 missing]  |
|                             |    |   (Collapsed: Standard)    |    |                            |
|  -- Quick Framing Tips --   |    | v Detection Diagnostics    |    | CTA:                       |
|  • Show all 4 rail corners  |    |   (Collapsed - Pro)        |    | [ Plan My Run-Out ]        |
|  • Avoid harsh overhead glare    | [ Back ]   [ Next: Confirm ] |    | or [ Edit Table (Paused) ] |
|                             |    +----------------------------+    +----------------------------+
|  Try a built-in sample v    |
+-----------------------------+
```

### Step 2 — Check Corners & Balls

The app bar reads `Step 2 of 3 • Check Corners & Balls` (`Step 2 of 2 • Check the table` in update mode). The step shows one table twice, and each view has one job. The **photo** is for detection: the box, and which balls are there. The **table view** under it is for positions: balls are moved there and only there. Both views always show the same balls; a ball moved on the table view is drawn on the photo where it now is.

```
+--------------------------------------+
| <-  Scan Table Photo                 |  TopAppBar
| Step 2 of 3 • Check Corners & Balls  |
| 9-ft 9-Ball (Foot-End Angled) [Good] |  quality pill
+--------------------------------------+
| Match the box to the playing surface |  card A, titleSmall
| Each side of the box follows ...     |  box hint, labelSmall
| Drag a corner to fit the box. Tap    |  ball hint, labelSmall
| the cloth to add a ball the scan     |
| missed; tap a ball to fix or remove. |
| ( Clear balls )   ( Reset corners )  |  48 dp outlined
| > What is the table box?       Hide  |  guide
| +----------------------------------+ |
| |   HL o------------------o HR     | |  photo, 12 dp dark inset at 1x
| |       (3)    (1)                 | |  markers 0.8 r, numbers 8 sp
| |          (7)     (5)             | |  pinch 1x to 6x
| |  FL o----------------------o FR  | |
| +----------------------------------+ |
| [-][+]  [Fit]           [o Outlines] |  photo strip, 48 dp
| Found ball #4 here.            Hide  |  status line, live region
| +- Ball #3 ---------- Remove  Done + |  only while a ball is selected
| | [Cue] [1] [2] [3*] ... [15]      | |  * = number already on the table
| +----------------------------------+ |
+--------------------------------------+
| [Undo] [Redo]      Reset to detected |  history bar, 48 dp
+--------------------------------------+
| Your table (8 balls)                 |  card B, titleSmall
| +- ! Duplicate numbers ------------+ |  only while numbers repeat
| | 2 balls are numbered 3      Fix  | |
| +----------------------------------+ |
| +----------------------------------+ |
| |  top-down table: drag to move    | |  ball-drag magnifier
| +----------------------------------+ |
| Drag a ball to move it. Tap a ball   |
| to change its number. Swipe left to  |
| remove it.                           |
| ( (3) Ball #3 · 1      [Duplicate] ) |
| ( (3) Ball #3 · 2      [Duplicate] ) |
| ( ... )                              |
| Pro: camera height, ball-centre error|
+--------------------------------------+
| v Table Speed & Rail Bounce          |
| v Capture Quality & Telemetry (Pro)  |
| ! Two cue balls. Change or remove... |  only while blocked
| ( Back )      ( Next: Confirm Game ) |
+--------------------------------------+
```

**Order on the screen.** Card A (box and photo), the history bar, card B (table view, conflicts and the ball list), then the cloth and telemetry accordions and **Back** / **Next: Confirm Game**. The table view comes straight after the photo, so both can be compared without scrolling past metrics; the Pro tiles (*Est. 3D Camera Height*, *Median Ball-Centre Error*) move to the end of card B. Card B's title is `Your table (n balls)` in both modes (`n` counts every ball, duplicates included); the long Pro title *3D Rectification, Frozen Balls & Identity Review* is gone. Spacing follows §8: `24 dp` between the cards and the history bar, `8 dp` from a card title to its content, `16 dp` screen margins, `12 dp` card padding.

#### The Photo View: Detection Only

Nothing on the photo can be dragged except the four corner handles. A ball is added by tapping where it is, removed or renumbered by tapping it, and moved on the table view (below).

| Gesture | Where it starts | Result |
|---|---|---|
| Tap | Empty cloth on the playing surface (see below) | Looks for a ball around the tap. Found: it is added at the centre it was found at. Not found: a ball is added at the tap with the number its colour suggests. One history entry. |
| Tap | Outside the playing surface | Refused. A `DangerCoral` ✕ ring (`12 dp`, `2 dp` stroke) flashes at the point for `400 ms` (no flash with animations off) and the status line says why. Nothing is added; no history entry. |
| Tap | A found ball (its target) | Selects it: a `PrimaryCyan` ring on the photo, the table view and the list row, and the ball panel opens under the photo strip. Tapping the selected ball again, or **Done**, deselects. |
| Press and hold (`400 ms`), then slide | Anywhere on the photo | Precision aim: the corner magnifier appears with its crosshair on the point under the finger and follows the slide; lifting acts like a tap at the crosshair (add, refuse or select). A second finger, or sliding out of the view, cancels. |
| One-finger drag | A corner handle's target | Moves the corner, with the magnifier (as today). One history entry on release. |
| One-finger drag | Anywhere else, zoomed in | Pans the photo. |
| One-finger drag | Anywhere else, at `1×` | Not consumed: the screen scrolls. |
| Two fingers | Anywhere | Pinch zooms and pans (Zoom and Pan, below). Cancels a tap, a hold or a corner drag in progress; a cancelled corner goes back to where the drag began. |
| Double tap | — | No meaning of its own: two taps. A tap must answer at once, and a double-tap gesture would hold every tap for about `300 ms` and turn two quick adds into a zoom. |

**The playing surface.** The same surface the physics and ball placement use: inside the cushion noses, plus each pocket's mouth up to its fall edge (§8, Table Rendering), mapped onto the photo through the box. Automatic detection keeps only balls whose centre is on it; a tap is held to the same rule:

- A tap up to one ball radius outside the surface is still searched, because a fingertip on a ball frozen to a cushion often lands on the cushion. The ball that is found must have its centre on the surface, as for automatic detection; if not, nothing is added and the status line says *"No ball found on the cloth there."*
- A tap further out is refused with *"That's outside the playing surface. Tap the cloth inside the cushions."*
- A ball added without detection (from its colour) is placed at the tap, moved onto the surface if the tap was just outside it.
- A ball can be added even when every number is in use: it takes the number its colour suggests and shows as a duplicate (Ball Numbers and Duplicates, below).
- While the box is twisted (the existing *"The box is twisted…"* warning), taps on the photo are refused with that warning instead, since there is no surface to test.

**A drag on a ball.** Balls do not move on the photo. A one-finger drag that starts on a ball pans (zoomed in) or scrolls (at `1×`) like any drag, and the first time in a session the status line adds *"Balls move on the table view below. Drag them there."*

**Corner handles and balls together.** Handles keep their own target, a `24 dp` radius around the handle in screen space at every zoom. When a handle's target and a ball's target overlap (a ball in a corner pocket's jaws): a touch that moves past the touch slop drags the handle; a tap selects the ball; a tap on a handle with no ball under it does nothing. Changing the box looks for the balls again inside the new box (as today), which replaces the balls on the photo; when that discards any ball edits, the status line says *"The box changed, so the balls were found again. Undo brings back your edits."* Fitting the box before fixing balls is the expected order, and the hint text puts it first.

**Ball panel (a ball is selected).** A `Surface` (`10 dp` corners, `1 dp` `PrimaryCyan` border at 55 %) under the photo strip:

- Title row: the ball swatch, `Ball #3` (`Ball #3 · 2` for a duplicate, `Cue ball` for the cue), and on the right **Remove** (text, `DangerCoral`) and **Done** (text), each a `48 dp` target.
- One line under the title, `labelSmall`: *"Colour seen: red. To move it, drag it on the table view."*
- The number grid (Ball Numbers and Duplicates, below).

**Status line.** One `labelMedium` line under the photo strip with **Hide** (text, `48 dp`); it is a polite live region and is replaced by the next message. Exact copy:

| Event | Text |
|---|---|
| Looking around a tap (with a `16 dp` spinner) | *"Looking for a ball here…"* |
| One ball found | *"Found ball #4 here."* |
| Several found | *"Found 2 balls here (#4 and #12)."* |
| Added from its colour | *"Added a ball here as #4 from its colour. Tap it if the number is wrong."* |
| The number given is already used | *"Added a ball here as #3. Another ball is also #3."* |
| Tap outside the surface | *"That's outside the playing surface. Tap the cloth inside the cushions."* |
| Tap just outside, no ball on the cloth | *"No ball found on the cloth there."* |
| Removed | *"Removed ball #3."* |
| Number changed | *"Ball #3 is now #1."* |
| Number changed to one in use | *"Ball #3 is now #1. Another ball is also #1."* |
| Clear balls | *"Cleared 7 balls. Tap the cloth to add balls."* |
| Box changed and edits discarded | *"The box changed, so the balls were found again. Undo brings back your edits."* |
| Reset to detected | *"Balls are back to what was detected."* |
| Undo / Redo | *"Undone: removed ball #3."* / *"Redone: removed ball #3."* |

A tap while a search is still running is ignored (the search takes well under a second); the status line keeps *"Looking for a ball here…"*.

#### Zoom and Pan

| Property | Rule |
|---|---|
| Range | `1×` (the whole photo fits the view) to `6×`, the same as the drill guide's photo (§9.D). |
| Gestures | Pinch zooms around the fingers' midpoint; two fingers pan; one finger pans only when zoomed in (Photo View table). No double-tap zoom. |
| Visible control | The **photo strip** under the photo: the shared stepper (`RunoutStepper`, §8) with content descriptions *"Zoom out"* / *"Zoom in"*, stepping through `1×`, `1.5×`, `2×`, `3×`, `4×`, `6×` (a pinch can stop anywhere between; the buttons go to the next step). `−` is disabled at `1×`, `+` at `6×`. Then **Fit** (icon button `⤢`, `48 dp`, content description *"Fit whole photo"*), disabled at `1×`. The buttons zoom around the selected ball when it is in view, otherwise around the centre of the view; each change animates over `150 ms` (instant with animations off). |
| Zoom read-out | While zooming and for `1 s` after, a bubble centred at the top of the view shows the level (`2.5×`), in the slider bubble's look (§8: fill `#0F172A` at 90 %, white `labelLarge`, tabular figures), not in the accessibility tree. The strip carries no permanent read-out, so it fits a narrow screen. |
| Why under the photo | Nothing is drawn over the photo but its own marks: a control in a corner of the view would sit on a corner handle (the near corners are usually at the bottom of the photo). |
| Inset | At `1×` the photo is drawn with `12 dp` of the dark viewfinder backdrop on every side, so a handle on the photo's edge is fully visible and its whole target is reachable. Panning stops when that inset reaches the view's edge. |
| View size | The view keeps the photo's aspect ratio and is at most 60 % of the screen height; a taller (portrait) photo is letterboxed on the dark backdrop. |
| Targets at zoom | Ball and handle targets are in screen space and do not shrink: a ball's target is a circle of radius `max(24 dp, r + 8 dp)` around its centre (`r` below), the nearest centre wins where targets overlap; a handle's is `24 dp`. Handles, labels and number text stay the same screen size at every zoom; only the photo and the ball rings scale. |
| Corner drag at zoom | Zoom stays as it is. While the finger is within `24 dp` of the view's edge the view pans toward that edge (up to `300 dp/s`), until the photo's inset reaches it. |
| Magnifier | The existing corner magnifier (radius `56 dp`, at most a quarter of the view's short side, `42 dp` above the finger, `2.5×` of what the view shows) serves corner drags and press-and-hold aiming at every zoom, since the finger hides the point whatever the zoom. Its badge reads `HL · where cushion edges cross` for a corner and *"Add a ball here"* when aiming (*"Ball #3"* when the crosshair is on a found ball). |
| Kept | Zoom and pan are not edits: no history entry. They are kept when going to Step 3 and back, and reset to `1×` with a new photo. |

#### Found-Ball Markers and Outlines

Sizes are given against `r`, the ball's projected radius: the table's ball radius mapped through the box at the ball's centre (the mean of the local scale across and along the table), times the zoom, in screen dp. On a phone photo `r` is usually `3`–`6 dp` at `1×`; markers therefore follow the real ball and get larger as the player zooms in. Number text does not scale.

| Element | Filled markers (default) | Outlines only |
|---|---|---|
| Ball mark | Disc of radius `0.8 r` (at least `3 dp`) in the ball's colour, stripes with their white band, a `1 dp` rim of `#0F172A` at 67 %. The real ball's edge shows around the disc, which checks that the mark is centred. | Ring of radius `r + 1 dp`, `1.5 dp` stroke in the ball's colour, just outside the real ball; a stripe's ring is dashed colour and white (`3 dp` dashes); a `0.75 dp` halo on each side of the ring in `#0F172A` at 70 % (in `#F1F5F9` at 70 % for the 8 and other balls too dark to see on cloth). Nothing covers the ball. |
| Number | `8 sp` Bold white with a `1 dp` `#0F172A` outline, centred on the disc. The cue ball has no number. | The same text on a tag (`#0F172A` at 86 %, `6 dp` corners, `3 dp` side padding) set up and to the right of the ring at 45°, `2 dp` clear of it; it moves to up-left, down-right, then down-left when it would leave the view or cover another tag, a corner or side label, or the marks of any ball (the cue ball's too). |
| Selected | `PrimaryCyan` ring at `r + 4 dp`, `2 dp` stroke | same |
| Needs review (amber `Review`) | `WarningAmber` ring at `r + 7 dp`, `1.5 dp` stroke | same |
| Duplicate number | `WarningAmber` dashed ring at `r + 7 dp` (`3 dp` dash, `2 dp` gap), in place of the review ring; the tag (outline mode) gets a `1 dp` amber border | same |
| Blocking duplicate (a second cue ball) | as Duplicate in `DangerCoral` | same |
| Moved on the table view | The disc's rim is dashed (`2 dp` dash and gap): the ball is drawn where the player put it, not where the photo shows it | the ring is dashed |

The number stays about the size it had in 0.10.0 (where it shrank with the view) while the ball mark shrinks to the ball; at `8 sp` it is readable over the photo with its outline.

**Outlines only.** A `FilterChip` at the right of the photo strip: label `Outlines`, a leading ring icon, selected = outlines only. Default off (filled). The choice is kept for the app session (in memory, like the table-box guide's *Hide*) and applies to every photo in that session, in Simple and Pro alike. Content description *"Show found balls as outlines"*, state *"On"* / *"Off"*. While a corner is dragged, markers draw as outlines whatever the setting, so the cloth near the corner stays visible.

**Labels on the photo.** No instruction text is drawn on the photo; the card's text above it carries the instructions. The only words on the photo are the corner labels, the side label and the number tags:

- *"FRAME ALL 4 TABLE CORNERS"* is no longer drawn at the top of the view (with the built-in samples it sat under the `HL` and `HR` labels).
- Corner labels (`HL`, `FL`, `FR`, `HR`, `10 sp` Bold) sit outside the box on the corner's diagonal, away from the box's centre, `14 dp` from the handle's centre, on a `#0F172A` pill at 72 %; when that would leave the view they move inside the box on the same diagonal. When the pill would come within `4 dp` of a ball's marks (the disc or ring and any review, duplicate or selection ring) or cover another label, it moves further out along the diagonal (at about `1.6×` and `2.2×` the gap), then inside the box on the same diagonal, then beyond the corner along each of its two cushion lines (the sides of the box carried on past the corner, outside the box, at the usual gap and at `0.7×` of it), to the first spot that is inside the view and free; with none free it stays where the first rule puts it. They never sit on a side of the box itself.
- The side label (*"along the cushion's front edge"*, shown until the first corner drag) sits inside the box, centred on the middle of the longest side and `24 dp` in from it, and wraps onto two lines when it is wider than 60 % of that side. It is not drawn when its pill would come within `8 dp` of a corner label, a handle's target or a ball's marks (with the built-in samples it covered `FL`, and zoomed in it can cover a ring).
- Visible handles: a `6 dp` dot (`8 dp` while dragged) inside a `14 dp` halo (`18 dp` while dragged), in `PrimaryCyan` (`WarningAmber` while dragged or when the corner was only estimated).

#### Edit History: Undo, Redo, Reset to Detected

One history for the whole review of this photo, shared by the photo, the table view and the list.

| In the history (one entry each) | Not in the history |
|---|---|
| A ball added by a tap or a press-and-hold | Zoom, pan and the outline setting |
| A ball removed (ball panel, list row **Remove**, swipe left) | Selecting a ball, opening a panel or a list row |
| A number changed, including **Swap instead** | **Keep and continue** (the duplicate confirm) |
| A ball moved on the table view (one entry per drag, on release) | The cloth and table-speed choices |
| **Clear balls** | Update mode: the *Not found — still on the table?* answers |
| A corner dragged (on release, with the balls found again in the new box) and **Reset corners** | |
| **Reset to detected** | |

- **Undo** puts back exactly the state before the entry: the corners, the balls, their numbers and moves. **Redo** reapplies the last undone entry; any new edit clears what can be redone. Up to 50 entries; the oldest drops off.
- The history belongs to the photo: going to Step 3 and back keeps it; a new photo, or leaving the scan, ends it. The 8-second *"Removed … · Undo"* banner is gone; Undo is always there.
- While a tap's search or the box's search is running, Undo and Redo are disabled; the entry is written when the search returns.
- **Reset to detected** puts the balls back to what the scan found in the current box: added balls go, removed balls return, numbers and moves are cleared. It keeps the corners (**Reset corners** does those). It is enabled only when the balls differ from that. It is one history entry, so it needs no dialog: Undo brings everything back (§10, check 11).
- It replaces **Reset IDs**. Undo, a single number change and Reset to detected cover what Reset IDs did, and the button's place beside the card title (where the long Pro title squeezed it into a one-letter column) is gone.

**History bar.** A row between card A and card B, `48 dp` high, at the screen margins, so it sits next to both views: **Undo** and **Redo** (`IconButton`s with `↶` / `↷`, `48 × 48 dp`, `8 dp` apart) on the left; **Reset to detected** (`TextButton`, one line) on the right. Content descriptions name what will happen: *"Undo removed ball #3"*, *"Redo removed ball #3"*; disabled they read *"Undo, nothing to undo"*. The row wraps (`FlowRow`): on a screen too narrow for one line, **Reset to detected** moves to its own line, right-aligned; its label is never shortened.

**Header actions in general.** A text action never shares a row with a title that cannot shrink: the title takes the remaining width (`weight(1f)`, up to two lines, ellipsis after) and the action keeps its natural one-line width; if both do not fit, the action goes on the line under the title.

#### The Table View: Where Balls Move

Card B's top-down table (the shared `PoolTableCanvas`) is the only place a ball moves.

- **Drag** a ball with one finger past the touch slop: the ball-drag magnifier shows (§9.B; badge `Ball #3`, `Ball #3 · 2` for a duplicate), the ball stays on the playing surface and cannot overlap another ball (the same rule as placing balls on the Plan table). One history entry on release. Nothing is planned here.
- **Tap** a ball: selects it on all three (photo, table view, list) and opens its list row's number grid, which is just below the table view. **Tap** empty cloth: deselects. Balls are not added on the table view: detection is the photo's job.
- The canvas keeps its own zoom pill (`−  1.0x  +`) for precise drags.
- A moved ball keeps its new place when a number changes. Its position is kept as a point on the photo (mapped back through the box), so the photo marker follows it (with the dashed rim) and both views agree. Changing the box looks for the balls again, which drops moves; Undo brings them back.
- The selected ball has the `PrimaryCyan` ring and balls that share a number the `WarningAmber` dashed ring, as on the photo (`r + 4 dp` and `r + 7 dp`, so a ball that is both shows both); a second cue ball has a `DangerCoral` dashed ring. The magnifier's badge names which of two balls with one number is held (`Ball #3 · 2`). A tap on a ball also picks it for a drag that follows (Moving a ball in a cluster, §9.B).

**Ball list.** Under the table view, with the line *"Drag a ball to move it. Tap a ball to change its number. Swipe left to remove it."* (`labelLarge`, `TextSecondary`). Rows are sorted by number, duplicates together in id order. A row shows the swatch, `Ball #3` (`Ball #3 · 1`, `Ball #3 · 2` for duplicates; `Cue ball` for the cue), *"detected as #5"* after the title when the number was changed (replacing *"(was #5)"*), and at most two badges in this order: `Duplicate` (amber; `DangerCoral` for a second cue ball), `Review` (amber), `Updated` (cyan). Pro adds the confidence (`93%`) and the position in metres; Simple shows neither (§7, no raw units in Simple). Tapping a row expands its number grid with **Remove**, as today.

#### Ball Numbers and Duplicates

Choosing a number never changes another ball. A number already held by another ball is simply used twice, and the two balls are flagged as duplicates until the player changes one or keeps both. Some public tables really do have two balls with one number (a spare from another set in place of a lost ball), and the scan cannot tell a real duplicate from a misread, so the player decides.

**Number grid** (ball panel and list rows). The 4 × 4 grid of `Cue`, `1`–`15` as today (each cell at least `48 dp` high). Above it, `labelSmall`: *"Choose its number. Numbers marked • are already on the table; choosing one keeps both."* A number held by another ball shows a `6 dp` `TextSecondary` dot at the cell's top right (content description *"3, already on the table"*); the ball's own number has the `PrimaryCyan` border. A tap applies the number at once (one history entry) and keeps the panel open.

**Swap instead (secondary).** After choosing a number another ball has, a line appears under the grid: *"Another ball is also #1."* (`bodySmall`, `WarningAmber` with a ⚠ icon) and the text button **Swap instead (that ball becomes #3)**, where `#3` is the number this ball had. It gives the other ball this ball's old number. It stays until another number is chosen or the panel closes, and Undo reverses it like any change. There is no other way to swap, and nothing swaps by default.

**Conflict card.** At the top of card B, only while some number is held twice or more: a `Surface` with `WarningAmber` at 12 % and a `1 dp` amber border (`DangerCoral` when anything blocks), `12 dp` padding.

- Title: ⚠ *"Duplicate numbers"* (`titleSmall`).
- One line per repeated number, `bodyMedium`, each with **Fix** (text, `48 dp`) on the right:
  - *"2 balls are numbered 3"*
  - For the 8, 9 and 10, the game it blocks is added: *"2 balls are numbered 9: 9-Ball can't be planned with two 9s"*, *"…8: 8-Ball and Blackball can't be planned with two 8s"*, *"…10: 10-Ball can't be planned with two 10s"*.
  - In `DangerCoral`: *"2 cue balls: planning needs exactly one"*.
- Footer, `bodySmall`, `TextSecondary`: *"Keep them if your table really has two. Runout plans each ball as the number it shows. 9-Ball and 10-Ball need each number once."* (Only 8-Ball and Blackball plan a repeated number, so the footer says so for every line rather than adding the rotation games to each one.)
- In update mode, where the game is known, a line in 9-Ball or 10-Ball names it for any number: *"2 balls are numbered 3: 9-Ball can't be planned with two 3s"*.
- **Fix** selects the later ball of that number (the higher ordinal) on all three views, scrolls its list row into view and expands its number grid.

**Moving on with duplicates.** **Next: Confirm Game** (or **Use this table** in update mode):

| State | What Next does |
|---|---|
| No repeated numbers | Goes on, as today. |
| Repeated object-ball numbers not yet kept | Opens the dialog below. |
| The same duplicates were already kept (e.g. Back from Step 3 with nothing changed) | Goes on. A change to the set of duplicates asks again. |
| Two or more cue balls | Disabled. Directly above the buttons, a `DangerCoral` line with ⚠: *"Two cue balls. Change one or remove it to go on."* |
| Update mode, a second game ball for the game being played | Disabled, with *"Two 9s. 9-Ball needs one; change one or remove it to go on."* (the game is known in update mode, so this blocks here rather than on Step 3). |
| Update mode in 9-Ball or 10-Ball, any other repeated number | Disabled, with *"Two 3s. 9-Ball needs each number once; change one or remove it to go on."* |

The dialog is a center `AlertDialog` (§7):

- Title: **Keep duplicate numbers?**
- Body: *"2 balls are numbered 3. If your table really has two, keep them and Runout plans each one as a 3. Otherwise fix the number first."* With several: *"2 balls are numbered 3 and 2 are numbered 11. If your table really has them, keep them and Runout plans each ball as the number it shows. Otherwise fix the numbers first."*
- Buttons: **Keep and continue** (confirm, goes on) and **Fix numbers** (dismiss; closes the dialog and scrolls to the conflict card). Tapping outside or Back is **Fix numbers**.
- Kept duplicates carry into planning in 8-Ball and Blackball: each ball plays as the number it shows and counts in its own group, so two 3s are two solids and the 8 is on only when both are down. 9-Ball and 10-Ball play the balls in number order and need each number once, so any repeated number blocks them (Step 3, below).

**Step 3 with duplicates.** A second game ball blocks only for the game that uses it, so it is judged on Step 3 for the chosen game: choosing 9-Ball with two 9s shows a `DangerCoral` card in place of the Planning Paused card, title *"Two 9s on the table"*, body *"9-Ball needs one 9. Go back to change or remove one, or choose another game."*, and **Confirm & Start Planning** is disabled while **Back to Corners & Balls** stays. Choosing 8-Ball with the same table plans it (the two 9s are two stripes). Any other repeated number blocks 9-Ball and 10-Ball the same way, with the body *"9-Ball needs each number once. Go back to change or remove one, or choose another game."* (title *"Two 3s on the table"*); two 8s block 8-Ball and Blackball (*"8-Ball needs one 8. …"*). The game ball is named first when several numbers repeat.

**Edit Balls tray.** The chip of a number that is on the table twice reads `3 ×2` (content description *"3, 2 balls on the table"*); a number on the table once or not at all shows the number alone. A tap on a chip still adds the ball when the number is absent and takes one off when it is present, the second ball (the higher id) first, so the tray never adds a twin: a second ball of a number comes only from the photo review.

#### Simple and Pro

| | Simple | Pro |
|---|---|---|
| Photo view, taps, zoom, outlines, history, table view, duplicates | Same | Same |
| Ball list rows | Number, ordinal and badges | Also confidence `%` and position in the chosen units |
| *Est. 3D Camera Height*, *Median Ball-Centre Error* | Hidden | Tiles at the end of card B |
| *Detection Diagnostics* | Hidden | Collapsed accordion, as today |

#### Accessibility (TalkBack)

- **Photo view.** One node: *"Table photo, 8 balls found"*, state *"Zoom 2.5 times"*, with custom actions *Zoom in*, *Zoom out*, *Fit whole photo* and *Show found balls as outlines* / *Show found balls filled*.
- **Found balls** are focusable nodes over the photo (invisible `48 dp` boxes at each marker, in list order): *"Ball 3, duplicate, needs review"*; double-tap selects; custom action *Remove*.
- **Adding by tap** has no TalkBack equivalent, because TalkBack clicks a node at its centre, not at a chosen point. Detection, the list and the table view cover the rest of the review; this limit is known.
- **Corner handles** work by touch as today.
- **Status line** is a polite live region (every message in the status table is read, also *"Removed ball #3."* and the Undo/Redo results).
- **List rows** carry custom actions *Change number* and *Remove* (the swipe has no TalkBack equivalent). The number grid's cells read *"3"*, *"3, already on the table"*, *"3, selected"*.
- **Conflict card** title is a heading; each line and its **Fix** merge into one node, *"2 balls are numbered 3. Fix, button"*.
- **Disabled Next** is read with its reason: the reason line is announced when it appears and is the button's state description.
- **Dialog** is announced with its title by the system.
- Every control here is at least `48 × 48 dp` with `8 dp` between neighbours (§8).

#### Narrow and Wide Screens

- **360 dp wide** (the reference phone): card A's content is `304 dp` wide; the photo strip (stepper `104 dp`, **Fit** `48 dp`, `Outlines` chip about `100 dp`, gaps) fits on one line.
- **Below 340 dp:** the `Outlines` chip drops its leading icon; if the strip still does not fit, the chip moves to its own line, right-aligned. The history bar wraps as above. The grid stays 4 × 4 with cells shrinking to no less than `48 dp`; conflict lines wrap, with **Fix** on the right of the first line.
- **Font scale up to 200 %:** the status line, hints and conflict lines wrap; nothing is cut; buttons keep one line by letting their row wrap.
- **Wide screens (`≥ 840 dp`):** card A and card B sit side by side (each half the width, `24 dp` apart), with the history bar centred under both (at most `480 dp` wide), so photo and table view are compared at a glance. Below `840 dp` the cards stack as above.

### Photo Update Mode (after a played shot)

Opened from **Take a photo** on the `Played` sheet (§9.B); the app bar reads `Update the Table`. The same screen runs in two steps, `Step 1 of 2` **Choose a Table Photo** and `Step 2 of 2` **Check the table**, with no game or group step and no cloth card. The detected balls are matched to the balls the table is expected to hold, so each keeps the number it has on the table, also two balls of one colour family; a ball that moved further than expected, or whose colour disagrees, carries the amber **Review** badge. Each expected ball the photo did not show gets *"Ball #n: Not found — still on the table?"* (or *"Cue ball: …"*) with the chips **Keep at last position**, **It was potted** and **Off the table** (each at least 48 dp, wrapping on a narrow screen). **Off the table** removes the ball like **It was potted**; the two answers differ only in what the foul check fills in (§9.B, Recording a Foul and Ball in Hand). **Use this table** stays disabled until every one is answered, then continues exactly like **Done** after dragging the balls. Back, a tab or the drawer cancels the update and records nothing. A photo of the same size as the last accepted scan starts with that scan's corners (kept in memory only). The photo view, zoom, outlines, edit history, table view and duplicate rules of Step 2 (above) apply unchanged; **Reset to detected** returns to the balls as matched to the expected table. With the game known, a second cue ball, a second game ball, or in 9-Ball and 10-Ball any repeated number disables **Use this table** on this step, and other duplicates ask **Keep duplicate numbers?** before it continues. Each ball keeps the identity it had on the table, so a second ball of a number is still that ball after the shot ([ADR-0015](adr/0015-ball-identity-separate-from-printed-number.md)).

### Photo Shared to Runout (Android)

From the gallery, the camera app, a chat or any app with **Share**, the player picks **Runout**; **Open with** does the same. Runout opens the photo scan (`Scan Table Photo`) as a new table with that photo already loaded, on `Step 2 of 3` **Check Corners & Balls**, exactly as after **Import from Gallery**, and the player goes on from there to the planner. Nothing is stored and no permission is asked: the sender grants Runout read access to that one photo, it is decoded in memory with the gallery's downsampling and its location tags are not used. The table in use is replaced only when the player confirms the scan, as for any import.

- **Running app or cold start.** Both are handled; a photo shared while Runout is open reaches the open app instead of starting a second copy. Any sheet, dialog or open menu is closed first, and a scan that was already open starts again on the new photo.
- **First run.** The "Before you start" notice and the setup come first. The photo waits and opens as soon as the setup is done or skipped.
- **Several photos.** The first one opens and a snackbar says *"Runout opened the first of the photos you shared."*
- **While a shot is being recorded** (the `Played` sheet is open before **Move balls on table** or **Take a photo**, the balls are being moved, or the update scan is open) a dialog asks **"Start a new table from this photo?"** with *"You are recording a shot. Starting a new table from this photo cancels that, and the shot is not recorded."* and the buttons **Start** and **Cancel**. **Start** reads the photo, ends the recording without saving it and opens the scan as a new table; if the photo cannot be read the recording goes on. **Cancel** (or tapping outside) keeps everything exactly as it was and drops the photo. Sheets that act on the table at once (Edit Balls, Shot Options, the game sheet) are simply closed.
- **Not usable.** Only a photo handed over by the system's sharing (a `content://` address) is opened; a file path, another kind of address or anything that is not an image is refused with a snackbar, *"Runout can only open photos shared from your gallery or another app."* A photo that cannot be read, because it is damaged, the sender took its permission back or its app does not answer within 15 seconds, gets the gallery's *"Runout couldn't read that photo. Try another one."* There is no crash and no system error text; the detail goes to the debug log only.

### Live Camera (drill guide, Android)

The drill guide (§9.D) can show its guide over the camera instead of a photo. The preview is bound to the screen and the guide is drawn in view coordinates; it is not tracked, so it does not follow the phone, and a one-line hint says so (*"The guide doesn't follow the phone. Rest it on something steady, or drag the corners again."*). Corners are set by tap or drag; **Find table** reads one frame; **Lock** stops drags; **Freeze** turns the view into a still and carries on as a photo. No frame is stored, and the camera is released as soon as the view is left or frozen. The permission is asked only when **Live camera** is chosen, after the rationale dialog (§7). Without the permission, or where the platform has no live view (iOS), the guide stays on photos with a message.

### Android & iOS Platform Rules for Photo Entry
1. **Take Photo:**
   - *Android:* Use `ActivityResultContracts.TakePicture` writing to a `rememberSaveable` file path inside `FileProvider` `cacheDir/camera_temp/`, decoded cleanly off the UI thread via Android P+ single-pass `ImageDecoder.decodeBitmap` (`ALLOCATOR_SOFTWARE` + target-size downscale) or single-read `ByteArray` `BitmapFactory` + `ExifInterface` fallback into `ArgbImageFrame` with temp files deleted and EXIF/GPS tags stripped before returning to `commonMain`. The manifest declares `CAMERA` (for the live view), and Android then refuses the system camera to an app that does not hold it, so **Take Photo** checks the permission first. Without it, `Camera Permission Needed` appears (*"Runout uses the camera to take a photo of your table. Nothing is saved or sent."*, `Allow camera` / `Not now`), then the system asks; once allowed the camera opens. If it is refused the screen stays as it is and says *"Runout needs the camera to take a photo. You can import one from your gallery instead."* with **Import from gallery**, and **Open settings** as well when the system will not ask again (each at least 48 dp). **Not now** just closes the dialog. This covers the photo scan (also in update mode) and the drill guide's photo step. A photo that cannot be read or a camera that cannot be opened is reported in one plain sentence with a next step, never with the system's error text; the detail goes to the debug log only.
   - *iOS:* `UIImagePickerController` / `AVFoundation` with `CGImage` extraction and metadata removal.
2. **Import from Gallery:**
   - *Android:* Use `ActivityResultContracts.PickVisualMedia(ImageOnly)` (Android Photo Picker — works on Android 13+ with **zero `READ_MEDIA_IMAGES` storage permissions** and falls back cleanly on API 26–32), decoded single-pass (`ImageDecoder` / single `ByteArray` read — never reopening one-shot provider streams) off the UI thread on `Dispatchers.Default`.
   - *iOS:* `PHPickerViewController` (`filter = .images`).
3. **Sample Photos Tucked Out of the Way:** Built-in `SampleCapturedPhotos` stay accessible via the subtle **`Try a built-in sample`** link at the bottom of Step 1 so offline testers without a table nearby can still demo the pipeline without cluttering real users.
4. **Hard Readiness Guardrail on Step 3 (`PlanningReadinessValidator`):**
   - Never silently assume **Solids** or **Stripes** (or **Yellows**/**Reds** in UK Blackball) when 8-Ball is detected; require an explicit tap.
   - If the required winning ball (`#8` for 8-Ball, `#9` for 9-Ball, `#10` for 10-Ball) or cue ball (`#0`) wasn't detected in the photo, display the amber **"Planning Paused"** warning card and change the primary button to **`Open in Table Editor (Paused)`** so the user can drop the missing ball onto the felt rather than getting bogus shots.
   - If the table holds two of the chosen game's winning ball (two `#9` in 9-Ball), show the `DangerCoral` card *"Two 9s on the table"* in place of the Planning Paused card and disable **Confirm & Start Planning**; the player goes back to Step 2 or picks another game (Step 2, Ball Numbers and Duplicates). Two cue balls never reach Step 3: they block **Next** on Step 2. Other duplicates the player kept are planned as the numbers they show.

---

## 7. Progressive Disclosure System: Simple vs. Pro & Component Matrix

### Simple vs. Pro Mode Feature Allocation

| Feature / Control | **Simple Mode** *(Beginner & Casual Default)* | **Pro Mode** *(Toggle / Advanced Default)* | Container Pattern |
|---|---|---|---|
| **Pool Table Canvas & Aim Lines** | **Always Hero #1** (above the fold) | **Always Hero #1** + Landing Cloud + Heat Zone overlays | Main Canvas |
| **Game, Group & Table Size** | Single summary pill row (`8-Ball • Solids • 9-ft` — tap to change) | Same compact pill row (saves vertical space!) | **`ModalBottomSheet`** (`Game & Table Setup`) |
| **Add / Remove / Reset Balls (`0..15`)** | **`Edit Balls`** button below table (shows count badge) | **`Edit Balls`** button below table | **`ModalBottomSheet`** (`Edit Balls Tray`) |
| **#1 Shot Advice Card** | Plain English: Target ball -> Pocket, `Speed` word + `1..10`, paired **`Make` % (`Easy/Med/Hard`)** + **`Position` % (`Easy/Med/Hard` or `Last ball`)** | Above + Cut `°`, `±cm` spread, paired **`Make` + `Position`** badges, problem-ball badge (the run-out chance is in the `Plan at a glance` card) | Hero Result Card (paired difficulty row + tooltip) |
| **Plan at a Glance & Plan Breakdown** | Card above the table: two rings (average `Make` and average `Position` per shot at the player's level, whole % and tier word; once the player's stats are unlocked, a dashed second arc for their own figures, with no number), *"about 60 %"* run-out chance, the likely level in words, and until unlocked *"Unlock your stats: 12 of 20 shots"*; tapping it opens the breakdown, one row per shot, each expanding into **Shot** and **Position** lines in words | Same card with *"61 %"* and, once unlocked, the player's own figures (*"you 78 %"*); the breakdown adds the three level chances and numbers in the expanded rows | Card + **`ModalBottomSheet`** (`Plan breakdown`) with expandable rows, §9.B (Plan at a Glance) |
| **If It Misses (Miss Line)** | Shown only when a miss would most likely be a foul, or when the player edited the shot: *"If it misses: foul, ball in hand"* / *"If it misses: legal"* (no number) | Always, with the foul share: *"If it misses: foul 62 % · no cushion"* / *"If it misses: legal (foul 12 %)"* | One line under the `Make` / `Position` pair, §9.B (Fouls on the Plan) |
| **Why This Shot? / Next Shape Explanation** | **Collapsed accordion** (`Show why this shot ->`) | Expanded by default inside Plan card | Inline Accordion |
| **Alternative Run-Out Plans (#2, #3...)** | **Collapsed accordion** (`See 2 other routes`) | Visible cards (`Plan 1`, `Plan 2`, `Plan 3`) | Inline Accordion |
| **Spin / Cue-Tip Control** | Hidden behind **`Add Spin (Optional)`** pill -> 4 basic presets (`Auto`, `Stun`, `Follow`, `Draw`) | Full **2D `CueTipSelectorCanvas`** + Squirt/Swerve/Throw metrics | **`ModalBottomSheet`** (Simple) / Expandable Card (Pro) |
| **Planning Horizon & Speed Override** | Defaults to `2-Ball` (Beginner) or `3-Ball` (Casual); full `1-Shot`–`5-Ball` + `Full rack` + `Deep Run-Out` & `Speed` override available in `Shot Options` sheet | Defaults to `3-Ball` (Advanced); `1-Shot`–`5-Ball` + `Full rack` + `Deep Run-Out`, `Speed` override & surface card inside `Shot Options` sheet | **`ModalBottomSheet`** (`Shot Options`) |
| **Run-Out Chance & Safety Success** | In the `Plan at a glance` card: *"about 40 %"* under *"Run-out chance"* (rounded to 5 %, *"under 5 %"* when smaller); on the fullscreen step bar, *"Run-out chance: about 40 %"*; a suggested safety reads *"Safety works about 40 %"* | *"42 %"* in the same card; on the fullscreen step bar, *"Run-out chance 42 %"*; a safety reads *"Safety works 41 % · legal hit 78 %"* | Glance card (inline), step-bar line (fullscreen) and the fallback card's line; each can be switched off in `Defaults` |
| **Simulated Run-Out Rate** | **Hidden** | **Collapsed accordion** (`Simulate Run-Out Rate`) after the plan cards; runs only on request | Inline Accordion (`Pro` only) |
| **Choose Where the Cue Ball Stops** | Drag the focused shot's stop ring; the card answers in one sentence (*"To stop here: a touch softer with a little more draw (speed 6.25), off the right long cushion, then the foot cushion. Lands about 4 cm away."*) and compares the next ball in words | Same drag; the card adds speed in m/s, tip offsets, the change from the plan in units, the next ball in numbers and up to **3 ways to get there**, each tappable | Canvas handle + a block in the shot card + one step-bar line (`Your stop` sheet from **Details**), §9.B |
| **Record What I Played** | `Played ›` replaces Next (when chosen in `Defaults`); the `Played` sheet asks *Did it drop?* and *Was it a foul?* (filled in from the table where it can be known); a foul ends the run with ball in hand to the opponent | Same, and the confirmation adds how far the cue ball stopped from the plan; after a foul, the snackbar and the Ball in Hand card name the foul | Step-bar button + **`ModalBottomSheet`** + Ball in Hand card, §9.B |
| **Cloth Roll (`μr`) & Rail Bounce (`ec`)** | Hidden unless user opens `Table Surface` from `⋮` or `Pro` | **Collapsed accordion** (`Surface: Standard -> Customize μr / ec`) | Inline Accordion (`Pro`) / Sheet |
| **Problem Balls & Breakouts Card** | Plain 1-line warning pill (*"Ball 7 is blocked — plan breakout"*) | Full `ProblemBallsCard` with insurance ball & breakout trigger | Card (`Pro` only) |
| **Ranked One-Shot Geometric Reference** | **Hidden** (redundant with Run-Out Plan for beginners) | **Collapsed accordion** (`All Legal Pots (6)`) | Inline Accordion (`Pro` only) |
| **Raw Vision Telemetry (HSV, Sharpness, Pixel Matrix)** | **Hidden** | **Collapsed accordion** (`Detection Diagnostics`) on Photo Step 2 | Inline Accordion (`Pro` only) |

### Cognitive-Load Budgets ("What Is Too Much Information?")
1. **Above-the-Fold Hero Rule:** On a `360 × 800 dp` phone screen, opening `Plan` MUST show the **`Plan at a glance` card**, the **Table Canvas** and the **step bar**, which names the #1 shot with its `Make` and `Position`, completely without scrolling. The full shot card may start below the fold (§9.B, Plan at a Glance).
2. **One Chip Row Cap:** Never display more than **1 horizontal chip strip** directly visible above the table canvas (`Game/Size summary + Mode + Edit Balls + Shot Options` fits in 1 compact action strip).
3. **Three-Metric Card Cap:** In **Simple Mode**, no card may display more than **3 primary data points** (`Ball -> Pocket`, `Speed`, `Confidence %`). Extra decimals go into a collapsed `Details` section.
4. **Two-Badge Cap:** A card header may contain at most **2 status pills/badges** (e.g., `8-Ball` + `Paused`).
5. **No Raw Greek Physics Without Translation:** Never render bare `μr`, `ec`, `φ`, `EV`, `mm`, or `m/s` in **Simple Mode** without a plain-English label and an optional tap `ⓘ` tooltip.

---

### Strict Component Decision Matrix (Tooltip vs. Modal vs. Accordion vs. Dedicated Screen)

| Need | Use This Component | Compose Implementation Rule | Exact Runout Examples | Anti-Pattern (Never Do) |
|---|---|---|---|---|
| **Short definition (< 25 words) of an icon or pool/physics term** | **Tap Tooltip (`ⓘ`)** | `TooltipBox` + `RichTooltip` triggered by explicit tap (`48×48dp` target), dismissed on outside tap. **Never hover.** No action buttons inside. | `90° Stun`, `30° Follow`, `Heat Zone`, `Landing Cloud`, `Cloth Roll (μr)`, `Rail Bounce (ec)`, `Squirt & Throw`, `Insurance Ball`, `Ball in Hand`. | Multi-paragraph explanations inside a tooltip, or requiring tooltips to understand basic buttons. |
| **Name what an icon-only button, a chip or an abbreviated control does** | **Hold Hint (plain tooltip)** | `TooltipBox` + `PlainTooltip` (`HoldHint` in `ui/HoldHints.kt`), shown by a long press, one short line from the copy table in §8 (Hold for Details). A tap does nothing extra; a long press on a ball or on the table stays a table gesture. | `Step` / `All`, the zoom `−` / `+`, `Head L`, the camera icon, the `ⓘ Path physics` chip, the path inspector's `X`. | Putting the only explanation of a control in a hold hint, a second line, or a hint on a text button that already says what it does. |
| **Explain what the cue ball does at one point of the planned shot (spin changes, cushion and ball contacts, rest)** | **Path Inspector Callout** (`PathWaypointCallout` inside `PoolTableCanvas`) | A card **anchored to a point on the table**: one title + up to **3 short lines** + the text buttons **`‹ Back`** and **`Next ›`** and an **`X`** (accessible name *Close*) at the title's right end, each with a `48 × 48 dp` touch target (the visible pill may be smaller; the `X` is two `2 dp` strokes in a `20 dp` box, drawn like the other icons). Opened by tapping a waypoint marker (`>= 24 dp` tap radius) or the `ⓘ Path physics` chip; dismissed by the `X` or by tapping empty cloth. Selection resets when the shot changes. The card never covers its point and is joined to it by a leader line. **Simple:** plain English, no `m/s` / `cm` / `°`. **Pro:** adds `m/s`, `%`, `cm`, `°`. | `Backspin gone`, `Roll begins`, `Contact #7`, `Cushion 1` (speed and english kept), `Cue ball rests`. | Using it for glossary definitions (use the `ⓘ` tap tooltip, which has no buttons), showing more than 3 lines, or opening it while a ball is being dragged. |
| **Quick contextual setup, multi-option picker, or ball tray while keeping table visible** | **Modal Bottom Sheet** | `ModalBottomSheet` (30%–70% height, top drag handle, header divider, `.navigationBarsPadding()`, live-applies changes). | **1.** `Game & Table Setup` (game, 8-ball group, table size, presets)<br>**2.** `Edit Balls Tray` (`0..15` add/remove + clear cue ball)<br>**3.** `Shot & Overlay Options` (horizon, speed override, heat zone, cloud)<br>**4.** `Quick Cue Spin` (Simple mode presets)<br>**5.** `Played` (*Did it drop?* Made / Missed, an optional row of miss reasons, the *Was it a foul?* row, `Move balls on table`, `Take a photo`; it opens again with the foul row alone when the table shows a foul, §9.B)<br>**6.** `How does this table play?` (four single-choice rows, a slider and a note)<br>**7.** `Your stop` (the result of choosing where the cue ball stops, from **Details** on the step bar, §9.B)<br>**8.** `Plan breakdown` (one row per shot of the plan, each expanding into its Shot and Position lines, §9.B). | Deep multi-step wizards, long scrollable forms, or calibration inside a bottom sheet. |
| **High-stakes / destructive confirmation or OS permission rationale** | **Center Alert Dialog** | `AlertDialog` with explicit neutral/destructive button labels (never vague `"OK"`/`"Yes"`). | `Reset Rack?`, `Delete Saved Table Profile?`, `Delete all recorded shots and table notes?`, `Camera Permission Needed` before the live drill guide (*"Runout uses the camera to show the guide over your table. Nothing is saved or sent."*, `Allow camera` / `Not now`) and before Take Photo (*"Runout uses the camera to take a photo of your table. Nothing is saved or sent."*); the scorekeeper's `Player 1 is on two fouls` and `Third foul: Player 1 loses the rack` (§9.G). | Info popups, upsells, or frequent workflow tips. |
| **Optional secondary data, alternative plans, pro tuning, or scannable FAQ items** | **Collapsed Accordion** | Card header (`48dp+` min height) showing **title + current summary value + chevron**, `AnimatedVisibility` expand/collapse. **Collapsed by default.** | `Why This Shot?` (Simple), `Alternative Run-Out Plans`, `Surface Tuning (μr/ec)`, `All Ranked Shots (Pro)`, `Photo Diagnostics (Pro)`, every `RuleEntryCard` on `Rules`, `Walkthrough` stage details. | Nesting accordions inside accordions, or expanding all 20 rule cards at once on load. |
| **Focused multi-step workflow, full-viewport 2D/3D interaction, or sensor tool** | **Dedicated Full-Screen View** | Pushed route (`← Back` TopAppBar, Bottom Nav hidden, `WindowInsets.safeDrawing`). | `First-Run Onboarding`, `Photo Scan 3-Step Wizard`, `Interactive 2D/3D Walkthrough & Tutorial Player`, `Table Calibration & Level`, `Snooker Coach`, `Break-Speed Meter`, `Scorekeeper & Shot Clock`, `Player Profile & Ball Set`, `Drill Guide` (photo and live camera), `My Stats & Training`, `Defaults`. | Embedding a full 3D orbit canvas inside a scrollable tab full of other unrelated tools. |
| **One short job on the table that replaces the step bar while the plan waits (moving balls to where they stopped, placing the cue ball)** | **Inline Step Banner** | A `Surface` in place of the step bar: one line of instruction, `Cancel` (text) and `Done` (filled), each at least `48 × 48 dp`; Back also cancels; nothing is recorded or re-planned until `Done`. | `Move the balls to where they stopped`; `Drag the cue ball to where you want it` (ball in hand after a foul, §9.B) | Hiding the table behind a sheet while the player must drag on it, or re-planning on every drag. |
| **One setting with 2–5 exclusive values that should stay visible together** | **Segmented Choice** (or radio rows when the labels are long) | Connected segments each at least `48 dp` high, the longest label on a wider segment so nothing clips at `360 dp`; radio rows are `48 dp` lines. | `Plan length` `1 · 2 · 3 · 5 · Full rack`; `Next button` | A dropdown for five values, or chips that wrap onto a second row. |
| **On/off setting** | **Switch Row** | The title (`titleMedium`) and the switch on one `toggleable` line of at least `48 dp`, a line of explanation (`bodySmall`) below. | `Show run-out chance`, `Show safety success`, `Use my stats in plans`, `Speed advice` | A bare switch without a label, or an explanation that opens only on a tap. |
| **Nudging one number by its smallest step, next to a slider or read-out that shows the value** | **Stepper** (`RunoutStepper`) | Two filled tonal icon buttons showing only `−` and `+`, each a `48 × 48 dp` target, `8 dp` apart; disabled at the ends of the range; one step per tap, no repeat on hold; content descriptions name the effect (§8, Steppers and Sliders). | Speed in the cue-ball panel and in the 3D player (`Softer` / `Harder`) | Printing the step value on the button (`+.5`, `+.25`), small outlined tags that do not read as buttons, or a stepper without a visible value beside it. |
| **Choosing a value along a range by dragging** | **Slider with Value Magnifier** (`RunoutSlider`) | Material 3 `Slider` in a `48 dp` row; while the thumb is pressed or dragged a bubble above it shows the formatted value, never under the finger and never past the screen edge; the slider's state description is the same value in words (§8, Steppers and Sliders). | Speed (cue-ball panel, 3D player), the 3D player's timeline, the `Sometimes jump` limit | A slider that shows its value only after release, or a value bubble that the finger covers. |
| **Moving a point of the plan on the table to ask Runout how to get there** | **Table Drag Handle** | A marker on the canvas with a `48 dp` target that a one-finger drag past the touch slop moves; a tap below the slop keeps the marker's tap action; a magnifier while dragging; nothing re-plans until release; Back or a second finger cancels. | The cue-ball stop of the focused shot (§9.B, Choosing Where the Cue Ball Stops) | Re-planning on every move, a drag that starts on a tap, or reusing the ball drag (which restarts the plan). |
| **Computation that takes seconds to a minute and is not needed for the plan itself** | **Accordion with Progress and Cancel** | A collapsed accordion; a button starts it; while it runs the card shows `X of N`, a linear progress bar and a `48 dp` `Cancel`; the result is one line; any change to its inputs cancels it and clears the result. | `Simulate Run-Out Rate` (`Pro`) | Starting it unasked, or running it with no way to stop. |

---

## 8. Visual Design Tokens: Spacing, Typography, Headers, Dividers & Contrast

### 8 dp Spatial Grid & Layout Spacing Tokens

| Token | Value | Where Applied | Rule & Why |
|---|---|---|---|
| `SpaceMicro` | `4 dp` | Icon-to-text inline gap; tightly paired title + 1-line subtitle | Keeps tightly coupled labels fused visually. |
| `SpaceElement` | `8 dp` | **Section Header -> its Content**; gap between adjacent chips/buttons | **3:1 Gestalt Proximity Rule** + minimum `8 dp` touch-target gap to stop mis-taps. |
| `SpaceCard` | `12 dp` | Gap between sibling cards inside the same section; list items | Distinguishes individual items belonging to one group. |
| `SpaceMargin` | `16 dp` | **Screen horizontal edges**; **standard Card internal padding** | Comfortable thumb margin on 360–430 dp phones (`20 dp` on tablets >= 600 dp). |
| `SpaceSection` | `24 dp` | **Gap between distinct vertical sections** (e.g., Hero Card -> Surface Card) | **3× larger than `SpaceElement (8 dp)`** so users immediately see which header owns which block without needing divider lines. |
| `SpaceHero` | `32 dp` | Onboarding vertical anchors & empty-state breathing room | Prevents cramped marketing/welcome screens. |

**Mandatory Edge-to-Edge Window Insets (Compose Multiplatform):**
- App root: `Scaffold(contentWindowInsets = WindowInsets.safeDrawing)` and pass `innerPadding` into the screen scroll `contentPadding` + `.consumeWindowInsets(innerPadding)`.
- `ModalDrawerSheet`: pad inner column with `.safeDrawingPadding()` so the background extends edge-to-edge while text clears the status bar and rounded corners.
- `ModalBottomSheet`: pad inner column with `.navigationBarsPadding()` + `16 dp` bottom margin so action buttons clear the gesture bar.
- `AndroidManifest.xml`: include `android:windowSoftInputMode="adjustResize"` on `MainActivity` so keyboard search in `Rules` never obscures results.

### 48×48 dp Touch Target & Ergonomics Standard
- Every interactive chip, `ⓘ` tooltip icon, `←` / `☰` button, ball toggle pill, and `− / +` stepper (§8, Steppers and Sliders) **must** satisfy `Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)` (or outer clickable wrapper `>= 48.dp` around a `24.dp`–`32.dp` visual pill).
- Separate adjacent clickable controls by **at least `8 dp`** (`SpaceElement`).
- **A control that sits over the table gives way to it.** The `ⓘ Path physics` chip keeps its `48 dp` box (its accessibility node and hold hint), but the part of the box that takes a press is the visible pill plus only as much of the rest as keeps clear of what answers a touch of its own on the table (the cloth, a pocket's `24 dp` tap radius, a ball's grab radius, a path marker, the cue ball stop handle). A tap on a pocket or a drag on a ball beside the chip is never taken by it; where nothing on the table is under the box (the margin and rail band, where the chip can sit), the whole `48 dp` takes presses. The accessibility action *Move to the other corner* and the node's own click do not depend on the touch area.
- Primary CTAs (`Continue`, `Take Photo`, `Plan My Run-Out`) sit in the **lower thumb zone** whenever possible and use full-width `52 dp` height `Button`.

### Steppers and Sliders (`RunoutStepper`, `RunoutSlider`)

One stepper and one slider are shared by every screen, so a value is nudged and dragged the same way everywhere. They live in `ui/RunoutControls.kt`. The scorekeeper's `−1` / `+1` are score buttons, not steppers, and keep their labels; the table's see-through zoom pill (`−  1.0x  +`) is drawn on the canvas and keeps its own look.

**Stepper.**

| Property | Rule |
|---|---|
| Component | Two Material 3 `FilledTonalIconButton`s, decrease on the left, increase on the right (the same direction as the slider). |
| Glyph | Only `−` (U+2212) and `+`, `titleLarge` (22 sp), centred. Never the step value (`+.5`, `+.25`): the read-out beside the stepper already shows the value. The glyphs are text, so no icon library is needed. |
| Size and spacing | `40 dp` circular container inside a `48 × 48 dp` target (`minimumInteractiveComponentSize`); the two targets are `8 dp` apart (`SpaceElement`), so the stepper is `104 dp` wide. |
| Colours | Enabled: container `PrimaryCyan` at 16 % over the surface, glyph `PrimaryCyan`. Disabled: container `TextPrimary` at 12 %, glyph `TextPrimary` at 38 % (the Material 3 disabled values). The pressed state is the standard ripple. |
| Ends of the range | `−` is disabled at the range minimum and `+` at the maximum (speed: `0` and `10`); a disabled button stays in place so the layout does not shift. |
| Step | One step per tap: a quarter unit for speed (`PlayerProfile.SPEED_UNIT_STEP`). |
| Long press | **No repeat on hold; a hold shows the button's hint** (Hold for Details, below). The slider beside every stepper covers large moves, a repeat overshoots easily at a quarter step, every step re-plans the shot, and one double-tap meaning one step keeps TalkBack predictable. The component's `repeatOnHold` parameter defaults to off and no screen turns it on. |
| Content descriptions | Speed: `Softer` / `Harder`. Any other value: `Less` / `More`, unless the screen names the effect better. The glyph itself is hidden from accessibility, so TalkBack reads *"Softer, button"*, and *"Softer, button, disabled"* at the end of the range. |
| Value feedback | The read-out beside the stepper is a polite live region, so TalkBack reads the new value after each tap (*"Speed 7.5 · Firm"*). The magnifier does not appear on a stepper tap. In a narrow column the read-out sits on its own full-width line above the stepper, so the value is never squeezed out. |

**Slider with value magnifier.**

| Property | Rule |
|---|---|
| Component | Material 3 `Slider` with its own `MutableInteractionSource`, in a row at least `48 dp` high. Track and thumb colours stay as each screen sets them. The row is excluded from the system gestures, so a drag that starts near a screen edge is never taken by the Back swipe. |
| When the bubble shows | While the thumb is pressed or dragged, including a press on the track that moves the thumb. It fades out over `150 ms` after release. It fades and scales in from 80 % over `100 ms`; with the system's animations turned off it appears and goes at once. |
| Look | The same family as the table magnifiers (the photo-scan corner loupe and the ball and stop drags): a pill of fill `#0F172A` at 90 %, a `1.5 dp` accent border, a soft shadow (`6 dp` elevation), white `labelLarge` (14 sp, SemiBold) text with tabular figures, and a small tail (`8 dp` wide, `6 dp` tall) pointing at the thumb. The accent is the slider's thumb colour (`PrimaryCyan` unless the screen colours the slider). Height `32 dp`, `12 dp` side padding, at least `56 dp` wide; during one drag it may grow but never shrinks, so it does not jitter. |
| Placement | Centred over the thumb, its lower edge (the tail tip) `48 dp` above the thumb's centre, so a fingertip on the thumb never hides it. It is a `Popup`, so a bottom sheet or a scrolling column does not clip it. Sideways it stays at least `8 dp` inside the safe drawing area (`WindowInsets.safeDrawing`); when it is pushed in at a screen edge the tail slides along the pill to stay over the thumb. When there is no room above (a slider near the top of a landscape screen), it moves beside the thumb on the side with more room, its near edge `40 dp` from the thumb's centre and its middle `24 dp` above it. |
| Accessibility | The bubble is not in the accessibility tree (it repeats the slider's value). The slider has a label (`Speed`, `Timeline`, `Jumps from speed`) and a state description in words, so TalkBack reads text, not a bare number; swipe up and down move it one step. |
| Test tag | The bubble carries a test tag, so UI tests can check it shows while dragging and is gone after release. |

**Text per slider.** Speed values use the quarter-step labels (`7`, `7.25`, `7.5`); m/s and seconds have two decimals.

| Slider | Range and step | Bubble, Simple | Bubble, Pro | State description |
|---|---|---|---|---|
| Speed, cue-ball panel (§9.B) and 3D player (§9.C) | `0`–`10`, quarter units | `7.25 · Firm` (the speed word) | `7.25 · 1.91 m/s` | Simple *"Speed 7.25, Firm"*; Pro *"Speed 7.25, 1.91 metres per second"* |
| 3D player timeline (§9.C) | the replay's length, continuous | `1.24 s` (time into the replay) | same | *"1.24 seconds of 3.10"* |
| `Sometimes jump` limit, table feedback sheet (§9.B) | `3`–`10`, quarter units | `Speed 8` | same | *"Jumps from about speed 8"* |

**Speed read-out beside the stepper.** It stays visible when nothing is dragged, and only the step labels change. In the cue-ball panel: one row with the read-out on the left (`labelMedium`, SemiBold, one line, ellipsis), then the `Auto` / `Manual` tag, then the stepper at the right edge, at least `48 dp` high. The read-out is *"Speed 7.25 · Firm"* in both modes; Pro's figures are on the roll line below it. The roll line is unchanged: Simple *"Rolls about 7 table lengths"*, Pro *"18.5 m roll · 1.91 m/s"* (these figures are for the reference cloth on a 9 ft table). The slider sits below the roll line. In the 3D player the one-line read-out (`formatSpeedReadout`, up to two lines on a narrow screen) sits on the left of the stepper: Simple *"Speed 7.25 · Firm · about 7 table lengths"*, Pro *"Speed 7.25/10 · 18.5 m roll · 1.91 m/s"*.

### Hold for Details (Plain Tooltips)

Every icon-only button, every chip on the Plan screen and every control whose label is abbreviated shows a Material 3 **plain tooltip** while it is held (a long press), with one short line that says what it does. The copy lives in one place, `HoldHints` (`ui/HoldHints.kt`), and the tables below list it; a test fails if the two differ, if a line is longer than 56 characters, or if a line is missing here.

| Rule | Detail |
|---|---|
| Component | `TooltipBox` + `PlainTooltip` through `HoldHint`, wrapped round **one** control (the anchor merges what it holds into one accessibility node). The line is at most 56 characters, with no closing full stop, in the control's own words. |
| Trigger | A long press (the platform's long-press time). A tap does what it did. The tooltip goes by itself after about 1.5 s and never has a button. |
| Who gets one | Icon-only buttons (top bar, step bar `‹` / `›`, steppers, the `X`), chips and pills whose label is a name or an abbreviation (`Step` / `All`, `Head L`, `1.0x`, `Edit Balls (3)`, `Simple` / `Pro`), and the fullscreen rail buttons. A **text button whose label already says what it does** (`Done`, `Cancel`, `Take photo`, `Played ›`, `Reset step`, a sheet's choice chips such as `9-Ball` or `Follow`) gets none. |
| Never on the table | A long press on a ball, on the cloth or on a handle is a table gesture (a ball drag, a pan, the cue ball stop handle) and shows no tooltip. The `ⓘ Path physics` chip reads its own press: held still it shows its hint, moved past the touch slop it drags and shows none. |
| Accessible name | The tooltip never replaces it. An icon-only button keeps its content description (it already says what it does). A control whose visible label is only a name gets the same line as its **state description**, read after the name (*"Edit Balls (3), Add or remove balls on the table"*); a chip that is selected or not keeps its own state and gets the line from the tooltip only. |
| Size | The `48 × 48 dp` target does not change (the `ⓘ Path physics` chip over the table gives way to the pockets and balls under it, Cue-Ball Path Inspector); the tooltip is drawn above or below the control, clear of the finger. |

**Copy: top bar and switches.**

| Control | Line |
|---|---|
| `☰` menu (top-level screens) | *Open the side menu* |
| `←` back (pushed screens, the legal notice) | *Go back to the previous screen* |
| Fullscreen icon (Plan), zoom pill's fullscreen button | *Show the table full screen* |
| Zoom pill's exit button, rail `Exit` | *Leave full screen* |
| Camera icon (Plan), rail `Scan` | *Scan or import a photo of your table* |
| `⋮` more options (Plan) | *More table options: setup, profiles, reset* |
| `Simple` segment | *Plain words and fewer numbers* |
| `Pro` segment | *Every number and option* |
| Rail `Mode` (fullscreen) | *Switch between Simple and Pro* |

**Copy: the Plan chips and the fullscreen rail.**

| Control | Line |
|---|---|
| `Game • Table ▾` chip, rail `Game` | *Change the game and the table* |
| `Edit Balls (n)` chip, rail `Balls` | *Add or remove balls on the table* |
| `Shot Options` chip, rail `Options` | *Set how far to plan, speed and overlays* |
| The cue ball hit guide in the step bar, rail `Spin` | *Set the cue ball's spin and speed* |

**Copy: the step bar and the pockets.**

| Control | Line |
|---|---|
| `‹` previous shot | *Go back to the previous shot* |
| `›` next shot | *Accept this shot and move on to the next* |
| `Step` chip | *Showing one shot's path. Tap to show all* |
| `All` chip | *Showing all shots' paths. Tap to show one* |
| `Auto Pocket` chip | *Let the planner choose the pocket* |
| `Head L` chip | *Aim at the Head Left pocket* |
| `Head R` chip | *Aim at the Head Right pocket* |
| `Side L` chip | *Aim at the Side Left pocket* |
| `Side R` chip | *Aim at the Side Right pocket* |
| `Foot L` chip | *Aim at the Foot Left pocket* |
| `Foot R` chip | *Aim at the Foot Right pocket* |

**Copy: the table and the steppers.**

| Control | Line |
|---|---|
| Zoom `−` | *Zoom the table out* |
| Zoom read-out `1.0x` | *Zoom back to fit the whole table* |
| Zoom `+` | *Zoom the table in* |
| `ⓘ Path physics` chip | *Explain the path point by point. Drag to move* |
| Path inspector `X` (name *Close*) | *Close the path details* |
| Speed stepper `−` (name *Softer*) | *Lower the speed by one step* |
| Speed stepper `+` (name *Harder*) | *Raise the speed by one step* |

A stepper that is not for speed passes its own lines to `RunoutStepper` (`decreaseHint`, `increaseHint`); without them the hold shows the button's name.

### Typography & Clear 4-Tier Header Hierarchy

| Tier | Material 3 Role | Size / Weight | Color | Writing Rule (Plain-English Clarity) |
|---|---|---|---|---|
| **Tier 1 — Screen Title** | `titleLarge` | `22 sp` / SemiBold | `#F1F5F9` (`onBackground`) | Short noun/action (1–3 words max): **`Plan`**, **`Photo Scan`**, **`Rules & FAQ`**. Put the title in `TopAppBar`; don't repeat giant banners inside scroll content. |
| **Tier 2 — Section Header** | `titleMedium` | `16 sp` / SemiBold | `#F1F5F9` (`onBackground`) | Clear task/group name: **`Recommended Shot`**, **`Your Table Setup`**, **`Other Run-Out Routes (2)`**. Maximum 1 optional right-aligned count or action link (`See all`). |
| **Tier 3 — Card Header** | `titleSmall` | `14 sp` / SemiBold | `#F1F5F9` (`onSurface`) | Concise title (`1` line, `maxLines = 1, Ellipsis`). |
| **Tier 4 — Body & Micro Copy** | `bodyMedium` / `bodySmall` / `labelSmall` | `14 sp` (20 sp LH) / `12 sp` / `11 sp` | `#E2E8F0` / `#94A3B8` (`onSurfaceVariant`) | Use active voice (`"Tap a corner handle to adjust"`), max ~55 chars per line where possible. |

### Units: Imperial or Metric

The engine works in SI; the app converts only when it words a figure, through one formatter (`UnitSystem` in `ui/Units.kt`). **Defaults → Units** chooses **Imperial** (the default: feet and inches, ft/s, mph for a break) or **Metric** (metres and centimetres, m/s, km/h for a break). The choice is kept on the device; an install from before the setting reads Imperial. Table sizes keep their names (*"9 ft Pool"*) in either system. Every length and speed a screen shows or a screen reader speaks goes through the formatter; no screen writes a unit by hand.

| Quantity | Imperial | Metric |
|---|---|---|
| A point on the table (ball position, tapped spot) | feet and inches to the nearest inch, *"1 ft 11 in"*; a pair is *"Pos (1 ft 11 in, 1 ft 7 in)"* | metres to the centimetre, *"0.58 m"* |
| A distance (a miss, a leg, how far a ball moves) | inches with one decimal under 10 in (*"4.5 in"*), whole inches to 3 ft, feet and inches to 10 ft (*"5 ft 3 in"*), whole feet beyond | whole cm under 1 m (*"18 cm"*), metres with one decimal from 1 m (*"1.2 m"*) |
| A roll or a leg of a shot | feet, one decimal under 10 ft (*"9.4 ft roll"*), whole feet beyond | metres, two decimals under 10 m (*"2.86 m roll"*), one decimal beyond |
| A tolerance | *"±2.8 in"* | *"±7 cm"* |
| A speed | ft/s to a tenth, *"4.7 ft/s"* | m/s to the hundredth, *"1.43 m/s"* |
| A break speed | mph, with ft/s beneath, *"23.3 mph"* | km/h, with m/s beneath, *"37.4 km/h"* |
| A pocket opening | inches to a tenth, *"4.5 in"* | whole mm, *"114 mm"* |
| A measured error (calibration, photo) | inches to the hundredth, *"0.48 in"* | mm to a tenth, *"12.3 mm"* |

Rounding follows the quantity, so the figure keeps its meaning: a position near a foot never reads *"0 ft 12 in"* (11.9 in is *"1 ft 0 in"*), a negative figure keeps its sign unless it rounds to nothing, and "under 1 cm" becomes "under 0.4 in". A screen reader hears words, not abbreviations: *"1 foot 11 inches"*, *"4.7 feet per second"*, *"plus or minus 2.8 inches"*. Dimensionless slopes (mm/m, degrees) and prose in drills that gives both systems are left as written. The Simple-mode rule against raw units (§7) is unchanged: Simple words distances in table lengths or plain English; the units setting applies wherever a figure is shown.

### Divider Discipline ("Should a Divider Be Here?")

> **Default answer: NO.** Use **`24 dp` of empty space** (`SpaceSection`) or subtle card container tonal shifts to separate sections. Lines everywhere make dark mobile UIs look noisy and dated.

| Use a `HorizontalDivider` (`1 dp`, `#1E293B` / `outlineVariant.copy(0.45f)`) | **Never** Use a Divider |
|---|---|
| **1. Side Menu (`ModalNavigationDrawer`)** — between Navigation Groups (`Table & Capture` \| `Match & Practice` \| `Settings`). | **Never** between bordered `Card`s (`BorderStroke(1.dp, ...)` already creates enclosure). |
| **2. Bottom Sheet Header** — directly under the sheet title before scrollable choices. | **Never** right beneath a `SectionHeader` text label (underlines break Gestalt proximity). |
| **3. Inside One Single Large Card** — when a card holds two logically distinct sub-rows (e.g. `#1 Shot Header` \| `Position Explanation`), inset `16 dp` horizontally. | **Never** around every single item in a chip row or compact badge group. |
| **4. Unboxed Flat Settings List** — between unbordered list rows inside `Settings` / `Player Profile` (`16 dp` start inset). | **Never** when whitespace (`24 dp`) already visually separates the groups cleanly. |

### Pool-Hall Dark-First Color Palette & Contrast Rules

| Token | Hex | Role & WCAG AA Notes |
|---|---|---|
| `Background` | `#0B1120` | Deep navy canvas; minimizes glare in dimly lit pool halls. |
| `SurfaceLow` | `#111827` | Primary cards, Bottom Bar container, Drawer background. |
| `SurfaceMid` | `#172033` | Elevated panels, Drawer header, Expanded accordion interiors. |
| `SurfaceHigh` | `#1E293B` | Chip backgrounds, Borders (`1.dp`), Dividers (`0.45f` alpha). |
| `TextPrimary` | `#F1F5F9` | Primary headings & shot callouts (`> 15:1` contrast vs `#0B1120`). |
| `TextSecondary` | `#94A3B8` | Subtitles, metadata (`6.4:1` contrast vs `#111827` — passes AA). Never go darker than `#94A3B8` for readable text. |
| `PrimaryCyan` | `#38BDF8` | Primary buttons (`onPrimary = #082F49`), active nav pill, focus highlights. |
| `SuccessGreen` | `#4ADE80` | Ready state, high make probability (`>= 65%`), passing quality badge (`> 9:1` vs `#111827`). |
| `WarningAmber` | `#FBBF24` | **Planning Paused** alerts, medium difficulty (`35%–64%`), lighting glare warnings. |
| `DangerCoral` | `#F87171` | Scratch risk, invalid corner quad, destructive `Reset` confirmation. |
| `LevelSeries` | `#38BDF8` (as `PrimaryCyan`) | The level series on the `Plan at a glance` card: solid outer arcs and legend swatch (8.3:1 on `#111827`). |
| `YouSeries` | `#F1F5F9` (as `TextPrimary`) | The player's own series: dashed inner arcs and legend swatch (over 15:1 on `#111827`). Always dashed and inside, so it is never told apart by colour alone. |

*Accessibility Rule:* Never convey status by color alone — pair every green/amber/red state with an icon or explicit word (`Good`, `Paused`, `Scratch Risk`).

### Table Rendering (Top-Down Table View)

- **Playing surface = nose rectangle plus the mouths.** The nose rectangle `0..length x 0..width` (`docs/README.md` § Conventions) is where balls, lines and heat zones are measured. The cloth also runs on into each pocket's mouth, between the jaw tips and along the facings, up to the fall edge. A hole is dark and lies only past the fall edge, off the cloth. The only line on the cloth side is a thin, slightly darker edge line along the fall edge; nothing else dark is drawn on the cloth.
- **Margin round the rails.** The inline Plan table and the fullscreen table leave a free margin of `24 dp` outside the rails on every side (`TABLE_MARGIN`), so the `ⓘ Path physics` chip can be dragged off the cloth. The margin is cut back where the screen is narrow: the table may lose at most `10 %` of its size to it, so the inline canvas takes `5 %` of its width on each side (`15 dp` on a `360 dp` phone, where the canvas is `304 dp` wide) and the fullscreen canvas `5 %` of its shorter side. The margin is empty: only the chip and the zoom control may sit in it. The drill guide and the photo views have no margin.
- **Cushions end at the jaw tips.** Each cushion is a straight strip behind its nose line, six in all (two per long rail, one per short rail). A strip stops at the pocket's jaw tip and its end follows the pocket facing, leaning back toward the hole. Cushions use a slightly darker shade of the cloth colour.
- **Holes sit in the rail band.** Each hole is drawn behind the nose line at the pocket's hole centre and radius, with the dark throat between the facings leading to it. The rail band is 7.5 % of the short canvas side and is widened (the table shrinks to match) on any table where a hole would not fit; the `2:1` canvas aspect is unchanged. Rail diamonds sit on the wood beside the cushions, clear of the holes.
- **Mouth highlight.** The target pocket and selectable pockets are marked by a stroke across the mouth (jaw tip to jaw tip) and a ring on the hole rim, never by a ring on the cloth. A pocket is selected by tapping between its mouth and its hole (24 dp radius, a 48 dp target).
- **Ball lines follow the simulation.** Every moving ball's line is its simulated path, for every shot of a plan (in `Step` and in `All`) and for a single recommended shot: an object ball that kisses another ball turns at the contact, a pot that drops ends in the hole, and a ball the object ball moves is drawn in its own colour like a ball the cue ball moves. Only a line with no simulation behind it is straight: a pot line then ends at the aim point on the mouth and continues faintly to the hole.
- **Photo confirm overlay.** The six pocket mouths are drawn over the box as a bright tick at each jaw tip and a thin line across the mouth, so the box can be checked against the ends of the cushions in the photo.

---

## 9. Screen-by-Screen Wireframes

### A. `Home` (Landing Hub)
```
+---------------------------------------+
|  [=]  Runout             [Casual v]   |  <- TopAppBar (safeDrawing)
+---------------------------------------+
|                                       |
|  +- Continue Last Table ------------+ |
|  | 8-Ball • Solids • 6 balls left   | |  <- Only shown when session exists
|  | Last edited 12 min ago           | |
|  | [     Continue     ]   [ Reset ] | |
|  +----------------------------------+ |
|               (24 dp)                 |
|  +- Scan or Import Table Photo -----+ |
|  | [Camera]  Snap Table or Gallery  | |  <- Hero Primary Action (always 1 tap)
|  | Detect balls, choose game, plan  | |
|  +----------------------------------+ |
|               (12 dp)                 |
|  +- New Table -----+ +- Saved ------+ |
|  | Pick preset or  | | Home 8-ft    | |  <- 2 equal quick cards
|  | blank rack      | | Hall 9-ft    | |
|  +-----------------+ +--------------+ |
|               (24 dp)                 |
|  For You (New to Pool / Casual)       |  <- Tier 2 Header (8 dp to card below)
|  +- 8-Ball Basics Walkthrough ------+ |
|  | Interactive 2D/3D shot examples  | |
|  +----------------------------------+ |
|  +- Search Rules Offline -----------+ |
|  | "Scratch", "Ball in Hand", UK 8  | |
|  +----------------------------------+ |
+---------------------------------------+
|  [Home]    [Plan]   [Learn]  [Rules]  |  <- 4-item Bottom NavigationBar
+---------------------------------------+
```

### B. `Plan` — **Simple Mode** vs. **Pro Mode**
```
SIMPLE MODE (Above the fold = Card + Table + Bar) PRO MODE (Same Hero Table + Rich Strategy)
+---------------------------------------+         +---------------------------------------+
| [=] Plan     [Simple|Pro]  [Cam] [:]  |         | [=] Plan     [Simple|Pro]  [Cam] [:]  |
+---------------------------------------+         +---------------------------------------+
| [8-Ball • Solids v] [Edit (7)] [Opts] |         | [8-Ball • Solids v] [Edit (7)] [Opts] |
| +- Plan at a glance --------------+   |         | +- Plan at a glance --------------+   |
| | PER SHOT, ON AVERAGE  Run-out   |   |         | | PER SHOT, ON AVERAGE  Run-out   |   |
| | (85 %) (70 %)   chance (i)      |   |         | | (85 %) (70 %)   chance (i)      |   |
| |  Make   Pos.    about 60 %      |   |         | |  Make   Pos.    61 %            |   |
| | Likely to run out:              |   |         | | Likely to run out:              |   |
| |   Casual / League and up      > |   |         | |   Casual / League and up      > |   |
| +---------------------------------+   |         | +---------------------------------+   |
| +-----------------------------------+ |         | +-----------------------------------+ |
| |        HERO POOL TABLE            | |         | |        HERO POOL TABLE            | |
| |   (Cue -> #3 -> Pocket + Next)    | |         | |  (Heat Zone + Cloud + Aim Chain)  | |
| +-----------------------------------+ |         | +-----------------------------------+ |
| [<] Shot 3 · #3 -> Foot R [Step] [>]  |         | [<] Shot 3 · #3 -> Foot R [Step] [>]  |
| Make 82 % Easy · Position 70 % Easy   |         | Make 82 % Easy · Position 70 % Easy   |
|               (12 dp)                 |         |               (12 dp)                 |
| [! Planning Paused card only if       |         | [! Planning Paused card if needed]    |
|    #8/#9/#10/#0 missing or unset]     |         |                                       |
| +-----------------------------------+ |         | +-----------------------------------+ |
| | SHOT 3                            | |         | | SHOT 3 · #3 -> Foot Left          | |
| | #3 into Top-Right Corner          | |         | | Make 82 % Easy · Pos. 70 % Easy   | |
| | Speed: Medium (5/10)  |  Make: 82%| |         | |    Cut 24° • 2.1 m/s • Top-Right    | |
| | [Optional: Add Basic Spin v]      | |         | | 2. #5 -> Side Left  • 3. #8 -> BR   | |
| +-----------------------------------+ |         | +-----------------------------------+ |
|   (8 dp -> collapsed accordions)      |         |               (24 dp)                 |
| > Why this shot? (Simple breakdown)   |         | +- Problem Balls (1 Blocked) -------+ |
| > See 2 alternative shot plans        |         | | #6 blocked — Break via #3 (91% safe)| |
|                                       |         | +-----------------------------------+ |
|                                       |         | > Cue Tip & English Control (0.0, +0.2|
|                                       |         | > Table Surface (Standard • μr 0.012) |
|                                       |         | > Ranked Legal Pots (6 shots)         |
+---------------------------------------+         +---------------------------------------+
|  [Home]    [Plan]   [Learn]  [Rules]  |         |  [Home]    [Plan]   [Learn]  [Rules]  |
+---------------------------------------+         +---------------------------------------+
```

- **Debounced Ball Dragging (`PoolTableCanvas`):** Moving balls suppresses trajectory overlays while dragging (`60 fps`) and plans again `150 ms` after finger release (an edit to the focused shot waits `60 ms`) on `Dispatchers.Default`. Dragging a ball while a later shot is shown makes that table the new start of the plan: accepted shots are dropped and the plan restarts from the moved table. A drag always applies to the table on screen: after a new layout, a blank table or Edit Balls it moves only that ball on that table, and it never brings back an earlier table or an accepted shot that a pending re-plan is about to drop.
- **Interactive Cue-Ball Sandbox (`CueBallSandboxPanel` + `onTapCueBall`):** Tapping the white cue ball (`#0`) or the Spin control opens a non-blocking sandbox panel (directly below the table in portrait, side-by-side in landscape) that edits the **focused shot**, whatever its number: live 2D spin placement (`CueTipSelectorCanvas` showing the green default marker when overridden), 1-tap spin chips (including `Stop / Roll / Draw at ball`, the tips that give that spin state at the object ball for this shot's distance and speed; a state no tip can give there is shown greyed out), the speed read-out with the shared `−` / `+` stepper (`Softer` / `Harder`) and a `0..10` speed slider in quarter-unit steps with its value magnifier (§8, Steppers and Sliders), high-scratch preview, and 1-tap **`Reset to Plan Defaults`**. A centre-ball hit is rolling after about half a metre, so a stop shot needs a tip below centre; the chips and labels never imply that centre ball is a stun.
- **Cue-Ball Hit Guide & 3-Level Tightness Heat Zones (`CueBallHitGuide` + `drawLandingCloudOverlay`):** Shot recommendation cards and the playback bar show a live front-view cue-ball contact diagram (`TipOffset`) with Green / Amber / Red tolerance zones clipped cleanly inside the cue ball; table heat zones and 3-tier landing zones center strictly on `nominalLandingPosition` (synced with evolved table physics and trajectory endpoints while displaying optional skewed ensemble mean markers), clip inside playable felt bounds (`playLeft..playLeft+playWidth, playTop..playTop+playHeight`), and carve out spreading angular shadow cones (`ClipOp.Difference`) behind any blocking non-playable or friendly balls.
- **Make Difficulty + Position Difficulty Pairing (`ShotDifficultyPairRow` + `StepPlaybackControlBar`):** Every planned shot displays **Make** probability/tier (`Easy` >= 65%, `Medium` 35%–64%, `Hard` < 35% for potting the current ball) cleanly paired beside **Position** probability/tier (`positionChance`: the chance that the cue ball stops, without a scratch, where the best next pot keeps at least 80 % of its make chance from the planned spot, so it measures cue-ball control and not how hard the next ball is; or `Last ball` on terminal shots; Plan at a Glance, below), with a tap `ⓘ` glossary tooltip clarifying both metrics. Figures are whole percentages with a space before `%` (`87 %`) on the pair, the step bar, the breakdown and every other planner line, and the last ball reads `Last ball` everywhere, the step bar included.
- **Rolling Plan and Step Bar (`StepPlaybackControlBar`, `RollingRunoutPlanner`):** The plan rolls forward one ball at a time. With a 3-shot horizon on a 1–9 rack the first window is balls 1–3; **Next** accepts the focused shot and plans balls 2–4, then 3–5, and so on. The bar reads `[< Prev] Shot k · #n → Pocket [Step | All] [Next >]` (All draws the whole window from the focused shot) and shows `Make X % Tier · Position Y % Tier` under it; on a compact screen (under `600 dp`) the figures take a row of their own, so neither is cut off (Plan at a Glance, What moves). The run-out chance of the plan on screen is in the `Plan at a glance` card above the table (below). On the fullscreen table, which has no card, one short line under the controls shows it, `Run-out chance 42 %` (Simple: `Run-out chance: about 40 %`, rounded to 5 %; a chance that rounds to 0 reads `under 5 %`); when the window stops short of the end of the rack it reads `Next 5 shots: 61 %`, and for a single shot `This shot: 61 %`. Simple's inline bar therefore shows two numbers (Make and Position) and the card three. The figure follows the plan on screen, goes while the table is re-planned, and can be turned off in `Defaults`. **Prev** reopens the previous shot. Both buttons stay disabled while the planner is working (no double accept), and Next also while the focused shot cannot be accepted (a miss, a scratch, a cue ball that stops short): the reason is printed under the bar. Under the controls a strip lists the accepted shots with a lock mark, the focused shot and the shots planned after it. A shot whose ball or pocket changed on the last re-plan carries a strong amber **updated** mark; one that kept its ball and pocket but got a different stroke carries a subtle **refined** mark; a shot the player changed reads **edited**, and the focused one offers **`Reset step`** (a 48 dp target) to go back to the planner's choice. After the last ball the bar reads **Rack complete** and Next is disabled. The run-out figure is the position-aware estimate (it allows for where the cue ball really stops), not the product of the make chances, and it assumes the player plays every ball (the breakdown's first line says so); the Pro plan card no longer repeats it. The `All Run-Out Plans` cards still show each plan's nominal chance. Moving a ball, changing the game, table, photo or preset plans again from the new start; changing the horizon keeps the accepted shots and plans the window from the focus. Choosing another route from the routes list is not an edit (no `edited` mark); `Reset step` on the step bar appears exactly when the focused step is an edit; there is no second reset beside the table. An edited shot that does not play as set (it misses, scratches or drops another ball) shows a "This shot doesn't work as set" card instead of a recommendation, and the bar gives the reason; when what it does is a foul (too soft to reach a cushion, the cue ball stopping short or going in), the card and the reason name the foul (Fouls on the Plan, below). A search in progress is abandoned when a newer restart, edit or `clear` makes it pointless, and a planner failure shows one line, "Couldn't plan this table. Move a ball or reset the table.", keeping the previous plan. Percentages: the ranked list and the single-shot card show the `Make` chance of the shot, and the list is still ordered by the planner's score (make, position and control together).
- **Full Rack (`Plan Lookahead`):** The list reads `1-Shot`, `2-Ball`, `3-Ball`, `4-Ball`, `5-Ball`, `Full rack`, `Deep Run-Out`. Full rack plans five shots at once, then adds the rest of the rack one shot at a time; the step strip grows as shots arrive and *"Planning the rest of the rack…"* sits under the strip (Simple, Pro and the fullscreen strip) until the window reaches the end of the rack. Moving a ball or pressing Next never waits for it. Full rack is never the default for any skill level; `Defaults` can make it the starting length.
- **Played and the Update Sheet (`StepPlaybackControlBar`, `TableUpdateSheet`):** With `Defaults` → *Next button* = **Record what I played**, the step bar's Next becomes **`Played ›`** (48 dp, primary tone) with a one-line tip under the bar until it has been used once (*"Played records what really happened so Runout can learn your game."*). It is offered for any shot on screen, also one the plan cannot move on from. It opens a `ModalBottomSheet` titled *"Shot 3 · #3 into Foot Right pocket"*: *Did it drop?* **Made** / **Missed** (each at least 48 dp); after Missed an optional *How? (optional)* row of chips (`Thin`, `Thick`, `Soft`, `Hard`, `Rattled`) on one wrapping row; after Made or Missed the *Was it a foul?* row (Recording a Foul and Ball in Hand, below); *Where did the balls stop?* with **`Move balls on table`** (filled) and **`Take a photo`** (outlined, §6), both enabled once Made or Missed is chosen; the text button **`Skip, don't record`** (the same as Next in preview mode, hidden when the shot cannot be accepted); and the text link *"Table feels off? Tell Runout how it plays"*. **Update mode:** a banner (*"Move the balls to where they stopped"*, **Cancel** and **Done**, each at least 48 dp) takes the place of the step bar; a faint dashed ring marks where the plan leaves the cue ball; dragging does not re-plan, and **Done** records the shot and plans again from the real table (the 150 ms re-plan applies only after **Done**). When the table shows a foul the player has not chosen, **Done** first opens the foul check, and a recorded foul ends the run instead of planning again (Recording a Foul and Ball in Hand, below). Back or **Cancel** records nothing. The confirmation snackbar reads *"Shot recorded"*; Pro adds how far the cue ball stopped from the plan (*"cue ball 24 cm past the plan"*).
- **Simulated Run-Out Rate (Pro):** The accordion `Simulate Run-Out Rate` sits after the plan cards (not in fullscreen). Its button `Simulate 100 racks` plays the rest of the rack 100 times from the table on screen, in four parallel parts with a fixed seed. While it runs the card reads *"Playing racks: X of 100"* with a progress bar and a 48 dp `Cancel`; the result reads *"Simulated: 38 % ± 5 · most failures at shot 4"* (the `±` is the binomial standard error in points) with *"Assumes you play every ball. Shot 1 is the shot on the table now."* Any change of table, rules, player or mode, and `Cancel`, stops it and forgets the result. It can take up to a minute on a phone.
- **How Does This Table Play? (`TableFeedbackSheet`):** A `ModalBottomSheet` opened from the Plan `⋮` menu, the Played sheet's text link, and **Feedback** on a saved table (not on the sample tables). Four single-choice rows: `Speed` Slow / Normal / Fast, `Pockets` Generous / Normal / Tight, `Rails` Dead / Normal / Lively, `Hard shots` Stay on / Sometimes jump (each option at least 48 dp). A speed slider (3 to 10 in quarter units, *"From about speed 8"* above it, the bubble `Speed 8` while dragged, §8 Steppers and Sliders) appears only for Sometimes jump. An optional note of up to 200 characters shows an `n/200` counter, and **Save** is a 52 dp button. With no saved table in use the sheet starts with *"Name this table, e.g. Club table 3"* and Save stays disabled until it is named. Pro shows the numbers each answer leads to under its row (rolling resistance, cushion restitution, the pocket cut with its corner mouth in mm, the jump limit); a table measured with the calibration drills says its speed and rails stay as measured. The answers are estimates: they apply to the table in use at once, and the plan starts again from it. Saving while the balls are being moved after a shot is refused (*"Finish moving the balls first"*); the confirmation reads *"Table notes saved"*.
- **Interactive Pocket Switching (`PocketSelectorStrip` + canvas tap):** Tap any highlighted pocket directly on the table (a pocket that two or more legal balls can be potted into opens the pocket chooser, Choosing another shot, below), or in Pro use the `Auto Pocket` / pocket strip, to test alternate routes for the focused shot (Simple has no strip; `Reset step` goes back to the planner's choice); the rest of the plan re-fits to the pocket chosen. Shot options (speed) and the alternative routes list also act on the focused shot.
- **No Direct Pot Card (`FallbackAdviceCard`, `FallbackShotAdvisor`):** When the legal ball has no direct pot and the rack is not complete, one card takes the place of the recommended shot (the Planning Paused card is not used: "no pot" is not a setup problem). Title names the kind and the balls (`Combination: #2 into #3 -> Foot Right`, `Kick: one cushion to #1`, `Safety: hit #1, leave no pot`), then one plain-English sentence and three data points: Speed (word and `/10`), Spin, and the chance of the stated outcome (`Make`, `Legal hit`, `No pot left`, or for a safety `Safety works X %`: Simple rounds to 5 %, Pro adds `legal hit Y %`; `Defaults` → *Show safety success* turns the safety figure off, and a safety with no samples keeps `No pot left`). Pro mode adds one line of numbers (the chance to one decimal, the tip offsets, the kick's cushion point or the safety's cue-ball rest). The table draws the cue ball's path with a ghost ball at contact, each object ball's leg in its own colour, and a ring at a kick's cushion point; the step bar and the fullscreen table show the title and the chance. Existing card tokens only (14 dp corners, `RunoutSpacing.Margin`, primary outline). When the only direct pot is a long shot (make chance under 20 %, the advisor's floor) and the step is not edited, the same card appears beside the planned shot, titled "A Safer Option", directly under the shot card; the table keeps drawing the planned shot.
- **Speed advice (`SpeedAdvice`):** with `Defaults` → *Speed advice* on, and when the saved table in use has a clear speed tendency in the recorded shots (at least 8 shots, at least 8 % off the plan), the shot card adds one line under the speed readout: Simple *"Play this a touch softer: about speed 4.5 (your shots run long on this table)"* (or harder, or short); Pro `Play speed 4.5 (plan 5 · your strokes run +15 % here, 12 shots)`. It is part of the Speed data point, so Simple keeps three numbers. The planned stroke, the path inspector and the cue sandbox keep the plan's own speed. No line on an unsaved table or for another table's tendency.
- **Cue-Ball Path Inspector (`PathWaypointCallout` + markers in `PoolTableCanvas`):** The planned cue-ball line carries small tappable markers at every point where something changes: the draw to stun to forward-roll transitions before contact, the object-ball contact (arrival spin, speed handed to the object ball, spin the cue ball keeps), the slide ending after contact, each cushion (speed and english before and after), other-ball contacts, a scratch, and the final rest. Tapping a marker (or the `ⓘ Path physics` chip) opens one anchored callout with `‹ Back` / `Next ›` to walk the whole shot in path order and an `X` (named *Close*) to close it; tapping empty cloth also dismisses it. Tap priority is cue ball, then waypoint, then pocket; the rest marker of the focused shot is also the stop handle, with a `48 dp` target (Choosing Where the Cue Ball Stops, below). It follows the focused step in Step mode, step 1 in All mode, the sandbox tip and speed, and works in `FullscreenTableScreen`. The `ⓘ Path physics` chip can be dragged to another spot of the canvas, the margin round the rails included (Table Rendering, §8), so it can sit off the cloth and never hides a ball; it keeps its place across restarts, rotation and fullscreen (the place is a pair of fractions of the canvas, so a place saved before the margin existed still shows the chip inside the canvas); a tap still opens the inspector, and an accessibility action, *Move to the other corner*, moves it without a drag. Its box is `48 dp` tall, but a press that starts on a pocket, a ball, a path marker or the cloth under the box goes to the table, not the chip: only the visible pill, and the part of the box clear of those, takes presses (48×48 dp Touch Target & Ergonomics Standard, above). The default place, a quarter of the way across just under the top rail, lies between the head-left and the side pocket of the inline table; the pill and the two pockets' tap circles still overlap a little there, and a press on the overlap is the chip's. Wording follows the display mode: **Simple** uses plain English without units (*"Backspin has worn off here. From this point the ball only slides."*); **Pro** adds `m/s`, `%`, `cm` and `°`. After a cushion the callout states the model's assumption (natural roll), because the simulation does not track draw or follow past the first contact.
- **Fullscreen Landscape Table (`FullscreenTableScreen`):** Entered via the TopAppBar/strip `Fullscreen` action, the small fullscreen button next to the table's `−  1.0x  +` zoom pill (same size as `−` / `+`, labelled "Enter fullscreen" / "Exit fullscreen" for accessibility, and drawn only where a screen supplies the action; the pill stays see-through) or wide-landscape rotation (`maxWidth > maxHeight && maxWidth >= 560.dp`); maximizes the `2:1` table alongside the top pocket HUD, floating `[< Prev] / [Next >]` playback bar with the same rolling-plan behaviour as the Plan screen, and `92 dp` vertical right action rail (`Exit`, `Mode`, `Balls`, `Spin`, `Game`, `Options`, `Scan`). Rotating mid-plan keeps the plan state.

#### Choosing Where the Cue Ball Stops

The player drags the focused shot's stop ring to a spot they prefer, such as more angle on the next ball or a set distance from it. On release Runout looks for the strokes that stop the cue ball at that spot **with the same object ball and pocket**, applies the likeliest pot among those that stop within 10 cm of it (the nearest stop when none does), and shows its speed, its spin, the cushions on the cue ball's route, how close it gets, how it differs from the planner's stroke and what it leaves on the next ball. The stroke is applied only when it stops within **10 cm** of the spot; otherwise nothing changes and the closest reachable stop is shown as a hint. It works the same in Simple and Pro, inline and fullscreen, portrait and landscape. There is no setting for it in `Defaults`, and no way to place the spot by tapping: the spot is chosen by dragging only.

**When the handle is shown.** On the focused shot only, in `Step` mode, whenever the shot on screen is a planned pot that has a next shot after it. It is hidden:
- when there is no plan: before the first plan, while the table is planned again after a ball move or a restart, on `Planning Paused`, after a planner failure, on `Rack complete` and after a recorded foul (the Ball in Hand card);
- in `All` mode;
- while the `Move the balls to where they stopped` banner of the Played update replaces the step bar;
- while a ball is being dragged;
- when the No Direct Pot card replaces the shot (a combination, kick or safety has no fixed pocket to keep);
- on the last ball of the rack (its Position reads `Last ball`, so there is no leave to choose).

The cross and the hint ring (below) hide and come back with the handle. The result block in the shot card stays in `All` mode.

**The handle.**

| Property | Rule |
|---|---|
| Look | The focused shot's existing stop ring (ball-sized, in its current colour) with a grip: four short ticks outside the ring at the top, right, bottom and left, each `4 dp` long, `2 dp` thick, `2 dp` clear of the ring. The ticks are what says "this can be moved"; no other marker is added. |
| Touch target | A `48 dp` circle centred on the ring, in screen space, at every zoom; when the ring and its ticks are larger than that (zoomed in), the target is the ring plus `8 dp`. |
| Hit order | A touch on a ball's disc goes to the ball (the cue ball's tap opens the spin panel, a drag moves the ball). Otherwise a touch inside the handle's target goes to the handle, ahead of any other waypoint marker under it. Then other waypoints, then pockets, then pan. |
| Tap | A press that lifts before the touch slop opens the path inspector at `Cue ball rests`, as the rest marker does today. A long press without movement does nothing extra. |
| Drag | Movement past the platform touch slop (about `8 dp`) starts the drag and owns the gesture. It is its own gesture: it never goes through the ball drag, so it never restarts the plan or drops accepted shots. A second finger (pinch) cancels the drag and carries on as the pinch. |

**While dragging.**
- A ghost ring follows the finger: ball-sized, white at 80 %, dashed (`4 dp` dashes, `3 dp` gaps), `2 dp` stroke. Its centre is kept on the cloth, one ball radius inside the cushion noses; it may pass over balls.
- The stop ring stays where it was at 40 %, so the player sees where they started. Every other overlay of the plan (aim line, ghost ball, paths, waypoint markers, the next shots, heat zone and landing cloud) dims to 35 %. An open path-inspector card closes.
- **Magnifier:** the table magnifier used for ball drags and the photo-scan corners (`drawPrecisionLoupe`): radius `56 dp` (at most 24 % of the canvas's short side), `42 dp` above the finger (`computeLoupeCenter`, which moves it sideways near the top edge), zoom `2.4×`, `PrimaryCyan` bezel, crosshair and red centre dot on the ghost ring's centre. Its badge reads *"Cue ball stop"* in Simple and the straight-line distance to the next ball in Pro (*"38 cm to #4"*).
- Nothing is planned or searched while dragging. `Prev`, `Next` and `Played ›` ignore taps until the finger lifts.
- **Back**, a pinch or a rotation cancels the drag: the ghost goes, the plan is as it was, nothing is sent.

**On release.**
- **Dropped within 2 cm of the current stop:** nothing happens; no search and no `edited` mark.
- **Working:** the line under the step bar reads *"Working it out…"* (on the fullscreen bar it takes the run-out line's place, which already goes while the table is planned; inline the `Plan at a glance` card reads *"Updating…"*) and the shot card shows the same line in its result block. `Prev`, `Next` and `Played ›` are disabled, as for any re-plan. The handle stays draggable: a new drag cancels the search, and only the last release counts.
- **Reached (within 10 cm):** the found stroke becomes the focused step's edit. The path, the stop ring, the waypoint markers (including every cushion contact on the cue ball's route) and the figures (`Make`, `Position`, the run-out chance) all show it. The step reads **edited** and `Reset step` appears. The result block and the step-bar line appear, and TalkBack announces the result.
- **Not reached (nothing within 10 cm):** nothing is applied: no edit, no `edited` mark, and the plan, `Next` and `Played ›` stay exactly as they were. The overlays return to full strength, the card and step-bar line give the unreachable message, and the hint ring marks the closest stop that can be reached.
- **The search fails:** *"Couldn't work out a stroke for that spot. The plan is unchanged."*, and nothing is applied.

**Marks on the table after release.**
- **Your spot:** a small cross (`12 dp`, white `2 dp` strokes with a `1 dp` dark outline) where the finger lifted. Not interactive. It stays until the result is cleared (below).
- **The planner's stop:** while the step is edited this way, the planner's own stop stays as a faint dashed ring (`TextSecondary` at 50 %), so the two leaves can be compared on the table.
- **Closest reachable stop** (not reached only): a dashed `WarningAmber` ring, ball-sized, with a thin dashed amber line from the cross to it and a dark label pill *"Closest"* beside it, so the colour is never the only signal. It is not interactive; dragging the handle onto it reaches it. It goes with the next drag, any edit of the step, `Next`, `Played ›`, `Prev`, a restart, or a tap on empty cloth.

**The result in the shot card.** A block headed *"Your stop"* (`titleSmall`) inside the `Recommended Shot` card (Simple) or under the focused step of the `Plan #1` card (Pro), directly below the speed line and after a `16 dp`-inset divider (a distinct sub-row of one card, §8). It belongs to the Speed and Position data points, like the speed advice line, so Simple still shows three metrics.

| Element | Simple | Pro |
|---|---|---|
| Header | `Your stop` | `Your stop` |
| Working | *"Working it out…"* | *"Working it out…"* |
| Stroke (reached) | *"To stop here: a touch softer with a little more draw (speed 6.25), off the right long cushion, then the foot cushion. Lands about 4 cm away."* | Title line: *"Stops 4 cm from your spot"*<br>*"Speed 6.25 · 1.43 m/s · tip side 0.00 R, height −0.30 R"*<br>*"Route: off the right long cushion, then the foot cushion"* |
| Change from the plan | inside the sentence (*"a touch softer with a little more draw"*) | *"Change from plan: speed −0.75 (7 → 6.25), height −0.20 R"* |
| Next ball | *"Next ball #4: closer, a straighter angle, an easier pot."* | *"Next ball #4: 40 cm away, 15° cut, 94 % (plan: 85 cm, 32°, 86 %)"* |
| Next ball is a different ball after the re-plan | *"Next shot is now #5 (was #4): closer, a straighter angle, an easier pot."* | *"Next ball #5: 40 cm away, 15° cut, 94 % (plan: #4, 85 cm, 32°, 86 %)"* |
| Ways to get there | not shown (the best one only) | Header *"Ways to get there (3)"*, then one row per way (below) |
| Not reached | *"No stroke stops there. Closest: 18 cm short."*<br>*"Drag the stop to the amber ring to use it."* | Same two lines, then *"Closest stroke: Follow · speed 9.5 · right long, foot"* |

**Wording rules** (one helper builds both modes, so the step-bar line, the card, the sheet and TalkBack say the same):
- **Distance to the spot**, rounded to whole cm (metres with one decimal from 1 m: *"1.2 m short"*). Simple: *"Lands about N cm away."*, and *"Lands right on the spot."* under 2 cm. Pro: *"Stops N cm from your spot"*, and *"Stops under 1 cm from your spot"* under 1 cm.
- **Direction of the closest stop** (not reached): take the line from the spot to the closest stop and compare it with the cue ball's last direction of travel on that stroke. Mostly backwards: *"short"*; mostly forwards: *"past"*; mostly across: *"to the side"*.
- **Speed change** (chosen minus planned, in quarter units): `0` is left out; `0.25`–`0.75` *"a touch softer"* / *"a touch harder"*; `1`–`2` *"softer"* / *"harder"*; more than `2` *"much softer"* / *"much harder"*.
- **Spin change.** The family (`Draw`, `Stun`, `Follow`) comes from the search, and the planner's stroke is classified the same way. Same family: a tip height change under `0.10 R` is left out; otherwise *"more draw"* / *"less draw"* (or follow), with *"a little"* in front when the change is under `0.30 R`; Stun to Stun is left out. A different family: *"with draw instead of follow"* (and the like). Side, when it changes by `0.10 R` or more: *"and a little right side"* / *"and right side"* (left the same), *"and less side"*, or *"and no side"* when the new side is under `0.05 R`.
- **Joining:** speed first, then *"with"* and the spin (*"a touch softer with a little more draw"*); the same speed reads *"the same speed with more draw"*; the same spin reads *"a touch softer, same spin"*; no change at all reads *"the planned stroke"*.
- **Cushions** use the names of the kick advice: *head*, *foot*, *left long*, *right long*. Simple: *", with no cushion"*, *", off the right long cushion"*, *", off the right long cushion, then the foot cushion"*, and from three on *", off 3 cushions"*. Pro route line: *"Route: no cushion"*, *"Route: off the right long cushion"*, *"Route: off the right long cushion, then the foot cushion"*, *"Route: 3 cushions (right long, foot, left long)"*. Short form for rows and the step bar: *"no cushion"*, *"right long"*, *"right long, foot"*, *"3 cushions"*.
- **Next ball, Simple** (the new leave against the planner's leave): distance 10 cm or more nearer *"closer"*, 10 cm or more further *"further away"*, otherwise *"about as close"*; cut 5° or more smaller *"a straighter angle"*, 5° or more larger *"a wider angle"*, otherwise *"about the same angle"*; make chance 3 points or more higher *"an easier pot"*, 3 or more lower *"a harder pot"*, otherwise *"about as easy to pot"*. All three unchanged: *"Next ball #4: about the same leave as the plan's."* Pro gives the centre-to-centre distance in cm, the cut in whole degrees and the make chance in whole percent, the plan's figures in brackets.

**Ways to get there (Pro).** Up to three reached strokes from the search, in its order (the strokes that stop within 10 cm of the spot first, the likeliest pot first among them; when none does, the nearest first, a tie within 3 cm going to the higher make chance), chosen to differ in spin family or cushion route. Each is a `56 dp` two-line row, the whole row selectable with a leading radio button (`Role.RadioButton`): line 1 *"Draw · speed 6.25 · right long, foot"*, line 2 *"4 cm off · make 88 %"*. The applied stroke is selected. Tapping another row applies it like a release (*"Working it out…"*, then the block shows that stroke) and the list stays in its order. With one way only, the header and rows are not shown.

**Step-bar line and the `Your stop` sheet.** The step bar repeats the result in one line under its controls, below the run-out line in fullscreen (`bodySmall`, one line with ellipsis, a polite live region), inline and fullscreen alike, so the result never depends on the shot card being on screen:

| State | Simple | Pro | Action |
|---|---|---|---|
| Working | *"Working it out…"* | *"Working it out…"* | none |
| Reached | *"Stops about 4 cm from your spot"* (*"Stops right on your spot"* under 2 cm) | *"Stops 4 cm from your spot · 2 cushions"* (*"no cushion"*, *"1 cushion"*) | **Details** (text button, `48 dp` target) |
| Not reached | *"No stroke stops there. Closest: 18 cm short."* (up to two lines) | same | none |
| Search failed | *"Couldn't work out a stroke for that spot. The plan is unchanged."* | same | none |

In Simple this line is the only figure added to the bar, and only after the player's own drag. **Details** opens the `Your stop` bottom sheet (title, header divider, then the same block as the card in the current mode, with the Pro rows applying at once). It closes by dragging down, a tap outside or Back, and closes by itself when the result is cleared.

**Reset, other edits and continuing.**
- `Reset step` (step bar) restores the planner's exact earlier stroke, stop and figures, not a fresh plan. It clears the cross, the planner ring, the hint, the result block and the step-bar line, and the handle returns to the planner's stop.
- A second drag on an edited step starts from the current stop. The comparison is always with the planner's own stroke, never with an earlier chosen one.
- Changing the spin, speed, pocket or route of the step afterwards replaces the chosen stroke: the result block, the line and the cross go, and the step stays **edited** by the new change. A change of plan length keeps the result.
- `Next` and `Played ›` behave as for any edited step and continue from the chosen stroke's own stop (where it really stops, not the dropped spot). They are never disabled because of a drag: after a spot that cannot be reached they continue the unchanged plan. `Next` clears the result. If the player comes back to the step with `Prev` while the edit is still in place, the block and the cross show again.
- A restart (a moved ball, a new game, table, photo or preset) clears everything.
- Played records the chosen stroke and its stop. The update banner's faint dashed ring and Pro's *"cue ball 24 cm past the plan"* measure from that stop.

**Accessibility.**
- The handle is a node of its own over the canvas with the content description *"Cue ball stop. Double-tap for details. Double-tap and hold, then drag to choose where it stops."*, the state description *"Planned by Runout"* or *"Your spot, stops 4 cm away"*, and the click label *"Show details"* (it opens the path inspector, like a tap). With TalkBack or VoiceOver, double-tap and hold passes the drag through to the canvas. There is no tap-to-place alternative.
- After a release, TalkBack announces the result once: Simple reads the stroke sentence, then the next-ball line; Pro reads the title, the stroke line and the route line, then the next-ball line. Not reached: *"No stroke stops there. Closest: 18 cm short. The plan is unchanged."*
- The rows of *Ways to get there* read as radio buttons with their two lines merged.
- The hint ring carries the word *"Closest"*, and the cross and planner ring are decorative (not in the accessibility tree).

**Fullscreen and landscape tablets.** The handle, the magnifier, the cross and the rings work the same on `FullscreenTableScreen`, which a wide landscape screen (a tablet on its side) enters by itself. The result appears in the floating playback bar's line. **Details** opens the `Your stop` sheet, which on a wide screen is at most `640 dp` wide and centred, so the table stays visible on both sides. Rotating during a drag cancels it; rotating after a result keeps it, like the rest of the plan. Where the inline Plan's shot card is below the fold (a tall tablet layout), the step-bar line and the sheet carry the whole result, and nothing needs scrolling to see it.

#### Fouls on the Plan: the Miss Line and Edits That Foul

Every planned pot knows what its misses do: either a ball reaches a cushion after the cue ball's first contact (a legal miss, and the turn simply passes), or the miss is a foul and the opponent gets ball in hand. The planner and the run-out chance already count a foul miss as worse than a legal one. This section covers how the card says so. Fouls are judged by WPA rules, the rules Runout follows (it has no rule-set choice). Under WPA a ball frozen to a cushion counts once it leaves the cushion and comes back. The stricter APA and CSI readings are explained in Rules, in *No cushion after contact*.

**The figure.** The engine gives each pot its **foul share of misses** (`foulOnMissProbability`): of the shot's simulated misses, the weighted share that are fouls, from 0 to 1. A miss is a foul when no ball reaches a cushion after contact, when the cue ball goes in, when a ball leaves the table, or when the wrong ball is struck first. A shot is **foul if missed** when the share is **0.50 or more**, and **legal if missed** below that, so the card never says *foul* unless most misses are fouls. Pro names a reason: the kind of the nominal miss (the miss closest to the planned stroke) when that miss is a foul, as `no cushion`, `scratch`, `ball off the table` or `wrong ball first`. When the nominal miss is legal, no reason is given.

**When the line shows.**

| Shot on screen | Simple | Pro |
|---|---|---|
| A planned pot, not edited | Only when it is foul if missed **and** the miss chance is at least 10 % (`Make` below 90 %) | Always |
| An edited pot (the step reads **edited**) | Always, legal or foul | Always |
| A pot with no foul share (no simulated misses) | Hidden | Hidden |
| The `This shot doesn't work as set` card, the No Direct Pot card, `Rack complete`, the Ball in Hand card, or no plan | Hidden (the card says what matters) | Hidden |

**Text.** Both modes use a whole percentage with a space before `%`, as on the run-out line.

| Case | Simple | Pro |
|---|---|---|
| Foul if missed | *"If it misses: foul, ball in hand"* | *"If it misses: foul 62 % · no cushion"* (or `· scratch`, `· ball off the table`, `· wrong ball first`); with a legal nominal miss, *"If it misses: foul 62 %"* |
| Legal if missed | *"If it misses: legal"* (edited shots only) | *"If it misses: legal (foul 12 %)"*; *"(foul under 1 %)"* when the share is above 0 but rounds to 0; *"If it misses: legal"* when it is 0 |

**Where it sits.** Directly under the `Make` / `Position` pair, `4 dp` below it: in the `Recommended Shot` card (Simple), and under the focused step's pair in the `Plan #1` card (Pro). It is one line of `bodySmall`, SemiBold, that wraps to two lines on a narrow screen (it is never cut off at 384 dp). A legal miss is shown in `TextSecondary` and a foul in `WarningAmber`; the word *foul* carries the meaning, so colour is never the only signal. An `ⓘ` at the end of the line (`48 dp` target) opens the term *"Foul on a miss"*: *"A miss is a foul if the cue ball drops, a ball flies off, the wrong ball is hit first, or nothing reaches a cushion: your opponent gets ball in hand."* The fullscreen table has no shot card, so there the same text, with the same rules, shares the floating step bar's information line with the run-out chance, above the `Your stop` line, and the bar does not grow taller for it (Plan at a Glance, Fullscreen). The inline step bar does not repeat it.

**The three-number rule.** The line belongs to the `Make` data point, because it says what a miss costs, just as the speed advice belongs to `Speed`. Simple's line has no number, so Simple's shot card still shows three numbers (`Make`, `Position` and `Speed`) and its inline step bar two. Pro's percentage is a Pro detail.

**Accessibility.** The line is read in order after the pair (*"If it misses: foul, 62 percent, no cushion"*). When an edit by the player turns a legal miss into a foul, or a foul into a legal miss, TalkBack announces it once, politely: *"If it misses: now a foul, ball in hand"* or *"If it misses: now legal"*. A change in the percentage alone is not announced.

**Edits that make the shot a foul.** Sometimes an edited shot is a foul as played, for example a speed so soft that nothing reaches a cushion. Then the `This shot doesn't work as set` card takes a title that names the foul, and the step-bar refusal says the same. Both modes read alike, because the nominal outcome has no percentage. The card keeps its amber look. Inline, its title is a polite live region, so TalkBack announces the result of the edit once. In fullscreen the refusal line does this instead.

| What the edited shot does (nominal outcome) | Card title | Card body | Refusal under the step bar |
|---|---|---|---|
| The cue ball stops before it reaches the ball | *"Foul as set: the cue ball stops short"* | *"At this speed the cue ball stops before it reaches ball #5, so your opponent would get ball in hand. Try more speed, or tap Reset step to go back to the planned shot."* | *"Foul at this speed: the cue ball stops short of ball #5. Change the shot before moving on."* |
| It misses, and no ball reaches a cushion after contact | *"Foul as set: no ball reaches a cushion"* | *"After the cue ball hits ball #5, nothing reaches a cushion, so your opponent would get ball in hand. Try more speed, or tap Reset step to go back to the planned shot."* | *"Foul as set: no ball reaches a cushion after ball #5. Change the shot before moving on."* |
| The cue ball goes in (whether the ball is potted or not) | *"Foul as set: the cue ball goes in"* | *"The cue ball drops in a pocket on this shot, so your opponent would get ball in hand. Change the spin or speed, or tap Reset step to go back to the planned shot."* | *"Foul as set: the cue ball scratches. Change the shot before moving on."* |
| It misses, and a ball reaches a cushion | *"This shot doesn't work as set"* | *"It misses ball #5, but a ball reaches a cushion, so the miss is legal. Change the spin, speed or pocket, or tap Reset step to go back to the planned shot."* | *"This shot misses ball #5 (a legal miss). Change the shot before moving on."* |
| Anything else (another pocket, an extra ball, a ball over the table's hard-shot limit) | unchanged | unchanged | unchanged |

The rows are checked from the top, and the first one that applies is shown. A ball over the hard-shot limit keeps its own wording, because the limit says a ball *may* jump, not that it does.

#### Recording a Foul and Ball in Hand

The `Played` sheet also asks whether the shot was a foul. Where the table can show it, the answer is filled in, and the player confirms or changes it. A recorded foul gives the opponent ball in hand and ends the player's run. To keep practising, the player takes the ball in hand themselves and places the cue ball.

**The row.** After **Made** or **Missed** is chosen, below *How? (optional)* when the shot missed, the sheet shows:
- the header *"Was it a foul?"* (`titleSmall`, like *Did it drop?*);
- the line *"Leave it empty if the shot was legal."* (`labelSmall`, `TextSecondary`);
- one wrapping row of single-choice filter chips, each at least `48 dp` high and `8 dp` apart.

| Chip | Content description | Offered after | Means |
|---|---|---|---|
| `Scratch` | *"Scratch: the cue ball went in"* | Made, Missed | the cue ball was pocketed |
| `No cushion` | *"No cushion: no ball reached a cushion"* | Missed only (a potted ball meets the rule) | nothing reached a cushion after contact |
| `Wrong ball first` | *"Wrong ball first"* | Made, Missed | the cue ball touched another ball first |
| `Ball off the table` | *"Ball off the table"* | Made, Missed | any ball left the table, the cue ball included |
| `Other` | *"Other foul, such as a touched ball or a double hit"* | Made, Missed | any other foul from Rules |

The sheet records one foul per shot. Under WPA only the most serious foul of a shot counts, and each of these gives the same ball in hand. Tapping another chip moves the choice, and tapping the chosen chip clears it. Switching from Missed to Made clears `No cushion`. With no chip chosen, the shot was legal. The header labels the chip group, so TalkBack reads *"Was it a foul?"* and then each chip as selected or not selected.

**Filled in from the table.** When the player finishes the update (**Done** after moving the balls, or **Use this table** after a photo), Runout checks what it can know:

| The update shows | Chip filled in | Mark on the chip |
|---|---|---|
| The cue ball answered *It was potted* (photo), or taken off the table while moving the balls | `Scratch` | `from the table` |
| A ball answered *Off the table* (photo) | `Ball off the table` | `from the table` |
| A miss, where the plan's nominal miss reaches no cushion and every ball moved less than its starting distance to the nearest cushion | `No cushion` | `suggested` |

`Scratch` takes priority over `Ball off the table`, and `No cushion` is used only when neither applies. Nothing else is guessed: `Wrong ball first` and `Other` are always the player's call.

**The foul check.** The update can show a foul the player has not chosen, including when the player chose none. If so, the sheet opens again before anything is recorded and shows only:
- the same title (*"Shot 3 · #3 into Foot Right pocket"*);
- *Was it a foul?* and the chip row. The chip the table points to gains *" · from the table"* (or *" · suggested"*) in its label and in its content description (*"Scratch, from the table"*). It is selected, unless the player had already chosen another foul; then the player's choice stays selected and the mark sits on the unselected chip. The mark stays whatever the player picks, so what the table said stays visible;
- one evidence line (`bodySmall`): *"From the table: the cue ball was potted."*, *"From the table: ball #4 went off the table."* (*"…: the cue ball went off the table."*), or *"Suggested: no ball seems to have reached a cushion. Check before you record."*;
- **Record shot** (filled, full width, `52 dp`) and **Back to the table** (text, `48 dp`). **Back to the table** returns to moving the balls, or to the photo check, with nothing recorded. Back and a swipe down do the same.

The sheet's title is announced when it opens, then the evidence line. When the update shows nothing new (no foul, or the foul the player already chose), **Done** records at once, as before.

**After a foul is recorded.**
- The snackbar reads *"Shot recorded · foul, ball in hand to your opponent"* in Simple. Pro names the foul: *"Shot recorded · foul (no cushion), ball in hand to your opponent"*. Pro leaves out the cue ball's distance from the plan, because the run is over.
- The run ends, and Runout does not plan a next shot for the player. The Ball in Hand card takes the shot card's place. The step bar reads *"Foul · run over"* instead of the shot: Prev and Next (or `Played ›`) are disabled, and the run-out line, the shot strip and the `Plan at a glance` card are hidden, as on `Rack complete`.
- The table shows the balls where they stopped, with no plan lines, no path-physics chip and no stop handle.

**The Ball in Hand card** uses the existing card tokens with an amber outline. Its title is a polite live region, so it is announced once when the card appears.

| | Simple | Pro |
|---|---|---|
| Title | *"Foul: your opponent has ball in hand"* | *"Foul (scratch): your opponent has ball in hand"*, naming the recorded foul (scratch, no cushion, wrong ball first, ball off the table, other) |
| Body | *"Your run ends here. To keep practising, take the ball in hand yourself: place the cue ball and Runout plans from there."* | same |
| Action | **Place the cue ball** (filled, `48 dp`) | same |

The game ball changes the card:
- **8-ball, the 8 went down or off the table on the foul.** The rack is lost. Title *"Foul with the 8-ball: you lose the rack"*, body *"Under the rules this rack is over. Reset the table to start a new one."*, action **Reset table**, which opens the existing reset confirmation.
- **9-ball or 10-ball, the 9 (or 10) went down or off the table on the foul.** It is put back, not won. The body begins *"The 9 comes back up: Runout puts it on the foot spot."* Runout places it on the foot spot or, when that is covered, as close behind it as it fits on the line to the foot cushion. Then the card offers **Place the cue ball** as usual.

**Placing the cue ball.** **Place the cue ball** opens an Inline Step Banner in place of the step bar: *"Drag the cue ball to where you want it"*, with **Cancel** (text) and **Done** (filled), each at least `48 dp`. The cue ball starts where it stopped. If it went in or off the table, it starts on the head spot, or the nearest free point. Only the cue ball can be dragged. The usual ball-drag magnifier shows, it cannot overlap another ball, and nothing is planned while it moves. **Done** plans from this table as a new start, with no accepted shots. **Cancel** and Back return to the Ball in Hand card, with the cue ball as it was. Placing the cue ball is not recorded. The cue ball's content description in this mode is *"Cue ball, ball in hand. Double-tap and hold, then drag to place it."*

**Stored with the shot.** The shot record gains one optional value: the foul the player recorded (scratch, no cushion, wrong ball first, ball off the table or other), or none. Shots recorded before this existed read as no foul. Whether the table filled the answer in is not stored. The value stays on the device with the rest of the shot history and is deleted with it.

#### Plan at a Glance and the Plan Breakdown

A plan rests on two skills: potting each ball (**Make**) and leaving the cue ball where the next shot stays good (**Position**). One small card above the table sums both up for the plan on screen, adds the run-out chance and says which skill level is likely to run the plan out. Once the player has recorded enough of their own play, the card also shows the same plan with the player's own figures, in a second colour. Tapping the card opens a breakdown of every shot. To make room, other parts of the page move or go (What moves, below), so the page ends up calmer than before, not busier.

**Two series: your level, and you.** Every figure below exists twice.
- **Level** (the default, always shown): the plan played with the player's setup profile: the skill level they chose (`New to Pool`, `Casual / League` or `Advanced / Competitive`, set at setup or in Player Profile) with their other setup answers. It never uses the player's recorded shots, so it stays a fixed yardstick.
- **You** (shown once the player's stats are unlocked, Unlocking your stats below): the same plan, with the same strokes, played with the player's own fitted profile: their measured aim error and their measured cue-ball control from recorded shots.

The `Make` / `Position` pair on the shot card, the step bar and the first colour of the rings always show the level series. The you series appears only as the second colour on the card and as a line in the breakdown. `Use my stats in plans` (§9.F) still decides which profile chooses the plan's shots; it does not change which series a figure shows.

**The figures.** Each one is defined once and reads the same everywhere: on the card, in the breakdown, in the `Make` / `Position` pair, on the step bar and in TalkBack.

| Figure | Definition |
|---|---|
| **Make** (one shot) | The shot's make chance for the series' profile. For the level series with `Use my stats in plans` off it is the plan's own `uncertainty.makeProbability`. |
| **Position** (one shot) | `positionChance`: the chance that the cue ball stops, without a scratch, where the best next pot keeps at least **80 %** of the make chance it has from the planned spot. It is the weighted share of the shot's landing cloud that passes that test. It measures cue-ball control, not how hard the next ball is (that ball's own Make covers it). It has no value on the last ball of the rack. |
| **Shots counted** | The shots of the plan on screen: the shot on the table and every shot planned after it, the same shots the run-out chance covers. Accepted shots are not counted. With `Full rack`, the shots planned so far, updated as each one arrives. |
| **Average make** | The arithmetic mean of Make over the shots counted. |
| **Average position** | The mean of Position over the shots counted that have one, so every shot but the last ball of the rack. The last shot on screen counts when it is not the rack's last ball: its Position is measured against the best pot after it, like any other shot. When only the last ball is left, the ring reads `Last ball`. |
| **Run-out chance** | The position-aware estimate (`RunoutEstimate.positionAware`) of the same shots, for the series' profile. |
| **Level chance** | The run-out chance of the same shots, with the same strokes, played by each level's starting profile. The chance at the player's own level is the level series' run-out chance, so the card and the breakdown always agree. |
| **Likely level** | The lowest level whose level chance is **50 % or more**: the level that runs these shots out more often than not. |
| **Your chance** | The you series' run-out chance, once the stats are unlocked. |

Averages are taken from unrounded figures and then rounded, so a ring can differ by one point from the mean of the rows as printed. The tier of each figure follows the `Make` / `Position` pair: `Easy` from 65 %, `Medium` from 35 % to 64 %, `Hard` under 35 %, written as a word in `SuccessGreen`, `WarningAmber` or `DangerCoral`. On the card the tier belongs to the level series. The run-out chance has no tier and no tier colour.

**Why the averages and the run-out chance differ.** The averages say how hard each shot is. The run-out chance needs every shot in a row, so it is always lower: three shots at 90 % each clear about 73 % of the time. The card's `ⓘ` says this (below), and so does the first line of the breakdown.

##### The card

```
Stats unlocked (Pro shown; Simple has no "you" figures on the card)
+- Plan at a glance (Card, SurfaceLow, 1 dp SurfaceHigh border) -------------+
|  PER SHOT, ON AVERAGE          Run-out chance (i)                          |
|    .----.      .----.          61 % · you 54 %                             |
|   ( 85 % )    ( 70 % )                                                     |
|    '----'      '----'          Likely to run out                           |
|  Make · Easy  Position · Easy  Casual / League and up                   >  |
|  ┄ you 78 %   ┄ you 64 %       With your stats: likely (54 %)              |
|  ━ Casual / League   ┄ You                                                 |
+----------------------------------------------------------------------------+

Before the stats are unlocked
+----------------------------------------------------------------------------+
|  PER SHOT, ON AVERAGE          Run-out chance (i)                          |
|   ( 85 % )    ( 70 % )         about 60 %                                  |
|  Make · Easy  Position · Easy  Likely to run out                           |
|                                Casual / League and up                   >  |
|  [lock] Unlock your stats: 12 of 20 shots                               >  |
+----------------------------------------------------------------------------+
```

| Part | Rule |
|---|---|
| Place | On `Plan`, between the action strip and the table card, `8 dp` below the strip and `8 dp` above the table card (the same column, so it reads as part of the plan the table shows). Portrait only: the fullscreen table has no card (Fullscreen, below). |
| Size | Full width inside the `16 dp` screen margins; `16 dp` padding; about `176 dp` high in the side-by-side layout (`190 dp` in Pro with the you captions). |
| Container | Material 3 `Card(onClick = …)`, `SurfaceLow`, `14 dp` corners, `1 dp` `SurfaceHigh` border, like the other plan cards. The card is the button that opens the breakdown sheet; the `ⓘ` and the unlock line are separate targets. |
| Overline | *"PER SHOT, ON AVERAGE"* (`labelSmall`, SemiBold, `TextSecondary`), above the two rings, in the capitals the `MAKE` / `POSITION` pair already uses. It is what tells the rings apart from the focused shot's figures on the step bar. |
| Rings | One `Canvas` per ring (`PlanRing`), `64 dp`, `12 dp` apart, each arc starting at 12 o'clock and running clockwise with round caps. **Outer arc, level:** `6 dp` stroke, solid, `LevelSeries` (§8), on a `SurfaceHigh` track. **Inner arc, you:** drawn only when the stats are unlocked, `3 dp` stroke, `3 dp` inside the outer track, **dashed** (`5 dp` dashes, `3 dp` gaps, `PathEffect.dashPathEffect`), `YouSeries` (§8), with no track. The two series differ in place (outside and inside), pattern (solid and dashed), lightness and label, so colour is never the only difference. |
| Ring centre | The level figure only, `titleSmall` (14 sp, Bold, `TextPrimary`, tabular figures): *"85 %"*. When only the last ball is left, the position ring has empty arcs and reads *"Last ball"* (`labelSmall`, `PrimaryCyan`). |
| Ring captions | Centred `4 dp` under each ring: *"Make · Easy"* and *"Position · Easy"* (`labelMedium`; the name in `TextPrimary`, the tier word in its tier colour). In Pro with the stats unlocked, a second caption line: a `12 × 2 dp` dashed `YouSeries` swatch and *"you 78 %"* (`labelSmall`, `TextPrimary`). Simple shows no you figure on the card. |
| Legend (stats unlocked) | A row across the card under the captions (`labelSmall`, `TextSecondary`): a `16 × 4 dp` solid `LevelSeries` swatch and the chosen level's name (*"Casual / League"*), `16 dp` gap, a `16 × 3 dp` dashed `YouSeries` swatch and *"You"*. Same in Simple and Pro. |
| Unlock line (stats locked) | In the legend's place: a full-width row with its own click (`Role.Button`, `48 dp` target, `36 dp` visible), a `16 dp` lock icon, *"Unlock your stats: 12 of 20 shots"* (`labelMedium`, `TextPrimary`, one line, up to two at large text) and a `24 dp` chevron. It opens the `Unlock your stats` sheet (Unlocking your stats, below). |
| Run-out block | Label (`labelSmall`, `TextSecondary`): *"Run-out chance"*, or *"Next 5 shots"* when the shots counted stop short of the end of the rack, or *"This shot"* for a single shot. An `ⓘ` follows the label (below). Figure (`titleMedium`, SemiBold, `TextPrimary`): Simple *"about 60 %"* (rounded to 5 %, *"under 5 %"* when it rounds to 0), Pro *"61 %"*; Pro with the stats unlocked adds *" · you 54 %"* in `bodySmall`. |
| Level block | `8 dp` under the run-out block. Label (`labelSmall`, `TextSecondary`) and value (`bodySmall`, SemiBold, `TextPrimary`, up to two lines), from the tables below; with the stats unlocked, one more line for you (below). |
| Chevron | A `24 dp` chevron (`TextSecondary`) at the end of the text column. It is decorative: the card itself is the button. |
| `ⓘ` | An `18 dp` icon right after the run-out label, its own `48 dp` target (Compose extends the touch target, so the row does not grow), outside the card's click. It opens the term **"Average or run-out?"**: *"The rings average each shot. A run-out needs every shot in a row, so it is lower: three shots at 90 % clear about 73 %."* |
| Narrow screens and large text | The rings and the text sit side by side when the card's inner width is at least `296 dp` and the font scale is under 1.3. Otherwise they stack: the rings centred on one row with their captions, the run-out and level blocks below at full width, then the legend or the unlock line, the chevron at the top right. A ring grows past `64 dp` when its figure needs it, so nothing is clipped at a font scale of 2. Nothing in the card scrolls sideways or is cut off at `320 dp`. |

**The level line.**

| The shots counted | Label |
|---|---|
| reach the end of the rack | *"Likely to run out"* |
| stop short of the end of the rack | *"Likely to clear these 3"* (the number of shots counted) |
| are one shot that is not the last ball | *"Likely to make this shot"* |

| Lowest level at 50 % or more | Value |
|---|---|
| `New to Pool` | *"Every level"* |
| `Casual / League` | *"Casual / League and up"* |
| `Advanced / Competitive` | *"Advanced / Competitive"* |
| none | *"Hard at every level"* |

With the stats unlocked a third line follows the value (`bodySmall`, `TextPrimary`): *"With your stats: likely"* when your chance is 50 % or more, *"With your stats: under half the time"* below that. Pro adds the figure: *"With your stats: likely (54 %)"*. The line words a likelihood, never a verdict on the player: it never says *too hard* or *should*, and the level value does not single out the player's own level. It names the levels exactly as the welcome tour does. The level chances always use the starting profiles of the three levels, never the player's stats.

**While the figures are worked out.**

| State | Card |
|---|---|
| The first plan of a table is worked out | Empty tracks, the centres read *"–"*, and the run-out figure reads *"Planning…"*. |
| The table is planned again (a ball moved, an edit, a pocket, the plan length, a stop being worked out) | The last figures stay at 38 % opacity and the run-out figure reads *"Updating…"*. When the plan lands, the arcs move from the old values to the new ones over `300 ms`; with the system's animations turned off they change at once. |
| The plan is ready but the run-out estimate is not | Rings at full strength; the run-out figure reads *"Working it out…"* (`bodySmall`, `TextSecondary`). |
| The level chances or the you series are not ready | The level value, or the you arcs and the *"With your stats"* line, read or show *"Working it out…"* / nothing until they land; the level arcs never wait for them. |
| `Full rack` is planning the rest of the rack | The figures cover the shots planned so far and update as each one arrives; the label reads *"Next 5 shots"* until the plan reaches the end of the rack. |
| The shot on the table doesn't work as set | The rings read *"–"* and the text column reads *"This shot doesn't work as set"* (`WarningAmber`, the words carry the meaning). The card still opens the breakdown. |
| `Defaults` → *Show run-out chance* is off | The run-out block is left out and the level block moves up. |
| No plan to sum up | The card is hidden: `Planning Paused`, a planner failure, the No Direct Pot card, `Rack complete`, the Ball in Hand card, and while the balls are moved or the cue ball is placed (the banner replaces the step bar). |

##### Unlocking your stats

The you series, `Use my stats in plans` (§9.F) and the Runout Rating unlock together, by one rule: **`unlockShots` = 20 recorded shots**, counting the shots recorded with `Played ›` (Made or Missed) that the aim fit actually uses. Recorded shots are the only way to unlock: racks played with `Played ›` already count shot by shot, and drill scores carry no ball positions. Shots whose table was updated afterwards (balls moved or a photo) also measure where the cue ball stopped, so they make the cue-ball control part of the figures more accurate, but they are not needed to unlock.

**The unlock line** (on the card and in the `Defaults` row): *"Unlock your stats: 12 of 20 shots"*. TalkBack: *"Unlock your stats, 12 of 20 shots. Double-tap to see how."*

**The `Unlock your stats` sheet.** A `ModalBottomSheet` opened from the card's unlock line and from the `Use my stats in plans` row in `Defaults`. The shared sheet header (*"Unlock your stats"*, **Done**), the header divider, then:
- *"To show your own figures beside your level's, Runout needs 20 of your shots recorded with Played."* (`bodyMedium`);
- the progress, *"12 of 20 shots"* (`titleSmall`), and a Material 3 `LinearProgressIndicator` (`4 dp`, `PrimaryCyan` on `SurfaceHigh`);
- *"Updating the table after a shot (moving the balls, or a photo) also shows where your cue ball stopped, which makes your figures more accurate."* (`bodySmall`, `TextSecondary`);
- **Turn on Played** (text button, `48 dp`), shown when `Defaults` → *Next button* is *Preview the plan*: it switches it to *Record what I played* and shows the snackbar *"Played is on"*;
- *"Your shots stay on this phone."* (`bodySmall`, `TextSecondary`).

The progress and its bar are one merged node (*"12 of 20 shots recorded"*). When the stats unlock, the card's unlock line becomes the legend, the you arcs draw in once (`300 ms`, or at once with animations off), and a snackbar says *"Your stats are unlocked: plans now show your figures too."* once.

**How settled the you figures are.** The you series follows the Runout Rating's states, with the same counts, and says so lightly:

| State | Recorded shots the fit uses | On the card and in the breakdown |
|---|---|---|
| Early estimate | 20 or more | The legend reads *"You · early estimate"*; Pro's captions read *"you 78 % · early"*; the breakdown's you lines end *"(early estimate)"* |
| Provisional | 50 or more, 15 of them half-ball cuts or thinner | *"You · provisional"* in the legend, *"(provisional)"* in the breakdown; nothing on Pro's captions |
| Settled | 100 or more, 30 of them half-ball cuts or thinner | *"You"*, with no note |

The note is words in the legend's `labelSmall`, never a colour or a separate badge, and the arcs look the same in every state. TalkBack reads it with the you values (*"with your stats, early estimate, 78 percent"*).

**The Runout Rating.** The player rating has its own page (route `Runout Rating`, reached from `My Stats`) and its own spec. The card and the breakdown do not show it; it unlocks with the same 20 shots.

##### The breakdown

**Why a bottom sheet.** The breakdown is optional detail about the plan the table is showing, so it opens over the page as a Material 3 `ModalBottomSheet` (`Plan breakdown`). At its starting height the table and the card stay visible above it (figure and ground), the plan is not left, and Back closes it. A pushed screen would hide the table it explains; tabs would add a row of chrome to every visit of `Plan`; rows expanding inline would push the shot card off the page. Inside the sheet each shot is a row that expands, so the disclosure stays at two levels: the sheet, then a row.

**Opening and closing.** Tapping the card (inline) or **Breakdown** on the fullscreen step bar opens it. It opens partly expanded (about 60 % of the height, `skipPartiallyExpanded = false`) and can be dragged to full height. It closes by dragging down, a tap outside, Back or **Done**, and it closes by itself when the card would be hidden (the table above). While it is open, a new plan (a ball moved behind it, Next pressed in fullscreen) updates its rows in place, and the expanded rows stay expanded when their ball is still in the plan. On a wide screen it is at most `640 dp` wide and centred.

| Part | Rule |
|---|---|
| Header | The shared sheet header: title *"Plan breakdown"* (`titleMedium`) and **Done**; under it a subtitle (`bodySmall`, `TextSecondary`): *"Shots 3–5 · from the shot on the table"*, or *"Shots 3–9 · to the end of the rack"*. Then the header divider. |
| First line | *"Each row is one shot. The rings average these rows; a run-out needs every shot in a row, so its chance is lower. It assumes you play every ball."* (`bodySmall`, `TextSecondary`). |
| Level block | Simple: the card's level label, value and (when unlocked) the *"With your stats"* line, then *"The lowest level that clears these exact shots more often than not. A guide, not a rating."* (`bodySmall`). Pro: the same, then one wrapping line with the three level chances, *"New to Pool 18 % · Casual / League 52 % · Advanced / Competitive 81 %"*, followed when unlocked by *" · You 54 %"*; the likely level is SemiBold, and the player's chosen level is followed by *"(your level)"*, a word rather than a colour. While the stats are locked, the card's unlock line follows the block. |
| Shot list | One row per shot counted, in playing order, on a `LazyColumn`, separated by `16 dp`-inset dividers (an unboxed list, §8). |
| Footer | When the shots stop short of the end of the rack: *"Later shots are planned as you go."* (`bodySmall`, `TextSecondary`). |

**A shot row.**

| Part | Rule |
|---|---|
| Row | At least `64 dp` high (`80 dp` with the you line), `16 dp` side padding. The whole row expands and collapses (`Role.Button`, state description *Expanded* / *Collapsed*). All rows start collapsed. |
| Leading | The ball badge (`BallNumberBadge`, `24 dp`). |
| Line 1 | *"Shot 3 · #3 → Foot Right"* (`titleSmall`, one line, ellipsis). The shot on the table adds *" · on the table"* and has a `3 dp` `PrimaryCyan` bar on its leading edge; a shot the player changed adds *" · edited"*. |
| Line 2 | The level series in the step bar's format: *"Make 87 % Easy · Position 75 % Easy"* (`labelMedium`, each figure and its word in the tier colour, the separator in `TextSecondary`). The last ball reads *"Make 87 % Easy · Last ball"*. A shot that doesn't work as set reads *"Doesn't work as set"* in `WarningAmber`. |
| Line 3 (stats unlocked) | The you series after a `12 × 2 dp` dashed `YouSeries` swatch (`labelMedium`, `TextPrimary`). Pro: *"You: make 80 % · position 70 %"*. Simple, in words against the level figures (the larger gap of the two decides): within 3 points *"With your stats: about the same"*, 3 to 10 points lower *"With your stats: a bit harder"*, more than 10 lower *"With your stats: harder"*, 3 or more higher *"With your stats: easier"*. |
| Trailing | A `24 dp` chevron, down when collapsed, up when expanded. |
| Expanded | Two blocks, **Shot** and **Position** (`titleSmall`), with a `16 dp`-inset divider between them. Each line is a name (`bodySmall`, `TextSecondary`) and a value (`bodySmall`, `TextPrimary`, end-aligned, wrapping), `8 dp` apart. Simple shows at most four lines a block, in words; Pro shows up to six, with numbers, and where a line depends on the player it gives the level's figure, then *"yours"* when unlocked. On a shot that doesn't work as set the blocks are replaced by the body text of its card (Fouls on the Plan, above); on the last ball the Position block is the single line *"Last ball: no position to play."* |

**The Shot block** (what makes the pot easy or hard).

| Line | Engine figure | Simple | Pro |
|---|---|---|---|
| Cut | `compensatedAim.geometricAim.cutAngleRadians` | *"Almost straight"* under 10°, *"Gentle cut"* 10° to 30°, *"Medium cut"* 30° to 50°, *"Thin cut"* over 50° | *"23°"* |
| Distance | `cueToGhostDistanceMeters` and the object ball's distance to the pocket's aim point | by the two added together, in lengths of the table in use: *"Short"* under half a length, *"Medium"* up to one length, *"Long"* beyond | *"Cue ball to ball 1.12 m · ball to pocket 0.64 m"* |
| Room for error | `aimMarginLowRad`, `aimMarginHighRad` against the level's spread at this speed, `cueLineSpreadAt(cueSpeedMps)` | by the smaller margin over the spread: *"Plenty of room"* at 2 or more, *"Some room"* from 1 to 2, *"Very little room"* under 1 | *"Aim window −0.4° to +0.7° · level spread 0.3°, yours 0.4°"* |
| In the way | `windowShadowShare`, `shadowingBallNumbers` | *"Partly blocked by #5"* (only when blocked) | *"#5 covers 30 % of the pocket"*, or *"Clear"* |
| Speed | `cueLineSpreadAt(cueSpeedMps) / aimErrorStdRad` | *"Firm speed makes aiming harder"* when the ratio is 1.25 or more | *"Speed 7.5 · aim spread ×1.4"* |
| Pocket | `pocketWindowRad` | not shown | *"Pocket window 2.1° at this speed"* |
| Spin | `compensatedAim` squirt, swerve and throw | not shown | *"Squirt +0.2° · swerve 0.0° · throw −0.3° (in the aim)"* |

Simple shows Cut, Distance and Room for error, then In the way when the pot is blocked, otherwise Speed when it applies.

**The Position block** (what makes the leave easy or hard).

| Line | Engine figure | Simple | Pro |
|---|---|---|---|
| Next shot | `nextBallNumber`, `nominalNextMake`, `expectedNextMake`; when the next row pots the same ball, that row's Make | *"Leaves #10 an easy pot"* (the tier word of the make from the planned spot: easy, medium, hard) | *"#10: 91 % from the planned spot · 84 % on average where it may stop"*. `nominalNextMake` is the search's quick one-stroke estimate; when the next row pots this ball, "from the planned spot" is that row's Make and the average is scaled by the same ratio, so the line never disagrees with the row below it |
| Landing | `landingSpreadRadiusMeters` | *"Stops close to the planned spot"* up to 15 cm, *"Stops near the planned spot"* up to 40 cm, *"Can stop well off the planned spot"* beyond | *"Within 36 cm of the planned spot (yours 44 cm)"* |
| Speed control | `positionSpeedWindow` (worked out when the row expands) | *"Holds position from speed 7 to 8"* | *"Holds position from speed 7 to 8 (plan 7.5)"* |
| Route | the cue ball's travel after contact and its cushions, from `nominalTrajectory` | *"Travels about 2 table lengths, off 2 cushions"* | *"3.4 m after contact · right long, foot"* |
| Scratch | `scratchProbability` | *"Watch the scratch"* from 10 % | *"Scratch 4 %"* |
| Moves other balls | `disturbedBalls` | *"Moves #5"* | *"Moves #5 about 12 cm"* |

Simple shows Next shot, Landing and Speed control, then Scratch when it applies, otherwise Route. Cushions are named as in Choosing Where the Cue Ball Stops (*head*, *foot*, *left long*, *right long*); speeds use the quarter-step labels.

**Worked out on request.** Only the speed control line is not ready with the plan. It is worked out when its row expands, reads *"Working it out…"* until then, and is dropped when the row collapses, the sheet closes or the plan changes. Everything else in the sheet arrives with the plan, the run-out estimate, the level chances or the you series.

##### Simple and Pro

| | Simple | Pro |
|---|---|---|
| Card | Level rings with whole percentages and tier words; *"about 60 %"*; the level in words. Unlocked: the dashed you arcs, the legend and *"With your stats: likely"*, with no you figures | The same with *"61 %"*. Unlocked: *"you 78 %"* under each ring, *" · you 54 %"* after the run-out chance and *"With your stats: likely (54 %)"* |
| Locked | The unlock line | the same |
| Breakdown header | The likely level, the you line when unlocked, one sentence | The same, plus the three level chances and *"You 54 %"* |
| Row lines 2 and 3 | Level Make and Position with tier words; you in words | Level and you, with figures |
| Expanded row | Up to four lines a block, in words (speeds as speed numbers) | Up to six lines a block, with numbers, the level's and yours |

##### What moves, collapses or goes

| On the `Plan` page (portrait) | Before | Now |
|---|---|---|
| Run-out line under the step bar | inline and fullscreen | moves into the card; the fullscreen bar keeps it (Fullscreen, below) |
| `Run-out chance 74 % ⓘ` in the Pro plan card's header | shown | goes: the card above the table has it |
| Pro section header *"Top Run-Out Plan"* with the subtitle *"Pro physics telemetry & multi-ball shape"* | shown | *"Shot 3"*, with the same `ⓘ` as Simple |
| `Fullscreen` chip in the action strip | shown | goes: the top app bar and the table's zoom pill already open fullscreen |
| Pocket strip under the step bar | both modes | Pro only; in Simple a pocket is chosen by tapping it on the table, and `Reset step` goes back to the planner's pocket |
| Hint line under the table (*"Drag balls • Tap white ball…"*) | always | until the player first drags a ball or taps the cue ball or a pocket, then never again (stored like the Played tip) |
| `Reset Defaults` chip beside the table | shown with an edit | goes: `Reset step` on the step bar does the same |
| Inline step bar on a compact screen (under `600 dp`) | one row; the title and the figures are cut off (*"Shot 1 · ba…"*, Position not visible) | two rows: `[<]`, *"Shot 3 · #3 → Foot Right"*, `[Step \| All]`, `[>]`, then *"Make 87 % Easy · Position 75 % Easy"* at full width; the small cue-ball hit guide leaves the inline bar, because the shot card has it |
| Shot card's `Make` / `Position` pair and the miss line | shown | unchanged (level series) |

**The three-number rule.** In Simple the card shows three numbers (the level's average Make, average Position and the run-out chance); the level line, the you arcs and the *"With your stats"* line carry no number. The inline step bar shows two (the shot on the table's Make and Position) and the shot card three (Make, Position and Speed). No card shows more than three.

**Above the fold.** On a `360 × 800 dp` phone `Plan` shows the top app bar, the action strip, the card, the table and the step bar without scrolling, and the step bar names the shot on the table with its Make and Position. The shot card may start below the fold. About 120 dp of the card's height is paid for by the run-out line, the hint line and, in Simple, the pocket strip, which leave the area around the table; the rest fits (status bar 24, app bar 64, strip 56, card 184, table card with the two-row step bar about 330, navigation bar 80: about 740 dp in Simple, under 800 dp in Pro with its pocket strip).

##### Fullscreen

The fullscreen table has no card. The floating step bar's information line carries the run-out chance and the miss line on one line, *"Run-out chance 78 % · If it misses: legal"*, followed directly by the miss line's `ⓘ` (an `18 dp` icon with a `48 dp` target that does not make the line taller), then the text button **Breakdown ›** (`48 dp` target) at the end of the line, which opens the sheet. The text wraps to a second line on a narrow screen; the button stays at the end. With the miss line hidden the line reads *"Run-out chance: about 50 %"* and **Breakdown ›**. The bar is no taller with the miss line than without it, so the table keeps its size. The run-out figure there is the level series; the you series is in the breakdown.

**Orientation.** Entering the fullscreen table turns a portrait screen to landscape, and leaving it returns the app to the orientation it had before, also when the phone's auto-rotate is off (some systems keep the last forced rotation, which would leave `Plan` on its side): the app asks for portrait, waits until the display is upright and then gives its earlier request back; with auto-rotate off it keeps the portrait request until auto-rotate is turned on.

##### Accessibility

- The card is one merged node with the role of a button. Locked: *"Plan at a glance. Make, 85 percent on average at Casual / League level, easy. Position, 70 percent on average, easy. Run-out chance about 60 percent. Likely to run out: Casual / League and up. Double-tap for the plan breakdown."* Unlocked, each figure reads both series, the level first: *"Make, 85 percent on average at Casual / League level, easy; with your stats, 78 percent."*, and the run-out part ends *"with your stats, likely, 54 percent"* (Simple: *"with your stats, likely"*). TalkBack reads the you figures in Simple too, because the arcs show them.
- The `ⓘ` (*"More information: Average or run-out?"*) and the unlock line (*"Unlock your stats, 12 of 20 shots. Double-tap to see how."*) are separate nodes. The rings and the legend are decorative inside the merged node, so each value is read once, in words.
- The card is not a live region: its figures change with every re-plan, so they are read when focused, not announced. The unlock snackbar is announced once.
- Each shot row is one merged node: *"Shot 3, ball 3 into Foot Right pocket, on the table. Make 87 percent, easy. Position 75 percent, easy. With your stats: make 80 percent, position 70 percent. Collapsed."* with the click label *"Show details"* (*"Hide details"* when expanded). Each expanded line reads as its name and value together.
- Contrast: the figures are `TextPrimary` (over 15:1 on `SurfaceLow`); the tier words are in their tier colours (each over 4.5:1 on `#111827`); the `LevelSeries` arc (about 8:1) and the `YouSeries` arc (about 15:1) are each well over 3:1 against the card. The two series are told apart by place, pattern, lightness and the legend's words, not by hue: they stay distinct in greyscale and with any colour-vision deficiency. Every tier has its word, the shot on the table has *"on the table"*, and the player's chosen level has *"(your level)"*.

##### Choosing another shot

The plan is a sandbox: the player can play a different makable ball from the one Runout recommends and see what that does to the run-out. There are two ways in, and both offer the same choices.

**Which shots can be chosen.** Only direct pots of a ball the rules allow next (`GameRulesState.legalTargetBalls`) that have a make chance above 0 from the table on screen:
- **8-ball and Blackball:** any ball of the player's group (any ball but the 8 on an open table; the 8 once the group is cleared).
- **9-ball and 10-ball:** the lowest ball only, so the choice is a pocket, never a ball.
- **Snooker:** the balls the rules have on (a red, or a colour after a red).

**1. Tap a pocket on the table.** What happens depends on the makable legal balls into that pocket:

| Makable legal balls into the tapped pocket | Tap |
|---|---|
| none | nothing (the pocket is not highlighted) |
| one, the ball on the step bar | switches the pocket, as today |
| one, another ball | chooses that ball into that pocket |
| two or more | opens the pocket chooser |

The **pocket chooser** is a card anchored to the pocket, built like the path inspector callout (never over its pocket, joined to it by a leader line), and closed by a choice, by tapping empty cloth (a tap on another pocket opens that pocket's chooser), by a drag or pinch on the table, or by Back. It has a title, *"Into Foot Right"* (`titleSmall`), and one `56 dp` row per ball, sorted by the planner's score: the ball badge, *"#3"*, then *"Make 82 % Easy · Position 70 % Easy"* (`labelMedium`, tier colours with their words). The planner's own choice is marked *"Plan's choice"*, and the current one has a selected radio button (`Role.RadioButton`). Position reads *"…"* until it is worked out. At most four rows; a pocket rarely has more makable balls, and the breakdown lists them all. On a short table (the inline table in portrait) the card takes the room beside the pocket and its rows scroll, as the path inspector card does. The fullscreen table offers the same chooser, and its pocket chips are Pro's too.

**Working the figures out.** The list of shots comes at once and lights up the pockets; the figures of the stroke the choice will play (its make and position, and the score of the plan pinned to it) are worked out in the background for the shots the open chooser or breakdown shows, by planning the plan on screen again with the shot pinned, the same path choosing it takes, so a row's *Make* and *Position* are the figures the step shows once the shot is chosen (a pocket switch for the step's own ball keeps the stroke the player has set, and so does its row): the best eight of a pocket's chooser and twelve for the breakdown, by the stroke-free make chance, and always the shot on the table and the planner's pick. The rows keep the order of the stroke-free make chance until they are all in, then sort by score, so a list does not reshuffle row by row; a shot whose stroke does not pot as planned is left out then. The figures, and the plan they were read from (which the run-out chance of a Pro row uses, so a shot is planned once), are kept for the table at the focus, and a shot's are worked out again only when the stroke the plan holds for it changes.

**2. From the breakdown.** The expanded row of the shot on the table (and only that row; later shots depend on it) ends with a third block, **Other shots** (`titleSmall`), listing up to six makable legal shots into any pocket, sorted by the planner's score, in the same row format with the pocket named (*"#5 → Side Left · Make 64 % Medium · Position 58 % Medium"*), *"Plan's choice"* marked. This is the way in for TalkBack, and for Simple players who do not tap pockets now that Simple has no pocket strip: every choice the table offers is also here. In 9-ball and 10-ball the block lists the pockets of the lowest ball.

**On choosing.** The shot is pinned with `StepOverride(targetBallNumber, pocketId)` through `RollingRunoutPlanner.setOverride`, which plans the rest of the window from it. The step reads **edited** and `Reset step` appears; the table draws the chosen shot; the shot card, the step bar, the `Plan at a glance` card and the run-out chance follow the choice, the card in its re-planning state (*"Updating…"*) until the new plan lands. The pocket chooser closes; the breakdown stays open and its rows update in place. A choice the plan cannot continue from shows the existing refusal under the step bar. Choosing the row marked *"Plan's choice"* is the same as `Reset step`.

**The way back.** `Reset step` on the step bar returns to the planner's ball, pocket and stroke, as for any edit. Moving a ball, a new table or Next ends the choice like any other edit.

**Copy.** The hint line under the table reads *"Drag balls • Tap white ball for spin & speed • Tap a pocket to choose the shot"* in 8-ball, Blackball and snooker, and keeps *"…Tap pocket to switch"* in 9-ball and 10-ball. Simple and Pro offer the same choices; Pro adds to each row of the chooser and of *Other shots* the run-out chance of the plan pinned to it once worked out (*"Run-out 48 %"*; *"Next 5 shots 48 %"* where the window stops short of the end of the rack), worked out in the background for the rows shown and kept per table; Simple does not.

**Accessibility.** The chooser's rows are radio buttons with their lines merged (*"Ball 3, make 82 percent, easy, position 70 percent, easy, plan's choice, selected"*). After a choice TalkBack announces once, politely, *"Playing ball 5 into Side Left. Edited."*

##### Moving a ball in a cluster

In a cluster the ball under the finger is often not the one the player meant, so a tap first picks the ball and a drag that follows soon moves it.

| Step | Rule |
|---|---|
| Tap a ball | A press that lifts before the touch slop, on a ball that may be moved, **selects** it: a `2 dp` `PrimaryCyan` ring, `3 dp` outside the ball, drawn above the plan's overlays. The tap's own action still happens (the cue ball's tap opens the spin panel). |
| The window | The selection lasts **1.5 s** from the tap's release; the ring fades out over its last `200 ms` (at once with animations off). A tap on another ball selects that ball and starts the window again; a tap on empty cloth, a pinch, a re-plan or a new table clears it. |
| Drag during the window | A one-finger drag that starts within the **selection radius** (the larger of `48 dp` and three ball radii from the selected ball's centre, in screen space) moves the **selected** ball, even when the finger lands on a neighbour. The ball moves by the finger's displacement from the press, so it never jumps to the finger; the usual ball-drag magnifier shows and the plan waits for the release, as for any ball drag. The selection ends when the drag starts. |
| Drag outside the radius, or after the window | As today: the ball under the finger, then the stop handle, waypoints, pockets, and a pan when zoomed. The selection ends. |
| Stop handle | During the window the selected ball comes first inside its radius; the handle keeps its priority everywhere else. |
| Zoomed in | Inside the selection radius a one-finger drag moves the selected ball; outside it pans, as today. |
| Ball in hand and moving balls after a shot | The same rule, for the balls that may be moved (only the cue ball while placing it). |

**TalkBack.** With a screen reader on, the window is `10 s`, the selection is announced (*"Ball 5 selected. Double-tap and hold, then drag to move it."*), and the drag arrives through the screen reader's pass-through gesture, so the same rule applies.

**The photo review.** The table view of the photo review (§6), where detected balls are moved, uses the same tap-then-drag rule and values.

**Drag accuracy (a fix, not a new rule).** On the fullscreen table a drag moves the ball about `24 dp` less than the finger; portrait is exact. The cause: the fullscreen table fills what the bar under it leaves, and that bar is shorter once a ball is held (the plan steps aside), so the table is fitted again a moment after the drag has begun, while the gesture went on mapping the finger with the canvas as it was at the press. The gesture work above maps every move with the canvas as it is at that moment (its fitted size and offset), and keeps the ball where it was from the finger at the press, so the ball follows the finger exactly: a `200 dp` drag moves the ball `200 dp` (within `1 dp`) in portrait and fullscreen, at `1.0×` and `2.0×` zoom.

##### Engine figures

The card and the breakdown need these. Figures marked new are for the engine (or, where noted, the app's profile code) to build; the others exist today.

| Figure | Where | Definition | Status |
|---|---|---|---|
| `positionChance: Double?` | `PlannedShotStep` | Weighted share (`ExecutionErrorModel.SIGMA_WEIGHTS`) of the landing cloud where the cue ball does not scratch and the best next pot (over the legal next balls and pockets, as `positionHoldProbability` uses) has at least 80 % of its make chance from the nominal landing. `null` on the last ball of the rack and on a shot that does not pot. Worked out in the same pass as `positionHoldProbability`. | new |
| `nextBallNumber: Int?`, `nominalNextMake: Double?`, `expectedNextMake: Double?` | `PlannedShotStep` | The best next pot from the nominal landing, its make chance there, and its make chance averaged over the non-scratching landing cloud (the numerator of `positionHoldProbability`). | new (already computed, not kept) |
| `aimMarginLowRad`, `aimMarginHighRad: Double` | `PlannedShotStep` | The signed cue-line angles, either side of the aim line, at which the ball stops dropping at the planned speed: the edges of the pocketing interval of `directionalCueLineIntervals` that contains the aim line. | new (already computed, not kept) |
| `pocketWindowRad: Double` | `PlannedShotStep` | The angular width of the pocket's entry window seen from the object ball at its arrival speed (`PocketEntry.window`). | new (already computed, not kept) |
| `windowShadowShare: Double`, `shadowingBallNumbers: List<Int>` | `PlannedShotStep` | The share of that window covered by other balls' shadows, and the balls casting them. | new |
| `PlanEvaluator.evaluate(steps, startLayout, rules, profile, shouldStop): PlanSeries?` | planner (new, stoppable) | The plan's steps played again with another profile, keeping the strokes: each step's make chance, `positionChance` and landing spread for that profile, and the position-aware run-out chance. `null` when interrupted, never partial. The level series, every level chance and the you series all come from it; when the planning profile already is the series' profile, the plan's own figures are used and nothing is evaluated again. | new |
| `estimateByLevel(steps, startLayout, rules, shouldStop)` | `RunoutOdds` | `Map<ExperienceLevel, Double>`: `PlanEvaluator` run with each level's starting profile, `PlayerProfile.fromQuestionnaire(level, ShaftType.STANDARD, 3, 3)`; the player's own level uses the level series' profile, so the two agree. Runs after the run-out estimate, stoppable. | new |
| Level profile | app (profile) | The player's setup profile (`PlayerProfile.fromQuestionnaire` from the setup answers), with no recorded stats in it. | exists |
| Fitted profile | app (profile) | The setup profile with the player's fitted aim error and speed-accuracy slope (the existing `AimErrorFit` used by `Use my stats in plans`) and their fitted cue-ball control: a speed-error fraction measured from shots whose table was updated (where the cue ball really stopped against the plan, the data behind `SpeedEstimate`), replacing the level's `ExecutionErrorModel.speedErrorFraction(profile)` once enough updated shots exist; until then the level's value is used. | aim part exists; control part new |
| `StatsUnlock` | app (profile, pure, unit-tested) | From the shot history: the recorded shots the aim fit uses, `unlockShots` = 20, `unlocked`, and the state of the you series (early estimate from 20, provisional from 50 with 15 half-ball cuts or thinner, settled from 100 with 30), the same counts as the Runout Rating. | new |
| `PlanGlance` | planner (pure, JVM-tested) | For the level series and, when unlocked, the you series: `averageMake`, `averagePosition` (`null` when no counted shot has one) and the run-out chance; the shots counted, the level chances and `likelyLevel` (the lowest level at 0.50 or more, `null` when none). | new |
| `candidateShots(state, pocketId?, shouldStop)` | `RollingRunoutPlanner` (new, stoppable) | For the focused step: the direct pots of the legal balls (`GameRulesState.legalTargetBalls`) with a make chance above 0, into one pocket or any, sorted by the planner's score and with the planner's own choice marked. Each comes with its make chance at once; its `positionChance` (and, for Pro, the run-out chance of the plan pinned to it) is worked out after, one by one. | new |
| Ball selection | app (`PoolTableCanvas`) | The selected ball and the time of the tap, the 1.5 s window (10 s with a screen reader) and the selection radius; no engine change. | new |
| `makeProbability`, `scratchProbability`, `landingSpreadRadiusMeters`, `nominalTrajectory`, `cutAngleRadians`, `cueToGhostDistanceMeters`, squirt, swerve and throw, `disturbedBalls`, `recommendedSpeedUnits`, `cueSpeedMps` | `PlannedShotStep` | As today. | exists |
| `positionSuccessProbability` | `PlannedShotStep` | Kept for the planner's ranking; no longer shown. | exists |
| `cueLineSpreadAt(speedMps)`, `aimErrorStdRad` | `PlayerProfile` | As today. | exists |

`positionChance`, the next-shot figures, the aim margins and the window figures come with the plan at no measurable extra cost. The level chances and the you series cost about one run-out estimate each (four in all when unlocked, plus re-evaluating each step's make and position for the profile) and must not delay the plan, Next or `Played ›`; the level arcs never wait for them.

### C. `Learn` & `Rules`
- **`Learn`:** Top secondary `TabRow` with **`Walkthroughs`**, **`Tutorials`**, **`Drills`**. Tapping any card pushes a **Dedicated Full-Screen Player** (hidden bottom nav) featuring clean `Phase 1 (Text + Diagrams)` / `Phase 2 (3D Orbit + Frame Scrubber)` toggle and **`Try on Table Planner`** button. Phase 2 replays the shot as the simulation computes it, in real time: `Play` / `Pause` with `1×`, `2×` and `4×` chips (default `1×`), a `Next event >` button that jumps to the next contact, cushion, pocket drop, slide end or stop, the linear 0–100 % scrubber (its bubble shows the time into the replay, `1.24 s`, while dragged), and a one-line simulation outcome under the controls. The player's speed read-out uses the shared `−` / `+` stepper and the speed slider with its magnifier (§8, Steppers and Sliders). All controls are at least 48 dp tall and scroll horizontally rather than clip. Each drill card offers **`Load Drill on Table`** and **`Set up with camera`** (the Drill Guide, §9.D); a drill the training plan suggests is marked *"Suggested for you"* and scrolled into view.
- **`Rules`:** `OutlinedTextField` search bar + single horizontal Game filter chip strip (`All`, `8-Ball`, `Blackball`, `9-Ball`, `10-Ball`, `Snooker`). Each rule renders as a **collapsed accordion card** (Title + Game pill + 1-line summary + chevron) that expands in-place to show Full Rule, Concrete On-Table Example, and Official Citation (`WPA`/`WPBSA`).

---

### D. `Drill Guide` (pushed route, Bottom Nav hidden)

Draws a drill, or the table and shot on the Plan tab, over a photo or the live camera view of the player's own table, so real balls can be placed exactly. Opened from a drill card (`Set up with camera`), the Plan `⋮` menu (`Set up on my table`), the side menu (`Drill guide`) and `Practise this shot` on `My Stats & Training`. The app bar shows `Step N of 3 • …`; Back steps 3 → 2 → 1 and then returns to the tab the guide was opened from (the `← Back` button does the same).

```
Step 1: Choose a Photo        Step 2: Set the Corners       Step 3: Place the Balls
+--------------------------+  +-------------------------+  +-------------------------+
| <-  Drill guide          |  | <-  Step 2 of 3         |  | <-  Step 3 of 3         |
|  ( Take photo )     56dp |  | +---------------------+ |  | +---------------------+ |
|  ( Choose photo )   56dp |  | | photo + 4 handles,  | |  | | photo fills screen; | |
|  ( Live camera )    56dp |  | | loupe while dragging| |  | | rings, aim, diamonds| |
|  Stand at one end; get   |  | +---------------------+ |  | +---------------------+ |
|  all four corners in view|  | [Find table][Tap corners]|  | [Balls][Aim][Diamonds]  |
|  Photo used here only... |  | [Flip ends]             |  | [Ruler]  (48 dp chips)  |
|  Try a built-in sample v |  | [Back]   [Next: Guide]  |  | Aim: ball 1 into the    |
+--------------------------+  +-------------------------+  | Foot Right pocket.      |
                                                           | [Adjust corners]        |
                                                           +-------------------------+
```

- **Step 1, Choose a Photo:** **Take photo** and **Choose photo** (56 dp), **Live camera** (Android, §6), the tip *"Stand at one end; get all four corners in view."*, a privacy line (a photo is used on this screen only and dropped when the route is left; the live camera shows the guide over what it sees, and no picture is saved or sent) and the collapsed accordion *"No table nearby? Try a built-in sample photo"*. Buttons are disabled where the platform has no camera or gallery (iOS: samples only).
- **Step 2, Set the Corners:** the same table-box editor as the Photo Scan (four handles, a loupe while dragging, the *"What is the table box?"* guide). **Find table** goes back to the detected box; **Tap corners** shows a card with *"Corner n of 4"* and the prompt *"Tap the corner of the cushions at the near-left pocket"* (then near-right, far-right, far-left), each tap places one handle, **Undo** removes the last, **Cancel** restores the box, and after the fourth tap the handles can be dragged; **Flip ends** turns the table half a turn when the head end is the wrong way round. **Next: Guide** is disabled while the box is twisted or being tapped in.
- **Step 3, Place the Balls:** the photo fills the screen (fitted, pinch to zoom 1× to 6×, drag to pan) and the overlay uses the same transform. One chip row, `Balls`, `Aim`, `Diamonds`, `Ruler` (48 dp chips): **Simple** starts with `Balls` + `Aim`, **Pro** with all four; `Aim` and `Ruler` are off when the setup has no shot. Balls are numbered rings at ball-centre height; the aim line has a ghost ball and a green object-ball path; `Diamonds` adds the diamond lines, the head string and the foot spot; `Ruler` adds a tick every 10 cm (labels every 50 cm in Pro only). Every line has a dark outline. One line states the aim (*"Aim: ball 1 into the Foot Right pocket."*). **Pro:** tapping the photo shows that spot's position on the table. A tip warns that the far rail can be a few centimetres off on a low photo. **Adjust corners** returns to step 2.
- **Live camera:** steps 2 and 3 run over the camera view with `Find table`, `Lock` / `Unlock` and `Freeze` (§6); the chip row and aim line are the same as on a photo.

### E. `My Stats & Training` (pushed route)

Opened from the side menu (`Match & Practice Tools`) and from the Home `Your training plan` card. Shots are recorded with `Played ›` (§9.B). The page opens on the player's progress: their **practice stage**, which shows how much they practise and track with Runout, and a card that opens the **Runout Rating**, which measures how steady their potting is and has its own page (§9.H). The numbers, the last miss and the training plan follow, as before. Stages reward practice and tracking, never skill. The rating measures skill and is never earned by activity. Neither one feeds the other.

```
SIMPLE                                  PRO (same cards, these additions)
+-----------------------------------+   +-----------------------------------+
| <-  My Stats & Training           |   | Practice stage card, one more line|
|                                   |   |  "This week 1,020 XP · 4 days"    |
| +- Practice stage --------------+ |   |                                   |
| | (4)  Stage 4 of 12            | |   | Runout Rating card, one more line |
| |      Back Again               | |   |  "From 62 shots · 18 cuts of      |
| | [==============--------]      | |   |   half-ball or thinner"           |
| | 2,390 of 2,800 XP · 410 to    | |   |                                   |
| | Stage 5                       | |   | Below Your numbers, as before:    |
| | Today +180 XP                 | |   | Shot types                        |
| | [How to earn XP]            > | |   | Speed bands                       |
| +-------------------------------+ |   | Your aim error                    |
|              (12 dp)              |   | Speed on each table               |
| +- Runout Rating ---------------+ |   +-----------------------------------+
| | 561.4 ± 93  [Early estimate] >| |
| | Runout's own measure, from    | |
| | your recorded shots.          | |
| +-------------------------------+ |
|              (24 dp)              |
| [All tables] [Club table 3]       |
| Your numbers                      |
|  62 %      70 %      In words     |
|  Shots     Cue ball  Your speed   |
|  made      where planned          |
| Last miss    [Practise this shot] |
| Training plan (up to 3 drills)    |
| > More advice                     |
+-----------------------------------+
```

**Order and spacing.** The practice stage card and the Runout Rating card form the first section, `12 dp` apart (`SpaceCard`). Then, `24 dp` below (`SpaceSection`), the table chips (when tables are saved), `8 dp` above `Your numbers`, and the cards that were already there. The stage and the rating cover every table, so the chips sit below them and filter only what follows: `Your numbers`, `Last miss`, `Training plan` and Pro's cards.

**The practice stage card** (the same in Simple and Pro, apart from the Pro line):

| Part | Rule |
|---|---|
| Container | Material 3 `Card(onClick = …)`, `SurfaceLow`, `14 dp` corners, `1 dp` `SurfaceHigh` border, `16 dp` padding. A tap opens the `Practice stages` sheet at the stage list (Practice Stages, below). |
| Badge | `StageBadge`: a `40 dp` circle, `SurfaceMid` fill, `2 dp` ring, the stage number centred (`titleMedium`, SemiBold, `TextPrimary`, tabular figures). The ring is `PrimaryCyan`, `BadgeSilver` from Stage 10 and `BadgeGold` from Stage 12 (tokens below). |
| Title | `12 dp` right of the badge: *"Stage 4 of 12"* (`labelMedium`, `TextSecondary`) above the stage name *"Back Again"* (`titleMedium`, `TextPrimary`, one line with ellipsis, two lines at large text). |
| Progress | A Material 3 `LinearProgressIndicator`, `8 dp` high, full width, `12 dp` under the title, `PrimaryCyan` on `SurfaceHigh`. It shows the share of the way from this stage's XP to the next stage's. When the XP grows while the page is open, it fills over `300 ms`, or at once with the system's animations turned off. |
| XP line | `4 dp` under the bar: *"2,390 of 2,800 XP · 410 to Stage 5"* (`bodySmall`, `TextPrimary`, tabular figures, thousands separated by commas). |
| Today line | *"Today +180 XP"* (`bodySmall`, `TextSecondary`). With nothing earned today: *"Record a shot to earn XP today."* When every daily limit that the player can still reach today is full: *"Today's XP is full. Shots still count for your stats and rating."* |
| New line | For 7 days after a stage is reached, or until the sheet has been opened, whichever is first: *"New at Stage 4: your last-session recap"* (`bodySmall`, `TextPrimary`). It replaces the Today line while it shows. |
| Action row | The text button **How to earn XP** (`48 dp` target) at the start, which opens the sheet at *How you earn XP*; a `24 dp` chevron at the end, which belongs to the card's own click. |
| Top stage for now | On the last stage open in this version (Stage 12): the bar is full, the XP line reads *"Top stage for now · 2,140 XP toward stages to come"* and one more line (`bodySmall`, `TextSecondary`) says *"New stages come with updates. The XP you earn now counts toward them."* |
| Pro | One more line under the Today line: *"This week 1,020 XP · 4 active days"* (`bodySmall`, `TextSecondary`). |

**The Runout Rating card:**

| Part | Rule |
|---|---|
| Container | The same card tokens. One row: the text column, then a `24 dp` chevron. A tap opens the `Runout Rating` page (§9.H), in every state, locked included. |
| Locked | Title *"Runout Rating"* (`titleSmall`), then *"Unlocks with your stats at 20 shots: 12 of 20"* (`bodySmall`, `TextPrimary`) and a `4 dp` `LinearProgressIndicator` (`PrimaryCyan` on `SurfaceHigh`). |
| Unlocked | The figure row: the rating, *"561.4"* (`titleLarge`, SemiBold, `TextPrimary`, tabular figures), then *" ± 93"* (`titleSmall`, `TextPrimary`) unless the rating is settled, then the state pill (*Early estimate*, *Provisional* or *Settled*: `labelMedium`, `TextPrimary` on `SurfaceHigh`, `24 dp` high, `8 dp` side padding). A stale rating adds *"from July"* (`labelMedium`, `TextSecondary`) after the pill. Nothing else sits in the row, so it keeps to the two-badge cap. |
| Own-measure line | Always, under the figure row: *"Runout's own measure, from your recorded shots."* (`bodySmall`, `TextSecondary`). |
| Pro | One more line: *"From 62 shots · 18 cuts of half-ball or thinner"* (`bodySmall`, `TextSecondary`). |

#### Unlocking Your Stats and the Rating

One rule unlocks the player's own figures everywhere: the rating, the second colour on the `Plan at a glance` card, and `Defaults` → *Use my stats in plans*. It counts the **shots the aim fit used** (`AimErrorFit.recordCount`), not every stored record, so the progress figure and the fit always agree. Made and missed shots count alike. The figure becomes more certain as shots come in, and the screens say how certain it is in one of three states.

| State | Rule | Range on the rating scale | What the screens show |
|---|---|---|---|
| Locked | Fewer than 20 shots the fit used | none | Progress: *"Unlock your stats: 12 of 20 shots"* on the plan card and in `Defaults`; *"Unlocks with your stats at 20 shots: 12 of 20"* on the rating card |
| **Early estimate** | 20 or more shots the fit used | wide: about ±95 at 20 shots, from the fit's own 90 % range | The rating with its ±; the second ring colour; *Use my stats in plans* can be turned on |
| **Provisional** | 50 or more, including 15 cuts of half-ball or thinner (22.5° or more, `ShotClassifier` bands `HALF`, `QUARTER`, `THIN`); the 90 % range's high end at most 1.6 times its low end; neither end at the edge of what the fit can measure | about ±62 | The same. From here the range is narrower than the gap between two neighbouring skill levels. |
| **Settled** | 100 or more, including 30 such cuts; the range ratio at most 1.4; the cuts check passes (§9.H) | about ±45 | The rating without ± on the cards and the page's hero; the range stays in *How sure is this?* |

- The range is worked out with newer shots counting more (§9.H, The scale). The counts are what the screens ask for; the range test is the real gate. When the counts are met but the range is still too wide, the state stays where it is and *How sure is this?* says *"A few more shots: your shots so far vary more than usual."*
- **Plan at a glance reads this rule.** Its unlock threshold is 20 shots the fit used, and recording shots is the only way to unlock. Racks played with `Played ›` count as their shots (about two full racks make 20). Drill sets saved in the practice log do not unlock stats, because they carry no ball positions; a drill loaded on the table and played with `Played ›` counts shot by shot. The *you* position figure uses the fitted profile's landing cloud from the start. Runout's own measure of cue-ball control joins it later, at 40 made shots where the cue ball was placed where it stopped or taken from a photo (80 to settle). That needs no unlock of its own.
- **`Defaults` → *Use my stats in plans*** is disabled while locked. In the Early state its line reads *"Using your aim from 23 shots · early estimate"*; from Provisional on, *"Using your aim from N shots"*.
- When the stats unlock, the plan card's snackbar (*"Your stats are unlocked: plans now show your figures too."*) is the only announcement; the rating card simply shows the rating the next time My Stats opens.

**The rest of the page:**

- **Table chips** (`All tables` and one per saved table) appear only when tables are saved. *"Based on N shots"* shows under 20 shots. The `Cue ball where planned` tile reads `–` with a hint until a shot has been updated with the table after it.
- **Last miss** names the shot type and opens the Drill Guide on that shot's layout and aim (**Practise this shot**). **Training plan** lists up to three drills with a reason line each; **Start** opens `Learn` → `Drills` with that drill marked *"Suggested for you"*. With fewer than 8 recorded shots the card says how many more are needed; with enough shots and no weakness it says nothing stands out yet. In Simple the further tips sit in the collapsed `More advice` accordion; in Pro they are the card `What your shots say`.
- **Fouls:** once at least one recorded shot has a foul, one line under `Your numbers` in both modes: *"Fouls: 4 of 40 shots, most often no cushion"*. The foul is named only when one kind is more common than every other; with a tie the line reads *"Fouls: 4 of 40 shots"*. It is a line, not a tile, so Simple keeps three tiles. A made shot with a scratch still counts in `Shots made`, because the ball dropped.
- **Empty state:** the practice stage card shows Stage 1 (*"Record a shot to earn XP today."*) and the rating card is locked. In place of `Your numbers`: *"Record shots with Played on the Plan screen to see your stats."* with a line on how to turn Played on.
- **Plans line:** one short line says whether plans use the player's own aim and speed (*"Your plans use your own aim and speed from these shots."*) or the setup answers (pointing to `Defaults` → *Use my stats in plans*).

#### Practice Stages

Stages show how actively the player uses Runout and tracks their game: shots recorded with `Played ›`, tables updated after a shot, racks played through, drills logged, tables saved and described, and, once they are tracked, photo scans, scorekeeper racks, lessons and calibrations. Every action earns **XP**, and XP moves the player up through the stages, each harder to reach than the one before. Stages never measure skill and never gate anything the player needs: planning, rules, stats, the rating and every safety or foul line work the same at Stage 1 as at Stage 12. A stage shows something new about the player's own practice, or a look for the table.

**The name.** *"Practice stage"* in headings and *"Stage N"* in short, always with its number. The stages are never called *levels* (the skill levels `New to Pool`, `Casual / League` and `Advanced / Competitive` are *levels*, and the plan card says *"your level"*), *ranks*, *tiers* (the `Easy` / `Medium` / `Hard` tiers), *grades* or *belts*, and no stage name uses *Pro*, *Advanced*, *Casual*, *New*, *Beginner*, *Competitive*, *League*, *Expert*, *Master*, *Champion*, *Shark* or *Hustler*. The stage names are about habit and time at the table, not ability. Stages are *reached*, and what they bring is *new at Stage N*; the word *unlock* is kept for the player's stats and the rating.

**How XP is earned.** Each source has a daily limit, and the XP from all limited sources together is capped at **1,000 a day**, so steady practice counts for more than one long session. Days are the phone's local calendar days.

| Source | Counts when | XP | Daily limit | Read from |
|---|---|---|---|---|
| Record a shot | `Played ›` → Made or Missed → **Done** or **Use this table** | 10 | 50 shots | stored shots (all of them, not only the 300 that the numbers use) |
| Update the table by hand | on a recorded shot, the cue ball was moved more than 5 mm from where the update started it | +5 | with the shot | the shot's *cue ball placed* value (Before it ships, below) |
| Update the table from a photo | on a recorded shot, the table after was taken from a photo | +10 (in place of +5) | with the shot | the shot's update source |
| Say how it missed | on a missed shot, a *How?* chip was chosen | +2 | with the shot | the shot's miss reason |
| Play a rack through | from a start on a table to `Rack complete`, or to a recorded foul, every shot recorded with `Played ›` and the table updated; at least 5 shots | 50 | 4 racks | the shot's rack (Before it ships) |
| Log a drill set | a set saved in the practice log (`Learn` → `Drills`); the built-in sample entries never count | 30 | 2 per drill, 6 in all | the practice log |
| Active day | the first counted shot, rack, drill set or scorekeeper rack of a day | 25 | once | worked out from the above |
| Save a table | a new saved table is named | 25 | 2; once per table | saved tables |
| Describe a table | *How does this table play?* is saved (§9.B) | 15 | once per table a day, 3 in all | table notes |
| Scan a table photo | a photo scan is confirmed as a new table (shared photos included) | 15 | 4 | activity log (Before it ships) |
| Keep score | a rack or frame is added on the scorekeeper; a `−1` correction takes it back | 10 | 10 | activity log |
| Finish a lesson | a walkthrough or tutorial is played to its last step | 20 | once per lesson ever; 5 a day | activity log |
| Calibrate a table | the calibration drills are saved for a table | 40 | once per table in 30 days | activity log |

**One-time milestones** are not limited and do not count toward the 1,000 a day. They reward how much the player has recorded, never how well they played: each is reached on counts alone, whatever the rating's range or the cuts check says.

| Milestone | XP |
|---|---|
| First recorded shot | 50 |
| Stats unlocked: 20 shots the fit used | 100 |
| 50 shots the fit used, including 15 cuts of half-ball or thinner | 150 |
| 100 shots the fit used, including 30 such cuts | 200 |
| 40 made shots with the cue ball placed or from a photo | 150 |

**Rules that keep it honest.**
- A miss earns exactly what a make earns. Saying how it missed earns a little more, so recording misses honestly is never the worse choice.
- Nothing about skill earns XP: not the make rate, the rating or its changes, drill scores, or a rack run out. XP never enters the rating, and the rating never enters XP.
- Daily limits change only XP. A shot over the limit still counts for the stats, the unlock and the rating.
- XP is kept as a running total on the phone: each source adds its XP once, under that day's limits, and the total only grows. When stages first arrive, history recorded before them is counted once from the day it was recorded, under that day's limits, to start the total. Practice-log entries saved before their dates were stored are dated from the time in their id (`log-<time>-n`).
- `Delete my shot history` (§9.F) deletes the shots, table notes, activity log and rating history, but not the XP total: the practice stage stays where it is. The confirmation dialog adds *"Your practice stage stays; your stats and rating start again."* Saved tables and the practice log stay.
- Setting the phone's clock back to earn more only misleads the phone's owner; Runout does not check for it.
- Not counted: opening a screen, setting up the Drill Guide (the shots played afterwards count), the break-speed meter and the snooker coach, which record nothing to track.

**The stages.** The XP needed to reach Stage *n* is `150 · (n − 1)² + 100 · (n − 1)`, so each stage takes 300 XP more than the one before. This version opens **Stages 1 to 12**. Stages 13 to 20 keep their names and thresholds and open in later updates, together with new things to show at them (new drills, lessons or table looks). XP earned past Stage 12 is kept, so an update that opens more stages places the player at once. The times are a guide, without the milestones, which make the first stages quicker: *casual* is two sessions a week of 20 shots with the table updated and two racks (about 850 XP a week); *regular* is four sessions a week of 30 shots and three racks (about 2,500 XP a week).

| Stage | Name | XP to reach | Takes 300 more each time | Casual | Regular | New at this stage |
|---|---|---|---|---|---|---|
| 1 | Chalked Up | 0 | | start | start | The stage card and the XP guide |
| 2 | Warm-Up | 250 | 250 | first session | first session | Practice calendar: active days over the last 12 weeks |
| 3 | Open Table | 800 | 550 | 1 week | first week | Table look: blue cloth |
| 4 | Back Again | 1,650 | 850 | 2 weeks | 1 week | Last-session recap |
| 5 | Regular | 2,800 | 1,150 | 3 weeks | 1 week | Table look: grey cloth |
| 6 | Note Keeper | 4,250 | 1,450 | 5 weeks | 2 weeks | Best set per drill in the practice log |
| 7 | Table Time | 6,000 | 1,750 | 7 weeks | 2 weeks | Table look: camel cloth |
| 8 | Habit Formed | 8,050 | 2,050 | 9 weeks | 3 weeks | Month in review |
| 9 | Own Cue | 10,400 | 2,350 | 12 weeks | 4 weeks | Table look: charcoal cloth |
| 10 | House Regular | 13,050 | 2,650 | 15 weeks | 5 weeks | Silver badge ring |
| 11 | Cue Case | 16,000 | 2,950 | 19 weeks | 6 weeks | Year in practice: active days over the last 52 weeks |
| 12 | Late Session | 19,250 | 3,250 | 23 weeks | 8 weeks | Gold badge ring |
| 13 | Worn Tip | 22,800 | 3,550 | 27 weeks | 9 weeks | (with the update that opens it) |
| 14 | Long Haul | 26,650 | 3,850 | 31 weeks | 11 weeks | |
| 15 | Closing Time | 30,800 | 4,150 | 36 weeks | 12 weeks | |
| 16 | Fixture | 35,250 | 4,450 | 41 weeks | 14 weeks | |
| 17 | Key Holder | 40,000 | 4,750 | 47 weeks | 16 weeks | |
| 18 | Devoted | 45,050 | 5,050 | 53 weeks | 18 weeks | |
| 19 | Marathon | 50,400 | 5,350 | 59 weeks | 20 weeks | |
| 20 | Part of the Furniture | 56,050 | 5,650 | 66 weeks | 22 weeks | |

What each stage brings:
- **Practice calendar** and **Year in practice:** a grid in the sheet, one square per day (`12 dp`, `2 dp` apart, weeks as columns, Monday at the top), `PrimaryCyan` on an active day and `SurfaceHigh` otherwise, with *"Active on 18 of the last 84 days"* above it. The 52-week grid scrolls sideways inside its own row, newest week at the end and in view.
- **Last-session recap:** one line in the sheet, *"Last session: 32 shots · 3 racks · 1 drill set · 14 Nov"*. A session ends after 2 hours without a counted shot, the same boundary as the rating's change line (§9.H).
- **Best set per drill:** in the practice log, each drill's best saved set (*"Best: 9 of 10, 12 Nov"*). It shows scores the player logged, and earns nothing.
- **Month in review:** a block in the sheet, *"This month: 14 active days · 412 shots · 9 racks · 6 drill sets"* and under it *"Last month: 10 days · 300 shots · 5 racks · 4 drill sets"*. It compares the player only with themselves.
- **Table looks:** the cloth colour of the drawn table on `Plan`, the fullscreen table and the cue-ball panels; diagrams in Learn and the photo screens keep their colours. It changes nothing else: not the surface settings, not the physics. The player picks one in the sheet's *Table look* rows. A colour ships only if every ball, the black 8 on charcoal and the blue 2 on blue included, stays easy to tell apart by its colour, number and outline at `1.0x` zoom; a colour that fails is left out, not tuned for each ball.
- **Badge rings:** the stage badge's ring turns `BadgeSilver` at Stage 10 and `BadgeGold` at Stage 12. They are decoration only, never a status.

**The `Practice stages` sheet.** A `ModalBottomSheet` opened from the practice stage card. It opens partly expanded (about 60 % of the height) and can be dragged to full height; on a wide screen it is at most `640 dp` wide and centred. It closes by dragging down, a tap outside, Back or **Done**. The content is one `LazyColumn`:
1. The shared sheet header (*"Practice stages"*, **Done**) and the header divider.
2. *"Stages show how much you practise and track with Runout. They don't measure skill: your Runout Rating does that."* (`bodyMedium`).
3. **How you earn XP** (`titleSmall`): one `56 dp` two-line row per source that can be earned in this version. Line 1: the source and its XP (*"Record a shot · 10 XP"*). Line 2 (`bodySmall`, `TextSecondary`): the detail (*"Made or missed, the same"*) and today's count against its limit (*"Today 22 of 50"*). A full source shows a check icon and *"Full for today"*. Under the rows: *"Each kind of XP has a daily limit, so steady practice counts most. Limits never change your stats or rating."* (`bodySmall`, `TextSecondary`), then the milestones, each with a check icon once reached.
4. Stage 2 and on: the **Practice calendar** (Year in practice from Stage 11). Stage 4 and on: the **Last-session recap**. Stage 8 and on: the **Month in review**.
5. **Stages** (`titleSmall`): one `56 dp` row per open stage, `16 dp`-inset dividers between them. A `32 dp` badge, line 1 *"Stage 5 · Regular"*, line 2 *"2,800 XP · New: grey cloth"*. A reached stage ends with a check icon and *"Reached 12 Nov"*. The current stage sits on `SurfaceMid` and ends with *"You are here"*. A stage not yet reached keeps `TextSecondary` for line 2 and shows nothing at the end. After the last open stage: *"More stages come with updates. XP past Stage 12 is kept."* (`bodySmall`, `TextSecondary`).
6. **Table look** (Stage 3 and on): `48 dp` radio rows, *Green* (the standard cloth, always there) and each cloth reached, with a `24 dp` swatch at the start of each row. Cloths not yet reached are listed below them as disabled rows reading *"Camel · Stage 7"*.

The card's **How to earn XP** opens the sheet scrolled to item 3; a tap on the card opens it scrolled to the current stage.

**What this version builds.** The *Table look* rows (item 6) and *Best set per drill* are not built yet, so the sheet leaves the rows out, and the stage list, the stage's *New at Stage N* line and the sheet name only the stage news that exists (the calendar, recap, month in review, year in practice and the two badge rings). The cloth stages (3, 5, 7 and 9) and Stage 6 show their XP alone until those parts ship. Under the one-time rewards a small label, *One-time rewards*, stands in for a title. *Today's XP is full* shows when the 1,000 cap is reached, or when shots are at their limit and every other source that earned today is full too. The *Last session* line counts the finished racks inside the session and the drill sets saved that day; the *Month in review* lines count shots, finished racks and drill sets in each calendar month, and the days from the XP log. The stage the app has recorded, when, and whether the sheet was opened since are kept beside the other preferences (not in the XP log), so a stage is said once and the *New at Stage N* line ends after 7 days or once the sheet is opened.

**Reaching a stage.** The stage is worked out again whenever something that earns XP is saved. When it goes up, a snackbar says *"Stage 5 reached: Regular"* with the action **See** (opens My Stats), once per stage, on whatever screen the player is on. When the same action records a shot, the two messages are joined: *"Shot recorded · Stage 5 reached"*. When the stats unlock on the same shot, the unlock snackbar is shown too, in the order the two results arrive (the unlock is worked out a moment after the shot is saved). No dialog, sound or full-screen celebration: play is never interrupted. No XP figure appears on `Plan` after a shot; the Today line on the card carries it.

**Simple and Pro.** Stages, XP, limits and the sheet are the same in both modes. Pro adds the *This week* line on the card and, at the end of the sheet's *How you earn XP*, an *All time* line per source (*"All time: 412 shots · 4,120 XP"*).

**Tokens.** `BadgeSilver` `#CBD5E1` and `BadgeGold` `#FCD34D`, used only for the badge ring (each over 3:1 against `SurfaceMid`). They never mark a state, and gold is never used where `WarningAmber` means *medium* or *paused*. Cloth colours: Green is the table's standard cloth; Blue `#1D4E89`, Grey `#4B5563`, Camel `#A0784A`, Charcoal `#2B3036`, each with its cushion shade worked out as the standard cloth's is, and each subject to the ball check above.

**Accessibility.**
- The practice stage card is one merged node with the role of a button: *"Practice stage 4 of 12, Back Again. 2,390 of 2,800 XP, 410 to stage 5. Today 180 XP. Double-tap for all stages."* The badge and the bar are decorative inside it. **How to earn XP** is a separate node.
- The rating card is one merged node with the role of a button: *"Runout Rating, 561.4, plus or minus 93, early estimate. Runout's own measure, from your recorded shots. Double-tap for details."* Locked: *"Runout Rating, unlocks with your stats at 20 shots, 12 of 20. Double-tap for details."*
- In the sheet, each source row is one node (*"Record a shot, 10 XP, made or missed the same. Today 22 of 50."*); each stage row is one node ending *"reached 12 November"*, *"you are here"* or *"not reached"*; the calendar is one node reading its sentence (*"Active on 18 of the last 84 days"*); the *Table look* rows are radio buttons.
- The stage snackbar is announced once. The bar filling is not announced.

**Narrow screens and large text.** Nothing is cut off or scrolls sideways at `320 dp` or at a font scale of 2, except the 52-week grid inside its own row. On the stage card, when **How to earn XP** and the chevron do not fit on one line, the button takes the full width and the chevron moves to the title row's end. The stage name wraps to two lines. On the rating card, the state pill wraps under the figure when the row is too narrow; the figure itself never wraps.

**What each part needs.** Everything is worked out on the phone; nothing is sent anywhere.

| Part | Data | There today? |
|---|---|---|
| XP from shots, updates, miss reasons | Every stored shot, grouped by local day: its time, outcome, update source and miss reason | Yes, except *cue ball placed* |
| XP from racks | A rack id on each shot and how the rack ended (`Rack complete`, a foul, or left) | No |
| XP from drill sets | The practice log with a real date | Partly: the date is not stored yet |
| XP from tables and notes | Saved tables (time created) and table notes (time saved) | Yes |
| XP from photo scans, scorekeeper, lessons, calibrations | An on-device activity log: the kind of action and its time, nothing else | No |
| Stage and XP total | A running total and its per-day log of what was counted (date, source, XP), stored on the phone | Kept by `Delete my shot history`; cleared only with the app's data |
| Table look | One setting, the chosen cloth colour | No |
| Unlock state and the rating | §9.H, What it needs | Partly |

**Before it ships.** These fixes come first, because stages and the rating would otherwise reward, or be fooled by, the data's known gaps:
- **Done without moving the cue ball.** An update records the cue ball's rest whether or not the player moved it, so pressing Done at once reads as *"stopped exactly where planned"*. Each new shot stores whether the cue ball was placed (moved more than 5 mm from where the update started it, or taken from a photo). Older shots read as *unknown*: they earn the shot's XP and the photo bonus where it applies, but not the by-hand bonus, and never count as placed.
- **The practice log's date and count.** A set saved today stores the word *"Today"* instead of a date, and the made counter starts at the drill's pass mark, so saving without touching it records a pass. The log stores the real date and the counter starts at 0. Until then, drill sets earn no XP and drill bests are not shown.
- **Counting the shots the fit used.** The stats gate counts every record with an outcome, so it can say *"Needs 20 shots (you have 23)"* when some shots no longer rebuild. The unlock and the milestones count the shots the fit used.
- **Rack id** on each new shot, set when a plan starts on a new table and kept across **Done**.
- **Activity log** for photo scans, scorekeeper racks, lessons and calibrations. Until it exists, those sources are not offered in the sheet and earn nothing.
- **Privacy policy.** The activity log, the rating history (§9.H), the XP total with its per-day log, and the cloth setting are listed in the [privacy policy](legal/privacy-policy.md) before they are stored. The activity log and rating history are deleted by `Delete my shot history`; the XP total is kept, and goes with the app's data.

### F. `Defaults` (pushed route)

Opened from the side menu (`Settings & Help`, above `Replay Welcome Tour`). A plain list of rows, one control per row, each with a title (`titleMedium`), one line of explanation (`bodySmall`) and the control; rows are separated by `24 dp`, with no dividers.

- **Plan length:** a segmented choice `1 · 2 · 3 · 5 · Full rack`, each segment at least 48 dp high, `Full rack` on a wider segment so it does not clip at 384 dp. It sets the starting plan length; unset, the skill level picks `2-Ball` for beginners and `3-Ball` otherwise. The `Shot Options` sheet still changes it for the current session only.
- **Next button:** two radio rows, `Preview the plan` and `Record what I played`.
- **Show run-out chance** and **Show safety success:** switch rows (title and switch on one 48 dp toggleable line, explanation below), both on by default.
- **Use my stats in plans:** a switch row, off by default and disabled until the player's stats are unlocked, reading *"Unlock your stats to use this: 12 of 20 shots"* with a **How to unlock** text button (`48 dp`) that opens the `Unlock your stats` sheet (§9.B, Plan at a Glance, Unlocking your stats). It decides which profile chooses the plan's shots; the figures always show the level, with the player's own as a second series. Once unlocked, opening `Defaults` works the fit out (in Simple and Pro alike) and the row reads *"Working out your accuracy…"*, disabled, until it lands; on, it reads *"Using your aim from N shots"*, and it can always be turned off. **Speed advice:** a switch row, on by default.
- **Units:** a two-segment choice, `Imperial · Metric`, each segment at least 48 dp high; Imperial is the default. It changes every length and speed the app shows (§8, Units).
- **Your shot history:** an outlined button `Delete my shot history …` opens the dialog *"Delete all recorded shots and table notes?"* (`Delete` / `Keep`); the confirmation reads *"Shot history deleted"*.

### G. `Scorekeeper & Shot Clock` (pushed route)

Opened from the side menu (`Match & Practice Tools`). It holds three cards: the pool race (game chips `8-Ball`, `9-Ball` and `10-Ball`, the race length and the two rack scores), the snooker frame counter (its `+4 Foul` is unchanged) and the shot clock. Like the scores, everything lasts while the screen is open. This section covers pool fouls.

```
+- 9-Ball Race to 7 ------------- [In Progress] -+
|  Player 1: 3        Leader: P1     Player 2: 2 |
|  Fouls in a row              Fouls in a row    |
|  0                           2 [! On two fouls]|
|  [      Foul      ]          [      Foul      ]|
|  [   Legal shot   ] (off)    [   Legal shot   ]|
|  Three fouls in a row lose the rack. Runout    |
|  warns after the second.                       |
|  [+1 Rack P1] [+1 Rack P2] [-1 P1] ...         |
+------------------------------------------------+
```

**The foul row** sits in the pool race card, between the score row and the rack buttons. It has two equal columns, `8 dp` apart: Player 1's under Player 1's score, Player 2's under Player 2's. Each column, from the top:
- `Fouls in a row` (`labelSmall`, `TextSecondary`), with the count below it (`titleMedium`, bold). In 9-Ball and 10-Ball, a count of two adds the amber pill *"On two fouls"* beside the count, with a warning icon so colour is not the only signal;
- **Foul**: an outlined button with a `DangerCoral` label, full column width, at least `48 dp` high;
- **Legal shot**: a text button, full column width, at least `48 dp` high. It is disabled at a count of 0 and stays in place, so the layout does not move.

Each label fits on one line. At 360 dp nothing in the row is cut off or scrolls sideways. Under the columns, one line (`bodySmall`, `TextSecondary`) says what the count does in the chosen game:

| Game | Simple | Pro |
|---|---|---|
| 9-Ball, 10-Ball | *"Three fouls in a row lose the rack. Runout warns after the second."* | the same, then *" (WPA 3.13)"* |
| 8-Ball | *"8-Ball has no three-foul rule: fouls are counted, with no warning."* | the same, then *" (WPA 3.13)"* |

**Counting.** **Foul** adds one to that player's count. The count is that player's fouls in a row in this rack. The other player's shots do not break the run; only that player's own legal shot does. A count goes back to 0:
- for that player, after a **Legal shot** (the player came to the table and played a legal shot);
- for both players, after **+1 Rack** for either player, **Give the rack to …** (below), **Reset**, or a change of game chip.

The `−1` rack corrections leave the counts alone. Both **Foul** buttons are disabled once the match is complete. A **Foul** tap that opens no dialog shows the snackbar *"Foul: Player 1 · 1 in a row"* with **Undo**, which puts the count back.

**The warning (9-Ball and 10-Ball).** The scorekeeper acts as the referee. Under WPA a player who comes to the table on two fouls must be warned, and without that warning a third foul counts only as the second. So right after a player's second foul in a row, an `AlertDialog` opens:

| | Simple | Pro |
|---|---|---|
| Title | *"Player 1 is on two fouls"* | same |
| Body | *"Tell Player 1 before their next shot: one more foul before a legal shot loses this rack."* | the same, then *" (WPA 3.13)"* |
| Confirm | **Player warned** | same |
| Dismiss | **Undo foul**: the count goes back to one | same |

Back or a tap outside does the same as **Player warned**: the foul stays, and the warning counts as given. The column then shows *"On two fouls"*.

**The third foul (9-Ball and 10-Ball).** A **Foul** tap for a player already on two fouls (and so already warned) opens:

| | Simple | Pro |
|---|---|---|
| Title | *"Third foul: Player 1 loses the rack"* | same |
| Body | *"Player 1 has fouled three times in a row in this rack, after the warning. The rack goes to Player 2."* | the same, then *" (WPA 3.13 and 5.8)"* in 9-Ball or *" (WPA 3.13 and 6.10)"* in 10-Ball |
| Confirm | **Give the rack to Player 2**: Player 2 gets one rack, both counts go to 0, and the snackbar reads *"Rack to Player 2 · fouls cleared"* | same |
| Dismiss | **Undo foul**: the count stays at two | same |

A tap outside does not close this dialog, and Back does the same as **Undo foul**. If the rack wins the match, the badge reads `Match Complete`, as for any rack. Players are named as on the score row (`Player 1`, `Player 2`).

**8-Ball.** **Foul** counts the same way, but there is no pill, no warning and no third-foul dialog. WPA 8-ball has no three-foul rule; the Rules entry *8-Ball has no three-foul rule* explains it.

**Other rule sets.** Runout follows WPA and has no rule-set choice. Where other rule sets would change the answer: CSI (BCA) has the same three-foul loss in 9-Ball and 10-Ball, but the opponent may give the warning and it must be acknowledged; **Player warned** stands for that. APA has no consecutive-foul rule, so an APA choice, if one is added, would hide the pill and both dialogs in every game.

**Accessibility.** Each column's label and count form one merged node, which is a polite live region: *"Player 1, 2 fouls in a row, warned"* (*"Player 1, 0 fouls in a row"* after **Legal shot**). The content descriptions are *"Foul by Player 1"* and *"Legal shot by Player 1, clears their fouls"*; a disabled button is read as disabled. The system announces each dialog with its title.

### H. `Runout Rating` (pushed route)

The Runout Rating puts a number on how steady the player's potting is, worked out from their own recorded shots. It has its own page, opened from the Runout Rating card on `My Stats & Training` (§9.E) and from nowhere else. Back and `← Back` return to My Stats; the bottom bar stays hidden. The rating unlocks with the player's stats at 20 shots (§9.E, Unlocking Your Stats and the Rating) and shows how certain it is until it settles.

**What it may and may not say.** The rating is Runout's own measure, on Runout's own scale, from solo practice shots. Every screen that shows the number shows the name *Runout Rating* with it, and the page always carries the own-measure line and the footer below.
- **Never:** another rating system's or league's name, logo, colours, scale or terms; any comparison, equivalence or conversion (*"about a … in league …"*, *"like …"*, a conversion table); *official*, *certified*, *verified*, *approved*, *accurate*, *precise*, *average* (500 is a starting point, not an average of players), *handicap*.
- **Always:** the number with its name, the ± while it is not settled, the state word, and *estimate* rather than a claim of accuracy.
- **No share or export** of the rating in this version.
- **The name** is written *Runout Rating*. A trademark sign is not shown until the name has been cleared; `™` may follow it once it has, and `®` only after registration.

```
+-----------------------------------+
| <-  Runout Rating                 |
|                                   |
| +-------------------------------+ |
| | Runout Rating                 | |
| | 561.4  ± 93   [Early estimate]| |
| | Based on 23 recorded shots.   | |
| | ^ +12.6 since your last session |
| |                               | |
| | Worked out on this phone from | |
| | the shots you have recorded.  | |
| | It is Runout's own measure,   | |
| | not a league or tournament    | |
| | rating.                       | |
| +-------------------------------+ |
|  0 ------------[==|==]---- 999.9  |
|              (24 dp)              |
| How sure is this?                 |
|  (*) Early  ( ) Provisional       |
|  ( ) Settled                      |
|  Likely range 468 to 654          |
|  32 of 50 shots · 6 of 15 cuts (i)|
|  [============---------]          |
|              (24 dp)              |
| Your rating over time             |
|  [line, ± band, one dot a session]|
|  Show as list                     |
|              (24 dp)              |
| What it measures                  |
|  Potting, for now. Cue-ball       |
|  control joins it later.          |
|              (24 dp)              |
| > How it's worked out             |
|              (24 dp)              |
| Runout's rating is separate from  |
| the ratings and handicaps ...     |
+-----------------------------------+
```

**The scale.**
- **Figure:** `R = 500 + 200 · log2(0.0021 rad / σ)`, where `σ` is the player's fitted cue-line spread (the aim error of `AimErrorFit`, at the reference stroke speed of 2 m/s). It is clamped to `0.0`–`999.9` and shown with **one decimal** (*"561.4"*). Every halving of the spread adds 200.
- **Anchors:** 250, 500 and 632 are where Runout's starting profiles for `New to Pool`, `Casual / League` and `Advanced / Competitive` sit. They are Runout's own assumptions before it knows the player, not measured averages of anyone.
- **±:** half the width of the fit's 90 % range on this scale, as a whole number (*"± 93"*). The **likely range** uses the range's own two ends, which can sit unevenly around the figure, as whole numbers (*"Likely range 468 to 654"*).
- **Newer shots count more:** each shot's weight halves every 150 newer shots, over the 300 most recent shots, and the range is worked out from the weighted shots.
- **What goes in:** made and missed shots, each on its own table's pockets and cloth, against the planner's make chance for that shot. Fouls do not enter it. Skipped shots (*Skip, don't record*) leave nothing to count.
- **Sessions:** a session ends after 2 hours without a recorded shot. The change line compares the rating with what it was before the latest session (worked out by fitting without that session's shots), so nothing extra is stored for it.

**The hero card** (`SurfaceLow`, `14 dp` corners, `1 dp` `SurfaceHigh` border, `16 dp` padding):

| Part | Rule |
|---|---|
| Label | *"Runout Rating"* (`titleSmall`, `TextSecondary`). |
| Figure row | The rating (`headlineLarge`, 32 sp, SemiBold, `TextPrimary`, tabular figures), `8 dp`, *"± 93"* (`titleMedium`, `TextPrimary`; left out when settled), `8 dp`, the state pill (*Early estimate*, *Provisional* or *Settled*: `labelMedium`, `TextPrimary` on `SurfaceHigh`, `24 dp` high). A stale rating adds a second pill, *"From July"*. The state is always a word, never a colour alone. |
| Count line | *"Based on 23 recorded shots."* (`bodySmall`, `TextSecondary`). |
| Change line | After the first session: *"+12.6 since your last session"*, *"−4.1 since your last session"* or *"No change since your last session"* (a change under 0.05), with a `16 dp` up or down arrow before it (none for no change). `bodySmall`, `TextPrimary`: green and red are kept for the make tiers, so they do not mark a rise or a fall. Hidden before a second session and in the session after a recalculation. |
| Own-measure line | `12 dp` below: *"Worked out on this phone from the shots you have recorded. It is Runout's own measure, not a league or tournament rating."* (`bodySmall`, `TextSecondary`). Always shown. |

**The scale bar.** Directly under the card, full width, `48 dp` high: a `4 dp` `SurfaceHigh` track from *"0"* to *"999.9"* (`labelSmall`, `TextSecondary`, at the ends), the likely range as a `12 dp` high `PrimaryCyan` band at 32 %, and the figure as a `PrimaryCyan` marker (`12 dp` circle with a `2 dp` `Background` outline). Settled ratings draw the band too. Pro adds three ticks under the track at 250, 500 and 632, labelled *"New to Pool start"*, *"Casual / League start"*, *"Advanced / Competitive start"* (`labelSmall`, `TextSecondary`), the labels stacking on two lines when they would touch. Simple has no ticks; the *How it's worked out* text names the 500 anchor in words.

**How sure is this?** (`titleMedium` section header). A row of three steps, *Early*, *Provisional* and *Settled*, each a `16 dp` circle and its word (`labelMedium`): a reached step is a filled `PrimaryCyan` circle with a check, the current one is a filled circle with its word in SemiBold, and a later one is an outlined `SurfaceHigh` circle. The steps wrap onto a second line when they do not fit. Under them, the likely range (*"Likely range 468 to 654"*, `bodyMedium`, `TextPrimary`), then the state's text and, until settled, progress toward the next step: one line (*"32 of 50 shots · 6 of 15 cuts"*) and a `4 dp` `LinearProgressIndicator` for the less complete part. The `ⓘ` after the cuts (`48 dp` target) opens *"Cut of half-ball or thinner"*: *"A cut of about 22° or more, where the cue ball hits half the object ball or less."*

| State | Text (`bodySmall`, `TextPrimary`) |
|---|---|
| Early estimate | *"Early estimate: your rating can still move a lot. At 50 shots, including 15 cuts of half-ball or thinner, Runout can tell neighbouring skill levels apart."* |
| Provisional | *"Provisional: the range is narrowing. It settles at 100 shots, including 30 cuts of half-ball or thinner."* |
| Settled | *"Settled: new shots still move it, a little at a time."* |
| Counts met, range too wide | *"A few more shots: your shots so far vary more than usual."* |
| Cuts check fails | *"Your cuts are weaker than your straight pots, so the rating stays provisional. Some half-ball and thinner cuts will help."* When the cuts drop more often than expected: *"Your cuts drop more often than your straight pots suggest, so the rating stays provisional. More cuts will settle it."* |
| Range end at the edge of what Runout can measure | *"Your shots are at the edge of what Runout can measure yet. More shots will narrow the range."* |

**The cuts check.** Among the shots counted, the cuts of half-ball or thinner must drop about as often as the fitted spread expects: the expected count must lie inside the 90 % Wilson range of the made count. When it does not, the rating stays provisional and the text above says so in words, not as a second number.

**Your rating over time** (`titleMedium`). A line chart, full width, `160 dp` high: one point per session (its end), the line `2 dp` `PrimaryCyan`, each point a `6 dp` dot and the latest an `8 dp` dot labelled with its value (`labelMedium`, `TextPrimary`), the likely range as a band of `PrimaryCyan` at 16 % behind the line. Three horizontal grid lines (`SurfaceHigh`, `1 dp`) labelled on the left (`labelSmall`, `TextSecondary`); the vertical span is at least 200 so a small move does not look like a leap. Dates under the first and last points (*"2 Sep"*, *"28 Nov"*). The latest 24 sessions are drawn; older ones are in the list. A recalculation (below) is a dashed vertical `TextSecondary` line labelled *"Recalculated"*. The chart is not interactive. Under it, the text button **Show as list** (`48 dp`) swaps the chart for a list of sessions, newest first, one line each: *"28 Nov · 561.4 · 62 shots"* (Pro: *"28 Nov · 561.4 ± 62 · 62 shots"*); the button then reads **Show as chart**. Before a second session the section reads *"Your history starts after your next session."*

**What it measures** (`titleMedium`, then `bodyMedium`):
- Until shots record where the cue ball was placed: *"Right now your rating measures potting: how straight you send the cue ball, allowing for how hard each shot was. Cue-ball control joins it in a later update."*
- Once they do: the first sentence, then *"Cue-ball control joins it once Runout has 40 made shots where you placed the cue ball where it stopped, or took a photo: 12 of 40."*
- When cue-ball control has joined: *"Your rating measures potting and cue-ball control: how straight you send the cue ball, and how close it stops to where the plan wanted it."*
- In every case: *"The scale stays the same as more is measured."*
- Cue-ball control does not enter the rating in this version, so the third case is not shown yet.

**How it's worked out.** A collapsed accordion (`48 dp` header, *"How it's worked out"*, chevron), the same in both modes, with Pro's lines added at the end:
- *"Every shot you record had a chance to drop that depends on how straight you send the cue ball."*
- *"Runout finds the steadiness that best explains your makes and misses, allowing for how hard each shot was. Missing a hard shot costs less than missing an easy one."*
- *"Twice as steady adds 200 to your rating. 500 is the accuracy Runout assumes for Casual / League players before it knows you. It is not an average of players."*
- *"Newer shots count more: a shot from 150 shots ago counts half as much."*
- *"Made and missed shots count alike, so leaving out a miss makes the rating less true, not higher."*
- **Pro adds:** *"Your cue-line spread: 0.103° (90 % range 0.086°–0.126°) at 2 m/s"*; *"62 shots used (worth about 55, with newer shots counting more) · 18 cuts of half-ball or thinner"*; *"Cuts check: 11 made where 12.4 were expected"*; *"Scale: 500 + 200 × log₂(0.120° ÷ your spread)"*; *"Closest starting profile: Casual / League"* (by the anchors' midpoints, 375 and 566); and, once skipped shots are counted, *"Skipped without recording: 3 shots"*.

**Footer.** Always shown, `24 dp` under the last section, `bodySmall`, `TextSecondary`: *"Runout's rating is separate from the ratings and handicaps that leagues and tournaments use, and can't be compared with them. It isn't affiliated with or endorsed by any rating organisation."*

**Locked page** (fewer than 20 shots the fit used). The hero card keeps its label and own-measure line; in place of the figure, a `24 dp` lock icon and *"Unlocks with your stats at 20 recorded shots"* (`titleMedium`), *"12 of 20 shots · about 2 full racks with Played"* (`bodySmall`) and a `4 dp` progress bar, then *"Made and missed shots both count. Record them with Played on the Plan screen."* (`bodySmall`, `TextSecondary`). When `Defaults` → *Next button* is *Preview the plan*, the text button **Turn on Played** (`48 dp`) switches it and shows the snackbar *"Played is on"*. The scale bar, *How sure is this?*, the history and *What it measures* are hidden; *How it's worked out* and the footer stay.

**Ageing and recalculation.**

| Case | Rule | Shown |
|---|---|---|
| Stale | The newest counted shot is more than 90 days old | The pill *"From July"* (the month, with the year when it is not this year) on the card and the hero; under the count line: *"Your newest counted shot is from 14 July. Record shots to bring it up to date."* |
| Provisional again | More than 365 days old, until 20 new shots | The state pill reads *Provisional*, the ± returns, and *How sure is this?* reads *"Last played over a year ago: provisional again until you record 20 new shots (3 of 20)."* |
| Recalculated | Runout's physics changed since the rating was last shown | Once, a banner card at the top of the page (`SurfaceMid`, info icon, close button with a `48 dp` target): *"Recalculated with improved physics. This change isn't progress or a slip: your shots were scored again."* The change line is hidden for that session, and the history marks the point. |

**Simple and Pro.**

| Part | Simple | Pro |
|---|---|---|
| Hero card | Figure, ±, state, count line, change line, own-measure line | The same |
| Scale bar | Track, band, marker | Adds the three starting-profile ticks |
| How sure is this? | Steps, likely range, state text, progress | The same |
| History | Chart; list without ± | Chart; list with ± |
| How it's worked out | Five sentences | Adds the fitted spread, the shots used, the cuts check, the formula, the closest starting profile and skipped shots |
| Footer | Always | Always |

**Accessibility.**
- The hero card is one merged node: *"Runout Rating, 561.4, plus or minus 93, early estimate. Based on 23 recorded shots. Up 12.6 since your last session. Worked out on this phone from the shots you have recorded. It is Runout's own measure, not a league or tournament rating."* The arrows and pills are read as their words.
- The scale bar is one node: *"Scale from 0 to 999.9. Your rating 561.4, likely between 468 and 654."* (Pro adds *"Starting profiles: New to Pool 250, Casual / League 500, Advanced / Competitive 632."*)
- The steps of *How sure is this?* are one node: *"Early estimate, step 1 of 3. Likely range 468 to 654. 32 of 50 shots, 6 of 15 cuts of half-ball or thinner."* followed by the state text.
- The chart is one node with a summary: *"Your rating over time: 8 sessions, from 512.3 on 2 September to 561.4 on 28 November."* **Show as list** gives every value as text.
- The recalculation banner is announced once when the page opens.
- Contrast: every figure and line is `TextPrimary` or `TextSecondary` on `SurfaceLow` or `Background` (each 6.4:1 or more); the marker and the history line are `PrimaryCyan` (about 8:1 on `Background`); the band is decorative, and the range is always in words as well.

**Narrow screens and large text.** Nothing is cut off or scrolls sideways at `320 dp` or a font scale of 2. In the hero card the figure stays on one line; the ± and the pill wrap under it when they do not fit, the pill last. The scale bar's end labels move above the track when the band would reach them. The three steps wrap. On a wide screen the page content is at most `640 dp` wide and centred.

**What it needs.** All on the phone, from the stored shots.

| Part | Data | There today? |
|---|---|---|
| Figure, ±, range | The aim fit (`AimErrorFit`) over the 300 most recent shots, weighted by recency, with its 90 % range and edge flags | The fit and range exist; the weights do not |
| States | Shots the fit used; cuts of half-ball or thinner among them; the cuts check | The counts can be worked out (`ShotClassifier`); the check is new |
| Change line | The fit without the latest session | Can be worked out |
| Stale, provisional again | The time of the newest counted shot | Yes |
| Recalculated | The physics version the last shown rating used | No |
| History | One snapshot per session: its end time, the rating, the ±, the shots used and the physics version, stored on the phone and deleted with the shot history | No |
| Cue-ball control | Whether the cue ball was placed, and the planned position chance, on each shot (§9.E, Before it ships) | No |
| Skipped shots (Pro) | A count of *Skip, don't record* taps, with nothing else kept | No |

Working the fit out again after every shot must not slow `Played ›` or the plan: it runs off the main thread, as the stats do today, and the prepared shots are kept between fits so each new shot costs one shot's work, not 300.

## 10. UX Acceptance Checklist

The core shell, edge-to-edge layout, real photo entry, `Simple` / `Pro` planner disclosure, welcome tour, and secondary screens described above are implemented in `composeApp/`. Every UI change must satisfy the 14 checks below:
1. Content renders cleanly below status bar, camera cutouts, and above gesture bar (`WindowInsets.safeDrawing`).
2. `Plan` shows the `Plan at a glance` card, the Pool Table canvas and the step bar (the #1 shot with its `Make` and `Position`) without scrolling on `360 × 800 dp` phones.
3. Every interactive control meets `>= 48 × 48 dp` touch target with `>= 8 dp` gap.
4. Spatial hierarchy follows `24 dp` section gap vs. `8 dp` header-to-content gap (`3:1` Gestalt ratio).
5. Zero unnecessary `HorizontalDivider` lines between bordered cards or directly under headers.
6. Every screen uses **at most 1 visible horizontal chip row** outside a Bottom Sheet.
7. Simple Mode cards show **<= 3 primary metrics** with plain-English wording (no unexplained `μr`, `ec`, `EV`, `φ`).
8. All `ⓘ` tooltips open on tap (`TooltipBox`), dismiss on outside tap, and stay under ~25 words.
9. Real `Take Photo` and `Import from Gallery` are reachable within **1 tap** from `Home` and `Plan`.
10. Photo Step 3 + `Plan` obey `PlanningReadinessValidator` (pause when `#8`/`#9`/`#10`/`#0` missing or 8-Ball group unset; block when the cue ball or the chosen game's winning ball is there twice).
11. `Reset Rack` or discarding unsaved work requires confirmation (and/or Undo) and never fires accidentally.
12. All `commonMain` Compose primitives compile for both Android and iOS targets cleanly.
13. Every `−` / `+` stepper and every slider uses the shared `RunoutStepper` / `RunoutSlider` (§8): buttons without a step value, and a value magnifier above the thumb while dragging.
14. Every icon-only button, every Plan chip and every abbreviated control shows its one-line hold hint from `HoldHints` (§8, Hold for Details); a text button whose label says what it does has none; a long press on the table does not show one.

---

## 11. Loading and Progress ("Is It Working?")

> **Rule:** whatever the player starts and then has to wait for says so, in a few plain words, next to the thing that is changing. A wait is never silent, never blocks the screen, and never shows a message that is only true when the work is done.

One shared loader component is used by every screen, so a wait looks, reads and sounds the same everywhere. The planner, the photo scan, the run-out simulation, the stats and the share-in all use it; each screen only chooses a variant and a phrase from the tables below.

### Principles

1. **Say what is happening.** Every wait that lasts longer than the show delay (below) carries a phrase from *Phrases*. A spinner with no words is not enough, and words with no spinner (plain text in a hint line) are not enough either.
2. **Never block.** A loader takes no input except its own `Cancel` or `Stop`. The rest of the screen stays usable and `Back` works; work that is no longer wanted is dropped, not waited for (moving a ball while the plan is being worked out replaces that plan).
3. **Never say something untrue while waiting.** An empty-state message (*"No open legal pots found…"*, *"Rack complete"*, a missing-data card) is shown only when the work has finished and found nothing. While the work runs, the loader is shown in its place.
4. **One phrase per wait.** A wait has one phrase. When it has stages that the player can tell apart (reading a photo, then finding the table in it) the visible phrase may change, but TalkBack announces only the first.
5. **A wait is not a warning.** The loader uses `PrimaryCyan` (spinner) and `TextSecondary` (phrase). `WarningAmber` stays for warnings (§8); it is not used for "planning…".
6. **End every wait in a visible state:** the result, the screen's existing one-line failure message, or *stopped* after a `Cancel`. A loader never just disappears.

### Variants

| Variant | Use it when | Look | Where it sits |
|---|---|---|---|
| **Inline** | Part of a screen is being updated and the rest is still valid: a figure, a line, a row | `16 dp` `CircularProgressIndicator`, `2 dp` stroke, `PrimaryCyan`; `4 dp` (`SpaceMicro`) gap; phrase in `labelMedium` (`bodySmall` in a step-bar line), `TextSecondary`, `maxLines = 1`, ellipsis. Height of the row it joins; it never changes that row's height | Beside the label of the figure it updates (*Run-out chance ⟳*), or in the hint row under the table |
| **Card** | A card, a strip or a block has no content yet, or all of it is being replaced | `24 dp` spinner, `2.5 dp` stroke, `12 dp` (`SpaceCard`) gap, phrase in `bodyMedium`, `TextPrimary`, up to 2 lines. Determinate: a `LinearProgressIndicator` (`4 dp` high, full width, `PrimaryCyan` on `SurfaceHigh`) under a line *"X of N"*. The loader fills the content area at the height of the content it replaces (or `96 dp`, whichever is larger), inside the card's `16 dp` padding, so nothing jumps when the result lands | The card's content area; or, when the wait belongs to no card (a photo being read), a full-width `SurfaceMid` strip under the top bar (`12 dp` radius, `16 dp` padding, at least `56 dp` high) |
| **Screen** | A route has nothing to show until the work ends. Rare: used only where there is no content to keep (the first load of `My Stats & Training`) | `40 dp` spinner, `3 dp` stroke, phrase in `titleSmall` (14 sp, SemiBold) `TextPrimary`, `12 dp` below it; centred in the content area, under the top bar | The top bar and `← Back` stay; no scrim, no full-screen dialog, bottom bar rules unchanged (§5) |

```
INLINE (step bar, plan on a changed table)      INLINE (stale figure kept, same table)
 Make 82% Easy • Position 74% Med                Make 82% Easy • Position 74% Med
 Run-out chance  ⟳ Planning…                      Run-out chance 42 %      (dimmed to 60 %, ⟳ Re-planning…)

CARD (shot card, no plan yet)                    CARD (determinate, Pro)
+------------------------------------------+     +------------------------------------------+
| Recommended Shot                         |     | Simulate Run-Out Rate                    |
|                                          |     | Playing racks: 38 of 100                 |
|  ⟳  Planning…                            |     | [=============------------------------]  |
|                                          |     | ( Cancel )                          48 dp |
+------------------------------------------+     +------------------------------------------+
```

**Choosing the variant.** Ask what is changing: one figure or line → inline; a whole card → card; a whole route → screen. When in doubt, the smaller one. A loader never grows to cover content that is still valid.

### Timing

| Rule | Value | Why |
|---|---|---|
| **Show delay** (a wait the player did not start with a button, or a short one) | `300 ms` from the action (the planner's own `150 ms` drag debounce is inside it) | A one-shot plan takes about `50 ms` on a phone and a three-shot plan about `650 ms`; the first never shows a loader, the second shows one for about a third of a second. A loader that flashes for `80 ms` is worse than none. |
| **Show at once** | `0 ms` | Work the player started with a button and knows is long: `Simulate 100 racks`, `Find table`, `Freeze`, a chosen photo. The button press needs an answer now; the button shows its busy state and the loader appears on the same frame. |
| **Minimum show time** once a loader is visible | `400 ms` | So the phrase can be read. It applies to the spinner and its phrase only: a **card** or **screen** loader stays up for the rest of the `400 ms` and then crossfades (`150 ms`) to the result; an **inline** loader leaves at once (`150 ms` fade) and the figure beside it updates immediately, so a result is never held back for the loader. |
| **Fade** | in `150 ms`, out `150 ms` | With system animations off, both are instant (*Reduced motion*). |
| **Long wait** | at `8 s` the phrase becomes *"Still …"* (*Still planning…*, *Still finding the table…*, *Still reading the photo…*) | A planning search on a crowded rack can take several seconds on a phone and the photo read from another app can take up to `15 s`. The change is announced once. Determinate loaders do not change their phrase; their count moves. |
| **Reserved slot** | the loader sits where the result will be | The row, card or strip keeps its size, so the layout never shifts when the loader comes and goes. |

**What the old figure does while it waits.** The rule is: keep what is still true, say what is not.

| Situation | The figure on screen | The loader |
|---|---|---|
| The **table changed** (a ball moved, a new layout, game, table, photo or profile): the old plan belongs to another table | **Replaced.** Lines, shot card figures, the run-out chance and the miss line are hidden, as the plan already is (§9.B) | Card loader in the shot card (*Planning…*, never *"No open legal pots found…"*); inline loader at the run-out chance (label kept, figure replaced) and in the hint row |
| An **edit of the focused shot** (spin, speed, pocket, route) or a plan length change: the plan on the table is still valid | **Kept and dimmed to 60 %** (`Make`, `Position`, the run-out chance, the shot card's numbers). `TextPrimary` at 60 % keeps `6.2:1` on `SurfaceMid`, so it stays readable | Inline *Re-planning…* in the hint row and at the run-out chance. `Prev`, `Next` and `Played ›` stay disabled as today; the loader is their reason |
| **Full rack** adding shots to a valid window | **Kept**, the strip grows | Inline line under the strip (below) |
| **My Stats** table filter changes | **Kept and dimmed**; the new numbers replace them | Inline at the top of the first card |
| **Aim fit** (*Use my stats*, Pro aim error) | The row or card keeps its text | Inline *Working out your accuracy…* inside the row (§9.F) or card |
| **Simulation** | There is no earlier result: any change of its inputs already clears it (§9.B) | Card, determinate |

### Phrases

Plain words, present tense, one **…** (U+2026, never three dots), sentence case. Inline phrases fit in about 28 characters; card phrases in about 6 words. Words that say nothing are not used (*Analyzing*, *Processing*, *Calculating*, *Computing*, *Optimizing*); the verb says what the player would say (*Planning*, *Finding*, *Reading*, *Saving*). *Run-out* keeps its hyphen.

| # | Operation | Phrase (exact copy) | Variant | Count shown | Cancel | Place |
|---|---|---|---|---|---|---|
| 1 | The first plan, or a new plan after the table changed (new layout, moved ball, game, table, photo, saved table, **Continue**, a drill loaded) | **Planning…** | Card (shot card), inline (hint row, run-out chance) | none | none: any new action replaces it | Shot card; hint row under the table; step bar |
| 2 | A plan on screen being redone after an edit of the focused shot, a pocket change or a plan length change | **Re-planning…** | Inline | none | none | Hint row; run-out chance; step bar |
| 3 | **Next** / **Prev** | **Planning…** | Inline | none | none | Hint row; the buttons stay disabled |
| 4 | Full rack adding the rest of the rack | **Planning the rest of the rack…** | Inline, determinate text in Pro | Pro: *"Planning the rest of the rack… 6 of 9"* (shots planned of balls to play) | **Stop** (below) | Under the step strip; Simple and Pro, Plan and fullscreen |
| 5 | Choosing where the cue ball stops | **Working it out…** | Inline | none | A new drag | Step-bar line and the *Your stop* block (§9.B) |
| 6 | `Simulate 100 racks` (Pro) | **Playing racks: 38 of 100** | Card, determinate | `X of 100` and a progress bar | **Cancel** | The `Simulate Run-Out Rate` card; the collapsed summary reads the same text |
| 7 | Reading a photo that was picked, taken or shared (decode) | **Reading the photo…** | Card (strip under the top bar) | none | **Back** (shared: **Cancel**, below) | Photo scan Step 1, drill guide Step 1; for a shared photo, the strip over whatever screen is open |
| 8 | Finding the table and balls in the photo | **Finding the table and balls…** | Card | none | **Back** | Photo scan Step 1, drill guide Step 1, same strip as 7; 7 and 8 are one wait: the phrase changes, the strip stays |
| 9 | Re-finding the balls after a corner was moved | **Updating balls…** | Inline | none | A new corner move | Step 2, in the line under the photo that carries the corner checks |
| 10 | Tap on the photo to look for a missed ball | **Looking for a ball…** | Inline | none | none (further taps wait) | The existing line at the top of the photo card (replaces *"Scanning tapped area for missed balls..."*) |
| 11 | Live camera starting | **Starting the camera…** | Card, over the preview | none | **Back** | Centred over the black preview |
| 12 | Live view: `Find table` / `Freeze` | **Finding the table…** / **Freezing the view…** | Inline | none | none | Under the buttons (replaces *"Reading the camera picture…"*) |
| 13 | My Stats, first load | **Working out your numbers…** | Screen | none | **Back** | Content area of `My Stats & Training` |
| 14 | My Stats, table filter changed | **Working out your numbers…** | Inline | none | A new filter | Above the first card; numbers dimmed |
| 15 | Aim error and *Use my stats* fit | **Working out your accuracy…** | Inline | none | none | The `Use my stats in plans` row; the Pro aim-error card |
| 16 | Saved tables on Home and in Calibration, first read | **Loading tables…** | Inline | none | none | Header of the saved tables card |
| 17 | The sample calibration of a chosen preset | **Working out the table…** | Card | none | **Back** | Calibration card |

**Reserved copy** for work that is under the show delay today, to use if a measurement on a phone says otherwise: **Saving…** (table notes, a recorded shot, a saved table), **Deleting…** (shot history), **Loading…** (the feedback sheet), **Loading table…** (a stored table, if restoring it ever leaves the preferences store), **Building the replay…** (the 3D player), **Working out advice…** (snooker coach). The loader is added only when the work measures above `300 ms`; until then a spinner would be the flash this section forbids.

**Simple and Pro.** The phrase is identical in both modes. Pro adds a number only where the work has a count it can state truthfully: *"6 of 9"* for Full rack, *"X of 100"* for the simulation. Simple never shows a count, so it keeps its three-metric limit (§7). The phrase never carries units, seconds or percentages, and there is no remaining-time estimate: the planner and the simulation speeds differ too much between phones to promise one.

### Cancel and Stop

Long work the player can walk away from gets a button; short work does not. The word says what happens: **Cancel** throws the work away, **Stop** keeps what is done.

| Work | Button | What it does | Notes |
|---|---|---|---|
| `Simulate 100 racks` | **Cancel** (existing) | Stops all four parts at their next check and drops the result; the card returns to its start state | `48 dp`, outlined, full width under the bar; also fired by any change of table, rules, player or mode |
| Photo shared to Runout, while it is read | **Cancel** | Gives the read up and leaves the player where they were; no snackbar | A `48 dp` text button at the right of the strip; shown from the start because the read can take up to `15 s` |
| Full rack, while it adds shots | **Stop** | Keeps the shots planned so far and ends the growing of this plan; the line becomes *"Planned 6 shots"* | A `48 dp` text button at the right of the line, shown when the wait passes `3 s`. Pressing `Next` or moving a ball already ends it, so **Stop** is for the player who wants the plan to stay still |
| Planning (1-3), stop choice, photo steps, stats, fits | none | A new action replaces the work; **Back** leaves the screen and drops it | The loader is never a modal: nothing here needs a button because nothing here blocks |

`Back` always works. Leaving a screen ends the work that belongs to it. After **Cancel** or **Stop** the live region says *"Stopped"* once.

### Accessibility (TalkBack and VoiceOver)

- The phrase is a **polite live region** (`LiveRegionMode.Polite`) on one merged node with the spinner; the spinner itself is hidden from the accessibility tree. The node's text is the phrase, so TalkBack reads *"Planning"*, not *"Progress indicator"*.
- **Announced once per wait**, and only when the loader actually appears (after the show delay), so waits that never showed a loader never speak. Changes of count inside one wait (*"7 of 100"*) are not in the live region. A re-plan that follows another within `5 s` is not announced again, so moving several balls does not chatter.
- A determinate loader exposes `ProgressBarRangeInfo` (`0..N`), so exploring it reads *"Playing racks, 38 of 100"*; it announces at the start, at half way and at the end.
- **The result is announced by the result's own line** (the run-out line, the stop result, *"Simulated: 38 % ± 5 …"*, the photo's ball list), which are already live regions (§9.B). The loader does not repeat it. When the work fails, the existing one-line message is the announcement; when it is cancelled, *"Stopped"*.
- A control that is disabled because of the wait is read as disabled (§8) and the loader beside it is the reason. Dimmed figures keep their text; their state description adds *"updating"* while they are stale.
- Focus never moves to a loader and is never trapped in one.

### Reduced motion

With the system's animations turned off (Android `animator_duration_scale = 0`, iOS Reduce Motion), nothing rotates or fades.

| Piece | Normal | Reduced |
|---|---|---|
| Indeterminate spinner | Rotating `CircularProgressIndicator` | A **static ring** (a `270°` arc, same size, stroke and colour, no rotation) beside the phrase; the phrase, ending in **…**, carries the meaning |
| Determinate bar | Animated fill | The bar still moves to each new value in steps (a value change is information, not decoration) with no easing |
| Fade in / out and the card-to-result crossfade | `150 ms` | Instant swap; the `400 ms` minimum show time still applies |
| Dimming of stale figures | `150 ms` fade to `60 %` | Instant `60 %` |

### Narrow screens and large text

- At `360 dp` an inline phrase is one line with an ellipsis, and the spinner and the label it belongs to stay on one line: the label is cut before the spinner is. A card phrase wraps to two lines and the spinner stays aligned with the first.
- At `200 %` font scale a card loader grows in height, an inline loader moves below its label (spinner left, phrase beside it, wrapping), and `Cancel` / `Stop` keep their `48 dp` height and wrap under the phrase at full width.
- The strip under the top bar is inside `WindowInsets.safeDrawing` and never overlaps the bar, the drawer button or the bottom bar. In landscape on a phone it is one line high.
- Loaders add no horizontal scrolling and no new chip row (§7).

### Where each wait sits (Plan screen)

```
+---------------------------------------+
| [=] Plan     [Simple|Pro]  [Cam] [:]  |
| [8-Ball • Solids v]  [Edit Balls (7)] |
| +-----------------------------------+ |
| |        HERO POOL TABLE            | |
| +-----------------------------------+ |
|  ⟳ Re-planning…                        |  <- hint row (36 dp): the phrase replaces the hint
| [<Prev]  Shot 1 · balls 1–3  [Next>]  |
|   Make 82% Easy • Position 74% Med    |
|   Run-out chance  ⟳ Re-planning…      |  <- label kept, figure replaced or dimmed
|   Planning the rest of the rack…  6 of 9 · Stop  <- Full rack only
| +-----------------------------------+ |
| |  ⟳  Planning…                     | |  <- only when no plan is on screen
| +-----------------------------------+ |
+---------------------------------------+
```

In fullscreen the same inline loader replaces the amber `• Planning…` mark in the top HUD pill and `• Updating…` in the bar; the pill keeps its height. On the Photo Scan Step 1 the strip *Reading the photo…* → *Finding the table and balls…* sits where the *"Analyzing table photo…"* card sits now, and the source buttons stay disabled under it.

### Acceptance checks (loading)

1. No wait that lasts longer than `300 ms` is silent: each shows a variant and a phrase from the table.
2. A table change never shows *"No open legal pots found…"* (or any empty-state line) while the plan is being worked out; it shows **Planning…**.
3. The phrase is one **…** (U+2026), uses no word from the avoid list and is identical in Simple and Pro.
4. A result that arrives in under `300 ms` shows no loader at all; one that arrives later keeps its loader for at least `400 ms` (card and screen) or leaves it at once (inline).
5. Every loader is a polite live region announced once; a determinate one exposes its range; **Cancel** / **Stop** are at least `48 × 48 dp`.
6. With animations off, no spinner rotates and no fade runs.
7. At `360 dp` and `200 %` font scale nothing clips, scrolls sideways or overlaps the top bar.
8. `WarningAmber` is not used for a wait; the loader is `PrimaryCyan` and `TextSecondary` / `TextPrimary`.

### Out of scope

The silent auto-save of the table in use (§5), work under the show delay (*Reserved copy* above), and anything the system draws (the photo picker, the camera app, the permission dialogs). A wait that has no loader today and is listed in *Phrases* is added to the screen it belongs to with this component, not with a new one.
