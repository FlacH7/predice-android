package com.predice.ime

import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/**
 * predice_ — teclado que aprende tu forma de escribir.
 *
 * Entrena el modelo de n-gramas con cada palabra que escribes en CUALQUIER app
 * (WhatsApp, Telegram, notas…). Nunca registra campos de contraseña. No tiene
 * permiso de internet: todo el aprendizaje vive en el teléfono.
 *
 * v2.1: layouts configurables (ES / EN / 中文 pinyin) con la tecla 🌐,
 * página de símbolos y números (?123 ↔ ABC) y modo pinyin real: escribes
 * "ni", la barra muestra 你 como candidata, y el modelo también aprende
 * tus caracteres chinos.
 */
class PrediceIME : InputMethodService() {

    private enum class Page { LETTERS, SYMBOLS }

    private enum class KeyKind {
        LETTER, SYMBOL, SEP, SPACE, ENTER, SHIFT, BACKSPACE, GLOBE, TO_SYMBOLS, TO_LETTERS
    }

    private lateinit var engine: PredictorEngine
    private val handler = Handler(Looper.getMainLooper())

    // ---- vistas ----
    private lateinit var candidateViews: List<TextView>
    private lateinit var trainingPanel: LinearLayout
    private lateinit var trainingLabel: TextView
    private lateinit var trainingProgress: TextView
    private lateinit var trainingBarFg: View
    private lateinit var candidatesRow: LinearLayout
    private lateinit var rows: List<LinearLayout>
    private var shiftKeys = ArrayList<Button>()
    private var letterKeys = ArrayList<Button>()

    // ---- layouts / páginas ----
    private var layouts: List<KbLayout> = listOf(KeyboardLayouts.ES)
    private var layoutIndex = 0
    private var page = Page.LETTERS

    private val currentLayout: KbLayout
        get() = layouts[layoutIndex.coerceIn(0, layouts.size - 1)]
    private val pinyinMode: Boolean
        get() = page == Page.LETTERS && currentLayout.pinyin

    // ---- estado de edición ----
    private var currentPartial = StringBuilder()
    private var pinyinBuf = StringBuilder()
    private var caps = false
    private var passwordField = false
    private var noSuggestField = false
    private var readyAnnounced = false
    private var lastShownCount = 0

    // guardado periódico si hay cambios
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
        return view
    }

    private fun loadLayouts() {
        layouts = KeyboardLayouts.enabled(this)
        layoutIndex = KeyboardLayouts.savedIndex(this).coerceIn(0, layouts.size - 1)
    }

    // ---- construcción dinámica de teclas ----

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
            KeyboardLayouts.SYMBOL_ROWS[0].forEach { rows[0].addView(key(it, KeyKind.SYMBOL)) }
            KeyboardLayouts.SYMBOL_ROWS[1].forEach { rows[1].addView(key(it, KeyKind.SYMBOL)) }
            KeyboardLayouts.SYMBOL_ROWS[2].forEach { rows[2].addView(key(it, KeyKind.SYMBOL)) }
            rows[2].addView(key("⌫", KeyKind.BACKSPACE, wide = true))
        }

        // fila inferior: igual en ambas páginas salvo el toggle ?123 / ABC
        rows[3].addView(key("🌐 " + currentLayout.label, KeyKind.GLOBE, wide = true))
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
        }
        return b
    }

    private fun wireBackspace(b: Button) {
        b.setOnClickListener { onBackspace() }
        // borrado continuo al mantener pulsado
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

    // ---- ciclo de vida del campo de texto ----

    override fun onStartInput(attribute: EditorInfo, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        passwordField = isPassword(attribute)
        noSuggestField = passwordField ||
            (attribute.inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0

        val base = attribute.inputType and InputType.TYPE_MASK_CLASS
        caps = base == InputType.TYPE_TEXT_CLASS &&
            (attribute.inputType and (InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
                InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS)) != 0

        // el usuario pudo cambiar los idiomas en el panel: recargar y reconstruir
        loadLayouts()
        if (::rows.isInitialized) buildKeys()
        else updateShiftVisual()

        // re-sincronizar con el texto que ya hubiera en el campo
        resyncFromField()
        updateCandidates()
    }

    override fun onFinishInput() {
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
        return (base == InputType.TYPE_TEXT_CLASS &&
            (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)) ||
            (base == InputType.TYPE_NUMBER_CLASS &&
                variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
    }

    /** Reconstruye la palabra en curso leyendo lo que hay antes del cursor. */
    private fun resyncFromField() {
        val ic = currentInputConnection ?: return
        pinyinBuf.setLength(0)
        val before = ic.getTextBeforeCursor(120, 0)?.toString() ?: ""
        var tok = if (before.isEmpty() || endsWithSeparator(before)) ""
        else engine.tokenize(before).lastOrNull()?.word ?: ""
        // en modo pinyin el buffer solo admite letras ascii (la composición)
        if (pinyinMode && !tok.matches(Regex("[a-z]+"))) tok = ""
        currentPartial = StringBuilder(tok)
    }

    private fun endsWithSeparator(s: String): Boolean =
        s.isEmpty() || Regex("[\\s.!?…;:\\n]$").containsMatchIn(s)

    // ---- pulsaciones ----

    private fun onLetter(ch: String) {
        val ic = currentInputConnection ?: return
        if (pinyinMode) {
            // la letra compone pinyin: se escribe tal cual y la barra
            // muestra los hanzi candidatos para el buffer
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
        caps = !caps
        updateShiftVisual()
    }

    private fun onGlobe() {
        dropPinyinBuf()
        layoutIndex = (layoutIndex + 1) % layouts.size
        KeyboardLayouts.saveIndex(this, layoutIndex)
        buildKeys()
        updateCandidates()
    }

    private fun switchPage(p: Page) {
        dropPinyinBuf()
        page = p
        buildKeys()
        updateCandidates()
    }

    /** Descarta la composición pinyin sin confirmar (al cambiar de página/idioma). */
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
                // borra lo anterior (separador o palabra ya confirmada); el modelo
                // no des-aprende — el entrenamiento es incremental por diseño
                ic.deleteSurroundingText(1, 0)
            }
        }
        updateCandidates()
    }

    private fun onSpace() {
        // con composición pinyin abierta, espacio acepta el primer candidato
        if (pinyinMode && pinyinBuf.isNotEmpty()) {
            acceptFirstPinyin()
            updateCandidates()
        } else {
            onSeparator(" ")
        }
    }

    /** Espacio / puntuación / enter: cierran la palabra en curso y entrenan. */
    private fun onSeparator(ch: String) {
        val ic = currentInputConnection ?: return
        if (pinyinBuf.isNotEmpty()) acceptFirstPinyin()
        commitPartial()
        ic.commitText(ch, 1)
        // estadísticas de tono y frases (v2.2)
        if (!passwordField) engine.registerSeparator(ch)
        if (ch in listOf(".", "!", "?", "\n")) { caps = true; updateShiftVisual() }
        updateCandidates()
    }

    /** Entrena la palabra en curso (si la hay) y la marca como confirmada. */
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

    /** Sustituye las letras pinyin por el hanzi elegido y lo entrena. */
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

        // candidato hanzi: sustituye la composición, sin espacio final
        if (pinyinBuf.isNotEmpty()) {
            engine.registerAccepted()
            commitPinyin(word)
            updateCandidates()
            return
        }

        // teclas ahorradas: lo que faltaba por teclear de la palabra + el espacio
        val saved = word.length - currentPartial.length + 1
        engine.registerAccepted(saved)

        // sustituir la palabra parcial si la hay
        if (currentPartial.isNotEmpty()) {
            ic.deleteSurroundingText(currentPartial.length, 0)
            currentPartial.setLength(0)
        }
        val out = if (caps) word.replaceFirstChar { it.uppercase() } else word
        ic.commitText("$out ", 1)
        if (caps) { caps = false; updateShiftVisual() }

        // la palabra aceptada también entrena (refuerzo: tú la elegiste)
        if (!passwordField) {
            engine.train(listOf(PredictorEngine.StreamToken(word, false)))
            checkReadyTransition()
        }
        updateCandidates()
    }

    // ---- predicciones ----

    private fun updateCandidates() {
        // composición pinyin: la barra muestra hanzi, independiente del modelo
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

    /** Hasta 2 palabras confirmadas antes del cursor, sin cruzar inicio de frase. */
    private fun lastContextWords(): List<String> {
        val ic = currentInputConnection ?: return emptyList()
        var before = ic.getTextBeforeCursor(120, 0)?.toString() ?: ""
        // quitar la palabra parcial del final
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

    /** Detecta el momento exacto en que el modelo pasa a estar listo. */
    private fun checkReadyTransition() {
        if (!readyAnnounced && engine.isReady && !engine.wasNotified()) {
            readyAnnounced = true
            engine.markNotified()
            // aviso discreto en la barra durante unos segundos
            trainingPanel.visibility = View.VISIBLE
            trainingLabel.text = "¡Tu modelo está listo! Ya puedo predecir."
            trainingProgress.text = "100%"
            handler.postDelayed({ updateCandidates() }, 4000)
        }
    }

    private fun updateShiftVisual() {
        if (!::rows.isInitialized) return
        for (b in shiftKeys) b.isSelected = caps && !pinyinMode
        for (b in letterKeys) {
            val t = b.tag as? String ?: continue
            b.text = if (caps && !pinyinMode) t.uppercase() else t.lowercase()
        }
    }
}
