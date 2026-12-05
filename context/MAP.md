# Map

Kotlin paths are relative to `app/src/main/kotlin/dev/eggmasonvalue/applibrary/`.

## Layout

| Path | Contents |
| --- | --- |
| `build.gradle.kts`, `gradle/libs.versions.toml` | Spotless setup and dependency versions |
| `AppLibrary.kt` | Owns stores and sorter; redraws widgets on library changes |
| `apps/AppInspector.kt`, `apps/AppProfile.kt` | Cached per-version manifest signals and model input; `apps/` also handles launcher apps, usage and icons |
| `settings/SettingsStore.kt`, `ui/SettingsScreen.kt` | Provider settings, wrapped credentials and connection test |
| `decision/` | Common typed decision API and Gemini Decision / Cloudflare Clef clients |
| `library/*Ontology*.kt`, `ui/OntologyScreen.kt` | Two-level taxonomy, defaults, persistence and editing |
| `library/Sorter.kt`, `library/SortService.kt` | Full and incremental placement; foreground service for full sorts |
| `library/Synthesizer.kt` | Deterministic fallback routing and folder sizing |
| `library/SortTrace.kt`, `ui/TraceSheet.kt` | Persisted placement evidence and its in-app viewer |
| `library/Refiner.kt`, `ui/RefineSheet.kt` | Parse freeform requests, propose changes and preview before applying |
| `library/Library*.kt` | Automatic and overlapping user categories in `files/library.json` |
| `widget/` | Remote Compose drawing, category selection, per-widget look and grid layout |
| `ui/MainActivity.kt`, `ui/ConfigureActivity.kt`, `ui/FolderActivity.kt` | Library and sort controls, widget setup and folder panel |
| `context/`, `.pi/todos/` | Durable project docs and live work, respectively |
| `docs/screenshots/` | README gallery assets |

## Data flow

```mermaid
flowchart LR
    MAIN[MainActivity] -->|full sort| SERVICE[SortService] --> SORT[Sorter]
    MAIN -->|place new apps| SORT
    APK[Base and split manifests] --> INSPECT[AppInspector / AppProfile]
    INSPECT --> SORT
    INSPECT --> REFINE[RefineSheet / Refiner]
    SETTINGS[SettingsScreen] --> CONFIG[(settings.json)] --> DEC[DecisionClient]
    EDIT[OntologyScreen] --> ONT[(ontology.json)] --> SORT
    SORT <-->|stacked decisions| DEC
    SORT --> SYNTH[Synthesizer] --> LIB[(library.json)]
    SORT --> TRACE[(sort_trace.json)] --> SHEET[TraceSheet]
    REFINE <-->|parse intent| NANO[Gemini Nano]
    REFINE <-->|semantic matching| DEC
    REFINE -->|confirmed edits| LIB
    LIB --> W[Widgets.draw]
    INPUTS[Launcher apps, usage and WidgetSpecs] --> W
    W -->|RemoteViews DrawInstructions| HOST[Pixel Launcher]
    HOST -->|tap icon| APP[Target app]
    HOST -->|tap folder| PANEL[FolderActivity]
```

Widgets redraw on launcher updates, resize, `PACKAGE_FULLY_REMOVED`, library changes and `MainActivity` resume. Widget paths do not call models.
