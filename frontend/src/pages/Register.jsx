import { useState } from 'react'
import { Link, Navigate } from 'react-router-dom'
import { api } from '../api'
import { useAuth } from '../auth'

// Keep these in step with RegisterRequest in AuthController (the server checks them again).
export const NAME_RE = /^\p{L}[\p{L} '-]{0,44}$/u
export const EMAIL_RE = /^[a-z0-9][a-z0-9.]{4,28}[a-z0-9]@gmail\.com$/i
export const PHONE_RE = /^[0-9]{10}$/

export const PASSWORD_RULES = [
  { id: 'len', label: 'At least 12 characters', test: (p) => p.length >= 12 },
  { id: 'upper', label: 'An upper-case letter', test: (p) => /[A-Z]/.test(p) },
  { id: 'lower', label: 'A lower-case letter', test: (p) => /[a-z]/.test(p) },
  { id: 'digit', label: 'A number', test: (p) => /[0-9]/.test(p) },
  { id: 'special', label: 'A special character (e.g. ! @ # $)', test: (p) => /[^A-Za-z0-9]/.test(p) },
]

export default function Register() {
  const { user } = useAuth()
  const [form, setForm] = useState({ firstName: '', lastName: '', email: '', phone: '', password: '' })
  const [showPassword, setShowPassword] = useState(false)
  const [error, setError] = useState('')
  const [done, setDone] = useState('')
  const [busy, setBusy] = useState(false)

  if (user) return <Navigate to="/" replace />

  const set = (k) => (e) => setForm({ ...form, [k]: e.target.value })
  // Mobile number: digits only, at most 10, so a wrong character never gets in.
  const setPhone = (e) => setForm({ ...form, phone: e.target.value.replace(/\D/g, '').slice(0, 10) })

  const problems = {
    firstName: form.firstName && !NAME_RE.test(form.firstName.trim()) ? 'Letters only' : '',
    lastName: form.lastName && !NAME_RE.test(form.lastName.trim()) ? 'Letters only' : '',
    email: form.email && !EMAIL_RE.test(form.email.trim()) ? 'Enter a valid Gmail address (name@gmail.com)' : '',
    phone: form.phone && !PHONE_RE.test(form.phone) ? 'Enter exactly 10 digits' : '',
  }
  const passwordOk = PASSWORD_RULES.every((r) => r.test(form.password))
  const valid =
    NAME_RE.test(form.firstName.trim()) &&
    NAME_RE.test(form.lastName.trim()) &&
    EMAIL_RE.test(form.email.trim()) &&
    PHONE_RE.test(form.phone) &&
    passwordOk

  async function submit(e) {
    e.preventDefault()
    if (!valid) return
    setError('')
    setBusy(true)
    try {
      const res = await api.post('/api/auth/register', {
        ...form,
        firstName: form.firstName.trim(),
        lastName: form.lastName.trim(),
        email: form.email.trim(),
      })
      setDone(res.message)
    } catch (err) {
      setError(err.fieldErrors ? Object.values(err.fieldErrors).join(' ') : err.message)
    } finally {
      setBusy(false)
    }
  }

  const field = 'mt-1 w-full rounded border border-slate-300 px-3 py-2'
  // Shown outside the <label> so the field's accessible name stays "Email", "Mobile number", ...
  const hint = (msg) => (msg ? <p className="text-xs text-rose-700">{msg}</p> : null)

  return (
    <div className="min-h-screen flex items-center justify-center px-4 py-6">
      <div className="w-full max-w-sm bg-white rounded-lg shadow p-6 space-y-4">
        <div>
          <h1 className="text-2xl font-bold text-indigo-700">Request an account</h1>
          <p className="text-sm text-slate-600">An administrator will approve your request.</p>
        </div>
        {done ? (
          <p role="status" className="text-sm text-emerald-700">{done}</p>
        ) : (
          <form onSubmit={submit} className="space-y-4" noValidate>
            <div>
              <label className="block text-sm font-medium">
                First name
                <input required maxLength={45} autoComplete="given-name" value={form.firstName} onChange={set('firstName')} className={field} />
              </label>
              {hint(problems.firstName)}
            </div>
            <div>
              <label className="block text-sm font-medium">
                Last name
                <input required maxLength={45} autoComplete="family-name" value={form.lastName} onChange={set('lastName')} className={field} />
              </label>
              {hint(problems.lastName)}
            </div>
            <div>
              <label className="block text-sm font-medium">
                Email
                <input type="email" required maxLength={40} autoComplete="username" placeholder="name@gmail.com" value={form.email} onChange={set('email')} className={field} />
              </label>
              {hint(problems.email)}
            </div>
            <div>
              <label className="block text-sm font-medium">
                Mobile number
                <input type="tel" inputMode="numeric" required maxLength={10} autoComplete="tel-national" placeholder="10 digits" value={form.phone} onChange={setPhone} className={field} />
              </label>
              {hint(problems.phone)}
            </div>
            <div className="text-sm font-medium">
              <label htmlFor="reg-password">Password</label>
              <div className="relative">
                <input
                  id="reg-password"
                  type={showPassword ? 'text' : 'password'}
                  required
                  maxLength={200}
                  autoComplete="new-password"
                  value={form.password}
                  onChange={set('password')}
                  className={field + ' pr-16'}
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
                  const ok = r.test(form.password)
                  return (
                    <li key={r.id} className={ok ? 'text-emerald-700' : 'text-slate-500'}>
                      <span aria-hidden="true">{ok ? '✓' : '○'}</span> {r.label}
                      <span className="sr-only">{ok ? ' (done)' : ' (required)'}</span>
                    </li>
                  )
                })}
              </ul>
            </div>
            {error && <p role="alert" className="text-sm text-rose-700">{error}</p>}
            <button
              type="submit"
              disabled={busy || !valid}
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
