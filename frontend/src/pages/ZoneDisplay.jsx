import { useEffect, useRef, useState } from 'react'
import { encodeQR } from 'qr'
import { api } from '../api'
import { ErrorText } from '../ui'

/**
 * Full-screen page for the monitor in the work zone. It keeps showing a QR code that holds a short-lived signed
 * token. Employees scan it with their phone; a photo of it stops working after the token expires.
 */
export default function ZoneDisplay() {
  const [info, setInfo] = useState(null)
  const [error, setError] = useState('')
  const [now, setNow] = useState(Date.now())
  const timer = useRef(null)

  useEffect(() => {
    let cancelled = false
    async function refresh() {
      try {
        const t = await api.get('/api/zone/token')
        if (cancelled) return
        setInfo(t)
        setError('')
        timer.current = setTimeout(refresh, t.refreshSeconds * 1000)
      } catch (e) {
        if (cancelled) return
        setError(e.message)
        timer.current = setTimeout(refresh, 5000)
      }
    }
    refresh()
    return () => {
      cancelled = true
      clearTimeout(timer.current)
    }
  }, [])

  useEffect(() => {
    const id = setInterval(() => setNow(Date.now()), 1000)
    return () => clearInterval(id)
  }, [])

  const url = info ? `${window.location.origin}/zone/check-in?t=${encodeURIComponent(info.token)}` : null
  const svg = url ? encodeQR(url, 'svg', { ecc: 'medium', border: 2 }) : null
  const secondsLeft = info ? Math.max(0, Math.round((new Date(info.expiresAt).getTime() - now) / 1000)) : 0

  return (
    <div className="flex min-h-screen flex-col items-center justify-center gap-6 bg-white px-4 text-center">
      <h1 className="text-4xl font-bold text-indigo-700">{info?.zoneName ?? 'Work zone'}</h1>
      <p className="text-xl text-slate-700">Open WorkSpace Connect on your phone and tap “Scan QR to check in”</p>
      {svg ? (
        <div
          role="img"
          aria-label="Check-in QR code"
          className="h-[min(70vh,70vw)] w-[min(70vh,70vw)] [&>svg]:h-full [&>svg]:w-full"
          dangerouslySetInnerHTML={{ __html: svg }}
        />
      ) : (
        <p className="text-slate-600">Loading…</p>
      )}
      {info && <p className="text-sm text-slate-500">This code changes automatically · refreshes in {secondsLeft}s</p>}
      <ErrorText>{error}</ErrorText>
    </div>
  )
}
