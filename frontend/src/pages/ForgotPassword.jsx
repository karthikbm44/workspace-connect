import { useState } from 'react'
import { Link, Navigate } from 'react-router-dom'
import { api } from '../api'
import { useAuth } from '../auth'

export default function ForgotPassword() {
  const { user } = useAuth()
  const [email, setEmail] = useState('')
  const [error, setError] = useState('')
  const [done, setDone] = useState('')
  const [busy, setBusy] = useState(false)

  if (user) return <Navigate to="/" replace />

  async function submit(e) {
    e.preventDefault()
    setError('')
    setBusy(true)
    try {
      const res = await api.post('/api/auth/forgot-password', { email: email.trim() })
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
          <h1 className="text-2xl font-bold text-indigo-700">Forgot password</h1>
          <p className="text-sm text-slate-600">Enter your email and we will send you a link to set a new password.</p>
        </div>
        {done ? (
          <div className="space-y-2">
            <p role="status" className="text-sm text-emerald-700">{done}</p>
            <p className="text-sm text-slate-600">Nothing arrived? Check the spelling of your email and your spam folder.</p>
          </div>
        ) : (
          <form onSubmit={submit} className="space-y-4">
            <label className="block text-sm font-medium">
              Email
              <input
                type="email"
                required
                maxLength={150}
                autoComplete="username"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                className="mt-1 w-full rounded border border-slate-300 px-3 py-2"
              />
            </label>
            {error && <p role="alert" className="text-sm text-rose-700">{error}</p>}
            <button
              type="submit"
              disabled={busy}
              className="w-full rounded bg-indigo-600 text-white py-2 font-medium hover:bg-indigo-700 disabled:opacity-60"
            >
              {busy ? 'Sending…' : 'Send reset link'}
            </button>
          </form>
        )}
        <p className="text-sm text-slate-600">
          <Link to="/login" className="text-indigo-700 underline">Back to sign in</Link>
        </p>
      </div>
    </div>
  )
}
