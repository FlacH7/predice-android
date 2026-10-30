import { useState } from 'react'
import Composer from '@/sections/Composer'
import StatsPanel from '@/sections/StatsPanel'
import { usePredictor } from '@/hooks/usePredictor'

type Tab = 'escribir' | 'stats'

export default function Home() {
  const p = usePredictor()
  const [tab, setTab] = useState<Tab>('escribir')

  const reloadData = () => window.location.reload()

  return (
    <div className="h-full flex flex-col" style={{ minHeight: '100dvh' }}>
      {/* Header */}
      <header
        className="shrink-0 border-b"
        style={{
          borderColor: 'var(--line)',
          paddingTop: 'env(safe-area-inset-top)',
        }}
      >
        <div className="max-w-3xl mx-auto w-full">
          <div className="flex items-center justify-between px-4 h-14">
            <h1 className="font-display text-[18px] font-bold tracking-tight">
              predice<span style={{ color: 'var(--peach)' }}>_</span>
            </h1>
            <div className="flex items-center gap-2">
              {p.notifPermission === 'default' && !p.stats.isReady && (
                <button
                  onClick={p.requestNotifPermission}
                  className="min-h-[44px] px-3 rounded-lg font-display text-[12px] font-medium active:scale-[0.97] focus-visible:outline-2"
                  style={{
                    background: 'var(--surface-2)',
                    color: 'var(--paper-dim)',
                    outlineColor: 'var(--peach)',
                  }}
                >
                  Avísame al estar listo
                </button>
              )}
              <span
                className="font-display text-[12px] font-semibold px-2.5 py-1.5 rounded-md tabular-nums"
                style={
                  p.stats.isReady
                    ? { background: 'var(--peach)', color: 'var(--peach-ink)' }
                    : { background: 'var(--surface-2)', color: 'var(--paper-dim)' }
                }
              >
                {p.stats.isReady ? '● listo' : `${Math.round(p.stats.readiness * 100)}%`}
              </span>
            </div>
          </div>

          {/* Tabs */}
          <nav className="flex px-4 gap-1 pb-2" aria-label="Secciones">
            {(
              [
                ['escribir', 'Escribir'],
                ['stats', 'Estadísticas'],
              ] as [Tab, string][]
            ).map(([key, label]) => (
              <button
                key={key}
                onClick={() => setTab(key)}
                aria-current={tab === key ? 'page' : undefined}
                className="min-h-[44px] px-4 rounded-lg font-display text-[14px] font-medium transition-colors duration-150 active:scale-[0.97] focus-visible:outline-2"
                style={
                  tab === key
                    ? { background: 'var(--paper)', color: 'var(--ink)', outlineColor: 'var(--peach)' }
                    : { color: 'var(--paper-dim)', outlineColor: 'var(--peach)' }
                }
              >
                {label}
              </button>
            ))}
          </nav>
        </div>
      </header>

      {/* Banner "modelo listo" */}
      {p.readyBanner && (
        <div
          className="banner-in shrink-0 px-4 py-3 flex items-center justify-between gap-3"
          style={{ background: 'var(--peach)', color: 'var(--peach-ink)' }}
          role="status"
        >
          <p className="font-display text-[14px] font-semibold leading-snug">
            ¡Tu modelo está listo! Ya aprendió suficiente de tu forma de escribir — mira las
            predicciones sobre el teclado.
          </p>
          <button
            onClick={p.dismissReadyBanner}
            aria-label="Cerrar aviso"
            className="min-h-[44px] min-w-[44px] rounded-lg font-display text-[18px] font-bold active:scale-[0.97]"
          >
            ×
          </button>
        </div>
      )}

      {/* Contenido */}
      <main className="flex-1 min-h-0 max-w-3xl mx-auto w-full flex flex-col">
        {tab === 'escribir' ? (
          <Composer
            text={p.text}
            onChange={p.handleTextChange}
            onClear={p.clearText}
            ready={p.stats.isReady}
            readiness={p.stats.readiness}
            missingTokens={p.stats.missingTokens}
            suggestions={p.suggestions}
            onAccept={p.acceptSuggestion}
          />
        ) : (
          <StatsPanel stats={p.stats} onDataChanged={reloadData} />
        )}
      </main>
    </div>
  )
}
