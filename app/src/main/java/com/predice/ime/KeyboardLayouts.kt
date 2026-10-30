package com.predice.ime

import android.content.Context

/**
 * Layout de letras configurable. [pinyin] = true → las letras componen
 * pinyin y la barra de candidatos muestra hanzi en vez de predicciones.
 */
data class KbLayout(
    val id: String,
    val label: String,
    val rows: List<List<String>>,
    val pinyin: Boolean = false,
)

object KeyboardLayouts {

    val ES = KbLayout(
        "es", "ES",
        listOf(
            listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
            listOf("a", "s", "d", "f", "g", "h", "j", "k", "l", "ñ"),
            listOf("z", "x", "c", "v", "b", "n", "m"),
        )
    )

    val EN = KbLayout(
        "en", "EN",
        listOf(
            listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
            listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
            listOf("z", "x", "c", "v", "b", "n", "m"),
        )
    )

    val ZH = KbLayout("zh", "中", EN.rows, pinyin = true)

    val ALL = listOf(ES, EN, ZH)

    /** Página de símbolos y números (?123). El IME añade ⌫ al final de la fila 3. */
    val SYMBOL_ROWS: List<List<String>> = listOf(
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
        listOf("@", "#", "$", "%", "&", "*", "-", "+", "(", ")"),
        listOf("=", "/", "_", ":", ";", "\"", "'", "!", "?"),
    )

    private const val PREFS = "predice_settings"

    /** Layouts activados en el panel de la app; si no hay ninguno, al menos ES. */
    fun enabled(ctx: Context): List<KbLayout> {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val out = ALL.filter { p.getBoolean("lang_${it.id}", it.id == "es") }
        return out.ifEmpty { listOf(ES) }
    }

    fun savedIndex(ctx: Context): Int =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("layout_index", 0)

    fun saveIndex(ctx: Context, i: Int) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putInt("layout_index", i).apply()
    }
}
