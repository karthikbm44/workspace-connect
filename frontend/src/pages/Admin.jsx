import { useCallback, useEffect, useState } from 'react'
import { api } from '../api'
import { useAuth } from '../auth'
import { btn, btnGhost, Card, Emoji, ErrorText, fmtDateTime, input } from '../ui'

const ROLE_ICONS = { EMPLOYEE: '🧑‍💻', MANAGER: '📋', ADMIN: '🛡️', FACILITY: '📺' }

function Employees() {
  const { user: me } = useAuth()
  const isAdmin = me.role === 'ADMIN'
  const [users, setUsers] = useState([])
  const [form, setForm] = useState({ fullName: '', email: '', password: '', role: 'EMPLOYEE' })
  const [error, setError] = useState('')

  const load = useCallback(async () => {
    try {
      setUsers(await api.get('/api/users?all=true'))
    } catch (e) {
      setError(e.message)
    }
  }, [])
  useEffect(() => {
    load()
  }, [load])

  async function run(fn) {
    setError('')
    try {
      await fn()
      await load()
    } catch (e) {
      setError(e.message)
    }
  }

  const set = (k) => (e) => setForm({ ...form, [k]: e.target.value })

  return (
    <Card title="👥 Employees">
      <ErrorText>{error}</ErrorText>
      {isAdmin ? (
        <form
          className="grid gap-2 sm:grid-cols-2 mb-4"
          onSubmit={(e) => {
            e.preventDefault()
            run(async () => {
              await api.post('/api/users', form)
              setForm({ fullName: '', email: '', password: '', role: 'EMPLOYEE' })
            })
          }}
        >
          <input aria-label="Full name" required placeholder="Full name" maxLength={100} value={form.fullName} onChange={set('fullName')} className={input} />
          <input aria-label="Email" type="email" required placeholder="Email" maxLength={150} value={form.email} onChange={set('email')} className={input} />
          <input aria-label="Temporary password" type="password" autoComplete="new-password" required minLength={12} placeholder="Temporary password (12+ chars)" value={form.password} onChange={set('password')} className={input} />
          <select aria-label="Role" value={form.role} onChange={set('role')} className={input}>
            <option value="EMPLOYEE">🧑‍💻 Employee</option>
            <option value="MANAGER">📋 Manager</option>
            <option value="FACILITY">📺 Facility (QR display only)</option>
            <option value="ADMIN">🛡️ Admin</option>
          </select>
          <button className={btn + ' sm:col-span-2'}><Emoji>➕</Emoji> Create account</button>
        </form>
      ) : (
        <p className="text-sm text-slate-600 mb-3"><Emoji>🔒</Emoji> Only administrators can create or change accounts.</p>
      )}
      {isAdmin && users.some((u) => u.pending) && (
        <div className="mb-6 rounded-lg border border-amber-300 bg-amber-50/70 p-4">
          <div className="flex items-center justify-between mb-3">
            <h3 className="text-sm font-semibold text-amber-900 flex items-center gap-1.5">
              <Emoji>⏳</Emoji> Waiting for approval ({users.filter((u) => u.pending).length})
            </h3>
            <span className="text-xs text-amber-800">Review user details before approving</span>
          </div>
          <div className="space-y-3">
            {users.filter((u) => u.pending).map((u) => (
              <div
                key={u.id}
                className="bg-white rounded-md border border-amber-200 p-3 shadow-sm flex flex-col md:flex-row md:items-center md:justify-between gap-3"
              >
                <div className="space-y-1.5 text-sm">
                  <div className="flex items-center gap-2">
                    <span className="font-semibold text-slate-900">{u.fullName}</span>
                    <span className="text-xs px-2 py-0.5 rounded-full bg-amber-100 text-amber-800 font-medium">
                      Pending
                    </span>
                  </div>
                  <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-x-4 gap-y-1 text-xs text-slate-600">
                    <div>
                      <span className="font-medium text-slate-500">Email:</span>{' '}
                      <span className="text-slate-800">{u.email}</span>
                    </div>
                    <div>
                      <span className="font-medium text-slate-500">Mobile:</span>{' '}
                      <span className="text-slate-800 font-mono">{u.phone || '—'}</span>
                    </div>
                    {u.createdAt && (
                      <div>
                        <span className="font-medium text-slate-500">Requested:</span>{' '}
                        <span className="text-slate-800">{fmtDateTime(u.createdAt)}</span>
                      </div>
                    )}
                  </div>
                </div>
                <div className="flex items-center gap-2 shrink-0 pt-2 md:pt-0 border-t md:border-t-0 border-slate-100">
                  <button
                    className="rounded bg-emerald-600 text-white px-3 py-1.5 text-sm font-medium hover:bg-emerald-700 disabled:opacity-60 flex items-center gap-1"
                    onClick={() => run(() => api.post(`/api/users/${u.id}/approve`))}
                  >
                    <Emoji>✅</Emoji> Approve
                  </button>
                  <button
                    className="rounded border border-rose-300 text-rose-700 hover:bg-rose-50 px-3 py-1.5 text-sm font-medium disabled:opacity-60 flex items-center gap-1"
                    onClick={() => run(() => api.del(`/api/users/${u.id}/registration`))}
                  >
                    <Emoji>❌</Emoji> Decline
                  </button>
                </div>
              </div>
            ))}
          </div>
        </div>
      )}
      <ul className="divide-y divide-slate-100 text-sm">
        {users.filter((u) => !u.pending).map((u) => (
          <li key={u.id} className="py-2 flex flex-wrap items-center justify-between gap-2">
            <span className={u.active ? '' : 'text-slate-400 line-through'}>
              <strong>{u.fullName}</strong> · {u.email}
              {u.phone ? <span className="text-slate-500 text-xs"> (📞 {u.phone})</span> : null}
            </span>
            {isAdmin && u.id !== me.id ? (
              <span className="flex gap-2">
                <select
                  aria-label={`Role for ${u.fullName}`}
                  value={u.role}
                  onChange={(e) => run(() => api.patch(`/api/users/${u.id}`, { role: e.target.value }))}
                  className={input}
                >
                  <option value="EMPLOYEE">🧑‍💻 Employee</option>
                  <option value="MANAGER">📋 Manager</option>
                  <option value="FACILITY">📺 Facility</option>
                  <option value="ADMIN">🛡️ Admin</option>
                </select>
                <button className={btnGhost} onClick={() => run(() => api.patch(`/api/users/${u.id}`, { active: !u.active }))}>
                  {u.active ? <><Emoji>⏸️</Emoji> Deactivate</> : <><Emoji>▶️</Emoji> Activate</>}
                </button>
              </span>
            ) : (
              <span className="text-slate-500"><Emoji>{ROLE_ICONS[u.role]}</Emoji> {u.role}</span>
            )}
          </li>
        ))}
      </ul>
    </Card>
  )
}

export default function Admin() {
  return (
    <div className="space-y-6">
      <h1 className="text-2xl font-bold"><Emoji>🛠️</Emoji> Administration</h1>
      <Employees />
    </div>
  )
}
