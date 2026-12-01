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

    /** Numbers & symbols page 1 (?123). The IME appends ⌫ at the end of row 3. */
    val SYMBOL_ROWS: List<List<String>> = listOf(
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
        listOf("@", "#", "$", "%", "&", "*", "-", "+", "(", ")"),
        listOf("=", "/", "_", ":", ";", "\"", "'", "!", "?"),
    )

    /**
     * Symbols page 2. The «n/4» key cycles 1 → 2 → 3 → 4 → 1 and «ABC»
     * returns to letters from any page. Pages 1-3 keep the digits row in
     * the exact same position.
     */
    val SYMBOL_ROWS_2: List<List<String>> = listOf(
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
        listOf("<", ">", "{", "}", "[", "]", "^", "~", "`", "|"),
        listOf("\\", "€", "¡", "¿", "°", "×", "©", "®", "™"),
    )

    /**
     * Math symbols page 3. Digits row pinned on top like pages 1-2, then
     * relations/operations and the usual constants. ^ duplicates page 2
     * on purpose (it is the power key here); π and φ also live on the
     * Greek page. e and i are typed from the letter pages.
     */
    val SYMBOL_ROWS_3: List<List<String>> = listOf(
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
        listOf("−", "÷", "=", "≠", "±", "<", "≤", ">", "≥", "≈"),
        listOf("^", "√", "∞", "∑", "∏", "∫", "∂", "π", "φ"),
    )

    /**
     * Greek & friends page 4. The only page WITHOUT the digits row: the
     * 24-letter Greek alphabet needs the space. The IME adds a ⇧ key at
     * the start of row 3 that toggles between the full lowercase and the
     * full uppercase alphabet (plus Hebrew aleph ℵ, which has no case);
     * the few capitals that used to live here permanently are gone —
     * they are now one shift away like every other Greek capital.
     * Digits stay one page away on pages 1-3.
     */
    val GREEK_ROWS_LOWER: List<List<String>> = listOf(
        listOf("α", "β", "γ", "δ", "ε", "ζ", "η", "θ", "ι", "κ"),
        listOf("λ", "μ", "ν", "ξ", "ο", "π", "ρ", "σ", "τ", "υ"),
        listOf("φ", "χ", "ψ", "ω", "ς", "ℵ"),
    )

    /** Same page, shifted: the full uppercase Greek alphabet. */
    val GREEK_ROWS_UPPER: List<List<String>> = listOf(
        listOf("Α", "Β", "Γ", "Δ", "Ε", "Ζ", "Η", "Θ", "Ι", "Κ"),
        listOf("Λ", "Μ", "Ν", "Ξ", "Ο", "Π", "Ρ", "Σ", "Τ", "Υ"),
        listOf("Φ", "Χ", "Ψ", "Ω", "ς", "ℵ"),
    )

    // long-press variants for letter keys; the pinyin layout has none
    // (its letters compose pinyin instead of producing accented text)
    private val ACCENTS_ES = mapOf(
        "a" to listOf("á"),
        "e" to listOf("é"),
        "i" to listOf("í"),
        "o" to listOf("ó"),
        "u" to listOf("ú", "ü"),
    )

    // the EN layout has no ñ key, so it also gets n → ñ (spanglish-friendly)
    private val ACCENTS_EN = ACCENTS_ES + ("n" to listOf("ñ"))

    /** Long-press variants for a letter key of [layoutId]; empty = none. */
    fun variants(layoutId: String, key: String): List<String> = when (layoutId) {
        "es" -> ACCENTS_ES[key].orEmpty()
        "en" -> ACCENTS_EN[key].orEmpty()
        else -> emptyList()
    }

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
