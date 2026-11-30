# Changelog

All notable changes to predice_ are documented here.

**Versioning policy.** Until the first signed release is published and
installed, every change accumulates in **1.0** — there is a single version
under construction and it is 1.0. From the first installed release on, each
new version cycle gets its own entry here. CI stamps every build with the
run number: tag `v<N>`, version name `<base>.<N>` (the base version lives in
`app/build.gradle`), so Android updates always move forward.

## [1.0] — Unreleased

The first installable version. Everything so far lives here.

### Added

- **Keyboard (IME) that learns while you type in any app**: n-gram model
  (unigrams + bigrams + trigrams with backoff) trained on every finished
  word; password fields are never recorded.
- **Layouts**: ES (with ñ), EN and 中文 (pinyin), cycled with the 🌐 key and
  toggleable from the panel; numbers & symbols page (?123 ↔ ABC).
- **Real pinyin mode**: type a syllable, the candidate bar shows hanzi by
  frequency; space accepts the first candidate and every confirmed
  character also trains the model.
- **It never corrects you**: it learns spanglish, anglicisms and language
  mixes exactly as you write them.
- **Stats panel** — what your messages say about you: narrative portrait,
  week activity, 30-day evolution chart, 24-hour writing clock, saved
  keystrokes card with word/time equivalences, punctuation & tone,
  vocabulary (diversity, hapax, ñ/tilde share), top words, favorite turns
  of phrase, set phrases, filler words, keyboard language toggles, JSON
  export/import and full wipe.
- **Self-update system**: once-a-day check of this repo's public releases
  (the app's only internet use), peach banner in the panel plus a discreet
  once-a-day notice in the keyboard bar — never a system notification.
  Downloads the full signed APK with the system DownloadManager and
  installs it after your confirmation; model and stats are preserved.
- **CI**: every push builds the APK on GitHub Actions; with the release
  secrets configured it signs it with the release keystore and publishes a
  GitHub release `v<N>` per run.

### Fixed

- The app declared its main screen as `.MainActivity`, which Android
  resolved against the `com.predice.ime` namespace — but the class lives
  in `com.predice.app`, so the app closed instantly on launch
  (ClassNotFoundException). The activity is now fully qualified
  (`com.predice.app.MainActivity`). Compilation never caught it because
  manifest class names are not checked at build time; it surfaced on the
  first real install (v1.0.12).
- Keyboard never appeared when set as default IME: on some devices (seen
  on a Redmi Note 15 Pro with HyperOS) the system calls the service's
  `onStartInput()` BEFORE `onCreateInputView()`, and the service touched
  the candidate-bar views — still-uninitialized `lateinit` properties —
  dying with `UninitializedPropertyAccessException` before the keyboard
  could ever show (uninstalling brought the stock keyboard back). All
  view access from `onStartInput()` is now guarded until the input view
  exists, and the bar re-syncs the moment the view is created. Found via
  adb logcat on v1.0.14. Separately, the dead `insetTop`/`insetBottom`
  attributes were removed from the unused key styles as cleanup (all key
  styling lives in `PrediceIME.key()`); that change alone did NOT fix
  the crash, contrary to what was first believed.
