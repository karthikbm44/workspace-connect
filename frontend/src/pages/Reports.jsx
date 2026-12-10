import { Fragment, useCallback, useEffect, useState } from 'react'
import { api } from '../api'
import { btnGhost, Card, Emoji, ErrorText, fmtTime, input } from '../ui'

const DAY = { weekday: 'short', month: 'short', day: 'numeric' }

function Stat({ icon, label, value }) {
  return (
    <div className="rounded border border-slate-200 bg-white p-3">
      <p className="text-2xl font-bold">
        <Emoji>{icon}</Emoji> {value}
      </p>
      <p className="text-xs text-slate-600">{label}</p>
    </div>
  )
}

function Badge({ value }) {
  if (value === true) return <span className="rounded bg-emerald-100 px-2 py-0.5 text-xs text-emerald-800"><Emoji>✅</Emoji> On office network</span>
  if (value === false) return <span className="rounded bg-amber-100 px-2 py-0.5 text-xs text-amber-800"><Emoji>⚠️</Emoji> Outside office network</span>
  return <span className="rounded bg-slate-100 px-2 py-0.5 text-xs text-slate-600"><Emoji>❔</Emoji> Not checked</span>
}

export default function Reports() {
  const [date, setDate] = useState('')
  const [report, setReport] = useState(null)
  const [openDay, setOpenDay] = useState(null)
  const [error, setError] = useState('')

  const load = useCallback(async () => {
    setError('')
    try {
      setReport(await api.get('/api/reports/weekly' + (date ? `?date=${date}` : '')))
    } catch (e) {
      setError(e.message)
    }
  }, [date])

  useEffect(() => {
    load()
  }, [load])

  const maxDay = report ? Math.max(1, ...report.days.map((d) => Math.max(d.office, d.wfh))) : 1

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-bold"><Emoji>📊</Emoji> Weekly report</h1>
        <div className="flex items-end gap-2">
          <label className="text-sm">
            Week containing
            <input type="date" value={date} onChange={(e) => setDate(e.target.value)} className={input + ' block'} />
          </label>
          <a className={btnGhost} href={`/api/reports/weekly/export${date ? `?date=${date}` : ''}`}>
            <Emoji>📥</Emoji> Download CSV
          </a>
        </div>
      </div>
      <ErrorText>{error}</ErrorText>

      {report && (
        <>
          <p className="text-sm text-slate-600">
            <Emoji>📅</Emoji> {report.weekStart} to {report.weekEnd}
          </p>
          <div className="grid gap-3 grid-cols-2 md:grid-cols-4">
            <Stat icon="👥" label="Active team members" value={report.activeMembers} />
            <Stat icon="🏢" label="Office check-ins" value={report.officeCheckInSessions} />
            <Stat icon="📶" label="Checked in from office network" value={report.networkVerifiedCheckIns} />
            <Stat icon="📝" label="Posts" value={report.posts} />
            <Stat icon="💬" label="Comments" value={report.comments} />
            <Stat icon="👍" label="Reactions" value={report.reactions} />
          </div>

          <Card title="🏢 Office vs 🏠 WFH by day">
            <div className="overflow-x-auto">
            <table className="w-full text-sm">
              <thead>
                <tr className="text-left text-slate-600">
                  <th className="py-1">Day</th>
                  <th><Emoji>🏢</Emoji> Office selected</th>
                  <th><Emoji>🏠</Emoji> WFH selected</th>
                  <th><Emoji>🔑</Emoji> Check-ins</th>
                  <th><Emoji>📶</Emoji> On office network</th>
                  <th />
                </tr>
              </thead>
              <tbody>
                {report.days.map((d) => (
                  <Fragment key={d.date}>
                    <tr className="border-t border-slate-100">
                      <td className="py-1">{new Date(d.date + 'T00:00:00').toLocaleDateString([], DAY)}</td>
                      <td>
                        <div className="flex items-center gap-2">
                          <div className="h-2 bg-indigo-500 rounded" style={{ width: `${(d.office / maxDay) * 60}px` }} />
                          {d.office}
                        </div>
                      </td>
                      <td>
                        <div className="flex items-center gap-2">
                          <div className="h-2 bg-emerald-500 rounded" style={{ width: `${(d.wfh / maxDay) * 60}px` }} />
                          {d.wfh}
                        </div>
                      </td>
                      <td>{d.officeCheckIns}</td>
                      <td>{d.networkVerified}</td>
                      <td className="text-right">
                        {d.checkIns.length > 0 && (
                          <button
                            className="text-xs text-indigo-700 hover:underline"
                            aria-expanded={openDay === d.date}
                            onClick={() => setOpenDay(openDay === d.date ? null : d.date)}
                          >
                            {openDay === d.date ? 'Hide' : 'Details'}
                          </button>
                        )}
                      </td>
                    </tr>
                    {openDay === d.date && (
                      <tr>
                        <td colSpan={6} className="bg-slate-50 px-3 py-2">
                          <ul className="space-y-1 text-sm">
                            {d.checkIns.map((c, i) => (
                              <li key={i} className="flex flex-wrap items-center justify-between gap-2">
                                <span>
                                  {c.fullName} · in {fmtTime(c.checkInAt)}
                                  {c.checkOutAt && ` · out ${fmtTime(c.checkOutAt)}`}
                                </span>
                                <Badge value={c.onOfficeNetwork} />
                              </li>
                            ))}
                          </ul>
                        </td>
                      </tr>
                    )}
                  </Fragment>
                ))}
              </tbody>
            </table>
            </div>
          </Card>

          <Card title="📈 Participation trend (last 4 weeks)">
            <div className="overflow-x-auto">
              <table className="w-full text-sm">
                <thead>
                  <tr className="text-left text-slate-600">
                    <th className="py-1">Week of</th>
                    <th><Emoji>🏢</Emoji> Office</th>
                    <th><Emoji>🏠</Emoji> WFH</th>
                    <th><Emoji>📝</Emoji> Posts</th>
                    <th><Emoji>💬</Emoji> Comments</th>
                    <th><Emoji>👍</Emoji> Reactions</th>
                  </tr>
                </thead>
                <tbody>
                  {report.trend.map((w) => (
                    <tr key={w.weekStart} className="border-t border-slate-100">
                      <td className="py-1">{w.weekStart}</td>
                      <td>{w.officeSelections}</td>
                      <td>{w.wfhSelections}</td>
                      <td>{w.posts}</td>
                      <td>{w.comments}</td>
                      <td>{w.reactions}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </Card>

          <p className="text-xs text-slate-500">
            “On office network” means the check-in request came from the configured office network. It does not prove
            someone was physically at their desk, and these figures must not be used as individual performance scores.
          </p>
        </>
      )}
    </div>
  )
}
