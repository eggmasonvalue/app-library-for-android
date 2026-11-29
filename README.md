# App Library for Android

Personal software for a Pixel 10 on Android 17. It brings the parts of iOS App Library that Pixel Launcher lacks, plus one thing iOS doesn't have, as native-looking home-screen widgets:

- **Automatic categories.** On-device Gemini Nano files every app by what it's for.
- **Usage-adaptive tiles.** Each category shows its most-used apps and reorders as usage changes.
- **Category widgets.** Resizable; apps fill the widget and the last slot is a folder with the rest. Three looks: icons on the home grid, icons with the category name, or a see-through card.
- **Create my category.** Describe a category in your own words and get a folder.
- **Refine with text.** Edit the generated categories by typing instructions.
- **Recently Added.** Your newest installs.

Search, suggestions, hidden apps and the A–Z list are left to Pixel Launcher and Pixel search. See `context/DECISIONS.md` for scope.

## Status

v1 is done: sorting, the library, category and Recently Added widgets, and the folder panel. Create my category and Refine with text are next.

## Use

1. Install: `./gradlew :app:installDebug`.
2. Open App Library, allow Usage access, and tap **Sort my apps**. Keep the app open for about four minutes while Gemini Nano works.
3. Add widgets with **Add to Home** in the app, or from the home screen's widget picker. Change a widget's look or category from its **Widget settings**.

Widgets reorder by the last 14 days of use every 30 minutes and whenever you open App Library. New installs get a category the next time you open the app.

## Requirements

- Pixel 10, Android 17, Gemini Nano v4 via AICore (Developer Preview account)
- JDK 21, Android SDK with platform 37

## Development

```bash
export JAVA_HOME=/d/Misc2/00_tools/jdk-21/jdk-21.0.13.1+2
./gradlew spotlessCheck     # Kotlin lint
./gradlew spotlessApply     # Kotlin format
npx markdownlint-cli2       # Markdown lint
```

## License

MIT. See `LICENSE`.
