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
|   [Info]    What's New                       |
|   [Info]    About & Legal                    |
+----------------------------------------------+
```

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

Opened from **Take a photo** on the `Played` sheet (§9.B); the app bar reads `Update the Table`. The same screen runs in two steps, `Step 1 of 2` **Choose a Table Photo** and `Step 2 of 2` **Check the table**, with no game or group step and no cloth card. The detected balls are matched to the balls the table is expected to hold, so each keeps the number it has on the table, also two balls of one colour family; a ball that moved further than expected, or whose colour disagrees, carries the amber **Review** badge. Each expected ball the photo did not show gets *"Ball #n: Not found — still on the table?"* (or *"Cue ball: …"*) with the chips **Keep at last position**, **It was potted** and **Off the table** (each at least 48 dp, wrapping on a narrow screen). **Off the table** removes the ball like **It was potted**; the two answers differ only in what the foul check fills in (§9.B, Recording a Foul and Ball in Hand). **Use this table** stays disabled until every one is answered, then continues exactly like **Done** after dragging the balls. Back, a tab or the drawer cancels the update and records nothing. A photo of the same size as the last accepted scan starts with that scan's corners (kept in memory only).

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

---

## 7. Progressive Disclosure System: Simple vs. Pro & Component Matrix

### Simple vs. Pro Mode Feature Allocation

| Feature / Control | **Simple Mode** *(Beginner & Casual Default)* | **Pro Mode** *(Toggle / Advanced Default)* | Container Pattern |
|---|---|---|---|
| **Pool Table Canvas & Aim Lines** | **Always Hero #1** (above the fold) | **Always Hero #1** + Landing Cloud + Heat Zone overlays | Main Canvas |
| **Game, Group & Table Size** | Single summary pill row (`8-Ball • Solids • 9-ft` — tap to change) | Same compact pill row (saves vertical space!) | **`ModalBottomSheet`** (`Game & Table Setup`) |
| **Add / Remove / Reset Balls (`0..15`)** | **`Edit Balls`** button below table (shows count badge) | **`Edit Balls`** button below table | **`ModalBottomSheet`** (`Edit Balls Tray`) |
| **#1 Shot Advice Card** | Plain English: Target ball -> Pocket, `Speed` word + `1..10`, paired **`Make` % (`Easy/Med/Hard`)** + **`Position` % (`Easy/Med/Hard` or `Last ball`)** | Above + Cut `°`, `±cm` spread, position-aware Run-Out % (`ⓘ`: *"Chance to pot every ball in this plan, allowing for where the cue ball really stops. Assumes you play every ball."*), paired **`Make` + `Position`** badges, problem-ball badge | Hero Result Card (paired difficulty row + tooltip) |
| **If It Misses (Miss Line)** | Shown only when a miss would most likely be a foul, or when the player edited the shot: *"If it misses: foul, ball in hand"* / *"If it misses: legal"* (no number) | Always, with the foul share: *"If it misses: foul 62 % · no cushion"* / *"If it misses: legal (foul 12 %)"* | One line under the `Make` / `Position` pair, §9.B (Fouls on the Plan) |
| **Why This Shot? / Next Shape Explanation** | **Collapsed accordion** (`Show why this shot ->`) | Expanded by default inside Plan card | Inline Accordion |
| **Alternative Run-Out Plans (#2, #3...)** | **Collapsed accordion** (`See 2 other routes`) | Visible cards (`Plan 1`, `Plan 2`, `Plan 3`) | Inline Accordion |
| **Spin / Cue-Tip Control** | Hidden behind **`Add Spin (Optional)`** pill -> 4 basic presets (`Auto`, `Stun`, `Follow`, `Draw`) | Full **2D `CueTipSelectorCanvas`** + Squirt/Swerve/Throw metrics | **`ModalBottomSheet`** (Simple) / Expandable Card (Pro) |
| **Planning Horizon & Speed Override** | Defaults to `2-Ball` (Beginner) or `3-Ball` (Casual); full `1-Shot`–`5-Ball` + `Full rack` + `Deep Run-Out` & `Speed` override available in `Shot Options` sheet | Defaults to `3-Ball` (Advanced); `1-Shot`–`5-Ball` + `Full rack` + `Deep Run-Out`, `Speed` override & surface card inside `Shot Options` sheet | **`ModalBottomSheet`** (`Shot Options`) |
| **Run-Out Chance & Safety Success** | One line under the step bar: *"Run-out chance: about 40 %"* (rounded to 5 %, *"under 5 %"* when smaller); a suggested safety reads *"Safety works about 40 %"* | *"Run-out chance 42 %"* on the step bar and the plan card (with `ⓘ`); a safety reads *"Safety works 41 % · legal hit 78 %"* | Step-bar line and card line; each can be switched off in `Defaults` |
| **Simulated Run-Out Rate** | **Hidden** | **Collapsed accordion** (`Simulate Run-Out Rate`) after the plan cards; runs only on request | Inline Accordion (`Pro` only) |
| **Choose Where the Cue Ball Stops** | Drag the focused shot's stop ring; the card answers in one sentence (*"To stop here: a touch softer with a little more draw (speed 6.25), off the right long cushion, then the foot cushion. Lands about 4 cm away."*) and compares the next ball in words | Same drag; the card adds speed in m/s, tip offsets, the change from the plan in units, the next ball in numbers and up to **3 ways to get there**, each tappable | Canvas handle + a block in the shot card + one step-bar line (`Your stop` sheet from **Details**), §9.B |
| **Record What I Played** | `Played ›` replaces Next (when chosen in `Defaults`); the `Played` sheet asks *Did it drop?* and *Was it a foul?* (filled in from the table where it can be known); a foul ends the run with ball in hand to the opponent | Same, and the confirmation adds how far the cue ball stopped from the plan; after a foul, the snackbar and the Ball in Hand card name the foul | Step-bar button + **`ModalBottomSheet`** + Ball in Hand card, §9.B |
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
| **Name what an icon-only button, a chip or an abbreviated control does** | **Hold Hint (plain tooltip)** | `TooltipBox` + `PlainTooltip` (`HoldHint` in `ui/HoldHints.kt`), shown by a long press, one short line from the copy table in §8 (Hold for Details). A tap does nothing extra; a long press on a ball or on the table stays a table gesture. | `Step` / `All`, the zoom `−` / `+`, `Head L`, the camera icon, the `ⓘ Path physics` chip, the path inspector's `X`. | Putting the only explanation of a control in a hold hint, a second line, or a hint on a text button that already says what it does. |
| **Explain what the cue ball does at one point of the planned shot (spin changes, cushion and ball contacts, rest)** | **Path Inspector Callout** (`PathWaypointCallout` inside `PoolTableCanvas`) | A card **anchored to a point on the table**: one title + up to **3 short lines** + the text buttons **`‹ Back`** and **`Next ›`** and an **`X`** (accessible name *Close*) at the title's right end, each with a `48 × 48 dp` touch target (the visible pill may be smaller; the `X` is two `2 dp` strokes in a `20 dp` box, drawn like the other icons). Opened by tapping a waypoint marker (`>= 24 dp` tap radius) or the `ⓘ Path physics` chip; dismissed by the `X` or by tapping empty cloth. Selection resets when the shot changes. The card never covers its point and is joined to it by a leader line. **Simple:** plain English, no `m/s` / `cm` / `°`. **Pro:** adds `m/s`, `%`, `cm`, `°`. | `Backspin gone`, `Roll begins`, `Contact #7`, `Cushion 1` (speed and english kept), `Cue ball rests`. | Using it for glossary definitions (use the `ⓘ` tap tooltip, which has no buttons), showing more than 3 lines, or opening it while a ball is being dragged. |
| **Quick contextual setup, multi-option picker, or ball tray while keeping table visible** | **Modal Bottom Sheet** | `ModalBottomSheet` (30%–70% height, top drag handle, header divider, `.navigationBarsPadding()`, live-applies changes). | **1.** `Game & Table Setup` (game, 8-ball group, table size, presets)<br>**2.** `Edit Balls Tray` (`0..15` add/remove + clear cue ball)<br>**3.** `Shot & Overlay Options` (horizon, speed override, heat zone, cloud)<br>**4.** `Quick Cue Spin` (Simple mode presets)<br>**5.** `Played` (*Did it drop?* Made / Missed, an optional row of miss reasons, the *Was it a foul?* row, `Move balls on table`, `Take a photo`; it opens again with the foul row alone when the table shows a foul, §9.B)<br>**6.** `How does this table play?` (four single-choice rows, a slider and a note)<br>**7.** `Your stop` (the result of choosing where the cue ball stops, from **Details** on the step bar, §9.B). | Deep multi-step wizards, long scrollable forms, or calibration inside a bottom sheet. |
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
| Size | The `48 × 48 dp` target does not change; the tooltip is drawn above or below the control, clear of the finger. |

**Copy: top bar and switches.**

| Control | Line |
|---|---|
| `☰` menu (top-level screens) | *Open the side menu* |
| `←` back (pushed screens, the legal notice) | *Go back to the previous screen* |
| Fullscreen icon (Plan), `Fullscreen` chip, zoom pill's fullscreen button | *Show the table full screen* |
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
| `Reset Defaults` chip, `Reset` chip (fullscreen) | *Put spin and speed back to the plan's choice* |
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

- **Playing surface = nose rectangle plus the mouths.** The nose rectangle `0..length x 0..width` (`docs/README.md` § Conventions) is where balls, lines and heat zones are measured. The cloth also runs on into each pocket's mouth, between the jaw tips and along the facings, up to the fall edge. A hole is dark and lies only past the fall edge, off the cloth. The only line on the cloth side is a thin, slightly darker edge line along the fall edge; nothing else dark is drawn on the cloth.
- **Margin round the rails.** The inline Plan table and the fullscreen table leave a free margin of `24 dp` outside the rails on every side (`TABLE_MARGIN`), so the `ⓘ Path physics` chip can be dragged off the cloth. The margin is cut back where the screen is narrow: the table may lose at most `10 %` of its size to it, so the inline canvas takes `5 %` of its width on each side (`15 dp` on a `360 dp` phone, where the canvas is `304 dp` wide) and the fullscreen canvas `5 %` of its shorter side. The margin is empty: only the chip and the zoom control may sit in it. The drill guide and the photo views have no margin.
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
- **Interactive Cue-Ball Sandbox (`CueBallSandboxPanel` + `onTapCueBall`):** Tapping the white cue ball (`#0`) or the Spin control opens a non-blocking sandbox panel (directly below the table in portrait, side-by-side in landscape) that edits the **focused shot**, whatever its number: live 2D spin placement (`CueTipSelectorCanvas` showing the green default marker when overridden), 1-tap spin chips (including `Stop / Roll / Draw at ball`, the tips that give that spin state at the object ball for this shot's distance and speed; a state no tip can give there is shown greyed out), the speed read-out with the shared `−` / `+` stepper (`Softer` / `Harder`) and a `0..10` speed slider in quarter-unit steps with its value magnifier (§8, Steppers and Sliders), high-scratch preview, and 1-tap **`Reset to Plan Defaults`**. A centre-ball hit is rolling after about half a metre, so a stop shot needs a tip below centre; the chips and labels never imply that centre ball is a stun.
- **Cue-Ball Hit Guide & 3-Level Tightness Heat Zones (`CueBallHitGuide` + `drawLandingCloudOverlay`):** Shot recommendation cards and the playback bar show a live front-view cue-ball contact diagram (`TipOffset`) with Green / Amber / Red tolerance zones clipped cleanly inside the cue ball; table heat zones and 3-tier landing zones center strictly on `nominalLandingPosition` (synced with evolved table physics and trajectory endpoints while displaying optional skewed ensemble mean markers), clip inside playable felt bounds (`playLeft..playLeft+playWidth, playTop..playTop+playHeight`), and carve out spreading angular shadow cones (`ClipOp.Difference`) behind any blocking non-playable or friendly balls.
- **Make Difficulty + Position Difficulty Pairing (`ShotDifficultyPairRow` + `StepPlaybackControlBar`):** Every planned shot displays **Make** probability/tier (`Easy` >= 65%, `Medium` 35%–64%, `Hard` < 35% for potting the current ball) cleanly paired beside **Position** probability/tier (`positionSuccessProbability` from landing-cloud heat coverage, occlusion checks, spin/rail/travel control, and spread, or `Last ball` on terminal shots), with a tap `ⓘ` glossary tooltip clarifying both metrics.
- **Rolling Plan and Step Bar (`StepPlaybackControlBar`, `RollingRunoutPlanner`):** The plan rolls forward one ball at a time. With a 3-shot horizon on a 1–9 rack the first window is balls 1–3; **Next** accepts the focused shot and plans balls 2–4, then 3–5, and so on. The bar reads `[< Prev] Shot k · balls a–b [Next >]` with `[Step | All]` (All draws the whole window from the focused shot) and shows `Make X% Tier • Pos Y% Tier` inline. One short line under the controls shows the run-out chance of the plan on screen, `Run-out chance 42 %` (Simple: `Run-out chance: about 40 %`, rounded to 5 %; a chance that rounds to 0 reads `under 5 %`); when the window stops short of the end of the rack it reads `Next 5 shots: 61 %`, and for a single shot `This shot: 61 %`. Simple's bar therefore shows three numbers (Make, Position and the run-out chance). The line follows the plan on screen, goes while the table is re-planned, and can be turned off in `Defaults`. **Prev** reopens the previous shot. Both buttons stay disabled while the planner is working (no double accept), and Next also while the focused shot cannot be accepted (a miss, a scratch, a cue ball that stops short): the reason is printed under the bar. Under the controls a strip lists the accepted shots with a lock mark, the focused shot and the shots planned after it. A shot whose ball or pocket changed on the last re-plan carries a strong amber **updated** mark; one that kept its ball and pocket but got a different stroke carries a subtle **refined** mark; a shot the player changed reads **edited**, and the focused one offers **`Reset step`** (a 48 dp target) to go back to the planner's choice. After the last ball the bar reads **Rack complete** and Next is disabled. The Pro plan card shows the same line with an `ⓘ`: its figure is the position-aware estimate (it allows for where the cue ball really stops), not the product of the make chances, and it assumes the player plays every ball (the info text says so in two short sentences). The `All Run-Out Plans` cards still show each plan's nominal chance. Moving a ball, changing the game, table, photo or preset plans again from the new start; changing the horizon keeps the accepted shots and plans the window from the focus. Choosing another route from the routes list is not an edit (no `edited` mark); `Reset step` (step bar) and `Reset Defaults` (beside the table) both appear exactly when the focused step is an edit. An edited shot that does not play as set (it misses, scratches or drops another ball) shows a "This shot doesn't work as set" card instead of a recommendation, and the bar gives the reason; when what it does is a foul (too soft to reach a cushion, the cue ball stopping short or going in), the card and the reason name the foul (Fouls on the Plan, below). A search in progress is abandoned when a newer restart, edit or `clear` makes it pointless, and a planner failure shows one line, "Couldn't plan this table. Move a ball or reset the table.", keeping the previous plan. Percentages: the ranked list and the single-shot card show the `Make` chance of the shot, and the list is still ordered by the planner's score (make, position and control together).
- **Full Rack (`Plan Lookahead`):** The list reads `1-Shot`, `2-Ball`, `3-Ball`, `4-Ball`, `5-Ball`, `Full rack`, `Deep Run-Out`. Full rack plans five shots at once, then adds the rest of the rack one shot at a time; the step strip grows as shots arrive and *"Planning the rest of the rack…"* sits under the strip (Simple, Pro and the fullscreen strip) until the window reaches the end of the rack. Moving a ball or pressing Next never waits for it. Full rack is never the default for any skill level; `Defaults` can make it the starting length.
- **Played and the Update Sheet (`StepPlaybackControlBar`, `TableUpdateSheet`):** With `Defaults` → *Next button* = **Record what I played**, the step bar's Next becomes **`Played ›`** (48 dp, primary tone) with a one-line tip under the bar until it has been used once (*"Played records what really happened so Runout can learn your game."*). It is offered for any shot on screen, also one the plan cannot move on from. It opens a `ModalBottomSheet` titled *"Shot 3 · #3 into Foot Right pocket"*: *Did it drop?* **Made** / **Missed** (each at least 48 dp); after Missed an optional *How? (optional)* row of chips (`Thin`, `Thick`, `Soft`, `Hard`, `Rattled`) on one wrapping row; after Made or Missed the *Was it a foul?* row (Recording a Foul and Ball in Hand, below); *Where did the balls stop?* with **`Move balls on table`** (filled) and **`Take a photo`** (outlined, §6), both enabled once Made or Missed is chosen; the text button **`Skip, don't record`** (the same as Next in preview mode, hidden when the shot cannot be accepted); and the text link *"Table feels off? Tell Runout how it plays"*. **Update mode:** a banner (*"Move the balls to where they stopped"*, **Cancel** and **Done**, each at least 48 dp) takes the place of the step bar; a faint dashed ring marks where the plan leaves the cue ball; dragging does not re-plan, and **Done** records the shot and plans again from the real table (the 150 ms re-plan applies only after **Done**). When the table shows a foul the player has not chosen, **Done** first opens the foul check, and a recorded foul ends the run instead of planning again (Recording a Foul and Ball in Hand, below). Back or **Cancel** records nothing. The confirmation snackbar reads *"Shot recorded"*; Pro adds how far the cue ball stopped from the plan (*"cue ball 24 cm past the plan"*).
- **Simulated Run-Out Rate (Pro):** The accordion `Simulate Run-Out Rate` sits after the plan cards (not in fullscreen). Its button `Simulate 100 racks` plays the rest of the rack 100 times from the table on screen, in four parallel parts with a fixed seed. While it runs the card reads *"Playing racks: X of 100"* with a progress bar and a 48 dp `Cancel`; the result reads *"Simulated: 38 % ± 5 · most failures at shot 4"* (the `±` is the binomial standard error in points) with *"Assumes you play every ball. Shot 1 is the shot on the table now."* Any change of table, rules, player or mode, and `Cancel`, stops it and forgets the result. It can take up to a minute on a phone.
- **How Does This Table Play? (`TableFeedbackSheet`):** A `ModalBottomSheet` opened from the Plan `⋮` menu, the Played sheet's text link, and **Feedback** on a saved table (not on the sample tables). Four single-choice rows: `Speed` Slow / Normal / Fast, `Pockets` Generous / Normal / Tight, `Rails` Dead / Normal / Lively, `Hard shots` Stay on / Sometimes jump (each option at least 48 dp). A speed slider (3 to 10 in quarter units, *"From about speed 8"* above it, the bubble `Speed 8` while dragged, §8 Steppers and Sliders) appears only for Sometimes jump. An optional note of up to 200 characters shows an `n/200` counter, and **Save** is a 52 dp button. With no saved table in use the sheet starts with *"Name this table, e.g. Club table 3"* and Save stays disabled until it is named. Pro shows the numbers each answer leads to under its row (rolling resistance, cushion restitution, the pocket cut with its corner mouth in mm, the jump limit); a table measured with the calibration drills says its speed and rails stay as measured. The answers are estimates: they apply to the table in use at once, and the plan starts again from it. Saving while the balls are being moved after a shot is refused (*"Finish moving the balls first"*); the confirmation reads *"Table notes saved"*.
- **Interactive Pocket Switching (`PocketSelectorStrip` + canvas tap):** Tap any highlighted pocket directly on the table or use the `Auto Pocket` / pocket strip to test alternate routes for the focused shot; the rest of the plan re-fits to the pocket chosen. Shot options (speed) and the alternative routes list also act on the focused shot.
- **No Direct Pot Card (`FallbackAdviceCard`, `FallbackShotAdvisor`):** When the legal ball has no direct pot and the rack is not complete, one card takes the place of the recommended shot (the Planning Paused card is not used: "no pot" is not a setup problem). Title names the kind and the balls (`Combination: #2 into #3 -> Foot Right`, `Kick: one cushion to #1`, `Safety: hit #1, leave no pot`), then one plain-English sentence and three data points: Speed (word and `/10`), Spin, and the chance of the stated outcome (`Make`, `Legal hit`, `No pot left`, or for a safety `Safety works X %`: Simple rounds to 5 %, Pro adds `legal hit Y %`; `Defaults` → *Show safety success* turns the safety figure off, and a safety with no samples keeps `No pot left`). Pro mode adds one line of numbers (the chance to one decimal, the tip offsets, the kick's cushion point or the safety's cue-ball rest). The table draws the cue ball's path with a ghost ball at contact, each object ball's leg in its own colour, and a ring at a kick's cushion point; the step bar and the fullscreen table show the title and the chance. Existing card tokens only (14 dp corners, `RunoutSpacing.Margin`, primary outline). When the only direct pot is a long shot (make chance under 20 %, the advisor's floor) and the step is not edited, the same card appears beside the planned shot, titled "A Safer Option", directly under the shot card; the table keeps drawing the planned shot.
- **Speed advice (`SpeedAdvice`):** with `Defaults` → *Speed advice* on, and when the saved table in use has a clear speed tendency in the recorded shots (at least 8 shots, at least 8 % off the plan), the shot card adds one line under the speed readout: Simple *"Play this a touch softer: about speed 4.5 (your shots run long on this table)"* (or harder, or short); Pro `Play speed 4.5 (plan 5 · your strokes run +15 % here, 12 shots)`. It is part of the Speed data point, so Simple keeps three numbers. The planned stroke, the path inspector and the cue sandbox keep the plan's own speed. No line on an unsaved table or for another table's tendency.
- **Cue-Ball Path Inspector (`PathWaypointCallout` + markers in `PoolTableCanvas`):** The planned cue-ball line carries small tappable markers at every point where something changes: the draw to stun to forward-roll transitions before contact, the object-ball contact (arrival spin, speed handed to the object ball, spin the cue ball keeps), the slide ending after contact, each cushion (speed and english before and after), other-ball contacts, a scratch, and the final rest. Tapping a marker (or the `ⓘ Path physics` chip) opens one anchored callout with `‹ Back` / `Next ›` to walk the whole shot in path order and an `X` (named *Close*) to close it; tapping empty cloth also dismisses it. Tap priority is cue ball, then waypoint, then pocket; the rest marker of the focused shot is also the stop handle, with a `48 dp` target (Choosing Where the Cue Ball Stops, below). It follows the focused step in Step mode, step 1 in All mode, the sandbox tip and speed, and works in `FullscreenTableScreen`. The `ⓘ Path physics` chip can be dragged to another spot of the canvas, the margin round the rails included (Table Rendering, §8), so it can sit off the cloth and never hides a ball; it keeps its place across restarts, rotation and fullscreen (the place is a pair of fractions of the canvas, so a place saved before the margin existed still shows the chip inside the canvas); a tap still opens the inspector, and an accessibility action, *Move to the other corner*, moves it without a drag. Wording follows the display mode: **Simple** uses plain English without units (*"Backspin has worn off here. From this point the ball only slides."*); **Pro** adds `m/s`, `%`, `cm` and `°`. After a cushion the callout states the model's assumption (natural roll), because the simulation does not track draw or follow past the first contact.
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
- **Working:** the line under the step bar reads *"Working it out…"* (it takes the run-out line's place, which already goes while the table is planned) and the shot card shows the same line in its result block. `Prev`, `Next` and `Played ›` are disabled, as for any re-plan. The handle stays draggable: a new drag cancels the search, and only the last release counts.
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

**Step-bar line and the `Your stop` sheet.** The step bar repeats the result in one line under the run-out line (`bodySmall`, one line with ellipsis, a polite live region), inline and fullscreen alike, so the result never depends on the shot card being on screen:

| State | Simple | Pro | Action |
|---|---|---|---|
| Working | *"Working it out…"* | *"Working it out…"* | none |
| Reached | *"Stops about 4 cm from your spot"* (*"Stops right on your spot"* under 2 cm) | *"Stops 4 cm from your spot · 2 cushions"* (*"no cushion"*, *"1 cushion"*) | **Details** (text button, `48 dp` target) |
| Not reached | *"No stroke stops there. Closest: 18 cm short."* (up to two lines) | same | none |
| Search failed | *"Couldn't work out a stroke for that spot. The plan is unchanged."* | same | none |

In Simple this line is the only figure added to the bar, and only after the player's own drag. **Details** opens the `Your stop` bottom sheet (title, header divider, then the same block as the card in the current mode, with the Pro rows applying at once). It closes by dragging down, a tap outside or Back, and closes by itself when the result is cleared.

**Reset, other edits and continuing.**
- `Reset step` (step bar) and `Reset Defaults` (beside the table) restore the planner's exact earlier stroke, stop and figures, not a fresh plan. They clear the cross, the planner ring, the hint, the result block and the step-bar line, and the handle returns to the planner's stop.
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

**Where it sits.** Directly under the `Make` / `Position` pair, `4 dp` below it: in the `Recommended Shot` card (Simple), and under the focused step's pair in the `Plan #1` card (Pro). It is one line of `bodySmall`, SemiBold, that wraps to two lines on a narrow screen (it is never cut off at 384 dp). A legal miss is shown in `TextSecondary` and a foul in `WarningAmber`; the word *foul* carries the meaning, so colour is never the only signal. An `ⓘ` at the end of the line (`48 dp` target) opens the term *"Foul on a miss"*: *"A miss is a foul if the cue ball drops, a ball flies off, the wrong ball is hit first, or nothing reaches a cushion: your opponent gets ball in hand."* The fullscreen table has no shot card, so there the same text, with the same rules, is a line in the floating step bar, under the run-out line and above the `Your stop` line. The inline step bar does not repeat it.

**The three-number rule.** The line belongs to the `Make` data point, because it says what a miss costs, just as the speed advice belongs to `Speed`. Simple's line has no number, so Simple's card and step bar still show three numbers (`Make`, `Position` and the run-out chance). Pro's percentage is a Pro detail.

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
- The run ends, and Runout does not plan a next shot for the player. The Ball in Hand card takes the shot card's place. The step bar reads *"Foul · run over"* instead of `Shot k · balls a–b`: Prev and Next (or `Played ›`) are disabled, and the run-out line and the shot strip are hidden, as on `Rack complete`.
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

Opened from the side menu (`Match & Practice Tools`) and from the Home `Your training plan` card. Everything is worked out in memory from the 300 most recent recorded shots; nothing is stored. Shots are recorded with `Played ›` (§9.B).

```
SIMPLE                                  PRO (adds these cards below the same ones)
+-----------------------------------+   +-----------------------------------+
| <-  My Stats & Training           |   | Shot types                        |
| [All tables] [Club table 3]       |   |  Shot  Tried  Made  Expected  Flag|
|                                   |   |  (Weak / Strong from 8 shots)     |
| Your numbers                      |   |                                   |
|  62 %      70 %      In words     |   | Speed bands                       |
|  Shots     Cue ball  Your speed   |   |  Touch, Soft, Medium, Firm, Power |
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
- **Fouls:** once at least one recorded shot has a foul, one line under `Your numbers` in both modes: *"Fouls: 4 of 40 shots, most often no cushion"*. The foul is named only when one kind is more common than every other; with a tie the line reads *"Fouls: 4 of 40 shots"*. It is a line, not a tile, so Simple keeps three tiles. A made shot with a scratch still counts in `Shots made`, because the ball dropped.
- **Empty state:** *"Record shots with Played on the Plan screen to see your stats."* with a line on how to turn Played on.
- **Plans line:** one short line says whether plans use the player's own aim and speed (*"Your plans use your own aim and speed from these shots."*) or the setup answers (pointing to `Defaults` → *Use my stats in plans*).

### F. `Defaults` (pushed route)

Opened from the side menu (`Settings & Help`, above `Replay Welcome Tour`). A plain list of rows, one control per row, each with a title (`titleMedium`), one line of explanation (`bodySmall`) and the control; rows are separated by `24 dp`, with no dividers.

- **Plan length:** a segmented choice `1 · 2 · 3 · 5 · Full rack`, each segment at least 48 dp high, `Full rack` on a wider segment so it does not clip at 384 dp. It sets the starting plan length; unset, the skill level picks `2-Ball` for beginners and `3-Ball` otherwise. The `Shot Options` sheet still changes it for the current session only.
- **Next button:** two radio rows, `Preview the plan` and `Record what I played`.
- **Show run-out chance** and **Show safety success:** switch rows (title and switch on one 48 dp toggleable line, explanation below), both on by default.
- **Use my stats in plans:** a switch row, off by default and disabled with *"Record 20 shots to use this"* until the player's aim can be fitted. With 20 or more readable shots, opening `Defaults` works the fit out (in Simple and Pro alike) and the row reads *"Working out your accuracy…"*, disabled, until it lands; on, it reads *"Using your aim from N shots"*, and it can always be turned off. **Speed advice:** a switch row, on by default.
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

## 10. UX Acceptance Checklist

The core shell, edge-to-edge layout, real photo entry, `Simple` / `Pro` planner disclosure, welcome tour, and secondary screens described above are implemented in `composeApp/`. Every UI change must satisfy the 14 checks below:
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
|  ⟳ Re-planning…        [Reset Defaults]|  <- hint row (36 dp): the phrase replaces the hint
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
