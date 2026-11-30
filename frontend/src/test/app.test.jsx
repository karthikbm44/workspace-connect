import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import App from '../App'
import { AuthProvider } from '../auth'
import { StreakFire } from '../pages/Streaks'
import { tokenFromQr } from '../pages/ZoneScan'

function mockFetch(routes) {
  return vi.fn(async (url, opts = {}) => {
    const key = `${opts.method || 'GET'} ${String(url).split('?')[0]}`
    const handler = routes[key]
    if (!handler) return new Response(JSON.stringify({ message: 'not mocked ' + key }), { status: 404, headers: { 'content-type': 'application/json' } })
    const { status = 200, body } = handler(opts)
    if (status === 204) return new Response(null, { status })
    return new Response(JSON.stringify(body), { status, headers: { 'content-type': 'application/json' } })
  })
}

function renderApp(path = '/') {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <AuthProvider>
        <App />
      </AuthProvider>
    </MemoryRouter>,
  )
}

const employee = { id: 1, fullName: 'Ada Lovelace', email: 'ada@example.com', role: 'EMPLOYEE', active: true }
const manager = { ...employee, id: 2, fullName: 'Max Manager', role: 'MANAGER' }
const admin = { ...employee, id: 3, fullName: 'Alex Admin', role: 'ADMIN' }

const homeRoutes = {
  'GET /api/notifications/unread-count': () => ({ body: { count: 0 } }),
  'GET /api/attendance/me/today': () => ({ body: null }),
  'GET /api/attendance/team/today': () => ({ body: [{ userId: 5, fullName: 'Grace Hopper', workMode: 'OFFICE', status: 'PLANNED' }] }),
  'GET /api/attendance/verification': () => ({ body: { networkCheckConfigured: true } }),
  'GET /api/posts': () => ({ body: { items: [], page: 0, size: 3, hasNext: false } }),
}

describe('app', () => {
  beforeEach(() => {
    document.cookie = 'XSRF-TOKEN=test-token'
  })
  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('redirects unauthenticated users to the login screen', async () => {
    globalThis.fetch = mockFetch({ 'GET /api/users/me': () => ({ status: 401, body: { message: 'Authentication required' } }) })
    renderApp('/')
    expect(await screen.findByRole('button', { name: 'Sign in' })).toBeInTheDocument()
  })

  it('lets a new employee request an account', async () => {
    globalThis.fetch = mockFetch({
      'GET /api/users/me': () => ({ status: 401, body: { message: 'Authentication required' } }),
      'POST /api/auth/register': () => ({ status: 202, body: { message: 'Request received. An administrator must approve your account before you can sign in.' } }),
    })
    renderApp('/register')
    await userEvent.type(await screen.findByLabelText('Full name'), 'New Hire')
    await userEvent.type(screen.getByLabelText('Company email'), 'new@example.com')
    await userEvent.type(screen.getByLabelText(/Password/), 'a-long-enough-password')
    await userEvent.click(screen.getByRole('button', { name: 'Request account' }))
    expect(await screen.findByRole('status')).toHaveTextContent('must approve your account')
  })

  it('shows a generic error when login fails', async () => {
    globalThis.fetch = mockFetch({
      'GET /api/users/me': () => ({ status: 401, body: { message: 'Authentication required' } }),
      'POST /api/auth/login': () => ({ status: 401, body: { message: 'Invalid email or password' } }),
    })
    renderApp('/login')
    await userEvent.type(await screen.findByLabelText('Email'), 'ada@example.com')
    await userEvent.type(screen.getByLabelText('Password'), 'wrong-password')
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Invalid email or password')
  })

  it('shows the dashboard with shared team presence and hides manager links from employees', async () => {
    globalThis.fetch = mockFetch({ 'GET /api/users/me': () => ({ body: employee }), ...homeRoutes })
    renderApp('/')
    expect(await screen.findByText(/Ada/, { selector: 'h1' })).toBeInTheDocument()
    expect(await screen.findByText('Grace Hopper')).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Reports' })).not.toBeInTheDocument()
  })

  it('shows the Reports and Zone links to managers but not the Admin link', async () => {
    globalThis.fetch = mockFetch({ 'GET /api/users/me': () => ({ body: manager }), ...homeRoutes })
    renderApp('/')
    expect(await screen.findByRole('link', { name: 'Reports' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Zone' })).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Admin' })).not.toBeInTheDocument()
  })

  it('shows every link to admins', async () => {
    globalThis.fetch = mockFetch({ 'GET /api/users/me': () => ({ body: admin }), ...homeRoutes })
    renderApp('/')
    expect(await screen.findByRole('link', { name: 'Admin' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Reports' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Zone' })).toBeInTheDocument()
  })

  it('sends the CSRF header when choosing a work mode', async () => {
    const post = vi.fn(() => ({ status: 201, body: { id: 9, workMode: 'OFFICE', status: 'PLANNED' } }))
    globalThis.fetch = mockFetch({ 'GET /api/users/me': () => ({ body: employee }), ...homeRoutes, 'POST /api/attendance': post })
    renderApp('/')
    await userEvent.click(await screen.findByRole('button', { name: 'In the office' }))
    expect(post).toHaveBeenCalled()
    const call = globalThis.fetch.mock.calls.find(([, o]) => o?.method === 'POST')
    expect(call[1].headers['X-XSRF-TOKEN']).toBe('test-token')
  })

  it('reads the token from the scanned QR and ignores anything else', () => {
    expect(tokenFromQr('https://app.example.com/zone/check-in?t=123.abc_-D')).toBe('123.abc_-D')
    expect(tokenFromQr('123.abc_-D')).toBe('123.abc_-D')
    expect(tokenFromQr('https://app.example.com/zone/check-in')).toBeNull()
    expect(tokenFromQr('hello world')).toBeNull()
    expect(tokenFromQr('x'.repeat(500))).toBeNull()
    expect(tokenFromQr(null)).toBeNull()
  })

  it('offers a scan button on Home and explains when the camera is unavailable', async () => {
    globalThis.fetch = mockFetch({ 'GET /api/users/me': () => ({ body: employee }), ...homeRoutes })
    renderApp('/')
    await userEvent.click(await screen.findByRole('link', { name: 'Scan QR to check in' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('secure (HTTPS) connection')
    expect(screen.getByRole('button', { name: 'Try again' })).toBeInTheDocument()
  })

  it('checks an employee in when they open the zone link and removes the token from the address', async () => {
    const post = vi.fn(() => ({ body: { id: 9, status: 'CHECKED_IN', checkInAt: '2026-03-02T09:00:00Z' } }))
    globalThis.fetch = mockFetch({
      'GET /api/users/me': () => ({ body: employee }),
      ...homeRoutes,
      'POST /api/zone/check-in': post,
    })
    renderApp('/zone/check-in?t=123.sig')
    expect(await screen.findByText('You’re checked in')).toBeInTheDocument()
    const call = globalThis.fetch.mock.calls.find(([u]) => u === '/api/zone/check-in')
    expect(JSON.parse(call[1].body)).toEqual({ token: '123.sig' })
    expect(call[1].headers['X-XSRF-TOKEN']).toBe('test-token')
  })

  it('shows a clear message when the zone code has expired', async () => {
    globalThis.fetch = mockFetch({
      'GET /api/users/me': () => ({ body: employee }),
      ...homeRoutes,
      'POST /api/zone/check-in': () => ({ status: 400, body: { message: 'This code has expired. Scan the code on the screen again.' } }),
    })
    renderApp('/zone/check-in?t=old.sig')
    expect(await screen.findByRole('alert')).toHaveTextContent('This code has expired')
  })

  it('sends signed-out people to login and back to the zone check-in afterwards', async () => {
    let loggedIn = false
    const post = vi.fn(() => ({ body: { id: 9, status: 'CHECKED_IN', checkInAt: '2026-03-02T09:00:00Z' } }))
    globalThis.fetch = mockFetch({
      'GET /api/users/me': () => (loggedIn ? { body: employee } : { status: 401, body: { message: 'Authentication required' } }),
      'POST /api/auth/login': () => {
        loggedIn = true
        return { body: employee }
      },
      ...homeRoutes,
      'POST /api/zone/check-in': post,
    })
    renderApp('/zone/check-in?t=1.sig')
    await userEvent.type(await screen.findByLabelText('Email'), 'ada@example.com')
    await userEvent.type(screen.getByLabelText('Password'), 'a-long-enough-password')
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }))
    expect(await screen.findByText('You’re checked in')).toBeInTheDocument()
    expect(post).toHaveBeenCalledTimes(1)
  })

  it('shows managers who is in the zone and keeps the zone pages away from employees', async () => {
    const zoneToday = () => ({
      body: {
        zoneName: 'BMW area',
        date: '2026-03-02',
        counts: { IN_ZONE: 1, CHECKED_IN_NOT_IN_ZONE: 1, NOT_ARRIVED: 0, CHECKED_OUT: 0, WFH: 0, NO_STATUS: 0 },
        members: [
          { userId: 5, fullName: 'Zoe Zone', state: 'IN_ZONE', checkInAt: '2026-03-02T09:00:00Z' },
          { userId: 6, fullName: 'Alan Turing', state: 'CHECKED_IN_NOT_IN_ZONE', checkInAt: '2026-03-02T09:10:00Z' },
        ],
      },
    })
    globalThis.fetch = mockFetch({ 'GET /api/users/me': () => ({ body: manager }), ...homeRoutes, 'GET /api/zone/today': zoneToday })
    const { unmount } = renderApp('/zone')
    expect(await screen.findByText('Zoe Zone')).toBeInTheDocument()
    expect(screen.getByText('Alan Turing')).toBeInTheDocument()
    unmount()

    globalThis.fetch = mockFetch({ 'GET /api/users/me': () => ({ body: employee }), ...homeRoutes })
    renderApp('/zone')
    expect(await screen.findByText(/Ada/, { selector: 'h1' })).toBeInTheDocument()
    expect(screen.queryByText('Zoe Zone')).not.toBeInTheDocument()
  })

  const streakOverview = () => ({
    body: {
      me: {
        currentStreak: 6, todayDone: false, atRisk: true,
        longestThisMonth: 6, daysMetThisMonth: 6, daysThisMonth: 8, bestStreak: 11, rank: 2, nextMilestone: 7,
        championMonths: 1,
        badges: [
          { code: 'STREAK_3', label: 'Getting going', description: '3 days in a row in the office', earned: true },
          { code: 'STREAK_30', label: 'Unstoppable', description: '30 days in a row in the office', earned: false },
        ],
      },
      current: {
        month: '2026-03', days: 8, closed: false,
        entries: [
          { rank: 1, userId: 5, fullName: 'Zoe Zone', longestStreak: 8, daysMet: 8, perfect: true, me: false },
          { rank: 2, userId: 1, fullName: 'Ada Lovelace', longestStreak: 6, daysMet: 6, perfect: false, me: true },
        ],
      },
      hallOfFame: [
        {
          month: '2026-02', days: 20, closed: true,
          entries: [{ rank: 1, userId: 5, fullName: 'Zoe Zone', longestStreak: 20, daysMet: 20, perfect: true, me: false }],
        },
      ],
    },
  })

  it('shows the streak, leaderboard and hall of fame, and hides the celebrate button from employees', async () => {
    globalThis.fetch = mockFetch({
      'GET /api/users/me': () => ({ body: employee }),
      ...homeRoutes,
      'GET /api/streaks/overview': streakOverview,
    })
    renderApp('/streaks')
    expect(await screen.findByTestId('my-streak')).toHaveTextContent(/6\s*days in a row/)
    expect(screen.getByText(/Check in at the office today to keep your streak going/)).toBeInTheDocument()
    expect(screen.getByText('Getting going')).toBeInTheDocument()
    expect(screen.getAllByText('Zoe Zone').length).toBe(2)
    expect(screen.getAllByText(/8-day streak/).length).toBeGreaterThan(0)
    // Only the closed month in the hall of fame carries the tag, not the live leaderboard.
    expect(screen.getAllByText(/Every day/)).toHaveLength(1)
    expect(screen.queryByRole('button', { name: /Celebrate/ })).not.toBeInTheDocument()
  })

  it('lets a manager celebrate last month’s champions', async () => {
    const celebrate = vi.fn(() => ({ status: 201, body: { postId: 7 } }))
    globalThis.fetch = mockFetch({
      'GET /api/users/me': () => ({ body: manager }),
      ...homeRoutes,
      'GET /api/streaks/overview': streakOverview,
      'POST /api/streaks/celebrate': celebrate,
    })
    renderApp('/streaks')
    await userEvent.click(await screen.findByRole('button', { name: /Celebrate/ }))
    expect(await screen.findByRole('status')).toHaveTextContent('Posted the champions')
    expect(celebrate).toHaveBeenCalled()
  })

  it('shows the streak on Home and the Streaks link only when the server supports it', async () => {
    globalThis.fetch = mockFetch({
      'GET /api/users/me': () => ({ body: employee }),
      ...homeRoutes,
      'GET /api/streaks/overview': streakOverview,
    })
    const { unmount } = renderApp('/')
    expect(await screen.findByTestId('my-streak')).toHaveTextContent('6')
    expect(await screen.findByRole('link', { name: 'Streaks' })).toBeInTheDocument()
    unmount()

    globalThis.fetch = mockFetch({ 'GET /api/users/me': () => ({ body: employee }), ...homeRoutes })
    renderApp('/')
    expect(await screen.findByText(/Ada/, { selector: 'h1' })).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Streaks' })).not.toBeInTheDocument()
    expect(screen.queryByTestId('my-streak')).not.toBeInTheDocument()
  })

  it('shows fire from a 1-day streak and nothing for a zero streak', () => {
    const { unmount } = render(<StreakFire days={1} />)
    expect(screen.getByTestId('streak-fire')).toHaveTextContent('🔥')
    unmount()

    render(<StreakFire days={0} />)
    expect(screen.queryByTestId('streak-fire')).not.toBeInTheDocument()
  })

  it('puts the fire next to the streak on Home', async () => {
    globalThis.fetch = mockFetch({
      'GET /api/users/me': () => ({ body: employee }),
      ...homeRoutes,
      'GET /api/streaks/overview': streakOverview,
    })
    renderApp('/')
    expect(await screen.findByTestId('my-streak')).toHaveTextContent('🔥')
  })



  it('does not let employees reach the manager routes', async () => {
    globalThis.fetch = mockFetch({ 'GET /api/users/me': () => ({ body: employee }), ...homeRoutes })
    renderApp('/reports')
    expect(await screen.findByText(/Ada/, { selector: 'h1' })).toBeInTheDocument()
  })

  it('asks for confirmation before signing out', async () => {
    const logout = vi.fn(() => ({ status: 204, body: null }))
    globalThis.fetch = mockFetch({
      'GET /api/users/me': () => ({ body: employee }),
      ...homeRoutes,
      'POST /api/auth/logout': logout,
    })
    renderApp('/')
    await userEvent.click(await screen.findByRole('button', { name: 'Sign out' }))
    expect(screen.getByRole('dialog', { name: 'Sign out?' })).toBeInTheDocument()
    expect(logout).not.toHaveBeenCalled()

    await userEvent.click(screen.getByRole('button', { name: 'Cancel' }))
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(logout).not.toHaveBeenCalled()

    await userEvent.click(screen.getByRole('button', { name: 'Sign out' }))
    await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Sign out' }))
    expect(logout).toHaveBeenCalled()
  })

  it('does not let managers reach the admin page', async () => {
    globalThis.fetch = mockFetch({ 'GET /api/users/me': () => ({ body: manager }), ...homeRoutes })
    renderApp('/admin')
    expect(await screen.findByText(/Max/, { selector: 'h1' })).toBeInTheDocument()
    expect(screen.queryByText(/Administration/)).not.toBeInTheDocument()
  })
})
