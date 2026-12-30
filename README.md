# Thumbolt

<picture><source media="(prefers-color-scheme: dark)" srcset="art/thumbolt-dark.svg"><img alt="Thumbolt" src="art/thumbolt-light.svg" width="420"></picture>

An Android keyboard that learns where your thumbs land, fixes only what was clearly a slip, and has no internet permission.

- **Typing:** letters appear on touch, every overlapping touch gives exactly one letter, and hidden key targets move to where you really hit them. It works for any language or mix.
- **Autocorrect:** Off, Gentle or Full. It weighs where the thumbs landed against which words are common and which ones you use, all on the phone. Delete takes a fix back and remembers it. Missed spaces have a dial of their own: alsomake becomes also make. A wand beside the menu lights up when a message could be better, and one tap does all of it. Suggests words and emoji, each with its own switch.
- **Money symbols:** two side by side on the first symbols page and four on the second. Any symbol, or your own letters, can go in any place, whatever your region.
- **Speed test:** colors every letter, says what is wrong, and lists the words that went wrong. Punctuation, capitals, numbers and difficulty are yours to choose.
- **Per app:** theme, size, sound, voice, autocorrect and more can differ in any app.
- **Between apps:** half-typed text and recent copies follow you, and the strip above the keys changes with the app.
- **Looks:** themes that differ in shape, material, movement and sound, an editor for every detail, and a button that makes a new one.
- **Voice:** talk and tap in the same message, through the phone's own speech service.

## Download

[Thumbolt.apk](https://github.com/gazzycodes/thumbolt/raw/apk/Thumbolt.apk), for Android 8 and newer. Open it on the phone, install, then follow the two steps the app shows.

**Coming from My Keyboard**, as Thumbolt was called before: Thumbolt is a new app for Android, so install it beside the old one and open it. It offers to bring your settings, themes and learned words over, and your drafts, copies and history if you tick them. After that the old one can go.

With [LinkWand](https://github.com/gazzycodes/linkwand) on the phone and on a Windows PC, new copies can go to the PC by themselves. The keyboard hands them to that app on the phone and still has no internet permission. Private copies stay, and one switch in the menu turns it off.

## How it is put together

| Folder | What it holds |
|---|---|
| `app/src/main/kotlin/.../core` | Keys, languages, the touch model, autocorrect, finger handling, saved text. No drawing. |
| `.../ime` | The keyboard on screen, its panels, and the Android service. |
| `.../look` | Themes and everything that can be changed in one. |
| `.../voice` | Listening, spoken edits, spelling other scripts in Latin letters. |
| `.../ui` | The app's own pages. |
| `app/src/androidTest` | Uses the keyboard with real touches over another app, on real Android. |
| `tools/local` | Compiles and tests without an Android SDK, and draws pictures of every screen. |

The app uses only Android and Kotlin, no other libraries.

## Building

`./gradlew :app:assembleRelease`. The result is signed with a test key. The key for released builds is not in this repository and never should be.

For a store, use `./gradlew :app:assembleRelease -Pstore`. It refuses to build until `RECORDER` in `core/Trace.kt` is false, which takes out the problem recorder: a flag above the keys that marks odd moments while the app is being developed. Records people send never belong in this repository.

See `CREDITS.md` for the open data and icons inside.
