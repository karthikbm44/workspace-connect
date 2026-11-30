import { useCallback, useEffect, useState } from 'react'
import { api } from '../api'
import { useAuth } from '../auth'
import { btn, btnGhost, Card, Emoji, ErrorText, input } from '../ui'

const ROLE_ICONS = { EMPLOYEE: '🧑‍💻', MANAGER: '📋', ADMIN: '🛡️' }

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
          <input aria-label="Email" type="email" required placeholder="Company email" maxLength={150} value={form.email} onChange={set('email')} className={input} />
          <input aria-label="Temporary password" type="password" autoComplete="new-password" required minLength={12} placeholder="Temporary password (12+ chars)" value={form.password} onChange={set('password')} className={input} />
          <select aria-label="Role" value={form.role} onChange={set('role')} className={input}>
            <option value="EMPLOYEE">🧑‍💻 Employee</option>
            <option value="MANAGER">📋 Manager</option>
            <option value="ADMIN">🛡️ Admin</option>
          </select>
          <button className={btn + ' sm:col-span-2'}><Emoji>➕</Emoji> Create account</button>
        </form>
      ) : (
        <p className="text-sm text-slate-600 mb-3"><Emoji>🔒</Emoji> Only administrators can create or change accounts.</p>
      )}
      {isAdmin && users.some((u) => u.pending) && (
        <div className="mb-4 rounded border border-amber-300 bg-amber-50 p-3">
          <h3 className="text-sm font-semibold mb-2"><Emoji>⏳</Emoji> Waiting for approval</h3>
          <ul className="space-y-2 text-sm">
            {users.filter((u) => u.pending).map((u) => (
              <li key={u.id} className="flex flex-wrap items-center justify-between gap-2">
                <span><strong>{u.fullName}</strong> · {u.email}</span>
                <span className="flex gap-2">
                  <button className={btn} onClick={() => run(() => api.post(`/api/users/${u.id}/approve`))}>
                    <Emoji>✅</Emoji> Approve
                  </button>
                  <button className={btnGhost} onClick={() => run(() => api.del(`/api/users/${u.id}/registration`))}>
                    <Emoji>❌</Emoji> Decline
                  </button>
                </span>
              </li>
            ))}
          </ul>
        </div>
      )}
      <ul className="divide-y divide-slate-100 text-sm">
        {users.filter((u) => !u.pending).map((u) => (
          <li key={u.id} className="py-2 flex flex-wrap items-center justify-between gap-2">
            <span className={u.active ? '' : 'text-slate-400 line-through'}>
              <strong>{u.fullName}</strong> · {u.email}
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
