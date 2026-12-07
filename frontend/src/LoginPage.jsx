import { useState } from 'react'
import { Navigate, useLocation, useNavigate } from 'react-router-dom'

import { useAuth } from './auth/useAuth'
import './Operations.css'

function defaultRouteForRole(role) {
  if (role === 'SHELTER_MANAGER') {
    return '/shelters/manage'
  }
  if (role === 'RESCUE_TEAM' || role === 'COMMAND_ADMIN') {
    return '/command/incidents'
  }
  return '/overview'
}

function LoginPage() {
  const { session, ready, sessionError, login } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState('')

  if (!ready) {
    return <div className="auth-loading">Restoring your session...</div>
  }
  if (session) {
    return <Navigate to={defaultRouteForRole(session.user.role)} replace />
  }

  async function handleSubmit(event) {
    event.preventDefault()
    setSubmitting(true)
    setError('')
    try {
      const authenticated = await login(email.trim(), password)
      const returnTo = location.state?.from?.pathname
      navigate(
        returnTo?.startsWith('/')
          ? returnTo
          : defaultRouteForRole(authenticated.user.role),
        { replace: true },
      )
    } catch (requestError) {
      setError(requestError.message)
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <main className="login-shell">
      <section className="login-panel">
        <div className="brand-icon login-brand-icon">DI</div>
        <p className="login-eyebrow">DISASTER INTELLIGENCE PLATFORM</p>
        <h1>Sign in</h1>
        <p className="login-description">
          Use your core-service account. Your role is read from the signed
          access token and controls which workspace pages are available.
        </p>
        <form className="operations-form login-form" onSubmit={handleSubmit}>
          <label>
            Email
            <input
              type="email"
              name="email"
              autoComplete="username"
              value={email}
              onChange={(event) => setEmail(event.target.value)}
              required
            />
          </label>
          <label>
            Password
            <input
              type="password"
              name="password"
              autoComplete="current-password"
              minLength={12}
              maxLength={72}
              value={password}
              onChange={(event) => setPassword(event.target.value)}
              required
            />
          </label>
          {(error || sessionError) && (
            <p className="form-error" role="alert">{error || sessionError}</p>
          )}
          <button type="submit" className="primary-button" disabled={submitting}>
            {submitting ? 'Signing in...' : 'Sign in'}
          </button>
        </form>
        <p className="login-footnote">
          This coordination prototype is not a replacement for emergency
          number 112.
        </p>
      </section>
    </main>
  )
}

export default LoginPage
