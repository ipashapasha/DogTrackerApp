# TellTail

An offline Android app for looking after your pet. You say what you did ("gave a flea pill yesterday evening", "weight eighteen point six") and the app records it, works out when each procedure is due next and reminds you. It also has a keyboard and one-tap marks for when speaking isn't convenient.

The app needs no account and has no network access at all (it doesn't even hold the INTERNET permission). Speech and passport photos are recognized on the phone; audio and photos are never stored or sent anywhere.

## Download

The latest alpha, **[TellTail v0.2.alpha](https://github.com/ipashapasha/TellTail/releases/tag/v0.2.alpha)**: download [TellTail-v0.2.alpha.apk](https://github.com/ipashapasha/TellTail/releases/download/v0.2.alpha/TellTail-v0.2.alpha.apk) and open it on an Android 11+ phone (allow installing apps from your browser or file manager when asked). It installs over v0.1.alpha and keeps your records.

This is an early test build, signed with a development key: a later version signed with the release key won't install over it, so it will need to be uninstalled first. Save a backup to a file before that to keep your records. Earlier builds are on the [releases page](https://github.com/ipashapasha/TellTail/releases).

## Features

- **Voice input.** Say a phrase in Russian or English; a built-in parser turns it into records, with dates ("три дня назад", "last Monday", "14 марта"), weights ("18 и 6", "восемнадцать шестьсот", "41 pounds") and drug names.
  - Confident phrases are saved right away, with a 5-second undo.
  - Several records, a future date, a new drug or a big weight change open a review sheet. There you can correct things by voice ("нет, позавчера") or by tap.
  - Unclear phrases get a follow-up question; anything unrecognized can be kept as a note.
- **What's coming up.** Flea and tick treatment 🦟, deworming 🪱, vaccinations 💉, nail trims ✂️ and baths 🛁, each with its own interval, plus procedures you add yourself with an emoji of your choice. Overdue, this week and later are grouped on the main screen, and a procedure is marked done with one tap.
- **Calendar.** A week or month calendar on the main screen, swiped through by touch: each day shows the emoji of what was done, faded for what's planned and with a dot for what's overdue.
- **Reminders.** A daily notification (around 10:00) for procedures that are due or overdue, with "Mark done" and "In an hour" actions.
- **Home screen widgets.** A 2×2 widget with the most pressing procedure and a 4×2 two-week calendar, both with a button to record by voice. A tap on a day opens the timeline at that date.
- **Timeline.** All records grouped by day, with filters. Swipe a record to edit or delete it; deleting can be undone.
- **Pet profile.** Photo, breed, birth date, microchip and tattoo numbers, a yearly weight chart and the procedure intervals. A short voice onboarding fills in the profile from a single phrase.
- **Passport scan.** Photograph the pages of the paper pet passport with the in-app camera (or pick photos from the gallery). The app reads them on the phone and suggests the breed, the chip number (from its barcode), the tattoo and the history of vaccinations and parasite treatments. Everything is shown for review first: handwriting reads poorly, so those values are marked for checking and missing dates are asked for. On phones with Gemini Nano (AICore) the on-device model also reads the handwriting and Cyrillic text. Works from the Pet tab and from onboarding; the page photos are deleted afterwards.
- **Backup.** Save all data to a JSON file through the system file picker (the phone, Google Drive or any other provider) and restore it later.
- **Languages and accessibility.** Russian and English, switchable in the app. Dark theme, TalkBack labels and actions, and layouts that hold up at large font sizes.

## Tech stack

- Kotlin, Jetpack Compose, Material 3 (custom color scheme, dynamic color off)
- Navigation Compose, ViewModel + `StateFlow`
- Room for storage (schemas exported to `app/schemas/`), DataStore for settings
- WorkManager for reminders and the nightly widget refresh
- Jetpack Glance for the home screen widgets
- Android `SpeechRecognizer` (on-device recognition on Android 12+)
- CameraX for the passport camera; ML Kit text recognition and barcode scanning with bundled models (no downloads, no network)
- ML Kit GenAI Prompt API for Gemini Nano, which runs in the system's AICore service on supported phones
- kotlinx.serialization for the backup file
- No dependency injection framework: a hand-written `AppContainer`

Android 11 (API 30) or newer is required; the app targets API 37.

## Project structure

- `app/` is the Android app:
  - `data/` has the Room database, repositories, settings, photo storage and backup;
  - `ui/` has the Compose screens (Today, Timeline, Pet, onboarding) and the voice sheets;
  - `voice/` wraps the speech recognizer;
  - `scan/` stores the passport page photos and runs text recognition on them;
  - `reminders/` holds the WorkManager worker, notifications and receivers;
  - `widget/` has the home screen widgets and their refresh.
- `parser/` is a pure Kotlin module (no Android dependencies) that turns a phrase into draft records, and the recognized text of passport pages into a draft profile and treatment history. Its tests run on the plain JVM.

## Building and testing

```bash
./gradlew assembleDebug              # build the debug APK
./gradlew installDebug               # install on a connected device or emulator
./gradlew test                       # unit tests for all modules
./gradlew :parser:test               # parser tests only
scripts/device-tests.sh              # instrumented tests on a device, in shards, keeping the app and its data
./gradlew connectedDebugAndroidTest  # the same through Gradle (uninstalls the app afterwards)
./gradlew lint                       # Android lint
./gradlew createDebugUnitTestCoverageReport :parser:jacocoTestReport  # test coverage reports
```

Speech recognition often isn't available on emulators. There, use the keyboard button: typed text goes through the same parser. On a phone, download the offline speech pack for your language in the system speech recognition settings so that recognition works without a network.

## License

TellTail is proprietary software; all rights reserved. See [LICENSE](LICENSE). The source is public for viewing only: copying, modifying, distributing or using it requires prior written permission.

## Third-party assets

The app uses the [Manrope](https://github.com/sharanda/manrope) and [Inter](https://github.com/rsms/inter) fonts under the SIL Open Font License; the license texts are in `app/src/main/assets/licenses/`.
