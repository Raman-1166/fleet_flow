import { createContext, useCallback, useContext, useEffect, useState } from 'react'
import { AUTH_STORAGE_KEY, LEGACY_STORAGE_KEY, authApi, customersApi } from '../api/client'

const AuthContext = createContext(null)

function readStoredSession() {
  localStorage.removeItem(LEGACY_STORAGE_KEY)
  try {
    const raw = localStorage.getItem(AUTH_STORAGE_KEY)
    if (!raw) return null
    const parsed = JSON.parse(raw)
    if (parsed && parsed.token && parsed.user && parsed.user.id) {
      return parsed
    }
    return null
  } catch {
    return null
  }
}

export function AuthProvider({ children }) {
  const [session, setSession] = useState(readStoredSession)

  const persistSession = useCallback((nextSession) => {
    if (nextSession && nextSession.token && nextSession.user) {
      localStorage.setItem(AUTH_STORAGE_KEY, JSON.stringify(nextSession))
      setSession(nextSession)
    } else {
      localStorage.removeItem(AUTH_STORAGE_KEY)
      setSession(null)
    }
  }, [])

  useEffect(() => {
    function handleUnauthorized() {
      persistSession(null)
    }
    window.addEventListener('auth:unauthorized', handleUnauthorized)
    return () => window.removeEventListener('auth:unauthorized', handleUnauthorized)
  }, [persistSession])

  const setUser = useCallback(
    (nextUser) => {
      if (!nextUser) {
        persistSession(null)
        return
      }
      setSession((prev) => {
        if (!prev?.token) return prev
        const updated = { ...prev, user: nextUser }
        localStorage.setItem(AUTH_STORAGE_KEY, JSON.stringify(updated))
        return updated
      })
    },
    [persistSession],
  )

  const login = useCallback(
    async ({ email, password }) => {
      const auth = await authApi.login({
        email: email.trim().toLowerCase(),
        password,
      })
      persistSession({ token: auth.token, user: auth.user })
      return auth.user
    },
    [persistSession],
  )

  const register = useCallback(
    async ({ name, email, mobile, password }) => {
      const auth = await authApi.register({
        name: name.trim(),
        email: email.trim().toLowerCase(),
        mobile: String(mobile).trim(),
        password,
      })
      persistSession({ token: auth.token, user: auth.user })
      return auth.user
    },
    [persistSession],
  )

  const setPassword = useCallback(
    async ({ email, mobile, newPassword }) => {
      const auth = await authApi.setPassword({
        email: email.trim().toLowerCase(),
        mobile: String(mobile).trim(),
        newPassword,
      })
      persistSession({ token: auth.token, user: auth.user })
      return auth.user
    },
    [persistSession],
  )

  const updateProfile = useCallback(
    async ({ name, email, mobile }) => {
      if (!session?.user) throw new Error('Not authenticated.')
      const updated = await customersApi.updateMe({
        name: name.trim(),
        email: email.trim().toLowerCase(),
        mobile: String(mobile).trim(),
      })
      setUser(updated)
      return updated
    },
    [session, setUser],
  )

  const logout = useCallback(() => {
    persistSession(null)
  }, [persistSession])

  const user = session?.user || null
  const isAdmin = String(user?.role || '').toUpperCase() === 'ADMIN'

  return (
    <AuthContext.Provider
      value={{
        user,
        token: session?.token || null,
        isAdmin,
        setUser,
        login,
        register,
        setPassword,
        updateProfile,
        logout,
      }}
    >
      {children}
    </AuthContext.Provider>
  )
}

export function useAuth() {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth must be used within AuthProvider')
  return ctx
}
