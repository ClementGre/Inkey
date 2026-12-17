# Inkey

A swipe keyboard for Android, built for French and English. Common letters are a tap; rarer
letters, accents and symbols are a short swipe on the same key, so the keyboard stays compact
without tiny keys.

<img src="docs/inkey-6x4.png" width="360" alt="Inkey 6×4 layout"> <img src="docs/inkey-6x4-numbers.png" width="360" alt="Inkey numbers page">

## Layout: Inkey 6×4

- 15 letter keys (5 × 3) hold the 15 most frequent letters of French and English combined:
  `e a s i t n r o u l d c m p h`.
- The 11 rarer letters are straight swipes next to a letter they often go with:
  `q` ← u, `w` ← o, `k` → l, `g` ↓ d, `x` ← c, `v` ← n, `z` ↓ s, `j` ↓ t, `b` → p, `y` ← i, `f` ← r.
- Accents follow their shape on every vowel: ↖ grave (è à ù), ↑ circumflex (ê â û î ô),
  ↗ acute (é), ↓ diaeresis (ë ü ï) and cedilla (ç).
- Apostrophe → and hyphen ← on `e`. Comma and period carry the rest of the punctuation.
- Side column: backspace (swipe ← deletes a word), shift (tap again for caps lock), enter.
- Bottom row: comma, space (slide to move the cursor), period, dictation, `123`
  (swipe ↑ copy, ↓ paste; other swipes: select all, cut, undo, redo).

Thumb-Key's *Français FrappeFluide (fr+en)* layout is also included and can be picked in settings.

## Features

- True-black theme with rounded keys. Bottom space is auto-detected above the navigation
  buttons (falls back to ¾ of a row), or set by hand in settings.
- Top bar, always one tap away: clipboard history, Firefox Relay, Bitwarden, tools.
- Suggestion strip: paste chip for what you just copied (passwords masked, one-time codes,
  links, emails and phone numbers offered on their own) and Bitwarden suggestions through
  Android's inline autofill.
- Clipboard history: the last 30 copies, with pins. Clips that apps mark as sensitive are skipped.
- Firefox Relay: paste your API key in settings (stored encrypted with the Android Keystore).
  The Relay bar finds the alias made for the current app, searches the others, or creates a new one.
- Firefox extension (in `extension/`): tells the Relay bar which site Firefox shows.
- Text shortcuts, like `@@` → your email, expanded when you type space.
- Dictation writes live into the field and stops when you press any key. Two engines:
  - Android: the system's on-device recogniser (the same one Samsung's keyboard uses), near instant.
  - Parakeet TDT 0.6B v3 (via sherpa-onnx): downloaded once (about 490 MB), fully offline,
    more accurate and handles French and English in one sentence; takes a moment after you stop.
- Backspace repeats in two speeds. Emoji panel, haptics, auto-capitalisation, double space → period.
- Internet is used only for Firefox Relay and the one-time model download.

## Install

Every push to `main` builds a debug APK: open the latest run under **Actions** and download
`inkey-debug-apk`. Tags like `v0.1.0` publish a release APK under **Releases**.

Then open Inkey, enable it, choose it as the keyboard, and allow the microphone.
For Bitwarden suggestions: Bitwarden → Settings → Autofill → Autofill services → turn on, display "Inline".

## Build

JDK 21 and the Android SDK (compileSdk 37.1).

```
./gradlew :core:test :app:assembleDebug
./gradlew :app:recordPaparazziDebug   # re-render the screenshots in app/src/test/snapshots
```

`core/` is plain Kotlin (layouts, gestures, text helpers) with unit tests; `app/` is the
Android input method service and settings, in Jetpack Compose.

## Licence

AGPL-3.0. The FrappeFluide layout comes from [Thumb-Key](https://github.com/dessalines/thumb-key)
(AGPL-3.0); the Inkey layout and the rest of the app are original.
