# App Library for Android

App Library sorts your apps into folders you can pin as home-screen widgets. It's personal software built to share with friends on **Android 17 (API 37)**. It was developed and tested on a Pixel 10, but it's not Pixel-exclusive. Other phones and launchers haven't been verified.

## Screenshots

### On the home screen

| Widgets | Folder panel |
| --- | --- |
| ![Bare icon folders and a translucent card widget on the home screen](docs/screenshots/widgets.png) | ![Frosted Food & Groceries folder panel opened from a home-screen widget](docs/screenshots/folder.png) |
| Bare Icons widgets alongside a translucent Card widget | Frosted folder panel opened from a widget's folder tile |

### In the app

| Library | Refine preview | Ontology | Sort evidence | Settings |
| --- | --- | --- | --- | --- |
| ![Library with automatic folders](docs/screenshots/library.png) | ![Preview of moving MedPlus](docs/screenshots/refine.png) | ![Editable category rules](docs/screenshots/ontology.png) | ![Folder contents with placement badges](docs/screenshots/trace.png) | ![Provider settings with a masked key](docs/screenshots/settings.png) |
| Browse and pin folders | Move MedPlus on-device, 0 cloud tokens | Edit category rules | See scores and guardrails | Choose a provider |

## What you need

- **Android 17 (API 37)** for the app. Automatic sorting needs internet access and your own API key or token from the free tier of [Gemini Decision 1](https://ai.google.dev/gemini-api/docs/models/gemini-decision-1) or [Cloudflare Clef](https://developers.cloudflare.com/workers-ai/models/clef/). You can edit the ontology before sorting; sort traces are available after placement.
- **A compatible launcher** for home-screen widgets: it must render Remote Compose [`RemoteViews.DrawInstructions`](https://developer.android.com/reference/android/widget/RemoteViews.DrawInstructions) v7 or newer. The **Card** look lays itself out independently of the launcher's grid. **Icons** and **Icons & name** use a grid table measured on Pixel Launcher and fall back to evenly spaced cells when the reported geometry doesn't match (for example, on another launcher or density).
- **[ML Kit GenAI Prompt API](https://developers.google.com/ml-kit/genai/prompt/android)** support for **Refine with text**. **Create my category** also uses it when available: Gemini Nano parses your request on-device. Without Prompt API, Create my category can still use your text directly as criteria for the cloud decision model.

## Get started

1. Open the APK shared with you and follow Android's sideloading prompts. There's no Play Store release. If you're building from source, you can also run `./gradlew :app:installDebug`.
2. In App Library **Settings**, choose a provider, enter your credentials (including your account ID for Cloudflare), test the connection, and save. Grant Usage access if you want most-used apps first; otherwise widgets use A–Z order for categories.
3. Use **Edit ontology** to review or change the category rules, then tap **Sort my apps**. You can leave the app while it sorts. Your chosen provider receives profiles built from installed app metadata. Tap an app in a folder's contents to inspect its sort trace.
4. Use **Refine** to describe changes to automatic folders, or **New folder** to create a category that can overlap them. Review the preview before applying.
5. Pin automatic folders, your own folders, or **Recently Added** using **Add to Home** or the launcher widget picker. Change a widget's look or category in **Widget settings**. Widgets are resizable; the last slot opens the full folder.

## How it works

The cloud model scores app profiles against the ontology; local code turns those scores into folders and saves the placement evidence. Widgets read the saved library and rank category shortcuts by the last 14 days of use, without calling the model. New installs get a category the next time you open the app. App Library leaves search, suggestions, hidden apps, and the A–Z app drawer to your launcher.

## Development

Use JDK 21 and Android SDK platform 37.2.

```bash
./gradlew spotlessCheck testDebugUnitTest assembleDebug
./gradlew spotlessApply     # Kotlin format
npx markdownlint-cli2       # Markdown lint
```

## License

MIT. See `LICENSE`.
