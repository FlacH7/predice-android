import type { Suggestion } from '@/lib/model'

interface Props {
  ready: boolean
  readiness: number
  missingTokens: number
  suggestions: Suggestion[]
  onAccept: (word: string) => void
}

function StrengthDots({ score }: { score: number }) {
  const level = score > 0.66 ? 3 : score > 0.33 ? 2 : 1
  return (
    <span className="flex items-end gap-[3px]" aria-hidden>
      {[1, 2, 3].map((i) => (
        <span
          key={i}
          className="w-[3px] rounded-full"
          style={{
            height: 3 + i * 3,
            background: i <= level ? 'currentColor' : 'var(--line)',
          }}
        />
      ))}
    </span>
  )
}

export default function PredictionBar({
  ready,
  readiness,
  missingTokens,
  suggestions,
  onAccept,
}: Props) {
  if (!ready) {
    return (
      <div className="px-4 pt-3 pb-2 border-t" style={{ borderColor: 'var(--line)' }}>
        <div className="flex items-center justify-between gap-3 mb-2">
          <p className="font-display text-[13px] leading-tight" style={{ color: 'var(--paper-dim)' }}>
            <span style={{ color: 'var(--peach)' }}>●</span> Entrenando tu modelo
            {missingTokens > 0 ? ` · faltan ${missingTokens} palabras` : ' · ampliando vocabulario'}
          </p>
          <span
            className="font-display text-[13px] font-semibold tabular-nums"
            style={{ color: 'var(--paper)' }}
          >
            {Math.round(readiness * 100)}%
          </span>
        </div>
        <div className="h-[3px] w-full rounded-full progress-track">
          <div
            className="h-full rounded-full progress-fill"
            style={{ width: `${Math.max(2, readiness * 100)}%` }}
          />
        </div>
        <p className="mt-2 text-[12px] leading-snug" style={{ color: 'var(--paper-dim)' }}>
          Sigue escribiendo con naturalidad. Te avisaré cuando tenga suficiente entrenamiento para
          empezar a predecir.
        </p>
      </div>
    )
  }

  return (
    <div
      className="px-3 py-2 border-t"
      style={{ borderColor: 'var(--line)' }}
      role="listbox"
      aria-label="Sugerencias de predicción"
    >
      {suggestions.length === 0 ? (
        <p
          className="font-display text-[13px] px-1 py-2 text-center"
          style={{ color: 'var(--paper-dim)' }}
        >
          Escribe algo y predeciré tu siguiente palabra
        </p>
      ) : (
        <div className="flex gap-2">
          {suggestions.map((s, i) => (
            <button
              key={`${s.word}-${i}`}
              role="option"
              aria-selected={i === 0}
              onClick={() => onAccept(s.word)}
              className="chip-pop flex-1 min-h-[44px] px-3 rounded-lg font-display text-[15px] font-medium flex items-center justify-center gap-2 transition-colors duration-150 active:scale-[0.97] focus-visible:outline-2 focus-visible:outline-offset-2"
              style={
                i === 0
                  ? {
                      background: 'var(--peach)',
                      color: 'var(--peach-ink)',
                      outlineColor: 'var(--peach)',
                      animationDelay: `${i * 40}ms`,
                    }
                  : {
                      background: 'var(--surface-2)',
                      color: 'var(--paper)',
                      outlineColor: 'var(--peach)',
                      animationDelay: `${i * 40}ms`,
                    }
              }
            >
              <span className="truncate">{s.word}</span>
              <StrengthDots score={s.score} />
            </button>
          ))}
        </div>
      )}
    </div>
  )
}
