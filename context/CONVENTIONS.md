# Conventions

- Write Kotlin; build in-app UI with Jetpack Compose Material 3 Expressive (`material3` from the Compose BOM).
- Declare every dependency and plugin version in `gradle/libs.versions.toml`.
- Build with JDK 21: `export JAVA_HOME=/d/Misc2/00_tools/jdk-21/jdk-21.0.13.1+2`.
- Format Kotlin: `./gradlew spotlessApply`.
- Lint Kotlin: `./gradlew spotlessCheck`.
- Lint Markdown: `npx markdownlint-cli2`.
- Test on the Pixel 10 over adb (`adb devices -l`); never change device state without the owner's consent.
- Cite only official Google/Android/Apple docs or adb output from the device for platform claims.
- Take every colour from a dynamic palette role (`createThemedRemoteColor` in widgets, `colorScheme()` in activities); pick roles by Material 3 meaning.
- Fade a themed widget colour with a layer `alpha` modifier, never `RemoteColor.copy(alpha)`.
- Set text in the OS families: `SystemFonts` in widgets, `AppTheme` in activities.
- Widgets draw persisted state, installed apps and usage only; never call Gemini Nano from a widget path.
- Log with tag `AppLibrary`.
