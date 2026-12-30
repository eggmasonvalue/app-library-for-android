# Decisions

Curated ADR file for durable, non-obvious project choices. Not a changelog or worklog.

```text
## YYYY-MM-DD — <short decision title>
Context: what forced the choice
Decision: what we chose
Tradeoff: what we gave up / what we rejected and why
Status: active | superseded by <date/title>
```

## 2026-11-28 — Personal software targeting Android 17 (tested on Pixel 10)

Context: The owner developed and tested App Library on a Pixel 10 and wants to share it with friends. Pixel 10 is the verified device, not a hardware requirement.

Decision: Target Android 17 (`minSdk` 37) and distribute by sideloading. Widgets require a launcher that supports Remote Compose DrawInstructions v7+. Sorting, Create my category, and Refine with text all run against Gemini Decision 2 with no on-device ML Kit requirement (amended 2026-12-30).

Tradeoff: No Play Store distribution or legacy-SDK support. Exact home-grid alignment for the bare widget looks is calibrated to Pixel Launcher.

Status: active

## 2026-11-28 — Scope is only what Pixel Launcher lacks

Context: iOS App Library has many features, but Pixel Launcher on Android 17 already covers most of them:

- search and the A–Z list (app drawer and Pixel search, which is on Pixel 6a+ per <https://blog.google/products-and-platforms/devices/pixel/november-2026-pixel-drop>)
- suggested apps (the suggestion row and dock suggestions, per <https://support.google.com/pixelphone/answer/2781850>)
- Hidden (Private Space)
- uninstall and add-to-home
- notification dots
- new-app placement

Decision: Build only this narrow set:

1. **Automatic categories.** A model decides which category each app belongs to, using what the app is for, and groups them into plain-word categories (v1 used on-device Gemini Nano; v2 moves to a cloud decision model + editable ontology — see 2026-12-05).
2. **Usage-adaptive tiles.** Each category's tile shows its currently most-used apps and reorders as usage changes (iOS behaviour, <https://support.apple.com/en-us/108324>).
3. **Category tiles as native-looking widgets.**
4. **"Create my category".** Freeform text in, a category folder out, analogous to Pixel's "Create personalized widgets" (`com.google.android.apps.yourwidget`).
5. **Refine with text.** The owner edits the generated categorisation by typing instructions in plain language.
6. **Recently Added.** A view of the newest installs.

Tradeoff: There's no iOS parity for search, Suggestions, Hidden, delete, add-to-home, badges or the A–Z list; the project relies on Pixel's versions instead.

Status: active

## 2026-11-28 — Native home-screen widgets as the surface, not a launcher

Context: Replacement launchers lose system animations and quick switching on modern Android. Sidebars and overlays look non-native. Pixel Launcher stays the default home app.

Decision: Each category is an app widget rendered by Pixel Launcher with **Remote Compose**, using dynamic colours. **Recently Added** (apps installed in the last 30 days, newest first) is a widget of the same kind. Widgets are **resizable**: the category's apps fill the widget's slots in usage order, and the last slot is a **folder** that opens our own panel with every app at full size. How slots are laid out depends on the widget's look (see "Two widget looks"). Tapping an app icon launches it directly.

Editing and model runs happen in our own activity.

Tradeoff: We accept the widget platform limits (<https://developer.android.com/develop/ui/views/appwidgets/overview>):

- only tap and vertical swipe gestures
- no blur or glass
- no drag-and-drop to the home screen
- RemoteViews refreshes are throttled
- apps targeting Android 17 have a hard memory ceiling on widget bitmaps (<https://developer.android.com/about/versions/17/behavior-changes-17>)

We rejected a launcher replacement, a sidebar and an overlay. We chose Remote Compose (alpha) over Glance/RemoteViews: this is personal software, so the bleeding edge is acceptable in exchange for animation and state running inside the launcher.

We rejected scrolling inside the widget (it forces small icons, below the 48 dp tap target in <https://developer.android.com/guide/topics/ui/accessibility/apps>), paging inside the widget (hidden apps take several taps) and one fixed widget size. The folder panel is our activity, not a Pixel Launcher folder, which apps can't create. Resizes arrive live through `onAppWidgetOptionsChanged` with `OPTION_APPWIDGET_SIZES`; a warm redraw takes about 140 ms.

Status: active

## 2026-11-28 — Remote Compose widget wiring: custom V7 widget profile, our own icon bitmaps

Context: Device tests on the Pixel 10 (SDK 37.2) showed:

- Pixel Launcher reports `RemoteViews.DrawInstructions.getSupportedVersion()` = 10.
- The library's `WIDGETS_V6` profile can't write themed (wallpaper) colours: op 196 `COLOR_THEME` is unsupported.
- The built-in `WIDGETS_V7` profile throws on `PendingIntentAction` because it's created without `RemoteWriterEvents`.
- Remote Compose images are bitmaps embedded in the document; there's no cross-package icon reference.
- Pixel Launcher's custom icon style is behind a signature-protected provider (`GRID_CONTROL`). Icon shape, palette, theme style and font are readable from `Settings.Secure.theme_customization_overlay_packages`.

Decision:

- Capture documents with our own `Profile(7, RcProfiles.PROFILE_WIDGETS, AndroidxRcPlatformServices(), …RemoteComposeWriterAndroid(info, null, profile, callback))`.
- Wrap them in `RemoteViews(DrawInstructions)`.
- Register `document.pendingIntents` at `PendingIntentAction.FIRST_ACTION_ID + index`. Each icon gets its own immutable explicit launch `PendingIntent`; launches go straight to the target app with no trampoline.
- Draw icon bitmaps ourselves, styled from the readable theme settings.
- Compile against SDK 37.2.

Tradeoff:

- We depend on restricted (`@RestrictTo`) alpha APIs that may break on library updates.
- Icons can't automatically match Pixel Launcher's chosen custom icon style.
- Document size grows with icon count (153 KB for 27 icons).

Status: active

## 2026-11-28 — Categorisation pipeline: two phases, batched, thinking mode

Context: Device tests with `nano-v4-full`:

- Input limit is 32,768 tokens (`getTokenLimit`), not the documented "under 4000".
- `ModelPreference.FAST` (E2B) returns `FEATURE_NOT_FOUND`.
- Structured output, system prompts and thinking mode are available.
- One unconstrained call over 221 apps produced 110+ inconsistent categories in 39 s.
- One constrained call over all 221 apps drifted mid-list.
- 40-app batches without thinking took 22 s total but misplaced obvious apps.
- With thinking, quality was good but the full run took about 207 s.

Decision: Phase 1 proposes the category list from app labels. Phase 2 places apps into that fixed list in batches of about 40, answering with category numbers, with thinking enabled, using the FULL model. A full recategorisation is a deliberate, foreground, minutes-long operation with visible progress; incremental installs are placed individually.

Tradeoff: The first run takes minutes. We rejected single-call categorisation because of quality, and running without thinking because of misplacements.

Status: superseded by 2026-12-05 — Categorisation pipeline: cloud decision model, editable ontology and rich manifest signals

## 2026-11-28 — Model changes are previewed and confirmed

Context: Refining with text and "Create my category" let Nano change the stored categorisation, and a model can misread an instruction.

Decision: Model-proposed changes are shown as a preview that the owner confirms before anything is persisted. The preview is a fixed screen we design.

Exceptions, because there is nothing to compare against or the change is one app: the first sort and a deliberate "sort from scratch" apply directly, and a newly installed app is placed directly into an existing category. After a sort from scratch, each widget moves to the new category sharing the most apps with its old one.

Tradeoff: Every change costs an extra step. We rejected apply-immediately-with-undo. We rejected A2UI (`androidx.compose.material3:material3-a2ui`, alpha) for now: model-generated UI adds an untested Nano output format and an alpha dependency for a preview whose shape we already know.

Status: active

## 2026-11-28 — LLM decides membership; usage decides order

Context: Model-based categorisation is relatively slow or network-bound and shouldn't run on every launcher redraw, while within-tile reordering must follow usage continuously. (Originally motivated by the ML Kit GenAI Prompt API running only in the foreground with per-app quota, <https://developers.google.com/ml-kit/genai>.)

Decision: The model decides category membership and category names (see 2026-12-05 for the v2 decision-model pipeline), and its decisions are persisted. Each app belongs to exactly one automatic category; it may also appear in Recently Added and in categories the owner creates. Keep overlapping user folders separate in the library file. Retain an empty user folder if it has a saved query so uninstalling the last matching app does not erase the owner’s search. Tile order is computed deterministically per launcher activity (`app.key`) from `UsageStatsManager.queryEvents` (`ACTIVITY_RESUMED`/`ACTIVITY_PAUSED` merged into a rolling 30-day history in `files/usage_cache.json`, ignoring sub-2-second transient resumptions, deduplicating within 10-minute sessions, and recency-weighting with a 7-day half-life) plus a capped logarithmic 14-day `totalTimeVisible` tie-breaker, falling back to A–Z without Usage access. For multi-launcher packages (such as `in.amazon.mShop.android.shopping` exposing Amazon Shopping and Amazon Pay), package-wide screen time and unmatched events credit only the primary launcher so secondary aliases do not inherit the main app's usage; aliases earn score from matching activity classes and launches recorded when tapped from `FolderActivity`. When Usage access is granted and Android returns empty stats while the device is locked, widgets reuse the last non-empty scores cached in `files/usage_cache.json` rather than resetting to A–Z. Widgets only render persisted state plus usage data and never call the model.

Tradeoff: Usage access must be granted in Settings (<https://developer.android.com/reference/android/app/usage/UsageStatsManager>). We rejected package-wide `totalTimeVisible` alone because long browsing sessions swamped quick-launch payment apps and caused multi-launcher aliases like Amazon Pay to inherit Amazon Shopping's screen time. We rejected model-driven ordering because it adds latency/quota cost and isn't needed for usage ranking.

Status: active

## 2026-11-29 — Two widget looks: grid-exact bare icons and a free-form card

Context: The owner wants both looks. Bare icons should be indistinguishable from home icons, so reordering by usage looks like the home screen rearranging itself. A named card can be designed freely. A widget only learns its own size: Pixel Launcher's density setting is behind a provider that needs `BIND_WALLPAPER` or `GRID_CONTROL` (adb: `SecurityException`). Measured from `dumpsys activity com.google.android.apps.nexuslauncher/.NexusLauncherActivity` (`WorkspaceProfile`, px at 420 dpi):

| Density | Grid | Cell | Gap (x, y) | Icon |
| --- | --- | --- | --- | --- |
| Small | 5×6 | 165×252 | 39, 29 | 150 |
| Medium | 4×6 | 216×249 | 39, 28 | 173 |
| Large | 3×3 | 294×415 | 42, 42 | 236 |
| XL | 2×2 | 461×551 | 42, 42 | 415 |

Icon ÷ cell is 0.80–0.91 of the width and 0.57–0.75 of the height, so no single ratio works. A density change resizes and redraws every widget.

Decision: Each widget has a look, chosen at setup and changeable later: **icons**, **icons and name** (the category name floats in the gap above the first row) or **card**.

- The two bare looks match the reported size against the table to find the density and span, then centre each icon in Pixel's cell at Pixel's visible icon size (136/150 of the icon bounds, measured on screen). If nothing matches, they fall back to an even split at small-density proportions. Spare slots in small categories stay empty.
- The card ignores the home grid and has its own: 52 dp icons, gaps of at least 12 dp, as many slots as fit, spare space spread across the gaps. So its app count follows its size, not its cell count. The title takes priority over the count pill; it wraps to two lines only when that costs no row, and is cut off otherwise.

Tradeoff: The table is hand-measured on one phone and silently goes off-grid if a launcher update changes it. Re-measure with the `dumpsys` above; switching density on the owner's phone once restored an old dock layout, so ask first. Our icons don't take Pixel's themed icon shape (styling deferred). We rejected fixed dp sizes, a single percentage, and a card fitted to home cells (it left empty bands).

Status: active

## 2026-11-29 — Glass: a frosted floating folder panel; card widgets share its tint

Context: The folder slot opens our activity. Pixel's long-press menu blurs only what's under the card. Full-screen blur-behind looked wrong to the owner. Pixel Launcher passes no `sourceBounds` for Remote Compose clicks, so the panel can't zoom out of the tapped tile. The owner wanted the panel's glass on the card widget too, but a widget can't blur what's behind it. Remote Compose's `RemoteBlurEffect` blurs only the widget's own content. A fake blur from the wallpaper isn't possible either, because a widget never learns its screen position or when it moves.

Decision: The panel is a floating translucent window, the screen width minus 16 dp margins and 4½ rows tall, so the half row shows it scrolls. It uses window background blur (120 px, <https://source.android.com/docs/core/display/window-blurs>) under a `surfaceContainer` tint at 62 % opacity (`94 %` solid fallback when Compose's `WindowInfo.isCrossWindowBlurEnabled` reports blur disabled), framed with an AGSL specular rim, Compose spring enter/exit (`MotionScheme.expressive()`), and Compose 1.13 progressive vertical edge blur (`Modifier.blur` / `BlurRadiusSpec`, <https://developer.android.com/develop/ui/compose/graphics/blur/overview>) on the scrolling app grid when overflowing. It lists **every** app in the category A–Z; Recently Added lists newest first. Icons come from our disk cache.

Inside `MainActivity`, the floating toolbar (`LibraryActions`) uses Android 17 QPR2's in-window `RenderNode.setBackdropRenderEffect` (<https://developer.android.com/sdk/api_diff/37.2/changes/android.graphics.RenderNode>) over a translucent dynamic vibrant toolbar tint, paired with progressive scroll-edge blur on scrolling lists.

The card look and its message state use the same `surfaceContainer` tint at the same 62 % opacity (`GLASS_TINT`), without blur. The owner picked it on the phone after comparing 60–100 %.

Tradeoff: The widget's top apps appear twice. In exchange, apps never jump between widget and panel as usage changes, and the panel is the same at every widget size. Taps on the status bar don't dismiss it. We rejected blur-behind (it blurs and dims the whole screen).

Without blur, the wallpaper shows through the card sharply. Busy photo wallpapers look noisy, and light text on a dark card can lose contrast over bright wallpaper patches (dark text on a light card, over dark ones). We accepted that because the owner's wallpapers follow the light/dark theme. We rejected a solid card, a fake blur from the wallpaper and a gradient made from the wallpaper's colours.

Status: active

## 2026-11-29 — Colours and fonts come from the OS

Context: The owner wants every colour taken from the wallpaper palette. `Settings.Secure.theme_customization_overlay_packages` names Inter as the font, but that overlay isn't installed; the phone renders Google Sans. Remote Compose can name a system font family.

Decision: Every colour is a dynamic-palette role: themed system colour references in widgets, the dynamic colour scheme in activities. Roles follow their Material 3 meaning (<https://m3.material.io/styles/color/roles>): tertiary for small emphasised elements such as the card's folder tile, secondary for low-emphasis ones. The card title stays primary by the owner's choice. Fonts are the families the platform itself uses, read from `config_headlineFontFamily` and `config_bodyFontFamily` (`google-sans` and `google-sans-text` on the phone). The floating name is black or white according to the wallpaper's `HINT_SUPPORTS_DARK_TEXT`.

Tradeoff: Tertiary can contrast strongly (yellow under the owner's EXPRESSIVE teal palette); accepted. The fallback colours Remote Compose requires are fixed, but Pixel Launcher never uses them. The floating name's colour updates only on the next redraw after a wallpaper change. We rejected bundling fonts and picking accent roles for looks.

Status: active

## 2026-11-29 — Widget refresh triggers

Context: Tile order follows usage, and widgets must drop uninstalled apps and pick up new ones. Our process isn't running most of the time. Since Android 8, manifest receivers get no implicit broadcasts except an exempt list; `ACTION_PACKAGE_FULLY_REMOVED` is on it and `ACTION_PACKAGE_ADDED` isn't (<https://developer.android.com/develop/background-work/background-tasks/broadcasts/broadcast-exceptions>). The model only runs in the foreground.

Decision: Widgets redraw:

- on the launcher's update tick (`updatePeriodMillis` 30 min), for usage order and Recently Added;
- on resize;
- on `PACKAGE_FULLY_REMOVED`, so a removed app leaves at once (device: about 1 s);
- whenever the library changes;
- whenever `MainActivity` resumes;
- when launching an app from `FolderActivity`.

Opening the app also forgets uninstalled apps and triggers incremental placement (see 2026-12-05 for the current pipeline).

Tradeoff: A new install shows in Recently Added only at the next tick or app open, and gets a category only when the app is next opened. We rejected keeping a process alive to detect installs via a long-lived `LauncherApps.Callback`. The v2 service runs only for a user-started full sort. The 30-minute tick isn't verified on the device yet.

Status: active

## 2026-12-05 — Categorisation pipeline: cloud decision model, editable ontology and rich manifest signals

Context: A read-only audit of the owner's Pixel 10 (214 unique launcher packages, 215 launcher activities) showed why v1 Gemini Nano categorisation failed:

- Phase 1 sent only `app.label` and Phase 2 added only `packageName`, with no category definitions; `System and Tools` became a 64/216 (29.6%) catch-all and cryptic/regional/sideloaded apps were badly misplaced (`com.naviapp`, `com.vayana.app`, `com.cafesarris.nocta`, `com.ken.core`, `in.zeta.android`, `com.application.zomato.district`, `com.google.android.apps.docs.editors.docs`, `in.juspay.nammayatri`, `com.matiks.app`, `se.quartr.android`).
- Full sorts took ~207 s foreground-only (~14 s per new install).
- On-device manifest audit of all 214 APKs measured strong signal coverage without any network scraping: non-boilerplate activity/service `componentHints` (99.1%), `intentCapabilities` (81.8%, e.g. `ACTION_VIEW:upi`, `MediaBrowserService`, `VpnService`, `HostApduService`), filtered `semanticPermissions` (74.8%), App Link & WebAPK domains (66.4% overall and 100% of all 21 Chrome WebAPKs), static `android.app.shortcuts` XML (33.2%), and non-generic `ApplicationInfo.category` (17.8%). `descriptionRes` (0.5%) and Android 17 `AppFunctions` (3.3%, system-gated `EXECUTE_APP_FUNCTIONS`, <https://developer.android.com/ai/appfunctions>) were too sparse.
- System One decision models — Gemini Decision 1 (<https://blog.google/innovation-and-ai/technology/developers-tools/gemini-decisions-api/>, <https://aistudio.google.com/docs/rate-limits>) and Cloudflare Clef (<https://developers.cloudflare.com/workers-ai/models/clef/>, <https://developers.cloudflare.com/workers-ai/platform/pricing/>) — evaluate parallel typed questions (`noul`, `choice`, `score`) in a single pass with zero output tokens and calibrated probabilities, both with generous free tiers.

Decision: Replace Gemini Nano v4 in the categorisation pipeline with a pure System One decision-model architecture:

- **Rich on-device signals:** Extract `AppProfile` + deterministic `OsFacts` from `PackageManager`, binary `AndroidManifest.xml`, WebAPK meta-data and static `shortcuts.xml` (never dynamic/personal shortcuts), cached on disk per package version. Use `PackageManager.parseAndroidManifest` over the base and installed split APKs: on the Pixel 10, cookie-0 `openXmlResourceParser("AndroidManifest.xml")` searched splits in reverse order and read Play Store density split stubs, missing intents, domains and shortcuts. The pipeline requires `INTERNET` and `QUERY_ALL_PACKAGES`.
- **Thin dual-provider client:** Support both **Gemini Decision 2** (`gemini-decision-2`, migrated from `gemini-decision-1` with legacy settings mapping) and **Cloudflare Clef** (`clef` 27B / `clef-flash` 9B) behind one `DecisionClient` interface with bounded concurrency and HTTP 429/5xx retry.
- **In-app API key storage:** Store provider selection and wrapped API keys in `files/settings.json` (`allowBackup="false"`), configured in-app with a live connection test. Wrap keys with Android Keystore AES-256-GCM instead of deprecated `EncryptedSharedPreferences`, with no extra dependency.
- **Background full sorting:** Run user-started full sorts in `SortService` (`foregroundServiceType="dataSync"`). The UI stays responsive and rate-limit pacing and retries can continue after the user leaves the app.
- **Editable 2-level ontology + subtree-visible stacked questions + pure Kotlin synthesis:** Ship a clean, general-purpose default 2-level ontology (`files/ontology.json`, `version = 2`, 15 domains / 31 leaves, `minSplitSize = 5`, `minFolderSize = 3`, with no hardcoded personal package names) that the owner can edit in-app before seeding or refreshing; `OntologyStore` upgrades unmodified v1 defaults automatically while preserving custom ontologies. Run a 2-stage stacked fan-out where Stage 1 exposes each multi-leaf domain's child `subcategories` in shared `state` (TypeSafe *Walking a taxonomy*, so apps whose home lives inside a leaf like app stores, torrents, e-books, or smart glasses route cleanly at Stage 1) and uses concise option names in `Choice` criteria to cut prompt bloat; Stage 2 specialises grouped by parent including low-confidence runner-ups (`p2 >= 0.20`, or `p3 >= 0.12` when uncertain or `confidence < 0.60`). In `Synthesizer`, score multi-leaf candidates symmetrically via geometric mean × leaf fit (`sqrt(P(D) * P(L|D)) * leaf_fits`) and 1-leaf domains via `P(D) * fits`, with no post-hoc OS-fact score multipliers (OS facts stay in `AppProfile` for the model to weigh in context) and no synthetic parent-folder injection when `leaf_fits < 0.30` (low `leaf_fits` penalises the wrong domain so a well-fitting runner-up wins). A `fits` score below `0.30` (or universal Stage-2 rejection with weak Stage-1 fit) routes to `Other`, never `Utilities & System`. Split parents emit only their leaves (keeping coherent 2+ app leaves intact and absorbing singletons via runner-up affinity) and never spawn a duplicate parent-named folder alongside their own children; unsplit parents collapse cleanly into one parent folder.
- **Hybrid Refine with text & Create my category:** Keep `com.google.mlkit:genai-prompt` (Gemini Nano v4) strictly as a ~1 s on-device intent parser (`enableThinking = false`, structured output over only the user sentence + ~12 current category names) that emits typed `RefineOp`s. Surface API credentials, Usage access, `POST_NOTIFICATIONS` runtime permission, and Gemini Nano availability/download in a shared Setup checklist on the Welcome and Settings screens. Deterministic Kotlin executes structural edits (`rename`, `merge`, exact `move` by label/package/domain) with zero cloud tokens; `DecisionClient` executes semantic selection (`score` + `noul` fan-out across cached `AppProfile`s) and category splitting/redistribution, followed by Preview & Confirm.
- **User category lifecycle:** Keep `userCategories` with an optional `query` in `library.json`. Creating a custom folder requires an explicit folder name (no auto-naming via Nano) and sends the description directly to `DecisionClient`. Custom folders expose direct Rename (which repoints pinned widgets), Edit prompt, Refresh, and Delete controls (deleting a custom folder never silently rebinds its widget to an automatic folder). Full sorts preserve custom folders while pruning uninstalled apps. `placeNew()` evaluates new apps against saved queries when present. User categories can be pinned as native widgets alongside automatic ones without changing automatic membership.

Tradeoff: Categorisation now requires internet access, a user-supplied API key, and `QUERY_ALL_PACKAGES`, and folder names come from the editable ontology rather than unconstrained LLM generation. Keeping Nano only for interactive single-sentence Refine/Create parsing avoids adding a separate generative cloud endpoint while staying free and fast (~1 s, foreground-only is fine inside `MainActivity`). Live `gemini-decision-1` evaluation on the 215-app Pixel 10 dataset showed that 2-stage with subtree visibility + geometric mean outperformed 1-stage flat 31-leaf Choice (96.7% vs 90.0% on the 30 hardest apps) while eliminating the inverted `leaf_fits` parent-injection bug and noisy OS-fact overrides (e.g. `VpnService` mis-boosting a browser into Privacy & VPN). We rejected:

- **Multimodal icon rescue:** The owner audited their app drawer and found very few icons convey what the product does.
- **Decision-model-only Refine with text:** Decision models emit zero output tokens and cannot extract open-ended new folder names (*"Rename X to Y"*, *"Split Media into Video, Music, Reading"*).
- **Hybrid Nano v4 taxonomy + decision-model placement:** Keeps Nano's foreground bottleneck and produces overlapping, uncalibrated category boundaries.
- **Play Store HTML scraping:** Unofficial, brittle, and unnecessary given on-device manifest signals plus cloud model world knowledge.
- **Build-time hardcoded API keys (`local.properties`):** The owner prefers editing keys and switching providers in-app.

Status: amended by 2026-12-30 — Gemini Decision 2 everywhere: drop Cloudflare Clef and Gemini Nano

## 2026-12-30 — Gemini Decision 2 everywhere: drop Cloudflare Clef and Gemini Nano

Context: In owner evaluations, Gemini Decision 2 (`gemini-decision-2`, free tier 200 RPM / 50K TPM / 10K RPD, <https://ai.google.dev/gemini-api/docs/rate-limits#gemini-decision-2>) consistently outperformed Cloudflare Clef at lower cost, leaving no reason to carry a second provider. Meanwhile, keeping ML Kit GenAI Prompt API (`com.google.mlkit:genai-prompt`) solely to parse short Refine sentences into JSON added an extra runtime, AICore/device gating, model-download setup UI, and generative-JSON fragility for a task that requires no text generation — only closed-set routing plus selecting verbatim spans already written in the user's prompt.

Decision:

- **Single provider (`GeminiDecisionClient`):** Remove `CloudflareClefClient`, the `Provider` enum, and Cloudflare settings/UI with no backwards-compatibility shims; `Settings` stores only the Android Keystore-wrapped `geminiApiKey`.
- **Replace Gemini Nano with `DecisionIntentParser` (`library/RefineParser.kt`):** Drop `com.google.mlkit:genai-prompt`, `NanoIntentParser`, `NanoChecklistRow`, and the `"On-device · 0 cloud tokens"` preview pill. Implement Refine intent parsing with System One patterns (<https://docs.typesafe.ai/patterns>):
  - Deterministic Kotlin pre-parser slices high-recall verbatim candidate folder/bucket spans (quoted text, post-preposition list chunks, 1–3 word windows), candidate clause splits, and locally matched installed apps.
  - A single speculative fan-out call to `gemini-decision-2` evaluates `valid_edit` (Companion Noul), `op` (`Choice`), existing folder choices/merge-source Nouls, pre-parsed candidate name `Choice` + split-bucket Nouls, per-matched-app Nouls + `unmatched_app` Companion Noul (for nicknames/typos), overlap/redistribution flags, and—when candidate clauses exist—`is_multi_op` plus per-clause bundles in parallel.
  - Pure Kotlin assembles typed `RefineOp`s, tracks virtual renames/merges across multi-op clauses so chained references (e.g. `"Merge A and B into C, then move App to C"`) resolve cleanly, and escalates unmatched named apps via a targeted 1-question app-mention Noul.
  - Keep `Refiner` full-library scan batching at `recommendedBatchSize = 12` to stay smooth under the 50K TPM free-tier ceiling.

Tradeoff: Refine with text now requires internet access and a Gemini API key (same as sorting and Create folder) and depends on candidate-span slicing catching new folder names from the prompt. In exchange, the app runs on one model runtime, drops the beta ML Kit dependency and Nano download flow, and works on any Android 17 device. Verified live on the owner's Pixel 10 across 12 core + chained multi-op + nickname + false-split Refine scenarios (all passing without mutating `library.json`). We also benchmarked ML Kit's on-device `com.google.mlkit:genai-decision:1.0.0-alpha1` on the Pixel 10 across all 226 apps and rejected it for sorting (2.1× slower, foreground-locked, 26-option cap, severe `BooleanQuestion` positional decay and multi-app batching collapse; see `docs/benchmarks/cloud-vs-local-decision-2026-12-30.md`).

Status: active
