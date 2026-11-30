import { useEffect, useState } from 'react'
import { api } from '../api'
import { useAuth } from '../auth'
import { btn, Card, ErrorText, fmtDateTime, input } from '../ui'

export default function Profile() {
  const { user, setUser } = useAuth()
  const [fullName, setFullName] = useState(user.fullName)
  const [current, setCurrent] = useState('')
  const [next, setNext] = useState('')
  const [msg, setMsg] = useState('')
  const [error, setError] = useState('')
  const [posts, setPosts] = useState([])

  useEffect(() => {
    api.get(`/api/posts?userId=${user.id}&size=10`).then((r) => setPosts(r.items)).catch(() => {})
  }, [user.id])

  async function saveName(e) {
    e.preventDefault()
    setError('')
    setMsg('')
    try {
      setUser(await api.patch('/api/users/me', { fullName }))
      setMsg('Profile updated.')
    } catch (err) {
      setError(err.message)
    }
  }

  async function changePassword(e) {
    e.preventDefault()
    setError('')
    setMsg('')
    try {
      await api.put('/api/users/me/password', { currentPassword: current, newPassword: next })
      setCurrent('')
      setNext('')
      setMsg('Password changed.')
    } catch (err) {
      setError(err.message)
    }
  }

  return (
    <div className="max-w-2xl mx-auto space-y-4">
      <h1 className="text-2xl font-bold">Profile</h1>
      {msg && <p role="status" className="text-sm text-emerald-700">{msg}</p>}
      <ErrorText>{error}</ErrorText>

      <Card title="Details">
        <form onSubmit={saveName} className="space-y-3">
          <p className="text-sm text-slate-600">{user.email} · {user.role}</p>
          <label className="block text-sm">
            Full name
            <input required maxLength={100} value={fullName} onChange={(e) => setFullName(e.target.value)} className={input + ' block w-full'} />
          </label>
          <button className={btn}>Save</button>
        </form>
      </Card>

      <Card title="Change password">
        <form onSubmit={changePassword} className="space-y-3">
          <label className="block text-sm">
            Current password
            <input type="password" autoComplete="current-password" required value={current} onChange={(e) => setCurrent(e.target.value)} className={input + ' block w-full'} />
          </label>
          <label className="block text-sm">
            New password (at least 12 characters)
            <input type="password" autoComplete="new-password" required minLength={12} value={next} onChange={(e) => setNext(e.target.value)} className={input + ' block w-full'} />
          </label>
          <button className={btn}>Change password</button>
        </form>
      </Card>

      <Card title="My recent posts">
        {posts.length === 0 ? (
          <p className="text-sm text-slate-600">You haven’t posted yet.</p>
        ) : (
          <ul className="space-y-2 text-sm">
            {posts.map((p) => (
              <li key={p.id}>
                <span className="text-xs text-slate-500">{fmtDateTime(p.createdAt)}</span>
                <p className="whitespace-pre-wrap break-words">{p.content || '(picture)'}</p>
              </li>
            ))}
          </ul>
        )}
      </Card>
    </div>
  )
}
