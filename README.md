# predice_ — an Android keyboard that learns how you write

An Android keyboard (IME) that trains **while you type in WhatsApp,
Telegram, notes or any other app**. It predicts your next word in the
candidate bar; the app itself is just the panel where you check your stats.

**100% local by design: the app does not even declare the internet
permission.** Nothing you type ever leaves the phone. Password fields are
never recorded.

## How it works

- **Keyboard (`PrediceIME`)**: Gboard-style configurable layouts — **ES (with
  ñ)**, **EN** and **中文 (pinyin)** — cycled with the **🌐** key. You enable
  or disable them in the app panel. The **?123** key opens the **numbers and
  symbols page** (`1-0`, `@ # $ % & * ( ) _ + = / : ; " ' ! ?`) and **ABC**
  switches back to letters.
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
  JSON export/import of the model and a full wipe.

## Install & enable

1. Install the APK (see "Building" below).
2. Open **predice_** and tap **«1 · Activar teclado en Ajustes»** → enable
   *predice_* in the keyboard list.
3. Tap **«2 · Elegir predice_ como teclado»** and pick it.
4. Open WhatsApp/Telegram/whatever and type as usual. The keyboard learns on
   its own; you only come back to the app to look at the metrics.

## Building the APK

### GitHub Actions (recommended)

The token used to bootstrap this repo could not write to
`.github/workflows/`, so the workflow lives at `ci/build-apk.yml`. Enable it
once (1 minute):

1. Open `ci/build-apk.yml` on GitHub → pencil (Edit).
2. Rename the file to `.github/workflows/build-apk.yml`.
3. Commit. From then on every push builds the APK: **Actions** tab → *Build
   APK* run → artifact **predice-debug-apk**.

### Local

Requires JDK 17 and the Android SDK (platform 34):

```bash
gradle assembleDebug
# APK at app/build/outputs/apk/debug/app-debug.apk
```

## Structure

```
app/src/main/java/com/predice/ime/
    PrediceIME.kt          → keyboard service: dynamic key construction,
                             letters/symbols pages, language cycling (🌐),
                             pinyin mode, live training, password detection
    PredictorEngine.kt     → n-gram engine + statistics (hours, punctuation,
                             diversity, filler words…) + persistence
                             (SharedPreferences, exportable JSON)
    KeyboardLayouts.kt     → ES / EN / 中文 layouts, symbols page and
                             enabled-language preferences
    PinyinData.kt          → pinyin → hanzi table (406 syllables, ordered
                             by frequency)
app/src/main/java/com/predice/app/
    MainActivity.kt        → metrics panel + model management
app/src/main/res/
    layout/keyboard_view.xml → empty rows (filled by the IME) +
                               candidate/training bar
    xml/method.xml           → IME declaration
web/                       → original web prototype (historical; the app is
                             native and does not depend on it)
```

## Honest notes & limits

- The model does not "unlearn": deleting text does not subtract training (it
  is incremental by design). To start over, use «Borrar todo».
- It is a debug APK (signed with the debug certificate): Android will ask
  you to allow unknown sources when installing.
- In pinyin mode every confirmed hanzi trains as a token; discarding a
  composition without confirming (switching language or page) trains nothing.
- All statistics count from first use of the app; the model format keeps
  older saved data compatible.
- The main punctuation (`,`, `.`, space, enter) has its own key; the rest of
  the symbols live on the `?123` page.
