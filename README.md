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

- **Android 17 (API 37)** for the app. Automatic sorting needs internet access and your own API key or token from the free tier of [Gemini Decision 2](https://ai.google.dev/gemini-api/docs/models/gemini-decision-2) or [Cloudflare Clef](https://developers.cloudflare.com/workers-ai/models/clef/). You can edit the ontology before sorting; sort traces are available after placement.
- **A compatible launcher** for home-screen widgets: it must render Remote Compose [`RemoteViews.DrawInstructions`](https://developer.android.com/reference/android/widget/RemoteViews.DrawInstructions) v7 or newer. The **Card** look lays itself out independently of the launcher's grid. **Icons** and **Icons & name** use a grid table measured on Pixel Launcher and fall back to evenly spaced cells when the reported geometry doesn't match (for example, on another launcher or density).
- **[ML Kit GenAI Prompt API](https://developers.google.com/ml-kit/genai/prompt/android)** support for **Refine with text**. **New folder** takes an explicit folder name and description and sends the criteria directly to your cloud decision model, so it works without Prompt API.

## Get started

1. Open the APK shared with you and follow Android's sideloading prompts. There's no Play Store release. If you're building from source, you can also run `./gradlew :app:installDebug`.
2. Follow the **Permissions & setup** checklist on the welcome screen (or in **Settings**) to connect a decision provider, allow Usage access (for most-used-first widget ordering instead of A–Z), allow notifications (for background sort progress), and check or download Gemini Nano if you want on-device **Refine with text**.
3. Use **Edit ontology** to review or change the category rules, then tap **Sort my apps**. You can leave the app while it sorts. Your chosen provider receives profiles built from installed app metadata. Tap an app in a folder's contents to inspect its sort trace.
4. Use **Refine** to describe changes to automatic folders, or **New folder** to create a named folder that can overlap them. Use a custom folder's menu to rename it, edit its prompt, or delete it. Review previews before applying.
5. Pin automatic folders, your own folders, or **Recently Added** using **Add to Home** or the launcher widget picker. Change a widget's look or category in **Widget settings**. Widgets are resizable; the last slot opens the full folder.

## How it works

The cloud model scores app profiles against the ontology; local code turns those scores into folders and saves the placement evidence. Widgets read the saved library and rank category shortcuts per launcher activity by recent launch frequency and usage, without calling the model. New installs get a category the next time you open the app. App Library leaves search, suggestions, hidden apps, and the A–Z app drawer to your launcher.

## Development

Use JDK 21 and Android SDK platform 37.2.

```bash
./gradlew spotlessCheck testDebugUnitTest assembleDebug
./gradlew spotlessApply     # Kotlin format
npx markdownlint-cli2       # Markdown lint
```

## License

MIT. See `LICENSE`.
