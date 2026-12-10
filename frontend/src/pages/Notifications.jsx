import { useCallback, useEffect, useState } from 'react'
import { api } from '../api'
import { btnGhost, Card, ErrorText, fmtDateTime, NOTIFICATION_ICONS } from '../ui'

export default function Notifications() {
  const [items, setItems] = useState([])
  const [error, setError] = useState('')

  const load = useCallback(async () => {
    try {
      setItems((await api.get('/api/notifications?size=50')).items)
    } catch (e) {
      setError(e.message)
    }
  }, [])

  useEffect(() => {
    load()
  }, [load])

  async function markAll() {
    try {
      await api.post('/api/notifications/read-all')
      await load()
    } catch (e) {
      setError(e.message)
    }
  }

  return (
    <div className="max-w-2xl mx-auto space-y-4">
      <div className="flex items-center justify-between">
        <h1 className="text-2xl font-bold">🔔 Notifications</h1>
        <button className={btnGhost} onClick={markAll}>Mark all as read</button>
      </div>
      <ErrorText>{error}</ErrorText>
      <Card>
        {items.length === 0 ? (
          <p className="text-sm text-slate-600">You’re all caught up. 🎉</p>
        ) : (
          <ul className="divide-y divide-slate-100">
            {items.map((n) => (
              <li key={n.id} className="py-2 text-sm flex justify-between gap-3">
                <span className={n.read ? 'text-slate-500' : 'font-medium'}>
                  <span aria-hidden="true">{NOTIFICATION_ICONS[n.type] ?? '🔔'} </span>
                  {n.message}
                </span>
                <span className="text-xs text-slate-500 shrink-0">{fmtDateTime(n.createdAt)}</span>
              </li>
            ))}
          </ul>
        )}
      </Card>
    </div>
  )
}
