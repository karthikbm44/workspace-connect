import { useState } from 'react'
import { Link, Navigate } from 'react-router-dom'
import { api } from '../api'
import { useAuth } from '../auth'

export default function Register() {
  const { user } = useAuth()
  const [form, setForm] = useState({ fullName: '', email: '', password: '' })
  const [error, setError] = useState('')
  const [done, setDone] = useState('')
  const [busy, setBusy] = useState(false)

  if (user) return <Navigate to="/" replace />

  const set = (k) => (e) => setForm({ ...form, [k]: e.target.value })

  async function submit(e) {
    e.preventDefault()
    setError('')
    setBusy(true)
    try {
      const res = await api.post('/api/auth/register', form)
      setDone(res.message)
    } catch (err) {
      setError(err.fieldErrors ? Object.values(err.fieldErrors).join(' ') : err.message)
    } finally {
      setBusy(false)
    }
  }

  const field = 'mt-1 w-full rounded border border-slate-300 px-3 py-2'

  return (
    <div className="min-h-screen flex items-center justify-center px-4">
      <div className="w-full max-w-sm bg-white rounded-lg shadow p-6 space-y-4">
        <div>
          <h1 className="text-2xl font-bold text-indigo-700">Request an account</h1>
          <p className="text-sm text-slate-600">An administrator will approve your request.</p>
        </div>
        {done ? (
          <p role="status" className="text-sm text-emerald-700">{done}</p>
        ) : (
          <form onSubmit={submit} className="space-y-4">
            <label className="block text-sm font-medium">
              Full name
              <input required maxLength={100} value={form.fullName} onChange={set('fullName')} className={field} />
            </label>
            <label className="block text-sm font-medium">
              Company email
              <input type="email" required maxLength={150} autoComplete="username" value={form.email} onChange={set('email')} className={field} />
            </label>
            <label className="block text-sm font-medium">
              Password (at least 12 characters)
              <input type="password" required minLength={12} autoComplete="new-password" value={form.password} onChange={set('password')} className={field} />
            </label>
            {error && <p role="alert" className="text-sm text-rose-700">{error}</p>}
            <button
              type="submit"
              disabled={busy}
              className="w-full rounded bg-indigo-600 text-white py-2 font-medium hover:bg-indigo-700 disabled:opacity-60"
            >
              {busy ? 'Sending…' : 'Request account'}
            </button>
          </form>
        )}
        <p className="text-sm text-slate-600">
          Already approved? <Link to="/login" className="text-indigo-700 underline">Sign in</Link>
        </p>
      </div>
    </div>
  )
}
