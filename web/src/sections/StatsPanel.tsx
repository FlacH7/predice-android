import { useRef, useState } from 'react'
import {
  exportModel,
  importModel,
  wipeModel,
  READY_TOKENS,
  READY_VOCAB,
} from '@/lib/model'

interface Stats {
  readiness: number
  isReady: boolean
  totalTokens: number
  vocabSize: number
  avgWordLen: number
  wordsToday: number
  streak: number
  week: { label: string; value: number; isToday: boolean }[]
  topWords: [string, number][]
  topBigrams: [string, number][]
  accepted: number
  shown: number
  missingTokens: number
  missingVocab: number
  firstUsed: string | null
  lastTrainedAt: string | null
}

interface Props {
  stats: Stats
  onDataChanged: () => void
}

function StatCard({
  label,
  value,
  sub,
}: {
  label: string
  value: string
  sub?: string
}) {
  return (
    <div
      className="rounded-xl p-4 flex flex-col gap-1"
      style={{ background: 'var(--surface)' }}
    >
      <span
        className="font-display text-[11px] uppercase tracking-wider"
        style={{ color: 'var(--paper-dim)' }}
      >
        {label}
      </span>
      <span
        className="font-display text-[26px] leading-none font-semibold tabular-nums"
        style={{ color: 'var(--paper)' }}
      >
        {value}
      </span>
      {sub && (
        <span className="font-display text-[11px]" style={{ color: 'var(--paper-dim)' }}>
          {sub}
        </span>
      )}
    </div>
  )
}

function SectionTitle({ children }: { children: string }) {
  return (
    <h2
      className="font-display text-[12px] uppercase tracking-[0.18em] mt-8 mb-3"
      style={{ color: 'var(--paper-dim)' }}
    >
      {children}
    </h2>
  )
}

export default function StatsPanel({ stats, onDataChanged }: Props) {
  const fileRef = useRef<HTMLInputElement>(null)
  const [confirmWipe, setConfirmWipe] = useState(false)
  const [importMsg, setImportMsg] = useState<string | null>(null)

  const maxTop = stats.topWords[0]?.[1] ?? 1
  const maxWeek = Math.max(1, ...stats.week.map((d) => d.value))
  const acceptRate =
    stats.shown > 0 ? Math.round((stats.accepted / stats.shown) * 100) : 0

  const doExport = () => {
    const blob = new Blob([exportModel()], { type: 'application/json' })
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = 'predice-modelo.json'
    a.click()
    URL.revokeObjectURL(url)
  }

  const doImport = (file: File) => {
    const reader = new FileReader()
    reader.onload = () => {
      const ok = importModel(String(reader.result))
      setImportMsg(ok ? 'Modelo importado correctamente.' : 'Archivo no válido.')
      if (ok) onDataChanged()
      window.setTimeout(() => setImportMsg(null), 3000)
    }
    reader.readAsText(file)
  }

  const doWipe = () => {
    if (!confirmWipe) {
      setConfirmWipe(true)
      window.setTimeout(() => setConfirmWipe(false), 3000)
      return
    }
    wipeModel()
    setConfirmWipe(false)
    onDataChanged()
  }

  const btnBase =
    'min-h-[44px] px-4 rounded-lg font-display text-[13px] font-medium transition-colors duration-150 active:scale-[0.97] focus-visible:outline-2'

  return (
    <div
      className="flex-1 overflow-y-auto px-4 pt-5"
      style={{ paddingBottom: 'calc(24px + env(safe-area-inset-bottom))' }}
    >
      {/* Estado del modelo */}
      <div className="rounded-xl p-5" style={{ background: 'var(--surface)' }}>
        <div className="flex items-center justify-between mb-3">
          <span
            className="font-display text-[12px] uppercase tracking-[0.18em]"
            style={{ color: 'var(--paper-dim)' }}
          >
            Estado del modelo
          </span>
          <span
            className="font-display text-[12px] font-semibold px-2 py-1 rounded"
            style={
              stats.isReady
                ? { background: 'var(--peach)', color: 'var(--peach-ink)' }
                : { background: 'var(--surface-2)', color: 'var(--paper-dim)' }
            }
          >
            {stats.isReady ? 'LISTO' : 'ENTRENANDO'}
          </span>
        </div>
        <div className="flex items-end gap-2 mb-3">
          <span
            className="font-display font-bold leading-none tabular-nums"
            style={{ fontSize: 56, color: stats.isReady ? 'var(--peach)' : 'var(--paper)' }}
          >
            {Math.round(stats.readiness * 100)}
          </span>
          <span
            className="font-display text-[20px] leading-none pb-1"
            style={{ color: 'var(--paper-dim)' }}
          >
            %
          </span>
        </div>
        <div className="h-[4px] w-full rounded-full progress-track mb-3">
          <div
            className="h-full rounded-full progress-fill"
            style={{ width: `${Math.max(2, stats.readiness * 100)}%` }}
          />
        </div>
        <p className="text-[13px] leading-relaxed" style={{ color: 'var(--paper-dim)' }}>
          {stats.isReady
            ? 'Tu modelo ya predice. Sigue escribiendo: cada palabra lo afina un poco más.'
            : `Objetivo: ${READY_TOKENS} palabras escritas y ${READY_VOCAB} palabras distintas. Llevas ${stats.totalTokens} y ${stats.vocabSize}.`}
        </p>
      </div>

      {/* Cifras */}
      <SectionTitle>Tu forma de escribir</SectionTitle>
      <div className="grid grid-cols-2 gap-2">
        <StatCard label="Palabras entrenadas" value={String(stats.totalTokens)} />
        <StatCard label="Vocabulario" value={String(stats.vocabSize)} sub="palabras distintas" />
        <StatCard
          label="Longitud media"
          value={stats.avgWordLen.toFixed(1)}
          sub="letras por palabra"
        />
        <StatCard label="Hoy" value={String(stats.wordsToday)} sub="palabras escritas" />
        <StatCard
          label="Racha"
          value={String(stats.streak)}
          sub={stats.streak === 1 ? 'día seguido' : 'días seguidos'}
        />
        <StatCard
          label="Predicciones aceptadas"
          value={String(stats.accepted)}
          sub={stats.shown > 0 ? `${acceptRate}% de las mostradas` : 'aún sin predicciones'}
        />
      </div>

      {/* Actividad semanal */}
      <SectionTitle>Actividad · últimos 7 días</SectionTitle>
      <div className="rounded-xl p-4" style={{ background: 'var(--surface)' }}>
        <div className="flex items-end justify-between gap-2 h-24">
          {stats.week.map((d) => (
            <div key={d.label + String(d.isToday)} className="flex-1 flex flex-col items-center gap-1">
              <span
                className="font-display text-[10px] tabular-nums"
                style={{ color: 'var(--paper-dim)' }}
              >
                {d.value > 0 ? d.value : ''}
              </span>
              <div
                className="w-full max-w-[28px] rounded-sm"
                style={{
                  height: `${Math.max(d.value > 0 ? 8 : 2, (d.value / maxWeek) * 64)}px`,
                  background: d.isToday
                    ? 'var(--peach)'
                    : d.value > 0
                      ? 'var(--blue)'
                      : 'var(--line)',
                  transition: 'height 300ms ease-out',
                }}
              />
              <span
                className="font-display text-[11px]"
                style={{ color: d.isToday ? 'var(--peach)' : 'var(--paper-dim)' }}
              >
                {d.label}
              </span>
            </div>
          ))}
        </div>
      </div>

      {/* Palabras más usadas */}
      <SectionTitle>Tus palabras más usadas</SectionTitle>
      <div className="rounded-xl p-4" style={{ background: 'var(--surface)' }}>
        {stats.topWords.length === 0 ? (
          <p className="text-[13px]" style={{ color: 'var(--paper-dim)' }}>
            Todavía no hay datos. Vuelve a la pestaña Escribir y empieza a entrenar tu modelo.
          </p>
        ) : (
          <ul className="flex flex-col gap-2">
            {stats.topWords.map(([word, count], i) => (
              <li key={word} className="flex items-center gap-3">
                <span
                  className="font-display text-[12px] w-5 text-right tabular-nums"
                  style={{ color: 'var(--paper-dim)' }}
                >
                  {i + 1}
                </span>
                <span className="font-display text-[14px] w-24 truncate" style={{ color: 'var(--paper)' }}>
                  {word}
                </span>
                <div className="flex-1 h-[6px] rounded-full" style={{ background: 'var(--line)' }}>
                  <div
                    className="h-full rounded-full"
                    style={{
                      width: `${(count / maxTop) * 100}%`,
                      background: i === 0 ? 'var(--peach)' : 'var(--blue)',
                      transition: 'width 300ms ease-out',
                    }}
                  />
                </div>
                <span
                  className="font-display text-[12px] w-8 text-right tabular-nums"
                  style={{ color: 'var(--paper-dim)' }}
                >
                  {count}
                </span>
              </li>
            ))}
          </ul>
        )}
      </div>

      {/* Pares frecuentes */}
      <SectionTitle>Tus giros favoritos</SectionTitle>
      <div className="rounded-xl p-4" style={{ background: 'var(--surface)' }}>
        {stats.topBigrams.length === 0 ? (
          <p className="text-[13px]" style={{ color: 'var(--paper-dim)' }}>
            Cuando escribas más, aquí verás los pares de palabras que más repites.
          </p>
        ) : (
          <ul className="flex flex-wrap gap-2">
            {stats.topBigrams.map(([pair, count]) => (
              <li
                key={pair}
                className="font-display text-[13px] px-3 py-2 rounded-lg"
                style={{ background: 'var(--surface-2)', color: 'var(--paper)' }}
              >
                {pair} <span style={{ color: 'var(--peach)' }}>×{count}</span>
              </li>
            ))}
          </ul>
        )}
      </div>

      {/* Datos */}
      <SectionTitle>Tus datos</SectionTitle>
      <div className="rounded-xl p-4 flex flex-col gap-3" style={{ background: 'var(--surface)' }}>
        <p className="text-[13px] leading-relaxed" style={{ color: 'var(--paper-dim)' }}>
          Todo el aprendizaje ocurre en tu dispositivo: el modelo y tus textos se guardan solo en
          este navegador. Nada se envía a ningún servidor.
        </p>
        <div className="flex flex-wrap gap-2">
          <button
            onClick={doExport}
            className={btnBase}
            style={{ background: 'var(--surface-2)', color: 'var(--paper)', outlineColor: 'var(--peach)' }}
          >
            Exportar modelo
          </button>
          <button
            onClick={() => fileRef.current?.click()}
            className={btnBase}
            style={{ background: 'var(--surface-2)', color: 'var(--paper)', outlineColor: 'var(--peach)' }}
          >
            Importar modelo
          </button>
          <button
            onClick={doWipe}
            className={btnBase}
            style={
              confirmWipe
                ? { background: 'var(--peach)', color: 'var(--peach-ink)', outlineColor: 'var(--peach)' }
                : { background: 'var(--surface-2)', color: 'var(--peach-deep)', outlineColor: 'var(--peach)' }
            }
          >
            {confirmWipe ? '¿Borrar todo? Confirma' : 'Borrar todo'}
          </button>
        </div>
        {importMsg && (
          <p className="font-display text-[13px]" style={{ color: 'var(--peach)' }}>
            {importMsg}
          </p>
        )}
        <input
          ref={fileRef}
          type="file"
          accept="application/json,.json"
          className="hidden"
          onChange={(e) => {
            const f = e.target.files?.[0]
            if (f) doImport(f)
            e.target.value = ''
          }}
        />
      </div>
    </div>
  )
}
