package com.predice.ime

import android.content.Context
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Personal prediction engine — n-gram model (1/2/3) with backoff.
 *
 * Learns what you write as-is: spanglish, anglicisms, language mixes.
 * It never corrects. Everything is stored locally (SharedPreferences) and
 * never touches the network — the app's only internet use is the daily
 * update check (UpdateChecker), which knows nothing about this model.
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

    // ---- model state ----
    val unigram = HashMap<String, Int>()
    val bigram = HashMap<String, Int>()   // "a b"
    val trigram = HashMap<String, Int>()  // "a b c"
    var totalTokens = 0
    var totalChars = 0
    var acceptedSuggestions = 0
    var shownSuggestions = 0
    val daily = HashMap<String, Int>()    // "yyyy-MM-dd" -> words
    val activeDays = ArrayList<String>()
    var firstUsed: String? = null
    var lastTrainedAt: String? = null

    // ---- extended statistics (hours, punctuation, sentences, saved keystrokes) ----
    val hourly = HashMap<String, Int>()   // hour "0".."23" -> trained words
    val punct = HashMap<String, Int>()    // "." "," "!" "?" "\n" -> uses
    var totalSentences = 0
    var savedKeystrokes = 0

    // ---- vocabulary hygiene (dictionary editor) ----
    val blacklist = HashSet<String>()           // deleted words: never learned again
    val corrections = HashMap<String, String>() // typo -> correct form (trained instead)
    val dismissedTypos = HashSet<String>()      // "not a typo": hidden from the typo list

    @Volatile private var dirty = false
    private var vocabCache: List<Pair<String, Int>>? = null

    data class Suggestion(val word: String, val score: Float, val completion: Boolean)
    data class StreamToken(val word: String, val isSentenceStart: Boolean)

    val vocabSize: Int get() = unigram.size

    /** 0..1 — the bottleneck (tokens or vocabulary) rules. */
    val readiness: Float
        get() = minOf(
            1f, totalTokens.toFloat() / READY_TOKENS,
            vocabSize.toFloat() / READY_VOCAB
        )

    val isReady: Boolean get() = readiness >= 1f

    // ---- tokenization ----

    private val tokenRegex = Regex(
        "\\p{L}[\\p{L}\\p{M}0-9]*(?:['’\\-][\\p{L}\\p{M}0-9]+)*|[.!?…;:]"
    )
    private val sentEnd = Regex("[.!?…;:]")

    /** Tokenizes into lowercase words, marking sentence starts. */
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

    // ---- training ----

    fun train(tokens: List<StreamToken>) {
        if (tokens.isEmpty()) return
        // vocabulary hygiene: blacklisted words are never learned (they also
        // break the n-gram context); corrected words train in their corrected
        // form. The text on screen is never touched — only the learning.
        val cleaned = ArrayList<StreamToken>(tokens.size)
        var broke = true
        for (t in tokens) {
            if (t.word in blacklist) { broke = true; continue }
            cleaned.add(StreamToken(corrections[t.word] ?: t.word, t.isSentenceStart || broke))
            broke = false
        }
        if (cleaned.isEmpty()) return
        val now = isoNow()
        if (firstUsed == null) firstUsed = now
        lastTrainedAt = now

        var prev1 = START
        var prev2 = START
        for (t in cleaned) {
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
        daily[today] = (daily[today] ?: 0) + cleaned.size
        if (!activeDays.contains(today)) activeDays.add(today)
        val hourKey = SimpleDateFormat("H", Locale.US).format(Date())
        hourly[hourKey] = (hourly[hourKey] ?: 0) + cleaned.size
        vocabCache = null
        dirty = true
    }

    // ---- prediction ----

    private fun vocab(): List<Pair<String, Int>> {
        if (vocabCache == null) {
            vocabCache = unigram.entries.sortedByDescending { it.value }.map { it.key to it.value }
        }
        return vocabCache!!
    }

    /**
     * @param context last committed words (at most 2 are used)
     * @param partial prefix of the in-progress word ("" = predict the next one)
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

    /** [savedChars] = letters the user did not have to type (+ the space). */
    fun registerAccepted(savedChars: Int = 0) {
        acceptedSuggestions++
        if (savedChars > 0) savedKeystrokes += savedChars
        dirty = true
    }

    /** Punctuation and separators: tone (! ? , .) and sentence length. Space is not stored. */
    fun registerSeparator(ch: String) {
        if (ch == " ") return
        punct[ch] = (punct[ch] ?: 0) + 1
        if (ch in listOf(".", "!", "?", "\n")) totalSentences++
        dirty = true
    }

    /**
     * Most used words with 4+ letters. Shorter ones are mostly function
     * words (de, la, que, no, me…), which say nothing about how you write —
     * the panel shows your real vocabulary instead.
     */
    fun topWords(n: Int): List<Pair<String, Int>> =
        unigram.entries.filter { it.key.length >= 4 }
            .sortedByDescending { it.value }.take(n).map { it.key to it.value }

    fun topBigrams(n: Int): List<Pair<String, Int>> =
        bigram.entries.filter { !it.key.startsWith("$START ") }
            .sortedByDescending { it.value }.take(n).map { it.key to it.value }

    /** Most repeated 3-word sequences ("no sé qué", "a ver si"…). */
    fun topTrigrams(n: Int): List<Pair<String, Int>> =
        trigram.entries.filter { START !in it.key }
            .sortedByDescending { it.value }.take(n).map { it.key to it.value }

    // ---- persistence ----

    fun load() {
        val raw = prefs().getString(KEY_MODEL, null) ?: return
        try {
            val o = JSONObject(raw)
            if (o.optInt("version") != 1) return
            unigram.clear(); bigram.clear(); trigram.clear()
            daily.clear(); activeDays.clear()
            hourly.clear(); punct.clear()
            blacklist.clear(); corrections.clear(); dismissedTypos.clear()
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
            // optional fields: absent in models saved before statistics existed
            if (o.has("hourly")) loadMap(o.getJSONObject("hourly"), hourly)
            if (o.has("punct")) loadMap(o.getJSONObject("punct"), punct)
            totalSentences = o.optInt("totalSentences")
            savedKeystrokes = o.optInt("savedKeystrokes")
            // hygiene lists: absent in models saved before the dictionary editor
            if (o.has("blacklist")) {
                val bl = o.getJSONArray("blacklist")
                for (i in 0 until bl.length()) blacklist.add(bl.getString(i))
            }
            if (o.has("corrections")) {
                val co = o.getJSONObject("corrections")
                val ks = co.keys()
                while (ks.hasNext()) {
                    val k = ks.next()
                    corrections[k] = co.getString(k)
                }
            }
            if (o.has("dismissedTypos")) {
                val dt = o.getJSONArray("dismissedTypos")
                for (i in 0 until dt.length()) dismissedTypos.add(dt.getString(i))
            }
            vocabCache = null
            dirty = false
        } catch (_: Exception) { /* corrupt model -> start from scratch */ }
    }

    /** Saves only if there were changes. Returns true if it wrote. */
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
            o.put("hourly", dumpMap(hourly))
            o.put("punct", dumpMap(punct))
            o.put("totalSentences", totalSentences)
            o.put("savedKeystrokes", savedKeystrokes)
            val bl = org.json.JSONArray()
            blacklist.forEach { bl.put(it) }
            o.put("blacklist", bl)
            val co = JSONObject()
            for ((k, v) in corrections) co.put(k, v)
            o.put("corrections", co)
            val dt = org.json.JSONArray()
            dismissedTypos.forEach { dt.put(it) }
            o.put("dismissedTypos", dt)
            prefs().edit().putString(KEY_MODEL, o.toString()).apply()
            dirty = false
        } catch (_: Exception) { /* out of space -> the save is lost, not the session */ }
    }

    fun wasNotified(): Boolean = prefs().getBoolean(KEY_NOTIFIED, false)
    fun markNotified() { prefs().edit().putBoolean(KEY_NOTIFIED, true).apply() }

    fun wipe() {
        unigram.clear(); bigram.clear(); trigram.clear()
        totalTokens = 0; totalChars = 0
        acceptedSuggestions = 0; shownSuggestions = 0
        daily.clear(); activeDays.clear()
        hourly.clear(); punct.clear()
        blacklist.clear(); corrections.clear(); dismissedTypos.clear()
        totalSentences = 0; savedKeystrokes = 0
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

    // ---- derived statistics ----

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

    /** Cumulative word series for the last [n] days (for the evolution chart). */
    fun cumulativeDays(n: Int): List<Int> {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val out = ArrayList<Int>()
        var acc = 0
        for (i in n - 1 downTo 0) {
            val cal = java.util.Calendar.getInstance()
            cal.add(java.util.Calendar.DATE, -i)
            acc += daily[fmt.format(cal.time)] ?: 0
            out.add(acc)
        }
        return out
    }

    /** Words per day-part: madrugada 0-5, mañana 6-11, tarde 12-17, noche 18-23. */
    fun dayParts(): List<Pair<String, Int>> {
        val names = listOf("madrugada", "mañana", "tarde", "noche")
        val sums = IntArray(4)
        for ((h, c) in hourly) {
            val hour = h.toIntOrNull() ?: continue
            sums[when (hour) {
                in 6..11 -> 1
                in 12..17 -> 2
                in 18..23 -> 3
                else -> 0
            }] += c
        }
        return names.mapIndexed { i, name -> name to sums[i] }
    }

    /** Words aggregated by weekday (index 0 = Sunday). */
    fun weekdayTotals(): IntArray {
        val out = IntArray(7)
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val cal = java.util.Calendar.getInstance()
        for ((k, v) in daily) {
            try {
                val d = fmt.parse(k) ?: continue
                cal.time = d
                out[cal.get(java.util.Calendar.DAY_OF_WEEK) - 1] += v
            } catch (_: Exception) { }
        }
        return out
    }

    /** Your record day: date ("yyyy-MM-dd") to words. */
    fun recordDay(): Pair<String, Int>? =
        daily.entries.maxByOrNull { it.value }?.let { it.key to it.value }

    fun punctCount(ch: String): Int = punct[ch] ?: 0

    fun avgSentenceLength(): Float =
        if (totalSentences > 0) totalTokens.toFloat() / totalSentences else 0f

    /** Words used exactly once. */
    fun hapaxCount(): Int = unigram.values.count { it == 1 }

    /** vocabulary / words: 1.0 = you never repeat yourself; the lower, the more you do. */
    fun lexicalDiversity(): Float =
        if (totalTokens > 0) vocabSize.toFloat() / totalTokens else 0f

    /** % of tokens with ñ and % with an accent/diaeresis, weighted by frequency. */
    fun accentShare(): Pair<Float, Float> {
        if (totalTokens == 0) return 0f to 0f
        var withN = 0
        var withTilde = 0
        for ((w, c) in unigram) {
            if ('ñ' in w) withN += c
            if (w.any { it in "áéíóúü" }) withTilde += c
        }
        return withN.toFloat() / totalTokens to withTilde.toFloat() / totalTokens
    }

    /** Function words: excluded so your real filler words stand out. */
    private val STOPWORDS = setOf(
        "el", "la", "los", "las", "un", "una", "unos", "unas", "de", "del", "que", "en", "y", "e",
        "o", "u", "a", "al", "es", "son", "soy", "eres", "mi", "mis", "tu", "tus", "su", "sus",
        "me", "te", "se", "lo", "le", "les", "no", "si", "sí", "por", "para", "con", "sin", "como",
        "pero", "más", "mas", "muy", "ya", "ni", "este", "esta", "esto", "ese", "esa", "eso", "hay", "fue",
        "ser", "yo", "tú", "él", "ella", "nos", "the", "an", "to", "of", "and", "or", "is", "are",
        "it", "its", "in", "on", "at", "i", "you", "he", "she", "we", "they", "my", "your", "for",
        "with", "not", "so", "if", "be", "im", "dont"
    )

    /** Very frequent short words (2-6 letters) that are not function words: your filler words. */
    fun topShortWords(n: Int): List<Pair<String, Int>> =
        unigram.entries
            .filter { it.key.length in 2..6 && it.key !in STOPWORDS }
            .sortedByDescending { it.value }
            .take(n)
            .map { it.key to it.value }

    // ---- vocabulary hygiene (dictionary editor) ----

    /** Words containing [query], most frequent first (for the dictionary editor). */
    fun searchWords(query: String, limit: Int = 30): List<Pair<String, Int>> {
        val q = query.lowercase().trim()
        if (q.isEmpty()) return emptyList()
        return unigram.entries
            .filter { q in it.key }
            .sortedByDescending { it.value }
            .take(limit)
            .map { it.key to it.value }
    }

    /**
     * Deletes a word from the model (unigram + every n-gram containing it)
     * and blacklists it, so the keyboard never learns or predicts it again.
     * Auto-corrections targeting it are dropped too, or they would resurrect it.
     */
    fun deleteWord(word: String): Boolean {
        val w = word.lowercase().trim()
        if (w.isEmpty() || !unigram.containsKey(w)) return false
        removeWordEverywhere(w)
        blacklist.add(w)
        corrections.remove(w)
        corrections.entries.removeAll { it.value == w }
        vocabCache = null
        dirty = true
        return true
    }

    /**
     * Merges [from] into [to]: its frequency and n-grams move to the correct
     * form, and an auto-correction is recorded, so typing [from] from now on
     * trains [to]. What appears on screen is never modified — only learning.
     */
    fun mergeWord(from: String, to: String): Boolean {
        val a = from.lowercase().trim()
        val b = to.lowercase().trim()
        if (a.isEmpty() || b.isEmpty() || a == b) return false
        if (!unigram.containsKey(a) &&
            bigram.keys.none { it.startsWith("$a ") || it.endsWith(" $a") }
        ) return false

        val c = unigram.remove(a) ?: 0
        unigram[b] = (unigram[b] ?: 0) + c
        totalChars += c * (b.length - a.length) // same tokens, different form

        val newBig = HashMap<String, Int>()
        for ((k, v) in bigram) {
            val nk = replaceWordInNgram(k, a, b)
            newBig[nk] = (newBig[nk] ?: 0) + v
        }
        bigram.clear()
        bigram.putAll(newBig)
        val newTri = HashMap<String, Int>()
        for ((k, v) in trigram) {
            val nk = replaceWordInNgram(k, a, b)
            newTri[nk] = (newTri[nk] ?: 0) + v
        }
        trigram.clear()
        trigram.putAll(newTri)

        // auto-correction; chains are flattened (x -> a becomes x -> b)
        corrections[a] = b
        for (e in corrections) if (e.key != a && e.value == a) e.setValue(b)
        // merging means both forms are wanted: neither stays blacklisted
        blacklist.remove(a)
        blacklist.remove(b)
        vocabCache = null
        dirty = true
        return true
    }

    /** Removes a word from the blacklist: it can be learned again (old counts are gone). */
    fun unblacklist(word: String) {
        if (blacklist.remove(word)) dirty = true
    }

    /** Removes an auto-correction: typing [from] trains [from] again. */
    fun removeCorrection(from: String) {
        if (corrections.remove(from) != null) dirty = true
    }

    /** "This one is fine": stop offering it as a possible typo. */
    fun dismissTypo(word: String) {
        dismissedTypos.add(word)
        dirty = true
    }

    /**
     * Possible typos: rare words (1-2 uses, 4+ letters) at edit distance 1 —
     * or one adjacent-letter swap — from your frequent words (8+ uses).
     * Returns (word, count, suggestion), best guesses first.
     */
    fun suspectedTypos(limit: Int = 12): List<Triple<String, Int, String>> {
        val snapshot = HashMap(unigram) // copy: safe to call off the UI thread
        val frequent = snapshot.entries
            .filter { it.value >= 8 }
            .sortedByDescending { it.value }
            .map { it.key }
        if (frequent.isEmpty()) return emptyList()
        val byLen = HashMap<Int, MutableList<String>>()
        for (f in frequent) byLen.getOrPut(f.length) { ArrayList() }.add(f)

        val out = ArrayList<Triple<String, Int, String>>()
        for ((w, c) in snapshot) {
            if (c > 2 || w.length < 4) continue
            if (w in dismissedTypos || w in blacklist || corrections.containsKey(w)) continue
            var guess: String? = null
            for (len in w.length - 1..w.length + 1) {
                val bucket = byLen[len] ?: continue
                for (f in bucket) {
                    if (looksLikeTypo(w, f)) {
                        guess = f
                        break
                    }
                }
                if (guess != null) break
            }
            if (guess != null) out.add(Triple(w, c, guess))
        }
        return out
            .sortedByDescending { snapshot[it.third] ?: 0 }
            .take(limit)
    }

    /** Edit distance 1 between [w] and [f], also counting one adjacent swap. */
    private fun looksLikeTypo(w: String, f: String): Boolean {
        if (w == f) return false
        val lw = w.length
        val lf = f.length
        if (abs(lw - lf) > 1) return false
        if (lw == lf) {
            var firstDiff = -1
            var diffs = 0
            for (i in 0 until lw) {
                if (w[i] != f[i]) {
                    if (++diffs > 2) return false
                    if (firstDiff < 0) firstDiff = i
                }
            }
            if (diffs == 1) return true
            // adjacent swap: "baiel" vs "baile"
            return diffs == 2 && firstDiff + 1 < lw &&
                w[firstDiff] == f[firstDiff + 1] && w[firstDiff + 1] == f[firstDiff]
        }
        // one inserted/deleted letter
        val s = if (lw < lf) w else f
        val l = if (lw < lf) f else w
        var i = 0
        var j = 0
        var skipped = false
        while (i < s.length && j < l.length) {
            if (s[i] == l[j]) {
                i++
                j++
            } else {
                if (skipped) return false
                skipped = true
                j++
            }
        }
        return true
    }

    private fun removeWordEverywhere(w: String) {
        val c = unigram.remove(w)
        if (c != null) {
            totalTokens = (totalTokens - c).coerceAtLeast(0)
            totalChars = (totalChars - c * w.length).coerceAtLeast(0)
        }
        bigram.keys.removeAll { it.startsWith("$w ") || it.endsWith(" $w") }
        trigram.keys.removeAll { it.startsWith("$w ") || it.endsWith(" $w") || it.contains(" $w ") }
    }

    /** Whole-word replacement inside an n-gram key ("</s>" tokens included). */
    private fun replaceWordInNgram(key: String, a: String, b: String): String =
        key.split(" ").joinToString(" ") { if (it == a) b else it }
}
