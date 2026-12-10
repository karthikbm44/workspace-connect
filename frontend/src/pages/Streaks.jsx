import { useCallback, useEffect, useState } from 'react'
import { api } from '../api'
import { isManager, useAuth } from '../auth'
import { btn, Card, ErrorText } from '../ui'

const MEDALS = { 1: 'bg-amber-100 text-amber-800', 2: 'bg-slate-200 text-slate-700', 3: 'bg-orange-100 text-orange-800' }
const TROPHIES = { 1: '🏆', 2: '🥈', 3: '🥉' }
const BADGE_ICONS = {
  TWO_WEEKS: '💪',
  MONTHLY_CHAMPION: '👑',
  UNSTOPPABLE: '🚀',
}

const monthName = (ym) =>
  new Date(ym + '-01T00:00:00').toLocaleDateString([], { month: 'long', year: 'numeric' })

const shortDate = (iso) =>
  new Date(iso + 'T00:00:00').toLocaleDateString([], { day: 'numeric', month: 'short' })

// Snapchat-style flame: a single 🔥 from a 1-day streak. The emoji is decorative; the number next to it carries
// the meaning for screen readers.
export const FIRE_FROM = 1

export function StreakFire({ days }) {
  if (days < FIRE_FROM) return null
  return (
    <span aria-hidden="true" data-testid="streak-fire" className="select-none">
      🔥
    </span>
  )
}

const plural = (n, word) => `${n} ${word}${n === 1 ? '' : 's'}`

export function StreakSummary({ me }) {
  const hint = me.todayDone
    ? 'Today is done. Your streak is safe.'
    : me.atRisk
      ? 'Check in and check out with the QR code at the office today to keep your streak going.'
      : me.currentStreak === 0
        ? 'Check in and check out with the QR code at the office on a working day to start a streak.'
        : ''
  return (
    <div className="rounded-lg border border-slate-200 bg-white p-4">
      <p className="text-sm text-slate-600">Your streak</p>
      <p className="text-4xl font-bold text-indigo-700" data-testid="my-streak">
        <StreakFire days={me.currentStreak} />{' '}
        {me.currentStreak}
        <span className="ml-2 text-base font-medium text-slate-600">
          day{me.currentStreak === 1 ? '' : 's'} in a row
        </span>
      </p>
      <p className="text-xs text-slate-500">
        Working days with an office check-in and check-out. Weekends and holidays are skipped. It keeps growing until
        you miss a working day.
      </p>
      {hint && <p className="mt-1 text-sm text-slate-700">{hint}</p>}
      {me.nextMilestone && (
        <p className="mt-1 text-xs text-slate-500">
          {plural(me.nextMilestone - me.currentStreak, 'more day')} to reach {me.nextMilestone}.
        </p>
      )}
    </div>
  )
}

function Board({ month, empty = 'No shared activity yet this month.' }) {
  if (month.entries.length === 0) {
    return <p className="text-sm text-slate-600">{empty}</p>
  }
  return (
    <ol className="divide-y divide-slate-100">
      {month.entries.map((e) => (
        <li
          key={e.userId}
          className={'flex items-center gap-3 py-2 text-sm ' + (e.me ? 'font-semibold' : '')}
        >
          <span
            className={
              'inline-flex h-8 min-w-8 items-center justify-center rounded-full px-1 text-xs font-bold ' +
              (MEDALS[e.rank] ?? 'bg-slate-100 text-slate-600')
            }
            aria-label={`Rank ${e.rank}`}
          >
            {TROPHIES[e.rank] ? <span aria-hidden="true" className="text-base">{TROPHIES[e.rank]}</span> : e.rank}
          </span>
          <span className="flex-1 truncate">
            {e.fullName}
            {e.me && <span className="ml-1 text-xs text-indigo-700">(you)</span>}
            {month.closed && e.perfect && (
              <span className="ml-2 rounded bg-emerald-100 px-1.5 py-0.5 text-xs text-emerald-800">⭐ Every day</span>
            )}
          </span>
          <span className="text-right">
            <span className="block">
              <StreakFire days={e.longestStreak} /> {e.longestStreak}-day streak
            </span>
            <span className="block text-xs font-normal text-slate-500">
              {e.daysMet} of {plural(month.days, 'working day')}
            </span>
          </span>
        </li>
      ))}
    </ol>
  )
}

const tab = (active) =>
  'rounded px-3 py-1 text-sm font-medium ' +
  (active ? 'bg-indigo-600 text-white' : 'border border-slate-300 text-slate-700 hover:bg-slate-100')

export default function Streaks() {
  const { user } = useAuth()
  const [data, setData] = useState(null)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [view, setView] = useState('week')

  const load = useCallback(async () => {
    try {
      setData(await api.get('/api/streaks/overview'))
    } catch (e) {
      setError(e.message)
    }
  }, [])

  useEffect(() => {
    load()
  }, [load])

  async function restore() {
    setError('')
    setNotice('')
    try {
      await api.post('/api/streaks/restore')
      setNotice('Your streak has been restored.')
      await load()
    } catch (e) {
      setError(e.message)
    }
  }

  async function celebrate() {
    setError('')
    setNotice('')
    try {
      await api.post('/api/streaks/celebrate')
      setNotice('Posted the champions to the team feed and notified the winners.')
    } catch (e) {
      setError(e.message)
    }
  }

  if (!data) return error ? <ErrorText>{error}</ErrorText> : <p className="text-slate-600">Loading…</p>
  const { me, week, current, hallOfFame } = data

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold">🔥 Streaks</h1>
        <p className="text-sm text-slate-600">
          Working days in a row with an office check-in. Weekends and holidays are skipped.
        </p>
      </div>
      <ErrorText>{error}</ErrorText>
      {notice && <p role="status" className="text-sm text-emerald-700">{notice}</p>}

      <div className="grid gap-4 md:grid-cols-3">
        <StreakSummary me={me} />
        <div className="rounded-lg border border-slate-200 bg-white p-4">
          <p className="text-sm text-slate-600">This month</p>
          <p className="text-3xl font-bold">
            {me.daysMetThisMonth}
            <span className="text-base font-medium text-slate-600"> of {plural(me.daysThisMonth, 'working day')}</span>
          </p>
          <p className="text-xs text-slate-500">
            Longest run: {plural(me.longestThisMonth, 'day')}. Best in the last months: {plural(me.bestStreak, 'day')}.
          </p>
        </div>
        <div className="rounded-lg border border-slate-200 bg-white p-4">
          <p className="text-sm text-slate-600">Your rank</p>
          <p className="text-3xl font-bold">
            {me.rank && TROPHIES[me.rank] && <span aria-hidden="true">{TROPHIES[me.rank]} </span>}
            {me.rank ? `#${me.rank}` : '–'}
            <span className="text-base font-medium text-slate-600"> this month</span>
          </p>
          <p className="text-xs text-slate-500">
            This week: {me.weekRank ? `#${me.weekRank}` : '–'}. Ranked by longest streak.
          </p>
        </div>
      </div>

      {(me.restore.available || me.restore.usedThisMonth) && (
        <Card title="🩹 Restore your streak">
          {me.restore.available ? (
            <div className="flex flex-wrap items-center justify-between gap-3">
              <p className="text-sm text-slate-700" data-testid="restore-days">
                You missed {plural(me.restore.days.length, 'working day')} ({me.restore.days.map(shortDate).join(', ')}
                ), for example because of sick leave. You can restore it once a month so your streak carries on.
              </p>
              <button className={btn} onClick={restore}>Restore streak</button>
            </div>
          ) : (
            <p className="text-sm text-slate-600">
              You have used this month’s restore. You can restore again next month.
            </p>
          )}
        </Card>
      )}

      <Card title="🎖️ Your badges">
        <ul className="grid gap-3 sm:grid-cols-3">
          {me.badges.map((b) => (
            <li
              key={b.code}
              className={
                'rounded border p-3 text-sm ' +
                (b.earned ? 'border-amber-300 bg-amber-50' : 'border-slate-200 bg-slate-50 text-slate-500')
              }
            >
              <p className="font-medium">
                <span aria-hidden="true" className={b.earned ? '' : 'grayscale opacity-60'}>
                  {BADGE_ICONS[b.code] ?? '🏅'}{' '}
                </span>
                {b.label}
              </p>
              <p className="text-xs">{b.description}</p>
              <p className="mt-1 text-xs font-semibold">{b.earned ? 'Earned' : 'Locked'}</p>
            </li>
          ))}
        </ul>
      </Card>

      <Card
        title={
          view === 'week'
            ? `🏆 Top 10 this week (${shortDate(week.start)} – ${shortDate(week.end)})`
            : `🏆 Top 10 in ${monthName(current.month)}`
        }
        actions={
          <div className="flex gap-2" role="group" aria-label="Leaderboard period">
            <button className={tab(view === 'week')} aria-pressed={view === 'week'} onClick={() => setView('week')}>
              Weekly
            </button>
            <button className={tab(view === 'month')} aria-pressed={view === 'month'} onClick={() => setView('month')}>
              Monthly
            </button>
          </div>
        }
      >
        {view === 'week' ? (
          <Board month={week} empty="No shared activity yet this week." />
        ) : (
          <Board month={current} />
        )}
        <p className="mt-3 text-xs text-slate-500">
          Only days people chose to share with teammates are shown here. Streaks are for fun and recognition, not a
          performance measure.
        </p>
      </Card>

      {hallOfFame.length > 0 && (
        <Card
          title="🏅 Hall of fame"
          actions={
            isManager(user) && (
              <button className={btn} onClick={celebrate}>🎉 Celebrate last month’s champions</button>
            )
          }
        >
          <div className="space-y-5">
            {hallOfFame.map((m) => (
              <div key={m.month}>
                <h3 className="mb-1 text-sm font-semibold text-slate-700">{monthName(m.month)}</h3>
                <Board month={m} />
              </div>
            ))}
          </div>
        </Card>
      )}
    </div>
  )
}
