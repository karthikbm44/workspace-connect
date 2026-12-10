import { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react'
import { api } from './api'

const AuthContext = createContext(null)

export function AuthProvider({ children }) {
  const [user, setUser] = useState(null)
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    api
      .get('/api/users/me')
      .then(setUser)
      .catch(() => setUser(null))
      .finally(() => setLoading(false))
  }, [])

  const login = useCallback(async (email, password) => {
    const u = await api.post('/api/auth/login', { email, password })
    setUser(u)
    return u
  }, [])

  const logout = useCallback(async () => {
    try {
      await api.post('/api/auth/logout')
    } catch {
      // Ignore if session was already invalidated
    }
    setUser(null)
  }, [])

  const value = useMemo(() => ({ user, setUser, loading, login, logout }), [user, loading, login, logout])
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export function useAuth() {
  return useContext(AuthContext)
}

export const isManager = (user) => user?.role === 'MANAGER' || user?.role === 'ADMIN'
export const isAdmin = (user) => user?.role === 'ADMIN'
export const isFacility = (user) => user?.role === 'FACILITY'
export const canShowZoneDisplay = (user) => user?.role === 'FACILITY' || user?.role === 'ADMIN'
