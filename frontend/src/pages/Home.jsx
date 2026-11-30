import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { api } from '../api'
import { useAuth } from '../auth'
import { btn, btnGhost, Card, ErrorText, fmtTime } from '../ui'
import { StreakSummary } from './Streaks'

const greeting = () => {
  const h = new Date().getHours()
  return h < 12 ? 'Good morning' : h < 17 ? 'Good afternoon' : 'Good evening'
}

function Avatar({ name }) {
  const initials = name.split(/\s+/).map((p) => p[0]).slice(0, 2).join('').toUpperCase()
  return (
    <span className="inline-flex h-9 w-9 items-center justify-center rounded-full bg-indigo-100 text-sm font-semibold text-indigo-700">
      {initials}
    </span>
  )
}

function StatusCard({ session, verification, shared, setShared, run }) {
  const inOffice = session?.workMode === 'OFFICE'
  const checkedIn = session?.status === 'CHECKED_IN'
  const done = session?.status === 'COMPLETED'

  return (
    <Card title="Your day">
      <div className="grid grid-cols-2 gap-2 mb-3" role="group" aria-label="Where are you working today?">
        {[['OFFICE', 'In the office'], ['WFH', 'Working from home']].map(([mode, label]) => {
          const active = session?.workMode === mode
          return (
            <button
              key={mode}
              aria-pressed={active}
              disabled={checkedIn || done}
              onClick={() => run(() => api.post('/api/attendance', { workMode: mode, shared }))}
              className={
                'rounded-lg border-2 px-3 py-3 text-sm font-medium disabled:opacity-60 ' +
                (active ? 'border-indigo-600 bg-indigo-50 text-indigo-700' : 'border-slate-200 hover:border-slate-300')
              }
            >
              {label}
            </button>
          )
        })}
      </div>

      {!done && !session?.zoneVerifiedAt && (
        <Link to="/zone/scan" className={btn + ' mb-2 block w-full py-2.5 text-center'}>
          Scan QR to check in
        </Link>
      )}
      {inOffice && session.status === 'PLANNED' && (
        <button className={btnGhost + ' w-full py-2.5'} onClick={() => run(() => api.post(`/api/attendance/${session.id}/check-in`))}>
          Check in without scanning
        </button>
      )}
      {checkedIn && (
        <div className="space-y-2">
          <p className="text-sm text-emerald-700">Checked in at {fmtTime(session.checkInAt)}</p>
          {session.zoneVerifiedAt && (
            <p className="text-xs text-emerald-700">Confirmed in the work zone at {fmtTime(session.zoneVerifiedAt)}.</p>
          )}
          {verification.networkCheckConfigured && (
            <p className={'text-xs ' + (session.onOfficeNetwork ? 'text-emerald-700' : 'text-amber-700')}>
              {session.onOfficeNetwork
                ? 'Verified: you checked in from the office network.'
                : 'You checked in from outside the office network. Managers can see this in reports.'}
            </p>
          )}
          <button className={btnGhost + ' w-full py-2.5'} onClick={() => run(() => api.post(`/api/attendance/${session.id}/check-out`))}>
            Check out
          </button>
        </div>
      )}
      {done && (
        <p className="text-sm text-slate-600">
          Checked out at {fmtTime(session.checkOutAt)}. Have a good evening.
        </p>
      )}
      {!session && <p className="text-sm text-slate-600">Choose where you’re working so your team knows.</p>}

      <label className="mt-3 flex items-center gap-2 text-xs text-slate-600">
        <input type="checkbox" checked={shared} onChange={(e) => setShared(e.target.checked)} />
        Show my status to teammates
      </label>
    </Card>
  )
}

export default function Home() {
  const { user } = useAuth()
  const [session, setSession] = useState(null)
  const [team, setTeam] = useState([])
  const [posts, setPosts] = useState([])
  const [verification, setVerification] = useState({ networkCheckConfigured: false })
  const [streak, setStreak] = useState(null)
  const [shared, setShared] = useState(true)
  const [error, setError] = useState('')

  const load = useCallback(async () => {
    try {
      const [today, presence, feed, ver] = await Promise.all([
        api.get('/api/attendance/me/today'),
        api.get('/api/attendance/team/today'),
        api.get('/api/posts?page=0&size=3'),
        api.get('/api/attendance/verification'),
      ])
      setSession(today)
      if (today) setShared(today.shared)
      setTeam(presence)
      setPosts(feed.items)
      setVerification(ver)
    } catch (e) {
      setError(e.message)
    }
  }, [])

  useEffect(() => {
    load()
  }, [load])

  // Optional extra: shown only when the server supports streaks.
  useEffect(() => {
    api
      .get('/api/streaks/overview')
      .then((r) => setStreak(r.me))
      .catch(() => {})
  }, [session?.status])

  async function run(fn) {
    setError('')
    try {
      await fn()
      await load()
    } catch (e) {
      setError(e.message)
    }
  }

  const inOffice = team.filter((p) => p.workMode === 'OFFICE')
  const remote = team.filter((p) => p.workMode === 'WFH')

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold">{greeting()}, {user.fullName.split(' ')[0]}</h1>
        <p className="text-sm text-slate-600">
          {new Date().toLocaleDateString([], { weekday: 'long', month: 'long', day: 'numeric' })}
        </p>
      </div>
      <ErrorText>{error}</ErrorText>

      <div className="grid gap-4 md:grid-cols-3">
        <div className="md:col-span-1">
          <StatusCard session={session} verification={verification} shared={shared} setShared={setShared} run={run} />
          {streak && (
            <div className="mt-4">
              <StreakSummary me={streak} />
              <Link to="/streaks" className="mt-1 block text-sm text-indigo-700 hover:underline">
                See the leaderboard
              </Link>
            </div>
          )}
        </div>

        <div className="md:col-span-2 space-y-4">
          <div className="grid grid-cols-2 gap-3">
            <div className="rounded-lg border border-slate-200 bg-white p-4">
              <p className="text-3xl font-bold text-indigo-700">{inOffice.length}</p>
              <p className="text-sm text-slate-600">in the office today</p>
            </div>
            <div className="rounded-lg border border-slate-200 bg-white p-4">
              <p className="text-3xl font-bold text-emerald-700">{remote.length}</p>
              <p className="text-sm text-slate-600">working from home</p>
            </div>
          </div>

          <Card title="Who’s around">
            {team.length === 0 ? (
              <p className="text-sm text-slate-600">No teammates have shared their status yet.</p>
            ) : (
              <ul className="grid gap-3 sm:grid-cols-2">
                {team.map((p) => (
                  <li key={p.userId} className="flex items-center gap-3">
                    <Avatar name={p.fullName} />
                    <div className="min-w-0">
                      <p className="truncate text-sm font-medium">{p.fullName}</p>
                      <p className="text-xs text-slate-600">
                        {p.workMode === 'WFH'
                          ? 'Working from home'
                          : p.status === 'CHECKED_IN'
                            ? `In the office since ${fmtTime(p.checkInAt)}`
                            : p.status === 'COMPLETED'
                              ? 'Was in the office today'
                              : 'Coming to the office'}
                      </p>
                    </div>
                  </li>
                ))}
              </ul>
            )}
            <p className="mt-3 text-xs text-slate-500">Only what teammates chose to share.</p>
          </Card>
        </div>
      </div>

      <Card
        title="Latest from the team"
        actions={<Link to="/feed" className="text-sm text-indigo-700 hover:underline">Open feed</Link>}
      >
        {posts.length === 0 ? (
          <p className="text-sm text-slate-600">
            Nothing yet. <Link to="/feed" className="text-indigo-700 underline">Share the first update.</Link>
          </p>
        ) : (
          <ul className="divide-y divide-slate-100">
            {posts.map((p) => (
              <li key={p.id} className="flex items-start gap-3 py-3">
                <Avatar name={p.authorName} />
                <div className="min-w-0 text-sm">
                  <p className="font-medium">{p.authorName}</p>
                  <p className="truncate text-slate-700">{p.content || 'Shared a picture'}</p>
                  <p className="text-xs text-slate-500">
                    {p.comments.length} comments · {Object.values(p.reactionCounts).reduce((a, b) => a + b, 0)} reactions
                  </p>
                </div>
              </li>
            ))}
          </ul>
        )}
      </Card>
    </div>
  )
}
