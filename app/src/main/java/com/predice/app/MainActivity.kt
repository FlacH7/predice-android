package com.predice.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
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
import com.predice.ime.PredictorEngine

/**
 * Panel de predice_ — qué dicen de ti tus mensajes.
 * El entrenamiento ocurre en el teclado (PrediceIME) mientras escribes en
 * cualquier app; aquí solo vienes a mirar.
 */
class MainActivity : Activity() {

    private lateinit var engine: PredictorEngine

    // paleta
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
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun mono(tv: TextView): TextView {
        tv.typeface = Typeface.MONOSPACE
        return tv
    }

    private fun buildUi() {
        val scroll = ScrollView(this).apply { setBackgroundColor(ink) }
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

        // botones de activación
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

    // ---- UI dinámica ----

    private var dynamicSection: LinearLayout? = null

    private fun refresh() {
        dynamicSection?.let { root.removeView(it) }
        val sec = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        dynamicSection = sec

        // ---- estado del modelo ----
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

        // ---- tu retrato ----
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

        // ---- tu semana ----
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

        // ---- tu evolución ----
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

        // ---- tu reloj ----
        sec.addView(sectionTitle("Tu reloj de escritura"))
        sec.addView(panel().apply {
            val parts = engine.dayParts()
            val total = parts.sumOf { it.second }
            if (total == 0) {
                addView(emptyNote("Aún no hay datos de horarios (se recogen desde la v2.2)."))
            } else {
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

        // ---- cifras ----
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
            "Teclas ahorradas" to "${engine.savedKeystrokes}",
        ))

        // ---- puntuación y tono ----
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

        // ---- vocabulario ----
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

        // ---- top palabras ----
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

        // ---- giros favoritos ----
        sec.addView(sectionTitle("Tus giros favoritos"))
        sec.addView(panel().apply {
            val top = engine.topBigrams(8)
            if (top.isEmpty()) {
                addView(emptyNote("Cuando escribas más, aquí verás los pares de palabras que más repites."))
            } else {
                addView(chips(top))
            }
        })

        // ---- frases hechas ----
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

        // ---- muletillas ----
        sec.addView(sectionTitle("Tus muletillas"))
        sec.addView(panel().apply {
            val top = engine.topShortWords(6)
            if (top.isEmpty()) {
                addView(emptyNote("Aún no se distinguen muletillas. Se filtran las palabras funcionales (el, que, de…) para dejar solo las tuyas."))
            } else {
                addView(chips(top))
            }
        })

        // ---- idiomas del teclado ----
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

        // ---- datos ----
        sec.addView(sectionTitle("Tus datos"))
        sec.addView(panel().apply {
            addView(TextView(context).apply {
                text = "Todo el aprendizaje ocurre en tu teléfono. La app no tiene permiso de internet: nada sale del dispositivo. Los campos de contraseña nunca se registran."
                textSize = 13f
                setTextColor(paperDim)
                setPadding(0, 0, 0, dp(10))
            })
            addView(button("Exportar modelo (JSON)", false) { exportModel() })
            addView(button("Importar modelo", false) { importModel() })
            addView(button("Borrar todo", danger = true) { confirmWipe() })
        })

        root.addView(sec)
    }

    // ---- tu retrato: frases generadas a partir de las estadísticas ----

    private fun portraitLines(): List<String> {
        val lines = ArrayList<String>()

        // franja horaria dominante
        val parts = engine.dayParts()
        val totalH = parts.sumOf { it.second }
        if (totalH >= 60) {
            val top = parts.maxByOrNull { it.second }!!
            lines.add("Escribes sobre todo por la ${top.first} (${top.second * 100 / totalH}% de tus palabras).")
        }

        // día de la semana fuerte
        val wd = engine.weekdayTotals()
        if (wd.sum() >= 60) {
            val names = arrayOf("domingos", "lunes", "martes", "miércoles", "jueves", "viernes", "sábados")
            val i = wd.indices.maxByOrNull { wd[it] } ?: 0
            lines.add("Tu día fuerte: los ${names[i]}.")
        }

        // día récord
        engine.recordDay()?.let { (fecha, n) ->
            lines.add("Tu día más locuaz fue el ${fecha.substring(8)}/${fecha.substring(5, 7)}: $n palabras.")
        }

        // preguntas vs exclamaciones
        val q = engine.punctCount("?")
        val e = engine.punctCount("!")
        if (q + e >= 10) {
            lines.add(when {
                q >= e * 2 -> "Preguntas mucho más de lo que exclamas ($q ? por $e !)."
                e >= q * 2 -> "Exclamas mucho más de lo que preguntas ($e ! por $q ?)."
                else -> "Preguntas y exclamas en dosis parecidas ($q ?, $e !)."
            })
        }

        // longitud media de frase
        if (engine.totalSentences >= 20) {
            val avg = engine.avgSentenceLength()
            val adj = when {
                avg < 6f -> "cortas y directas"
                avg < 12f -> "de longitud media"
                else -> "largas y elaboradas"
            }
            lines.add("Tus frases son $adj (media de ${String.format("%.1f", avg)} palabras).")
        }

        // muletilla
        engine.topShortWords(1).firstOrNull()?.let { (w, c) ->
            if (c >= 10) lines.add("«$w» se te pega: $c veces y contando.")
        }

        // teclas ahorradas
        if (engine.savedKeystrokes >= 50) {
            lines.add("El teclado te ha ahorrado unas ${engine.savedKeystrokes} pulsaciones.")
        }

        // racha
        val streak = engine.dayStreak()
        if (streak >= 3) lines.add("Llevas $streak días seguidos escribiendo.")

        return lines.take(6)
    }

    // ---- helpers de UI ----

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

    /** Fila etiqueta + barra + número (semana, reloj…). */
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

    /** Mini-gráfica de línea dibujada a mano (evolución acumulada). */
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

    /** Chips de dos en dos: "texto ×n" (giros favoritos, muletillas). */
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

    // ---- acciones ----

    private fun exportModel() {
        val json = engine.exportJson()
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_TEXT, json)
            putExtra(Intent.EXTRA_SUBJECT, "predice-modelo.json")
        }
        startActivity(Intent.createChooser(send, "Exportar modelo"))
    }

    private fun importModel() {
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
