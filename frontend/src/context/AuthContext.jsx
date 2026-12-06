import { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react'
import { api, getToken, onUnauthorized, setToken } from '../lib/api'
import { navigate } from '../lib/router'

const AuthContext = createContext(null)

export function AuthProvider({ children }) {
  const [user, setUser] = useState(null)
  const [status, setStatus] = useState(() => (getToken() ? 'checking' : 'signedOut'))
  const [sessionMessage, setSessionMessage] = useState(null)

  const signOut = useCallback((message = null) => {
    setToken(null)
    setUser(null)
    setStatus('signedOut')
    setSessionMessage(message)
    navigate('/')
  }, [])

  useEffect(() => {
    onUnauthorized(() => signOut('Your session has expired. Please sign in again.'))
  }, [signOut])

  useEffect(() => {
    if (status !== 'checking') return
    api
      .me()
      .then((profile) => {
        setUser(profile)
        setStatus('signedIn')
      })
      .catch((err) => {
        if (err.status === 401) {
          setToken(null)
          setStatus('signedOut')
        } else {
          // Server unreachable: keep the token and surface the error on screen.
          setStatus('error')
          setSessionMessage(err.message)
        }
      })
  }, [status])

  const accept = useCallback((auth) => {
    setToken(auth.token)
    setUser(auth.user)
    setStatus('signedIn')
    setSessionMessage(null)
  }, [])

  const value = useMemo(
    () => ({
      user,
      status,
      sessionMessage,
      login: async (username, password, role) => accept(await api.login({ username, password, role })),
      register: async (fullName, username, password, role, teacherSignupCode) =>
        accept(await api.register({ fullName, username, password, role, teacherSignupCode: teacherSignupCode || undefined })),
      signOut,
      retry: () => setStatus('checking'),
    }),
    [user, status, sessionMessage, accept, signOut],
  )

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

// eslint-disable-next-line react/only-export-components
export function useAuth() {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth must be used inside AuthProvider')
  return ctx
}
