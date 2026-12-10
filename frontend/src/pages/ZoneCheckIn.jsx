import { useEffect, useRef, useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { api } from '../api'
import { Card, ErrorText, fmtTime } from '../ui'

/** Landing page for the QR code. Sends the scanned token to the server, which checks it is still valid. */
export default function ZoneCheckIn() {
  const [params] = useSearchParams()
  const navigate = useNavigate()
  const token = params.get('t')
  const [result, setResult] = useState(null)
  const [error, setError] = useState('')
  const sent = useRef(false)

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
        const endpoint = session?.status === 'CHECKED_IN' ? '/api/zone/check-out' : '/api/zone/check-in'
        return api.post(endpoint, { token })
      })
      .then(setResult)
      .catch((e) => setError(e.message))
    navigate('/zone/check-in', { replace: true })
  }, [token, navigate])

  const isCheckout = result?.status === 'COMPLETED'

  return (
    <div className="mx-auto max-w-md pt-6">
      <Card title={isCheckout ? 'Work zone check-out' : 'Work zone check-in'}>
        {!result && !error && <p className="text-sm text-slate-600">Verifying code…</p>}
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
