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
    await userEvent.type(await screen.findByLabelText('First name'), 'New')
    await userEvent.type(screen.getByLabelText('Last name'), 'Hire')
    await userEvent.type(screen.getByLabelText('Email'), 'new.hire@gmail.com')
    await userEvent.type(screen.getByLabelText('Mobile number'), '9876543210')
    await userEvent.type(screen.getByLabelText('Password'), 'Correct-Horse-9Battery!')
    await userEvent.click(screen.getByRole('button', { name: 'Request account' }))
    expect(await screen.findByRole('status')).toHaveTextContent('must approve your account')
  })

  it('blocks a request until email, mobile number and password meet the rules', async () => {
    globalThis.fetch = mockFetch({ 'GET /api/users/me': () => ({ status: 401, body: { message: 'Authentication required' } }) })
    renderApp('/register')
    const submit = await screen.findByRole('button', { name: 'Request account' })
    await userEvent.type(screen.getByLabelText('First name'), 'New')
    await userEvent.type(screen.getByLabelText('Last name'), 'Hire')
    await userEvent.type(screen.getByLabelText('Email'), 'new@example.com')
    expect(screen.getByText('Enter a valid Gmail address (name@gmail.com)')).toBeInTheDocument()
    // letters in the mobile number are ignored and it stops at 10 digits
    await userEvent.type(screen.getByLabelText('Mobile number'), '98ab76543210999')
    expect(screen.getByLabelText('Mobile number')).toHaveValue('9876543210')
    await userEvent.type(screen.getByLabelText('Password'), 'alllowercase')
    expect(submit).toBeDisabled()
    await userEvent.clear(screen.getByLabelText('Email'))
    await userEvent.type(screen.getByLabelText('Email'), 'new.hire@gmail.com')
    await userEvent.clear(screen.getByLabelText('Password'))
    await userEvent.type(screen.getByLabelText('Password'), 'Correct-Horse-9Battery!')
    expect(submit).toBeEnabled()
  })

  it('lets the user show the password while typing', async () => {
    globalThis.fetch = mockFetch({ 'GET /api/users/me': () => ({ status: 401, body: { message: 'Authentication required' } }) })
    renderApp('/register')
    const password = await screen.findByLabelText('Password')
    expect(password).toHaveAttribute('type', 'password')
    await userEvent.click(screen.getByRole('button', { name: 'Show' }))
    expect(password).toHaveAttribute('type', 'text')
    await userEvent.click(screen.getByRole('button', { name: 'Hide' }))
    expect(password).toHaveAttribute('type', 'password')
  })

  it('lets the user show the password on the login page', async () => {
    globalThis.fetch = mockFetch({ 'GET /api/users/me': () => ({ status: 401, body: { message: 'Authentication required' } }) })
    renderApp('/login')
    const password = await screen.findByLabelText('Password')
    expect(password).toHaveAttribute('type', 'password')
    await userEvent.click(screen.getByRole('button', { name: 'Show' }))
    expect(password).toHaveAttribute('type', 'text')
    await userEvent.click(screen.getByRole('button', { name: 'Hide' }))
    expect(password).toHaveAttribute('type', 'password')
  })

  it('sends a reset link from the forgot password page', async () => {
    let sent
    globalThis.fetch = mockFetch({
      'GET /api/users/me': () => ({ status: 401, body: { message: 'Authentication required' } }),
      'POST /api/auth/forgot-password': (req) => {
        sent = req.body
        return { status: 202, body: { message: 'If an account exists for that email, a password reset link has been sent.' } }
      },
    })
    renderApp('/login')
    await userEvent.click(await screen.findByRole('link', { name: 'Forgot password?' }))
    await userEvent.type(await screen.findByLabelText('Email'), 'ada@gmail.com')
    await userEvent.click(screen.getByRole('button', { name: 'Send reset link' }))
    expect(await screen.findByRole('status')).toHaveTextContent('If an account exists')
    expect(JSON.parse(sent)).toEqual({ email: 'ada@gmail.com' })
  })

  it('sets a new password from the emailed link', async () => {
    let sent
    globalThis.fetch = mockFetch({
      'GET /api/users/me': () => ({ status: 401, body: { message: 'Authentication required' } }),
      'POST /api/auth/reset-password': (req) => {
        sent = req.body
        return { body: { message: 'Your password has been changed. You can now sign in.' } }
      },
    })
    renderApp('/reset-password?token=abc123')
    const save = await screen.findByRole('button', { name: 'Save new password' })
    await userEvent.type(screen.getByLabelText('New password'), 'weakpass')
    expect(save).toBeDisabled()
    await userEvent.clear(screen.getByLabelText('New password'))
    await userEvent.type(screen.getByLabelText('New password'), 'Brand-New-Pass-7word!')
    await userEvent.click(save)
    expect(await screen.findByRole('status')).toHaveTextContent('Your password has been changed')
    expect(JSON.parse(sent)).toEqual({ token: 'abc123', password: 'Brand-New-Pass-7word!' })
    expect(screen.getByRole('link', { name: 'Go to sign in' })).toBeInTheDocument()
  })

  it('asks for a new link when the reset link has no token', async () => {
    globalThis.fetch = mockFetch({ 'GET /api/users/me': () => ({ status: 401, body: { message: 'Authentication required' } }) })
    renderApp('/reset-password')
    expect(await screen.findByRole('alert')).toHaveTextContent('incomplete')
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

  it('has no work-mode toggle; not checking in means working from home', async () => {
    globalThis.fetch = mockFetch({ 'GET /api/users/me': () => ({ body: employee }), ...homeRoutes })
    renderApp('/')
    expect(await screen.findByRole('link', { name: 'Scan QR' })).toBeInTheDocument()
    expect(screen.getByText('To check in')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'In the office' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Working from home' })).not.toBeInTheDocument()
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
    await userEvent.click(await screen.findByRole('link', { name: 'Scan QR' }))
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

  it('asks to confirm before checking out from a scanned zone link, and sends nothing until confirmed', async () => {
    const out = vi.fn(() => ({ body: { id: 9, status: 'COMPLETED', checkOutAt: '2026-03-02T17:00:00Z' } }))
    globalThis.fetch = mockFetch({
      'GET /api/users/me': () => ({ body: employee }),
      ...homeRoutes,
      'GET /api/attendance/me/today': () => ({ body: { id: 9, status: 'CHECKED_IN', checkInAt: '2026-03-02T09:00:00Z' } }),
      'POST /api/zone/check-out': out,
    })
    renderApp('/zone/check-in?t=55.sig')
    expect(await screen.findByText('Do you want to check out now?')).toBeInTheDocument()
    expect(out).not.toHaveBeenCalled()
    await userEvent.click(screen.getByRole('button', { name: 'Yes, check out' }))
    expect(await screen.findByText('You’re checked out')).toBeInTheDocument()
    expect(out).toHaveBeenCalledTimes(1)
    const call = globalThis.fetch.mock.calls.find(([u]) => u === '/api/zone/check-out')
    expect(JSON.parse(call[1].body)).toEqual({ token: '55.sig' })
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

  const streakOverview = (restore = { available: false, usedThisMonth: false, days: [] }) => () => ({
    body: {
      me: {
        currentStreak: 6, todayDone: false, atRisk: true,
        longestThisMonth: 6, daysMetThisMonth: 6, daysThisMonth: 8, bestStreak: 11, rank: 2, weekRank: 1,
        nextMilestone: 10, perfectMonths: 1, restore,
        badges: [
          { code: 'TWO_WEEKS', label: 'Two weeks strong', description: '10 working days in a row in the office', earned: true },
          { code: 'MONTHLY_CHAMPION', label: 'Monthly champion', description: 'In the office on every working day of a month', earned: false },
          { code: 'UNSTOPPABLE', label: 'Unstoppable', description: '30 working days in a row in the office', earned: false },
        ],
      },
      week: {
        start: '2026-03-02', end: '2026-03-08', days: 3, entries: [
          { rank: 1, userId: 5, fullName: 'Zoe Zone', longestStreak: 3, daysMet: 3, perfect: true, me: false },
          { rank: 2, userId: 1, fullName: 'Ada Lovelace', longestStreak: 2, daysMet: 2, perfect: false, me: true },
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

  it('shows the streak, three badges, leaderboard and hall of fame, and hides the celebrate button from employees', async () => {
    globalThis.fetch = mockFetch({
      'GET /api/users/me': () => ({ body: employee }),
      ...homeRoutes,
      'GET /api/streaks/overview': streakOverview(),
    })
    renderApp('/streaks')
    expect(await screen.findByTestId('my-streak')).toHaveTextContent(/6\s*days in a row/)
    expect(screen.getByText(/check out with the QR code at the office today to keep your streak going/)).toBeInTheDocument()
    expect(screen.getByText('Two weeks strong')).toBeInTheDocument()
    expect(screen.getByText('Monthly champion')).toBeInTheDocument()
    expect(screen.getByText('Unstoppable')).toBeInTheDocument()
    expect(screen.getAllByText(/^(Earned|Locked)$/)).toHaveLength(3)
    // The weekly board shows first, the hall of fame lists last month's winner.
    expect(screen.getAllByText('Zoe Zone').length).toBe(2)
    expect(screen.getAllByText(/3-day streak/).length).toBeGreaterThan(0)
    // Only the closed month in the hall of fame carries the tag, not the live leaderboard.
    expect(screen.getAllByText(/Every day/)).toHaveLength(1)
    expect(screen.queryByRole('button', { name: /Celebrate/ })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Restore streak' })).not.toBeInTheDocument()
  })

  it('switches the leaderboard between weekly and monthly', async () => {
    globalThis.fetch = mockFetch({
      'GET /api/users/me': () => ({ body: employee }),
      ...homeRoutes,
      'GET /api/streaks/overview': streakOverview(),
    })
    renderApp('/streaks')
    expect(await screen.findByText(/Top 10 this week/)).toBeInTheDocument()
    expect(screen.getAllByText(/3-day streak/).length).toBeGreaterThan(0)
    expect(screen.queryByText(/8-day streak/)).not.toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: 'Monthly' }))
    expect(screen.getByText(/Top 10 in March 2026/)).toBeInTheDocument()
    expect(screen.getAllByText(/8-day streak/).length).toBeGreaterThan(0)
    expect(screen.queryByText(/3-day streak/)).not.toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: 'Weekly' }))
    expect(screen.getByText(/Top 10 this week/)).toBeInTheDocument()
  })

  it('offers a streak restore after a missed day and calls the server once clicked', async () => {
    const restore = vi.fn(() => ({ body: { available: false, usedThisMonth: true, days: [] } }))
    globalThis.fetch = mockFetch({
      'GET /api/users/me': () => ({ body: employee }),
      ...homeRoutes,
      'GET /api/streaks/overview': streakOverview({ available: true, usedThisMonth: false, days: ['2026-02-26'] }),
      'POST /api/streaks/restore': restore,
    })
    renderApp('/streaks')
    expect(await screen.findByTestId('restore-days')).toHaveTextContent(/You missed 1 working day/)
    await userEvent.click(screen.getByRole('button', { name: 'Restore streak' }))
    expect(restore).toHaveBeenCalled()
    expect(await screen.findByRole('status')).toHaveTextContent('Your streak has been restored')
  })

  it('says the monthly restore is used up', async () => {
    globalThis.fetch = mockFetch({
      'GET /api/users/me': () => ({ body: employee }),
      ...homeRoutes,
      'GET /api/streaks/overview': streakOverview({ available: false, usedThisMonth: true, days: [] }),
    })
    renderApp('/streaks')
    expect(await screen.findByText(/You have used this month’s restore/)).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Restore streak' })).not.toBeInTheDocument()
  })

  it('lets a manager celebrate last month’s champions', async () => {
    const celebrate = vi.fn(() => ({ status: 201, body: { postId: 7 } }))
    globalThis.fetch = mockFetch({
      'GET /api/users/me': () => ({ body: manager }),
      ...homeRoutes,
      'GET /api/streaks/overview': streakOverview(),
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
      'GET /api/streaks/overview': streakOverview(),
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
      'GET /api/streaks/overview': streakOverview(),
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

  it('shows pending account requests with full details for admin approval', async () => {
    const pendingUser = {
      id: 42,
      fullName: 'Rahul Sharma',
      email: 'rahul.sharma@gmail.com',
      phone: '9876543210',
      role: 'EMPLOYEE',
      active: false,
      pending: true,
      createdAt: '2026-12-01T10:30:00Z',
    }
    const adminUser = { ...admin, id: 1 }
    const approve = vi.fn(() => ({ body: { ...pendingUser, pending: false, active: true } }))
    globalThis.fetch = mockFetch({
      'GET /api/users/me': () => ({ body: adminUser }),
      'GET /api/users': () => ({ body: [adminUser, pendingUser] }),
      'POST /api/users/42/approve': approve,
      ...homeRoutes,
    })

    renderApp('/admin')

    expect(await screen.findByText(/Waiting for approval \(1\)/)).toBeInTheDocument()
    expect(screen.getByText('Rahul Sharma')).toBeInTheDocument()
    expect(screen.getByText('rahul.sharma@gmail.com')).toBeInTheDocument()
    expect(screen.getByText('9876543210')).toBeInTheDocument()

    const approveBtn = screen.getByRole('button', { name: /Approve/ })
    await userEvent.click(approveBtn)
    expect(approve).toHaveBeenCalled()
  })

  it('renders profile details and completes change password with OTP verification', async () => {
    const userWithPhone = {
      ...employee,
      phone: '9876543210',
      hasProfileImage: false,
    }
    const requestOtp = vi.fn(() => ({ body: { message: 'A 6-digit verification code has been sent to your email.' } }))
    const confirmPassword = vi.fn(() => ({ status: 204 }))
    const logoutMock = vi.fn(() => ({ status: 204 }))

    globalThis.fetch = mockFetch({
      'GET /api/users/me': () => ({ body: userWithPhone }),
      'POST /api/users/me/password/request-otp': requestOtp,
      'PUT /api/users/me/password': confirmPassword,
      'POST /api/auth/logout': logoutMock,
      'GET /api/posts': () => ({ body: { items: [], page: 0, size: 10, hasNext: false } }),
      ...homeRoutes,
    })

    renderApp('/profile')

    // Profile details displayed
    expect(await screen.findByText('Ada Lovelace')).toBeInTheDocument()
    expect(screen.getByText('ada@example.com')).toBeInTheDocument()
    expect(screen.getByText('9876543210')).toBeInTheDocument()
    expect(screen.getByText('EMPLOYEE')).toBeInTheDocument()

    // Click "Change Password" button
    await userEvent.click(screen.getByRole('button', { name: /Change Password/ }))

    // Fill in passwords
    await userEvent.type(screen.getByLabelText(/^Current password/), 'Old-Pass-1234!')
    await userEvent.type(screen.getByLabelText(/^New password/), 'New-Secure-Pass-123!')
    await userEvent.type(screen.getByLabelText(/^Confirm new password/), 'New-Secure-Pass-123!')

    // Request OTP
    await userEvent.click(screen.getByRole('button', { name: /Send verification code/ }))
    expect(requestOtp).toHaveBeenCalled()

    // Enter 6-digit OTP
    const otpInput = await screen.findByLabelText(/6-digit Verification Code/)
    await userEvent.type(otpInput, '123456')

    // Confirm password change
    await userEvent.click(screen.getByRole('button', { name: /Verify & Change Password/ }))
    expect(confirmPassword).toHaveBeenCalled()
    expect(await screen.findByText('Password Changed Successfully!')).toBeInTheDocument()
  })
})
