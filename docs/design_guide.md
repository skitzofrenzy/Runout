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

Mapped directly to `ExperienceLevel` (`BEGINNER`, `INTERMEDIATE`, `ADVANCED`) in `:engine`:

| Dimension | **New to Pool** (`BEGINNER`) | **Casual / League** (`INTERMEDIATE`) | **Advanced / Competitive** (`ADVANCED`) |
|---|---|---|---|
| **Default UI Complexity** | **Simple Mode** (locked-clean unless user manually switches to `Pro`) | **Simple Mode** (1-tap `Simple \| Pro` switch in Top Bar) | **Pro Mode** unlocked immediately |
| **Shot Label Language** | Plain English only: *"Aim here • Medium speed • Soft follow"* | Plain English + `Speed 5 · Medium · about 2 table lengths` + key `Make %` | Full readout: `Speed 5/10 · 5.08 m roll · 1.00 m/s`, `Cut 28°`, `Tip (-0.2R, +0.3R)`, `Squirt/Throw` |
| **Table Overlays & Default Horizon** | Primary aim line + ghost ball + cue-ball path; defaults to `2-Ball` lookahead | Primary shot + next-ball position zone; defaults to `3-Ball` lookahead | Full aim chain + **Heat Zone**, **Landing Cloud (95% ring)**, problem-ball halos; defaults to `3-Ball` lookahead (`1-Shot`–`5-Ball`, `Full rack` & `Deep Run-Out` in `Shot Options` for all levels; the `Defaults` screen sets the starting length) |
| **Cue Spin Controls** | Hidden behind *"Add Basic Spin (Optional)"* pill (`Stun`, `Follow`, `Draw`) | Quick 4-preset spin chips (`Auto`, `Stun`, `Follow`, `Draw`) | Full interactive **2D `CueTipSelectorCanvas`** + squirt/swerve/throw breakdown |
| **Home Quick-Start Card** | **"Start Here: 8-Ball Basics"** (2D/3D walkthrough) + **"Rules Lookup"** | **"Resume Last Table"** / **"Scan Photo"** + **"Weekly Practice Drill"** | **"Scan Photo"** + **"Saved Tables"** + **"Table Calibration & Drills"** |
| **Learning Helpers** | `ⓘ` tap glossary chips visible on terms (`Ball in Hand`, `90° Stun`, `Kitchen`) | Contextual `ⓘ` tooltips on physics terms (`Heat Zone`, `Breakout`) | Quiet metrics; tooltips available on `ⓘ` icons when tapped |

**One speed scale.** Every screen uses the same `0`–`10` speed scale in half units, defined by how far a ball rolls: unit 5 is a lag (two lengths of a 9 ft table, 5.08 m) and unit 10 is 4.20 m/s. Simple mode names the effort and the distance in table lengths (`Speed 4 · Soft · about one table length`), never `m/s` or `/10`; Pro mode shows the unit, the roll in metres and the speed (`Speed 4/10 · 2.86 m roll · 0.75 m/s`). Skill level only sets the highest speed the planners suggest (8, 9.5 or 10).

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
|   [Info]    What's New                       |
|   [Info]    About & Legal                    |
+----------------------------------------------+
```

`Drill guide` opens a dialog (*"What do you want to set up on your table?"*) listing `Current table` and the drills of the catalogue. `Defaults`, `My Stats & Training` and the `Drill guide` are pushed routes: Back returns to the tab they were opened from.

### Top App Bar Rules (`Scaffold` + `TopAppBar`)
- Always pass `contentWindowInsets = WindowInsets.safeDrawing` to `Scaffold` so content **never collides with the phone status bar, camera cutout, or gesture pill**.
- Top-level screens show **`☰`** on the left; dedicated sub-screens show **`← Back`** on the left and omit the Bottom Bar.
- **System Back (Android).** One rule, most local first: an open bottom sheet closes; then the navigation drawer; then the fullscreen table is left (a path-inspector card on the table closes before any of these); a legal document (or **What's New** opened from About & Legal) returns to About & Legal; the Drill Guide steps back from step 3 to 2 to 1 first; any other pushed route (Photo Scan, Calibration, Defaults, My Stats & Training, What's New from the drawer, a tool, a player) returns to the tab it was opened from; a tab other than Home goes to Home; on Home Back leaves the app. On the first-run "Before you start" notice Back never skips it: from a document it returns to the notice, and on the notice it leaves the app. On the welcome tour, Back on step 2 or 3 returns to the previous step, and on step 1 it leaves the app. The `← Back` button goes to the same place as the system button.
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
|  no location saved.         |    | Tap any ball to fix number |    | [Solids] [Stripes] [Open]  |
|                             |    | v Table Speed & Rails      |    |                            |
|  ( Import From Gallery )    |    |   (Collapsed: Standard)    |    | [! Planning Paused Card    |
|  Pick PNG/JPG from phone.   |    | v Detection Diagnostics    |    |  if #8/#9/#10/#0 missing]  |
|                             |    |   (Collapsed - Pro)        |    |                            |
|  -- Quick Framing Tips --   |    |                            |    | CTA:                       |
|  • Show all 4 rail corners  |    |                            |    | [ Plan My Run-Out ]        |
|  • Avoid harsh overhead glare    | [ Back ]   [ Next: Confirm ] |    | or [ Edit Table (Paused) ] |
|                             |    +----------------------------+    +----------------------------+
|  Try a built-in sample v    |
+-----------------------------+
```

### Photo Update Mode (after a played shot)

Opened from **Take a photo** on the `Played` sheet (§9.B); the app bar reads `Update the Table`. The same screen runs in two steps, `Step 1 of 2` **Choose a Table Photo** and `Step 2 of 2` **Check the table**, with no game or group step and no cloth card. The detected balls are matched to the balls the table is expected to hold, so each keeps the number it has on the table, also two balls of one colour family; a ball that moved further than expected, or whose colour disagrees, carries the amber **Review** badge. Each expected ball the photo did not show gets *"Ball #n: Not found — still on the table?"* (or *"Cue ball: …"*) with the chips **Keep at last position** and **It was potted** (each at least 48 dp, wrapping on a narrow screen). **Use this table** stays disabled until every one is answered, then continues exactly like **Done** after dragging the balls. Back, a tab or the drawer cancels the update and records nothing. A photo of the same size as the last accepted scan starts with that scan's corners (kept in memory only).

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

---

## 7. Progressive Disclosure System: Simple vs. Pro & Component Matrix

### Simple vs. Pro Mode Feature Allocation

| Feature / Control | **Simple Mode** *(Beginner & Casual Default)* | **Pro Mode** *(Toggle / Advanced Default)* | Container Pattern |
|---|---|---|---|
| **Pool Table Canvas & Aim Lines** | **Always Hero #1** (above the fold) | **Always Hero #1** + Landing Cloud + Heat Zone overlays | Main Canvas |
| **Game, Group & Table Size** | Single summary pill row (`8-Ball • Solids • 9-ft` — tap to change) | Same compact pill row (saves vertical space!) | **`ModalBottomSheet`** (`Game & Table Setup`) |
| **Add / Remove / Reset Balls (`0..15`)** | **`Edit Balls`** button below table (shows count badge) | **`Edit Balls`** button below table | **`ModalBottomSheet`** (`Edit Balls Tray`) |
| **#1 Shot Advice Card** | Plain English: Target ball -> Pocket, `Speed` word + `1..10`, paired **`Make` % (`Easy/Med/Hard`)** + **`Position` % (`Easy/Med/Hard` or `Last ball`)** | Above + Cut `°`, `±cm` spread, position-aware Run-Out % (`ⓘ`: *"Chance to pot every ball in this plan, allowing for where the cue ball really stops. Assumes you play every ball."*), paired **`Make` + `Position`** badges, problem-ball badge | Hero Result Card (paired difficulty row + tooltip) |
| **Why This Shot? / Next Shape Explanation** | **Collapsed accordion** (`Show why this shot ->`) | Expanded by default inside Plan card | Inline Accordion |
| **Alternative Run-Out Plans (#2, #3...)** | **Collapsed accordion** (`See 2 other routes`) | Visible cards (`Plan 1`, `Plan 2`, `Plan 3`) | Inline Accordion |
| **Spin / Cue-Tip Control** | Hidden behind **`Add Spin (Optional)`** pill -> 4 basic presets (`Auto`, `Stun`, `Follow`, `Draw`) | Full **2D `CueTipSelectorCanvas`** + Squirt/Swerve/Throw metrics | **`ModalBottomSheet`** (Simple) / Expandable Card (Pro) |
| **Planning Horizon & Speed Override** | Defaults to `2-Ball` (Beginner) or `3-Ball` (Casual); full `1-Shot`–`5-Ball` + `Full rack` + `Deep Run-Out` & `Speed` override available in `Shot Options` sheet | Defaults to `3-Ball` (Advanced); `1-Shot`–`5-Ball` + `Full rack` + `Deep Run-Out`, `Speed` override & surface card inside `Shot Options` sheet | **`ModalBottomSheet`** (`Shot Options`) |
| **Run-Out Chance & Safety Success** | One line under the step bar: *"Run-out chance: about 40 %"* (rounded to 5 %, *"under 5 %"* when smaller); a suggested safety reads *"Safety works about 40 %"* | *"Run-out chance 42 %"* on the step bar and the plan card (with `ⓘ`); a safety reads *"Safety works 41 % · legal hit 78 %"* | Step-bar line and card line; each can be switched off in `Defaults` |
| **Simulated Run-Out Rate** | **Hidden** | **Collapsed accordion** (`Simulate Run-Out Rate`) after the plan cards; runs only on request | Inline Accordion (`Pro` only) |
| **Record What I Played** | `Played ›` replaces Next (when chosen in `Defaults`); the `Played` sheet asks *Did it drop?* | Same, and the confirmation adds how far the cue ball stopped from the plan | Step-bar button + **`ModalBottomSheet`** |
| **Cloth Roll (`μr`) & Rail Bounce (`ec`)** | Hidden unless user opens `Table Surface` from `⋮` or `Pro` | **Collapsed accordion** (`Surface: Standard -> Customize μr / ec`) | Inline Accordion (`Pro`) / Sheet |
| **Problem Balls & Breakouts Card** | Plain 1-line warning pill (*"Ball 7 is blocked — plan breakout"*) | Full `ProblemBallsCard` with insurance ball & breakout trigger | Card (`Pro` only) |
| **Ranked One-Shot Geometric Reference** | **Hidden** (redundant with Run-Out Plan for beginners) | **Collapsed accordion** (`All Legal Pots (6)`) | Inline Accordion (`Pro` only) |
| **Raw Vision Telemetry (HSV, Sharpness, Pixel Matrix)** | **Hidden** | **Collapsed accordion** (`Detection Diagnostics`) on Photo Step 2 | Inline Accordion (`Pro` only) |

### Cognitive-Load Budgets ("What Is Too Much Information?")
1. **Above-the-Fold Hero Rule:** On a `360 × 800 dp` phone screen, opening `Plan` MUST show the **Table Canvas** and the **#1 Recommended Shot Card** completely without scrolling.
2. **One Chip Row Cap:** Never display more than **1 horizontal chip strip** directly visible above the table canvas (`Game/Size summary + Mode + Edit Balls + Shot Options` fits in 1 compact action strip).
3. **Three-Metric Card Cap:** In **Simple Mode**, no card may display more than **3 primary data points** (`Ball -> Pocket`, `Speed`, `Confidence %`). Extra decimals go into a collapsed `Details` section.
4. **Two-Badge Cap:** A card header may contain at most **2 status pills/badges** (e.g., `8-Ball` + `Paused`).
5. **No Raw Greek Physics Without Translation:** Never render bare `μr`, `ec`, `φ`, `EV`, `mm`, or `m/s` in **Simple Mode** without a plain-English label and an optional tap `ⓘ` tooltip.

---

### Strict Component Decision Matrix (Tooltip vs. Modal vs. Accordion vs. Dedicated Screen)

| Need | Use This Component | Compose Implementation Rule | Exact Runout Examples | Anti-Pattern (Never Do) |
|---|---|---|---|---|
| **Short definition (< 25 words) of an icon or pool/physics term** | **Tap Tooltip (`ⓘ`)** | `TooltipBox` + `RichTooltip` triggered by explicit tap (`48×48dp` target), dismissed on outside tap. **Never hover.** No action buttons inside. | `90° Stun`, `30° Follow`, `Heat Zone`, `Landing Cloud`, `Cloth Roll (μr)`, `Rail Bounce (ec)`, `Squirt & Throw`, `Insurance Ball`, `Ball in Hand`. | Multi-paragraph explanations inside a tooltip, or requiring tooltips to understand basic buttons. |
| **Explain what the cue ball does at one point of the planned shot (spin changes, cushion and ball contacts, rest)** | **Path Inspector Callout** (`PathWaypointCallout` inside `PoolTableCanvas`) | A card **anchored to a point on the table**: one title + up to **3 short lines** + **`‹ Back` / `Next ›` / `Close`** buttons, each with a `48 × 48 dp` touch target (the visible pill may be smaller). Opened by tapping a waypoint marker (`>= 24 dp` tap radius) or the `ⓘ Path physics` chip; dismissed by `Close` or by tapping empty cloth. Selection resets when the shot changes. The card never covers its point and is joined to it by a leader line. **Simple:** plain English, no `m/s` / `cm` / `°`. **Pro:** adds `m/s`, `%`, `cm`, `°`. | `Backspin gone`, `Roll begins`, `Contact #7`, `Cushion 1` (speed and english kept), `Cue ball rests`. | Using it for glossary definitions (use the `ⓘ` tap tooltip, which has no buttons), showing more than 3 lines, or opening it while a ball is being dragged. |
| **Quick contextual setup, multi-option picker, or ball tray while keeping table visible** | **Modal Bottom Sheet** | `ModalBottomSheet` (30%–70% height, top drag handle, header divider, `.navigationBarsPadding()`, live-applies changes). | **1.** `Game & Table Setup` (game, 8-ball group, table size, presets)<br>**2.** `Edit Balls Tray` (`0..15` add/remove + clear cue ball)<br>**3.** `Shot & Overlay Options` (horizon, speed override, heat zone, cloud)<br>**4.** `Quick Cue Spin` (Simple mode presets)<br>**5.** `Played` (*Did it drop?* Made / Missed, an optional row of miss reasons, `Move balls on table`, `Take a photo`)<br>**6.** `How does this table play?` (four single-choice rows, a slider and a note). | Deep multi-step wizards, long scrollable forms, or calibration inside a bottom sheet. |
| **High-stakes / destructive confirmation or OS permission rationale** | **Center Alert Dialog** | `AlertDialog` with explicit neutral/destructive button labels (never vague `"OK"`/`"Yes"`). | `Reset Rack?`, `Delete Saved Table Profile?`, `Delete all recorded shots and table notes?`, `Camera Permission Needed` before the live drill guide (*"Runout uses the camera to show the guide over your table. Nothing is saved or sent."*, `Allow camera` / `Not now`) and before Take Photo (*"Runout uses the camera to take a photo of your table. Nothing is saved or sent."*). | Info popups, upsells, or frequent workflow tips. |
| **Optional secondary data, alternative plans, pro tuning, or scannable FAQ items** | **Collapsed Accordion** | Card header (`48dp+` min height) showing **title + current summary value + chevron**, `AnimatedVisibility` expand/collapse. **Collapsed by default.** | `Why This Shot?` (Simple), `Alternative Run-Out Plans`, `Surface Tuning (μr/ec)`, `All Ranked Shots (Pro)`, `Photo Diagnostics (Pro)`, every `RuleEntryCard` on `Rules`, `Walkthrough` stage details. | Nesting accordions inside accordions, or expanding all 20 rule cards at once on load. |
| **Focused multi-step workflow, full-viewport 2D/3D interaction, or sensor tool** | **Dedicated Full-Screen View** | Pushed route (`← Back` TopAppBar, Bottom Nav hidden, `WindowInsets.safeDrawing`). | `First-Run Onboarding`, `Photo Scan 3-Step Wizard`, `Interactive 2D/3D Walkthrough & Tutorial Player`, `Table Calibration & Level`, `Snooker Coach`, `Break-Speed Meter`, `Scorekeeper & Shot Clock`, `Player Profile & Ball Set`, `Drill Guide` (photo and live camera), `My Stats & Training`, `Defaults`. | Embedding a full 3D orbit canvas inside a scrollable tab full of other unrelated tools. |
| **One short job on the table that replaces the step bar while the plan waits (moving balls to where they stopped)** | **Inline Step Banner** | A `Surface` in place of the step bar: one line of instruction, `Cancel` (text) and `Done` (filled), each at least `48 × 48 dp`; Back also cancels; nothing is recorded or re-planned until `Done`. | `Move the balls to where they stopped` | Hiding the table behind a sheet while the player must drag on it, or re-planning on every drag. |
| **One setting with 2–5 exclusive values that should stay visible together** | **Segmented Choice** (or radio rows when the labels are long) | Connected segments each at least `48 dp` high, the longest label on a wider segment so nothing clips at `360 dp`; radio rows are `48 dp` lines. | `Plan length` `1 · 2 · 3 · 5 · Full rack`; `Next button` | A dropdown for five values, or chips that wrap onto a second row. |
| **On/off setting** | **Switch Row** | The title (`titleMedium`) and the switch on one `toggleable` line of at least `48 dp`, a line of explanation (`bodySmall`) below. | `Show run-out chance`, `Show safety success`, `Use my stats in plans`, `Speed advice` | A bare switch without a label, or an explanation that opens only on a tap. |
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
- Every interactive chip, `ⓘ` tooltip icon, `←` / `☰` button, ball toggle pill, and `- / +` stepper **must** satisfy `Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)` (or outer clickable wrapper `>= 48.dp` around a `24.dp`–`32.dp` visual pill).
- Separate adjacent clickable controls by **at least `8 dp`** (`SpaceElement`).
- Primary CTAs (`Continue`, `Take Photo`, `Plan My Run-Out`) sit in the **lower thumb zone** whenever possible and use full-width `52 dp` height `Button`.

### Typography & Clear 4-Tier Header Hierarchy

| Tier | Material 3 Role | Size / Weight | Color | Writing Rule (Plain-English Clarity) |
|---|---|---|---|---|
| **Tier 1 — Screen Title** | `titleLarge` | `22 sp` / SemiBold | `#F1F5F9` (`onBackground`) | Short noun/action (1–3 words max): **`Plan`**, **`Photo Scan`**, **`Rules & FAQ`**. Put the title in `TopAppBar`; don't repeat giant banners inside scroll content. |
| **Tier 2 — Section Header** | `titleMedium` | `16 sp` / SemiBold | `#F1F5F9` (`onBackground`) | Clear task/group name: **`Recommended Shot`**, **`Your Table Setup`**, **`Other Run-Out Routes (2)`**. Maximum 1 optional right-aligned count or action link (`See all`). |
| **Tier 3 — Card Header** | `titleSmall` | `14 sp` / SemiBold | `#F1F5F9` (`onSurface`) | Concise title (`1` line, `maxLines = 1, Ellipsis`). |
| **Tier 4 — Body & Micro Copy** | `bodyMedium` / `bodySmall` / `labelSmall` | `14 sp` (20 sp LH) / `12 sp` / `11 sp` | `#E2E8F0` / `#94A3B8` (`onSurfaceVariant`) | Use active voice (`"Tap a corner handle to adjust"`), max ~55 chars per line where possible. |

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

*Accessibility Rule:* Never convey status by color alone — pair every green/amber/red state with an icon or explicit word (`Good`, `Paused`, `Scratch Risk`).

### Table Rendering (Top-Down Table View)

- **Playing surface = nose rectangle.** The cloth is the rectangle `0..length x 0..width` measured at the cushion noses (`docs/README.md` § Conventions). Balls, lines and heat zones live there; nothing dark is drawn on it.
- **Cushions end at the jaw tips.** Each cushion is a straight strip behind its nose line, six in all (two per long rail, one per short rail). A strip stops at the pocket's jaw tip and its end follows the pocket facing, leaning back toward the hole. Cushions use a slightly darker shade of the cloth colour.
- **Holes sit in the rail band.** Each hole is drawn behind the nose line at the pocket's hole centre and radius, with the dark throat between the facings leading to it. The rail band is 7.5 % of the short canvas side and is widened (the table shrinks to match) on any table where a hole would not fit; the `2:1` canvas aspect is unchanged. Rail diamonds sit on the wood beside the cushions, clear of the holes.
- **Mouth highlight.** The target pocket and selectable pockets are marked by a stroke across the mouth (jaw tip to jaw tip) and a ring on the hole rim, never by a ring on the cloth. A pocket is selected by tapping between its mouth and its hole (24 dp radius, a 48 dp target). Pot lines end at the aim point on the mouth and continue faintly to the hole.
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
SIMPLE MODE (Above the fold = Table + #1 Shot!)   PRO MODE (Same Hero Table + Rich Strategy)
+---------------------------------------+         +---------------------------------------+
| [=] Plan     [Simple|Pro]  [Cam] [:]  |         | [=] Plan     [Simple|Pro]  [Cam] [:]  |
+---------------------------------------+         +---------------------------------------+
| [8-Ball • Solids v]  [Edit Balls (7)] |         | [8-Ball • Solids v] [Edit (7)] [Opts] |
|   (Single compact action strip)       |         |   (Single strip: Game/Balls/Overlays) |
|                                       |         +---------------------------------------+
| +-----------------------------------+ |         | +-----------------------------------+ |
| |        HERO POOL TABLE            | |         | |        HERO POOL TABLE            | |
| |   (Cue -> #3 -> Pocket + Next)    | |         | |  (Heat Zone + Cloud + Aim Chain)  | |
| +-----------------------------------+ |         | +-----------------------------------+ |
|   Drag any ball to adjust             |         |   Drag any ball • Heat Zone: ON       |
|               (12 dp)                 |         |               (12 dp)                 |
| [! Planning Paused card only if       |         | [! Planning Paused card if needed]    |
|    #8/#9/#10/#0 missing or unset]     |         |                                       |
| +-----------------------------------+ |         | +-----------------------------------+ |
| | RECOMMENDED SHOT                  | |         | | PLAN #1 (3-Ball • 74% Runout)     | |
| | #3 into Top-Right Corner          | |         | | 1. #3 -> Foot Left  | Speed 5/10  | |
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
- **Interactive Cue-Ball Sandbox (`CueBallSandboxPanel` + `onTapCueBall`):** Tapping the white cue ball (`#0`) or the Spin control opens a non-blocking sandbox panel (directly below the table in portrait, side-by-side in landscape) that edits the **focused shot**, whatever its number: live 2D spin placement (`CueTipSelectorCanvas` showing the green default marker when overridden), 1-tap spin chips (including `Stop / Roll / Draw at ball`, the tips that give that spin state at the object ball for this shot's distance and speed; a state no tip can give there is shown greyed out), a `0..10` speed `Slider` (half-unit steps), high-scratch preview, and 1-tap **`Reset to Plan Defaults`**. A centre-ball hit is rolling after about half a metre, so a stop shot needs a tip below centre; the chips and labels never imply that centre ball is a stun.
- **Cue-Ball Hit Guide & 3-Level Tightness Heat Zones (`CueBallHitGuide` + `drawLandingCloudOverlay`):** Shot recommendation cards and the playback bar show a live front-view cue-ball contact diagram (`TipOffset`) with Green / Amber / Red tolerance zones clipped cleanly inside the cue ball; table heat zones and 3-tier landing zones center strictly on `nominalLandingPosition` (synced with evolved table physics and trajectory endpoints while displaying optional skewed ensemble mean markers), clip inside playable felt bounds (`playLeft..playLeft+playWidth, playTop..playTop+playHeight`), and carve out spreading angular shadow cones (`ClipOp.Difference`) behind any blocking non-playable or friendly balls.
- **Make Difficulty + Position Difficulty Pairing (`ShotDifficultyPairRow` + `StepPlaybackControlBar`):** Every planned shot displays **Make** probability/tier (`Easy` >= 65%, `Medium` 35%–64%, `Hard` < 35% for potting the current ball) cleanly paired beside **Position** probability/tier (`positionSuccessProbability` from landing-cloud heat coverage, occlusion checks, spin/rail/travel control, and spread, or `Last ball` on terminal shots), with a tap `ⓘ` glossary tooltip clarifying both metrics.
- **Rolling Plan and Step Bar (`StepPlaybackControlBar`, `RollingRunoutPlanner`):** The plan rolls forward one ball at a time. With a 3-shot horizon on a 1–9 rack the first window is balls 1–3; **Next** accepts the focused shot and plans balls 2–4, then 3–5, and so on. The bar reads `[< Prev] Shot k · balls a–b [Next >]` with `[Step | All]` (All draws the whole window from the focused shot) and shows `Make X% Tier • Pos Y% Tier` inline. One short line under the controls shows the run-out chance of the plan on screen, `Run-out chance 42 %` (Simple: `Run-out chance: about 40 %`, rounded to 5 %; a chance that rounds to 0 reads `under 5 %`); when the window stops short of the end of the rack it reads `Next 5 shots: 61 %`, and for a single shot `This shot: 61 %`. Simple's bar therefore shows three numbers (Make, Position and the run-out chance). The line follows the plan on screen, goes while the table is re-planned, and can be turned off in `Defaults`. **Prev** reopens the previous shot. Both buttons stay disabled while the planner is working (no double accept), and Next also while the focused shot cannot be accepted (a miss, a scratch, a cue ball that stops short): the reason is printed under the bar. Under the controls a strip lists the accepted shots with a lock mark, the focused shot and the shots planned after it. A shot whose ball or pocket changed on the last re-plan carries a strong amber **updated** mark; one that kept its ball and pocket but got a different stroke carries a subtle **refined** mark; a shot the player changed reads **edited**, and the focused one offers **`Reset step`** (a 48 dp target) to go back to the planner's choice. After the last ball the bar reads **Rack complete** and Next is disabled. The Pro plan card shows the same line with an `ⓘ`: its figure is the position-aware estimate (it allows for where the cue ball really stops), not the product of the make chances, and it assumes the player plays every ball (the info text says so in two short sentences). The `All Run-Out Plans` cards still show each plan's nominal chance. Moving a ball, changing the game, table, photo or preset plans again from the new start; changing the horizon keeps the accepted shots and plans the window from the focus. Choosing another route from the routes list is not an edit (no `edited` mark); `Reset step` (step bar) and `Reset Defaults` (beside the table) both appear exactly when the focused step is an edit. An edited shot that does not play as set (it misses, scratches or drops another ball) shows a "This shot doesn't work as set" card instead of a recommendation, and the bar gives the reason. A search in progress is abandoned when a newer restart, edit or `clear` makes it pointless, and a planner failure shows one line, "Couldn't plan this table. Move a ball or reset the table.", keeping the previous plan. Percentages: the ranked list and the single-shot card show the `Make` chance of the shot, and the list is still ordered by the planner's score (make, position and control together).
- **Full Rack (`Plan Lookahead`):** The list reads `1-Shot`, `2-Ball`, `3-Ball`, `4-Ball`, `5-Ball`, `Full rack`, `Deep Run-Out`. Full rack plans five shots at once, then adds the rest of the rack one shot at a time; the step strip grows as shots arrive and *"Planning the rest of the rack…"* sits under the strip (Simple, Pro and the fullscreen strip) until the window reaches the end of the rack. Moving a ball or pressing Next never waits for it. Full rack is never the default for any skill level; `Defaults` can make it the starting length.
- **Played and the Update Sheet (`StepPlaybackControlBar`, `TableUpdateSheet`):** With `Defaults` → *Next button* = **Record what I played**, the step bar's Next becomes **`Played ›`** (48 dp, primary tone) with a one-line tip under the bar until it has been used once (*"Played records what really happened so Runout can learn your game."*). It is offered for any shot on screen, also one the plan cannot move on from. It opens a `ModalBottomSheet` titled *"Shot 3 · #3 into Foot Right pocket"*: *Did it drop?* **Made** / **Missed** (each at least 48 dp); after Missed an optional *How? (optional)* row of chips (`Thin`, `Thick`, `Soft`, `Hard`, `Rattled`) on one wrapping row; *Where did the balls stop?* with **`Move balls on table`** (filled) and **`Take a photo`** (outlined, §6), both enabled once Made or Missed is chosen; the text button **`Skip, don't record`** (the same as Next in preview mode, hidden when the shot cannot be accepted); and the text link *"Table feels off? Tell Runout how it plays"*. **Update mode:** a banner (*"Move the balls to where they stopped"*, **Cancel** and **Done**, each at least 48 dp) takes the place of the step bar; a faint dashed ring marks where the plan leaves the cue ball; dragging does not re-plan, and **Done** records the shot and plans again from the real table (the 150 ms re-plan applies only after **Done**). Back or **Cancel** records nothing. The confirmation snackbar reads *"Shot recorded"*; Pro adds how far the cue ball stopped from the plan (*"cue ball 24 cm past the plan"*).
- **Simulated Run-Out Rate (Pro):** The accordion `Simulate Run-Out Rate` sits after the plan cards (not in fullscreen). Its button `Simulate 100 racks` plays the rest of the rack 100 times from the table on screen, in four parallel parts with a fixed seed. While it runs the card reads *"Playing racks: X of 100"* with a progress bar and a 48 dp `Cancel`; the result reads *"Simulated: 38 % ± 5 · most failures at shot 4"* (the `±` is the binomial standard error in points) with *"Assumes you play every ball. Shot 1 is the shot on the table now."* Any change of table, rules, player or mode, and `Cancel`, stops it and forgets the result. It can take up to a minute on a phone.
- **How Does This Table Play? (`TableFeedbackSheet`):** A `ModalBottomSheet` opened from the Plan `⋮` menu, the Played sheet's text link, and **Feedback** on a saved table (not on the sample tables). Four single-choice rows: `Speed` Slow / Normal / Fast, `Pockets` Generous / Normal / Tight, `Rails` Dead / Normal / Lively, `Hard shots` Stay on / Sometimes jump (each option at least 48 dp). A speed slider (3 to 10 in half units, *"From about speed 8"*) appears only for Sometimes jump. An optional note of up to 200 characters shows an `n/200` counter, and **Save** is a 52 dp button. With no saved table in use the sheet starts with *"Name this table, e.g. Club table 3"* and Save stays disabled until it is named. Pro shows the numbers each answer leads to under its row (rolling resistance, cushion restitution, the pocket cut with its corner mouth in mm, the jump limit); a table measured with the calibration drills says its speed and rails stay as measured. The answers are estimates: they apply to the table in use at once, and the plan starts again from it. Saving while the balls are being moved after a shot is refused (*"Finish moving the balls first"*); the confirmation reads *"Table notes saved"*.
- **Interactive Pocket Switching (`PocketSelectorStrip` + canvas tap):** Tap any highlighted pocket directly on the table or use the `Auto Pocket` / pocket strip to test alternate routes for the focused shot; the rest of the plan re-fits to the pocket chosen. Shot options (speed) and the alternative routes list also act on the focused shot.
- **No Direct Pot Card (`FallbackAdviceCard`, `FallbackShotAdvisor`):** When the legal ball has no direct pot and the rack is not complete, one card takes the place of the recommended shot (the Planning Paused card is not used: "no pot" is not a setup problem). Title names the kind and the balls (`Combination: #2 into #3 -> Foot Right`, `Kick: one cushion to #1`, `Safety: hit #1, leave no pot`), then one plain-English sentence and three data points: Speed (word and `/10`), Spin, and the chance of the stated outcome (`Make`, `Legal hit`, `No pot left`, or for a safety `Safety works X %`: Simple rounds to 5 %, Pro adds `legal hit Y %`; `Defaults` → *Show safety success* turns the safety figure off, and a safety with no samples keeps `No pot left`). Pro mode adds one line of numbers (the chance to one decimal, the tip offsets, the kick's cushion point or the safety's cue-ball rest). The table draws the cue ball's path with a ghost ball at contact, each object ball's leg in its own colour, and a ring at a kick's cushion point; the step bar and the fullscreen table show the title and the chance. Existing card tokens only (14 dp corners, `RunoutSpacing.Margin`, primary outline). When the only direct pot is a long shot (make chance under 20 %, the advisor's floor) and the step is not edited, the same card appears beside the planned shot, titled "A Safer Option", directly under the shot card; the table keeps drawing the planned shot.
- **Speed advice (`SpeedAdvice`):** with `Defaults` → *Speed advice* on, and when the saved table in use has a clear speed tendency in the recorded shots (at least 8 shots, at least 8 % off the plan), the shot card adds one line under the speed readout: Simple *"Play this a touch softer: about speed 4.5 (your shots run long on this table)"* (or harder, or short); Pro `Play speed 4.5 (plan 5 · your strokes run +15 % here, 12 shots)`. It is part of the Speed data point, so Simple keeps three numbers. The planned stroke, the path inspector and the cue sandbox keep the plan's own speed. No line on an unsaved table or for another table's tendency.
- **Cue-Ball Path Inspector (`PathWaypointCallout` + markers in `PoolTableCanvas`):** The planned cue-ball line carries small tappable markers at every point where something changes: the draw to stun to forward-roll transitions before contact, the object-ball contact (arrival spin, speed handed to the object ball, spin the cue ball keeps), the slide ending after contact, each cushion (speed and english before and after), other-ball contacts, a scratch, and the final rest. Tapping a marker (or the `ⓘ Path physics` chip) opens one anchored callout with `‹ Back` / `Next ›` to walk the whole shot in path order and `Close`; tapping empty cloth also dismisses it. Tap priority is cue ball, then waypoint, then pocket. It follows the focused step in Step mode, step 1 in All mode, the sandbox tip and speed, and works in `FullscreenTableScreen`. Wording follows the display mode: **Simple** uses plain English without units (*"Backspin has worn off here. From this point the ball only slides."*); **Pro** adds `m/s`, `%`, `cm` and `°`. After a cushion the callout states the model's assumption (natural roll), because the simulation does not track draw or follow past the first contact.
- **Fullscreen Landscape Table (`FullscreenTableScreen`):** Entered via the TopAppBar/strip `Fullscreen` action, the small fullscreen button next to the table's `−  1.0x  +` zoom pill (same size as `−` / `+`, labelled "Enter fullscreen" / "Exit fullscreen" for accessibility, and drawn only where a screen supplies the action; the pill stays see-through) or wide-landscape rotation (`maxWidth > maxHeight && maxWidth >= 560.dp`); maximizes the `2:1` table alongside the top pocket HUD, floating `[< Prev] / [Next >]` playback bar with the same rolling-plan behaviour as the Plan screen, and `92 dp` vertical right action rail (`Exit`, `Mode`, `Balls`, `Spin`, `Game`, `Options`, `Scan`). Rotating mid-plan keeps the plan state.

### C. `Learn` & `Rules`
- **`Learn`:** Top secondary `TabRow` with **`Walkthroughs`**, **`Tutorials`**, **`Drills`**. Tapping any card pushes a **Dedicated Full-Screen Player** (hidden bottom nav) featuring clean `Phase 1 (Text + Diagrams)` / `Phase 2 (3D Orbit + Frame Scrubber)` toggle and **`Try on Table Planner`** button. Phase 2 replays the shot as the simulation computes it, in real time: `Play` / `Pause` with `1×`, `2×` and `4×` chips (default `1×`), a `Next event >` button that jumps to the next contact, cushion, pocket drop, slide end or stop, the linear 0–100 % scrubber, and a one-line simulation outcome under the controls. All controls are at least 48 dp tall and scroll horizontally rather than clip. Each drill card offers **`Load Drill on Table`** and **`Set up with camera`** (the Drill Guide, §9.D); a drill the training plan suggests is marked *"Suggested for you"* and scrolled into view.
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

Opened from the side menu (`Match & Practice Tools`) and from the Home `Your training plan` card. Everything is worked out in memory from the 300 most recent recorded shots; nothing is stored. Shots are recorded with `Played ›` (§9.B).

```
SIMPLE                                  PRO (adds these cards below the same ones)
+-----------------------------------+   +-----------------------------------+
| <-  My Stats & Training           |   | Shot types                        |
| [All tables] [Club table 3]       |   |  Shot  Tried  Made  Expected  Flag|
|                                   |   |  (Weak / Strong from 8 shots)     |
| Your numbers                      |   |                                   |
|  62 %      70 %      In words     |   | Speed bands                       |
|  Shots     Cue ball  Your speed   |   |  Soft / Medium / Firm / Power     |
|  made      where planned          |   |  "Most accurate up to speed N."   |
|  Based on 12 shots                |   |                                   |
|                                   |   | Your aim error                    |
| Last miss    [Practise this shot] |   |  in degrees with its 90 % range,  |
| Training plan (up to 3 drills)    |   |  or "Needs 20 shots (you have N)."|
|   reason line            [Start]  |   |                                   |
| > More advice                     |   | Speed on each table               |
+-----------------------------------+   +-----------------------------------+
```

- **Table chips** (`All tables` and one per saved table) appear only when tables are saved. *"Based on N shots"* shows under 20 shots. The `Cue ball where planned` tile reads `–` with a hint until a shot has been updated with the table after it.
- **Last miss** names the shot type and opens the Drill Guide on that shot's layout and aim (**Practise this shot**). **Training plan** lists up to three drills with a reason line each; **Start** opens `Learn` → `Drills` with that drill marked *"Suggested for you"*. With fewer than 8 recorded shots the card says how many more are needed; with enough shots and no weakness it says nothing stands out yet. In Simple the further tips sit in the collapsed `More advice` accordion; in Pro they are the card `What your shots say`.
- **Empty state:** *"Record shots with Played on the Plan screen to see your stats."* with a line on how to turn Played on.
- **Plans line:** one short line says whether plans use the player's own aim and speed (*"Your plans use your own aim and speed from these shots."*) or the setup answers (pointing to `Defaults` → *Use my stats in plans*).

### F. `Defaults` (pushed route)

Opened from the side menu (`Settings & Help`, above `Replay Welcome Tour`). A plain list of rows, one control per row, each with a title (`titleMedium`), one line of explanation (`bodySmall`) and the control; rows are separated by `24 dp`, with no dividers.

- **Plan length:** a segmented choice `1 · 2 · 3 · 5 · Full rack`, each segment at least 48 dp high, `Full rack` on a wider segment so it does not clip at 384 dp. It sets the starting plan length; unset, the skill level picks `2-Ball` for beginners and `3-Ball` otherwise. The `Shot Options` sheet still changes it for the current session only.
- **Next button:** two radio rows, `Preview the plan` and `Record what I played`.
- **Show run-out chance** and **Show safety success:** switch rows (title and switch on one 48 dp toggleable line, explanation below), both on by default.
- **Use my stats in plans:** a switch row, off by default and disabled with *"Record 20 shots to use this"* until the player's aim can be fitted. With 20 or more readable shots, opening `Defaults` works the fit out (in Simple and Pro alike) and the row reads *"Working out your accuracy…"*, disabled, until it lands; on, it reads *"Using your aim from N shots"*, and it can always be turned off. **Speed advice:** a switch row, on by default.
- **Your shot history:** an outlined button `Delete my shot history …` opens the dialog *"Delete all recorded shots and table notes?"* (`Delete` / `Keep`); the confirmation reads *"Shot history deleted"*.

## 10. UX Acceptance Checklist

The core shell, edge-to-edge layout, real photo entry, `Simple` / `Pro` planner disclosure, welcome tour, and secondary screens described above are implemented in `composeApp/`. Every UI change must satisfy the 12 checks below:
1. Content renders cleanly below status bar, camera cutouts, and above gesture bar (`WindowInsets.safeDrawing`).
2. `Plan` shows both the Pool Table canvas and #1 Shot Recommendation without scrolling on `360 × 800 dp` phones.
3. Every interactive control meets `>= 48 × 48 dp` touch target with `>= 8 dp` gap.
4. Spatial hierarchy follows `24 dp` section gap vs. `8 dp` header-to-content gap (`3:1` Gestalt ratio).
5. Zero unnecessary `HorizontalDivider` lines between bordered cards or directly under headers.
6. Every screen uses **at most 1 visible horizontal chip row** outside a Bottom Sheet.
7. Simple Mode cards show **<= 3 primary metrics** with plain-English wording (no unexplained `μr`, `ec`, `EV`, `φ`).
8. All `ⓘ` tooltips open on tap (`TooltipBox`), dismiss on outside tap, and stay under ~25 words.
9. Real `Take Photo` and `Import from Gallery` are reachable within **1 tap** from `Home` and `Plan`.
10. Photo Step 3 + `Plan` obey `PlanningReadinessValidator` (pause when `#8`/`#9`/`#10`/`#0` missing or 8-Ball group unset).
11. `Reset Rack` or discarding unsaved work requires confirmation (and/or Undo) and never fires accidentally.
12. All `commonMain` Compose primitives compile for both Android and iOS targets cleanly.
