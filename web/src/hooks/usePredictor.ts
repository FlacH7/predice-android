import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import {
  PredictorModel,
  type Suggestion,
  loadModel,
  saveModel,
  loadDraft,
  saveDraft,
  tokenizeStream,
  wasNotified,
  markNotified,
  READY_TOKENS,
  READY_VOCAB,
  dayStreak,
  lastNDays,
} from '@/lib/model'

const SEP_TAIL = /[\s.!?…;:\n]$/

export function usePredictor() {
  const modelRef = useRef<PredictorModel | null>(null)
  if (!modelRef.current) modelRef.current = loadModel()
  const model = modelRef.current

  const [text, setText] = useState<string>(() => loadDraft())
  const [tick, setTick] = useState(0) // fuerza re-derivación de stats
  const [suggestions, setSuggestions] = useState<Suggestion[]>([])
  const [readyBanner, setReadyBanner] = useState(false)
  const [notifPermission, setNotifPermission] = useState<
    'default' | 'granted' | 'denied' | 'unsupported'
  >(() => (typeof Notification === 'undefined' ? 'unsupported' : Notification.permission))

  const committedRef = useRef(0)
  const saveTimer = useRef<number | undefined>(undefined)
  const readyRef = useRef(model.isReady)

  // Al montar: sincronizar el contador de tokens ya entrenados con el borrador cargado
  useEffect(() => {
    const stream = tokenizeStream(text)
    committedRef.current = SEP_TAIL.test(text) || text === '' ? stream.length : Math.max(0, stream.length - 1)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  const schedulePersist = useCallback(() => {
    window.clearTimeout(saveTimer.current)
    saveTimer.current = window.setTimeout(() => {
      saveModel(model)
    }, 400)
  }, [model])

  const bump = useCallback(() => setTick((t) => t + 1), [])

  const recomputeSuggestions = useCallback(
    (currentText: string) => {
      const stream = tokenizeStream(currentText)
      const endsWithSep = SEP_TAIL.test(currentText) || currentText === ''
      const finalized = endsWithSep ? stream : stream.slice(0, -1)
      const partial = endsWithSep ? '' : (stream[stream.length - 1]?.word ?? '')

      // contexto: hasta 2 palabras confirmadas hacia atrás, sin cruzar inicio de frase
      const ctx: string[] = []
      for (let i = finalized.length - 1; i >= 0 && ctx.length < 2; i--) {
        ctx.unshift(finalized[i].word)
        if (finalized[i].isSentenceStart) break
      }

      if (!model.isReady) {
        setSuggestions([])
        return
      }
      const sugg = model.predict(ctx, partial, 3)
      if (sugg.length > 0) {
        model.registerShown(sugg.length)
        schedulePersist()
      }
      setSuggestions(sugg)
    },
    [model, schedulePersist],
  )

  const handleTextChange = useCallback(
    (next: string) => {
      setText(next)
      saveDraft(next)

      const stream = tokenizeStream(next)
      const endsWithSep = SEP_TAIL.test(next) || next === ''
      const finalizedCount = endsWithSep ? stream.length : Math.max(0, stream.length - 1)

      let committed = committedRef.current
      if (finalizedCount < committed) committed = finalizedCount // edición hacia atrás
      if (finalizedCount > committed) {
        model.trainTokens(stream.slice(committed, finalizedCount))
        committed = finalizedCount
        committedRef.current = committed
        schedulePersist()
        bump()

        // ¿Acaba de quedar listo?
        if (!readyRef.current && model.isReady) {
          readyRef.current = true
          if (!wasNotified()) {
            setReadyBanner(true)
            markNotified()
            if (typeof Notification !== 'undefined' && Notification.permission === 'granted') {
              try {
                new Notification('¡Tu modelo está listo! 🎉', {
                  body: 'Predice ya aprendió suficiente de tu forma de escribir. Empieza a usar las predicciones.',
                })
              } catch {
                /* algunos navegadores móviles requieren service worker */
              }
            }
          }
        }
      } else {
        committedRef.current = committed
      }

      recomputeSuggestions(next)
    },
    [model, schedulePersist, bump, recomputeSuggestions],
  )

  const acceptSuggestion = useCallback(
    (word: string) => {
      const current = text
      const endsWithSep = SEP_TAIL.test(current) || current === ''
      let next: string
      if (endsWithSep) {
        const needsSpace = current.length > 0 && !/[\s\n]$/.test(current)
        next = current + (needsSpace ? ' ' : '') + word + ' '
      } else {
        // sustituir la palabra parcial del final
        const m = current.match(/[\p{L}\p{M}0-9]+(?:['’-][\p{L}\p{M}0-9]+)*$/u)
        next = m ? current.slice(0, m.index) + word + ' ' : current + word + ' '
      }
      model.registerAccepted()
      handleTextChange(next)
    },
    [text, model, handleTextChange],
  )

  const clearText = useCallback(() => {
    setText('')
    saveDraft('')
    committedRef.current = 0
    setSuggestions([])
  }, [])

  const requestNotifPermission = useCallback(async () => {
    if (typeof Notification === 'undefined') return
    try {
      const p = await Notification.requestPermission()
      setNotifPermission(p)
    } catch {
      /* ignore */
    }
  }, [])

  const dismissReadyBanner = useCallback(() => setReadyBanner(false), [])

  // Stats derivadas
  const stats = useMemo(() => {
    const d = model.data
    const today = new Date()
    const tk = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, '0')}-${String(
      today.getDate(),
    ).padStart(2, '0')}`
    return {
      readiness: model.readiness,
      isReady: model.isReady,
      totalTokens: d.totalTokens,
      vocabSize: model.vocabSize,
      avgWordLen: d.totalTokens > 0 ? d.totalChars / d.totalTokens : 0,
      wordsToday: d.daily[tk] ?? 0,
      streak: dayStreak(d.daily),
      week: lastNDays(d.daily, 7),
      topWords: model.topWords(10),
      topBigrams: model.topBigrams(8),
      accepted: d.acceptedSuggestions,
      shown: d.shownSuggestions,
      missingTokens: Math.max(0, READY_TOKENS - d.totalTokens),
      missingVocab: Math.max(0, READY_VOCAB - model.vocabSize),
      firstUsed: d.firstUsed,
      lastTrainedAt: d.lastTrainedAt,
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [model, tick])

  return {
    text,
    handleTextChange,
    suggestions,
    acceptSuggestion,
    clearText,
    stats,
    readyBanner,
    dismissReadyBanner,
    notifPermission,
    requestNotifPermission,
    model,
    bump,
  }
}
