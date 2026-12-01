package com.predice.app

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.predice.ime.PredictorEngine

/**
 * Mi diccionario — hygiene for the learned vocabulary.
 *
 * The keyboard learns everything you type, typos included. Here you can
 * search the learned words and clean them up: deleting a word blacklists
 * it (never learned or predicted again); merging moves its counts to the
 * correct form and records an auto-correction, so typing the wrong form
 * trains the right one. What appears on screen is never touched — only
 * the learning is redirected.
 */
class DictionaryActivity : Activity() {

    private lateinit var engine: PredictorEngine
    private var currentQuery = ""

    // palette (same as MainActivity)
    private val ink = 0xFF191919.toInt()
    private val surface = 0xFF212120.toInt()
    private val surface2 = 0xFF282827.toInt()
    private val paper = 0xFFF5F2EE.toInt()
    private val paperDim = 0xFFA8A49D.toInt()
    private val peach = 0xFFFEAA90.toInt()
    private val peachDeep = 0xFFE8876B.toInt()
    private val peachInk = 0xFF2A130C.toInt()

    private lateinit var resultsBox: LinearLayout
    private lateinit var typoBox: LinearLayout
    private lateinit var searchInput: TextView // EditText underneath; mono() widens the type

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        engine = PredictorEngine(this)
        engine.load()
        buildUi()
        refreshTypos()
    }

    override fun onResume() {
        super.onResume()
        engine.load() // pick up whatever the keyboard learned meanwhile
        refreshResults()
        refreshTypos()
    }

    override fun onPause() {
        engine.saveIfDirty()
        super.onPause()
    }

    // ---- ui ----

    private fun buildUi() {
        val scroll = ScrollView(this).apply { setBackgroundColor(ink) }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(20), dp(16), dp(32))
        }
        scroll.addView(root)

        root.addView(mono(TextView(this).apply {
            text = "Mi diccionario"
            textSize = 22f
            setTextColor(paper)
            setTypeface(typeface, Typeface.BOLD)
        }))
        root.addView(TextView(this).apply {
            text = "El teclado aprende todo lo que tecleas, erratas incluidas. Elimina una palabra y no volverá a aprenderla; fusiónala con la forma correcta y a partir de ahora entrenará la correcta (lo que escribes en pantalla nunca se toca)."
            textSize = 13f
            setTextColor(paperDim)
            setPadding(0, dp(4), 0, dp(16))
        })

        // search
        searchInput = mono(EditText(this).apply {
            hint = "Buscar palabra aprendida…"
            textSize = 14f
            setTextColor(paper)
            setHintTextColor(paperDim)
            setBackgroundColor(surface2)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEARCH
        })
        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                currentQuery = s?.toString() ?: ""
                refreshResults()
            }
        })
        root.addView(searchInput)

        resultsBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, 0)
        }
        root.addView(resultsBox)
        refreshResults()

        // automatic typo suspects
        root.addView(sectionTitle("Posibles erratas"))
        typoBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(typoBox)

        // blacklist & auto-corrections management
        root.addView(sectionTitle("Listas"))
        root.addView(panel().apply {
            addView(TextView(context).apply {
                text = "Las palabras eliminadas van a la lista negra (no vuelven a aprenderse). Las fusiones crean correcciones automáticas (la forma incorrecta entrena la correcta)."
                textSize = 13f
                setTextColor(paperDim)
                setPadding(0, 0, 0, dp(10))
            })
            addView(button("Lista negra…") { showBlacklist() })
            addView(button("Correcciones automáticas…") { showCorrections() })
        })

        setContentView(scroll)
    }

    // ---- search results ----

    private fun refreshResults() {
        if (!::resultsBox.isInitialized) return
        resultsBox.removeAllViews()
        val q = currentQuery.trim()
        if (q.isEmpty()) {
            resultsBox.addView(emptyNote("Busca entre las ${engine.vocabSize} palabras aprendidas."))
            return
        }
        val hits = engine.searchWords(q)
        if (hits.isEmpty()) {
            resultsBox.addView(emptyNote("«$q» no está en el modelo."))
            return
        }
        for ((w, c) in hits) resultsBox.addView(wordRow(w, c, null))
    }

    // ---- possible typos ----

    private fun refreshTypos() {
        if (!::typoBox.isInitialized) return
        Thread {
            val suspects = engine.suspectedTypos()
            runOnUiThread {
                typoBox.removeAllViews()
                if (suspects.isEmpty()) {
                    typoBox.addView(panel().apply {
                        addView(emptyNote("Nada sospechoso por ahora. Las erratas aparecen aquí cuando una palabra rara (1-2 usos) se parece mucho a una de tus frecuentes."))
                    })
                } else {
                    for ((w, c, sug) in suspects) typoBox.addView(wordRow(w, c, sug))
                }
            }
        }.start()
    }

    // ---- rows & actions ----

    private fun wordRow(word: String, count: Int, suggestion: String?): View {
        val row = panel()
        row.addView(mono(TextView(this).apply {
            text = "$word  ×$count"
            textSize = 15f
            setTextColor(paper)
        }))
        if (suggestion != null) {
            row.addView(mono(TextView(this).apply {
                text = "¿quisiste decir «$suggestion»?"
                textSize = 12f
                setTextColor(peach)
                setPadding(0, dp(2), 0, 0)
            }))
        }
        row.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
            addView(smallBtn("Fusionar") { askMerge(word, suggestion) })
            addView(smallBtn("Eliminar", danger = true) { askDelete(word) })
            if (suggestion != null) {
                addView(smallBtn("Es correcta") { markCorrect(word) })
            }
        })
        return row
    }

    private fun askDelete(word: String) {
        AlertDialog.Builder(this)
            .setTitle("Eliminar «$word»")
            .setMessage("Se borra del modelo (con todos sus n-gramas) y pasa a la lista negra: el teclado no volverá a aprenderla ni a predecirla.")
            .setPositiveButton("Eliminar") { _, _ ->
                if (engine.deleteWord(word)) {
                    engine.saveIfDirty()
                    toast("«$word» eliminada y bloqueada")
                    refreshResults()
                    refreshTypos()
                }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun askMerge(from: String, suggestion: String?) {
        val input = mono(EditText(this).apply {
            setText(suggestion ?: "")
            setTextColor(paper)
            setHintTextColor(paperDim)
            setBackgroundColor(surface2)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            isSingleLine = true
        })
        AlertDialog.Builder(this)
            .setTitle("Fusionar «$from» con…")
            .setMessage("Sus recuentos pasan a la forma correcta y se crea una corrección automática: cada vez que teclees «$from», el modelo entrenará la forma correcta. (Lo que escribes en pantalla nunca cambia.)")
            .setView(input)
            .setPositiveButton("Fusionar") { _, _ ->
                val to = input.text.toString()
                if (engine.mergeWord(from, to)) {
                    engine.saveIfDirty()
                    toast("«${from.lowercase().trim()}» ahora entrena «${to.lowercase().trim()}»")
                    refreshResults()
                    refreshTypos()
                } else {
                    toast("No se pudo fusionar (¿la palabra ya no existe?)")
                }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun markCorrect(word: String) {
        engine.dismissTypo(word)
        engine.saveIfDirty()
        toast("«$word» marcada como correcta")
        refreshTypos()
    }

    // ---- lists ----

    private fun showBlacklist() {
        val words = engine.blacklist.toList().sorted()
        if (words.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("Lista negra")
                .setMessage("Vacía. Las palabras que elimines desde el buscador o desde «Posibles erratas» aparecerán aquí.")
                .setPositiveButton("Cerrar", null)
                .show()
            return
        }
        val items = words.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Lista negra (${words.size})")
            .setItems(items) { _, which ->
                val w = items[which]
                AlertDialog.Builder(this)
                    .setMessage("¿Quitar «$w» de la lista negra? Podrá volver a aprenderse desde cero (los recuentos antiguos ya no existen).")
                    .setPositiveButton("Quitar") { _, _ ->
                        engine.unblacklist(w)
                        engine.saveIfDirty()
                        toast("«$w» puede aprenderse de nuevo")
                    }
                    .setNegativeButton("Cancelar", null)
                    .show()
            }
            .setNegativeButton("Cerrar", null)
            .show()
    }

    private fun showCorrections() {
        val entries = engine.corrections.entries.sortedBy { it.key }
        if (entries.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("Correcciones automáticas")
                .setMessage("Vacía. Cuando fusiones una palabra con su forma correcta, la corrección aparecerá aquí.")
                .setPositiveButton("Cerrar", null)
                .show()
            return
        }
        val items = entries.map { "${it.key} → ${it.value}" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Correcciones automáticas (${entries.size})")
            .setItems(items) { _, which ->
                val e = entries[which]
                AlertDialog.Builder(this)
                    .setMessage("¿Quitar la corrección «${e.key} → ${e.value}»? «${e.key}» volverá a entrenarse tal cual la escribes.")
                    .setPositiveButton("Quitar") { _, _ ->
                        engine.removeCorrection(e.key)
                        engine.saveIfDirty()
                        toast("Corrección «${e.key}» eliminada")
                    }
                    .setNegativeButton("Cancelar", null)
                    .show()
            }
            .setNegativeButton("Cerrar", null)
            .show()
    }

    // ---- helpers (same look as MainActivity) ----

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun mono(tv: TextView): TextView {
        tv.typeface = Typeface.MONOSPACE
        return tv
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    private fun panel(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(surface)
        setPadding(dp(16), dp(14), dp(16), dp(14))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(0, 0, 0, dp(12)) }
    }

    private fun sectionTitle(t: String): View = mono(TextView(this).apply {
        text = t.uppercase()
        textSize = 11f
        setTextColor(paperDim)
        letterSpacing = 0.15f
        setPadding(0, dp(8), 0, dp(8))
    })

    private fun emptyNote(t: String): View = TextView(this).apply {
        text = t
        textSize = 13f
        setTextColor(paperDim)
        setPadding(0, dp(4), 0, dp(8))
    }

    private fun button(
        label: String,
        primary: Boolean = false,
        danger: Boolean = false,
        onClick: () -> Unit,
    ): View = mono(android.widget.Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 13f
        setTextColor(if (primary) peachInk else if (danger) peachDeep else paper)
        setBackgroundColor(if (primary) peach else surface2)
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(0, 0, 0, dp(8)) }
    })

    private fun smallBtn(
        label: String,
        danger: Boolean = false,
        onClick: () -> Unit,
    ): View = mono(android.widget.Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 12f
        setTextColor(if (danger) peachDeep else paper)
        setBackgroundColor(surface2)
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(0, 0, dp(8), 0) }
    })
}
