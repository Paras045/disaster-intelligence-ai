import { useEffect, useState } from 'react'

import {
  clearAuthSession,
  getAuthSession,
  getStoredTokens,
  login as loginRequest,
  refreshAuthSession,
} from '../apiClient'
import { AuthContext } from './context'

export function AuthProvider({ children }) {
  const [session, setSession] = useState(null)
  const [ready, setReady] = useState(false)
  const [sessionError, setSessionError] = useState('')

  useEffect(() => {
    let active = true
    const storedSession = getAuthSession()

    async function restoreSession() {
      if (
        storedSession &&
        (!storedSession.expiresAt ||
          storedSession.expiresAt > Date.now() + 30_000)
      ) {
        setSession(storedSession)
        setReady(true)
        return
      }

      if (!getStoredTokens().refreshToken) {
        clearAuthSession()
        setReady(true)
        return
      }

      try {
        const tokens = await refreshAuthSession()
        if (active) {
          setSession(tokens ? getAuthSession() : null)
          setSessionError(
            tokens ? '' : 'Your session expired. Please sign in again.',
          )
        }
      } catch (error) {
        if (active) {
          clearAuthSession()
          setSession(null)
          setSessionError(`Unable to restore your session: ${error.message}`)
        }
      } finally {
        if (active) {
          setReady(true)
        }
      }
    }

    restoreSession()
    return () => {
      active = false
    }
  }, [])

  useEffect(() => {
    function handleExpired() {
      setSession(null)
      setSessionError('Your session expired. Please sign in again.')
    }

    window.addEventListener('auth:expired', handleExpired)
    return () => window.removeEventListener('auth:expired', handleExpired)
  }, [])

  useEffect(() => {
    if (!session?.expiresAt) {
      return undefined
    }

    let timer
    let active = true
    const refreshBeforeExpiry = async () => {
      try {
        const tokens = await refreshAuthSession()
        if (active) {
          setSession(tokens ? getAuthSession() : null)
          setSessionError(
            tokens ? '' : 'Your session expired. Please sign in again.',
          )
        }
      } catch (error) {
        if (!active) {
          return
        }

        if (session.expiresAt <= Date.now()) {
          clearAuthSession()
          setSession(null)
          setSessionError(`Unable to refresh your session: ${error.message}`)
          return
        }
        setSessionError(`Unable to refresh your session: ${error.message}`)
        timer = window.setTimeout(
          refreshBeforeExpiry,
          Math.min(30_000, session.expiresAt - Date.now()),
        )
      }
    }

    const delay = Math.max(session.expiresAt - Date.now() - 30_000, 0)
    timer = window.setTimeout(refreshBeforeExpiry, delay)
    return () => {
      active = false
      window.clearTimeout(timer)
    }
  }, [session])

  async function login(email, password) {
    const authenticatedSession = await loginRequest({ email, password })
    setSession(authenticatedSession)
    setSessionError('')
    return authenticatedSession
  }

  function logout() {
    clearAuthSession()
    setSession(null)
    setSessionError('')
  }

  return (
    <AuthContext.Provider
      value={{ session, ready, sessionError, login, logout }}
    >
      {children}
    </AuthContext.Provider>
  )
}
