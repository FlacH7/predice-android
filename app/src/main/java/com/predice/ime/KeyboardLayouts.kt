package com.predice.ime

import android.content.Context

/**
 * Configurable letter layout. [pinyin] = true → letters compose pinyin
 * and the candidate bar shows hanzi instead of predictions.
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

    /** Numbers & symbols page (?123). The IME appends ⌫ at the end of row 3. */
    val SYMBOL_ROWS: List<List<String>> = listOf(
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
        listOf("@", "#", "$", "%", "&", "*", "-", "+", "(", ")"),
        listOf("=", "/", "_", ":", ";", "\"", "'", "!", "?"),
    )

    private const val PREFS = "predice_settings"

    /** Layouts enabled in the app panel; if none, at least ES. */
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
