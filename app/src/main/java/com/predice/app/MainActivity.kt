package com.predice.app

import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.predice.ime.PredictorEngine
import com.predice.ime.UpdateChecker

/**
 * predice_ panel — what your messages say about you.
 * Training happens in the keyboard (PrediceIME) while you write in any
 * app; this screen is only for looking at the metrics.
 *
 * Extends androidx ComponentActivity (not plain android.app.Activity)
 * because registerForActivityResult — used by the model export/import
 * launchers below — is defined on ComponentActivity. Plain Activity
 * does not have it, and the build fails with "Unresolved reference".
 *
 * The import launchers override createIntent only to attach
 * EXTRA_INITIAL_URI (the Downloads folder hint): androidx's OpenDocument
 * and CreateDocument do not expose that extra, so without the override
 * the pickers would always open in their last location.
 */
class MainActivity : ComponentActivity() {

    private lateinit var engine: PredictorEngine

    // palette
    private val ink = 0xFF191919.toInt()
    private val surface = 0xFF212120.toInt()
    private val surface2 = 0xFF282827.toInt()
    private val paper = 0xFFF5F2EE.toInt()
    private val paperDim = 0xFFA8A49D.toInt()
    private val peach = 0xFFFEAA90.toInt()
    private val peachDeep = 0xFFE8876B.toInt()
    private val peachInk = 0xFF2A130C.toInt()
    private val blue = 0xFF7A93FF.toInt()

    private lateinit var root: LinearLayout
    private lateinit var scrollView: ScrollView

    // ---- model export/import as real files ----
    // The model is a plain JSON in Downloads: export writes it with the
    // system save dialog, import reads it back with the system picker.
    // No storage permissions, nothing leaves the phone.

    // The system pickers are asked to open in Downloads via
    // DocumentsContract.EXTRA_INITIAL_URI (a hint: devices may ignore it).
    // androidx's OpenDocument/CreateDocument contracts do not expose that
    // extra, so both contracts are subclassed just to attach it. The hint
    // exists since API 26 (Build.VERSION_CODES.O); on API 24-25 the pickers
    // simply open in their last location.
    private val downloadsTreeUri: Uri =
        Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ADownload")

    private fun withDownloadsHint(intent: Intent): Intent {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, downloadsTreeUri)
        }
        return intent
    }

    private val exportLauncher =
        registerForActivityResult(
            object : ActivityResultContracts.CreateDocument("application/json") {
                override fun createIntent(context: android.content.Context, input: String): Intent =
                    withDownloadsHint(super.createIntent(context, input))
            }
        ) { uri ->
            if (uri == null) {
                toast("Exportación cancelada.")
                return@registerForActivityResult
            }
            try {
                contentResolver.openOutputStream(uri, "wt")!!.use {
                    it.write(engine.exportJson().toByteArray(Charsets.UTF_8))
                }
                toast("Modelo guardado en Descargas.")
            } catch (_: Exception) {
                toast("No se pudo guardar el fichero.")
            }
        }

    private val importLauncher =
        registerForActivityResult(
            object : ActivityResultContracts.OpenDocument() {
                override fun createIntent(context: android.content.Context, input: Array<String>): Intent =
                    withDownloadsHint(super.createIntent(context, input))
            }
        ) { uri ->
            if (uri == null) {
                toast("Importación cancelada.")
                return@registerForActivityResult
            }
            val json = try {
                contentResolver.openInputStream(uri)!!.use {
                    String(it.readBytes(), Charsets.UTF_8)
                }
            } catch (_: Exception) {
                null
            }
            val ok = json != null && engine.importJson(json)
            toast(if (ok) "Modelo importado correctamente" else "No se pudo importar el fichero.")
            if (ok) refresh()
        }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        engine = PredictorEngine(this)
        engine.load()
        buildUi()
    }

    override fun onResume() {
        super.onResume()
        engine.load()
        refresh()
        // daily update check; repaint if a newer release shows up
        if (UpdateChecker.dueToday(this)) {
            UpdateChecker.checkAsync(this) { runOnUiThread { refresh() } }
        }
    }

    override fun onDestroy() {
        updateReceiver?.let { try { unregisterReceiver(it) } catch (_: Exception) {} }
        updateReceiver = null
        super.onDestroy()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun mono(tv: TextView): TextView {
        tv.typeface = Typeface.MONOSPACE
        return tv
    }

    private fun buildUi() {
        val scroll = ScrollView(this).apply { setBackgroundColor(ink) }
        scrollView = scroll
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(20), dp(16), dp(32))
        }
        scroll.addView(root)

        // header
        root.addView(mono(TextView(this).apply {
            text = "predice_"
            textSize = 22f
            setTextColor(paper)
            setTypeface(typeface, Typeface.BOLD)
        }))
        root.addView(TextView(this).apply {
            text = "Tu teclado aprende mientras escribes en cualquier app. Aquí solo miras."
            textSize = 13f
            setTextColor(paperDim)
            setPadding(0, dp(4), 0, dp(16))
        })

        // activation buttons
        root.addView(panel().apply {
            addView(mono(TextView(context).apply {
                text = "CONFIGURACIÓN DEL TECLADO"
                textSize = 11f
                setTextColor(paperDim)
                letterSpacing = 0.15f
                setPadding(0, 0, 0, dp(10))
            }))
            addView(button("1 · Activar teclado en Ajustes", false) {
                startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
            })
            addView(button("2 · Elegir predice_ como teclado", true) {
                val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showInputMethodPicker()
            })
        })

        setContentView(scroll)
        refresh()
    }

    // ---- dynamic UI ----

    private var dynamicSection: LinearLayout? = null
    private var updateReceiver: BroadcastReceiver? = null

    // download progress polling (see the update banner)
    private val uiHandler = Handler(Looper.getMainLooper())
    private var downloadBar: ProgressBar? = null
    private var downloadPct: TextView? = null
    private var downloadButton: Button? = null
    private var pollStarted = false
    private val pollTick = object : Runnable {
        override fun run() {
            val s = UpdateChecker.downloadState(this@MainActivity)
            // only success/failure ends the flow (success opens the system
            // installer via UpdateChecker's receiver); paused/pending keep
            // the bar alive — the system may be waiting for a network
            if (s == null || s.status == android.app.DownloadManager.STATUS_SUCCESSFUL ||
                s.status == android.app.DownloadManager.STATUS_FAILED
            ) {
                if (s?.status == android.app.DownloadManager.STATUS_FAILED) {
                    Toast.makeText(this@MainActivity,
                        "La descarga falló. Inténtalo de nuevo.", Toast.LENGTH_LONG).show()
                }
                downloadBar = null
                downloadPct = null
                downloadButton = null
                refresh()
                return
            }
            val pct = if (s.total > 0) ((s.soFar * 100) / s.total).toInt() else 0
            downloadBar?.progress = pct
            downloadPct?.text = if (s.total > 0)
                "$pct% · ${UpdateChecker.humanBytes(s.soFar)} / ${UpdateChecker.humanBytes(s.total)}"
            else
                UpdateChecker.humanBytes(s.soFar)
            uiHandler.postDelayed(this, 300)
        }
    }

    private fun refresh() {
        dynamicSection?.let { root.removeView(it) }
        val sec = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        dynamicSection = sec

        // ---- update banner (sits above everything else when a newer
        //      signed release exists in the repo) ----
        if (UpdateChecker.updateAvailable(this)) {
            sec.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(peach)
                setPadding(dp(16), dp(14), dp(16), dp(14))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, 0, dp(12)) }

                addView(mono(TextView(context).apply {
                    text = "ACTUALIZACIÓN DISPONIBLE"
                    textSize = 11f
                    setTextColor(peachInk)
                    letterSpacing = 0.15f
                }))
                addView(mono(TextView(context).apply {
                    text = "predice_ ${UpdateChecker.latestVersion(context)}"
                    textSize = 28f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(peachInk)
                    setPadding(0, dp(4), 0, dp(4))
                }))
                addView(TextView(context).apply {
                    text = "Toca para descargarla. Android te pedirá confirmar la instalación; tu modelo y tus estadísticas se conservan."
                    textSize = 13f
                    setTextColor(peachInk)
                    setPadding(0, 0, 0, dp(8))
                })
                val btn = mono(Button(context).apply {
                    text = "Descargar e instalar"
                    isAllCaps = false
                    textSize = 13f
                    setTextColor(paper)
                    setBackgroundColor(peachInk)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(48)
                    ).apply { setMargins(0, dp(4), 0, dp(4)) }
                })
                val barRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    visibility = View.GONE
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { setMargins(0, dp(4), 0, dp(4)) }
                }
                val bar = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
                    max = 100
                    progressDrawable.setColorFilter(peachInk, android.graphics.PorterDuff.Mode.SRC_IN)
                    layoutParams = LinearLayout.LayoutParams(0, dp(8), 1f)
                }
                val pct = mono(TextView(context).apply {
                    text = "0%"
                    textSize = 12f
                    setTextColor(peachInk)
                    setPadding(dp(10), 0, 0, 0)
                })
                barRow.addView(bar)
                barRow.addView(pct)
                btn.setOnClickListener { startDownload(btn, barRow, bar, pct) }
                addView(btn)
                addView(barRow)
            })
        }

        // ---- model status ----
        sec.addView(panel().apply {
            val head = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            head.addView(mono(TextView(context).apply {
                text = "ESTADO DEL MODELO"
                textSize = 11f
                setTextColor(paperDim)
                letterSpacing = 0.15f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }))
            head.addView(mono(TextView(context).apply {
                text = if (engine.isReady) "LISTO" else "ENTRENANDO"
                textSize = 11f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(if (engine.isReady) peachInk else paperDim)
                setBackgroundColor(if (engine.isReady) peach else surface2)
                setPadding(dp(8), dp(4), dp(8), dp(4))
            }))
            addView(head)

            addView(mono(TextView(context).apply {
                text = "${(engine.readiness * 100).toInt()}%"
                textSize = 48f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(if (engine.isReady) peach else paper)
                setPadding(0, dp(8), 0, dp(8))
            }))

            addView(ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
                progress = (engine.readiness * 100).toInt()
                progressDrawable.setColorFilter(peach, android.graphics.PorterDuff.Mode.SRC_IN)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(6)
                )
            })

            addView(TextView(context).apply {
                text = if (engine.isReady)
                    "Tu modelo ya predice en el teclado. Sigue escribiendo: cada palabra lo afina."
                else
                    "Objetivo: ${PredictorEngine.READY_TOKENS} palabras y ${PredictorEngine.READY_VOCAB} distintas. Llevas ${engine.totalTokens} y ${engine.vocabSize}. Escribe con el teclado predice_ en cualquier app."
                textSize = 13f
                setTextColor(paperDim)
                setPadding(0, dp(10), 0, 0)
            })
        })

        // ---- your portrait ----
        sec.addView(sectionTitle("Tu retrato"))
        sec.addView(panel().apply {
            val lines = portraitLines()
            if (lines.isEmpty()) {
                addView(emptyNote("Todavía no te conozco lo suficiente. Sigue escribiendo y aquí aparecerá lo que tus mensajes dicen de ti."))
            } else {
                for (line in lines) {
                    addView(TextView(context).apply {
                        text = "· $line"
                        textSize = 14f
                        setTextColor(paper)
                        setPadding(0, dp(4), 0, dp(4))
                    })
                }
            }
        })

        // ---- your week ----
        sec.addView(sectionTitle("Tu semana"))
        sec.addView(panel().apply {
            val days = engine.lastNDays(7)
            if (days.all { it.second == 0 }) {
                addView(emptyNote("Sin actividad esta semana. Activa el teclado y escribe con normalidad."))
            } else {
                val max = (days.maxByOrNull { it.second }?.second ?: 1).coerceAtLeast(1)
                for ((name, count, today) in days) {
                    addView(statBar(if (today) "hoy" else name, count, max, today))
                }
            }
        })

        // ---- your evolution ----
        sec.addView(sectionTitle("Tu evolución · últimos 30 días"))
        sec.addView(panel().apply {
            val series = engine.cumulativeDays(30)
            if (series.last() == 0) {
                addView(emptyNote("Sin actividad en los últimos 30 días."))
            } else {
                addView(sparkline(series))
                addView(mono(TextView(context).apply {
                    text = "+${series.last()} palabras entrenadas en la ventana"
                    textSize = 11f
                    setTextColor(paperDim)
                    setPadding(0, dp(8), 0, 0)
                }))
            }
        })

        // ---- your clock ----
        sec.addView(sectionTitle("Tu reloj de escritura"))
        sec.addView(panel().apply {
            val parts = engine.dayParts()
            val total = parts.sumOf { it.second }
            if (total == 0) {
                addView(emptyNote("Todavía no hay datos de horarios: se recogen mientras escribes con el teclado."))
            } else {
                addView(clockView(parts))
                val max = parts.maxByOrNull { it.second }!!.second.coerceAtLeast(1)
                for ((name, count) in parts) {
                    addView(statBar(name, count, max, count == max && count > 0))
                }
                val wd = engine.weekdayTotals()
                if (wd.sum() > 0) {
                    val names = arrayOf("domingo", "lunes", "martes", "miércoles", "jueves", "viernes", "sábado")
                    val i = wd.indices.maxByOrNull { wd[it] } ?: 0
                    addView(mono(TextView(context).apply {
                        text = "Tu día fuerte de la semana: ${names[i]}"
                        textSize = 11f
                        setTextColor(paperDim)
                        setPadding(0, dp(10), 0, 0)
                    }))
                }
            }
        })

        // ---- saved keystrokes (highlight) ----
        sec.addView(keystrokesCard())

        // ---- figures ----
        sec.addView(sectionTitle("Tu forma de escribir"))
        sec.addView(grid(
            "Palabras entrenadas" to "${engine.totalTokens}",
            "Vocabulario" to "${engine.vocabSize}",
            "Longitud media" to if (engine.totalTokens > 0)
                String.format("%.1f", engine.totalChars.toFloat() / engine.totalTokens) else "0.0",
            "Racha" to "${engine.dayStreak()} días",
            "Predicciones aceptadas" to "${engine.acceptedSuggestions}",
            "Tasa de acierto" to if (engine.shownSuggestions > 0)
                "${(engine.acceptedSuggestions * 100) / engine.shownSuggestions}%" else "—",
            "Frases escritas" to "${engine.totalSentences}",
            "Días activos" to "${engine.activeDays.size}",
        ))

        // ---- punctuation & tone ----
        sec.addView(sectionTitle("Tu puntuación y tono"))
        sec.addView(grid(
            "Puntos" to "${engine.punctCount(".")}",
            "Comas" to "${engine.punctCount(",")}",
            "Exclamaciones" to "${engine.punctCount("!")}",
            "Preguntas" to "${engine.punctCount("?")}",
            "Enters" to "${engine.punctCount("\n")}",
            "Media por frase" to if (engine.totalSentences > 0)
                String.format("%.1f", engine.avgSentenceLength()) else "—",
        ))

        // ---- vocabulary ----
        sec.addView(sectionTitle("Tu vocabulario"))
        val share = engine.accentShare()
        sec.addView(grid(
            "Diversidad léxica" to if (engine.totalTokens > 0)
                String.format("%.1f%%", engine.lexicalDiversity() * 100) else "—",
            "De un solo uso" to "${engine.hapaxCount()}",
            "Palabras con ñ" to if (engine.totalTokens > 0)
                String.format("%.1f%%", share.first * 100) else "—",
            "Palabras con tilde" to if (engine.totalTokens > 0)
                String.format("%.1f%%", share.second * 100) else "—",
        ))

        // ---- top words ----
        sec.addView(sectionTitle("Tus palabras más usadas"))
        sec.addView(panel().apply {
            val top = engine.topWords(10)
            if (top.isEmpty()) {
                addView(emptyNote("Todavía no hay datos. Activa el teclado y escribe con normalidad."))
            } else {
                val max = top.first().second
                for ((i, pair) in top.withIndex()) {
                    addView(barRow("${i + 1}", pair.first, pair.second, max, i == 0))
                }
            }
        })

        // ---- favorite turns of phrase ----
        sec.addView(sectionTitle("Tus giros favoritos"))
        sec.addView(panel().apply {
            val top = engine.topBigrams(8)
            if (top.isEmpty()) {
                addView(emptyNote("Cuando escribas más, aquí verás los pares de palabras que más repites."))
            } else {
                addView(chips(top))
            }
        })

        // ---- set phrases ----
        sec.addView(sectionTitle("Tus frases hechas"))
        sec.addView(panel().apply {
            val top = engine.topTrigrams(6)
            if (top.isEmpty()) {
                addView(emptyNote("Cuando escribas más, aquí verás las secuencias de tres palabras que más repites."))
            } else {
                for ((phrase, count) in top) {
                    addView(mono(TextView(context).apply {
                        text = "$phrase  ×$count"
                        textSize = 13f
                        setTextColor(paper)
                        setBackgroundColor(surface2)
                        setPadding(dp(12), dp(8), dp(12), dp(8))
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { setMargins(0, dp(3), 0, dp(3)) }
                    }))
                }
            }
        })

        // ---- filler words ----
        sec.addView(sectionTitle("Tus muletillas"))
        sec.addView(panel().apply {
            val top = engine.topShortWords(6)
            if (top.isEmpty()) {
                addView(emptyNote("Aún no se distinguen muletillas. Se filtran las palabras funcionales (el, que, de…) para dejar solo las tuyas."))
            } else {
                addView(chips(top))
            }
        })

        // ---- dictionary hygiene ----
        sec.addView(sectionTitle("Mi diccionario"))
        sec.addView(panel().apply {
            addView(TextView(context).apply {
                text = "El modelo aprende todo lo que tecleas, erratas incluidas. En el diccionario puedes eliminar palabras (no vuelve a aprenderlas) o fusionarlas con la forma correcta (a partir de entonces entrena la forma correcta)."
                textSize = 13f
                setTextColor(paperDim)
                setPadding(0, 0, 0, dp(10))
            })
            addView(button("Abrir mi diccionario", false) {
                startActivity(Intent(context, DictionaryActivity::class.java))
            })
        })

        // ---- keyboard languages ----
        sec.addView(sectionTitle("Idiomas del teclado"))
        sec.addView(panel().apply {
            addView(TextView(context).apply {
                text = "Los layouts que actives rotan con la tecla 🌐 del teclado. El chino funciona en modo pinyin: escribes «ni», tocas 你, y el modelo también aprende tus caracteres chinos."
                textSize = 13f
                setTextColor(paperDim)
                setPadding(0, 0, 0, dp(10))
            })
            addView(langRow("Español (ñ)", "es"))
            addView(langRow("English", "en"))
            addView(langRow("中文 (pinyin)", "zh"))
        })

        // ---- updates ----
        sec.addView(sectionTitle("Actualizaciones"))
        sec.addView(panel().apply {
            addView(mono(TextView(context).apply {
                text = "Versión instalada: ${versionName()} · build ${UpdateChecker.currentCode(context)}"
                textSize = 13f
                setTextColor(paper)
            }))
            addView(TextView(context).apply {
                val last = UpdateChecker.lastCheck(context)
                text = "Última comprobación: ${if (last.isEmpty()) "nunca" else last}\n" +
                    "La app comprueba sola una vez al día; este botón fuerza la comprobación ahora."
                textSize = 12f
                setTextColor(paperDim)
                setPadding(0, dp(4), 0, dp(10))
            })
            addView(button("Buscar actualizaciones", false) { manualUpdateCheck() })
            // the result lands right here, so there is no need to scroll up
            // to the banner to learn whether an update exists
            when {
                UpdateChecker.updateAvailable(context) -> {
                    addView(TextView(context).apply {
                        text = "Nueva versión encontrada: predice_ ${UpdateChecker.latestVersion(context)}"
                        textSize = 13f
                        setTextColor(paper)
                        setPadding(0, dp(6), 0, dp(2))
                    })
                    addView(button("Actualizar ahora", true) {
                        scrollView.smoothScrollTo(0, 0)
                    })
                }
                !UpdateChecker.lastCheck(context).isEmpty() -> {
                    addView(TextView(context).apply {
                        text = "Ya tienes la última versión."
                        textSize = 13f
                        setTextColor(paperDim)
                        setPadding(0, dp(6), 0, dp(2))
                    })
                }
            }
        })

        // ---- feedback ----
        sec.addView(sectionTitle("Enviar feedback"))
        sec.addView(panel().apply {
            addView(TextView(context).apply {
                text = "¿Un fallo o una idea? Se abre un borrador de issue de GitHub en tu navegador con los datos técnicos ya rellenos — solo tienes que contarlo. La app no envía nada por sí misma."
                textSize = 13f
                setTextColor(paperDim)
                setPadding(0, 0, 0, dp(10))
            })
            addView(button("Reportar un problema", false) { openIssue(bug = true) })
            addView(button("Sugerir una idea", false) { openIssue(bug = false) })
        })

        // ---- your data ----
        sec.addView(sectionTitle("Tus datos"))
        sec.addView(panel().apply {
            addView(TextView(context).apply {
                text = "Todo el aprendizaje ocurre en tu teléfono. La única conexión de la app es comprobar si hay una versión nueva en GitHub (una vez al día, o cuando pulsas «Buscar actualizaciones») y descargarla solo si tú la pides: nada de lo que escribes sale del dispositivo. Los botones de feedback abren un borrador de issue en tu navegador; la app no envía nada por su cuenta. Los campos de contraseña nunca se registran."
                textSize = 13f
                setTextColor(paperDim)
                setPadding(0, 0, 0, dp(10))
            })
            addView(button("Exportar modelo a Descargas", false) { exportModel() })
            addView(button("Importar modelo desde un fichero", false) { importModel() })
            addView(button("Borrar todo", danger = true) { confirmWipe() })
        })

        root.addView(sec)
    }

    // ---- your portrait: sentences generated from the statistics ----

    private fun portraitLines(): List<String> {
        val lines = ArrayList<String>()

        // dominant day-part
        val parts = engine.dayParts()
        val totalH = parts.sumOf { it.second }
        if (totalH >= 60) {
            val top = parts.maxByOrNull { it.second }!!
            lines.add("Escribes sobre todo por la ${top.first} (${top.second * 100 / totalH}% de tus palabras).")
        }

        // strong weekday
        val wd = engine.weekdayTotals()
        if (wd.sum() >= 60) {
            val names = arrayOf("domingos", "lunes", "martes", "miércoles", "jueves", "viernes", "sábados")
            val i = wd.indices.maxByOrNull { wd[it] } ?: 0
            lines.add("Tu día fuerte: los ${names[i]}.")
        }

        // record day
        engine.recordDay()?.let { (fecha, n) ->
            lines.add("Tu día más locuaz fue el ${fecha.substring(8)}/${fecha.substring(5, 7)}: $n palabras.")
        }

        // questions vs exclamations
        val q = engine.punctCount("?")
        val e = engine.punctCount("!")
        if (q + e >= 10) {
            lines.add(when {
                q >= e * 2 -> "Preguntas mucho más de lo que exclamas ($q ? por $e !)."
                e >= q * 2 -> "Exclamas mucho más de lo que preguntas ($e ! por $q ?)."
                else -> "Preguntas y exclamas en dosis parecidas ($q ?, $e !)."
            })
        }

        // average sentence length
        if (engine.totalSentences >= 20) {
            val avg = engine.avgSentenceLength()
            val adj = when {
                avg < 6f -> "cortas y directas"
                avg < 12f -> "de longitud media"
                else -> "largas y elaboradas"
            }
            lines.add("Tus frases son $adj (media de ${String.format("%.1f", avg)} palabras).")
        }

        // filler word
        engine.topShortWords(1).firstOrNull()?.let { (w, c) ->
            if (c >= 10) lines.add("«$w» se te pega: $c veces y contando.")
        }

        // saved keystrokes
        if (engine.savedKeystrokes >= 50) {
            lines.add("El teclado te ha ahorrado unas ${engine.savedKeystrokes} pulsaciones.")
        }

        // streak
        val streak = engine.dayStreak()
        if (streak >= 3) lines.add("Llevas $streak días seguidos escribiendo.")

        return lines.take(6)
    }

    // ---- UI helpers ----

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
    }

    /** Label + bar + number row (week, clock…). */
    private fun statBar(label: String, count: Int, max: Int, highlight: Boolean): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(4))
        }
        row.addView(mono(TextView(this).apply {
            text = label
            textSize = 12f
            setTextColor(if (highlight) peach else paperDim)
            layoutParams = LinearLayout.LayoutParams(dp(84), LinearLayout.LayoutParams.WRAP_CONTENT)
        }))
        row.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            this.max = max
            progress = count
            progressDrawable.setColorFilter(
                if (highlight) peach else blue, android.graphics.PorterDuff.Mode.SRC_IN
            )
            layoutParams = LinearLayout.LayoutParams(0, dp(8), 1f)
        })
        row.addView(mono(TextView(this).apply {
            text = "$count"
            textSize = 12f
            setTextColor(paperDim)
            gravity = Gravity.END
            setPadding(dp(10), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(dp(44), LinearLayout.LayoutParams.WRAP_CONTENT)
        }))
        return row
    }

    /** Hand-drawn mini line chart (cumulative evolution). */
    private fun sparkline(values: List<Int>): View {
        val linePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = peach
            strokeWidth = dp(2).toFloat()
            style = android.graphics.Paint.Style.STROKE
            strokeCap = android.graphics.Paint.Cap.ROUND
            strokeJoin = android.graphics.Paint.Join.ROUND
        }
        val dotPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = peach
            style = android.graphics.Paint.Style.FILL
        }
        return object : View(this) {
            override fun onDraw(canvas: android.graphics.Canvas) {
                super.onDraw(canvas)
                if (values.size < 2) return
                val max = (values.maxOrNull() ?: 0).coerceAtLeast(1)
                val pad = dp(6).toFloat()
                val stepX = (width - pad * 2) / (values.size - 1)
                val usableH = height - pad * 2
                var lastX = 0f
                var lastY = 0f
                for ((i, v) in values.withIndex()) {
                    val x = pad + i * stepX
                    val y = pad + usableH * (1f - v.toFloat() / max)
                    if (i > 0) canvas.drawLine(lastX, lastY, x, y, linePaint)
                    lastX = x
                    lastY = y
                }
                canvas.drawCircle(lastX, lastY, dp(3).toFloat(), dotPaint)
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(56)
            ).apply { setMargins(0, dp(6), 0, 0) }
        }
    }

    /**
     * 24-hour circular clock: each day-part fills its quadrant and glows
     * according to how much you write in it. Hour 0 at the top, clockwise.
     */
    private fun clockView(parts: List<Pair<String, Int>>): View {
        val total = parts.sumOf { it.second }.coerceAtLeast(1)
        val max = (parts.maxByOrNull { it.second }?.second ?: 0).coerceAtLeast(1)
        val baseColors = intArrayOf(blue, paperDim, peachDeep, peach) // madrugada/mañana/tarde/noche
        val counts = parts.map { it.second }

        val ring = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE
            strokeCap = android.graphics.Paint.Cap.BUTT
        }
        val labelPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = paperDim
            textSize = dp(10).toFloat()
            typeface = Typeface.MONOSPACE
            textAlign = android.graphics.Paint.Align.CENTER
        }
        val centerBig = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = paper
            textSize = dp(16).toFloat()
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = android.graphics.Paint.Align.CENTER
        }
        val centerSmall = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = paperDim
            textSize = dp(11).toFloat()
            textAlign = android.graphics.Paint.Align.CENTER
        }

        val dominant = parts.indices.maxByOrNull { counts[it] } ?: 0
        val domName = parts[dominant].first
        val domPct = counts[dominant] * 100 / total

        return object : View(this) {
            override fun onDraw(canvas: android.graphics.Canvas) {
                super.onDraw(canvas)
                val strokeW = dp(16).toFloat()
                ring.strokeWidth = strokeW
                val cx = width / 2f
                val cy = height / 2f
                val r = minOf(width, height) / 2f - dp(26) - strokeW / 2
                val rect = android.graphics.RectF(cx - r, cy - r, cx + r, cy + r)

                for (i in 0..3) {
                    val count = counts[i]
                    ring.color = baseColors[i]
                    ring.alpha = if (count == 0) 28 else 70 + 185 * count / max
                    // 6 hours = 90°; small gap between segments
                    canvas.drawArc(rect, -90f + i * 90f + 1.5f, 87f, false, ring)
                }

                // hour labels: 0 top, 6 right, 12 bottom, 18 left
                val lr = r + strokeW / 2 + dp(14)
                canvas.drawText("0", cx, cy - lr + dp(4), labelPaint)
                canvas.drawText("6", cx + lr, cy + dp(4), labelPaint)
                canvas.drawText("12", cx, cy + lr + dp(4), labelPaint)
                canvas.drawText("18", cx - lr, cy + dp(4), labelPaint)

                // center: dominant day-part
                canvas.drawText(domName.uppercase(), cx, cy - dp(2), centerBig)
                canvas.drawText("$domPct% de tus palabras", cx, cy + dp(16), centerSmall)
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(210)
            ).apply { setMargins(0, dp(4), 0, dp(8)) }
        }
    }

    /** Peach highlight card for saved keystrokes, with word/time equivalences. */
    private fun keystrokesCard(): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(peach)
        setPadding(dp(16), dp(14), dp(16), dp(14))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(0, 0, 0, dp(12)) }

        addView(mono(TextView(context).apply {
            text = "TECLAS AHORRADAS"
            textSize = 11f
            setTextColor(peachInk)
            letterSpacing = 0.15f
        }))
        addView(mono(TextView(context).apply {
            text = "${engine.savedKeystrokes}"
            textSize = 52f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(peachInk)
            setPadding(0, dp(4), 0, dp(4))
        }))
        val avgLen = if (engine.totalTokens > 0)
            engine.totalChars.toFloat() / engine.totalTokens else 4.5f
        val wordsEq = (engine.savedKeystrokes / avgLen).toInt()
        val minutesEq = engine.savedKeystrokes / 200 // ~200 chars/min typing on a phone
        addView(TextView(context).apply {
            text = if (engine.savedKeystrokes > 0)
                "≈ $wordsEq palabras que no tuviste que teclear · ≈ $minutesEq min de tecleo"
            else
                "Acepta sugerencias en la barra del teclado y este contador empezará a subir."
            textSize = 13f
            setTextColor(peachInk)
        })
    }

    /** Two-per-row chips: "text ×n" (favorite turns of phrase, filler words). */
    private fun chips(items: List<Pair<String, Int>>): View {
        val container = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        var row: LinearLayout? = null
        for ((i, pair) in items.withIndex()) {
            if (i % 2 == 0) {
                row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                container.addView(row)
            }
            row!!.addView(mono(TextView(this).apply {
                text = "${pair.first}  ×${pair.second}"
                textSize = 13f
                setTextColor(paper)
                setBackgroundColor(surface2)
                setPadding(dp(12), dp(8), dp(12), dp(8))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(dp(3), dp(3), dp(3), dp(3))
                }
                gravity = Gravity.CENTER
            }))
        }
        return container
    }

    private fun langRow(label: String, id: String): View {
        val prefs = getSharedPreferences("predice_settings", MODE_PRIVATE)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, dp(6))
        }
        row.addView(mono(TextView(this).apply {
            text = label
            textSize = 15f
            setTextColor(paper)
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            )
        }))
        var on = prefs.getBoolean("lang_$id", id == "es")
        val toggle = mono(Button(this).apply {
            text = if (on) "ON" else "OFF"
            isAllCaps = false
            textSize = 12f
            setTextColor(if (on) peachInk else paperDim)
            setBackgroundColor(if (on) peach else surface2)
            layoutParams = LinearLayout.LayoutParams(dp(72), dp(40))
        })
        toggle.setOnClickListener {
            on = !on
            prefs.edit().putBoolean("lang_$id", on).apply()
            toggle.text = if (on) "ON" else "OFF"
            toggle.setTextColor(if (on) peachInk else paperDim)
            toggle.setBackgroundColor(if (on) peach else surface2)
        }
        row.addView(toggle)
        return row
    }

    private fun button(
        label: String,
        primary: Boolean = false,
        danger: Boolean = false,
        onClick: () -> Unit,
    ): View = mono(Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 13f
        setTextColor(if (primary) peachInk else if (danger) peachDeep else paper)
        setBackgroundColor(if (primary) peach else surface2)
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(48)
        ).apply { setMargins(0, dp(4), 0, dp(4)) }
    })

    private fun grid(vararg items: Pair<String, String>): View {
        val container = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        var row: LinearLayout? = null
        for ((i, item) in items.withIndex()) {
            if (i % 2 == 0) {
                row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                container.addView(row)
            }
            row!!.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(surface)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(dp(3), dp(3), dp(3), dp(3))
                }
                addView(mono(TextView(context).apply {
                    text = item.first.uppercase()
                    textSize = 10f
                    setTextColor(paperDim)
                    letterSpacing = 0.1f
                }))
                addView(mono(TextView(context).apply {
                    text = item.second
                    textSize = 22f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(paper)
                }))
            })
        }
        return container
    }

    private fun barRow(rank: String, word: String, count: Int, max: Int, first: Boolean): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(4))
        }
        row.addView(mono(TextView(this).apply {
            text = rank
            textSize = 12f
            setTextColor(paperDim)
            layoutParams = LinearLayout.LayoutParams(dp(24), LinearLayout.LayoutParams.WRAP_CONTENT)
            gravity = Gravity.END
        }))
        row.addView(mono(TextView(this).apply {
            text = word
            textSize = 14f
            setTextColor(paper)
            setPadding(dp(10), 0, dp(10), 0)
            layoutParams = LinearLayout.LayoutParams(dp(110), LinearLayout.LayoutParams.WRAP_CONTENT)
        }))
        row.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            this.max = max
            progress = count
            progressDrawable.setColorFilter(
                if (first) peach else blue, android.graphics.PorterDuff.Mode.SRC_IN
            )
            layoutParams = LinearLayout.LayoutParams(0, dp(8), 1f)
        })
        row.addView(mono(TextView(this).apply {
            text = "$count"
            textSize = 12f
            setTextColor(paperDim)
            gravity = Gravity.END
            setPadding(dp(10), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(dp(40), LinearLayout.LayoutParams.WRAP_CONTENT)
        }))
        return row
    }

    // ---- actions ----

    @Suppress("DEPRECATION")
    private fun versionName(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
    } catch (_: Exception) {
        "?"
    }

    /**
     * Forces an update check right now. The answer appears in place, right
     * under the button (see the updates section in refresh()).
     */
    private fun manualUpdateCheck() {
        Toast.makeText(this, "Comprobando…", Toast.LENGTH_SHORT).show()
        UpdateChecker.checkAsync(this) { runOnUiThread { refresh() } }
    }

    /**
     * Starts the APK download and shows a live progress bar under the
     * button, polled from the system DownloadManager (a local query —
     * no extra network use, no notifications). When the download ends,
     * the system installer opens by itself (UpdateChecker's receiver).
     */
    private fun startDownload(btn: TextView, barRow: View, bar: ProgressBar, pct: TextView) {
        updateReceiver = UpdateChecker.downloadAndInstall(this) ?: run {
            Toast.makeText(this, "No se pudo iniciar la descarga.", Toast.LENGTH_SHORT).show()
            return
        }
        btn.isEnabled = false
        btn.text = "Descargando…"
        barRow.visibility = View.VISIBLE
        bar.progress = 0
        pct.text = "0 KB"
        downloadBar = bar
        downloadPct = pct
        if (!pollStarted) {
            pollStarted = true
            uiHandler.postDelayed(pollTick, 300)
        }
    }

    /**
     * Opens a pre-filled GitHub issue draft in the browser, with the
     * technical details (app version, device, Android) already filled in.
     * The app sends nothing itself: the user reviews and submits the
     * draft. No token, no extra permissions — it is just a URL.
     */
    private fun openIssue(bug: Boolean) {
        val version = "${versionName()} · build ${UpdateChecker.currentCode(this)}"
        val device = "${Build.MANUFACTURER} ${Build.MODEL}"
        val android = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
        val title = if (bug) "[Bug] " else "[Idea] "
        val label = if (bug) "bug" else "enhancement"
        val body = if (bug)
            "**Versión de la app:** $version\n" +
                "**Dispositivo:** $device\n" +
                "**Android:** $android\n\n" +
                "**¿Qué pasó?**\n\n\n" +
                "**¿Qué esperabas?**\n\n\n" +
                "**Pasos para reproducirlo:**\n"
        else
            "**Versión de la app:** $version\n\n" +
                "**¿Qué te gustaría?**\n\n\n" +
                "**¿Por qué?**\n"
        val url = "https://github.com/FlacH7/predice-android/issues/new" +
            "?title=" + Uri.encode(title) +
            "&labels=" + Uri.encode(label) +
            "&body=" + Uri.encode(body)
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            Toast.makeText(this, "No se pudo abrir el navegador.", Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Exports the model as a real JSON file. The system save dialog
     * opens in the Downloads folder with the suggested name; from there
     * the file is a normal download the user can see, copy and back up.
     * The date goes in the file name so backups do not overwrite each
     * other: predice-modelo-20261201.json.
     */
    private fun exportModel() {
        val name = "predice-modelo-" + java.text.SimpleDateFormat(
            "yyyyMMdd", java.util.Locale.US
        ).format(java.util.Date()) + ".json"
        exportLauncher.launch(name)
    }

    /**
     * Imports a model: a small chooser offers the system file picker
     * (any JSON on the device, Downloads included) or pasting the JSON
     * text, for models shared as plain text.
     */
    private fun importModel() {
        AlertDialog.Builder(this)
            .setTitle("Importar modelo")
            .setItems(arrayOf("Elegir fichero…", "Pegar texto JSON")) { _, which ->
                when (which) {
                    0 -> openModelFile()
                    1 -> importModelText()
                }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    /**
     * System file picker, seeded with the Downloads folder by the
     * launcher's createIntent override (EXTRA_INITIAL_URI, API 26+).
     * Only .json files are shown.
     */
    private fun openModelFile() {
        importLauncher.launch(arrayOf("application/json"))
    }

    /** Paste-text fallback, for models received as plain text. */
    private fun importModelText() {
        val input = EditText(this).apply {
            hint = "Pega aquí el JSON del modelo"
            setTextColor(paper)
            setHintTextColor(paperDim)
            setBackgroundColor(surface2)
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        AlertDialog.Builder(this)
            .setTitle("Importar modelo")
            .setView(input)
            .setPositiveButton("Importar") { _, _ ->
                val ok = engine.importJson(input.text.toString().trim())
                Toast.makeText(
                    this,
                    if (ok) "Modelo importado correctamente" else "JSON no válido",
                    Toast.LENGTH_LONG
                ).show()
                if (ok) refresh()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun confirmWipe() {
        AlertDialog.Builder(this)
            .setTitle("Borrar todo")
            .setMessage("Se eliminará todo lo que el modelo ha aprendido de tu forma de escribir. ¿Seguro?")
            .setPositiveButton("Borrar") { _, _ ->
                engine.wipe()
                refresh()
                Toast.makeText(this, "Modelo borrado. Empiezas de cero.", Toast.LENGTH_LONG).show()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }
}
