# Inkey

A swipe keyboard for Android, built for French and English. Common letters are a tap; rarer
letters, accents and symbols are a short swipe on the same key, so the keyboard stays compact
without tiny keys.

<img src="docs/inkey-6x4.png" width="360" alt="Inkey layout"> <img src="docs/inkey-6x4-numbers.png" width="360" alt="Inkey numbers page">

## Layout: Inkey Centre

- 15 letter keys (5 × 3) hold the 15 most frequent letters of French and English combined, in rows
  close to AZERTY and QWERTY: `R T U I O` / `A S E N L` / `D C H M P`.
- The 11 rarer letters are a swipe up, or towards the middle of the keyboard when up is taken; no
  letter needs a swipe outwards off an edge key: `w` ↑ r, `y` ↑ t, `q` ← i, `z` ↑ s, `b` ↑ n,
  `k` ↑ l, `f` ↑ d, `v` ↑ c, `x` → c, `j` ↑ h, `g` → h.
- Some swipes end on the letter that usually comes next: `q` ← i ends on u (qu), `'` → s ends on e
  (c'est), `j` ↑ h ends on e (je).
- Accents: `é` ↑ `è` ↓ `ê` → on e (`ë` ↘, the only diagonal), `à` ↑ `â` → `æ` ↓ on a, `ù` ↑ `û` → `ü` ↓ on u,
  `ô` ↑ `ö` → `œ` ↓ on o, `î` ↑ `ï` ↓ on i, `ç` ↓ on c. Hyphen ← on e, apostrophe → on s.
- Straight swipes get 60° each and diagonals 30°; a key with no diagonals reads every swipe as straight.
- Digits: long-press the top two rows (r 1 … o 5, a 6 … l 0). The delay is a setting (200 ms by default).
- Space bar: slide to move the cursor, swipe ↑ for a no-break space, ↓ for a narrow no-break space.
- 123 key: tap for numbers, ← emoji page, → Greek and maths page (same swipe again to come back), long-press for settings.
- Enter key: ↑ copy, ↓ paste, ← clipboard history.
- Numbers page: on every digit ↑ superscript, ↓ subscript, ← and → fractions. Swipe → on the abc key for the Greek page.
- Greek and maths page (also long-press shift): Greek letters where their Latin twin is.
- Emoji page: 18 families, each emoji's variants on its swipes; long-press a hand for skin tones.

Thumb-Key's *Français FrappeFluide (fr+en)* layout is also included and can be picked in settings.

**Learn mode** (in settings, under Layout): letter keys show only their letters, with the swiped ones
big and white, and the character about to be typed fills the key while swiping. For learning the
layout, and for low vision. Accents, symbols and digits still work, they're just not drawn.

## Features

- True-black theme with rounded keys. Bottom space is auto-detected above the navigation
  buttons (falls back to ¾ of a row), or set by hand in settings.
- Top bar, always one tap away: Firefox Relay, Bitwarden.
- Suggestion strip: paste chip for what you just copied (passwords masked, one-time codes,
  links, emails and phone numbers offered on their own) and Bitwarden suggestions through
  Android's inline autofill.
- Next words: three suggestions for the next word, or the end of the one being typed, in French and English at once.
  They come from small word models inside the app and learn from what you type, on the phone only.
  Unknown words are learned after three uses, and the settings list learned words to edit, add or remove them.
  Long-press a suggestion to never see it again.
- Sentence endings (beta, off by default): when you pause, a language model offers the next few words,
  from the exact letter you stopped at. It stays quiet when it would have to guess.
- Rewrite (beta): select text, then Fix, Shorten, Formal or Friendly, in the language of the text. A single word only gets Fix. The selection is replaced, with an undo.
- The language model behind these, in this order, each optional:
  - An online model, with your own API key (stored encrypted), when there's a connection. Any provider or server that speaks the Anthropic or OpenAI format works.
  - Gemma 4 E2B, downloaded once (2.6 GB) and run by Inkey with LiteRT-LM: offline, in every app. It takes over when the online model is slow or out of reach.
    You choose how long it stays in memory, and the AI page counts how much it ran.
  - Gemini Nano, on phones that have it. Android refuses it while another app is on screen.
- Emoji for the word just typed, results of sums like `24*3=`, and your saved texts, in the same strip.
- Clipboard history (swipe ← on enter): the last 30 copies, with pins. Clips that apps mark as sensitive are skipped.
- Firefox Relay: paste your API key in settings (stored encrypted with the Android Keystore).
  The Relay bar finds the alias made for the current app, searches the others, or creates a new one.
- Firefox extension (in `extension/`): tells the Relay bar which site Firefox shows.
- Text shortcuts, like `@@` → your email, offered above the keys, and expanded when you type space if you like.
- Dictation writes live into the field and stops when you press any key, or after 8 seconds without a word.
  Backspace removes the last word and lets you go on talking. Two engines:
  - Android: the system's on-device recogniser (the same one Samsung's keyboard uses), near instant.
  - Parakeet TDT 0.6B v3 (via sherpa-onnx): downloaded once (about 490 MB), fully offline,
    more accurate and handles French and English in one sentence; takes a moment after you stop.
    While you talk, a sentence settles once the next words confirm it ended, not at each pause.
- Dictated numbers, dates and times are written in digits (15h30, 23 décembre, 20 %), unless you turn it off.
- Optional French spacing (no-break spaces before : ; ! ?) and cleanup of dictations by the same language model (beta).
- Settings are grouped by category: layout and keys, typing, suggestions, text shortcuts, dictation, AI, passwords and aliases, backup.
- Backup: save your settings, text shortcuts and learned words to a file, and restore them after a reinstall or on another phone.
  The file is readable text. API keys, the Firefox pairing code, clipboard history and downloaded models are left out.
- Backspace repeats in two speeds. Emoji panel, haptics, auto-capitalisation, double space → period.
- Internet is used only for Firefox Relay, the model downloads, and the AI provider you add a key for.
  With a key, the text to rewrite, clean up or finish is sent to that provider, never from password fields or private tabs. Without one, nothing you type leaves the phone.

## Install

Inkey needs Android 12 or later.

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

The word models in `app/src/main/assets/` are built by `tools/build_ngrams.py` from sentences of
[Tatoeba](https://tatoeba.org) (CC BY 2.0), in the French-English pairs of [manythings.org/anki](https://www.manythings.org/anki/).
`emoji.tsv` is built by `tools/build_emoji.py` from Unicode CLDR (Unicode License v3).
