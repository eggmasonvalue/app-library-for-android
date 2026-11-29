# Map

Source lives under `app/src/main/kotlin/dev/eggmasonvalue/applibrary/`.

## Layout

| Path | Contents |
| --- | --- |
| `settings.gradle.kts`, `build.gradle.kts` | Gradle root: plugin aliases and Spotless (ktlint) setup |
| `gradle/libs.versions.toml` | Version catalog, the single source for dependency versions |
| `app/` | The app (`dev.eggmasonvalue.applibrary`) |
| `app/…/AppLibrary.kt` | `Application`: owns `LibraryStore` and `Sorter`; redraws widgets when the library changes |
| `app/…/apps/` | Installed apps (`LauncherApps`), usage ordering (`UsageStatsManager`), icon bitmap cache (memory + disk) |
| `app/…/library/` | `Library` model persisted as `files/library.json`; `Sorter` runs Gemini Nano (full sort, placing new apps) |
| `app/…/widget/` | Remote Compose widgets: providers and receivers (`Widgets.kt`), per-widget setup (`WidgetSpecs`), what a widget shows (`Section`), home-grid table (`Grid.kt`), card grid (`CardLayout.kt`), drawing (`Tiles.kt`) |
| `app/…/ui/` | Activities: `MainActivity` (sort, library, add to Home), `ConfigureActivity` (widget category and look), `FolderActivity` (frosted panel); theme and OS fonts (`Theme.kt`) |
| `mockups/index.html` | Interactive true-scale HTML mockups of all surfaces (gitignored: embeds the owner's real app list and usage) |
| `context/` | Agent-maintained docs: this map, decisions, conventions |
| `.pi/todos/` | Live working context (open questions, device checks) |

## Data flow

```mermaid
flowchart LR
    PM[LauncherApps] --> MAIN
    MAIN[MainActivity<br/>foreground only] -->|Sorter| NANO[Gemini Nano v4]
    NANO -->|categories, membership| STORE[(library.json)]
    STORE -->|AppLibrary observer| W[Widgets.draw]
    PM --> W
    USAGE[UsageStatsManager] -->|order| W
    SPECS[(WidgetSpecs<br/>look, category)] --> W
    CONF[ConfigureActivity / PinReceiver] --> SPECS
    W -->|RemoteViews DrawInstructions| HOST[Pixel Launcher]
    HOST -->|tap icon| APP[Target app]
    HOST -->|tap folder| PANEL[FolderActivity]
```

Widgets redraw on the launcher's 30-minute update, on resize, on `PACKAGE_FULLY_REMOVED`, when the library changes and when `MainActivity` resumes.
