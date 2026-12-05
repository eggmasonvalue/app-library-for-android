# App Library for Android

Personal software for a Pixel 10 on Android 17. It brings the parts of iOS App Library that Pixel Launcher lacks, plus one thing iOS doesn't have, as native-looking home-screen widgets:

- **Automatic categories.** A cloud decision model files apps by purpose using an editable category list.
- **Usage-adaptive tiles.** Each category shows its most-used apps and reorders as usage changes.
- **Category widgets.** Resizable; apps fill the widget and the last slot is a folder with the rest. Three looks: icons on the home grid, icons with the category name, or a see-through card.
- **Create my category.** Describe a category in your own words and get a folder.
- **Refine with text.** Edit the generated categories by typing instructions.
- **Recently Added.** Your newest installs.

Search, suggestions, hidden apps and the A–Z list are left to Pixel Launcher and Pixel search. See `context/DECISIONS.md` for scope.

## Use

1. Install: `./gradlew :app:installDebug`.
2. In App Library **Settings**, pick **Gemini Decision 1** or **Cloudflare Clef**, enter your API key (and Cloudflare account ID for Clef), and test the connection. Grant Usage access if you want most-used apps first.
3. Use **Edit ontology** to review or change category definitions, then tap **Sort my apps**. You can leave the app while the full sort runs in the background. The cloud provider receives app profiles built from installed app metadata.
4. Use **Refine** to describe changes to automatic folders, or **New folder** (Create my category) to describe an overlapping folder. Review the preview before applying. Open an app's sort trace from the library to inspect why it was placed there.
5. Pin automatic folders, your own folders or Recently Added with **Add to Home** or the launcher widget picker. Change a widget's look or category from **Widget settings**.

Widgets reorder by the last 14 days of use every 30 minutes and whenever you open App Library. New installs get a category the next time you open the app.

## Requirements

- Pixel 10 with Android 17; internet access and a supported provider API key for sorting
- Gemini Nano v4 via AICore (Developer Preview account) for freeform Refine and New folder requests
- JDK 21, Android SDK with platform 37

## Development

```bash
export JAVA_HOME=/d/Misc2/00_tools/jdk-21/jdk-21.0.13.1+2
./gradlew spotlessCheck testDebugUnitTest assembleDebug
./gradlew spotlessApply     # Kotlin format
npx markdownlint-cli2       # Markdown lint
```

## License

MIT. See `LICENSE`.
