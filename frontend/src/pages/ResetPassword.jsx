import { useState } from 'react'
import { Link, Navigate, useSearchParams } from 'react-router-dom'
import { api } from '../api'
import { useAuth } from '../auth'
import { PASSWORD_RULES } from './Register'

export default function ResetPassword() {
  const { user } = useAuth()
  const [params] = useSearchParams()
  const token = params.get('token') || ''
  const [password, setPassword] = useState('')
  const [showPassword, setShowPassword] = useState(false)
  const [error, setError] = useState('')
  const [done, setDone] = useState('')
  const [busy, setBusy] = useState(false)

  if (user) return <Navigate to="/" replace />

  const valid = PASSWORD_RULES.every((r) => r.test(password))

  async function submit(e) {
    e.preventDefault()
    if (!valid) return
    setError('')
    setBusy(true)
    try {
      const res = await api.post('/api/auth/reset-password', { token, password })
      setDone(res.message)
    } catch (err) {
      setError(err.fieldErrors ? Object.values(err.fieldErrors).join(' ') : err.message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="min-h-screen flex items-center justify-center px-4">
      <div className="w-full max-w-sm bg-white rounded-lg shadow p-6 space-y-4">
        <div>
          <h1 className="text-2xl font-bold text-indigo-700">Set a new password</h1>
          <p className="text-sm text-slate-600">Choose a new password for your account.</p>
        </div>
        {done ? (
          <div className="space-y-2">
            <p role="status" className="text-sm text-emerald-700">{done}</p>
            <Link to="/login" className="inline-block rounded bg-indigo-600 text-white px-4 py-2 text-sm font-medium hover:bg-indigo-700">
              Go to sign in
            </Link>
          </div>
        ) : !token ? (
          <p role="alert" className="text-sm text-rose-700">
            This reset link is incomplete. Please open the link from your email, or{' '}
            <Link to="/forgot-password" className="underline">request a new one</Link>.
          </p>
        ) : (
          <form onSubmit={submit} className="space-y-4">
            <div className="text-sm font-medium">
              <label htmlFor="new-password">New password</label>
              <div className="relative">
                <input
                  id="new-password"
                  type={showPassword ? 'text' : 'password'}
                  required
                  maxLength={200}
                  autoComplete="new-password"
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  className="mt-1 w-full rounded border border-slate-300 px-3 py-2 pr-16"
                />
                <button
                  type="button"
                  onClick={() => setShowPassword((s) => !s)}
                  aria-pressed={showPassword}
                  className="absolute inset-y-0 right-0 px-3 text-xs font-medium text-indigo-700 hover:underline"
                >
                  {showPassword ? 'Hide' : 'Show'}
                </button>
              </div>
              <ul className="mt-2 space-y-0.5 text-xs font-normal" aria-label="Password requirements">
                {PASSWORD_RULES.map((r) => {
                  const ok = r.test(password)
                  return (
                    <li key={r.id} className={ok ? 'text-emerald-700' : 'text-slate-500'}>
                      <span aria-hidden="true">{ok ? '✓' : '○'}</span> {r.label}
                      <span className="sr-only">{ok ? ' (done)' : ' (required)'}</span>
                    </li>
                  )
                })}
              </ul>
            </div>
            {error && (
              <p role="alert" className="text-sm text-rose-700">
                {error}{' '}
                <Link to="/forgot-password" className="underline">Request a new link</Link>
              </p>
            )}
            <button
              type="submit"
              disabled={busy || !valid}
              className="w-full rounded bg-indigo-600 text-white py-2 font-medium hover:bg-indigo-700 disabled:opacity-60"
            >
              {busy ? 'Saving…' : 'Save new password'}
            </button>
          </form>
        )}
      </div>
    </div>
  )
}
