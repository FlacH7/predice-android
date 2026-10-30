import { useEffect, useRef, useState } from 'react'
import PredictionBar from './PredictionBar'
import type { Suggestion } from '@/lib/model'

interface Props {
  text: string
  onChange: (t: string) => void
  onClear: () => void
  ready: boolean
  readiness: number
  missingTokens: number
  suggestions: Suggestion[]
  onAccept: (word: string) => void
}

export default function Composer({
  text,
  onChange,
  onClear,
  ready,
  readiness,
  missingTokens,
  suggestions,
  onAccept,
}: Props) {
  const areaRef = useRef<HTMLTextAreaElement>(null)
  const [copied, setCopied] = useState(false)
  const [confirmClear, setConfirmClear] = useState(false)
  const confirmTimer = useRef<number | undefined>(undefined)

  // Tras aceptar una sugerencia, devolver el foco al editor con el cursor al final
  const handleAccept = (word: string) => {
    onAccept(word)
    requestAnimationFrame(() => {
      const el = areaRef.current
      if (el) {
        el.focus()
        el.selectionStart = el.selectionEnd = el.value.length
      }
    })
  }

  useEffect(() => () => window.clearTimeout(confirmTimer.current), [])

  const wordCount = text.trim() ? text.trim().split(/\s+/).length : 0

  const copyAll = async () => {
    if (!text) return
    try {
      await navigator.clipboard.writeText(text)
    } catch {
      const el = areaRef.current
      if (el) {
        el.select()
        document.execCommand('copy')
        el.selectionStart = el.selectionEnd = el.value.length
      }
    }
    setCopied(true)
    window.setTimeout(() => setCopied(false), 1500)
  }

  const handleClear = () => {
    if (!confirmClear) {
      setConfirmClear(true)
      confirmTimer.current = window.setTimeout(() => setConfirmClear(false), 3000)
      return
    }
    window.clearTimeout(confirmTimer.current)
    setConfirmClear(false)
    onClear()
    areaRef.current?.focus()
  }

  return (
    <div className="flex flex-col h-full">
      <textarea
        ref={areaRef}
        value={text}
        onChange={(e) => onChange(e.target.value)}
        placeholder="Empieza a escribir como lo haces siempre… yo voy aprendiendo tu vocabulario y tus giros."
        className="writer-area flex-1 w-full resize-none bg-transparent px-5 py-5 text-[17px]"
        style={{ color: 'var(--paper)' }}
        autoCapitalize="sentences"
        autoCorrect="on"
        spellCheck
        aria-label="Área de escritura"
      />

      <PredictionBar
        ready={ready}
        readiness={readiness}
        missingTokens={missingTokens}
        suggestions={suggestions}
        onAccept={handleAccept}
      />

      <div
        className="flex items-center justify-between gap-2 px-4 border-t"
        style={{
          borderColor: 'var(--line)',
          paddingTop: 8,
          paddingBottom: 'calc(8px + env(safe-area-inset-bottom))',
        }}
      >
        <span
          className="font-display text-[12px] tabular-nums"
          style={{ color: 'var(--paper-dim)' }}
        >
          {wordCount} {wordCount === 1 ? 'palabra' : 'palabras'}
        </span>
        <div className="flex items-center gap-2">
          <button
            onClick={copyAll}
            disabled={!text}
            className="min-h-[44px] px-4 rounded-lg font-display text-[13px] font-medium transition-colors duration-150 disabled:opacity-40 active:scale-[0.97] focus-visible:outline-2"
            style={{
              background: 'var(--surface-2)',
              color: copied ? 'var(--peach)' : 'var(--paper)',
              outlineColor: 'var(--peach)',
            }}
          >
            {copied ? '¡Copiado!' : 'Copiar'}
          </button>
          <button
            onClick={handleClear}
            disabled={!text}
            className="min-h-[44px] px-4 rounded-lg font-display text-[13px] font-medium transition-colors duration-150 disabled:opacity-40 active:scale-[0.97] focus-visible:outline-2"
            style={{
              background: confirmClear ? 'var(--peach)' : 'var(--surface-2)',
              color: confirmClear ? 'var(--peach-ink)' : 'var(--paper)',
              outlineColor: 'var(--peach)',
            }}
          >
            {confirmClear ? '¿Seguro? Pulsa otra vez' : 'Limpiar'}
          </button>
        </div>
      </div>
    </div>
  )
}
