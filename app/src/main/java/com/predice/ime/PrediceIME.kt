package com.predice.ime

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView

/**
 * predice_ — a keyboard that learns how you write.
 *
 * Trains an n-gram model on every word you type in ANY app
 * (WhatsApp, Telegram, notes…). Password fields are never recorded.
 * Learning is 100% on-device; the only network use is the daily
 * update check (see UpdateChecker).
 *
 * Configurable layouts (ES / EN / 中文 pinyin) via the 🌐 key, long-press
 * accent variants (á é í ó ú ü — plus ñ on the EN layout), four numbers
 * & symbols pages (?123 ↔ ABC, «n/4» cycles 1 → 2 → 3 → 4 → 1: page 3 is
 * math, page 4 Greek & friends with its own ⇧ for lowercase/uppercase)
 * and a real pinyin mode:
 * type "ni", the bar shows 你 as a candidate, and the model learns
 * your Chinese characters too.
 */
class PrediceIME : InputMethodService() {

    private enum class Page { LETTERS, SYMBOLS, SYMBOLS2, SYMBOLS3, SYMBOLS4 }

    private enum class KeyKind {
        LETTER, SYMBOL, SEP, SPACE, ENTER, SHIFT, BACKSPACE, GLOBE,
        TO_SYMBOLS, TO_LETTERS, SYMBOL_PAGE_TOGGLE
    }

    private lateinit var engine: PredictorEngine
    private val handler = Handler(Looper.getMainLooper())

    // ---- views ----
    private lateinit var candidateViews: List<TextView>
    private lateinit var trainingPanel: LinearLayout
    private lateinit var trainingLabel: TextView
    private lateinit var trainingProgress: TextView
    private lateinit var trainingBarFg: View
    private lateinit var candidatesRow: LinearLayout
    private lateinit var rows: List<LinearLayout>
    private var shiftKeys = ArrayList<Button>()
    private var letterKeys = ArrayList<Button>()

    // long-press accent popup (at most one at a time)
    private var variantPopup: PopupWindow? = null

    // ---- layouts / pages ----
    private var layouts: List<KbLayout> = listOf(KeyboardLayouts.ES)
    private var layoutIndex = 0
    private var page = Page.LETTERS

    private val currentLayout: KbLayout
        get() = layouts[layoutIndex.coerceIn(0, layouts.size - 1)]
    private val pinyinMode: Boolean
        get() = page == Page.LETTERS && currentLayout.pinyin

    // ---- editing state ----
    private var currentPartial = StringBuilder()
    private var pinyinBuf = StringBuilder()
    private var caps = false
    private var greekCaps = false // ⇧ on the Greek page: lowercase ↔ uppercase
    private var passwordField = false
    private var noSuggestField = false
    private var readyAnnounced = false
    private var lastShownCount = 0

    // periodic save when there are changes
    private val saveTick = object : Runnable {
        override fun run() {
            engine.saveIfDirty()
            handler.postDelayed(this, 4000)
        }
    }

    override fun onCreate() {
        super.onCreate()
        engine = PredictorEngine(this)
        engine.load()
        handler.postDelayed(saveTick, 4000)
    }

    override fun onCreateInputView(): View {
        val view = layoutInflater.inflate(R.layout.keyboard_view, null)

        candidatesRow = view.findViewById(R.id.candidates_row)
        trainingPanel = view.findViewById(R.id.training_panel)
        trainingLabel = view.findViewById(R.id.training_label)
        trainingProgress = view.findViewById(R.id.training_progress)
        trainingBarFg = view.findViewById(R.id.training_bar_fg)
        candidateViews = listOf(
            view.findViewById(R.id.cand0),
            view.findViewById(R.id.cand1),
            view.findViewById(R.id.cand2),
        )
        candidateViews.forEach { tv ->
            tv.setOnClickListener {
                val word = tv.text.toString()
                if (word.isNotEmpty()) acceptSuggestion(word)
            }
        }

        rows = listOf(
            view.findViewById(R.id.row1),
            view.findViewById(R.id.row2),
            view.findViewById(R.id.row3),
            view.findViewById(R.id.row4),
        )

        loadLayouts()
        buildKeys()
        // reflect the model state on the bar right away — a prior
        // onStartInput may have skipped updateCandidates() because the
        // view did not exist yet
        updateCandidates()
        return view
    }

    private fun loadLayouts() {
        layouts = KeyboardLayouts.enabled(this)
        layoutIndex = KeyboardLayouts.savedIndex(this).coerceIn(0, layouts.size - 1)
    }

    // ---- dynamic key construction ----

    private fun buildKeys() {
        rows.forEach { it.removeAllViews() }
        shiftKeys.clear()
        letterKeys.clear()

        if (page == Page.LETTERS) {
            val l = currentLayout
            l.rows[0].forEach { rows[0].addView(key(it, KeyKind.LETTER)) }
            l.rows[1].forEach { rows[1].addView(key(it, KeyKind.LETTER)) }
            rows[2].addView(key("⇧", KeyKind.SHIFT, wide = true))
            l.rows[2].forEach { rows[2].addView(key(it, KeyKind.LETTER)) }
            rows[2].addView(key("⌫", KeyKind.BACKSPACE, wide = true))
        } else {
            val sym = when (page) {
                Page.SYMBOLS -> KeyboardLayouts.SYMBOL_ROWS
                Page.SYMBOLS2 -> KeyboardLayouts.SYMBOL_ROWS_2
                Page.SYMBOLS3 -> KeyboardLayouts.SYMBOL_ROWS_3
                else -> if (greekCaps) KeyboardLayouts.GREEK_ROWS_UPPER
                else KeyboardLayouts.GREEK_ROWS_LOWER
            }
            sym[0].forEach { rows[0].addView(key(it, KeyKind.SYMBOL)) }
            sym[1].forEach { rows[1].addView(key(it, KeyKind.SYMBOL)) }
            // the Greek page gets its own ⇧ (full uppercase alphabet);
            // the other pages pack their third row up to the ⌫
            if (page == Page.SYMBOLS4) rows[2].addView(key("⇧", KeyKind.SHIFT, wide = true))
            sym[2].forEach { rows[2].addView(key(it, KeyKind.SYMBOL)) }
            rows[2].addView(key("⌫", KeyKind.BACKSPACE, wide = true))
        }

        // bottom row: identical on all pages except the page toggles —
        // symbols pages also carry the «n/4» switch, which shows the page
        // it will take you to and wraps around after page 4
        rows[3].addView(key("🌐 " + currentLayout.label, KeyKind.GLOBE, wide = true))
        if (page != Page.LETTERS) {
            rows[3].addView(
                key(
                    when (page) {
                        Page.SYMBOLS -> "2/4"
                        Page.SYMBOLS2 -> "3/4"
                        Page.SYMBOLS3 -> "4/4"
                        else -> "1/4"
                    },
                    KeyKind.SYMBOL_PAGE_TOGGLE,
                    wide = true
                )
            )
        }
        rows[3].addView(
            key(
                if (page == Page.LETTERS) "?123" else "ABC",
                if (page == Page.LETTERS) KeyKind.TO_SYMBOLS else KeyKind.TO_LETTERS,
                wide = true
            )
        )
        rows[3].addView(key(",", KeyKind.SEP, wide = true))
        rows[3].addView(key("espacio", KeyKind.SPACE, space = true))
        rows[3].addView(key(".", KeyKind.SEP, wide = true))
        rows[3].addView(key("↵", KeyKind.ENTER, wide = true))

        updateShiftVisual()
    }

    private fun dp(v: Float): Int = (v * resources.displayMetrics.density).toInt()

    private fun key(label: String, kind: KeyKind, wide: Boolean = false, space: Boolean = false): Button {
        val b = Button(this)
        b.text = label
        b.isAllCaps = false
        b.textSize = if (space) 13f else if (wide) 13f else 17f
        b.setTextColor(if (space) 0xFFA8A49D.toInt() else 0xFFF5F2EE.toInt())
        b.setBackgroundResource(R.drawable.key_bg)
        b.setMinimumWidth(0)
        b.setMinimumHeight(0)
        b.setPadding(0, 0, 0, 0)
        val weight = if (space) 5f else if (wide) 1.7f else 1f
        b.layoutParams = LinearLayout.LayoutParams(0, dp(52f), weight).apply {
            marginStart = dp(2.5f)
            marginEnd = dp(2.5f)
        }

        when (kind) {
            KeyKind.LETTER -> {
                b.tag = label
                letterKeys.add(b)
                b.setOnClickListener { onLetter(label) }
                // long-press: accent variants for this layout (á é í ó ú ü, ñ in EN)
                val vars = KeyboardLayouts.variants(currentLayout.id, label)
                if (vars.isNotEmpty()) {
                    b.setOnLongClickListener { showVariants(b, vars); true }
                }
            }
            KeyKind.SYMBOL -> b.setOnClickListener { onSymbol(label) }
            KeyKind.SEP -> b.setOnClickListener { onSeparator(label) }
            KeyKind.SPACE -> b.setOnClickListener { onSpace() }
            KeyKind.ENTER -> b.setOnClickListener { onSeparator("\n") }
            KeyKind.SHIFT -> {
                shiftKeys.add(b)
                b.setOnClickListener { onShift() }
            }
            KeyKind.BACKSPACE -> wireBackspace(b)
            KeyKind.GLOBE -> b.setOnClickListener { onGlobe() }
            KeyKind.TO_SYMBOLS -> b.setOnClickListener { switchPage(Page.SYMBOLS) }
            KeyKind.TO_LETTERS -> b.setOnClickListener { switchPage(Page.LETTERS) }
            KeyKind.SYMBOL_PAGE_TOGGLE -> b.setOnClickListener {
                switchPage(
                    when (page) {
                        Page.SYMBOLS -> Page.SYMBOLS2
                        Page.SYMBOLS2 -> Page.SYMBOLS3
                        Page.SYMBOLS3 -> Page.SYMBOLS4
                        else -> Page.SYMBOLS
                    }
                )
            }
        }
        return b
    }

    private fun wireBackspace(b: Button) {
        b.setOnClickListener { onBackspace() }
        // continuous delete while held
        val repeat = object : Runnable {
            override fun run() { onBackspace(); handler.postDelayed(this, 60) }
        }
        b.setOnLongClickListener {
            handler.postDelayed(repeat, 400)
            true
        }
        b.setOnTouchListener { _, ev ->
            if (ev.action == MotionEvent.ACTION_UP ||
                ev.action == MotionEvent.ACTION_CANCEL
            ) handler.removeCallbacks(repeat)
            false
        }
    }

    // ---- long-press accent variants ----

    /**
     * Small strip shown above the pressed key with its variants
     * (á é í ó ú ü…); tapping one commits it, respecting caps.
     */
    private fun showVariants(anchor: Button, variants: List<String>) {
        variantPopup?.dismiss()
        val strip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundResource(R.drawable.candidate_bg)
            setPadding(dp(4f), dp(4f), dp(4f), dp(4f))
        }
        variants.forEach { v ->
            strip.addView(Button(this).apply {
                text = if (caps) v.uppercase() else v
                isAllCaps = false
                textSize = 18f
                setTextColor(0xFFF5F2EE.toInt())
                setBackgroundResource(R.drawable.key_bg)
                setMinimumWidth(0)
                setMinimumHeight(0)
                setPadding(0, 0, 0, 0)
                layoutParams = LinearLayout.LayoutParams(dp(44f), dp(48f)).apply {
                    marginStart = dp(2f)
                    marginEnd = dp(2f)
                }
                setOnClickListener {
                    variantPopup?.dismiss()
                    onLetter(v)
                }
            })
        }
        val popup = PopupWindow(
            strip,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            false
        )
        // a background is required so a touch outside dismisses the popup
        popup.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        popup.isOutsideTouchable = true
        popup.elevation = dp(6f).toFloat()
        variantPopup = popup
        // center the strip above the pressed key
        strip.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        popup.showAsDropDown(
            anchor,
            (anchor.width - strip.measuredWidth) / 2,
            -anchor.height - strip.measuredHeight - dp(6f)
        )
    }

    // ---- text-field lifecycle ----

    override fun onStartInput(attribute: EditorInfo, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        passwordField = isPassword(attribute)
        noSuggestField = passwordField ||
            (attribute.inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0

        val base = attribute.inputType and InputType.TYPE_MASK_CLASS
        caps = base == InputType.TYPE_CLASS_TEXT &&
            (attribute.inputType and (InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
                InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS)) != 0

        // every open starts on the letters page — never on whatever
        // symbols page the keyboard was left on (the user's request).
        // The selected language is NOT touched: it stays where the 🌐 key
        // left it (loadLayouts() restores it from the saved index).
        page = Page.LETTERS
        greekCaps = false

        // the user may have changed languages in the panel: reload and rebuild.
        // Guarded because onStartInput can fire before onCreateInputView
        // (updateShiftVisual() no-ops on its own when rows are not ready)
        loadLayouts()
        if (::rows.isInitialized) buildKeys()

        // re-sync with any text already in the field
        resyncFromField()
        updateCandidates()

        // daily update check: first field focus after midnight
        // (password fields are skipped, like everything else)
        if (!passwordField && UpdateChecker.dueToday(this)) UpdateChecker.checkAsync(this)

        // discreet update notice on the bar: at most once a day, for a few
        // seconds; any keystroke brings the candidates back immediately
        if (::trainingPanel.isInitialized &&
            UpdateChecker.updateAvailable(this) && !passwordField &&
            UpdateChecker.bannerDueToday(this)
        ) {
            UpdateChecker.markBannerSeen(this)
            candidatesRow.visibility = View.GONE
            trainingPanel.visibility = View.VISIBLE
            trainingLabel.text =
                "↑ Nueva versión ${UpdateChecker.latestVersion(this)} disponible — abre predice_ para actualizar"
            trainingProgress.text = ""
            handler.postDelayed({ updateCandidates() }, 6000)
        }
    }

    override fun onFinishInput() {
        variantPopup?.dismiss()
        super.onFinishInput()
        engine.saveIfDirty()
    }

    override fun onDestroy() {
        handler.removeCallbacks(saveTick)
        engine.saveIfDirty()
        super.onDestroy()
    }

    private fun isPassword(info: EditorInfo): Boolean {
        val variation = info.inputType and InputType.TYPE_MASK_VARIATION
        val base = info.inputType and InputType.TYPE_MASK_CLASS
        return (base == InputType.TYPE_CLASS_TEXT &&
            (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)) ||
            (base == InputType.TYPE_CLASS_NUMBER &&
                variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
    }

    /** Rebuilds the in-progress word by reading what precedes the cursor. */
    private fun resyncFromField() {
        val ic = currentInputConnection ?: return
        pinyinBuf.setLength(0)
        val before = ic.getTextBeforeCursor(120, 0)?.toString() ?: ""
        var tok = if (before.isEmpty() || endsWithSeparator(before)) ""
        else engine.tokenize(before).lastOrNull()?.word ?: ""
        // in pinyin mode the buffer only admits ascii letters (the composition)
        if (pinyinMode && !tok.matches(Regex("[a-z]+"))) tok = ""
        currentPartial = StringBuilder(tok)
    }

    private fun endsWithSeparator(s: String): Boolean =
        s.isEmpty() || Regex("[\\s.!?…;:\\n]$").containsMatchIn(s)

    // ---- key presses ----

    private fun onLetter(ch: String) {
        val ic = currentInputConnection ?: return
        if (pinyinMode) {
            // the letter composes pinyin: it is written as-is and the bar
            // shows the hanzi candidates for the buffer
            val out = ch.lowercase()
            ic.commitText(out, 1)
            pinyinBuf.append(out)
            updateCandidates()
            return
        }
        val out = if (caps) ch.uppercase() else ch
        ic.commitText(out, 1)
        currentPartial.append(out.lowercase())
        if (caps) { caps = false; updateShiftVisual() }
        updateCandidates()
    }

    private fun onSymbol(ch: String) {
        val ic = currentInputConnection ?: return
        commitPartial()
        ic.commitText(ch, 1)
        updateCandidates()
    }

    private fun onShift() {
        if (page == Page.SYMBOLS4) {
            greekCaps = !greekCaps
            buildKeys()
            return
        }
        caps = !caps
        updateShiftVisual()
    }

    private fun onGlobe() {
        variantPopup?.dismiss()
        dropPinyinBuf()
        layoutIndex = (layoutIndex + 1) % layouts.size
        KeyboardLayouts.saveIndex(this, layoutIndex)
        buildKeys()
        updateCandidates()
    }

    private fun switchPage(p: Page) {
        variantPopup?.dismiss()
        dropPinyinBuf()
        page = p
        greekCaps = false // ⇧ on the Greek page resets when you leave it
        buildKeys()
        updateCandidates()
    }

    /** Discards the pinyin composition without committing (page/language switch). */
    private fun dropPinyinBuf() {
        if (pinyinBuf.isNotEmpty()) {
            currentInputConnection?.deleteSurroundingText(pinyinBuf.length, 0)
            pinyinBuf.setLength(0)
        }
    }

    private fun onBackspace() {
        val ic = currentInputConnection ?: return
        when {
            pinyinBuf.isNotEmpty() -> {
                pinyinBuf.deleteCharAt(pinyinBuf.length - 1)
                ic.deleteSurroundingText(1, 0)
            }
            currentPartial.isNotEmpty() -> {
                currentPartial.deleteCharAt(currentPartial.length - 1)
                ic.deleteSurroundingText(1, 0)
            }
            else -> {
                // deletes whatever precedes (separator or committed word); the model
                // does not unlearn — training is incremental by design
                ic.deleteSurroundingText(1, 0)
            }
        }
        updateCandidates()
    }

    private fun onSpace() {
        // with an open pinyin composition, space accepts the first candidate
        if (pinyinMode && pinyinBuf.isNotEmpty()) {
            acceptFirstPinyin()
            updateCandidates()
        } else {
            onSeparator(" ")
        }
    }

    /** Space / punctuation / enter: they close the in-progress word and train it. */
    private fun onSeparator(ch: String) {
        val ic = currentInputConnection ?: return
        if (pinyinBuf.isNotEmpty()) acceptFirstPinyin()
        commitPartial()
        ic.commitText(ch, 1)
        // tone & sentence statistics
        if (!passwordField) engine.registerSeparator(ch)
        if (ch in listOf(".", "!", "?", "\n")) { caps = true; updateShiftVisual() }
        updateCandidates()
    }

    /** Trains the in-progress word (if any) and marks it as committed. */
    private fun commitPartial() {
        if (passwordField) {
            currentPartial.setLength(0)
            return
        }
        if (currentPartial.isNotEmpty()) {
            engine.train(listOf(PredictorEngine.StreamToken(currentPartial.toString(), false)))
            currentPartial.setLength(0)
            checkReadyTransition()
        }
    }

    // ---- pinyin ----

    private fun acceptFirstPinyin() {
        val cand = PinyinData.candidates(pinyinBuf.toString(), 1).firstOrNull() ?: return
        commitPinyin(cand)
    }

    /** Replaces the pinyin letters with the chosen hanzi and trains it. */
    private fun commitPinyin(hanzi: String) {
        val ic = currentInputConnection ?: return
        if (pinyinBuf.isNotEmpty()) {
            ic.deleteSurroundingText(pinyinBuf.length, 0)
            pinyinBuf.setLength(0)
        }
        ic.commitText(hanzi, 1)
        if (!passwordField) {
            engine.train(listOf(PredictorEngine.StreamToken(hanzi, false)))
            checkReadyTransition()
        }
    }

    private fun acceptSuggestion(word: String) {
        val ic = currentInputConnection ?: return

        // hanzi candidate: replaces the composition, no trailing space
        if (pinyinBuf.isNotEmpty()) {
            engine.registerAccepted()
            commitPinyin(word)
            updateCandidates()
            return
        }

        // saved keystrokes: what remained to type of the word + the space
        val saved = word.length - currentPartial.length + 1
        engine.registerAccepted(saved)

        // replace the partial word if there is one
        if (currentPartial.isNotEmpty()) {
            ic.deleteSurroundingText(currentPartial.length, 0)
            currentPartial.setLength(0)
        }
        val out = if (caps) word.replaceFirstChar { it.uppercase() } else word
        ic.commitText("$out ", 1)
        if (caps) { caps = false; updateShiftVisual() }

        // the accepted word also trains (reinforcement: you chose it)
        if (!passwordField) {
            engine.train(listOf(PredictorEngine.StreamToken(word, false)))
            checkReadyTransition()
        }
        updateCandidates()
    }

    // ---- predictions ----

    private fun updateCandidates() {
        // The input view may not exist yet: on some devices (seen on
        // MIUI/HyperOS) the system calls onStartInput BEFORE
        // onCreateInputView, and touching these lateinit views killed the
        // IME with UninitializedPropertyAccessException before it could
        // ever appear. Bail out; onCreateInputView re-syncs the bar.
        if (!::candidatesRow.isInitialized) return

        // pinyin composition: the bar shows hanzi, independent of the model
        if (pinyinMode && pinyinBuf.isNotEmpty() && !passwordField) {
            candidatesRow.visibility = View.VISIBLE
            trainingPanel.visibility = View.GONE
            val cands = PinyinData.candidates(pinyinBuf.toString(), 3)
            for (i in candidateViews.indices) {
                val tv = candidateViews[i]
                if (i < cands.size) {
                    tv.text = cands[i]
                    tv.visibility = View.VISIBLE
                    tv.isSelected = i == 0
                } else {
                    tv.text = ""
                    tv.visibility = View.INVISIBLE
                }
            }
            return
        }

        val showCandidates = engine.isReady && !noSuggestField
        candidatesRow.visibility = if (showCandidates) View.VISIBLE else View.GONE
        trainingPanel.visibility =
            if (!engine.isReady && !passwordField) View.VISIBLE else View.GONE

        if (!engine.isReady) {
            updateTrainingPanel()
            return
        }
        if (!showCandidates) return

        val context = lastContextWords()
        val partial = currentPartial.toString()
        val suggestions = engine.predict(context, partial, 3)

        if (suggestions.isNotEmpty() && suggestions.size != lastShownCount) {
            engine.registerShown(suggestions.size)
        }
        lastShownCount = suggestions.size

        for (i in candidateViews.indices) {
            val tv = candidateViews[i]
            if (i < suggestions.size) {
                val s = suggestions[i]
                tv.text = if (caps && i == 0 && !s.completion)
                    s.word.replaceFirstChar { it.uppercase() }
                else s.word
                tv.visibility = View.VISIBLE
                tv.isSelected = i == 0
            } else {
                tv.text = ""
                tv.visibility = View.INVISIBLE
            }
        }
    }

    /** Up to 2 committed words before the cursor, without crossing a sentence start. */
    private fun lastContextWords(): List<String> {
        val ic = currentInputConnection ?: return emptyList()
        var before = ic.getTextBeforeCursor(120, 0)?.toString() ?: ""
        // strip the partial word from the end
        if (currentPartial.isNotEmpty() &&
            before.length >= currentPartial.length &&
            before.regionMatches(
                before.length - currentPartial.length,
                currentPartial.toString(), 0, currentPartial.length, true
            )
        ) {
            before = before.substring(0, before.length - currentPartial.length)
        }
        val tokens = engine.tokenize(before)
        val out = ArrayDeque<String>()
        for (t in tokens.asReversed()) {
            out.addFirst(t.word)
            if (t.isSentenceStart || out.size >= 2) break
        }
        return out.toList()
    }

    private fun updateTrainingPanel() {
        val pct = (engine.readiness * 100).toInt()
        val missing = (PredictorEngine.READY_TOKENS - engine.totalTokens).coerceAtLeast(0)
        trainingLabel.text = if (missing > 0)
            "● Entrenando tu modelo · faltan $missing palabras"
        else
            "● Entrenando tu modelo · ampliando vocabulario"
        trainingProgress.text = "$pct%"
        trainingBarFg.post {
            val lp = trainingBarFg.layoutParams
            lp.width = (trainingPanel.width * engine.readiness).toInt().coerceAtLeast(4)
            trainingBarFg.layoutParams = lp
        }
    }

    /** Detects the exact moment the model becomes ready. */
    private fun checkReadyTransition() {
        if (!readyAnnounced && engine.isReady && !engine.wasNotified()) {
            readyAnnounced = true
            engine.markNotified()
            // discreet notice on the bar for a few seconds
            trainingPanel.visibility = View.VISIBLE
            trainingLabel.text = "¡Tu modelo está listo! Ya puedo predecir."
            trainingProgress.text = "100%"
            handler.postDelayed({ updateCandidates() }, 4000)
        }
    }

    private fun updateShiftVisual() {
        if (!::rows.isInitialized) return
        for (b in shiftKeys)
            b.isSelected = (caps && !pinyinMode) || (greekCaps && page == Page.SYMBOLS4)
        for (b in letterKeys) {
            val t = b.tag as? String ?: continue
            b.text = if (caps && !pinyinMode) t.uppercase() else t.lowercase()
        }
    }
}
