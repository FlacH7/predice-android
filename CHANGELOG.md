# Changelog

All notable changes to predice_ are documented here.

**Versioning policy.** Until the first signed release is published and
installed, every change accumulates in **1.0** — there is a single version
under construction and it is 1.0. From the first installed release on, each
new version cycle gets its own entry here. CI stamps every build with the
run number: tag `v<N>`, version name `<base>.<N>` (the base version lives in
`app/build.gradle`), so Android updates always move forward.

## [1.2.2] — Unreleased

A more honest top-words list.

### Changed

- **«Tus palabras más usadas» muestra vocabulario de verdad**: la lista
  deja fuera las palabras de menos de 4 letras — preposiciones,
  conjunciones y pronombres (de, la, que, no, me…) que no dicen nada de
  ti — para que el top 10 enseñe tu vocabulario real.

## [1.2.1] — 2026-12-02

In-app update downloads, fixed at the root.

### Fixed

- **The update download never started on MIUI/HyperOS (and can stall on
  any ROM with a low mobile-data size limit)**: the APK was fetched by
  the system DownloadManager, which forces a «wait for WiFi» dialog
  whenever a file exceeds the ROM's *recommended* mobile-data limit — a
  vendor setting that can sit far below our 1-2 MB APK — and then
  silently stalled the (intentionally hidden) download even after the
  user approved mobile data. The app now downloads the APK itself (plain
  HTTP into internal storage, following the GitHub CDN redirect), the
  banner's progress bar shows real bytes, and the finished file goes to
  the Android installer through a FileProvider — no system download UI,
  no notifications, no DownloadManager at all.
- **One less permission**: `DOWNLOAD_WITHOUT_NOTIFICATION` is gone —
  there is nothing to hide when nothing goes through the system
  downloader.

## [1.2.0] — 2026-12-01

Files, Greek shift and a predictable keyboard cycle. Completes three
backlog items; «unlearning on edit» stays in `TODO.md`.

### Added

- **Model export/import as a real file**: «Exportar modelo a Descargas»
  opens the system save dialog right in the Downloads folder with a
  dated name (`predice-modelo-20261201.json`) — no more sharing a wall
  of text to another app. «Importar modelo desde un fichero» offers the
  system file picker (seeded at Downloads, `.json` filter) or pasting
  the JSON text as before. No storage permissions; the model stays a
  plain file the user can see, copy and back up.
- **Greek shift key**: the Greek page (4/4) has its own ⇧ toggling the
  full lowercase and uppercase alphabets — all 24 capitals are now one
  shift away, and lowercase gains the final sigma `ς`. The shift resets
  to lowercase when you leave the page.
- **The keyboard always reopens on the letters page**: focusing a text
  field (new app, new field, new session) never lands on a symbols page
  anymore. The selected language (ES / EN / 中文) is still remembered.

### Changed

- **First AndroidX artifact**: `androidx.activity:activity` brings the
  activity-result APIs (system save dialog / file picker) used by the
  model export/import. Still no appcompat, no material, no network
  libraries — the app's only internet use remains the update checker.

## [1.1.3] — 2026-12-01

Dictionary hygiene cycle.

### Added

- **Dictionary editor** (new «Mi diccionario» screen, reachable from the
  stats panel): search every word the model has learned and clean it up.
  - **Delete**: removes the word and every n-gram containing it, and adds
    it to a **blacklist** so the keyboard never learns or predicts it
    again.
  - **Merge**: moves the word's frequency and n-grams to the correct form
    and records an **auto-correction** — typing the wrong form from now on
    trains the right one. What appears on screen is still exactly what
    you typed; only the learning is redirected.
  - **Possible typos**: an automatic list of rare words (1-2 uses) one
    edit away from your frequent words — merge, delete or mark as
    correct.
  - **Lists management**: review the blacklist and the auto-corrections
    and remove entries from either.
- **Backlog**: new `TODO.md` collects planned features (unlearning on
  edit as context replacement, Greek layout shift key).

## [1.1.2] — 2026-12-01

Update-panel polish cycle.

### Added

- **Download progress bar**: tapping «Descargar e instalar» now shows a
  live progress bar with percentage right in the update banner, polled
  from the system DownloadManager (a local query — no extra network
  use, still no notifications).
- **In-place check result**: the «Actualizaciones» section answers
  directly under «Buscar actualizaciones» — the found version plus an
  «Actualizar ahora» shortcut, or «Ya tienes la última versión» — so
  there is no need to scroll up to the banner.

### Changed

- **Full version everywhere**: the update banner and the keyboard-bar
  notice now show the complete version name (e.g. `1.1.2.22`) instead
  of the bare tag (`v22`), matching the version shown in the
  «Actualizaciones» section. The checker stores it from the release
  title.

## [1.1.1] — 2026-12-01

Math and Greek symbols cycle.

### Added

- **Math symbols page (3/4)**: digits row pinned on top like the other
  symbol pages; below, relations and operations `− ÷ = ≠ ± < ≤ > ≥ ≈`
  and ``^ √ ∞ ∑ ∏ ∫ ∂ π φ`` — ^ as the power key, a proper minus sign
  (U+2212, distinct from the hyphen on page 1), and the constants π and
  φ (e and i are typed from the letter pages).
- **Greek & friends page (4/4)**: the only page without the digits row —
  the 24-letter Greek alphabet needs the space. Full lowercase `α`–`ω`,
  the math-flavoured capitals `Δ Σ Ω Θ` and Hebrew aleph `ℵ`.
- **Page cycling**: the symbols toggle now walks 1 → 2 → 3 → 4 → 1 and
  shows its destination («2/4», «3/4», «4/4», «1/4»); «ABC» still returns
  to letters from any page, and ⌫ keeps its place at the end of row 3.

## [1.1.0] — 2026-12-01

The first feature cycle after the initial release.

### Added

- **Accented vowels on long-press**: holding a vowel pops its variants up
  above the key — ES: á é í ó ú ü; EN: the same plus n → ñ (the EN layout
  has no ñ key). Caps are respected. The pinyin layout has no variants:
  its letters compose pinyin instead.
- **Second symbols page**: «2/2» on the first symbols page opens a second
  one, «1/2» takes you back, and «ABC» returns to letters from either
  page. Both pages keep the digits row in the same position. Page 2:
  ``< > { } [ ] ^ ~ ` | \ € ¡ ¿ ° × © ® ™``.
- **Manual update check**: new "Actualizaciones" section in the panel with
  the installed version, the last check date and a «Buscar
  actualizaciones» button — the automatic daily check still runs.
- **Feedback from the app**: «Reportar un problema» / «Sugerir una idea»
  open a pre-filled GitHub issue draft in the browser (app version,
  device and Android version included). The app sends nothing by itself;
  no tokens, no new permissions.

## [1.0] — 2026-11-30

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
