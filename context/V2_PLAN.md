# v2 Plan — Decision-Model Categorisation & Editable Ontology

Implementation-ready design for replacing v1's slow, context-starved Gemini Nano v4 categorisation with a fast, observable **System One decision-model pipeline** backed by rich on-device Android 17 manifest signals, a **thin dual-provider client** (Gemini Decision 1 & Cloudflare Clef), **in-app API key settings**, and an **in-app editable 2-level ontology**.

See [`DECISIONS.md`](./DECISIONS.md) for the approved tradeoffs and [`MAP.md`](./MAP.md) / [`CONVENTIONS.md`](./CONVENTIONS.md) for project layout and coding rules.

---

## 1. Problem & Measured Baseline (Pixel 10 Audit, 2026-12-02)

A read-only audit of the owner's Pixel 10 (`frankel`, Android 17, 214 unique launcher packages / 215 launcher activities, excluding this app) confirmed why v1 ([`Sorter.kt`](../app/src/main/kotlin/dev/eggmasonvalue/applibrary/library/Sorter.kt)) struggled:

- **Starved inputs:** Phase 1 sent only comma-separated `app.label` (not even `packageName`). Phase 2 added `packageName`, with bare category names and no boundary definitions.
- **Slow & foreground-locked:** ~207 s for a full sort (40-app batches × `enableThinking = true` on `nano-v4-full`), ~14 s per new install.
- **Poor output quality:** `System and Tools` became a 64/216 (29.6%) catch-all bucket, and cryptic/regional/sideloaded apps were misclassified (e.g. `com.naviapp` → Navigation instead of Finance; `com.vayana.app` e-book reader → Finance; `com.cafesarris.nocta` camera → Communication; `com.ken.core` news → Finance; `in.zeta.android` corporate meal/expense benefits → Media; `com.application.zomato.district` → Productivity; `com.google.android.apps.docs.editors.docs` → Media; `in.juspay.nammayatri` → Shopping; `com.matiks.app` game and `se.quartr.android` earnings calls → System and Tools).

### Measured On-Device Signal Coverage (N = 214)

| Signal | Coverage | Use in v2 |
| --- | ---: | --- |
| Non-boilerplate `componentHints` (activity/service names) | **99.1%** (212) | **Core** |
| `intentCapabilities` (actions, schemes/MIME, special services) | **81.8%** (175) | **Core** (`ACTION_VIEW:upi` 13, `MediaBrowserService` 15, `VpnService` 4, `HostApduService` 3, `application/pdf` 4, `geo` 5, etc.) |
| Filtered `semanticPermissions` | **74.8%** (160) | **Core** |
| App Link & WebAPK domains (`android:host` / WebAPK meta-data) | **66.4%** (142) · **100% of WebAPKs (21/21)** | **Core** — completely resolves the 21 Chrome WebAPK PWAs |
| Static shortcuts XML (`android.app.shortcuts`) | **33.2%** (71) | **Core** (static resource labels only; never read dynamic/personal shortcuts) |
| Specific `ApplicationInfo.category` (excl. `UNDEFINED`/`PRODUCTIVITY`) | **17.8%** (38) | **Core** (high-precision when present: `GAME`, `IMAGE`, `NEWS`, `AUDIO`, `VIDEO`, `MAPS`, `SOCIAL`) |
| `Intent.CATEGORY_APP_*` | **5.6%** (12) | **Bonus** (zero extra work while parsing manifest) |
| `applicationInfo.descriptionRes` | 0.5% (1) | **Skip** |
| Android 17 `AppFunctions` (`EXECUTE_APP_FUNCTIONS` system-gated) | 3.3% (7) | **Skip** |
| Multimodal app icons | 100% | **Rejected by owner** (app drawer audit: icons rarely convey product function) |
| Play Store web scraping | ~70% | **Skip** (unofficial/brittle; on-device signals + cloud world knowledge already disambiguate) |

Compact enriched profiles for all 214 apps total **~14K–18K tokens** (~70–85 tokens/app).

---

## 2. Architecture & Data Flow

System One principle ([TypeSafe docs](https://docs.typesafe.ai/concepts/how-to-build-with-system-one)): **the decision model makes narrow, calibrated, parallel judgments (zero output tokens); deterministic Kotlin code owns control flow, synthesis, and category sizing.**

```mermaid
flowchart LR
    PM["LauncherApps + PackageManager<br/>+ APK Manifest/Shortcuts"] --> INSP[AppInspector<br/>cached AppProfiles + OsFacts]
    ONT[(ontology.json<br/>editable in-app)] --> SORTER[Sorter<br/>2-stage stacked fan-out]
    INSP --> SORTER
    SET[(settings.json<br/>provider + API keys)] --> CLIENT[DecisionClient]
    SORTER <--> CLIENT
    CLIENT -->|HTTPS POST| GEM[Gemini Decision 1]
    CLIENT -->|HTTPS POST| CLEF[Cloudflare Clef / Flash]
    SORTER -->|calibrated probs + OsFacts| SYNTH[Synthesizer<br/>dynamic split/merge]
    ONT --> SYNTH
    SYNTH --> STORE[(library.json)]
    SYNTH --> TRACE[(sort_trace.json)]
    REF[Refine / Create text<br/>MainActivity] --> NANO[Gemini Nano v4<br/>intent parser ~1s]
    NANO -->|typed RefineOps| EXEC[RefineExecutor<br/>Kotlin + DecisionClient]
    EXEC <--> CLIENT
    EXEC -->|Preview & Confirm| STORE
    STORE -->|AppLibrary observer| W[Widgets.draw]
```

### Key Properties

- **Zero generative LLM calls for sorting:** Both category selection and app placement come from a 2-level editable ontology + stacked decision-model judgments + Kotlin synthesis.
- **Hybrid Refine with text & Create my category:** Keep on-device Gemini Nano v4 (`mlkit-genai-prompt`) strictly as a fast (~1 s) natural-language intent parser over the ~12 current category names; deterministic Kotlin handles exact moves/renames/merges (0 cloud tokens) and `DecisionClient` handles semantic app selection/splitting (~1–2 s).
- **No foreground AICore lock for sorting:** Sorting runs over HTTPS in ~2–5 seconds (full 214-app sort) and ~400 ms (`placeNew`), with retry/backoff on HTTP 429/5xx.
- **Backwards-compatible persistence:** `files/library.json` keeps its existing shape ([`Library.kt`](../app/src/main/kotlin/dev/eggmasonvalue/applibrary/library/Library.kt)), so widgets, `WidgetSpecs`, `ConfigureActivity`, and `FolderActivity` require no schema migration.

---

## 3. Module-by-Module Specification

### 3.1 Manifest & Permissions (`AndroidManifest.xml`)

- Add `<uses-permission android:name="android.permission.INTERNET" />`.
- Add `<uses-permission android:name="android.permission.QUERY_ALL_PACKAGES" />` (personal sideloaded app; guarantees `PackageManager.getPackageInfo` and `getResourcesForApplication` succeed across all launcher apps, including multi-activity packages and Chrome WebAPKs).
- Set `android:allowBackup="false"` on `<application>` so user API keys stored in app-private files are never backed up to cloud storage.

### 3.2 Rich On-Device Metadata Extractor (`apps/AppInspector.kt`)

Replace minimal `App` inspection during sorting with a dedicated `AppInspector` that produces an `AppProfile` + deterministic `OsFacts` per launcher `App`.

```kotlin
data class AppProfile(
    val key: String,                     // ComponentName.flattenToShortString()
    val packageName: String,
    val label: String,                   // LauncherActivityInfo.label
    val appLabel: String?,               // ApplicationInfo.loadLabel if distinct from label
    val androidCategory: String?,        // Only if not UNDEFINED and not PRODUCTIVITY
    val domains: List<String>,           // App Link hosts + WebAPK startUrl/scope host (deduped, max 6)
    val intentCapabilities: List<String>,// Schemes/MIME/actions + CATEGORY_APP_* + special services (max 10)
    val semanticPermissions: List<String>,// Filtered high-signal perms (max 10)
    val staticShortcuts: List<String>,   // Static shortcut short/long labels from APK XML (max 6)
    val componentHints: List<String>,    // Non-boilerplate activity/service short names (max 10)
    val installSource: String,           // "play" | "system" | "webapk" | "sideload"
    val isWebApk: Boolean,
    val isMultiLauncher: Boolean,
    val osFacts: OsFacts,
)

data class OsFacts(
    val isAndroidGame: Boolean,
    val hasUpiIntent: Boolean,
    val hasHostApduService: Boolean,
    val hasVpnService: Boolean,
    val hasMediaBrowserService: Boolean,
    val hasAutofillOrCredentialService: Boolean,
    val isLauncherOrIconPack: Boolean,
    val isWearOrWatchface: Boolean,
)
```

#### Extraction Rules (Kotlin on Android 17)

1. **`PackageInfo`:** Call `pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(GET_ACTIVITIES or GET_SERVICES or GET_PERMISSIONS or GET_META_DATA))`.
2. **Permissions:** Filter `requestedPermissions` to the high-signal set: `CAMERA`, `RECORD_AUDIO`, `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`, `NFC`, `USE_BIOMETRIC`, `READ_CONTACTS`, `READ_CALENDAR`, `BODY_SENSORS`, `ACTIVITY_RECOGNITION`, `BLUETOOTH_CONNECT`, `READ_SMS`, `CALL_PHONE`, `MANAGE_EXTERNAL_STORAGE`, `BIND_VPN_SERVICE`, and any `android.permission.health.*`.
3. **Binary `AndroidManifest.xml` parse:** Open via `pm.getResourcesForApplication(pkg).assets.openXmlResourceParser("AndroidManifest.xml")` inside `runCatching` (one failing APK must never abort the run; fall back to `PackageInfo` fields alone). Walk tags to collect:
   - `<intent-filter>` inside `<activity>`, `<activity-alias>`, `<service>`:
     - `android.intent.category.APP_*`
     - Actions: `ACTION_SEND`, `ACTION_IMAGE_CAPTURE`, `ACTION_VIDEO_CAPTURE`, `ACTION_DIAL`, `ACTION_WEB_SEARCH`, `ACTION_VIEW` paired with schemes (`geo`, `mailto`, `tel`, `sms`, `smsto`, `upi`) or MIME types (`image/*`, `video/*`, `audio/*`, `application/pdf`, `application/epub+zip`, `text/html`)
     - `android:host` attributes on `http`/`https` `ACTION_VIEW` filters (filter out generic link-shortener boilerplate only if real domains are also present; keep brand hosts like `district.in`, `the-ken.com`, `cred.club`, `web.quartr.com`, and 100% of WebAPK hosts like `forum.valuepickr.com`, `cursor.com`, `terminalvalue.io`)
     - Special service intents/permissions: `MediaBrowserService`, `VpnService`, `AutofillService`, `CredentialProviderService`, `HostApduService`, `InputMethodService`, `TileService`, `NotificationListenerService`, `AccessibilityService`
   - WebAPK `<meta-data>`: read `org.chromium.webapk.shell_apk.startUrl` and `org.chromium.webapk.shell_apk.scope` from `applicationInfo.metaData` as primary domain/URL fallback when `packageName.startsWith("org.chromium.webapk.")`.
   - Static shortcuts: look for `<meta-data android:name="android.app.shortcuts" android:resource="@xml/..." />` on the launcher activity; resolve via `res.getXml(resId)` and read `android:shortcutShortLabel` / `android:shortcutLongLabel` string resources. Never call `LauncherApps.getShortcuts` or touch dynamic/personal shortcuts.
4. **Component hint filtering:** Collect distinct simple class names from `activities` and `services`, excluding packages starting with `androidx.`, `com.google.android.gms.`, `com.google.firebase.`, `com.facebook.`, `com.android.billingclient.`, `leakcanary.`, `org.chromium.webapk.shell_apk.`, and stripping generic names (`MainActivity`, `SplashActivity`, `LauncherActivity`, `JobService`, `WorkManager*`). For multi-launcher packages (e.g. `in.amazon.mShop.android.shopping` exposing Amazon Shopping + Amazon Pay), always include the specific launcher component's short name first so the two activities stay distinct.
5. **Profile cache:** Cache extracted `AppProfile`s on disk (`cacheDir/app_profiles.json`) keyed by `(key, longVersionCode, lastUpdateTime)`. Re-sorting after an ontology edit reuses cached profiles in milliseconds.

### 3.3 Thin Dual-Provider Decision Client (`decision/`)

Keep dependencies minimal: use `java.net.HttpURLConnection` (or add OkHttp to `gradle/libs.versions.toml` if preferred — zero new deps with `HttpURLConnection` + `org.json` is sufficient and matches v1's minimal dependency style).

#### Provider-Agnostic Interface (`decision/DecisionClient.kt`)

```kotlin
sealed interface Question {
    val instructions: String

    data class Noul(
        override val instructions: String,
        val trueCriteria: String? = null,
        val falseCriteria: String? = null,
    ) : Question

    data class Choice(
        override val instructions: String,
        val criteria: Map<String, String>,
    ) : Question

    data class Score(
        override val instructions: String,
        val criteria: List<String>,
    ) : Question
}

sealed interface Answer {
    val confidence: Double

    data class NoulAnswer(val probability: Double, override val confidence: Double) : Answer
    data class ChoiceAnswer(val choice: String, val probabilities: Map<String, Double>, override val confidence: Double) : Answer
    data class ScoreAnswer(val score: Double, val probabilities: List<Double>, override val confidence: Double) : Answer
}

data class DecisionResult(
    val answers: Map<String, Answer>,
    val inputTokens: Int,
    val model: String,
    val latencyMs: Long,
)

interface DecisionClient {
    val maxQuestionsPerRequest: Int
    val maxOptionsPerChoice: Int
    suspend fun decide(state: JSONObject, questions: Map<String, Question>): DecisionResult
}
```

#### Provider 1: `GeminiDecisionClient`

- **Endpoint:** `POST https://generativelanguage.googleapis.com/v1beta/decisions` ([official blog](https://blog.google/innovation-and-ai/technology/developers-tools/gemini-decisions-api/), [model docs](https://ai.google.dev/gemini-api/docs/models/gemini-decision-1))
- **Auth:** Header `x-goog-api-key: <geminiApiKey>`
- **Model:** `gemini-decision-1`
- **Limits:** `maxQuestionsPerRequest = 1000`, `maxOptionsPerChoice = 255`, 262,144-token context. Free tier: 200 RPM, 50,000 TPM, 10,000 RPD per Google Cloud project ([rate limits](https://aistudio.google.com/docs/rate-limits)).
- **Request payload:** `model`, `input` (text JSON serialization of `state`), `questions` map with `type` (`"noul"`, `"choice"`, `"score"`), `instructions`, and `criteria`. Encode each choice option as a description string per the [REST reference](https://ai.google.dev/api/decisions/create-decision). The Wave 0 mixed request returned HTTP 400 (`invalid_request`, `Invalid input at 'questions.structured_choice'.`) when one choice used object-valued descriptions (`what`, `not_for`, `examples`). A clean success response still needs live verification; raw object input was not tested.
- **Quota & retries:** Because free tier is 50K TPM, handle HTTP 429 (`RESOURCE_EXHAUSTED`) and 5xx with exponential backoff (respecting `Retry-After` if present, up to 3 retries) and expose a clear progress message (*"Waiting for rate limit…"*). Recommend creating a dedicated AI Studio project for App Library so its quota is isolated from any other Gemini Decisions workload.

#### Provider 2: `CloudflareClefClient`

- **Endpoint:** `POST https://api.cloudflare.com/client/v4/accounts/{accountId}/ai/run/@cf/cloudflare/{model}` ([Clef docs](https://developers.cloudflare.com/workers-ai/models/clef/), [pricing](https://developers.cloudflare.com/workers-ai/platform/pricing/))
- **Auth:** Header `Authorization: Bearer <cloudflareApiToken>`
- **Models:** `clef` (27B, Qwen3.8, recommended default on Cloudflare) and `clef-flash` (9B, Qwen3.5)
- **Limits:** `maxQuestionsPerRequest = 64`, 65,536-token context. Free tier: 10,000 Neurons/day (~458K input tokens/day on 27B `clef`; ~2.89M on `clef-flash`).
- **Request payload:** `model` (`"clef"` or `"clef-flash"`), `state` (structured JSON object), `questions` map (`noul`, `choice`, `score`). Unwrap Workers AI's top-level `result` envelope defensively.
- **Note for implementation:** Verify exact live JSON response key names on both `/v1beta/decisions` (Beta) and Workers AI `/ai/run/@cf/cloudflare/clef` with a single-question live test (`Test connection`) before finalizing parser field names.

#### In-App Provider & Key Settings (`settings/SettingsStore.kt`)

- Persisted at `files/settings.json` (private app storage, never logged, `allowBackup="false"`).
- Fields:
  - `provider: Provider` (`GEMINI_DECISION_1`, `CLOUDFLARE_CLEF`, `CLOUDFLARE_CLEF_FLASH`)
  - `geminiApiKey: String`
  - `cloudflareAccountId: String`
  - `cloudflareApiToken: String`
- Exposes `StateFlow<Settings>` and a `isConfigured(provider)` helper.

---

### 3.4 Editable 2-Level Ontology (`library/Ontology.kt` + `library/OntologyStore.kt`)

Persisted as `files/ontology.json`, initialized on first launch from a bundled Kotlin default (`DefaultOntology`), with full in-app editing before seeding or refreshing and one-tap **Reset to default**.

```kotlin
data class Ontology(
    val version: Int = 1,
    val minSplitSize: Int = 4,     // Split a parent into leaves when >=2 leaves have at least this many apps
    val minFolderSize: Int = 3,    // Absorb unpinned folders smaller than this via runner-up probabilities
    val domains: List<DomainSpec>,
)

data class DomainSpec(
    val id: String,                // Stable slug, e.g. "finance"
    val name: String,              // Display name when collapsed, e.g. "Finance"
    val what: String,              // Contrastive inclusion rule
    val notFor: String,            // Contrastive exclusion rule
    val examples: List<String>,
    val pinned: Boolean = false,   // If true, keep even if small
    val enabled: Boolean = true,
    val leaves: List<LeafSpec>,
)

data class LeafSpec(
    val id: String,                // Stable slug, e.g. "banking_payments"
    val name: String,              // Display name when split, e.g. "Banking & Payments"
    val what: String,
    val notFor: String,
    val examples: List<String>,
    val pinned: Boolean = false,   // If true, always emit as its own folder when non-empty
    val enabled: Boolean = true,
)
```

#### Default 2-Level Ontology (12 Parent Domains, 31 Leaves)

Validated against all 214 packages from the Pixel 10 audit so every real cluster has a clean, non-overlapping home:

| Parent Domain | Default Leaves (with contrastive boundary focus) |
| --- | --- |
| **Finance** | `Banking & Payments` (banks, UPI, wallets, credit-card bills, corporate meal/expense cards; not stock brokers) · `Investing & Markets` (brokers, mutual funds, depositories, market research, earnings calls, finance forums) |
| **Communication** | `Messaging & Calls` (chat, SMS, dialer, video calls, contacts; not social feeds or email) · `Email` (email clients) · `Telecom & ISP` (carrier account, broadband, DND, SIM tools) |
| **Social & Careers** | `Social & Forums` (social feeds, communities, visual discovery; not private 1:1 messaging) · `Jobs & Careers` (job boards, salary/company reviews, recruiting) |
| **Shopping & Food** | `Food & Groceries` (restaurant delivery, quick commerce, grocery, cafeteria/cafe ordering) · `Shopping` (e-commerce marketplaces, classifieds, trade-in, price comparison) · `Events & Services` (movies/dining/live-event tickets, home services) |
| **Travel & Maps** | `Maps & Navigation` (maps, GPS, compass) · `Rides & Transit` (cabs, autos, bike taxis, intercity buses, flights, trains) |
| **Media & News** | `Video & TV` (streaming, OTT, TV guides, local video players) · `Music & Audio` (music streaming, podcasts, audiobooks, audio recorders/tools) · `News & Reading` (journalism, newsletters, RSS, e-books, PDF readers) · `Sports` (live scores, motorsport, fantasy leagues) · `Games` (playable games, puzzles, brain-training games) |
| **Camera & Photos** | `Camera & Photos` (camera apps, gallery, photo/video editors, creative studios) |
| **Productivity** | `Notes & Docs` (documents, spreadsheets, slides, wikis, notes, journals, Drive) · `Tasks & Calendar` (to-dos, calendars, alarms/clocks) · `Learning` (courses, exam prep, language/translation) |
| **AI & Developer** | `AI Assistants` (chatbots, on-device AI labs, AI agents) · `Dev & Networking` (terminals, cloud consoles, VPN-mesh/SSH, code tools, sideload updaters, torrents) |
| **Health & Fitness** | `Fitness & Workouts` (activity tracking, workouts, gym/sports trackers) · `Medical & Pharmacy` (doctors, lab tests, online pharmacies) |
| **Security & ID** | `Passwords & Auth` (password managers, 2FA/TOTP authenticators) · `Privacy & VPN` (consumer VPNs, firewalls) · `Gov ID & Safety` (government document lockers, national ID, emergency/find-device) |
| **Device & Setup** | `Customization` (launchers, icon packs, wallpapers, theme editors, shortcut makers) · `Wearables & Devices` (smartwatches, watchfaces, earbuds, glasses, smart-home cast/control) · `Browsers & Search` (web browsers, search) · `Utilities & System` (file managers, calculator, weather, measurement, TTS, OS settings, Play Store) |

*(Every leaf and parent ships with explicit `what`, `notFor`, and `examples` strings in `DefaultOntology`, all editable in-app.)*

---

### 3.5 Stacked 2-Stage Classification & Code Synthesis (`library/Sorter.kt` + `library/Synthesizer.kt`)

#### Stage 1 — Parent Domain Routing (Chunked Fan-Out)

- Batch size: **20 apps per request** (→ ~11 requests for 214 apps).
- Each request sends `state = { "domains": <enabled parents with what/notFor/examples>, "apps": <20 compact AppProfiles> }` and **40 independent questions** (safely under Clef's 64-question cap and Gemini's 1,000-question cap):
  - `a{i}_domain`: `Choice` over enabled parent domain IDs (criteria = concise domain name + short `what`/`notFor` gloss pointing to `domains` in `state`).
  - `a{i}_fits`: Companion `Noul` (*"Does `apps[i]` clearly belong to one of the listed `domains`?"*).
- Run with bounded concurrency (`Semaphore(4)` on `Dispatchers.IO`).

#### Stage 2 — Leaf Specialization (Grouped by Parent + Confidence Routing)

- For each enabled parent domain `D` that has ≥2 enabled leaves:
  - Collect every app whose top-1 parent is `D`, **plus** any uncertain app (`confidence < 0.75` or runner-up parent probability `>= 0.25`) whose top-2 parent is `D`.
  - Chunk at ≤20 apps/call, send `state = { "leaves": <D's enabled leaves with full what/notFor/examples>, "apps": [...] }`, and ask `a{i}_leaf` (`Choice` over `D`'s leaves) + `a{i}_leaf_fits` (`Noul`).
- Because Stage 2 only compares 2–5 sibling leaves at a time, contrastive criteria are tiny and high-precision.
- **Joint candidate score** for each app across every evaluated `(D, L)`: `joint(D, L) = P(D) * P(L | D)` (or `P(D)` if `D` has 1 leaf).

#### Stage 3 — Deterministic Synthesis (`library/Synthesizer.kt`, pure Kotlin, JVM-testable)

1. **Deterministic OS-fact guardrails** (logged in `SortTrace`, soft multiplicative boosts only when the corresponding leaf exists in the current ontology — never breaks custom ontologies):
   - `osFacts.isAndroidGame` → boost `games` leaf if `joint > 0.15` (or floor at `0.60` when `androidCategory == "GAME"` and no stronger contradiction)
   - `osFacts.hasUpiIntent` or `osFacts.hasHostApduService` → boost `banking_payments`
   - `osFacts.hasVpnService` → boost `vpn_privacy` (unless `dev_networking` is already `> 0.75`, e.g. Tailscale)
   - `osFacts.hasAutofillOrCredentialService` → boost `passwords_auth`
   - `osFacts.isLauncherOrIconPack` → boost `launchers_theming`
   - `osFacts.isWearOrWatchface` → boost `wearables_hardware`
2. **Initial leaf assignment:** Assign each app to its highest-scoring `(D, L)`.
3. **Dynamic split / merge per parent `D`:**
   - Any leaf with `pinned == true` and `count >= 1` always becomes its own folder.
   - Among remaining leaves of `D`: if ≥2 leaves each have `count >= ontology.minSplitSize` (default `4`), emit those dense leaves as separate folders (e.g. `Banking & Payments` + `Investing & Markets`; `Food & Groceries` + `Shopping`; `Customization` + `Wearables & Devices` + `Utilities & System`); otherwise collapse `D`'s unpinned apps into a single folder named `D.name`.
4. **Orphan absorption:** Any unpinned folder with `count < ontology.minFolderSize` (default `3`) re-assigns each of its apps to the highest-scoring *surviving* folder in that app's calibrated probability table (if the best surviving score is `>= 0.20`; otherwise merge into its parent's largest surviving sibling or keep it).
5. **Persist outputs:**
   - Save `Library` to `files/library.json` (unchanged schema; existing `Widgets.onLibraryChanged` keeps every placed widget matched to the closest new category automatically).
   - Save per-app `SortTrace` (`files/sort_trace.json`): `appKey`, extracted `AppProfile` summary, `osFacts`, top-3 parent probabilities, top-3 leaf joint scores, applied guardrail notes, and final folder name.

#### Estimated Budget & Speed (214 Apps)

| Metric | v1 (Gemini Nano v4) | v2 (2-Stage Decision Model) |
| --- | --- | --- |
| Total tokens (full sort) | ~6 batches w/ thinking | **~45K–55K input tokens, 0 output tokens** |
| Full sort time | ~207 s (foreground-only) | **~2–5 s** (Clef 27B or Gemini Decision 1; ~1 retry if Gemini 50K TPM trips) |
| Free-tier consumption | On-device AICore quota | **~11% of Clef 10K daily Neurons** · **<0.3% of Gemini 10K daily RPD** |
| Single new install (`placeNew`) | ~14 s | **~300–500 ms** (~500 tokens, 1 call against current categories) |

#### Incremental Placement (`placeNew`)

- **`placeNew()`:** When unplaced apps exist, inspect only those apps and issue a single `Choice` + companion `Noul` call against the *currently stored* category names (enriched with their matching `what`/`notFor` descriptions from `ontology.json`).
- **Keep `com.google.mlkit:genai-prompt`:** Remove Gemini Nano from `Sorter`, but **retain** the dependency for fast on-device intent parsing in Section 3.6 below.

---

### 3.6 Refine with Text & Create My Category (`library/Refiner.kt`)

Decision models emit zero output tokens and cannot extract open-ended new folder names, whereas Gemini Nano v4 handles a single user sentence + ~12 category names (~200 tokens, `enableThinking = false`) in ~1 second locally at zero cost. Split the work by strength:

#### Step 1 — On-Device Intent Parsing (Gemini Nano v4, ~1 s)

Input to Nano v4: only the user's freeform prompt + the current list of category names (never the 214 apps). Use ML Kit structured output (`@Generable` or strict JSON schema, `enableThinking = false`, `temperature = 0.0f`) to parse into one or more typed `RefineOp`s:

```kotlin
sealed interface RefineOp {
    data class MoveApps(val appMentions: List<String>, val targetCategory: String, val createIfMissing: Boolean = false) : RefineOp
    data class RenameCategory(val from: String, val to: String) : RefineOp
    data class MergeCategories(val sources: List<String>, val targetName: String) : RefineOp
    data class DeleteCategory(val name: String, val redistribute: Boolean = true) : RefineOp
    data class SelectByCriteria(
        val query: String,
        val targetCategory: String,
        val createIfMissing: Boolean = true,
        val exclusiveMove: Boolean = true, // false for "Create my category" overlapping user folders
    ) : RefineOp
    data class SplitCategory(val sourceCategory: String, val newBuckets: List<BucketSpec>) : RefineOp
}

data class BucketSpec(val name: String, val criteria: String)
```

#### Step 2 — Execution (Kotlin + `DecisionClient`)

- **Deterministic Kotlin (0 ms, 0 cloud tokens):**
  - `RenameCategory` and `MergeCategories` execute directly on `Library`.
  - `MoveApps` (*"Move Navi and Zeta to Banking & Payments"*) resolves `appMentions` locally via case-insensitive fuzzy matching against `label`, `appLabel`, `packageName`, and `domains`; only falls back to a `DecisionClient` `Noul` check if a mention is ambiguous or descriptive.
- **Decision Model (`DecisionClient`, ~0.4–2 s):**
  - `SelectByCriteria` (*"Move all Indian UPI apps to Banking"*, *"Pull AI apps into a new folder called AI"*, and **"Create my category"** from todo `b526ea6a` with `exclusiveMove = false`): fans out chunked `Score` (0–3 relevance) + companion `Noul` questions using `query` across all cached `AppProfile`s (~22K tokens, ~1–2 s).
  - `SplitCategory` (*"Split Media into Video, Music, and Reading"*): runs a single `Choice` call over only the apps inside `sourceCategory` (~300 ms).
  - `DeleteCategory(redistribute = true)`: runs a single `Choice` call over only the deleted category's apps against the remaining categories (~300 ms).

#### Step 3 — Preview & Confirm

- Compute a `LibraryDiff` (added/removed/renamed categories + moved apps with confidence scores for semantic matches) and present the fixed **Preview & Confirm** screen before calling `store.save(...)` (per [`DECISIONS.md`](./DECISIONS.md)).
- Overlapping user-created folders are stored separately in the optional `userCategories` JSON array (`name`, `apps`, optional `query`), leaving automatic membership mutually exclusive.

---

## 4. In-App UI Plan (`ui/`)

Follow existing Material 3 Expressive conventions ([`CONVENTIONS.md`](./CONVENTIONS.md): dynamic palette roles via `colorScheme()`, OS fonts via `AppTheme`).

1. **Settings (`ui/SettingsActivity.kt` or route/sheet in `MainActivity`):**
   - Accessible from `WelcomeScreen` (when unconfigured) and `LibraryScreen` top-bar icon (`Settings`).
   - Provider picker (`Gemini Decision 1`, `Cloudflare Clef (27B)`, `Cloudflare Clef-Flash (9B)`).
   - Masked text fields for `Gemini API key` (when Gemini selected) or `Cloudflare Account ID` + `API Token` (when Clef selected).
   - **Test connection** button: sends a 1-question `noul` test call, displays model + latency ms + pass/fail error details.
   - Short hint noting where to check quota (Google AI Studio → Rate Limits, or Cloudflare Workers AI dashboard) and recommending a separate AI Studio project for App Library.
2. **In-App Ontology Editor (`ui/OntologyActivity.kt` or composable screen):**
   - **Entry points (before seeding AND before refreshing):**
     - On `WelcomeScreen`: secondary tonal button **"Edit ontology"** right above **"Sort my apps"**.
     - On `LibraryScreen`: top-bar action **"Ontology"**, AND inside the **"Sort from scratch?"** dialog add an **"Edit ontology"** action alongside **"Sort"**.
   - **Capabilities:**
     - Expandable list of Parent Domains → Leaf Concepts, showing enabled switches and a `Pinned` badge.
     - Tap any domain or leaf to open a bottom sheet / editor form: **Name**, **What belongs (`what`)**, **Not for (`notFor`)**, **Examples** (comma-separated), **Enabled**, **Always keep separate (`pinned`)**, and **Delete**.
     - **Add domain** and **Add subcategory (leaf)** buttons (auto-generates a unique slug `id`).
     - Collapsible **Synthesis settings** (`minSplitSize`, `minFolderSize`) and **Reset to default** (with confirmation dialog).
     - Primary sticky/top-bar CTA: **"Save & Sort"** (saves `files/ontology.json` and immediately runs `sorter.sortAll()`).
3. **Updated `SortingScreen` & `MainActivity`:**
   - Replace Nano-specific copy ("about four minutes … keep App Library open") with stage-aware progress (`Inspecting installed apps`, `Routing domains · 4 of 11`, `Refining categories · 6 of 12`, `Building folders`).
   - If `SettingsStore` isn't configured when user taps Sort, prompt to configure API settings instead of failing mid-run.
4. **Lightweight Trace Inspector (on `LibraryScreen`):**
   - Tapping a category card (or an "Inspect" button on it) opens a sheet listing its apps; tapping an app displays its `SortTrace` (extracted domains/intents/hints, top parent & leaf probabilities, any OS-fact guardrail) + a quick link to **"Edit ontology"**. This closes the feedback loop when tuning edge cases.
5. **Refine with Text & Create My Category UI (`LibraryScreen`):**
   - Text input bar / FAB on `LibraryScreen` for natural-language refine instructions and **"Create my category"**, leading to a fixed **Preview & Confirm** diff sheet (with toggles to include/exclude borderline apps on semantic matches) before persisting.

---

## 5. Implementation Milestones & Verification Plan

Work on a feature branch (e.g. `v2-decision-sorter`), keep commits scoped, and verify before merging:

1. **M1 — `AppInspector` & Profile Cache**
   - Add `INTERNET`, `QUERY_ALL_PACKAGES`, `allowBackup="false"` to `AndroidManifest.xml`.
   - Implement `apps/AppInspector.kt` (PackageInfo + binary `AndroidManifest.xml` parser + static `shortcuts.xml` parser + WebAPK host extraction + disk cache).
   - **Device check (Pixel 10):** Verify 0 crashes across all ~214 packages and log signal coverage counts (expect ~99% hints, ~80% intents, ~66% domains, 100% WebAPKs, ~33% static shortcuts).
2. **M2 — `DecisionClient` Dual Provider & In-App Settings**
   - Implement `settings/SettingsStore.kt`, `decision/DecisionClient.kt`, `decision/GeminiDecisionClient.kt`, `decision/CloudflareClefClient.kt` with bounded concurrency + 429/5xx retry.
   - Build Settings UI with **Test connection** and verify live calls against both Gemini Decision 1 and Cloudflare Clef (confirm exact Beta REST response fields).
3. **M3 — `Ontology` Model, Default Ontology & In-App Editor**
   - Implement `library/Ontology.kt`, `library/DefaultOntology.kt`, `library/OntologyStore.kt`, and the Ontology Editor UI wired into both `WelcomeScreen` and `LibraryScreen` / "Sort from scratch".
   - Add JVM unit tests for ontology JSON round-trip, slug generation, and validation.
4. **M4 — 2-Stage `Sorter`, `Synthesizer` & `SortTrace`**
   - Implement `library/Synthesizer.kt` (pure Kotlin, zero Android framework deps) + comprehensive JVM unit tests covering split/merge, pinned leaves, orphan absorption, and OS-fact guardrails.
   - Rewrite `library/Sorter.kt` for Stage 1 → Stage 2 → Stage 3 + fast `placeNew()` (keep `mlkit-genai-prompt` in Gradle for M6).
   - Update `MainActivity` (`SortingScreen`, `WelcomeScreen`, `LibraryScreen` trace sheet).
5. **M5 — Core v2 Verification & Docs Sync**
   - Run `./gradlew spotlessCheck`, `./gradlew testDebugUnitTest`, and `npx markdownlint-cli2`.
   - Test full sort + ontology edit + re-sort + `placeNew()` on the Pixel 10 over adb, verifying all 10 known v1 misclassifications (`com.naviapp`, `com.vayana.app`, `com.cafesarris.nocta`, `com.ken.core`, `in.zeta.android`, `com.application.zomato.district`, `com.google.android.apps.docs.editors.docs`, `in.juspay.nammayatri`, `com.matiks.app`, `se.quartr.android`) and Chrome WebAPKs land accurately, with no 64-app catch-all bucket.
   - Update [`context/MAP.md`](./MAP.md) and [`README.md`](../README.md) once implemented.
6. **M6 — Hybrid Refine with Text & Create My Category (follow-up or same branch)**
   - Implement `library/Refiner.kt` (Gemini Nano v4 intent parser + Kotlin deterministic executor + `DecisionClient` semantic `SelectByCriteria` / `SplitCategory` / `DeleteCategory`) using `Library.userCategories` + Preview & Confirm sheet.
   - Verify exact edits (*"Move Navi to Banking"*, *"Rename …"*) run in ~1 s with 0 cloud calls and semantic edits (*"Move all UPI apps…"*, *"Create my category"*) preview accurately in ~2–3 s.
