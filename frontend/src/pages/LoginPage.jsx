import { useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { useAuth } from '../context/AuthContext'
import { useToast } from '../context/ToastContext'
import { validateEmail, validateMobile } from '../utils/validators'

export function LoginPage() {
  const { login, setPassword } = useAuth()
  const { showToast } = useToast()
  const navigate = useNavigate()

  const [mode, setMode] = useState('login') // 'login' | 'claim'
  const [email, setEmail] = useState('')
  const [password, setPasswordValue] = useState('')
  const [mobile, setMobile] = useState('')
  const [newPassword, setNewPassword] = useState('')
  const [error, setError] = useState('')
  const [info, setInfo] = useState('')
  const [busy, setBusy] = useState(false)

  async function handleLogin(e) {
    e.preventDefault()
    setError('')
    setInfo('')

    const emailErr = validateEmail(email)
    if (emailErr) return setError(emailErr)
    if (!password) return setError('Password is required.')

    setBusy(true)
    try {
      const user = await login({ email, password })
      showToast(`Welcome back, ${user.name}!`)
      navigate('/', { replace: true })
    } catch (err) {
      if (err.code === 'PASSWORD_SETUP_REQUIRED') {
        setMode('claim')
        setInfo(err.message)
      } else {
        setError(err.message)
      }
    } finally {
      setBusy(false)
    }
  }

  async function handleClaimPassword(e) {
    e.preventDefault()
    setError('')
    setInfo('')

    const emailErr = validateEmail(email)
    if (emailErr) return setError(emailErr)
    const mobileErr = validateMobile(mobile)
    if (mobileErr) return setError(mobileErr)
    if (!newPassword || newPassword.length < 8) {
      return setError('Password must be at least 8 characters.')
    }

    setBusy(true)
    try {
      const user = await setPassword({ email, mobile, newPassword })
      showToast(`Password set! Welcome back, ${user.name}!`)
      navigate('/', { replace: true })
    } catch (err) {
      setError(err.message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="auth-page">
      <div className="auth-card card">
        <div className="auth-header">
          <div className="brand-mark brand-mark-lg">FF</div>
          <h1>{mode === 'login' ? 'Sign in to FleetFlow' : 'Set your account password'}</h1>
          <p className="muted">
            {mode === 'login'
              ? 'Enter your email and password to continue.'
              : 'Verify your registered email and mobile number to set a password for your existing account.'}
          </p>
        </div>

        {info && (
          <div className="alert alert-info" role="status">
            {info}
          </div>
        )}

        {mode === 'login' ? (
          <form onSubmit={handleLogin} className="form-stack" noValidate>
            <div className="field">
              <label htmlFor="login-email">Email</label>
              <input
                id="login-email"
                type="email"
                placeholder="alex.morgan@example.com"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                required
              />
            </div>

            <div className="field">
              <label htmlFor="login-password">Password</label>
              <input
                id="login-password"
                type="password"
                placeholder="Enter your password"
                value={password}
                onChange={(e) => setPasswordValue(e.target.value)}
                required
              />
            </div>

            {error && (
              <div className="alert alert-error" role="alert">
                {error}
              </div>
            )}

            <button type="submit" className="btn btn-primary btn-full" disabled={busy}>
              {busy ? 'Signing in...' : 'Log in'}
            </button>
          </form>
        ) : (
          <form onSubmit={handleClaimPassword} className="form-stack" noValidate>
            <div className="field">
              <label htmlFor="claim-email">Registered Email</label>
              <input
                id="claim-email"
                type="email"
                placeholder="alex.morgan@example.com"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                required
              />
            </div>

            <div className="field">
              <label htmlFor="claim-mobile">Registered Mobile Number</label>
              <input
                id="claim-mobile"
                inputMode="numeric"
                placeholder="9876543210"
                value={mobile}
                onChange={(e) => setMobile(e.target.value)}
                required
              />
            </div>

            <div className="field">
              <label htmlFor="claim-password">New Password (min 8 characters)</label>
              <input
                id="claim-password"
                type="password"
                placeholder="Choose a strong password"
                value={newPassword}
                onChange={(e) => setNewPassword(e.target.value)}
                required
              />
            </div>

            {error && (
              <div className="alert alert-error" role="alert">
                {error}
              </div>
            )}

            <button type="submit" className="btn btn-primary btn-full" disabled={busy}>
              {busy ? 'Setting password...' : 'Set Password & Sign In'}
            </button>
          </form>
        )}

        <p className="auth-footer">
          {mode === 'login' ? (
            <>
              Existing customer without a password?{' '}
              <button
                type="button"
                className="btn btn-secondary btn-sm"
                onClick={() => {
                  setMode('claim')
                  setError('')
                  setInfo('')
                }}
              >
                Set password
              </button>
            </>
          ) : (
            <button
              type="button"
              className="btn btn-secondary btn-sm"
              onClick={() => {
                setMode('login')
                setError('')
                setInfo('')
              }}
            >
              Back to password sign in
            </button>
          )}
        </p>

        <p className="auth-footer">
          New customer? <Link to="/register">Create an account</Link>
        </p>
      </div>
    </div>
  )
}
