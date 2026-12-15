import { useEffect, useRef, useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { api } from '../api'
import { btn, Card, ErrorText, fmtTime } from '../ui'

/** Landing page for the QR code. Sends the scanned token to the server, which checks it is still valid. */
export default function ZoneCheckIn() {
  const [params] = useSearchParams()
  const navigate = useNavigate()
  const token = params.get('t')
  const scannedToken = useRef(token) // the address is cleaned right away, so keep the code for the confirm step
  const [result, setResult] = useState(null)
  const [error, setError] = useState('')
  const [confirming, setConfirming] = useState(false)
  const [busy, setBusy] = useState(false)
  const sent = useRef(false)

  function checkOut() {
    setBusy(true)
    api
      .post('/api/zone/check-out', { token: scannedToken.current })
      .then((r) => {
        setConfirming(false)
        setResult(r)
      })
      .catch((e) => {
        setConfirming(false)
        setError(e.message)
      })
      .finally(() => setBusy(false))
  }

  useEffect(() => {
    if (sent.current) return
    sent.current = true
    if (!token) {
      setError('This page is opened by scanning the code on the screen in the work area.')
      return
    }
    api
      .get('/api/attendance/me/today')
      .then((session) => {
        if (session?.status === 'CHECKED_IN') {
          // Ask before checking out; nothing is sent until the person confirms.
          setConfirming(true)
          return null
        }
        return api.post('/api/zone/check-in', { token })
      })
      .then((r) => r && setResult(r))
      .catch((e) => setError(e.message))
    navigate('/zone/check-in', { replace: true })
  }, [token, navigate])

  const isCheckout = result?.status === 'COMPLETED'

  return (
    <div className="mx-auto max-w-md pt-6">
      <Card title={isCheckout ? 'Work zone check-out' : 'Work zone check-in'}>
        {!result && !error && !confirming && <p className="text-sm text-slate-600">Verifying code…</p>}
        {confirming && (
          <div className="space-y-3">
            <p className="text-base font-semibold text-slate-800">Do you want to check out now?</p>
            <p className="text-sm text-slate-600">The code was read. Confirm to end your day in the office.</p>
            <div className="flex gap-2">
              <button className={btn} disabled={busy} onClick={checkOut}>Yes, check out</button>
              <Link to="/" className="rounded border border-slate-300 px-3 py-1.5 text-sm hover:bg-slate-100">Cancel</Link>
            </div>
          </div>
        )}
        {result && (
          <div className="space-y-2">
            {isCheckout ? (
              <>
                <p className="text-lg font-semibold text-emerald-700">You’re checked out</p>
                <p className="text-sm text-slate-600">
                  Checked out at {fmtTime(result.checkOutAt)}. Have a good evening.
                </p>
              </>
            ) : (
              <>
                <p className="text-lg font-semibold text-emerald-700">You’re checked in</p>
                <p className="text-sm text-slate-600">
                  Checked in at {fmtTime(result.checkInAt)} and confirmed in the work zone.
                </p>
              </>
            )}
            <Link to="/" className="inline-block text-sm text-indigo-700 underline">Go to Home</Link>
          </div>
        )}
        <ErrorText>{error}</ErrorText>
        {error && <Link to="/" className="mt-3 inline-block text-sm text-indigo-700 underline">Go to Home</Link>}
      </Card>
    </div>
  )
}
