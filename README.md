# App Library for Android

App Library sorts your apps into folders you can pin as home-screen widgets. It's personal software built to share with friends on **Android 17 (API 37)**. It was developed and tested on a Pixel 10, but it's not Pixel-exclusive. Other phones and launchers haven't been verified.

<p align="center">
  <img src="docs/screenshots/widgets.png" alt="Bare icon folders and a translucent card widget on the home screen" width="270" />
  &nbsp;&nbsp;&nbsp;
  <img src="docs/screenshots/folder.png" alt="Frosted Browsers &amp; Search folder panel opened from a home-screen widget" width="270" />
</p>

<details>
<summary>More screenshots — Library, Refine, Ontology, and Sort trace</summary>

<p align="center">
  <img src="docs/screenshots/library.png" alt="App Library folders" width="190" />
  &nbsp;
  <img src="docs/screenshots/refine.png" alt="Refine your library sheet with connected Refine and Create folder toggle" width="190" />
  &nbsp;
  <img src="docs/screenshots/ontology.png" alt="Editable category ontology" width="190" />
  &nbsp;
  <img src="docs/screenshots/trace.png" alt="Folder contents with placement scores and guardrails" width="190" />
</p>

</details>

## What you need

- **Android 17 (API 37)** for the app. Automatic sorting, **Refine**, and **New folder** need internet access and your own API key from the free tier of [Gemini Decision 2](https://ai.google.dev/gemini-api/docs/models/gemini-decision-2). You can edit the ontology before sorting; sort traces are available after placement.
- **A compatible launcher** for home-screen widgets: it must render Remote Compose [`RemoteViews.DrawInstructions`](https://developer.android.com/reference/android/widget/RemoteViews.DrawInstructions) v7 or newer. The **Card** look lays itself out independently of the launcher's grid. **Icons** and **Icons & name** use a grid table measured on Pixel Launcher and fall back to evenly spaced cells when the reported geometry doesn't match (for example, on another launcher or density).

## Get started

1. Open the APK shared with you and follow Android's sideloading prompts. There's no Play Store release. If you're building from source, you can also run `./gradlew :app:installDebug`.
2. Follow the **Permissions & setup** checklist on the welcome screen (or in **Settings**) to add your Gemini API key, allow Usage access (for most-used-first widget ordering instead of A–Z), and allow notifications (for background sort progress).
3. Use **Edit ontology** to review or change the category rules, then tap **Sort my apps**. You can leave the app while it sorts. Gemini Decision 2 receives profiles built from installed app metadata. Tap an app in a folder's contents to inspect its sort trace.
4. Use **Refine** to describe single or multi-step changes to automatic folders, or **New folder** to create a named folder that can overlap them. Use a custom folder's menu to rename it, edit its prompt, or delete it. Review previews before applying.
5. Pin automatic folders, your own folders, or **Recently Added** using **Add to Home** or the launcher widget picker. Change a widget's look or category in **Widget settings**. Widgets are resizable; the last slot opens the full folder.

## How it works

Gemini Decision 2 evaluates structured questions over app profiles, ontology rules, and Refine instructions with zero output tokens; local Kotlin code owns pre-parsing, synthesis, and folder sizing, and saves placement evidence. Widgets read the saved library and rank category shortcuts per launcher activity by recent launch frequency and usage, without calling the model. New installs get a category the next time you open the app. App Library leaves search, suggestions, hidden apps, and the A–Z app drawer to your launcher.

## Development

Use JDK 21 and Android SDK platform 37.2.

```bash
./gradlew spotlessCheck testDebugUnitTest assembleDebug
./gradlew spotlessApply     # Kotlin format
npx markdownlint-cli2       # Markdown lint
```

## License

MIT. See `LICENSE`.
