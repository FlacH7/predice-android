package com.predice.ime

import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.text.InputType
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
 */
class PrediceIME : InputMethodService() {

    private lateinit var engine: PredictorEngine
    private val handler = Handler(Looper.getMainLooper())

    // ---- vistas ----
    private lateinit var candidateViews: List<TextView>
    private lateinit var trainingPanel: LinearLayout
    private lateinit var trainingLabel: TextView
    private lateinit var trainingProgress: TextView
    private lateinit var trainingBarFg: View
    private lateinit var candidatesRow: LinearLayout
    private var shiftKeys = ArrayList<Button>()
    private var letterKeys = ArrayList<Button>()

    // ---- estado de edición ----
    private var currentPartial = StringBuilder()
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

        bindRow(view, R.id.row1)
        bindRow(view, R.id.row2)
        bindRow(view, R.id.row3)
        bindSpecialRow(view)

        updateShiftVisual()
        return view
    }

    private fun bindRow(parent: View, rowId: Int) {
        val row = parent.findViewById<LinearLayout>(rowId)
        for (i in 0 until row.childCount) {
            val b = row.getChildAt(i) as Button
            when (b.id) {
                R.id.key_shift -> {
                    shiftKeys.add(b)
                    b.setOnClickListener { onShift() }
                }
                R.id.key_backspace -> {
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
                        if (ev.action == android.view.MotionEvent.ACTION_UP ||
                            ev.action == android.view.MotionEvent.ACTION_CANCEL
                        ) handler.removeCallbacks(repeat)
                        false
                    }
                }
                else -> {
                    b.tag = b.text.toString()
                    letterKeys.add(b)
                    b.setOnClickListener { onLetter(b.tag as String) }
                }
            }
        }
    }

    private fun bindSpecialRow(parent: View) {
        parent.findViewById<Button>(R.id.key_symbols)?.setOnClickListener { onSymbols() }
        parent.findViewById<Button>(R.id.key_space)?.setOnClickListener { onSeparator(" ") }
        parent.findViewById<Button>(R.id.key_enter)?.setOnClickListener { onSeparator("\n") }
        parent.findViewById<Button>(R.id.key_dot)?.setOnClickListener { onSeparator(".") }
        parent.findViewById<Button>(R.id.key_comma)?.setOnClickListener { onSeparator(",") }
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
        updateShiftVisual()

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
        val before = ic.getTextBeforeCursor(120, 0)?.toString() ?: ""
        currentPartial = StringBuilder(
            if (before.isEmpty() || endsWithSeparator(before)) ""
            else engine.tokenize(before).lastOrNull()?.word ?: ""
        )
    }

    private fun endsWithSeparator(s: String): Boolean =
        s.isEmpty() || Regex("[\\s.!?…;:\\n]$").containsMatchIn(s)

    // ---- pulsaciones ----

    private fun onLetter(ch: String) {
        val ic = currentInputConnection ?: return
        val out = if (caps) ch.uppercase() else ch
        ic.commitText(out, 1)
        currentPartial.append(out.lowercase())
        if (caps) { caps = false; updateShiftVisual() }
        updateCandidates()
    }

    private fun onShift() {
        caps = !caps
        updateShiftVisual()
    }

    private fun onBackspace() {
        val ic = currentInputConnection ?: return
        if (currentPartial.isNotEmpty()) {
            currentPartial.deleteCharAt(currentPartial.length - 1)
            ic.deleteSurroundingText(1, 0)
        } else {
            // borra lo anterior (separador o palabra ya confirmada); el modelo no
            // des-aprende — el entrenamiento es incremental por diseño
            ic.deleteSurroundingText(1, 0)
        }
        updateCandidates()
    }

    /** Espacio / puntuación / enter: cierran la palabra en curso y entrenan. */
    private fun onSeparator(ch: String) {
        val ic = currentInputConnection ?: return
        commitPartial()
        ic.commitText(ch, 1)
        if (ch in listOf(".", "!", "?", "\n")) { caps = true; updateShiftVisual() }
        updateCandidates()
    }

    private fun onSymbols() {
        commitPartial()
        val ic = currentInputConnection ?: return
        // puntuación rápida sin diálogo
        ic.commitText("?", 1)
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

    private fun acceptSuggestion(word: String) {
        val ic = currentInputConnection ?: return
        engine.registerAccepted()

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
        for (b in shiftKeys) b.isSelected = caps
        for (b in letterKeys) {
            val t = b.tag as? String ?: continue
            b.text = if (caps) t.uppercase() else t.lowercase()
        }
    }
}
