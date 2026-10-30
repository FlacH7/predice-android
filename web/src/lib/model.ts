// Motor de predicción de texto personal — modelo de n-gramas (1/2/3-gramas)
// con backoff, entrenamiento incremental y persistencia 100% local.

export const START = '<s>'

export interface ModelData {
  version: 1
  unigram: Record<string, number>
  bigram: Record<string, number> // "a b"
  trigram: Record<string, number> // "a b c"
  totalTokens: number
  totalChars: number
  acceptedSuggestions: number
  shownSuggestions: number
  daily: Record<string, number> // "YYYY-MM-DD" -> palabras entrenadas
  activeDays: string[]
  firstUsed: string | null
  lastTrainedAt: string | null
}

export interface Suggestion {
  word: string
  score: number // 0..1 relativo
  kind: 'next' | 'completion'
}

export const READY_TOKENS = 250
export const READY_VOCAB = 40

const STORAGE_KEY = 'predice.model.v1'
const DRAFT_KEY = 'predice.draft.v1'
const NOTIFIED_KEY = 'predice.notified.v1'

const SENT_END_RE = /[.!?…\n;:]/

export interface StreamToken {
  word: string
  isSentenceStart: boolean
}

/** Tokeniza el texto en palabras minúsculas marcando inicios de frase. */
export function tokenizeStream(text: string): StreamToken[] {
  const out: StreamToken[] = []
  let pendingStart = true
  // Recorremos palabras y signos de cierre de frase en orden
  // Acepta cualquier alfabeto latino (español, inglés, portugués…): el modelo
  // aprende lo que escribes tal cual — spanglish incluido — y nunca corrige.
  const re = /\p{L}[\p{L}\p{M}0-9]*(?:['’-][\p{L}\p{M}0-9]+)*|[.!?…;:]/gu
  let m: RegExpExecArray | null
  while ((m = re.exec(text)) !== null) {
    const t = m[0]
    if (SENT_END_RE.test(t)) {
      pendingStart = true
    } else {
      out.push({ word: t.toLowerCase(), isSentenceStart: pendingStart })
      pendingStart = false
    }
  }
  return out
}

export function emptyModel(): ModelData {
  return {
    version: 1,
    unigram: {},
    bigram: {},
    trigram: {},
    totalTokens: 0,
    totalChars: 0,
    acceptedSuggestions: 0,
    shownSuggestions: 0,
    daily: {},
    activeDays: [],
    firstUsed: null,
    lastTrainedAt: null,
  }
}

function todayKey(): string {
  const d = new Date()
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(
    d.getDate(),
  ).padStart(2, '0')}`
}

export class PredictorModel {
  data: ModelData
  private vocabCache: string[] | null = null

  constructor(data?: ModelData) {
    this.data = data ?? emptyModel()
  }

  get vocabSize(): number {
    return Object.keys(this.data.unigram).length
  }

  get readiness(): number {
    // 0..1 — el cuello de botella manda
    const t = Math.min(1, this.data.totalTokens / READY_TOKENS)
    const v = Math.min(1, this.vocabSize / READY_VOCAB)
    return Math.min(t, v)
  }

  get isReady(): boolean {
    return this.readiness >= 1
  }

  /** Entrena una secuencia de tokens nuevos (en orden). */
  trainTokens(tokens: StreamToken[]) {
    if (tokens.length === 0) return
    const d = this.data
    const now = new Date().toISOString()
    if (!d.firstUsed) d.firstUsed = now
    d.lastTrainedAt = now

    let prev1 = START
    let prev2 = START
    for (const t of tokens) {
      const w = t.word
      const ctx1 = t.isSentenceStart ? START : prev1
      const ctx2 = t.isSentenceStart ? START : prev2

      d.unigram[w] = (d.unigram[w] ?? 0) + 1
      const bk = `${ctx1} ${w}`
      d.bigram[bk] = (d.bigram[bk] ?? 0) + 1
      if (ctx1 !== START) {
        const tk = `${ctx2} ${ctx1} ${w}`
        d.trigram[tk] = (d.trigram[tk] ?? 0) + 1
      }
      d.totalTokens += 1
      d.totalChars += w.length
      prev2 = ctx1
      prev1 = w
    }
    const tk2 = todayKey()
    d.daily[tk2] = (d.daily[tk2] ?? 0) + tokens.length
    if (!d.activeDays.includes(tk2)) d.activeDays.push(tk2)
    this.vocabCache = null
  }

  private vocab(): string[] {
    if (!this.vocabCache) {
      this.vocabCache = Object.entries(this.data.unigram)
        .sort((a, b) => b[1] - a[1])
        .map(([w]) => w)
    }
    return this.vocabCache
  }

  /**
   * Predice hasta `limit` palabras.
   * @param context últimas palabras confirmadas (máx. 2 se usan)
   * @param partial prefijo de la palabra que se está escribiendo ('' = predecir siguiente)
   */
  predict(context: string[], partial: string, limit = 3): Suggestion[] {
    const d = this.data
    if (d.totalTokens === 0) return []
    const w1 = context.length >= 1 ? context[context.length - 1] : START
    const w2 = context.length >= 2 ? context[context.length - 2] : START
    const kind: Suggestion['kind'] = partial ? 'completion' : 'next'

    const scores = new Map<string, number>()
    const add = (word: string, s: number) => {
      if (partial && !word.startsWith(partial)) return
      if (partial && word === partial) return
      scores.set(word, (scores.get(word) ?? 0) + s)
    }

    // Trigrama (peso 3)
    const p3 = `${w2} ${w1} `
    for (const key in d.trigram) {
      if (key.startsWith(p3)) {
        const word = key.slice(p3.length)
        add(word, 3 * d.trigram[key])
      }
    }
    // Bigrama (peso 1.5)
    const p2 = `${w1} `
    for (const key in d.bigram) {
      if (key.startsWith(p2)) {
        const word = key.slice(p2.length)
        add(word, 1.5 * d.bigram[key])
      }
    }
    // Unigrama (peso 0.5, tope para no ahogar el contexto)
    if (scores.size < limit || partial) {
      const uni = this.vocab()
      const cap = Math.min(uni.length, 200)
      for (let i = 0; i < cap; i++) {
        add(uni[i], 0.5 * d.unigram[uni[i]])
        if (scores.size >= limit * 4 && !partial) break
      }
    }

    const sorted = [...scores.entries()].sort((a, b) => b[1] - a[1]).slice(0, limit)
    if (sorted.length === 0) return []
    const max = sorted[0][1]
    return sorted.map(([word, s]) => ({
      word,
      score: max > 0 ? s / max : 0,
      kind,
    }))
  }

  registerShown(n: number) {
    this.data.shownSuggestions += n
  }
  registerAccepted() {
    this.data.acceptedSuggestions += 1
  }

  topWords(n: number): [string, number][] {
    return Object.entries(this.data.unigram)
      .sort((a, b) => b[1] - a[1])
      .slice(0, n)
  }

  topBigrams(n: number): [string, number][] {
    return Object.entries(this.data.bigram)
      .filter(([k]) => !k.startsWith(`${START} `))
      .sort((a, b) => b[1] - a[1])
      .slice(0, n)
  }
}

/* ---------- Persistencia ---------- */

export function loadModel(): PredictorModel {
  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    if (!raw) return new PredictorModel()
    const parsed = JSON.parse(raw) as ModelData
    if (parsed.version !== 1) return new PredictorModel()
    return new PredictorModel(parsed)
  } catch {
    return new PredictorModel()
  }
}

export function saveModel(model: PredictorModel) {
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(model.data))
  } catch {
    // almacenamiento lleno o no disponible — se pierde el guardado, no la sesión
  }
}

export function exportModel(): string {
  return localStorage.getItem(STORAGE_KEY) ?? JSON.stringify(emptyModel())
}

export function importModel(json: string): boolean {
  try {
    const parsed = JSON.parse(json) as ModelData
    if (parsed.version !== 1 || typeof parsed.unigram !== 'object') return false
    localStorage.setItem(STORAGE_KEY, JSON.stringify(parsed))
    return true
  } catch {
    return false
  }
}

export function wipeModel() {
  localStorage.removeItem(STORAGE_KEY)
  localStorage.removeItem(DRAFT_KEY)
  localStorage.removeItem(NOTIFIED_KEY)
}

export function loadDraft(): string {
  return localStorage.getItem(DRAFT_KEY) ?? ''
}
export function saveDraft(text: string) {
  try {
    localStorage.setItem(DRAFT_KEY, text)
  } catch {
    /* ignore */
  }
}

export function wasNotified(): boolean {
  return localStorage.getItem(NOTIFIED_KEY) === '1'
}
export function markNotified() {
  localStorage.setItem(NOTIFIED_KEY, '1')
}

/* ---------- Estadísticas derivadas ---------- */

export function dayStreak(daily: Record<string, number>): number {
  let streak = 0
  const d = new Date()
  // si hoy aún no hay palabras, la racha se cuenta desde ayer
  if (!daily[todayKey()]) d.setDate(d.getDate() - 1)
  for (;;) {
    const key = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(
      d.getDate(),
    ).padStart(2, '0')}`
    if (daily[key] && daily[key] > 0) {
      streak += 1
      d.setDate(d.getDate() - 1)
    } else break
  }
  return streak
}

export function lastNDays(daily: Record<string, number>, n: number) {
  const out: { label: string; value: number; isToday: boolean }[] = []
  const names = ['dom', 'lun', 'mar', 'mié', 'jue', 'vie', 'sáb']
  for (let i = n - 1; i >= 0; i--) {
    const d = new Date()
    d.setDate(d.getDate() - i)
    const key = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(
      d.getDate(),
    ).padStart(2, '0')}`
    out.push({ label: names[d.getDay()], value: daily[key] ?? 0, isToday: i === 0 })
  }
  return out
}
