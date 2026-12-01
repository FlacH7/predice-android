# predice_ — an Android keyboard that learns how you write

An Android keyboard (IME) that trains **while you type in WhatsApp,
Telegram, notes or any other app**. It predicts your next word in the
candidate bar; the app itself is just the panel where you check your stats.

**100% local by design.** The only internet connection the app ever makes
is the update check: once a day (or when you tap «Buscar actualizaciones»)
it reads this repo's public releases and, only if you tap the banner,
downloads the new APK. The feedback buttons simply open a pre-filled
GitHub issue draft in your browser — the app sends nothing by itself.
Nothing you type ever leaves the phone. Password fields are never
recorded.

## How it works

- **Keyboard (`PrediceIME`)**: Gboard-style configurable layouts — **ES (with
  ñ)**, **EN** and **中文 (pinyin)** — cycled with the **🌐** key. You enable
  or disable them in the app panel.
- **Accents on long-press**: hold a vowel and its variants pop up above the
  key — ES: `á é í ó ú ü`; EN: the same plus `n → ñ` (the EN layout has no
  ñ key). Caps are respected. The pinyin layout has no variants.
- **Four symbols pages**: **?123** opens page 1 (`1-0`, `@ # $ % & * - + ( )`,
  `= / _ : ; " ' ! ?`); the **«n/4»** key cycles 1 → 2 → 3 → 4 → 1 (it shows
  the page it takes you to) and **ABC** returns to letters from any page.
  Page 2: ``< > { } [ ] ^ ~ ` | \ € ¡ ¿ ° × © ® ™``. Page 3 is math, with
  the digits row pinned on top: `− ÷ = ≠ ± < ≤ > ≥ ≈` and
  ``^ √ ∞ ∑ ∏ ∫ ∂ π φ`` (^ for powers, a proper minus sign, π and φ as
  constants). Page 4 is Greek & friends — the only page without the digits
  row, since the alphabet needs the room: `α`–`ω` lowercase, the math
  capitals `Δ Σ Ω Θ` and `ℵ`.
- **Real pinyin mode**: with the 中文 layout active you type a syllable
  (`ni`, `hao`, `zhong`…) and the candidate bar shows the **most frequent
  hanzi** (你, 好, 中…). Space accepts the first candidate; `nv`/`lv` cover
  nü/lü. Every confirmed character **also trains the model**: over time it
  learns which Chinese characters you use and in which context.
- **Continuous learning**: every word you finish (space, period, enter…)
  trains an n-gram model (unigrams + bigrams + trigrams with backoff).
- **Truly multilingual**: it learns what you write exactly as you write it —
  spanglish, anglicisms, language mixes — and **never corrects you**. Type
  "voy al gym después del meeting" and it will learn to predict `gym` after
  "voy al".
- **Model readiness**: until it collects 250 words and 40 distinct ones, the
  keyboard shows a training progress bar. When it gets there it tells you in
  the moment and predictions appear (next word from context + completion of
  the word you are typing). Tapping a suggestion inserts it and
  **reinforces** the model.
- **Panel (`MainActivity`) — what your messages say about you**: a narrative
  **portrait** (dominant day-part, strong weekday, record day, questions vs
  exclamations, sentence length, your filler word, saved keystrokes, streak),
  your **week** activity, a 30-day cumulative **evolution** chart, a 24-hour
  **writing clock** (madrugada/mañana/tarde/noche as a glowing ring), a
  highlighted **saved keystrokes** card with word/time equivalences,
  **punctuation & tone** (periods, commas, !, ?, average sentence length),
  **vocabulary** (lexical diversity, words used once, % with ñ and with
  accents), your most used words, favorite two-word turns, **set phrases**
  (trigrams) and **filler words** (frequent short words minus function
  words). Plus: model status, **keyboard language** toggles (ES / EN / 中文),
  an **updates** section with manual check, **feedback** buttons, JSON
  export/import of the model and a full wipe.
- **Dictionary editor (`DictionaryActivity`) — «Mi diccionario»**: search
  every learned word, **delete** the ones you don't want (they go to a
  blacklist and are never learned again), or **merge** typos into the
  correct form as auto-corrections — type `bailw`, the model trains
  `baile`; what appears on screen is never touched. An automatic
  **possible typos** list spots rare words one edit away from your
  frequent ones.

## Updates (self-updating)

The app updates itself from this repo's GitHub releases:

- Once a day (first use after midnight) the app reads the **latest release**
  through the public GitHub API; the «Buscar actualizaciones» button in the
  panel forces the same check on demand. That is the only network request
  the app makes.
- If a newer version exists, a banner appears in the panel — and once a day,
  for a few seconds, in the keyboard bar. Both show the full version name
  (e.g. `1.1.2.22`). **No notifications, ever.**
- Tapping **«Descargar e instalar»** downloads the APK with the system
  download manager — with a live progress bar inside the banner — and
  opens the Android installer, where you confirm. The «Actualizaciones»
  section also answers in place under «Buscar actualizaciones» (found
  version + shortcut, or «Ya tienes la última versión»). Your model and
  stats are preserved across updates.
- Every CI run stamps `versionCode = <run number>` and publishes a signed
  release tagged `v<run number>` (version name `<base>.<run number>` — the
  base version lives in `app/build.gradle`), so versions increase
  monotonically and Android accepts each update (same signing key
  everywhere). Updates always download the full APK — it is tiny, and
  Android signs apps as a block, so delta patches are not possible outside
  an app store.
- **Versioning policy**: until the first signed release is installed, every
  change accumulates in **1.0**. From then on, each new version cycle gets
  its own entry in `CHANGELOG.md`.

The release keystore lives only as GitHub Actions secrets
(`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_PASSWORD`, `KEY_ALIAS`).

## Feedback

The panel has two buttons — **«Reportar un problema»** and **«Sugerir una
idea»** — that open a **pre-filled GitHub issue draft** in your browser:
app version, device and Android version are already filled in, you just
describe what happened and hit submit (a GitHub account is needed, since
issues live in this repo). The app itself sends nothing: it is just a URL,
no token and no extra permissions — the "internet only for updates" rule
stays intact.

## Install & enable

1. Install the APK (see "Building" below). **Always install a release APK
   signed with the release key** — only those can be updated by the app
   itself later.
2. Open **predice_** and tap **«1 · Activar teclado en Ajustes»** → enable
   *predice_* in the keyboard list.
3. Tap **«2 · Elegir predice_ como teclado»** and pick it.
4. Open WhatsApp/Telegram/whatever and type as usual. The keyboard learns on
   its own; you only come back to the app to look at the metrics.

## Building the APK

### GitHub Actions (recommended)

Every push to `main` runs `.github/workflows/build-apk.yml`: it stamps the
version from the run number, builds the release APK, signs it with the
release keystore (from repo secrets) and publishes a **GitHub release**
(tag `v<run number>`, title `predice_ <version>`) with
`predice_v<version>.apk` attached. Grab it from **Releases** or
from the run's **predice-release-apk** artifact.

### Local

Requires JDK 17 and the Android SDK (platform 34):

```bash
gradle assembleDebug
# APK at app/build/outputs/apk/debug/app-debug.apk
```

Debug builds use a throwaway debug key: they install fine, but they cannot
be updated by a release build (different signature).

## Structure

```
app/src/main/java/com/predice/ime/
    PrediceIME.kt          → keyboard service: dynamic key construction,
                             letters/symbols pages («n/4» cycling), long-press
                             accent popup, language cycling (🌐), pinyin
                             mode, live training, password detection
    PredictorEngine.kt     → n-gram engine + statistics (hours, punctuation,
                             diversity, filler words…) + persistence
                             (SharedPreferences, exportable JSON)
    UpdateChecker.kt       → daily + manual update check against GitHub
                             releases + DownloadManager install flow (the
                             only code that touches the network)
    KeyboardLayouts.kt     → ES / EN / 中文 layouts, the four symbols pages,
                             long-press accent tables and enabled-language
                             preferences
    PinyinData.kt          → pinyin → hanzi table (406 syllables, ordered
                             by frequency)
app/src/main/java/com/predice/app/
    MainActivity.kt        → metrics panel + update banner with download
                             progress + manual check + feedback buttons +
                             model management
    DictionaryActivity.kt  → «Mi diccionario»: search learned words, delete
                             (blacklist) or merge (auto-corrections), and
                             the automatic possible-typos list
app/src/main/res/
    layout/keyboard_view.xml → empty rows (filled by the IME) +
                               candidate/training bar
    xml/method.xml           → IME declaration
web/                       → original web prototype (historical; the app is
                             native and does not depend on it)
```

## Changelog

Release history lives in [`CHANGELOG.md`](CHANGELOG.md): 1.0 is the first
published release; new cycles (1.1.0 and on) get their own entries.

## Honest notes & limits

- The model does not "unlearn" while you type: deleting text does not
  subtract training (it is incremental by design). What you can do is clean
  it up afterwards in «Mi diccionario» — delete words (blacklisted forever)
  or merge them into the correct form. To start over entirely, use «Borrar
  todo». (Deleted/merged words disappear from predictions and future
  training; the historical day/hour aggregates keep their raw counts.)
- The update checker is the only internet user in the app; the model, the
  stats and everything you type stay on the device. The feedback buttons
  just open a URL in your browser — the app sends nothing itself.
- In pinyin mode every confirmed hanzi trains as a token; discarding a
  composition without confirming (switching language or page) trains nothing.
- All statistics count from first use of the app; the model format keeps
  older saved data compatible.
- The main punctuation (`,`, `.`, space, enter) has its own key; accented
  vowels appear on long-press; the rest of the symbols live on the four
  `?123` pages.
