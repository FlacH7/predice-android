package com.predice.ime

import android.content.Context
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Motor de predicción personal — modelo de n-gramas (1/2/3) con backoff.
 *
 * Aprende lo que escribes tal cual: spanglish, anglicismos, mezclas de idiomas.
 * Nunca corrige. Todo se guarda localmente (SharedPreferences) — la app no
 * tiene permiso de internet, así que nada sale del dispositivo.
 */
class PredictorEngine(private val context: Context) {

    companion object {
        const val READY_TOKENS = 250
        const val READY_VOCAB = 40
        private const val PREFS = "predice_model"
        private const val KEY_MODEL = "model_v1"
        private const val KEY_NOTIFIED = "notified_v1"
        const val START = "<s>"
    }

    // ---- estado del modelo ----
    val unigram = HashMap<String, Int>()
    val bigram = HashMap<String, Int>()   // "a b"
    val trigram = HashMap<String, Int>()  // "a b c"
    var totalTokens = 0
    var totalChars = 0
    var acceptedSuggestions = 0
    var shownSuggestions = 0
    val daily = HashMap<String, Int>()    // "yyyy-MM-dd" -> palabras
    val activeDays = ArrayList<String>()
    var firstUsed: String? = null
    var lastTrainedAt: String? = null

    @Volatile private var dirty = false
    private var vocabCache: List<Pair<String, Int>>? = null

    data class Suggestion(val word: String, val score: Float, val completion: Boolean)
    data class StreamToken(val word: String, val isSentenceStart: Boolean)

    val vocabSize: Int get() = unigram.size

    /** 0..1 — el cuello de botella (tokens o vocabulario) manda. */
    val readiness: Float
        get() = minOf(
            1f, totalTokens.toFloat() / READY_TOKENS,
            vocabSize.toFloat() / READY_VOCAB
        )

    val isReady: Boolean get() = readiness >= 1f

    // ---- tokenización ----

    private val tokenRegex = Regex(
        "\\p{L}[\\p{L}\\p{M}0-9]*(?:['’\\-][\\p{L}\\p{M}0-9]+)*|[.!?…;:]"
    )
    private val sentEnd = Regex("[.!?…;:]")

    /** Tokeniza en palabras minúsculas marcando inicios de frase. */
    fun tokenize(text: String): List<StreamToken> {
        val out = ArrayList<StreamToken>()
        var pendingStart = true
        for (m in tokenRegex.findAll(text)) {
            val t = m.value
            if (sentEnd.matches(t)) {
                pendingStart = true
            } else {
                out.add(StreamToken(t.lowercase(), pendingStart))
                pendingStart = false
            }
        }
        return out
    }

    // ---- entrenamiento ----

    fun train(tokens: List<StreamToken>) {
        if (tokens.isEmpty()) return
        val now = isoNow()
        if (firstUsed == null) firstUsed = now
        lastTrainedAt = now

        var prev1 = START
        var prev2 = START
        for (t in tokens) {
            val w = t.word
            val ctx1 = if (t.isSentenceStart) START else prev1
            val ctx2 = if (t.isSentenceStart) START else prev2

            unigram[w] = (unigram[w] ?: 0) + 1
            val bk = "$ctx1 $w"
            bigram[bk] = (bigram[bk] ?: 0) + 1
            if (ctx1 != START) {
                val tk = "$ctx2 $ctx1 $w"
                trigram[tk] = (trigram[tk] ?: 0) + 1
            }
            totalTokens++
            totalChars += w.length
            prev2 = ctx1
            prev1 = w
        }
        val today = todayKey()
        daily[today] = (daily[today] ?: 0) + tokens.size
        if (!activeDays.contains(today)) activeDays.add(today)
        vocabCache = null
        dirty = true
    }

    // ---- predicción ----

    private fun vocab(): List<Pair<String, Int>> {
        if (vocabCache == null) {
            vocabCache = unigram.entries.sortedByDescending { it.value }.map { it.key to it.value }
        }
        return vocabCache!!
    }

    /**
     * @param context últimas palabras confirmadas (se usan máx. 2)
     * @param partial prefijo de la palabra en curso ("" = predecir la siguiente)
     */
    fun predict(context: List<String>, partial: String, limit: Int = 3): List<Suggestion> {
        if (totalTokens == 0) return emptyList()
        val w1 = context.lastOrNull() ?: START
        val w2 = if (context.size >= 2) context[context.size - 2] else START
        val completion = partial.isNotEmpty()

        val scores = HashMap<String, Float>()
        fun add(word: String, s: Float) {
            if (completion && !word.startsWith(partial)) return
            if (completion && word == partial) return
            scores[word] = (scores[word] ?: 0f) + s
        }

        val p3 = "$w2 $w1 "
        for ((k, v) in trigram) if (k.startsWith(p3)) add(k.substring(p3.length), 3f * v)
        val p2 = "$w1 "
        for ((k, v) in bigram) if (k.startsWith(p2)) add(k.substring(p2.length), 1.5f * v)

        if (scores.size < limit || completion) {
            for ((w, c) in vocab().take(200)) {
                add(w, 0.5f * c)
                if (scores.size >= limit * 4 && !completion) break
            }
        }

        val sorted = scores.entries.sortedByDescending { it.value }.take(limit)
        if (sorted.isEmpty()) return emptyList()
        val max = sorted.first().value
        return sorted.map {
            Suggestion(it.key, if (max > 0) it.value / max else 0f, completion)
        }
    }

    fun registerShown(n: Int) { shownSuggestions += n; dirty = true }
    fun registerAccepted() { acceptedSuggestions++; dirty = true }

    fun topWords(n: Int): List<Pair<String, Int>> =
        unigram.entries.sortedByDescending { it.value }.take(n).map { it.key to it.value }

    fun topBigrams(n: Int): List<Pair<String, Int>> =
        bigram.entries.filter { !it.key.startsWith("$START ") }
            .sortedByDescending { it.value }.take(n).map { it.key to it.value }

    // ---- persistencia ----

    fun load() {
        val raw = prefs().getString(KEY_MODEL, null) ?: return
        try {
            val o = JSONObject(raw)
            if (o.optInt("version") != 1) return
            unigram.clear(); bigram.clear(); trigram.clear()
            daily.clear(); activeDays.clear()
            loadMap(o.getJSONObject("unigram"), unigram)
            loadMap(o.getJSONObject("bigram"), bigram)
            loadMap(o.getJSONObject("trigram"), trigram)
            totalTokens = o.optInt("totalTokens")
            totalChars = o.optInt("totalChars")
            acceptedSuggestions = o.optInt("acceptedSuggestions")
            shownSuggestions = o.optInt("shownSuggestions")
            loadMap(o.getJSONObject("daily"), daily)
            val ad = o.getJSONArray("activeDays")
            for (i in 0 until ad.length()) activeDays.add(ad.getString(i))
            firstUsed = o.optString("firstUsed").ifEmpty { null }
            lastTrainedAt = o.optString("lastTrainedAt").ifEmpty { null }
            vocabCache = null
            dirty = false
        } catch (_: Exception) { /* modelo corrupto -> empezar de cero */ }
    }

    /** Guarda solo si hubo cambios. Devuelve true si escribió. */
    fun saveIfDirty(): Boolean {
        if (!dirty) return false
        save()
        return true
    }

    fun save() {
        try {
            val o = JSONObject()
            o.put("version", 1)
            o.put("unigram", dumpMap(unigram))
            o.put("bigram", dumpMap(bigram))
            o.put("trigram", dumpMap(trigram))
            o.put("totalTokens", totalTokens)
            o.put("totalChars", totalChars)
            o.put("acceptedSuggestions", acceptedSuggestions)
            o.put("shownSuggestions", shownSuggestions)
            o.put("daily", dumpMap(daily))
            val ad = org.json.JSONArray()
            activeDays.forEach { ad.put(it) }
            o.put("activeDays", ad)
            o.put("firstUsed", firstUsed ?: JSONObject.NULL)
            o.put("lastTrainedAt", lastTrainedAt ?: JSONObject.NULL)
            prefs().edit().putString(KEY_MODEL, o.toString()).apply()
            dirty = false
        } catch (_: Exception) { /* sin espacio -> se pierde el guardado, no la sesión */ }
    }

    fun wasNotified(): Boolean = prefs().getBoolean(KEY_NOTIFIED, false)
    fun markNotified() { prefs().edit().putBoolean(KEY_NOTIFIED, true).apply() }

    fun wipe() {
        unigram.clear(); bigram.clear(); trigram.clear()
        totalTokens = 0; totalChars = 0
        acceptedSuggestions = 0; shownSuggestions = 0
        daily.clear(); activeDays.clear()
        firstUsed = null; lastTrainedAt = null
        vocabCache = null
        prefs().edit().remove(KEY_MODEL).remove(KEY_NOTIFIED).apply()
        dirty = false
    }

    fun exportJson(): String =
        prefs().getString(KEY_MODEL, null) ?: run { save(); prefs().getString(KEY_MODEL, "{}")!! }

    fun importJson(json: String): Boolean = try {
        val o = JSONObject(json)
        if (o.optInt("version") != 1 || !o.has("unigram")) false
        else {
            wipe()
            prefs().edit().putString(KEY_MODEL, json).apply()
            load()
            true
        }
    } catch (_: Exception) { false }

    // ---- helpers ----

    private fun prefs() = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun loadMap(o: JSONObject, into: HashMap<String, Int>) {
        val keys = o.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            into[k] = o.getInt(k)
        }
    }

    private fun dumpMap(m: HashMap<String, Int>): JSONObject {
        val o = JSONObject()
        for ((k, v) in m) o.put(k, v)
        return o
    }

    private fun todayKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun isoNow(): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).format(Date())

    // ---- estadísticas derivadas ----

    fun dayStreak(): Int {
        var streak = 0
        val cal = java.util.Calendar.getInstance()
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        if ((daily[fmt.format(cal.time)] ?: 0) == 0) cal.add(java.util.Calendar.DATE, -1)
        while (true) {
            val key = fmt.format(cal.time)
            if ((daily[key] ?: 0) > 0) {
                streak++
                cal.add(java.util.Calendar.DATE, -1)
            } else break
        }
        return streak
    }

    fun lastNDays(n: Int): List<Triple<String, Int, Boolean>> {
        val out = ArrayList<Triple<String, Int, Boolean>>()
        val names = arrayOf("dom", "lun", "mar", "mié", "jue", "vie", "sáb")
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        for (i in n - 1 downTo 0) {
            val cal = java.util.Calendar.getInstance()
            cal.add(java.util.Calendar.DATE, -i)
            val key = fmt.format(cal.time)
            out.add(Triple(names[cal.get(java.util.Calendar.DAY_OF_WEEK) - 1], daily[key] ?: 0, i == 0))
        }
        return out
    }
}
