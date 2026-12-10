import { useEffect, useState } from 'react'
import { Navigate, NavLink, Outlet, Route, Routes, useLocation } from 'react-router-dom'
import { api } from './api'
import { btn, btnGhost } from './ui'
import { canShowZoneDisplay, isAdmin, isFacility, isManager, useAuth } from './auth'
import Login from './pages/Login'
import Register from './pages/Register'
import ForgotPassword from './pages/ForgotPassword'
import ResetPassword from './pages/ResetPassword'
import Home from './pages/Home'
import Feed from './pages/Feed'
import Notifications from './pages/Notifications'
import Profile from './pages/Profile'
import Reports from './pages/Reports'
import Admin from './pages/Admin'
import Streaks from './pages/Streaks'
import Zone from './pages/Zone'
import ZoneScan from './pages/ZoneScan'
import ZoneCheckIn from './pages/ZoneCheckIn'
import ZoneDisplay from './pages/ZoneDisplay'

function ConfirmSignOut({ onConfirm, onCancel }) {
  useEffect(() => {
    const onKey = (e) => e.key === 'Escape' && onCancel()
    document.addEventListener('keydown', onKey)
    return () => document.removeEventListener('keydown', onKey)
  }, [onCancel])

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 px-4"
      onClick={onCancel}
    >
      <div
        role="dialog"
        aria-modal="true"
        aria-labelledby="signout-title"
        className="w-full max-w-sm rounded-lg bg-white p-5 shadow-lg"
        onClick={(e) => e.stopPropagation()}
      >
        <h2 id="signout-title" className="text-lg font-semibold text-slate-800">Sign out?</h2>
        <p className="mt-1 text-sm text-slate-600">You will need to sign in again to use WorkSpace Connect.</p>
        <div className="mt-5 flex justify-end gap-2">
          <button autoFocus className={btnGhost} onClick={onCancel}>Cancel</button>
          <button className={btn} onClick={onConfirm}>Sign out</button>
        </div>
      </div>
    </div>
  )
}

function Layout() {
  const { user, logout } = useAuth()
  const location = useLocation()
  const [unread, setUnread] = useState(0)
  const [confirmingSignOut, setConfirmingSignOut] = useState(false)
  const [menuOpen, setMenuOpen] = useState(false)
  // The Streaks link only appears when the server supports the feature.
  const [hasStreaks, setHasStreaks] = useState(false)

  useEffect(() => {
    api
      .get('/api/streaks/overview')
      .then(() => setHasStreaks(true))
      .catch(() => {})
  }, [])

  // Close the mobile menu after navigating.
  useEffect(() => {
    setMenuOpen(false)
  }, [location.pathname])

  useEffect(() => {
    api
      .get('/api/notifications/unread-count')
      .then((r) => setUnread(r.count))
      .catch(() => {})
  }, [location.pathname])

  const link = ({ isActive }) =>
    'px-3 py-3 md:py-2 rounded-md text-base md:text-sm font-medium ' +
    (isActive ? 'bg-indigo-600 text-white' : 'text-slate-700 hover:bg-slate-200')

  return (
    <div className="min-h-screen">
      <header className="bg-white border-b border-slate-200 sticky top-0 z-40">
        <div className="max-w-5xl mx-auto px-4 py-2 md:py-3 flex flex-wrap items-center justify-between md:justify-start gap-x-3">
          <span className="font-bold text-indigo-700 mr-2">WorkSpace Connect</span>
          <button
            type="button"
            aria-label="Menu"
            aria-expanded={menuOpen}
            aria-controls="main-menu"
            onClick={() => setMenuOpen((o) => !o)}
            className="md:hidden h-10 w-10 flex items-center justify-center rounded-md text-slate-700 hover:bg-slate-200"
          >
            <svg viewBox="0 0 24 24" className="h-6 w-6" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" aria-hidden="true">
              {menuOpen ? <path d="M6 6l12 12M18 6L6 18" /> : <path d="M4 7h16M4 12h16M4 17h16" />}
            </svg>
          </button>
          <div
            id="main-menu"
            className={(menuOpen ? 'flex' : 'hidden') + ' md:flex w-full md:w-auto md:flex-1 flex-col md:flex-row md:items-center gap-1 md:gap-3 pt-2 pb-1 md:py-0'}
          >
          <nav className="flex flex-col md:flex-row md:flex-wrap gap-1 flex-1" aria-label="Main">
            <NavLink to="/" end className={link}>Home</NavLink>
            <NavLink to="/feed" className={link}>Team Feed</NavLink>
            {hasStreaks && <NavLink to="/streaks" className={link}>Streaks</NavLink>}
            {isManager(user) && <NavLink to="/zone" end className={link}>Zone</NavLink>}
            {isManager(user) && <NavLink to="/reports" className={link}>Reports</NavLink>}
            {isAdmin(user) && <NavLink to="/admin" className={link}>Admin</NavLink>}
            <NavLink to="/notifications" className={link}>
              Notifications{unread > 0 && (
                <span className="ml-1 rounded-full bg-rose-600 text-white text-xs px-1.5 py-0.5">{unread}</span>
              )}
            </NavLink>
            <NavLink to="/profile" className={link}>Profile</NavLink>
          </nav>
          <button
            onClick={() => setConfirmingSignOut(true)}
            className="px-3 py-3 md:py-2 rounded-md text-base md:text-sm font-medium text-left text-slate-700 hover:bg-slate-200 border-t border-slate-100 md:border-0"
          >
            Sign out
          </button>
          </div>
        </div>
      </header>
      {confirmingSignOut && (
        <ConfirmSignOut onConfirm={logout} onCancel={() => setConfirmingSignOut(false)} />
      )}
      <main className="max-w-5xl mx-auto px-3 sm:px-4 py-4 sm:py-6">
        <Outlet />
      </main>
    </div>
  )
}

function Protected({ bare = false }) {
  const { user, loading } = useAuth()
  const location = useLocation()
  if (loading) return <p className="p-6 text-slate-600">Loading…</p>
  // Remember where the person was going (e.g. the QR check-in link) so login can send them back.
  if (!user) return <Navigate to="/login" replace state={{ from: location }} />
  // A facility account only shows the QR code; it has no access to anything else.
  if (isFacility(user) && !bare) return <Navigate to="/zone/display" replace />
  return bare ? <Outlet /> : <Layout />
}

function DisplayOnly({ children }) {
  const { user } = useAuth()
  return canShowZoneDisplay(user) ? children : <Navigate to="/" replace />
}

function ManagerOnly({ children }) {
  const { user } = useAuth()
  return isManager(user) ? children : <Navigate to="/" replace />
}

function AdminOnly({ children }) {
  const { user } = useAuth()
  return isAdmin(user) ? children : <Navigate to="/" replace />
}

export default function App() {
  return (
    <Routes>
      <Route path="/login" element={<Login />} />
      <Route path="/register" element={<Register />} />
      <Route path="/forgot-password" element={<ForgotPassword />} />
      <Route path="/reset-password" element={<ResetPassword />} />
      <Route element={<Protected bare />}>
        <Route path="zone/display" element={<DisplayOnly><ZoneDisplay /></DisplayOnly>} />
      </Route>
      <Route element={<Protected />}>
        <Route path="zone/check-in" element={<ZoneCheckIn />} />
        <Route path="zone/scan" element={<ZoneScan />} />
        <Route path="zone" element={<ManagerOnly><Zone /></ManagerOnly>} />
        <Route index element={<Home />} />
        <Route path="feed" element={<Feed />} />
        <Route path="streaks" element={<Streaks />} />
        <Route path="notifications" element={<Notifications />} />
        <Route path="profile" element={<Profile />} />
        <Route path="reports" element={<ManagerOnly><Reports /></ManagerOnly>} />
        <Route path="admin" element={<AdminOnly><Admin /></AdminOnly>} />
      </Route>
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  )
}
