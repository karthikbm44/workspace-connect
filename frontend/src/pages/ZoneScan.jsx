import { useEffect, useRef, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { QRCanvas, rearCamera } from 'qr/dom.js'
import { api } from '../api'
import { btn, Card, ErrorText, fmtTime } from '../ui'

/** The QR holds a link ending in ?t=<token>; accept that or a bare token. */
export function tokenFromQr(text) {
  if (typeof text !== 'string' || text.length > 300) return null
  try {
    const t = new URL(text).searchParams.get('t')
    if (t) return t
  } catch {
    // not a URL
  }
  return /^\d+\.[A-Za-z0-9_-]+$/.test(text) ? text : null
}

function cameraMessage(e) {
  if (!window.isSecureContext || !navigator.mediaDevices) {
    return 'The camera needs a secure (HTTPS) connection. Open the app over HTTPS, or use the phone’s camera app to scan the code.'
  }
  if (e?.name === 'NotAllowedError') return 'Camera access was blocked. Allow the camera for this site and try again.'
  if (e?.name === 'NotFoundError') return 'No camera was found on this device.'
  return 'The camera could not be started.'
}

/** Opens the camera, reads the rotating QR from the zone display and sends the token to the server. */
export default function ZoneScan() {
  const [searchParams] = useSearchParams()
  const isCheckout = searchParams.get('mode') === 'checkout'
  const video = useRef(null)
  const [phase, setPhase] = useState('starting') // starting | scanning | confirm | sending | done | error
  const [message, setMessage] = useState('')
  const [result, setResult] = useState(null)
  const [pendingToken, setPendingToken] = useState(null)
  const [attempt, setAttempt] = useState(0)

  async function submit(token) {
    setPhase('sending')
    try {
      const endpoint = isCheckout ? '/api/zone/check-out' : '/api/zone/check-in'
      setResult(await api.post(endpoint, { token }))
      setPhase('done')
    } catch (e) {
      setMessage(e.message)
      setPhase('error')
    }
  }

  useEffect(() => {
    let cancelled = false
    let camera = null
    let raf = 0
    setPhase('starting')
    setMessage('')
    setResult(null)
    setPendingToken(null)

    async function start() {
      try {
        if (!window.isSecureContext || !navigator.mediaDevices) throw new Error('insecure')
        const c = await rearCamera(video.current)
        if (cancelled) {
          c.stop()
          return
        }
        camera = c
        setPhase('scanning')
        const canvas = new QRCanvas()
        let busy = false
        const tick = async () => {
          if (cancelled) return
          if (!busy) {
            busy = true
            try {
              const text = await camera.readFrame(canvas)
              const token = typeof text === 'string' ? tokenFromQr(text) : null
              if (token && !cancelled) {
                camera.stop()
                if (isCheckout) {
                  // Ask once more before checking out; the token is only sent after the person confirms.
                  setPendingToken(token)
                  setPhase('confirm')
                } else {
                  await submit(token)
                }
                return
              }
            } catch {
              // a frame that cannot be read is skipped
            }
            busy = false
          }
          raf = requestAnimationFrame(tick)
        }
        raf = requestAnimationFrame(tick)
      } catch (e) {
        if (!cancelled) {
          setMessage(cameraMessage(e))
          setPhase('error')
        }
      }
    }

    start()
    return () => {
      cancelled = true
      cancelAnimationFrame(raf)
      camera?.stop()
    }
  }, [attempt])

  return (
    <div className="mx-auto max-w-md space-y-4 pt-2">
      <Card title={isCheckout ? 'Scan QR to check out' : 'Scan QR to check in'}>
        <div className={phase === 'starting' || phase === 'scanning' ? 'space-y-2' : 'hidden'}>
          <video ref={video} muted playsInline className="aspect-square w-full rounded bg-slate-900 object-cover" />
          <p className="text-sm text-slate-600">
            {phase === 'starting' ? 'Starting the camera…' : 'Point the camera at the code on the screen in the work area.'}
          </p>
        </div>
        {phase === 'confirm' && (
          <div className="space-y-3">
            <p className="text-base font-semibold text-slate-800">Do you want to check out now?</p>
            <p className="text-sm text-slate-600">The code was read. Confirm to end your day in the office.</p>
            <div className="flex gap-2">
              <button className={btn} onClick={() => submit(pendingToken)}>Yes, check out</button>
              <Link to="/" className="rounded border border-slate-300 px-3 py-1.5 text-sm hover:bg-slate-100">Cancel</Link>
            </div>
          </div>
        )}
        {phase === 'sending' && <p className="text-sm text-slate-600">{isCheckout ? 'Checking out…' : 'Checking in…'}</p>}
        {phase === 'done' && result && (
          <div className="space-y-2" role="status">
            {result.status === 'COMPLETED' ? (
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
                  Confirmed in the work zone at {fmtTime(result.zoneVerifiedAt || result.checkInAt)}.
                </p>
              </>
            )}
            <Link to="/" className={btn + ' inline-block'}>Back to Home</Link>
          </div>
        )}
        {phase === 'error' && (
          <div className="space-y-3">
            <ErrorText>{message}</ErrorText>
            <div className="flex gap-2">
              <button className={btn} onClick={() => setAttempt((n) => n + 1)}>Try again</button>
              <Link to="/" className="rounded border border-slate-300 px-3 py-1.5 text-sm hover:bg-slate-100">Home</Link>
            </div>
          </div>
        )}
      </Card>
      <p className="text-xs text-slate-500">
        The camera is used only to read the code. Nothing is recorded or uploaded except the check-in.
      </p>
    </div>
  )
}
