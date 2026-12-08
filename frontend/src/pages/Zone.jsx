import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { api } from '../api'
import { isAdmin, useAuth } from '../auth'
import { btnGhost, Card, Emoji, ErrorText, fmtTime } from '../ui'

const STATES = {
  IN_ZONE: { icon: '📍', label: 'In the zone', cls: 'bg-emerald-100 text-emerald-800' },
  CHECKED_IN_NOT_IN_ZONE: { icon: '🚶', label: 'Checked in, not in zone', cls: 'bg-amber-100 text-amber-800' },
  NOT_ARRIVED: { icon: '⏳', label: 'Planned, not arrived', cls: 'bg-sky-100 text-sky-800' },
  CHECKED_OUT: { icon: '👋', label: 'Checked out', cls: 'bg-slate-100 text-slate-700' },
  WFH: { icon: '🏠', label: 'Working from home', cls: 'bg-violet-100 text-violet-800' },
  NO_STATUS: { icon: '❓', label: 'No status today', cls: 'bg-rose-100 text-rose-800' },
}

function Stat({ state, value, active, onClick }) {
  return (
    <button
      onClick={onClick}
      aria-pressed={active}
      className={
        'rounded border bg-white p-3 text-left ' + (active ? 'border-indigo-600 ring-1 ring-indigo-600' : 'border-slate-200')
      }
    >
      <p className="text-2xl font-bold">
        <Emoji>{STATES[state].icon}</Emoji> {value}
      </p>
      <p className="text-xs text-slate-600">{STATES[state].label}</p>
    </button>
  )
}

export default function Zone() {
  const { user } = useAuth()
  const [data, setData] = useState(null)
  const [filter, setFilter] = useState(null)
  const [error, setError] = useState('')

  const load = useCallback(async () => {
    try {
      setData(await api.get('/api/zone/today'))
      setError('')
    } catch (e) {
      setError(e.message)
    }
  }, [])

  useEffect(() => {
    load()
    const id = setInterval(load, 30000)
    return () => clearInterval(id)
  }, [load])

  const members = data ? data.members.filter((m) => !filter || m.state === filter) : []

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold"><Emoji>🗺️</Emoji> {data?.zoneName ?? 'Work zone'} today</h1>
          <p className="text-sm text-slate-600"><Emoji>🔄</Emoji> Employees only. Refreshes every 30 seconds.</p>
        </div>
        {isAdmin(user) && (
          <Link to="/zone/display" target="_blank" className={btnGhost}><Emoji>📺</Emoji> Open zone display</Link>
        )}
      </div>
      <ErrorText>{error}</ErrorText>

      {data && (
        <>
          <div className="grid grid-cols-2 gap-3 md:grid-cols-3">
            {Object.keys(STATES).map((s) => (
              <Stat key={s} state={s} value={data.counts[s] ?? 0} active={filter === s} onClick={() => setFilter(filter === s ? null : s)} />
            ))}
          </div>

          <Card
            title={
              filter ? (
                <>
                  <Emoji>{STATES[filter].icon}</Emoji> {STATES[filter].label}
                </>
              ) : (
                <>
                  <Emoji>👥</Emoji> Everyone
                </>
              )
            }
          >
            {members.length === 0 ? (
              <p className="text-sm text-slate-600">Nobody in this group.</p>
            ) : (
              <ul className="divide-y divide-slate-100">
                {members.map((m) => (
                  <li key={m.userId} className="flex flex-wrap items-center justify-between gap-2 py-2 text-sm">
                    <span>
                      {m.fullName}
                      {m.checkInAt && <span className="text-slate-500"> · in {fmtTime(m.checkInAt)}</span>}
                      {m.checkOutAt && <span className="text-slate-500"> · out {fmtTime(m.checkOutAt)}</span>}
                    </span>
                    <span className={'rounded px-2 py-0.5 text-xs ' + STATES[m.state].cls}>
                      <Emoji>{STATES[m.state].icon}</Emoji> {STATES[m.state].label}
                    </span>
                  </li>
                ))}
              </ul>
            )}
          </Card>

          <p className="text-xs text-slate-500">
            “In the zone” means the person scanned the rotating code displayed in the work area. It shows they were
            there when they checked in, not that they stayed. Use it for coordination, not as an individual performance score.
          </p>
        </>
      )}
    </div>
  )
}
