# Contributing

Thanks for your interest in myPal. Bug reports and ideas are welcome through [Issues](https://github.com/RiteshShete/mypal/issues).

The code is published for reference and is **not open source**: no licence is granted, so all rights are reserved by the author. Please open an issue to discuss a change before writing code for a pull request.

## Working on the code

1. Follow the setup in the [README](README.md#setup).
2. Create a branch from `main`.
3. Keep each change small and focused.
4. Before opening a pull request, run `npm run check` and `npm test`. For changes to the Kotlin app, run these in `kotlin/`:
   ```bash
   ./gradlew testDebugUnitTest
   ./gradlew assembleDebug
   ```
   Also run `./gradlew connectedDebugAndroidTest` on a device if you changed the database.

## Guidelines
- **Privacy first.** Personal data never leaves the phone. Don't add analytics, crash reporting or network calls that send user data.
- **Suggestions are evidence-backed.** Anything the app suggests must say why, and must never change the user's plans by itself.
- **Database changes** need a Room migration, an exported schema in `kotlin/app/schemas/`, and a case in `MigrationTest`.
- **New logic needs a unit test**, especially scheduling, time zones and anything that writes data.
- **Match the existing style:** Kotlin, Jetpack Compose, and the shared theme in `ui/theme`.
