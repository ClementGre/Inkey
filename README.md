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
- Bottom row: comma, dictation, space (slide to move the cursor), period, `123`
  (swipes on it: select all, copy, cut, paste, undo, redo).

Thumb-Key's *Français FrappeFluide (fr+en)* layout is also included and can be picked in settings.

## Features

- True-black theme with rounded keys, built to sit above Samsung's navigation buttons.
- Suggestion strip: paste chip for what you just copied (passwords masked, one-time codes,
  links, emails and phone numbers offered on their own), Bitwarden suggestions through
  Android's inline autofill, and a Bitwarden button.
- Dictation (interim): Android's on-device speech recognition, French or English
  (long-press the mic to switch). A local Parakeet model is planned.
- Emoji panel, tools panel, haptics, auto-capitalisation, double space → period.
- No internet permission.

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
